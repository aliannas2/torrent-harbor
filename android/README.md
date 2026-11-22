# Android UI foundation

Kotlin/Compose single-activity application and an authenticated loopback-only OkHttp
API client. The default `realEngineDebug` variant has application ID
`org.qbittorrent.android.debug` and opens **FAILED — engine not packaged**.
No qBittorrent JNI bridge, core library, service, WebView or working torrent engine is packaged. Compose and DataStore native helper libraries are restricted to ARM64.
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
RUNNING; that live path is untested because no engine is packaged. The `fakeEngineDebug` flavor
alone bundles synthetic transfer-list fixtures behind a **FIXTURE DATA — NO ENGINE** banner. Native integration follows [PLAN.md](../PLAN.md) M1–M3 and must reuse
the pinned genuine qBittorrent core.
