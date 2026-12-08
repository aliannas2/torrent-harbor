# Implementation log

One dated entry per completed or attempted work package. Newest first. Record commands, versions,
test counts, evidence paths (ignored paths are fine) and everything left unverified. Never record
credentials, API keys, passkeys, device serial numbers or absolute home-directory paths.

Entry template:

```
## YYYY-MM-DD — <package id and name> — <done | partial | blocked>
Commits: <short hashes>
Commands run: ...
Versions added/changed: ...
Tests: <unit n passed / m failed>, <emulator checks>
Evidence: build/tooling/<file>, docs/<file>
Unverified / open: ...
```

## 2026-11-15 — M0/M1 native source baseline and bridge contract — done (source/planning scope)

Commits: commit containing this entry (`git log --grep='M0/M1'`).
Owner clarification: use the already configured AVD for the current development
target. M0 is complete for that named configuration/validation route; no physical
phone selected/connected and no phone/OEM behavior claimed.

Implemented artifacts: docs/TARGET-DEVICE.md, PORT-REVIEW.md, FEATURE-PARITY.md
skeleton and NATIVE-BRIDGE.md contract v1; reconciled UI-PLAN section 3.2 with
start(configDir, dataDir, initialWebUiPassword), bounded/authenticated readiness,
requestStop/state/lastError, fresh engine process, private config and Logcat schema.
Refreshed host/architecture/tooling/plan routing. No JNI implementation added.
Native entries of sources/toolchain-lock.json now select immutable source commits
and license references/hashes; NDK archive is pinned to Google's published SHA-1.
sources/plugins.json enumerates 8 upstream-provider candidates plus Academic
Torrents with source hashes, licenses, requirements and explicit NOT RUN results;
9 candidates, 0 qualified, 0 packaged, no established default Lua pack.

Commands run: read required repository documents/source; `python3
scripts/fetch_upstream.py android-port-reference` (fetched pinned commit) and
`python3 scripts/fetch_upstream.py qbittorrent` (existing clean pin verified);
`python3 scripts/doctor.py` before/after `source scripts/env.sh`;
SDK `adb devices -l`, explicit named-AVD `emu avd name` and read-only model/OS/API/
ABI/page-size/df/power/idle queries; clang/git/Python versions, xcode-select,
xcrun SDK version, sw_vers and filesystem free-space checks. Ran individual
`git apply --check` for all five 5.3.0 reference patches against the clean official
pin (all exit 0); did not apply patches or execute upstream scripts. Resolved
release Git tags (peeling annotated tags) using `git ls-remote`, retrieved exact
license/source files over verified TLS, read Google SDK repository XML and Qt/
Python official documentation. Parsed provider source with AST, never imported or
executed providers. Source/licenses/metadata evidence stays in ignored
build/native-review/; no credentials/private device logs are committed.

Versions selected: Qt host/target 6.10.0, NDK r27c 27.2.12479018, CMake 3.30.5,
Ninja 1.12.1, libtorrent 2.0.14, Boost 1.88.0, OpenSSL 3.5.9, zlib 1.3.1,
CPython 3.13.18 (future worker, matching source host tools). Native API 30,
ARM64-only, existing min/compile/target 30/35/35 and JDK/Gradle/AGP unchanged.
GUI=OFF, WEBUI=ON, PLUGINS=ON, STACKTRACE=OFF. Bundled Lua 5.5.0/LuaBridge macro
301 and notices preserved at the qBittorrent pin; no external replacement.

Validation: JSON/immutable-pin/license-hash and Markdown local-link checks,
source-checkout cleanliness, `git diff --check` (see final verification in this
commit). No app/engine build, unit suite, emulator app launch/install, native
runtime, TLS or transfer check executed in this task. Existing UI results remain
historical. M0 read-only AVD inventory: Android 15/API 35, ARM64, 4096-byte pages,
5.3 GiB available in /data. Host NDK/CMake/Ninja still absent; no tools installed.

Unverified/open: first native build and full transitive bootstrap/patch application
(M2); Qt service/JNI initialization, stop/credentials and actual API identity (M3);
Python r27c/API30 source wrapper replacing upstream r27d/auto-install/prebuilt
helper paths; foreground timeout/storage/security, default-provider qualification,
16 KB load, API30 minimum qualification, phone/OEM behavior, all transfers and
release licensing/source distribution. No reference scripts/APKs/binaries used,
no phone mutation and no desktop qBittorrent installation/profile touched.

## 2026-11-15 — Planning and tooling POC — done

Commits: see `git log` for the tooling POC and UI plan commits.
Commands run: `./scripts/dev.sh doctor|build|run|smoke|diagnose` for the POC app only.
Versions: see sources/toolchain-lock.json (partial, tooling scope only).
Tests: POC smoke passed on the ARM64 API 35 AVD; no engine, no UI packages yet.
Evidence: docs/TOOLING-EVIDENCE.md.
Unverified / open: everything in PLAN.md M0-M7 and docs/UI-PLAN.md UI-0 to UI-9.

## 2026-11-15 — UI-0 Kotlin/Compose foundation — done

Commits: UI-0 commit containing this entry (identify with `git log --grep=UI-0`).
Implemented: replaced the Java activity/layout with Kotlin/Compose, manual application graph,
Material 3 dynamic light/dark theme, placeholder NavHost routes, EngineGate, five engine states,
loopback-only cleartext configuration and manifest input filters without handlers. The default
application is `org.qbittorrent.android` with `.debug`; no native bridge or fake engine is included.
The distinct fakeEngine debug label reads “NO ENGINE”; its release variant is disabled.
Compose/DataStore native helpers are packaged for ARM64 only, not a qBittorrent engine.
Updated tooling targets and retained the structured QbtTooling event mechanism.

Commands run from the repository root (Gradle after `source scripts/env.sh`):
`./scripts/dev.sh doctor`; `(cd android && ./gradlew --write-verification-metadata sha256 help)`;
`(cd android && ./gradlew :app:testDebugUnitTest :app:lintDebug)`; `./scripts/dev.sh run`;
`./scripts/dev.sh smoke`; `./scripts/dev.sh diagnose`.
Also built `:app:assembleFakeEngineDebug`, inspected both APKs with SDK aapt2/unzip, and checked
`:app:tasks --all` to confirm no fakeEngine release task. The fake APK was not installed.

Versions: Gradle 8.14.3 (corrected the pre-existing wrapper URL mismatch), AGP 8.10.1,
Homebrew JDK 17.0.21.0.3, compile/target API 35, min API 30, build tools 35.0.0.
Kotlin/compiler plugins 2.2.21; Compose BOM 2025.10.01; Material 3 1.4.0; Activity 1.10.1;
Navigation 2.9.5; Lifecycle 2.9.4; coroutines 1.10.2; OkHttp/MockWebServer 4.12.0;
serialization 1.9.0; DataStore 1.1.7; WorkManager 2.10.5; Security Crypto 1.1.0;
JUnit 4.13.2; Turbine 1.2.1; AndroidX test extension 1.3.0.
Pins are mirrored in the catalog/tooling lock. Reviewed the generated verification diff:
all 486 existing SHA-256 entries retained, 498 added, no trust exclusions or verification bypass.
This is first-retrieval checksum evidence, not an independent dependency audit.

Tests: final combined suite 80 passed / 0 failed (1 foundation test, 79 API tests in UI-1).
Lint passed with 0 errors and 10 warnings (version notices and backup extraction rules).
Named ARM64 API 35 AVD: three cold launches, cache write/read/delete self-check, structured
current-process FAILED/missing-engine event and background/return passed. Final diagnostics,
exit reasons and screenshot were read: visible Engine card says FAILED, “engine not packaged”,
and downloads/seeding unavailable; only expected force-stop/package-update exit reasons.

Focused corrections after reading failure output: removed the duplicate assembleDebug alias;
provided a lintDebug alias selecting the default flavor; replaced Activity 1.11.0 (requires API 36)
with 1.10.1. Repeated the failed step, then the full loop. Repeated the full loop after restricting
transitive native helpers to ARM64 and after the final API key-redaction check.
Evidence (ignored): build/tooling/build.log, ui-unit-lint.log, metadata-refresh.log, fake-build.log,
variant-tasks.log, ui-smoke.log, smoke.json, diagnostics.json, meminfo.txt, screenshot.png.

Done criteria: app builds; testDebugUnitTest passes; launch shows Engine FAILED with reason
“engine not packaged” — all three met.
Unverified / open: Compose instrumentation/TalkBack, dark-mode and recreation coverage;
real engine/API startup, service/JNI, runtime security/Keystore integration, native 16 KB loading,
phone behavior and all torrent transfers. No downloading or seeding capability is claimed.

## 2026-11-15 — UI-1 pinned Web API client and fixtures — partial

Commits: foundation `472f144`; UI-1 commit containing this entry (identify with `git log --grep=UI-1`).
Implemented: QbtApiClient and AppApi/AuthApi/SyncApi/TorrentsApi/TransferApi; serialization models,
typed/redacted errors, bounded uploads/responses, loopback-only origin, no proxy or redirects,
in-memory cookie bootstrap with Origin/Referer and fresh Bearer key lookup per native request.
Authentication failures are surfaced without disabling auth or silently falling back to cookies.
Corrupt header keys are rejected without echoing their values. Native preference writes accept
only the verified native subset, excluding WebUI authentication/binding/protection controls.
No logging interceptor, persistent torrent rows, JavaScript bridge or native stub is added.

Source reviewed before endpoint/model implementation: pinned qBittorrent commit
`9213075dd5f7b352208361c6a84c1c115efc898e`, `src/webui/api/appcontroller.cpp`,
`authcontroller.cpp`, `synccontroller.cpp`, `torrentscontroller.cpp`, `transfercontroller.cpp`,
`apicontroller.cpp`, `serialize/serialize_torrent.h` and `.cpp`; API-key/session handling in
`src/webui/webapplication.cpp` and `src/base/utils/apikey.cpp`; ETA sentinel in `src/base/types.h`.
Important contracts: add returns counters/IDs (including pending HTTP 202); parseMetadata returns
an array with nested info/files; fetchMetadata can return hash-only/empty pending objects;
setShareLimits requires mode/action too; torrents stop/start replace older pause/resume names.
Raw partial sync objects retain omitted-vs-null fields for the future UI-3 in-memory merger.

Fixture provenance: the source pin exists and is clean. Reviewed its CMake dependency checks;
the Mac lacks CMake on PATH and the Qt/Boost/libtorrent installations needed for a source host
build. A pinned-source qbittorrent-nox build/capture was not feasible in this session. No desktop
qBittorrent installation/profile was used or modified, and no third-party build script was run.
All 17 fixtures in android/app/src/test/fixtures/api/ have a JSON provenance header stating
“derived from source, not captured”, engine version/commit/source and synthetic-value status.
The test-only envelope is unwrapped before parsing. buildInfo values are source constraints,
not measured dependency versions. Fixtures contain no credentials, API keys or real torrent data.

Commands run: same complete ordered root verification loop as UI-0:
`./scripts/dev.sh doctor`; `(cd android && ./gradlew :app:testDebugUnitTest :app:lintDebug)`;
`./scripts/dev.sh run`; `./scripts/dev.sh smoke`; `./scripts/dev.sh diagnose`.
Gradle used `source scripts/env.sh` for the locked JDK. Also inspected unit-result XML, lint,
APK ABI/labels, final diagnostics/exit-info/memory and screenshot; `git diff --check` passed.
No additional dependency versions beyond the UI-0 catalog/lock. The metadata refresh command
and diff review are recorded in UI-0. A multipart test initially failed because OkHttp inserts
Content-Length headers; corrected the test parser, repeated the failed step, then reran the full
loop. The final key-redaction change also passed the full loop before committing.

Tests: 80 total passed / 0 failed: 52 MockWebServer request-contract cases (51 distinct endpoints,
two add transports), 14 client security/error tests, 13 fixture/model tests and 1 foundation test.
Every endpoint used by UI-PLAN sections 5.1–5.5 is covered; copy-magnet uses the snapshot field,
and lists use sync/maindata rather than torrents/info. Lint: 0 errors / 10 warnings.
Final emulator loop passed: three cold starts, private-cache self-check, structured missing-engine
state and background/return. Diagnostics and screenshot show FAILED, “engine not packaged”, and
unavailable downloads/seeding. APK contains only ARM64 AndroidX helpers, no qBittorrent core.
Evidence (ignored): build/tooling/ui-unit-lint.log, build.log, ui-smoke.log, smoke.json,
ui-diagnose.log, diagnostics.json, meminfo.txt, screenshot.png; unit-result XML under android/app/build/.

Done criteria: MockWebServer tests for every endpoint used by sections 5.1–5.5 — met.
Fixtures captured from the pinned engine — NOT met; source-derived fallback implemented as
explicitly allowed for this session. This criterion requires an isolated source-built host engine
(or the future pinned Android engine) and reviewed runtime captures before UI-1 is fully done.
Unverified / open: real-engine HTTP/auth/session behavior, Android client-to-engine integration,
service/Keystore/JNI, full sync merging/lifecycle, Compose instrumentation, native/phone behavior
and downloads. The API client is not wired to the UI yet. No download capability is claimed.

## 2026-11-15 — UI-1 completion: pinned host API captures — done

Commits: UI-1 completion commit containing this entry (resolve with `git log --grep=UI-1`).
UI-1 was the next incomplete package: this entry resolves the captured-fixture gap in the earlier
partial UI-1 entry. UI-2 was not implemented in this session; it is next and the native track has
now provided docs/NATIVE-BRIDGE.md independently.

Built the genuine pinned qBittorrent source as an ARM64 macOS headless app in an ignored tree,
then captured twelve normalized API fixtures using a disposable explicit profile/configuration.
Source pin: qBittorrent `9213075dd5f7b352208361c6a84c1c115efc898e`; libtorrent 2.0.11
`9d7443f467147d1784fb7516d2a882db1abb5a8b`; try_signal
`105cce59972f925a33aa6b1c3109e4cd3caf583d`; verified Boost 1.85.0 archive/header tree.
Source checkouts remain clean; qBittorrent CMake writes its version header in an ignored source
copy. The owner's desktop app/profile was not used, installed over or modified. No phone was used.

Host versions: CMake 4.5.0, Ninja 1.13.2, Qt 6.12.0, Boost 1.85.0, libtorrent 2.0.11.0,
OpenSSL 4.1.0 as reported by the headless engine, zlib 1.2.12, AppleClang 21.0.0.21000101.
Source-built libtorrent links existing OpenSSL 3.6.4, while qBittorrent/Qt use 4.1.0: the mixed
host linkage is recorded, not selected for Android or qualified for engine TLS. Exact source,
formula and ARM64 bottle identities are in sources/host-fixture-lock.json; existing crypto/SDK
inputs are fingerprinted. Current Homebrew metadata identifies openssl@3 3.5.9, so it was not
substituted for the installed 3.6.4 provenance. Its full original source/archive provenance and
byte-for-byte host rebuild reproducibility remain unverified. This does not replace the native lock.
Flags: GUI=OFF, WEBUI=ON, PLUGINS=ON, STACKTRACE=OFF (fixture host only).
Host binary SHA-256: `efff71804f30510eb43e33cd79d2b3b184d71b0b5bf8c02ca3d6a3b30f5cfd19`.

Reviewed pinned source/formula files before third-party build tools. Installed checksummed host
bottles for CMake/Ninja/Qt and required missing dependencies with Homebrew auto-update/cleanup
and installed-dependent checking disabled. Boost was extracted from its verified archive without
running its build scripts. The current libtorrent 2.1.x formula was not used. Gradle 8.14.3,
AGP 8.10.1, JDK 17 and every Android dependency pin remain unchanged.

Capture retained LocalHostAuth, CSRF and Host-header protections; control/peer listeners were
loopback-only, with DHT/PeX/LSD/UPnP disabled and verified before adding owned stopped metainfo.
Used a fresh random username/password, source-matching PBKDF2 hash, cookie login, API-key
rotation/logout and subsequent Bearer identity checks. No credential/API-key values entered
fixtures, logs, arguments or environment. The real cookie login returned HTTP 204; an
unauthenticated private API call returned 403. Parsed an owned 8192-byte metainfo fixture through
the real API, waited for stoppedDL, captured its tag-only delta, then verified graceful exit zero.
Captured transfer counters show zero payload downloaded/uploaded.

Twelve captures: buildInfo, preferences (native subset), parseMetadata, add, maindata full/delta,
properties, files, trackers, torrentPeers, transfer, missing-hash error. Every captured envelope
records the engine/API versions, immutable commit, HTTP status, build info, binary hash and
normalization. Replaced only generated profile prefixes and omitted sensitive preference fields.
All seventeen earlier source-derived edge fixtures retain their truthful provenance headers.
Added captured-model tests and a regression proving the native client accepts HTTP 204 login.

Commands run (root unless shown): host source/submodule fetch, verified archive fetch/resume;
`HOMEBREW_NO_AUTO_UPDATE=1 HOMEBREW_NO_INSTALL_CLEANUP=1 HOMEBREW_NO_INSTALLED_DEPENDENTS_CHECK=1 brew install --force-bottle cmake ninja qtbase qttools`;
`./scripts/build_fixture_host.sh`;
`/opt/homebrew/bin/python3 scripts/capture_api_fixtures.py --binary build/host-fixtures/qbt-build/qbittorrent-nox.app/Contents/MacOS/qbittorrent-nox`;
`/opt/homebrew/bin/python3 -B -m unittest discover -s tests -p 'test_*.py'`;
`source scripts/env.sh`; `(cd android && ./gradlew --write-verification-metadata sha256 help)`
(diff reviewed: no metadata change); `./scripts/dev.sh doctor`;
`(cd android && ./gradlew :app:testDebugUnitTest :app:lintDebug)`;
`./scripts/dev.sh run`; `./scripts/dev.sh smoke`; `./scripts/dev.sh diagnose`.
Read final diagnostics, targeted app events, exit-info, memory and screenshot. No emulator wipe,
AVD/port change, global log clearing or reset/reinstall of another app was used.

Focused failures/fixes: archive timeout resumed over verified TLS/IPv4, then checksum verified;
Qt's split LinguistTools required its explicit package path; capture expected 200 for a successful
204 cookie login, corrected from runtime evidence; the initial row was checkingResumeData,
so capture now waits boundedly for the requested stopped state and recaptures instead of editing
response values. Emulator am start -W timed out once but fresh UI/events proved the app visible.
Tooling now follows that OS wait timeout with the existing bounded UI/process assertions;
missing UI/dead process still fail (three regression tests). Repeated failed checks and the full
ordered Android loop before committing.

Tests: 92 JVM passed / 0 failed (52 request contracts, 15 client security tests, 13 source-derived
model tests, 11 captured-model tests, 1 foundation); 9 Python helper tests passed / 0 failed.
Lint: 0 errors / 11 warnings (locked version notices, ARM64-only ChromeOS notice, backup rules).
Final default-app loop passed: three cold launches, private cache self-check, current-process
structured FAILED/missing-engine event and background/return. Final screenshot shows the Engine
FAILED card, “engine not packaged”, unavailable downloads/seeding and “Self-check passed”.
Default APK SHA-256 unchanged: `eb0abef9b55ad9dfeb46c41e894dea408cb59b3e5516758af129bfdb3d97d8aa`.

Evidence: docs/HOST-API-FIXTURES.md; android/app/src/test/fixtures/api/captured/; ignored
build/host-fixtures/ configure/build/capture logs and manifest;
build/tooling/ui1-unit-lint.log, ui1-run.log, ui1-smoke-final.log, ui1-diagnose-final.log,
smoke.json, diagnostics.json, meminfo.txt and screenshot.png. Syntax/editor diagnostics passed.
Done criteria: MockWebServer coverage for every section 5.1–5.5 endpoint — met;
fixtures captured from the pinned engine — now met. UI-1 is complete.
Unverified: Android engine/service/JNI/Keystore, actual client-to-Android-engine HTTP integration,
real peers/announces (captured peers empty and discovery trackers disabled), phone behavior,
engine TLS, native page-size qualification, torrent transfer/export and release readiness.
The Android app still has no engine and cannot download or seed anything.

## 2026-11-15 — Requested emulator acceptance attempt — failed prerequisites

Default `realEngineDebug` setup (`./scripts/dev.sh doctor`, then `run`) exited 0;
the APK still shows `FAILED / engine not packaged`, without a version. No native
Android engine was added. See [ACCEPTANCE-LOG.md](ACCEPTANCE-LOG.md) for all twelve
requested IDs, per-ID APK hashes, commands, expectations, observations, failures
and ignored redacted excerpt paths. Zero acceptance IDs passed. No phone evidence.

Added the owned-fixture HTTP helper and `./scripts/dev.sh e2e` prerequisite audit.
The helper retains one random 2 MiB file and produces v1/v2/hybrid metainfo with
HTTP range support on Mac loopback. Existing isolated host libtorrent 2.0.11 parsed
all three formats; an emulator-shell HTTP fetch through 10.0.2.2 matched SHA-256.
Neither check is an Android app torrent transfer. Magnets include exact-source and
web-seed URLs; no metadata-exchange peer was implemented.

The recorder evaluated A01–A08, A11, A13–A15 in order. It delivered fixture/invalid
input intents, performed three app cold starts, toggled emulator Wi-Fi/data and
rotated/recreated the activity, restoring settings. Missing transfer/import,
multi-file, resume, SAF export and control-endpoint implementations prevented the
actual engine scenarios. A15 forwarding/LAN/auth probes and A13 export/checksum
were not run; an unused-port refusal or cache self-check was not substituted.

Tooling corrections followed captured failures: exclude UI Automator's boolean
password attribute from credential detection and sanitize strings before JSON
escaping; replace unsupported `--activity-new-task` with intent flags
`-f 0x10008000`, retaining the original A14 failure and repeating A14/A15 with the
same APK/fixture. Every acceptance result remained FAIL. The focused run exited 1.

Verification: 15 Python helper tests passed; app build/lint passed; changed Python
editor diagnostics and `git diff --check` passed. Final targeted diagnostics show
the app visible/running with missing-engine state and expected force-stop exit
records. The fixture server was stopped after verification; its bytes remain
ignored for repeat use. No desktop qBittorrent, phone, dependency pins, emulator
data or other app was modified. Native M2/M3 and UI integration remain prerequisites
for the requested real-engine end-to-end verification.

## 2026-11-19 — UI-2 engine service and lifecycle skeleton — done

Commits: lifecycle/configuration/credentials `50e3efb`; service/UI wiring and this entry in the
following `UI-2` commit (resolve with `git log --grep=UI-2`). UI-0/UI-1 were already complete;
this session implements UI-2 only. UI-3 is next. UI-7/UI-8 remain untouched.

Implemented the unexported foreground EngineService in its own `:engine` process, same-UID
Messenger IPC, EngineController StateFlow, explicit start/stop/retry, Binder-death handling and
one consumed native lifetime per process. A terminal-state acknowledgement lets a cold Activity
receive immediate failures before the service ends its own process. It waits at most two seconds,
within the remaining explicit-stop deadline; shutdown timeout does not wait for acknowledgement.
There is no sticky/boot restart. A stale Stop notification also ends an idle service without
loading native code. UI state and fixed error copy render all five lifecycle states.

NativeBridge instance methods exactly match docs/NATIVE-BRIDGE.md, including JVM return/argument
types verified by reflection: start(configDir, dataDir, initialWebUiPassword): Boolean,
requestStop(): Unit, state(): Int, lastError(): String?. The real flavor loads `qbtengine`
(the UI-2 library-basename expectation for M3); no such library or JNI implementation is packaged.
The rejecting stub lives only in fakeEngine; lifecycle test stubs live only in JVM tests.
Default APK dex inspection confirms its factory calls NativeBridge.load(), not the flavor stub.
The fake APK label still reads “NO ENGINE”; neither flavor can download or seed.

Startup selects/releases a loopback ephemeral port, generates fresh SecureRandom 16/32-character
username/password credentials and atomically writes backup-excluded profile configuration.
Profile/config/resume/download roots are distinct; URI/relative/overlapping and symlink-escape
paths fail closed. The skeleton currently chooses the explicit internal app-owned download
alternative. Storage selection UI/external-volume behavior remain later work. Password stays in
service memory; only the API key is stored using AndroidKeyStore AES-GCM with authenticated
ciphertext in noBackupFilesDir. Corruption/key invalidation fails closed without plaintext fallback.
The port is fresh per lifetime, exposed in RUNNING state rather than reused from disk.

Configuration keys/profile mapping were checked against pinned source commit
`9213075dd5f7b352208361c6a84c1c115efc898e`: src/base/profile_p.cpp, preferences.cpp,
settingsstorage.cpp and bittorrent/sessionimpl.cpp. The checkout remains clean. Overrides use
[WebUI] and nested QSettings backslash keys, not the old [Preferences] layout. Unrelated settings
are preserved; ambiguous encodings/duplicate sections fail closed. LocalHostAuth, CSRF and Host
validation stay enabled; address/domains stay 127.0.0.1; auth-subnet bypass, reverse proxy trust,
UPnP, alternative UI/custom headers are disabled. HTTP is confined to the existing loopback
network-security exception; engine TLS verification is not changed. The actual JVM writer output
was parsed, synced and reread successfully by host Qt 6.12.0 QSettings using the checked-in C++
parser harness. This is not a target Android Qt 6.10.0 round-trip or native revalidation result.

Readiness waits for native RUNNING (our listener bound) before sending any HTTP credentials,
then uses stored Bearer authentication or current-session cookie login/rotateAPIKey/logout.
Rechecked existing endpoints/JSON against src/webui/api/appcontroller.cpp and authcontroller.cpp;
no new endpoint/model/fixture was added. One overall 20-second deadline covers preparation,
startup and readiness; requests now cancel their OkHttp calls on coroutine cancellation.
UI RUNNING additionally requires authenticated API 2.16.2 and engine 5.3.0 identity, with only
optional leading v normalized. Wrong identity/auth/native failure requests bounded cleanup;
shutdown waits at most ten seconds and never reports saved resume data on timeout. QbtTooling
UI/self-check events remain; QbtEngine emits bounded code-only service state JSON and a readiness
event with version/ABI/lock identity only after authentication. No raw native output is forwarded.

