# Development sessions and coordinator handoff

Workflow: [AGENT-WORKFLOW.md](AGENT-WORKFLOW.md). Its lanes run in parallel, each in its own worktree. The coordinator reviews and merges. Git and the per-package handoff files under `docs/handoffs/` are the channel between chats. Earlier single-worker prompts are in [archive/AGENT-KICKOFF-HISTORY.md](archive/AGENT-KICKOFF-HISTORY.md).

For tooling blockers, follow [Autonomous tool installation](../AGENTS.md#autonomous-tool-installation).

Every prompt below assumes the session opens at `/Users/emumba/projects/personal/qbittorrent-android` (the main checkout) and creates its own worktree. Origin is `aliannas2/torrent-harbor`. Push with the `aliannas2` account token as earlier handoffs did.

## Current dispatch (2026-12-01)

Start in this order. Wave 1 lanes run concurrently; wave 2 starts when its dependency is merged.

| Wave | Prompt | Lane | Needs device |
| --- | --- | --- | --- |
| 0 | [TH-ID](#th-id-application-id-approved-2026-12-02) (owner approved 2026-12-02) | N; runs **alone**, before any wave-1 branch | brief, baseline AVD under lease |
| 1 | [UI-R0](#ui-r0-design-system-and-shell) | U | no |
| 1 | [N1](#n1-libtorrent-exception-boundary) | N | baseline AVD under lease at the end |
| 1 | [Q1](#q1-acceptance-re-baseline-on-current-main) | Q | holds baseline AVD |
| 1 | [F1a](#f1a-completed-file-export-engine-side) | F | no until the end |
| 2 | UI-R1 → UI-R2 → UI-R3 → UI-R4 ([UI-REDESIGN.md](UI-REDESIGN.md) section 6) | U | no |
| 2 | F1b export screen on UI-R0 components | F | lease |
| 2 | N2 M4-storage-reconcile, then N3 M3-16k-runtime ([history](archive/AGENT-KICKOFF-HISTORY.md)) | N | 16 KB AVD for N3 |
| 3 | UI-R5 live driver migration, then phone qualification | Q | baseline AVD, then phone |

### TH-ID: application ID (approved 2026-12-02)

The owner approved the change on 2026-12-02. The new ID is `io.github.aliannas2.torrentharbor`, in a namespace the owner controls through the GitHub account. Run TH-ID before any wave-1 branch is created, because it touches scripts every lane uses. The coordinator moves the baseline AVD lease to lane N for TH-ID and back to lane Q after the handoff.

```text
Lane N (one-off), assignment TH-ID. In /Users/emumba/projects/personal/qbittorrent-android, fetch origin and work on a new branch work/th-id from origin/main in worktree ../torrent-harbor-native. Read AGENTS.md and docs/AGENT-WORKFLOW.md.

Change the installed application ID from org.qbittorrent.android to io.github.aliannas2.torrentharbor so Torrent Harbor no longer presents itself under the upstream project's namespace before phone installation. Keep the Kotlin package and Gradle `namespace` unchanged to avoid a repository-wide diff. Keep the `.debug` and `.fakeEngine` suffixes. The JNI bridge registers natives by the Kotlin class path (native/android-engine/src/bridge.cpp BRIDGE_CLASS), which must stay unchanged. Update `application_id` and `debug_application_id` in sources/toolchain-lock.json and the expectations in tests/test_android_engine.py. Update current-state docs that name the installed ID (android/README.md, docs/TOOLING.md, docs/NATIVE-BRIDGE.md, docs/ARCHITECTURE.md); leave IMPLEMENTATION-LOG.md, ACCEPTANCE-LOG.md history and docs/archive/ unchanged.

Update every script, device driver and test that hard-codes the old ID, including scripts/dev.py, e2e.py, engine_device.py, m4_*.py, ui6_live.py, android_engine.py and instrumentation tests. Grep for any other occurrence, including in the native bridge. Check whether the JNI registration or engine config depends on the application ID, and fix it if so.

The old ID's AVD data, profiles and downloads are not migrated. Install the new ID alongside it, leave the old app installed with its data untouched, and do not uninstall it. Record in the handoff that the new app starts with a fresh profile, a new generated WebUI credential and empty storage roots.

Verify:
- JVM tests and lint for both flavors;
- `./scripts/dev.sh run` and `./scripts/dev.sh smoke` on qbt-tooling-api35-arm64;
- one real-engine cold start with authenticated 5.3.0 / API 2.16.2 and a saved stop.

Write docs/handoffs/<date>-TH-ID.md using the template in docs/AGENT-KICKOFF.md. Push work/th-id, verify the remote SHA, and end with the receipt.
```

### UI-R0: design system and shell

```text
Lane U, assignment UI-R0. In /Users/emumba/projects/personal/qbittorrent-android run `git fetch origin && git worktree add ../torrent-harbor-ui -b work/ui-r0 origin/main` and work only there.

Read AGENTS.md, docs/AGENT-WORKFLOW.md (lane U row and rules), docs/UI-REDESIGN.md (all of it; this is your spec), and UI-PLAN.md sections 1, 5, 7 and 10. Open the testing-lazy-lists skill before testing the list. Look at the "before" screenshots in the main checkout's ignored build/packaged-search/ and build/first-download/.

Implement UI-R0 from UI-REDESIGN.md section 6:
- theme tokens and Torrent Harbor colour fallback from the launcher icon, with the dynamic-colour toggle;
- ui/components (scaffold, top bar, engine status chip, state components, preference row, stat tile, state chip, speed text in tnum);
- bottom NavigationBar for Transfers / Search / Settings, with pushed screens using a back arrow;
- move the POC self-check from MainActivity into Engine → Diagnostics, keeping the `self_check` event;
- stable testTags with testTagsAsResourceId, documented in docs/UI-TEST-TAGS.md;
- Roborazzi (pinned; record the version) JVM screenshot tests running in the normal unit-test task;
- Transfers fully restyled as the reference screen.

Other screens only need to sit correctly inside the new scaffold. Their own redesign is UI-R1 to R3. Do not change ViewModel, repository, API or engine behaviour. If a screen needs new derived state, put it in a separate commit with a test. Keep EngineGate semantics and fakeEngine labelling. Update scripts/dev.py smoke to find the self-check by its tag (a cross-lane commit) and keep the strings in res/values/strings.xml.

Verify: both JVM suites, lint, screenshot verification, and the existing fixture instrumentation tests compile. Do not use the AVD; lane Q holds it. If a device check is essential, ask for the lease in the handoff.

Handoff: docs/handoffs/<date>-UI-R0.md with golden image paths for the shell plus Transfers in light, dark and font scale 1.3 (empty, downloading and multi-select states). The owner approves the visual direction from these images before UI-R1. Push work/ui-r0, verify the remote SHA, and end with the receipt.
```

### N1: libtorrent exception boundary

```text
Lane N, assignment N1. In /Users/emumba/projects/personal/qbittorrent-android run `git fetch origin && git worktree add ../torrent-harbor-native -b work/n1-exception-boundary origin/main` and work there. Open .agents/skills/qbt-native-engine/SKILL.md first.

Context: accepted handoff 1e5cc90 ("Search result preview error handling", end of docs/IMPLEMENTATION-LOG.md) found that boost::system::system_error thrown inside libtorrent-rasterbar.so is not caught by `catch (const lt::system_error&)` in libqbtengine.so, because each library carries its own type record. That call aborts the engine. Patch native/patches/qbittorrent/0009 changed one site in torrentdescriptor.cpp to catch std::runtime_error.

The pinned source has more user-reachable sites with the same catch:
- torrentdescriptor.cpp lines 153, 178, 197 and 217 (loading from file and other loaders; .torrent import);
- torrentimpl.cpp line 860 (connectPeer, reachable via torrents/addPeers);
- torrentimpl.cpp line 2003;
- torrentimpl.cpp line 2875 (exportTorrent, Details → Export .torrent).

Also check patch 0002 and libtorrent/Boost exception types caught elsewhere.

1. Establish the root cause from the build: visibility flags of libtorrent, Boost and the engine, where the typeinfo for boost::system::system_error and lt exception types is emitted (llvm-nm/readelf on the staged libraries), and how NDK libc++ compares type_info across DSOs.
2. Prefer one build-level fix that makes the upstream catches work unchanged, for example consistent default visibility for these exception types. Then reduce 0009 to a minimum or revert it. If no safe build-level fix exists, patch every reachable site consistently and explain why.
3. Add a deterministic check: a host or device probe that throws across the boundary and is caught by type. Then on the AVD, trigger at least the .torrent-file loader with a corrupt file, Export .torrent and addPeers with an invalid peer through the authenticated API. Show the same engine PID stays authenticated after each.

Use the baseline AVD only after the coordinator grants the lease (ask in your handoff or tell the owner). Rebuild with scripts/android_engine.py, keep .deps pristine, and update native/README.md and docs/NATIVE-BRIDGE.md for any build-flag change.

Handoff: docs/handoffs/<date>-N1.md with the APK SHA-256, per-site results and any unreachable sites. Push, verify the remote SHA, and end with the receipt.
```

### Q1: acceptance re-baseline on current main

```text
Lane Q, assignment Q1. In /Users/emumba/projects/personal/qbittorrent-android run `git fetch origin && git worktree add --detach ../torrent-harbor-qa origin/main`. For tooling commits, use `git switch -c work/q1-baseline` there. You hold the lease on qbt-tooling-api35-arm64 for this assignment.

Read AGENTS.md, docs/AGENT-WORKFLOW.md (lane Q), PLAN.md section 5, docs/ACCEPTANCE-LOG.md, docs/TOOLING.md and docs/PROJECT-STATUS.md. ACCEPTANCE-LOG's latest run (November 19) predates the packaged engine and records 12 FAIL. Since then, packages have each verified themselves with one-off drivers under build/. No single, repeatable run of the complete user flow exists.

Goal: one repeatable end-to-end acceptance run of current main on the emulator, plus a visual baseline for the UI redesign.
- Build the real-engine debug APK from main. Reuse the main checkout's staged engine, Python and personal-search stages via -PqbtEngineStage, -PqbtPythonStage and -PqbtPersonalSearchStage; read-only, do not rebuild them. Record the APK SHA-256.
- Consolidate the existing drivers (scripts/e2e.py, engine_device.py, ui6_live.py, m4_*.py and the useful parts of the ignored build/*/device_check.py drivers) into one entry point, `scripts/acceptance.py`. Each step reports PASS/FAIL/BLOCKED with evidence, never stops the remaining independent steps, and labels emulator-only evidence.
- Cover, as far as the emulator allows:
  - A01 and A02 (cold start and stop ×2, distinct PIDs);
  - A03/A04 with the owned host seeder and web-seed fixtures (checksum match);
  - A06 (file priorities);
  - A07 (pause, graceful restart, recheck);
  - A08 (malformed magnet, corrupt torrent file, oversize file, non-torrent URL);
  - A14 (rotation, background and return);
  - A15 (loopback login works; a non-loopback or wrong-Host request is refused);
  - one provider search → Add confirmation;
  - one reversible Settings change, restored afterwards;
  - Log copy redaction.
  Do not run phone, 16 KB or long-duration checks. Mark them pending.
- Capture a screenshot of every screen and state you pass through into build/qa/baseline-<sha>/. This is the "before" set for docs/UI-REDESIGN.md.
- List every driver selector that depends on visible text and which UI-R tag will replace it (the contract is docs/UI-TEST-TAGS.md once UI-R0 lands). Do not migrate yet.

Use a new Android test user and owned fixtures. Preserve existing profiles and downloads, and do not wipe the AVD. If you find a product defect, record it with evidence and do not fix it; product fixes go to other lanes.

Update docs/ACCEPTANCE-LOG.md with a dated run section (APK hash, environment, per-ID result) and write docs/handoffs/<date>-Q1.md. Push work/q1-baseline, verify the remote SHA, and end with the receipt.
```

### F1a: completed-file export, engine side

```text
Lane F, assignment F1a. In /Users/emumba/projects/personal/qbittorrent-android run `git fetch origin && git worktree add ../torrent-harbor-feature -b work/f1-export origin/main` and work there.

Read AGENTS.md, docs/AGENT-WORKFLOW.md (lane F rules: own packages, strings_export.xml, cross-lane commits), PLAN.md M4 items 7–9 and UI-PLAN.md sections 5.7 and 6.4. Open the testing-coroutines-with-runtest skill.

Build the non-visual half of UI-7 (completed-file export) now; the screen waits for UI-R0's components.
- An export repository and WorkManager worker that copies a completed torrent's files, preserving multi-file layout, from app-owned storage to a user-chosen SAF tree URI (persisted permission).
- Streaming copy with progress, cancellation, a conflict policy (default: keep both, with a suffix) and a size/SHA-256 check of the result.
- Recovery when permission is revoked or the volume is missing.
- The source stays in place for seeding.
- Read the file list and completion state only through the authenticated API (torrents/files and properties). Never guess provider paths.
- Expose state as a flow the future screen will observe. Provide a temporary entry point only behind the fakeEngine flavor or a test hook. No UI polish.

Test with deterministic JVM tests (fake document provider; cancel mid-file; revoked permission; name conflict; zero-byte and multi-GiB-sized fake files). Run both JVM suites and lint. At the end, request a short baseline-AVD lease for one real export of an owned completed fixture: find the file outside the app and compare its size and SHA-256 with the source. If the lease is not available, leave this as the open item.

Handoff: docs/handoffs/<date>-F1a.md. Push, verify the remote SHA, and end with the receipt.
```

### Independent review (lane R, optional)

```text
Review branch <branch> of /Users/emumba/projects/personal/qbittorrent-android (origin aliannas2/torrent-harbor) against origin/main. Read AGENTS.md and the assignment's prompt in docs/AGENT-KICKOFF.md, but not the worker's handoff conclusions. Check correctness, the security rules in AGENTS.md (loopback, authentication, TLS, no fixed credentials, no secrets in evidence), lane ownership in docs/AGENT-WORKFLOW.md, and whether the tests actually exercise the exit criteria. Report findings ranked by severity with file:line and a concrete failure scenario. Do not edit files.
```

## Worker handoff

Before editing, check the current branch, worktree and existing changes. Preserve unrelated work. Use the assignment ID in commit subjects. Update the runbook or contract you changed. Write **one file per package** at `docs/handoffs/YYYY-MM-DD-<ID>.md`, including for interrupted or blocked packages. Do not append to IMPLEMENTATION-LOG.md. Update docs/ACCEPTANCE-LOG.md only when actually executing acceptance IDs. The coordinator owns priorities, PROJECT-STATUS.md and this file.

```text
# YYYY-MM-DD — <assignment ID> — <ready for review | partial | blocked>
Lane, branch, worktree and starting revision; implementation commit(s):
Delivered and exit criteria met:
Cross-lane commits (path and reason), and new or changed test tags:
Skills applied and the check they informed:
Verification: command, environment, exit/result, counts, APK SHA-256, redacted evidence path under build/.
Screens changed: golden or screenshot paths (lane U and F).
Device time used, or lease still needed:
Failed or unrun checks and reason:
Next executable step; owner decision only if required:
```

Put large outputs under ignored build/. The committed summary must be enough to review without those files. End the chat with one receipt: assignment ID, lane, branch, final HEAD, outcome and handoff path. Push with `git push -u origin HEAD` and verify with `git ls-remote origin refs/heads/<branch>`. Never merge into main yourself.

## Paste into the coordinator after a session

```text
Resume as project coordinator from docs/PROJECT-STATUS.md. Review the handoff <ID> on branch <branch> against its exit criteria and actual Git changes, merge if accepted, update the snapshot and lease, and give me the next prompt for that lane. Flag any decision needed from me.
```
