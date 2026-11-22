# Android patch series

No patches have been imported. Record origin, license, supported upstream commit, and rationale alongside each reviewed patch. Fail on patch rejects or upstream version mismatches.

The M1 disposition of every 5.3.0 reference patch and the proposed implementation
series is in [PORT-REVIEW.md](../../docs/PORT-REVIEW.md). All five individual
textual applicability checks passed; no patch is imported or applied yet.

M2-android-qbittorrent (2026-11-22): the pinned qBittorrent 5.3.0 compiles and links for
arm64-v8a / API 30 without any patch (see native/README.md “Android qBittorrent core”). The first
expected patch is the M3 shared-library/bridge adaptation of `qbt_app`.
