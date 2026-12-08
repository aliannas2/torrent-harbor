#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Screen control for the project AVD, as an MCP stdio server or a shell CLI.

Gives any coding agent (Claude Code, GitHub Copilot, Codex) the same loop:
start the named AVD, install the current debug build, launch it, take a
screenshot it can see, read the UI tree, tap/swipe/type, and read app logs.

Scope is the project AVD only: the serial, AVD name and ABI from
sources/toolchain-lock.json are checked before every action (scripts/dev.py
require_emulator). It never targets a phone, never wipes data, never
uninstalls, and installs with -r so app data is preserved.

MCP:  scripts/avd-mcp.sh                       (stdio, newline-delimited JSON-RPC)
CLI:  scripts/avd-mcp.sh call <tool> ['<json args>']
      scripts/avd-mcp.sh tools
      scripts/avd-mcp.sh lease [status | request <lane> <note> | release <lane> | renew <lane>]
      scripts/avd-mcp.sh lease set <lane> [minutes] <note> | clear   (coordinator/owner override)

Several sessions share one server and one AVD. Actions (start, install, launch,
stop, tap, swipe, type, keys) need lane=<lease holder>. Leases are self-service:
request (granted now or queued), renew, release; they expire (default 45 min) and
pass to the next queued lane automatically. State: ~/.cache/torrent-harbor/avd-lease.json.
Reads (status, screenshot, ui_tree, logs) are open. Pass worktree=<your worktree> so your own build and app ID are used.
"""
import base64
import contextlib
from datetime import datetime, timedelta
import json
from pathlib import Path
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

sys.path.insert(0, str(Path(__file__).resolve().parent))
import dev  # noqa: E402  (reuses lock, SDK paths and AVD guards)

SCREENS = dev.OUT / "screens"
LEASE = dev.LEASE_FILE  # per AVD profile (QBT_AVD), shared by every worktree and session
ACTIVITY = "org.qbittorrent.android.MainActivity"
KEYS = {"back": "KEYCODE_BACK", "home": "KEYCODE_HOME", "enter": "KEYCODE_ENTER",
        "tab": "KEYCODE_TAB", "delete": "KEYCODE_DEL", "menu": "KEYCODE_MENU",
        "app_switch": "KEYCODE_APP_SWITCH", "escape": "KEYCODE_ESCAPE",
        "wakeup": "KEYCODE_WAKEUP", "dpad_down": "KEYCODE_DPAD_DOWN", "dpad_up": "KEYCODE_DPAD_UP"}
MAX_RETURN_PX = 1280  # longest side of the image returned to the agent


class ToolError(Exception):
    pass


def quiet(fn, *args, **kwargs):
    """dev.py prints JSON events to stdout, which is the MCP channel; divert them."""
    with contextlib.redirect_stdout(sys.stderr):
        return fn(*args, **kwargs)


def guard():
    quiet(dev.require_emulator, check_lease=False)  # avd_mcp applies its own per-tool lease check


def worktrees():
    listing = dev.call(["git", "worktree", "list", "--porcelain"])
    return [Path(line.split(" ", 1)[1]).resolve() for line in listing.splitlines() if line.startswith("worktree ")]


def flavor(args):
    """(package, apk) for a flavor, taken from the caller's worktree.

    One MCP server process may serve several sessions (VS Code starts it from the
    window's folder), so each session names its own worktree to install its own build.
    """
    name = args.get("flavor", "real")
    if name not in ("real", "fake"):
        raise ToolError("flavor must be 'real' or 'fake'")
    root = dev.ROOT
    if args.get("worktree"):
        root = Path(args["worktree"]).expanduser().resolve()
        if root not in worktrees():
            raise ToolError(f"{root} is not a worktree of this repository (git worktree list).")
    app = json.loads((root / "sources/toolchain-lock.json").read_text())["debug_application_id"]
    if name == "real":
        return app, root / "android/app/build/outputs/apk/realEngine/debug/app-realEngine-debug.apk"
    return (app.removesuffix(".debug") + ".fakeEngine.debug",
            root / "android/app/build/outputs/apk/fakeEngine/debug/app-fakeEngine-debug.apk")


LANES = {"C", "U", "N", "F", "Q", "P", "W"}


def _now():
    return datetime.now().astimezone()


def _read():
    try:
        state = json.loads(LEASE.read_text())
    except (OSError, ValueError):
        state = {}
    state.setdefault("holder", None)
    state.setdefault("queue", [])
    if not state["holder"] and state.get("lane"):  # pre-queue format
        state["holder"] = {"lane": state["lane"], "note": state.get("note", ""), "set_at": state.get("set_at")}
    return state


def _write(state):
    LEASE.parent.mkdir(parents=True, exist_ok=True)
    tmp = LEASE.with_suffix(".tmp")
    tmp.write_text(json.dumps({"holder": state["holder"], "queue": state["queue"]}, indent=1) + "\n")
    tmp.replace(LEASE)


def _locked(fn):
    """Serialize lease changes across server processes and CLI calls."""
    import fcntl
    LEASE.parent.mkdir(parents=True, exist_ok=True)
    with open(LEASE.with_suffix(".lock"), "w") as handle:
        fcntl.flock(handle, fcntl.LOCK_EX)
        state = _read()
        result = fn(state)
        _write(state)
        return result


def _expired(holder):
    try:
        return datetime.fromisoformat(holder["expires_at"]) <= _now()
    except (KeyError, TypeError, ValueError):
        return False


def _grant(state, lane, note, minutes):
    minutes = max(5, min(int(minutes), 180))
    state["holder"] = {"lane": lane, "note": note, "set_at": _now().isoformat(timespec="seconds"),
                       "expires_at": (_now() + timedelta(minutes=minutes)).isoformat(timespec="seconds")}
    state["queue"] = [q for q in state["queue"] if q["lane"] != lane]


def _advance(state):
    """Free an expired lease and hand it to the first queued lane."""
    if state["holder"] and _expired(state["holder"]):
        state["holder"] = None
    if not state["holder"] and state["queue"]:
        nxt = state["queue"][0]
        _grant(state, nxt["lane"], nxt.get("note", ""), nxt.get("minutes", 45))


def lease():
    return _locked(lambda state: (_advance(state), {"holder": state["holder"], "queue": state["queue"]})[1])


def check_lease(args):
    """Actions that change the AVD need the current holder's lane; reads do not."""
    held = lease()["holder"]
    lane = str(args.get("lane", "")).upper()
    if held and lane != held["lane"]:
        raise ToolError(f"{dev.AVD} is leased to lane {held['lane']} ({held.get('note', '')}) until "
                        f"{held.get('expires_at', 'released')}. Call avd_lease with action=request and your "
                        "lane to join the queue; you get it automatically when the holder releases or the "
                        "lease expires. Meanwhile continue non-device work (JVM/screenshot tests).")
    if not held and lane not in LANES:
        raise ToolError("Pass lane=<your lane letter>. The AVD is free: call avd_lease action=request first.")
    if not held:
        raise ToolError("The AVD is free but not leased to you. Call avd_lease action=request first.")


def t_avd_lease(args):
    action = args.get("action", "status")
    lane = str(args.get("lane", "")).upper()
    if action != "status" and lane not in LANES:
        raise ToolError("lane must be one of C, U, N, F, Q, P, W.")
    note = str(args.get("note", ""))[:120]
    minutes = int(args.get("minutes", 45))

    def change(state):
        _advance(state)
        holder = state["holder"]
        if action == "request":
            if holder and holder["lane"] == lane:
                return f"You already hold the lease until {holder['expires_at']}."
            if not holder:
                _grant(state, lane, note, minutes)
                return f"Granted to lane {lane} until {state['holder']['expires_at']}. Release it when done."
            if not any(q["lane"] == lane for q in state["queue"]):
                state["queue"].append({"lane": lane, "note": note, "minutes": minutes,
                                       "requested_at": _now().isoformat(timespec="seconds")})
            pos = [q["lane"] for q in state["queue"]].index(lane) + 1
            return (f"Queued at position {pos}. Holder: lane {holder['lane']} until {holder['expires_at']}. "
                    "Continue non-device work and call avd_lease action=status later.")
        if action == "renew":
            if not holder or holder["lane"] != lane:
                raise ToolError("Only the holder can renew.")
            if state["queue"] and int(args.get("minutes", 30)) > 30:
                minutes_ = 30
            else:
                minutes_ = minutes
            holder["expires_at"] = (_now() + timedelta(minutes=max(5, min(minutes_, 120)))).isoformat(timespec="seconds")
            return f"Renewed until {holder['expires_at']}."
        if action == "release":
            if holder and holder["lane"] == lane:
                state["holder"] = None
                _advance(state)
                nxt = state["holder"]
                return "Released." + (f" Now held by lane {nxt['lane']}." if nxt else " The AVD is free.")
            state["queue"] = [q for q in state["queue"] if q["lane"] != lane]
            return "You did not hold the lease; removed you from the queue if present."
        return "status"

    message = _locked(change)
    return message + "\n" + json.dumps(lease(), indent=1)


# ---- UI tree -------------------------------------------------------------

BOUNDS = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")


def dump_nodes():
    guard()
    dev.adb("shell", "uiautomator", "dump", "/data/local/tmp/qbt-agent-ui.xml", timeout=60)
    root = ET.fromstring(dev.adb("shell", "cat", "/data/local/tmp/qbt-agent-ui.xml"))
    result = []
    for node in root.iter("node"):
        match = BOUNDS.fullmatch(node.get("bounds", ""))
        if not match:
            continue
        x1, y1, x2, y2 = map(int, match.groups())
        if x2 <= x1 or y2 <= y1:
            continue
        result.append({
            "text": node.get("text", ""),
            "id": node.get("resource-id", ""),
            "desc": node.get("content-desc", ""),
            "class": node.get("class", "").rsplit(".", 1)[-1],
            "package": node.get("package", ""),
            "clickable": node.get("clickable") == "true",
            "scrollable": node.get("scrollable") == "true",
            "checked": node.get("checked") == "true",
            "enabled": node.get("enabled") == "true",
            "focused": node.get("focused") == "true",
            "bounds": [x1, y1, x2, y2],
            "center": [(x1 + x2) // 2, (y1 + y2) // 2],
        })
    return result


def find(nodes, args):
    keys = [k for k in ("id", "text", "desc", "text_contains") if args.get(k)]
    if not keys:
        return None
    hits = []
    for node in nodes:
        if args.get("id") and not (node["id"] == args["id"] or node["id"].endswith(":id/" + args["id"])):
            continue
        if args.get("text") and node["text"] != args["text"]:
            continue
        if args.get("desc") and node["desc"] != args["desc"]:
            continue
        if args.get("text_contains") and args["text_contains"].lower() not in (node["text"] + " " + node["desc"]).lower():
            continue
        hits.append(node)
    index = int(args.get("index", 0))
    if len(hits) <= index:
        raise ToolError(f"No element matches {json.dumps({k: args[k] for k in keys})} "
                        f"(found {len(hits)}). Call ui_tree to see what is on screen.")
    return hits[index]


# ---- screenshots ---------------------------------------------------------

def capture(label="screen"):
    guard()
    SCREENS.mkdir(parents=True, exist_ok=True)
    safe = re.sub(r"[^A-Za-z0-9_.-]+", "-", label)[:60] or "screen"
    path = SCREENS / f"{datetime.now().strftime('%Y%m%d-%H%M%S')}-{safe}.png"
    with path.open("wb") as file:
        subprocess.run([str(dev.ADB), "-s", dev.SERIAL, "exec-out", "screencap", "-p"],
                       stdout=file, check=True, timeout=30)
    size = dev.adb("shell", "wm", "size").split(":")[-1].strip()
    preview = path.with_suffix(".preview.png")
    shown = path
    try:
        subprocess.run(["sips", "-Z", str(MAX_RETURN_PX), str(path), "--out", str(preview)],
                       capture_output=True, check=True, timeout=30)
        shown = preview
    except (OSError, subprocess.SubprocessError):
        pass
    return path, shown, size


def image_result(label, note=""):
    path, shown, size = capture(label)
    text = (f"{note}Screenshot saved: {path} (device {size} px; returned image may be scaled — "
            f"tap with device pixels, or better, by id/text from ui_tree).")
    return [{"type": "text", "text": text},
            {"type": "image", "mimeType": "image/png", "data": base64.b64encode(shown.read_bytes()).decode()}]


def settle(args, label):
    time.sleep(max(0, min(int(args.get("settle_ms", 800)), 10000)) / 1000)
    if args.get("screenshot", True):
        return image_result(label)
    return [{"type": "text", "text": "ok"}]


# ---- tools ---------------------------------------------------------------

def t_avd_status(args):
    if not quiet(dev.available):
        return f"Project AVD {dev.AVD} is not running on {dev.SERIAL}. Call avd_start."
    guard()
    info = {
        "avd": dev.AVD, "serial": dev.SERIAL,
        "boot_completed": dev.adb("shell", "getprop", "sys.boot_completed") == "1",
        "api": dev.adb("shell", "getprop", "ro.build.version.sdk"),
        "page_size": dev.adb("shell", "getconf", "PAGE_SIZE"),
        "screen": dev.adb("shell", "wm", "size").split(":")[-1].strip(),
        "current_user": dev.adb("shell", "am", "get-current-user"),
        "focus": dev.adb("shell", "dumpsys", "window", "displays", check=False)
                 .split("mCurrentFocus=")[-1].splitlines()[0] if "mCurrentFocus=" in
                 dev.adb("shell", "dumpsys", "window", "displays", check=False) else "",
    }
    info["lease"] = lease()
    for name in ("real", "fake"):
        package, apk = flavor({**args, "flavor": name})
        info[f"{name}_package"] = package
        info[f"{name}_installed_for_current_user"] = bool(
            dev.adb("shell", "pm", "path", "--user", "current", package, check=False))
        info[f"{name}_pid"] = dev.adb("shell", "pidof", package, check=False) or None
        info[f"{name}_apk_built"] = apk.is_file()
    return json.dumps(info, indent=2)


def t_avd_start(args):
    check_lease(args)
    quiet(dev.emulator)
    return t_avd_status(args)


def t_app_install(args):
    check_lease(args)
    package, apk = flavor(args)
    if not apk.is_file():
        raise ToolError(f"{apk} not built. Build first, e.g. ./scripts/dev.sh build or "
                        "cd android && ./gradlew assembleRealEngineDebug / assembleFakeEngineDebug.")
    guard()
    output = dev.adb("install", "-r", "-t", str(apk), timeout=300, check=False)
    if "Success" not in output:
        raise ToolError(f"Install failed (data was not cleared; resolve manually):\n{output[-2000:]}")
    return f"Installed {apk.name} as {package} (data preserved), sha256 {dev.digest(apk)}"


def t_app_launch(args):
    check_lease(args)
    package, _ = flavor(args)
    guard()
    if args.get("cold"):
        dev.adb("shell", "am", "force-stop", package)
    output = dev.adb("shell", "am", "start", "-W", "-n", f"{package}/{ACTIVITY}", timeout=60, check=False)
    if "Error" in output:
        user = dev.adb("shell", "am", "get-current-user")
        raise ToolError(f"{output}\nThe foreground Android user is {user}. If {package} is not installed for "
                        "that user, call app_install, or ask the owner before switching users "
                        "(other sessions keep test profiles in separate users).")
    return settle({"settle_ms": args.get("settle_ms", 2500), "screenshot": args.get("screenshot", True)},
                  f"launch-{args.get('flavor', 'real')}")


def t_app_stop(args):
    check_lease(args)
    package, _ = flavor(args)
    guard()
    dev.adb("shell", "am", "force-stop", package)
    return f"Force-stopped {package} (only this package; data kept)."


def t_screenshot(args):
    return image_result(args.get("label", "screen"))


def t_ui_tree(args):
    nodes = dump_nodes()
    package = args.get("package")
    if package:
        nodes = [n for n in nodes if n["package"] == package]
    if not args.get("all"):
        nodes = [n for n in nodes if n["text"] or n["desc"] or n["id"] or n["clickable"] or n["scrollable"]]
    lines = []
    for n in nodes:
        flags = "".join(f for f, on in (("C", n["clickable"]), ("S", n["scrollable"]), ("✓", n["checked"]),
                                         ("F", n["focused"]), ("-", not n["enabled"])) if on)
        lines.append(f"{n['class']}[{flags}] id={n['id'].split(':id/')[-1]!r} text={n['text']!r} "
                     f"desc={n['desc']!r} center={n['center']} bounds={n['bounds']}")
    return f"{len(lines)} elements (C=clickable S=scrollable ✓=checked F=focused -=disabled)\n" + "\n".join(lines)


def t_tap(args):
    check_lease(args)
    if "x" in args and "y" in args:
        guard()
        x, y = int(args["x"]), int(args["y"])
        target = f"({x},{y})"
    else:
        node = find(dump_nodes(), args)
        if node is None:
            raise ToolError("Give x and y, or id / text / desc / text_contains.")
        x, y = node["center"]
        target = f"{node['class']} {node['text'] or node['desc'] or node['id']!r} at ({x},{y})"
    if args.get("long"):
        dev.adb("shell", "input", "swipe", str(x), str(y), str(x), str(y), "800")
    else:
        dev.adb("shell", "input", "tap", str(x), str(y))
    out = settle(args, "after-tap")
    out[0]["text"] = f"Tapped {target}. " + out[0]["text"]
    return out


def t_swipe(args):
    check_lease(args)
    guard()
    if args.get("direction"):
        w, h = map(int, dev.adb("shell", "wm", "size").split(":")[-1].strip().split("x"))
        cx, cy = w // 2, h // 2
        dx, dy = int(w * 0.35), int(h * 0.3)
        x1, y1, x2, y2 = {"up": (cx, cy + dy, cx, cy - dy), "down": (cx, cy - dy, cx, cy + dy),
                          "left": (cx + dx, cy, cx - dx, cy), "right": (cx - dx, cy, cx + dx, cy)}[args["direction"]]
    else:
        x1, y1, x2, y2 = (int(args[k]) for k in ("x1", "y1", "x2", "y2"))
    dev.adb("shell", "input", "swipe", str(x1), str(y1), str(x2), str(y2), str(int(args.get("duration_ms", 300))))
    return settle(args, "after-swipe")


def t_type_text(args):
    check_lease(args)
    guard()
    if args.get("into_id") or args.get("into_text"):
        node = find(dump_nodes(), {"id": args.get("into_id"), "text": args.get("into_text")})
        dev.adb("shell", "input", "tap", *map(str, node["center"]))
        time.sleep(0.4)
    text = str(args["text"])
    # adb input text: spaces as %s, shell metacharacters escaped.
    escaped = re.sub(r"([\\'\"`$&|;<>()*?!#~{}\[\]])", r"\\\1", text).replace(" ", "%s")
    dev.adb("shell", "input", "text", escaped)
    if args.get("submit"):
        dev.adb("shell", "input", "keyevent", "KEYCODE_ENTER")
    return settle(args, "after-type")


def t_press_key(args):
    check_lease(args)
    guard()
    key = args["key"]
    dev.adb("shell", "input", "keyevent", KEYS.get(key, key if key.startswith("KEYCODE_") else ""))
    return settle(args, f"after-{key}")


def t_wait_for(args):
    deadline = time.monotonic() + min(int(args.get("timeout_s", 20)), 180)
    while True:
        try:
            node = find(dump_nodes(), args)
            if node is not None:
                break
        except ToolError:
            pass
        if time.monotonic() >= deadline:
            raise ToolError(f"Timed out waiting for {json.dumps(args)}")
        time.sleep(1)
    out = settle({"settle_ms": 300, "screenshot": args.get("screenshot", True)}, "waited")
    out[0]["text"] = f"Found {node['text'] or node['desc'] or node['id']!r} at {node['center']}. " + out[0]["text"]
    return out


def t_app_logs(args):
    package, _ = flavor(args)
    guard()
    lines = str(max(1, min(int(args.get("lines", 200)), 2000)))
    pid = dev.adb("shell", "pidof", package, check=False).split()
    parts = []
    if pid:
        parts.append(f"--- logcat for {package} pid {pid[0]} ---\n" +
                     dev.adb("logcat", "-d", "-v", "time", "--pid", pid[0], "-t", lines, check=False))
    else:
        parts.append(f"{package} is not running.")
    crash = dev.adb("logcat", "-d", "-b", "crash", "-v", "time", "-t", "80", check=False)
    if package in crash:
        parts.append("--- crash buffer ---\n" + crash)
    if args.get("exit_info") or not pid:
        parts.append("--- exit-info ---\n" + dev.adb("shell", "dumpsys", "activity", "exit-info", package,
                                                     check=False)[:6000])
    return "\n".join(parts)[-30000:]


S = {"type": "string"}
I = {"type": "integer"}
B = {"type": "boolean"}
FLAVOR = {"type": "string", "enum": ["real", "fake"], "description": "real = realEngine debug (default), fake = fakeEngine debug"}
WT = {"type": "string", "description": "absolute path of YOUR git worktree, so its build and app ID are used (default: the checkout this server runs from)"}
LANE = {"type": "string", "description": "your lane letter (C, U, N, F, Q, P, W); must match the AVD lease holder for actions"}
COMMON = {"lane": LANE, "screenshot": {**B, "description": "return a screenshot after the action (default true)"},
          "settle_ms": {**I, "description": "wait before the screenshot (default 800)"}}
SELECT = {"id": {**S, "description": "resource-id or testTag (with testTagsAsResourceId)"},
          "text": {**S, "description": "exact visible text"}, "desc": {**S, "description": "exact content description"},
          "text_contains": {**S, "description": "case-insensitive substring of text or description"},
          "index": {**I, "description": "which match, default 0"}}

TOOLS = {
    "avd_lease": (t_avd_lease, "Baseline AVD lease. status: who holds it and the queue. request: get it now if free, else join the queue (granted automatically when the holder releases or it expires). renew: holder extends (max 30 min while others queue). release: holder MUST release when device work is done.", {"action": {"type": "string", "enum": ["status", "request", "renew", "release"]}, "lane": LANE, "note": {**S, "description": "what the device time is for"}, "minutes": {**I, "description": "requested duration, default 45, max 180"}}),
    "avd_status": (t_avd_status, "Is the project AVD running and booted; lease holder; current user and focus; whether your worktree's app flavors are built, installed and running.", {"worktree": WT}),
    "avd_start": (t_avd_start, f"Start (or reuse) the project AVD {dev.AVD} on {dev.SERIAL} and wait for boot. Never touches other devices.", {"lane": LANE, "worktree": WT}),
    "app_install": (t_app_install, "Install the latest built debug APK with adb install -r (keeps app data). Build it first with Gradle.", {"flavor": FLAVOR, "worktree": WT, "lane": LANE}),
    "app_launch": (t_app_launch, "Launch MainActivity and return a screenshot. cold=true force-stops this app first.", {"flavor": FLAVOR, "worktree": WT, "cold": B, **COMMON}),
    "app_stop": (t_app_stop, "Force-stop only this app package.", {"flavor": FLAVOR, "worktree": WT, "lane": LANE}),
    "screenshot": (t_screenshot, "Capture the AVD screen. Returns the image and saves the full PNG under build/tooling/screens/.", {"label": {**S, "description": "short file label"}}),
    "ui_tree": (t_ui_tree, "List on-screen elements (class, id/testTag, text, description, flags, center, bounds) from uiautomator.", {"package": {**S, "description": "only this package"}, "all": {**B, "description": "include unlabeled containers"}}),
    "tap": (t_tap, "Tap an element by id/text/desc/text_contains (preferred) or by device-pixel x,y. long=true long-presses. Returns a screenshot.", {**SELECT, "x": I, "y": I, "long": B, **COMMON}),
    "swipe": (t_swipe, "Swipe by direction (up = scroll content down) or explicit device-pixel coordinates. Returns a screenshot.", {"direction": {"type": "string", "enum": ["up", "down", "left", "right"]}, "x1": I, "y1": I, "x2": I, "y2": I, "duration_ms": I, **COMMON}),
    "type_text": (t_type_text, "Type text into the focused field, or first tap a field by into_id/into_text. submit=true presses Enter.", {"text": S, "into_id": S, "into_text": S, "submit": B, **COMMON}, ["text"]),
    "press_key": (t_press_key, "Press a key: back, home, enter, tab, delete, menu, app_switch, escape, wakeup, dpad_up, dpad_down, or any KEYCODE_*.", {"key": S, **COMMON}, ["key"]),
    "wait_for": (t_wait_for, "Wait until an element matching id/text/desc/text_contains is on screen (timeout_s default 20), then screenshot.", {**SELECT, "timeout_s": I, "screenshot": B}),
    "app_logs": (t_app_logs, "Recent logcat for the app process, plus the crash buffer and exit-info when relevant. Review before sharing.", {"flavor": FLAVOR, "worktree": WT, "lines": I, "exit_info": B}),
}


def tool_list():
    out = []
    for name, spec in TOOLS.items():
        fn, desc, props = spec[:3]
        schema = {"type": "object", "properties": props}
        if len(spec) > 3:
            schema["required"] = spec[3]
        out.append({"name": name, "description": desc, "inputSchema": schema})
    return out


def run_tool(name, args):
    if name not in TOOLS:
        raise ToolError(f"Unknown tool {name}")
    result = TOOLS[name][0](args or {})
    return [{"type": "text", "text": result}] if isinstance(result, str) else result


# ---- transports ----------------------------------------------------------

def serve():
    out = sys.stdout
    sys.stdout = sys.stderr  # nothing else may write to the protocol stream

    def send(message):
        out.write(json.dumps(message) + "\n")
        out.flush()

    for line in sys.stdin:
        if not line.strip():
            continue
        try:
            request = json.loads(line)
        except json.JSONDecodeError:
            continue
        method, rid = request.get("method"), request.get("id")
        if rid is None:
            continue  # notification
        try:
            if method == "initialize":
                result = {"protocolVersion": request.get("params", {}).get("protocolVersion", "2025-06-18"),
                          "capabilities": {"tools": {}},
                          "serverInfo": {"name": f"torrent-harbor-avd-{dev.AVD_PROFILE}", "version": "1.1.0"},
                          "instructions": f"Controls only {dev.AVD} ({dev.SERIAL}), profile {dev.AVD_PROFILE}; it has its own lease. Prefer tap by id (testTag) or text "
                                          "from ui_tree over coordinates. Look at every screenshot before "
                                          "deciding the next step."}
            elif method == "tools/list":
                result = {"tools": tool_list()}
            elif method == "tools/call":
                params = request.get("params", {})
                try:
                    result = {"content": run_tool(params.get("name"), params.get("arguments")), "isError": False}
                except (ToolError, RuntimeError, subprocess.SubprocessError, KeyError, ValueError) as error:
                    result = {"content": [{"type": "text", "text": f"{type(error).__name__}: {error}"}], "isError": True}
            elif method == "ping":
                result = {}
            else:
                send({"jsonrpc": "2.0", "id": rid, "error": {"code": -32601, "message": f"Unknown method {method}"}})
                continue
            send({"jsonrpc": "2.0", "id": rid, "result": result})
        except Exception as error:  # keep the server alive
            send({"jsonrpc": "2.0", "id": rid, "error": {"code": -32603, "message": str(error)}})


def cli(argv):
    if argv[0] == "lease":
        sub = argv[1] if len(argv) > 1 else "status"
        if sub == "set" and len(argv) >= 3:  # coordinator/owner override
            minutes = 60
            rest = argv[3:]
            if rest and rest[0].isdigit():
                minutes, rest = int(rest[0]), rest[1:]
            _locked(lambda state: _grant(state, argv[2].upper(), " ".join(rest), minutes))
        elif sub == "clear":
            _locked(lambda state: state.update(holder=None))
        elif sub in ("request", "release", "renew"):
            print(t_avd_lease({"action": sub, "lane": argv[2] if len(argv) > 2 else "",
                               "note": " ".join(argv[3:])}))
            return 0
        print(json.dumps(lease(), indent=1))
        return 0
    if argv[0] == "tools":
        for tool in tool_list():
            print(f"{tool['name']}: {tool['description']}\n    args: {json.dumps(tool['inputSchema']['properties'])}")
        return 0
    if argv[0] != "call" or len(argv) < 2:
        print(__doc__)
        return 2
    try:
        content = run_tool(argv[1], json.loads(argv[2]) if len(argv) > 2 else {})
    except (ToolError, RuntimeError, subprocess.SubprocessError, KeyError, ValueError) as error:
        print(f"{type(error).__name__}: {error}", file=sys.stderr)
        return 1
    for item in content:
        if item["type"] == "text":
            print(item["text"])
    return 0


if __name__ == "__main__":
    sys.exit(cli(sys.argv[1:]) if len(sys.argv) > 1 else serve())
