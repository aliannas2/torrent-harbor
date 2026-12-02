#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Agent-friendly CLI for the isolated emulator tooling POC; no phone operations."""
import argparse
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import re
import shlex
import shutil
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
LOCK = json.loads((ROOT / "sources/toolchain-lock.json").read_text())
SDK = Path(os.environ.get("ANDROID_HOME", Path.home() / "Library/Android/sdk"))
OUT = ROOT / "build/tooling"
APP = LOCK["debug_application_id"]
# QBT_AVD selects the emulator profile: "baseline" (default, LOCK["emulator"]) or "lite"
# (LOCK["emulator_lite"]). Each profile has its own port, AVD and lease file.
AVD_PROFILE = os.environ.get("QBT_AVD", "baseline").strip().lower() or "baseline"
if AVD_PROFILE not in ("baseline", "lite"):
    raise SystemExit(f"QBT_AVD must be 'baseline' or 'lite', not {AVD_PROFILE!r}")
EMULATOR = LOCK["emulator"] if AVD_PROFILE == "baseline" else {**LOCK["emulator"], **LOCK["emulator_lite"]}
AVD = EMULATOR["avd_name"]
SERIAL = EMULATOR["serial"]
LEASE_FILE = Path.home() / ".cache/torrent-harbor" / (
    "avd-lease.json" if AVD_PROFILE == "baseline" else f"avd-lease-{AVD_PROFILE}.json")
APK = ROOT / "android/app/build/outputs/apk/realEngine/debug/app-realEngine-debug.apk"
FAKE_APP = APP.removesuffix(".debug") + ".fakeEngine.debug"
FAKE_APK = ROOT / "android/app/build/outputs/apk/fakeEngine/debug/app-fakeEngine-debug.apk"
FAKE_TEST_APK = ROOT / "android/app/build/outputs/apk/androidTest/fakeEngine/debug/app-fakeEngine-debug-androidTest.apk"
ADB = SDK / "platform-tools/adb"


def emit(event, **fields):
    print(json.dumps({"schema_version": 1, "time": datetime.now(timezone.utc).isoformat(),
                      "event": event, **fields}), flush=True)


def call(args, *, timeout=30, check=True):
    result = subprocess.run([str(x) for x in args], cwd=ROOT, capture_output=True,
                            text=True, timeout=timeout)
    if check and result.returncode:
        raise RuntimeError(f"Command failed ({result.returncode}): {args[0]}\n"
                           f"{result.stdout[-3000:]}{result.stderr[-3000:]}")
    return result.stdout.strip()


def adb(*args, timeout=30, check=True):
    return call([ADB, "-s", SERIAL, *args], timeout=timeout, check=check)


def current_user():
    """Foreground Android user; `adb install` covers every user but run-as/pm default to user 0."""
    return adb("shell", "am", "get-current-user").strip()


def run_as(*args, timeout=30, check=True):
    return adb("shell", "run-as", APP, "--user", current_user(), *args, timeout=timeout, check=check)


def digest(path):
    with path.open("rb") as file:
        return hashlib.file_digest(file, "sha256").hexdigest()


def property_is(path, key, expected):
    if not path.is_file():
        return False
    values = dict(line.split("=", 1) for line in path.read_text().splitlines() if "=" in line)
    return values.get(key) == str(expected)


