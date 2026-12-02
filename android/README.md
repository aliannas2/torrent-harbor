# Android UI foundation

Kotlin/Compose single-activity application and an authenticated loopback-only OkHttp
API client. The `realEngineDebug` variant has application ID `io.github.aliannas2.torrentharbor.debug`
(Kotlin package and Gradle `namespace` remain `org.qbittorrent.android`).
A default build packages no engine and opens **FAILED — engine not packaged**. Compose and
DataStore native helper libraries are restricted to ARM64.

M3-engine-start adds an opt-in engine build. First run `python3 scripts/android_engine.py all`.
It stages the genuine qBittorrent 5.3.0 core (`libqbtengine.so`), Qt, libtorrent, OpenSSL, zlib,
the two Qt plugins, the Qt Java jars and the license assets. Then:

```sh
(cd android && ./gradlew :app:assembleRealEngineDebug -PqbtEngineStage=$PWD/../build/m2-android/engine-stage)
python3 scripts/android_engine.py apk     # verify the APK against the stage
python3 scripts/engine_device.py          # named AVD only: identity, protections, stop, restart
```

To build the real-engine APK with packaged Search, stage the pinned ARM64 CPython
runtime after staging the native engine:

```sh
python3 scripts/fetch_upstream.py python
./scripts/android_python.sh
(cd android && ./gradlew --offline :app:assembleRealEngineDebug \
    -PqbtEngineStage="$PWD/../build/m2-android/engine-stage" \
    -PqbtPythonStage="$PWD/../build/packaged-search/python/stage")
python3 scripts/android_engine.py apk --python-stage build/packaged-search/python/stage
```

The packaged provider runs in a child process on Android with the app's UID.
The runtime uses the Android CA bundle and the existing authenticated qBittorrent
Search API.

Without `-PqbtEngineStage` the missing-library path is unchanged. WebView and transfers are not
verified yet; see the M3-engine-start handoff in docs/IMPLEMENTATION-LOG.md.
The separate `fakeEngineDebug` flavor label says **NO ENGINE**; release is disabled
for that flavor. It is UI test scaffolding, not a working torrent app.

From the repository root, use `./scripts/dev.sh doctor`, then the commands in
[the tooling runbook](../docs/TOOLING.md). The tooling installs and controls only
the named ARM64 emulator app. `testDebugUnitTest` and `lintDebug` aliases select
the default flavor; tooling builds `assembleRealEngineDebug` explicitly.

Exact dependency versions are in [the version catalog](gradle/libs.versions.toml)
and [the partial tooling lock](../sources/toolchain-lock.json). Gradle 8.14.3,
AGP 8.10.1, JDK 17 and compile/target API 35 are retained. Application code is
GPL-3.0-or-later; Gradle wrapper files retain their Apache-2.0 notices and license.
AndroidX, Kotlin, kotlinx, OkHttp, JUnit and Turbine artifacts retain upstream
licenses in dependency metadata; full packaged notices/source offer is an M7 gate.

[API fixtures](app/src/test/fixtures/api/README.md) include synthetic source-derived edge cases and
normalized captures from a source-built pinned Mac engine with a disposable profile. MockWebServer
checks request contracts, not Android core integration. All torrent state remains
in-memory; no second torrent database exists. UI-3 connects `SyncRepository`
(`sync/maindata` full/incremental merge) to the transfer list only after the engine reports
RUNNING. With the engine build, the real core rendered an empty live list on the named AVD. Rows and transfers are untested. The `fakeEngineDebug` flavor
alone bundles synthetic transfer-list fixtures behind a **FIXTURE DATA — NO ENGINE** banner. Native integration follows [PLAN.md](../PLAN.md) M1–M3 and must reuse
the pinned genuine qBittorrent core.
