#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Capture only a source-built host under build/host-fixtures, with a disposable profile."""
import argparse
import base64
import hashlib
import http.cookiejar
import json
import os
from pathlib import Path
import secrets
import signal
import socket
import subprocess
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "build/host-fixtures"
PIN = "9213075dd5f7b352208361c6a84c1c115efc898e"
API_VERSION = "2.16.2"


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        raise RuntimeError("Fixture API redirected; capture refused")


def bencode(value):
    """Create an owned v1 metainfo fixture; never parse user torrents."""
    if isinstance(value, int):
        return b"i" + str(value).encode() + b"e"
    if isinstance(value, bytes):
        return str(len(value)).encode() + b":" + value
    if isinstance(value, list):
        return b"l" + b"".join(bencode(v) for v in value) + b"e"
    if isinstance(value, dict):
        return b"d" + b"".join(bencode(k) + bencode(value[k]) for k in sorted(value)) + b"e"
    raise TypeError("Unsupported owned fixture value")


def sanitize(value, profile):
    if isinstance(value, dict):
        if any(any(word in k.lower() for word in ("password", "apikey", "api_key", "passkey", "cookie")) for k in value):
            raise ValueError("Sensitive field cannot be published")
        return {k: sanitize(v, profile) for k, v in value.items()}
    if isinstance(value, list):
        return [sanitize(v, profile) for v in value]
    if isinstance(value, str):
        value = value.replace(str(profile), "/fixture/profile")
        if str(Path.home()) in value or "passkey=" in value.lower():
            raise ValueError("Unredacted value cannot be published")
    return value


def select_preferences(value):
    # appcontroller.cpp native UI subset only. Do not retain the full preference response.
    keys = ("dl_limit up_limit alt_dl_limit alt_up_limit scheduler_enabled schedule_from_hour "
            "schedule_from_min schedule_to_hour schedule_to_min scheduler_days save_path temp_path_enabled "
            "temp_path queueing_enabled max_active_downloads max_active_uploads max_active_torrents "
            "dht pex lsd encryption anonymous_mode max_ratio_enabled max_ratio max_seeding_time_enabled "
            "max_seeding_time max_inactive_seeding_time_enabled max_inactive_seeding_time max_ratio_act").split()
    return {key: value[key] for key in keys}


def free_port():
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        return listener.getsockname()[1]


