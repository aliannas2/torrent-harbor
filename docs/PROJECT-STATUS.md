# Project status and dispatch

Coordinator snapshot, 2026-11-19. Last reviewed implementation HEAD `1ac7d23` on `main`. The coordinator maintains this page. Workers record their results in the implementation log. A dispatch becomes active when the owner gives its ID to a worker.

| Track | Accepted evidence | Next gate |
| --- | --- | --- |
| Native M0/M1 | Named API-35 ARM64 AVD, pinned qBittorrent 5.3.0, dependency lock, port review and JNI contract at `174fcc6`. | M2 clean Android ARM64 build with inspected libraries. |
| Android UI-0/1 | Compose shell, loopback Web API client, source-derived fixtures and 12 captures from an isolated macOS build. | UI-3 transfer list with labelled fixture data. |
| Android UI-2 | At `1589a97`, 117 JVM and two emulator instrumentation tests passed. Lint reported 0 errors and 11 warnings. Verified missing-library failure and service retry. | M3 must package JNI/Qt/core and demonstrate authenticated readiness and graceful shutdown. |
| Acceptance | At `1ac7d23`, the November 19 named-AVD run recorded 12 FAIL, 0 PASS. The Engine screen showed “engine not packaged”. Transfer, SAF checksum and endpoint probes could not execute. | Stage checks as their prerequisites land. The current e2e driver only audits the missing-engine path. |
| Phone and full release | No physical-phone qualification. Nine search-provider candidates recorded, zero qualified or packaged. | Phone transfer/background/storage, 16 KB, plugin, tracker and release gates remain open in PLAN.md. |

## Dispatch queue

1. **M2-inputs — ready, first dispatch.** Extend the existing source-only bootstrap to resolve the locked Git inputs for the first native build, including required recursive gitlinks. Verify provenance and refusal behavior in isolated directories. Refresh host inventory without installation. See the assignment below the worker prompt in [AGENT-KICKOFF.md](AGENT-KICKOFF.md).
2. **M2-build — pending M2-inputs review.** Use the inventory to scope the locked macOS host tools and NDK archive retrieval/verification, then separate host Qt and Android dependency/core builds. The coordinator may split these at an observed configure/build boundary. Close M2 only with a repeatable clean ARM64 build, commands and library inventory.
3. **UI-3 — ready independently, queued.** Build the fixture-backed transfer list. Owner can choose this if native work is blocked. Use the UI-3 assignment in the kickoff guide.
4. **M3 — pending M2.** Integrate the JNI contract, package the core and prove start, authenticated identity, stop and fresh-process restart on the named AVD. Then schedule transfer/storage/lifecycle work against individual acceptance prerequisites.

Current assignment issued here: none. No owner decision is needed to dispatch M2-inputs. Host tool installation is outside that assignment. Review the refreshed inventory before issuing the build task.

## Coordinator resume

Read this snapshot, then inspect `git status --short --branch`, `git worktree list` and `git log --oneline 1ac7d23..HEAD` (use the last reviewed implementation HEAD above on subsequent reviews; inspect named worker branches separately). Read only new handoffs in [IMPLEMENTATION-LOG.md](IMPLEMENTATION-LOG.md) and their diffs, changed contracts and cited evidence. Check staged and unstaged changes if a session stopped before commit. An ignored evidence file may exist only in the worker checkout. If unavailable, identify which claim relies on the committed summary.

Match each result to its assigned exit criteria. Record accepted, partial or blocked status here, update the reviewed revision and next assignment, and give the owner the next paste-ready prompt. A missing handoff means status is unknown until the checkout or worker report establishes it. Consult [ACCEPTANCE-LOG.md](ACCEPTANCE-LOG.md) for acceptance runs and [PLAN.md](../PLAN.md) for milestone definitions.
