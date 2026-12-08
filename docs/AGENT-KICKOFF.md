# Development sessions and coordinator handoff

Workflow: [AGENT-WORKFLOW.md](AGENT-WORKFLOW.md). Its lanes run in parallel, each in its own worktree. The coordinator reviews and merges. Git and the per-package handoff files under `docs/handoffs/` are the channel between chats. Earlier single-worker prompts are in [archive/AGENT-KICKOFF-HISTORY.md](archive/AGENT-KICKOFF-HISTORY.md).

For tooling blockers, follow [Autonomous tool installation](../AGENTS.md#autonomous-tool-installation).

Every prompt below assumes the session opens at `/Users/emumba/projects/personal/qbittorrent-android` (the main checkout) and creates its own worktree. Origin is `aliannas2/torrent-harbor`. Push with the `aliannas2` account token as earlier handoffs did.

## Open prompts (updated 2026-12-08, evening)

Paste only these. Finished prompts move to [archive/AGENT-KICKOFF-HISTORY.md](archive/AGENT-KICKOFF-HISTORY.md). Host rules: one emulator at a time; only the phone session touches the phone; never run `./gradlew --stop`.

| Chat | Paste | When |
| --- | --- | --- |
| Copilot lane U chat (worktree ../torrent-harbor-ui) | [U-B1](#u-b1-battery-optimization-prompt) | Already pasted and running; nothing to do |
| Copilot lane Q chat (did PH4) | [R2](#r2-release-build-110-after-u-b1-merges) | After the coordinator merges U-B1 (the prompt checks) |

Every other chat (Copilot F; Codex N, W, PH, P) is idle. PH5 (phone check of R2) follows R2.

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
