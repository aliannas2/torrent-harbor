# macOS emulator UI tooling

The owner requested tooling setup and a test application that starts visibly in an Android emulator. This experiment is independent of the native feasibility milestones. The Kotlin/Compose foundation opens the Engine screen with **FAILED** and **engine not packaged**. It cannot download or seed torrents.

## Everyday development

Run from the repository root:

```sh
./scripts/dev.sh doctor
./scripts/dev.sh run
./scripts/dev.sh smoke
./scripts/dev.sh diagnose
./scripts/dev.sh watch --samples 6 --interval 10
./scripts/dev.sh logs
./scripts/dev.sh studio
```

`run` opens the emulator window, builds and lints, installs only this project's debug APK, starts its activity and checks the rendered UI and process. It can be rerun after edits. `build` and `emulator` are also independent commands. `studio` opens the existing Gradle project in Android Studio for editing, Logcat, debugger, APK Analyzer and profiling. On first IDE launch, finish its welcome/settings screens using the existing SDK; the command-line workflow does not depend on the IDE wizard. The launchable emulator app is named **Torrent Harbor**. Its application ID is `io.github.aliannas2.torrentharbor.debug` (TH-ID, 2026-12-02; earlier evidence used `org.qbittorrent.android.debug`, whose AVD data was not migrated); tooling explicitly selects `realEngineDebug`. The separately labelled `fakeEngine` flavor is UI test scaffolding and has no functioning engine.

`smoke` performs three fresh process launches, opens Engine from the status chip (`shell.engine_chip`), taps the storage self-check (`engine.self_check`; tags from [UI-TEST-TAGS.md](UI-TEST-TAGS.md)), waits for **Self-check passed**, backgrounds/returns to the app and checks the process and result survived, and asserts the Engine screen and structured event still report `FAILED` with reason `engine not packaged`. It does not clear app data. The self-check writes, reads and deletes a tiny temporary file in the app's private cache; it emits a structured `QbtTooling` Logcat event. No external file or download is involved.

Developer commands print versioned JSON events and nonzero exit codes on failure. Build output goes to `build/tooling/build.log`; emulator startup output goes to `emulator.log`. Diagnostics produce `diagnostics.json`, `meminfo.txt` and `screenshot.png`; smoke produces `smoke.json`; bounded process monitoring appends `monitor.jsonl`. All these paths are ignored. `logs` is a foreground stream stopped with Ctrl-C. `watch` records app process liveness and targeted exit reasons when stopped; it does not invoke an AI provider or apply fixes autonomously.

Agents can invoke the same commands, inspect UI XML and screenshots, read structured app events/exit reasons, make a focused change, then repeat the failed check. Existing agentic assistants in VS Code can use terminal access directly. There is no extra cloud service, token, remote-control daemon or custom agent framework to maintain. VS Code tasks expose the same commands. Use Android Studio's debugger for deeper Java/native issues as integration grows. Ask an agent to monitor with a bounded sample count while reproducing an issue, then diagnose the recorded evidence.

## Agent screen control (all agents)

A second, lighter AVD `qbt-lite-api35-arm64` (`emulator-5582`, 720x1600, 1.5 GB, 2 cores, same API 35 ARM64 image) runs beside the baseline with its own lease file `~/.cache/torrent-harbor/avd-lease-lite.json`. `QBT_AVD=lite` selects it in `dev.py`, every driver that imports `dev`, and `avd-mcp.sh`; the `torrent-harbor-avd-lite` MCP server is preconfigured. Created with `avdmanager create avd -n qbt-lite-api35-arm64 -k "system-images;android-35;default;arm64-v8a" -d pixel_7` and the overrides in `sources/toolchain-lock.json` `emulator_lite`.


`scripts/avd_mcp.py` gives Claude Code, GitHub Copilot and Codex the same emulator loop: start the AVD, install the debug build (`adb install -r`), launch, screenshot, UI tree, tap/swipe/type/keys, wait for an element, and app logcat with crash buffer and exit-info. It is a dependency-free MCP stdio server and a CLI; it reuses `dev.py`'s lock values and `require_emulator` guard, so it acts only on `qbt-tooling-api35-arm64` at `emulator-5580`.

