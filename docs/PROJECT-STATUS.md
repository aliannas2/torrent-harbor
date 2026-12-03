# Project status and dispatch

Coordinator snapshot, 2026-12-01. Last reviewed implementation HEAD `1e5cc90` on `main` (search preview error handling). Repository renamed to `aliannas2/torrent-harbor`. The coordinator maintains this page. From December 1, workers write per-package handoffs under `docs/handoffs/` ([workflow](AGENT-WORKFLOW.md)). A dispatch becomes active when the owner gives its ID to a worker.

| Track | Accepted evidence | Next gate |
| --- | --- | --- |
| Native M0/M1 | Named API-35 ARM64 AVD, pinned qBittorrent 5.3.0, dependency lock, port review and JNI contract at `174fcc6`. | M2 clean Android ARM64 build with inspected libraries. |
| M2-inputs | Accepted at `ac2d5c1`. Fresh retrieval report records eight fetches and one existing checkout. Repeat and offline reports cover all nine inputs, 159 required nested checkouts and eight locked license hashes. | Host tools accepted below. Target dependencies and engine compilation remain open. |
| M2-host-tools | Accepted at `4f44d98`. Project-local NDK r27c, CMake 3.30.5, Ninja 1.12.1 and Qt 6.10.0 host tools exercised. API-30 AArch64 compile/link smoke passed. | Build pinned Android target libraries. |
| M2-android-libs | Accepted at `d2b9c5f`. Three shared Android libraries pass inventory and the downstream consumer selects staged headers and libraries. | Cross-build Qt with linked OpenSSL. Runtime TLS remains open. |
| M2-android-qt | Accepted at `f5cd414`. Target Qt 6.10.0 Core, Network, Sql, Xml, CorePrivate headers and four plugins verified for ARM64/API 30. | Build libtorrent. Android plugin loading and TLS trust remain runtime gates. |
| M2-android-libtorrent | Accepted at `06410a6`. Shared libtorrent 2.0.14 for API 30 / ARM64 links the staged OpenSSL and uses pinned Boost 1.88.0. Inventory, downstream link and pristine-source checks passed. | Compile and link qBittorrent itself. |
| M2-android-qbittorrent | Accepted at `d15d7ce`. Unmodified pinned qBittorrent 5.3.0 compiled and linked as an Android ARM64/API-30 PIE with WebUI and plugins enabled. | M3 JNI integration, APK packaging and authenticated startup on the named emulator. |
| M3-engine-start | Accepted `168d7a7` for 4 KB named-AVD startup. Preserved APK SHA-256 `c30c55272d186824f9057d20b5d0791f03ceee9d42a90d863a8a48bd16f0704a`. Device report confirms 5.3.0 / API 2.16.2, two distinct PIDs and two saved exit-zero stops. | M4 lifecycle qualification, denied-notification stop UX, network and storage. No phone or transfer evidence. |
| M3-page-size | Accepted static audit `f64ec43`, merged at `15c2a24`. Coordinator checked the newer c30c5527 APK, all 14 native entries pass ELF/ZIP checks; five checker tests pass. | Actual 16 KB native load on a separate AVD; A19 remains open. |
| Android UI-0/1 | Compose shell, loopback Web API client, source-derived fixtures and 12 captures from an isolated macOS build. | UI-3 transfer list with labelled fixture data. |
| Android UI-2 | At `1589a97`, 117 JVM and two emulator instrumentation tests passed. Lint reported 0 errors and 11 warnings. Verified missing-library failure and service retry. | M3 must package JNI/Qt/core and demonstrate authenticated readiness and graceful shutdown. |
| UI-3 | Accepted for fixture-backed use through `0094644`. Selections and pending actions now track the observed torrent instance. Removal/re-add tests cover bulk and delete operations. | UI-4 add flow. Live engine integration remains open. |
| UI-4 | Accepted through `f27fc9d` and merged at `f883c89`. Stale add/staging results leave replacement inputs pending. JVM/lint and the worker’s labelled fixture and default-intent evidence cover the assigned flow. | UI-5 details. Real adds and API errors still need engine integration. |
| UI-5 | Accepted for fixture-backed Details through `d4853d9`, merged at `0d844a5`. Numeric edits preserve the observed share policy, and retry and post-action reads follow the visible tab lifecycle. Coordinator checked the 199 passing JVM results, the 25-test fixture instrumentation report and the successful offline Gradle test/lint invocation. | Live policy and Details round trips await M3. Completed-file export belongs to UI-7. |
| UI-6-settings | Accepted through `539a8dd`, merged at `a4dc325`. Changes derive from user edits and the Settings route invalidates outstanding work at stop, including same-port restarts. Coordinator reran 219 JVM tests and lint successfully and inspected the 28-test fixture instrumentation report. | Live boolean save/re-read and normal restart verified below; numeric clamping remains open. The Add route still uses port-only binding; track same-port restart separately. |
| UI-6-log | Accepted `cc16374`, merged at `ea661dc`. Redaction now covers URL userinfo and quoted/escaped JSON credentials in exported text and persistent events. 250 worker JVM tests passed; earlier 30-test fixture instrumentation run predates the JVM-only redaction fix. | Live paging and Copy verified below. Share and background/service event coverage remain open. |
| Search protocol fixtures | Worker `4ad0217` plus coordinator relative-source fix `bac8dd0` merged at `ef82826`. Pinned emitter check passed (6 emitter cases, 7 source-derived consumer cases), all six drift tests passed. | Preserve pinned empty-column behavior for parity; consumer runtime, Android and providers remain untested. |
| M4-lifecycle | Reviewed published `21877b0` and matching APK `892928bd…`. A14 passed on the 4 KB AVD. With notifications denied, in-app Stop saved and exited; normal explicit restart authenticated in a fresh PID. A10 is partial: actual shortened dataSync timeout saved and exited; Android rejected immediate restart before JNI load. | Post-budget recovery without reboot, active transfers, full-duration and phone checks remain open. Timeout evidence was manually reconciled after a SystemUI dialog; the tracked runbook is manual. Fixture instrumentation was 29/30; focused service retry passed 2/2. |
| UI-6-live | Accepted `dcaf513`. Coordinator matched the preserved APK (59cf97e2…) to the saved device report: authenticated 5.3.0 / API 2.16.2, preference change and restoration, Log delta without duplicates, redacted Copy, fresh PID and reset rows; both stops saved with exit zero. Local JVM reports show 252 passes. | A separate malformed-magnet probe aborted the native process during development. Addressed for the tested cases in the add-input row below. |
| Add-input hardening | Accepted `c088428` for the assigned magnet cases. Coordinator verified the saved report and APK hash (b17a97f3…), error-code parser path and 253 passing JVM results. Both engine endpoints rejected the two unsupported fixtures in the same authenticated process; no torrents were added. Supported inputs reached recognition or confirmation. | A08 remains partial for corrupt/oversize metainfo, provider failures and other URL cases. Metadata retrieval and transfer success still need separate evidence. |
| M4-network-policy | Reviewed `16c3666`. APK a36862b0… matches the recorded installed hash. Named-AVD evidence covers offline startup, Wi-Fi return, metered cellular and independent policy/manual holds. JVM reports show 262 passing tests per flavor. | Startup follow-up accepted at `ce95e87`. APK baa26073… matches both saved device reports. The restored native session stayed paused on blocked cellular; on allowed Wi-Fi it resumed once after authentication. Both flavors have 265 passing JVM tests. Payload traffic, live VPN and A11 phone qualification remain open. |
| M4-storage-roots | Reviewed `a5e2a45`. APK 7067de6d… matched both saved reports. The 4 KB AVD exercised internal → external → restart → internal, with existing fixture locations and bytes preserved. Both flavors recorded 270 passing JVM tests. | Hold closure for ambiguous writes. If the engine applies external but read-back fails, reselecting internal can skip reconciliation because the service still caches internal. Code-review finding; the live run covered successful replies. |
| First emulator download | Accepted `c6b15bf`. The existing APK (7067de6d…) downloaded the owned 2 MiB v1 torrent from its HTTP web seed twice after confirmation. Transfers reached 100%, and the recorded device hash matches the source. | Peer magnet verified below. Mid-transfer restart, user-accessible export and phone A03 remain outstanding. |
| First peer magnet download | Accepted `a7666a4`. The same APK resolved metadata via an explicit peer. The seeder uploaded 2 MiB, the transfer completed without web seeds and the saved device checksum matches the host source. | See search and tracker baseline below. |
| Search and tracker baseline | Accepted `a06bac7` on the real-engine APK. Zero search providers and no provider-search UI. Tracker refresh off with no source by default. Opt-in HTTPS startup refresh fetched B and new public torrents received it. | Existing public torrents missed updates and a pending magnet received A before privacy was known. Known-private fixture retained its original tracker. Daily timer unverified. |
| Packaged search checkpoint 1 | Accepted `3b5134d`. APK 040b8686… packaged TorrentsCSV. Thor search returned 25 rows. Big Buck Bunny completed via public peers on the 4 KB AVD with 1,055 verified pieces. | Superseded by checkpoints 2 and 3 below. |
| Search pack and Plugins | Accepted `90b0ca9`. Four providers returned live results on the ARM64 AVD. Debian catalog install/search, local file import/removal, seed sorting and Sintel peer download passed. | Four of nine direct candidates qualified for live results; target five. Provider failure handling and wider upgrade coverage remain open. |
| Managed trackers | Accepted observed behavior at `129b6ad`. APK d16e8bf8… applies 20 bundled entries offline to public torrents. Startup HTTPS refresh replaced managed entries on existing public torrents, preserving original/manual tiers. Pending and private fixtures were excluded, and opt-out survived restart. | Daily trigger and invalid TLS/list responses remain unverified on device. Separately, a completed Big Buck Bunny copy had 87 bad pieces and was repaired. Cause unknown. |
| Download integrity | Accepted `9dc3725` on checkpoint 3. One internal-storage download resumed at 19.53% in a fresh process. All 100 saved partial pieces and all 513 completed pieces matched the source across saved stops. | Earlier multi-file mismatch remains unexplained. Abrupt shutdown and external-storage integrity remain unverified. |
| Torrent Harbor personal APK | Reviewed through `a55a9ed`. Fresh engine profile listed 18 installed and nine enabled. Internet Archive returned 46 live rows. Earlier imported BitSearch and YTS transfers completed and passed piece verification. | TorrentDownloads detail-page preview aborted the engine. Personal scripts await redistribution review; provider-specific outcomes vary. |
| Search preview error handling | Accepted `1e5cc90`. Coordinator matched APK `e3a5d84b…` to the handoff and checked `build/preview-error/device.jsonl`. An HTML detail page was rejected with HTTP 415 and the UI error in the same authenticated PID 13647, while an unrelated transfer advanced. A valid HTTPS preview added nothing until confirmed, then added exactly one torrent. | Patch 0009 fixes only the in-memory loader. The same cross-library exception-type split affects seven more pinned catch sites, including `.torrent` file loading, Export .torrent and addPeers, which are user-reachable abort risks. Dispatched as N1. |
| UI quality | Coordinator audit at `1e5cc90`, see [UI-REDESIGN.md](UI-REDESIGN.md). The features work, but the app has no top bars or icons, a POC self-check footer on every screen, 13-button Details, raw paths in Add/Settings and verbose Search rows. | UI-R0 design system and shell, with an owner approval checkpoint on screenshot goldens. |
| Acceptance | At `1ac7d23`, the November 19 named-AVD run recorded 12 FAIL, 0 PASS. The Engine screen showed “engine not packaged”. Transfer, SAF checksum and endpoint probes could not execute. | Stage checks as their prerequisites land. The current e2e driver only audits the missing-engine path. |
| Phone and full release | No physical-phone qualification. Four of nine shortlisted providers packaged and live-tested. | Phone transfer/background/storage, 16 KB, plugin, tracker and release gates remain open in PLAN.md. |

