---
name: avd-screen-loop
description: Drive the project AVD to see a UI change working - start the emulator, install the new debug build, launch, take screenshots, read the UI tree, tap/swipe/type, read app logs, fix and repeat until the screen is right. Use for any visual check, UI bug, layout fix or device-visible verification on qbt-tooling-api35-arm64.
---

# AVD screen loop

One tool set for every agent: `scripts/avd_mcp.py`. It is an MCP stdio server (registered in `.mcp.json` for Claude Code and `.vscode/mcp.json` for GitHub Copilot in VS Code) and the same tools as a shell CLI. It targets only the project AVD from `sources/toolchain-lock.json` (`qbt-tooling-api35-arm64`, `emulator-5580`, ARM64) and refuses anything else.

## Get the tools

- **MCP (preferred).** Tools appear as `torrent-harbor-avd` → `avd_status`, `avd_start`, `app_install`, `app_launch`, `app_stop`, `screenshot`, `ui_tree`, `tap`, `swipe`, `type_text`, `press_key`, `wait_for`, `app_logs`. Screenshots come back as images you can see. Action tools return a screenshot by default (`"screenshot": false` to skip).
- **Shell fallback** (no MCP in this session): `./scripts/avd-mcp.sh call <tool> '<json args>'`, for example `./scripts/avd-mcp.sh call tap '{"text":"Settings"}'`. Every screenshot is saved under ignored `build/tooling/screens/`; the path is printed. **Open the `.preview.png` with your image/file viewer** (Claude Code: Read; Codex: view_image; Copilot: attach or read the file) and look at it before the next step. `./scripts/avd-mcp.sh tools` lists arguments.

## Parallel sessions (read first)

There are two AVDs with separate leases: baseline (`torrent-harbor-avd`, emulator-5580) and lite (`torrent-harbor-avd-lite`, emulator-5582, 720x1600, `QBT_AVD=lite` for scripts and CLI). If the baseline is leased and you only need a functional check, request the lite AVD instead of waiting. Acceptance and baseline evidence stay on the baseline AVD.


Several sessions share one AVD and, in VS Code, one server process started from the window's folder (usually the main checkout). So:

- **Always pass `worktree`** = the absolute path of your own worktree to `avd_status`, `app_install`, `app_launch`, `app_stop` and `app_logs`. Without it you install and launch the main checkout's build and app ID, not yours.
- **Lease is self-service and enforced.** Call `avd_lease` (`action: request`, your `lane`, a `note`, `minutes` default 45). You get it at once if free, otherwise you join a queue and receive it automatically when the holder releases or the lease expires; meanwhile do non-device work and check `avd_lease action=status` later. Actions (`avd_start`, `app_install`, `app_launch`, `app_stop`, `tap`, `swipe`, `type_text`, `press_key`) require `lane` = the holder. **Release (`action: release`) as soon as your device work is done**; `renew` if you need longer (capped at 30 min while others wait). Shell scripts that use the AVD (`dev.sh run/smoke`, acceptance drivers) need `QBT_LANE=<lane>` while a lease is held; CLI: `./scripts/avd-mcp.sh lease request|release|renew <lane> <note>`. Reads (`avd_status`, `screenshot`, `ui_tree`, `app_logs`) are open but show the holder's screen.
- Do not switch Android users or install into another lane's test user.

## Loop

1. **Lease.** Device work needs the baseline AVD lease (`avd_status` → `lease`, and `docs/PROJECT-STATUS.md`). Without it, use JVM/Roborazzi tests and ask for a lease in the handoff.
2. `avd_status`. If not running, `avd_start` (reuses a running AVD, never wipes it). Note `current_user`: earlier sessions left test users; do not switch users or uninstall apps without the owner.
3. Build: `cd android && ./gradlew assembleRealEngineDebug` (or `assembleFakeEngineDebug`; see docs/TOOLING.md for the engine-stage property). Then `app_install` with `flavor` `real` or `fake`, your `worktree` and `lane` (`adb install -r`, data kept).
4. `app_launch` (`"cold": true` for a fresh process). Look at the returned screenshot.
5. Navigate: `ui_tree` → `tap` by `id` (testTag with `testTagsAsResourceId`) or exact `text`; coordinates only as a last resort, in device pixels (1080x2400). `swipe {"direction":"up"}` scrolls content down. `type_text` with `into_id`/`into_text`. `press_key back`. `wait_for` for async screens.
6. Judge the screenshot against the target (docs/UI-REDESIGN.md for UI work): clipping, overlap, wrong state, unreadable text, missing content, dark/light. On a crash or blank screen call `app_logs` (adds crash buffer and exit-info).
7. Fix the code, rebuild, `app_install`, relaunch, return to the same screen, screenshot again. Repeat until the screen matches. Then run the focused JVM/screenshot tests for the change.
8. Evidence: list the final screenshot paths in the handoff. Screens and logs may show torrent names, paths or peers; review and redact before sharing (AGENTS.md).

## Limits

- Never target a phone, another AVD or another port; never wipe, clear global logs, uninstall, reset data or switch Android users as recovery. Stop and report instead.
- Process liveness and a screenshot are not engine-health proof; engine claims still need the acceptance scripts.
- The real-engine build needs the staged native engine; if `app_install` reports a missing APK, build it first instead of falling back to placeholders.
