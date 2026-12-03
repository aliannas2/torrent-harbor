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
ADD_INPUT_TEST = "org.qbittorrent.android.LiveAddInputTest"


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

# Every UI selector the driver uses. Value: (kind, value, fallback text, reason).
# kind "tag" matches the resource-id (MainActivity sets testTagsAsResourceId; docs/UI-TEST-TAGS.md is
# the contract and tests/test_acceptance_selectors.py checks every tag against it). The fallback text is
# used only when the tag is absent from the dump: AlertDialog windows do not inherit testTagsAsResourceId
# on main (menus and sheets set popupResourceIds() since 2403eb1), so their tags are invisible to UI Automator. Every fallback use is
# recorded in the step evidence. kind "text" is reserved for system UI, asserted strings and nodes
# without a tag on main. "{key}" placeholders are synthetic engine file indexes or the info-hash.
POPUP = "AlertDialog: tag not exported as resource-id on main (menus and sheets are, since 2403eb1)"
SELECTORS = {
    "engine_chip": ("tag", "shell.engine_chip", None, ""),
    "engine_start": ("tag", "engine.start", None, ""),
    "engine_stop": ("tag", "engine.stop", None, ""),
    "engine_running": ("text", "RUNNING", None, "asserted state string inside engine.hero"),
    "engine_stopped": ("text", "STOPPED", None, "asserted state string inside engine.hero"),
    "gate_start": ("tag", "gate.start", None, ""),
    "back": ("tag", "shell.back", None, ""),
    "nav_transfers": ("tag", "nav.transfers", None, ""),
    "nav_search": ("tag", "nav.search", None, ""),
    "nav_settings": ("tag", "nav.settings", None, ""),
    "transfers_empty": ("tag", "transfers.empty", None, ""),
    "transfers_row": ("tag", "transfers.row.{key}", None, ""),
    "fab_add": ("tag", "transfers.fab_add", None, ""),
    "transfers_menu": ("tag", "transfers.menu", None, ""),
    "menu_log": ("tag", "transfers.menu.log", None, ""),
    "add_external": ("tag", "add.external_notice", None, ""),
    "add_fetch": ("tag", "add.fetch", None, ""),
    "add_pending": ("tag", "add.preview.waiting", None, ""),
    "add_confirm": ("tag", "add.confirm", None, ""),
    "add_cancel": ("tag", "add.cancel", None, ""),
    "add_choose": ("tag", "add.choose_file", None, ""),
    "add_paste_field": ("tag", "add.paste.field", None, ""),
    "add_paste_use": ("tag", "add.paste.use", None, ""),
    "add_priority": ("tag", "add.file.{key}.priority.{level}", None, ""),
    "add_show_transfers": ("tag", "add.result.show_transfers", None, ""),
    "add_rejection": ("tag", "add.rejection", None, ""),
    "preview_rejected": ("tag", "add.preview.rejected", None, ""),
    "reject_magnet": ("text", "That magnet link is malformed.", None, "asserted message inside add.rejection"),
    "reject_url": ("text", "Only https:// links are supported.", None, "asserted message inside add.rejection"),
    "reject_large": ("text", "That file is larger than the 10 MiB limit for .torrent files.", None,
                     "asserted message inside add.rejection"),
    "details": ("tag", "details", None, ""),
    "tab_overview": ("tag", "details.tab.overview", None, ""),
    "tab_files": ("tag", "details.tab.files", None, ""),
    "tab_trackers": ("tag", "details.tab.trackers", None, ""),
    "tab_peers": ("tag", "details.tab.peers", None, ""),
    "action_stop": ("tag", "details.action.stop", None, ""),
    "action_start": ("tag", "details.action.start", None, ""),
    "details_menu": ("tag", "details.menu", None, ""),
    "menu_recheck": ("tag", "details.menu.recheck", None, ""),
    "confirm_recheck": ("tag", "confirm-recheck", "Recheck", POPUP),
    "menu_delete": ("tag", "details.menu.delete", None, ""),
    "delete_sheet": ("tag", "details.delete_sheet", None, ""),
    "delete_cancel": ("tag", "details.delete.cancel", None, ""),
    "menu_export_files": ("tag", "details.menu.export_files", None, ""),
    "file_priority": ("tag", "details.file.{key}.priority", None, ""),
    "priority_maximum": ("tag", "details.file.priority.maximum", None, ""),
    "settings_save": ("tag", "settings-save", None, ""),
    "settings_saved": ("tag", "settings-saved", None, ""),
    "settings_anonymous": ("tag", "setting-anonymous_mode", None, ""),
    "settings_overlay": ("tag", "setting-trackers-apply", None, ""),
    "settings_cellular": ("tag", "network-cellular", None, ""),
    "settings_metered": ("tag", "network-metered", None, ""),
    "settings_hub": ("tag", "settings.hub", None, ""),
    "settings_row": ("tag", "settings.row.{key}", None, ""),
    "settings_applies_now": ("tag", "settings.applies_now", None, ""),
    "settings_dl_limit": ("tag", "setting-dl_limit", None, ""),
    "settings_unsaved": ("tag", "settings.unsaved", None, ""),
    "discard_confirm": ("tag", "settings.discard_dialog.confirm", None, ""),
    "discard_keep": ("tag", "settings.discard_dialog.keep", None, ""),
    "search_query": ("tag", "search.query", None, ""),
    "search_run": ("tag", "search.run", None, ""),
    "search_providers": ("tag", "search.providers", None, ""),
    "search_provider": ("tag", "search.provider.{key}", None, ""),
    "search_preparing": ("tag", "search.preparing", None, ""),
    "search_result": ("tag", "search.result.{n}", None, ""),
    "plugins": ("tag", "search.plugins", None, ""),
    "add_preview_stop": ("tag", "add.fetch.stop", None, ""),
    "add_source_label": ("tag", "add.source.label", None, ""),
    "log_copy": ("tag", "log-copy", None, ""),
    "self_check": ("tag", "engine.self_check", None, ""),
    "self_check_result": ("tag", "engine.self_check_result", None, ""),
    "self_check_passed": ("text", "Self-check passed", None, "asserted result inside engine.self_check_result"),
    "export_screen": ("tag", "export.screen", None, ""),
    "export_summary": ("tag", "export.summary", None, ""),
    "export_destination": ("tag", "export.destination", None, ""),
    "export_destination_change": ("tag", "export.destination_change", None, ""),
    "export_policy_keep_both": ("tag", "export.policy.keep_both", None, ""),
    "export_start": ("tag", "export.start", None, ""),
    "export_result": ("tag", "export.result", None, ""),
    "export_failure": ("tag", "export.failure", None, ""),
    "picker_downloads": ("text", "Downloads", None, "system DocumentsUI"),
    "picker_show_roots": ("desc", "Show roots", None, "system DocumentsUI"),
    "picker_use_folder": ("text", "Use this folder", None, "system DocumentsUI"),
    "picker_allow": ("text", "Allow", None, "system DocumentsUI confirmation"),
}
USED = set()
FALLBACKS = []


