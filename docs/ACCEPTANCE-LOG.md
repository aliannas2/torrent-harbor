# Emulator acceptance attempt — 2026-11-15

**Result: 0 passed; 12 FAIL (blocked by the absent Android engine).**
The default `realEngineDebug` APK builds, installs and opens, but its Engine screen says
`FAILED` / `engine not packaged`, with no runtime version. The flavor name is not engine evidence.
This attempt does not complete real-engine end-to-end verification or any phone gate.

## Build and environment

- App source baseline: `3f87cddeabe890828d28d9faa81054eb17b5cbbc`; this commit adds tooling/evidence, not an engine.
- APK SHA-256: `eb0abef9b55ad9dfeb46c41e894dea408cb59b3e5516758af129bfdb3d97d8aa`.
- APK: `android/app/build/outputs/apk/realEngine/debug/app-realEngine-debug.apk`.
- Toolchain lock SHA-256: `7747b5e704c2db1724b319d21ca384be9f3404ee21aae2a12be0d874a51d7333`.
- Named AVD: `qbt-tooling-api35-arm64`, `emulator-5580`; Android 15, API 35, arm64-v8a, 4096-byte pages.
- Expected engine pin: qBittorrent 5.3.0, `9213075dd5f7b352208361c6a84c1c115efc898e`.
- Measured Engine-screen version: **unavailable**. No API identity was obtained.
- APK native inventory: only `libandroidx.graphics.path.so` and `libdatastore_shared_counter.so`; no qBittorrent, Qt or engine JNI.
- Host doctor: exit 0, ready/build_ready true. Default run: exit 0, build/lint/install/UI checks passed.
- Acceptance recorder: exit 1. Its passing shell setup is not a passing acceptance result.
- All observations are from the emulator. Phone requirements for A03/A07/A11/A13/A15 remain open.

## Fixture and setup

Executed from the repository root (host interpreter path redacted as `python3`; verified Python 3.14.7):

```sh
./scripts/dev.sh doctor
./scripts/dev.sh run
python3 scripts/fixture_server.py
./scripts/dev.sh e2e
./scripts/dev.sh e2e --acceptance-id A14 --acceptance-id A15
./scripts/dev.sh diagnose
```

One owned random 2 MiB file was generated and retained throughout the acceptance attempt.
Payload SHA-256: `d7ad5ae9c6d34c747e37e097b44b130018ce39866e4c81088d4d9ad69548034e`.
Runtime files and metainfo remain ignored under `build/tooling/e2e/fixture/`.
The server bound only `127.0.0.1:8765`; metainfo points to `http://10.0.2.2:8765/fixture.bin`.
It supports HTTP ranges. The emulator shell fetched all 2097152 bytes via 10.0.2.2 and the SHA-256 matched.
This is fixture reachability evidence, not an app torrent download.
The fixture server was stopped after verification; the saved bytes remain available for repeat runs.
The v1, v2 and hybrid files each parsed successfully with the existing isolated host libtorrent 2.0.11 build:
one file, 2097152 bytes, one web seed; v2/hybrid each have 4096-byte piece layers.
Host parsing does not pass Android A05. This server is not a metadata-exchange peer;
the hybrid magnet includes both infohashes, an exact-source (`xs`) URL and a web-seed (`ws`) URL.

Fixture/setup evidence: `build/tooling/e2e/setup.redacted.json`, `fixture-server.jsonl`,
`fixture-reachability.json`, `metainfo-validation.log`, `helper-tests.log` (the latter four under `build/tooling/e2e/`).

## Per-ID results

Each ID below was evaluated in the requested order. FAIL means the pass condition was not met;
blocked portions were not executed. The JSON excerpt for each ID contains command exit codes,
filtered app UI nodes and targeted `QbtTooling` events. `pidof ...:engine` returning 1 means no engine PID.
For the command blocks, `$ADB` expands to `adb -s emulator-5580`; repeated identical commands are counted.
No SAF export, checksum of an exported file, control-port forward, LAN probe or authenticated API probe is claimed.

### A01 — FAIL

- APK SHA-256: `eb0abef9b55ad9dfeb46c41e894dea408cb59b3e5516758af129bfdb3d97d8aa`.
- Engine version from screen: unavailable (`FAILED: engine not packaged`).
- Expected: API and Engine screen report the pinned qBittorrent identity/build.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. APK native entries contain only AndroidX helpers, no qBittorrent/Qt/JNI engine.
- Not executed: Real-engine scenario cannot execute on this APK.
- Redacted log excerpt: `build/tooling/e2e/A01.json`.
- Observation time (UTC): `2026-11-15T17:41:30.372145+00:00`.

