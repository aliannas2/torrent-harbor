#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Verify Android default-network changes and native pause ownership on the named ARM64 AVD."""
import argparse
import json
from pathlib import Path
import re
import subprocess
import time

import dev
import engine_device
import ui6_live

OUT = dev.ROOT / "build/m4-network-policy/report.json"
STARTUP_OUT = dev.ROOT / "build/m4-network-policy-startup/report.json"
TEST = "org.qbittorrent.android.LiveNetworkPolicyTest"
STATUS = re.compile(
    r"^INSTRUMENTATION_STATUS: qbt_network_policy *= *"
    r"(offline_startup pid=[0-9]+ engine=5\.3\.0 api=2\.16\.2|"
    r"engine_and_transfers|wifi_return|manual_during_policy_preserved|loss_return_manual_preserved|"
    r"metered_cellular_ui_switches_same_pid|settings_restored|normal_stop|complete)$", re.MULTILINE,
)
EXPECTED = [
    "offline_startup", "engine_and_transfers", "wifi_return", "manual_during_policy_preserved",
    "loss_return_manual_preserved", "metered_cellular_ui_switches_same_pid",
    "settings_restored", "normal_stop", "complete",
]
STARTUP_STATUS = re.compile(
    r"^INSTRUMENTATION_STATUS: qbt_network_policy *= *"
    r"(connected_(?:blocked|allowed) pid=[0-9]+|settings_restored|complete)$", re.MULTILINE,
)
STARTUP_EXPECTED = ["connected_blocked", "connected_allowed", "settings_restored", "complete"]
RADIOS = {"wifi_on": "wifi", "mobile_data": "data"}


def radio_settings():
    return {key: dev.adb("shell", "settings", "get", "global", key) for key in RADIOS}


def startup_order(events):
    def single(name):
        indices = [i for i, event in enumerate(events) if event["event"] == name]
        ui6_live.require(len(indices) == 1, f"Expected one {name}")
        return indices[0]

    created, restored, ready, stopped = map(single, (
        "engine_session_created", "engine_session_restored", "engine_api_ready", "engine_stopped",
    ))
    ui6_live.require(created < restored < ready < stopped,
                     "Expected session creation, restoration, authentication and stop in order")
    for index in (created, restored):
        event = events[index]
        ui6_live.require(event["component"] == "native" and event["policy_hold"] is True
                         and event["session_paused"] is True, "Native session was not held through restoration")
    ui6_live.require(events[restored]["torrent_count"] >= 1, "No fixture restored")
    ui6_live.require(events[ready]["component"] == "service" and events[ready]["engine_version"] == "5.3.0"
                     and events[ready]["api_version"] == "2.16.2", "Unexpected authenticated engine")
    ui6_live.require(events[stopped]["saved"] is True and events[stopped]["exit_code"] == 0,
                     "Expected a graceful saved stop")
    return ready, stopped


def verify_startup_trace(checkpoints, since, report):
    captured = engine_device.events_since(since)
    traces = {}
    fields = ("event", "component", "pid", "seq", "elapsed_ms", "state", "policy_hold",
              "session_paused", "torrent_count", "by_network_policy", "network_policy",
              "engine_version", "api_version", "saved", "exit_code")
    names = {"engine_session_created", "engine_session_restored", "engine_session_resumed",
             "engine_api_ready", "engine_state", "engine_stopped"}
    for checkpoint in checkpoints[:2]:
        label, pid = checkpoint.split(" pid=")
        traces[label] = [{key: event[key] for key in fields if key in event}
                         for event in captured
                         if event["pid"] == event["logcat_pid"] == int(pid) and event["event"] in names]
    report["startup_events"] = traces
    for label, events in traces.items():
        ready, stopped = startup_order(events)
        resumes = [i for i, event in enumerate(events) if event["event"] == "engine_session_resumed"]
        allowed = label == "connected_allowed"
        state = "ALLOWED" if allowed else "PAUSED"
        decision = next(i for i, event in enumerate(events) if event.get("network_policy") == state)
        ui6_live.require(ready < decision < stopped, "Policy state appeared outside authenticated lifetime")
        if allowed:
            ui6_live.require(len(resumes) == 1 and ready < resumes[0] < decision,
                             "Expected one native resume between authentication and allowed acknowledgment")
            event = events[resumes[0]]
            ui6_live.require(event["component"] == "native" and event["by_network_policy"] is True
                             and event["session_paused"] is False, "Expected effective policy resume")
        else:
            ui6_live.require(not resumes and not any(e.get("network_policy") == "ALLOWED" for e in events),
                             "Disallowed cold start resumed")