- Claude Code: `.mcp.json` registers `torrent-harbor-avd`; approve it once when the session starts (`/mcp` shows it). It resolves the script from the current worktree.
- GitHub Copilot (VS Code agent mode): `.vscode/mcp.json`; start the server from the MCP view or the prompt in the file, then enable its tools in the agent tool picker.
- Copilot CLI and Codex: add the same command to their MCP config (`~/.copilot/mcp-config.json`, `~/.codex/config.toml`) or use the CLI: `./scripts/avd-mcp.sh call screenshot`, `./scripts/avd-mcp.sh tools`.

Sessions pass `worktree=<own worktree>` so the server installs and launches that worktree's build and app ID; actions require `lane=<lease holder>` once `./scripts/avd-mcp.sh lease set <lane>` is in effect (`~/.cache/torrent-harbor/avd-lease.json`). Screenshots land in ignored `build/tooling/screens/` (full PNG plus a `.preview.png` scaled to 1280 px). The server never switches Android users, uninstalls, clears data or wipes the AVD. Usage rules: [avd-screen-loop skill](../.agents/skills/avd-screen-loop/SKILL.md).

## Selected shell tooling

[sources/toolchain-lock.json](../sources/toolchain-lock.json) records exact versions and provenance for this experiment. The baseline is macOS Apple Silicon, JDK 17, Gradle 8.14.3, AGP 8.10.1, compile/target API 35, min API 30, build tools 35.0.0 and one stock AOSP ARM64 API 35 emulator. The UI packages Compose and DataStore native helpers for ARM64 only. No qBittorrent core/JNI library is included; testing uses only the locked ARM64 AVD.

The helpers use host Python >=3.11 with standard-library dependencies only; the verified host is Python 3.14.7. Gradle wrapper source is pinned by immutable commit. Its JAR matches the published wrapper SHA-256; the distribution URL has a verified SHA-256. Gradle dependency verification records exact retrieved POM/JAR hashes from Google/Maven Central over verified TLS and is enforced on subsequent builds. Initial metadata is a first trusted retrieval record, not an independent audit of every build-tool dependency. UI dependencies are pinned in `android/gradle/libs.versions.toml` and mirrored in the tooling lock. Kotlin 2.2.21 and the matching Compose compiler plugin use the unchanged Gradle 8.14.3 / AGP 8.10.1 / JDK 17 baseline. No native engine library is packaged.

JDK selection is project-local. `scripts/env.sh` selects Homebrew JDK 17 and the existing `~/Library/Android/sdk`, without editing shell profiles or registering a global JVM. `QBT_JDK_HOME`, `QBT_SDK_HOME` and `QBT_HOST_PYTHON` allow explicit local paths. The helpers require the locked JDK version. The Mac's Java default route could not fetch Google's SDK manifests; `-Djava.net.preferIPv4Stack=true` fixed that observed failure. It is scoped to this shell/tooling workflow; TLS validation stays enabled.

Homebrew cask/formula definitions and SDK/Gradle launch scripts were reviewed before execution. JDK and Studio archives are verified through their package checksums. SDK package/revision records and Google archive checksums remain in the tooling lock. Existing SDK 34/35/platform-tools and Homebrew command-line tools were reused. The reviewed CLI files were copied unchanged into the SDK at `cmdline-tools/20.0`: Homebrew’s external CLI path caused `avdmanager` to select its own SDK root and reject the installed image. Android Studio's own runtime is separate from the explicitly selected Gradle JDK; choose the project's JDK 17 in IDE Gradle settings if needed.

Dependencies, Gradle caches, APKs, AVD runtime data and debug signing keys remain outside tracked source. Gradle generates a local debug identity through the standard debug keystore outside the repository; no upstream signing key or WebUI password is used.

## Host installation and AVD creation

The setup used Homebrew `openjdk@17` and the Apple Silicon `android-studio` cask. These unversioned installation commands can drift: compare package versions/archive checksums against the lock before repeating setup on another host. Keep verified archives in local caches if exact older releases are required. Do not silently rewrite the lock to whatever a package manager currently offers.

After selecting the locked JDK and reviewing SDK tools:

```sh
source scripts/env.sh
# Project environment selects the SDK-local pinned command-line tools.
sdkmanager --sdk_root="$ANDROID_HOME" --list_installed
# Complete license prompts interactively when installing these packages.
sdkmanager --sdk_root="$ANDROID_HOME" \
  'emulator' 'system-images;android-35;default;arm64-v8a'
# Create only if this project-specific AVD name is absent. No --force.
avdmanager create avd --name qbt-tooling-api35-arm64 \
  --package 'system-images;android-35;default;arm64-v8a' --device pixel_7
# Answer "no" to a custom hardware profile.
./scripts/dev.sh emulator
```

