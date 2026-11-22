# Copilot sessions and coordinator handoff

Use one active implementation session in the shared checkout by default. The owner selects Opus 5.5 in VS Code Copilot, opens this repository in a workspace-editing session, and pastes one assignment. The coordinator reviews the resulting files when the owner returns. Git and the handoff are the communication channel across chats.

## Paste into Opus for M2-host-tools

```text
Implement M2-host-tools only. Follow AGENTS.md, docs/PROJECT-STATUS.md and the M2-host-tools exit checks below. Complete the project-local NDK and host tool setup, verify the tools you built, update native/README.md and leave the worker handoff in docs/IMPLEMENTATION-LOG.md. Stop before the Android dependency build.
```

### M2-host-tools exit checks

- Start from native/README.md, docs/HOST-SETUP.md and the native lock. Verify the source group offline. Review upstream build entry points before execution. Keep .deps pristine and use ignored, project-local source copies, build directories and installation prefixes.
- Fetch the locked NDK r27c Darwin archive over verified TLS. Check the locked size and published SHA-1 before extracting, record its SHA-256, read the actual Pkg.Revision from source.properties, and inspect the host binary architecture before running the compiler. Record any host compatibility blocker. The current doctor infers the NDK revision from its SDK directory name and cannot establish this result.
- Build CMake 3.30.5, Ninja 1.12.1 and the Qt 6.10.0 host tools from their verified source. Capture executable paths relative to the project prefix, versions and configure flags. Confirm moc, rcc, lrelease and lupdate run, with the locked resource compression policy. Keep the existing host-fixture toolchain available for its own workflow.
- Use the pinned CMake, Ninja and NDK in one minimal clean API-30 arm64-v8a compiler/linker smoke build. Inspect the output with the NDK tools and record its ELF architecture. This is a toolchain check. Target Qt, libtorrent, qBittorrent, packaging and device checks belong to later assignments.
- Document repeatable commands, actual results and any unrun checks. If a prerequisite fails, preserve the failing command and evidence and complete independent checks where possible. Finish with the standard worker handoff.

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