def doctor():
    java_home = Path(os.environ["JAVA_HOME"])
    # java writes version to stderr.
    result = subprocess.run([str(java_home / "bin/java"), "-version"],
                            capture_output=True, text=True, timeout=15)
    java = (result.stderr or result.stdout).strip()
    checks = {
        "apple_silicon": call(["uname", "-m"]) == "arm64",
        "jdk": result.returncode == 0 and f'version "{LOCK["jdk"]["java_version"]}"' in java,
        "compile_sdk": (SDK / "platforms/android-35/android.jar").is_file(),
        "build_tools": (SDK / "build-tools/35.0.0/apksigner").is_file(),
        "adb": ADB.is_file(),
        "emulator": (SDK / "emulator/emulator").is_file() and property_is(
            SDK / "emulator/source.properties", "Pkg.Revision", LOCK["emulator"]["version"]),
        "system_image": (SDK / "system-images/android-35/default/arm64-v8a/system.img").is_file()
            and property_is(SDK / "system-images/android-35/default/arm64-v8a/source.properties",
                            "Pkg.Revision", LOCK["emulator"]["image_revision"]),
        "command_line_tools": property_is(SDK / "cmdline-tools/20.0/source.properties",
                                          "Pkg.Revision", LOCK["command_line_tools"]["revision"]),
        "gradle_wrapper": digest(ROOT / "android/gradle/wrapper/gradle-wrapper.jar")
            == LOCK["gradle"]["wrapper_sha256"],
        "gradle_distribution_pin": all(value in
            (ROOT / "android/gradle/wrapper/gradle-wrapper.properties").read_text()
            for value in (f'distributionSha256Sum={LOCK["gradle"]["distribution_sha256"]}',
                          LOCK["gradle"]["distribution_url"].replace(":", "\\:"))),
        "android_studio": Path("/Applications/Android Studio.app").is_dir(),
    }
    build_ready = all(checks[key] for key in
                      ("apple_silicon", "jdk", "compile_sdk", "build_tools", "adb", "gradle_wrapper",
                       "gradle_distribution_pin"))
    emit("doctor", ready=all(checks.values()), build_ready=build_ready, checks=checks, java=java,
         sdk=str(SDK), free_gib=round(shutil.disk_usage(ROOT).free / 2**30, 1),
         scope="ui_foundation_only", engine_state="FAILED", reason="engine not packaged")
    return build_ready


def build():
    if not doctor():
        raise RuntimeError("Tooling doctor failed. Inspect its checks before building.")
    log = OUT / "build.log"
    emit("build_started", log=str(log))
    with log.open("w") as file:
        result = subprocess.run([str(ROOT / "android/gradlew"), "--console=plain",
                                 ":app:assembleRealEngineDebug", ":app:lintRealEngineDebug"],
                                cwd=ROOT / "android", stdout=file, stderr=subprocess.STDOUT,
                                timeout=1200)
    if result.returncode:
        raise RuntimeError(f"Build failed; inspect {log}\n{log.read_text()[-4000:]}")
    emit("build_passed", apk=str(APK), apk_sha256=digest(APK), log=str(log))


def available():
    devices = call([ADB, "devices"])
    return any(line.split() == [SERIAL, "device"] for line in devices.splitlines())


def lease_holder():
    """Current unexpired AVD lease holder from scripts/avd_mcp.py's shared lease file, or None."""
    try:
        holder = json.loads(LEASE_FILE.read_text()).get("holder")
        if holder and datetime.fromisoformat(holder["expires_at"]) > datetime.now().astimezone():
            return holder
    except (OSError, ValueError, KeyError, TypeError, AttributeError):
        pass
    return None


def require_emulator(check_lease=True):
    holder = lease_holder() if check_lease else None
    if holder and os.environ.get("QBT_LANE", "").upper() != holder["lane"]:
        raise RuntimeError(f"AVD {AVD} is leased to lane {holder['lane']} until {holder['expires_at']}. "
                           "Request it with './scripts/avd-mcp.sh lease request <lane> <note>' (or the "
                           "avd_lease tool), then run with QBT_LANE=<lane>"
                           + (f" and QBT_AVD={AVD_PROFILE}." if AVD_PROFILE != "baseline" else ". "
                              "If the lite AVD is free, QBT_AVD=lite selects it."))
    if not available():
        raise RuntimeError("Project emulator unavailable; run './scripts/dev.sh emulator'.")
    name = adb("emu", "avd", "name").splitlines()[0]
    if name != AVD:
        raise RuntimeError(f"Port {SERIAL} belongs to another AVD; refusing to modify it.")
    if adb("shell", "getprop", "ro.product.cpu.abi") != "arm64-v8a":
        raise RuntimeError("Expected ARM64 emulator; refusing a different ABI.")


