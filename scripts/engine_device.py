#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""M3-engine-start device check on the named ARM64 AVD only (no phone, no transfers).

Installs the engine APK that `android_engine.py apk` verified, cold-launches it and checks:
authenticated identity (service engine_api_ready after Bearer-authenticated app/version and
app/webapiVersion), loopback-only listener, unauthenticated/Host/CSRF rejections from the host
through `adb forward`, sensitive-value absence in Logcat, graceful Stop with confirmed save and
:engine process exit, and a restart in a fresh :engine process with new session credentials.
Evidence: build/tooling/engine/ (QbtEngine events are schema-limited; no credentials are written).
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys
import time
import urllib.error
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))
import dev  # noqa: E402
from dev import APP, adb, emit, nodes, require_emulator, tap  # noqa: E402

EVIDENCE = ROOT / "build/tooling/engine"
MANIFEST = ROOT / "build/m2-android/manifest.json"
ENGINE_PROCESS = f"{APP}:engine"
CONFIG = "no_backup/engine/qBittorrent/config/qBittorrent.conf"
NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"
ENGINE_LOG = "no_backup/engine/qBittorrent/data/logs/qbittorrent.log"
HOST_TEST_COMMANDS = ("am instrument", "connectedAndroidTest", "scripts/dev.py", "dev.sh run",
                      "dev.sh smoke")


def instrumentation_busy(processes_dump, commands):
    """Reasons another session is actively testing. A cached test process that lingers after a
    finished run is idle; an ActivityManager instrumentation record or live host command is not."""
    reasons = [f"active instrumentation: {line.strip()}" for line in processes_dump.splitlines()
               if re.search(r"\binstr=|Active instrumentation", line)]
    reasons += [f"host command: {marker}" for marker in HOST_TEST_COMMANDS
                if any(marker in command for command in commands)]
    return reasons


def host_commands():
    out = subprocess.run(["ps", "-ax", "-o", "command="], capture_output=True, text=True,
                         check=False).stdout
    return [line for line in out.splitlines() if "engine_device.py" not in line]


def device_epoch():
    return float(adb("shell", "date", "+%s.%N")[:14])


def events_since(since):
    out = adb("logcat", "-d", "-v", "epoch", "-s", "QbtEngine:I", timeout=60)
    found = []
    for line in out.splitlines():
        match = re.match(r"\s*(\d+\.\d+)\s+(\d+)\s+\d+\s+I QbtEngine\s*:\s*(\{.*\})\s*$", line)
        if match and float(match.group(1)) >= since:
            event = json.loads(match.group(3))
            found.append(dict(event, logcat_pid=int(match.group(2))))
    return found


def wait_event(since, predicate, description, timeout=45, fail=None):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        events = events_since(since)
        if fail and any(fail(e) for e in events):
            raise RuntimeError(f"{description}: failure event observed: "
                               f"{[e for e in events if fail(e)][-1]}")
        hits = [e for e in events if predicate(e)]
        if hits:
            return hits[-1], events
        time.sleep(1)
    raise RuntimeError(f"{description}: not observed within {timeout}s")


def failed(event):
    return event.get("state") == "FAILED" or event.get("event") == "engine_error"


def wait_text(text, timeout=30, package=APP):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        visible = nodes(package)
        for node in visible:
            # SystemUI renders notification action labels in upper case.
            if node.get("text") == text or (package != APP and (node.get("text") or "").casefold()
                                            == text.casefold()):
                return node
        time.sleep(1)
    raise RuntimeError(f"UI text not visible: {text}")


def screenshot(name):
    adb("shell", "screencap", "-p", "/data/local/tmp/qbt-engine.png")
    adb("pull", "/data/local/tmp/qbt-engine.png", str(EVIDENCE / name))
    adb("shell", "rm", "/data/local/tmp/qbt-engine.png")


def engine_pid():
    return adb("shell", "pidof", ENGINE_PROCESS, check=False).strip()


def read_config():
    text = dev.run_as("cat", CONFIG)
    section, values = None, {}
    for line in text.splitlines():
        line = line.strip()
        if line.startswith("["):
            section = line.strip("[]")
        elif "=" in line and section == "WebUI":
            key, value = line.split("=", 1)
            values[key] = value
    return values


