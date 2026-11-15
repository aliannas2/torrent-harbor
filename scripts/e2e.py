# SPDX-License-Identifier: GPL-3.0-or-later
"""Repeatable acceptance evidence for the current engine-less baseline.

This is a failing prerequisite audit, not a future real-engine scenario driver.
It refuses an unexpected build/UI instead of inventing torrent or API results.
Run doctor, run, and fixture_server.py first. Never installs/resets an app.
"""
from datetime import datetime, timezone
import json
from pathlib import Path
import shlex
import subprocess
import urllib.request
import zipfile

import dev

OUT = dev.OUT / "e2e"
EXPECTED = {
    "A01": "API and Engine screen report the pinned qBittorrent identity/build.",
    "A02": "Three cold starts and stops reach bounded engine readiness without duplicates/aborts.",
    "A03": "Owned 2 MiB fixture downloads on Android and its SHA-256 matches.",
    "A04": "Fixture magnet is accepted; metadata progress/errors are visible.",
    "A05": "v1, v2 and hybrid fixtures each transfer and match SHA-256.",
    "A06": "Multi-file deselection and priorities are honored.",
    "A07": "Pause/restart restores resume data/pieces and recheck completes.",
    "A08": "Malformed magnet, corrupt/oversize metainfo and unsupported URL have recoverable errors.",
    "A11": "Wi-Fi/cellular transitions obey effective engine transfer policy.",
    "A13": "Completed multi-file SAF export matches adb shell sha256sum; cancel/revocation recover safely.",
    "A14": "Engine session survives rotation, background and activity recreation appropriately.",
    "A15": "Authenticated loopback works; missing key/invalid origin refused; non-loopback unreachable.",
}


def redact(value):
    # Current logs are structured tooling events, UI text and owned-fixture input.
    # Fail closed for future secret-bearing output instead of relying on regex alone.
    text = str(value).replace(str(dev.ROOT), "<repo>")
    text = text.replace(str(Path.home()), "<home>")
    forbidden = ("authorization:", "bearer ", "set-cookie:", "password=", "apikey=", "passkey=")
    # UI Automator labels every ordinary node password="false". This is a
    # boolean attribute, not a credential; leave actual credential forms blocked.
    inspected = text.replace('password="false"', "password-field=false").lower()
    if any(token in inspected for token in forbidden):
        raise RuntimeError("Potential secret in evidence; review locally before recording")
    return text


def sanitized(value):
    """Inspect strings before JSON escaping can obscure their contents."""
    if isinstance(value, dict):
        return {key: sanitized(item) for key, item in value.items()}
    if isinstance(value, list):
        return [sanitized(item) for item in value]
    if isinstance(value, str):
        return redact(value)
    return value


class Evidence:
    def __init__(self, acceptance_id=None):
        self.commands = []
        self.acceptance_id = acceptance_id

    def command(self, args, timeout=40):
        result = subprocess.run([str(x) for x in args], cwd=dev.ROOT,
                                capture_output=True, text=True, timeout=timeout)
        self.commands.append({"command": redact(shlex.join([str(x) for x in args])),
                              "exit_code": result.returncode,
                              "stdout": redact(result.stdout.strip()),
                              "stderr": redact(result.stderr.strip())})
        if self.acceptance_id:
            (OUT / f"{self.acceptance_id}.commands.json").write_text(
                json.dumps(sanitized(self.commands), indent=2) + "\n")
        return result.stdout.strip()

    def shell(self, *args):
        return self.command([dev.ADB, "-s", dev.SERIAL, "shell", shlex.join(args)])

    def ui(self):
        self.shell("uiautomator", "dump", "/data/local/tmp/qbt-tooling-ui.xml")
        xml = self.shell("cat", "/data/local/tmp/qbt-tooling-ui.xml")
        import xml.etree.ElementTree as ET
        nodes = [node.attrib for node in ET.fromstring(xml).iter("node")
                 if node.get("package") == dev.APP]
        if not any(node.get("text") == "engine not packaged" for node in nodes):
            raise RuntimeError("Missing-engine gate is not visible; inspect captured commands/UI before continuing")
        return nodes

    def start(self, *extras):
        output = self.shell("am", "start", "-W", *extras, "-n",
                            f"{dev.APP}/org.qbittorrent.android.MainActivity")
        if "Status: ok" not in output and "Status: timeout" not in output:
            raise RuntimeError("Activity start failed; inspect captured command status/output")

    def setting(self, namespace, key):
        return self.shell("settings", "get", namespace, key)

    def restore(self, namespace, key, value):
        if value == "null":
            self.shell("settings", "delete", namespace, key)
        else:
            self.shell("settings", "put", namespace, key, value)
        if self.setting(namespace, key) != value:
            raise RuntimeError(f"Failed to restore emulator setting {key}")