The API 35 platform/build tools were already installed on this Mac; install those locked packages too if absent on another host. SDK Manager supplies the current package revisions: verify them against the lock before accepting a repeatability claim. The AVD uses the standard `~/.android/avd/` location so Android Studio can find it. It has no personal account. The developer script reserves emulator port 5580 and checks the AVD name and ARM64 ABI before any installation, force-stop, UI interaction or capture. A port collision fails; it does not target a different device. There is no physical-phone install command.

## Verification record

The JDK 17 build/lint and ARM64 emulator smoke run passed. Runtime verification includes structured app events and process-stop detection. Inspect `build/tooling/smoke.json` for the local machine-readable result. The committed sanitized record is [TOOLING-EVIDENCE.md](TOOLING-EVIDENCE.md).

This experiment does not establish native qBittorrent/Qt/libtorrent compilation, engine/API readiness, TLS in the engine, torrent transfers, engine background behavior, 16 KB native loading or real-phone compatibility. The native source baseline is selected in [PORT-REVIEW.md](PORT-REVIEW.md) and the native lock; NDK/CMake/Qt installation and native source builds remain M2 work. Follow [PLAN.md](../PLAN.md) for those gates.

UI-2 adds an unexported foreground-service skeleton in `:engine`, using narrow same-UID
Messenger IPC. Default launches attempt to load `qbtengine`, publish `FAILED(engine not packaged)`
and end only that service process; explicit retry creates a fresh process. `QbtTooling` retains
UI/self-check events and `QbtEngine` carries bounded service-state JSON without credentials or paths.
The notification uses the provisional `dataSync` type. Transfers offers **Stop engine**
even with notifications denied. For the verified API-35 background-budget behavior see the
M4-lifecycle entry in [IMPLEMENTATION-LOG.md](IMPLEMENTATION-LOG.md).

Service/Keystore instrumentation is restricted to the labelled `fakeEngine` flavor, whose
stub rejects startup. After verifying the named AVD with `adb -s emulator-5580 emu avd name`:

```sh
source scripts/env.sh
(cd android && ./gradlew :app:assembleFakeEngineDebug :app:assembleFakeEngineDebugAndroidTest -PqbtFlavor=fakeEngine)
adb -s emulator-5580 install -r android/app/build/outputs/apk/fakeEngine/debug/app-fakeEngine-debug.apk
adb -s emulator-5580 install -r android/app/build/outputs/apk/androidTest/fakeEngine/debug/app-fakeEngine-debug-androidTest.apk
adb -s emulator-5580 shell am instrument -w -e class org.qbittorrent.android.EngineServiceDeviceTest io.github.aliannas2.torrentharbor.fakeEngine.debug.test/androidx.test.runner.AndroidJUnitRunner
```

Inspect the instrumentation summary: Android's shell command may exit zero when tests fail.
Tests cover cross-process failure delivery, explicit retry with a different PID, and Keystore
round-trip/tamper rejection. This flavor has no engine or downloads. Finish with the full default
doctor/unit+lint/run/smoke/diagnose loop so the normal app is left visible.

M3-engine-start adds a device check for the genuine engine APK on the same AVD. Build it with
`-PqbtEngineStage` as described in [android/README.md](../android/README.md), then:

```sh
python3 scripts/android_engine.py apk   # records the verified APK hash in the M2 manifest
python3 scripts/engine_device.py
```

The script refuses to start while another session's instrumentation or tooling run is active.
A cached test process left over from a finished run is not treated as busy. The script also
refuses an APK that differs from the verified hash. It runs these steps:

1. Install with `install -r` and wait for dexopt to settle.
2. Grant `POST_NOTIFICATIONS` to the debug app for this run only so the notification Stop
   action can be tested. The running Transfers screen also has **Stop engine**.
3. Launch the app and require:
   - service `engine_api_ready` with identity 5.3.0 / Web API 2.16.2;
   - native `engine_start_accepted`, `engine_tls_ready` and RUNNING events;
   - the live empty transfer list.
4. Check the private config policy, the `/proc/net/tcp` listener and the four rejection probes
   through `adb forward`, then the engine's private log.
