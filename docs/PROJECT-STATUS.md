# Project status and dispatch

Coordinator snapshot, 2026-11-22. Last reviewed implementation HEAD `f883c89` on `main`. The coordinator maintains this page. Workers record their results in the implementation log. A dispatch becomes active when the owner gives its ID to a worker.

| Track | Accepted evidence | Next gate |
| --- | --- | --- |
| Native M0/M1 | Named API-35 ARM64 AVD, pinned qBittorrent 5.3.0, dependency lock, port review and JNI contract at `174fcc6`. | M2 clean Android ARM64 build with inspected libraries. |
| M2-inputs | Accepted at `ac2d5c1`. Fresh retrieval report records eight fetches and one existing checkout. Repeat and offline reports cover all nine inputs, 159 required nested checkouts and eight locked license hashes. | Host tools accepted below. Target dependencies and engine compilation remain open. |
| M2-host-tools | Accepted at `4f44d98`. Project-local NDK r27c, CMake 3.30.5, Ninja 1.12.1 and Qt 6.10.0 host tools exercised. API-30 AArch64 compile/link smoke passed. | Build pinned Android target libraries. |
| M2-android-libs | Accepted at `d2b9c5f`. Three shared Android libraries pass inventory and the downstream consumer selects staged headers and libraries. | Cross-build Qt with linked OpenSSL. Runtime TLS remains open. |
| M2-android-qt | Accepted at `f5cd414`. Target Qt 6.10.0 Core, Network, Sql, Xml, CorePrivate headers and four plugins verified for ARM64/API 30. | Build libtorrent. Android plugin loading and TLS trust remain runtime gates. |
| M2-android-libtorrent | Accepted at `06410a6`. Shared libtorrent 2.0.14 for API 30 / ARM64 links the staged OpenSSL and uses pinned Boost 1.88.0. Inventory, downstream link and pristine-source checks passed. | Compile and link qBittorrent itself. |
| Android UI-0/1 | Compose shell, loopback Web API client, source-derived fixtures and 12 captures from an isolated macOS build. | UI-3 transfer list with labelled fixture data. |
| Android UI-2 | At `1589a97`, 117 JVM and two emulator instrumentation tests passed. Lint reported 0 errors and 11 warnings. Verified missing-library failure and service retry. | M3 must package JNI/Qt/core and demonstrate authenticated readiness and graceful shutdown. |
| UI-3 | Accepted for fixture-backed use through `0094644`. Selections and pending actions now track the observed torrent instance. Removal/re-add tests cover bulk and delete operations. | UI-4 add flow. Live engine integration remains open. |
| UI-4 | Accepted through `f27fc9d` and merged at `f883c89`. Stale add/staging results leave replacement inputs pending. JVM/lint and the worker’s labelled fixture and default-intent evidence cover the assigned flow. | UI-5 details. Real adds and API errors still need engine integration. |
| Acceptance | At `1ac7d23`, the November 19 named-AVD run recorded 12 FAIL, 0 PASS. The Engine screen showed “engine not packaged”. Transfer, SAF checksum and endpoint probes could not execute. | Stage checks as their prerequisites land. The current e2e driver only audits the missing-engine path. |
| Phone and full release | No physical-phone qualification. Nine search-provider candidates recorded, zero qualified or packaged. | Phone transfer/background/storage, 16 KB, plugin, tracker and release gates remain open in PLAN.md. |

Coordinator reran libtorrent inventory, consumer link and source checks and the 63-test Python suite. The UI branch's 172 JVM tests passed and lint succeeded. Saved named-AVD evidence records 19 instrumentation tests and five default-flavor add-intent cases. The overlapping-input regressions are fixture JVM tests. Keep the native prefixes at their existing paths, use RelWithDebInfo for qBittorrent to match the libtorrent ABI, and retain the verified deprecated-functions=OFF setting. Android TLS trust remains a runtime gate.

## Dispatch queue

1. **M2-android-qbittorrent — next native assignment.** Build the genuine pinned core against the staged inputs and verify the complete ARM64 link. Use the main checkout containing the native prefixes. [Worker prompts](AGENT-KICKOFF.md)
2. **UI-5 — independently ready.** Build and fixture-test General, Files, Trackers and Peers in a separate worktree on `work/ui-5`. Connect UI-4 success to Details when the added hash appears. One worker per assignment.
3. **M3 — pending M2.** Package the core and verify startup, authenticated identity, graceful stop and fresh-process restart on the named AVD.

The owner reports an active Claude Code session. Its assignment and branch are unconfirmed. Check its existing receipt or ask it for assignment, branch and current change before dispatching overlapping work.

## Coordinator resume

Read this snapshot, then inspect `git status --short --branch`, `git worktree list` and `git log --oneline f883c89..HEAD` (use the last reviewed implementation HEAD above on subsequent reviews; inspect named worker branches separately). Read only new handoffs in [IMPLEMENTATION-LOG.md](IMPLEMENTATION-LOG.md) and their diffs, changed contracts and cited evidence. Check staged and unstaged changes if a session stopped before commit. An ignored evidence file may exist only in the worker checkout. If unavailable, identify which claim relies on the committed summary.

Match each result to its assigned exit criteria. Record accepted, partial or blocked status here, update the reviewed revision and next assignment, and give the owner the next paste-ready prompt. A missing handoff means status is unknown until the checkout or worker report establishes it. Consult [ACCEPTANCE-LOG.md](ACCEPTANCE-LOG.md) for acceptance runs and [PLAN.md](../PLAN.md) for milestone definitions.