def emulator():
    binary = SDK / "emulator/emulator"
    if available():
        require_emulator()
        deadline = time.monotonic() + 240
        while adb("shell", "getprop", "sys.boot_completed") != "1":
            if time.monotonic() >= deadline:
                raise RuntimeError("Existing project emulator has not completed boot within 240 seconds.")
            time.sleep(2)
        adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
        adb("shell", "wm", "dismiss-keyguard")
        emit("emulator_reused", avd=AVD)
        return
    running = call([ADB, "devices"])
    if SERIAL in running:
        raise RuntimeError("Project port is occupied by an offline device; inspect before restarting.")
    if AVD not in call([binary, "-list-avds"]).splitlines():
        raise RuntimeError("Project AVD missing; follow docs/TOOLING.md to create it.")
    acceleration = call([binary, "-accel-check"])
    log = OUT / "emulator.log"
    with log.open("a") as file:
        process = subprocess.Popen([str(binary), "-avd", AVD, "-port", SERIAL.rsplit("-", 1)[1],
            "-no-snapshot-load", "-no-snapshot-save", "-no-boot-anim", "-no-audio",
            "-memory", str(EMULATOR.get("ram_mb", 2048)), "-gpu", "auto"], stdout=file, stderr=subprocess.STDOUT,
            start_new_session=True)
    emit("emulator_starting", avd=AVD, acceleration=acceleration, log=str(log))
    deadline = time.monotonic() + 240
    while time.monotonic() < deadline:
        if process.poll() is not None:
            raise RuntimeError(f"Emulator exited; inspect {log}")
        if available() and adb("shell", "getprop", "sys.boot_completed", check=False) == "1":
            require_emulator()
            adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
            adb("shell", "wm", "dismiss-keyguard")
            emit("emulator_booted", avd=AVD, api=adb("shell", "getprop", "ro.build.version.sdk"),
                 abi="arm64-v8a", page_size=adb("shell", "getconf", "PAGE_SIZE"))
            return
        time.sleep(2)
    raise RuntimeError(f"Emulator boot timed out; inspect {log}")


def nodes(package=APP):
    adb("shell", "uiautomator", "dump", "/data/local/tmp/qbt-tooling-ui.xml", timeout=30)
    xml = adb("shell", "cat", "/data/local/tmp/qbt-tooling-ui.xml")
    root = ET.fromstring(xml)
    # Retain only our visible app, never another app's screen content.
    return [node.attrib for node in root.iter("node") if node.get("package") == package]


def wait_ui(text, timeout=30):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        visible = nodes()
        if any(node.get("text") == text for node in visible):
            return visible
        time.sleep(1)
    raise RuntimeError(f"Expected UI text not visible: {text}")


def wait_tag(tag, timeout=30):
    """Compose test tag, exposed as the node resource-id by testTagsAsResourceId (docs/UI-TEST-TAGS.md)."""
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        match = next((node for node in nodes() if node.get("resource-id") == tag), None)
        if match is not None:
            return match
        time.sleep(1)
    raise RuntimeError(f"Expected UI tag not visible: {tag}")


def launch():
    output = adb("shell", "am", "start", "-W", "-n", f"{APP}/org.qbittorrent.android.MainActivity")
    if "Status: ok" not in output and "Status: timeout" not in output:
        raise RuntimeError(f"Activity launch failed: {output}")
    if "Status: timeout" in output:
        # am's wait expired. Confirm the actual app UI/process below before reporting success.
        emit("launch_wait_timeout", ui_verification_pending=True)
    wait_ui("FAILED")
    wait_ui("engine not packaged")
    pid = adb("shell", "pidof", APP)
    if not pid:
        raise RuntimeError("App process disappeared after launch.")
    emit("application_started", pid=pid, engine_state="FAILED", reason="engine not packaged")


def texts(visible):
    # Compose merges row semantics, so accessibility text can join several labels.
    return [value for node in visible for value in (node.get("text"), node.get("content-desc")) if value]


