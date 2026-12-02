# Development sessions and coordinator handoff

Workflow: [AGENT-WORKFLOW.md](AGENT-WORKFLOW.md). Its lanes run in parallel, each in its own worktree. The coordinator reviews and merges. Git and the per-package handoff files under `docs/handoffs/` are the channel between chats. Earlier single-worker prompts are in [archive/AGENT-KICKOFF-HISTORY.md](archive/AGENT-KICKOFF-HISTORY.md).

For tooling blockers, follow [Autonomous tool installation](../AGENTS.md#autonomous-tool-installation).

Every prompt below assumes the session opens at `/Users/emumba/projects/personal/qbittorrent-android` (the main checkout) and creates its own worktree. Origin is `aliannas2/torrent-harbor`. Push with the `aliannas2` account token as earlier handoffs did.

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

## Earlier dispatch (2026-12-02, wave 2)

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

## Earlier dispatch (2026-12-01, wave 1)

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

**Owner direction (2026-12-02): MVP for personal use first.** The first goal is a complete, working app on the owner's own phone, with most search plugins working, good search results and a good-enough UI. Only the owner uses it initially. For MVP work:
- Warnings that do not affect functionality (lint, deprecation, Gradle/AGP version notices, pre-existing warnings) are not fixed now. Do not spend time on them; just list their count in the handoff.
- Prefer working end-to-end behaviour over polish. Polish, accessibility passes, 16 KB devices and broader device coverage come after the MVP.
- The security rules in AGENTS.md still apply in full (loopback, authentication, TLS verification, no fixed credentials, no secrets in evidence).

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
Warnings: count only; detail only those that affect functionality (MVP rule above).
Next executable step; owner decision only if required:
```

Put large outputs under ignored build/. The committed summary must be enough to review without those files. End the chat with one receipt: assignment ID, lane, branch, final HEAD, outcome and handoff path. Push with `git push -u origin HEAD` and verify with `git ls-remote origin refs/heads/<branch>`. Never merge into main yourself.

## Paste into the coordinator after a session

```text
Resume as project coordinator from docs/PROJECT-STATUS.md. Review the handoff <ID> on branch <branch> against its exit criteria and actual Git changes, merge if accepted, update the snapshot and lease, and give me the next prompt for that lane. Flag any decision needed from me.
```
