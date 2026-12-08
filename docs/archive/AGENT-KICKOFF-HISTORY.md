# Archived dispatch prompts (through 2026-12-01)

Verbatim copy of docs/AGENT-KICKOFF.md before the multi-lane workflow in [AGENT-WORKFLOW.md](../AGENT-WORKFLOW.md). Historical reference only; do not dispatch from this file.


Use one active implementation session in the shared checkout by default. The current worker is Codex 6.2 Sol. Open the main repository checkout and paste the next assignment from the coordinator. The coordinator reviews the resulting files when the owner returns. Git and the handoff are the communication channel across chats.

For tooling blockers, follow [Autonomous tool installation](../../AGENTS.md#autonomous-tool-installation). Install the required tool, verify it in the worker environment and retry the blocked step within the same session.

## Current dispatch

Fetch origin before starting. The active single-worker assignment uses main. Review each handoff before starting the next package. Separate worktrees are available if parallel work resumes.

### Add-input hardening (reviewed November 29)

Work on main from current origin/main. Read the UI-6-live handoff and its redacted native-abort summary. Use the existing evidence and pinned source to identify which add-input boundary failed. Preserve supported magnet forms, explicit user confirmation and authenticated loopback behavior. Implement a focused defensive fix so unsupported input yields a normal validation/API error; ensure direct engine callers receive safe error handling as well as the Android form. Use existing benign input fixtures for positive and negative contract checks. Verify the corrected staged engine stays authenticated and responsive after rejection on the named 4 KB AVD, with no unintended torrent added. Record the exact APK hash, commands, results and any unverified A08 cases. Commit, push and return the verified remote SHA.

### Search result preview error handling (current single-worker assignment)

Use the December 1 imported-provider handoff and saved native trace. A TorrentDownloads result opened an HTTPS detail page and file-list preview terminated the engine. Review the current preview implementation and pinned metainfo reader; implement a focused defensive fix that returns a normal user-visible error for unsupported content. Preserve valid metainfo previews, explicit Add confirmation and existing downloads. Use the corrected real-engine APK on the named ARM64 AVD and a benign local HTML page plus owned valid metainfo. Check through the normal UI that the error leaves the same engine process authenticated and responsive, an unrelated transfer can continue, preview adds no torrent, and the valid file still previews and adds on confirmation. Record the APK hash, before/after evidence, scope and remaining limitations in the implementation log, push the scoped changes and verify origin/main.

### UI-7 completed-file export (queued)

Implement UI-7 from docs/UI-PLAN.md sections 5.7 and 6.4 on current main. Let the user export completed files from torrent Details to a folder chosen with the Android system picker, with progress, cancellation, conflict handling and recovery from revoked permission. Preserve the source for seeding. Use the existing ARM64 AVD and an owned fixture or completed open film. Demonstrate export through the normal UI, find the exported file outside the app and independently verify its size and SHA-256 against the source. Record the APK, device result and any remaining limitations in the implementation log. Push the scoped commit and verify origin/main.

### Download integrity through restart (reviewed December 1)

Use main and the checkpoint-3 real-engine APK on the named 4 KB ARM64 AVD. Read the checkpoint-3 handoff, disk-recheck and post-repair evidence before making changes. Establish when the earlier file was last known good and whether the comparison used the same profile, path, metainfo and fully stopped writer. Distinguish an app defect from a fixture or evidence problem only when the evidence supports it.

Use a new disposable owned multi-piece peer fixture and the normal Android Add flow. Pause the seeder or rate-limit it to leave the download partially complete. Perform an in-app graceful Stop, restart in a new engine PID, and finish the same torrent. Record resume progress and destination. Independently compare the device bytes and pieces against the fixture after completed writes and graceful shutdown, then after another normal launch/stop. Capture baseline hashes for existing files and leave them intact. If a mismatch appears, preserve evidence before recheck or repair, isolate the first failing transition and apply a focused fix if justified. If it does not recur, record the exercised sequence and leave the historical cause open. Publish a scoped handoff, the APK hash, and any justified changes. Push and verify origin/main.

### Packaged search and managed trackers (reviewed December 1)

Implement on main with Codex 6.2 Sol. Resume the existing worker from reviewed checkpoint 1 at 3b5134d. Inspect and preserve the uncommitted provider and Plugins UI changes. Step 1 already passed for TorrentsCSV and Big Buck Bunny on the AVD. Verify fresh first-launch behavior on the expanded APK. Use PLAN.md sections 10–11, sources/plugins.json and the existing authenticated Android Add flow. Ship installable APK checkpoints in this order.

1. Deliver one complete user flow on the named ARM64 AVD. Package the on-device Python runtime and one reviewed direct provider with its dependencies and notices. From a clean install, open Search, query, show title, provider, size and reported seeds/peers, sort by seeds, select a result, confirm Add, and download through the Android core. Display unknown counts explicitly. Show quality or edition information supplied by the result title or provider. Support provider categories where available.
2. Expand the offline starter pack to all eligible passing shortlist providers (release target at least five of nine). Record actual coverage for movies, books, TV seasons and games, and reasons for exclusions. Add a Plugins screen to list, enable, disable, install additional compatible providers from a reviewed catalog or local file via SAF, and remove them. Show source and trust information before installation. Demonstrate one additional provider installed and searched from the app, and persistence of user choices across restart and upgrade.
3. Ship a reviewed, versioned public tracker snapshot available offline on first launch. Fix application to metadata-pending and existing torrents before enabling default HTTPS refresh. Apply and replace only managed entries on confirmed-public torrents, preserve original/user entries and tiers, respect per-torrent opt-out, retain the last valid snapshot on failure, and expose refresh and disable controls. Prove startup refresh and report daily-trigger evidence separately.
4. Keep the existing Thor title-search evidence. For the next media check, search for a single short Modern Family episode by season and episode number. Use a BitTorrent release authorized for distribution if available. Otherwise record the search outcome and complete a short, openly licensed episode or film returned by a provider. Record the actual title, provider, reported seeds, connected seeds, completion, piece verification and device file. Use an isolated fresh profile and preserve earlier downloads.

Publish each working checkpoint with APK hash/location, concise device results and remaining work in docs/IMPLEMENTATION-LOG.md. Commit and push scoped changes and verify the remote SHA. Continue across checkpoints while progress is possible.

### Search and automatic tracker baseline (reviewed November 29)

Use the existing real-engine APK (7067de6d…) on qbt-tooling-api35-arm64. Record installed hash and authenticated versions. Inspect the normal UI first and distinguish API-only behavior. Preserve the profile and earlier downloads.

- Search. Inspect the packaged runtime and authenticated search/plugins inventory. If an enabled provider exists, run one benign query on Android. Record job status and a result attributable to the provider. If a reviewed synthetic provider already has a supported import path, report its results separately from out-of-box search. With no executable provider, record the first missing prerequisite and continue.
- Trackers. Record the effective enable flag and whether a source is configured before editing preferences. Compare with pinned defaults and PLAN.md section 11. Using owned fixtures and a controlled HTTPS source with normal certificate validation, check whether a normal launch automatically fetches a recognizable list and applies it to eligible public torrents. Change the served list and repeat on a supported automatic trigger. Record fetch and application separately. Check existing and new public torrents, preservation of original trackers, and exclusion of private or metadata-pending torrents where feasible. Label manually configured runs opt-in. A startup fetch proves only that trigger. Record the daily timer as unverified unless observed.
- Restore changed preferences, remove only new fixtures, and verify cleanup and saved shutdown. Stop each probe at its first concrete blocker. Record observed passes, failures, blocked checks and the smallest implementation follow-up in docs/IMPLEMENTATION-LOG.md. Keep redacted evidence under ignored build/. Commit the scoped handoff and any needed fixture tooling, push main and verify the remote SHA. Product changes belong in a follow-up assignment.

### First peer magnet download (reviewed November 29)

Use the existing real-engine APK on the named 4 KB AVD. Run an isolated host seeder for owned content, preferably reusing the host fixture tooling. Use a new infohash and unused app-owned destination so previously cached metadata or completed bytes cannot satisfy the run. Add a magnet through the normal Android UI, explicitly confirm it, obtain metadata and download solely from the controlled BitTorrent peer. Exclude HTTP metadata and web seed fallbacks. A controlled tracker or explicit peer endpoint is sufficient; record which mechanism was used. Verify progress, completion, device-side size and SHA-256 against the host source, plus seeder-side evidence of payload upload. Keep the user's desktop qBittorrent profile and earlier fixture results intact. If blocked, fix the first failing boundary and retry. Commit scoped tooling or product fixes, record the handoff and push main with the verified SHA.

### M4-storage-reconcile (queued)

Continue on main from a5e2a45. In EngineService, an ambiguous save_path update can leave the cached effective path different from the engine. Add a deterministic regression: start at internal, have the engine apply external but lose the reply or fail its authenticated read-back, then reselect internal before retry. Verify the engine, persisted choice and displayed effective path converge on internal without restarting. Reconcile the latest available selection against authenticated engine state after uncertainty; preserve bounded retries, shutdown and existing torrent locations. Run the focused regression, both JVM suites, lint and the existing named-AVD storage-root verification on the final staged APK. Distinguish injected failure evidence from live results. Record the handoff and APK hash, commit, push main and return the verified SHA.

### M4-storage-roots (reviewed November 29)

Implement the download-root portion of PLAN.md M4 and docs/UI-PLAN.md section 6.4 on main. Reconcile QbtApplication.savePaths, EngineService, config/JNI path validation, Settings, Add and Details around the same approved app-owned roots. On a fresh profile prefer mounted app-specific external downloads, with internal downloads as fallback. Preserve existing choices, torrent paths and files across upgrades and explicit restart. Show the effective path and available space, allow selection only among available app-owned roots, and handle a missing selected volume visibly without moving data. Keep credentials, profile and resume data private. Verify the effective save_path via the authenticated engine after a UI change and a fresh-process restart, restore the original selection, and use deterministic tests for unavailable storage and path rejection. Record the APK hash, commands, results and outstanding storage gates. SAF export and transfer/phone qualification are separate packages. Commit, push main and return the verified SHA.

### M4-network-policy-startup (reviewed November 29)

Continue on main from the published network-policy implementation. Ensure the native Android session starts with the policy hold active before torrent restoration can resume libtorrent. Explicitly reconcile the first Android decision, including an initially allowed network; retain the hold for unknown or disallowed networks and handle failed acknowledgments idempotently. Preserve independent manual pauses, individually stopped torrents and desktop behavior. Add deterministic tests for delayed first observation and first allowed/blocked decisions. Exercise cold start on an already connected but disallowed link and an allowed link on the named AVD. Record native hold/resume ordering through restoration and authenticated readiness; distinguish state evidence from measured payload traffic. Restore choices and radios, update the handoff and leave A11 phone qualification open. Commit, push main and return the verified SHA.

### M4-network-policy (reviewed November 29)

Implement PLAN.md M4 item 4 and docs/UI-PLAN.md sections 5.5 and 6.3 on main. Persist the app's Wi-Fi, cellular and metered choices, use the documented defaults, and evaluate the current default network when the engine becomes ready and when capabilities or preferences change. Follow the underlying network for VPN where observable and document unknown cases. Use the existing authenticated pauseSession/resumeSession calls. Resume only a pause owned by policy; preserve manual session and per-torrent pauses. Surface the effective policy state on Engine and Transfers. Exercise transitions, duplicate or stale callbacks, and failed API calls with deterministic tests; verify observable behavior with the genuine engine on the named AVD. Restore temporary settings and distinguish simulated transitions from device observations. A11 phone qualification remains pending. Record evidence, commit, push main and return the verified SHA.

### M4-lifecycle (reviewed November 29)

Implement the M4 foreground-service lifecycle slice. Inspect the existing dataSync timeout and stop path. Provide an in-app stop control while the engine is running, including when notification permission is denied. Exercise normal stop, background/return, rotation and budget timeout/resumable shutdown on the named 4 KB AVD. Use the genuine staged engine, record the APK hash, saved state, process exit and restart, and restore temporary emulator settings. Record which lifecycle and phone gates remain. Coordinate the baseline AVD with UI before publishing.

### UI-6-live (reviewed November 29)

Build the merged Log and Settings code with the real engine stage. Prepare repeatable app-level checks for authenticated Settings read, change one reversible preference, verify the engine re-read and restore the original value even on failure. Exercise live Log paging, redacted copy and a fresh-process restart with stale rows cleared. Use the named 4 KB AVD on main; the M4 worker has published its handoff. Use synthetic test data and redacted evidence; report any fixture-only cases separately. Fix scoped UI defects and return a pushed handoff.

### M3-16k-runtime (page-size worker, work/m3-16k-runtime)

Use the preserved c30c5527 APK in the main checkout's ignored build/review directory. Provision or use a separate API 35 ARM64 16 KB AVD and verify its name, serial and getconf PAGE_SIZE=16384 before installing. Add an explicitly targeted check without redirecting the baseline AVD tooling. Verify APK hash, authenticated versions, graceful saved shutdown and restart in a different engine process. Record the actual A19 result and any failing library or loader error. Keep the baseline AVD available for M4/UI.

### Search-consumer-proof (search worker, work/search-consumer-proof)

Exercise the seven committed consumer fixtures through the real pinned host C++ SearchHandler parsing and line-buffering code. Compare observed results with the preserved source-derived expectations, especially split UTF-8, empty columns and an unterminated final row. Keep the pinned tree pristine. Return the host command, discrepancies, unrun Android cases and verified remote SHA.

For each assignment, follow the worker handoff below, commit the scoped changes, push the assigned branch and verify its remote SHA.

## Historical assignments

## Next native assignment: M3-engine-start

```text
Implement M3-engine-start in the native checkout. Follow AGENTS.md, PLAN.md M3 and docs/NATIVE-BRIDGE.md. Retain the M2 compile/link baseline. Adapt the core to a loadable JNI library, package the required libraries, Qt plugins and resources, and wire one Qt lifetime to the existing unexported :engine service. Preserve private paths, verified TLS, authenticated loopback and the documented host/origin/CSRF protections. Verify the actual APK contents and, on the named AVD, authenticated v5.3.0 / Web API 2.16.2 identity, graceful shutdown and a fresh-process restart. Collect redacted evidence. Keep missing-library coverage and reconciled tooling expectations for each flavor. Document every unrun gate including 16 KB runtime if unavailable. Coordinate exclusive emulator use with UI-5. Leave transfers and phone work for later assignments. Commit, push and return the verified SHA.
```

## Independent UI assignment: UI-5

```text
Implement UI-5 in a separate worktree on work/ui-5 based on current origin/main. Follow AGENTS.md and docs/UI-PLAN.md sections 5.4, 8 and 9. Build the four Details tabs, their planned actions and visible-tab polling. Wire transfer-row navigation and UI-4 post-add navigation when the hash appears. Verify the pinned API contracts, fixtures, tab-specific tests and named-AVD UI evidence. Preserve the real-engine gate. Record the handoff and pending live checks, push work/ui-5 and return its verified SHA.
```

## UI-5-review

```text
Continue UI-5-review on work/ui-5 from 81e974a. When editing numeric share limits, round-trip the current share_limit_action and share_limits_mode from the pinned API. Handle missing values without overwriting existing settings. Add a test with non-default values that checks the submitted fields. Route retry and post-action refresh through the visible tab's lifecycle-owned polling so a delayed response cannot change another tab's error or peer rid, and an action finishing after STOP cannot restart reads. Use the coroutine testing skill from origin/main and deterministic delayed-response tests. Run the focused tests, JVM suite and lint. Coordinate any needed AVD time with M3. Update the UI plan and implementation handoff, push the branch and return its verified SHA.
```

## UI-6-settings

```text
Implement UI-6-settings. From the clean UI worktree, fetch origin and create work/ui-6-settings from origin/main. Follow AGENTS.md and docs/UI-PLAN.md section 5.5. Wire Settings navigation and implement the engine-backed speed limits and schedule, queue and share limits, and privacy controls. Verify keys, units, enum values and write semantics against pinned qBittorrent 5.3.0. Read preferences on open, send only changed keys in the json form field, re-read after saving and discard stale responses across engine restarts. Preserve unknown settings. Use labelled fixtures to test reads, writes, errors and session changes. Run JVM tests and lint, and coordinate any fixture AVD time with M3. Leave service/network policy, storage, Advanced WebView, Log and About for subsequent packages. Update the implementation handoff, push the branch and return the verified SHA and pending live checks.
```

## UI-6-settings-review

```text
Continue work/ui-6-settings from 1b9eddf in the current UI worktree. Fix two Settings integration cases before merge.

1. Bind Settings across RUNNING → stopped → RUNNING even when the real backend is absent. Ensure a gated destination invalidates outstanding Settings work. Exercise the actual route wiring with a held read/write across stop and restart on the same port. Verify that a late write completion cannot trigger an old-session re-read or display stale values.
2. Derive the outgoing preference keys from user edits. An untouched nonrepresentable value (for example a synthetic dl_limit of 1536 B/s) currently normalizes to 1024. Verify that opening or discarding leaves Save disabled, and editing only DHT posts only dht. Handle out-of-range incoming values without blocking unrelated edits; retain scheduler/limit pairing when that group is edited.

Follow the coroutine-testing skill. Run focused regressions, JVM suite and lint. Coordinate any device check with M3. Record results and pending live checks in the implementation log, push work/ui-6-settings and return the verified SHA.
```

## UI-6-log

```text
Implement UI-6-log in the clean UI worktree. Fetch origin and create work/ui-6-log from origin/main. Follow AGENTS.md and docs/UI-PLAN.md section 5.8. Wire navigation, verify log/main paging and severity flags against pinned 5.3.0, and reset the cursor and engine rows on a new engine session. Add source/severity filters, redacted copy/share and the bounded 2,000-entry app event history. Record existing app events through UI-side sources and leave hooks for future policy/export events. Preserve M3 worker ownership of native/service files. Test pagination, restart, history bounds and redaction with labelled fixtures and synthetic secrets. Run JVM tests and lint; coordinate named-AVD time with M3. Record live checks still pending, push the branch and return the verified SHA.
```

## Search protocol fixtures

```text
Implement search-protocol-fixtures in the prepared work/search-protocol-fixtures worktree. Read PLAN.md section 10. Locate the pinned qBittorrent source via sources/upstreams.json and the existing fetch tooling or verified sibling checkout. Trace nova3/novaprinter.py through SearchHandler::parseSearchResult and its line buffering. Build a small, offline, repo-owned fixture set for the future Android search adapter. Generate representative valid output using the actual reviewed upstream emitter, with synthetic data. Cover Unicode, missing optional fields, a split delivery and a malformed row. Derive expected consumer outcomes from the pinned C++ and label which were observed versus source-derived. Add a reproducible host check that catches drift; avoid duplicating the parser as the test oracle. Leave provider sites, APKs and AVDs untouched. Record commands, revision, fixture provenance and remaining Android checks in the handoff. Commit and push with git push -u origin HEAD, verify the remote SHA and return it.
```

## UI-6-log-review

```text
Continue UI-6-log-review on work/ui-6-log from 4a87536. Fix the shared log redactor: URL userinfo and quoted JSON credential fields currently preserve synthetic passwords and passkeys. Exercise redacted copy/share and persisted app events with these forms, escaped values and benign controls. Preserve paging and filters. Run targeted tests, JVM suite and lint, record what was actually exercised, push the branch and return the verified SHA.
```

## Worker handoff

Check the current branch, worktree and existing changes before editing. Preserve unrelated work. Use the assignment ID in local implementation commits. Update the runbook or contract you changed and append one concise dated section to docs/IMPLEMENTATION-LOG.md for every completed, interrupted or blocked package. Update docs/ACCEPTANCE-LOG.md when actually executing acceptance IDs. The coordinator owns priorities and docs/PROJECT-STATUS.md.

```text
## YYYY-MM-DD — <assignment ID> — <ready for review | partial | blocked>
Branch and starting revision; implementation commit(s) or working-tree changes:
Delivered and acceptance criteria met:
Skills applied and the check they informed (when applicable):
Verification: command, environment, exit/result, counts, redacted relative evidence path.
Failed or unrun checks and reason:
Next executable step; owner decision only if required:
```

Put large outputs under ignored build/. Keep the committed summary sufficient to review without those files. If code and handoff share one commit, identify it by subject in the handoff and return its hash after committing. End the chat with one receipt containing assignment ID, branch, final HEAD, outcome and log heading. Push each commit to origin on the current assignment branch. For a new task branch use `git push -u origin HEAD`. Verify the published SHA with `git ls-remote origin refs/heads/<branch>`. The coordinator integrates reviewed task branches into main and pushes the result. For an isolated worktree or remote Copilot session, include the branch or accessible diff so the coordinator can locate the work.

## Paste into the coordinator after a session

```text
Resume as project coordinator from docs/PROJECT-STATUS.md. Review the latest worker handoff and actual Git changes against its exit criteria, update the snapshot, and give me the next Opus prompt. Flag any decision needed from me.
```

Use the receipt if work landed outside the shared checkout. When a worker still has the assignment open, provide its ID and branch before requesting another dispatch.

# Dispatch waves 1–3 (2026-12-01 to 2026-12-02), moved from AGENT-KICKOFF.md

## Current dispatch (2026-12-02, wave 3)

Main `561758a` contains UI-R0, UI-R1, F1a, F2, TH-ID, N1 and Q1. S1 merged (7d8ef4d); baseline lease is free. Running: UI-R2 (Copilot). **Capacity on this Mac: two active builders plus one light session.** Both emulators crashed once at about 20:25 under memory pressure; keep the lite AVD off unless a lane holds its lease.

| Order | Prompt | Session | Load |
| --- | --- | --- | --- |
| merged | S1 plugin download path | Codex | done |
| running | [UI-R2 note](#ui-r2-note-running-ui-session) | Copilot UI chat | medium |
| now | [Q2 phase A](#q2-acceptance-on-the-new-app-id-and-tags) | Copilot Q chat | light (Python, no device) |
| now | [F1b resume](#f1b-resume-paused-f-chat) | Copilot F chat | medium, then baseline device check |
| now | [P1 provider pack refresh](#p1-personal-provider-pack-refresh) | Codex (the finished F2 session or a new one) | light to medium, needs network |

### UI-R2 note (running UI session)

```text
Coordinator: UI-R1 and F2 are merged into main (561758a). Before your UI-R2 handoff, rebase work/ui-r2 onto origin/main. F2 changed ui/search/SearchScreen.kt in one cross-lane commit: it now renders RankedSearchResult rows from data/search/SearchRanking.kt (merged duplicates list their other providers) and exposes three filters with tags search.category, search.hide_zero_seeds and search.minimum_size. Keep ranking and filtering in the data layer and keep those tags (or list renames in docs/UI-TEST-TAGS.md). Lane N's S1 will add a resolve step when a result is selected: keep selection as a single callback that receives the selected result, with no Add logic in the composable. Use the lite AVD only under your own lease, and stop it when done (adb -s emulator-5582 emu kill) to save memory.
```

### UI-R2 note 2 (after S1 merge)

```text
Coordinator: S1 is merged into main (7d8ef4d). Before your UI-R2 handoff, rebase work/ui-r2 onto origin/main again. S1 changed ui/search/SearchScreen.kt: `select` is now `suspend (SearchResult) -> Unit`, the screen holds `selected`/`downloadError` state while the engine resolves the result (shows "preparing download" text, disables result cards and run-search, and displays the provider's error message), and each result card has tag search.result.<index>. Keep that behaviour and those tags when restyling; restyle the preparing/error text as a proper progress row and error banner if you are touching that area. Do not move Add logic into the composable.
```

### F1b resume (paused F chat)

```text
Coordinator: resume F1b from the current worktree state when `./scripts/avd-mcp.sh lease` shows lane N has released the baseline AVD (about 21:08). Check `git status` first and do not discard uncommitted changes. Then:
1. Commit your work in progress, then rebase work/f1b-export-screen onto origin/main (561758a). UI-R1 merged the Details overflow item "Export files…" (details.menu.export_files) that navigates to "export/{hash}" and is enabled only for complete torrents with metadata; your exportDestinations must replace the placeholder for that route.
2. Fix a load-sensitive test from F1a: TorrentExporterTest.multiGibFileIsStreamedAndVerified hit runTest's default 1-minute timeout on merged main while the host was loaded (it normally takes ~18 s of CPU-bound SHA-256). Give that test an explicit runTest(timeout = 5.minutes) and keep the > Int.MAX_VALUE coverage.
3. Continue the F1b prompt (section "F1b export screen" in docs/AGENT-KICKOFF.md): goldens, JVM tests, then the baseline-AVD export evidence in your user 14 under your own lease. Run Gradle one build at a time and release the lease right after the device step.
```

### P1: personal provider pack refresh

```text
Lane F (search providers), assignment P1. Work alone in this session; do not spawn sub-agents. Needs network access. Start only when `./scripts/avd-mcp.sh lease` shows the baseline lease is not held by lane N for a native build (to keep one heavy job at a time); this task itself needs no emulator.

Create worktree ../torrent-harbor-providers on new branch work/p1-provider-pack from origin/main. Read AGENTS.md (review third-party source before running it; pin by immutable revision; preserve licenses), docs/AGENT-WORKFLOW.md, docs/handoffs/2026-12-02-F2.md (the audit), sources/personal-search.json, scripts/stage_personal_search.py and the "Torrent Harbor personal APK with the Mac provider pack" section of docs/IMPLEMENTATION-LOG.md.

F2's audit showed most personal providers produce no usable rows: eztv, torlock, torrentdownload and torrentdownloads errored on every probe; eztvx timed out; solidtorrents mostly errored; therarbg and torrentproject returned zero rows; bitsearch errored on 5 of 6 probes. Owner decision: disable bitsearch by default as F2 proposed.

1. For each failing provider, find its current upstream source (the plugin's own repository as listed on the qBittorrent search-plugins wiki). Record the upstream URL, latest version and commit. Review the diff against our pinned copy before running anything.
2. If a newer upstream version fixes it (re-run scripts/search_audit.py for that provider with the six F2 queries), update the pinned copy, version, SHA-256 and license notice in sources/personal-search.json and the staged files. If no working version exists, mark it retired: remove it from the default enabled set and from the staged pack, and keep a short reason in the manifest.
3. Apply bitsearch enabled=false. Leave animetosho, internetarchive, nyaasi and yts enabled unless the re-audit contradicts F2.
MVP goal (owner): most search plugins working with good results, for the owner's personal use only. So beyond repairing the existing pack, also evaluate other actively maintained public providers listed on the qBittorrent search-plugins wiki (prefer ones with magnet links and seed counts), and add those that pass the six-query audit, pinned by revision and SHA-256 as above. Target: at least 8 providers that return usable rows for most of the six queries. A distribution licence review is not needed for the personal MVP; record each provider's licence anyway.
4. Re-run the full audit with the final pack and show before/after per provider (aggregates only, no titles or URLs). Rebuild the personal stage with scripts/stage_personal_search.py into your worktree's build/ and verify the asset digests; do not touch the main checkout's stage.

Verify: python3 -m unittest for search_audit and the staging script tests. No device needed. Handoff docs/handoffs/<date>-P1.md with the provider table (kept / updated / retired, with reasons and pins). Push, verify the remote SHA with git ls-remote, end with the receipt.
```

### Earlier dispatch (2026-12-02, wave 2)

Main now contains TH-ID (app ID `io.github.aliannas2.torrentharbor`) and N1 (Boost/libtorrent RTTI exported; patch 0009 dropped). The AVD lease is self-service ([AGENT-WORKFLOW.md](AGENT-WORKFLOW.md#device-lease)): request it, keep working while queued, release it when done.

**Host load rule (24 GB Mac):** at most one heavy job at a time — the emulator run, a native stage build (`android_engine.py all`) or a full Gradle assemble. JVM/Roborazzi tests and host Python are light. Q1 is heavy now, so S1 starts its native build only after Q1 releases the lease.

Update 2026-12-02 19:55: UI-R1 reviewed (good; three items before merge). F1b, Q2, F2 and S1 have not started. **Every lane takes the AVD lease itself** (`avd_lease` tool or `./scripts/avd-mcp.sh lease request <lane> <note>`); nobody waits for the coordinator. Two AVDs exist: baseline (`emulator-5580`) and lite (`QBT_AVD=lite`, `emulator-5582`) for quick functional checks. The baseline lease is also the heavy-job token.

| Order | Prompt | Lane / session | Notes |
| --- | --- | --- | --- |
| now | [UI-R1 finish](#ui-r1-finish-existing-ui-session) | U, existing chat | light; device check on the lite AVD |
| now | [F1b export screen](#f1b-export-screen) | F, existing F1a chat | light; lite AVD for screen checks, baseline for the export evidence |
| now | [S1 plugin download path](#s1-search-plugin-download-path) | N, new chat | heavy build under the baseline lease |
| now | [F2 search quality](#f2-search-relevance-and-provider-audit) | F2, new chat | light, host only |
| after UI-R1 merges | [Q2](#q2-acceptance-on-the-new-app-id-and-tags) | Q, existing chat | phase A can start now from the UI-R1 tag table |

### UI-R1 finish (existing UI session)

```text
Coordinator review of UI-R1 (9757f95): good work, merges cleanly with main. Owner decision on deviations 1–3: accepted [edit if not]. Before I merge, on work/ui-r1:

1. Rebase onto origin/main (UI-R0 and F1a are merged there; keep F1a's data/export/**, strings_export.xml and manifest service).
2. Add "Export files…" to the Details overflow, in the Export .torrent / Copy magnet group, tag details.menu.export_files. It navigates to the existing route "export/{hash}" (currently a placeholder in QbtNavHost; lane F's F1b replaces the destination — do not build the screen). Enable it only when the torrent is complete (progress >= 1 and has metadata); otherwise show it disabled with the reason in its supporting text. JVM test that it navigates with the hash.
3. Overview "Save path" shows a raw /storage/... path. Show the human storage label (StorageLabel from UI-R0) plus the folder relative to that root as the tile value; keep the full path available via long-press copy. Re-record only the affected goldens.
4. Device check — take the lease yourself, do not wait for the coordinator: `/Users/emumba/projects/personal/qbittorrent-android/scripts/avd-mcp.sh lease request U "UI-R1 device check"` with QBT_AVD=lite for the lite AVD (emulator-5582), or the torrent-harbor-avd-lite MCP tools with lane "U" and your worktree path. Run `QBT_AVD=lite QBT_LANE=U ./scripts/dev.sh run`, `smoke`, the fake Details path, and `TorrentDetailsScreenTest` via `am instrument` (not Gradle connected*, which uninstalls). Take Details screenshots in light and dark. Release the lease right after.
5. Update docs/handoffs/2026-12-02-UI-R1.md (lite AVD noted as the device), push, verify the remote SHA, receipt. Then start UI-R2 (Add and Search, UI-REDESIGN sections 4 and 6) on work/ui-r2 from your UI-R1 head. Lane S1 will change what happens when a search result is selected (a resolve step before Add) and F2 adds a ranking data layer under data/search/: build the Search screen against SearchResult lists and a selection callback, and keep that logic out of the composables so their changes slot in.
```

### UI-R1 note (existing UI session)

```text
Coordinator: UI-R0 and F1a are merged into main. Continue UI-R1 on work/ui-r1. Before your handoff, rebase onto origin/main (F1a added data/export/**, strings_export.xml and a manifest service; keep them). In the Details overflow, add "Export files…" (tag details.menu.export_files) that navigates to the existing route "export/{hash}"; lane F's F1b replaces that placeholder destination with the real screen, so do not implement the screen. Keep "Export .torrent" as its own item. Take the AVD lease only for device checks and release it right after.
```

### F1b export screen

```text
Lane F, assignment F1b, in the same chat as F1a. Your F1a work is accepted and merged. Create a new branch work/f1b-export-screen from origin/main in ../torrent-harbor-feature (UI-R0's design system is on main now).

Build the export screen on UI-R0 components (HarborScaffold, HarborTopBar, SectionHeader, PreferenceRow, StateChip, LoadingState/EmptyState/ErrorState, ConfirmSheet) under ui/export/**:
- Route "export/{hash}". Expose NavGraphBuilder.exportDestinations(...) in your package and replace the placeholder in QbtNavHost.kt with one cross-lane commit (remove "export/{hash}" from the placeholder list, call your function). Lane U adds the Details menu entry "Export files…" in UI-R1; do not edit Details.
- Content: torrent name and total size; destination row showing the remembered folder by display name (never a raw path or package name) with Change; conflict policy (Keep both default, Skip, Replace — Replace confirmed in a ConfirmSheet); Export primary button in a bottom bar; progress with phase (Preparing/Copying/Verifying), bytes and Cancel; result with file count and size, "Open folder" if the provider supports it.
- Use ACTION_OPEN_DOCUMENT_TREE with an initial-URI hint for Documents. Android refuses the storage root and Download as tree roots: explain that inline and suggest a subfolder or Documents.
- Map every ExportRecovery to a clear message and action (choose destination, retry, none). Not-complete torrents show why export is unavailable.
- Strings in res/values/strings_export.xml; tags export.* recorded in docs/UI-TEST-TAGS.md (cross-lane line). Remove the debug-only ExportDebugActivity only if the new screen covers its test use; otherwise keep it.

Tests: Roborazzi goldens (light, dark, font 1.3) for idle with destination, no destination, running, succeeded, each recovery class, and the Replace confirm sheet; JVM tests for the screen state mapping. Take the lease yourself whenever you need a device (do not wait for the coordinator). Use the lite AVD (QBT_AVD=lite / torrent-harbor-avd-lite) for screen iteration. For the export evidence use the baseline AVD and your user 14: export the F1a fixture through the screen and record checksums as before. Release each lease right after. Handoff docs/handoffs/<date>-F1b.md, push, verify remote SHA, receipt.
```

~~Q1 continue~~ is done; its prompt is kept below for the record.

### Q1 continue (existing session)

```text
Coordinator update for Q1. The AVD lease is now self-service and enforced. You hold it until the time shown by `./scripts/avd-mcp.sh lease` (main checkout); lane F is queued. Finish the current acceptance run on 4b69c85 as the "before" baseline; do not restart it. If you need more than the remaining time, run `./scripts/avd-mcp.sh lease renew Q` (max 30 min while others wait).

When the run ends:
1. Release the lease immediately: `/Users/emumba/projects/personal/qbittorrent-android/scripts/avd-mcp.sh lease release Q`. Lane F gets it automatically.
2. Rebase work/q1-baseline onto origin/main. Main now has TH-ID (app ID io.github.aliannas2.torrentharbor, drivers target the current Android user via dev.current_user()/run_as()) and lease enforcement in dev.require_emulator (set QBT_LANE=Q for device scripts). Keep scripts/acceptance.py as a new file and take main's versions of dev.py/engine_device.py, adapting acceptance.py to them.
3. Rerun only the host unit tests after the rebase. Do not rerun the device suite on the new ID now; record it as the first item for the next Q run.
4. Write docs/handoffs/<date>-Q1.md (template in docs/AGENT-KICKOFF.md) with per-step PASS/FAIL, the APK SHA-256, the screenshot baseline path and the text-selector inventory. Push work/q1-baseline, verify the remote SHA, end with the receipt.
```

### F1a continue (existing session)

```text
Coordinator update for F1a. Your handoff is reviewed as a good partial: the code is accepted in principle pending the device check. The baseline AVD is free now (your earlier queued turn expired unused): request it first with the avd_lease tool (action request, lane F, note "F1a SAF export", minutes 45) or `/Users/emumba/projects/personal/qbittorrent-android/scripts/avd-mcp.sh lease request F F1a SAF export`. Before building, rebase work/f1-export onto origin/main (TH-ID merged: the app ID is now io.github.aliannas2.torrentharbor; ExportDebugActivity's component uses the new <appId>) and rerun the focused JVM tests.

Once the lease is yours:
- Build realEngine in your worktree with -PqbtEngineStage, -PqbtPythonStage and -PqbtPersonalSearchStage pointing at the main checkout's build/m2-android/engine-stage, build/packaged-search/python/stage and build/torrent-harbor/personal-stage (read-only). Note: main's engine stage predates N1; that is fine for export.
- Use the torrent-harbor-avd tools with lane "F" and worktree "/Users/emumba/projects/personal/torrent-harbor-feature" (or QBT_LANE=F for scripts). Use your own Android test user; do not touch users 12 (old profiles) or 13 (lane Q's profile).
- Run the "Next executable step" from your handoff, then release the lease at once (avd_lease action release, lane F).

Update docs/handoffs/2026-12-02-F1a.md with the redacted device result, push, verify the remote SHA, end with the receipt.
```

### UI-R0 fixes, then UI-R1 (existing UI session)

The owner approved UI-R0 on 2026-12-02 and accepted deviations 1–7. Paste as is.

```text
Lane U. Owner decision on UI-R0 (2026-12-02): approved, all deviations 1–7 accepted. In ../torrent-harbor-ui on work/ui-r0:

1. Rebase onto origin/main (TH-ID and N1 merged). Resolve tests/test_dev_launch.py by keeping both TH-ID's ApplicationIdTest and your wait_tag tests; keep main's lease check in dev.require_emulator.
2. Fix three review findings, then re-record only the affected goldens:
   - Transfers: the FAB overlaps the last row's progress bar and overflow button. Add bottom content padding to the list (FAB height + spacing) so the last row is fully visible above it.
   - Engine: "Download folder" shows a raw path. Use the human storage label (UI-REDESIGN section 2) as primary text, path only as secondary text in Settings → Storage.
   - Fixture/preview data shows Web API 2.13.1; use the pinned 2.16.2 so goldens do not show a wrong version.
   - Q1 defect 1 (docs/handoffs/2026-12-02-Q1.md): with sort "Added on, descending", a newly added torrent's row stays above the viewport. Keep the list pinned to the top when new items arrive at index 0 while the user is at the top (LazyListState), with a JVM test.
   - Q1 defect 2: system Back from Add keeps a rejected input, so reopening Add shows the stale file; only Cancel calls AddTorrentViewModel.cancel(). Make Back (BackHandler or navigation pop) clear it the same way, with a test.
   Q1's "before" screenshots are in the QA worktree: /Users/emumba/projects/personal/torrent-harbor-qa/build/qa/baseline-4b69c85/ (ignored, local only).
3. Run the JVM + Roborazzi suites for both flavors and lint. Request the AVD lease (avd_lease, lane U, ~20 min; you will be queued behind F and possibly N) for `QBT_LANE=U ./scripts/dev.sh run` and `smoke` and the fakeEngine instrumentation classes listed in your handoff; work on step 4 while queued; release when done.
4. Then start UI-R1 (Details) per docs/UI-REDESIGN.md sections 4 and 6 on a new branch work/ui-r1 from your rebased work/ui-r0 head: top bar with two-line title, Start/Stop toggle and grouped overflow; header card; Overview/Files/Trackers/Peers tabs; 2-column StatTile grid; Delete as a confirmation sheet with "also delete files" off by default and error colour. Goldens for all four tabs and the delete sheet in light, dark and font 1.3. Keep existing Details tests passing and record tag changes in docs/UI-TEST-TAGS.md.

Hand off UI-R0 (updated docs/handoffs/2026-12-02-UI-R0.md) as soon as steps 1–3 are pushed, so the coordinator can merge it while you work on UI-R1. Push each branch and verify remote SHAs.
```

### Q2: acceptance on the new app ID and tags

```text
Lane Q, assignment Q2. Your Q1 work is accepted and merged into main (16/16 PASS). Keep user 13 as lane Q's dedicated test profile (owner default; say so in the handoff if that changes). Create a fresh branch work/q2-tags from origin/main in ../torrent-harbor-qa.

Phase A, now (light, no device):
1. Read docs/UI-TEST-TAGS.md on main (UI-R0 and UI-R1 tags, with the rename tables, plus F2's search.* filter tags) and prepare the acceptance.py migration from visible text to resource-id tags (testTagsAsResourceId) for every selector in your inventory. Keep a text fallback only for system UI (DocumentsUI) and for strings that are themselves the assertion (rejection messages, states). Add a unit test that every selector acceptance.py uses resolves to a tag in UI-TEST-TAGS.md.
2. Build the missing A05 fixtures on the host: owned v2-only and hybrid torrents served by the existing fixture server, and add A05 to acceptance.py.
3. Write the step for A13 (export) against F1a's ExportDebugActivity hook so it can run as soon as F1a and F1b land; mark it BLOCKED until then.

Phase B (UI-R1 is merged; start after lane N releases the baseline lease — check `./scripts/avd-mcp.sh lease`):
4. Rebase, build the real-engine APK (new app ID io.github.aliannas2.torrentharbor.debug; main's stages read-only, but the engine stage must include N1 — main's build/m2-android/engine-stage predates N1, so take the AVD lease first (avd_lease, lane Q, 90 min — it is also the heavy-job token) and build the stage in your own worktree with `python3 scripts/android_engine.py all`; never rebuild the main checkout's stage), and run the full acceptance in user 13 with QBT_LANE=Q. Release the lease right after.
5. Append a dated run section to docs/ACCEPTANCE-LOG.md and write docs/handoffs/<date>-Q2.md, including the per-step result on the new ID, the tag migration coverage, and screenshots of the new shell for comparison with baseline-4b69c85.

Push work/q2-tags (Phase A may be pushed as a partial handoff first), verify the remote SHA, end with the receipt.
```

### F2: search relevance and provider audit

```text
Lane F2 (search quality, new session). Create worktree ../torrent-harbor-search on new branch work/f2-search-quality from origin/main. Read AGENTS.md, docs/AGENT-WORKFLOW.md (lane F rules), docs/PROJECT-STATUS.md, sources/personal-search.json and the "Torrent Harbor personal APK with the Mac provider pack" section of docs/IMPLEMENTATION-LOG.md (grep for it). Open the testing-coroutines-with-runtest skill if you touch the polling.

Owner report: after the last personal APK build, search results were less relevant than hoped and several plugins misbehaved. Your job is the measurable relevance half; lane N's S1 fixes the plugin download path.

1. Provider audit on the Mac host, no device: run each of the 14 personal providers plus the reviewed starter pack through the pinned nova2 runner from build/packaged-search/python/stage (or the pinned Python in .deps), with 6 fixed queries chosen to cover a film, a TV episode (S01E01 form), a Linux ISO, an anime title, software, and a music album. Record per provider: reachable or error, result count, share with seeds known, share of links that are magnet / .torrent / detail page (needs plugin download), median latency, and whether the top 10 rows contain all query tokens. Commit the harness as scripts/search_audit.py with a unit test for its scoring; keep raw output in ignored build/f2/. Do not commit result titles or URLs; the handoff gets aggregates only.
2. Ranking in a new data layer, not in the screen: android/app/src/main/kotlin/org/qbittorrent/android/data/search/ (SearchRanking.kt and a small SearchRepository if needed). Pure, unit-tested functions for:
   - query-token match score (case/diacritic-insensitive, separators normalised, SxxEyy and year tokens weighted);
   - de-duplication across providers (same infohash from magnet, else normalised name + size within 1%), keeping the best-seeded copy and listing other providers;
   - default order: match score, then seeders (unknown seeds ranked below known), then size sanity;
   - filters the UI can offer: hide results with 0 known seeds, minimum size, category.
   Defaults should be chosen from the audit numbers; state them in the handoff.
3. Wire it in with one cross-lane commit that changes SearchScreen.kt only enough to consume the ranked list and expose the filters minimally (lane U restyles Search in UI-R2). Do not change the Add flow; S1 owns result download.
4. Recommend which providers to enable by default from the audit (reliability and relevance), as a proposed sources/personal-search.json change in the handoff, not applied.

Verify: focused JVM tests and lint for both flavors, `python3 -m unittest` for the audit harness. No device is required; if you want one live check, request the lease (avd_lease, lane F) and release it after. Handoff docs/handoffs/<date>-F2.md with before/after relevance for the six queries (aggregate metrics: top-10 token-match rate, duplicate rate, rows with known seeds). Push, verify the remote SHA, end with the receipt.
```

### S1: search plugin download path

```text
Lane N, assignment S1. Start now with steps 1–2 (reading, host reproduction, writing the patch). Take the AVD lease (avd_lease, lane N) before the heavy native stage build (`android_engine.py all`): the lease is also the heavy-job token, so you may wait in the queue behind lane Q; note that main now has N1's RTTI export change, so rebuild the stage in your own worktree. Create worktree ../torrent-harbor-s1 on new branch work/s1-plugin-download from origin/main. Read AGENTS.md, docs/AGENT-WORKFLOW.md (lane N), docs/NATIVE-BRIDGE.md, the "Search result preview error handling" section of docs/IMPLEMENTATION-LOG.md and the qbt-native-engine skill.

Q1 also observed fetchMetadata returning 202 for an HTML link with the failure path left uninspected; include it. Problem (coordinator finding, verify it first): tapping a search result passes item.fileUrl straight to Add (ui/search/SearchScreen.kt select(item.fileUrl)), and Add uses torrents/fetchMetadata. Providers whose results are detail pages, or that need their own download_torrent() (nova2dl), therefore fail with "not a valid torrent" or never resolve. Desktop qBittorrent runs the plugin downloader. Pinned 5.3.0 has search/downloadTorrent (src/webui/api/searchcontroller.cpp downloadTorrentAction), but it adds the torrent immediately and ignores the plugin's errorMessage, which would bypass Torrent Harbor's explicit preview-then-Add confirmation.

Deliver:
1. Reproduce with the personal pack on the host or AVD: list which of the 14 providers return detail-page URLs or require download_torrent, and show the current failure for each class (redacted).
2. A minimal engine patch (new numbered patch under native/patches/qbittorrent/) adding a resolve-only Web API action, e.g. search/prepareDownload(torrentUrl, pluginName) → {source: magnet or engine-private .torrent path, error}, run through SearchPluginManager::downloadTorrent with its timeout, which never adds. Magnets pass through unchanged. Errors (plugin failure, timeout, non-torrent body) come back as HTTP 4xx with the plugin's message. Temporary files live in the engine's private dir and are deleted after Add or cancel. Keep auth, CSRF and Host checks; validate pluginName against installed enabled plugins.
3. App side (cross-lane commit, data layer only): SearchApi.prepareDownload and a resolver used when a result is selected, so the Add preview receives the resolved magnet or file and the existing confirmation stays mandatory. Keep the UI change to the minimum hook; UI-R2 restyles it.
4. Tests: unit tests for the patch application and API client; a host or device check with an owned loopback provider that returns (a) a direct .torrent, (b) a detail page resolved by download_torrent, (c) a failing download — preview appears for (a)/(b) without adding, (c) shows the plugin error, engine PID unchanged throughout. Then one live provider from the personal pack that previously failed.

Request the lease (avd_lease, lane N) for device steps; the AVD is at its 4-user limit, so use user 12 (old-ID profiles only; the new-ID app has a fresh profile there) and leave users 13 (Q) and 14 (F) alone; release when done. Handoff docs/handoffs/<date>-S1.md with the provider classification, the APK SHA-256 and per-case results. Push, verify the remote SHA, end with the receipt.
```

### Earlier dispatch (2026-12-01, wave 1)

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

# Archived multi-lane prompts (finished by 2026-12-08)

### P2: search provider quality

```text
Lane P (search providers), assignment P2. Codex session, standing specialist for search plugins. Work alone; do not spawn sub-agents. Worktree ../torrent-harbor-providers (create it if missing), branch work/p2-search-quality from origin/main. First read AGENTS.md, docs/AGENT-WORKFLOW.md ("Host resources"; never run `./gradlew --stop`), the F2, P1, F3, N4 and PH2/PH3 handoffs, sources/personal-search.json, scripts/search_audit.py, scripts/stage_personal_search.py, PythonRuntime.kt (bundled and disabled provider lists) and native/patches/qbittorrent/0006 and 0007.

Goal: Torrent Harbor finds more relevant, well-seeded, directly downloadable results (magnet or .torrent) for films, TV, anime, software, Linux images and music, within the 15 s per-provider Nova cutoff.

Coordinator host audit, 2026-12-07 (scripts/search_audit.py, six F2 queries; build/c-audit-20261207 in the main checkout): working well: Pirate Bay (5/6 queries matched, 175 rows), Snowfl (6/6, 68), Internet Archive (6/6, 231 rows but .torrent links and no seed counts), TorrentsCSV (5/6, 30); specialists working: Nyaa.si (825 anime rows), Anime Tosho (75), NekoBT (50); weak: Bitsearch (3 errors and 1 partial of 6), YTS (1 row, plain HTTP link instead of a magnet); broken: LimeTorrents (6/6 timeouts on the host, though it returned rows on the phone on 2026-12-03), AcademicTorrents (0 rows, disabled by default), Debian catalog (6/6 timeouts); Jackett needs user configuration. Retired: EZTV, EZTVx, SolidTorrents, TheRARBG, Torlock, TorrentDownload(s), TorrentProject. Rerun the audit yourself before changing anything; this snapshot is host evidence, not phone evidence.

Work, one provider per commit:
1. Fix or replace weak and broken providers: Bitsearch errors, LimeTorrents timeouts (mirror or parser), YTS magnets and full result lists through its public API, Internet Archive seed and size data, the Debian catalog timeout. For each retired provider, check whether upstream (qbittorrent/search-plugins and the wiki's unofficial list) has a newer working version.
2. Find new sources that cover the gaps, broad general sources first, then TV and music specialists. Prefer an existing maintained plugin pinned by immutable commit or file SHA-256, with a clear licence (MIT or GPL); record NOASSERTION honestly. Write our own plugin only for a site with a public JSON or RSS API, standard library only, following the nova2 plugin interface, and put our plugins under GPL-3.0-or-later.
3. Rules: review every third-party script before running it. Keep TLS verification on. No login credentials, cookies, CAPTCHA solving, Cloudflare or other anti-bot circumvention, and no proxies; a provider that needs these stays retired. Use only legal test queries (the audit's set, public-domain or Creative Commons titles). Never add a search result as a transfer. Keep new providers off by default unless they pass the bar below.
4. Bar to enable by default: in two audit passes, relevant full-token matches for at least 4 of 6 queries (broad) or repeated relevant rows in its niche (specialist), median under 8 s, no import errors, magnet or .torrent links, seeds reported. Report per provider before/after: status, rows, known seeds, matched queries, link kinds, median time.
5. Ranking and dedup belong to lane F (SearchRanking). Propose ranking changes in the handoff with audit data rather than editing them, except for a cross-lane commit the coordinator can review separately.
6. Verify: unit tests for audit, staging and protocol fixtures (`python3 -m unittest discover -s tests -p 'test_search*.py'` and test_stage_personal_search.py); the JVM SearchRankingTest and SearchAuditReplayTest with QBT_SEARCH_AUDIT_DIR pointing at your new audit (command in the F2 handoff); `search_audit.py --android-runner <your commit>` to time the aggregate Nova job. Host Python: ../torrent-harbor-search/build/f2/host-python/python.exe; qBittorrent source: ../torrent-harbor-native/.deps/qbittorrent; P1 pack inputs: ../torrent-harbor-providers/build/p1/final-input plus android/app/src/realEngine/assets/search. Keep raw audit output under build/ (ignored).
7. Emulator acceptance, required before the handoff (the phone is not available for this lane). Read .agents/skills/avd-screen-loop/SKILL.md and the Q3 handoff (APK inputs table). Take the baseline lease as lane P (`./scripts/avd-mcp.sh lease request P "P2 realEngine search check"`, or the torrent-harbor-avd MCP `avd_lease`); it is also the heavy-job token, so hold it for the Gradle assemble too. Build a realEngineDebug APK from your branch with the accepted engine stage (../torrent-harbor-native/build/m2-android/engine-stage, read-only), the main checkout's build/packaged-search/python/stage, and your pack restaged with stage_personal_search.py into your own build/p2/personal-stage. Do not rebuild the native stage. Boot qbt-tooling-api35-arm64 (emulator-5580) only if no emulator is running, and install your own build next to existing data with `adb -s emulator-5580 install -r`; never wipe, clear data or uninstall other builds. In the app: Search > Plugins shows each changed provider with the right enabled state; run the six audit queries plus one anime-category search with All providers; record time to first row and to Done, rows per provider, and per-provider warnings from the authenticated loopback API, and take a screenshot of each results screen. Upgrade check: an install over the previous main build keeps the user's enable/disable choices. Release the lease and stop the emulator you started as soon as device work ends. Lite AVD (emulator-5582) is for fakeEngine UI only and is not evidence for providers. Do not use the phone; list optional phone spot checks in the handoff for a later PH session.
Handoff docs/handoffs/<date>-P2.md with the before/after table, each pin and licence, what you retired and why, and remaining ideas ranked by expected gain. Push and verify with git ls-remote. Later P assignments (P3, P4…) continue from that list.
```

### PH4: release smoke on the phone

```text
Lane Q (phone), assignment PH4, after the PH3 soak is collected. Same phone rules as PH1–PH3. Branch work/ph4-phone from origin/main. Install R1's release APK (docs/handoffs/2026-12-07-R1.md: /Users/emumba/projects/personal/torrent-harbor-native/build/r1/Torrent-Harbor-1.0.0-mvp.apk, SHA-256 829e0b88…; verify the hash and signing certificate d62d50e0…) with `adb -s <serial> install`, next to the debug app; do not uninstall the debug app. Run R1's PH4 smoke list: launch, engine Running with specialUse, one search, add and complete a small legal torrent, export it, force-stop and relaunch to confirm the transfer is restored. Release-only checks: the app is not debuggable (`run-as` must fail), and the Log shows no credentials. Handoff docs/handoffs/<date>-PH4.md with a go/no-go for daily use; ACCEPTANCE-LOG section; push and verify.
```

### W1: product site on torrentharbor.annasali.cloud (done; moved to torrentharbor.org in W2)

```text
Lane W (web), assignment W1 (revised 2026-12-07: AWS subdomain instead of Vercel). Work alone; do not spawn sub-agents. Continue on work/w1-site in ../torrent-harbor-web (your static page in site/ is the starting point). No emulator or phone.

Goal: Torrent Harbor gets its own product site at https://torrentharbor.annasali.cloud, separate from the owner's portfolio, on the same AWS account and DNS zone.

Read first (read-only; do not edit that repo): /Users/emumba/projects/personal/annas_portfolio_devops: README.md, terraform/ (route53.tf, cloudfront.tf, s3.tf, github_oidc.tf, providers.tf, variables.tf) and .github/workflows/deploy.yml. Facts from the coordinator's review: Route 53 zone annasali.cloud; an ACM certificate in us-east-1 already covers *.annasali.cloud; CloudFront + private S3 with OAC; a security-headers policy (HSTS preload with subdomains, CSP, DENY frames); Terraform Cloud org "Boogey", workspace "portfolio-prod"; the account's GitHub OIDC provider already exists.

1. Site: keep site/ plain static HTML/CSS (no framework, tracking, analytics or external fonts/CDNs). Remove the Vercel files (vercel.json, .vercelignore). Keep content accurate to accepted handoffs, the qBittorrent attribution and "not affiliated" note, licences and source link, and synthetic-fixture screenshots only. Add a Download section that is off by default (see 4).
2. Infra, in this repo under web/infra/ as its own Terraform root, never touching the portfolio's state: Terraform Cloud org "Boogey", new workspace "torrent-harbor-web-prod"; data sources for the annasali.cloud zone, the existing *.annasali.cloud certificate and the existing GitHub OIDC provider; new resources: private S3 bucket (OAC, encryption, versioning), CloudFront distribution with alias torrentharbor.annasali.cloud, a URL-rewrite function, a security-headers policy matching the portfolio's, a Route 53 alias record, and an OIDC deploy role scoped to aliannas2/torrent-harbor main that can only sync the site prefix and invalidate this distribution. Run `terraform fmt` and `terraform validate`; do not run apply. Prepare `terraform plan` and ask the owner to approve before any apply.
3. CI: .github/workflows/site.yml in this repo: on changes to site/**, sync to the bucket and invalidate, through the OIDC role (no AWS keys in GitHub).
4. APK hosting, decided by the owner, not by you: the APK stays out of Git and CI (it needs local native stages). Write scripts/publish_apk.sh that uploads a given APK and its .sha256 to s3://<bucket>/download/ with Content-Type application/vnd.android.package-archive and Content-Disposition attachment, and prints the URL. Do not run it. In the handoff, put this decision to the owner: (a) no download yet; (b) private: the APK served only under an unguessable path, not linked from the page, noindex (obscurity, not security); (c) public after the provider-pack licence review and with the corresponding GPL source offered. Explain that the provider pack was approved only for personal use and several providers record NOASSERTION licences.
5. Check local access read-only: `aws sts get-caller-identity` and `terraform login` status; never print or commit credentials. If either is missing, list the exact owner action.
Handoff docs/handoffs/<date>-W1.md: page structure, screenshots, infra summary, the plan output summary, owner decisions (apply, APK option), and the commands the owner runs. Push and verify with git ls-remote.
```

### R1: personal release build

```text
Lane N, assignment R1. Work alone; do not spawn sub-agents. Branch work/r1-release from origin/main in ../torrent-harbor-native. Read AGENTS.md (no fixed upstream keys, keystores and credentials out of Git), docs/AGENT-WORKFLOW.md ("Host resources"), .agents/skills/qbt-native-engine/SKILL.md, android/app/build.gradle and the Q3 and PH3 handoffs. Goal: a signed, non-debuggable realEngine release APK for the owner's daily personal use, built from the same code PH3 accepted.

1. Gradle: enable realEngineRelease (fakeEngine release stays disabled). Application ID io.github.aliannas2.torrentharbor (no suffix), so it installs next to the debug build. versionCode 3, versionName "1.0.0-mvp". Keep minify and resource shrinking off for this MVP release (JNI NativeBridge and kotlinx.serialization would need keep rules; note that as a follow-up). Debug-only code (ExportDebugActivity and similar) must stay out of release; check the merged manifest.
2. Signing: generate a new owner-only upload key with keytool (RSA 4096, 30-year validity) at ~/.config/torrent-harbor/release.jks, outside every Git checkout, with a random password stored in the macOS login keychain (`security add-generic-password -s torrent-harbor-release ...`). Gradle reads the keystore path and password from ~/.gradle/gradle.properties or environment variables (QBT_RELEASE_*), never from the repo; with no signing inputs the release task must fail with a clear message, not fall back to the debug key. Record the certificate SHA-256 (not the password) in the handoff. Tell the owner, in the handoff and in your final message, to back up release.jks and the keychain entry: losing them means updates can no longer be installed over this app.
3. Build: take the baseline lease as the heavy-job token (lane N, 45 min). Reuse the accepted stages read-only: engine ../torrent-harbor-native/build/m2-android/engine-stage, Python from the main checkout's build/packaged-search/python/stage, personal pack ../torrent-harbor-qa/build/q3/personal-stage. Do not rebuild the native stage. Run `android_engine.py apk` against the stages (matches_stage), scripts/apk_page_size.py, `apksigner verify --print-certs`, and `aapt dump badging` (debuggable must be absent, specialUse service type and permission present). Run the JVM suite once for the release variant if it exists, otherwise for realEngineDebug. Release the lease. Never run `./gradlew --stop`.
4. Do not install on the phone or the emulator: the phone belongs to the PH session. In the handoff, give the APK path and SHA-256 and a short PH4 smoke list: install next to the debug build, launch, engine Running (specialUse), one search, add and complete a small legal torrent, export, restart. Note that the release app is a separate app with its own data; the owner can uninstall the debug build later.
Handoff docs/handoffs/<date>-R1.md; push and verify with git ls-remote.
```

### U-T1: test debt

```text
Lane U, assignment U-T1 (small). Branch work/u-t1 from origin/main in ../torrent-harbor-ui. 1) androidTest LiveSettingsLogTest still waits for open-settings, settings-back and log-back, removed in UI-R0 (Q3 finding 2): move it to the current shell and Settings-hub tags so acceptance LOG-REDACT can pass. 2) Apply popupResourceIds() to the remaining AlertDialogs (confirm-recheck and the other confirm-*/ *-input/ share-* dialogs listed in docs/UI-TEST-TAGS.md) so acceptance needs no text fallback; update UI-TEST-TAGS.md and tell lane Q which selectors can drop their fallback. JVM tests and assembling the androidTest APKs are enough; no emulator needed (lane Q runs LOG-REDACT next time). Handoff docs/handoffs/<date>-U-T1.md.
```

### Q3: MVP candidate build and emulator acceptance

```text
Lane Q, assignment Q3. Branch work/q3-mvp from origin/main in ../torrent-harbor-qa (commit or stash nothing of others; your Q2 work is merged). User 12 stays lane Q's profile; never switch or create users.
1. Build once (take the baseline lease as the heavy-job token, lane Q, 90 min): restage the personal pack from main's manifest (Bitsearch now enabled by default) with `python3 scripts/stage_personal_search.py ../torrent-harbor-providers/build/p1/final-input build/q3/personal-stage`; reuse N4's engine stage read-only from ../torrent-harbor-native/build/m2-android/engine-stage (main's native patches equal N4's; verify with `android_engine.py apk`), and the main checkout's build/packaged-search/python/stage. Assemble realEngine and fakeEngine debug plus androidTest APKs. Push a short partial handoff with the realEngine APK path and SHA-256 at once: PH3 is waiting for it.
2. Install in user 12 (`install -r --user 12`). With N4 the engine runs as specialUse on API 34+, so the dataSync budget no longer blocks it: confirm `dumpsys activity services <package>` shows the specialUse type, then run `--only CLEAN` and the steps Q2 left blocked (A07, A08, A14, SEARCH, SEARCH-REAL, THEME, LOG-UI, ADD-INPUT, LOG-REDACT).
3. F3 device checks: "Big Buck Bunny" keeps showing rows past 45 s and ends Done (no Failed); an Anime search sends only animetosho|nekobt|nyaasi; the same query within 5 minutes shows "Results from …" and Refresh works. Record search timings for the three PH1 queries.
4. N4 check: kill the engine process (`am force-stop`) after at least 2 minutes of an active owned download and confirm progress resumes from close to where it was.
Release the lease and stop the emulator when done. Append to docs/ACCEPTANCE-LOG.md; handoff docs/handoffs/<date>-Q3.md with a clear MVP verdict for the emulator.
```

### PH3: MVP candidate on the phone

```text
Lane Q (phone), assignment PH3, in your phone worktree on new branch work/ph3-phone from origin/main. Same rules as PH1/PH2.
0. If the PH2 soak is still running on Build B: collect it now as PH2 describes (whatever duration it reached) and record it in your PH3 handoff; the dataSync limit is already proven on the emulator, and N4 replaces it.
1. Wait until Q3's handoff on origin/work/q3-mvp names the MVP realEngine APK and SHA-256; verify the hash and install it with `install -r` (data kept). Confirm the engine service type is specialUse.
2. Search: rerun the three PH1 queries plus one anime query with all enabled providers; record first row, end time, rows and outcome (target: well under PH1's 26–45 s; no Failed). Repeat one query within 5 minutes to see the cached results.
3. Force-stop checkpoint: download a legal torrent for at least 3 minutes, force-stop, relaunch; record progress before and after (target: rollback of at most about a minute of transfer).
4. Soak, two sessions as in PH2: baseline now (service type, PID, battery), tell the owner the earliest collection time (+7 h), end your turn; collect when the owner reconnects. Target: engine still running after 7 h, no FGS timeout.
Handoff docs/handoffs/<date>-PH3.md with an MVP verdict for the phone; ACCEPTANCE-LOG section; push and verify.
```

### F4: find and open downloaded files

```text
Lane F, assignment F4. Work alone; do not spawn sub-agents. In ../torrent-harbor-feature, branch work/f4-open-downloads from origin/main. Read AGENTS.md, docs/AGENT-WORKFLOW.md (lane ownership, "Host resources", never `./gradlew --stop`), .agents/skills/avd-screen-loop/SKILL.md, data/DownloadStorage.kt, data/export/**, ui/details/** and the PH4 handoff.

Problem (owner, on the phone): downloaded files cannot be found. The engine saves under app-specific storage (/storage/emulated/0/Android/data/<package>/files/downloads, or internal files/downloads), which Android 11+ hides from file managers; Export copies files out but there is no way to open or browse them.

Goal: from any torrent, started or complete, the owner can open its destination folder and open completed files with other apps, without breaking the engine's file paths.
1. Add a read-only DocumentsProvider (`<package>.documents`, exported, guarded by android.permission.MANAGE_DOCUMENTS) whose root is "Torrent Harbor downloads" and exposes only the configured download roots. Canonicalise every document ID and refuse anything outside those roots (no symlink escapes, no profile, config or credential files). Supply MIME types, sizes and last-modified times. The system Files app then shows Torrent Harbor in its sidebar.
2. Torrent details menu: "Open folder" (any state) opens the torrent's content folder in the system Files app via ACTION_VIEW on the provider's document URI (DocumentsContract), falling back to the provider root, and to a clear message if no app handles it. "Open file" (completed single-file torrents, or a file tapped in the Files tab) uses ACTION_VIEW with a read-only URI grant through a chooser. Show the real save path in details with a copy action.
3. Settings > Storage: a short explanation of where files live and an "Open downloads folder" button. Do not add MANAGE_EXTERNAL_STORAGE or a public-folder save location in this package; list it in the handoff as an option for the owner to decide (trade-offs: broad permission, engine path and move-storage behaviour).
4. Ownership: the provider, intents and strings_downloads.xml are yours; the details-menu and Settings additions go in separate `cross-lane:` commits for lane U (keep existing test tags; add `details.menu_open_folder`, `details.menu_open_file`, `settings.open_downloads`). Register the provider in the manifest in a cross-lane commit.
5. Tests: JVM tests for document-ID containment (../, symlink, absolute paths, removed volume), MIME and child listing; Roborazzi for the new menu and Settings rows in light and dark; ViewModel tests for which actions are enabled per torrent state. Run the full realEngineDebug JVM suite once.
6. Device: baseline AVD under a lane F lease. Add a small legal torrent (Big Buck Bunny or Sintel from webtorrent.io), tap Open folder while downloading and after completion, confirm Files opens at the torrent folder, open the video with the default player, and check that the Files sidebar lists Torrent Harbor and cannot reach anything outside the download roots. Screenshots in build/f4/. Release the lease and stop the emulator you started. No phone: list exact phone checks for the PH session (vivo's Files app may differ).
Handoff docs/handoffs/<date>-F4.md; push and verify with git ls-remote.
```

### PH4 resume: release smoke on the phone

```text
Lane Q (phone), assignment PH4, resume. You may be a different chat from the one that started PH4: read docs/AGENT-WORKFLOW.md ("Owner phone" and "Host resources") and docs/handoffs/2026-12-03-PH1.md, 2026-12-07-PH3.md and 2026-12-08-PH4.md for the method and evidence layout. Phone rules: you are the only session that touches the phone; always `adb -s <serial>` (find the serial with `adb devices`, keep it out of Git and handoffs); never enter a PIN or unlock code (the owner unlocks); never uninstall, clear data or reset either Torrent Harbor package; no other apps. Evidence goes in ignored build/ph4/. Continue on work/ph4-phone, rebased on origin/main, in ../torrent-harbor-phone; read docs/handoffs/2026-12-08-PH4.md first. Precondition: the owner has plugged in and unlocked the phone; if `adb devices` does not list it, stop and say so.
1. Collect the existing Blue Marble fixture's state in the release app (progress, state, web-seed and tracker lists via the authenticated loopback API) before touching it. Find out why it stayed at 0%: check the web seed in the torrent's properties, the release engine's log, network and Wi-Fi state, and compare with the debug app adding the same .torrent. Fix nothing in code; record the cause or the narrowed hypothesis for lane N.
2. If web seeds are the problem, complete the smoke with a small legal torrent that has live peers instead (Sintel or Big Buck Bunny from webtorrent.io), so the remaining checks can run.
3. Owner report: adding torrents from Search "does not work" on the phone. Read the release app's Log screen for "Add failed" entries and report their exact text and times. Then reproduce once with a legal search (Big Buck Bunny): tap a result, record the time to the Add screen, whether Add is enabled, and what happens after tapping Add (transfer row, metadata, progress after 2 minutes).
4. Finish the open checks: export and verify the payload, force-stop and relaunch with the completed transfer restored, and the release Log credential check.
Update the PH4 handoff with a go/no-go for daily use and the add-from-search findings; ACCEPTANCE-LOG; push and verify with git ls-remote.
```

### P3: search provider follow-ups

```text
Lane P, assignment P3. Same rules, paths, enable bar and verification as P2 (prompt below and docs/handoffs/2026-12-08-P2.md), including the baseline-emulator acceptance under a lane P lease; no phone. Branch work/p3-search from origin/main in ../torrent-harbor-providers. Rerun the host audit first. Work, one commit each:
1. Proxy: the P2 providers and LimeTorrents build `build_opener(ProxyHandler({}))`, which ignores an HTTP proxy that qBittorrent passes to Nova (SOCKS is patched globally and still applies). Make every repository-owned provider honour qBittorrent's search proxy settings the way nova3 helpers do (prefer helpers.retrieve_url or the default opener), keep TLS verification, and add a contract test that fails on ProxyHandler({}).
2. NekoBT returned 0 rows in the Anime category on the emulator but 50 on the host; find out why (category mapping, routing or rate limit) and fix or document it.
3. Reliability: LimeTorrents read timeouts and Bitsearch HTTP 429 on music; check whether they track a query or category and add a bounded fix (backoff within the Nova budget, smaller first page), without increasing request volume.
4. Coverage: a searchable music source and a Linux distro catalog with real swarm counts, both from public APIs or maintained plugins with clear licences; keep them off by default unless they pass the P2 bar.
5. Hand lane F a short ranking proposal with data for the recency/release-version gap on Linux and software queries (P2 item 5); do not edit SearchRanking.
Handoff docs/handoffs/<date>-P3.md with the before/after table; push and verify with git ls-remote.
```

### R2: release build 1.1.0 (after U-B1 merges)

```text
Lane N (release), assignment R2. Work alone; do not spawn sub-agents. Precondition: `git log origin/main --oneline | grep -i "u-b1"` shows U-B1 merged; if not, stop and say so. Worktree ../torrent-harbor-native, branch work/r2-release from origin/main. Read AGENTS.md, docs/AGENT-WORKFLOW.md ("Host resources", never `./gradlew --stop`), .agents/skills/qbt-native-engine/SKILL.md and docs/handoffs/2026-12-07-R1.md (signing inputs and commands); repeat R1's method exactly with these changes:
1. versionCode 4, versionName "1.1.0". Same application ID and the same owner key (~/.config/torrent-harbor/release.jks, password from the keychain entry torrent-harbor-release via QBT_RELEASE_STORE_*, never printed or committed). An install over 1.0.0-mvp must work: check `apksigner` certificate SHA-256 is d62d50e0… as in R1.
2. Stages, read-only: engine ../torrent-harbor-native/build/m2-android/engine-stage (do not rebuild native), Python from the main checkout's build/packaged-search/python/stage, and the personal pack restaged from origin/main's sources/personal-search.json with scripts/stage_personal_search.py into build/r2/personal-stage (P3 inputs: ../torrent-harbor-providers/build/p3/personal-stage and sources/search). Confirm every packaged provider asset matches the manifest pins.
3. Take the baseline lease as the heavy-job token for the build and tests; run assembleRealEngineRelease, testRealEngineReleaseUnitTest (or realEngineDebug if no release test task), android_engine.py apk matches_stage, apk_page_size.py, apksigner verify --print-certs, aapt badging (not debuggable, specialUse, MANAGE_DOCUMENTS provider, REQUEST_IGNORE_BATTERY_OPTIMIZATIONS). Then a short baseline-AVD smoke under the same lease: install over a 1.0.0-mvp release if present (else fresh), launch, engine Running, one Big Buck Bunny search, Open folder from a torrent's Details, battery card shown. Release the lease; stop the emulator you started.
4. Output build/r2/Torrent-Harbor-1.1.0.apk and its .sha256. Do not install on the phone and do not publish; the coordinator publishes after the phone check.
Handoff docs/handoffs/<date>-R2.md with APK path, SHA-256, certificate, what changed since 1.0.0-mvp (P2, P3, F4, U-B1) and a PH5 phone checklist; push and verify with git ls-remote.
```

### U-B1: battery-optimization prompt

```text
Lane U, assignment U-B1. Work alone; do not spawn sub-agents. In ../torrent-harbor-ui, branch work/u-b1-battery from origin/main. Read AGENTS.md, docs/AGENT-WORKFLOW.md (ownership, "Host resources", never `./gradlew --stop`), PLAN.md ("Background execution": a battery exemption does not guarantee indefinite transfers), the PH3 and PH4 handoffs, MainActivity.kt and the Settings screens.

Owner decision 2026-12-08: the seven-hour soak is waived; instead the app asks the user to let it run in the background without battery restrictions, to reduce engine stops by Android and OEM battery managers (the owner's phone is a vivo X300 Pro, OriginOS 6, Android 16).
1. Manifest: add android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS (cross-lane commit; this is a sideloaded personal app, record the Play-policy caveat in the handoff).
2. On launch, after the engine screen is usable, if PowerManager.isIgnoringBatteryOptimizations(package) is false, show a dismissible in-app card or sheet (not a blocking dialog): why it matters (downloads pause when Android stops the app; they resume when you reopen it), "Allow" which fires ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS for this package, and "Not now". Re-check the state on resume and hide the card once allowed. "Not now" snoozes for 7 days; a "Don't ask again" choice stops it. Never show it on top of Add or export flows.
3. OEM step: after the system exemption, or if the intent is unavailable, offer "Open app battery settings" (ACTION_APPLICATION_DETAILS_SETTINGS for this package) with one line telling vivo/OriginOS users to set background power use to allow. No OEM-private intents or package names.
4. Settings: a "Background running" row showing Unrestricted / Restricted, with the same actions, so the user can change it later.
5. Copy says it reduces interruptions; it never promises unlimited background downloads. Strings in res/values/strings.xml. Test tags: `battery.card`, `battery.allow`, `battery.not_now`, `battery.never`, `settings.background_running`.
6. Tests: ViewModel tests for shown/snoozed/never/allowed states with a fake PowerManager wrapper and virtual time; Roborazzi light, dark and font 130% for the card and the Settings row. Device: lite AVD (fakeEngine) under a lane U lease for the system dialog flow (Allow, then return shows Unrestricted; Not now hides it); release the lease and stop the emulator you started. No phone: list the vivo checks for the PH session.
Handoff docs/handoffs/<date>-U-B1.md; push and verify with git ls-remote.
```
