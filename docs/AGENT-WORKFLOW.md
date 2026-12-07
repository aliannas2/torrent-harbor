# Multi-agent development workflow

Adopted 2026-12-01. Replaces the single-worker-on-main model. The repository is `aliannas2/torrent-harbor` (renamed from `qbittorrent-android`; GitHub redirects the old URL).

## Why the change

From November 15 to December 1, one worker ran every package serially on main and verified most of them on the one named AVD. The engine track moved fast and well, from M2 through peer downloads, search, trackers and integrity. Three costs grew:

- **UI quality had no owner.** Each package added screens to meet functional exit criteria. No package owned layout, navigation or visual consistency. The result has no top app bars, no icons, wrapped rows of outlined buttons and raw filesystem paths. A tooling-POC footer appears on every screen. See [UI-REDESIGN.md](UI-REDESIGN.md).
- **Everything was serial.** Engine fixes, UI work and device verification each waited for the previous package because all of them needed the same AVD and the same checkout.
- **Context cost per session kept rising.** IMPLEMENTATION-LOG.md is about 2,760 lines and parallel appends to its end conflict. Every worker read too much.

## Current goal

MVP for the owner's personal use first: see [PROJECT-STATUS.md](PROJECT-STATUS.md#mvp-goal-and-order-owner-2026-12-02). Non-functional warnings are ignored until after the MVP.

## Lanes

Each lane is one agent session with its own worktree, branch prefix and file ownership. The coordinator merges. Run at most **three worker lanes at once** on this Mac. Native stages, Gradle builds and the emulator compete for CPU, RAM and disk.

| Lane | Checkout / branch | Owns (may edit) | Device | Suggested model |
| --- | --- | --- | --- | --- |
| **C — Coordinator** | main checkout, `main` | `docs/PROJECT-STATUS.md`, `docs/AGENT-KICKOFF.md`, this file, merges | none | Claude Opus (this role) |
| **U — UI & design system** | `../torrent-harbor-ui`, `work/ui-r*` | `android/app/src/main/kotlin/**/ui/**`, `MainActivity.kt`, `res/**` (except `strings_<feature>.xml` of other lanes), screenshot-test setup, `docs/UI-REDESIGN.md`, `docs/UI-PLAN.md` | none (JVM screenshot tests + fakeEngine) | Model with strong vision (it must read screenshots) |
| **N — Native & engine** | `../torrent-harbor-native`, `work/n-*` | `native/**`, `scripts/android_*.py`, `scripts/fetch_upstream.py`, `sources/**`, `android/.../engine/**`, `docs/NATIVE-BRIDGE.md`, `native/README.md` | 16 KB AVD; baseline AVD only under lease | Strongest reasoning model |
| **F — Features** | `../torrent-harbor-feature`, `work/f-*` | its own packages (e.g. `data/export/**`, `ui/export/**`), `res/values/strings_<feature>.xml`, its tests | baseline AVD only under lease | Strong general model |
| **P — Search providers** | `../torrent-harbor-providers`, `work/p*-*` | `sources/personal-search.json`, provider scripts and licences (`android/app/src/realEngine/assets/search/**`), `scripts/search_audit.py`, `scripts/stage_personal_search.py`, `scripts/search_protocol_fixtures.py`, their tests; `PythonRuntime.kt` provider lists as a cross-lane commit | baseline AVD under lease (realEngine search checks); no phone | Strong coding model |
| **Q — QA & acceptance** | `../torrent-harbor-qa`, detached at `origin/main`, `work/q-*` for tooling | `scripts/e2e.py`, device drivers (`scripts/*_live.py`, `scripts/m4_*.py`, `scripts/engine_device.py`, `scripts/dev.py` device steps), `docs/ACCEPTANCE-LOG.md`, `docs/TOOLING*.md` | **holds the baseline AVD lease by default** | Mid-tier model is enough for scripted runs |
| **R — Reviewer** (optional) | read-only, any checkout | nothing | none | Fresh session, different model from the author if possible |

Rules that keep lanes from colliding:

