# Project status and dispatch

Coordinator snapshot, 2026-11-22. Last reviewed implementation HEAD `f5cd414` on `main`. The coordinator maintains this page. Workers record their results in the implementation log. A dispatch becomes active when the owner gives its ID to a worker.

| Track | Accepted evidence | Next gate |
| --- | --- | --- |
| Native M0/M1 | Named API-35 ARM64 AVD, pinned qBittorrent 5.3.0, dependency lock, port review and JNI contract at `174fcc6`. | M2 clean Android ARM64 build with inspected libraries. |
| M2-inputs | Accepted at `ac2d5c1`. Fresh retrieval report records eight fetches and one existing checkout. Repeat and offline reports cover all nine inputs, 159 required nested checkouts and eight locked license hashes. | Host tools accepted below. Target dependencies and engine compilation remain open. |
| M2-host-tools | Accepted at `4f44d98`. Project-local NDK r27c, CMake 3.30.5, Ninja 1.12.1 and Qt 6.10.0 host tools exercised. API-30 AArch64 compile/link smoke passed. | Build pinned Android target libraries. |
| M2-android-libs | Accepted at `d2b9c5f`. Three shared Android libraries pass inventory and the downstream consumer selects staged headers and libraries. | Cross-build Qt with linked OpenSSL. Runtime TLS remains open. |
| M2-android-qt | Accepted at `f5cd414`. Target Qt 6.10.0 Core, Network, Sql, Xml, CorePrivate headers and four plugins verified for ARM64/API 30. | Build libtorrent. Android plugin loading and TLS trust remain runtime gates. |
| Android UI-0/1 | Compose shell, loopback Web API client, source-derived fixtures and 12 captures from an isolated macOS build. | UI-3 transfer list with labelled fixture data. |
| Android UI-2 | At `1589a97`, 117 JVM and two emulator instrumentation tests passed. Lint reported 0 errors and 11 warnings. Verified missing-library failure and service retry. | M3 must package JNI/Qt/core and demonstrate authenticated readiness and graceful shutdown. |
| UI-3 | Accepted for fixture-backed use through `0094644`. Selections and pending actions now track the observed torrent instance. Removal/re-add tests cover bulk and delete operations. | UI-4 add flow. Live engine integration remains open. |
| UI-4 | Reviewed `f23c94f` on `origin/work/ui-4`. Standard Gradle checks passed (169 JVM tests). Worker evidence shows 19 fixture instrumentation tests and five default-flavor intent cases. Two additional coordinator tests failed when a second input arrived during staging or submission. | Correct overlapping input handling before merge and UI-5. |
| Acceptance | At `1ac7d23`, the November 19 named-AVD run recorded 12 FAIL, 0 PASS. The Engine screen showed “engine not packaged”. Transfer, SAF checksum and endpoint probes could not execute. | Stage checks as their prerequisites land. The current e2e driver only audits the missing-engine path. |
| Phone and full release | No physical-phone qualification. Nine search-provider candidates recorded, zero qualified or packaged. | Phone transfer/background/storage, 16 KB, plugin, tracker and release gates remain open in PLAN.md. |

Coordinator verified the Qt inventory, downstream consumer link and pristine-source check against the current build artifacts. All 47 Python tests passed. The worker recorded matching hashes for eight ELF files across three clean builds. Keep the installed Qt prefix at its build location because its CMake metadata contains absolute paths.

## Dispatch queue

1. **M2-android-libtorrent — in progress on main.** Uncommitted native work is visible; a completed handoff is pending. Build shared libtorrent 2.0.14 for Android using pinned Boost 1.88.0 and the staged OpenSSL. See [worker prompts](AGENT-KICKOFF.md).
2. **UI-4-input-replacement — next UI assignment.** Continue on `work/ui-4`. A late submit response clears the current input, and replacing an in-flight file import with valid text can leave staging true. Reproduced both with isolated ViewModel tests. The two-test run is recorded under `build/tooling/coordinator-ui4-replacements.log` in the UI worktree. See the worker prompt for exit checks.
3. **Remaining M2.** Compile the pinned qBittorrent core against the accepted target dependencies and reconcile the full library inventory.
4. **M3 — pending M2.** Package the core and verify start, authenticated identity, graceful stop and fresh-process restart on the named AVD.

## Coordinator resume

Read this snapshot, then inspect `git status --short --branch`, `git worktree list` and `git log --oneline f5cd414..HEAD` (use the last reviewed implementation HEAD above on subsequent reviews; inspect named worker branches separately). Read only new handoffs in [IMPLEMENTATION-LOG.md](IMPLEMENTATION-LOG.md) and their diffs, changed contracts and cited evidence. Check staged and unstaged changes if a session stopped before commit. An ignored evidence file may exist only in the worker checkout. If unavailable, identify which claim relies on the committed summary.

Match each result to its assigned exit criteria. Record accepted, partial or blocked status here, update the reviewed revision and next assignment, and give the owner the next paste-ready prompt. A missing handoff means status is unknown until the checkout or worker report establishes it. Consult [ACCEPTANCE-LOG.md](ACCEPTANCE-LOG.md) for acceptance runs and [PLAN.md](../PLAN.md) for milestone definitions.