5. Stop through the notification action and require a native `engine_stopped` with exit 0 and
   `saved=true`, then service STOPPED and the `:engine` process gone.
6. Leave and relaunch the app. Require a new process and a new username, then stop again.
7. Scan Logcat for the usernames, the hash marker, the profile path and the temporary-password
   text, and restore the permission state.

Evidence goes to the ignored `build/tooling/engine/` directory: `engine-check.json`,
`engine-events.jsonl` and screenshots. Review those files before sharing them.

For M4-lifecycle on the same AVD, save the existing notification grant, rotation settings
and `device_config get activity_manager data_sync_fgs_timeout_duration` before testing.
Deny the permission before launching. Check Transfers and its **Stop engine** button after
rotation and a Home/return cycle, then use that button and restart from **Start engine**.
To exercise the Android timeout, start from a clean AVD boot and set
`device_config put activity_manager data_sync_fgs_timeout_duration 42000` before starting
the first engine session. A newly lowered limit can include time already used by the app.
After Transfers loads, send the app Home.
Wait for ActivityManager's `FGS (dataSync) timed out` event and match the shutdown to the
native saved exit and the service's resumable budget result. Return to the existing task and
verify the budget message and try an explicit restart. Record any platform start rejection.
Restore the prior values after the run.
If the original duration was unset, use `device_config delete activity_manager
data_sync_fgs_timeout_duration` to restore it.

Packaging notes:

- Run Gradle from a shell that has sourced `scripts/env.sh`, which selects JDK 17.
- `engine_device.py` takes no arguments. Even `--help` starts a full device run.
- `./scripts/dev.sh run` writes the default no-engine APK to the same output path as the engine APK.
- Debug engine APKs are not byte-identical across rebuilds.
- So copy the engine APK you tested to ignored `build/review/` and quote that file's hash. A rebuilt APK needs `android_engine.py apk` and `engine_device.py` run again.

### Live Settings and Log

Use the named 4 KB AVD with the engine stopped, the launcher unlocked and the
Android `data_sync_fgs_timeout_duration` override unset. The app needs window
focus to exercise the platform clipboard.

```sh
source scripts/env.sh
(cd android && ./gradlew --offline :app:assembleRealEngineDebugAndroidTest -PqbtEngineStage="$PWD/../build/m2-android/engine-stage")
python3 scripts/ui6_live.py path/to/verified-realEngineDebug.apk --sha256 <expected-sha256>
```

The runner checks the APK against the verified native stage, then hashes the
installed base APK before instrumentation. The test changes and restores
`anonymous_mode` through Settings. An independent authenticated read verifies
each change, with a restoration fallback if the UI fails. The open Log screen
receives new engine rows from another brief change and restoration of the same
preference. The test checks the live page boundary, copies a redacted synthetic
app event through the Android clipboard, then uses in-app Stop and Start to
verify a new PID and fresh Settings and Log views.
The report under `build/ui6-live/report.json` contains only allowlisted
checkpoints and the tested hashes.

UI-3 adds a repeatable fake-flavor transfer-list screen check on the same AVD:

```sh
./scripts/dev.sh fake-screen
```

It builds `assembleFakeEngineDebug`/`assembleFakeEngineDebugAndroidTest`, installs only the
`io.github.aliannas2.torrentharbor.fakeEngine.debug` app and its test APK, and runs all instrumentation,
requiring the JUnit `OK (N tests)` summary (`build/tooling/fake-instrumentation.txt`). It then
force-stops only the fake app, cold-launches it, requires **FAILED — engine not packaged**, taps
**Open fixture transfer list (NO ENGINE)**, and waits for the **FIXTURE DATA — NO ENGINE** banner,
the replayed partial update (Alpha 57.0%) and the removal of the Foxtrot row. The result and
screenshot are `build/tooling/fake-screen.json` and `fake-screen.png`. All of that evidence is
synthetic fixture replay (`app/src/fakeEngine/assets/fixtures/transfer-list.json`); it does not
exercise an engine. The default APK contains no fixture assets, and its transfer route remains
behind the missing-engine gate. Finish with the default doctor/unit+lint/run/smoke/diagnose loop.