Commands executed by `./scripts/dev.sh e2e` for this ID:

```sh
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A02 — FAIL

- APK SHA-256: `eb0abef9b55ad9dfeb46c41e894dea408cb59b3e5516758af129bfdb3d97d8aa`.
- Engine version from screen: unavailable (`FAILED: engine not packaged`).
- Expected: Three cold starts and stops reach bounded engine readiness without duplicates/aborts.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. Three app cold starts returned to missing-engine UI; no :engine PID.
- Not executed: Engine stop/readiness/duplicate-engine/native-abort checks unavailable.
- Redacted log excerpt: `build/tooling/e2e/A02.json`.
- Observation time (UTC): `2026-11-15T17:42:00.688873+00:00`.

Commands executed by `./scripts/dev.sh e2e` for this ID:

```sh
$ADB shell 'am force-stop org.qbittorrent.android.debug'  # 3 invocations
$ADB shell 'am start -W -n org.qbittorrent.android.debug/org.qbittorrent.android.MainActivity'  # 3 invocations
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'  # 4 invocations
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'  # 4 invocations
$ADB shell 'pidof org.qbittorrent.android.debug:engine'  # 3 invocations
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A03 — FAIL

- APK SHA-256: `eb0abef9b55ad9dfeb46c41e894dea408cb59b3e5516758af129bfdb3d97d8aa`.
- Engine version from screen: unavailable (`FAILED: engine not packaged`).
- Expected: Owned 2 MiB fixture downloads on Android and its SHA-256 matches.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. No Add/transfer UI; the fixture remains on the Mac; no Android checksum exists.
- Not executed: Real-engine scenario cannot execute on this APK.
- Redacted log excerpt: `build/tooling/e2e/A03.json`.
- Observation time (UTC): `2026-11-15T17:42:02.928505+00:00`.

Commands executed by `./scripts/dev.sh e2e` for this ID:

```sh
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A04 — FAIL

- APK SHA-256: `eb0abef9b55ad9dfeb46c41e894dea408cb59b3e5516758af129bfdb3d97d8aa`.
- Engine version from screen: unavailable (`FAILED: engine not packaged`).
- Expected: Fixture magnet is accepted; metadata progress/errors are visible.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. Fixture hybrid magnet intent delivered; Engine gate remains; no metadata UI.
- Not executed: Metadata exchange not exercised; HTTP web seed is not a BEP9 peer.
- Redacted log excerpt: `build/tooling/e2e/A04.json`.
- Observation time (UTC): `2026-11-15T17:42:06.812255+00:00`.

Commands executed by `./scripts/dev.sh e2e` for this ID:

```sh
$ADB shell 'am start -W -a android.intent.action.VIEW -d '"'"'magnet:?xt=urn%3Abtih%3A4e8ddfa045ef5fe23319dd28437cc39a486eca50&xt=urn%3Abtmh%3A1220563c2b49a1d3ac3aaea8c0eda18b028e583e128b492cd7f0c177b0ed5da1d74a&dn=fixture.bin&xs=http%3A%2F%2F10.0.2.2%3A8765%2Fhybrid.torrent&ws=http%3A%2F%2F10.0.2.2%3A8765%2Ffixture.bin'"'"' -n org.qbittorrent.android.debug/org.qbittorrent.android.MainActivity'
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A05 — FAIL

- APK SHA-256: `eb0abef9b55ad9dfeb46c41e894dea408cb59b3e5516758af129bfdb3d97d8aa`.
- Engine version from screen: unavailable (`FAILED: engine not packaged`).
- Expected: v1, v2 and hybrid fixtures each transfer and match SHA-256.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. One fixture has v1/v2/hybrid metainfo; no Android format intake/transfer is available.
- Not executed: Real-engine scenario cannot execute on this APK.
- Redacted log excerpt: `build/tooling/e2e/A05.json`.
- Observation time (UTC): `2026-11-15T17:42:09.153341+00:00`.

Commands executed by `./scripts/dev.sh e2e` for this ID:

