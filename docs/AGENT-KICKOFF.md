# Copilot sessions and coordinator handoff

Use one active implementation session in the shared checkout by default. The owner selects Opus 5.5 in VS Code Copilot, opens this repository in a workspace-editing session, and pastes one assignment. The coordinator reviews the resulting files when the owner returns. Git and the handoff are the communication channel across chats.

For tooling blockers, follow [Autonomous tool installation](../AGENTS.md#autonomous-tool-installation). Install the required tool, verify it in the worker environment and retry the blocked step within the same session.

## Next native assignment: M2-android-qt

```text
Implement M2-android-qt only. Follow AGENTS.md, docs/PROJECT-STATUS.md, native/README.md and sources/toolchain-lock.json. Cross-build the locked target qtbase 6.10.0 components for API 30 / arm64-v8a using the verified host Qt tools and staged Android libraries. Preserve the lock's linked OpenSSL policy and explicitly resolve the staged libqbt_z.so. Verify the configure summary, target headers (including CorePrivate), Qt libraries, OpenSSL TLS plugin and SQLite driver. Inspect ELF architecture, SONAME, NEEDED and alignment. Demonstrate staged dependency selection with a downstream link check. Record repeatable clean build commands, notices, failures and unrun checks. Runtime trust and phone checks remain future gates. Stop before libtorrent, qBittorrent or APK packaging and leave the worker handoff.
```

## Next UI assignment: UI-4

```text
Implement UI-4 on work/ui-4 in its own worktree. Follow AGENTS.md, docs/PROJECT-STATUS.md and docs/UI-PLAN.md sections 5.3, 6, 8 and 9. Wire Add from the transfer list and external intents. Cover magnets, SAF/content URIs, pasted inputs and HTTPS URLs. Validate and size-limit staged files, use the pinned API for metadata preview, file choices and confirmed submission, and retain pending input across the engine gate. External intents must require explicit confirmation. Exercise every input type and A08 rejection path with labelled fixtures, run JVM/lint and the named-AVD checks, and preserve the default missing-engine behavior. Record unrun live checks, commit only scoped files, push work/ui-4 to origin, and return its verified remote SHA and handoff heading. Stop before UI-5.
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