Added the notification channel, foreground permissions, Open/Stop actions and API-35 timeout
hook. dataSync is a provisional skeleton type; real six-hour-budget behavior, transfer polling,
notification permission UX/completions, network policy and storage qualification remain M4/UI-6
or integration work. The native bridge still must implement Qt bootstrap, password-hash injection,
temporary-password output suppression, CA setup, bind/config revalidation and graceful core exit.

Versions unchanged: Gradle 8.14.3, AGP 8.10.1, JDK 17.0.21.0.3; Kotlin 2.2.21,
Compose BOM 2025.10.01, compile/target API 35, min API 30, ARM64 only. All other exact pins remain
in the existing catalog/toolchain lock; no dependency was added or upgraded. Ran
`source scripts/env.sh` and `(cd android && ./gradlew --write-verification-metadata sha256 help)`;
reviewed verification-metadata.xml diff: no changes or trust exclusions.

Commands/checks (repository root unless shown):
- `./scripts/dev.sh doctor`.
- `(cd android && ./gradlew :app:testDebugUnitTest :app:lintDebug)`; final repetitions used the
  equivalent root invocation `QBT_CONFIG_EVIDENCE="$PWD/build/tooling/ui2-config.ini" ./android/gradlew -p android :app:testDebugUnitTest :app:lintDebug` to save actual writer output.
- `./scripts/dev.sh run`, then `./scripts/dev.sh smoke`, then `./scripts/dev.sh diagnose`.
  The full ordered default loop passed after the focused fixes and final lifecycle changes.
- `(cd android && ./gradlew :app:assembleFakeEngineDebug :app:assembleFakeEngineDebugAndroidTest -PqbtFlavor=fakeEngine)`;
  verified the named AVD, installed only these project APKs, then targeted
  `am instrument -w -e class org.qbittorrent.android.EngineServiceDeviceTest` with the fakeEngine
  test runner. Read/asserted `OK (2 tests)`; shell exit zero alone was not used as a pass.
- Compiled tests/qt_settings_roundtrip.cpp with clang++/host QtCore, ran it against ignored
  build/tooling/ui2-config.ini; default-factory dex, APK ABI/label, test XML and lint inspection;
  editor diagnostics and `git diff --check`.

Results: 117 JVM tests passed / 0 failures (92 existing; 12 lifecycle, 7 config/port/credential
creation, 5 HTTP readiness and 1 JNI declaration contract). Two emulator instrumentation tests
passed / 0 failures: actual cross-process service failure delivery plus explicit retry with a
new PID; Keystore ciphertext round-trip/tamper rejection with an independent test alias/file.
Lint: 0 errors / 11 existing warnings. Host QSettings round-trip passed. Default three cold
launches, cache write/read/delete self-check and background/return passed. Read final diagnostics,
exit-info, memory and screenshot: Engine FAILED, “engine not packaged”, downloads/seeding
unavailable, Self-check passed. UI process remains live. Exit-info shows expected app force-stop/
update records and deliberate :engine SIGKILL exits after published failure; no native flush
or engine health is inferred from process liveness.
Default APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.

Focused failures/fixes: lint caught readNBytes requiring API 33, replaced with a bounded API-30
read; instrumentation caught immediate service failure exiting before cold Binder connection,
fixed with the bounded terminal acknowledgement. Read the relevant build/lint, emulator and
service event evidence, repeated each failed check, then reran the full default loop. Added
regressions for native listener failure before credentials, native stop during identity, and a
stale notification stop. No AVD/port change, wipe, global log clearing, other-app reset, desktop
qBittorrent access or phone operation occurred.

Evidence (ignored): build/tooling/ui2-doctor-final.log, ui2-unit-lint-final.log,
ui2-device-build-final.log, ui2-device-tests-final.log, ui2-run-final.log,
ui2-smoke-final.log, ui2-diagnose-final.log, ui2-metadata.log, ui2-default-bridge-dex.txt,
ui2-config.ini, smoke.json, diagnostics.json, meminfo.txt and screenshot.png.
Done criterion “Service tests pass with the stub bridge” — met. “Real start deferred to M3” —
retained exactly; no real-engine startup is claimed. No UI-2 Done criterion remains outstanding.
Unverified: JNI/Qt/core startup and shutdown, real authenticated Android-engine HTTP, target Qt
INI revalidation, native bind race/CA failure, actual resume flush, OEM/budget behavior, API-30
runtime, dark mode/TalkBack, physical phone and every torrent transfer/export. UI-3 through UI-6
were not implemented this session. The Android app still cannot download or seed anything.

## 2026-11-19 — Requested real-engine emulator acceptance rerun — failed prerequisites

Reran the requested end-to-end verification on the UI-2 baseline (`1589a97`). `doctor` and the
default `realEngineDebug` `run` exited 0; APK SHA-256 `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`
still shows `FAILED / engine not packaged` with no version: no `qbtengine`/Qt/JNI library exists
(M2/M3 not done). The existing fixture helper reused and verified the owned 2 MiB fixture; the
emulator fetched it via 10.0.2.2 with a matching SHA-256 (reachability only). `./scripts/dev.sh e2e`
recorded A01–A08, A11, A13–A15 in order: 12 FAIL, 0 passed, exit 1. QbtEngine events show each
`:engine` process failing with ENGINE_NOT_PACKAGED and self-terminating; no control port existed,
so A15 port probes and A13 SAF export/checksum were not run and nothing weaker was substituted.
Emulator Wi-Fi/data and rotation settings were restored. No code changed, no phone evidence.
See [ACCEPTANCE-LOG.md](ACCEPTANCE-LOG.md); raw evidence is ignored under build/tooling/e2e/.

## 2026-11-19 — M2-inputs — ready for review
Branch and starting revision; implementation commit(s) or working-tree changes: `main` at
`69cbdf3`; one commit “M2-inputs: fetch and verify locked native Git sources and gitlinks”.
Delivered and acceptance criteria met: `scripts/fetch_upstream.py` now resolves the upstreams.json
inputs plus the lock's native Git pins (CMake, Ninja, qtbase, qttools, zlib, OpenSSL, Boost,
libtorrent) and the `m2-native` group. Nested sources are separate shallow checkouts at exact parent
gitlinks with URLs from the pinned `.gitmodules` blob; each gitlink must be classified in the lock's
new `gitlinks` policy (unclassified fails closed). Refuses wrong origin/HEAD, tracked/untracked/
ignored content, empty required or populated excluded submodules, license-hash mismatch and
non-matching submodule URL schemes; new fetches land atomically from a temporary directory.
Git hooks, LFS filters and `ext::` are disabled; `python` (M6) is rejected; `--deps-dir` inside
`build/` is rejected. qBittorrent/reference CLI and clean-checkout behavior preserved (reference
ignored files warn only). `doctor.py` adds a read-only `native_lock` comparison. Runbook:
native/README.md; inventory: docs/HOST-SETUP.md. `.vscode/settings.json` excludes `.deps/` from
IDE Java/Gradle import.
Verification (macOS 26.6.2 ARM64, Python 3.14.7, Git 2.50.1; evidence build/m2-inputs/):
- `python3 -m unittest tests.test_fetch_upstream`: 11 tests OK on disposable local Git fixtures
  (fresh fetch, repeat, wrong origin parent/child, wrong revision, tracked/untracked/ignored dirt,
  missing and mismatched nested gitlink, populated excluded, unclassified, unreachable commit,
  license mismatch, URL scheme, verify-only, CLI rejections). Full `tests/` discovery: 26 OK.
- Real retrieval, `python3 scripts/fetch_upstream.py m2-native`: exit 0, 4m02s; 8 fetched
  (cmake, ninja, qtbase, qttools, zlib, openssl, boost with 158 required/11 excluded gitlinks,
  libtorrent with `deps/try_signal`/2 excluded) and existing qbittorrent verified; all 8 locked
  license hashes matched. Repeat: exit 0, 9 verified, 1m01s. `--verify-only`: exit 0, 35s.
  Existing qbittorrent and android-port-reference verified at their pins.
- Real-content negatives on a disposable copy (`--deps-dir /tmp/...`): libtorrent with empty
  `deps/try_signal`, zlib dirty README and wrong origin each exit 1 “left untouched”.
- `./scripts/dev.sh doctor` exit 0 (UI scope); `doctor.py` native_lock: NDK absent; CMake 4.5.0,
  Ninja 1.13.2, Qt 6.12.0 are fixture-host Homebrew, not the locked 3.30.5/1.12.1/6.10.0; ~161 GiB
  free; `.deps` new sources ≈1.6 GiB.
Failed or unrun checks and reason: no archive inputs verified (NDK r27c download, SHA-1 check and
local SHA-256 belong to M2-build); qBittorrent `COPYING` has no locked hash; Boost's `tools/build`
(b2) source is fetched but unreviewed and not executed; libtorrent/OpenSSL/qttools exclusions are
review decisions to recheck at configure. Finding: `.deps/android-port-reference/apk-project/.gradle/`
(Gradle 8.7 cache, created 2026-11-19 11:54) was produced outside this session, likely by the IDE
Gradle import evaluating the reference build; left untouched and now excluded. No installation,
native build, packaging, AVD or phone action occurred.
Next executable step: M2-build — obtain NDK r27c archive and verify SHA-1/record SHA-256; build or
install locked CMake 3.30.5/Ninja 1.12.1 and host Qt 6.10.0 from verified `.deps` sources into
ignored `build/` trees. Owner decision: whether to delete the reference `.gradle/` cache.

## 2026-11-22 — M2-android-qt — ready for review
Branch and starting revision; implementation commit(s) or working-tree changes: `main`. Work began
at `c21e466`; the coordinator commits `0c15a1d`, `6995d92`, `0094644` (UI-3-selection) and
`8043819` landed in the shared checkout meanwhile. One commit on top of `8043819`: “M2-android-qt:
cross-build target qtbase 6.10.0 for arm64-v8a API 30”. No unrelated changes are included.
Delivered and acceptance criteria met:
- New `scripts/android_qt.py` with steps `qt inventory consumer sources` (`all`), built on the
  `android_libs.py` helpers.
  - It requires the host-tools manifest, host Qt `moc`, and a passed `android_libs` inventory.
  - It checks JDK `17.0.21.0.3` and SDK `platforms/android-35` revision 2 against the lock, and
    full Xcode via `DEVELOPER_DIR`.
  - qtbase is exported with `git archive` and installed to the separate prefix
    `build/m2-android/qt/arm64-v8a`.
- Configure (see native/README.md “Android target Qt”):
  - NDK toolchain, android-30, `c++_shared`, 16 KB pages, RelWithDebInfo, C++20, shared;
    `QT_HOST_PATH=build/m2-host/prefix/qt-host`, `QT_ANDROID_API_USED_FOR_JAVA=android-35`.
  - Gui/Widgets/D-Bus/Concurrent/testlib/zstd/ICU off; bundled SQLite and other bundled 3rdparty.
  - The lock's linked OpenSSL (`INPUT_openssl=linked`) with explicit `libssl_3.so`/`libcrypto_3.so`.
  - System zlib explicitly resolved to the staged `libqbt_z.so`.
  - `QT_AVOID_CMAKE_ARCHIVING_API=ON` for reproducibility. No qtbase patches.
- A policy gate on `config.summary` and `CMakeCache.txt` fails the step on any drift from the lock
  (zlib, zstd, OpenSSL linked/runtime, SQLite, C++20, disabled modules).
- Notices: qtbase `LICENSES/` (38 texts), the SQLite attribution and Qt's install-time SPDX SBOM
  `sbom/qtbase-6.10.0.spdx`. The SBOM gives per-target bundled attributions; every SPDX ID in it
  has a staged text.
- New consumer `native/android-qt/consumer` (CorePrivate, QSslSocket, QSqlDatabase, QDomDocument,
  zlib, OpenSSL). Tests: `tests/test_android_qt.py` (10 tests: summary/cache policy, NEEDED/SONAME
  gate, sysroot-zlib and foreign-Qt rejection, SBOM notice coverage). Lock
  `verification.android_qt` added; native/README.md section added.
Verification (macOS 26.6.2 arm64, NDK r27c clang 18.0.3, CMake 3.30.5, Ninja 1.12.1, host Qt
6.10.0, Homebrew OpenJDK 17.0.21.0.3, SDK android-35 r2, Xcode 27.2 only probed; evidence
`build/m2-android/logs/qt*.log`, `build/m2-android/logs/qtbase-config.summary`,
`build/m2-android/manifest.json`):
- `DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer python3 -B scripts/android_qt.py all`
  exit 0. The `qt` step takes 136–184 s, inventory 0.7 s, consumer 3–6 s, sources 0.5 s.
- `config.summary`: shared, system zlib yes; Zstandard no; Gui/Widgets/D-Bus/Concurrent no;
  Network/Sql/Xml yes; OpenSSL yes, directly linked yes, OpenSSL 3.0 yes; SQLite yes (not system);
  ICU no; 16KB pages yes. Cache: `QT_FEATURE_cxx20=ON`, `openssl_runtime=OFF`.
- Cache resolution: `ZLIB_LIBRARY` and `OPENSSL_{SSL,CRYPTO}_LIBRARY` point at the staged prefix;
  `javac` comes from the locked JDK.
- `llvm-readelf` on 4 libraries and 4 plugins:
  - All are ELF64 AArch64 DYN with Android note API 30 / r27c and every LOAD aligned to 0x4000.
  - Library SONAME = file name (`libQt6Core_arm64-v8a.so` etc.); plugins have no SONAME. No
    RPATH/RUNPATH.
  - Core NEEDED `libqbt_z.so`; Network NEEDED Core, `libqbt_z.so`, `libssl_3.so`,
    `libcrypto_3.so`; the OpenSSL TLS plugin NEEDED Core, Network, `libssl_3.so`, `libcrypto_3.so`;
    the SQLite plugin NEEDED Core, Sql. Everything else is NDK libc/libm/libdl/liblog/libc++_shared.
    No `libz.so` anywhere.
  - No repo, home, `/Users/` or Homebrew string in any `.so`, jar, header or the SBOM.
- Installed: CorePrivate headers (`QtCore/6.10.0/QtCore/private/qtcore-config_p.h`),
  `lib/cmake/Qt6CorePrivate`, the Network/Sql/Xml headers and 3 Android jars.
  `QT_FEATURE_cxx20`, `openssl_linked` and `system_zlib` are 1 in the installed headers.
- Consumer: all nine imported targets (4 modules, 2 plugins, ZLIB::ZLIB, OpenSSL::SSL/Crypto)
  resolve inside the two prefixes.
  - `ld.lld --trace` lists only staged Qt/zlib/OpenSSL libraries plus the NDK API-30 libraries.
  - `ninja -t deps` resolves the CorePrivate, QtNetwork, QtSql, QtXml, zlib.h and openssl/ssl.h
    headers from the prefixes.
  - The executable links the probe and both plugins with `--no-allow-shlib-undefined`.
- Negative control (configure with only the Qt prefix, no `ZLIB_*`): `find_package(ZLIB)` found the
  NDK sysroot `libz.so` 1.3.0.1, and the consumer's `EXACT 1.3.1` rejected it. Downstream builds
  must pass `ZLIB_LIBRARY`/`ZLIB_INCLUDE_DIR`.
- Reproducibility: three consecutive clean builds after the archiving fix gave byte-identical
  hashes for all 8 ELF files (Core `82bbd075…216a`, Network `72b9b019…b910`, OpenSSL plugin
  `de86a77c…f886`, SQLite plugin `e2410845…8754`).
- `.deps/qtbase` is pristine (`sources`). `python3 -B -m unittest discover -s tests`: 47 OK.
  `git diff --check`: clean.
Failed or unrun checks and reason:
- Failed attempts, kept as logs and fixed before the final runs:
  1. Configure stopped in qtbase's Apple autodetect (`xcrun xcodebuild` not found) without
     `DEVELOPER_DIR` (`logs/qt-attempt1-no-xcode.log`). Fixed: `DEVELOPER_DIR` is passed through
     and the step checks for Xcode first.
  2. The policy gate failed because the 6.10 summary does not print C++20, although
     `QT_FEATURE_cxx20=ON` (`logs/qt-attempt2-summary-cxx20.log`). Fixed: C++20 is checked in the
     cache instead.
  3. The first two clean builds differed only in Core: `.qtmimedatabase` carried the gzip MTIME
     from CMake's archiving API (`logs/repro-attempt1/`). Fixed with
     `QT_AVOID_CMAKE_ARCHIVING_API=ON` (`gzip -nc9`, MTIME 0).
- No runtime execution: nothing was run on an emulator, a device or under qemu, and the Qt
  autotests were not built.
- Android system-trust TLS (JNI certificate loading in the OpenSSL backend) and the lock's
  “no empty-store fallback” TLS policy are runtime gates. Unverified.
- The certonly TLS and Android networkinformation plugins are built by default and inventoried.
  Whether to package them is a later decision.
- The installed CMake/mkspecs text files contain absolute NDK/SDK/staged paths, so the prefix is
  not relocatable. Binaries are clean.
- Debug info is not stripped (Core is 76 MB); stripping belongs to packaging.
- Target-side `Qt6LinguistTools` for qBittorrent is not part of this prefix. It must resolve from
  host Qt via `QT_HOST_PATH` when qBittorrent is configured.
- No libtorrent, qBittorrent, APK or device work was done.
Next executable step: libtorrent for arm64-v8a/API 30 against the staged OpenSSL and `libqbt_z.so`,
with explicit `ZLIB_*`/`OPENSSL_*` paths. qBittorrent then configures with
`Qt6_DIR=build/m2-android/qt/arm64-v8a/lib/cmake/Qt6` and the same `QT_HOST_PATH`.

## 2026-11-22 — M2-android-libs — ready for review
Branch and starting revision; implementation commit(s) or working-tree changes: `main` at
`7097a2c`. One commit: “M2-android-libs: cross-build shared zlib 1.3.1 and OpenSSL 3.5.9 for arm64-v8a API 30”.
The worktree also contains another session's uncommitted UI-3 Android changes and a `scripts/dev.py`
change. They were left untouched and are not part of this commit.
Delivered and acceptance criteria met:
- New `scripts/android_libs.py` with steps `zlib openssl inventory consumer sources` (`all`).
  - It uses only `build/m2-host` NDK r27c, CMake 3.30.5 and Ninja 1.12.1.
  - Sources are verified offline and exported with `git archive` to `build/m2-android/src`.
  - The target prefix `build/m2-android/prefix/arm64-v8a` is separate from the host prefix.
  - The LICENSE files are staged in `share/licenses/{zlib,openssl}`.
- Upstream entry points reviewed before running: zlib `CMakeLists.txt`; OpenSSL `Configure`,
  `Configurations/15-android.conf`, `platform/Unix.pm` (`shlib_variant`), `NOTES-ANDROID.md`,
  `INSTALL.md`, `crypto/build.info`/`util/mkbuildinf.pl` and `exporters/cmake`. No source patches.
- zlib: the wrapper `native/android-libs/zlib` includes the upstream CMake project. It builds only
  the shared library (`zlib.map` kept), with output and SONAME `libqbt_z.so`.
- OpenSSL: the `qbt-android-arm64` config (inherits `android-arm64`, `shlib_variant "_3"`) is
  built with `shared no-module no-tests no-apps no-docs no-zlib`, `-D__ANDROID_API__=30`, `-g` and
  `-Wl,-z,max-page-size=16384`. The fixed `--prefix=/usr/local --openssldir=/usr/local/ssl` paths
  are absent on Android.
  - Installed with `make install_dev` into a DESTDIR staging directory.
  - Static archives are not copied. The `.pc` prefixes are made relative.
- Inventory and consumer link proof: see native/README.md “Android target libraries” and below.
- Added `tests/test_android_libs.py` (7 tests: ELF gate, sysroot-zlib rejection, trace parsing,
  pkg-config relocation). native/README.md section added; lock `verification.android_libs` added.
Verification (macOS 26.6.2 arm64, NDK r27c clang 18.0.3, GNU Make 3.81, perl 5.34.1; evidence
`build/m2-android/logs/*.log`, `build/m2-android/manifest.json`):
- `python3 -B scripts/android_libs.py all` from an empty `build/m2-android`: exit 0, run twice.
  - Steps: zlib 3 s, openssl 113–119 s, inventory 0.2 s, consumer 1 s, sources 0.3 s.
  - The two runs produced byte-identical libraries: `libqbt_z.so` `fbac1fdf…5765`,
    `libcrypto_3.so` `4044ee95…212b`, `libssl_3.so` `ad113837…5443`.
- `llvm-readelf`: all three are ELF64 AArch64 DYN, SONAME = file name, no RPATH/RUNPATH, every
  LOAD aligned to 0x4000, Android note API 30 / r27c / 12479018.
  - NEEDED: `libqbt_z.so` → libm, libdl, libc; `libcrypto_3.so` → libdl, libc;
    `libssl_3.so` → `libcrypto_3.so`, libdl, libc.
  - Headers and binaries report zlib 1.3.1 and OpenSSL 3.5.9.
  - libcrypto reports `platform: qbt-android-arm64`, `OPENSSLDIR: "/usr/local/ssl"` and a
    `compiler:` string with no paths.
  - No repo, home, `/Users/` or Homebrew string in any library.
- Consumer (`native/android-libs/consumer`, pinned CMake/Ninja/NDK):
  - The imported ZLIB::ZLIB, OpenSSL::SSL and OpenSSL::Crypto all point into the prefix.
  - `ld.lld --trace` lists the staged `libqbt_z.so`, `libssl.so` and `libcrypto.so` plus NDK
    API-30 libc/libdl/libm only.
  - `ninja -t deps` resolves zlib.h, zconf.h and openssl/{ssl,evp,opensslv}.h from the prefix.
  - Compile-time `ZLIB_VERNUM == 0x1310` and `OPENSSL_VERSION_NUMBER == 0x30500090` guards pass.
  - Probe NEEDED is `libqbt_z.so libssl_3.so libcrypto_3.so` plus libm/libdl/libc (no `libz.so`).
  - The executable links all three with `--no-allow-shlib-undefined`, which passes. A deliberately
    unresolved test library fails the same check (rc 1).
- `.deps/zlib` and `.deps/openssl` are still pristine after the builds (`sources` step).
- `python3 -B -m unittest discover -s tests`: 37 OK. `git diff --check`: clean.
Failed or unrun checks and reason:
- First attempts, fixed before the final runs:
  - The first OpenSSL build embedded absolute NDK include paths in DWARF. Fixed with a make-time
    `CPPFLAGS` prefix map, which keeps the map out of the `buildinf.h` flags string.
  - The first two clean runs differed only in `libcrypto_3.so` (`built on:` date). Fixed by setting
    `SOURCE_DATE_EPOCH` to the pinned commit time.
- No runtime execution: nothing was run on an emulator, a device or under qemu, and the OpenSSL
  test suite is not built (`no-tests`).
- The SONAME choices are reasoned from the bionic linker's already-loaded/SONAME matching and from
  Qt's Android OpenSSL loader. They are unverified on a device.
- Trust-store behaviour is unverified: OPENSSLDIR is empty on Android, so Qt must supply the system
  CAs (M2 target Qt).
- Debug info is not stripped (libcrypto is 20 MB); stripping belongs to packaging.
- No target Qt, libtorrent, qBittorrent, APK or device work was done.
Next executable step: target Qt 6.10.0 for arm64-v8a/API 30 with
`QT_HOST_PATH=build/m2-host/prefix/qt-host`. Use explicit
`ZLIB_LIBRARY=…/libqbt_z.so`/`ZLIB_INCLUDE_DIR`, `-DFEATURE_openssl_linked=OFF` (runtime loading
of `libssl_3.so`) or linked OpenSSL as the coordinator decides, and
`OpenSSL_DIR=build/m2-android/prefix/arm64-v8a/lib/cmake/OpenSSL`.

## 2026-11-22 — M2-host-tools (Qt completion) — ready for review
Branch and starting revision; implementation commit(s) or working-tree changes: `main` at
`c3b68ee` (coordinator review of the partial entry below, which requested the `-version` probe fix). One commit: “M2-host-tools: build and exercise Qt 6.10.0 host tools with Xcode 27.2”.
Delivered and acceptance criteria met:
- Owner authorized installing the needed tools. Xcode 27.2 (27B52, macOS SDK 27.2) was installed
  from the App Store with Homebrew `mas` 7.0.0 (`sudo mas get 497799835`). Its license was accepted
  and `-runFirstLaunch` was run with `DEVELOPER_DIR`. Global `xcode-select` was left on CLT 26.6.
- `host_tools.py` passes `DEVELOPER_DIR` through its minimal environment, so only these commands use
  Xcode.
- Two host-compatibility fixes were needed for Qt 6.10.0; no Qt source is patched (failure logs are in
  `build/m2-host/logs-attempts-2026-11-22/`):
  1. `CMAKE_FIND_FRAMEWORK=LAST` → `FIRST` (macOS default). With `LAST`, `find_library(Network)`
     resolved to SDK `usr/lib/libnetwork.tbd` (case-insensitive FS). Qt left `FWNetwork` NOTFOUND and
     generation failed (`qt-fwnetwork-failure.log`).
  2. `-include arm_acle.h` in the C/CXX/OBJC/OBJCXX flags for the Qt host build only. Apple clang 21
     (CLT and Xcode alike, reproduced with a 3-line file) reports `__has_builtin(__yield)` but
     errors without `<arm_acle.h>`. Qt 6.10.0 and 6.10.1 `qyieldcpu.h` omit it
     (`qt-yield-failure.log`). The object code is the AArch64 `yield` instruction.
