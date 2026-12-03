# Development sessions and coordinator handoff

Workflow: [AGENT-WORKFLOW.md](AGENT-WORKFLOW.md). Its lanes run in parallel, each in its own worktree. The coordinator reviews and merges. Git and the per-package handoff files under `docs/handoffs/` are the channel between chats. Earlier single-worker prompts are in [archive/AGENT-KICKOFF-HISTORY.md](archive/AGENT-KICKOFF-HISTORY.md).

For tooling blockers, follow [Autonomous tool installation](../AGENTS.md#autonomous-tool-installation).

Every prompt below assumes the session opens at `/Users/emumba/projects/personal/qbittorrent-android` (the main checkout) and creates its own worktree. Origin is `aliannas2/torrent-harbor`. Push with the `aliannas2` account token as earlier handoffs did.

## Open prompts (updated 2026-12-03 after PH1)

Main has everything through UI-R3, PH1 (partial) and the provider defaults. Each prompt checks the lease and branch state itself. **Host rule: one emulator at a time; the phone belongs to the PH session only** (see [AGENT-WORKFLOW](AGENT-WORKFLOW.md#host-resources)).

| Session | Paste |
| --- | --- |
| Codex PH chat | [PH2 phone soak](#ph2-phone-soak-and-specialist-search) |
| Idle Codex chat | [N4 engine lifetime and search speed](#n4-engine-lifetime-and-parallel-search) |
| Copilot F chat | [F3 search experience](#f3-search-experience) |
| Q chat | finishing Q2; no paste |
| UI chat | nothing; idle |

### PH2: phone soak and specialist search

```text
Lane Q (phone), assignment PH2. Same session rules as PH1 (docs/handoffs/2026-12-03-PH1.md, AGENT-WORKFLOW "Owner phone"): only you touch the phone, always `adb -s <serial>`, app-only screenshots, Wi-Fi only, legal content only, evidence in ignored build/ph2/. Branch work/ph2-phone from origin/main in your existing phone worktree. Keep build B (25bc9f4) installed; do not reinstall unless a newer Q2/N4 APK is published.

1. Specialist providers (short, first): query an anime title for Nyaa, NekoBT and AnimeTosho, and a public-domain film for YTS. Record rows per provider, errors and timings. This completes the provider count on Android.
2. Uninterrupted screen-off: with the owner's phone locked and untouched (ask the owner to leave it alone for 12 minutes; keep USB connected for sampling only), keep Sintel seeding or a small legal download running and sample every 30 s for 10 minutes. Record wakes and the engine PID.
3. Soak for the Android 15+ dataSync limit (N4) on the real phone, run unattended in two short sessions (no sampling loop; the owner unplugs the phone in between and uses it normally, which also lets Doze apply):
   a. Start: with the engine running and seeding the retained Sintel files (no downloads), record a baseline (time, engine PID, state, `dumpsys activity services <package>` foreground type, battery level), tell the owner the earliest collection time (start + 7 h), then end your turn. Ask the owner not to force-stop the app.
   b. Collect (when the owner reconnects and asks): record the same fields, plus `dumpsys activity exit-info <package>`, the app's own Log screen events (engine state changes and their reasons and times), and a screenshot of Transfers. Establish whether and when the FGS timeout happened, what the app showed, and whether Start works afterwards. Never read a full logcat.
Handoff docs/handoffs/<date>-PH2.md with the results and add a dated section to docs/ACCEPTANCE-LOG.md. Push, verify with git ls-remote, end with the receipt.
```

### N4: engine lifetime and parallel search

```text
Lane N, assignment N4. Work alone; do not spawn sub-agents. Branch work/n4-engine-lifetime from origin/main in ../torrent-harbor-native. Read AGENTS.md, docs/AGENT-WORKFLOW.md ("Host resources"), .agents/skills/qbt-native-engine/SKILL.md, docs/handoffs/2026-12-03-PH1.md and the Q2 handoff on origin/work/q2-tags. Three MVP defects, one engine rebuild:

1. dataSync 6-hour limit (Android 15+): EngineService uses foregroundServiceType="dataSync"; after 6 h per 24 h Android calls onTimeout and restarts fail with FOREGROUND_START_DENIED (Q2 evidence). Write a short design note first (docs/), then move the engine to a type without that budget for this personal build (likely specialUse on API 34+ with the property declaration; keep dataSync below 34) and keep a clear UI state if a start is still denied. Keep onTimeout handling.
2. Progress lost on force-stop (PH1: 80% back to 0.04%): qBittorrent's SaveResumeDataInterval defaults to 60 minutes (sessionimpl.cpp), and force-stop or a low-memory kill is SIGKILL. Set a short interval (1–2 minutes) in the engine's generated config, with a JVM or config test.
3. Serial search: patch 0006 replaced Nova's multiprocessing Pool with a serial map because Android lacks POSIX semaphores, so all providers run one after another (PH1: 26–45 s per search). Run providers concurrently with threads (concurrent.futures.ThreadPoolExecutor, no semaphores), serialise novaprinter output with a lock so lines never interleave, keep the per-socket timeout, and add a per-provider deadline (about 15 s) so one slow site cannot hold the job. Update the protocol fixtures/tests and record before/after timings with scripts/search_audit.py on the host.

Build: take the baseline lease as the heavy-job token for the engine stage build (`python3 scripts/android_engine.py all` in your worktree), release it right after, run `./gradlew --stop`. Device check on the emulator only if nobody else holds it; the phone belongs to the PH session, so publish the APK path and SHA-256 in your handoff for PH to install. Handoff docs/handoffs/<date>-N4.md.
```

### F3: search experience

```text
Lane F, assignment F3. Branch work/f3-search-ux from origin/main in ../torrent-harbor-feature. Read docs/handoffs/2026-12-03-PH1.md ("Search timing for F3"), data/search/SearchRanking.kt and ui/search/SearchController.kt. App-side only; lane N's N4 makes the engine run providers in parallel.
1. The 45-second search deadline cut Big Buck Bunny off while results were still arriving. Replace the hard deadline with: keep showing rows as they arrive, show "n of m providers done" when the engine exposes it (otherwise "still searching… (elapsed)"), a Stop button, and a soft cap after which the search stops on its own with "showing results so far".
2. Category routing: when the user picks Anime, search only the anime providers (Nyaa, NekoBT, AnimeTosho); Movies includes YTS; All/general excludes anime-only providers unless the user enables them in the providers chip. Keep the mapping in the data layer with tests.
3. Recent-results cache: the same query, category and provider set within 5 minutes shows cached rows instantly, with a refresh action.
JVM tests with runTest and bounded virtual time (testing-coroutines-with-runtest skill), goldens for the new states, no device needed (lane Q/PH will check). Handoff docs/handoffs/<date>-F3.md.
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