def capture(binary, destination):
    binary = binary.resolve(strict=True)
    if not binary.is_relative_to(OUT.resolve()):
        raise ValueError("Only this repository's source-built fixture binary is permitted")
    manifest = json.loads((OUT / "build-manifest.json").read_text())
    binary_hash = hashlib.sha256(binary.read_bytes()).hexdigest()
    if manifest["qbittorrent_commit"] != PIN or manifest["binary_sha256"] != binary_hash:
        raise ValueError("Fixture binary provenance mismatch")
    OUT.mkdir(exist_ok=True, parents=True)
    captures = {}
    with tempfile.TemporaryDirectory(prefix="qbt-profile-", dir=OUT) as temporary:
        profile = Path(temporary)
        port = free_port()
        origin = f"http://127.0.0.1:{port}"
        username, password = secrets.token_hex(8), secrets.token_hex(16)
        salt = secrets.token_bytes(16)
        derived = hashlib.pbkdf2_hmac("sha512", password.encode(), salt, 100000, 64)
        password_hash = base64.b64encode(salt).decode() + ":" + base64.b64encode(derived).decode()
        config = profile / "qBittorrent_ui1/config"
        config.mkdir(parents=True)
        # profile_p.cpp: custom macOS profiles use qBittorrent.ini, without a Preferences prefix.
        (config / "qBittorrent.ini").write_text(
            "[WebUI]\nEnabled=true\nAddress=127.0.0.1\n"
            f"Port={port}\nUsername={username}\nPassword_PBKDF2=@ByteArray({password_hash})\n"
            "LocalHostAuth=true\nAuthSubnetWhitelistEnabled=false\nCSRFProtection=true\n"
            "HostHeaderValidation=true\nServerDomains=127.0.0.1\nUseUPnP=false\n"
            "[Network]\nPortForwardingEnabled=false\n"
            "[BitTorrent]\nSession\\DHTEnabled=false\nSession\\PeXEnabled=false\n"
            "Session\\LSDEnabled=false\nSession\\InterfaceAddress=127.0.0.1\n"
            f"Session\\DefaultSavePath={profile}/qBittorrent_ui1/downloads\n")
        env = os.environ.copy()
        env["QT_PLUGIN_PATH"] = manifest["qt_plugin_path"]
        # No credentials in arguments, environment, logs or raw capture files.
        process = subprocess.Popen([str(binary), f"--profile={profile}", "--configuration=ui1",
                                    "--confirm-legal-notice"], env=env,
                                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        jar = http.cookiejar.CookieJar()
        opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect(),
                                            urllib.request.HTTPCookieProcessor(jar))
        key = None

        def request(endpoint, fields=None, upload=None, cookie=False):
            if not endpoint.startswith(("app/", "auth/", "sync/", "torrents/", "transfer/")):
                raise ValueError("Unexpected fixture endpoint")
            headers = {"Origin": origin, "Referer": origin + "/"}
            if key is not None and not cookie:
                headers["Authorization"] = "Bearer " + key
            body = None
            if upload is not None:
                boundary = "qbt-" + secrets.token_hex(12)
                headers["Content-Type"] = "multipart/form-data; boundary=" + boundary
                body = (f'--{boundary}\r\nContent-Disposition: form-data; name="torrents"; '
                        'filename="owned-fixture.torrent"\r\nContent-Type: application/x-bittorrent\r\n\r\n').encode()
                body += upload + f"\r\n--{boundary}--\r\n".encode()
            elif fields is not None:
                body = urllib.parse.urlencode(fields).encode()
                headers["Content-Type"] = "application/x-www-form-urlencoded"
            req = urllib.request.Request(origin + "/api/v2/" + endpoint, data=body, headers=headers)
            try:
                response = opener.open(req, timeout=5)
            except urllib.error.HTTPError as error:
                response = error
            with response:
                data = response.read(16 * 1024 * 1024 + 1)
                if len(data) > 16 * 1024 * 1024:
                    raise ValueError("Oversize fixture response")
                try:
                    value = json.loads(data)
                except (ValueError, UnicodeDecodeError):
                    value = data.decode("utf-8")
                return response.status, value

        def save(name, endpoint, result):
            status, response = result
            if name != "error" and status not in (200, 202):
                raise RuntimeError(f"Fixture endpoint {endpoint.split('?')[0]} returned HTTP {status}")
            captures[name] = {"_provenance": {"status": "captured from pinned source-built host",
                "engine": "qBittorrent 5.3.0", "commit": PIN, "webapi_version": API_VERSION,
                "source": endpoint.split('?')[0], "http_status": status, "binary_sha256": binary_hash,
                "build_info": build_info, "normalization": "temporary profile prefix replaced; preferences restricted to native subset"},
                "response": sanitize(response, profile)}
            return response

        try:
            deadline = time.monotonic() + 20
            while True:
                if process.poll() is not None:
                    raise RuntimeError("Isolated fixture engine exited during startup")
                try:
                    status, _ = request("auth/login", {"username": username, "password": password}, cookie=True)
                    if status in (200, 204):
                        break
                    raise RuntimeError(f"Isolated fixture login rejected with HTTP {status}")
                except urllib.error.URLError:
                    pass
                if time.monotonic() >= deadline:
                    raise RuntimeError("Isolated fixture login timed out; protection remains enabled")
                time.sleep(0.25)
            status, rotated = request("app/rotateAPIKey", {}, cookie=True)
            if status != 200 or not isinstance(rotated, dict):
                raise RuntimeError("Fixture API key bootstrap failed")
            key = rotated["apiKey"]
            request("auth/logout", {}, cookie=True)
            jar.clear()
            # webapplication.cpp rejects a missing private-scope session with Forbidden (403).
            if request("app/preferences", cookie=True)[0] != 403:
                raise RuntimeError("Unauthenticated fixture preferences were not refused")
            if request("app/webapiVersion") != (200, API_VERSION) or request("app/version") != (200, "v5.3.0"):
                raise RuntimeError("Fixture engine/API identity mismatch")
            status, build_info = request("app/buildInfo")
            if status != 200:
                raise RuntimeError("Fixture build information unavailable")
            preferences = request("app/preferences")
            p = preferences[1]
            if any(p[k] for k in ("dht", "pex", "lsd", "upnp", "bypass_local_auth")) or p["web_ui_address"] != "127.0.0.1":
                raise RuntimeError("Fixture network/auth isolation check failed")
            if not p["web_ui_csrf_protection_enabled"] or not p["web_ui_host_header_validation_enabled"]:
                raise RuntimeError("Fixture WebUI protection check failed")
            save("buildInfo", "app/buildInfo", (status, build_info))
            save("preferences", "app/preferences", (200, select_preferences(p)))
            payload = bytes(range(256)) * 32
            info = {b"name": b"UI-1 owned fixture", b"piece length": 16384,
                    b"length": len(payload), b"pieces": hashlib.sha1(payload).digest()}
            metainfo = bencode({b"info": info})
            torrent_hash = hashlib.sha1(bencode(info)).hexdigest()
            save("parseMetadata", "torrents/parseMetadata", request("torrents/parseMetadata", upload=metainfo))
            # A magnet contains local metadata; stopped=true prevents any transfer.
            save("add", "torrents/add", request("torrents/add", {"urls": "magnet:?xt=urn:btih:" + torrent_hash,
                 "stopped": "true", "savepath": str(profile / "qBittorrent_ui1/downloads")}))
            deadline = time.monotonic() + 10
            while True:
                initial = request("sync/maindata?rid=0")
                row = initial[1].get("torrents", {}).get(torrent_hash, {})
                if row.get("state") == "stoppedDL" and row.get("has_metadata"):
                    break
                if time.monotonic() >= deadline:
                    raise RuntimeError("Owned torrent did not reach its requested stopped state")
                time.sleep(0.25)
            save("maindata-full", "sync/maindata", initial)
            for name in ("properties", "files", "trackers"):
                save(name, "torrents/" + name, request(f"torrents/{name}?hash={torrent_hash}"))
            save("torrentPeers", "sync/torrentPeers", request(f"sync/torrentPeers?hash={torrent_hash}&rid=0"))
            save("transfer", "transfer/info", request("transfer/info"))
            rejected = request("torrents/properties")
            if rejected[0] != 400:
                raise RuntimeError("Missing-hash fixture input was not rejected")
            save("error", "torrents/properties", rejected)
            if request("torrents/setTags", {"hashes": torrent_hash, "tags": "captured"})[0] not in (200, 204):
                raise RuntimeError("Fixture tag mutation failed")
            deadline = time.monotonic() + 5
            while True:
                delta = request(f"sync/maindata?rid={initial[1]['rid']}")
                patch = delta[1].get("torrents", {}).get(torrent_hash, {})
                if patch.get("tags") == "captured" and not delta[1].get("full_update", False):
                    break
                if time.monotonic() >= deadline:
                    raise RuntimeError("Fixture tag delta missing")
                time.sleep(0.25)
            save("maindata-delta", "sync/maindata", delta)
            request("app/shutdown", {})
            process.wait(timeout=10)
            if process.returncode != 0:
                raise RuntimeError("Fixture engine did not shut down cleanly")
        finally:
            if process.poll() is None:
                process.send_signal(signal.SIGTERM)
                try:
                    process.wait(timeout=10)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait(timeout=5)
    destination.mkdir(parents=True, exist_ok=True)
    for name, value in captures.items():
        (destination / (name + ".json")).write_text(json.dumps(value, indent=2, ensure_ascii=False) + "\n")
    print(json.dumps({"event": "host_fixtures_captured", "count": len(captures), "engine": "v5.3.0",
                      "api": API_VERSION, "binary_sha256": binary_hash, "scope": "isolated macOS host only"}))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--binary", type=Path, required=True)
    parser.add_argument("--output", type=Path, default=OUT / "captured")
    args = parser.parse_args()
    try:
        capture(args.binary, args.output)
    except RuntimeError as error:
        # Only fixed capture-helper diagnostics reach this type; upstream response text is never raised.
        print(json.dumps({"event": "host_fixture_capture_failed", "detail": str(error)}))
        raise SystemExit(1) from None
    except (OSError, ValueError, TypeError, KeyError, subprocess.TimeoutExpired):
        print(json.dumps({"event": "host_fixture_capture_failed", "detail": "Capture refused; no raw credentials or responses logged"}))
        raise SystemExit(1) from None


if __name__ == "__main__":
    main()
