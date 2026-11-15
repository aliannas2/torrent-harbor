# Project instructions

The product downloads directly on Android. Keep a single repository for app, native integration, patches, and build tooling. Reuse the real qBittorrent core; a remote controller or libtorrent-only reimplementation does not satisfy the objective.

Read README.md, PLAN.md, docs/ARCHITECTURE.md, and sources/upstreams.json first. Distinguish repository setup, host builds, emulator checks, and real-phone evidence. Never label placeholders as a functioning engine or APK.

Pin dependencies by immutable commit and preserve licenses. Keep `.deps/`, build outputs, credentials, keystores, runtime configs, torrent histories, and downloaded content out of Git. Do not reuse fixed upstream signing keys or fixed WebUI passwords. Bind embedded control endpoints to loopback with authentication and retain CSRF/host-header protections. Keep TLS verification enabled.

Implement and verify one pinned ARM64 baseline before expanding engine versions or ABIs. Review source before executing third-party build tools. Do not change the user's desktop qBittorrent installation as part of this project. Device installation and downloads are separate implementation tasks, not bootstrap actions.
