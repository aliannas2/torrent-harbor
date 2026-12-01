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