class Sel:
    """A resolved selector; Device.find matches it by resource-id, text or content description."""

    def __init__(self, name, **fields):
        kind, value, fallback, _ = SELECTORS[name]
        self.key, self.kind, self.value, self.fallback = name, kind, value.format(**fields), fallback

    def __repr__(self):
        return f"{self.kind}:{self.value}"


def sel(name, **fields):
    USED.add(name)
    return Sel(name, **fields)


PENDING = {
    "A03-phone": "Phone transfer evidence (PLAN A03 target is a phone).",
    "A07-phone": "Phone pause/restart/recheck evidence.",
    "A09": "Screen off/background on a phone (long-duration policy).",
    "A10": "Service timeout (long-duration; covered separately by M4 evidence).",
    "A11": "Wi-Fi/cellular changes on a phone.",
    "A13-cancel": "Export cancellation and revoked folder access (needs a slow or revocable destination).",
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


def this_avd_host_commands():
    """Host commands (with environment, `ps -E`) minus those aimed at another QBT_AVD profile."""
    out = subprocess.run(["ps", "-Aww", "-E", "-o", "command="], capture_output=True, text=True, check=False).stdout

    def other_avd(line):
        match = re.search(r"\bQBT_AVD=(\w+)", line)
        return match is not None and match[1].lower() != dev.AVD_PROFILE
    return [line for line in out.splitlines() if "engine_device.py" not in line and not other_avd(line)]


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

    @staticmethod
    def _match(node, selector):
        if selector.kind == "tag":
            rid = node.get("resource-id") or ""
            return rid == selector.value or rid.endswith("/" + selector.value)
        if selector.kind == "desc":
            return node.get("content-desc") == selector.value
        return node.get("text") == selector.value

    def find(self, text=None, *, contains=None, nodes=None, packages=(APP,), last=False, clickable=False,
             desc=None):
        nodes = nodes if nodes is not None else self.ui(packages)
        if isinstance(text, Sel):
            hits = [n for n in nodes if self._match(n, text)]
            if not hits and text.kind == "text" and packages != (APP,):
                # System UI may render button labels in upper case.
                hits = [n for n in nodes if (n.get("text") or "").casefold() == text.value.casefold()]
            if not hits and text.fallback:
                hits = [n for n in nodes if n.get("text") == text.fallback]
                if hits:
                    FALLBACKS.append({"step": self.step, "selector": text.key, "tag": text.value,
                                      "fallback": text.fallback})
            if not hits:
                return None
            return hits[-1] if last else hits[0]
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
        """Swipe until the node is visible (Compose lazy content only dumps what is on screen)."""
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


def make_torrent_v2(name, data, base, hybrid=False):
    """Owned single-file BEP 52 metainfo (v2-only or hybrid) with a web seed; layout as fixture_server.metainfo.

    Returns (API hash, v1 hex or None, v2 hex, metainfo). The data must be a power-of-two number of full
    16 KiB blocks so the piece layer needs no padding."""
    blocks = [data[i:i + PIECE] for i in range(0, len(data), PIECE)]
    check(len(data) % PIECE == 0 and len(blocks) & (len(blocks) - 1) == 0, "v2 fixture needs 2^n full blocks")
    leaves = [hashlib.sha256(block).digest() for block in blocks]
    level = leaves
    while len(level) > 1:
        level = [hashlib.sha256(level[i] + level[i + 1]).digest() for i in range(0, len(level), 2)]
    info = {b"name": name.encode(), b"piece length": PIECE, b"meta version": 2,
            b"file tree": {name.encode(): {b"": {b"length": len(data), b"pieces root": level[0]}}}}
    if hybrid:
        info.update({b"length": len(data), b"pieces": b"".join(hashlib.sha1(b).digest() for b in blocks)})
    metainfo = fixture_server.bencode({b"info": info, b"piece layers": {level[0]: b"".join(leaves)},
                                       b"url-list": [f"{base}/{name}".encode()]})
    v2 = hashlib.sha256(fixture_server.bencode(info)).hexdigest()
    v1 = hashlib.sha1(fixture_server.bencode(info)).hexdigest() if hybrid else None
    # qBittorrent's torrent ID is the v1 hash, or the v2 hash truncated to 40 hex for v2-only torrents.
    return v1 or v2[:40], v1, v2, metainfo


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
        # results.json holds the latest invocation; a --only rerun must not erase earlier evidence.
        self.history = self.out / "runs" / f"results-{time.strftime('%Y%m%d-%H%M%S')}.json"
        self.history.parent.mkdir(exist_ok=True)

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
                            "text_fallbacks": sorted({f["selector"] for f in FALLBACKS if f["step"] == ident}),
                            "screens": [s["file"] for s in self.d.screens if s["step"] == ident]})
        self.results.append(record)
        self.event("step_result", id=ident, result=result, detail=detail)
        self.save()

    def save(self):
        report = {"apk_sha256": self.sha, "source_sha": self.args.source_sha, "avd": dev.AVD, "serial": dev.SERIAL,
                  "user": self.d.user, "only": self.args.only, "results": self.results,
                  "pending": [{"id": k, "result": "PENDING", "reason": v} for k, v in PENDING.items()],
                  "screens": self.d.screens}
        text = json.dumps(sanitized(report), indent=2) + "\n"
        (self.out / "results.json").write_text(text)
        self.history.write_text(text)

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
        """Transfers with a running engine: start it from the gate if needed (the app may auto-start it)."""
        was_running = self.d.engine_pid()
        since = engine_device.device_epoch()
        if not self.d.pid():
            self.d.start_activity("-n", ACTIVITY)
        self.home()
        if was_running and self.d.find(sel("fab_add")):
            return was_running
        deadline = time.monotonic() + 20
        while not was_running and not self.d.engine_pid() and time.monotonic() < deadline:
            node = self.d.find(sel("gate_start"))
            if node:
                self.d.tap_node(node)
                break
            time.sleep(1)
        if not was_running:
            self.wait_running(since, "ensure")
        self.home()
        self.d.wait(sel("fab_add"), timeout=40)
        return self.d.engine_pid()

    def ui_stop(self, label):
        """Graceful in-app stop from Engine (engine chip → Stop engine); returns native stop evidence."""
        since = engine_device.device_epoch()
        old = self.d.engine_pid()
        self.home()
        self.d.tap(sel("engine_chip"))
        self.d.tap(sel("engine_stop"))
        stopped, events = engine_device.wait_event(
            since, lambda e: e.get("event") == "engine_stopped" and e.get("component") == "native",
            f"{label} native stop", timeout=30, fail=engine_device.failed)
        deadline = time.monotonic() + 15
        while self.d.engine_pid() and time.monotonic() < deadline:
            time.sleep(0.5)
        self.d.wait(sel("engine_stopped"), timeout=20)
        result = {"old_pid": old, "exit_code": stopped.get("exit_code"), "saved": stopped.get("saved"),
                  "process_exited": not self.d.engine_pid()}
        check(result["saved"] and result["exit_code"] == 0 and result["process_exited"],
              f"{label}: graceful stop evidence {result}")
        return result

    def ui_start(self, label):
        """Start from Engine (engine.start) when it is showing, otherwise from the Transfers gate."""
        since = engine_device.device_epoch()
        node = self.d.find(sel("engine_start"))
        if node is None:
            self.home()
            node = self.d.wait(sel("gate_start"), timeout=20)
        self.d.tap_node(node)
        running = self.wait_running(since, label)
        self.home()
        self.d.wait(sel("fab_add"), timeout=40)
        return running

    def home(self):
        """Return to Transfers: Back until the bottom navigation shows, then select Transfers."""
        for _ in range(8):
            nodes = self.d.ui()
            nav = self.d.find(sel("nav_transfers"), nodes=nodes)
            if nav is not None:
                if nav.get("clickable") == "true":
                    self.d.tap_node(nav)
                    time.sleep(1)
                return
            if not nodes:
                # A system picker left open by an interrupted step sits on top of our task: back out of it.
                if self.d.ui(DOCUMENTS):
                    self.d.back()
                else:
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

    def open_details(self, infohash):
        self.home()
        # A row added above the first visible row keeps the lazy list anchored below it; scroll up first.
        node = None
        for toward_top in (True,) * 4 + (False,) * 8:
            node = self.d.find(sel("transfers_row", key=infohash))
            if node is not None:
                break
            self.d.list_swipe(toward_top)
        check(node is not None, f"Transfers row not found: {infohash}")
        self.d.tap_node(node)
        self.d.wait(sel("details"), timeout=20)

    def details_menu(self, item):
        self.d.tap(sel("details_menu"))
        time.sleep(0.8)
        return self.d.tap(sel(item))

    def open_add_empty(self):
        """Open Add with an empty chooser; a leftover input (kept after system Back) is cleared with Cancel."""
        for _ in range(2):
            self.home()
            self.d.tap(sel("fab_add"))
            with contextlib.suppress(Fail):
                return self.d.wait(sel("add_choose"), timeout=5)
            self.d.tap(sel("add_cancel"), last=True)
        return self.d.wait(sel("add_choose"), timeout=10)

    def add_via_picker(self, display_name, uri_note):
        """Add torrent → Choose .torrent file → system picker → Downloads → file."""
        self.open_add_empty()
        self.d.tap(sel("add_choose"))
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
            roots = self.d.find(sel("picker_show_roots"), packages=DOCUMENTS)
            if roots:
                self.d.tap_node(roots)
                time.sleep(1)
                self.d.tap(sel("picker_downloads"), packages=DOCUMENTS, last=False)
            node = self.d.wait(display_name, packages=DOCUMENTS, timeout=20)
        self.d.screenshot(f"picker-{uri_note}")
        self.d.tap_node(node)
        time.sleep(1.5)

    def confirm_add(self):
        """Tap Add once it is enabled, choosing the default save path chip if needed."""
        # A long form leaves the Add button partly under the system navigation bar; scroll to the end first.
        for _ in range(2):
            self.d.shell("input", "swipe", 550, 1500, 550, 700, 300)
            time.sleep(0.6)
        for _ in range(12):
            nodes = self.d.ui()
            add = [n for n in nodes if self.d._match(n, sel("add_confirm"))]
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
            if self.d.find(sel("details"), nodes=nodes):
                return "details"
            show = self.d.find(sel("add_show_transfers"), nodes=nodes)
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
                                                  this_avd_host_commands())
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
            self.d.wait(sel("fab_add"), timeout=40)
            running["app_pid"] = self.d.pid()
            cycles.append(running)
            if n == 1:
                with contextlib.suppress(Fail):
                    self.d.wait(sel("transfers_empty"), timeout=10)
                self.d.screenshot("transfers-empty-running")
                self.d.tap(sel("engine_chip"), last=True)
                self.d.wait(sel("engine_running"))
                self.d.screenshot("engine-status-running")
                self.d.tap(sel("back"))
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

    def open_settings(self, row, ready=None):
        """UI-R3: Settings is a hub; open one row's page and wait for it."""
        self.home()
        self.d.tap(sel("nav_settings"))
        self.d.wait(sel("settings_hub"), timeout=30)
        self.d.tap_node(self.d.scroll_to(sel("settings_row", key=row), attempts=6))
        if ready is not None:
            self.d.wait(ready, timeout=30)

    def set_network(self, want):
        self.open_settings("networks", sel("settings_cellular"))
        for key in ("cellular", "metered"):
            if self.network_choices()[key] == want[key]:
                continue
            node = self.d.scroll_to(sel(f"settings_{key}"), attempts=12)
            self.d.screenshot(f"settings-network-{key}-{'off' if want[key] else 'on'}")
            self.d.tap_node(node)
            deadline = time.monotonic() + 15
            while self.network_choices()[key] != want[key]:
                if time.monotonic() > deadline:
                    raise Fail(f"Transfer network choice {key} did not become {want[key]}")
                time.sleep(1)
        self.home()

    def toggle_overlay(self, want):
        self.open_settings("trackers")
        node = self.d.scroll_to(sel("settings_overlay"), attempts=12)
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
        self.open_settings("privacy", sel("settings_save"))
        self.d.screenshot("settings-top")
        for index in range(1, 9):
            self.d.shell("input", "swipe", 550, 1500, 550, 800, 400)
            time.sleep(0.8)
            self.d.screenshot(f"settings-scroll-{index}")
            if self.d.find(sel("settings_anonymous")):
                break
        for value in (not original, original):
            node = self.d.scroll_to(sel("settings_anonymous"), attempts=6)
            self.d.tap_node(node)
            node = self.d.scroll_to(sel("settings_save"), attempts=10, up=True)
            self.d.tap_node(node)
            self.d.wait(sel("settings_saved"), timeout=20)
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
        self.d.wait(sel("add_external"), timeout=20)
        self.d.screenshot("add-magnet-external")
        self.d.tap(sel("add_fetch"))
        with contextlib.suppress(Fail):
            self.d.wait(sel("add_pending"), timeout=5)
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
            self.d.tap(sel(tab), last=True)
            time.sleep(1.5)
            self.d.screenshot(f"details-{tab.removeprefix('tab_')}")
        self.d.tap(sel("tab_overview"), last=True)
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

        # File keys are the engine file indexes: alpha 0, beta 1, gamma 2.
        self.d.screenshot("add-multifile-default")
        self.d.tap(sel("add_priority", key=1, level="skip"))
        time.sleep(0.8)
        self.d.tap(sel("add_priority", key=2, level="high"))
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
        self.state["multi"] = {"hash": infohash, "name": name, "files": files}
        if not self.d.find(sel("tab_files")):
            self.open_details(infohash)
        self.d.tap(sel("tab_files"), last=True)
        time.sleep(1.5)
        self.d.screenshot("details-files-priorities")
        node = self.d.wait(sel("file_priority", key=0), timeout=15)
        self.d.tap_node(node)
        self.d.screenshot("details-file-priority-menu")
        self.d.tap(sel("priority_maximum"))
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

    def a05(self, ev):
        """Owned v2-only and hybrid .torrent files via the picker: preview, explicit Add, both hashes, checksum."""
        self.ensure_running()
        kinds = {}
        for kind in ("v2", "hybrid"):
            data = os.urandom(128 * PIECE)
            name = f"q2-{kind}-{secrets.token_hex(4)}.bin"
            torrent_id, v1, v2, metainfo = make_torrent_v2(name, data, self.fx.base, hybrid=kind == "hybrid")
            self.fx.add_route(f"/{name}", data)
            self.track("media", self.d.media_insert(f"{name}.torrent", metainfo))
            item = kinds[kind] = {"bytes": len(data), "expected_v1": v1, "expected_v2": v2}
            self.add_via_picker(f"{name}.torrent", kind)
            self.d.wait(name, timeout=30)
            self.d.screenshot(f"add-file-preview-{kind}")
            with self.d.api() as api:
                check(not [t for t in api("torrents/info") if t["name"] == name], f"{kind} added before confirmation")
            self.confirm_add()
            item["after_add"] = self.after_add(name)
            with self.d.api() as api:
                deadline = time.monotonic() + 30
                row = None
                while time.monotonic() < deadline and row is None:
                    row = next((t for t in api("torrents/info") if t["name"] == name), None)
                    time.sleep(1)
                check(row is not None, f"{kind} torrent row missing after Add")
                self.track("added", row["hash"])
                item["api_hash_is_expected_id"] = row["hash"] == torrent_id
                item["infohash_v1"] = row.get("infohash_v1") or None
                item["infohash_v2"] = row.get("infohash_v2") or None
                done = self.wait_torrent(api, row["hash"], lambda t: t["progress"] == 1, f"{kind} download complete")
            item["device_sha256"] = self.device_sha256(self.relative_download(done["content_path"]))
            item["checksum_match"] = item["device_sha256"] == hashlib.sha256(data).hexdigest()
            item["served_bytes"] = sum(s["bytes"] for s in self.fx.served if s["path"] == f"/{name}")
            self.d.screenshot(f"details-{kind}-complete")
        ev["fixtures"] = kinds
        for kind, item in kinds.items():
            check(item["infohash_v2"] == item["expected_v2"], f"{kind}: engine v2 hash differs")
            check(item["infohash_v1"] == item["expected_v1"], f"{kind}: engine v1 hash differs")
            check(item["checksum_match"], f"{kind}: device checksum differs")
        self.home()

    def a13(self, ev):
        """Export the completed A06 multi-file torrent to an owned Documents subfolder via the system picker."""
        multi = self.state.get("multi")
        if not multi:
            raise Blocked("needs the completed A06 multi-file torrent in this run")
        folder = f"q2-export-{secrets.token_hex(4)}"
        # The tree picker opens in Documents; Android refuses the storage root and Download themselves.
        relative = f"Documents/{folder}/"
        backing = f"/data/media/{self.d.user}/Documents/{folder}"
        out = self.d.shell("content", "insert", "--user", self.d.user, "--uri", "content://media/external/file",
                           "--bind", "_display_name:s:q2-export-marker.txt", "--bind", "mime_type:s:text/plain",
                           "--bind", f"relative_path:s:{relative}")
        check("Error" not in out, f"Could not create the owned export folder: {out}")
        ev["destination"] = f"Documents/<owned {folder}>"
        try:
            self.open_details(multi["hash"])
            self.details_menu("menu_export_files")
            self.d.wait(sel("export_screen"), timeout=20)
            self.d.wait(sel("export_summary"), timeout=20)
            self.d.screenshot("export-ready")
            # The profile may remember an earlier (since removed) destination; Change always opens the picker.
            destination = self.d.find(sel("export_destination"))
            ev["remembered_destination"] = bool(destination and not self.d.find(
                None, contains="No folder chosen"))
            self.d.tap(sel("export_destination_change"))
            deadline = time.monotonic() + 20
            while time.monotonic() < deadline and not self.d.ui(DOCUMENTS):
                time.sleep(1)
            self.d.tap(folder, packages=DOCUMENTS, timeout=20)
            time.sleep(1.5)
            self.d.screenshot("export-picker-folder")
            self.d.tap(sel("picker_use_folder"), packages=DOCUMENTS)
            self.d.tap(sel("picker_allow"), packages=DOCUMENTS, timeout=15)
            self.d.wait(sel("export_screen"), timeout=20)
            self.d.wait(folder, timeout=15)
            self.d.tap(sel("export_policy_keep_both"))
            self.d.screenshot("export-destination-chosen")
            self.d.tap(sel("export_start"))
            deadline = time.monotonic() + 120
            outcome = None
            while time.monotonic() < deadline and outcome is None:
                nodes = self.d.ui()
                outcome = ("result" if self.d.find(sel("export_result"), nodes=nodes) else
                           "failure" if self.d.find(sel("export_failure"), nodes=nodes) else None)
                time.sleep(1)
            self.d.screenshot(f"export-{outcome or 'timeout'}")
            ev["outcome"] = outcome
            check(outcome == "result", f"Export did not complete: {outcome}")
            listing = self.d.shell("su", "0", "find", backing, "-type", "f", check=False).splitlines()
            sums = {}
            for path in listing:
                digest = self.d.shell("su", "0", "sha256sum", path, check=False).split()
                sums[path.rsplit("/", 1)[-1]] = digest[0] if digest else None
            expected = {rel: hashlib.sha256(c).hexdigest() for rel, c in multi["files"]}
            ev["exported"] = {k: {"matches_fixture": sums[k] == expected.get(k)} for k in sorted(sums)
                              if k != "q2-export-marker.txt"}
            check(sums.get("alpha.bin") == expected["alpha.bin"] and sums.get("gamma.bin") == expected["gamma.bin"],
                  "Exported wanted files missing or differ")
            check(sums.get("beta.bin") != expected["beta.bin"], "Skipped file was exported with fixture content")
            with self.d.api() as api:
                ev["source_still_seeding"] = self.torrent(api, multi["hash"])["progress"] == 1
            check(ev["source_still_seeding"], "Source torrent changed by export")
            self.home()
        finally:
            self.d.shell("content", "delete", "--user", self.d.user, "--uri", "content://media/external/file",
                         "--where", f"relative_path LIKE '{relative}%'", check=False)
            self.d.shell("su", "0", "rm", "-rf", backing, check=False)
            ev["export_folder_removed"] = "missing" in self.d.shell(
                "su", "0", "sh", "-c", f"test -e {backing} && echo present || echo missing", check=False)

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
            row = sel("transfers_row", key=seeder["hash"])
            ev["new_row_visible_without_scroll"] = self.d.find(row) is not None
            if not ev["new_row_visible_without_scroll"]:
                self.d.screenshot("transfers-newest-row-above-viewport")
            self.open_details(seeder["hash"])
        except Fail:
            os.kill(seeder["process"].pid, signal.SIGCONT)
            raise
        self.d.screenshot("details-downloading-partial")
        self.d.tap(sel("action_stop"), last=True)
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
            self.open_details(seeder["hash"])
            self.d.screenshot("details-paused-after-restart")
        finally:
            os.kill(seeder["process"].pid, signal.SIGCONT)
        self.d.tap(sel("action_start"), last=True)
        with self.d.api() as api:
            # The magnet's x.pe hint is not persisted and discovery is isolated, so re-introduce the owned peer.
            peer = urllib.parse.parse_qs(urllib.parse.urlparse(seeder["magnet"]).query)["x.pe"][0]
            api("torrents/addPeers", fields={"hashes": seeder["hash"], "peers": peer})
            ev["peer_reintroduced_after_restart"] = True
            done = self.wait_torrent(api, seeder["hash"], lambda t: t["progress"] == 1, "resumed download complete",
                                     timeout=240)
        self.d.screenshot("details-resumed-complete")
        self.details_menu("menu_recheck")
        confirm = self.d.wait(sel("confirm_recheck"), timeout=10, last=True)
        self.d.screenshot("details-recheck-dialog")
        self.d.tap_node(confirm)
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
                if not self.d.find(sel("fab_add")):
                    self.d.start_activity("-n", ACTIVITY)

        def magnet():
            self.d.start_activity("-a", "android.intent.action.VIEW", "-d", "magnet:?xt=urn:btih:ZZZZ-not-a-hash",
                                  "-n", ACTIVITY)
            self.d.wait(sel("add_rejection"), timeout=15)
            self.d.wait(sel("reject_magnet"), timeout=15)
            self.d.screenshot("add-rejected-malformed-magnet")
            self.d.tap(sel("add_cancel"), last=True)

        def corrupt():
            data = b"d8:announce" + os.urandom(2048)
            name = f"q1-corrupt-{secrets.token_hex(3)}.torrent"
            self.track("media", self.d.media_insert(name, data))
            self.add_via_picker(name, "corrupt")
            self.d.wait(sel("preview_rejected"), timeout=30)
            add = [n for n in self.d.ui() if self.d._match(n, sel("add_confirm"))]
            self.d.screenshot("add-rejected-corrupt-file")
            # Leave with system Back, then reopen: records whether the rejected input survives (Cancel clears it).
            self.home()
            self.d.tap(sel("fab_add"))
            time.sleep(1.5)
            stale = self.d.find(None, contains=name) is not None
            if stale:
                self.d.screenshot("add-reopened-stale-rejected-file")
            self.d.tap(sel("add_cancel"), last=True) if self.d.find(sel("add_cancel")) else self.d.back()
            self.home()
            return {"add_enabled": bool(add and add[-1]["effective_enabled"]), "stale_input_after_back": stale}

        def oversize():
            data = b"d4:info" + os.urandom(10 * 1024 * 1024 + 1)
            name = f"q1-oversize-{secrets.token_hex(3)}.torrent"
            self.track("media", self.d.media_insert(name, data))
            self.add_via_picker(name, "oversize")
            self.d.wait(sel("add_rejection"), timeout=15)
            self.d.wait(sel("reject_large"), timeout=30)
            self.d.screenshot("add-rejected-oversize-file")
            self.d.tap(sel("add_cancel"), last=True)

        def http_url():
            self.fx.add_route("/page.html", b"<html><body>owned non-torrent page</body></html>", "text/html")
            self.open_add_empty()
            self.d.screenshot("add-empty-chooser")
            field = self.d.wait(sel("add_paste_field"))
            self.d.tap_node(field)
            self.d.shell("input", "text", f"{self.fx.base}/page.html")
            self.d.back() if self.d.find(None, packages=("com.google.android.inputmethod.latin",)) else None
            self.d.tap(sel("add_paste_use"))
            self.d.wait(sel("add_rejection"), timeout=15)
            self.d.wait(sel("reject_url"), timeout=15)
            self.d.screenshot("add-rejected-http-url")
            self.d.tap(sel("add_cancel"), last=True)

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
            self.d.wait(sel("fab_add"), timeout=20)
            self.d.screenshot("transfers-landscape")
            self.d.tap(sel("nav_settings"))
            self.d.wait(sel("settings_hub"), timeout=20)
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
        self.d.wait(sel("fab_add"), timeout=20)
        self.d.screenshot("transfers-after-return")
        peer = self.state.get("peer")
        check(self.d.engine_pid() == pid and peer and self.d.find(sel("transfers_row", key=peer["hash"])) is not None,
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
            self.d.tap(sel("nav_search"))
            self.d.wait(sel("search_run"), last=True)
            self.d.screenshot("search-empty")
            self.d.tap(sel("plugins"))
            time.sleep(2)
            self.d.screenshot("plugins")
            self.d.back()
            self.d.wait(sel("search_run"), last=True)
            # search.providers is shown only with more than one enabled provider.
            chip = self.d.find(sel("search_providers"))
            ev["providers_chip_visible"] = chip is not None
            if chip is not None:
                self.d.tap_node(chip)
                self.d.tap(sel("search_provider", key=provider))
                time.sleep(0.5)
                self.d.screenshot("search-providers-sheet")
                self.d.back()
            self.d.tap(sel("search_query"))
            self.d.shell("input", "text", "owned")
            self.d.back()
            self.d.tap(sel("search_run"))
            self.d.wait(result_name, timeout=45)
            self.d.screenshot("search-results")
            self.d.tap(result_name)
            with contextlib.suppress(Fail):
                self.d.wait(sel("search_preparing"), timeout=3)
                ev["preparing_row_visible"] = True
                self.d.screenshot("search-preparing")
            self.d.wait(sel("add_cancel"), timeout=30)
            # UI-R2: an in-app magnet fetches its file list on opening (Stop or the waiting line), no Fetch button.
            fetching = None
            deadline = time.monotonic() + 15
            while time.monotonic() < deadline and fetching is None:
                nodes = self.d.ui()
                fetching = self.d.find(sel("add_preview_stop"), nodes=nodes) or self.d.find(sel("add_pending"), nodes=nodes)
                time.sleep(0.5)
            ev["auto_fetch_started"] = fetching is not None
            ev["fetch_button_shown"] = self.d.find(sel("add_fetch")) is not None
            ev["add_confirmation_source"] = bool(self.d.find(contains=result_name))
            self.d.screenshot("add-from-search")
            check(ev["auto_fetch_started"] and not ev["fetch_button_shown"],
                  "In-app magnet did not auto-fetch its file list")
            with self.d.api() as api:
                check(not [t for t in api("torrents/info") if t["name"] == result_name],
                      "Search result was added without confirmation")
            self.d.tap(sel("add_cancel"), last=True)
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
        self.d.tap(sel("transfers_menu"))
        self.d.tap(sel("menu_log"))
        self.d.wait(sel("log_copy"), timeout=20)
        time.sleep(2)
        self.d.screenshot("log-engine")
        self.d.tap(sel("log_copy"))
        time.sleep(0.5)
        self.d.screenshot("log-copied-toast")
        self.home()
        self.d.tap(sel("engine_chip"), last=True)
        self.d.tap_node(self.d.scroll_to(sel("self_check")))
        self.d.wait(sel("self_check_result"), timeout=15)
        self.d.wait(sel("self_check_passed"), timeout=5)
        self.d.screenshot("self-check-passed")
        self.d.tap(sel("back"))

    def search_real(self, ev):
        """UI-R2/S1: one real provider result through the "Preparing preview…" row into Add (network-dependent)."""
        self.ensure_running()
        with self.d.api() as api:
            enabled = [p["name"] for p in api("search/plugins") if p["enabled"]]
        ev["enabled_providers"] = enabled
        if not enabled:
            raise Blocked("No enabled search providers in this profile")
        self.home()
        self.d.tap(sel("nav_search"))
        self.d.wait(sel("search_run"), last=True)
        # A detail-page provider needs the S1 resolve step; direct-magnet providers skip "Preparing preview…".
        provider = next((name for name in ("limetorrents",) if name in enabled), None)
        ev["provider"] = provider or "all enabled"
        chip = self.d.find(sel("search_providers"))
        if provider and chip is not None:
            self.d.tap_node(chip)
            time.sleep(1)
            self.d.tap_node(self.d.scroll_to(sel("search_provider", key=provider)))
            time.sleep(0.5)
            self.d.screenshot("search-real-provider-chosen")
            # After scrolling, the first Back settles the expanded sheet at partial height.
            ev["sheet_back_presses"] = 0
            while ev["sheet_back_presses"] < 3 and not self.d.find(sel("search_run")):
                self.d.back()
                ev["sheet_back_presses"] += 1
                time.sleep(1)
            self.d.wait(sel("search_run"), last=True)
        self.d.tap(sel("search_query"))
        self.d.shell("input", "text", "big%sbuck%sbunny")
        self.d.back()
        self.d.tap(sel("search_run"))
        try:
            self.d.wait(sel("search_result", n=0), timeout=90)
        except Fail:
            self.d.screenshot("search-real-no-results")
            raise Blocked("No results from the enabled providers within 90s (emulator network)")
        time.sleep(3)
        self.d.screenshot("search-real-results")
        with self.d.api() as api:
            before = {t["hash"] for t in api("torrents/info")}
        self.d.tap(sel("search_result", n=0))
        with contextlib.suppress(Fail):
            self.d.wait(sel("search_preparing"), timeout=5)
            ev["preparing_row_visible"] = True
            self.d.screenshot("search-real-preparing")
        self.d.wait(sel("add_cancel"), timeout=90)
        time.sleep(2)
        label = self.d.find(sel("add_source_label"))
        ev["add_source_label_present"] = label is not None
        self.d.screenshot("search-real-add")
        with self.d.api() as api:
            check({t["hash"] for t in api("torrents/info")} == before, "Real result was added without confirmation")
        self.d.tap(sel("add_cancel"), last=True)
        check(ev.get("preparing_row_visible"), "Preparing preview row not observed")
        self.home()

    def theme(self, ev):
        """Light/dark screenshots of Transfers, Add and Search; restores the user's night mode (per-user setting)."""
        self.ensure_running()
        original = self.d.shell("cmd", "uimode", "night", check=False).strip()
        ev["night_mode_before"] = original
        mode = original.rsplit(":", 1)[-1].strip() or "auto"
        try:
            for night in ("no", "yes"):
                self.d.shell("cmd", "uimode", "night", night)
                time.sleep(3)
                self.home()
                look = "light" if night == "no" else "dark"
                self.d.screenshot(f"theme-{look}-transfers")
                self.open_add_empty()
                self.d.screenshot(f"theme-{look}-add")
                self.d.tap(sel("add_cancel"), last=True)
                self.home()
                self.d.tap(sel("nav_search"))
                self.d.wait(sel("search_run"), last=True)
                self.d.screenshot(f"theme-{look}-search")
                self.home()
        finally:
            self.d.shell("cmd", "uimode", "night", mode if mode in ("yes", "no", "auto") else "auto", check=False)
            ev["night_mode_after"] = self.d.shell("cmd", "uimode", "night", check=False).strip()
        check(ev["night_mode_after"] == original, "Night mode not restored")

    def settings_hub(self, ev):
        """UI-R3 on the real engine: every hub page in light and dark, the unsaved bar and discard dialog on Speed,
        and Store pages (storage, networks, trackers) applying without a save bar."""
        self.ensure_running()
        with self.d.api() as api:
            dl_before = api("app/preferences")["dl_limit"]
        original = self.d.shell("cmd", "uimode", "night", check=False).strip()
        mode = original.rsplit(":", 1)[-1].strip()
        rows = ("storage", "speed", "queue", "networks", "privacy", "trackers", "plugins", "log", "about")
        ev["pages"] = {}
        try:
            for night in ("no", "yes"):
                look = "light" if night == "no" else "dark"
                self.d.shell("cmd", "uimode", "night", night)
                time.sleep(3)
                self.home()
                self.d.tap(sel("nav_settings"))
                self.d.wait(sel("settings_hub"), timeout=30)
                self.d.screenshot(f"settings-hub-{look}")
                for row in rows:
                    try:
                        self.open_settings(row)
                    except Fail:
                        ev["pages"][row] = "row not shown"
                        continue
                    time.sleep(2)
                    self.d.screenshot(f"settings-{row}-{look}")
                    page = {}
                    if row in ("storage", "networks", "trackers"):
                        page["applies_now"] = self.d.find(sel("settings_applies_now")) is not None
                        page["save_bar"] = self.d.find(sel("settings_save")) is not None
                    if row == "speed":
                        self.d.tap(sel("settings_dl_limit"))
                        self.d.shell("input", "text", "7")
                        self.d.back()  # hide the keyboard
                        page["unsaved_bar"] = self.d.wait(sel("settings_unsaved"), timeout=10) is not None
                        self.d.screenshot(f"settings-speed-unsaved-{look}")
                        self.d.tap(sel("back"))
                        keep = self.d.wait(sel("discard_keep"), timeout=10)
                        confirm = self.d.find(sel("discard_confirm"))
                        page["discard_dialog_resource_ids"] = keep is not None and confirm is not None
                        self.d.screenshot(f"settings-speed-discard-dialog-{look}")
                        self.d.tap_node(keep)
                        self.d.tap(sel("back"))
                        self.d.tap(sel("discard_confirm"), timeout=10)
                        self.d.wait(sel("settings_hub"), timeout=15)
                    ev["pages"][row] = page or "opened"
                    self.home()
        finally:
            self.d.shell("cmd", "uimode", "night", mode if mode in ("yes", "no", "auto") else "auto", check=False)
            ev["night_mode_restored"] = self.d.shell("cmd", "uimode", "night", check=False).strip() == original
        with self.d.api() as api:
            ev["dl_limit_unchanged"] = api("app/preferences")["dl_limit"] == dl_before
        for row in ("storage", "networks", "trackers"):
            page = ev["pages"].get(row)
            check(isinstance(page, dict) and page["applies_now"] and not page["save_bar"],
                  f"{row}: expected an apply-now page without a save bar, got {page}")
        speed = ev["pages"].get("speed")
        check(isinstance(speed, dict) and speed["unsaved_bar"] and speed["discard_dialog_resource_ids"],
              f"Speed unsaved bar or discard dialog IDs missing: {speed}")
        check(ev["dl_limit_unchanged"], "Discarded Speed edit reached the engine")
        check(ev["night_mode_restored"], "Night mode not restored")

    def instrument(self, ev, test_class, argument, key):
        if self.d.engine_pid():
            self.ui_stop(f"{test_class} pre-stop")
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
            self.ui_stop(f"{test_class} pre-stop 2")
        self.d.shell("am", "force-stop", "--user", self.d.user, APP)
        result = self.d.shell("am", "instrument", "--user", self.d.user, "-w", "-r", "-e", "class", test_class,
                              "-e", argument, "true", RUNNER, timeout=420, check=False)
        checkpoints = re.findall(rf"^INSTRUMENTATION_STATUS: {key} *= *(.+)$", result, re.MULTILINE)
        ev["checkpoints"] = checkpoints
        ev["instrumentation_sha256"] = dev.digest(test_apk)
        ok = (re.search(r"^INSTRUMENTATION_CODE: -1$", result, re.MULTILINE)
              and not re.search(r"^INSTRUMENTATION_STATUS_CODE: -[1-9]", result, re.MULTILINE))
        if not ok:
            ev["failure"] = "\n".join(l for l in result.splitlines() if "Exception" in l or "Error" in l)[:600]
        return checkpoints, ok

    def add_input(self, ev):
        """LiveAddInputTest (UI-R2): native magnet validation and Add rejections on the real engine."""
        self.ensure_running()
        with self.d.api() as api:
            existing = len(api("torrents/info"))
        if existing:
            raise Blocked(f"LiveAddInputTest needs an empty profile; {existing} torrents exist (not removed)")
        checkpoints, ok = self.instrument(ev, ADD_INPUT_TEST, "liveAddInput", "qbt_add_input")
        check(ok and "complete" in checkpoints, f"LiveAddInputTest did not complete (checkpoints {checkpoints})")

    def log_redaction(self, ev):
        """LiveSettingsLogTest: settings change/restore, live log delta, redacted clipboard copy, restart."""
        checkpoints, ok = self.instrument(ev, LIVE_TEST, "ui6Live", "qbt_ui6")
        checkpoints = [c.strip() for c in checkpoints]
        ev["checkpoints"] = checkpoints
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
                self.open_details(peer["hash"])
                self.details_menu("menu_delete")
                self.d.wait(sel("delete_sheet"), timeout=10)
                self.d.screenshot("details-delete-sheet")
                cancel = self.d.find(sel("delete_cancel"), last=True)
                self.d.tap_node(cancel) if cancel else self.d.back()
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
    lines = ["| Driver key | Kind | Selector | Text fallback | Why not a tag / fallback reason |",
             "| --- | --- | --- | --- | --- |"]
    for key, (kind, value, fallback, reason) in SELECTORS.items():
        lines.append(f"| {key} | {kind} | `{value}` | {f'`{fallback}`' if fallback else '—'} | {reason or '—'} |")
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
        run.step("A13", "Export completed multi-file torrent to an owned folder", run.a13, needs=["PRE", "A06"])
        run.step("A05", "Owned v2-only and hybrid .torrent files, checksum", run.a05, needs=["PRE", "ISO"])
        run.step("A07", "Pause, graceful restart, resume and recheck", run.a07, needs=["PRE", "ISO"])
        run.step("A08", "Invalid inputs are recoverable", run.a08, needs=["PRE"])
        run.step("A14", "Rotation, background and return", run.a14, needs=["PRE", "A03"])
        run.step("SEARCH", "Provider search → Add confirmation", run.search, needs=["PRE"])
        run.step("SEARCH-REAL", "Real provider result → Preparing preview → Add", run.search_real, needs=["PRE"])
        run.step("THEME", "Light and dark Transfers, Add and Search", run.theme, needs=["PRE"])
        run.step("SETTINGS-HUB", "Settings hub pages, unsaved bar, discard dialog (light/dark)", run.settings_hub,
                 needs=["PRE"])
        run.step("LOG-UI", "Log screen, Copy action and self-check", run.log_ui, needs=["PRE"])
        run.step("CLEAN", "Remove run torrents/fixtures, restore settings, stop engine", run.cleanup, needs=["PRE"])
        run.step("ADD-INPUT", "LiveAddInputTest: magnet validation and Add rejections", run.add_input,
                 needs=["PRE", "CLEAN"])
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
