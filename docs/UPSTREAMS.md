# Upstream sources

- [Official qBittorrent](https://github.com/qbittorrent/qBittorrent): required engine application source, baseline `release-5.3.0`. Read its COPYING and file-level notices.
- [libtorrent](https://github.com/arvidn/libtorrent): qBittorrent's underlying BitTorrent engine. Its exact compatible revision remains a build-baseline decision.
- [Qt](https://code.qt.io/qt/qtbase.git): runtime dependency; select a compatible version and review module licenses when packaging.
- [Community Android port](https://github.com/Yizhou147/qbittorrent-android): reference-only at the pinned revision. Its repository declares GPL-3.0; retain attribution if importing any code. Its upstream claims have not been independently validated on this project's target phone.

`sources/upstreams.json` holds immutable source commits. Fetching a reference does not adopt its binaries, workflows, signing keys, or runtime defaults. No build scripts from dependencies run during bootstrap. Preserve original source provenance and notices if importing patches. Track selected libtorrent/Qt and other native dependencies before creating a reproducible-build claim.