def wait_fake(predicate, description, timeout=30):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        visible = nodes(FAKE_APP)
        if predicate(texts(visible)):
            return visible
        time.sleep(1)
    raise RuntimeError(f"fakeEngine screen check: {description} not observed")


def tap(node):
    left, top, right, bottom = map(int, re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node["bounds"]).groups())
    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))


def fake_screen():
    """Labelled fakeEngine flavor only: Compose/instrumentation tests, then a UI dump of fixture rows."""
    require_emulator()
    log = OUT / "fake-build.log"
    emit("fake_build_started", log=str(log))
    with log.open("w") as file:
        result = subprocess.run([str(ROOT / "android/gradlew"), "--console=plain", ":app:assembleFakeEngineDebug",
                                 ":app:assembleFakeEngineDebugAndroidTest"], cwd=ROOT / "android",
                                stdout=file, stderr=subprocess.STDOUT, timeout=1200)
    if result.returncode:
        raise RuntimeError(f"fakeEngine build failed; inspect {log}\n{log.read_text()[-4000:]}")
    require_emulator()
    for apk in (FAKE_APK, FAKE_TEST_APK):
        if "Success" not in adb("install", "-r", str(apk), timeout=120):
            raise RuntimeError(f"Install failed: {apk.name}")
    output = adb("shell", "am", "instrument", "-w", f"{FAKE_APP}.test/androidx.test.runner.AndroidJUnitRunner",
                 timeout=600, check=False)
    (OUT / "fake-instrumentation.txt").write_text(output + "\n")
    # `am instrument` may exit zero on failures; trust only the JUnit summary.
    passed = re.search(r"^OK \((\d+) tests?\)", output, re.M)
    if not passed:
        raise RuntimeError(f"fakeEngine instrumentation failed; inspect {OUT / 'fake-instrumentation.txt'}\n{output[-3000:]}")
    emit("fake_instrumentation_passed", tests=int(passed.group(1)))
    # The first UI dump after instrumentation re-initialises UiAutomation and can take ~30 s.
    adb("shell", "uiautomator", "dump", "/data/local/tmp/qbt-tooling-ui.xml", timeout=120)
    adb("shell", "am", "force-stop", FAKE_APP)
    launched = adb("shell", "am", "start", "-W", "-n", f"{FAKE_APP}/org.qbittorrent.android.MainActivity")
    if "Status: ok" not in launched and "Status: timeout" not in launched:
        raise RuntimeError(f"fakeEngine launch failed: {launched}")
    wait_fake(lambda t: "FAILED" in t and "engine not packaged" in t, "FAILED / engine not packaged")
    visible = wait_fake(lambda t: "Open fixture transfer list (NO ENGINE)" in t, "fixture entry button")
    tap(next(node for node in visible if node.get("text") == "Open fixture transfer list (NO ENGINE)"))
    has = lambda t, value: any(value in item for item in t)
    wait_fake(lambda t: "FIXTURE DATA — NO ENGINE" in t and has(t, "FIXTURE Alpha downloading"), "labelled fixture rows")
    # Replayed fixture sequence: rid 2 updates Alpha to 57.0 %, rid 3 removes Foxtrot.
    final = wait_fake(lambda t: has(t, "57.0%") and not has(t, "FIXTURE Foxtrot queued") and has(t, "FIXTURE Bravo seeding"),
                      "partial update and removal", timeout=20)
    shown = texts(final)
    with (OUT / "fake-screen.png").open("wb") as file:
        subprocess.run([str(ADB), "-s", SERIAL, "exec-out", "screencap", "-p"], stdout=file, check=True, timeout=30)
    details = fake_details(final, has)
    report = {"passed": True, "flavor": "fakeEngine", "data": "bundled synthetic fixtures; no engine",
              "engine_state": "FAILED", "reason": "engine not packaged", "instrumentation_tests": int(passed.group(1)),
              "fixture_rows_visible": sorted({t.split(",")[0] for t in shown if t.startswith("FIXTURE ")}),
              "details_tabs_checked": details,
              "apk_sha256": digest(FAKE_APK), "api": adb("shell", "getprop", "ro.build.version.sdk"),
              "abi": adb("shell", "getprop", "ro.product.cpu.abi"), "screenshot": str(OUT / "fake-screen.png")}
    (OUT / "fake-screen.json").write_text(json.dumps(report, indent=2) + "\n")
    emit("fake_screen_passed", **report)