Since UI-5 the same command also taps the Alpha fixture row and checks Details. General shows the
name, Back and the action row. Files shows `track01.flac`/`cover.jpg`. Trackers shows the
read-only DHT row and a real tracker with Edit and "Not working". Peers shows the delta merge
(client A at 40.0 KiB/s, client C removed). The banner is checked on every tab. The data is
`app/src/fakeEngine/assets/fixtures/details.json`, and actions only record "Fixture only". The
report adds `details_tabs_checked`, and the screenshot is `build/tooling/fake-details.png`.

UI-4 adds an external add-intent check on the **default** realEngine APK. Run it after `run`:

```sh
./scripts/dev.sh add-intents
```

It force-stops only the POC app and sends implicit intents restricted with `-p` to the app's package, so the manifest filters are what resolve them:

- VIEW with a labelled magnet
- VIEW with a malformed magnet
- SEND `text/plain` with an https link that carries a fixture passkey
- SEND `text/plain` with http and with ftp links

For accepted inputs (the magnet and the https link) it requires the confirmation text plus **FAILED — engine not packaged**. For rejected inputs it requires the rejection text and checks that nothing is kept pending. It checks that no **Add** button is visible and that the passkey query is not displayed. It then taps **Cancel**, and finally checks via `run-as` that `cache/import` holds no staged files.

Output: `build/tooling/add-intents.json` and `add-intents.png`.

Nothing can be added: the default APK has no engine. The fakeEngine instrumentation additionally covers SAF/MediaStore staging (including the 10 MiB + 1 rejection) and the add screen against a labelled recording double.

An optional host Qt parser check consumes the actual JVM config-writer output, never a desktop profile:

```sh
QBT_CONFIG_EVIDENCE="$PWD/build/tooling/ui2-config.ini" ./android/gradlew -p android :app:testDebugUnitTest --rerun-tasks
clang++ -std=c++17 tests/qt_settings_roundtrip.cpp -F/opt/homebrew/opt/qtbase/lib -framework QtCore -Wl,-rpath,/opt/homebrew/opt/qtbase/lib -o build/tooling/qt-settings-roundtrip
build/tooling/qt-settings-roundtrip build/tooling/ui2-config.ini
```

This checks the available host Qt 6.12.0 QSettings parser only; Android's locked Qt 6.10.0
and native revalidation remain unverified. Ambiguous INI encodings fail closed in the writer.

Activity Compose is pinned to 1.10.1: 1.11.0 requires compile API 36, outside this API 35 baseline.

## Repeatable acceptance run (Q1, Q2)

`scripts/acceptance.py` is the single entry point for the real-engine user flow on the named AVD. It consolidates `engine_device.py`, `e2e.py`, `ui6_live.py`, the transport and storage parts of the `m4_*.py` drivers, and the per-package device drivers. Build `realEngineDebug` and its test APK, then install both into a dedicated test user and switch to that user (`am switch-user <id>`). Then run:

```sh
cd scripts && QBT_LANE=Q python3 acceptance.py --sha256 <apk sha256> --source-sha <commit> [--only A03 A08] [--selectors]
```

- **Steps.** PRE always runs. Each step prints PASS, FAIL or BLOCKED with evidence, and a failure never stops later independent steps. Steps whose prerequisites did not pass are BLOCKED. Phone, 16 KB and long-duration IDs are listed as PENDING.
- **Fixtures.** The run uses owned fixtures only: a host loopback seeder, a web seed, generated `.torrent` and media files, and a temporary search provider.
- **Changes to the device.** Settings the run changes are saved to `build/qa/run-<sha>/restore.json` before they change. CLEAN restores them, deletes the run's torrents and media, and stops the engine. Rerunning `--only CLEAN` repairs an interrupted run.
- **Outputs.** Results go to `build/qa/run-<sha>/` (`results.json` for the latest invocation, `runs/results-<time>.json` for every invocation so `--only` reruns keep earlier evidence, `events.jsonl`, `selectors.md`). Screenshots of every screen and state go to `build/qa/baseline-<sha>/`.
- **Root access.** On the emulator, downloads are read through `su` from `/data/media/<user>`, so checksum steps are emulator-only.
- **Duration.** A full run took about 27 minutes in Q1. Q2's extra steps add about 15 minutes, of which SETTINGS-HUB takes 7. Start the run detached, so that an interrupted terminal cannot leave the device half-configured.
- **Foreground-service budget (N4).** Android 15 limits a `dataSync` foreground service to 6 hours in 24 for each app and user. Once a profile's engine has used that budget, every start fails with `FOREGROUND_START_DENIED`, and logcat shows `FGS (dataSync) timed out … u<id>`. Long iteration in one profile uses up the budget. Q2 used it up in users 13 and 12. Check logcat for that line before a full run, and keep `--only` iteration short.