```sh
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A06 — FAIL

- APK SHA-256: `eb0abef9b55ad9dfeb46c41e894dea408cb59b3e5516758af129bfdb3d97d8aa`.
- Engine version from screen: unavailable (`FAILED: engine not packaged`).
- Expected: Multi-file deselection and priorities are honored.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. No file-selection/priorities UI. The 2 MiB fixture is single-file.
- Not executed: Multi-file fixture and priority operations require the missing engine/intake.
- Redacted log excerpt: `build/tooling/e2e/A06.json`.
- Observation time (UTC): `2026-11-15T17:42:11.447505+00:00`.

Commands executed by `./scripts/dev.sh e2e` for this ID:

```sh
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A07 — FAIL

- APK SHA-256: `eb0abef9b55ad9dfeb46c41e894dea408cb59b3e5516758af129bfdb3d97d8aa`.
- Engine version from screen: unavailable (`FAILED: engine not packaged`).
- Expected: Pause/restart restores resume data/pieces and recheck completes.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. No torrent, verified pieces, pause/recheck controls or resume state.
- Not executed: Real-engine scenario cannot execute on this APK.
- Redacted log excerpt: `build/tooling/e2e/A07.json`.
- Observation time (UTC): `2026-11-15T17:42:13.812802+00:00`.

Commands executed by `./scripts/dev.sh e2e` for this ID:

```sh
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A08 — FAIL

- APK SHA-256: `eb0abef9b55ad9dfeb46c41e894dea408cb59b3e5516758af129bfdb3d97d8aa`.
- Engine version from screen: unavailable (`FAILED: engine not packaged`).
- Expected: Malformed magnet, corrupt/oversize metainfo and unsupported URL have recoverable errors.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. Malformed magnet and unsupported URL intents leave Engine gate; no validation feedback.
- Not executed: Corrupt/oversize metainfo intake is absent and was not exercised.
- Redacted log excerpt: `build/tooling/e2e/A08.json`.
- Observation time (UTC): `2026-11-15T17:42:22.856561+00:00`.

Commands executed by `./scripts/dev.sh e2e` for this ID:

```sh
$ADB shell 'am start -W -a android.intent.action.VIEW -d '"'"'magnet:?xt=invalid'"'"' -n org.qbittorrent.android.debug/org.qbittorrent.android.MainActivity'
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'  # 2 invocations
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'  # 2 invocations
$ADB shell 'am start -W -a android.intent.action.VIEW -d ftp://127.0.0.1/unsupported.torrent -n org.qbittorrent.android.debug/org.qbittorrent.android.MainActivity'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A11 — FAIL

- APK SHA-256: `eb0abef9b55ad9dfeb46c41e894dea408cb59b3e5516758af129bfdb3d97d8aa`.
- Engine version from screen: unavailable (`FAILED: engine not packaged`).
- Expected: Wi-Fi/cellular transitions obey effective engine transfer policy.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. Emulator Wi-Fi and data toggled off/on through adb; original settings restored.
- Not executed: No transfer/effective network policy; emulator cellular is not physical radio evidence.
- Redacted log excerpt: `build/tooling/e2e/A11.json`.
- Observation time (UTC): `2026-11-15T17:42:31.712171+00:00`.

Commands executed by `./scripts/dev.sh e2e` for this ID:

```sh
$ADB shell 'settings get global wifi_on'  # 4 invocations
$ADB shell 'settings get global mobile_data'  # 4 invocations
$ADB shell 'svc wifi disable'
$ADB shell 'svc data disable'
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'  # 3 invocations
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'  # 3 invocations
$ADB shell 'svc data enable'  # 2 invocations
$ADB shell 'svc wifi enable'  # 2 invocations
$ADB shell 'settings put global wifi_on 1'
$ADB shell 'settings put global mobile_data 1'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A13 — FAIL

- APK SHA-256: `eb0abef9b55ad9dfeb46c41e894dea408cb59b3e5516758af129bfdb3d97d8aa`.
- Engine version from screen: unavailable (`FAILED: engine not packaged`).
- Expected: Completed multi-file SAF export matches adb shell sha256sum; cancel/revocation recover safely.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. No completed torrent/export UI; no SAF picker or exported files.
- Not executed: SAF tree export, adb shell sha256sum, cancellation and revocation NOT RUN.
- Redacted log excerpt: `build/tooling/e2e/A13.json`.
- Observation time (UTC): `2026-11-15T17:42:34.285482+00:00`.

Commands executed by `./scripts/dev.sh e2e` for this ID:

```sh
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A14 — FAIL

