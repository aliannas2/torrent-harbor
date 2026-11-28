#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Verify live Settings and Log on the named ARM64 AVD with a staged engine APK."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import zipfile

import dev
import engine_device

ROOT = dev.ROOT
OUT = ROOT / "build/ui6-live/report.json"
STAGE = ROOT / "build/m2-android/engine-stage/stage.json"
TEST_APK = ROOT / "android/app/build/outputs/apk/androidTest/realEngine/debug/app-realEngine-debug-androidTest.apk"
TEST = "org.qbittorrent.android.LiveSettingsLogTest"
RUNNER = f"{dev.APP}.test/androidx.test.runner.AndroidJUnitRunner"

STATUS = re.compile(
    r"^INSTRUMENTATION_STATUS: qbt_ui6 *= *"
    r"([a-z_]+(?: [a-z_]+=(?:true|false|-?\d+|5\.3\.0|2\.16\.2))*)$",
    re.MULTILINE,
)
EXPECTED = {
    "authenticated", "settings_baseline", "settings_changed", "settings_restored",
    "log_initial", "log_delta", "redacted_copy", "normal_stop", "restart", "fresh_settings", "fresh_log", "complete",
}


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def verify_stage(apk):
    libraries = json.loads(STAGE.read_text())["libraries"]
    require("libqbtengine.so" in libraries, "Stage does not contain the genuine JNI library")
    with zipfile.ZipFile(apk) as bundle:
        for name, info in libraries.items():
            library = bundle.read(f"lib/arm64-v8a/{name}")
            require(hashlib.sha256(library).hexdigest() == info["sha256"],
                    "APK native libraries do not match the verified stage")


def installed_digest():
    entry = dev.adb("shell", "pm", "path", dev.APP, check=False)
    match = re.fullmatch(r"package:(/data/app/[A-Za-z0-9_/=~.+-]+/base\.apk)", entry)
    if not match:
        return None
    result = dev.adb("shell", "sha256sum", match[1], check=False)
    digest = result.split(maxsplit=1)[0] if result else ""
    return digest if re.fullmatch(r"[a-f0-9]{64}", digest) else None


def save(report):
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")


def budget_unset():
    return dev.adb("shell", "device_config", "get", "activity_manager",
                   "data_sync_fgs_timeout_duration") == "null"


def run(apk, digest, test_apk, report):
    require(dev.digest(apk) == digest, "Host APK SHA-256 mismatch")
    verify_stage(apk)
    dev.require_emulator()
    require(dev.adb("shell", "getprop", "ro.build.version.sdk") == "35", "Expected API 35")
    require(dev.adb("shell", "getconf", "PAGE_SIZE") == "4096", "Expected 4 KB pages")
    require(budget_unset(), "Android dataSync timeout override must be unset")
    require(not engine_device.engine_pid(), "Stop the existing engine before starting instrumentation")
    busy = engine_device.instrumentation_busy(
        dev.adb("shell", "dumpsys", "activity", "processes"), engine_device.host_commands())
    require(not busy, "Named AVD already has active tooling or instrumentation")
    require(test_apk.is_file(), "Build the realEngineDebug instrumentation APK first")
    report.update(avd=dev.AVD, api=35, page_bytes=4096, apk_sha256=digest, stage_matched=True)
    if installed_digest() != digest:
        require("Success" in dev.adb("install", "-r", apk, timeout=180), "Engine APK install failed")
    require(installed_digest() == digest, "Installed engine APK SHA-256 mismatch")
    report["installed_sha256"] = digest
    require("Success" in dev.adb("install", "-r", test_apk, timeout=180), "Test APK install failed")
    report["instrumentation_sha256"] = dev.digest(test_apk)
    report["settled"] = engine_device.wait_settled()
    windows = dev.adb("shell", "dumpsys", "window")
    require(not any("mCurrentFocus=" in line and "Application Not Responding:" in line
                    for line in windows.splitlines()), "Dismiss the emulator's system dialog before testing clipboard")
    save(report)
    print("Installed APK SHA-256 verified. Starting live instrumentation.", flush=True)
    try:
        # The instrumentation stream can contain assertion diagnostics with visible rows.
        # Keep it in memory and publish only the fixed, numeric/boolean test checkpoints.
        result = dev.adb("shell", "am", "instrument", "-w", "-r", "-e", "class", TEST,
                         "-e", "ui6Live", "true", RUNNER, timeout=360, check=False)
    except subprocess.TimeoutExpired as exc:
        result = (exc.stdout or b"").decode("utf-8", errors="replace")
        report["instrumentation_deadline_exceeded"] = True
    finally:
        report["budget_override_unset"] = budget_unset()
    report["checkpoints"] = STATUS.findall(result)
    report["failure_type"] = next(iter(re.findall(
        r"^INSTRUMENTATION_STATUS: stack *= *([\w.]+)(?::|$)", result, re.MULTILINE)), None)
    names = {event.split()[0] for event in report["checkpoints"]}
    require(report["budget_override_unset"], "Android dataSync timeout override changed")
    require(re.search(r"^INSTRUMENTATION_CODE: -1$", result, re.MULTILINE)
            and re.search(r"^INSTRUMENTATION_STATUS_CODE: 0$", result, re.MULTILINE)
            and not re.search(r"^INSTRUMENTATION_STATUS_CODE: -[1-9]", result, re.MULTILINE)
            and names == EXPECTED, "Live checks did not all pass")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--sha256", required=True)
    parser.add_argument("--test-apk", type=Path, default=TEST_APK)
    args = parser.parse_args()
    if not re.fullmatch(r"[a-f0-9]{64}", args.sha256):
        parser.error("--sha256 must be a lowercase SHA-256")
    report = {"passed": False}
    try:
        run(args.apk.resolve(), args.sha256, args.test_apk.resolve(), report)
        report["passed"] = True
    except (RuntimeError, OSError, KeyError, ValueError, zipfile.BadZipFile, subprocess.TimeoutExpired) as exc:
        # Never echo ADB output, preferences, clipboard text or test assertion diagnostics.
        report["error"] = str(exc) if type(exc) is RuntimeError and not str(exc).startswith("Command failed") else type(exc).__name__
    finally:
        save(report)
    print(json.dumps(report))
    return 0 if report["passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