def run(apk, digest, report, startup):
    dev.require_emulator()
    require = ui6_live.require
    require(dev.adb("shell", "getprop", "ro.build.version.sdk") == "35", "Expected API 35")
    require(dev.adb("shell", "getconf", "PAGE_SIZE") == "4096", "Expected 4 KB pages")
    require(ui6_live.budget_unset(), "Android dataSync timeout override must be unset")
    require(not engine_device.engine_pid(), "Stop the existing engine before starting instrumentation")
    require(not engine_device.instrumentation_busy(
        dev.adb("shell", "dumpsys", "activity", "processes"), engine_device.host_commands()),
        "Named AVD already has active tooling or instrumentation")
    require(dev.digest(apk) == digest, "Host APK SHA-256 mismatch")
    ui6_live.verify_stage(apk)
    if ui6_live.installed_digest() != digest:
        require("Success" in dev.adb("install", "-r", apk, timeout=180), "Engine APK install failed")
    require(ui6_live.installed_digest() == digest, "Installed engine APK SHA-256 mismatch")
    require("Success" in dev.adb("install", "-r", ui6_live.TEST_APK, timeout=180), "Test APK install failed")
    report.update(avd=dev.AVD, api=35, page_bytes=4096, installed_sha256=digest, stage_matched=True,
                  instrumentation_sha256=dev.digest(ui6_live.TEST_APK))
    engine_device.wait_settled()
    original = radio_settings()
    require(all(value in {"0", "1"} for value in original.values()), "Unexpected AVD radio settings")
    report["original_radios"] = original
    result = ""
    since = engine_device.device_epoch()
    method = "coldStartsOnConnectedDefaults" if startup else "androidDefaultNetworkAndNativePauseOwnership"
    opt_in = "liveNetworkPolicyStartup" if startup else "liveNetworkPolicy"
    try:
        for radio in RADIOS.values():
            dev.adb("shell", "svc", radio, "disable")
        for _ in range(30):
            if "Active default network: none" in dev.adb("shell", "dumpsys", "connectivity"):
                break
            time.sleep(1)
        else:
            raise RuntimeError("Android still has a default network before engine startup")
        result = dev.adb("shell", "am", "instrument", "-w", "-r", "-e", "class", f"{TEST}#{method}",
                         "-e", opt_in, "true", ui6_live.RUNNER, timeout=360, check=False)
    except subprocess.TimeoutExpired:
        report["instrumentation_timeout"] = True
    finally:
        for key, radio in RADIOS.items():
            dev.adb("shell", "svc", radio, "enable" if original[key] == "1" else "disable", check=False)
        report["radios_after"] = radio_settings()
        report["budget_override_unset"] = ui6_live.budget_unset()
    checkpoints = (STARTUP_STATUS if startup else STATUS).findall(result)
    report["checkpoints"] = checkpoints
    # Preserve only the exception class and the numeric line of the live test.
    report["failure_type"] = next(iter(re.findall(
        r"^INSTRUMENTATION_STATUS: stack *= *([\w.]+)(?::|$)", result, re.MULTILINE)), None)
    report["failure_test_line"] = next(iter(re.findall(r"\(LiveNetworkPolicyTest\.kt:(\d+)\)", result)), None)
    require(report["radios_after"] == original and report["budget_override_unset"],
            "Android settings restoration failed")
    expected = STARTUP_EXPECTED if startup else EXPECTED
    require([entry.split()[0] for entry in checkpoints] == expected and "OK (1 test)" in result,
            "Genuine-engine network policy instrumentation failed")
    if startup:
        verify_startup_trace(checkpoints, since, report)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--sha256", required=True)
    parser.add_argument("--startup", action="store_true", help="Verify cold-start restoration on connected defaults")
    args = parser.parse_args()
    report = {"apk_sha256": args.sha256, "passed": False}
    try:
        run(args.apk, args.sha256, report, args.startup)
        report["passed"] = True
    finally:
        output = STARTUP_OUT if args.startup else OUT
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
        print(output.relative_to(dev.ROOT))


if __name__ == "__main__":
    main()