- Corrected `FEATURE_libb2` (ignored by Qt) to `FEATURE_system_libb2=OFF`. `LC_ALL` is now
  `en_US.UTF-8` because Qt tools warn under `C`.
- `verify` now uses `-version` for lupdate/lrelease and reads the real dot-leader labels in
  `config.summary`. It fails if system zlib, no-zstd, or no Gui/Widgets/D-Bus/OpenSSL differ from
  the locked policy.
- New `QtSummaryTest` added. native/README.md (commands, prerequisites, settings, results),
  docs/HOST-SETUP.md and the lock `host_tools` status were updated.
Verification (macOS 26.6.2 arm64, Xcode 27.2, Apple clang 21.0.0; evidence `build/m2-host/logs`, `manifest.json`):
- `fetch_upstream.py m2-native --verify-only`: exit 0 before and after the builds.
- Clean repeat `DEVELOPER_DIR=… python3 scripts/host_tools.py all`: exit 0, 8 min 46 s.
  - Steps: ndk 1.4 s (reused verified archive), ninja 20 s, cmake 273 s, qt 208 s, smoke 2.3 s,
    verify 4 s.
  - This rebuilt Ninja, CMake, Qt and the smoke from fresh exports, so repeatability is now checked.
- NDK, Ninja and CMake: same results as the partial entry (r27c, `Pkg.Revision` 27.2.12479018,
  SHA-256 `8c5685…c3b7`; ninja 1.12.1 and cmake 3.30.5 arm64, no non-system links).
- Smoke build: NDK clang++ 18.0.3, `--target=aarch64-none-linux-android30`. The .so and the PIE
  executable are ELF64 AArch64 DYN. NEEDED: `libc++_shared.so`, libc, libm, libdl, liblog. LOAD
  alignment 0x4000. Android note API 30 / r27c / 12479018.
- Qt (`prefix/qt-host`): the config summary shows system zlib yes, Zstandard no,
  Gui/Widgets/D-Bus/OpenSSL/ICU no, and Network/Sql yes. All tools are arm64 and link only `@rpath`
  QtCore plus Apple system libraries.
  - `moc 6.10.0`, `rcc 6.10.0`, `lupdate version 6.10.0` and `lrelease version 6.10.0`.
  - moc generated a metaobject.
  - rcc zlib compressed 78000 → 390 bytes. `--compress-algo zstd` was rejected with “Zstandard
    support not compiled in”.
  - lupdate found 1 source text. lrelease wrote a `.qm` file with the correct magic bytes.
  - `.deps` cmake, ninja, qtbase and qttools are still pristine.
- `python3 -B -m unittest discover -s tests`: 30 OK. `doctor.py` `missing_or_mismatched` = [].
  `./scripts/dev.sh doctor`: ready/build_ready true. `git diff --check`: clean.
- Homebrew fixture tools are unchanged (CMake 4.5.0, Ninja 1.13.2, Qt 6.12.0).
Failed or unrun checks and reason:
- Three first attempts failed (missing xcodebuild, `FWNetwork`, `__yield`). Each was fixed as above
  and its log was preserved.
- `androiddeployqt` was built and launches, but it is not exercised (packaging is M3).
- Byte-for-byte reproducibility is not claimed. Building with full Xcode instead of CLT for every
  step is the documented path; CLT-only Qt remains impossible without patching Qt.
- No target Qt, Android dependencies, qBittorrent, packaging, AVD or phone work was done.
Next executable step: M2 Android build. Cross-build target Qt and dependencies with
`QT_HOST_PATH=build/m2-host/prefix/qt-host`, the pinned CMake/Ninja and the NDK. NDK clang 18
compiles the same `__yield` probe for android30 arm64 without `arm_acle.h` (rc 0), so target Qt
should not need the host workaround.

## 2026-11-22 — M2-host-tools — partial
Branch and starting revision; implementation commit(s) or working-tree changes: `main` at
`2f2fa76`. One commit: “M2-host-tools: verified NDK r27c, source-built CMake/Ninja, API-30 smoke; Qt blocked on Xcode”.
Delivered and acceptance criteria met:
- `scripts/host_tools.py` steps ndk/ninja/cmake/qt/smoke/verify. It exports pristine `.deps`
  sources with `git archive` into ignored `build/m2-host/{src,work,prefix}`. It builds with a
  sanitized PATH/environment, ignores the `/opt/homebrew` and `/usr/local` prefixes, and refuses
  binaries that link them. The manifest is `build/m2-host/manifest.json`.
- `native/toolchain-smoke/` is the minimal C++20 shared library plus executable used for the smoke build.
- `doctor.py` `native_lock` now reads the project-local tools and the NDK `source.properties`
  `Pkg.Revision`, not directory names.
- The lock records the NDK local SHA-256 and the host-tools status. The runbook is
  native/README.md; the inventory is docs/HOST-SETUP.md.
- Reviewed before execution:
  - Ninja `configure.py --bootstrap`: local compiles only; re2c is absent, so the committed lexers are used.
  - CMake `bootstrap`: bundled third-party libraries, macOS SDK curl, no downloads.
  - qtbase/qttools configure: `QT_ALLOW_DOWNLOAD` is OFF by default; the new macOS SDK only produces a warning.
  - Both Qt pins are the peeled `v6.10.0` tags. qtbase `.cmake.conf` still carries the upstream
    `PRERELEASE_VERSION_SEGMENT "alpha1"` metadata.
Verification (macOS 26.6.2 arm64, CLT 26.6, Python 3.14.7; evidence `build/m2-host/logs`, `manifest.json`):
- `fetch_upstream.py m2-native --verify-only`: exit 0 before the builds and again after them (9 pristine).
- `host_tools.py ndk`: exit 0, run 3 times.
  - Archive retrieved over HTTPS-only TLS 1.2+. Size 836128272 and SHA-1
    `0217c10ffbec496bb9fbfbb3c6fc2477c6b77297` matched the lock before unzip.
  - SHA-256 `8c5685457c58a88527367d46d3f14e8c727d962c39f85344cff0c0768a73c3b7`.
  - Single top-level directory with no unsafe paths. `Pkg.Revision` 27.2.12479018. NOTICE present.
  - clang-18, lld, llvm-readobj and llvm-objdump are universal x86_64+arm64; they run natively on arm64.
- `host_tools.py ninja`: exit 0, 20 s. Version 1.12.1, arm64, system libraries only.
- `host_tools.py cmake`: exit 0, 297 s. Version 3.30.5, arm64, system libraries only. Flags are in the manifest.
- `host_tools.py smoke`: exit 0, run 3 times, about 4 s each.
  - Compiler: NDK clang++ 18.0.3 with `--target=aarch64-none-linux-android30`, `max-page-size=16384`.
  - The .so and the executable are ELF64 AArch64. NEEDED includes `libc++_shared.so`; the executable
    also needs `libqbt_toolchain_smoke.so`, and the library's SONAME is set.
  - All LOAD segments are aligned 0x4000. The Android note decodes to API 30 / r27c / 12479018.
  - Not executed on any device.
- `python3 -B -m unittest discover -s tests`: 29 OK. Three new tests cover the NDK size and SHA-1
  refusal before extraction, the unsafe-layout refusal and note decoding.
- `./scripts/dev.sh doctor`: ready/build_ready true. `doctor.py`: `missing_or_mismatched` = [`qt_host`].
- Homebrew fixture tools are unchanged (CMake 4.5.0, Ninja 1.13.2, Qt 6.12.0).
Failed or unrun checks and reason:
- **Qt 6.10.0 host build is blocked.** The first configure failed in qtbase
  `cmake/QtAutoDetectHelpers.cmake:295` → `QtPublicAppleHelpers.cmake:943`: “Can't determine Xcode
  version… unable to find utility "xcodebuild"”.
  - This call is unconditional on Apple hosts and has no cache override. The Mac has CLT only.
  - The owner chose to stop rather than install Xcode or patch Qt. The `qt` step now checks for
    `xcodebuild` first and reports BLOCKED.
  - Consequently moc/rcc/lrelease/lupdate have not run, and the zlib/no-zstd rcc check is unrun.
    `verify` exits with “Missing Qt host tools”. `androiddeployqt` availability is unknown.
- Ninja and CMake builds ran once each in this session; their rebuild repeatability is untested.
- Byte-for-byte reproducibility is not claimed.
- No target Qt, Android dependencies, qBittorrent, packaging, AVD or phone work was done.
Next executable step: owner installs full Xcode (any version Qt 6.10 accepts on macOS 26), runs
`sudo xcodebuild -license accept` and `sudo xcode-select -s /Applications/Xcode.app`. Then run
`python3 scripts/host_tools.py qt verify` and record the results.
Owner decision required: install Xcode, or authorize a reviewed qtbase build-tree patch for
CLT-only hosts.

## 2026-11-22 — UI-3 — ready for review
Branch and starting revision; implementation commit(s) or working-tree changes: `main` at
`7097a2c`. The concurrent M2-android-libs commit `d2b9c5f` landed during the session and was not
touched. One commit: “UI-3: fixture-verified transfer list with incremental SyncRepository”.
Delivered and acceptance criteria met:
- `data/SyncRepository.kt` implements the UI-1 `sync/maindata` contract.
  - `full_update` resets torrents, categories, tags, trackers and server state. Incremental
    rows, categories and `server_state` merge per key, so unchanged fields are kept.
  - `torrents_removed`, `categories_removed`, `tags_removed` and `trackers_removed` delete
    their entries.
  - Rows stay in memory only; a row that cannot be decoded is hidden and counted, never guessed.
  - A failure keeps the last snapshot and `rid`. Polling runs every 1.5 s, backs off to 5 s
    after three failures, and runs only while the screen is started.
- `data/TorrentRepository.kt` joins hashes with `|` and rejects `all` in selections, as in the
  pinned `TorrentsController`. `all` is used only for Pause all / Resume all.
- `ui/transfers/TransferList{ViewModel,Screen}.kt` provide:
  - Six status filters: All, Downloading, Seeding, Completed, Paused and Errored, using the
    pinned `TorrentImpl` semantics, plus category/tag chips and name search. (Corrected by
    UI-3-selection: the original entry listed eight, including Active/Inactive, which do not exist.)
  - Five sort keys: Name, Progress, State, Added on and Download speed, defaulting to Added on,
    newest first. (Corrected: the original entry said six.)
  - A global speed header with the alternative-speed toggle, Pause all and Resume all.
  - Long-press multi-select with select-all-visible. Removed rows were only hidden from the
    displayed selection, not dropped from it; UI-3-selection fixes this (entry below).
  - Per-row actions: Start, Stop, Force start, Recheck, Sequential, Category, Tags, Copy magnet
    and Delete. Bulk (selection) actions: the same set **except Copy magnet**, which is per-row
    only. (Corrected: the original entry implied Copy magnet was also a bulk action.) The delete
    sheet always opens with “Also delete files” **off**.
- `fakeEngine` only: the engine screen shows **Open fixture transfer list (NO ENGINE)**. The list
  carries a **FIXTURE DATA — NO ENGINE** banner, and every fixture row is named “FIXTURE …”.
  Actions there are no-ops reported as fixture. The engine state stays FAILED.
- The default APK has no fixture assets, and its transfer route stays behind the
  FAILED / “engine not packaged” gate.
- `./scripts/dev.sh fake-screen` is the repeatable fake-flavor screen check; see docs/TOOLING.md.
Verification (macOS arm64, JDK 17, AVD `qbt-tooling-api35-arm64` on `emulator-5580`,
API 35, arm64-v8a, 4 KB pages):
- `./gradlew :app:testDebugUnitTest :app:lintDebug`: exit 0. JVM tests: 131 passed, 0 failed,
  up from 117. Added: SyncRepositoryTest 6 and TransferListViewModelTest 8.
  - The tests include a full snapshot, then a partial update with unchanged fields kept, then
    a removal; a later full update replacing state; and failure/backoff.
  - The ViewModel tests cover sort, filters, selection/pruning, delete-files off by default,
    the action-to-hash mapping, fixture/failure messages and polling only while started.
- Lint: 0 errors, 12 warnings, all `GradleDependency`, `AndroidGradlePluginVersion`,
  `ChromeOsAbiSupport` or `DataExtractionRules`; none come from UI-3 code.
  - The first run failed on `ViewModelConstructorInComposable` in the test, and two new strings
    were unused; both were fixed.
  - The count is one above UI-2's 11. The extra warning is a Gradle version notice, not code.
- `./scripts/dev.sh fake-screen`: exit 0. Instrumentation “OK (8 tests)”: TransferListScreenTest 5,
  FixtureTransferRouteTest 1 and EngineServiceDeviceTest 2.
  - The UI dump showed FAILED / engine not packaged, then the fixture banner. Alpha is at
    57.0% and ↓ 2.00 MiB/s, Foxtrot was removed and Bravo/Charlie are visible.
  - Evidence: `build/tooling/fake-screen.{json,png}`, `fake-instrumentation.txt`.
  - **All transfer-list UI evidence uses synthetic fixtures**; no engine ran.
- Two failed attempts were fixed:
  - A test assertion on “↓ 2.00 KiB/s” matched both the header and the single downloading row;
    it is now scoped to `speed-header`.
  - The first `uiautomator dump` after instrumentation took about 29 s and hit the 30 s timeout.
    A warm-up dump with a 120 s timeout was added; later dumps took about 2.5 s.
- Default regression:
  - `./scripts/dev.sh doctor`: ready/build_ready true.
  - `run`: build_passed, FAILED / engine not packaged.
  - `smoke`: passed, with 3 cold starts, storage self-check and background/return.
  - `diagnose`: process running, foreground ready.
  - The default APK has zero fixture entries (`unzip -l`). The default app was left visible.
- `python3 -B -m unittest discover -s tests`: 37 OK.
Failed or unrun checks and reason:
- The live engine path (RUNNING → `SyncRepository` over the authenticated loopback client) has
  not run because no engine is packaged. Real `rid` sequences, 401/re-authentication and action
  side effects are unverified against the core.
- No phone run; these were emulator checks only.
- Deferred to later packages:
  - Tapping a row outside selection mode does nothing; Details is UI-5.
  - The empty state has no Add action; the add flow is UI-4.
  - Notification speed polling is M4/integration work.
- Observation: the inherited UI-0 self-check block below the nav host shortens the list
  viewport (about 3 rows visible on the emulator). Layout ownership is left to a later UI package.
Next executable step: coordinator review of UI-3; then UI-4 (add flow) or real-engine sync
verification once M3 packages the engine.

## 2026-11-22 — UI-3-selection — ready for review
Branch and starting revision; implementation commit(s) or working-tree changes: `main` at
`c21e466` (coordinator review of `ec161d6`). One commit: “UI-3-selection: bind selection and
confirmations to torrent incarnations”.
Delivered and acceptance criteria met:
- Defect: `TransferListViewModel` stored bare hashes and pruned removed torrents only in the
  derived UI state. A selected or dialog-targeted hash that was removed and later re-added
  reappeared as selected, and bulk actions or an already-open confirmation could act on it.
- `SyncRepository` now records a per-hash **incarnation** in `SyncSnapshot.incarnations`.
  - Partial updates, and full updates that re-list a present torrent, keep the value.
  - Any return after `torrents_removed`, or after being absent from a full update, gets a new value.
  - In memory only.
- The ViewModel stores selection and `PendingDialog.targets` as hash → incarnation.
  - A snapshot collector drops stale entries, keeping unaffected selections. It narrows an open
    dialog to its live targets and closes it once none remain.
  - Bulk actions, dialog confirmation and the moment of dispatch all re-check incarnations, so a
    conflated snapshot (removal and return between collector runs) cannot revive old intent.
  - Explicit row actions and new selections resolve the current instance, so a fresh tap or a
    fresh confirmation still works. The UI state keeps `selection: Set<String>`.
- The UI-3 handoff above is corrected in place:
  - six status filters, not eight;
  - five sort keys, not six;
  - Copy magnet is per-row only;
  - selection pruning was display-only.
Verification (macOS arm64, JDK 17, AVD `qbt-tooling-api35-arm64` on `emulator-5580`, API 35,
arm64-v8a; all list evidence is synthetic fixture data, no engine):
- `./gradlew :app:testDebugUnitTest :app:lintDebug`: exit 0. JVM tests: 136 passed, 0 failed,
  up from 131.
  - New in SyncRepositoryTest (1): incarnation rules across partial update, removal/re-add and
    full-update absence.
  - New in TransferListViewModelTest (4):
    - select → remove → re-add: bulk Stop/Delete reach only the unaffected selection, and a fresh
      long-press works;
    - the same flow with both polls before pruning: no call and no dialog;
    - open delete confirmation (files on) → remove → re-add → confirm: the sheet closes, nothing
      is deleted, and a fresh confirmation deletes with files kept by default;
    - a stale two-target confirmation after a conflated removal and return deletes only the
      unaffected torrent.
  - Two existing dialog-equality assertions were updated to the new `targets` shape.
  - Negative check: with the pre-fix ViewModel (signature-compatible), all 4 new ViewModel tests
    fail via `:app:testRealEngineDebugUnitTest --tests '*TransferListViewModelTest*'`
    (12 run, 4 failed); they pass with the fix.
- Lint: 0 errors and 12 warnings, the same Gradle/manifest notices as UI-3.
- `./scripts/dev.sh fake-screen`: exit 0. Instrumentation “OK (9 tests)”:
  TransferListScreenTest 6, FixtureTransferRouteTest 1, EngineServiceDeviceTest 2.
  - New Compose test: a two-torrent delete sheet narrows to one when a target is removed. The
    returning row renders unselected while the other stays selected, and bulk Stop targets only
    the latter.
  - The fixture screen again showed FAILED / engine not packaged, the
    **FIXTURE DATA — NO ENGINE** banner, Alpha at 57.0% and Foxtrot removed.
  - Evidence: `build/tooling/fake-screen.{json,png}`, `fake-instrumentation.txt`.
- Default loop:
  - `doctor`: ready/build_ready true.
  - `run`: FAILED / engine not packaged.
  - `smoke`: passed.
  - `diagnose`: process running.
  - The default app was left visible.
- `python3 -B -m unittest discover -s tests`: 37 OK.
Failed or unrun checks and reason:
- A torrent removed and re-added on the engine between two polls is indistinguishable at the
  `sync/maindata` level: pinned `SyncController::onTorrentAdded` (synccontroller.cpp:951) drops
  the hash from its removed set on re-add. The
  client keeps the same incarnation in that case. Detecting it would need an engine-side identity
  such as `added_on` comparison, which is not adopted without real-engine evidence.
- No engine, live sync or phone run; same scope as UI-3.
Next executable step: coordinator review; then UI-4 (add flow).

## 2026-11-22 — M2-android-libtorrent — ready for review
Branch and starting revision; implementation commit(s) or working-tree changes: `main` at `895e98e`. One commit on top: “M2-android-libtorrent: cross-build shared libtorrent 2.0.14 for arm64-v8a API 30”. No unrelated changes are included. The `work/ui-4` worktree was not touched.

Delivered and acceptance criteria met:
- New `scripts/android_libtorrent.py` with steps `boost libtorrent inventory consumer sources` (`all`), built on the `android_libs.py` helpers. It requires the host-tools manifest and a passed `android_libs` inventory. It does not need Xcode, a JDK or Qt.
- Nested sources:
  - `export_tree()` first verifies offline with `fetch_upstream.ensure(verify_only=True)`: parent gitlink commits, clean trees and the license hash.
  - It then `git archive`s the top tree and every required nested checkout into `build/m2-android/src/<name>`. It fails if a required path is empty or an excluded path is populated.
  - libtorrent: `deps/try_signal` `105cce59` exported and compiled in. `deps/asio-gnutls` and `simulation/libsimulator` were left out.
  - Boost: all 158 required gitlinks exported, 11 excluded paths left out.
- Build entry points reviewed before running (libtorrent CMakeLists/macros/bindings/pkg-config generator; Boost superproject, BoostRoot/BoostInstall). Neither has downloads or exec steps in the used path. Boost's `BoostFetch.cmake` is only for standalone tests; the step fails if configure output mentions it.
- **Boost 1.88.0**:
  - The header subset is the libraries libtorrent includes directly, plus `circular_buffer` and `multi_index` for qBittorrent. With dependencies, 59 libraries are configured.
  - It installs to `build/m2-android/boost/arm64-v8a` with the CMake package `Boost-1.88.0`.
  - `BUILD_SHARED_LIBS=OFF`, so the compiled by-products (container, context, date_time, random) are static archives, and no Boost `.so` exists.
- **libtorrent 2.0.14**:
  - Built shared with NDK r27c, android-30, `c++_shared`, 16 KB pages, RelWithDebInfo and C++20.
  - Options: `encryption=ON`, `gnutls=OFF`, `dht=ON`, tests/examples/tools/python OFF, `deprecated-functions=OFF`. The last is not in the lock; it matches qBittorrent's upstream CI.
  - Explicit staged `libssl_3.so`/`libcrypto_3.so` and `Boost_DIR`.
  - A CMakeCache and feature-summary policy gate runs before building.
- zlib: libtorrent 2.0.14 has no zlib dependency (source grep, and no zlib header in `ninja -t deps`), and the staged OpenSSL is `no-zlib`. `libqbt_z.so` is therefore not used here. Nothing resolves the NDK `libz.so`.
- Notices staged: libtorrent `LICENSE`, `COPYING`, `deps/try_signal/LICENSE`, and Boost `LICENSE_1_0.txt`. The compiled-in ed25519, puff and SHA-1 notices are in libtorrent `LICENSE`. The APSL `aux_/route.h` is installed but not compiled for Android.
- New consumer `native/android-libtorrent/consumer` and tests `tests/test_android_libtorrent.py`. The 16 tests cover:
  - cache/summary policy;
  - nested export completeness;
  - compiled-in symbols and versioned OpenSSL imports;
  - package definitions and link interface;
  - NEEDED;
  - foreign Boost/OpenSSL rejection.
- Lock `verification.android_libtorrent` added; native/README.md section “Android target libtorrent” added.

Verification (macOS 26.6.2 arm64, NDK r27c clang 18.0.3, CMake 3.30.5, Ninja 1.12.1; evidence `build/m2-android/logs/{boost,libtorrent,lt-inventory,lt-consumer}.log`, `build/m2-android/manifest.json`, `build/m2-android/repeat/{run,sha}{1,2}.*`):
- `python3 scripts/android_libtorrent.py all`, run twice consecutively, exit 0 both times. Step times: Boost 61/66 s, libtorrent 107/101 s, inventory 2 s, consumer 5 s, sources 27/18 s.
- Cache resolution:
  - `OPENSSL_{SSL,CRYPTO}_LIBRARY` = `<repo>/build/m2-android/prefix/arm64-v8a/lib/lib{ssl,crypto}_3.so`;
  - `Boost_DIR`/`boost_headers_DIR` are inside the Boost prefix;
  - `HAVE_CXX_ATOMICS{,64}_WITHOUT_LIB=1`, `CMAKE_CXX_STANDARD=20`.
- Feature summary: enabled BUILD_SHARED_LIBS, dht, encryption, exceptions, extensions, i2p, logging, mutable-torrents, streaming. Disabled static_runtime, tests/examples/tools, python, deprecated-functions, gnutls. Found OpenSSL (RECOMMENDED), Threads, boost_headers, Boost.
- `libtorrent-rasterbar.so`:
  - 123096952 bytes, SHA-256 `7eaa2dc0f6d65cf1a07ae1db882bf2cd361f5572aa4e103a8597a22f57b7d442`;
  - ELF64 AArch64 DYN, SONAME `libtorrent-rasterbar.so`;
  - NEEDED `libdl libssl_3 libcrypto_3 libm libc++_shared libc`; no RUNPATH; 4 LOAD segments at 0x4000; Android note API 30 / r27c / 12479018;
  - 1811 exported dynamic symbols; 94 imports `@OPENSSL_3_3.0.0`; the encryption/TLS/try_signal symbols are present; no host paths.
- Consumer:
  - imported libtorrent/libssl_3/libcrypto_3 locations and `Boost::headers` are inside the staged prefixes;
  - the lld trace shows only staged libtorrent/OpenSSL plus NDK API-30 libc/libdl/libm and `libc++_shared`;
  - headers: 63 libtorrent, 1041 Boost and 14 OpenSSL, each from its own prefix;
  - the executable links with `--no-allow-shlib-undefined`.
- Negative control: the consumer with only `LibtorrentRasterbar_DIR` fails configure with “Could NOT find OpenSSL” (fails closed).
- Repeatability: three clean builds were byte-identical. That covers `libtorrent-rasterbar.so`, the four Boost archives, the probe `.so` (`b03262cb…348b`) and the executable (`3c9c7512…660b`).
- `sources` step: `.deps/libtorrent` and `.deps/boost` are pristine, including nested checkouts.
- `python3 -m unittest discover -s tests`: 63 tests OK.

