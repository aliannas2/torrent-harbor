# Project status and dispatch

Coordinator snapshot, 2026-11-22. Last reviewed implementation HEAD `56084be` on `main`. The coordinator maintains this page. Workers record their results in the implementation log. A dispatch becomes active when the owner gives its ID to a worker.

| Track | Accepted evidence | Next gate |
| --- | --- | --- |
| Native M0/M1 | Named API-35 ARM64 AVD, pinned qBittorrent 5.3.0, dependency lock, port review and JNI contract at `174fcc6`. | M2 clean Android ARM64 build with inspected libraries. |
| M2-inputs | Accepted at `ac2d5c1`. Fresh retrieval report records eight fetches and one existing checkout. Repeat and offline reports cover all nine inputs, 159 required nested checkouts and eight locked license hashes. | Verify and exercise the locked host tools and NDK. Android compilation remains open. |
| M2-host-tools | Partial at `56084be`. Verified NDK r27c, source-built CMake 3.30.5 and Ninja 1.12.1. The smoke library and executable are API-30 AArch64 ELF with 16 KiB LOAD alignment. | Build and exercise pinned Qt 6.10 host tools. Runtime and engine compilation remain open. |
| Android UI-0/1 | Compose shell, loopback Web API client, source-derived fixtures and 12 captures from an isolated macOS build. | UI-3 transfer list with labelled fixture data. |
| Android UI-2 | At `1589a97`, 117 JVM and two emulator instrumentation tests passed. Lint reported 0 errors and 11 warnings. Verified missing-library failure and service retry. | M3 must package JNI/Qt/core and demonstrate authenticated readiness and graceful shutdown. |
| Acceptance | At `1ac7d23`, the November 19 named-AVD run recorded 12 FAIL, 0 PASS. The Engine screen showed “engine not packaged”. Transfer, SAF checksum and endpoint probes could not execute. | Stage checks as their prerequisites land. The current e2e driver only audits the missing-engine path. |
| Phone and full release | No physical-phone qualification. Nine search-provider candidates recorded, zero qualified or packaged. | Phone transfer/background/storage, 16 KB, plugin, tracker and release gates remain open in PLAN.md. |

Coordinator review on 2026-11-22 verified the NDK revision, archive digest, host tool versions and hashes of both smoke artifacts against the local evidence. All 29 Python tests passed. The original Qt configure log and a fresh xcrun probe confirm that the selected Command Line Tools lack xcodebuild. The four Qt tools and resource compression checks remain unverified.

## Dispatch queue

1. **UI-3 — next dispatch.** Implement the transfer list and incremental sync against labelled fixtures. UI-1 and UI-2 satisfy its prerequisites. Use the [UI-3 worker prompt](AGENT-KICKOFF.md).
2. **M2-host-tools — Qt portion on hold.** Resume when the owner makes full Xcode available or authorizes a reviewed CLT-only build-tree patch. Before the tool exercise, correct the version probes in `scripts/host_tools.py`: the pinned lrelease and lupdate parsers expect `-version`. Record passing tool and compression checks before closing this package.
3. **M2 Android engine build — pending host tools.** Cross-build target dependencies and qBittorrent from clean writable trees, preserving required nested sources and rechecking exclusions at configure time. Close M2 with repeatable clean ARM64 compilation and a library inventory.
4. **M3 — pending M2.** Package the core and verify start, authenticated identity, graceful stop and fresh-process restart on the named AVD.

The owner chose to stop the Qt attempt. UI-3 can proceed independently. Dispatch one worker in the shared checkout.

## Coordinator resume

Read this snapshot, then inspect `git status --short --branch`, `git worktree list` and `git log --oneline 56084be..HEAD` (use the last reviewed implementation HEAD above on subsequent reviews; inspect named worker branches separately). Read only new handoffs in [IMPLEMENTATION-LOG.md](IMPLEMENTATION-LOG.md) and their diffs, changed contracts and cited evidence. Check staged and unstaged changes if a session stopped before commit. An ignored evidence file may exist only in the worker checkout. If unavailable, identify which claim relies on the committed summary.

Match each result to its assigned exit criteria. Record accepted, partial or blocked status here, update the reviewed revision and next assignment, and give the owner the next paste-ready prompt. A missing handoff means status is unknown until the checkout or worker report establishes it. Consult [ACCEPTANCE-LOG.md](ACCEPTANCE-LOG.md) for acceptance runs and [PLAN.md](../PLAN.md) for milestone definitions.
