# Development sessions and coordinator handoff

Workflow: [AGENT-WORKFLOW.md](AGENT-WORKFLOW.md). Its lanes run in parallel, each in its own worktree. The coordinator reviews and merges. Git and the per-package handoff files under `docs/handoffs/` are the channel between chats. Earlier single-worker prompts are in [archive/AGENT-KICKOFF-HISTORY.md](archive/AGENT-KICKOFF-HISTORY.md).

For tooling blockers, follow [Autonomous tool installation](../AGENTS.md#autonomous-tool-installation).

Every prompt below assumes the session opens at `/Users/emumba/projects/personal/qbittorrent-android` (the main checkout) and creates its own worktree. Origin is `aliannas2/torrent-harbor`. Push with the `aliannas2` account token as earlier handoffs did.

## Open prompts (updated 2026-12-08)

Paste only these. Finished prompts move to [archive/AGENT-KICKOFF-HISTORY.md](archive/AGENT-KICKOFF-HISTORY.md). Host rules: one emulator at a time; only the phone session touches the phone; never run `./gradlew --stop`.

| Codex chat | Paste | When |
| --- | --- | --- |
| Copilot lane Q chat (Codex is out of limits) | [PH4 resume](#ph4-resume-release-smoke-on-the-phone) | When the phone is plugged in and unlocked |
| Codex "Improve search provider quality" | [P3](#p3-search-provider-follow-ups) | **Deferred** until Codex limits reset (keeps worker lanes at three) |
| Copilot lane F chat (the one that did F3, worktree ../torrent-harbor-feature) | [F4](#f4-find-and-open-downloaded-files) | Any time; emulator under lease |
| Copilot lane U chat (the one that did U-T1, worktree ../torrent-harbor-ui) | [U-B1](#u-b1-battery-optimization-prompt) | Any time; JVM first, emulator under lease |

Every other chat (Codex N, W, PH) is idle.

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

## New coordinator session

```text
You are the project coordinator for Torrent Harbor, the owner's personal Android app that embeds the real qBittorrent 5.3.0 engine. Main checkout: /Users/emumba/projects/personal/qbittorrent-android (origin aliannas2/torrent-harbor). Do not spawn sub-agents.

Read, in order: AGENTS.md, docs/PROJECT-STATUS.md (especially "MVP goal and order" and "Coordinator handover"), docs/AGENT-WORKFLOW.md, docs/AGENT-KICKOFF.md, .agents/skills/avd-screen-loop/SKILL.md. Then run the "Coordinator resume" checks in PROJECT-STATUS and `./scripts/avd-mcp.sh lease`.

Your job: review worker handoffs in docs/handoffs/ against their prompt's exit criteria and the actual diff; merge accepted branches into main (--no-ff) after rerunning the tests on the merged tree; push main; add one index line to docs/IMPLEMENTATION-LOG.md; keep PROJECT-STATUS and AGENT-KICKOFF current (AGENT-KICKOFF holds only open, self-gating prompts); give the owner short paste-ready prompts for the worker chats (Copilot and Codex in VS Code); flag only decisions that are the owner's; watch Mac load before suggesting parallel work. Do not write product code yourself; small integration, tooling or doc fixes are fine. Follow the MVP direction: working behaviour first, non-functional warnings are only counted. Security rules in AGENTS.md always apply.

Start by telling me: what is open, what you would merge next, and which prompts I should paste now.
```

After that, for a single handoff:

```text
Review the handoff <ID> on branch <branch> against its exit criteria and actual Git changes, merge if accepted, update the snapshot, and give me the next prompt for that lane. Flag any decision needed from me.
```
