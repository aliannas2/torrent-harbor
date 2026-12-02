#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Repeatable end-to-end acceptance run on the named ARM64 AVD (emulator evidence only).

One entry point for the real-engine user flow. It consolidates engine_device.py (identity,
stop/start, loopback probes), e2e.py (redaction, setting restore), ui6_live.py (live
Settings/Log instrumentation), m4_network_policy.py (default-transport detection and the
transfer network choices), m4_storage_roots.py (downloads confined to an app-owned root) and
the ignored per-package drivers (owned peer seeder, web-seed, temporary search provider, file
picker inputs). Radio toggling (A11) and root switching remain in the m4 drivers.

Every step reports PASS, FAIL or BLOCKED with evidence, and a failed step never stops
later independent steps. Results go to build/qa/run-<sha>/ and screenshots of every
screen and state to build/qa/baseline-<sha>/. The run uses a dedicated Android test user,
creates only owned fixtures, restores every setting it changes and never wipes, resets or
reinstalls existing profiles.
"""
import argparse
import contextlib
import hashlib
import io
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path
import re
import secrets
import shlex
import signal
import socket
import subprocess
import threading
import time
import traceback
import urllib.error
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET
import zipfile

import dev
import engine_device
import fixture_server
from capture_api_fixtures import NoRedirect
from e2e import sanitized

ROOT = dev.ROOT
APP = dev.APP
ACTIVITY = f"{APP}/org.qbittorrent.android.MainActivity"
RUNNER = f"{APP}.test/androidx.test.runner.AndroidJUnitRunner"
LIVE_TEST = "org.qbittorrent.android.LiveSettingsLogTest"


def main_checkout():
    """Ignored stages live in the main checkout; a linked worktree reaches it through Git's common dir."""
    if "QBT_MAIN_CHECKOUT" in os.environ:
        return Path(os.environ["QBT_MAIN_CHECKOUT"])
    common = subprocess.run(["git", "rev-parse", "--path-format=absolute", "--git-common-dir"], cwd=ROOT,
                            capture_output=True, text=True, check=False).stdout.strip()
    return Path(common).parent if common else ROOT


MAIN_CHECKOUT = main_checkout()
DEFAULT_STAGE = MAIN_CHECKOUT / "build/m2-android/engine-stage"
DEFAULT_PEER = MAIN_CHECKOUT / "build/first-peer-magnet/host/qbt-peer-fixture"
EXPECTED_VERSION, EXPECTED_API = "v5.3.0", "2.16.2"
DOCUMENTS = ("com.google.android.documentsui", "com.android.documentsui")
PIECE = 16 * 1024

# Every visible-text selector the driver uses, with the UI-R tag that replaces it
# (docs/UI-REDESIGN.md section 5 naming; docs/UI-TEST-TAGS.md is the contract once UI-R0 lands).
# Value: (visible text, current testTag or None, proposed UI-R tag).
SELECTORS = {
    "engine_start": ("Start engine", None, "engine.start"),
    "engine_stop": ("Stop engine", None, "engine.stop"),
    "engine_running": ("RUNNING", None, "engine.state"),
    "engine_stopped": ("STOPPED", None, "engine.state"),
    "engine_title": ("Engine", "open-engine", "transfers.menu.engine"),
    "back": ("Back", "engine-back/settings-back/details-back/log-back", "<screen>.back"),
    "empty": ("No torrents", None, "transfers.empty"),
    "add_torrent": ("Add torrent", "add-torrent", "transfers.fab_add"),
    "open_search": ("Search", "open-provider-search", "transfers.menu.search"),
    "open_settings": ("Settings", "open-settings", "transfers.menu.settings"),
    "open_log": ("Log", "open-log", "transfers.menu.log"),
    "pause_all": ("Pause all", None, "transfers.pause_all"),
    "resume_all": ("Resume all", None, "transfers.resume_all"),
    "add_external": ("Opened from another app. Nothing is added until you tap Add.", "add-external-notice",
                     "add.external_notice"),
    "add_fetch": ("Fetch file list", "add-fetch", "add.fetch"),
    "add_pending": ("Waiting for metadata from peers…", "add-preview-waiting", "add.preview.waiting"),
    "add_files": ("Files", None, "add.files"),
    "add_confirm": ("Add", "add-confirm", "add.confirm"),
    "add_cancel": ("Cancel", "add-cancel", "add.cancel"),
    "add_choose": ("Choose .torrent file", "add-choose-file", "add.choose_file"),
    "add_paste_use": ("Use this", "add-paste-use", "add.paste.use"),
    "add_paste_label": ("Magnet link, info-hash or https:// link", "add-paste-field", "add.paste.field"),
    "add_skip": ("Skip", "prio-<key>-0", "add.file.<key>.priority.skip"),
    "add_high": ("High", "prio-<key>-6", "add.file.<key>.priority.high"),
    "add_show_transfers": ("Show transfers", "add-show-transfers", "add.result.show_transfers"),
    "reject_magnet": ("That magnet link is malformed.", "add-rejection", "add.rejection"),
    "reject_url": ("Only https:// links are supported.", "add-rejection", "add.rejection"),
    "reject_large": ("That file is larger than the 10 MiB limit for .torrent files.", "add-rejection",
                     "add.rejection"),
    "preview_rejected": ("The engine rejected this input: it is not a valid torrent.", "add-preview-rejected",
                         "add.preview.rejected"),
    "preview_failed": ("Could not reach the engine:", "add-preview-failed", "add.preview.failed"),
    "tab_general": ("General", "tab-GENERAL", "details.tab.general"),
    "tab_files": ("Files", "tab-FILES", "details.tab.files"),
    "tab_trackers": ("Trackers", "tab-TRACKERS", "details.tab.trackers"),
    "tab_peers": ("Peers", "tab-PEERS", "details.tab.peers"),
    "action_stop": ("Stop", "action-stop", "details.action.stop"),
    "action_start": ("Start", "action-start", "details.action.start"),
    "action_recheck": ("Recheck", "action-recheck / confirm-recheck", "details.action.recheck"),
    "action_delete": ("Delete", "action-delete", "details.menu.delete"),
    "file_priority": ("Priority: Normal", "file-priority-<key>", "details.file.<key>.priority"),
    "priority_maximum": ("Maximum", "priority-7", "details.file.priority.maximum"),
    "settings_anonymous": ("Enable anonymous mode", "setting-anonymous_mode", "settings.privacy.anonymous"),
    "settings_save": ("Save", "settings-save", "settings.save"),
    "settings_saved": ("Saved. Values shown were re-read from the engine.", "settings-saved", "settings.saved"),
    "settings_overlay": ("Apply managed trackers to public torrents", None, "settings.trackers.apply_public"),
    "settings_cellular": ("Allow cellular transfers", "network-cellular", "settings.network.cellular"),
    "settings_metered": ("Allow metered transfers", "network-metered", "settings.network.metered"),
    "search_all": ("All enabled providers", None, "search.provider"),
    "search_run": ("Search", "run-search", "search.run"),
    "plugins": ("Plugins", None, "search.plugins"),
    "log_copy": ("Copy", "log-copy", "log.copy"),
    "log_engine": ("Engine", "log-source-engine", "log.source.engine"),
    "self_check": ("Run self-check", None, "engine.self_check"),
    "self_check_passed": ("Self-check passed", None, "engine.self_check.result"),
    "picker_downloads": ("Downloads", None, "(system DocumentsUI; no app tag)"),
}
USED = set()

PENDING = {
    "A03-phone": "Phone transfer evidence (PLAN A03 target is a phone).",
    "A07-phone": "Phone pause/restart/recheck evidence.",
    "A09": "Screen off/background on a phone (long-duration policy).",
    "A10": "Service timeout (long-duration; covered separately by M4 evidence).",
    "A11": "Wi-Fi/cellular changes on a phone.",
    "A13": "Export and revocation (no export UI on main).",
    "A15-phone": "Independent LAN probe against a phone.",
    "A19": "16 KB page-size load.",
    "A21": "Resource use on the intended phone (long-duration).",
}


class Blocked(Exception):
    """A prerequisite or environment limit prevented the check; not a product verdict."""


class Fail(Exception):
    pass


def check(condition, message):
    if not condition:
        raise Fail(message)


def text_of(key):
    USED.add(key)
    return SELECTORS[key][0]


