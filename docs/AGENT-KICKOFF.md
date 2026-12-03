# Development sessions and coordinator handoff

Workflow: [AGENT-WORKFLOW.md](AGENT-WORKFLOW.md). Its lanes run in parallel, each in its own worktree. The coordinator reviews and merges. Git and the per-package handoff files under `docs/handoffs/` are the channel between chats. Earlier single-worker prompts are in [archive/AGENT-KICKOFF-HISTORY.md](archive/AGENT-KICKOFF-HISTORY.md).

For tooling blockers, follow [Autonomous tool installation](../AGENTS.md#autonomous-tool-installation).

Every prompt below assumes the session opens at `/Users/emumba/projects/personal/qbittorrent-android` (the main checkout) and creates its own worktree. Origin is `aliannas2/torrent-harbor`. Push with the `aliannas2` account token as earlier handoffs did.

## Open prompts (updated 2026-12-03 after UI-R2)

Main `5fe6739` has everything through UI-R2. Each prompt checks the lease and branch state itself, so paste it whenever convenient. **Host rule: one emulator at a time** (see [Host resources](AGENT-WORKFLOW.md#host-resources)).

| Session | Paste |
| --- | --- |
| Q chat | [Q2 note 2](#q2-note-2-ui-r3-merged) |
| UI chat | nothing; idle until Q2/PH1 report defects |
| New Codex chat | [PH1 phone check](#ph1-mvp-check-on-the-owners-phone) |
| F chat, other Codex chats | nothing; idle |

### PH1: MVP check on the owner's phone

```text
Lane Q (phone), assignment PH1. Work alone; do not spawn sub-agents. The owner authorised installing and testing Torrent Harbor on their own phone (vivo X300 Pro, Android 16, arm64, 4 KB pages; see docs/PROJECT-STATUS.md "Coordinator handover" item 5). You are the only session allowed to touch the phone.

Setup: worktree ../torrent-harbor-phone on new branch work/ph1-phone from origin/main. Read AGENTS.md, docs/AGENT-WORKFLOW.md ("Host resources" and "Owner phone"), docs/PROJECT-STATUS.md (MVP section) and .agents/skills/qbt-native-engine/SKILL.md. Find the phone serial with `adb devices -l` (model V2514) and pass `-s <serial>` to every adb command; the emulator is connected too. Never write the serial into Git.

APK (avoid loading the Mac):
1. Preferred: if Q2's handoff is on origin (work/q2-tags or main) and names its realEngine debug APK path and SHA-256, install exactly that APK after checking the hash.
2. Otherwise, when `./scripts/avd-mcp.sh lease` shows the baseline lease free, take it as the heavy-job token (lane Q, 45 min), build the realEngine debug APK in your worktree from origin/main with the engine, Python and personal-search stages read-only from ../torrent-harbor-qa/build (m2-android/engine-stage and qa2/personal-stage) or the main checkout, record the SHA-256, release the lease and run `./gradlew --stop`. Do not rebuild the native stage unless both are missing. Do not start an emulator.

Phone rules: install with `adb -s <serial> install -r` only io.github.aliannas2.torrentharbor.debug; do not uninstall or touch any other app (the old org.qbittorrent.android.debug and the fakeEngine test build stay); do not change phone settings yourself (ask the owner for vivo battery/auto-start settings and list them); take screenshots only while Torrent Harbor is in front, never of the notification shade or other apps; keep evidence under ignored build/ph1/ and redact anything personal. Check connectivity first: if the phone is on mobile data rather than Wi-Fi, stop and ask before any download. Download only legal, public content (e.g. Big Buck Bunny or Sintel, a Debian netinst ISO, Internet Archive public-domain items), under 1 GB in total. If the phone is locked, ask the owner to unlock it; never enter a PIN.

Checks (MVP exit criteria), each with a screenshot and a short result:
1. Install, cold launch, engine Running: qBittorrent 5.3.0 / Web API 2.16.2, authenticated, loopback only.
2. Search: three queries; results from several providers; ranking looks sensible; select one magnet result (auto-fetch preview) and one LimeTorrents detail-page result (S1 "Preparing preview…" then Add preview).
3. Add a legal torrent, download to completion; pause/resume midway; checksum or piece-verification result.
4. Background: screen off for 10 minutes mid-download; record whether progress continued and whether vivo killed the service. Then force-stop and relaunch: the transfer resumes.
5. Export the completed files (Details → Export files…) to a Documents subfolder; verify size and SHA-256 outside the app.
6. Delete a transfer with "also delete files" off, then one with it on.
7. Settings reachable; Log screen shows no credentials.
Record failures with logcat filtered to the app's pid (`adb -s <serial> logcat --pid=<pid>`), never a full device logcat.

Handoff docs/handoffs/<date>-PH1.md: APK SHA-256, per-check result table, defects with owner lane (U, N, F), vivo settings the owner must set, and whether the MVP is usable on the phone. Add a dated phone section to docs/ACCEPTANCE-LOG.md. Push, verify with git ls-remote, end with the receipt.
```

### Q2 note 2 (UI-R3 merged)

```text
Coordinator: UI-R3 (Settings hub) is merged into main (8198b4f). Finish your current user-12 steps on the APK you have. Then build the final Q2 APK once from origin/main (UI-R2 + UI-R3), so a single rebuild covers: (a) your remaining UI-R2 device checks, (b) UI-R3's device checks listed in docs/handoffs/2026-12-03-UI-R3.md "Device check" (the fakeEngine instrumentation classes and Settings screenshots), and (c) PH1's check 2. Update acceptance.py for the Settings hub: tap settings.row.trackers / networks / privacy / speed / storage before the sub-screen selectors (UI-R3 handoff "Impact on lane Q"). Push the new APK path and SHA-256 in your handoff as soon as it is built, so PH1 can reinstall it. Renew the lease if needed; release it, stop the emulator and run ./gradlew --stop when done.
```

### Q2 note (UI-R2 merged)

```text
Coordinator: UI-R2 (Add and Search redesign) is merged into main (5fe6739). Before you build the realEngine APK for phase B, commit your phase A work and rebase work/q2-tags onto origin/main, so the acceptance run also serves as UI-R2's device check (it has none yet: the lite AVD hit host memory pressure). In your run, also record: Add and Search screenshots in light and dark; one real search result selected through the "Preparing preview…" row into Add; Details overflow items (details.menu.*) appearing as resource IDs in ui_tree. UI-R2 changes for acceptance.py: search.providers (hidden when one provider is enabled); in-app magnets auto-fetch, so add_fetch waits for the preview instead of tapping "Fetch file list"; AlertDialog tags are still not resource IDs, select those by text. Keep one emulator running: stop the lite AVD if it is up, and stop the baseline AVD when you release the lease (`./scripts/avd-mcp.sh lease` shows nobody queued). Run `./gradlew --stop` after your last Gradle build.
```

### UI-R3 Settings essentials

```text
Lane U, assignment UI-R3 (MVP scope). UI-R2 is merged (5fe6739). Branch work/ui-r3 from origin/main in ../torrent-harbor-ui. Per docs/UI-REDESIGN.md section 6, cut to the MVP: Settings hub plus Storage, Network/connection, Speed limits, Search plugins, Log and About; keep save semantics unchanged and tested per sub-screen; goldens light/dark/font 1.3. Also extend popupResourceIds() to the AlertDialogs you touch.

Resource rules (the Mac has 24 GB and other lanes run builds and an emulator; follow docs/AGENT-WORKFLOW.md "Host resources"):
- Work JVM-first: Roborazzi goldens, Compose interaction tests and lint are your main evidence. Run one Gradle invocation at a time with --max-workers=2 and run focused test classes while iterating; run `./gradlew --stop` when you pause or finish.
- Do the device check once, at the end, in a single short session. Do not start an emulator while another one is running: check `adb devices` and `./scripts/avd-mcp.sh lease` (baseline) plus `QBT_AVD=lite ./scripts/avd-mcp.sh lease`. If the baseline AVD is running for another lane, queue for the baseline lease and use that emulator with the fakeEngine debug APK instead of booting the lite one. Use the lite AVD only when no emulator is running.
- Before booting, check `memory_pressure | tail -1`; if free memory is under 30%, wait and keep working on JVM tests. Never switch the foreground Android user. Stop the emulator you started and release the lease immediately after the check.
- If the device check still cannot run, hand off with JVM evidence and list the exact device checks for lane Q to fold into its next acceptance run.
Handoff docs/handoffs/<date>-UI-R3.md.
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