- **Test user.** Pass `--user <id>` for the profile the run uses. That user must be the foreground user. Lanes do not switch the foreground user; the coordinator assigns a profile that is already in front.
- **Busy check.** PRE refuses to start while another host command drives this AVD. Commands whose `QBT_AVD` names another profile (for example the lite AVD) are ignored.
- **Steps added in Q2.**
  - A05: owned v2-only and hybrid `.torrent` files over the web seed, checksum and v2 hash.
  - A13: export a completed multi-file torrent into an owned `Documents/q2-export-<hex>/` folder through the system folder picker, and compare checksums.
  - SEARCH-REAL: one real LimeTorrents result through the S1 "Preparing preview…" row into Add. It needs network access and is BLOCKED when no results arrive.
  - THEME: light and dark screenshots of Transfers, Add and Search. It sets `cmd uimode night` for the test user and restores it afterwards.
  - ADD-INPUT: runs `LiveAddInputTest` after CLEAN. It is BLOCKED if the profile still has torrents of its own.
  - SETTINGS-HUB (UI-R3): opens every hub row in light and dark. Storage, Networks and Trackers must show `settings.applies_now` with no save bar. On Speed, an edit must show `settings.unsaved`, and Back must show the discard dialog with its resource IDs. The discarded value must not reach the engine. The Settings helpers open their page with `settings.row.<id>` first.

**Selectors.** Every UI selector is in the `SELECTORS` catalogue in `acceptance.py`, as one of:

- `tag`: a resource ID from [UI-TEST-TAGS.md](UI-TEST-TAGS.md);
- `text` or `desc`: only for system UI (DocumentsUI) and asserted strings, with a stated reason.

A tag may carry a text fallback, used only when the tag is missing from the dump. Today that applies only to AlertDialogs such as `confirm-recheck`, which do not export resource IDs. Each fallback use is recorded in the step's `text_fallbacks` evidence.

`python3 -m unittest tests.test_acceptance_selectors` checks that:

- every tag matches a documented pattern and exists in the app source;
- every text selector states a reason;
- the driver uses exactly the catalogued keys.

`--selectors` prints the catalogue.

## Acceptance prerequisite audit

The requested real-engine acceptance attempt is recorded in
[ACCEPTANCE-LOG.md](ACCEPTANCE-LOG.md). The default `realEngineDebug` flavor name
does not mean an engine is packaged: this build still reports `engine not packaged`.

```sh
./scripts/dev.sh doctor
./scripts/dev.sh run
# Separate terminal; Ctrl-C stops only this loopback HTTP fixture server.
/opt/homebrew/bin/python3 scripts/fixture_server.py
# After the server is ready, in the project shell:
./scripts/dev.sh e2e
```

[fixture_server.py](../scripts/fixture_server.py) creates one random 2 MiB file
under ignored `build/tooling/e2e/fixture/`, prints its SHA-256 and produces v1,
v2 and hybrid metainfo. Subsequent invocations reuse and verify the same bytes;
they refuse mismatches. It serves only those four files on `127.0.0.1:8765`,
including HTTP byte ranges. Metainfo uses `10.0.2.2:8765` for emulator access.
It is a web seed, not a BitTorrent peer or metadata-exchange server. Magnets
include `xs`/`ws`; peer-based metadata acquisition remains unverified.

`e2e` verifies the named ARM64 AVD and records each requested acceptance ID in
order under ignored `build/tooling/e2e/`. It currently implements a **failing
prerequisite audit for the engine-less UI**, not complete real-engine scenarios.
It attempts magnet/invalid-input intents, three cold starts, emulator network
toggles and activity rotation/recreation; it restores changed settings. Every
engine-dependent row fails, with unexecuted parts stated explicitly. Exit 1 is
expected for this baseline. It refuses an unexpected Engine screen, so a future
engine integration requires implementing the actual transfer/storage/security
steps before using this command as a passing suite. It never substitutes the
private-cache self-check or an unused-port refusal for torrent/security evidence.
Review excerpts locally before sharing; only the redacted summary is committed.
Use `--acceptance-id A14 --acceptance-id A15` for a focused follow-up; previous
rows are combined only when their APK and fixture hashes match the current run.