# ---------------------------------------------------------------- device helpers
class Device:
    def __init__(self, user, shots):
        self.user = str(user)
        self.shots = shots
        self.shot_index = 0
        self.screens = []
        self.step = "setup"

    def adb(self, *args, timeout=60, check=True):
        return dev.adb(*args, timeout=timeout, check=check)

    def shell(self, *args, timeout=60, check=True):
        return self.adb("shell", shlex.join(str(a) for a in args), timeout=timeout, check=check)

    def run_as(self, *args, check=True, timeout=60):
        return self.shell("run-as", APP, "--user", self.user, *args, check=check, timeout=timeout)

    def run_as_bytes(self, *args):
        command = shlex.join(["run-as", APP, "--user", self.user, *map(str, args)])
        return subprocess.run([dev.ADB, "-s", dev.SERIAL, "exec-out", command], capture_output=True,
                              timeout=120, check=True).stdout

    def pid(self, name=APP):
        out = self.shell("ps", "-A", "-o", "PID,USER,NAME", check=False)
        for line in out.splitlines()[1:]:
            fields = line.split()
            if len(fields) == 3 and fields[2] == name and fields[1].startswith(f"u{self.user}_"):
                return fields[0]
        return None

    def engine_pid(self):
        return self.pid(f"{APP}:engine")

    def foreign_engines(self):
        out = self.shell("ps", "-A", "-o", "PID,USER,NAME", check=False)
        return [l.split()[1] for l in out.splitlines()[1:]
                if l.endswith(f"{APP}:engine") and not l.split()[1].startswith(f"u{self.user}_")]

    def screenshot(self, name):
        self.shot_index += 1
        path = self.shots / f"{self.shot_index:02d}-{name}.png"
        data = subprocess.run([dev.ADB, "-s", dev.SERIAL, "exec-out", "screencap", "-p"], capture_output=True,
                              timeout=60, check=True).stdout
        path.write_bytes(data)
        self.screens.append({"file": path.name, "step": self.step, "state": name})
        return path.name

    def ui(self, packages=(APP,)):
        """Nodes of our app with effective enabled state and the nearest clickable bounds."""
        for attempt in range(3):
            out = self.shell("uiautomator", "dump", "/data/local/tmp/qbt-qa-ui.xml", check=False)
            if "dumped" in out:
                break
            time.sleep(1)
        xml = self.shell("cat", "/data/local/tmp/qbt-qa-ui.xml")
        found = []

        def walk(node, enabled, clickable):
            attrs = dict(node.attrib)
            enabled = enabled and attrs.get("enabled", "true") == "true"
            if attrs.get("clickable") == "true":
                clickable = attrs.get("bounds")
            if "package" in attrs and attrs["package"] in packages:
                attrs["effective_enabled"] = enabled
                attrs["tap_bounds"] = clickable or attrs.get("bounds")
                found.append(attrs)
            for child in node:
                walk(child, enabled, clickable)
        walk(ET.fromstring(xml), True, None)
        return found

    @staticmethod
    def bounds(value):
        return tuple(map(int, re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", value).groups()))

    def find(self, text=None, *, contains=None, nodes=None, packages=(APP,), last=False, clickable=False,
             desc=None):
        nodes = nodes if nodes is not None else self.ui(packages)
        hits = [n for n in nodes
                if (text is None or n.get("text") == text or (packages != (APP,) and
                                                              (n.get("text") or "").casefold() == text.casefold()))
                and (contains is None or contains in (n.get("text") or "") + (n.get("content-desc") or ""))
                and (desc is None or n.get("content-desc") == desc)
                and (not clickable or n.get("clickable") == "true" or n.get("tap_bounds"))]
        if not hits:
            return None
        return hits[-1] if last else hits[0]

    def wait(self, text=None, *, timeout=30, contains=None, packages=(APP,), last=False, gone=False):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            node = self.find(text, contains=contains, packages=packages, last=last)
            if (node is None) == gone:
                return node
            time.sleep(1)
        state = "still visible" if gone else "not visible"
        raise Fail(f"UI {state} within {timeout}s: {text or contains}")

    def tap_node(self, node):
        left, top, right, bottom = self.bounds(node.get("tap_bounds") or node["bounds"])
        self.shell("input", "tap", (left + right) // 2, (top + bottom) // 2)

    def tap(self, text=None, *, timeout=30, contains=None, packages=(APP,), last=False):
        node = self.wait(text, timeout=timeout, contains=contains, packages=packages, last=last)
        self.tap_node(node)
        time.sleep(0.7)
        return node

    def scroll_to(self, text, *, contains=None, attempts=8, up=False):
        for _ in range(attempts):
            node = self.find(text, contains=contains)
            if node is not None:
                return node
            if up:
                self.shell("input", "swipe", 550, 900, 550, 1500, 400)
            else:
                self.shell("input", "swipe", 550, 1500, 550, 900, 400)
            time.sleep(0.8)
        raise Fail(f"Could not scroll to {text or contains}")

    def list_swipe(self, toward_top):
        """Swipe inside the tallest scrollable region (Transfers rows sit under a fixed header)."""
        regions = [self.bounds(n["bounds"]) for n in self.ui() if n.get("scrollable") == "true"]
        left, top, right, bottom = max(regions, key=lambda b: b[3] - b[1]) if regions else (0, 900, 1080, 1700)
        x, near, far = (left + right) // 2, top + (bottom - top) // 5, bottom - (bottom - top) // 5
        self.shell("input", "swipe", x, near if toward_top else far, x, far if toward_top else near, 300)
        time.sleep(0.8)

    def back(self):
        self.shell("input", "keyevent", "KEYCODE_BACK")
        time.sleep(0.8)

    def start_activity(self, *extras):
        out = self.shell("am", "start", "--user", self.user, "-W", *extras, timeout=60)
        check("Status: ok" in out or "Status: timeout" in out or "Warning" in out, f"am start failed: {out[-200:]}")

    def system_dialog(self):
        windows = self.shell("dumpsys", "window", "windows", check=False)
        return [line.strip() for line in windows.splitlines()
                if "mCurrentFocus=" in line and ("Not Responding" in line or "isn't responding" in line)]

    def dismiss_anr(self):
        if self.system_dialog():
            node = self.find("Wait", packages=("android",))
            if node:
                self.tap_node(node)
                return True
        return False

    def config(self):
        text = self.run_as("cat", engine_device.CONFIG)
        section, values = None, {}
        for line in text.splitlines():
            line = line.strip()
            if line.startswith("["):
                section = line.strip("[]")
            elif "=" in line and section == "WebUI":
                key, value = line.split("=", 1)
                values[key] = value
        return values

    @contextlib.contextmanager
    def api(self):
        config = self.config()
        token = config.get("APIKey", "").strip('"')
        if not re.fullmatch(r"[A-Za-z0-9_-]{20,128}", token):
            raise Blocked("No persisted API key in the test user's engine config")
        device_port = int(config["Port"])
        host_port = int(self.adb("forward", "tcp:0", f"tcp:{device_port}"))
        origin = f"http://127.0.0.1:{device_port}"
        opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())

        def call(endpoint, query=None, fields=None, metainfo=None, filename="fixture.torrent", raw=False):
            url = f"http://127.0.0.1:{host_port}/api/v2/{endpoint}"
            if query:
                url += "?" + urllib.parse.urlencode(query)
            body = urllib.parse.urlencode(fields).encode() if fields is not None else None
            headers = {"Authorization": "Bearer " + token, "Host": f"127.0.0.1:{device_port}",
                       "Origin": origin, "Referer": origin + "/"}
            if metainfo is not None:
                boundary = "qbt-qa-" + secrets.token_hex(8)
                headers["Content-Type"] = "multipart/form-data; boundary=" + boundary
                parts = [(f'--{boundary}\r\nContent-Disposition: form-data; name="{k}"\r\n\r\n{v}\r\n').encode()
                         for k, v in (fields or {}).items()]
                parts.append((f'--{boundary}\r\nContent-Disposition: form-data; name="torrents"; '
                              f'filename="{filename}"\r\nContent-Type: application/x-bittorrent\r\n\r\n').encode()
                             + metainfo + f"\r\n--{boundary}--\r\n".encode())
                body = b"".join(parts)
            with opener.open(urllib.request.Request(url, data=body, headers=headers), timeout=15) as response:
                data = response.read()
                if raw:
                    return response.status, data
                text = data.decode()
                return json.loads(text) if text.startswith(("{", "[")) else text
        try:
            yield call
        finally:
            self.adb("forward", "--remove", f"tcp:{host_port}", check=False)

    def media_insert(self, name, data, mime="application/x-bittorrent"):
        """Offer an owned file in the test user's Downloads through MediaStore (shell cannot write there)."""
        out = self.shell("content", "insert", "--user", self.user, "--uri", "content://media/external/downloads",
                         "--bind", f"_display_name:s:{name}", "--bind", f"mime_type:s:{mime}")
        check(out == "" or "Error" not in out, f"MediaStore insert failed: {out}")
        rows = self.shell("content", "query", "--user", self.user, "--uri", "content://media/external/downloads",
                          "--projection", "_id:_display_name")
        ids = [m.group(1) for m in re.finditer(r"_id=(\d+), _display_name=([^,\n]+)", rows) if m.group(2).strip() == name]
        check(ids, f"MediaStore row for {name} not found")
        uri = f"content://media/external/downloads/{ids[-1]}"
        command = shlex.join(["content", "write", "--user", self.user, "--uri", uri])
        subprocess.run([dev.ADB, "-s", dev.SERIAL, "shell", command], input=data, check=True, timeout=120)
        read = subprocess.run([dev.ADB, "-s", dev.SERIAL, "exec-out",
                               shlex.join(["content", "read", "--user", self.user, "--uri", uri])],
                              capture_output=True, timeout=120, check=True).stdout
        check(hashlib.sha256(read).digest() == hashlib.sha256(data).digest(), f"MediaStore copy of {name} differs")
        return uri

    def media_delete(self, uri):
        self.shell("content", "delete", "--user", self.user, "--uri", uri, check=False)


# ---------------------------------------------------------------- owned fixtures
def free_port():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


def make_torrent(name, files, base, private=False):
    """Owned metainfo (v1) with a BEP 19 web seed. files: list of (relative path, bytes) or bytes."""
    if isinstance(files, bytes):
        data = files
        info = {b"name": name.encode(), b"piece length": PIECE, b"length": len(data)}
        url = f"{base}/{name}"
    else:
        data = b"".join(content for _, content in files)
        info = {b"name": name.encode(), b"piece length": PIECE,
                b"files": [{b"length": len(c), b"path": [p.encode() for p in rel.split("/")]} for rel, c in files]}
        url = f"{base}/"
    info[b"pieces"] = b"".join(hashlib.sha1(data[i:i + PIECE]).digest() for i in range(0, len(data), PIECE))
    if private:
        info[b"private"] = 1
    metainfo = fixture_server.bencode({b"info": info, b"url-list": [url.encode()]})
    return hashlib.sha1(fixture_server.bencode(info)).hexdigest(), metainfo


class Fixtures:
    """Loopback HTTP server: web seeds, metainfo and a non-torrent page; plus owned peer seeders."""

    def __init__(self, directory, peer_binary):
        self.dir = directory
        self.dir.mkdir(parents=True, exist_ok=True)
        self.peer_binary = peer_binary
        self.port = free_port()
        self.base = f"http://10.0.2.2:{self.port}"
        self.routes = {}
        self.seeders = []
        self.served = []
        self.server = None

    def add_route(self, path, data, kind="application/octet-stream"):
        self.routes[path] = (data, kind)

    def start(self):
        routes, served = self.routes, self.served

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self):
                self.serve(False)

            def do_HEAD(self):
                self.serve(True)

            def serve(self, head):
                path = urllib.parse.unquote(urllib.parse.urlsplit(self.path).path)
                if path not in routes:
                    self.send_error(404)
                    return
                data, kind = routes[path]
                start, end = 0, len(data) - 1
                requested = self.headers.get("Range")
                if requested:
                    match = re.fullmatch(r"bytes=(\d+)-(\d*)", requested)
                    if not match or int(match[1]) > end:
                        self.send_error(416)
                        return
                    start, end = int(match[1]), min(int(match[2]) if match[2] else end, end)
                self.send_response(206 if requested else 200)
                self.send_header("Content-Type", kind)
                self.send_header("Accept-Ranges", "bytes")
                self.send_header("Content-Length", str(end - start + 1))
                if requested:
                    self.send_header("Content-Range", f"bytes {start}-{end}/{len(data)}")
                self.end_headers()
                if not head:
                    self.wfile.write(data[start:end + 1])
                    served.append({"path": path, "bytes": end - start + 1})

            def log_message(self, *args):
                pass
        self.server = ThreadingHTTPServer(("127.0.0.1", self.port), Handler)
        threading.Thread(target=self.server.serve_forever, daemon=True).start()

    def seeder(self, size):
        if not self.peer_binary.is_file():
            raise Blocked(f"Owned peer seeder binary missing: {self.peer_binary.name}")
        name = f"owned-peer-{secrets.token_hex(6)}.bin"
        payload = self.dir / "peer" / secrets.token_hex(4) / name
        payload.parent.mkdir(parents=True)
        payload.write_bytes(os.urandom(size))
        port = free_port()
        process = subprocess.Popen([str(self.peer_binary), str(payload), str(port)], stdout=subprocess.PIPE,
                                   stderr=subprocess.PIPE, text=True)
        self.seeders.append(process)
        line = process.stdout.readline()
        ready = json.loads(line) if line.startswith("{") else {}
        if ready.get("event") != "seeder_ready":
            raise Blocked("Owned peer seeder did not become ready")
        uploads = []
        threading.Thread(target=lambda: [uploads.append(json.loads(l)) for l in process.stdout],
                         daemon=True).start()
        return {"process": process, "payload": payload, "sha256": hashlib.sha256(payload.read_bytes()).hexdigest(),
                "hash": ready["info_hash"], "magnet": ready["magnet"], "name": name, "size": size, "uploads": uploads}

    def stop(self):
        for process in self.seeders:
            with contextlib.suppress(ProcessLookupError):
                os.kill(process.pid, signal.SIGCONT)
            process.terminate()
            with contextlib.suppress(subprocess.TimeoutExpired):
                process.wait(10)
        if self.server:
            self.server.shutdown()


# ---------------------------------------------------------------- the run
class Run:
    def __init__(self, args):
        self.args = args
        self.sha = args.sha256
        self.short = args.source_sha[:7]
        self.out = ROOT / "build/qa" / f"run-{self.short}"
        self.shots = ROOT / "build/qa" / f"baseline-{self.short}"
        self.out.mkdir(parents=True, exist_ok=True)
        self.shots.mkdir(parents=True, exist_ok=True)
        self.d = Device(args.user, self.shots)
        self.fx = Fixtures(self.out / "fixtures", args.peer_fixture)
        self.results = []
        self.state = {"pids": [], "added": [], "media": [], "restore": []}
        self.log = open(self.out / "events.jsonl", "a", encoding="utf-8")

    def event(self, name, **fields):
        record = sanitized({"time": time.strftime("%Y-%m-%dT%H:%M:%S%z"), "event": name, **fields})
        self.log.write(json.dumps(record) + "\n")
        self.log.flush()
        print(json.dumps(record), flush=True)

    def step(self, ident, title, function, needs=(), emulator_only=True):
        if self.args.only and ident not in self.args.only and not ident.startswith("PRE"):
            return
        self.d.step = ident
        evidence, started = {}, time.monotonic()
        failed_needs = [r["id"] for r in self.results if r["id"] in needs and r["result"] != "PASS"]
        missing = [n for n in needs if n not in {r["id"] for r in self.results}]
        try:
            if failed_needs or missing:
                raise Blocked(f"prerequisite not passed: {', '.join(failed_needs + missing)}")
            if self.d.system_dialog():
                evidence["system_dialog_dismissed"] = self.d.dismiss_anr()
            function(evidence)
            result, detail = "PASS", None
        except Blocked as exc:
            result, detail = "BLOCKED", str(exc)
        except (Fail, AssertionError) as exc:
            result, detail = "FAIL", str(exc)
        except Exception as exc:  # A driver/environment error is not a product verdict.
            result, detail = "BLOCKED", f"driver error {type(exc).__name__}: {str(exc)[:300]}"
            evidence["trace"] = traceback.format_exc(limit=4)[-1200:]
            with contextlib.suppress(Exception):
                evidence["screen_on_error"] = self.d.screenshot(f"{ident.lower()}-error")
        record = sanitized({"id": ident, "title": title, "result": result, "detail": detail,
                            "emulator_only": emulator_only, "seconds": round(time.monotonic() - started),
                            "evidence": evidence,
                            "screens": [s["file"] for s in self.d.screens if s["step"] == ident]})
        self.results.append(record)
        self.event("step_result", id=ident, result=result, detail=detail)
        self.save()

    def save(self):
        report = {"apk_sha256": self.sha, "source_sha": self.args.source_sha, "avd": dev.AVD, "serial": dev.SERIAL,
                  "user": self.d.user, "results": self.results,
                  "pending": [{"id": k, "result": "PENDING", "reason": v} for k, v in PENDING.items()],
                  "screens": self.d.screens}
        (self.out / "results.json").write_text(json.dumps(sanitized(report), indent=2) + "\n")

    # ------------------------------------------------------------ engine helpers
    def wait_running(self, since, label, timeout=60):
        ready, events = engine_device.wait_event(since, lambda e: e.get("event") == "engine_api_ready",
                                                 f"{label} engine_api_ready", timeout=timeout,
                                                 fail=engine_device.failed)
        pid = None
        deadline = time.monotonic() + 15
        while time.monotonic() < deadline and not pid:
            pid = self.d.engine_pid()
            time.sleep(0.5)
        check(pid and str(ready.get("pid")) == pid, f"{label}: engine pid {pid} != ready pid {ready.get('pid')}")
        check(ready.get("engine_version") == EXPECTED_VERSION.removeprefix("v") and ready.get("api_version") == EXPECTED_API,
              f"{label}: identity {ready.get('engine_version')} / {ready.get('api_version')}")
        return {"pid": pid, "engine_version": ready["engine_version"], "api_version": ready["api_version"],
                "ready_ms": ready.get("elapsed_ms")}

    def ensure_running(self):
        if self.d.engine_pid():
            self.home()
            if self.d.find(text_of("open_settings")):
                return self.d.engine_pid()
        since = engine_device.device_epoch()
        if not self.d.pid():
            self.d.start_activity("-n", ACTIVITY)
        elif not self.d.engine_pid():
            self.d.start_activity("-n", ACTIVITY)
            node = self.d.find(text_of("engine_start"))
            if node:
                self.d.tap_node(node)
        else:
            self.d.start_activity("-n", ACTIVITY)
        if not self.d.engine_pid():
            self.wait_running(since, "ensure")
        self.home()
        self.d.wait(text_of("open_settings"), timeout=40)
        return self.d.engine_pid()

    def ui_stop(self, label):
        """Graceful in-app stop; returns native stop evidence."""
        since = engine_device.device_epoch()
        old = self.d.engine_pid()
        self.home()
        self.d.tap(text_of("engine_stop"))
        stopped, events = engine_device.wait_event(
            since, lambda e: e.get("event") == "engine_stopped" and e.get("component") == "native",
            f"{label} native stop", timeout=30, fail=engine_device.failed)
        deadline = time.monotonic() + 15
        while self.d.engine_pid() and time.monotonic() < deadline:
            time.sleep(0.5)
        self.d.wait(text_of("engine_stopped"), timeout=20)
        result = {"old_pid": old, "exit_code": stopped.get("exit_code"), "saved": stopped.get("saved"),
                  "process_exited": not self.d.engine_pid()}
        check(result["saved"] and result["exit_code"] == 0 and result["process_exited"],
              f"{label}: graceful stop evidence {result}")
        return result

    def ui_start(self, label):
        since = engine_device.device_epoch()
        self.d.tap(text_of("engine_start"))
        running = self.wait_running(since, label)
        self.d.wait(text_of("add_torrent"), timeout=40)
        return running

    def home(self):
        """Return to the Transfers (or Engine) root by pressing Back until a root control shows."""
        for _ in range(6):
            nodes = self.d.ui()
            # "Add torrent" is also the Add screen title, so Transfers needs its Settings button too.
            if (self.d.find(text_of("add_torrent"), nodes=nodes) and self.d.find(text_of("open_settings"), nodes=nodes)) \
                    or self.d.find(text_of("engine_start"), nodes=nodes):
                return
            if not nodes:
                self.d.start_activity("-n", ACTIVITY)
                continue
            self.d.back()
        self.d.start_activity("-n", ACTIVITY)

    def torrent(self, api, infohash):
        rows = api("torrents/info", {"hashes": infohash})
        return rows[0] if rows else None

    def wait_torrent(self, api, infohash, predicate, description, timeout=180):
        deadline = time.monotonic() + timeout
        last = None
        while time.monotonic() < deadline:
            last = self.torrent(api, infohash)
            if last and predicate(last):
                return last
            time.sleep(2)
        summary = {k: last.get(k) for k in ("state", "progress", "amount_left")} if last else None
        raise Fail(f"{description} not reached within {timeout}s (last {summary})")

    def device_sha256(self, path):
        internal = f"/data/user/{self.d.user}/{APP}/"
        if path.startswith(internal):
            out = self.d.run_as("sha256sum", path[len(internal):], check=False)
        else:
            # Emulator-only: run-as cannot enter another user's FUSE view, so read the backing file as root.
            backing = path.replace(f"/storage/emulated/{self.d.user}/", f"/data/media/{self.d.user}/", 1)
            out = self.d.shell("su", "0", "sha256sum", backing, check=False)
        return out.split()[0] if out and re.fullmatch(r"[0-9a-f]{64}", out.split()[0]) else None

    def relative_download(self, content_path):
        roots = (f"/data/user/{self.d.user}/{APP}/", f"/storage/emulated/{self.d.user}/Android/data/{APP}/")
        check(content_path.startswith(roots), "Unexpected content path outside the app sandbox")
        return content_path

    def open_details(self, name):
        self.home()
        # A row added above the first visible row keeps the lazy list anchored below it; scroll up first.
        node = None
        for toward_top in (True,) * 4 + (False,) * 8:
            node = self.d.find(None, contains=name)
            if node is not None:
                break
            self.d.list_swipe(toward_top)
        check(node is not None, f"Transfers row not found: {name}")
        self.d.tap_node(node)
        self.d.wait(text_of("tab_general"), timeout=20)

    def open_add_empty(self):
        """Open Add with an empty chooser; a leftover input (kept after system Back) is cleared with Cancel."""
        for _ in range(2):
            self.home()
            self.d.tap(text_of("add_torrent"))
            with contextlib.suppress(Fail):
                return self.d.wait(text_of("add_choose"), timeout=5)
            self.d.tap(text_of("add_cancel"), last=True)
        return self.d.wait(text_of("add_choose"), timeout=10)

    def add_via_picker(self, display_name, uri_note):
        """Add torrent → Choose .torrent file → system picker → Downloads → file."""
        self.open_add_empty()
        self.d.tap(text_of("add_choose"))
        deadline = time.monotonic() + 20
        while time.monotonic() < deadline:
            nodes = self.d.ui(DOCUMENTS)
            if nodes:
                break
            time.sleep(1)
        else:
            raise Blocked("System document picker did not open")
        node = self.d.find(display_name, packages=DOCUMENTS)
        if node is None:
            roots = self.d.find(None, desc="Show roots", packages=DOCUMENTS)
            if roots:
                self.d.tap_node(roots)
                time.sleep(1)
                self.d.tap(text_of("picker_downloads"), packages=DOCUMENTS, last=False)
            node = self.d.wait(display_name, packages=DOCUMENTS, timeout=20)
        self.d.screenshot(f"picker-{uri_note}")
        self.d.tap_node(node)
        time.sleep(1.5)

    def confirm_add(self):
        """Tap Add once it is enabled, choosing the default save path chip if needed."""
        for _ in range(12):
            nodes = self.d.ui()
            add = [n for n in nodes if n.get("text") == text_of("add_confirm")]
            if add and add[-1]["effective_enabled"]:
                self.d.tap_node(add[-1])
                return
            if not add:
                self.d.shell("input", "swipe", 550, 1500, 550, 700, 300)
            else:
                chip = self.d.find(f"/data/user/{self.d.user}/{APP}/files/downloads", nodes=nodes)
                if chip:
                    self.d.tap_node(chip)
            time.sleep(1)
        raise Fail("Add button never became enabled")

    def after_add(self, name):
        """Successful add navigates to Details once the row exists."""
        deadline = time.monotonic() + 30
        while time.monotonic() < deadline:
            nodes = self.d.ui()
            if self.d.find(text_of("tab_general"), nodes=nodes):
                return "details"
            show = self.d.find(text_of("add_show_transfers"), nodes=nodes)
            if show:
                self.d.tap_node(show)
                return "show_transfers"
            time.sleep(1)
        raise Fail(f"After Add, neither Details nor the result card appeared for {name}")

    # ------------------------------------------------------------ steps
    def preflight(self, ev):
        apk = self.args.apk
        check(dev.digest(apk) == self.sha, "Host APK SHA-256 mismatch")
        stage = json.loads((self.args.engine_stage / "stage.json").read_text())["libraries"]
        with zipfile.ZipFile(apk) as bundle:
            for name, info in stage.items():
                check(hashlib.sha256(bundle.read(f"lib/arm64-v8a/{name}")).hexdigest() == info["sha256"],
                      f"APK library {name} differs from the staged engine")
        ev["stage_libraries_matched"] = sorted(stage)
        check(dev.AVD in dev.adb("emu", "avd", "name").splitlines(), "Not the named AVD")
        ev["api"] = self.d.shell("getprop", "ro.build.version.sdk")
        ev["abi"] = self.d.shell("getprop", "ro.product.cpu.abi")
        ev["page_size"] = self.d.shell("getconf", "PAGE_SIZE")
        check((ev["api"], ev["abi"], ev["page_size"]) == ("35", "arm64-v8a", "4096"), "Unexpected AVD shape")
        ev["current_user"] = self.d.shell("am", "get-current-user")
        if ev["current_user"] != self.d.user:
            raise Blocked(f"Switch the AVD to test user {self.d.user} first (current {ev['current_user']})")
        ev["budget_override_unset"] = self.d.shell("device_config", "get", "activity_manager",
                                                   "data_sync_fgs_timeout_duration") == "null"
        check(ev["budget_override_unset"], "dataSync timeout override must be unset")
        path = self.d.shell("pm", "path", "--user", self.d.user, APP).removeprefix("package:")
        ev["installed_sha256"] = self.d.shell("sha256sum", path).split()[0]
        check(ev["installed_sha256"] == self.sha, "Installed APK for the test user differs from --apk")
        ev["foreign_engines"] = self.d.foreign_engines()
        busy = engine_device.instrumentation_busy(self.d.shell("dumpsys", "activity", "processes"),
                                                  engine_device.host_commands())
        check(not busy, f"AVD busy: {busy}")
        timeout = self.d.shell("settings", "--user", self.d.user, "get", "system", "screen_off_timeout")
        self.state["restore"].append(("system", "screen_off_timeout", timeout))
        self.d.shell("settings", "--user", self.d.user, "put", "system", "screen_off_timeout", "1800000")
        self.d.shell("input", "keyevent", "KEYCODE_WAKEUP")
        self.d.shell("wm", "dismiss-keyguard")
        ev["settled"] = engine_device.wait_settled(120)
        self.fx.start()
        ev["fixture_server"] = f"127.0.0.1:{self.fx.port} (emulator 10.0.2.2)"

    def a01(self, ev):
        """Cold start twice from a force-stopped app: RUNNING with expected identity and distinct PIDs."""
        cycles = []
        for n in (1, 2):
            if self.d.engine_pid():
                self.ui_stop(f"A01 pre-cycle {n}")
            self.d.shell("am", "force-stop", "--user", self.d.user, APP)
            time.sleep(1)
            check(not self.d.pid() and not self.d.engine_pid(), "App still alive after force-stop")
            since = engine_device.device_epoch()
            self.d.start_activity("-n", ACTIVITY)
            running = self.wait_running(since, f"A01 cold start {n}")
            self.d.wait(text_of("add_torrent"), timeout=40)
            running["app_pid"] = self.d.pid()
            cycles.append(running)
            if n == 1:
                with contextlib.suppress(Fail):
                    self.d.wait(text_of("empty"), timeout=10)
                self.d.screenshot("transfers-empty-running")
                self.d.tap(text_of("engine_title"), last=True)
                self.d.wait(text_of("engine_running"))
                self.d.screenshot("engine-status-running")
                self.d.tap(text_of("back"))
        ev["cycles"] = cycles
        pids = [c["pid"] for c in cycles]
        check(len(set(pids)) == len(pids), f"Engine PIDs not distinct: {pids}")
        self.state["pids"] += pids

    def a02(self, ev):
        """In-app graceful stop and start twice; saved stop, exit 0, distinct PIDs, no duplicate engine."""
        self.ensure_running()
        cycles = []
        for n in (1, 2):
            stop = self.ui_stop(f"A02 stop {n}")
            if n == 1:
                self.d.screenshot("engine-stopped")
            start = self.ui_start(f"A02 start {n}")
            check(len(self.d.shell("pidof", f"{APP}:engine").split()) == 1 + len(self.d.foreign_engines()),
                  "Duplicate engine process for the test user")
            cycles.append({"stop": stop, "start": start})
        ev["cycles"] = cycles
        pids = self.state["pids"] + [c["start"]["pid"] for c in cycles]
        check(len(set(pids)) == len(pids), f"Engine PIDs repeated: {pids}")
        self.state["pids"] = pids
        ev["all_pids_distinct"] = pids

    def a15(self, ev):
        """Loopback-only listener, authenticated API works, foreign Host/origin/no-key/wrong-login refused."""
        self.ensure_running()
        config = self.d.config()
        problems = engine_device.config_problems(config)
        check(not problems, f"WebUI config problems: {problems}")
        port = int(config["Port"])
        listening = engine_device.listeners(port)
        ev["listeners"] = listening
        check(listening and all(a in ("0100007F", "0000000000000000FFFF00000100007F") for a in listening),
              f"Non-loopback listener: {listening}")
        with self.d.api() as api:
            ev["authenticated_version"] = api("app/version")
            ev["authenticated_webapi"] = api("app/webapiVersion")
        check(ev["authenticated_version"] == EXPECTED_VERSION, "Authenticated loopback call failed")
        probes, problems = engine_device.protection_probes(port)
        ev["refused_probes"] = probes
        check(not problems, f"Protection probes: {problems}")
        out = self.d.shell("sh", "-c", f"ip -4 addr show eth0 2>/dev/null || ip -4 addr show wlan0", check=False)
        address = re.search(r"inet (\d+\.\d+\.\d+\.\d+)", out or "")
        if address:
            probe = self.d.shell("sh", "-c", f"toybox nc -w 2 {address[1]} {port} </dev/null && echo open || echo refused",
                                 check=False)
            ev["non_loopback_connect"] = {"address": "emulator interface", "result": probe.strip()}
            check("refused" in probe, "Engine port reachable on a non-loopback interface")

    def isolate(self, ev):
        """Fixture isolation: disable DHT/PeX/LSD (API) and the managed tracker overlay (UI); restored at the end."""
        self.ensure_running()
        with self.d.api() as api:
            prefs = api("app/preferences")
            saved = self.originals("prefs", {k: prefs[k] for k in ("dht", "pex", "lsd")})
            self.state["prefs"] = saved
            api("app/setPreferences", fields={"json": json.dumps({k: False for k in saved})})
        ev["discovery_before"] = saved
        overlay = self.d.run_as("cat", "no_backup/managed-trackers.json", check=False)
        applied = json.loads(overlay).get("apply", True) if overlay.startswith("{") else True
        self.state["overlay"] = self.originals("overlay", applied)
        ev["overlay_before"] = self.state["overlay"]
        if applied:
            self.toggle_overlay(False)
        ev["overlay_now"] = False
        default = self.d.shell("dumpsys", "connectivity")
        line = next((l for l in default.splitlines() if "NetworkAgentInfo" in l and "CONNECTED" in l), "")
        ev["default_transport"] = "cellular" if "Transports: CELLULAR" in line else "wifi" if "Transports: WIFI" in line \
            else "unknown"
        choices = self.originals("network", self.network_choices())
        self.state["network"] = choices
        ev["network_choices_before"] = choices
        if ev["default_transport"] == "cellular" and not (choices["cellular"] and choices["metered"]):
            # The emulator's only connected network is metered cellular; the default policy holds transfers.
            self.set_network({"cellular": True, "metered": True})
        ev["network_choices_now"] = self.network_choices()

    def originals(self, key, current):
        """Keep the first observed value across interrupted or --only runs until CLEAN restores it."""
        path = self.out / "restore.json"
        saved = json.loads(path.read_text()) if path.is_file() else {}
        saved.setdefault(key, current)
        path.write_text(json.dumps(saved, indent=1))
        return saved[key]

    def track(self, kind, value):
        """Record run-created torrents/media so CLEAN in a later run can still remove them."""
        self.state[kind].append(value)
        path = self.out / "restore.json"
        saved = json.loads(path.read_text()) if path.is_file() else {}
        saved[kind] = sorted(set(saved.get(kind, [])) | {value})
        path.write_text(json.dumps(saved, indent=1))
        return value

    def network_choices(self):
        raw = self.d.run_as("cat", "files/network-policy.json", check=False)
        saved = json.loads(raw) if raw.startswith("{") else {}
        return {"wifi": saved.get("wifi", True), "cellular": saved.get("cellular", False),
                "metered": saved.get("metered", False)}

    def set_network(self, want):
        self.home()
        self.d.tap(text_of("open_settings"))
        self.d.wait(text_of("settings_save"), timeout=30)
        for key in ("cellular", "metered"):
            if self.network_choices()[key] == want[key]:
                continue
            node = self.d.scroll_to(text_of(f"settings_{key}"), attempts=12)
            self.d.screenshot(f"settings-network-{key}-{'off' if want[key] else 'on'}")
            self.d.tap_node(node)
            deadline = time.monotonic() + 15
            while self.network_choices()[key] != want[key]:
                if time.monotonic() > deadline:
                    raise Fail(f"Transfer network choice {key} did not become {want[key]}")
                time.sleep(1)
        self.home()

    def toggle_overlay(self, want):
        self.home()
        self.d.tap(text_of("open_settings"))
        self.d.wait(text_of("settings_save"), timeout=30)
        node = self.d.scroll_to(text_of("settings_overlay"), attempts=12)
        self.d.screenshot(f"settings-trackers-overlay-{'on' if not want else 'off'}")
        self.d.tap_node(node)
        deadline = time.monotonic() + 15
        while time.monotonic() < deadline:
            raw = self.d.run_as("cat", "no_backup/managed-trackers.json", check=False)
            # Defaults are omitted on disk: {} means apply=true.
            if raw.startswith("{") and json.loads(raw).get("apply", True) is want:
                break
            time.sleep(1)
        else:
            raise Fail(f"Managed tracker overlay did not become {want}")
        self.home()

    def settings_change(self, ev):
        """One reversible engine setting through the UI (anonymous mode), verified and restored via the API."""
        self.ensure_running()
        with self.d.api() as api:
            original = api("app/preferences")["anonymous_mode"]
        ev["original"] = original
        self.home()
        self.d.tap(text_of("open_settings"))
        self.d.wait(text_of("settings_save"), timeout=30)
        self.d.screenshot("settings-top")
        for index in range(1, 9):
            self.d.shell("input", "swipe", 550, 1500, 550, 800, 400)
            time.sleep(0.8)
            self.d.screenshot(f"settings-scroll-{index}")
            if self.d.find(text_of("settings_anonymous")):
                break
        for value in (not original, original):
            node = self.d.scroll_to(text_of("settings_anonymous"), attempts=6)
            self.d.tap_node(node)
            node = self.d.scroll_to(text_of("settings_save"), attempts=10, up=True)
            self.d.tap_node(node)
            self.d.wait(text_of("settings_saved"), timeout=20)
            self.d.screenshot(f"settings-saved-anonymous-{str(value).lower()}")
            with self.d.api() as api:
                now = api("app/preferences")["anonymous_mode"]
            ev[f"after_{'change' if value != original else 'restore'}"] = now
            check(now == value, f"anonymous_mode is {now}, expected {value}")
        self.home()

    def a03_a04_peer(self, ev):
        """Owned peer magnet by VIEW intent: pending metadata visible, preview, explicit Add, checksum match."""
        self.ensure_running()
        seeder = self.fx.seeder(4 * 1024 * 1024)
        self.state["peer"] = seeder
        ev["fixture"] = {"bytes": seeder["size"], "sha256": seeder["sha256"], "transport": "owned loopback peer"}
        self.d.start_activity("-a", "android.intent.action.VIEW", "-d", seeder["magnet"], "-n", ACTIVITY)
        self.d.wait(text_of("add_external"), timeout=20)
        self.d.screenshot("add-magnet-external")
        self.d.tap(text_of("add_fetch"))
        with contextlib.suppress(Fail):
            self.d.wait(text_of("add_pending"), timeout=5)
            ev["pending_metadata_visible"] = True
            self.d.screenshot("add-magnet-pending-metadata")
        self.d.wait(seeder["name"], timeout=60)
        self.d.screenshot("add-magnet-preview-ready")
        with self.d.api() as api:
            check(self.torrent(api, seeder["hash"]) is None, "Torrent was added before explicit confirmation")
        self.confirm_add()
        ev["after_add"] = self.after_add(seeder["name"])
        self.track("added", seeder["hash"])
        self.d.screenshot("details-general-downloading")
        with self.d.api() as api:
            done = self.wait_torrent(api, seeder["hash"], lambda t: t["progress"] == 1, "peer download complete",
                                     timeout=240)
            pieces = api("torrents/pieceStates", {"hash": seeder["hash"]})
        ev["pieces_verified"] = len(pieces)
        check(pieces and all(p == 2 for p in pieces), "Not all pieces verified")
        digest = self.device_sha256(self.relative_download(done["content_path"]))
        ev["device_sha256"] = digest
        check(digest == seeder["sha256"], "Device file checksum differs from the owned fixture")
        ev["seeder_uploaded"] = max([u.get("payload_bytes", 0) for u in seeder["uploads"]] + [0])
        self.d.screenshot("details-general-complete")
        for tab in ("tab_files", "tab_trackers", "tab_peers"):
            self.d.tap(text_of(tab), last=True)
            time.sleep(1.5)
            self.d.screenshot(f"details-{tab.removeprefix('tab_')}")
        self.d.tap(text_of("tab_general"), last=True)
        self.home()
        self.d.screenshot("transfers-one-complete")

    def a04_webseed(self, ev):
        """Owned web-seed .torrent through the system picker; checksum match."""
        self.ensure_running()
        data = os.urandom(2 * 1024 * 1024)
        name = f"q1-webseed-{secrets.token_hex(4)}.bin"
        infohash, metainfo = make_torrent(name, data, self.fx.base)
        self.fx.add_route(f"/{name}", data)
        uri = self.d.media_insert(f"{name}.torrent", metainfo)
        self.track("media", uri)
        ev["fixture"] = {"bytes": len(data), "sha256": hashlib.sha256(data).hexdigest(), "transport": "owned web seed"}
        self.add_via_picker(f"{name}.torrent", "webseed")
        self.d.wait(name, timeout=30)
        self.d.screenshot("add-file-preview-webseed")
        self.confirm_add()
        ev["after_add"] = self.after_add(name)
        self.track("added", infohash)
        with self.d.api() as api:
            done = self.wait_torrent(api, infohash, lambda t: t["progress"] == 1, "web-seed download complete")
            ev["webseeds"] = len(api("torrents/webseeds", {"hash": infohash}))
        ev["device_sha256"] = self.device_sha256(self.relative_download(done["content_path"]))
        check(ev["device_sha256"] == ev["fixture"]["sha256"], "Web-seed file checksum differs")
        ev["served_bytes"] = sum(s["bytes"] for s in self.fx.served if s["path"] == f"/{name}")
        self.d.screenshot("details-webseed-complete")

    def a06(self, ev):
        """Multi-file priorities at Add (Skip/High) and in Details (Maximum); skipped file not downloaded."""
        self.ensure_running()
        tag = secrets.token_hex(3)
        name = f"q1-multi-{tag}"
        files = [("alpha.bin", os.urandom(32 * PIECE)), ("beta.bin", os.urandom(16 * PIECE)),
                 ("gamma.bin", os.urandom(24 * PIECE))]
        infohash, metainfo = make_torrent(name, files, self.fx.base)
        for rel, content in files:
            self.fx.add_route(f"/{name}/{rel}", content)
        uri = self.d.media_insert(f"{name}.torrent", metainfo)
        self.track("media", uri)
        self.add_via_picker(f"{name}.torrent", "multifile")
        self.d.wait("beta.bin", timeout=30)

        def chip(file_name, label):
            nodes = self.d.ui()
            row = self.d.find(file_name, nodes=nodes)
            check(row, f"{file_name} row missing")
            row_bottom = self.d.bounds(row["bounds"])[3]
            chips = [n for n in nodes if n.get("text") == label and self.d.bounds(n["bounds"])[1] >= row_bottom]
            check(chips, f"{label} chip for {file_name} missing")
            return min(chips, key=lambda n: self.d.bounds(n["bounds"])[1])
        self.d.screenshot("add-multifile-default")
        self.d.tap_node(chip("beta.bin", text_of("add_skip")))
        time.sleep(0.8)
        self.d.tap_node(chip("gamma.bin", text_of("add_high")))
        time.sleep(0.8)
        self.d.screenshot("add-multifile-priorities")
        self.confirm_add()
        ev["after_add"] = self.after_add(name)
        self.track("added", infohash)
        with self.d.api() as api:
            deadline = time.monotonic() + 30
            while time.monotonic() < deadline and not api("torrents/files", {"hash": infohash}):
                time.sleep(1)
            at_add = {f["name"].split("/")[-1]: f["priority"] for f in api("torrents/files", {"hash": infohash})}
        ev["priorities_after_add"] = at_add
        check(at_add == {"alpha.bin": 1, "beta.bin": 0, "gamma.bin": 6}, f"Add-time priorities {at_add}")
        if not self.d.find(text_of("tab_files")):
            self.open_details(name)
        self.d.tap(text_of("tab_files"), last=True)
        time.sleep(1.5)
        self.d.screenshot("details-files-priorities")
        node = self.d.wait(text_of("file_priority"), timeout=15)
        self.d.tap_node(node)
        self.d.screenshot("details-file-priority-menu")
        self.d.tap(text_of("priority_maximum"))
        with self.d.api() as api:
            deadline = time.monotonic() + 15
            while time.monotonic() < deadline:
                now = {f["name"].split("/")[-1]: f["priority"] for f in api("torrents/files", {"hash": infohash})}
                if now.get("alpha.bin") == 7:
                    break
                time.sleep(1)
            ev["priorities_after_details"] = now
            check(now == {"alpha.bin": 7, "beta.bin": 0, "gamma.bin": 6}, f"Details priority change {now}")
            self.wait_torrent(api, infohash, lambda t: t["amount_left"] == 0, "wanted files complete")
            listing = {f["name"].split("/")[-1]: f for f in api("torrents/files", {"hash": infohash})}
            root = self.torrent(api, infohash)["save_path"]
        self.d.screenshot("details-files-complete")
        base = self.relative_download(root.rstrip("/") + "/" + name)
        sums = {rel: self.device_sha256(f"{base}/{rel}") for rel, _ in files}
        expected = {rel: hashlib.sha256(c).hexdigest() for rel, c in files}
        ev["checksums_match"] = {rel: sums[rel] == expected[rel] for rel in sums}
        ev["skipped_progress"] = listing["beta.bin"]["progress"]
        check(sums["alpha.bin"] == expected["alpha.bin"] and sums["gamma.bin"] == expected["gamma.bin"],
              "Wanted file checksum mismatch")
        check(listing["beta.bin"]["progress"] == 0 and sums["beta.bin"] != expected["beta.bin"],
              "Skipped file was downloaded")

    def a07(self, ev):
        """Pause (Details Stop), graceful engine restart keeps partial data, resume to completion, recheck."""
        self.ensure_running()
        seeder = self.fx.seeder(8 * 1024 * 1024)
        ev["fixture"] = {"bytes": seeder["size"], "sha256": seeder["sha256"]}
        with self.d.api() as api:
            api("torrents/add", fields={"urls": seeder["magnet"]})
            self.track("added", seeder["hash"])
            partial = self.wait_torrent(api, seeder["hash"], lambda t: 0.15 <= t["progress"] < 0.7,
                                        "partial progress", timeout=150)
        # Hold the only peer so the torrent stays partial while the UI navigates; released before resume.
        os.kill(seeder["process"].pid, signal.SIGSTOP)
        ev["partial_progress"] = partial["progress"]
        ev["add_path"] = "API torrents/add (UI add is covered by A03)"
        try:
            self.home()
            time.sleep(2)
            ev["new_row_visible_without_scroll"] = self.d.find(None, contains=seeder["name"]) is not None
            if not ev["new_row_visible_without_scroll"]:
                self.d.screenshot("transfers-newest-row-above-viewport")
            self.open_details(seeder["name"])
        except Fail:
            os.kill(seeder["process"].pid, signal.SIGCONT)
            raise
        self.d.screenshot("details-downloading-partial")
        self.d.tap(text_of("action_stop"), last=True)
        with self.d.api() as api:
            paused = self.wait_torrent(api, seeder["hash"], lambda t: t["state"] in ("stoppedDL", "pausedDL"),
                                       "paused state", timeout=30)
            time.sleep(3)
            still = self.torrent(api, seeder["hash"])
        ev["paused"] = {"state": paused["state"], "progress": paused["progress"]}
        check(still["progress"] == paused["progress"], "Progress changed while paused")
        self.d.screenshot("details-paused")
        try:
            ev["stop"] = self.ui_stop("A07 restart")
            ev["start"] = self.ui_start("A07 restart")
            self.state["pids"].append(ev["start"]["pid"])
            with self.d.api() as api:
                after = self.wait_torrent(api, seeder["hash"], lambda t: t["state"] != "checkingResumeData",
                                          "resume data loaded", timeout=60)
            ev["after_restart"] = {"state": after["state"], "progress": after["progress"]}
            check(after["state"] in ("stoppedDL", "pausedDL"), f"Paused state not restored: {after['state']}")
            check(after["progress"] >= paused["progress"] * 0.99, "Verified progress lost across restart")
            self.open_details(seeder["name"])
            self.d.screenshot("details-paused-after-restart")
        finally:
            os.kill(seeder["process"].pid, signal.SIGCONT)
        self.d.tap(text_of("action_start"), last=True)
        with self.d.api() as api:
            # The magnet's x.pe hint is not persisted and discovery is isolated, so re-introduce the owned peer.
            peer = urllib.parse.parse_qs(urllib.parse.urlparse(seeder["magnet"]).query)["x.pe"][0]
            api("torrents/addPeers", fields={"hashes": seeder["hash"], "peers": peer})
            ev["peer_reintroduced_after_restart"] = True
            done = self.wait_torrent(api, seeder["hash"], lambda t: t["progress"] == 1, "resumed download complete",
                                     timeout=240)
        self.d.screenshot("details-resumed-complete")
        self.d.tap(text_of("action_recheck"), last=True)
        self.d.wait(contains="Recheck this torrent", timeout=10)
        self.d.screenshot("details-recheck-dialog")
        self.d.tap(text_of("action_recheck"), last=True)
        with self.d.api() as api:
            with contextlib.suppress(Fail):
                self.wait_torrent(api, seeder["hash"], lambda t: t["state"].startswith("checking"), "checking", 15)
                ev["checking_observed"] = True
            rechecked = self.wait_torrent(api, seeder["hash"], lambda t: not t["state"].startswith("checking")
                                          and t["progress"] == 1, "recheck complete", timeout=120)
            pieces = api("torrents/pieceStates", {"hash": seeder["hash"]})
        ev["after_recheck"] = {"state": rechecked["state"], "pieces": len(pieces)}
        check(all(p == 2 for p in pieces), "Recheck left unverified pieces")
        ev["device_sha256"] = self.device_sha256(self.relative_download(done["content_path"]))
        check(ev["device_sha256"] == seeder["sha256"], "Checksum mismatch after recheck")
        self.d.screenshot("details-after-recheck")
        self.home()

    def a08(self, ev):
        """Malformed magnet, corrupt and oversize .torrent, non-torrent URLs: recoverable, engine survives."""
        pid = self.ensure_running()
        cases = {}

        def engine_alive():
            return self.d.engine_pid() == pid

        def case(name, function):
            try:
                cases[name] = {"result": "PASS", **(function() or {})}
            except (Fail, Blocked, AssertionError) as exc:
                cases[name] = {"result": "FAIL" if isinstance(exc, (Fail, AssertionError)) else "BLOCKED",
                               "detail": str(exc)}
            cases[name]["engine_same_pid"] = engine_alive()
            with contextlib.suppress(Exception):
                self.home()
                if not self.d.find(text_of("add_torrent")):
                    self.d.start_activity("-n", ACTIVITY)

        def magnet():
            self.d.start_activity("-a", "android.intent.action.VIEW", "-d", "magnet:?xt=urn:btih:ZZZZ-not-a-hash",
                                  "-n", ACTIVITY)
            self.d.wait(text_of("reject_magnet"), timeout=15)
            self.d.screenshot("add-rejected-malformed-magnet")
            self.d.tap(text_of("add_cancel"), last=True)

        def corrupt():
            data = b"d8:announce" + os.urandom(2048)
            name = f"q1-corrupt-{secrets.token_hex(3)}.torrent"
            self.track("media", self.d.media_insert(name, data))
            self.add_via_picker(name, "corrupt")
            self.d.wait(text_of("preview_rejected"), timeout=30)
            add = [n for n in self.d.ui() if n.get("text") == text_of("add_confirm")]
            self.d.screenshot("add-rejected-corrupt-file")
            # Leave with system Back, then reopen: records whether the rejected input survives (Cancel clears it).
            self.home()
            self.d.tap(text_of("add_torrent"))
            time.sleep(1.5)
            stale = self.d.find(None, contains=name) is not None
            if stale:
                self.d.screenshot("add-reopened-stale-rejected-file")
            self.d.tap(text_of("add_cancel"), last=True) if self.d.find(text_of("add_cancel")) else self.d.back()
            self.home()
            return {"add_enabled": bool(add and add[-1]["effective_enabled"]), "stale_input_after_back": stale}

        def oversize():
            data = b"d4:info" + os.urandom(10 * 1024 * 1024 + 1)
            name = f"q1-oversize-{secrets.token_hex(3)}.torrent"
            self.track("media", self.d.media_insert(name, data))
            self.add_via_picker(name, "oversize")
            self.d.wait(text_of("reject_large"), timeout=30)
            self.d.screenshot("add-rejected-oversize-file")
            self.d.tap(text_of("add_cancel"), last=True)

        def http_url():
            self.fx.add_route("/page.html", b"<html><body>owned non-torrent page</body></html>", "text/html")
            self.open_add_empty()
            self.d.screenshot("add-empty-chooser")
            field = self.d.wait(text_of("add_paste_label"))
            self.d.tap_node(field)
            self.d.shell("input", "text", f"{self.fx.base}/page.html")
            self.d.back() if self.d.find(None, packages=("com.google.android.inputmethod.latin",)) else None
            self.d.tap(text_of("add_paste_use"))
            self.d.wait(text_of("reject_url"), timeout=15)
            self.d.screenshot("add-rejected-http-url")
            self.d.tap(text_of("add_cancel"), last=True)

        def engine_html():
            with self.d.api() as api:
                before = {t["hash"] for t in api("torrents/info")}
                try:
                    status = api("torrents/fetchMetadata", fields={"source": f"{self.fx.base}/page.html"}, raw=True)[0]
                except urllib.error.HTTPError as error:
                    status = error.code
                time.sleep(3)
                after = {t["hash"] for t in api("torrents/info")}
            check(status != 200, "Engine accepted a non-torrent page as metadata")
            check(before == after, "A non-torrent URL produced a torrent row")
            return {"fetchMetadata_status": status, "rows_unchanged": True}
        case("malformed_magnet", magnet)
        case("corrupt_torrent_file", corrupt)
        case("oversize_torrent_file", oversize)
        case("http_non_torrent_url_ui", http_url)
        case("non_torrent_url_engine", engine_html)
        ev["cases"] = cases
        bad = {k: v for k, v in cases.items() if v["result"] != "PASS" or not v["engine_same_pid"]}
        check(not bad, f"Cases not passing or engine restarted: {sorted(bad)}")

    def a14(self, ev):
        """Rotation, background and return keep the same engine session and visible rows."""
        pid = self.ensure_running()
        self.home()
        rotation = {k: self.d.shell("settings", "--user", self.d.user, "get", "system", k)
                    for k in ("accelerometer_rotation", "user_rotation")}
        ev["original_rotation"] = rotation
        since = engine_device.device_epoch()
        try:
            self.d.shell("settings", "--user", self.d.user, "put", "system", "accelerometer_rotation", "0")
            self.d.shell("settings", "--user", self.d.user, "put", "system", "user_rotation", "1")
            time.sleep(3)
            self.d.wait(text_of("add_torrent"), timeout=20)
            self.d.screenshot("transfers-landscape")
            self.d.tap(text_of("open_settings"))
            time.sleep(2)
            self.d.screenshot("settings-landscape")
            self.d.back()
        finally:
            for key, value in rotation.items():
                if value == "null":
                    self.d.shell("settings", "--user", self.d.user, "delete", "system", key, check=False)
                else:
                    self.d.shell("settings", "--user", self.d.user, "put", "system", key, value)
        time.sleep(3)
        restored = {k: self.d.shell("settings", "--user", self.d.user, "get", "system", k) for k in rotation}
        check(restored == rotation, f"Rotation settings not restored: {restored}")
        out = self.d.adb("logcat", "-d", "-v", "epoch", "-s", "QbtTooling:I", timeout=60)
        ev["activity_recreated"] = any("recreated" in l and float(l.split()[0]) >= since
                                       for l in out.splitlines() if re.match(r"\s*\d+\.\d+", l))
        check(self.d.engine_pid() == pid, "Engine PID changed across rotation")
        self.d.shell("input", "keyevent", "KEYCODE_HOME")
        time.sleep(8)
        ev["background_engine_pid_same"] = self.d.engine_pid() == pid
        check(ev["background_engine_pid_same"], "Engine PID changed while backgrounded")
        self.d.start_activity("-n", ACTIVITY)
        self.d.wait(text_of("add_torrent"), timeout=20)
        self.d.screenshot("transfers-after-return")
        check(self.d.engine_pid() == pid and self.d.find(contains="owned-peer-") is not None,
              "Rows or engine session lost after return")
        ev["engine_pid"] = pid

    def search(self, ev):
        """Temporary owned provider: Search → result → Add confirmation (cancelled), provider removed."""
        self.ensure_running()
        provider = f"q1owned{secrets.token_hex(3)}"
        label = "Q1 owned fixture provider"
        result_name = f"q1-search-result-{secrets.token_hex(3)}"
        magnet = f"magnet:?xt=urn:btih:{secrets.token_hex(20)}&dn={result_name}"
        source = f"""# VERSION: 1.0
from novaprinter import prettyPrinter
class {provider}:
    url = 'http://127.0.0.1'
    name = {label!r}
    supported_categories = {{'all': 'All'}}
    def search(self, what, cat='all'):
        prettyPrinter(dict(link={magnet!r}, name={result_name!r}, size=65536, seeds=1, leech=0,
                           engine_url=self.url))
"""
        destination = f"/data/user/{self.d.user}/{APP}/cache/{provider}.py"
        command = shlex.join(["run-as", APP, "--user", self.d.user, "sh", "-c", 'cat > "$1"', "sh", destination])
        subprocess.run([dev.ADB, "-s", dev.SERIAL, "shell", command], input=source.encode(), check=True)
        try:
            with self.d.api() as api:
                api("search/installPlugin", fields={"sources": destination})
                api("search/enablePlugin", fields={"names": provider, "enable": "true"})
                plugins = api("search/plugins")
            check(any(p["name"] == provider and p["enabled"] for p in plugins), "Temporary provider not enabled")
            ev["enabled_providers"] = len([p for p in plugins if p["enabled"]])
            self.home()
            self.d.tap(text_of("open_search"))
            self.d.wait(text_of("search_run"), last=True)
            self.d.screenshot("search-empty")
            self.d.tap(text_of("plugins"))
            time.sleep(2)
            self.d.screenshot("plugins")
            self.d.back()
            if self.d.find(text_of("search_all")):
                self.d.tap(text_of("search_all"))
                self.d.tap(label)
            field = [n for n in self.d.ui() if n.get("class") == "android.widget.EditText"]
            check(field, "Search query field missing")
            self.d.tap_node(field[0])
            self.d.shell("input", "text", "owned")
            self.d.back()
            run = [n for n in self.d.ui() if n.get("text") == text_of("search_run")]
            self.d.tap_node(run[-1])
            self.d.wait(result_name, timeout=45)
            self.d.screenshot("search-results")
            self.d.tap(result_name)
            self.d.wait(text_of("add_fetch"), timeout=20)
            ev["add_confirmation_source"] = bool(self.d.find(contains=result_name))
            self.d.screenshot("add-from-search")
            with self.d.api() as api:
                check(not [t for t in api("torrents/info") if t["name"] == result_name],
                      "Search result was added without confirmation")
            self.d.tap(text_of("add_cancel"), last=True)
        finally:
            with contextlib.suppress(Exception):
                with self.d.api() as api:
                    api("search/uninstallPlugin", fields={"names": provider})
                    ev["provider_removed"] = provider not in {p["name"] for p in api("search/plugins")}
            self.d.run_as("rm", "-f", destination, check=False)
        check(ev.get("provider_removed"), "Temporary provider still installed")
        self.home()

    def log_ui(self, ev):
        """Log screen and the UI Copy action (toast). Clipboard content is checked by LOG-REDACT."""
        self.ensure_running()
        self.home()
        self.d.tap(text_of("open_log"))
        self.d.wait(text_of("log_copy"), timeout=20)
        time.sleep(2)
        self.d.screenshot("log-engine")
        self.d.tap(text_of("log_copy"))
        time.sleep(0.5)
        self.d.screenshot("log-copied-toast")
        self.home()
        self.d.tap(text_of("engine_title"), last=True)
        self.d.tap(text_of("self_check"))
        self.d.wait(text_of("self_check_passed"), timeout=15)
        self.d.screenshot("self-check-passed")
        self.d.tap(text_of("back"))

    def log_redaction(self, ev):
        """LiveSettingsLogTest: settings change/restore, live log delta, redacted clipboard copy, restart."""
        if self.d.engine_pid():
            self.ui_stop("LOG-REDACT pre-stop")
        self.d.shell("input", "keyevent", "KEYCODE_HOME")
        test_apk = self.args.test_apk
        if not test_apk.is_file():
            raise Blocked("Instrumentation APK missing")
        path = self.d.shell("pm", "path", "--user", self.d.user, f"{APP}.test", check=False)
        if not path:
            raise Blocked("Install the instrumentation APK for the test user first")
        self.d.start_activity("-n", ACTIVITY)
        time.sleep(2)
        self.home()
        if self.d.engine_pid():
            self.ui_stop("LOG-REDACT pre-stop 2")
        self.d.shell("am", "force-stop", "--user", self.d.user, APP)
        result = self.d.shell("am", "instrument", "--user", self.d.user, "-w", "-r", "-e", "class", LIVE_TEST,
                              "-e", "ui6Live", "true", RUNNER, timeout=420, check=False)
        checkpoints = re.findall(r"^INSTRUMENTATION_STATUS: qbt_ui6 *= *([a-z_]+)", result, re.MULTILINE)
        ev["checkpoints"] = checkpoints
        ev["instrumentation_sha256"] = dev.digest(test_apk)
        ok = (re.search(r"^INSTRUMENTATION_CODE: -1$", result, re.MULTILINE)
              and not re.search(r"^INSTRUMENTATION_STATUS_CODE: -[1-9]", result, re.MULTILINE))
        check("redacted_copy" in checkpoints, f"Redacted copy checkpoint missing (checkpoints {checkpoints})")
        check(ok and "complete" in checkpoints, "Live Settings/Log instrumentation did not complete")

    def cleanup(self, ev):
        """Delete run-added torrents (with files) via the Details UI and API; restore every changed setting."""
        problems = []
        restore = self.out / "restore.json"
        if restore.is_file():
            for key, value in json.loads(restore.read_text()).items():
                if isinstance(value, list):
                    self.state[key] = sorted(set(self.state.get(key, [])) | set(value))
                else:
                    self.state.setdefault(key, value)
        with contextlib.suppress(Exception):
            self.ensure_running()
        def attempt(label, function):
            try:
                function()
            except Exception as exc:
                problems.append(f"{label}: {type(exc).__name__}: {str(exc)[:200]}")

        def torrents():
            if not self.state["added"]:
                return
            peer = self.state.get("peer")
            if peer:
                self.open_details(peer["name"])
                self.d.tap(text_of("action_delete"), last=True)
                time.sleep(1)
                self.d.screenshot("details-delete-dialog")
                self.d.tap(text_of("add_cancel"), last=True) if self.d.find(text_of("add_cancel")) else self.d.back()
                self.home()
            with self.d.api() as api:
                api("torrents/delete", fields={"hashes": "|".join(self.state["added"]), "deleteFiles": "true"})
                time.sleep(3)
                left = [t["hash"] for t in api("torrents/info") if t["hash"] in self.state["added"]]
            ev["torrents_deleted"] = len(self.state["added"]) - len(left)
            check(not left, "run torrents remain")

        def discovery():
            if "prefs" not in self.state:
                return
            with self.d.api() as api:
                api("app/setPreferences", fields={"json": json.dumps(self.state["prefs"])})
                now = api("app/preferences")
            ev["discovery_restored"] = {k: now[k] for k in self.state["prefs"]}
            check(ev["discovery_restored"] == self.state["prefs"], "discovery prefs not restored")

        def overlay():
            raw = self.d.run_as("cat", "no_backup/managed-trackers.json", check=False)
            current = json.loads(raw).get("apply", True) if raw.startswith("{") else True
            if "overlay" in self.state and current != self.state["overlay"]:
                self.toggle_overlay(self.state["overlay"])
            ev["overlay_restored"] = self.state.get("overlay")

        def network():
            if self.state.get("network") and self.network_choices() != self.state["network"]:
                self.set_network(self.state["network"])
            ev["network_choices_restored"] = self.network_choices()
            check(not self.state.get("network") or ev["network_choices_restored"] == self.state["network"],
                  "transfer network choices not restored")

        for label, function in (("torrents", torrents), ("discovery", discovery), ("overlay", overlay),
                                ("network", network)):
            attempt(label, function)
        with contextlib.suppress(Exception):
            self.home()
            self.d.screenshot("transfers-after-cleanup")
        for uri in self.state["media"]:
            self.d.media_delete(uri)
        ev["media_fixtures_removed"] = len(self.state["media"])
        for namespace, key, value in self.state["restore"]:
            if value == "null":
                self.d.shell("settings", "--user", self.d.user, "delete", namespace, key, check=False)
            else:
                self.d.shell("settings", "--user", self.d.user, "put", namespace, key, value)
        if self.d.engine_pid():
            with contextlib.suppress(Exception):
                ev["final_stop"] = self.ui_stop("final")
        ev["engine_stopped_at_end"] = not self.d.engine_pid()
        check(not problems, f"Cleanup problems: {problems}")
        restore.unlink(missing_ok=True)


def selector_table():
    lines = ["| Driver selector (visible text) | Current testTag | Proposed UI-R tag | Used by acceptance.py |",
             "| --- | --- | --- | --- |"]
    for key, (text, current, proposed) in SELECTORS.items():
        lines.append(f"| `{text}` | {f'`{current}`' if current else 'none'} | `{proposed}` | "
                     f"{'yes' if key in USED else 'catalogued'} |")
    return "\n".join(lines)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--apk", type=Path, default=ROOT / "build/qa/realEngineDebug.apk")
    parser.add_argument("--sha256", default="", help="Expected APK SHA-256")
    parser.add_argument("--source-sha", default="", help="Git commit the APK was built from")
    parser.add_argument("--test-apk", type=Path, default=ROOT / "build/qa/app-realEngine-debug-androidTest.apk")
    parser.add_argument("--user", default="13", help="Dedicated Android test user (already current)")
    parser.add_argument("--engine-stage", type=Path, default=DEFAULT_STAGE)
    parser.add_argument("--peer-fixture", type=Path, default=DEFAULT_PEER)
    parser.add_argument("--only", nargs="*", help="Run only these step IDs (PRE always runs)")
    parser.add_argument("--selectors", action="store_true", help="Print the selector → UI-R tag table and exit")
    args = parser.parse_args()
    if args.selectors:
        USED.update(SELECTORS)
        print(selector_table())
        return 0
    if not re.fullmatch(r"[0-9a-f]{64}", args.sha256) or not re.fullmatch(r"[0-9a-f]{7,40}", args.source_sha):
        parser.error("--sha256 and --source-sha must be lowercase hex")
    dev.require_emulator()
    run = Run(args)
    try:
        run.step("PRE", "Preflight: APK/stage hashes, named AVD, test user, fixtures", run.preflight)
        run.step("A01", "Engine identity and cold start ×2 (distinct PIDs)", run.a01, needs=["PRE"])
        run.step("A02", "In-app stop/start ×2 with saved stop", run.a02, needs=["PRE"])
        run.step("A15", "Control API isolation (loopback, refused probes)", run.a15, needs=["PRE"])
        run.step("ISO", "Fixture isolation (discovery off, tracker overlay off)", run.isolate, needs=["PRE"])
        run.step("SET", "Reversible Settings change restored", run.settings_change, needs=["PRE"])
        run.step("A03", "Owned peer magnet: pending metadata, Add, checksum", run.a03_a04_peer, needs=["PRE", "ISO"])
        run.step("A04", "Owned web-seed .torrent via picker, checksum", run.a04_webseed, needs=["PRE", "ISO"])
        run.step("A06", "Multi-file priorities at Add and in Details", run.a06, needs=["PRE", "ISO"])
        run.step("A07", "Pause, graceful restart, resume and recheck", run.a07, needs=["PRE", "ISO"])
        run.step("A08", "Invalid inputs are recoverable", run.a08, needs=["PRE"])
        run.step("A14", "Rotation, background and return", run.a14, needs=["PRE", "A03"])
        run.step("SEARCH", "Provider search → Add confirmation", run.search, needs=["PRE"])
        run.step("LOG-UI", "Log screen, Copy action and self-check", run.log_ui, needs=["PRE"])
        run.step("CLEAN", "Remove run torrents/fixtures, restore settings, stop engine", run.cleanup, needs=["PRE"])
        run.step("LOG-REDACT", "Live Settings/Log instrumentation incl. redacted copy", run.log_redaction,
                 needs=["PRE"])
    finally:
        run.fx.stop()
        run.save()
        (run.out / "selectors.md").write_text(selector_table() + "\n")
    summary = {r["id"]: r["result"] for r in run.results}
    print(json.dumps({"summary": summary, "results": str(run.out / "results.json"),
                      "screens": str(run.shots)}))
    return 0 if all(v == "PASS" for v in summary.values()) else 1


if __name__ == "__main__":
    raise SystemExit(main())