def config_problems(values):
    want = {"Enabled": "true", "Address": "127.0.0.1", "LocalHostAuth": "true",
            "AuthSubnetWhitelistEnabled": "false", "CSRFProtection": "true",
            "HostHeaderValidation": "true", "ServerDomains": "127.0.0.1", "UseUPnP": "false",
            "AlternativeUIEnabled": "false", "ReverseProxySupportEnabled": "false",
            "HTTPS\\Enabled": "false"}
    problems = [f"{k}={values.get(k)}" for k, v in want.items() if values.get(k) != v]
    if not re.fullmatch(r"[A-Za-z0-9_-]{16}", values.get("Username", "")):
        problems.append("Username is not a 16-character session name")
    if not values.get("Password_PBKDF2", "").startswith('"@ByteArray('):
        problems.append("no PBKDF2 password hash stored")
    return problems


def listeners(port):
    """Local addresses in LISTEN state for this TCP port, from /proc/net/tcp{,6}."""
    found = []
    for table in ("/proc/net/tcp", "/proc/net/tcp6"):
        out = adb("shell", "cat", table, check=False)
        for line in out.splitlines()[1:]:
            fields = line.split()
            if len(fields) > 3 and fields[3] == "0A":
                address, hex_port = fields[1].split(":")
                if int(hex_port, 16) == port:
                    found.append(address)
    return found


def http(port, path, method="GET", headers=None, body=None):
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    request = urllib.request.Request(f"http://127.0.0.1:{port}{path}", method=method,
                                     data=body, headers=headers or {})
    try:
        with opener.open(request, timeout=5) as response:
            return response.status, response.read(200).decode("utf-8", "replace")
    except urllib.error.HTTPError as error:
        return error.code, error.read(200).decode("utf-8", "replace")


def protection_probes(device_port):
    host_port = int(adb("forward", "tcp:0", f"tcp:{device_port}"))
    try:
        unauth = http(host_port, "/api/v2/app/version")
        bad_host = http(host_port, "/api/v2/app/version",
                        headers={"Host": f"evil.example:{device_port}"})
        csrf = http(host_port, "/api/v2/auth/login", method="POST",
                    headers={"Origin": "http://evil.example",
                             "Content-Type": "application/x-www-form-urlencoded"},
                    body=b"username=probe&password=probe")
        bad_login = http(host_port, "/api/v2/auth/login", method="POST",
                         headers={"Content-Type": "application/x-www-form-urlencoded"},
                         body=b"username=probe&password=probe")
    finally:
        adb("forward", "--remove", f"tcp:{host_port}", check=False)
    result = {"unauthenticated_app_version": unauth[0], "foreign_host_header": bad_host[0],
              "cross_origin_login": csrf[0], "wrong_credentials_login": bad_login[0]}
    problems = [f"{k} returned {v}" for k, v in result.items() if v == 200]
    if "5.3.0" in unauth[1] or "Ok." in csrf[1] or "Ok." in bad_login[1]:
        problems.append("a probe received engine data or a session")
    return result, problems


def scan_logs(since, secrets):
    out = adb("logcat", "-d", "-v", "epoch", timeout=60)
    lines = [l for l in out.splitlines()
             if (m := re.match(r"\s*(\d+\.\d+)", l)) and float(m.group(1)) >= since]
    hits = {name: sum(value in l for l in lines) for name, value in secrets.items() if value}
    return len(lines), hits


