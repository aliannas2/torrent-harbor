# Emulator acceptance attempt — 2026-11-19

**Result: 0 passed; 12 FAIL (blocked by the absent Android engine).**
The requested real-engine end-to-end verification could not be performed: the default
`realEngineDebug` APK builds, installs and opens, but its Engine screen says `FAILED` /
`engine not packaged`, with no runtime version. UI-2 added the `:engine` foreground-service
skeleton; it attempts to load `qbtengine`, which is not packaged (PLAN.md M2/M3 are not done).
The flavor name is not engine evidence. Everything below is emulator evidence; there is no phone evidence.
The earlier 2026-11-15 attempt (APK `eb0abef9…`) also recorded 12 FAIL; it is superseded by this record
and remains in git history.

## Build and environment

- App source baseline: `1589a97395772e910493431def6d6be22d5d580f` (UI-2); this record adds no code or engine.
- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- APK: `android/app/build/outputs/apk/realEngine/debug/app-realEngine-debug.apk`.
- Toolchain lock SHA-256: `7747b5e704c2db1724b319d21ca384be9f3404ee21aae2a12be0d874a51d7333`.
- Named AVD: `qbt-tooling-api35-arm64`, `emulator-5580`; Android 15, API 35, arm64-v8a, 4096-byte pages.
- Expected engine pin: qBittorrent 5.3.0, `9213075dd5f7b352208361c6a84c1c115efc898e`.
- Measured Engine-screen version: **unavailable**. No API identity was obtained.
- APK native inventory: `libandroidx.graphics.path.so`, `libdatastore_shared_counter.so`; no qBittorrent, Qt or engine JNI library.
- Host doctor: exit 0, ready/build_ready true. Default run: exit 0, build/lint/install/UI checks passed.
- Acceptance recorder `./scripts/dev.sh e2e`: exit 1 (12 FAIL). A passing setup is not a passing acceptance result.

## Fixture and setup

Executed from the repository root (host interpreter path redacted as `python3`):

```sh
./scripts/dev.sh doctor
./scripts/dev.sh run
python3 scripts/fixture_server.py        # separate session; stopped after the run
adb -s emulator-5580 exec-out "printf 'GET /fixture.bin HTTP/1.0\r\n\r\n' | toybox nc -w 5 -W 5 10.0.2.2 8765"
./scripts/dev.sh e2e
adb -s emulator-5580 logcat -d -v brief QbtEngine:I '*:S'
adb -s emulator-5580 shell dumpsys activity exit-info org.qbittorrent.android.debug
```

The retained owned random 2 MiB fixture from the previous attempt was reused and verified by the helper.
Payload SHA-256: `d7ad5ae9c6d34c747e37e097b44b130018ce39866e4c81088d4d9ad69548034e`. Metainfo (ignored, `build/tooling/e2e/fixture/`):
v1 `d50d7ca0…`, v2 `b55742bd…`, hybrid `e5cda0f6…` (file SHA-256 prefixes).
The server bound only `127.0.0.1:8765`; metainfo/magnets point to `http://10.0.2.2:8765/` (web seed, HTTP ranges).
The emulator shell fetched all 2097152 bytes via 10.0.2.2 and the SHA-256 matched. This is fixture
reachability evidence, not an app torrent download. The helper is a web seed, not a BEP 9 metadata peer.

Setup evidence (ignored, under `build/tooling/e2e/`): `doctor.raw.log`, `run.raw.log`, `fixture-server.jsonl`,
`fixture-reachability.json`, `e2e-run.raw.log`, `results.json`, `qbtengine-events.raw.log`, `exit-info.raw.log`.

## Service observation (supporting A01/A02/A15)

`QbtEngine` events show each `:engine` service process going `STOPPED → STARTING → FAILED(ENGINE_NOT_PACKAGED)`
within about 100 ms, then ending itself; exit-info records `:engine` exits as `SIGNALED` status 9 (the
deliberate UI-2 self-termination after publishing failure). No engine bound a port, so no control endpoint
or API key existed to probe. Events contain no credentials or paths.

## Per-ID results

FAIL means the pass condition was not met; blocked portions were not executed. Each JSON excerpt contains
command exit codes and output, filtered app UI nodes and targeted `QbtTooling` events. `pidof ...:engine`
returning 1 means no engine PID at sampling time. In command blocks `$ADB` is `adb -s emulator-5580`;
repeated identical commands are counted. No SAF export, exported-file checksum, control-port forward,
LAN probe or authenticated API probe is claimed.

### A01 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: API and Engine screen report the pinned qBittorrent identity/build.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. APK native entries contain only AndroidX helpers, no qBittorrent/Qt/JNI engine.
- Not executed: Real-engine scenario cannot execute on this APK.
- Redacted log excerpt: `build/tooling/e2e/A01.json`.
- Observation time (UTC): `2026-11-19T14:06:02.933882+00:00`.