Failed attempts during development (fixed before the recorded runs; no upstream changes):
- The first symbol gate expected unversioned OpenSSL names and two symbols libtorrent does not import (`SSL_set_tlsext_host_name` is a macro; libtorrent's DH does not use `DH_new`). Fixed to strip `@version` and check the real imports.
- The first consumer expectation omitted the executable's inherited PUBLIC NEEDED entries (libtorrent, `libssl_3`, `libcrypto_3`).
- The feature-summary parser missed CMake's section headings. Nothing in the build changed for any of these.

Failed or unrun checks and reason:
- Nothing was run on an emulator or device; libtorrent's test suite was not built (`build_tests=OFF`, lock policy). Debug info is not stripped (M3).
- TLS trust is an open runtime gate. libtorrent imports `SSL_CTX_set_default_verify_paths`, and OPENSSLDIR `/usr/local/ssl` does not exist on Android, so tracker/web-seed TLS needs the Android system trust store supplied explicitly (lock: no empty-store fallback).
- qBittorrent 5.3.0 has not been compiled against this package. It must be built RelWithDebInfo/Release: the package exports `$<$<CONFIG:Debug>:TORRENT_USE_ASSERTS>`, which would change the ABI.
- The upstream `-Weverything` build emits 319 warnings (not errors); they were not triaged.
- The `.pc` file holds absolute build paths; the prefix is not relocatable (same as Qt).

Next executable step: remaining M2. Configure qBittorrent 5.3.0 (GUI=OFF, WEBUI=ON) against the Qt, libtorrent, Boost and libs prefixes with explicit `ZLIB_*`/`OPENSSL_*`/`Boost_DIR`/`LibtorrentRasterbar_DIR`, and reconcile the full library inventory. No owner decision required. The coordinator may want to record `deprecated-functions=OFF` in the lock's libtorrent `build_policy`.

## 2026-11-22 — UI-4 — ready for review
Branch and starting revision; implementation commit(s) or working-tree changes: `work/ui-4`
from `8043819`. One commit: “UI-4: confirmed add-torrent flow with staging, preview and file
selection”.
Delivered and acceptance criteria met:
- Sources:
  - pasted text (magnet, bare v1/v2 info-hash, `https://` link);
  - in-app SAF picker;
  - VIEW `magnet:`;
  - VIEW `content:` (`application/x-bittorrent` / `octet-stream`; the filter was narrowed from `*/*`);
  - SEND stream;
  - SEND `text/plain`.
  The Add button on the transfer list opens the screen. `AddInput.parseTextInput` rejects the
  following with labelled reasons:
  - empty input or more than one link;
  - text over 64 KiB;
  - malformed magnets;
  - non-https schemes;
  - https with userinfo;
  - `file://` and unsupported URIs.
  Displayed links hide query strings such as tracker passkeys.
- Staging (`TorrentStaging`, `ContentImport`):
  - `cacheDir/import/<uuid>.torrent` with a final **10 MiB** limit, checked on the declared size and
    bounded during the copy;
  - empty and oversized files are rejected and partial copies deleted;
  - ids are validated, so no path traversal;
  - copies older than 24 h are pruned at launch;
  - `TorrentsApi.addFile` also refuses uploads over 10 MiB and uploads with `filePriorities`.
- Preview:
  - files are parsed via `torrents/parseMetadata` once the engine is RUNNING;
  - magnets and links use `torrents/fetchMetadata` only after an explicit **Fetch file list**
    tap, with 1 s polling and Stop;
  - the file tree shows Skip/Normal/High per file and per folder;
  - selected size, free space (`app/getFreeSpaceAtPath`) and a 500 MiB low-space reserve warning
    are shown;
  - category, tags, start/sequential/first-last options;
  - save path is the app-owned `filesDir/downloads` only.
- Confirmation and submission:
  - `torrents/add` is reachable only from the **Add** button, which is absent unless the engine is
    RUNNING and bound, and disabled when every file is skipped;
  - custom priorities on a file re-parse and add by v2||v1 hash with `filePriorities` (the
    pinned `addAction` refuses priorities with uploads);
  - 400/415 → rejected and 409 → may already exist, both keeping the input; success deletes the
    staged copy and offers **Show transfers**.
- Engine gate:
  - the pending input is held in `SavedStateHandle` across the gate and process death, with an
    activity-scoped ViewModel;
  - add intents do not auto-start the engine, and the activity is `singleTop`;
  - the NavHost start destination is now fixed, because changing it reset the back stack and
    dropped the add screen.
  - Default APK: still **FAILED — engine not packaged**, so nothing can be added.
Verification (macOS arm64, JDK 17, AVD `qbt-tooling-api35-arm64` on `emulator-5580`, API 35,
arm64-v8a; all add evidence is labelled fixture data or the no-engine default, no engine):
- `./gradlew :app:testDebugUnitTest :app:lintDebug`: exit 0. JVM tests: 169 passed, 0 failed,
  up from 136.
  - AddInputTest 7: 21 labelled cases in `test/fixtures/add/inputs.json`, intent mapping.
  - TorrentStagingTest 5: limit, limit+1, empty, bad id, prune.
  - AddTorrentViewModelTest 14: gate retention, explicit fetch/stop, priorities, all-skip
    refusal, cancel, the 400/409/415/engine-down paths, low space, new port reset.
  - ApiAddTorrentRepositoryTest 7: against recorded fixtures
    (`parseMetadata-multi`, `metadata-magnet-ready`, `*-error.json`).
  - EndpointContractTest: the multipart case now sends empty `filePriorities`.
- Lint: 0 errors and 12 warnings, the same baseline as UI-3.
- `./scripts/dev.sh fake-screen`: exit 0. Instrumentation “OK (19 tests)”, up from 9.
  - AddTorrentScreenTest 7: Compose with a labelled recording repository.
  - ContentStagingDeviceTest 2: a real MediaStore Downloads `content://` URI, 10 MiB accepted and
    10 MiB + 1 rejected.
  - ExternalAddIntentTest 1.
  - The fixture transfer list was rechecked as before.
  - Evidence: `build/tooling/fake-screen.{json,png}`, `fake-instrumentation.txt`.
- `./scripts/dev.sh add-intents` (new) on the default APK: exit 0. Five implicit intents
  restricted to the package:
  - VIEW magnet and SEND https show the external notice, the kept input and FAILED / engine not
    packaged, with no Add button and the passkey hidden;
  - VIEW malformed magnet, SEND http and SEND ftp are rejected with nothing pending;
  - Cancel each time; `cache/import` empty afterwards.
  - Evidence: `build/tooling/add-intents.{json,png}`.
- Default loop:
  - `doctor`: ready.
  - `run`: FAILED / engine not packaged.
  - `smoke`: passed.
  - `diagnose`: process running.
  - The default app was left visible.
- `python3 -B -m unittest discover -s tests`: 37 OK.
Failed or unrun checks and reason:
- No live engine exists, so the following are unrun:
  - real `parseMetadata`/`fetchMetadata`/`add` round trips;
  - the hash appearing in the snapshot;
  - captured 409/415 response bodies (the error fixtures are modelled on the pinned source);
  - actual `getFreeSpaceAtPath` values.
- No phone check, and no third-party file manager or browser share tested; the intents were sent
  with `am`.
- Deferred to later packages:
  - navigation to `torrent/{hash}` after success: UI-5;
  - the network-policy notice for blocked networks: UI-6;
  - only the existing `policyPaused` text is shown.
Next executable step; owner decision only if required: coordinator review of `work/ui-4`, then
UI-5. The 10 MiB / 500 MiB defaults from UI-PLAN section 11 were implemented unchanged.

## 2026-11-22 — UI-4-replacement — ready for review
Branch and starting revision; implementation commit(s) or working-tree changes: `work/ui-4` at
`f23c94f`. One commit: “UI-4: discard late results from replaced add inputs”.
Delivered and acceptance criteria met:
- Defect 1:
  - A submission's completion wrote into whatever input was current. A late success for A ran
    `clearInput()` on a newer B, and a late failure showed A's error on B.
  - Replacing a staged file while it was submitting deleted its copy at once. If the submission
    had not read it yet, it hit FILE_MISSING and rejected B.
- Defect 2: replacing an in-flight content staging with text cancelled the copy job but left
  `staging = true`, so B could never be confirmed. A copy that finished during cancellation was
  orphaned until the 24 h prune.
- Fix in `AddTorrentViewModel`:
  - A generation counter advances on every replacement or clear. Staging, file-missing and
    submission results apply only while their generation is current.
  - A replaced submission's late success or failure leaves B pending, Idle and independently
    confirmable. Only the Add button submits B.
  - A replaced input's staged copy is deleted when its own submission ends. Copies with an
    in-flight submission are tracked by a per-id count.
  - The staging job is no longer cancelled on replacement or Cancel. When stale, it deletes only
    the copy it produced; a late rejection has no effect.
  - `setInput` clears `staging`.
Verification (macOS arm64, JDK 17, AVD `qbt-tooling-api35-arm64` on `emulator-5580`, API 35,
arm64-v8a; fixture data and the no-engine default only):
- New AddTorrentViewModelTest cases (StandardTestDispatcher with a gated fake add):
  - `lateSuccessOfReplacedSubmissionLeavesNewInputPending`: B arrives after or before A reads
    its staged copy;
  - `lateFailureOfReplacedSubmissionLeavesNewInputPending`: a 409 after B arrives;
  - `textReplacingInFlightStagingIsConfirmableAndLateCopyOnlyCleansItsOwnFile`: late Staged and
    late FILE_TOO_LARGE, with an unrelated staged file that must survive.
  - Negative check: with the `f23c94f` ViewModel, `:app:testRealEngineDebugUnitTest --tests
    '*AddTorrentViewModelTest*'` ran 17 tests and failed exactly these 3:
    - “late success leaves B pending”;
    - “late failure is not shown on B” (was `Failed(Conflict)`);
    - “replacement clears staging”.
  - All 17 pass with the fix.
- `./gradlew :app:testDebugUnitTest :app:lintDebug`: exit 0. 172 JVM tests passed, 0 failed (up
  from 169). Lint: 0 errors and 12 warnings, unchanged.
- `./scripts/dev.sh fake-screen`: exit 0, “OK (19 tests)”, fixture list rechecked.
- Default APK:
  - `run`: FAILED / engine not packaged.
  - `add-intents`: exit 0. 5 cases: 2 gated, 3 rejected; no Add button; `cache/import` empty.
  - `smoke`: passed.
  - `diagnose`: process running.
  - Evidence: `build/tooling/{fake-screen,add-intents}.{json,png}`.
Failed or unrun checks and reason: as for UI-4. No live engine round trip, no phone check. The
race is covered by JVM tests only; it was not reproduced on device.
Next executable step; owner decision only if required: coordinator review of `work/ui-4`, then UI-5.

## 2026-11-22 — M2-android-qbittorrent — ready for review
Branch and starting revision; implementation commit(s) or working-tree changes: `main` at `14e0f0d`. One commit on top: “M2-android-qbittorrent: compile and link qBittorrent 5.3.0 for arm64-v8a API 30”. No unrelated changes are included.

Delivered and acceptance criteria met:
- New `scripts/android_qbittorrent.py` with steps `qbittorrent inventory resources closure sources` (`all`). It requires passed `android_libs`, `android_qt` and `android_libtorrent` inventories and the host Qt tools. qBittorrent `9213075d` is exported with `git archive`; `.deps` stays pristine.
- **No Android patch was required.** The upstream tree compiles and links unmodified, and `native/patches/` stays empty (its README now records this). The output is the upstream `qbittorrent-nox` PIE executable.
- Build entry points reviewed:
  - top-level CMake, CheckPackages, CommonConfig, `src/{app,base,webui}`, vendored Lua/LuaBridge, `dist/`. Nothing downloads or executes for these options.
  - `CMAKE_FIND_PACKAGE_PREFER_CONFIG` means OpenSSL resolves via the staged OpenSSL config. LinguistTools resolves from the host Qt through `QT_HOST_PATH` (no patch 010).
  - Android takes the `/dev/urandom` RNG path (fails closed via `qFatal`).
  - `--compress-algo best` yields zlib because the host rcc has no zstd. This satisfies the PORT-REVIEW 040 policy without a patch.
- Configure:
  - locked options `GUI=OFF WEBUI=ON PLUGINS=ON STACKTRACE=OFF TESTING=OFF` (DBUS does not exist on Android); RelWithDebInfo, C++20, NDK r27c android-30 `c++_shared`, 16 KB pages;
  - explicit Qt/host-Qt/libtorrent/Boost/OpenSSL/zlib paths;
  - `-Wl,--trace -Wl,--no-allow-shlib-undefined` on the executable link.
  - A CMakeCache and feature-summary policy gate runs before building.
- Inspection steps:
  - `inventory`: ELF, NEEDED, lld trace, header roots, host tools, compile definitions, notices;
  - `resources`: per-qrc embedded vs `rcc --list` count, zstd ban, `.ts`/`.qm` parity, timestamps;
  - `closure`: NEEDED walk plus the SQLite and OpenSSL-TLS plugins, alignment, RUNPATH, host paths, notice set per component, and a whole-closure link with `--no-allow-shlib-undefined`.
- Notices: qBittorrent `COPYING` (with the OpenSSL exception), GPLv2/v3 texts, `AUTHORS`, and the Lua/LuaBridge/expected-lite/qtlocalpeer notice files. The NDK LLVM `NOTICE` covers `libc++_shared.so`. Every closure component maps to a staged notice set.
- Tests: `tests/test_android_qbittorrent.py` (15 tests). Lock `verification.android_qbittorrent` added; native/README.md section “Android qBittorrent core” added.

Verification (macOS 26.6.2 arm64, NDK r27c clang 18.0.3, CMake 3.30.5, Ninja 1.12.1, host Qt 6.10.0 tools, OpenJDK 17.0.21.0.3, SDK android-35 r2; evidence `build/m2-android/logs/qbittorrent.log`, `qbittorrent-link.txt`, `qbt-*.log`, `build/m2-android/manifest.json` keys `qbittorrent`/`qbt_*`, `build/m2-android/repeat-qbt{,2}/`):
- `python3 scripts/android_qbittorrent.py all`, run twice consecutively with the final script, exit 0 both times. The build step took 82/77 s; the other steps 0.1–1.4 s each.
- Configure resolution:
  - `Qt6{,Core,CorePrivate,Network,Sql,Xml}_DIR` are in `build/m2-android/qt/arm64-v8a`; `Qt6LinguistTools_DIR` is in `build/m2-host/prefix/qt-host`;
  - `LibtorrentRasterbar_DIR`, `Boost_DIR`/`boost_headers_DIR` and `OpenSSL_DIR` are in their staged prefixes; `ZLIB_LIBRARY=<libs>/lib/libqbt_z.so`.
  - Feature summary: WEBUI and PLUGINS enabled; GUI, STACKTRACE and TESTING disabled.
- Compilation: 304 ninja edges and 0 compiler warnings.
- `qbittorrent-nox`:
  - 76430464 bytes, SHA-256 `d9f8428865908df2fcd2ec861ecbd0ac3ad39d8aad59a9993194ae05cd1b1800`;
  - ELF64 AArch64 PIE; NEEDED libcrypto_3, libqbt_z, libtorrent-rasterbar, libssl_3, Qt6 Network/Sql/Xml/Core, liblog, libm, libc++_shared, libdl, libc;
  - no RUNPATH; LOAD 4×0x4000; Android note API 30 / r27c; no host paths.
- Header roots: Qt 364, libtorrent 112, Boost 1520, OpenSSL 77 and zlib 2, each from its own prefix. moc, rcc and lrelease are the host Qt 6.10.0 binaries.
- Resources:
  - icons 366, searchengine 5 (nova3 only, 0 engines), lang 61, webui 453, webui_translations 61;
  - all match `rcc --list` and are linked in; 0 zstd entries;
  - 61/61 `.qm` for the application and 61/61 for the WebUI;
  - all timestamps are 1792360201.
- Closure:
  - 8 project libraries + 2 plugins + `libc++_shared.so` + 4 platform stubs; 352735272 bytes unstripped;
  - all LOAD ≥ 0x4000;
  - the probe link of all 10 shared objects with `--no-allow-shlib-undefined` at API 30 passed.
- Repeatability: two clean runs gave byte-identical `qbittorrent-nox` and closure probe. `.deps/qbittorrent` is pristine.
- `python3 -m unittest discover -s tests`: all pass, including the 15 new tests.

Failed attempts during development:
- **Non-reproducible executable (fixed).** Three clean builds before the fix passed every gate but gave three different hashes (`2d96123e…`, `78575f9e…`, `1b203d8c…`). Cause: rcc embeds file mtimes, and the `.qm` files generated during the build carried build-time mtimes (decoded from `qt_resource_struct`). Fix: the build runs with `SOURCE_DATE_EPOCH` set to the qBittorrent commit time (qtbase `rcc.cpp` honours it), and a new gate requires every resource timestamp to equal it. No source change.
- **Gate bugs, not build failures.** The first tool check looked for moc/rcc in `ninja -t commands`; they run through `cmake_autogen` and appear in `*Info.json`. The first `rcc --list` count included Qt's 4-line `LC_ALL=C` locale warning.

Failed or unrun checks and reason:
- Nothing was run on an emulator or device; qBittorrent's tests were not built (`TESTING=OFF`, lock).
- The output is an executable, not the JNI shared library that M3 needs (patch 020 adaptation plus the lifecycle bridge). Qt service bootstrap, plugin discovery, and the SQLite and TLS plugins loading on Android are unverified.
- TLS trust for Qt and libtorrent is still an open runtime gate. Also pending: loopback/credential enforcement, private paths, desktop-hook guards, the 16 KB device load (A19) and stripping.

Next executable step: M3. Adapt `qbt_app` to an Android shared library entered through the lifecycle contract (minimal reviewed patch in `native/patches/`), package the closure above with the existing shell, and verify start, authenticated identity, graceful stop and fresh-process restart on the named AVD. No owner decision required.

## 2026-11-22 — UI-5 — ready for review
Branch and starting revision; implementation commit(s) or working-tree changes: `work/ui-5`
from `5d01d33`. One commit: “UI-5: torrent details tabs, row and post-add navigation”.
Delivered and acceptance criteria met:
- `torrent/{hash}` Details screen (`ui/details/`). It has a `PrimaryTabRow` with four tabs. The
  selected tab survives process death in `SavedStateHandle`.
- Polling:
  - every 2 s, only while the destination is STARTED;
  - each tick refreshes `sync/maindata` and **only the visible tab's** endpoint;
  - stopping the screen stops all requests.
  The transfer list, Details and post-add navigation share one activity-scoped snapshot per
  engine port, so incarnations agree.
- General:
  - `torrents/properties` plus the snapshot;
  - optional `pieceStates` bar, bucketed to at most 120 cells; a failure there is ignored;
  - Start, Stop, Force start, Reannounce;
  - Recheck (confirmed);
  - download/upload limits in KiB/s (blank = unlimited);
  - share limits: Global / Unlimited / Custom, sending all six `setShareLimits` fields;
  - set location (app-owned roots and one validated sub-folder only);
  - Rename;
  - Export (SAF CreateDocument, never in fixture mode);
  - Copy magnet;
  - Delete (confirmed; "also delete files" starts off every time; Details closes after success).
- Files:
  - `torrents/files` tree, reusing the UI-4 builder;
  - folder progress is size-weighted, and differing priorities show as "Mixed";
  - `filePrio` with the WebUI values Skip/Normal/High/Maximum;
  - `renameFile`/`renameFolder` keep the parent and reject separators and `.`/`..`.
- Trackers:
  - status names from `trackerentrystatus.h`;
  - peers/seeds/leeches/downloaded and the tracker message;
  - add with one blank line as a tier break; edit (scheme/host, tier 0–255); remove (confirmed);
    per-tracker and all-tracker reannounce;
  - DHT/PeX/LSD rows are read-only.
- Peers:
  - `sync/torrentPeers` merges partial objects and handles `full_update`/`peers_removed`;
  - restarts at rid 0 on every visit and after an error, because the engine keeps one rid per
    session;
  - entries that cannot be decoded are counted, not guessed;
  - ban (confirmed) sends `ip:port` or `[v6]:port`, and I2P peers have no ban action.
- Removal: a hash that leaves the snapshot, or returns as a new incarnation, shows "removed".
  Dialogs close and every action is re-validated at dispatch.
- API fixes against pinned `torrentscontroller.cpp`:
  - `removeTrackers` and tracker-specific `reannounce` percent-encode each URL before joining with
    `|`, because the controller splits and then decodes each item;
  - `reannounce` gained the optional `urls`.
- Model additions: optional `ratio_limit`, `seeding_time_limit` and
  `inactive_seeding_time_limit` in the summary; `downloaded`, `uploaded` and `country` on peers.
- Navigation:
  - tapping a transfer row opens Details, but while selecting it toggles selection;
  - after a confirmed add, the add route polls (`awaitAnyTorrent`, up to 40 refreshes, only while
    STARTED) until a returned ID is in the snapshot, then opens Details with `add` popped;
  - pending-only adds and timeouts keep **Show transfers**;
  - the real-engine gate is unchanged.
- fakeEngine:
  - `assets/fixtures/details.json` holds per-hash synthetic properties/files/trackers/peers, with
    `_provenance` "synthetic … not captured, no engine execution";
  - piece states are derived at runtime;
  - actions are recorded only, and the screen says "Fixture only … Nothing was sent to an engine".
Verification (macOS arm64, JDK 17, AVD `qbt-tooling-api35-arm64` on `emulator-5580`, API 35,
arm64-v8a; owner approved emulator time while M3 was not using it; all Details evidence is
labelled fixture data or the no-engine default APK):
- `./gradlew :app:testDebugUnitTest :app:lintDebug`: exit 0. JVM tests: 193 passed, 0 failed,
  up from 172.
  - TorrentDetailsViewModelTest 20:
    - each tab from the source-derived fixtures (`properties`, `files-multi`, `trackers-states`,
      `torrentPeers`, `-delta`, `-mixed`);
    - each tab from the **captured** engine responses;
    - visible-tab-only polling, and no requests after stop;
    - tab restore;
    - peers rid 0 restart on revisit and after an error;
    - ban formats and confirmation;
    - sticky trackers;
    - limit/share/location/rename/tracker validation;
    - delete defaults;
    - export and write failure;
    - fixture labelling and no fixture export;
    - removal or re-add blocking actions, including a confirmation that predates removal;
    - `awaitAnyTorrent`.
  - EndpointContractTest: `removeTrackers` encoding (including a URL containing `|`) and a new
    `reannounce` with `urls` case.
- Lint: 0 errors and 12 warnings, the same baseline as UI-4.
- `./scripts/dev.sh fake-screen`: exit 0. Instrumentation “OK (25 tests)”, up from 19:
  - TorrentDetailsScreenTest 5: one per tab plus fixture labelling;
  - TransferListScreenTest +1: row tap opens Details, but toggles while selecting.
  The UI check then taps the Alpha fixture row. All four tabs are seen with the FIXTURE banner,
  including the peers delta (client A at 40.0 KiB/s, client C removed) and a bracketed IPv6 ban
  target. Evidence is in `build/tooling/fake-screen.{json,png}`, `fake-details.png` and
  `fake-instrumentation.txt`. fakeEngine APK SHA-256 `439a3f20…636ae`.
- Default loop on the realEngine APK (SHA-256 `7ea624dd…c4c9b4`):
  - `doctor`: ready.
  - `run`: FAILED / engine not packaged.
  - `smoke`: passed.
  - `add-intents`: passed (5 cases, nothing staged after cancel).
  - `diagnose`: process running.
  This replaced the shared `org.qbittorrent.android.debug` install from 19:06 with the UI-5
  build. M3 should reinstall its own APK before engine checks.
- `python3 -B -m unittest discover -s tests`: 78 OK.
Failed or unrun checks and reason:
- No packaged engine, so every live Details round trip is unrun:
  - properties/pieceStates/files/trackers/torrentPeers against a running core;
  - each write action (limits, share limits, setLocation, rename, filePrio, renameFile/Folder,
    add/edit/remove trackers, reannounce with `urls`, banPeers, export bytes);
  - 409 responses (filePrio without metadata, editTracker duplicate);
  - post-add navigation with a real returned ID.
- Captured fixtures only cover an empty peer list and sticky trackers. There are no live peers,
  working trackers or multi-file captures.
- No phone check, and no TalkBack or large-font pass.
- Deferred:
  - the Files "Open/Export" action for completed files goes to UI-7 (the export flow);
  - share-limit action/mode selection always sends `Default`;
  - no managed-tracker marker, per UI-PLAN 5.4.
Next executable step; owner decision only if required: coordinator review of `work/ui-5`. Once M3
packages the engine, repeat the Details round trips on the named AVD.

## 2026-11-22 — UI-5-review — ready for review
Branch and starting revision; implementation commit(s) or working-tree changes: `work/ui-5`
from `81e974a`. One commit: “UI-5-review: keep share-limit policy, single visible-tab reader”.
Delivered and acceptance criteria met:
- Share limits:
  - Custom and no-limit edits round-trip the torrent's current `share_limit_action` and
    `share_limits_mode`, read from the latest snapshot at confirmation. Partial maindata merges
    keep the unchanged key.
  - Checked in the pinned 5.3.0 source:
    - `setShareLimitsAction` requires all six params and parses both with `toEnum(…, Default)`;
    - `serialize_torrent.cpp` emits them via `fromEnum`;
    - `sharelimits.h` defines `Default`/`Stop`/`Remove`/`RemoveWithContent`/
      `EnableSuperSeeding` and `Default`/`MatchAny`/`MatchAll`;
    - the captured maindata response reports `"Default"`/`"Default"`.
  - Missing or unrecognised values give `SharePolicy.of(...) == null`. Custom and no-limit
    edits are then refused with an explanation, and nothing is sent.
  - "Use global share limits" still sends `Default`/`Default`, matching the pinned
    `shareratio.html`.
  - The dialog shows the kept policy using the WebUI labels.
- Polling ownership:
  - the `collectLatest` poll job is the only reader;
  - `retry()` and the refresh after a successful action send a conflated wake to that job, and
    the wake is ignored while stopped;
  - each read checks `ensureActive()` and that its tab is still visible before changing tab
    data, `tabError` or the peers rid;
  - the loop stops ticking once its tab is hidden.
- UI-PLAN 5.4 notes updated.
Verification (macOS arm64, JDK 17; coroutine tests follow `testing-coroutines-with-runtest`
from origin/main: `StandardTestDispatcher`, virtual time, and cancellable `CompletableDeferred`
gates on the fake repository):
- Focused tests:
  - `TorrentDetailsViewModelTest`: 25 passed (up from 20);
  - `EndpointContractTest`: 54 passed (up from 53).
- The new tests:
  - `shareLimitEditsKeepTheTorrentsLimitReachedPolicy`: a torrent with `RemoveWithContent`/
    `MatchAll`, then a partial update to `EnableSuperSeeding`. It checks all six submitted
    fields for custom, unlimited and global edits.
  - `missingOrUnknownSharePolicyIsNeverOverwritten`: missing action, missing mode, and an
    unknown name.
  - Contract case: `ApiDetailsRepository.setShareLimits` posts `shareLimitAction=RemoveWithContent`
    and `shareLimitsMode=MatchAll`.
  - `delayedResponseAfterATabSwitchCannotChangeTheVisibleTab`: a held Peers failure resumes after
    the switch to Trackers, with a retry queued. There is no second peers request, no tab error,
    and Peers resumes at rid 0 and then 1.
  - `postActionRefreshWakesTheVisibleTabWithoutAParallelPeersRead`.
  - `actionCompletingAfterStopDoesNotRestartReads`: a write and a failing read are both held
    across STOP, then retried. There are no reads for 20 s of virtual time, no tab error, and
    exactly one tick after STARTED.
- Mutation checks:
  - restoring the old `retry()`, post-action `refresh()` and Default policy makes all five new
    ViewModel tests fail;
  - disabling only the stale guard makes the delayed-response test fail.
- `./gradlew :app:testDebugUnitTest :app:lintDebug` plus androidTest compilation for both
  flavours: exit 0.
  - JVM tests: 199 passed, 0 failed.
  - Lint: 0 errors and 12 warnings (the same baseline set).
- `./scripts/dev.sh fake-screen` on `qbt-tooling-api35-arm64` (`emulator-5580`, API 35,
  arm64-v8a); the owner approved emulator time with M3: exit 0.
  - Instrumentation “OK (25 tests)”.
  - Details tabs General/Files/Trackers/Peers checked with labelled fixture data.
  - fakeEngine APK SHA-256 `a2ea709a…64d247d8`.
  - The shared `org.qbittorrent.android.debug` install is now this fakeEngine build. M3 should
    reinstall its own APK before engine checks.
Failed or unrun checks and reason:
- There is still no packaged engine, so these are unrun:
  - `setShareLimits` round trip with a non-default policy;
  - the policy keys in live partial maindata;
  - retry and post-action timing against a running core.
- No phone check, and the share dialog's policy line has no screen check. JVM tests cover the
  policy; fake-screen does not open the share dialog. The fakeEngine fixture rows carry no
  policy keys, so the fixture app shows the unknown-policy note for custom edits.
Next executable step; owner decision only if required: coordinator review of `work/ui-5` before
merge or UI-6. Once M3 packages the engine, repeat the Details round trips on the named AVD.

## 2026-11-22 — UI-6-settings — ready for review
Branch and starting revision; implementation commit(s) or working-tree changes:
- `work/ui-6-settings`, created from `origin/main` at `22729c1`.
- One commit: "UI-6-settings: engine-backed Settings for speed, schedule, queue, share limits and privacy".

Delivered and acceptance criteria met:
- **Navigation.** The transfer list (live and labelled fixture) now has a Settings button. The
  `settings` route replaces its placeholder: live use stays behind EngineGate, and the fakeEngine
  fixture is labelled.
- **Speed limits and schedule:**
  - global and alternative download/upload limits, shown in KiB/s and sent as bytes/s
    (`sessionimpl.cpp` stores KiB);
  - scheduler on/off, from/to times sent as pairs, and `scheduler_days` 0–9 per `Scheduler::Days`.
- **Queue and share limits:**
  - queueing on/off and maximum active downloads/uploads/torrents (-1 means no limit);
  - ratio, seeding-time and inactive-seeding-time limits;
  - `share_limits_mode` (MatchAny/MatchAll, newly writable) and `max_ratio_act` (0 Stop,
    1 Remove, 2 super seeding, 3 remove with files);
  - disabling a limit sends `*_enabled:false` with -1, matching the `setPreferences` order.
- **Privacy:** DHT, PeX, LSD, encryption (0 allow, 1 require, 2 disable) and anonymous mode.
- **Reads and writes:**
  - Settings reads `app/preferences` each time it opens.
  - Save diffs the encoded form against the last read, posts only changed keys in the `json`
    form field, then re-reads.
  - Paired keys are sent together.
- **Unknown, missing and secret values:**
  - The read is decoded untyped and reduced to the native key set, so `web_ui_api_key` and
    unknown keys are never kept or sent; the engine keeps their values.
  - Missing or out-of-range values hide their control and are never written.
- **Sessions.** The screen ViewModel is bound to an engine incarnation (`port-startedAt`). A new
  session resets the state and discards late reads and writes from the earlier session.
- **Errors.** Load errors offer Retry. Write errors keep the edits. A failed re-read blocks saving
  until reload.
- UI-PLAN 5.5 has implementation notes. The fixtures README documents the new fixture.

Skills applied and the check they informed (when applicable):
- `testing-coroutines-with-runtest`: `StandardTestDispatcher` with `setMain`, `runTest(dispatcher)`,
  `runCurrent`/`advanceUntilIdle`, and non-cancellable `CompletableDeferred` gates for responses
  that arrive after a session change.

Verification:
- `SettingsViewModelTest`: 14 tests over labelled fixtures — source-derived
  `preferences-settings` and `preferences`, plus captured `captured/preferences`. They cover:
  - reads, with units and enums;
  - changed-keys-only writes and the re-read;
  - paired keys and disabled limits;
  - missing or unknown values that are never sent;
  - invalid input;
  - load, write and re-read errors;
  - a read and a write from an earlier session, discarded;
  - same-session rebind and restart on the same port;
  - `ApiSettingsRepository` over MockWebServer: drops the secret and future keys and posts only
    `json`;
  - the writable allowlist covers every native key.
- Mutation checks:
  - removing the session cancel and generation guards fails both stale-session tests;
  - removing key pairing fails the pairing test;
  - sending every key fails 7 tests.
- `./gradlew :app:testDebugUnitTest :app:lintDebug :app:compileFakeEngineDebugAndroidTestKotlin
  :app:compileRealEngineDebugAndroidTestKotlin`: exit 0.
  - JVM tests: 213 passed (199 before), 0 failed.
  - Lint: 0 errors and 12 warnings (the same baseline set).
- `./scripts/dev.sh fake-screen` on `qbt-tooling-api35-arm64` (`emulator-5580`, API 35,
  arm64-v8a); the owner approved emulator time with M3: exit 0.
  - Instrumentation “OK (27 tests)”, including the new `SettingsScreenTest`: fixture save posts
    only `dht`, `dl_limit` and `encryption`; invalid input disables Save.
  - fakeEngine APK SHA-256 `670d3a82…d611d5ee`.
  - A manual `adb` pass opened Settings from the fixture list. The labelled banner and fixture
    values appeared (KiB/s, schedule 08:00–20:00). Evidence:
    `build/tooling/ui6-settings.png`, ignored.
  - The shared `org.qbittorrent.android.debug` install is now this fakeEngine build. M3 should
    reinstall its own APK before engine checks.

Failed or unrun checks and reason:
- These need a packaged running engine and are unrun:
  - a live `app/preferences` read and `setPreferences` round trip;
  - engine clamping on re-read, for example a speed limit of 1–1023 B/s becoming 1 KiB;
  - Settings across a real engine restart;
  - share-limit mode and action write-back.
- No phone check.

Next executable step; owner decision only if required: coordinator review of
`work/ui-6-settings`. Once M3 packages the engine, repeat the save and re-read round trip and the
restart check on the named AVD.

## 2026-11-23 — UI-6-settings-review — ready for review

Branch: `work/ui-6-settings`, continuing from `1b9eddf`.

Delivered:
- **Restart binding (RUNNING → stopped → RUNNING).**
  - `QbtNavHost`'s Settings route records on open whether the visit is live. It binds through `settingsBinding(...)`:
    - while the engine is not RUNNING, a live visit binds `null`. This advances the generation, cancels in-flight work and clears the form, so a late write cannot re-read.
    - It never falls back to the fakeEngine fixture backend.
  - The activity-scoped `SessionBackend` (client and sync snapshot) and the transfer-list and details ViewModel keys now use `port-startedAt` instead of the port, so a restart on the same port gets a fresh backend.
- **Edit-derived keys.**
  - `SettingsForm.encode(original)` encodes and validates only controls that differ from the form as read. `settingsEdits(base, form)` diffs those against the last read and expands key groups.
  - Results:
    - a synthetic `dl_limit` of 1536 B/s (shown as 1 KiB/s) is not a change on open or after Discard;
    - changing only DHT posts `{"dht":false}`;
    - an edited schedule time sends hour and minute, and an edited share limit sends `*_enabled` with its value;
    - unsupported incoming values do not block unrelated edits, though editing that control is still validated.
- Docs: `docs/UI-PLAN.md` 5.5 Reads/Sessions notes.

Skills: `testing-coroutines-with-runtest`: `StandardTestDispatcher` + `Dispatchers.setMain`/`resetMain`, `runTest(dispatcher)`, `runCurrent`/`advanceUntilIdle`, and `CompletableDeferred` gates held in `NonCancellable` for late responses.

Verification:
- New JVM tests in `SettingsViewModelTest`:
  - lossy 1536 B/s open/discard;
  - DHT-only write;
  - whole-group pairing;
  - unsupported incoming values with an unrelated edit;
  - STOP mid-write: no old re-read, then fresh values from the new session;
  - `settingsBinding`: never fixture for a live visit.
- New route test `SettingsRouteTest` (androidTest) drives the real `QbtNavHost`:
  - RUNNING(8080, t1) → Settings → Save with the write held → STOPPED (Settings hidden) → RUNNING(8080, t2);
  - result: a second backend is created and fresh values are shown. After the old write is released: old reads stay 1, no Saved, Save disabled, new values kept.
- Mutation checks, each restored:
  - re-encoding all controls fails 4 tests;
  - dropping the post-write generation check fails the STOP test;
  - fixture fallback for a stopped live visit fails the binding test;
  - dropping group pairing fails 2 tests.
- `./gradlew :app:testDebugUnitTest :app:lintDebug :app:compileFakeEngineDebugAndroidTestKotlin :app:compileRealEngineDebugAndroidTestKotlin`: exit 0.
  - JVM tests: 219 passed (213 before), 0 failed.
  - Lint: 0 errors and 12 warnings (the same baseline set).
- The owner approved emulator time with M3. `./scripts/dev.sh emulator`, then `./scripts/dev.sh fake-screen` on `qbt-tooling-api35-arm64` (`emulator-5580`, API 35, arm64-v8a): exit 0.
  - Instrumentation “OK (28 tests)”, including `SettingsRouteTest`.
  - fakeEngine APK SHA-256 `0900f3a2…74d5609`.
  - The shared `org.qbittorrent.android.debug` install is now this fakeEngine build. M3 should reinstall its own APK before engine checks.

Failed or unrun checks and reason:
- These need a packaged running engine and are unrun:
  - a live `app/preferences` read and `setPreferences` round trip;
  - engine clamping on re-read;
  - Settings across a real engine stop/start (the route test uses fake backends and synthetic engine states);
  - share-limit mode and action write-back.
- The add route still rebinds on port only (`LaunchedEffect(port)`); a same-port restart there is outside this assignment.
- No phone check.

Next executable step; owner decision only if required: coordinator review of `work/ui-6-settings`. Once M3 packages the engine, repeat the save and re-read round trip and a real stop/start on the named AVD.

## 2026-11-24 — search-protocol-fixtures — ready for review
Branch and starting revision; implementation commit(s) or working-tree changes:
- Branch `work/search-protocol-fixtures`, started from `c656783`.
- One commit, "search-protocol-fixtures: offline nova3 result protocol fixtures and drift check".

Delivered and acceptance criteria met:
- Traced the result path at pinned qBittorrent `9213075d` (release-5.3.0):
  - `novaprinter.prettyPrinter` writes the lines.
  - `nova2.py` runs the engines and sets the exit status.
  - `SearchHandler::readSearchOutput` buffers bytes and splits them on LF.
  - `parseSearchResult` splits each line on `|`.
  - The README in [tests/fixtures/search-protocol/](../tests/fixtures/search-protocol/README.md) is the contract for the adapter worker.
- Fixtures, all synthetic, using `.invalid` domains:
  - Six emitter cases were run through the real upstream `prettyPrinter` with qBittorrent's `-I -Xutf8=1` flags. Their stdout bytes and exit codes are recorded as **observed**.
  - Seven consumer cases list the expected `SearchResult` values after each chunk, as **source-derived** with file:line references.
  - Coverage: Unicode, missing optional fields, a two-chunk delivery split inside a UTF-8 character, hand-authored malformed rows, lenient values, the emitter rejecting a `|` delimiter, and timeout or cancel.
- Upstream quirk found in the source: `parseSearchResult` splits with `Qt::SkipEmptyParts`.
  - With no `desc_link`, an empty field shifts the columns.
  - The result is `descrLink = "-1"` or the date value, and the publication date is lost.
  - The adapter worker must either match this behaviour or record a deliberate fix.
- `scripts/search_protocol_fixtures.py check` is a host drift check. It fails when any of these change:
  - the pinned commit;
  - the hash of a tracked upstream file;
  - the emitter's output bytes;
  - a fixture file's hash;
  - the split chunks no longer reassemble the observed stream;
  - a case's basis label.
  It does not reimplement the C++ parser.

Skills applied and the check they informed: none. This is host-only Python work, and none of the listed skills cover it.

Verification:
- Ran on the macOS host with Homebrew Python 3.14.7. `QBT_SOURCE` pointed at the main checkout's `.deps/qbittorrent`, verified at the pinned commit with the tracked files clean.
- `python3 scripts/search_protocol_fixtures.py check`: exit 0, `ok: true`, 6 emitter cases and 7 consumer cases.
- `python3 -m unittest tests/test_search_protocol_fixtures.py`: 6 tests passed. They cover a clean pass and five kinds of injected drift. Without `QBT_SOURCE` the 6 tests are skipped.
- Running `generate` again produced identical stream bytes.

Failed or unrun checks and reason:
- The consumer outcomes are source-derived only. The C++ `SearchHandler` has not been executed on these bytes because no host Qt harness exists.
- Not tested:
  - Android CPython, the worker process, IPC, and cancellation;
  - interleaving of lines longer than `PIPE_BUF` when several engines run;
  - provider plugins, network, TLS and proxy behaviour.
- No APK, AVD, phone or provider site was used.

Next executable step; owner decision only if required:
- The search adapter worker feeds `chunks` and `streams` into the Kotlin or IPC line reader and asserts the values in `expected-consumer.json`.
- Optionally, a host Qt harness that compiles the unmodified `searchhandler.cpp` would turn the outcomes into observed results.
- Owner or coordinator decision: keep the `SkipEmptyParts` column shift for parity with desktop qBittorrent, or fix it in the adapter.

## 2026-11-24 — M3-engine-start — ready for review
Branch and starting revision; implementation commit(s) or working-tree changes:
- Branch `main`. Work started on November 22 in the main checkout as uncommitted changes. It was reconciled with main at `31456f0`, which includes the UI-5, UI-6-settings and search-fixture merges.
- One commit: "M3-engine-start: genuine qBittorrent 5.3.0 JNI engine, APK packaging and named-AVD lifecycle check".

Delivered and acceptance criteria met:
- `libqbtengine.so` is the pinned qBittorrent 5.3.0 core (`9213075d`) built as a JNI library.
  - Reviewed patch 0001 renames `main` to `qbtAndroidMain` and adds the Android WebUI credential and policy hook.
  - `native/android-engine` adds the lifecycle bridge.
  - `scripts/android_engine.py` builds, stages and verifies it on top of the accepted M2 prefixes.
- A Gradle build with `-PqbtEngineStage` packages:
  - 14 ARM64 libraries: the engine, Qt Core, Network, Sql and Xml, the SQLite and OpenSSL-TLS plugins, libtorrent, OpenSSL, zlib, `libc++_shared`, and the two existing UI helpers;
  - the Qt Java jars and 57 license assets.
  Without that property the existing missing-library path is unchanged.
- `QtRuntime.prepare` plus loading Qt Core first starts one Qt lifetime in the existing unexported `:engine` service.
- Contract decisions are recorded in docs/NATIVE-BRIDGE.md: Qt bootstrap, per-session credentials, when RUNNING is published, stop, CA trust and plugin discovery.

Reconciliation with the earlier local run:
- The Nov 23 `engine-check.json` covered APK `f8e1f752…`.
- Native inputs, the patch and the stage had not changed since the stage was built (Nov 22 20:40):
  - `android_engine.py inventory` passed, `libqbtengine.so` sha256 `018c360b…`, with LOAD segments aligned to 0x4000;
  - `android_engine.py sources` passed, with `.deps/qbittorrent` pristine.
- The merged UI-6-settings app code, including `QbtApplication.kt`, goes into the same APK. So the APK was rebuilt and every affected named-AVD gate was repeated.
- Debug engine APKs are not byte-reproducible: two rebuilds gave `680de0b3…` and then `c30c5527…`. The artifact of record is the second build, kept in ignored `build/review/m3-realEngineDebug-c30c5527.apk`.

Skills applied and the check they informed:
- qbt-native-engine. Its four steps were followed:
  - identify the first affected boundary: packaging, not native code;
  - check the stage inventory and sources;
  - inspect the built APK;
  - verify identity, stop and restart on the named AVD.

Verification (macOS host; AVD `qbt-tooling-api35-arm64`, `emulator-5580`, API 35, arm64-v8a, page size 4096):
- APK under test: realEngineDebug, SHA-256 `c30c55272d186824f9057d20b5d0791f03ceee9d42a90d863a8a48bd16f0704a`.
  - `python3 scripts/android_engine.py apk`: exit 0.
  - 14 native libraries, 12 of them compressed, extracted install, 57 license assets, `matches_stage: true`.
- `python3 scripts/engine_device.py`: exit 0, `passed: true`, no problems.
  - First start: PID 4998. Authenticated identity 5.3.0 / Web API 2.16.2. Listener on 127.0.0.1 only. Unauthenticated, foreign-host, cross-origin and wrong-credential requests each returned 401. 145 CA anchors. Ready in 7.7 s.
  - First graceful stop: native exit 0, `saved=true`, STOPPED in 157 ms, `:engine` process exited.
  - Fresh-process restart: new PID 5217 and a new username. Same identity, listener and probe results. Ready in 9.2 s.
  - Second graceful stop: exit 0, `saved=true`, 145 ms, process exited.
  - Logcat scan: 2021 lines, 0 hits for the usernames, the PBKDF2 hash, the profile path or temporary-password text.
  - Evidence (ignored): `build/tooling/engine/engine-check.json`, `engine-events.jsonl`, screenshots, `device-run.log`.
- Engine-off coverage for each flavor:
  - `./scripts/dev.sh fake-screen`: exit 0, instrumentation “OK (28 tests)”, FAILED — engine not packaged, fixture rows visible.
  - `./scripts/dev.sh run` on the default build (no stage, APK `59d10787…`): FAILED — engine not packaged.
  - `./scripts/dev.sh smoke`: passed.
- Host checks:
  - `python3 -m unittest discover -s tests`: 93 tests OK, including `test_android_engine.py`.
  - `./gradlew :app:testDebugUnitTest :app:lintDebug` with `scripts/env.sh` (JDK 17): 219 JVM tests, 0 failures. Lint 0 errors, 11 warnings (version and dependency advisories, DataExtractionRules).
- Before rebuilding, an accidental `engine_device.py --help` ran a full check on the old `f8e1f752…` APK. It passed (PIDs 2709/2929, the same identity, both stops exit 0 and saved). That run replaced the Nov 23 report and is superseded by the run above.
- The named AVD's `org.qbittorrent.android.debug` install is now the `c30c5527…` engine build.

Failed or unrun checks and reason:
- 16 KB page-size runtime is unrun: no matching AVD. The ELF alignment is 0x4000, and the offline APK audit is M3-page-size. That work holds the old `f8e1f752…` copy and should re-audit `c30c5527…`.
- No physical phone.
- Not tested: torrent add, download or seed; end-to-end TLS to a remote tracker, web seed or HTTPS source (only the CA anchors are loaded and verified); WebView.
- The UI-6 live Settings save and re-read, and Details round trips, against this engine are not run.
- The app does not request `POST_NOTIFICATIONS`. The check grants it for the run only, and the notification holds the only stop control while RUNNING.
- No acceptance IDs were executed, so ACCEPTANCE-LOG is unchanged.
- The search-fixture emitter leaves `__pycache__` in the pinned `.deps/qbittorrent` checkout, which fails `android_engine.py sources`. It was removed by hand here. A follow-up should run the emitter with `-B` or `sys.dont_write_bytecode`.

Next executable step; owner decision only if required:
- Coordinator review of this commit.
- M3-page-size audits `c30c5527…`.
- M4 lifecycle, network and storage qualification, starting with a real add and download plus live UI-6 Settings round trips on this APK.

## 2026-11-24 — M3-page-size — ready for review (packaging only; 16 KB load pending)
Branch and starting revision: `work/m3-page-size`, fast-forwarded from `22729c1` to `origin/main` `31456f0`. Implementation commit: "M3-page-size: offline APK 16 KB ELF/ZIP audit".

Delivered and acceptance criteria met:
- Artifact: copied ignored `build/review/m3-realEngineDebug.apk`, 58878602 bytes, SHA-256 `f8e1f752b16cfdb0a177a22257ae5abc3c32dc4fbc40bb59e79be0d6b5dcb8be`. This matches the hash in PROJECT-STATUS. Package `org.qbittorrent.android.debug`, minSdk 30, targetSdk 35.
- Extraction mode: manifest `extractNativeLibs=true`, set by `useLegacyPackaging` for the engine stage. All 14 `.so` entries are deflated, so no stored entry needs a 16 KiB ZIP offset. `zipalign -c -P 16 -v 4` (build-tools 35.0.0) also passes.
- ELF: all 14 libraries are under `lib/arm64-v8a/` and are ELF64 AArch64. Every `PT_LOAD` has `p_align 0x4000`, with offset congruent to vaddr. Cross-checked with NDK r27c `llvm-readelf -lW`.
- Failing entries: none. Build owners:
  - Qt 6.10.0 (`scripts/android_qt.py`): `libQt6Core`, `libQt6Network`, `libQt6Sql`, `libQt6Xml`, `libplugins_sqldrivers_qsqlite`, `libplugins_tls_qopensslbackend`.
  - zlib/OpenSSL (`scripts/android_libs.py`): `libqbt_z`, `libcrypto_3`, `libssl_3`.
  - `scripts/android_libtorrent.py`: `libtorrent-rasterbar`.
  - M3-engine-start: `libqbtengine` (JNI core) and the NDK r27c `libc++_shared` copied by its engine stage.
  - Prebuilt Gradle AARs: `libandroidx.graphics.path` (androidx.graphics:graphics-path 1.0.1) and `libdatastore_shared_counter` (androidx.datastore:datastore-core-android 1.1.7).
- Repeatable host check: `scripts/apk_page_size.py`, documented in native/README.md. It reports each failing entry together with its owner, and an unattributed library also fails.

Skills applied and the check they informed: qbt-native-engine step 2. The audit inspects the delivered APK, not the stage directory, and keeps ELF/ZIP results separate from runtime evidence.

Verification (macOS host, offline):
- `python3 scripts/apk_page_size.py build/review/m3-realEngineDebug.apk --sha256 f8e1f752…cb8be`: exit 0, 14 libraries, 0 problems. Report: `build/m3-page-size/report.json`.
- `python3 -m unittest tests.test_apk_page_size`: 5 tests OK. They cover compressed/extracted pass; stored aligned vs misaligned and compressed with `extractNativeLibs=false`; 4 KiB LOAD reported with entry and owner; incongruent LOAD, wrong machine, wrong ABI directory, unowned library; and an APK with no libraries.
- `python3 -m unittest discover -s tests`: 89 tests OK, 6 skipped (search fixtures without `QBT_SOURCE`).

Failed or unrun checks and reason:
- Actual native load on a 16 KB ARM64 environment is **pending, not exercised**. No matching AVD or phone was used; the baseline AVD is 4 KB and is reserved by M3. A19 therefore remains open.
- The audit covers only this APK. It must be rerun on each new realEngine APK; the engine stage's own `p_align` check is not a substitute.
- The M3 build scripts that produced this APK are still unpublished on main.

Next executable step: provision a separate API 35 ARM64 16 KB system-image AVD (`getconf PAGE_SIZE` = 16384). Install this hash-verified APK there and run the M3 startup/identity/stop/restart checks. Record the result against A19.

## 2026-11-23 — UI-6-log — ready for review

Branch: `work/ui-6-log`, based on origin/main `c6d0ec8`. No native, service, engine-bridge, script or build-file changes were made; the M3 checkout was only read.

Delivered:
- The Log screen (`ui/log/LogScreen.kt`, `LogViewModel.kt`) can be opened from the transfer list and the engine screen, and it stays reachable when the engine is not running.
- The `log/main` client (`LogApi`) and `ApiEngineLogRepository`. Facts checked against pinned qBittorrent 5.3.0 (`logcontroller.cpp`, `logger.h/.cpp`, WebUI `log.html`):
  - `normal`, `info`, `warning` and `critical` are parseBool flags that default to true, and all four are always sent;
  - `last_known_id` defaults to -1;
  - the type flags are NORMAL 1, INFO 2, WARNING 4 and CRITICAL 8;
  - timestamps are in seconds; the controller comment saying milliseconds is wrong;
  - the logger is a 20,000-entry ring whose id counter restarts with the process.
- Polling and sessions:
  - polling runs every 1.5 s, and only while the screen is STARTED;
  - each bound session (`port-startedAt`) has one polling loop;
  - a new session resets the cursor to -1 and clears engine rows, so a same-port restart cannot be hidden by a stale cursor;
  - an old session's replies are dropped by a generation check, and a hung old reply cannot block the new session's reads;
  - changing the severity filter also resets the cursor, matching the WebUI;
  - engine rows are capped at 5,000.
- Source filters for Engine and App, and the four severity filters.
- Copy and share:
  - copy goes to the clipboard and share uses an `ACTION_SEND` chooser;
  - both are redacted (`redactLog`) for API keys (`qbt_…`), `QBT_SID_*` and `sid` cookies, passkeys, URL queries and the live credential secrets;
  - export is capped at 256 K chars.
- App-event history:
  - `AppEventLog` keeps a bounded JSON-lines history in `filesDir/app-events.jsonl` with a 2,000-entry cap;
  - it loads asynchronously, merges events recorded before the load finishes, and writes atomically;
  - events are redacted when recorded.
- Events recorded from the UI:
  - engine state transitions from `EngineEventRecorder` (the fixture's "not packaged" baseline is not recorded) and policy pause/resume;
  - import and add outcomes, recorded as counts and error kinds only, with no names or links;
  - Settings saves, recorded as key names only, and save failures.
- Fixtures:
  - labelled FIXTURE assets for the fakeEngine log;
  - a source-derived JVM fixture `test/fixtures/api/log-main.json` with a synthetic passkey and API key.
- Docs: `docs/UI-PLAN.md` 5.8 notes and the fixtures README supplement.

Skills: `testing-coroutines-with-runtest`. The tests use `StandardTestDispatcher` with `Dispatchers.setMain`/`resetMain`, `runCurrent`/`advanceTimeBy`, and `backgroundScope` for the polling loops and gated coroutines. Late replies are held by `CompletableDeferred` gates in `NonCancellable`.

Verification:
- New tests:
  - `LogViewModelTest` (13): paging, same-port restart, a hung old reply, filters, the row cap, redacted export and reading only the visible state;
  - `AppEventLogTest` (4), `EngineEventRecorderTest` (2) and `LogRedactionTest` (1);
  - added cases in the endpoint contract, API model, Add and Settings tests;
  - `LogScreenTest` (androidTest): a same-port restart through `QbtNavHost`, and filters with a redacted copy.
- Mutation checks, each restored, were all caught:
  - keeping the cursor on bind fails 3 tests;
  - dropping the generation check fails 2;
  - a sequential poll is caught;
  - not draining the wake channel is caught;
  - keeping the cursor on a severity change is caught;
  - an uncapped row list is caught;
  - an unredacted export is caught;
  - an unbounded history is caught;
  - pending events without new ids are caught;
  - recording unredacted text is caught;
  - recording the placeholder state is caught;
  - keeping the policy flag across a stop is caught;
  - an over-matching `sid` pattern is caught;
  - missing URL-query redaction is caught;
  - recording torrent names in Add is caught;
  - recording values in Settings is caught.
- `./gradlew :app:testDebugUnitTest :app:lintDebug :app:compileFakeEngineDebugAndroidTestKotlin :app:compileRealEngineDebugAndroidTestKotlin`: exit 0.
  - JVM tests (`--rerun`): 244 passed (219 before), 0 failed.
  - Lint: 0 errors and 12 warnings (the same baseline set).
- The owner approved emulator time with M3. `./scripts/dev.sh emulator`, then `./scripts/dev.sh fake-screen` on `qbt-tooling-api35-arm64` (`emulator-5580`, API 35, arm64-v8a): exit 0.
  - Instrumentation: 30 tests passed, including `LogScreenTest`.
  - fakeEngine APK SHA-256 `2abe17e4…49898fba`.
  - The shared `org.qbittorrent.android.debug` install is now this fakeEngine build. M3 should reinstall its own APK before engine checks.

Failed or unrun checks and reason:
- These need a packaged running engine and are unrun:
  - a live `log/main` read and paging;
  - a real same-port engine restart (the tests use fake backends and synthetic engine states).
- Service-side, policy-detail and export events are hooks only; they need M3/service files, which were not touched.
- Engine transitions are observed only while the activity collects state, so transitions while the app is in the background may be merged or missed.
- The on-screen list shows engine messages unredacted. Only recorded app events and copy/share are redacted.
- No phone check.

Next executable step; owner decision only if required: coordinator review of `work/ui-6-log`. Once M3 packages the engine, check live `log/main` paging and a real stop/start on the named AVD.

## 2026-11-24 — UI-6-log-review — ready for review

Branch: `work/ui-6-log`, based on `4a87536`. This change touches only the shared redactor (`data/LogRedaction.kt`), its tests and the docs. No native, service, script or build files were changed.

Fixed:
- `redactLog` is the single redactor used by copy/share (`logExport`) and by app-event persistence (`AppEventLog.record`).
- Two forms could pass through it:
  - a password in URL userinfo (`https://user:pw@host/…`): the old pattern only redacted query strings and long path tokens;
  - a quoted JSON passkey (`"passkey":"…"`): the old pattern did not allow a closing quote between the key and `:`, and its quoted value stopped at the first escaped `\"`.
- The redactor now also covers:
  - URL userinfo, redacted through the last `@` before a delimiter. This includes percent-escaped userinfo, unescaped `/`, `?` and `@` in the password, and JSON-escaped `scheme:\/\/`.
  - JSON, single-quoted and escaped-JSON credential pairs. Quoted values are parsed with escapes (`\"`, `\\`), and nested `\"name\":\"value\"` forms are handled.
  - Known secrets in JSON-escaped and URL-encoded forms.
- The quote style around a redacted value is kept, so JSON in exports and in the event file stays parseable.
- Accepted over-redaction: a URL with `@` later in its path loses its host and path up to that `@`.
- `docs/UI-PLAN.md` 5.8 Redaction notes are updated.

Verification:
- New synthetic tests, all using `SYNTH*` values:
  - `LogRedactionTest`:
    - `removesUrlUserinfoPasswords`: plain, percent-escaped, unescaped delimiters, JSON-escaped slashes and an empty user;
    - `removesQuotedJsonPasskeysIncludingEscapedValues`: compact, spaced, escaped quote and backslash, nested escaped JSON, single quotes, a number, and a delimiter inside the quotes;
    - `knownSecretsAreFoundInEscapedForms`;
    - `benignTextIsUnchanged`: an email address, plain tracker JSON, "inside"/"Outside", the words password and passkey without a value, and an escaped quoted torrent name.
  - `AppEventLogTest.userinfoAndJsonPasskeysAreNotWrittenToTheEventFile` reads `app-events.jsonl`. It checks that no synthetic secret or user name was written, then reloads the file in a new log and gets the exact redacted messages back.
  - `LogViewModelTest.exportRemovesUserinfoAndQuotedJsonPasskeysFromEngineAndAppRows` checks the exported text for engine and app rows: the secrets are absent and the redacted forms are present.
  - The existing `api_key: "…"` expectation now keeps its quotes.
- Mutation checks, each restored:
  - the redactor from `4a87536` fails all 6 new or updated tests, while the benign controls pass;
  - unescaped quoted values fail 3 tests;
  - dropping JSON-escaped scheme support fails 2 tests.
- Focused run of `LogRedactionTest`, `AppEventLogTest` and `LogViewModelTest`: 24 passed.
- `./gradlew :app:testDebugUnitTest :app:lintDebug :app:compileFakeEngineDebugAndroidTestKotlin :app:compileRealEngineDebugAndroidTestKotlin --rerun-tasks`: exit 0.
  - JVM tests: 250 passed (244 before), 0 failed.
  - Lint: 0 errors and 12 warnings (the same baseline set).

Failed or unrun checks and reason:
- No emulator run. The change is a pure JVM function with no UI or resource change, and instrumentation from `4a87536` (30 tests) still applies, so no AVD time was requested from M3.
- Pending from UI-6-log:
  - a live `log/main` read and a real same-port restart, both needing a packaged engine;
  - service, policy-detail and export events, which are hooks only;
  - background transitions are not observed;
  - the on-screen list is unredacted;
  - no phone check.

Next executable step; owner decision only if required: coordinator review of `work/ui-6-log`.

## 2026-11-29 — M4-lifecycle — partial

- Branch `main`, started at `cc8184d`. The coordinator's docs-only `354c092`
  landed during verification. Code and handoff share the commit
  `M4-lifecycle: stop from Transfers and handle dataSync timeout`.
- Transfers now exposes **Stop engine** through the existing shutdown command. When the
  engine stops, the screen exposes **Start engine** and the current reason. The app-scoped
  binding receives state through activity rotation and Home. Android's timeout releases
  foreground status and uses the bounded native save path. If Android refuses a subsequent
  foreground start, the attempt reports `FOREGROUND_START_DENIED` and exits before loading
  the native engine. One explicit request can queue behind a terminating process.
- The qbt-native-engine skill informed stage verification and the named-AVD lifecycle
  checks. The coroutine-testing skill informed the foreground-promotion rejection
  regression. The existing budget unit test calls the runtime directly.
- Tooling doctor passed. `python3 scripts/android_engine.py inventory sources` verified
  the existing ARM64 build and pristine pinned source. Built and tested with the locked
  JDK after `source scripts/env.sh`:

  ```sh
  (cd android && ./gradlew --offline :app:assembleRealEngineDebug :app:testRealEngineDebugUnitTest :app:lintRealEngineDebug -PqbtEngineStage="$PWD/../build/m2-android/engine-stage")
  python3 scripts/android_engine.py apk
  python3 scripts/apk_page_size.py build/m4-lifecycle/realEngineDebug.apk --report build/m4-lifecycle/apk-page-size.json
  ```

- APK `build/m4-lifecycle/realEngineDebug.apk`, SHA-256
  `892928bdda4b8d803dce37a81f885b7525a3583ac4479f9516d797b096b04e99`.
  Stage match and 14-library static alignment audit passed. JVM tests passed 251/251.
  Lint reported 0 errors and 3 existing warnings.
- Device checks used `adb -s emulator-5580` after confirming
  `qbt-tooling-api35-arm64`, Android 15/API 35, ARM64 and 4096-byte pages.
  On the starting revision, with `pm revoke org.qbittorrent.android.debug
  android.permission.POST_NOTIFICATIONS`, the authenticated empty Transfers screen had no
  Stop action. On the final APK, the genuine core authenticated as **5.3.0 / Web API 2.16.2**.
- The timed run used `device_config put activity_manager data_sync_fgs_timeout_duration 42000`.
  ActivityManager logged an actual `FGS (dataSync) timed out`, and PID 2360 saved and exited
  with native code 0 (`saved=true`, 83 ms from native stop request to exit event).
  The service published resumable `STOPPED(reason=budget)`. A SystemUI boot ANR dialog
  blocked the scripted Home step. Android fired the scheduled callback just after the
  helper removed the override. After **Wait** dismissed the dialog, the original UI process
  showed the budget explanation and **Start engine**. The 35-second trial on a used
  budget had expired during startup.
- Explicit Start after timeout, with the original duration setting restored, created PID
  2838. Android denied its foreground promotion. The service reported
  `FOREGROUND_START_DENIED`, exited before JNI startup, and left the UI alive.
  Immediate post-timeout restart is still open on this API-35 image. Evidence
  `build/m4-lifecycle/system-timeout-observed.json`,
  `post-timeout-restart.jsonl`, `04-budget-stop.png` and `05-budget-denial.png`
  in the same directory.
- After an AVD reboot reset Android's accounting, the final APK reached live Transfers with
  notifications denied. In-app Stop saved and exited PID 2191 (native exit 0). Explicit Start
  authenticated again in PID 3744. Home/return and 90° activity recreation kept PID 3744 and
  the Transfers controls. Landscape clipped the empty-list label. Final Stop saved and exited
  PID 3744 as well. The run used `am start -W`, `input tap`, `input keyevent KEYCODE_HOME`,
  `wm user-rotation lock 1`, `pidof`, `logcat -s QbtEngine:I ActivityManager:E` and screenshots.
  The installed APK hash matched the preserved artifact. Evidence under `build/m4-lifecycle/`
  includes `final-physical-stop-restart.jsonl`, `final-physical-restart.jsonl`,
  `final-physical-events.jsonl`, `02-final-rotated.png`, `03-normal-stop.png` and
  `07-background-return.png`.
- Verified restoration of `data_sync_fgs_timeout_duration` to unset with `device_config
  delete`, portrait sensor rotation with `wm user-rotation lock 0` and `wm user-rotation free`,
  and the original denied notification grant and flags. No compatibility override was used.
- Unrun gates include the full six-hour budget, active-torrent resume, cold UI-process
  death during timeout, phone screen-off/Doze/OEM behavior, 16 KB runtime, network policy
  and storage/SAF verification. The M3 notification-action and endpoint-protection probes
  were not rerun for this assignment.
- Built the fixture APK and its test APK with `:app:assembleFakeEngineDebug
  :app:assembleFakeEngineDebugAndroidTest -PqbtFlavor=fakeEngine`. The host
  `am instrument -w` command hit 240 seconds, and Android finished with 29/30 passing.
  The Binder retry exceeded its 15-second deadline. On that run the guest took about 32
  seconds to enter the replacement service. Targeted `am instrument -w -e class
  org.qbittorrent.android.EngineServiceDeviceTest` also timed out once at the Binder
  test deadline, then passed 2/2 with the original assertions. Evidence
  `build/m4-lifecycle/fake-test-events.txt` and `fake-service-retry-2.txt` there.

## 2026-11-29 — UI-6-live

- Started on `main` at `8208148`. The checks use the qbt-native-engine skill for staged
  APK and process verification, the lazy-list skill for keyed Log row visibility, and
  the coroutine-testing skill for the transport regression.
- The preserved M4 APK `892928bdda4b8d803dce37a81f885b7525a3583ac4479f9516d797b096b04e99`
  matched the native stage and installed base APK. It authenticated as qBittorrent 5.3.0 /
  Web API 2.16.2. An independent read-back failed on a reused connection in early runs.
  A subsequent run used separate probe connections and reproduced **Settings save
  failed: Engine connection failed** in the app. The restore check confirmed the
  original `anonymous_mode=false`. The pinned qBittorrent HTTP server reaps idle
  connections at 7 seconds on a 2-second scan. The loopback client now retains no
  idle sockets. Automatic request replay remains disabled.
- The first rebuilt APK passed the Settings round trip and exposed a missing-looper
  exception at the Log clipboard toast under Compose instrumentation. Log now
  dispatches platform copy and share actions on the main thread after obtaining
  the redaction secrets.
- An early malformed-magnet stimulus aborted the native engine in
  `TorrentDescriptor::parse` on the final app build. That probe is outside UI-6-live.
  The tracked check generates native Log rows by changing and restoring the same
  preference while Log is open. Redacted abort evidence is in
  `build/ui6-live/native-abort-summary.json`.
- Test and build commands from the repository root:

  ```sh
  source scripts/env.sh
  (cd android && ./gradlew --offline :app:assembleRealEngineDebug :app:assembleRealEngineDebugAndroidTest :app:testRealEngineDebugUnitTest :app:lintRealEngineDebug -PqbtEngineStage="$PWD/../build/m2-android/engine-stage")
  python3 scripts/android_engine.py apk
  python3 scripts/ui6_live.py build/ui6-live/realEngineDebug.apk --sha256 59cf97e2343e664b8e9b0801c50b4068a2f4984e16de52663d3a98f198e5f823
  ```

- The final APK `59cf97e2343e664b8e9b0801c50b4068a2f4984e16de52663d3a98f198e5f823`
  matched the staged native libraries. JVM tests passed 252/252, including the
  fresh-connection regression. Lint reported 0 errors and 3 existing warnings.
- Live result on `qbt-tooling-api35-arm64`, API 35 and 4096-byte pages.
  The installed APK hash matched the final artifact. The app authenticated **5.3.0 /
  Web API 2.16.2** in PID 2824, opened Settings from Transfers, and read
  `anonymous_mode=false`. After a 10-second idle interval, UI Save and independent
  authenticated read-back showed `true`. UI Save restored `false`, and the
  independent read verified the original before the Log checks.
- Live `log/main` through the independent authenticated client returned 25 rows at
  `last_known_id=-1`, ending at ID 24, then two new rows at `last_known_id=24`.
  A follow-up excluded IDs through the probe row, ID 25. The open Log screen
  showed the new row and its clipboard export preserved each existing entry's
  count. The diagnostic preference change was restored to `false` before verifying
  the delta. The real Copy action included a synthetic app event with a redacted URL,
  and the clipboard excluded both the synthetic passkey and the actual engine API key.
  App events apply redaction when recorded.
- In-app Stop removed PID 2824. The stopped Log showed no engine rows. In-app
  Start created PID 2928, authenticated again, and a new Settings visit verified the
  restored `false`. Log showed new-session row ID 0, below the prior cursor, and the
  old preference event was absent. The test restored the clipboard, stopped the
  replacement engine and verified the Android timeout override stayed unset.
- Redacted evidence is under `build/ui6-live/` in `report.json`,
  `final-apk-audit.jsonl`, `original-apk-save-failure.json`,
  `first-rebuild-clipboard-failure.json` and `native-abort-summary.json`. The
  runner records status checkpoints and hashes without persisting raw engine logs,
  API responses or clipboard contents.
- Unrun cases include Share, other Settings preferences, torrent transfers and
  malformed-input recovery, phone and 16 KB runtime, and budget timeout/recovery.
  The live test uses an independent client for wire cursor values and checks
  the actual UI's incremental delivery, distinct rows and fresh-session visibility.
- Focused fixture instrumentation passed 3/3 using `adb -s emulator-5580 shell am
  instrument -w -e class org.qbittorrent.android.LogScreenTest,org.qbittorrent.android.SettingsRouteTest
  org.qbittorrent.android.debug.test/androidx.test.runner.AndroidJUnitRunner`. These
  cases cover raw synthetic row redaction at export and same-port route rebinding,
  including the first `-1` request on the retained Log destination. Fixture evidence
  is `build/ui6-live/fixture-results.txt`. Both live stops separately reported
  native exit 0 and `saved=true` in `build/ui6-live/normal-stops.json`.
- Code, tracked verification tooling and handoff share the commit
  `UI-6-live: verify Settings and Log on the staged engine`.

## 2026-11-29 — Add-input hardening

- Started on `main` at `e86a548`. The UI-6-live handoff at `dcaf513` and
  `build/ui6-live/native-abort-summary.json` located the abort in
  `TorrentDescriptor::parse` from `TorrentsController::addAction`.
  The pinned code used libtorrent's throwing overload inside a `noexcept`
  parser. Patch 0002 uses the error-code overload and propagates an expected
  parse failure before building a torrent descriptor. Direct Web API Add and
  metadata fetch return a fixed HTTP 400 magnet diagnostic for rejected input.
  Mixed Add submissions still count failed entries when other entries succeed.
- Android classifies exact topics using the pinned parser's case-insensitive
  parameter names and numeric suffixes. It normalizes the scheme and keeps the
  rest of the URI intact for explicit confirmation. The qbt-native-engine and
  lazy-list skills informed stage verification and the live Add screen assertions.
- Build and device commands used from the repository root:

  ```sh
  source scripts/env.sh
  python3 scripts/android_engine.py all
  (cd android && ./gradlew --offline :app:assembleRealEngineDebug :app:assembleRealEngineDebugAndroidTest :app:testRealEngineDebugUnitTest :app:lintRealEngineDebug -PqbtEngineStage="$PWD/../build/m2-android/engine-stage")
  python3 scripts/android_engine.py apk
  adb -s emulator-5580 emu avd name
  adb -s emulator-5580 shell getconf PAGE_SIZE
  adb -s emulator-5580 install -r build/add-input-hardening/realEngineDebug.apk
  adb -s emulator-5580 install -r android/app/build/outputs/apk/androidTest/realEngine/debug/app-realEngine-debug-androidTest.apk
  adb -s emulator-5580 shell pm path org.qbittorrent.android.debug
  # Run adb -s emulator-5580 shell sha256sum on the installed base APK path.
  adb -s emulator-5580 shell am instrument -w -r -e class org.qbittorrent.android.LiveAddInputTest -e liveAddInput true org.qbittorrent.android.debug.test/androidx.test.runner.AndroidJUnitRunner
  ```

- The clean native build, stage inventory, APK-to-stage comparison and pristine
  source check passed. The 14-library APK passed static ELF and ZIP alignment checks.
  The preserved APK at `build/add-input-hardening/realEngineDebug.apk` and installed
  base APK matched SHA-256 `b17a97f322f734eeaa54fe095a148e13897247853a6bbc798790cb37c44e8d12`.
  JVM tests passed 253/253. Lint reported 0 errors and 3 existing warnings.
- On `qbt-tooling-api35-arm64` (API 35, 4096-byte pages), final instrumentation
  passed. PID 3751 authenticated qBittorrent 5.3.0 / Web API 2.16.2 before and
  after each direct rejection. The six existing v1 hex, v1 Base32, v2, hybrid
  and bare-hash fixtures were recognized by the offline metadata export route
  (uncached metadata, HTTP 409). No download was requested. Two existing rejected
  fixtures produced HTTP 400 with a fixed message from both Add and metadata
  fetch, with zero torrents throughout.
- The live Android Add screen rejected the two magnet fixtures and plain HTTP
  and FTP fixtures. The valid hybrid reached the enabled confirmation and was
  cancelled there. The same process authenticated again with an empty list,
  then stopped with native exit 0 and `saved=true`. The timeout override was
  unset throughout. The first attempt passed the direct engine checks and
  failed at a Compose assertion against the banner container. The label assertion
  passed on retry with the same app APK.
- Redacted evidence is under `build/add-input-hardening/` in
  `runtime-report.json`, `first-runtime-report.json`, `native-build.jsonl`,
  `apk-audit.jsonl`, and `apk-page-size.json`. Remaining A08 live cases include
  corrupt and oversize `.torrent` files, provider failures and further URL
  variants. Positive testing covered recognition and confirmation, with transfer
  and metadata-fetch success left to their own gates. The historical abort
  evidence was used for diagnosis.
- Code and handoff share the commit `Harden magnet input handling at the engine and Android boundaries`.

## 2026-11-29 — M4-network-policy

- Started on clean `main` at `224ac9f`. App-owned settings persist Wi-Fi on,
  cellular off and metered transfers off by default. The service evaluates
  Android's default network after authenticated readiness and on connectivity
  or settings changes. Engine and Transfers show checking, allowed, paused or
  retrying. Settings is available while the engine is stopped.
- The pinned core now tracks manual and policy session holds independently.
  The existing authenticated `transfer/pauseSession` and
  `transfer/resumeSession` calls accept the policy hold flag. Releasing it
  leaves any manual session hold and individually stopped torrents intact.
  VPN transport classification follows Android-reported underlay capabilities.
  Unknown defaults are blocked. The app uses session pause without changing
  the engine's interface binding.
- Build and verification commands from the repository root

  ```sh
  source scripts/env.sh
  python3 scripts/android_engine.py all
  (cd android && ./gradlew --offline :app:assembleRealEngineDebug :app:assembleRealEngineDebugAndroidTest :app:testRealEngineDebugUnitTest :app:lintRealEngineDebug -PqbtEngineStage="$PWD/../build/m2-android/engine-stage")
  (cd android && ./gradlew --offline :app:testFakeEngineDebugUnitTest)
  python3 scripts/android_engine.py apk
  cp android/app/build/outputs/apk/realEngine/debug/app-realEngine-debug.apk build/m4-network-policy/realEngineDebug.apk
  python3 scripts/apk_page_size.py build/m4-network-policy/realEngineDebug.apk --report build/m4-network-policy/page-size.json
  python3 scripts/m4_network_policy.py build/m4-network-policy/realEngineDebug.apk --sha256 a36862b0747fac849aceea2347d9ae86495b674259f9ffeda885614fe3813e88
  ```

- The native rebuild, inventory, pristine source check and APK-to-stage
  comparison passed. The final APK passed static 16 KB alignment checks for
  all 14 packaged ARM64 libraries. JVM tests passed 262/262 in each flavor, including
  simulated unavailable and VPN capabilities, duplicate and stale callbacks,
  delayed replies, rejected pause, and failed resume with retry. Lint reported
  zero errors and three existing warnings.
- The live test passed on `qbt-tooling-api35-arm64` (API 35, 4 KB pages).
  The installed base APK matched the hash in the command above before testing.
  qBittorrent 5.3.0 / Web API 2.16.2 authenticated in PID 4609. Android reported
  no default at startup, unmetered Wi-Fi on return, and metered cellular after
  the Wi-Fi switch. These were Android emulator observations after ADB radio
  commands. The test read the engine's session state after each change and
  verified the policy display on Engine and Transfers. UI switch changes took
  effect in the same process. Manual pauses made before and during a policy hold
  survived policy release. A manual resume while blocked left the hold in place.
  The synthetic torrent stayed individually stopped and was deleted after testing.
- App choices and emulator radio settings were restored and verified. The
  Android dataSync timeout override stayed unset. In-app Stop saved native
  state, returned exit code 0 and ended PID 4609.
- Redacted evidence is in `build/m4-network-policy/` under `report.json`,
  `engine-events.jsonl`, `native-build.jsonl`, `apk-stage-check.jsonl`,
  `gradle.log`, `fake-jvm.log` and `page-size.json`. A11 phone qualification
  remains open. Live VPN handoffs, packet-level transfer behavior and 16 KB
  runtime on this APK remain unrun. VPN classification, stale callbacks and
  API failures were exercised in deterministic JVM tests.

## 2026-11-29 — M4-network-policy-startup

- Started on clean `main` at `a408ecd`. The Android build sets the native
  policy hold before constructing libtorrent's paused session. Restoration
  respects both holds. After Bearer authentication, the service explicitly
  sends its first decision and retries failed acknowledgments idempotently.
  Unknown or disallowed inputs retain the hold. The new startup behavior
  and native diagnostics are compiled only into the Android engine.
- Commands from the repository root

  ```sh
  source scripts/env.sh
  python3 scripts/android_engine.py all
  (cd android && ./gradlew --offline :app:assembleRealEngineDebug :app:assembleRealEngineDebugAndroidTest :app:testRealEngineDebugUnitTest :app:testFakeEngineDebugUnitTest :app:lintRealEngineDebug -PqbtEngineStage="$PWD/../build/m2-android/engine-stage")
  python3 scripts/android_engine.py apk
  cp android/app/build/outputs/apk/realEngine/debug/app-realEngine-debug.apk build/m4-network-policy-startup/realEngineDebug.apk
  python3 scripts/apk_page_size.py build/m4-network-policy-startup/realEngineDebug.apk --report build/m4-network-policy-startup/page-size.json
  QBT_STARTUP_SHA=baa260731e51b94efc36cdd9c304cb295f5707cdb221358f0cbc59a3698375d7
  python3 scripts/m4_network_policy.py build/m4-network-policy-startup/realEngineDebug.apk --sha256 "$QBT_STARTUP_SHA" --startup
  python3 scripts/m4_network_policy.py build/m4-network-policy-startup/realEngineDebug.apk --sha256 "$QBT_STARTUP_SHA"
  ```

- The clean native build, inventory, stage match and pristine source check
  passed. All 14 packaged ARM64 libraries passed static 16 KB alignment checks.
  Both flavors passed 265/265 JVM tests, including delayed observations and
  settings, initially blocked and allowed decisions, and failed or lost
  acknowledgments. Lint reported zero errors and three existing warnings.
- On `qbt-tooling-api35-arm64` (API 35, 4 KB pages), the installed base APK
  matched the hash above. Android already reported a metered cellular default
  before starting PID 5316 and unmetered Wi-Fi before starting PID 5396.
  In each process, native creation and restoration of one stopped fixture
  reported `policy_hold=true` and libtorrent `session_paused=true` before
  authenticated qBittorrent 5.3.0 / Web API 2.16.2 readiness. PID 5316
  stayed paused through shutdown, including after a manual resume request.
  PID 5396 logged exactly one effective native resume, attributed to policy,
  after authenticated readiness and before the service published ALLOWED.
  The authenticated sync API confirmed both resulting session states, and
  the restored fixture stayed individually stopped. Both processes saved and
  exited with code 0.
- The existing live regression passed on the same APK in PID 5618. It verified
  offline startup, Wi-Fi loss and return, metered cellular changes, and
  preservation of manual session pauses before and during the policy hold.
  The trackerless fixture was removed after each run. Both runs verified the
  original app choices and radio settings were restored. The Android dataSync
  timeout override stayed unset.
- Redacted evidence is under `build/m4-network-policy-startup/` in
  `report.json`, `network-policy-regression.json`, `native-build.jsonl`,
  `apk-stage-check.jsonl`, `page-size.json`, and `gradle.log`. The ordering
  evidence comes from native and service events and authenticated state reads.
  Payload traffic, live VPN transitions, desktop runtime and 16 KB runtime on
  this APK remain unmeasured. A11 phone qualification remains open.

## 2026-11-29 — M4-storage-roots

- Started on clean `main` at `52631ae`. Startup, Settings, Add and Details now
  use the same Android app-owned root catalog. A fresh profile prefers
  writable mounted app-specific external storage, with internal storage as
  fallback. Existing profiles retain their configured path. An unavailable
  selection stays selected and startup waits for it or an explicit alternative
  in Settings. Add requires a valid destination when its chosen root disappears.
- The selection, credentials, configuration, and resume data remain private.
  Kotlin and JNI require the exact canonical download directory under an
  approved Android context root. JNI verifies the QSettings path before
  constructing the native session. Settings shows the effective path and
  available space and the service verifies authenticated read-back before
  publishing a changed path. The Android core preserves existing torrent
  locations when the default changes, using manual management where required.
- Commands from the repository root

  ```sh
  source scripts/env.sh
  mkdir -p build/m4-storage-roots
  python3 scripts/android_engine.py all
  (cd android && ./gradlew --offline :app:assembleRealEngineDebug :app:assembleRealEngineDebugAndroidTest :app:testRealEngineDebugUnitTest :app:testFakeEngineDebugUnitTest :app:lintRealEngineDebug -PqbtEngineStage="$PWD/../build/m2-android/engine-stage")
  python3 scripts/android_engine.py apk
  cp android/app/build/outputs/apk/realEngine/debug/app-realEngine-debug.apk build/m4-storage-roots/realEngineDebug.apk
  python3 scripts/apk_page_size.py build/m4-storage-roots/realEngineDebug.apk --report build/m4-storage-roots/page-size.json
  QBT_STORAGE_SHA=7067de6d8c0af594f3e67247c8e4d7560e3df50a7c87df209d55df9c9ab41739
  python3 scripts/m4_storage_roots.py build/m4-storage-roots/realEngineDebug.apk --sha256 "$QBT_STORAGE_SHA"
  python3 scripts/m4_network_policy.py build/m4-storage-roots/realEngineDebug.apk --sha256 "$QBT_STORAGE_SHA" --startup
  ```

- The clean native build, stage and pristine-source checks passed. All 14
  packaged ARM64 libraries passed static 16 KB alignment. JVM suites passed
  270/270 in each flavor. Deterministic checks covered fresh-root preference
  and fallback, a missing preferred root and its return, symlink and foreign
  path rejection, and Add confirmation with a vanished root. Lint reported
  zero errors and three existing warnings.
- On `qbt-tooling-api35-arm64` (API 35, 4 KB pages), the installed base APK
  matched the hash above. Settings displayed the internal path and free space
  in PID 6385. Changing to external storage updated authenticated
  `app/preferences.save_path`. PID 6470 started with that external default.
  Choosing the original internal root while stopped persisted into PID 6531,
  where Settings and the authenticated engine again reported the internal
  default. All three authenticated as qBittorrent 5.3.0 / Web API 2.16.2 and
  saved cleanly with exit code 0.
- Two stopped, trackerless fixtures independently covered default changes
  while running and while stopped. The engine kept each torrent's original
  save path and both local fixture bytes matched after restart. Each fixture
  switched from automatic to manual management as its default changed. Both
  fixtures were removed after verification.
- The network startup regression passed on the same APK. Both connected
  defaults retained the expected native hold ordering through readiness.
  The temporary emulator radio settings were restored and the timeout override
  stayed unset.
- Redacted evidence is in `build/m4-storage-roots/` under `report.json`,
  `network-startup-regression.json`, `native-build.jsonl`,
  `apk-stage-check.jsonl`, `page-size.json`, and `gradle.log`. Fresh-profile
  fallback and volume disappearance were exercised deterministically.
  Controlled live storage exhaustion/removal (A12), SAF export and revocation
  (A13), payload transfer, phone qualification, and 16 KB runtime remain open.

## 2026-11-29 — First end-to-end Android download

- Started on clean `main` at `65b85a0` and used the published ARM64
  `build/m4-storage-roots/realEngineDebug.apk`. Host and installed base APK
  SHA-256 matched `7067de6d8c0af594f3e67247c8e4d7560e3df50a7c87df209d55df9c9ab41739`.
  The stage matched. `qbt-tooling-api35-arm64` (`emulator-5580`, API 35,
  4096-byte pages) authenticated qBittorrent 5.3.0 / Web API 2.16.2 in PID 7138.
- Reproduction commands from the repository root. Run the fixture server in a
  separate terminal and leave it running until Transfers reaches 100%.

  ```sh
  source scripts/env.sh
  python3 scripts/fixture_server.py --payload-kib-per-second 32
  adb -s emulator-5580 push build/tooling/e2e/fixture/v1.torrent /sdcard/Download/qbt-owned-2mib-v1.torrent
  adb -s emulator-5580 shell am start -W -n org.qbittorrent.android.debug/org.qbittorrent.android.MainActivity
  adb -s emulator-5580 shell run-as org.qbittorrent.android.debug stat -c %s files/downloads/fixture.bin
  adb -s emulator-5580 shell run-as org.qbittorrent.android.debug sha256sum files/downloads/fixture.bin
  shasum -a 256 build/tooling/e2e/fixture/fixture.bin
  python3 -B -m unittest discover -s tests -p test_fixture_server.py
  ```

- Opened **Add torrent → Choose .torrent file → Downloads**, selected
  `qbt-owned-2mib-v1.torrent`, checked the 2.00 MiB preview and internal
  destination, kept **Start immediately** enabled and explicitly tapped
  **Add**. The payload path was absent before confirmation. The first run
  completed and matched the fixture, with progress captured in Details.
  The second run used the same metainfo and path with the first owned result
  archived and cleared. After confirmation, Back returned to Transfers.
- Transfers showed partial progress from 7.0% to 100.0%. The engine wrote
  `files/downloads/fixture.bin` at 2,097,152 bytes. Its SHA-256 matched the
  owned source on both runs
  (`d7ad5ae9c6d34c747e37e097b44b130018ce39866e4c81088d4d9ad69548034e`).
  The approved internal root stayed selected. Each run produced one HTTP 206
  response serving bytes 0–2,097,151 from the host web seed. In-app Stop
  saved native state and exited with code 0. The completed file remained at
  its app-owned path and still matched after shutdown.
- The published app passed as built. The scoped tooling change adds optional
  fixture pacing and logs numeric HTTP response evidence without changing the
  owned bytes or metainfo. The three fixture-server tests passed. The broader
  host suite ran 98 tests with one unrelated error. The native patch test
  exports only `src/app`, while the existing magnet patch also needs
  `src/base` and `src/webui`. An emulator launcher ANR dialog briefly covered
  the app before import and was dismissed through the system dialog.
- Evidence is in `build/first-download/` under `report.json`,
  `transfers-progress.json`, `preview.png`, `progress.png`, and
  `completed.png`. The path exercised was a v1 `.torrent` with an HTTP web
  seed. The next blocker for peer transfer and magnet metadata qualification
  is a controlled BitTorrent peer fixture. Peer discovery, magnet metadata,
  SAF export, phone transfer (A03), and other format transfers remain open.

## 2026-11-29 — First peer-backed Android magnet download

- Started on clean `main` at `5668325`. The published ARM64
  `build/m4-storage-roots/realEngineDebug.apk` matched the verified stage and
  installed base APK SHA-256
  `7067de6d8c0af594f3e67247c8e4d7560e3df50a7c87df209d55df9c9ab41739`.
  The named `qbt-tooling-api35-arm64` (`emulator-5580`, API 35, 4096-byte
  pages) authenticated qBittorrent 5.3.0 / Web API 2.16.2 in PID 2009.
- Built the standalone seeder against the existing pinned host fixture
  libtorrent 2.0.11. It binds TCP to host loopback only and disables DHT,
  LSD, PeX and port mapping. It loads an owned file with an in-memory v1
  torrent and never opens a desktop qBittorrent profile.
- Commands for a fresh owned payload from the repository root. The seeder
  prints the magnet to open while it is running.

  ```sh
  source scripts/env.sh
  ./scripts/dev.sh emulator
  mkdir -p build/first-peer-magnet/source
  build/m2-host/prefix/bin/cmake -S scripts/peer-fixture -B build/first-peer-magnet/host \
    -DCMAKE_PREFIX_PATH="$PWD/build/host-fixtures/prefix" \
    -DBoost_INCLUDE_DIR="$PWD/.deps/boost-host" -DOPENSSL_ROOT_DIR=/opt/homebrew/opt/openssl@3
  build/m2-host/prefix/bin/cmake --build build/first-peer-magnet/host
  QBT_PEER_NAME=owned-peer-$(openssl rand -hex 6).bin
  dd if=/dev/urandom of="build/first-peer-magnet/source/$QBT_PEER_NAME" bs=16384 count=128
  shasum -a 256 "build/first-peer-magnet/source/$QBT_PEER_NAME"
  build/first-peer-magnet/host/qbt-peer-fixture "build/first-peer-magnet/source/$QBT_PEER_NAME" 49341
  ```

- First attempt reached the isolated seeder over TCP, but authenticated
  torrent state stayed `metaDL` with `has_metadata=false` and zero payload.
  The fixture had the private flag, for which pinned host libtorrent omits
  its `ut_metadata` plugin. Removed that flag in the seeder and retried with
  the same source bytes and app destination. The metainfo change produced a
  different infohash. Removed only the unsuccessful test row before the
  retry, preserving the earlier web-seed result.
- Opened the corrected magnet through Android's normal `ACTION_VIEW` Add
  flow. It contained just the new v1 infohash
  `12723b075538d8bd8bfd14fe6f44739ba929f9aa` and the explicit
  `x.pe=10.0.2.2:49341` endpoint. The authenticated torrent list had no row,
  the app-owned target was unused and Add showed **Name not provided**.
  Left the preview fetch unused, kept **Start immediately** enabled and
  explicitly tapped **Add**. Returned to Transfers after Details opened.
- Transfers showed the resolved name `owned-peer-f91f117ac8b9.bin`, 2.00 MiB,
  and progress from 0.0% through 100.0%. Authenticated `torrents/info` reported
  metadata present, 2,097,152 bytes downloaded and progress 1. The magnet
  provided zero HTTP metadata sources and `torrents/webseeds` returned an
  empty list. The seeder counted 2,097,152 payload bytes uploaded over
  BitTorrent TCP.
- Verified the local file with `adb -s emulator-5580 shell run-as
  org.qbittorrent.android.debug stat -c %s files/downloads/owned-peer-f91f117ac8b9.bin`
  and `sha256sum` through the same app identity. The source and device file
  matched at 2,097,152 bytes and SHA-256
  `791df3f00e8193a3c11b4c5b84fd0d13a6a0c8a4a1d427bdadd0137b7a51bb7b`.
  The prior web-seed file still matched its source. In-app Stop saved state
  with exit code 0 and the new file still matched after shutdown.
- Evidence under `build/first-peer-magnet/` includes `report.json`,
  `private-fixture-status.json`, `seeder.jsonl`, `magnet-preview.png`,
  `transfers-progress.png` and `transfers-completed.png`. The pinned host
  helper built and the existing Android APK passed on retry, so the scoped
  changes are fixture tooling and the handoff. Tracker discovery, public
  DHT/PeX, other torrent formats, mid-transfer restart, SAF export, and
  phone qualification remain open.

## 2026-11-29 — Search and automatic tracker baseline

- Started on clean `main` at `bfd15b6`. The existing ARM64 stage and installed
  base APK matched SHA-256
  `7067de6d8c0af594f3e67247c8e4d7560e3df50a7c87df209d55df9c9ab41739`.
  `qbt-tooling-api35-arm64` (`emulator-5580`, API 35, 4096-byte pages)
  authenticated qBittorrent 5.3.0 / Web API 2.16.2.

### Search as shipped

- Transfers exposed **Search names**, a filter for existing rows. The normal
  app had no provider-search entry. Authenticated `GET /api/v2/search/plugins`
  returned an empty list (zero installed and zero enabled). APK inventory
  found no packaged Python interpreter or provider pack. The first missing
  prerequisite was an executable on-device provider, so no search job or
  provider import was attempted.
- Smallest follow-up: package the pinned on-device Python runtime with one
  reviewed, enabled provider and expose a minimal Search entry that runs a
  benign query and shows one attributable result.

### Automatic tracker-list fetch and application

- As shipped, authenticated `app/preferences` reported
  `add_trackers_from_url_enabled=false`, an empty `add_trackers_url` and an
  empty downloaded list. The stopped public test torrent had only its
  original tracker. This matches the pinned core's disabled and empty
  defaults. The app's native Settings had no tracker-list control.
- Opt-in used authenticated `app/setPreferences` to configure
  `https://10.0.2.2:18443/trackers.txt` and then enable refresh. The HTTPS
  fixture served list A, and `app/preferences.add_trackers_url_list` matched A.
  The existing public torrent stayed unchanged. A new public torrent got
  A plus its original tracker. A new known-private torrent kept its original
  tracker. A stopped magnet with no metadata received A before privacy was
  known.
- Stopped the engine, atomically replaced the served list with B at the same
  URL, and started normally. Fresh PID 3793 fetched B automatically and the
  engine read back B. Neither existing public torrent changed. The torrent
  added with A kept A and its original tracker. A newly added public torrent
  got B and its original tracker. The known-private torrent remained unchanged,
  and the pending magnet retained A. This was a startup refresh of an opt-in
  source. The pinned 24-hour timer was not exercised.
- Smallest follow-up: apply validated list changes to existing torrents
  confirmed public, track and replace only managed entries, and block
  supplemental trackers while metadata is pending. Keep original trackers and
  known-private torrents intact. Qualify the daily trigger before shipping a
  default source and exposing its controls.

### Commands and evidence

- Used `source scripts/env.sh`, the named AVD and the staged APK hash check.
  Opened Transfers and Settings through the normal UI. Used authenticated
  `search/plugins`, `app/preferences`, `app/setPreferences`,
  `torrents/add`, `torrents/info`, `torrents/properties` and
  `torrents/trackers` for the controlled API checks.
- Generated a short-lived fixture CA and server certificate with
  `subjectAltName=IP:10.0.2.2,IP:127.0.0.1` and verified it with
  `openssl verify -CAfile ca.pem -verify_ip 10.0.2.2 server.pem`. Ran
  `python3 -u scripts/tracker_list_fixture.py trackers.txt server.pem server.key --port 18443`
  with paths to the local fixture material. The server bound host loopback.
  An AVD-only temporary Zygote bind mount added the CA to a copy of the system
  trust store. Certificate and hostname verification remained enabled and
  the APK stayed unchanged. TLS setup/teardown commands and the redacted runtime
  evidence are under `build/search-tracker-baseline/` (`shipped.json`,
  `tracker-results.json`, `fixture-https.jsonl`, and UI screenshots).
- Restored disabled refresh and blank source, removed only the five test
  rows without deleting files, and verified both earlier downloads by
  SHA-256. Removed the temporary CA mount and files. Fresh PID 4380 restored
  the original 145 trust anchors, had an empty tracker-list cache, made
  zero fixture requests while disabled, and saved and exited with code 0.
  The fixture server was stopped. The positive HTTPS fetch and both
  application checks used the published APK.

## Packaged search checkpoint 1 (November 30, 2026)

- Installable ARM64 APK at `build/packaged-search/checkpoint-1.apk`.
  SHA-256 `040b8686da699948da286d64c9d92925c134fb645d041bb130fb9007ca292816`
  matched the installed APK on `qbt-tooling-api35-arm64` (API 35, 4 KB).
  Used a secondary Android user with zero torrents and an empty download directory.
  The profile was created for this check and received rebuilds while correcting
  Python process launch and Android's missing POSIX semaphore support.
  Authenticated qBittorrent v5.3.0 / Web API 2.16.2 listed TorrentsCSV 1.8 enabled.
- Opened Search in Transfers and entered exactly `Thor: Love and Thunder`.
  TorrentsCSV returned 25 rows. The first visible row reported 270 seeds and
  72 peers for a 1080p BluRay release. No rights-holder authorization for a
  BitTorrent release was established, and no Thor release was selected.
- Queried `Big Buck Bunny` in the same UI. The single result showed
  TorrentsCSV, 264 MiB, 474 reported seeds and 116 reported peers. Tapped
  **Sort by seeds** and selected the result. The infohash matched the
  [WebTorrent catalog's torrent](https://webtorrent.io/free-torrents), for
  [Blender's CC BY 3.0 film](https://peach.blender.org/about/).
  The list still contained zero torrents at the confirmation screen. Chose
  internal app-owned downloads and tapped **Add**, then opened Transfers
  and watched the torrent progress.
- The provider magnet downloaded through public BitTorrent peers with zero
  Web seeds. No host search service, Jackett server or host seeder was used.
  In one intermediate sample the engine reported 50 connected seeds and one
  peer accounted for 49,725,103 downloaded bytes. The torrent reached 100%
  with 1,055 of 1,055 pieces verified. Android wrote
  `files/downloads/Big Buck Bunny/Big Buck Bunny.mp4` (276,134,947 bytes,
  SHA-256 `ae51005850b0ff757fe60c3dd7a12d754d3cd2397d87d939b55235e457f97658`).
- Built the locked CPython 3.13.18 host compiler and ARM64 Android runtime
  with `scripts/android_python.sh`, using the pinned native OpenSSL and zlib.
  Applied `0006-android-nova-search.patch` to the existing exported core and
  ran `cmake --build build/m2-android/work/engine --parallel 8` followed by
  `python3 scripts/android_engine.py inventory stage sources`.
  Gradle `--offline :app:assembleRealEngineDebug :app:testRealEngineDebugUnitTest
  :app:testFakeEngineDebugUnitTest :app:lintRealEngineDebug` with
  `-PqbtEngineStage` and `-PqbtPythonStage` passed.
  `python3 scripts/android_engine.py apk --python-stage build/packaged-search/python/stage`
  and `python3 scripts/apk_page_size.py` passed APK inventory and offline
  16 KB alignment respectively. No 16 KB device or phone run.
- Device commands used `./scripts/dev.sh emulator`, `adb install --user 11 -r`,
  `adb shell am start --user 11 -W`, ADB input and UIAutomator, and authenticated
  `search/plugins`, `search/start`, `search/results`, `torrents/info`,
  `sync/torrentPeers`, `torrents/webseeds`, `torrents/files` and
  `torrents/pieceStates`. The file was checked with `run-as --user 11`,
  `stat` and `sha256sum`. Ignored evidence in `build/packaged-search/`
  includes `ui-flow.txt`, `engine-query.txt`, `bbb-search-sorted.png`,
  `bbb-confirm.png`, `bbb-transfer-list.png`, `add-progress.txt` and
  `completed.json`. Reports exclude credentials and peer addresses.
- Remaining at this checkpoint: verify the same APK's first launch without
  any earlier trial build in the profile, sort with multiple sampled seed
  counts, exercise unknown counts and category-specific providers, qualify
  the rest of the nine-provider shortlist, implement Plugins management and
  managed tracker behavior, and run phone coverage.

## Packaged search checkpoint 2 (November 30, 2026)

- Installable ARM64 APK `build/packaged-search/checkpoint-2.apk`, SHA-256
  `a7342beb255dd2df8037879ea1b596a0329dbf30e94316589fba74d10e646744`.
  Verified the installed base APK on `qbt-tooling-api35-arm64` (4 KB).
  Installed into an empty secondary profile and authenticated genuine
  qBittorrent v5.3.0 / Web API 2.16.2. Transfers exposed Search on first
  launch, with four enabled providers and zero torrents.
- Four of nine shortlisted providers returned useful live results.
  TorrentsCSV returned a single episode for `Modern Family S01E01`, a
  full first-season listing for `Modern Family S01`, film results for
  `Sintel` and game results for `OpenTTD`. AcademicTorrents returned
  `The Matrix Cookbook - Math handbook - November 2012 edition` (692,685
  bytes, both reported counts unknown). LimeTorrents and The Pirate Bay
  returned movie and game rows. The fifth-provider target remains open.
  TorLock returned HTTP 403 on the AVD. EZTV, SolidTorrents and
  TorrentProject returned no useful rows in the candidate probes. Jackett
  requires an external service. Per-provider pins, notices and outcomes
  are in `sources/plugins.json`.
- Search showed title, provider, size and reported counts, including unknown
  values. The exact episode query in the UI returned
  `Modern Family S01E01 HDTV XviD-2HD [eztv]` (174 MiB, 4 seeds, 1 peer).
  No authorized BitTorrent source was established, so no episode was added.
  Sort by seeds ordered the three Sintel rows as **272, 31, 3**. Selected
  the 123 MiB TorrentsCSV result titled `Sintel` (no quality tag in the
  listing; 272 seeds and 104 peers). The infohash matched the separately
  retrieved [WebTorrent Sintel metainfo](https://webtorrent.io/free-torrents)
  for [Blender's open short film](https://durian.blender.org/about/).
- Explicitly confirmed Add to internal app-owned downloads. Saw up to 37
  connected seeds, up to 32,374,647 bytes from an individual peer and zero
  Web seeds during the sampled transfer. The 129,302,391-byte torrent reached
  100% with all 987 pieces verified. Android wrote
  `files/downloads/Sintel/Sintel.mp4` (129,241,752 bytes), SHA-256
  `1dc6f2ca9762dfcc7d1b1843129a3e4f351d1fe935dea2241c7b359c11ebc1d8`.
- Opened Search → Plugins, reviewed the Debian catalog entry's origin and
  execution disclosure, installed it and searched for `debian`. The live
  `debian 13.8.0 arm64 netinst` row showed unknown size and peer counts.
  Imported a synthetic local `.py` through Android's document picker,
  verified the engine inventory, then removed it through Plugins. Disabled
  Debian and did ordinary in-app Stop/Start. PID changed 4637 → 6668, Debian
  remained disabled, and the removed plugin stayed absent. Re-enabled Debian
  and verified the engine's read-back.
- Built using the native inventory/stage/sources steps, the staged ARM64
  Python runtime and Gradle `--offline :app:assembleRealEngineDebug
  :app:testRealEngineDebugUnitTest :app:testFakeEngineDebugUnitTest
  :app:lintRealEngineDebug`. Installed with `adb install --user 10 -r`;
  used UIAutomator, authenticated Search and torrent endpoints, and
  `run-as --user 10` file checks. Redacted device evidence is under
  `build/packaged-search/` in `fresh-results.txt`, `modern-family-exact.png`,
  `sintel-sorted.png`, `sintel-confirm.png`, `sintel-complete.png`,
  `sintel-peer.jsonl`, `final-pack-ui.txt`, `local-ui.txt` and
  `plugin-persistence.txt`. Remaining search gates include fifth-provider
  qualification, per-provider TLS/rate-limit/cancellation/Unicode and
  upgrade coverage, phone behavior and 16 KB runtime.

## Managed trackers checkpoint 3 (November 30, 2026)

- Installable ARM64 APK `build/packaged-search/checkpoint-3.apk`.
  SHA-256 `d16e8bf89256b5346e434c6f91880daa3622d0d15f17a274bd5566f49b01b08a`
  matched the installed APK on `qbt-tooling-api35-arm64` (API 35, 4 KB).
  Authenticated genuine qBittorrent v5.3.0 / Web API 2.16.2.
- Bundles the 20-entry GPL-2.0 public snapshot from
  [ngosang/trackerslist at e77acd2](https://github.com/ngosang/trackerslist/blob/e77acd2647c92a79f1c2b5dccb43d25d6e7a7cde/trackers_best.txt)
  with a notice and license. The Android service owns verified HTTPS fetch,
  bounds and validates the response, checks address scope with the active
  network DNS, retains the last valid snapshot and checks freshness at
  startup. Only validated unmetered Wi-Fi is eligible for refresh. Cached
  addresses were checked at fetch time. Automatic refresh is enabled by
  default. The Android core applies the list as an overlay after it knows
  the torrent is public and leaves overlay URLs out of saved torrent resume
  data. The upstream URL updater is inactive on Android.
- Started with Wi-Fi and mobile data disabled and no default Android network
  or refresh cache. The public fixture received the bundled overlay. Its
  original entries kept tiers 0 and 1, including one URL shared with the
  bundled list. The known-private fixture and a metadata-pending magnet each
  retained their original tracker alone. The other disposable profile hit
  Android's foreground-service start denial, so the check used the isolated
  Sintel profile on its first managed-tracker startup.
- Restored the radios, started a new engine process (7548 → 7982) and
  observed the default HTTPS refresh without tapping Refresh. The cached
  source response SHA-256 was
  `cd4e0d1d8307a93953c6445efc7f755322c4c3d0337272d0938b1ba35f63d8a4`.
  Authenticated `torrents/trackers` read-back showed three managed entries
  replaced on the existing public fixture. Original and manual trackers
  kept their tiers. Private and metadata-pending trackers stayed unchanged.
  Supplied the exact public metainfo to the pending fixture. The duplicate
  Add returned HTTP 409 while resolving metadata, then the confirmed-public
  torrent gained the 20 managed trackers alongside its original.
- Through Settings, disabled automatic updates, refreshed manually, turned
  off managed-tracker application, and turned it back on. Authenticated
  read-back showed the overlay removed and reapplied. Used the torrent's
  Trackers tab to opt in and opt out. The opt-out stayed set after in-app
  Stop/Start (7982 → 8818). Checked that the saved fixture resume files
  contained no managed overlay entries. Restored the default settings and
  removed only the three synthetic fixture rows.
- Debian's enabled state and removal of the local test plugin survived the
  APK upgrade. An extra TorrentsCSV query for `Frankenstein epub` returned
  `Frankenstein by Mary Shelley EPUB` (1,675,034 bytes, 52 reported seeds).
  No book, episode, season or game was added during the coverage probes.
- Both owner-profile fixtures still matched their earlier SHA-256 values.
  Independently read and hashed all 987 Sintel pieces against the published
  metainfo. A disk recheck of the earlier Big Buck Bunny test copy found
  87 mismatching pieces at the start of preservation verification. Rechecked
  the existing torrent through qBittorrent and let it repair from peers.
  After graceful shutdown, an independent read matched all 1,055 pieces
  and restored the checkpoint-1 MP4 SHA-256. Both films remain on Android.
  Restored the original radios and screen settings, returned to the owner
  profile and left Android's foreground-service timeout override unset.
- Used the incremental real-engine build and `scripts/android_engine.py
  inventory stage sources`, followed by Gradle offline assembly, both
  JVM suites and `lintRealEngineDebug`. The three managed-list JVM tests
  passed. APK stage inventory and the offline 16 KB packaging audit passed.
  Device commands included `adb install --user 12 -r`, `am switch-user`,
  `svc wifi`, `svc data`, UIAutomator, authenticated `app/version`,
  `torrents/add`, `torrents/properties` and `torrents/trackers`, and
  `run-as` for file and cache read-back.
- Redacted evidence under `build/packaged-search/` includes
  `tracker-verified.jsonl`, `tracker-settings-offline.png`,
  `trackers-manual-refresh.png`, `tracker-opt-out.png`,
  `disk-recheck.jsonl` and `bbb-post-repair.jsonl`.
  Only the startup and manual refresh triggers were observed. The daily
  trigger, bad-certificate and invalid-response device cases, fifth
  shortlisted provider, 16 KB runtime and phone qualification remain open.

## Download integrity through restart (December 1, 2026)

- **Earlier Big Buck Bunny evidence.** The November 30 13:47 PKT capture
  read the 276,134,947-byte MP4 at
  `files/downloads/Big Buck Bunny/Big Buck Bunny.mp4` with `run-as --user 11`
  while the checkpoint-1 engine reported 100% and 1,055 complete pieces.
  The MP4 SHA-256 was `ae51005850b0ff757fe60c3dd7a12d754d3cd2397d87d939b55235e457f97658`.
  That read establishes matching bytes at the time of capture. No preceding
  saved stop or writer exit was recorded for it. The later independent disk
  check used the same user 11 directory and the preserved WebTorrent
  `authorized-bbb.torrent` (`dd8255ecdc7ca55fb0bbf81323d87062db1f6d1c`).
  Its 1,055 piece hashes cover the subtitle, MP4 and poster as one stream.
  At 22:00 the saved report showed 87 mismatched pieces. At 22:02, after
  peer repair and an observed saved stop, all 1,055 on-disk pieces and the
  original MP4 SHA-256 matched. This was the last recorded complete
  post-stop verification before this assignment. The available captures
  do not locate the transition that produced the historical mismatch.
- **APK and fixture.** Used the already-installed checkpoint-3 APK
  `build/packaged-search/checkpoint-3.apk`. Local and installed SHA-256
  matched `d16e8bf89256b5346e434c6f91880daa3622d0d15f17a274bd5566f49b01b08a`
  on `qbt-tooling-api35-arm64` (API 35, 4 KB). Authenticated v5.3.0 /
  Web API 2.16.2. Used secondary user 12 and its unused private destination
  `files/downloads/owned-peer-9b923b4e71c0.bin`. Generated 8,389,339
  owned random bytes, including a 731-byte final piece, and used the
  existing `qbt-peer-fixture` on loopback port 49347 at 64 KiB/s.
  The v1 infohash was `4a03df2dd49f574c6002b953e55ce1b8ca1d7394`.
  Opened the explicit-peer magnet with Android `ACTION_VIEW`, selected
  internal app storage, verified no torrent existed before confirmation,
  and tapped **Add**. Disabled DHT, PeX, LSD and the managed tracker overlay
  in the test profile for isolation. The torrent had no ordinary trackers
  or web seeds.
- **Partial stop and restart.** Paused only the host seeder with `SIGSTOP`.
  At **19.53%**, the engine had 1,638,400 complete bytes and 6,750,939 bytes
  left. The payload counter included 1,645,959 bytes received. In-app Stop
  saved with exit code 0 and PID 1951 exited. Captured the partial file
  and resume data before restarting. All 100 pieces marked complete in
  that saved resume record matched the source independently.
  In-app Start authenticated in PID 3495 with the seeder still paused.
  The same torrent, destination, progress and bytes left were restored.
  Resumed the same seeder with `SIGCONT`. The peer reconnected and the
  torrent reached 100% with 513 complete pieces. The seeder recorded
  8,438,491 payload bytes across both sessions.
- **Independent post-stop verification.** After PID 3495 saved and exited,
  used binary `adb exec-out run-as --user 12 cat` to read the complete file.
  The source and device matched byte for byte at 8,389,339 bytes and
  SHA-256 `f85e534e9306d68ae232eeeae53b05eca263484398c358c02820dc888b2f3edd`.
  All 513 independently computed 16 KiB piece hashes matched, including
  the short final piece. PID 3662 restored 100% and the same path on the next
  ordinary Start. Its saved stop produced the same file and piece results.
  A further app launch and saved stop in PID 3828 repeated the match after
  restoring temporary app settings. The exported resume metainfo's 513
  piece hashes also matched the source.
- **Preflight, cleanup and evidence.** The disposable profile initially
  returned `FOREGROUND_START_DENIED` after a prior dataSync timeout.
  Rebooted the AVD before the measured sequence without changing the timeout
  override. Wi-Fi stayed unprovisioned, so the test temporarily allowed
  cellular and metered transfers in that profile. Restored those choices,
  discovery preferences, the tracker overlay and display timeout, stopped
  the seeder, and returned to the owner profile. Both existing films'
  before and after SHA-256 values matched. Redacted evidence under
  `build/download-integrity/` includes `report.jsonl`, `seeder.jsonl`,
  `partial-verified.json`, `metainfo-verified.json`, `*.pieces.json`,
  the Add and progress screenshots, and the before/after film hashes.
  The historical mismatch did not recur in this graceful single-file
  internal-storage test. No product change was justified. Abrupt shutdown,
  external storage, multi-file restart, 16 KB runtime and phones were
  outside this run.

## Torrent Harbor label and Mac plugin import (December 1, 2026)

- Renamed the launcher label to **Torrent Harbor**, including the
  **NO ENGINE** suffix in the fixture flavor. The real-engine debug package
  remains `org.qbittorrent.android.debug`. APK
  `build/torrent-harbor/Torrent-Harbor-realEngineDebug.apk`, SHA-256
  `d4d50514f7f75fc4b258f0c0ba34292d5acbd82d790ab7c7563737127f701594`.
  `aapt dump badging` confirmed the label and package. The installed APK
  matched the local hash on `qbt-tooling-api35-arm64` (API 35, 4 KB).
- Imported the 14 remaining Mac `.py` providers into Android user 12
  using authenticated `search/installPlugin` and files staged in the
  app's private cache. An identical TorLock copy was already present.
  SHA-256 comparison confirmed all 14 installed scripts match the Mac.
  Mac configuration files and credentials were left on the Mac. The APK
  starter pack remains four providers plus the optional Debian catalog entry.
- Five imported providers returned live rows with torrent-link candidates:
  AnimeTosho (75, `Cowboy Bebop`), BitSearch (65, `Big Buck Bunny`),
  Internet Archive (46, `Sintel`), Nyaa.si (277, `Cowboy Bebop`) and YTS
  (12, `Night of the Living Dead`). Also selected Internet Archive in the
  Android UI and observed `Sintel` rows with sizes and unknown peer counts.
  This exercise covered search. No torrents were added or downloaded.
- Nine providers stayed installed and were disabled in this profile.
  EZTV and TorLock received HTTP 403. SolidTorrents failed at TLS.
  TheRARBG and TorrentProject returned zero rows on two queries each.
  EZTVx timed out. Jackett returned a configuration placeholder and needs
  its own service and API key. TorrentDownload emitted URL-encoded detail
  pages. TorrentDownloads emitted detail-page URLs and did not finish
  within the test window. Those two use desktop plugin download callbacks
  that the Android Add route does not invoke.
- Verified 19 installed providers in user 12 after an in-app saved stop
  and restart (PID 6490 → 7673, authenticated v5.3.0 / Web API 2.16.2).
  The same five imported providers remained enabled. The existing owned
  torrent was the profile's only torrent. Verified both earlier film
  hashes in their own profiles, restored the display timeout, and left
  the test profile selected with the engine stopped.
- Ran offline Gradle assembly, both JVM suites (273 passes each) and
  `lintRealEngineDebug` with the verified native and Python stages.
  `scripts/android_engine.py apk --python-stage` passed. Redacted
  evidence under `build/torrent-harbor/` includes
  `mac-provider-fingerprints.json`, `provider-check.jsonl`, `refined.jsonl`,
  `persistence.jsonl` and `internet-archive-search.png`. Physical-device
  import, end-to-end download per provider and Jackett configuration were
  outside this run.

## Torrent Harbor imported-provider download and removal test (December 1, 2026)

- Used the installed Torrent Harbor APK
  `d4d50514f7f75fc4b258f0c0ba34292d5acbd82d790ab7c7563737127f701594`
  on `qbt-tooling-api35-arm64` in test profile 12. Scoped the test to the
  14 Mac providers from the previous handoff. Queried the genuine engine,
  used the Add UI to confirm licensed results, and checked and removed
  only the resulting test hashes.
- **BitSearch** and **YTS** completed distinct releases of Blender's
  [open short film Sintel](https://durian.blender.org/about/). The BitSearch
  magnet matched the [WebTorrent reference](https://webtorrent.io/free-torrents)
  and the YTS URL supplied the 720p release's metainfo. After stopping the
  two torrents, independent on-device reads matched all 987 pieces
  (129,302,391 bytes) and 1,028 pieces (143,156,284 bytes) respectively.
  Verified both rows and payload directories were removed.
- **Internet Archive** delivered 13,742,399 bytes of a selected Sintel
  video before the slow run was ended at 17.48%. Removed that partial.
  Picked [Pride and Prejudice](https://archive.org/details/PrideAndPrejudiceJaneAusten)
  from the same provider. The public peers and Archive web seeds supplied
  zero bytes in the test window. Served byte-for-byte verified Archive
  files through a temporary host web seed for the same infohash. Android
  completed and independently matched both pieces (558,725 bytes).
  Verified removal of the book torrent and its files. This verifies the
  provider's Add, controlled transfer, and removal path.
- **Nyaa.si** supplied an open-film magnet reporting zero seeds. The
  provider's exact `.torrent` resolved metadata, but the transfer stayed
  at zero payload bytes. Removed the stalled test. **AnimeTosho**'s only
  matching open-film result advertised 7.5 GB and zero seeds, beyond the
  emulator's available storage. Other open-film queries produced no suitable
  transfer candidate.
- **EZTV**, **EZTVx**, **SolidTorrents**, **TheRARBG**, **TorLock**, and
  **TorrentProject** produced no usable candidates in these queries.
  **Jackett** remains blocked on its separate configuration. **TorrentDownload**
  emitted an encoded detail-page URL that Android rejected.
  **TorrentDownloads** emitted an HTTPS detail page. Its file-list preview
  led to a native SIGABRT while parsing a non-torrent response in
  `TorrentDescriptor::load`. Captured the trace, restarted into PID 10109,
  and resumed the unrelated Archive transfer. The preview bug remains open.
- Restored the emulator's original network settings and screen timeout,
  stopped the temporary host seed, and saved and stopped the engine. Only
  the pre-existing owned torrent remained in profile 12. Its SHA-256 and
  both earlier film SHA-256 values matched prior records. Evidence under
  `build/plugin-downloads/` includes `completion.jsonl`,
  `archive-fixture.jsonl`, `incomplete-cleanup.jsonl`, `native-abort.txt`
  and `cleanup.txt`. Runtime handoff only.

## Torrent Harbor personal APK with the Mac provider pack (December 1, 2026)

- Built `Torrent-Harbor-with-plugins.apk` from `:app:assembleRealEngineDebug`
  with the approved launcher image, the existing native and Python stages,
  and `-PqbtPersonalSearchStage=<stage>`. To reproduce the optional personal
  stage, run `python3 scripts/stage_personal_search.py <provider-directory> <stage>`
  with the fourteen `.py` files recorded in `sources/personal-search.json`.
  The stage includes exact scripts and excludes Mac settings and credentials.
  The default APK keeps the reviewed starter pack. The personal pack uses
  local copies and has not had a redistribution license review.
- APK SHA-256 `41d0edb08e1b51a45ced767a5c747fd095fccf57e881c4af4485dde88d0787d9`.
  Verified all 14 asset digests, APK signature, staged engine inventory and
  static native alignment. `testRealEngineDebugUnitTest` passed 274 tests
  and `lintRealEngineDebug` passed.
- The installed hash matched on `qbt-tooling-api35-arm64` (API 35, 4 KB).
  A fresh engine profile authenticated as qBittorrent 5.3.0 / Web API 2.16.2
  and exposed 18 installed providers with no imports. All 14 Mac file hashes
  matched on device. Five Mac additions were enabled and nine started
  disabled. Internet Archive returned 46 live rows for `Sintel`. Saved and
  stopped the engine, then restored the previous profile. An ordinary start
  of that profile retained Debian, all 14 imported providers and the
  existing torrent. The second stop saved successfully. Redacted evidence is
  in `build/torrent-harbor/pack-device.jsonl`. Provider-by-provider transfer
  retesting and phone qualification remain open.

## Search result preview error handling (December 1, 2026)

- Started from coordinator review `a3985cf`. The saved trace at
  `build/plugin-downloads/native-abort.txt` shows SIGABRT in
  `TorrentDescriptor::load(QByteArray const&)`. The Search row passes its
  `fileUrl` directly to Add. **Fetch file list** polls
  `torrents/fetchMetadata` without a plugin downloader. The engine fetches
  the result's HTTPS URL and passes the successful response body through
  `onDownloadFinished` and `cacheTorrentFile` to the metainfo reader.
  TorrentDownloads supplied a detail page, so libtorrent rejected the
  response during bdecode.
- The pinned libtorrent 2.0.14 buffer loader throws
  `boost::system::system_error`. ELF inspection showed a local type record in
  `libqbtengine.so` and a separate record in `libtorrent-rasterbar.so`. The
  specific catch missed the exception at the `noexcept` boundary. Patch 0009
  catches its `std::runtime_error` base from the shared C++ runtime and returns
  the diagnostic through the existing expected-error path. The controller
  records invalid content and returns HTTP 415 on the next poll, which the
  existing Add screen displays as an invalid-torrent error. The loader still
  applies its existing size and bdecode limits.
- Rebuilt and staged with `python3 scripts/android_engine.py all`. Ran
  `:app:assembleRealEngineDebug`, `:app:testRealEngineDebugUnitTest` (274 passed)
  and `:app:lintRealEngineDebug` offline with the native, Python, and optional
  personal search stages from the previous handoff. Stage verification with
  `android_engine.py apk --python-stage` and the offline APK alignment check
  passed. Tested APK `build/preview-error/Torrent-Harbor-preview-fix.apk`
  had SHA-256
  `e3a5d84bb605d87b0c14688ac485f81c86c7a760d96aa86492a97647a5acf393`.
  The installed base APK matched.
- Ran the real-engine APK on `qbt-tooling-api35-arm64` (`emulator-5580`,
  API 35, ARM64, 4 KiB pages, test user 12). A temporary provider returned
  an owned HTML detail page and an owned v1 torrent, both from a host
  loopback HTTPS server. The engine used a short-lived fixture CA in an
  emulator-only trust-store mount, with certificate and hostname verification
  enabled. An unrelated private 8 MiB fixture downloaded from a rate-limited
  host HTTP web seed. The verification driver was
  `QBT_TEST_USER=12 PYTHONPATH=scripts:build/packaged-search python3 build/preview-error/device_check.py`.
- Early runs exposed test setup issues. The app can start the engine before
  the driver can click **Start engine**, the URL form requires HTTPS, and
  UI Automator reports the text inside a disabled button as enabled. The
  final driver waits for authenticated readiness, serves HTTPS fixtures,
  checks the button node, and reruns the search after closing the Add screen.
- Selected the HTML search result and tapped **Fetch file list**. The
  fixture served HTTP 200 with `text/html`. The UI displayed “The engine
  rejected this input: it is not a valid torrent.” and disabled **Add**.
  The authenticated torrent set stayed at two rows. Engine PID `13647`
  answered as qBittorrent `v5.3.0` / Web API `2.16.2` before and after,
  and a subsequent metadata request returned HTTP 415. The unrelated row
  remained `downloading` and advanced from 1,392,640 to 1,785,856 session
  bytes across the rejection.
- Repeated the search, selected the valid HTTPS result, and fetched its file
  list. The UI preview showed `preview-owned.bin` and 64.0 KiB. The torrent
  set stayed at two rows until **Add** was tapped. It then contained exactly
  one new row with the expected infohash, filename and 65,536-byte size.
  PID `13647` still authenticated. The driver removed both fixture torrents
  and the temporary provider, leaving the pre-existing torrent. Restored the
  original network policy and 60-second display timeout, saved and stopped the
  engine with exit 0, and removed the fixture CA mount and device files.
- Evidence is in `build/preview-error/` under `device.jsonl`,
  `search-results.png`, `rejected.png`, `valid-preview.png` and
  `valid-added.png`. The live TorrentDownloads site and its desktop plugin
  downloader were outside this run, as were other metainfo formats,
  physical phones and 16 KiB runtime loading.

## Handoff index (from 2026-12-01)

This log is frozen history. New packages write `docs/handoffs/YYYY-MM-DD-<ID>.md` ([workflow](AGENT-WORKFLOW.md)); the coordinator adds one line here per accepted package.

- 2026-12-01 — Search result preview error handling — accepted at `1e5cc90` (section above). Follow-up N1 covers the remaining cross-library exception catch sites.
- 2026-12-02 — TH-ID application ID `io.github.aliannas2.torrentharbor` — accepted and merged ([handoff](handoffs/2026-12-02-TH-ID.md)).
- 2026-12-02 — N1 libtorrent exception boundary — accepted and merged ([handoff](handoffs/2026-12-02-N1.md)).
- 2026-12-02 — Q1 acceptance re-baseline, 16/16 PASS on `4b69c85` — accepted and merged ([handoff](handoffs/2026-12-02-Q1.md), [run](ACCEPTANCE-LOG.md)).
- 2026-12-02 — UI-R0 design system, shell and Transfers — owner approved, accepted and merged ([handoff](handoffs/2026-12-02-UI-R0.md)).
- 2026-12-02 — F1a completed-file export, engine side — accepted and merged ([handoff](handoffs/2026-12-02-F1a.md)).
- 2026-12-02 — UI-R1 Details redesign — accepted and merged ([handoff](handoffs/2026-12-02-UI-R1.md)).
- 2026-12-02 — F2 provider audit and search ranking — accepted and merged ([handoff](handoffs/2026-12-02-F2.md)); merged main JVM run 362/363, the one failure a load-sensitive F1a test timeout routed to F1b.
- 2026-12-02 — S1 search plugin download path — accepted and merged ([handoff](handoffs/2026-12-02-S1.md)); native patch 0009 adds authenticated POST `search/prepareDownload`/`discardPreparedDownload` (enabled plugins only, http(s) or magnet, 30 s Nova timeout, engine-validated metainfo); merged focused JVM 42/43 (1 audit-replay skip), patch tests 17/17.
- 2026-12-02 — F1b export files screen — accepted and merged ([handoff](handoffs/2026-12-02-F1b.md)); merged main fakeEngine JVM 408 (1 skip, 0 failures).
- 2026-12-02 — P1 personal provider pack refresh — accepted as partial and merged ([handoff](handoffs/2026-12-02-P1.md)); 6 enabled, 8 retired, 5 providers broad on 4+/6 queries (target 8 open).
- 2026-12-03 — UI-R2 Add and Search redesign — accepted and merged ([handoff](handoffs/2026-12-02-UI-R2.md)); merged tree identical to the tested branch (JVM 452/452 per flavour); device check deferred to Q2 phase B after host memory pressure.
- 2026-12-03 — UI-R3 Settings hub (MVP scope) — accepted and merged ([handoff](handoffs/2026-12-03-UI-R3.md)); code tree identical to the tested branch (JVM 505/505 per flavour); device check folded into Q2.
- 2026-12-03 — PH1 owner-phone MVP check — accepted as partial and merged ([handoff](handoffs/2026-12-03-PH1.md)); MVP usable for supervised search/download/export on the vivo X300 Pro; defects routed to N4 and F3.
- 2026-12-03 — Q2, PH2, N4 and F3 — accepted and merged ([Q2](handoffs/2026-12-03-Q2.md), [PH2](handoffs/2026-12-03-PH2.md), [N4](handoffs/2026-12-03-N4.md), [F3](handoffs/2026-12-03-F3.md)); merged main fakeEngine JVM 535 (1 skip); Python 123/124 (known stale fetch_upstream test).
- 2026-12-07 — Q3 MVP candidate build and emulator acceptance — accepted and merged ([handoff](handoffs/2026-12-03-Q3.md)); emulator MVP GO on APK 9b621bdb… from 4e5cd9e.
- 2026-12-07 — U-T1 test debt — accepted and merged ([handoff](handoffs/2026-12-07-U-T1.md)); tree identical to the tested branch (JVM 537 per flavour).
- 2026-12-07 — PH3 phone MVP checks — accepted as partial and merged ([handoff](handoffs/2026-12-07-PH3.md)); soak collection pending.
- 2026-12-07 — R1 personal release build — accepted and merged ([handoff](handoffs/2026-12-07-R1.md)); tree identical to the verified branch; release APK 829e0b88…, not yet installed.
- 2026-12-07 — W1 product site — accepted, merged and published ([handoff](handoffs/2026-12-07-W1.md)); download hidden at merge; APK published publicly 2026-12-07 at the owner's request.
- 2026-12-08 — W2 domain move to torrentharbor.org — accepted and merged ([handoff](handoffs/2026-12-07-W2.md)); old address and www redirect (301).
- 2026-12-08 — P2 search provider quality — accepted and merged ([handoff](handoffs/2026-12-08-P2.md)); 13 enabled providers, baseline emulator verified.
- 2026-12-08 — PH4 release phone smoke — partial, merged ([handoff](handoffs/2026-12-08-PH4.md)); paused after the phone disconnected; PH3 soak inconclusive (reboot).
- 2026-12-08 — W3 site refresh — accepted, merged and deployed ([handoff](handoffs/2026-12-08-W3.md)).
- 2026-12-08 — PH4 release phone smoke — resumed and merged ([handoff](handoffs/2026-12-08-PH4.md)); GO for daily use.
- 2026-12-08 — F4 open downloaded files — accepted and merged ([handoff](handoffs/2026-12-08-F4.md)).
- 2026-12-08 — P3 search provider follow-ups — accepted and merged ([handoff](handoffs/2026-12-08-P3.md)).
- 2026-12-08 — U-B1 background-running prompt — accepted and merged ([handoff](handoffs/2026-12-08-U-B1.md)).
- 2026-12-08 — R2 release 1.1.0 — built and published by the coordinator ([handoff](handoffs/2026-12-08-R2.md)).
