# Copilot sessions and coordinator handoff

Use one active implementation session in the shared checkout by default. The owner selects Opus 5.5 in VS Code Copilot, opens this repository in a workspace-editing session, and pastes one assignment. The coordinator reviews the resulting files when the owner returns. Git and the handoff are the communication channel across chats.

For tooling blockers, follow [Autonomous tool installation](../AGENTS.md#autonomous-tool-installation). Install the required tool, verify it in the worker environment and retry the blocked step within the same session.

## Next native assignment: M2-android-qbittorrent

```text
Implement M2-android-qbittorrent in the native checkout. Follow AGENTS.md, PLAN.md M2, docs/PORT-REVIEW.md, native/README.md and the native lock. Compile and link pinned qBittorrent 5.3.0 itself for arm64-v8a / API 30 in RelWithDebInfo, with GUI off, WebUI and plugins on, and the other locked options. Consume the verified target Qt, libtorrent, Boost, zlib and OpenSSL prefixes plus host Qt tools. Keep .deps pristine. If portability changes are needed, apply minimal reviewed patches to a separate build tree and document their origin and rationale.

Provide a repeatable clean build command, actual configure/link evidence, and an inventory covering qBittorrent and its runtime dependencies, resources, provenance and notices. Inspect ELF architecture, NEEDED, alignment and host-path leakage. Preserve failure evidence if any gate remains open. Stop before JNI startup, APK packaging or transfers. Record the handoff, push to origin/main and return the verified SHA.
```

## Independent UI assignment: UI-5

```text
Implement UI-5 in a separate worktree on work/ui-5 based on current origin/main. Follow AGENTS.md and docs/UI-PLAN.md sections 5.4, 8 and 9. Build the four Details tabs, their planned actions and visible-tab polling. Wire transfer-row navigation and UI-4 post-add navigation when the hash appears. Verify the pinned API contracts, fixtures, tab-specific tests and named-AVD UI evidence. Preserve the real-engine gate. Record the handoff and pending live checks, push work/ui-5 and return its verified SHA.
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

Put large outputs under ignored build/. Keep the committed summary sufficient to review without those files. If code and handoff share one commit, identify it by subject in the handoff and return its hash after committing. End the chat with one receipt containing assignment ID, branch, final HEAD, outcome and log heading. Push each commit to origin on the current assignment branch. For a new task branch use `git push -u origin HEAD`. Verify the published SHA with `git ls-remote origin refs/heads/<branch>`. The coordinator integrates reviewed task branches into main and pushes the result. For an isolated worktree or remote Copilot session, include the branch or accessible diff so the coordinator can locate the work.

## Paste into the coordinator after a session

```text
Resume as project coordinator from docs/PROJECT-STATUS.md. Review the latest worker handoff and actual Git changes against its exit criteria, update the snapshot, and give me the next Opus prompt. Flag any decision needed from me.
```

Use the receipt if work landed outside the shared checkout. When a worker still has the assignment open, provide its ID and branch before requesting another dispatch.
