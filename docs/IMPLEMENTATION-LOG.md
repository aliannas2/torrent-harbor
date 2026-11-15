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