def fake_details(visible, has):
    """UI-5: tap the labelled Alpha fixture row and check each Details tab; actions are not sent anywhere."""
    tap(next(node for node in visible if any("FIXTURE Alpha downloading" in v for v in texts([node]))))
    wait_fake(lambda t: "FIXTURE DATA — NO ENGINE" in t and "General" in t and "Back" in t
              and has(t, "FIXTURE Alpha downloading") and "Reannounce" in t, "fixture Details General")
    checks = [("Files", lambda t: has(t, "track01.flac") and has(t, "cover.jpg")),
              # Sticky DHT/PeX/LSD rows have no actions; the first real tracker shows Edit, the second Not working.
              ("Trackers", lambda t: has(t, "** [DHT] **") and "Edit" in t and "Not working" in t),
              # torrentPeers fixture: rid 0 full list, then a delta that removes client C and updates client A.
              ("Peers", lambda t: has(t, "FIXTURE client A") and has(t, "40.0 KiB/s") and not has(t, "FIXTURE client C"))]
    for tab, predicate in checks:
        tap(next(node for node in nodes(FAKE_APP) if node.get("text") == tab or node.get("content-desc") == tab))
        wait_fake(lambda t: "FIXTURE DATA — NO ENGINE" in t and predicate(t), f"fixture Details {tab}", timeout=20)
    with (OUT / "fake-details.png").open("wb") as file:
        subprocess.run([str(ADB), "-s", SERIAL, "exec-out", "screencap", "-p"], stdout=file, check=True, timeout=30)
    return ["General"] + [tab for tab, _ in checks]


