# qBittorrent Android Custom

Personal project for an Android app that downloads and seeds directly on the phone, reusing qBittorrent's core and its libtorrent engine.

Status: repository and source bootstrap only. No APK, Android service, or working Android build has been implemented or validated yet.

## One repository

Keep the Android shell, engine integration, customization, build tooling, and documentation together. Upstream source checkouts are pinned dependencies in ignored `.deps/`; they are not separate product repositories or Git submodules. Do not build a replacement BitTorrent engine.

## Start

```sh
python3 scripts/doctor.py
python3 scripts/fetch_upstream.py qbittorrent
# Optional: fetch the community Android port for source review.
python3 scripts/fetch_upstream.py android-port-reference
```

`fetch_upstream.py` downloads source only and verifies its exact commit; it never runs upstream build scripts or installs APKs. Existing checkouts must be clean and already match the pin. A normal clone of this repository does not include upstream source or native binaries; run the bootstrap command after cloning.

## Layout

- `android/`: future Android application and foreground-service lifecycle.
- `native/`: qBittorrent/Qt JNI integration and Android patches.
- `docs/ARCHITECTURE.md`: local execution model and repository decision.
- `PLAN.md`: implementation milestones and acceptance checks.
- `sources/upstreams.json`: pinned source provenance.
- `scripts/`: source bootstrap and read-only environment checks.

Read the detailed [implementation plan](PLAN.md) for milestones, dependency decisions, acceptance tests, customization scope, and release gates before implementation. The community port is a reference candidate, not the selected or verified runtime. Official qBittorrent desktop source does not become Android-compatible simply by cross-compiling it.

## Licensing

New project code is GPL-3.0-or-later; see [LICENSE](LICENSE). Preserve the original licenses and notices of qBittorrent, libtorrent, Qt, and any reused Android-port code. See [docs/UPSTREAMS.md](docs/UPSTREAMS.md). This is an independent personal project, not an official qBittorrent Android release.