```sh
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A02 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Three cold starts and stops reach bounded engine readiness without duplicates/aborts.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. Three app cold starts returned to missing-engine UI; no :engine PID.
- Not executed: Engine stop/readiness/duplicate-engine/native-abort checks unavailable.
- Redacted log excerpt: `build/tooling/e2e/A02.json`.
- Observation time (UTC): `2026-11-19T14:06:16.717156+00:00`.

```sh
$ADB shell 'am force-stop org.qbittorrent.android.debug'  # 3 invocations
$ADB shell 'am start -W -n org.qbittorrent.android.debug/org.qbittorrent.android.MainActivity'  # 3 invocations
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'  # 4 invocations
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'  # 4 invocations
$ADB shell 'pidof org.qbittorrent.android.debug:engine'  # 3 invocations
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A03 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Owned 2 MiB fixture downloads on Android and its SHA-256 matches.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. No Add/transfer UI; the fixture remains on the Mac; no Android checksum exists.
- Not executed: Real-engine scenario cannot execute on this APK.
- Redacted log excerpt: `build/tooling/e2e/A03.json`.
- Observation time (UTC): `2026-11-19T14:06:18.700129+00:00`.

```sh
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A04 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Fixture magnet is accepted; metadata progress/errors are visible.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. Fixture hybrid magnet intent delivered; Engine gate remains; no metadata UI.
- Not executed: Metadata exchange not exercised; HTTP web seed is not a BEP9 peer.
- Redacted log excerpt: `build/tooling/e2e/A04.json`.
- Observation time (UTC): `2026-11-19T14:06:21.018534+00:00`.

```sh
$ADB shell 'am start -W -a android.intent.action.VIEW -d '"'"'magnet:?xt=urn%3Abtih%3A4e8ddfa045ef5fe23319dd28437cc39a486eca50&xt=urn%3Abtmh%3A1220563c2b49a1d3ac3aaea8c0eda18b028e583e128b492cd7f0c177b0ed5da1d74a&dn=fixture.bin&xs=http%3A%2F%2F10.0.2.2%3A8765%2Fhybrid.torrent&ws=http%3A%2F%2F10.0.2.2%3A8765%2Ffixture.bin'"'"' -n org.qbittorrent.android.debug/org.qbittorrent.android.MainActivity'
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A05 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: v1, v2 and hybrid fixtures each transfer and match SHA-256.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. One fixture has v1/v2/hybrid metainfo; no Android format intake/transfer is available.
- Not executed: Real-engine scenario cannot execute on this APK.
- Redacted log excerpt: `build/tooling/e2e/A05.json`.
- Observation time (UTC): `2026-11-19T14:06:23.013803+00:00`.

```sh
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A06 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Multi-file deselection and priorities are honored.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. No file-selection/priorities UI. The 2 MiB fixture is single-file.
- Not executed: Multi-file fixture and priority operations require the missing engine/intake.
- Redacted log excerpt: `build/tooling/e2e/A06.json`.
- Observation time (UTC): `2026-11-19T14:06:25.009460+00:00`.

```sh
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A07 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Pause/restart restores resume data/pieces and recheck completes.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. No torrent, verified pieces, pause/recheck controls or resume state.
- Not executed: Real-engine scenario cannot execute on this APK.
- Redacted log excerpt: `build/tooling/e2e/A07.json`.
- Observation time (UTC): `2026-11-19T14:06:27.008088+00:00`.

```sh
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A08 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Malformed magnet, corrupt/oversize metainfo and unsupported URL have recoverable errors.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. Malformed magnet and unsupported URL intents leave Engine gate; no validation feedback.
- Not executed: Corrupt/oversize metainfo intake is absent and was not exercised.
- Redacted log excerpt: `build/tooling/e2e/A08.json`.
- Observation time (UTC): `2026-11-19T14:06:31.552688+00:00`.

```sh
$ADB shell 'am start -W -a android.intent.action.VIEW -d '"'"'magnet:?xt=invalid'"'"' -n org.qbittorrent.android.debug/org.qbittorrent.android.MainActivity'
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'  # 2 invocations
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'  # 2 invocations
$ADB shell 'am start -W -a android.intent.action.VIEW -d ftp://127.0.0.1/unsupported.torrent -n org.qbittorrent.android.debug/org.qbittorrent.android.MainActivity'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A11 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Wi-Fi/cellular transitions obey effective engine transfer policy.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. Emulator Wi-Fi and data toggled off/on through adb; original settings restored.
- Not executed: No transfer/effective network policy; emulator cellular is not physical radio evidence.
- Redacted log excerpt: `build/tooling/e2e/A11.json`.
- Observation time (UTC): `2026-11-19T14:06:38.038044+00:00`.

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

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Completed multi-file SAF export matches adb shell sha256sum; cancel/revocation recover safely.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. No completed torrent/export UI; no SAF picker or exported files.
- Not executed: SAF tree export, adb shell sha256sum, cancellation and revocation NOT RUN.
- Redacted log excerpt: `build/tooling/e2e/A13.json`.
- Observation time (UTC): `2026-11-19T14:06:40.050147+00:00`.

