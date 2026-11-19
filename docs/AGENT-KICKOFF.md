# Copilot sessions and coordinator handoff

Use one active implementation session in the shared checkout by default. The owner selects Opus 5.5 in VS Code Copilot, opens this repository in a workspace-editing session, and pastes one assignment. The coordinator reviews the resulting files when the owner returns. Git and the handoff are the communication channel across chats.

## Paste into Opus for the first session

```text
Implement M2-inputs from docs/AGENT-KICKOFF.md in this checkout. Follow AGENTS.md, read docs/PROJECT-STATUS.md and use the M2-inputs scope and exit checks below. Finish with the worker handoff even if partial or blocked. Stop at this package.
```

### M2-inputs assignment

Read PLAN.md M2, docs/PORT-REVIEW.md, docs/HOST-SETUP.md, sources/toolchain-lock.json and scripts/fetch_upstream.py. Preserve the existing qBittorrent and reference-port CLI and clean-checkout behavior. Reuse applicable host-fixture bootstrap logic after checking its distinct versions and purpose.

- Refresh host inventory with the project environment and doctor. Identify installed versus missing locked tools, available storage, and what the next build session must obtain.
- Extend the fetch/verify path for the locked native Git inputs needed for this baseline (including host-tool sources). Use the existing lock and exact parent gitlinks, retain license provenance, and keep dependency source separate from writable build trees. Leave future Python/provider work for its milestone.
- Demonstrate fresh fetch, repeat success and refusal on wrong origin, revision, dirty content and missing/mismatched required nested submodules. Use disposable local Git fixtures for negative cases. Exercise a real locked dependency and distinguish inputs actually retrieved from those only covered by fixture tests. Record remaining archive/tool verification work for M2-build.
- Deliver the bootstrap changes, repeatable commands in the native runbook and the handoff. Scope is source retrieval and checking only. Leave host installations, native compilation, Android packaging, AVD and phone operations for later assignments.

## Paste into Opus when UI-3 is dispatched

```text
Implement UI-3 only. Follow AGENTS.md and docs/PROJECT-STATUS.md. Use docs/UI-PLAN.md sections 5, 8 and 9 and the existing UI-1/2 contracts. Implement SyncRepository, incremental sync and the transfer list with filters, sorting, multi-select, actions and global speeds. Verify full/incremental updates and removals, ViewModel and Compose behavior, and visibly labelled fixture data on the named AVD. Follow docs/TOOLING.md for default-flavor regression and add repeatable fake-flavor screen verification. Preserve the default missing-engine gate. Finish with the worker handoff in docs/AGENT-KICKOFF.md and stop at UI-3.
```

## Worker handoff

Check the current branch, worktree and existing changes before editing. Preserve unrelated work. Use the assignment ID in local implementation commits. Update the runbook or contract you changed and append one concise dated section to docs/IMPLEMENTATION-LOG.md for every completed, interrupted or blocked package. Update docs/ACCEPTANCE-LOG.md when actually executing acceptance IDs. The coordinator owns priorities and docs/PROJECT-STATUS.md.

```text
## YYYY-MM-DD — <assignment ID> — <ready for review | partial | blocked>
Branch and starting revision; implementation commit(s) or working-tree changes:
Delivered and acceptance criteria met:
Verification: command, environment, exit/result, counts, redacted relative evidence path.
Failed or unrun checks and reason:
Next executable step; owner decision only if required:
```

Put large outputs under ignored build/. Keep the committed summary sufficient to review without those files. If code and handoff share one commit, identify it by subject in the handoff and return its hash after committing. End the chat with one receipt containing assignment ID, branch, final HEAD, outcome and log heading. Leave pushes and merges to the owner's instructions. For an isolated worktree or remote Copilot session, include the branch or accessible diff so the coordinator can locate the work.

## Paste into the coordinator after a session

```text
Resume as project coordinator from docs/PROJECT-STATUS.md. Review the latest worker handoff and actual Git changes against its exit criteria, update the snapshot, and give me the next Opus prompt. Flag any decision needed from me.
```

Use the receipt if work landed outside the shared checkout. When a worker still has the assignment open, provide its ID and branch before requesting another dispatch.
