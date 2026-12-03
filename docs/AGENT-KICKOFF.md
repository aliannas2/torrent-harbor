# Development sessions and coordinator handoff

Workflow: [AGENT-WORKFLOW.md](AGENT-WORKFLOW.md). Its lanes run in parallel, each in its own worktree. The coordinator reviews and merges. Git and the per-package handoff files under `docs/handoffs/` are the channel between chats. Earlier single-worker prompts are in [archive/AGENT-KICKOFF-HISTORY.md](archive/AGENT-KICKOFF-HISTORY.md).

For tooling blockers, follow [Autonomous tool installation](../AGENTS.md#autonomous-tool-installation).

Every prompt below assumes the session opens at `/Users/emumba/projects/personal/qbittorrent-android` (the main checkout) and creates its own worktree. Origin is `aliannas2/torrent-harbor`. Push with the `aliannas2` account token as earlier handoffs did.

## Open prompts (updated 2026-12-02 after S1, F1b and P1)

Main has everything through UI-R1, F2, S1, F1b and P1. **Each prompt below is safe to paste whenever you get to it:** it checks the current state itself (lease, branches) and waits or adapts instead of assuming timing. Paste at most two device-using prompts at a time on this Mac.

| Session | Paste |
| --- | --- |
| UI chat (Copilot) | [UI-R2 finish](#ui-r2-finish), then [UI-R3](#ui-r3-settings-essentials) after its handoff |
| Q chat (Copilot) | [Q2](#q2-acceptance-on-the-mvp-build) |
| F chat, Codex chats | nothing; idle |

### UI-R2 finish

```text
Coordinator: main now includes S1 (search resolve before Add), F1b (export screen) and P1 (provider pack). Finish UI-R2:
1. Commit your work, rebase work/ui-r2 onto origin/main, keep S1's behaviour (select is suspend (SearchResult) -> Unit, preparing/error state, search.result.<index> tags) as a proper progress row and error banner, and keep F1b's export route in QbtNavHost.
2. Owner decision: auto-fetch for in-app magnets is approved for the MVP.
3. Add testTagsAsResourceId to the Details overflow DropdownMenu content (F1b found details.menu.* are not resource IDs on device, since it is a popup window).
4. Device check on the lite AVD under your own lease (`./scripts/avd-mcp.sh lease` shows the queue; wait if held), never switch the foreground Android user, stop the lite emulator afterwards. Update your handoff and push.
```

### UI-R3 Settings essentials

```text
Lane U, assignment UI-R3 (MVP scope). Start only after your UI-R2 handoff is pushed; branch work/ui-r3 from origin/main if UI-R2 is merged there, otherwise from your work/ui-r2 head and rebase later. Per docs/UI-REDESIGN.md section 6, but cut to the MVP: Settings hub plus Storage, Network/connection, Speed limits, Search plugins, Log and About. Save semantics unchanged and tested per sub-screen; goldens light/dark/font 1.3. Skip polish beyond the design system. Lite AVD check under your own lease at the end. Handoff docs/handoffs/<date>-UI-R3.md.
```

### Q2: acceptance on the MVP build

```text
Lane Q, assignment Q2. Branch work/q2-tags from origin/main in ../torrent-harbor-qa (user 13 stays lane Q's profile; never switch the foreground user).
Phase A (no device): migrate scripts/acceptance.py selectors to resource-id tags from docs/UI-TEST-TAGS.md (text fallback only for system UI and asserted strings), with a unit test that every selector resolves to a documented tag. Add A05 (owned v2-only and hybrid fixtures) and A13 (export, now merged via F1b's export.* tags). Include UI-R2's changes if it is merged by then: search.providers (hidden with one provider), and auto-fetch for in-app magnets (add_fetch waits for the preview; LiveAddInputTest needs a non-resolvable fixture).
Phase B (device): when `./scripts/avd-mcp.sh lease` shows the baseline AVD free, take it (lane Q, 90 min; it is also the heavy-job token), build the engine stage in your worktree with `python3 scripts/android_engine.py all`, build the realEngine APK with the merged P1 personal stage, run the full acceptance with QBT_LANE=Q, and release the lease. If UI-R2 is not merged yet, run phase B anyway and note it. Append to docs/ACCEPTANCE-LOG.md and write docs/handoffs/<date>-Q2.md.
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
