# Torrent Harbor

**A free, open-source and ad-free torrent app for Android, powered by the real qBittorrent engine running on your phone.**

[Website](https://torrentharbor.org) · [Download the APK](https://torrentharbor.org/#download) · [Contributing](CONTRIBUTING.md) · [Roadmap](ROADMAP.md) · [Security](SECURITY.md)

Torrent Harbor runs the genuine qBittorrent 5.3.0 core and libtorrent 2.0 inside an Android app. It is not a remote control for a PC and not a reimplementation. Native Jetpack Compose screens talk to the engine over an authenticated, loopback-only connection.

- **No ads, no tracking:** no ad networks, analytics or crash-reporting SDKs, and no in-app purchases.
- **Secure by design:** the engine API listens on 127.0.0.1 only, with per-install credentials kept with the Android Keystore and qBittorrent's CSRF and Host-header protections. TLS verification always stays on.
- **Search across more than ten sources:** qBittorrent search plugins run on an embedded Python, with ranking, de-duplication, category routing and instant recent results.
- **Preview before adding:** a file tree with per-file priority and a choice of save location.
- **Background downloads:** a foreground service, an optional battery-restriction prompt, and transfers that resume after a restart.
- **Your files, one tap away:** Open folder and Open file on each transfer, Torrent Harbor in Android's Files app, and verified export to any folder.

Requires Android 11 or later on a 64-bit ARM phone. Current release: **1.1.0**.

Torrent Harbor is an independent project, not affiliated with or endorsed by the qBittorrent project. Download and share only content you have the right to.

## Contributing

Contributions are welcome. [CONTRIBUTING.md](CONTRIBUTING.md) explains how to build the app (UI work needs no native build), run the tests, add search providers and open a pull request. [ROADMAP.md](ROADMAP.md) lists what's next. Report security issues privately as described in [SECURITY.md](SECURITY.md).

The maintainer coordinates day-to-day work through parallel coding-agent sessions. That workflow is described in [docs/AGENT-WORKFLOW.md](docs/AGENT-WORKFLOW.md) and [docs/PROJECT-STATUS.md](docs/PROJECT-STATUS.md). Outside contributors don't need it.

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

- `android/`: Kotlin/Compose app, loopback API client, engine foreground service and JNI bridge.
- `native/`: qBittorrent/Qt JNI integration and Android patches.
- `docs/ARCHITECTURE.md`: local execution model and repository decision.
- `PLAN.md`: native implementation milestones, feature parity, Python/Lua plugin compatibility, default plugin pack, automatic tracker updates and acceptance checks.
- `docs/HOST-SETUP.md`: macOS tooling inventory, setup sequence and emulator/phone testing runbook.
- `sources/upstreams.json`: pinned source provenance.
- `scripts/`: source bootstrap, environment checks and explicit emulator development commands.

Read the detailed [implementation plan](PLAN.md) for milestones, dependency decisions, acceptance tests, customization scope, and release gates before implementation. M0/M1 source selection is recorded in [the port review](docs/PORT-REVIEW.md), with [target inventory](docs/TARGET-DEVICE.md), [JNI contract](docs/NATIVE-BRIDGE.md), and [feature ledger](docs/FEATURE-PARITY.md). The community port remains reference-only. The pinned core cross-builds for Android ARM64 and runs inside the APK. Official qBittorrent desktop source does not become Android-compatible simply by cross-compiling it.

## Licensing

New project code is GPL-3.0-or-later; see [LICENSE](LICENSE). Preserve the original licenses and notices of qBittorrent, libtorrent, Qt, and any reused Android-port code. See [docs/UPSTREAMS.md](docs/UPSTREAMS.md). This is an independent project, not an official qBittorrent Android release.
