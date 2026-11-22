# Project status and dispatch

Coordinator snapshot, 2026-11-22. Last reviewed implementation HEAD `0d844a5` on `main` (UI-5 merge). The coordinator maintains this page. Workers record their results in the implementation log. A dispatch becomes active when the owner gives its ID to a worker.

| Track | Accepted evidence | Next gate |
| --- | --- | --- |
| Native M0/M1 | Named API-35 ARM64 AVD, pinned qBittorrent 5.3.0, dependency lock, port review and JNI contract at `174fcc6`. | M2 clean Android ARM64 build with inspected libraries. |
| M2-inputs | Accepted at `ac2d5c1`. Fresh retrieval report records eight fetches and one existing checkout. Repeat and offline reports cover all nine inputs, 159 required nested checkouts and eight locked license hashes. | Host tools accepted below. Target dependencies and engine compilation remain open. |
| M2-host-tools | Accepted at `4f44d98`. Project-local NDK r27c, CMake 3.30.5, Ninja 1.12.1 and Qt 6.10.0 host tools exercised. API-30 AArch64 compile/link smoke passed. | Build pinned Android target libraries. |
| M2-android-libs | Accepted at `d2b9c5f`. Three shared Android libraries pass inventory and the downstream consumer selects staged headers and libraries. | Cross-build Qt with linked OpenSSL. Runtime TLS remains open. |
| M2-android-qt | Accepted at `f5cd414`. Target Qt 6.10.0 Core, Network, Sql, Xml, CorePrivate headers and four plugins verified for ARM64/API 30. | Build libtorrent. Android plugin loading and TLS trust remain runtime gates. |
| M2-android-libtorrent | Accepted at `06410a6`. Shared libtorrent 2.0.14 for API 30 / ARM64 links the staged OpenSSL and uses pinned Boost 1.88.0. Inventory, downstream link and pristine-source checks passed. | Compile and link qBittorrent itself. |
| M2-android-qbittorrent | Accepted at `d15d7ce`. Unmodified pinned qBittorrent 5.3.0 compiled and linked as an Android ARM64/API-30 PIE with WebUI and plugins enabled. | M3 JNI integration, APK packaging and authenticated startup on the named emulator. |
| Android UI-0/1 | Compose shell, loopback Web API client, source-derived fixtures and 12 captures from an isolated macOS build. | UI-3 transfer list with labelled fixture data. |
| Android UI-2 | At `1589a97`, 117 JVM and two emulator instrumentation tests passed. Lint reported 0 errors and 11 warnings. Verified missing-library failure and service retry. | M3 must package JNI/Qt/core and demonstrate authenticated readiness and graceful shutdown. |
| UI-3 | Accepted for fixture-backed use through `0094644`. Selections and pending actions now track the observed torrent instance. Removal/re-add tests cover bulk and delete operations. | UI-4 add flow. Live engine integration remains open. |
| UI-4 | Accepted through `f27fc9d` and merged at `f883c89`. Stale add/staging results leave replacement inputs pending. JVM/lint and the worker’s labelled fixture and default-intent evidence cover the assigned flow. | UI-5 details. Real adds and API errors still need engine integration. |
| UI-5 | Accepted for fixture-backed Details through `d4853d9`, merged at `0d844a5`. Numeric edits preserve the observed share policy, and retry and post-action reads follow the visible tab lifecycle. Coordinator checked the 199 passing JVM results, the 25-test fixture instrumentation report and the successful offline Gradle test/lint invocation. | Live policy and Details round trips await M3. Completed-file export belongs to UI-7. |
| Acceptance | At `1ac7d23`, the November 19 named-AVD run recorded 12 FAIL, 0 PASS. The Engine screen showed “engine not packaged”. Transfer, SAF checksum and endpoint probes could not execute. | Stage checks as their prerequisites land. The current e2e driver only audits the missing-engine path. |
| Phone and full release | No physical-phone qualification. Nine search-provider candidates recorded, zero qualified or packaged. | Phone transfer/background/storage, 16 KB, plugin, tracker and release gates remain open in PLAN.md. |

M2 compile/link gate complete. Two clean worker builds and the currently inspected binary have the same SHA-256 (`d9f8428865908df2fcd2ec861ecbd0ac3ad39d8aad59a9993194ae05cd1b1800`). Coordinator reran inventory, resources, dependency closure and source verification, tightened resource-path and linker failure handling, and checked a missing-resource negative case. The UI-5 worker’s default APK reported “engine not packaged”. M3 is testing a separate build. Device TLS, plugin loading, service lifecycle and transfers remain unverified.

## Dispatch queue

1. **M3-engine-start — in progress in the Claude Code checkout on main.** Gradle, service, Qt runtime, JNI and build-script changes are visible locally. Startup acceptance awaits the worker handoff. The UI-5 worker last installed the fixture APK. Verify the native worker’s own APK before recording startup evidence. Adapt the genuine core to the JNI contract and verify packaged startup, authenticated identity, graceful stop and fresh-process restart on the named emulator. See [worker prompts](AGENT-KICKOFF.md).
2. **UI-6-settings — ready for Opus on work/ui-6-settings from origin/main.** Implement the engine-backed Settings groups for speed/schedule, queue/share limits and privacy. This package can run independently of M3. The remaining UI-6 work includes app/service settings, network policy, storage, Advanced WebView, Log and About. See [worker prompt](AGENT-KICKOFF.md#ui-6-settings).
3. Review M3 evidence against PLAN.md after handoff, including remaining device/page-size gates. M4 lifecycle, network and storage qualification follows.

## Coordinator resume

Read this snapshot, then inspect `git status --short --branch`, `git worktree list` and `git log --oneline 0d844a5..HEAD` (use the last reviewed implementation HEAD above on subsequent reviews; inspect named worker branches separately). Read only new handoffs in [IMPLEMENTATION-LOG.md](IMPLEMENTATION-LOG.md) and their diffs, changed contracts and cited evidence. Check staged and unstaged changes if a session stopped before commit. An ignored evidence file may exist only in the worker checkout. If unavailable, identify which claim relies on the committed summary.

Match each result to its assigned exit criteria. Record accepted, partial or blocked status here, update the reviewed revision and next assignment, and give the owner the next paste-ready prompt. A missing handoff means status is unknown until the checkout or worker report establishes it. Consult [ACCEPTANCE-LOG.md](ACCEPTANCE-LOG.md) for acceptance runs and [PLAN.md](../PLAN.md) for milestone definitions.