def add_intents():
    """UI-4 on the default realEngine APK: external add intents open the gated confirmation; nothing is added."""
    require_emulator()
    if not APK.exists():
        raise RuntimeError("Build and run the POC before add-intent checks.")
    magnet = "magnet:?xt=urn:btih:" + "c" * 40 + "&dn=FIXTURE%20intent"
    view = lambda uri: ["-a", "android.intent.action.VIEW", "-d", uri]
    send = lambda text: ["-a", "android.intent.action.SEND", "-t", "text/plain", "--es", "android.intent.extra.TEXT", text]
    notice = "Opened from another app. Nothing is added until you tap Add."
    https_reject = "Only https:// links are supported."
    # Implicit intents restricted to our package (-p), so the manifest filters are what resolve them.
    cases = [
        ("view_magnet", view(magnet), ["FIXTURE intent", notice, "Your input is kept. Start the engine to preview and add it."]),
        ("view_malformed_magnet", view("magnet:?xt=urn:btih:FIXTURE"), ["That magnet link is malformed."]),
        ("send_https", send("https://example.invalid/FIXTURE.torrent?passkey=FIXTURE-secret"),
         ["example.invalid/FIXTURE.torrent", notice]),
        ("send_http", send("http://example.invalid/FIXTURE.torrent"), [https_reject]),
        ("send_ftp", send("ftp://example.invalid/FIXTURE.torrent"), [https_reject]),
    ]
    adb("shell", "am", "force-stop", APP)
    results = []
    for name, extras, expected in cases:
        output = adb("shell", " ".join(shlex.quote(part) for part in ["am", "start", "-W", "-p", APP, *extras]))
        if "Error" in output or ("Status: ok" not in output and "Status: timeout" not in output):
            raise RuntimeError(f"{name}: intent did not resolve to the app: {output}")
        # Accepted inputs wait behind the engine gate; rejected inputs keep nothing pending, so no gate is shown.
        accepted = notice in expected
        required = expected + (["FAILED", "engine not packaged"] if accepted else [])
        deadline = time.monotonic() + 30
        while True:
            shown = texts(nodes())
            if all(value in shown for value in required) or time.monotonic() > deadline:
                break
            time.sleep(1)
        missing = [value for value in required if value not in shown]
        if missing:
            raise RuntimeError(f"{name}: expected UI text missing: {missing}")
        if not accepted and any(value in shown for value in [notice, "Your input is kept. Start the engine to preview and add it."]):
            raise RuntimeError(f"{name}: rejected input was kept as pending")
        if "Add" in shown:
            raise RuntimeError(f"{name}: Add button visible while the engine is FAILED")
        if any("FIXTURE-secret" in value for value in shown):
            raise RuntimeError(f"{name}: link query string displayed")
        if name == "view_magnet":
            with (OUT / "add-intents.png").open("wb") as file:
                subprocess.run([str(ADB), "-s", SERIAL, "exec-out", "screencap", "-p"], stdout=file, check=True, timeout=30)
        visible = nodes()
        cancel = next((node for node in visible if node.get("text") == "Cancel"), None)
        if cancel is None:
            raise RuntimeError(f"{name}: Cancel not visible")
        tap(cancel)
        results.append({"case": name, "outcome": "gated_confirmation" if accepted else "rejected", "add_button_visible": False})
        emit("add_intent_checked", case=name)
    staged = run_as("ls", "cache/import", check=False)
    if staged and "No such file" not in staged:
        raise RuntimeError(f"Staged import files left behind: {staged}")
    logs = adb("logcat", "-d", "-v", "brief", "-b", "main", "QbtTooling:I", "*:S")
    intents = [line for line in logs.splitlines() if '"event":"add_intent"' in line]
    report = {"passed": True, "apk": "realEngine debug (default)", "engine_state": "FAILED", "reason": "engine not packaged",
              "cases": results, "add_intent_events": len(intents), "staged_files_after_cancel": 0,
              "torrents_added": "none possible: no engine; Add button absent", "apk_sha256": digest(APK),
              "api": adb("shell", "getprop", "ro.build.version.sdk"), "abi": adb("shell", "getprop", "ro.product.cpu.abi"),
              "screenshot": str(OUT / "add-intents.png")}
    (OUT / "add-intents.json").write_text(json.dumps(report, indent=2) + "\n")
    emit("add_intents_passed", **report)


def run():
    emulator()
    build()
    require_emulator()
    result = adb("install", "-r", str(APK), timeout=120)
    if "Success" not in result:
        raise RuntimeError(f"APK install failed: {result}")
    launch()


def diagnose():
    require_emulator()
    pid = adb("shell", "pidof", APP, check=False)
    visible = nodes() if pid else []
    ready = any(node.get("text") == "engine not packaged" for node in visible)
    # Fixed-tag events only. No tracker URLs, other app logs or broad device dumps.
    logs = adb("logcat", "-d", "-v", "brief", "-b", "main", "QbtTooling:I", "*:S")
    snapshot = {"process_running": bool(pid), "foreground_ready": ready,
                "engine_state": "FAILED", "reason": "engine not packaged", "apk_sha256": digest(APK) if APK.exists() else None,
                "toolchain_lock_sha256": digest(ROOT / "sources/toolchain-lock.json"),
                "app_events": logs.splitlines()[-150:]}
    snapshot["exit_info"] = adb("shell", "dumpsys", "activity", "exit-info", APP)
    (OUT / "meminfo.txt").write_text(adb("shell", "dumpsys", "meminfo", APP, check=False) + "\n")
    (OUT / "diagnostics.json").write_text(json.dumps(snapshot, indent=2) + "\n")
    emit("diagnostics", **snapshot)
    if ready:
        with (OUT / "screenshot.png").open("wb") as file:
            subprocess.run([str(ADB), "-s", SERIAL, "exec-out", "screencap", "-p"],
                           stdout=file, check=True, timeout=30)
    return snapshot


