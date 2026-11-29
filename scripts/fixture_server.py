#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Owned, persistent 2 MiB fixture; BEP 3/19/52 metainfo and loopback HTTP ranges.

Run once per fixture directory. Re-running verifies and reuses the same bytes;
it never replaces a failed fixture. No tracker, peer, or metadata exchange is
implemented. Magnets include an exact-source URL, not a claim of peer discovery.
"""
import argparse
import hashlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path
import re
import time
from urllib.parse import urlencode, urlsplit

ROOT = Path(__file__).resolve().parents[1]
SIZE = 2 * 1024 * 1024
BLOCK = 16 * 1024


def bencode(value):
    if isinstance(value, int):
        return b"i" + str(value).encode() + b"e"
    if isinstance(value, bytes):
        return str(len(value)).encode() + b":" + value
    if isinstance(value, list):
        return b"l" + b"".join(bencode(item) for item in value) + b"e"
    if isinstance(value, dict):
        return b"d" + b"".join(bencode(key) + bencode(value[key])
                               for key in sorted(value)) + b"e"
    raise TypeError("Unsupported bencode value")


def metainfo(data, base):
    """Exactly 128 full BEP52 blocks: no partial-block or padding ambiguity."""
    if len(data) != SIZE:
        raise ValueError("Fixture must be exactly 2 MiB")
    blocks = [data[i:i + BLOCK] for i in range(0, SIZE, BLOCK)]
    leaves = [hashlib.sha256(block).digest() for block in blocks]
    level = leaves
    while len(level) > 1:
        level = [hashlib.sha256(level[i] + level[i + 1]).digest()
                 for i in range(0, len(level), 2)]
    root = level[0]
    common = {b"name": b"fixture.bin", b"piece length": BLOCK}
    v1 = {**common, b"length": SIZE,
          b"pieces": b"".join(hashlib.sha1(block).digest() for block in blocks)}
    v2 = {**common, b"meta version": 2,
          b"file tree": {b"fixture.bin": {b"": {b"length": SIZE, b"pieces root": root}}}}
    infos = {"v1": v1, "v2": v2, "hybrid": {**v1, **v2}}
    result = {}
    for kind, info in infos.items():
        torrent = {b"info": info, b"url-list": [(base + "/fixture.bin").encode()]}
        if kind != "v1":
            torrent[b"piece layers"] = {root: b"".join(leaves)}
        hashes = []
        if kind != "v2":
            hashes.append(("xt", "urn:btih:" + hashlib.sha1(bencode(info)).hexdigest()))
        if kind != "v1":
            hashes.append(("xt", "urn:btmh:1220" + hashlib.sha256(bencode(info)).hexdigest()))
        magnet = "magnet:?" + urlencode(hashes + [
            ("dn", "fixture.bin"), ("xs", base + f"/{kind}.torrent"),
            ("ws", base + "/fixture.bin")])
        result[kind] = (bencode(torrent), magnet)
    return result


def prepare(directory, port):
    directory = directory.resolve()
    # Runtime/downloaded content must stay in the ignored build tree.
    if not directory.is_relative_to(ROOT / "build"):
        raise ValueError("Fixture directory must be under ignored build/")
    directory.mkdir(parents=True, exist_ok=True)
    payload = directory / "fixture.bin"
    manifest_path = directory / "manifest.json"
    base = f"http://10.0.2.2:{port}"
    if manifest_path.exists():
        manifest = json.loads(manifest_path.read_text())
        data = payload.read_bytes()
        if manifest["sha256"] != hashlib.sha256(data).hexdigest() or manifest["base"] != base:
            raise ValueError("Existing fixture mismatch; refusing to replace it")
    else:
        # Exclusive create avoids silently overwriting an interrupted fixture.
        data = os.urandom(SIZE)
        with payload.open("xb") as file:
            file.write(data)
        manifest = {"bytes": SIZE, "sha256": hashlib.sha256(data).hexdigest(),
                    "base": base, "formats": {}}
    for kind, (torrent, magnet) in metainfo(data, base).items():
        path = directory / f"{kind}.torrent"
        if path.exists() and path.read_bytes() != torrent:
            raise ValueError("Existing metainfo mismatch; refusing to replace it")
        path.write_bytes(torrent)
        manifest["formats"][kind] = {"torrent": path.name,
                                      "sha256": hashlib.sha256(torrent).hexdigest(),
                                      "magnet": magnet}
    manifest_path.write_text(json.dumps(manifest, indent=2) + "\n")
    return manifest


def handler(directory, payload_kib_per_second=None):
    class FixtureHandler(BaseHTTPRequestHandler):
        # A fixed allowlist prevents traversal, directory listing or serving logs.
        def do_GET(self):
            self.serve(False)

        def do_HEAD(self):
            self.serve(True)

        def serve(self, head):
            name = urlsplit(self.path).path.removeprefix("/")
            if name not in {"fixture.bin", "v1.torrent", "v2.torrent", "hybrid.torrent"}:
                self.send_error(404)
                return
            data = (directory / name).read_bytes()
            start, end = 0, len(data) - 1
            requested = self.headers.get("Range")
            if requested:
                match = re.fullmatch(r"bytes=(\d+)-(\d*)", requested)
                if not match:
                    self.send_error(416)
                    return
                start = int(match[1])
                end = min(int(match[2]) if match[2] else end, end)
                if start > end:
                    self.send_error(416)
                    return
            self.send_response(206 if requested else 200)
            self.send_header("Content-Type", "application/octet-stream")
            self.send_header("Accept-Ranges", "bytes")
            self.send_header("Content-Length", str(end - start + 1))
            if requested:
                self.send_header("Content-Range", f"bytes {start}-{end}/{len(data)}")
            self.end_headers()
            if not head:
                body = data[start:end + 1]
                if name == "fixture.bin" and payload_kib_per_second:
                    # Pace the owned payload so the Android Transfers screen can show progress.
                    for offset in range(0, len(body), BLOCK):
                        chunk = body[offset:offset + BLOCK]
                        self.wfile.write(chunk)
                        time.sleep(len(chunk) / (1024 * payload_kib_per_second))
                    print(json.dumps({"event": "payload_served", "status": 206 if requested else 200,
                                      "start": start, "end": end, "bytes": len(body)}), flush=True)
                else:
                    self.wfile.write(body)

        def log_message(self, format, *args):
            # Do not log request URLs/headers, which might eventually carry secrets.
            pass
    return FixtureHandler


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--directory", type=Path, default=ROOT / "build/tooling/e2e/fixture")
    parser.add_argument("--port", type=int, default=8765)
    parser.add_argument("--prepare-only", action="store_true")
    parser.add_argument("--payload-kib-per-second", type=int, help="Pace web-seed payload responses for UI observation")
    args = parser.parse_args()
    if not 1024 <= args.port <= 65535:
        parser.error("Use an unprivileged TCP port")
    if args.payload_kib_per_second is not None and args.payload_kib_per_second <= 0:
        parser.error("Payload rate must be positive")
    manifest = prepare(args.directory, args.port)
    if args.prepare_only:
        print(json.dumps(manifest), flush=True)
        return
    with ThreadingHTTPServer(("127.0.0.1", args.port), handler(args.directory, args.payload_kib_per_second)) as server:
        print(json.dumps({"event": "fixture_serving", **manifest,
                          "bind": f"127.0.0.1:{args.port}"}), flush=True)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass


if __name__ == "__main__":
    main()
