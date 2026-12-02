# Project instructions

The product downloads directly on Android. Keep a single repository for app, native integration, patches, and build tooling. Reuse the real qBittorrent core; a remote controller or libtorrent-only reimplementation does not satisfy the objective.

Read README.md, PLAN.md, docs/ARCHITECTURE.md, and sources/upstreams.json first. Distinguish repository setup, host builds, emulator checks, and real-phone evidence. Never label placeholders as a functioning engine or APK.

Pin dependencies by immutable commit and preserve licenses. Keep `.deps/`, build outputs, credentials, keystores, runtime configs, torrent histories, and downloaded content out of Git. Do not reuse fixed upstream signing keys or fixed WebUI passwords. Bind embedded control endpoints to loopback with authentication and retain CSRF/host-header protections. Keep TLS verification enabled.

Implement and verify one pinned ARM64 baseline before expanding engine versions or ABIs. Review source before executing third-party build tools. Do not change the user's desktop qBittorrent installation as part of this project. Device installation and downloads are separate implementation tasks, not bootstrap actions.

## Agent development workflow

The owner authorized macOS tooling and an isolated emulator test-app POC. Read [docs/TOOLING.md](docs/TOOLING.md) for scope, commands and current evidence. `./scripts/dev.sh doctor` emits host/build readiness; `run` builds/lints, installs and verifies the POC only on the named ARM64 AVD. `smoke` force-stops only the POC for three cold launches, checks its storage button and background/return. `diagnose` collects targeted app events, exit info, memory and a screenshot when the POC is visible. `watch --samples 6 --interval 10` performs bounded monitoring without automatic recovery; `logs` streams only the POC event tag until interrupted.

Inspect command exit status and JSON events. On failure, read ignored `build/tooling/build.log`, `emulator.log`, `diagnostics.json`, `meminfo.txt` and `smoke.json` as applicable. Capture live evidence before changing code; make a focused fix and repeat the failed check. Do not broaden to a phone, change ports to another AVD, wipe emulator data, clear logs globally, or reinstall/reset apps as automatic recovery. Monitoring records process liveness; it does not prove engine health. Review/redact runtime evidence before sharing, especially once native torrent integration adds sensitive data.

The tooling POC is explicitly not a completed engine milestone. Keep its scope and partial lock separate from native portability and phone evidence.

## Autonomous tool installation

The owner authorizes each worker to install and configure host development tools and Android SDK components required for its assigned build or tests. If a command stalls, inspect its process, output and logs. If a missing or incompatible tool is the cause, reuse a compatible installation or install the required version and continue without a separate approval round.

Follow the project lock where it specifies a version or checksum. Use the existing build wrappers, official distribution or trusted package manager, and prefer a project-local prefix when practical. Verify the executable and version in the environment that failed, retry the original command, and record the install command, version and retry result in the handoff. If an unavoidable interactive credential or OS prompt needs the owner, identify the exact action and continue independent work.

## Session coordination

For assigned development work, read [the coordinator snapshot](docs/PROJECT-STATUS.md) and follow the [worker handoff](docs/AGENT-KICKOFF.md). Implement only the dispatched package. Record partial and blocked attempts as well as successes so a fresh session can resume from Git.

Development is divided into lanes (coordinator, UI, native, features, QA, reviewer) with file ownership and an emulator lease; see [docs/AGENT-WORKFLOW.md](docs/AGENT-WORKFLOW.md). Main is for coordinator updates and merges. Each worker lane uses its own Git worktree and a short-lived `work/<assignment>` branch from current main, and writes its handoff to `docs/handoffs/`. Push each scoped commit to its branch on origin and verify the remote revision in the handoff. The coordinator reviews and merges accepted task branches into main and pushes main. The owner authorizes these pushes and merges. Use ordinary fast-forward pushes, fetch and reconcile concurrent updates, and preserve other workers’ uncommitted files.

## Development skills

At assignment start, open the matching SKILL.md under .agents/skills/ in this checkout. Apply its relevant checks with the project's pinned APIs, existing test harness and assigned exit criteria. Load another skill only when the work reaches its subject.

| Work being done | Required skill |
| --- | --- |
| ARM64 core build, Qt/JNI packaging, engine service startup or shutdown | [qbt-native-engine](.agents/skills/qbt-native-engine/SKILL.md) |
| Testing visible rows, scrolling or keyed actions in a Compose lazy list | [testing-lazy-lists](.agents/skills/testing-lazy-lists/SKILL.md) |
| Testing suspend calls, polling, cancellation or stale responses on the JVM | [testing-coroutines-with-runtest](.agents/skills/testing-coroutines-with-runtest/SKILL.md) |
| Launching the AVD, installing a build, screenshots, tapping through screens, visual fix-and-recheck loops | [avd-screen-loop](.agents/skills/avd-screen-loop/SKILL.md) |

Use bounded virtual-time advances for recurring pollers. Use synthetic fixture identifiers for UI test tags and evidence. Run focused JVM tests during iteration and coordinate exclusive named-AVD time for device checks. For upstream examples and optional sibling references, see [skill sources](.agents/skills/README.md).
