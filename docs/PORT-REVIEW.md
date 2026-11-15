# M1 Android reference review and baseline decision

Reviewed 2026-11-15, source only. Official qBittorrent remains **5.3.0** at
`9213075dd5f7b352208361c6a84c1c115efc898e`. Reference:
[Yizhou147/qbittorrent-android](https://github.com/Yizhou147/qbittorrent-android/tree/e62b2cf2c51ba6c798703fa648ecc64036c6dfd2),
commit `e62b2cf2c51ba6c798703fa648ecc64036c6dfd2`.

Both sources were fetched/verified through this repository's reviewed
`fetch_upstream.py`. No reference script, workflow, Docker build, binary, APK,
signing material or native library was executed or installed. README runtime
claims (including upstream emulator/phone success) are attributed claims, not
results reproduced here. Existing UI tooling evidence is separate.

## Decision

Keep the reference **reference-only**. Build the real pinned qBittorrent application
and session core as an Android shared library with a new narrow lifecycle JNI
bridge. Keep Kotlin/Compose and the official bundled WebUI; do not import the
reference shell, VueTorrent ZIP, Qt binaries, multi-version build matrix or keys.
Choose macOS ARM64 source builds, one `arm64-v8a` API-30 native baseline, and the
existing API-35 AVD for first integration. No Docker daemon is needed/checked.

Select Qt **6.10.0** source for matching host tools and target libraries, NDK
**r27c / 27.2.12479018**, CMake **3.30.5**, Ninja **1.12.1**, libtorrent **2.0.14**,
Boost **1.88.0**, OpenSSL **3.5.9**, zlib **1.3.1**, and Android CPython **3.13.18**.
Immutable pins and license references are in
[toolchain-lock.json](../sources/toolchain-lock.json). This is a frozen first
portability baseline, not a claim that every selected release is the newest or
security-qualified for distribution. Recheck advisories before release.

Qt's [6.10 Android matrix](https://doc.qt.io/qt-6.10/android.html) lists NDK r27c,
JDK 17, Gradle 8.14.3 and AGP 8.10.1, matching the shell. Its supported Android
range includes our API 30/35; this is vendor compatibility, not our test result.
The exact qtbase `.cmake.conf` requires CMake >=3.22; 3.30.5 meets it. Official
qBittorrent CMake checks accept Qt >=6.6 (and explicitly require CorePrivate for
Qt >=6.10), libtorrent >=2.0.10 in the 2.0 series, Boost >=1.76, OpenSSL >=3.0.2,
zlib >=1.2.11. CPython 3.13 supplies an Android embedding route and meets the
qBittorrent Python minimum. Configuration/linking and the JNI bootstrap remain
M2/M3 gates; no build compatibility has been demonstrated.

Qt 6.10 replaces the reference's patched Qt 6.6.3 to align with the already locked
Android shell tools and use a documented service/bootstrap route first. Do not
assume its internal JNI patches apply unchanged. If service initialization cannot
support the headless process, capture the failure and write a small version-specific
Qt patch with tests; do not silently import the old patch set or change versions.

## Inspected surfaces and findings

Paths below are relative to the reference checkout unless prefixed `official:`.

| Surface / source | Finding and disposition |
| --- | --- |
| `ci/patches/common/android_jni_bridge.cpp` | Calls `main(argc, argv)` synchronously from a Java worker; sets process environment, plugin paths and CA paths, allocates argv with unchecked intermediate failures and lacks graceful stop/state API. Use only the shared-core idea; implement checked JNI ownership and the [new contract](NATIVE-BRIDGE.md). |
| `ci/build-qt6.sh` | Replaces Qt `JNI_OnLoad`, caches a class-loader from a hard-coded service class, clears exceptions and adds null guards to Qt JNI internals. Useful diagnosis of class-loader/JavaVM hazards; reject wholesale copying and silent degradation. Package matching Qt Android Java classes/service initialization first. |
| `Dockerfile`, `Dockerfile.qt`, `scripts/prepare-sources.sh`, `.github/workflows/build-android.yml`, `build-qt.yml` | Moving Ubuntu base/actions/apt/pip inputs, tag downloads without checksum verification, prebuilt headers mixed with separately patched Qt runtime, Linux-only paths and mixed native API 24/35. Reject as our build system. Review only; no scripts run. |
| `ci/patch-libtorrent.py` | Explicit CA loading is useful, but missing patch anchors return success; Docker also tolerates failure. Any needed CA patch must fail closed and be pinned/reviewed against 2.0.14. Never disable HTTPS tracker verification. |
| `third-party/qt5`, `third-party/qt6`, WebUI ZIP asset | Committed ARM64 Qt/TLS/SQLite/OpenSSL binaries and alternate WebUI exist. Not adopted, loaded or independently provenance/ABI-tested. Build all libraries/resources from locked sources. |
| `apk-project/app/build.gradle` | Release signing reads ignored properties/CI variables and falls back to debug. No fixed signing key was found in tracked files. Do not copy signing identity; own debug identity locally and fail release packaging without owner signing configuration. |
| `QbtConfig.java` | Disables `LocalHostAuth`, username `admin`, no explicit loopback bind (official default is `*`), uses old preference key layout. Reject: enforce loopback, random credentials and protections before binding. |
| `QBittorrentService.java` | Hard-coded initial password; TCP-connect readiness plus sleeps; `START_STICKY`; `onDestroy` explicitly leaves native main running, no timeout handler. Reject for lifecycle/security. Use authenticated identity readiness and bounded stop/fresh process. |
| CA handling in service/JNI | Copies `/system/etc/security/cacerts` once, treats an existing >1000-byte bundle as sufficient, manually supplies Qt CA list plus OpenSSL env. Trust store freshness/completeness is unproved. Use Android system trust anchors through supported APIs, refresh atomically, supply both Qt and libtorrent/OpenSSL trust paths, fail visibly if unavailable; test valid/invalid TLS separately. |
| `AndroidManifest.xml`, service storage selection | Requests broad/legacy external-storage permissions; default path from shared external storage/Download. Reject: app-owned paths first, SAF import/export and explicit grants. |
| JNI emulator capability override | Disables OpenSSL ARM acceleration for all emulators to work around x86 translation. Do not adopt for the native ARM64 AVD without an observed failure. |

## Exact 5.3.0 patch comparison and proposed inventory

Ran **individual** `git apply --check <absolute patch>` in the clean official pin;
all five returned 0. This checks textual applicability against the same unmodified
source, not application of an ordered series, compilation or runtime behavior.
No patches were applied to `.deps/` and no implementation patch is adopted yet.

| Reference patch | Decision for our ordered M2/M3 series |
| --- | --- |
| `010-linguisttools-optional.patch` | Reject optional/missing translations. Build matching host qttools LinguistTools/lrelease and retain required translation resources. |
| `020-app-shared-lib-jni.patch` | Adapt the Android shared-library target/install idea; replace the bridge entirely with lifecycle contract v1. Keep official non-Android targets unchanged. |
| `030-resumedatastorage-thread.patch` | Defer. Replaces QThread::create with a worker QObject. Need a failure on our Qt baseline and thread-affinity/teardown evidence before changing this path. |
| `040-rcc-no-zstd.patch` | Adopt the resource-compression **policy**, using matching host rcc/target Qt with zlib and no zstd. Avoid host/target feature skew. Implement smallest necessary CMake change in M2. |
| `050-torrentdescriptor-catchall.patch` | Do not adopt as ABI repair. It adds std::exception/catch-all around five conversion/load/save paths; may turn unrelated faults into generic errors. First use one shared libc++ and one coherent Boost/OpenSSL/libtorrent build; test cross-DSO exception handling and malformed input. Add only bounded, justified boundary catches with evidence. |

Additional patches to author: pre-WebUI bootstrap password injection with no
plaintext printing; private profile/download-root mapping; Qt-thread graceful stop
and state/error reporting; Android desktop-hook guards (`qbt.exec`, autorun,
shutdown); Python QProcess replacement; managed tracker pending/private guard and
provenance. Only first-core build/bridge patches belong in M2/M3; feature adapters
land in M6. Every patch needs source pin, origin, license, rationale and verification.

## Source build strategy for M2 (not executed)

1. Install only locked missing tooling in a subsequent authorized task. Resolve
   all recursive Git submodules from immutable parent gitlinks. Verify archives
   before extraction; preserve source/license inventories. NDK's Google manifest
   SHA-1 is recorded as published provenance; M2 must calculate a local SHA-256
   on the actual archive as additional evidence, without silently changing pin.
2. Use ignored clean build worktrees. Build CMake/Ninja host utilities if needed,
   then host qtbase and qttools Linguist tools at the target's exact Qt version.
   Host `moc`, `rcc`, `lrelease` run on macOS; target libraries never satisfy host
   tool discovery. qttools is host-only; qtbase supplies Core/Network/Sql/Xml and
   matching CorePrivate headers. No Qt GUI/Widgets/Quick requirement for the core.
3. Cross-build zlib, OpenSSL, needed Boost components, libtorrent and target qtbase
   with NDK r27c, `ANDROID_PLATFORM=android-30`, `arm64-v8a`, PIC, C++20 and
   `c++_shared`. Use shared Qt/libtorrent/OpenSSL/zlib and one packaged
   `libc++_shared.so`; avoid duplicate static crypto/exception runtimes across DSOs.
   Boost is header-only where possible; compile only required components, with
   shared runtime and consistent exception visibility. Inspect SONAME/DT_NEEDED.
4. Set `GUI=OFF`, `WEBUI=ON`, `PLUGINS=ON`, `STACKTRACE=OFF`, `TESTING=OFF`,
   DBus disabled for Android. STACKTRACE is optional boost::stacktrace/desktop
   diagnostics; use Android symbols/tombstones first. Lua remains enabled and
   does not depend on Python. Build qbt_app as shared with the new bridge.
5. Build Qt with zlib resource compression and bundled SQLite; retain SQLite and
   all bundled third-party notices at the qtbase pin. Package TLS/SQLite plugins,
   translations, Qt Java bootstrap resources and matching target libraries.
   Use Android deployment metadata with the existing shell, without importing
   Qt's own Gradle versions over our lock. Explicitly forbid host-linked libraries.
6. Enable r27 flexible-page-size support (`ANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON`)
   and equivalent max-page-size=16384 linker settings for non-CMake builds. Check
   every ELF/TLS segment and APK ZIP alignment. Native API 35 is not a substitute
   for TLS/page alignment or valid on the minimum-30 baseline. Actual 16 KB load
   is a separate A19 gate; the current AVD is 4 KB.

The [Qt service documentation](https://doc.qt.io/qt-6.10/android-services.html)
describes a separate-process shared-library entry and Core/CorePrivate service
support. Inspected pinned qtbase `QtNative.java` and `qjnihelpers.cpp` already
have service-context/class-loader setup; the reference's stripped initialization
must not replace it. Qt service loading can invoke the library entry itself:
M3 needs a gated service entry shim, not a second concurrent call to qBittorrent
main from JNI. `start` supplies validated in-memory parameters to that shim.
Evaluate an Android-only `BaseApplication` adaptation from QCoreApplication to
QAndroidService, preserving qBittorrent Application/session initialization and
one Qt application instance. This path needs source implementation and proof;
no working bootstrap is claimed.

## Python, Lua and Web API feasibility

Official `src/base/search/searchhandler.cpp`, `searchpluginmanager.cpp`,
`utils/foreignapps.cpp`, and `src/searchengine/nova3` show executable discovery,
QProcess search/download/management and a moving-master plugin updater. A copied
Python library alone cannot satisfy these calls. Use embedded libpython and the
upstream nova protocol in an unexported worker service. Bounded IPC carries query,
category, approved provider ID, job ID and structured results; no engine key,
profile or transfer paths. Support list/install/version/download/cancel as well
as search. Marshal jobs serially per interpreter, bound output/time/memory, and
restart only a failed worker after explicit retry. Disallow raw subprocess hooks.

Evaluate isolated UID first: private provider assets can be mediated by file
descriptors, but direct networking and persistent provider config cannot be
assumed under isolated-service permissions. This review does not establish a
workable isolated-UID network design. Select same-UID crash isolation initially,
reviewed providers only and explicit trusted-code consent for manual imports;
no sandbox claim. Future isolated networking would need a broker supporting the
nova HTTP/proxy contract and separate performance/compatibility proof.

CPython's [Android embedding guide](https://docs.python.org/3.13/using/android.html)
and pinned `Android/android.py` were inspected. Its helper downloads external
prebuilt dependencies and may invoke SDK Manager; **do not run it unchanged**.
Its pinned `android-env.sh` selects NDK 27.3.13750724 and defaults to API 21;
our source-build wrapper must explicitly select r27c/API 30 instead, without
executing its auto-install path. That adjustment is a build-verification gate,
not a reproduced compatibility result. Build from source using our
NDK/API/OpenSSL/zlib lock and matching host Python,
disable unneeded optional bz2/lzma/ffi/sqlite modules initially rather than pulling
unlocked binaries. Missing modules make dependent providers unsupported until
explicitly pinned/ported. No package installation or provider query was run.

The pinned qBittorrent resource QRC contains nova infrastructure, **zero provider
engines**. `sources/plugins.json` records the initial review shortlist, immutable
provenance and qualification gaps. No providers are packaged/enabled/tested now.
A majority of the fixed shortlist remains a release gate; no availability/popularity
claim follows from catalog listing. Jackett needs configuration; no server bundled.
No useful default Lua pack has been established.

Lua 5.5.0 and LuaBridge version macro 301 are vendored under the official pin.
Keep their MIT notices. `src/base/plugins/plugin.cpp` opens selected libraries,
removes dynamic loading/metatable helpers and installs deadline hooks; this is
not a complete security boundary. `luafunctions.cpp` exposes `qbt.exec` via
QProcess::startDetached plus log/mail helpers. Disable unsupported desktop exec
with a visible capability error, retain timeout hooks, and audit every registered
function/event before compatibility claims. Search plugin endpoints manage
Python, **not Lua**: `webapplication.cpp` has no Lua controller/scope. A new
small authenticated Lua management/invoke API needs design/tests in M6; never
add unrestricted command execution to the WebView/JNI contract.

## Licenses and exit status

Reference LICENSE is GPL-3.0; file-level/provenance notices must be retained if
any adaptation is copied. Official qBittorrent retains GPL-2.0-or-later file
headers and OpenSSL linking exception; this project's new code is GPL-3.0-or-later.
Qt selected modules carry LGPL/GPL alternatives, tools GPL plus applicable Qt
exceptions and third-party licenses. libtorrent's LICENSE includes BSD and
additional notices; Boost BSL-1.0, OpenSSL Apache-2.0, zlib Zlib, CMake BSD-3-Clause
plus bundled notices, Ninja Apache-2.0, Python PSF plus historical/bundled notices.
NDK SDK agreement and its full NOTICE inventory remain mandatory for M2.
Do not reduce a multi-license source tree to one top-level SPDX label at release.

M1 source review, baseline selection and build strategy are complete. They do
not establish a successful native configure/build or fully qualified provider
pack. M2 owns reproducible source fetching/patch application/build inputs and the
first build; M3 owns Qt/JNI feasibility on Android. Runtime/security/storage,
phone, 16 KB and complete feature/provider gates remain open.
