# Android patch series

Record origin, license, supported upstream commit, and rationale alongside each reviewed patch. Fail on patch rejects or upstream version mismatches.

The M1 disposition of every 5.3.0 reference patch and the proposed implementation
series is in [PORT-REVIEW.md](../../docs/PORT-REVIEW.md). All five individual
textual applicability checks passed; no patch is imported or applied yet.

M2-android-qbittorrent (2026-11-22): the pinned qBittorrent 5.3.0 compiles and links for
arm64-v8a / API 30 without any patch (see native/README.md “Android qBittorrent core”). The first
expected patch is the M3 shared-library/bridge adaptation of `qbt_app`.

M3-engine-start (2026-11-22) imports the first patch:
[qbittorrent/0001-android-engine-library.patch](qbittorrent/0001-android-engine-library.patch).
Its origin is this project, and its license is GPL-2.0-or-later like the files it modifies. It
applies to the pinned commit 9213075d. Under the `QBT_ANDROID_ENGINE` option it makes these
changes:

- builds `qbt_app` as a shared library;
- renames `main` to `qbtAndroidMain`;
- adds three hook calls into the bridge (application created, prepare WebUI, WebUI started) in
  place of the stock temporary-password branch.

Without the option, the build is the unmodified upstream build. `scripts/android_engine.py`
applies the series to an exported copy with `git apply`. It sets `GIT_CEILING_DIRECTORIES`,
because inside this repository git otherwise skips the paths silently. It fails on any reject,
on "Skipped patch", and on any missing marker.
