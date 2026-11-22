# qBittorrent Android Custom

Personal project for an Android app that downloads and seeds directly on the phone, reusing qBittorrent's core and its libtorrent engine.

Status: Kotlin/Compose **UI foundation**, source-verified API client and isolated engine-service skeleton are implemented for emulator development. The default app opens the Engine screen with `FAILED` and reason `engine not packaged`. It has no torrent engine or download capability. Native qBittorrent integration remains pending. See [implementation evidence](docs/IMPLEMENTATION-LOG.md); API fixtures include source-derived edge cases and captures from an isolated pinned-source Mac build.

For the current assignment, open [project status](docs/PROJECT-STATUS.md). The [Copilot session guide](docs/AGENT-KICKOFF.md) contains paste-ready prompts and the worker handoff.

## One repository

Keep the Android shell, engine integration, customization, build tooling, and documentation together. Upstream source checkouts are pinned dependencies in ignored `.deps/`; they are not separate product repositories or Git submodules. Do not build a replacement BitTorrent engine.

## Start

For the emulator test app and agent-friendly diagnostics, see [docs/TOOLING.md](docs/TOOLING.md):

```sh
./scripts/dev.sh doctor
./scripts/dev.sh run
./scripts/dev.sh smoke
./scripts/dev.sh diagnose
```

`run` boots/reuses only the dedicated ARM64 emulator, builds and lints the POC, installs its debug APK and verifies the visible activity. It never installs on a phone. `smoke` checks three cold launches, the storage self-check and background/return. JSON diagnostics and screenshots remain under ignored `build/tooling/`.

Source bootstrap is independent:

```sh
python3 scripts/doctor.py
python3 scripts/fetch_upstream.py qbittorrent
# Optional: fetch the community Android port for source review.
python3 scripts/fetch_upstream.py android-port-reference
```

`fetch_upstream.py` downloads source only and verifies its exact commit; it never runs upstream build scripts or installs APKs. Existing checkouts must be clean and already match the pin. `python3 scripts/fetch_upstream.py m2-native` fetches/verifies the locked native Git inputs and their required nested gitlinks; see [native/README.md](native/README.md). A normal clone of this repository does not include upstream source or native binaries; run the bootstrap command after cloning.

## Layout

Interface design and the UI-to-engine contract are in [docs/UI-PLAN.md](docs/UI-PLAN.md).

- `android/`: Kotlin/Compose UI foundation, loopback API client and service/IPC skeleton; native engine integration pending.
- `native/`: qBittorrent/Qt JNI integration and Android patches.
- `docs/ARCHITECTURE.md`: local execution model and repository decision.
- `PLAN.md`: native implementation milestones, feature parity, Python/Lua plugin compatibility, default plugin pack, automatic tracker updates and acceptance checks.
- `docs/HOST-SETUP.md`: macOS tooling inventory, setup sequence and emulator/phone testing runbook.
- `sources/upstreams.json`: pinned source provenance.
- `scripts/`: source bootstrap, environment checks and explicit emulator development commands.

Read the detailed [implementation plan](PLAN.md) for milestones, dependency decisions, acceptance tests, customization scope, and release gates before implementation. M0/M1 source selection is recorded in [the port review](docs/PORT-REVIEW.md), with [target inventory](docs/TARGET-DEVICE.md), [JNI contract](docs/NATIVE-BRIDGE.md), and [feature ledger](docs/FEATURE-PARITY.md). The community port remains reference-only. The pinned core now cross-builds for Android ARM64. APK integration and runtime verification are pending. Official qBittorrent desktop source does not become Android-compatible simply by cross-compiling it.

## Licensing

New project code is GPL-3.0-or-later; see [LICENSE](LICENSE). Preserve the original licenses and notices of qBittorrent, libtorrent, Qt, and any reused Android-port code. See [docs/UPSTREAMS.md](docs/UPSTREAMS.md). This is an independent personal project, not an official qBittorrent Android release.
