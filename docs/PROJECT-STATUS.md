# Project status and dispatch

Coordinator snapshot, 2026-11-22. Last reviewed implementation HEAD `0094644` on `main`. The coordinator maintains this page. Workers record their results in the implementation log. A dispatch becomes active when the owner gives its ID to a worker.

| Track | Accepted evidence | Next gate |
| --- | --- | --- |
| Native M0/M1 | Named API-35 ARM64 AVD, pinned qBittorrent 5.3.0, dependency lock, port review and JNI contract at `174fcc6`. | M2 clean Android ARM64 build with inspected libraries. |
| M2-inputs | Accepted at `ac2d5c1`. Fresh retrieval report records eight fetches and one existing checkout. Repeat and offline reports cover all nine inputs, 159 required nested checkouts and eight locked license hashes. | Host tools accepted below. Target dependencies and engine compilation remain open. |
| M2-host-tools | Accepted at `4f44d98`. Project-local NDK r27c, CMake 3.30.5, Ninja 1.12.1 and Qt 6.10.0 host tools exercised. API-30 AArch64 compile/link smoke passed. | Build pinned Android target libraries. |
| M2-android-libs | Accepted at `d2b9c5f`. Three shared Android libraries pass inventory and the downstream consumer selects staged headers and libraries. | Cross-build Qt with linked OpenSSL. Runtime TLS remains open. |
| Android UI-0/1 | Compose shell, loopback Web API client, source-derived fixtures and 12 captures from an isolated macOS build. | UI-3 transfer list with labelled fixture data. |
| Android UI-2 | At `1589a97`, 117 JVM and two emulator instrumentation tests passed. Lint reported 0 errors and 11 warnings. Verified missing-library failure and service retry. | M3 must package JNI/Qt/core and demonstrate authenticated readiness and graceful shutdown. |
| UI-3 | Accepted for fixture-backed use through `0094644`. Selections and pending actions now track the observed torrent instance. Removal/re-add tests cover bulk and delete operations. | UI-4 add flow. Live engine integration remains open. |
| Acceptance | At `1ac7d23`, the November 19 named-AVD run recorded 12 FAIL, 0 PASS. The Engine screen showed “engine not packaged”. Transfer, SAF checksum and endpoint probes could not execute. | Stage checks as their prerequisites land. The current e2e driver only audits the missing-engine path. |
| Phone and full release | No physical-phone qualification. Nine search-provider candidates recorded, zero qualified or packaged. | Phone transfer/background/storage, 16 KB, plugin, tracker and release gates remain open in PLAN.md. |

Coordinator verification: offline Gradle unit-test and lint tasks passed. The JVM reports contain 136 tests with zero failures/errors. The worker’s saved named-AVD fixture results show nine instrumentation tests passed. Removal and re-add entirely between polls may be invisible in the engine API. Revisit this boundary during live integration.

## Dispatch queue

1. **M2-android-qt — in progress in the existing checkout.** Uncommitted scripts, tests and an Android Qt install tree are present. Await the worker’s commit, inventory, consumer link proof and handoff before reviewing the package. The Qt worker can finish on main and push its scoped commit.
2. **UI-4 — ready.** Implement confirmed torrent intake, staging, preview and validation in a separate worktree on `work/ui-4`. See [the worker prompt](AGENT-KICKOFF.md).
3. **Remaining M2.** Build libtorrent with its pinned inputs, then compile qBittorrent and reconcile the complete library inventory.
4. **M3 — pending M2.** Package the core and verify start, authenticated identity, graceful stop and fresh-process restart on the named AVD.

## Coordinator resume

Read this snapshot, then inspect `git status --short --branch`, `git worktree list` and `git log --oneline 0094644..HEAD` (use the last reviewed implementation HEAD above on subsequent reviews; inspect named worker branches separately). Read only new handoffs in [IMPLEMENTATION-LOG.md](IMPLEMENTATION-LOG.md) and their diffs, changed contracts and cited evidence. Check staged and unstaged changes if a session stopped before commit. An ignored evidence file may exist only in the worker checkout. If unavailable, identify which claim relies on the committed summary.

Match each result to its assigned exit criteria. Record accepted, partial or blocked status here, update the reviewed revision and next assignment, and give the owner the next paste-ready prompt. A missing handoff means status is unknown until the checkout or worker report establishes it. Consult [ACCEPTANCE-LOG.md](ACCEPTANCE-LOG.md) for acceptance runs and [PLAN.md](../PLAN.md) for milestone definitions.
