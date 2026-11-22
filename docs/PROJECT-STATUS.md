# Project status and dispatch

Coordinator snapshot, 2026-11-22. Last reviewed implementation HEAD `ac2d5c1` on `main`. The coordinator maintains this page. Workers record their results in the implementation log. A dispatch becomes active when the owner gives its ID to a worker.

| Track | Accepted evidence | Next gate |
| --- | --- | --- |
| Native M0/M1 | Named API-35 ARM64 AVD, pinned qBittorrent 5.3.0, dependency lock, port review and JNI contract at `174fcc6`. | M2 clean Android ARM64 build with inspected libraries. |
| M2-inputs | Accepted at `ac2d5c1`. Fresh retrieval report records eight fetches and one existing checkout. Repeat and offline reports cover all nine inputs, 159 required nested checkouts and eight locked license hashes. | Verify and exercise the locked host tools and NDK. Android compilation remains open. |
| Android UI-0/1 | Compose shell, loopback Web API client, source-derived fixtures and 12 captures from an isolated macOS build. | UI-3 transfer list with labelled fixture data. |
| Android UI-2 | At `1589a97`, 117 JVM and two emulator instrumentation tests passed. Lint reported 0 errors and 11 warnings. Verified missing-library failure and service retry. | M3 must package JNI/Qt/core and demonstrate authenticated readiness and graceful shutdown. |
| Acceptance | At `1ac7d23`, the November 19 named-AVD run recorded 12 FAIL, 0 PASS. The Engine screen showed “engine not packaged”. Transfer, SAF checksum and endpoint probes could not execute. | Stage checks as their prerequisites land. The current e2e driver only audits the missing-engine path. |
| Phone and full release | No physical-phone qualification. Nine search-provider candidates recorded, zero qualified or packaged. | Phone transfer/background/storage, 16 KB, plugin, tracker and release gates remain open in PLAN.md. |

Coordinator recheck on 2026-11-22: `python3 -B -m unittest discover -s tests` passed all 26 tests. `python3 -B scripts/fetch_upstream.py m2-native --verify-only` exited 0 on the current checkout.

## Dispatch queue

1. **M2-host-tools — next dispatch.** Verify the locked NDK archive and build the pinned macOS CMake, Ninja and Qt host tools into a project-local prefix. Exercise the resulting tools. See [the worker assignment](AGENT-KICKOFF.md).
2. **M2 Android build — pending host tools.** Cross-build target dependencies and qBittorrent from clean writable trees, preserving required nested sources and rechecking exclusions at configure time. Close M2 with repeatable clean ARM64 compilation and a library inventory.
3. **UI-3 — ready independently, queued.** Build the fixture-backed transfer list. Owner can choose this if native work is blocked. Use the UI-3 assignment in the kickoff guide.
4. **M3 — pending M2.** Integrate the JNI contract, package the core and prove start, authenticated identity, stop and fresh-process restart on the named AVD. Then schedule transfer/storage/lifecycle work against individual acceptance prerequisites.

Dispatch M2-host-tools by passing its prompt to Opus. The worker inventory found the NDK absent and fixture-host CMake, Ninja and Qt at different versions. The ignored Gradle cache in the reference checkout is outside the build inputs. Leave it in place. No cleanup decision blocks this assignment.

## Coordinator resume

Read this snapshot, then inspect `git status --short --branch`, `git worktree list` and `git log --oneline ac2d5c1..HEAD` (use the last reviewed implementation HEAD above on subsequent reviews; inspect named worker branches separately). Read only new handoffs in [IMPLEMENTATION-LOG.md](IMPLEMENTATION-LOG.md) and their diffs, changed contracts and cited evidence. Check staged and unstaged changes if a session stopped before commit. An ignored evidence file may exist only in the worker checkout. If unavailable, identify which claim relies on the committed summary.

Match each result to its assigned exit criteria. Record accepted, partial or blocked status here, update the reviewed revision and next assignment, and give the owner the next paste-ready prompt. A missing handoff means status is unknown until the checkout or worker report establishes it. Consult [ACCEPTANCE-LOG.md](ACCEPTANCE-LOG.md) for acceptance runs and [PLAN.md](../PLAN.md) for milestone definitions.
