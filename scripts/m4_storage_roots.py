#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Verify download-root selection and persistence with the genuine engine on the named AVD."""
import argparse
import json
from pathlib import Path
import re

import dev
import engine_device
from ui6_live import TEST_APK, RUNNER, budget_unset, installed_digest, require, verify_stage

OUT = dev.ROOT / "build/m4-storage-roots/report.json"
TEST = "org.qbittorrent.android.LiveStorageRootsTest"
STATUS = re.compile(
    r"^INSTRUMENTATION_STATUS: qbt_storage_roots *= *((?:baseline|changed|restarted|restored|complete)"
    r"(?: pid=[0-9]+)?(?: external=(?:true|false))?)$", re.MULTILINE,
)


def run(apk, digest, report):
    dev.require_emulator()
    require(dev.adb("shell", "getprop", "ro.build.version.sdk") == "35", "Expected API 35")
    require(dev.adb("shell", "getconf", "PAGE_SIZE") == "4096", "Expected 4 KB pages")
    require(budget_unset() and not engine_device.engine_pid(), "Expected stopped engine and unset timeout override")
    require(not engine_device.instrumentation_busy(
        dev.adb("shell", "dumpsys", "activity", "processes"), engine_device.host_commands()),
        "Named AVD already has active tooling or instrumentation")
    require(dev.digest(apk) == digest, "Host APK SHA-256 mismatch")
    verify_stage(apk)
    if installed_digest() != digest:
        require("Success" in dev.adb("install", "-r", apk, timeout=180), "Engine APK install failed")
    require(installed_digest() == digest, "Installed engine APK SHA-256 mismatch")
    require("Success" in dev.adb("install", "-r", TEST_APK, timeout=180), "Test APK install failed")
    report.update(avd=dev.AVD, api=35, page_bytes=4096, installed_sha256=digest, stage_matched=True,
                  instrumentation_sha256=dev.digest(TEST_APK))
    engine_device.wait_settled()
    since = engine_device.device_epoch()
    result = dev.adb("shell", "am", "instrument", "-w", "-r", "-e", "class", TEST,
                     "-e", "liveStorageRoots", "true", RUNNER, timeout=360, check=False)
    checkpoints = STATUS.findall(result)
    report["checkpoints"] = checkpoints
    report["failure_type"] = next(iter(re.findall(
        r"^INSTRUMENTATION_STATUS: stack *= *([\w.]+)(?::|$)", result, re.MULTILINE)), None)
    report["failure_test_lines"] = re.findall(r"\(LiveStorageRootsTest\.kt:(\d+)\)", result)[:4]
    pids = {int(pid) for checkpoint in checkpoints for pid in re.findall(r"pid=(\d+)", checkpoint)}
    fields = ("event", "component", "pid", "engine_version", "api_version", "saved", "exit_code", "reason")
    events = engine_device.events_since(since)
    report["engine_events"] = [{key: event[key] for key in fields if key in event}
                               for event in events if event["event"] in {"engine_api_ready", "engine_stopped", "engine_error"}]
    require([c.split()[0] for c in checkpoints] == ["baseline", "changed", "restarted", "restored", "complete"]
            and "OK (1 test)" in result, "Live storage checks failed")
    require(len(pids) == 3 and all(any(event["pid"] == pid and event["event"] == "engine_stopped"
                                     and event.get("saved") and event.get("exit_code") == 0
                                     for event in report["engine_events"]) for pid in pids), "Expected a saved stop for each engine PID")
    require(not engine_device.engine_pid() and budget_unset(), "Engine remained active or timeout override changed")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--sha256", required=True)
    args = parser.parse_args()
    report = {"passed": False, "apk_sha256": args.sha256}
    try:
        run(args.apk, args.sha256, report)
        report["passed"] = True
    finally:
        OUT.parent.mkdir(parents=True, exist_ok=True)
        OUT.write_text(json.dumps(report, indent=2) + "\n")
        print(OUT.relative_to(dev.ROOT))


if __name__ == "__main__":
    main()