- APK SHA-256: `eb0abef9b55ad9dfeb46c41e894dea408cb59b3e5516758af129bfdb3d97d8aa`.
- Engine version from screen: unavailable (`FAILED: engine not packaged`).
- Expected: Engine session survives rotation, background and activity recreation appropriately.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. Rotation and task/activity recreation keep missing-engine UI; settings restored.
- Not executed: No engine session exists whose survival could be checked.
- Redacted log excerpt: `build/tooling/e2e/A14.json`.
- Observation time (UTC): `2026-11-15T17:43:51.100219+00:00`.

Commands executed by `./scripts/dev.sh e2e` for this ID:

```sh
$ADB shell 'settings get system accelerometer_rotation'  # 2 invocations
$ADB shell 'settings get system user_rotation'  # 2 invocations
$ADB shell 'settings put system accelerometer_rotation 0'
$ADB shell 'settings put system user_rotation 1'
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'  # 3 invocations
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'  # 3 invocations
$ADB shell 'settings put system user_rotation 0'  # 2 invocations
$ADB shell 'input keyevent KEYCODE_HOME'
$ADB shell 'am start -W -f 0x10008000 -n org.qbittorrent.android.debug/org.qbittorrent.android.MainActivity'
$ADB shell 'settings put system accelerometer_rotation 1'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A15 — FAIL

- APK SHA-256: `eb0abef9b55ad9dfeb46c41e894dea408cb59b3e5516758af129bfdb3d97d8aa`.
- Engine version from screen: unavailable (`FAILED: engine not packaged`).
- Expected: Authenticated loopback works; missing key/invalid origin refused; non-loopback unreachable.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. No :engine PID; app service inventory captured. No runtime control endpoint/port/key is exposed by this build.
- Not executed: adb forward, Mac unauthenticated/invalid-origin probe and emulator non-loopback probe NOT RUN: no engine port. Connection refusal on an invented port would not prove isolation.
- Redacted log excerpt: `build/tooling/e2e/A15.json`.
- Observation time (UTC): `2026-11-15T17:43:53.134988+00:00`.

Commands executed by `./scripts/dev.sh e2e` for this ID:

```sh
$ADB shell 'pidof org.qbittorrent.android.debug:engine'
$ADB shell 'dumpsys activity services org.qbittorrent.android.debug'
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

## Failures, corrections and limits

The recorder initially rejected the UI Automator boolean `password="false"` as a potential secret,
including its JSON-escaped form. Evidence redaction now checks string fields before JSON encoding;
credential-shaped values still fail closed. Focused redaction tests cover both cases. No acceptance criterion was relaxed.

The initial A14 attempt rotated successfully (structured `activity_created/recreated` events) but
used unsupported `--activity-new-task` during task recreation, leaving the app backgrounded.
That recorder attempt failed and is preserved in `build/tooling/e2e/runner-a14-failure.log`,
`a14-flag-probe.log` and `a14-failure-diagnostics.raw.json` (local, ignored). The harmless parser probe
reproduced `Unknown option: --activity-new-task` (exit 255). The focused repeat used the same APK
and fixture with Android intent flags `-f 0x10008000` (NEW_TASK | CLEAR_TASK); it recreated the
activity and still failed A14 because no engine session exists. A15 followed it.

Original Wi-Fi/mobile-data settings were both 1, were observed as 0 while disabled, and were restored to 1.
Original rotation settings (`user_rotation=0`, `accelerometer_rotation=1`) were restored.
No emulator wipe, alternate AVD/port, app data reset, global log clearing, phone installation or
desktop qBittorrent/profile change was performed. No alternate fixture or weaker transfer/security check was used.

Helper regression suite: 15 tests passed. Default app build/lint passed; editor diagnostics found no errors
in changed Python files. These checks validate tooling only. The e2e command currently supports the
engine-less prerequisite audit; it must gain real scenario drivers after the native service/JNI and
UI integration exist. Multi-file fixture setup, transfers/resume, SAF export/revocation and valid
control-endpoint authentication/isolation tests remain implementation-dependent.

Required next prerequisite: native milestones M2/M3 and UI service/transfer/storage integration,
followed by these same acceptance IDs against the actual Android engine. A refusal on an invented
port would not establish control API isolation, so no such substitution was made.