1. **Edit only owned paths.** If a change outside your lane is required, keep it as small as possible. Put it in its own commit whose subject begins `cross-lane:`, and list it in the handoff. The coordinator reviews every cross-lane commit.
2. **Hotspot files.**
   - `res/values/strings.xml` belongs to lane U. Other lanes add `res/values/strings_<feature>.xml`.
   - `ui/navigation/QbtNavHost.kt` belongs to lane U. A feature lane exposes a `NavGraphBuilder.<feature>Destinations(...)` function in its own package and adds one call to it as a cross-lane commit.
   - `build.gradle` and `gradle/libs.versions.toml`: pin exact versions, add the matching lock entry, and call out the change in the handoff.
3. **Stable selectors.** From UI-R0 onward, every control a device driver or instrumentation test uses gets a `Modifier.testTag("<screen>.<element>")`. The root also sets `testTagsAsResourceId = true`. Drivers select by resource ID, never by visible text. Lane U must not rename or remove an existing tag without listing it in the handoff. Lane Q migrates drivers to tags.
4. **Rebase before handoff** onto current `origin/main`, and rerun the focused tests after rebasing.

## Device lease

Two emulators, each with its own lease and port:

| AVD | Serial | Profile | Use for |
| --- | --- | --- | --- |
| `qbt-tooling-api35-arm64` (baseline) | `emulator-5580` | 1080x2400, 2 GB, 4 cores | acceptance runs, engine evidence, anything recorded as the baseline result, device screenshots for UI review |
| `qbt-lite-api35-arm64` (lite) | `emulator-5582` | 720x1600, 1.5 GB, 2 cores; same API 35 ARM64 4 KB image | quick functional checks while the baseline is leased: install/launch, smoke, instrumentation classes, debug hooks |

Select the lite AVD with `QBT_AVD=lite` for scripts (`QBT_AVD=lite QBT_LANE=F ./scripts/dev.sh smoke`) and the CLI (`QBT_AVD=lite ./scripts/avd-mcp.sh lease request F ...`), or use the `torrent-harbor-avd-lite` MCP server, whose tools are the same. Start it with `QBT_AVD=lite ./scripts/dev.sh emulator`. Lite results are functional evidence only; acceptance and handoff evidence that the plan calls baseline must come from the baseline AVD. If both run with a heavy build at the same time the Mac slows down: the heavy-job token is the **baseline** lease.

No 16 KB AVD has been provisioned yet; lane N creates it for M3-16k-runtime.

- `./scripts/avd-mcp.sh lease` shows the live holder and queue; `docs/PROJECT-STATUS.md` only summarizes it.
- **The lease is self-service.** A lane requests it with the `avd_lease` tool or `./scripts/avd-mcp.sh lease request <lane> "<check>"`. It is granted at once when free; otherwise the lane joins a FIFO queue and gets it automatically when the holder releases or the lease expires (default 45 minutes, maximum 180; renewals are capped at 30 minutes while others wait). The holder releases as soon as its device work ends. The state is in `~/.cache/torrent-harbor/avd-lease.json`. Both the screen-control tools and `dev.require_emulator` (every device script) refuse actions from another lane; scripts identify their lane with `QBT_LANE=<lane>`. The coordinator can override with `lease set <lane> [minutes] <note>` or `lease clear`. Sessions pass `worktree=<own worktree>` so they install their own build ([avd-screen-loop](../.agents/skills/avd-screen-loop/SKILL.md)). A lane waiting for the lease continues non-device work instead of stopping. The lease is also the **heavy-job token**: take it before a native stage build or a full Gradle assemble plus device run, so only one heavy job runs on the Mac at a time.
- A lane holding the lease creates its own Android test user for a clean profile and records the user ID in its handoff. It does not switch to or modify another lane's user.
- Never wipe the AVD, clear global logs, or reset other apps' data (AGENTS.md). Preserve existing profiles and downloads. Lanes that need a clean profile use a new Android test user, as earlier handoffs did.

## Host resources

The Mac has 24 GB of RAM and 8 cores, shared with the owner's desktop apps and MDM-managed ESET. Memory, not CPU, is the bottleneck: two emulators plus a native or Gradle build pushed it into heavy compression and Android ANR dialogs (2026-12-02 and 2026-12-03).

