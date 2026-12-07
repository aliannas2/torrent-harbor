# Development sessions and coordinator handoff

Workflow: [AGENT-WORKFLOW.md](AGENT-WORKFLOW.md). Its lanes run in parallel, each in its own worktree. The coordinator reviews and merges. Git and the per-package handoff files under `docs/handoffs/` are the channel between chats. Earlier single-worker prompts are in [archive/AGENT-KICKOFF-HISTORY.md](archive/AGENT-KICKOFF-HISTORY.md).

For tooling blockers, follow [Autonomous tool installation](../AGENTS.md#autonomous-tool-installation).

Every prompt below assumes the session opens at `/Users/emumba/projects/personal/qbittorrent-android` (the main checkout) and creates its own worktree. Origin is `aliannas2/torrent-harbor`. Push with the `aliannas2` account token as earlier handoffs did.

## Open prompts (updated 2026-12-07: emulator MVP GO, phone check open)

Main `af8d168` has N4 (specialUse engine service, 1-minute resume saves, parallel Nova search), F3 (no hard search deadline, category routing, recent results), Q2 and PH2 (partial). The next build is the **MVP candidate**. Each prompt checks the lease and branch state itself. Host rules: one emulator at a time; only the PH session touches the phone; never run `./gradlew --stop` (idle daemons exit after 10 minutes).

| Order | Session | Paste |
| --- | --- | --- |
| 1 | Codex PH chat | [PH3: MVP candidate on the phone](#ph3-mvp-candidate-on-the-phone): Q3's APK is ready (`9b621bdb…`, `../torrent-harbor-qa/build/q3/apk/realEngineDebug.apk`) |
| 2 (optional, light) | Copilot UI chat | [U-T1 test debt](#u-t1-test-debt) |
| – | Q, F, N chats | nothing; idle |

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