def run(acceptance_ids=None):
    dev.require_emulator()
    OUT.mkdir(parents=True, exist_ok=True)
    fixture = json.loads((OUT / "fixture/manifest.json").read_text())
    # No proxies: this check must hit the Mac's loopback fixture server.
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    with opener.open(f'http://127.0.0.1:{fixture["base"].rsplit(":", 1)[1]}/fixture.bin', timeout=5) as response:
        import hashlib
        if hashlib.sha256(response.read()).hexdigest() != fixture["sha256"]:
            raise RuntimeError("Served fixture checksum mismatch")
    with zipfile.ZipFile(dev.APK) as apk:
        libraries = [name for name in apk.namelist() if name.startswith("lib/")]
    prerequisite = Evidence()
    prerequisite.ui()
    common = {"apk_sha256": dev.digest(dev.APK),
              "toolchain_lock_sha256": dev.digest(dev.ROOT / "sources/toolchain-lock.json"),
              "engine_version_from_screen": None,
              "engine_screen": "FAILED: engine not packaged (no version displayed)",
              "environment": "emulator only; no phone evidence",
              "serial": dev.SERIAL, "avd": dev.AVD,
              "android": prerequisite.shell("getprop", "ro.build.version.release"),
              "api": prerequisite.shell("getprop", "ro.build.version.sdk"),
              "abi": prerequisite.shell("getprop", "ro.product.cpu.abi"),
              "page_size": prerequisite.shell("getconf", "PAGE_SIZE"),
              "fixture_sha256": fixture["sha256"], "apk_native_entries": libraries}
    for acceptance_id, expected in EXPECTED.items():
        if acceptance_ids and acceptance_id not in acceptance_ids:
            continue
        dev.emit("acceptance_started", acceptance_id=acceptance_id)
        evidence = Evidence(acceptance_id)
        observation = "Engine screen reports FAILED / engine not packaged; no runtime version. "
        omitted = "Real-engine scenario cannot execute on this APK."
        if acceptance_id == "A01":
            observation += "APK native entries contain only AndroidX helpers, no qBittorrent/Qt/JNI engine."
        elif acceptance_id == "A02":
            for _ in range(3):
                evidence.shell("am", "force-stop", dev.APP)
                evidence.start()
                evidence.ui()
                evidence.shell("pidof", dev.APP + ":engine")
            observation += "Three app cold starts returned to missing-engine UI; no :engine PID."
            omitted = "Engine stop/readiness/duplicate-engine/native-abort checks unavailable."
        elif acceptance_id == "A04":
            evidence.start("-a", "android.intent.action.VIEW", "-d",
                           fixture["formats"]["hybrid"]["magnet"])
            observation += "Fixture hybrid magnet intent delivered; Engine gate remains; no metadata UI."
            omitted = "Metadata exchange not exercised; HTTP web seed is not a BEP9 peer."
        elif acceptance_id == "A08":
            evidence.start("-a", "android.intent.action.VIEW", "-d", "magnet:?xt=invalid")
            evidence.ui()
            evidence.start("-a", "android.intent.action.VIEW", "-d", "ftp://127.0.0.1/unsupported.torrent")
            observation += "Malformed magnet and unsupported URL intents leave Engine gate; no validation feedback."
            omitted = "Corrupt/oversize metainfo intake is absent and was not exercised."
        elif acceptance_id == "A11":
            wifi = evidence.setting("global", "wifi_on")
            cellular = evidence.setting("global", "mobile_data")
            try:
                for kind in ("wifi", "data"):
                    evidence.shell("svc", kind, "disable")
                evidence.setting("global", "wifi_on")
                evidence.setting("global", "mobile_data")
                evidence.ui()
                for kind in ("data", "wifi"):
                    evidence.shell("svc", kind, "enable")
                evidence.setting("global", "wifi_on")
                evidence.setting("global", "mobile_data")
                evidence.ui()
            finally:
                evidence.shell("svc", "wifi", "enable" if wifi != "0" else "disable")
                evidence.shell("svc", "data", "enable" if cellular != "0" else "disable")
                evidence.restore("global", "wifi_on", wifi)
                evidence.restore("global", "mobile_data", cellular)
            observation += "Emulator Wi-Fi and data toggled off/on through adb; original settings restored."
            omitted = "No transfer/effective network policy; emulator cellular is not physical radio evidence."
        elif acceptance_id == "A14":
            auto = evidence.setting("system", "accelerometer_rotation")
            rotation = evidence.setting("system", "user_rotation")
            try:
                evidence.shell("settings", "put", "system", "accelerometer_rotation", "0")
                evidence.shell("settings", "put", "system", "user_rotation", "1")
                evidence.ui()
                evidence.shell("settings", "put", "system", "user_rotation", "0")
                evidence.ui()
                evidence.shell("input", "keyevent", "KEYCODE_HOME")
                # Clear/recreate only this task, without resetting data or killing the process.
                evidence.start("-f", "0x10008000")
            finally:
                evidence.restore("system", "user_rotation", rotation)
                evidence.restore("system", "accelerometer_rotation", auto)
            observation += "Rotation and task/activity recreation keep missing-engine UI; settings restored."
            omitted = "No engine session exists whose survival could be checked."
        elif acceptance_id == "A15":
            evidence.shell("pidof", dev.APP + ":engine")
            services = evidence.shell("dumpsys", "activity", "services", dev.APP)
            observation += "No :engine PID; app service inventory captured. "
            observation += "No runtime control endpoint/port/key is exposed by this build."
            omitted = ("adb forward, Mac unauthenticated/invalid-origin probe and emulator non-loopback probe "
                       "NOT RUN: no engine port. Connection refusal on an invented port would not prove isolation.")
        elif acceptance_id == "A03":
            observation += "No Add/transfer UI; the fixture remains on the Mac; no Android checksum exists."
        elif acceptance_id == "A05":
            observation += "One fixture has v1/v2/hybrid metainfo; no Android format intake/transfer is available."
        elif acceptance_id == "A06":
            observation += "No file-selection/priorities UI. The 2 MiB fixture is single-file."
            omitted = "Multi-file fixture and priority operations require the missing engine/intake."
        elif acceptance_id == "A07":
            observation += "No torrent, verified pieces, pause/recheck controls or resume state."
        elif acceptance_id == "A13":
            observation += "No completed torrent/export UI; no SAF picker or exported files."
            omitted = "SAF tree export, adb shell sha256sum, cancellation and revocation NOT RUN."
        visible = evidence.ui()
        evidence.shell("logcat", "-d", "-v", "brief", "-t", "80", "QbtTooling:I", "*:S")
        record = {**common, "id": acceptance_id, "time_utc": datetime.now(timezone.utc).isoformat(),
                  "result": "FAIL", "execution": "blocked by absent Android engine",
                  "expected": expected, "observed": observation, "not_executed": omitted,
                  "ui": visible, "commands": evidence.commands,
                  "log_excerpt": f"build/tooling/e2e/{acceptance_id}.json"}
        (OUT / f"{acceptance_id}.json").write_text(json.dumps(sanitized(record), indent=2) + "\n")
        dev.emit("acceptance_result", acceptance_id=acceptance_id, result="FAIL",
                 reason="engine not packaged", evidence=record["log_excerpt"])
    # Focused follow-ups preserve earlier rows only for this exact APK/fixture.
    combined = []
    for acceptance_id in EXPECTED:
        path = OUT / f"{acceptance_id}.json"
        if path.exists():
            prior = json.loads(path.read_text())
            if (prior["apk_sha256"] == common["apk_sha256"]
                    and prior["fixture_sha256"] == common["fixture_sha256"]):
                combined.append(prior)
    (OUT / "results.json").write_text(json.dumps(sanitized(combined), indent=2) + "\n")
    return 1