```sh
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A14 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Engine session survives rotation, background and activity recreation appropriately.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. Rotation and task/activity recreation keep missing-engine UI; settings restored.
- Not executed: No engine session exists whose survival could be checked.
- Redacted log excerpt: `build/tooling/e2e/A14.json`.
- Observation time (UTC): `2026-11-19T14:06:47.738693+00:00`.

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

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Authenticated loopback works; missing key/invalid origin refused; non-loopback unreachable.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. No :engine PID; app service inventory captured. No runtime control endpoint/port/key is exposed by this build.
- Not executed: adb forward, Mac unauthenticated/invalid-origin probe and emulator non-loopback probe NOT RUN: no engine port. Connection refusal on an invented port would not prove isolation.
- Redacted log excerpt: `build/tooling/e2e/A15.json`.
- Observation time (UTC): `2026-11-19T14:06:49.789035+00:00`.

```sh
$ADB shell 'pidof org.qbittorrent.android.debug:engine'
$ADB shell 'dumpsys activity services org.qbittorrent.android.debug'
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

## Notes and limits

- A04: the fixture hybrid magnet was delivered by VIEW intent; the app has no intake, so it was neither accepted nor rejected.
- A11: original `wifi_on=1`, `mobile_data=1`; observed 0/0 while disabled; restored to 1/1. Emulator radios are not phone evidence.
- A13: no completed torrent or export UI exists, so no SAF tree export or `adb shell sha256sum` comparison was possible.
- A14: original `user_rotation=0`, `accelerometer_rotation=1`; rotated to 1 and back, backgrounded and recreated the task with `-f 0x10008000`; settings restored.
- A15: no engine port exists. `adb forward`, the Mac no-key probe and the emulator non-loopback probe were NOT run;
  a refusal on an invented port would not prove isolation, so none was substituted.

No retry with a different fixture or weaker check was made. No emulator wipe, alternate AVD/port, app data
reset, global log clearing, phone installation or desktop qBittorrent change was performed.

Required next prerequisite: native M2/M3 (packaged `qbtengine` with JNI/Qt/core start/stop) and UI-3+
transfer/storage/export integration; then `scripts/e2e.py` needs real scenario drivers, since it currently
refuses any Engine screen other than the missing-engine gate.

# M4-lifecycle acceptance — 2026-11-29

Tested on `qbt-tooling-api35-arm64` (Android 15/API 35, 4096-byte pages) with
notifications denied. The final realEngineDebug APK SHA-256 was
`892928bdda4b8d803dce37a81f885b7525a3583ac4479f9516d797b096b04e99`.
Authenticated identity was qBittorrent 5.3.0 / Web API 2.16.2.

- **A10 — partial.** ActivityManager fired a real `dataSync` timeout under a 42-second
  override. The native engine reported `saved=true` and exit 0 for the empty profile,
  the process exited, and Engine showed the resumable budget result. The SystemUI boot
  ANR dialog temporarily covered that screen. Android refused the explicit restart in a
  fresh process after the duration was restored. The app displayed the rejection and
  kept running. Launch after the emulator reboot succeeded. Active-transfer resume was
  unrun. Evidence `build/m4-lifecycle/system-timeout-observed.json` and
  `post-timeout-restart.jsonl` in the same directory.
- **A14 — pass.** Home/return and 90° activity recreation preserved the same authenticated
  engine process and Transfers screen. Stop stayed visible in both layouts. The rotation
  settings and notification permission were restored. Evidence
  `build/m4-lifecycle/final-physical-restart.jsonl`, `02-final-rotated.png` and
  `07-background-return.png` in the same directory.

# Add-input hardening acceptance — 2026-11-29

- **A08 — partial.** On `qbt-tooling-api35-arm64` (API 35, 4096-byte pages), APK
  SHA-256 `b17a97f322f734eeaa54fe095a148e13897247853a6bbc798790cb37c44e8d12`
  matched the installed base APK. Existing benign rejected magnet fixtures returned
  HTTP 400 from both Add and metadata fetch. Authenticated qBittorrent 5.3.0 /
  Web API 2.16.2 continued to respond in PID 3751, with no torrent added. Android
  Add showed rejection text for the same magnet fixtures and plain HTTP and FTP.
  The valid hybrid reached explicit confirmation and was cancelled. See
  `build/add-input-hardening/runtime-report.json`. Live corrupt and oversize
  `.torrent` cases, provider failures, and further URL variants remain open.
