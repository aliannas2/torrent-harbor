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