1. **One emulator at a time.** Before booting, check `adb devices`. If an emulator is already running for another lane, queue for its lease and reuse it instead of booting the other AVD. The lite AVD is for when no emulator is running and only fakeEngine UI checks are needed.
2. **One heavy job at a time.** The baseline lease is the heavy-job token (native stage build, full Gradle gate plus a device run).
3. **Stop what you start.** When you release a lease and nobody is queued, stop that emulator by its serial. Never run `./gradlew --stop`: it stops every worktree's Gradle daemons and breaks other lanes' builds. `android/gradle.properties` makes idle daemons exit after 10 minutes.
4. **Gradle**: one invocation per worktree, `--max-workers=2`, focused test classes while iterating, the full suite once before handoff.
5. **JVM first, device once.** UI work is proven with Roborazzi goldens and Compose tests; batch device checks into one short session at the end. If the host cannot run it, hand the exact checks to lane Q, whose acceptance run covers them.
6. **Check before booting**: `memory_pressure | tail -1` (free memory under 30% means wait) and `sysctl vm.swapusage`.
7. **Sessions**: at most two active worker chats, and only one of them using an emulator.

## Owner phone

The owner's phone is connected over USB for MVP testing (details in PROJECT-STATUS). Only the session the coordinator assigns it to (currently PH1) may use it. Always pass `-s <serial>`, install only the project's app, never uninstall or change other apps or phone settings, screenshot only the project app, keep evidence under ignored `build/`, and ask the owner for anything needing a PIN or a phone setting. The serial stays out of Git.

## Handoffs

New handoffs go into **one file per package**: `docs/handoffs/YYYY-MM-DD-<ID>.md`, using the template in [AGENT-KICKOFF.md](AGENT-KICKOFF.md#worker-handoff). IMPLEMENTATION-LOG.md is now frozen history (append nothing new). The coordinator adds a one-line index entry under its final heading when accepting a package. This removes append conflicts between parallel branches and keeps reading small.

What each session reads:

- AGENTS.md
- this file, for its own lane row and the rules
- its prompt
- [PROJECT-STATUS.md](PROJECT-STATUS.md)
- only the docs and handoffs its prompt names

Do not read IMPLEMENTATION-LOG.md end to end; use `grep` for the section you need.

## Cycle

```text
owner pastes lane prompt ──► worker implements in its worktree
                              │  focused JVM / screenshot tests, lint
                              │  device check only under lease
                              ▼
                handoff file + push work/<id> + receipt
                              │
owner: "review <ID> on <branch>" ──► coordinator
                              │  diff vs exit criteria, evidence spot-check,
                              │  optional lane-R independent review for large diffs
                              ▼
            accept → merge to main, push, update status
            partial → follow-up prompt to the same lane
                              │
                              ▼
            lane Q regression on merged main (device-facing changes)
```

A worker never merges its own branch into main. The coordinator never implements product code. It may make small integration fixes during a merge and labels them as such.

## Worktree setup

```sh
cd /Users/emumba/projects/personal/qbittorrent-android
git fetch origin
git worktree add ../torrent-harbor-<lane> -b work/<id> origin/main   # lanes U, N, F
git worktree add --detach ../torrent-harbor-qa origin/main           # lane Q
```

Worktrees may symlink `.deps` to the main checkout's (ignored); treat it as read-only. Native stages and ignored `build/` outputs are per checkout. A lane that needs the staged engine either runs `python3 scripts/android_engine.py all` in its own worktree or passes `-PqbtEngineStage=` pointing at the main checkout's `build/m2-android/engine-stage`. If it reuses the main checkout's stage, it must not rebuild that stage.

Older worktrees (`qbittorrent-android-m3-page-size`, `-search-protocol`, `-ui-4`, `-ui-5`) hold branches that are already merged. Remove them with `git worktree remove <path>` after confirming that `git -C <path> status --short` is empty.

## Recording progress

- Lane status, lease holder and the dispatch queue live in [PROJECT-STATUS.md](PROJECT-STATUS.md).
- Paste-ready prompts live in [AGENT-KICKOFF.md](AGENT-KICKOFF.md).
- Acceptance runs live in [ACCEPTANCE-LOG.md](ACCEPTANCE-LOG.md).
- Milestone definitions remain in [PLAN.md](../PLAN.md).