def smoke():
    require_emulator()
    if not APK.exists():
        raise RuntimeError("Build and run the POC before smoke checks.")
    for attempt in range(3):
        adb("shell", "am", "force-stop", APP)
        launch()
        emit("cold_start_passed", attempt=attempt + 1)
    # The self-check lives in Engine -> Diagnostics, opened from the engine status chip.
    tap(wait_tag("shell.engine_chip"))
    tap(wait_tag("engine.self_check"))
    wait_ui("Self-check passed")
    pid_before = adb("shell", "pidof", APP)
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    launch()
    wait_ui("Self-check passed")
    if adb("shell", "pidof", APP) != pid_before:
        raise RuntimeError("Process changed during background/return smoke test.")
    snapshot = diagnose()
    events = [json.loads(line[line.index("{"):]) for line in snapshot["app_events"]
              if "{" in line and re.search(r"\(\s*" + re.escape(pid_before) + r"\)", line)]
    if not any(event.get("engine_state") == "FAILED" and event.get("reason") == "engine not packaged" for event in events):
        raise RuntimeError("Current process has no structured missing-engine event.")
    if not any(event.get("event") == "self_check" and event.get("result") == "passed" for event in events):
        raise RuntimeError("Self-check UI passed but the current process has no structured success event.")
    report = {"passed": True, "cold_starts": 3, "storage_self_check": "passed",
              "structured_log_check": "passed",
              "background_return": "passed", "scope": "emulator_ui_foundation_only",
              "api": adb("shell", "getprop", "ro.build.version.sdk"),
              "abi": adb("shell", "getprop", "ro.product.cpu.abi"),
              "page_size": adb("shell", "getconf", "PAGE_SIZE"), **snapshot}
    (OUT / "smoke.json").write_text(json.dumps(report, indent=2) + "\n")
    emit("smoke_passed", report=str(OUT / "smoke.json"), screenshot=str(OUT / "screenshot.png"))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=["doctor", "build", "emulator", "run", "smoke",
                                            "diagnose", "watch", "logs", "studio", "e2e", "fake-screen",
                                            "add-intents"])
    parser.add_argument("--samples", type=int, default=60, help="watch samples (1–360)")
    parser.add_argument("--interval", type=int, default=10, help="seconds between samples (5–60)")
    parser.add_argument("--acceptance-id", action="append",
                        choices=["A01", "A02", "A03", "A04", "A05", "A06", "A07", "A08", "A11", "A13", "A14", "A15"],
                        help="e2e only: focused follow-up; repeat for multiple IDs")
    args = parser.parse_args()
    OUT.mkdir(parents=True, exist_ok=True)
    if args.command == "e2e":
        from e2e import run as acceptance_run
        return acceptance_run(args.acceptance_id)
    elif args.command == "watch":
        if not 1 <= args.samples <= 360 or not 5 <= args.interval <= 60:
            parser.error("Use 1–360 samples and 5–60 second intervals.")
        require_emulator()
        log = OUT / "monitor.jsonl"
        for index in range(args.samples):
            pid = adb("shell", "pidof", APP, check=False)
            status = {"schema_version": 1, "time": datetime.now(timezone.utc).isoformat(),
                      "process_running": bool(pid), "engine_state": "FAILED", "reason": "engine not packaged"}
            if not pid:
                status["exit_info"] = adb("shell", "dumpsys", "activity", "exit-info", APP)
            with log.open("a") as file:
                file.write(json.dumps(status) + "\n")
            emit("monitor", **status)
            if index + 1 < args.samples:
                time.sleep(args.interval)
    elif args.command == "logs":
        require_emulator()
        subprocess.run([str(ADB), "-s", SERIAL, "logcat", "-v", "brief", "QbtTooling:I", "*:S"], check=True)
    elif args.command == "studio":
        call(["open", "-a", "Android Studio", str(ROOT / "android")])
        emit("studio_opened", project=str(ROOT / "android"))
    else:
        result = globals()[args.command.replace("-", "_")]()
        if args.command == "doctor" and not result:
            return 1
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (RuntimeError, OSError, subprocess.SubprocessError, ET.ParseError) as error:
        emit("error", message=str(error))
        sys.exit(1)
    except KeyboardInterrupt:
        emit("interrupted")
        sys.exit(130)