M2 compile/link gate complete. Two clean worker builds and the currently inspected binary have the same SHA-256 (`d9f8428865908df2fcd2ec861ecbd0ac3ad39d8aad59a9993194ae05cd1b1800`). Coordinator reran inventory, resources, dependency closure and source verification, tightened resource-path and linker failure handling, and checked a missing-resource negative case. The UI-5 worker’s default APK reported “engine not packaged”. The separate M3 APK now passes the local packaging check. The local M3 run records startup trust anchors, authenticated readiness and shutdown. Later AVD handoffs above cover HTTPS tracker refresh and peer transfers. A 16 KB native load and physical-phone qualification remain open.

## Lanes, lease and dispatch queue

Workflow and file ownership: [AGENT-WORKFLOW.md](AGENT-WORKFLOW.md). Paste-ready prompts: [AGENT-KICKOFF.md](AGENT-KICKOFF.md#open-prompts-updated-2026-12-02-after-s1-f1b-and-p1).

**Second AVD (2026-12-02):** `qbt-lite-api35-arm64` on `emulator-5582` for functional checks in parallel, with its own lease (`QBT_AVD=lite`, MCP server `torrent-harbor-avd-lite`). Baseline evidence stays on the baseline AVD.

**Baseline AVD lease:** self-service and enforced; live state via `./scripts/avd-mcp.sh lease`. At 19:00 on 2026-12-02 the AVD is free. Users: 0, 12 (old-ID profiles), 13 lane Q, 14 lane F; users 10 and 11 were removed by lane F with owner approval. The AVD is at its 4-user limit, so new lanes reuse the user of their lane. No 16 KB AVD exists yet.

**Host load rule:** one heavy job at a time (emulator run, native stage build or full Gradle assemble). See the wave-2 table in AGENT-KICKOFF.md.

| Lane | Assignment | Branch | Status |
| --- | --- | --- | --- |
| N | TH-ID application ID → `io.github.aliannas2.torrentharbor` | work/th-id `6ad36be` | **merged** 2026-12-02 |
| N | N1 libtorrent exception boundary (RTTI exports, patch 0009 dropped, all 8 catch sites verified) | work/n1-exception-boundary `682def7` | **merged** 2026-12-02 |
| U | UI-R0 design system, shell, Transfers | work/ui-r0 `3845ab0` | **merged** 2026-12-02 (owner approved; review fixes and Q1 defects 1–2 fixed; device smoke and 25 instrumentation tests passed) |
| U | UI-R1 Details | work/ui-r1 `e9fc2be` | **merged** 2026-12-02 (deviations 1–3 accepted; Export files… entry; labelled save path; lite AVD 30/30 instrumentation; fixed a UI-R0 external-add regression) |
| U | UI-R2 Add and Search | work/ui-r2 `6331daf` | **merged** 2026-12-03 (`5fe6739`): JVM 452/452 per flavour, popup menus and sheets expose resource IDs; lite AVD check stopped by host memory, so the device check is folded into Q2 phase B |
| U | UI-R3 Settings essentials | work/ui-r3 `04402f4` | **merged** 2026-12-03 (`8198b4f`): hub + Storage, Speed, Queue, Networks, Privacy, Trackers, Plugins, Log, About; JVM 505/505 per flavour (1 skip); device check folded into Q2 |
| Q | PH1 phone MVP check (vivo X300 Pro) | work/ph1-phone `2055226` | **merged** 2026-12-03 (partial): launch, security, download, pause/resume, export, delete, log PASS; screen-off partial; defects: force-stop progress rollback (N4), serial search latency (N4/F3) |
| Q | Q1 acceptance re-baseline on `4b69c85` | work/q1-baseline `d405910` | **merged** 2026-12-02: 16/16 PASS, 64-screen baseline, selector inventory; two UI defects routed to lane U |
| Q | Q2 tag migration, A05 fixtures, rerun on the new app ID | work/q2-tags | running: phase B holds the baseline lease (from 15:25, 2026-12-03); also covers UI-R2's device check |
| F | F1a export engine side | work/f1-export `6349c4b` | **merged** 2026-12-02: SAF export verified on device (4 files, checksums match, keep-both, source unchanged) |
| F | F1b export screen | work/f1b-export-screen `ce98695` | **merged** 2026-12-02: export screen on device (Keep both, checksums match, source unchanged); multi-GiB test deadline fixed |
| F2 | Search relevance and provider audit | work/f2-search-quality `32008e5` | **merged** 2026-12-02: top-10 full-token match 87% → 100%, 9.6% duplicates merged; audit shows 11 of 14 personal providers return no usable rows |
| F | P1 personal provider pack refresh (update or retire dead providers, disable bitsearch) | work/p1-provider-pack `f105cc3` | **merged** 2026-12-02 (partial): 8 retired, Snowfl and NekoBT added, bitsearch off; 5 broad providers (target 8) |
| N | S1 search plugin download path (resolve-only API, keep Add confirmation) | work/s1-plugin-download `f947db9` | **merged** 2026-12-02 (patch 0009 `search/prepareDownload`; Search resolves via Nova, then Add preview) |

Owner reports, 2026-12-02: the last personal APK had plugin problems and search results were less relevant than hoped. Coordinator finding: Search passes `fileUrl` straight to Add, skipping provider `download_torrent`; there is no relevance ranking or cross-provider de-duplication. S1 and F2 address these.

## MVP goal and order (owner, 2026-12-02)

**Owner direction (2026-12-02): MVP for personal use first.** The first goal is a complete, working app on the owner's own phone, with most search plugins working, good search results and a good-enough UI. Only the owner uses it initially. For MVP work:
- Warnings that do not affect functionality (lint, deprecation, Gradle/AGP version notices, pre-existing warnings) are not fixed now. Do not spend time on them; just list their count in the handoff.
- Prefer working end-to-end behaviour over polish. Polish, accessibility passes, 16 KB devices and broader device coverage come after the MVP.
- The security rules in AGENTS.md still apply in full (loopback, authentication, TLS verification, no fixed credentials, no secrets in evidence).

MVP exit criteria:
1. The real-engine APK installs and runs on the owner's phone; add (magnet, .torrent, search result), download to completion, pause/resume, delete and export completed files all work.
2. Search: most providers in the shipped pack return usable results, results from detail-page providers resolve to a previewable torrent, and ranking puts matching, seeded results first.
3. The UI is good enough: the redesigned shell, Transfers, Details, Add and Search, and a usable Settings screen.
4. One acceptance run on the emulator passes on the MVP build, then a short owner-phone check.

Order toward the MVP:
- **Now:** Q2 (with UI-R2's device check), UI-R3. (S1, F1b and P1 merged 2026-12-02.)
- **Next:** UI-R3 reduced to Settings essentials (storage, network, speed limits, search plugins, log, about); Q2 phase B acceptance on the MVP build; the MVP phone build and install as lane Q's phone qualification.
- **After the MVP:** UI-R4 polish and accessibility, UI-R5 driver migration completeness, N2 storage reconcile, N3 16 KB runtime, RSS and torrent creation, licence review of the personal provider pack before any distribution.

## Coordinator handover (2026-12-03)

Last coordinator base: `006f160` (PH1 merged 2026-12-03). Dispatched: PH2 (phone soak), N4 (FGS type, resume-save interval, parallel Nova), F3 (search UX). Open items, in order:

1. **UI-R2**: merged; its device check runs inside Q2 phase B.
2. **Q2**: running (phase B holds the baseline lease); paste the "Q2 note" from AGENT-KICKOFF so it rebases onto UI-R2 first.
3. **UI-R3**: merged (`8198b4f`); its device checks run in Q2 with the UI-R2 checks. Lane U is idle until Q2/PH1 report defects.
4. **Provider defaults (owner, 2026-12-03)**: Bitsearch re-enabled (6 broad providers); bundled AcademicTorrents installed but off by default (slowest, no rows in P1). Applies to new profiles and needs a restaged personal pack and a rebuilt APK; Q2's r3 APK (`25bc9f4`) predates it, so on that build toggle both in Plugins. Next search work: F3 search speed (category routing, per-provider time cap with progress, recent-result cache) after PH1 reports phone timings.
5. **Owner phone connected (2026-12-03, read-only probe):** vivo X300 Pro (V2514), Android 16 / API 36, OriginOS 6, MediaTek MT6993, arm64-v8a, **4 KB pages** (16 KB work stays post-MVP), 15 GB RAM, about 300 GB free, one Android user. USB debugging authorised; input injection, UI dump and screencap work. vivo "Install via USB" verified by installing the fakeEngine debug build (no prompt, 4 s); it launched in 0.6 s with no crashes and was force-stopped. An old-ID build `org.qbittorrent.android.debug` (0.2-ui-foundation, 2026-12-01) is installed; uninstalling it would delete its data, so that is the owner's call. Device serial stays out of Git; agents must always pass `-s <serial>` because the emulator is connected too.
6. **MVP defect (Q2, 2026-12-03): Android 15+ dataSync 6-hour limit.** `EngineService` uses `foregroundServiceType="dataSync"`; after 6 h of foreground time in 24 h, Android calls `onTimeout` (the engine stops cleanly) and every restart fails with `FOREGROUND_START_DENIED` until the window rolls. On the owner's Android 16 phone this caps a day's downloading at 6 hours. Next lane N package (N4): move the engine to a type without that limit (likely `specialUse` on API 34+ for this personal build, keeping dataSync below) and handle the denial with a clear UI state; design note first.
7. **Then**: MVP phone build and install (a separate, owner-approved task; per AGENTS.md, device installation is not a bootstrap action), followed by the post-MVP backlog in the MVP section.

Practices that worked:
- Merge with `git merge --no-ff`, run `python3 -m unittest discover -s tests -p 'test_*.py'` for touched scripts and `./gradlew --offline --max-workers=2 :app:testFakeEngineDebugUnitTest` from `android/` (after `source ../scripts/env.sh`) on the merged tree before pushing. Trial-merge with `--no-commit` and `git merge --abort` to test a branch before it is final.
- Keep AGENT-KICKOFF short: only open prompts, each self-gating (it checks the lease and branch state itself), so the owner can paste whenever convenient. Move finished waves to `docs/archive/AGENT-KICKOFF-HISTORY.md`.
- Host capacity (24 GB, 8 cores, MDM-managed ESET): about two active builders plus one light session. Keep the lite AVD off unless a lane holds its lease. Spot-check with `memory_pressure`, `sysctl vm.swapusage` and `top -l 1 -n 5`.
- Lanes must not switch the emulator's foreground Android user (F1b did once, without harm); repeat this in device prompts.
- Push to origin `git@github.com-personal:aliannas2/torrent-harbor.git`; for `gh`, use `GH_TOKEN=$(gh auth token --user aliannas2)` without changing the active gh account or git config.

## Coordinator resume

Read this snapshot, then inspect:
- `git fetch origin`
- `git status --short --branch`
- `git worktree list`
- `git branch -r --list 'origin/work/*'`
- `git log --oneline 006f160..origin/main` (last coordinator base)

Update the base revision on each review. Read only the new files in `docs/handoffs/`, their diffs, the changed contracts and the cited evidence. Check staged and unstaged changes in the lane's worktree if a session stopped before committing. An ignored evidence file may exist only in that worktree. If it is unavailable, note which claim relies on the committed summary.

Match each result to its assigned exit criteria and check lane ownership: every out-of-lane edit must be a labelled `cross-lane:` commit. For large diffs, run an independent lane-R review. Merge accepted branches into main (`--no-ff`, then push), add a one-line index entry at the end of IMPLEMENTATION-LOG.md, and update this page: row, lane table, lease, base revision. Then give the owner the next paste-ready prompt for that lane. A missing handoff means the status is unknown until the worktree or the worker's report establishes it. Consult [ACCEPTANCE-LOG.md](ACCEPTANCE-LOG.md) for acceptance runs and [PLAN.md](../PLAN.md) for milestone definitions.