def session(since, label):
    """Wait for RUNNING with authenticated identity; verify config, listener and probes."""
    ready, events = wait_event(since, lambda e: e.get("event") == "engine_api_ready",
                               f"{label} engine_api_ready", fail=failed)
    native = [e for e in events if e.get("component") == "native"]
    pid = engine_pid()
    problems = []
    if not pid or str(ready["pid"]) != pid:
        problems.append(f"engine_api_ready pid {ready['pid']} is not the :engine process {pid}")
    if (ready.get("engine_version"), ready.get("api_version")) != ("5.3.0", "2.16.2"):
        problems.append(f"identity {ready.get('engine_version')} / {ready.get('api_version')}")
    for name in ("engine_start_accepted", "engine_tls_ready"):
        if not any(e["event"] == name for e in native):
            problems.append(f"native {name} missing")
    if not any(e["event"] == "engine_state" and e["state"] == "RUNNING" for e in native):
        problems.append("native RUNNING missing")
    # A RUNNING engine routes the app to the live transfer list; the speed header comes from the
    # authenticated sync/maindata response, and the empty profile has no rows.
    wait_text("No torrents")
    wait_text("\u2193 0 B/s")
    screenshot(f"{label}-running.png")
    values = read_config()
    problems += config_problems(values)
    port = int(values["Port"])
    bound = listeners(port)
    if bound != ["0100007F"]:
        problems.append(f"listener addresses {bound} (expected 127.0.0.1 only)")
    probes, probe_problems = protection_probes(port)
    problems += probe_problems
    log = dev.run_as("cat", ENGINE_LOG, check=False)
    engine_log = {"listening_on_loopback": "WebUI: Now listening on IP: 127.0.0.1" in log,
                  "temporary_password_text": "temporary password" in log.lower()}
    if not engine_log["listening_on_loopback"] or engine_log["temporary_password_text"]:
        problems.append(f"engine log {engine_log}")
    ca = next((e.get("ca_anchors") for e in native if e["event"] == "engine_tls_ready"), None)
    summary = {"pid": int(pid) if pid else None, "identity": [ready.get("engine_version"),
               ready.get("api_version")], "abi": ready.get("ABI"),
               "lock_sha256": ready.get("lock_sha256"), "ca_anchors": ca,
               "listener": "127.0.0.1 only" if bound == ["0100007F"] else bound,
               "probes": probes, "engine_log": engine_log,
               "start_to_ready_ms": ready["elapsed_ms"],
               "username_sha256_12": hashlib.sha256(values["Username"].encode()).hexdigest()[:12]}
    return summary, values["Username"], events, problems


def stop(since, label):
    # Exercise the notification action; M4 separately checks the in-app action with permission denied.
    adb("shell", "cmd", "statusbar", "expand-notifications")
    try:
        tap(wait_text("Stop engine", package="com.android.systemui"))
    finally:
        adb("shell", "cmd", "statusbar", "collapse")
    stopped, events = wait_event(since, lambda e: e.get("event") == "engine_stopped"
                                 and e.get("component") == "native", f"{label} native stop",
                                 timeout=20, fail=failed)
    service = wait_event(since, lambda e: e.get("component") == "service"
                         and e.get("state") == "STOPPED", f"{label} service STOPPED", timeout=20)[0]
    deadline = time.monotonic() + 15
    while engine_pid() and time.monotonic() < deadline:
        time.sleep(0.5)
    requested = next((e for e in events if e["event"] == "engine_stop_requested"), None)
    problems = []
    if not stopped.get("saved") or stopped.get("exit_code") != 0:
        problems.append(f"native stop exit_code={stopped.get('exit_code')} saved={stopped.get('saved')}")
    if engine_pid():
        problems.append(":engine process still alive after stop")
    wait_text("STOPPED")
    screenshot(f"{label}-stopped.png")
    return {"exit_code": stopped.get("exit_code"), "saved": stopped.get("saved"),
            "stop_to_stopped_ms": stopped["elapsed_ms"] - requested["elapsed_ms"] if requested else None,
            "service_state": service["state"], "process_exited": not engine_pid()}, problems


def check():
    require_emulator()
    busy = instrumentation_busy(adb("shell", "dumpsys", "activity", "processes", check=False),
                                host_commands())
    if busy:
        raise RuntimeError(f"Emulator busy ({'; '.join(busy)}); wait for that session to finish")
    manifest = json.loads(MANIFEST.read_text())
    apk = ROOT / manifest["engine_apk"]["apk"]
    if dev.digest(apk) != manifest["engine_apk"]["sha256"]:
        raise RuntimeError("APK differs from the verified engine APK; rerun android_engine.py apk")
    EVIDENCE.mkdir(parents=True, exist_ok=True)
    page_size = adb("shell", "getconf", "PAGE_SIZE")
    since = device_epoch()
    if "Success" not in adb("install", "-r", str(apk), timeout=300):
        raise RuntimeError("Engine APK install failed")
    # Grant POST_NOTIFICATIONS to exercise the notification action, then restore the prior state.
    user = dev.current_user()
    granted_before = notifications_granted(adb("shell", "dumpsys", "package", APP), user)
    adb("shell", "pm", "grant", "--user", user, APP, NOTIFICATIONS)
    try:
        return run_sessions(since, apk, manifest, page_size)
    finally:
        if not granted_before:
            adb("shell", "pm", "revoke", "--user", user, APP, NOTIFICATIONS, check=False)


def notifications_granted(package_dump, user):
    """POST_NOTIFICATIONS state in the per-user block of `dumpsys package` for [user] only."""
    block = re.search(rf"^\s+User {re.escape(user)}:.*?(?=^\s+User \d+:|\Z)", package_dump, re.M | re.S)
    return bool(block) and "POST_NOTIFICATIONS: granted=true" in block.group(0)


def wait_settled(timeout=240):
    """After install, let dexopt/verification finish so the 20 s readiness deadline measures
    engine startup rather than a CPU-starved guest. Returns seconds waited and the final load."""
    start = time.monotonic()
    while True:
        compiling = adb("shell", "pidof", "dex2oat64", "dex2oat", check=False).strip()
        load = float(adb("shell", "cat", "/proc/loadavg").split()[0])
        if (not compiling and load < 2.5) or time.monotonic() - start > timeout:
            return {"waited_s": round(time.monotonic() - start), "loadavg_1m": load,
                    "dexopt_running": bool(compiling)}
        time.sleep(5)


def launch():
    adb("shell", "am", "start", "-W", "-n", f"{APP}/org.qbittorrent.android.MainActivity", timeout=60)


def run_sessions(since, apk, manifest, page_size):
    adb("shell", "am", "force-stop", APP)
    settled = wait_settled()
    launch()
    first, username1, _, problems = session(since, "first")
    stop1, stop_problems = stop(since, "first")
    problems += stop_problems
    restart_since = device_epoch()
    # User path: leave the app, then open it again; a fresh activity starts the engine on launch.
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(2)
    launch()
    second, username2, _, second_problems = session(restart_since, "restart")
    problems += second_problems
    if second["pid"] == first["pid"]:
        problems.append("restart reused the :engine process")
    if username1 == username2:
        problems.append("restart reused the session username")
    stop2, stop_problems = stop(restart_since, "restart")
    problems += stop_problems
    events = events_since(since)
    (EVIDENCE / "engine-events.jsonl").write_text("".join(json.dumps(e) + "\n" for e in events))
    lines, hits = scan_logs(since, {"username_first": username1, "username_second": username2,
                                    "pbkdf2_hash": "@ByteArray(", "profile_path": "no_backup/engine",
                                    "temporary_password": "temporary password"})
    if any(hits.values()):
        problems.append(f"sensitive values in Logcat: {hits}")
    result = {"passed": not problems, "problems": problems, "avd": dev.AVD, "page_size": page_size,
              "apk_sha256": manifest["engine_apk"]["sha256"], "settled_before_launch": settled,
              "notification_permission": "granted for this run, prior state restored", "first": first, "first_stop": stop1,
              "restart": second, "restart_stop": stop2, "qbtengine_events": len(events),
              "logcat_lines_scanned": lines, "sensitive_hits": hits}
    (EVIDENCE / "engine-check.json").write_text(json.dumps(result, indent=2) + "\n")
    emit("engine_check", **result)
    if problems:
        raise RuntimeError("engine device check failed:\n  " + "\n  ".join(problems))


if __name__ == "__main__":
    argparse.ArgumentParser(description=__doc__).parse_args()
    try:
        check()
    except RuntimeError as error:
        emit("engine_check_failed", error=str(error))
        sys.exit(1)
