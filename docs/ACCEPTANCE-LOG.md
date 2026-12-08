# Emulator acceptance run — 2026-12-03 (Q3, MVP candidate)

**Emulator MVP verdict: GO.** Every acceptance ID the emulator can run has a PASS on the MVP candidate APK (main `4e5cd9e`), in user 12. LOG-REDACT is the exception: it fails because its instrumentation test is stale, not because of a product fault. Phone, 16 KB and long-duration checks are still pending (PH3).

- **PASS on this APK:** PRE, A01, A02, A15, ISO, SET, A03, A04, A06, A13, A05, A07, A08, A14, SEARCH, SEARCH-REAL, THEME, LOG-UI, SETTINGS-HUB, CLEAN, ADD-INPUT.
- **Also PASS:** the F3 search checks, the three PH1 query timings and the N4 force-stop resume check.
- **FAIL:** LOG-REDACT. `LiveSettingsLogTest` waits for tags (`open-settings`, `settings-back`, `log-back`) that UI-R0 (`58facc3`) removed, so it cannot start. This is test debt for the owner of `androidTestRealEngine`. Redaction is covered by JVM tests (`AppEventLogTest.messagesAreRedactedBeforeTheyAreKeptOrWritten` and `LogViewModelTest.exportIsRedactedAndKeepsTheNewestLinesWithinTheBound`, 19/19 pass). LOG-UI covers the Copy action on the device.
- **Q2 blocker gone:** the engine runs as `specialUse` (`dumpsys`: `isForeground=true types=0x40000000`), and no start was denied for the foreground-service budget during more than 1 h 50 min of runs in user 12.
- **Finding (lane N):** the first engine start after an emulator cold boot failed once with `READY_TIMEOUT`. In-app starts in the same post-boot window took 14–17 s, against 0.6 s later in the session. The first retry and A01's re-run passed.

All evidence is **emulator-only**. The only text fallback that fired is the known `confirm_recheck` (A07).

## Build and environment

- **App source:** origin/main `4e5cd9e` (N4, F3, UI-R2, UI-R3). The driver is on branch `work/q3-mvp`.
- **APKs** (ignored `build/q3/apk/` in the lane Q worktree):

  | APK | SHA-256 |
  | --- | --- |
  | `realEngineDebug.apk` (109,790,445 bytes) | `9b621bdb68f0db0db5acbc19c6f46f169b3da003dde503578bdbe0d0e975ad32` |
  | its test APK | `09c147f49d4754e8a49950133027431c6e28b2f50940a4422adcca8f234bd600` |
  | `fakeEngineDebug.apk` | `7398baf4d828c8aca4c31b3fd1e8fb2558d8b3f4aa853f179f18e8ddb4947527` |
  | its test APK | `c42ba9c683085dad8102cba14ea384c80c6cd2e991b847df9effd1b7c65f4cac` |

- **Stages:**
  - Engine: N4's stage (`../torrent-harbor-native/build/m2-android/engine-stage`), read-only. `libqbtengine.so` `ea9c2c5086e9b9c893b580256af71636f402ecd7bdf87ff1cd78204f75518128`.
    - The native inputs equal main's: `git diff 2a7b384 origin/main` over `native`, `patches`, the toolchain lock and the two build scripts is empty.
    - `android_engine.py apk` reports `matches_stage: true`, and PRE matched all 12 packaged libraries.
  - Python: the main checkout's `build/packaged-search/python/stage`, read-only.
  - Personal pack: restaged from main's manifest with `python3 scripts/stage_personal_search.py ../torrent-harbor-providers/build/p1/final-input build/q3/personal-stage`. Enabled: animetosho, bitsearch, internetarchive, nekobt, nyaasi, snowfl, yts. Jackett disabled.
- **Engine measured:** qBittorrent 5.3.0, Web API 2.16.2.
- **Device:**
  - AVD `qbt-tooling-api35-arm64` (`emulator-5580`): API 35, arm64-v8a, 4096-byte pages. No wipe.
  - **User 12**, installed with `install -r --user 12`. The profile's data was kept, so its provider set is not the pack default (see F3).
  - After the boot user 0 was in the foreground. With the owner's approval, the run switched to user 12 (`am switch-user 12`) and back to user 0 at the end. Users 13 and 14 were untouched.
- **Time:** 17:33–19:29 PKT, two emulator sessions. The emulator was stopped by PID after each session.

## Commands

```sh
build/q3/run12.sh --only CLEAN          # wraps: cd scripts && QBT_LANE=Q python3 acceptance.py --user 12 \
                                        #   --apk ../build/q3/apk/realEngineDebug.apk --sha256 9b621bdb… \
                                        #   --source-sha 4e5cd9e --test-apk ../build/q3/apk/realEngineDebug-androidTest.apk \
                                        #   --engine-stage ../../torrent-harbor-native/build/m2-android/engine-stage
build/q3/run12.sh --only A07 A08 A14 SEARCH SEARCH-REAL THEME LOG-UI ADD-INPUT LOG-REDACT
build/q3/run12.sh --only ISO A03 A07 A08 A14 CLEAN ADD-INPUT
build/q3/run12.sh --only A01 A02 A15 ISO SET A04 A06 A13 A05 SETTINGS-HUB CLEAN   # second session
build/q3/run12.sh --only A01 ISO A06 A13 CLEAN
build/q3/run12.sh --only ISO A06 A13 CLEAN                                        # after the A13 driver fix
python3 build/q3/f3_device.py; python3 build/q3/n4_device.py                      # ignored one-off helpers
```

- Results are in ignored `build/qa/run-4e5cd9e/` and `build/q3/results-*.json`. From now on the driver also keeps every invocation in `runs/results-<time>.json`, because Q2 and Q3 lost the detail of some `--only` runs when `results.json` was overwritten.
- Screenshots are in `build/qa/baseline-4e5cd9e/`: 142 screens from the driver runs, plus 23 in `f3/` and `n4/`.
- `python3 -m unittest tests.test_acceptance_selectors` passes.

## Per-ID results (MVP candidate APK, user 12)

| ID | Result | Evidence (emulator) |
| --- | --- | --- |
| PRE | PASS | Installed hash equals the build hash. 12 stage libraries matched N4's stage. User 12, no foreign engines, budget override unset. |
| A01 | PASS (retry) | Two cold starts with distinct PIDs (19:00). The first attempt (18:32), 43 s after the emulator's cold boot, was BLOCKED: `engine_state FAILED reason=READY_TIMEOUT resumable=true` at 22.7 s. Native `engine_tls_ready` came only at 16.8 s, and the service stopped the start at 19.0 s. Logcat is in `build/q3/a01-readytimeout-pid2948.txt`. See finding 1. |
| A02 | PASS | Two in-app stop/start cycles: exit 0, saved, process gone. PIDs 3075 → 3321 → 3574. Ready in 16.8 s and 14.1 s (post-boot window). |
| A15 | PASS | Listener on 127.0.0.1 only. Authenticated: v5.3.0 / 2.16.2. 401 for no auth, a foreign `Host`, cross-origin login and wrong credentials. The non-loopback connection was refused. |
| ISO | PASS | DHT, PeX and LSD off, overlay off, cellular and metered allowed. Originals kept in `restore.json`. |
| SET | PASS | Anonymous mode false → true → false via hub → Privacy. The engine re-read value matches. |
| A03 | PASS | Owned loopback seeder, 4 MiB magnet → explicit Add. 256 pieces. Device SHA-256 equals the fixture's. |
| A04 | PASS | Owned web seed, 2 MiB `.torrent` via DocumentsUI. SHA-256 matches. 2,097,152 bytes served. |
| A05 | PASS | Owned v2-only and hybrid `.torrent` files. Both checksums match, and the v1/v2 info-hashes are as expected. |
| A06 | PASS | Priorities at Add: alpha 1, beta 0, gamma 6. Alpha raised to 7 in Details. Skipped file progress 0. Alpha and gamma checksums match. |
| A07 | PASS | Paused at 15.0 % (`stoppedDL`). Graceful stop of PID 6948: exit 0, saved. Restart PID 8307, ready in 644 ms. Still paused at 15.0 % after the restart. Recheck → 512 pieces, `stalledUP`. Checksum matches. The new row was visible without scrolling. |
| A08 | PASS | Malformed magnet, corrupt `.torrent`, oversize `.torrent`, an `http://` URL in the UI ("Only https:// links are supported.") and a non-torrent page through `fetchMetadata` (202, no row). The engine PID was unchanged throughout. The first attempt (17:45) missed the `http://` rejection text within 15 s. A manual repeat and the next run showed it, so this was a timing flake. |
| A13 | PASS (after driver fix) | Exported alpha and gamma to an owned `Documents/q2-export-<hex>/`. Both match the fixture. The source keeps seeding, and the folder was removed. The first two attempts failed in the driver: the profile remembered Q2's deleted export folder, so `export.start` showed the app's correct "export folder … is missing" recovery card instead of the picker. The driver now opens the picker with `export.destination_change`. |
| A14 | PASS | Rotation (activity recreated), background and return. Same engine PID 8307. Rotation settings restored. |
| SEARCH | PASS | Provider chip and sheet, the in-app magnet's preview fetch, the Add confirmation, cancelled. |
| SEARCH-REAL | PASS | A real provider result through "Preparing preview…" into Add, cancelled. Network-dependent. |
| THEME | PASS | Light and dark Transfers, Add and Search. Night mode restored. |
| LOG-UI | PASS | Log screen, Copy (toast), storage self-check passed. |
| SETTINGS-HUB | PASS | Every hub row opened in light and dark. Storage, Networks and Trackers show `settings.applies_now`. Speed shows the unsaved bar and the discard dialog with resource IDs. `dl_limit` unchanged. Night mode restored. |
| CLEAN | PASS | Q2's seven leftover torrents and each run's torrents deleted with their files. DHT, PeX and LSD, the overlay and the network choices restored. Media fixtures removed. Final stop: exit 0, saved. Passed after every session. |
| ADD-INPUT | PASS | `LiveAddInputTest`: native support for 6 inputs, 2 native rejections with 400, 4 Android Add rejections, Add confirmation visible, 0 torrents throughout. |
| LOG-REDACT | FAIL (test debt) | `LiveSettingsLogTest` timed out after 45 s before its first checkpoint. Its tags `open-settings`, `settings-back` and `log-back` no longer exist in main (UI-R0 removed `open-settings`). Not a product fault: the JVM redaction tests pass. |

## F3 search checks (user 12, real network)

The profile enables academictorrents, animetosho, bitsearch, internetarchive, limetorrents, nekobt, nyaasi, piratebay, snowfl, torrentscsv and yts. This is user 12's existing plugin state, not the personal pack's defaults. The engine's command line was read from `ps` (`nova2.py <plugins> <category> <query>`).

| Query (category) | First row | Done | Rows | Plugins sent to nova2 |
| --- | --- | --- | --- | --- |
| Sintel (All) | 5.4 s | 21.6 s | 151 | academictorrents, bitsearch, internetarchive, limetorrents, piratebay, snowfl, torrentscsv, yts |
| Big Buck Bunny (All) | 5.3 s | 21.3 s | 209 | the same eight |
| Debian arm64 netinst (All) | 8.7 s | 21.3 s | 64 | the same eight |
| Frieren (Anime) | 8.2 s | 20.6 s | 778 | **animetosho, nekobt, nyaasi** only |

- Times are measured from the tap to the first `search.result.0` and to the moment `search.stop` disappears, sampled about once a second (UI-dump latency included).
- **Big Buck Bunny past 45 s:** with Refresh, it reached Done at about 21 s ("Still searching… (0:14)" on the way) with 104 results. At 25–55 s the rows were still shown and the status was "104 results". It was never Failed or Capped. The difference from the first run's 209 is provider variance at nova2's 15 s cutoff.
- **Cache and Refresh:** repeating Frieren / Anime within 5 minutes showed "Results from moments ago · 778 results" at once, with `search.refresh`, and started no nova2 process. Refresh started a new nova2 job with the same three plugins and ended with 778 results.
- For comparison, PH1's phone baseline had Big Buck Bunny's first row at 4.25 s and the end at 45.23 s.

## N4 force-stop resume check

Owned web-seed torrent, 48 MiB, limited to 160 KiB/s per torrent, added through the loopback API. After 150 s of download, `am force-stop --user 12` was run, then the app was relaunched. Two runs (`build/q3/n4/`):

| Run | Before force-stop | First reading after restart | 20 s later | PIDs |
| --- | --- | --- | --- | --- |
| 1 | 46.48 % | 53.12 % (read 62 s after the kill; not a resume-point measurement) | 59.70 % | 11214 → 14082 |
| 2 | 49.41 % (24.87 MB) | **39.91 %** (20.09 MB, `stalledDL`, 0 B/s), 39 s after the kill | 49.93 %, downloading | 14869 → 15453 |

- Run 2 lost 9.5 % (4.8 MB). That is within one resume-data save interval (one minute at the limit is 19.5 %).
- In both runs no engine process remained after the force-stop. The engine restarted on launch and the per-torrent limit was kept.
- After each run CLEAN deleted the torrent, restored the settings and stopped the engine (exit 0, saved).

**Pending (not run):** phone checks (A03-phone, A07-phone, A09, A11, A15-phone), A10 and long-duration checks, A19 16 KB pages, A21 phone resource use, the A13 cancel and permission-revoked paths. PH3 is running the phone checks on the APK above.

## Findings (recorded, not fixed)

1. **Lane N: no startup margin in the post-boot window.** On the first engine start 43 s after an emulator cold boot, native `engine_tls_ready` (145 CA anchors) took 16.8 s and the service's ready timer failed the start at 22.7 s (`READY_TIMEOUT`, resumable). In-app starts in the same window took 14–17 s; later starts took 0.6 s. The failure screen offers Start engine, and a retry succeeds. This is emulator-only; check whether phones show it after a reboot.
2. **Test debt (owner of `androidTestRealEngine`): `LiveSettingsLogTest` is stale since UI-R0.** It needs the hub and nav tags (`nav.settings`, the Log entry, back navigation). Until it is updated, LOG-REDACT cannot pass. Q2 attributed its LOG-REDACT failure to N4, but this staleness was also present then.
3. **Informational: the export screen remembers its last destination.** If that folder is deleted, Export shows "The export folder or its storage is missing" with Retry and Choose destination. This is correct recovery. The A13 driver now always chooses the folder explicitly.
4. AlertDialog `confirm-recheck` still has no resource ID. The driver keeps its recorded text fallback.

# Emulator acceptance run — 2026-12-03 (Q2)

**Result on the final APK (main `25bc9f4`, UI-R2 + UI-R3), user 12:** 12 steps PASS, two FAIL and eight BLOCKED.

- PASS: PRE, A01, A02, A15, ISO, SET, A03, A04, A06, A13, A05, and SETTINGS-HUB (targeted run).
- FAIL: CLEAN, LOG-REDACT.
- BLOCKED: A07, A08, A14, SEARCH, SEARCH-REAL, THEME, LOG-UI and ADD-INPUT. SETTINGS-HUB was also BLOCKED in the full run, after its targeted PASS.

The engine stopped starting at 16:40:59: user 12 had used up Android's `dataSync` foreground-service budget (**defect N4**). Every later start failed with `FOREGROUND_START_DENIED`. That caused the BLOCKED steps and both FAILs.

An earlier build in the same profile covered part of what is blocked: A07, A08, SEARCH, THEME and LOG-UI passed in user 12 on the UI-R2 APK (`c675fc4`). A14, ADD-INPUT and LOG-REDACT have no Q2 PASS on any build.

All evidence is **emulator-only**. The driver now selects by resource ID (docs/UI-TEST-TAGS.md). No text fallback fired in the final run.

## Build and environment

- **App source:** `25bc9f4` (origin/main with UI-R2 `5fe6739`, the popup resource-ID fix `2403eb1` and UI-R3 `8198b4f`). The driver comes from branch `work/q2-tags`.
- **APKs** (ignored `build/qa2/r3/` in the lane Q worktree):

  | APK | SHA-256 |
  | --- | --- |
  | `realEngineDebug.apk` | `e0372d24453d9918d82441b4c46a8d35e7f547ca12d9a1ee1e61206b6bab8793` |
  | its test APK | `09c147f49d4754e8a49950133027431c6e28b2f50940a4422adcca8f234bd600` |
  | `fakeEngineDebug.apk` | `f5dde61a03d8e1f3e6c51073b5041f1493aaafa069610a410654794789021a12` |
  | its test APK | `c42ba9c683085dad8102cba14ea384c80c6cd2e991b847df9effd1b7c65f4cac` |

- **Stages:**
  - The engine stage was built in the lane Q worktree with `python3 scripts/android_engine.py all`. `libqbtengine.so` SHA-256 is `137f51fb95d960c4095c0846ef50938c0210992670023ebb006a96775e758305`.
  - `android_engine.py apk` reported `matches_stage: true`, and PRE matched all 12 packaged libraries.
  - The Python stage and the merged P1 personal stage were reused read-only.
  - Toolchain lock SHA-256: `9b5fc8dea3a719df0adaf290520c418ddfcbc6e72ffd8eb4fbc6135598466c57`.
- **Engine measured:** qBittorrent 5.3.0, Web API 2.16.2.
- **Device:** AVD `qbt-tooling-api35-arm64` (`emulator-5580`). Android 15 `AE3A.240806.019`, API 35, arm64-v8a, 4096-byte pages. The default network is metered cellular. No wipe.
- **Profiles:**
  - The run started in user 13 (Q1's profile). User 13 reached N4 at 15:55:59.
  - The owner then assigned **user 12**, already in the foreground, to lane Q. The owner declined a new user or a global settings change.
  - User 13 was left untouched with that run's torrents.
- **Time:** final full run 16:31–16:46 PKT. Targeted SET and SETTINGS-HUB on the same APK at 16:23–16:31.

## Command

```sh
adb -s emulator-5580 install -r --user 12 build/qa2/r3/realEngineDebug.apk   # and the test APK
cd scripts && QBT_LANE=Q python3 acceptance.py --user 12 --apk ../build/qa2/r3/realEngineDebug.apk \
  --sha256 e0372d24… --source-sha 25bc9f4 --test-apk ../build/qa2/r3/realEngineDebug-androidTest.apk
```

- Exit code 1.
- Results are in ignored `build/qa/run-25bc9f4/` (`results.json`, `events.jsonl`, `selectors.md`).
- 77 screenshots are in `build/qa/baseline-25bc9f4/`, including 24 Settings hub pages in light and dark.
- The evidence was scanned for host paths and credential fields; none was found.
- `python3 -m unittest tests.test_acceptance_selectors` passes.

## Per-ID results (final APK, user 12)

| ID | Result | Evidence (emulator) |
| --- | --- | --- |
| PRE | PASS | Installed hash equals the build hash. 12 stage libraries matched. User 12. No foreign engines. Budget override unset. |
| A01 | PASS | Two cold starts, engine PIDs 28631 and 28989. 5.3.0 / API 2.16.2. Ready in 573 ms and 499 ms. |
| A02 | PASS | Two in-app stop/start cycles: exit 0, saved, process gone. PIDs 28631, 28989, 29231 and 29459 are all distinct. |
| A15 | PASS | Listener on 127.0.0.1 only. Authenticated request: v5.3.0. Refused with 401: no auth, foreign `Host`, cross-origin login, wrong credentials. Connection to the emulator's non-loopback address refused. |
| ISO | PASS | DHT, PeX and LSD off. Overlay off. Cellular and metered allowed (default transport is cellular). Originals saved in `restore.json`. |
| SET | PASS | Anonymous mode false → true → false via hub → Privacy. The engine re-read value matches each time. |
| A03 | PASS | Owned loopback seeder, 4 MiB magnet → explicit Add. 256 pieces. Device SHA-256 equals the fixture's. |
| A04 | PASS | Owned web seed, 2 MiB `.torrent` via DocumentsUI. SHA-256 matches. 2097152 bytes served. |
| A06 | PASS | Add priorities `add.file.*.priority.*`: alpha 1, beta 0, gamma 6. Alpha raised to 7 in Details. Skipped file progress 0. Alpha and gamma checksums match. |
| A13 | PASS | Exported alpha and gamma via `details.menu.export` → DocumentsUI → owned `Documents/q2-export-<hex>/`. Both match the fixture. The source keeps seeding. The folder was removed. |
| A05 | PASS | Owned v2-only and hybrid `.torrent` files over the web seed. Both checksums match, and v1/v2 info-hashes are as expected. For the hybrid torrent the API `hash` is the truncated v2 hash, not v1 (informational). |
| SETTINGS-HUB | PASS (targeted, 16:31) | Every hub row opened in light and dark. Storage, Networks and Trackers show `settings.applies_now` with no save bar. Speed: an edit shows `settings.unsaved`, and Back shows the dialog with `settings.discard_dialog.keep` and `.confirm` resource IDs. Discard left `dl_limit` unchanged. Night mode restored. In the full run it was BLOCKED (N4). |
| A07 | BLOCKED (N4) | Paused at 16.2 % (stoppedDL). The graceful stop of PID 29459 exited 0 and saved. The restart was then denied (`FGS (dataSync) timed out … u12` at 16:40:59). The new row was visible without scrolling, so Q1 defect 1 no longer reproduces. PASS on `c675fc4` in user 12 at 16:10. |
| A08 | BLOCKED (N4) | PASS on `c675fc4` in user 12 at 16:12. |
| A14 | BLOCKED (N4) | Not reached in Q2. |
| SEARCH | BLOCKED (N4) | PASS on `c675fc4` at 16:14. Provider chip and sheet, auto-fetch for the in-app magnet, Add confirmation, cancelled. |
| SEARCH-REAL | BLOCKED (N4) | On `c675fc4` it failed at 16:14 ("Preparing preview row not observed"). After the driver change (restrict to LimeTorrents through `search.providers`, Back ×3 for the sheet) a targeted rerun passed. A later full run reset the output folder, so that PASS has no saved evidence and is not counted. |
| THEME | BLOCKED (N4) | PASS on `c675fc4` at 16:15: light and dark Transfers, Add and Search. |
| LOG-UI | BLOCKED (N4) | PASS on `c675fc4` at 16:16. |
| CLEAN | FAIL (N4) | Overlay and network choices restored. Six media fixtures removed. Engine stopped. **Not done**: the seven run torrents and DHT/PeX/LSD (they need the engine). `build/qa/run-25bc9f4/restore.json` keeps the originals, so `--only CLEAN` finishes once user 12 can start the engine. |
| ADD-INPUT | BLOCKED | CLEAN did not pass. |
| LOG-REDACT | FAIL (N4) | `LiveSettingsLogTest` recorded no checkpoints, because the engine could not start. |

## UI-R3 device check (fakeEngine, user 12)

- `am instrument --user 12 -e class SettingsScreenTest,SettingsRouteTest,LogScreenTest`: **OK (6 tests)**, 14.3 s.
- Light and dark screenshots compared with the Roborazzi goldens in `android/app/src/test/screenshots/settings_*`: hub, Speed with "1 unsaved change", the discard dialog, Plugins, Log and About. Evidence and side-by-side sheets are in ignored `build/qa2/ui-r3/`.
  - Layout and content match the goldens.
  - Expected device differences:
    - Material You colours, because "Use wallpaper colours" is on in this profile;
    - the "FIXTURE DATA — NO ENGINE" banner;
    - About reads "Torrent Harbor — NO ENGINE";
    - Plugins sits behind the engine-FAILED gate instead of the golden's fixture list.
- Resource IDs: `settings.discard_dialog.confirm` and `.keep` are present in both themes. `plugins.confirm_remove` was not exercised, because no plugin is installed on fakeEngine and the real-engine steps were blocked.
- `dev.sh run` and `smoke` were not run, because they rebuild. The prebuilt APKs were installed instead.

**Pending (not run):**

- Phone checks: A03-phone, A07-phone, A09, A11, A15-phone.
- A10 service timeout and long-duration checks.
- A19 16 KB page size.
- A21 phone resource use.
- A13 cancel and permission-revoked paths.
- PH1 check 2 (PH1 reinstalls the APK above).

## Defects and observations (recorded, not fixed)

1. **N4 (lane N): the engine cannot start after the platform `dataSync` budget is used up.**
   - Seen in users 14 (03:03:48), 13 (15:55:59) and 12 (16:40:59) as `E/ActivityManager: FGS (dataSync) timed out: ServiceRecord{… u<id> …EngineService}`.
   - Every later start, including a user tap on `gate.start`, fails with `engine_state FAILED reason=FOREGROUND_START_DENIED resumable=false`.
   - The hero explains the cause, but nothing recovers until the 24 h window moves.
2. AlertDialogs other than the Settings discard dialog (for example `confirm-recheck`) still export no resource IDs. The driver keeps a recorded text fallback for them.
3. Informational:
   - The providers sheet's first Back collapses it to partial height instead of dismissing it.
   - The Add confirm button can sit under the navigation bar until scrolled.
4. Q1 defect 1 (new row above the viewport) did not reproduce on `25bc9f4` (A07 `new_row_visible_without_scroll: true`).

# Emulator acceptance run — 2026-12-02 (Q1)

**Result: 16 of 16 steps PASS on the emulator; nine IDs pending phone, 16 KB or long-duration evidence.**
This is the first single, repeatable run of the complete user flow with the packaged qBittorrent
engine. It supersedes the 2026-11-19 attempt below for the IDs it covers. All results are
**emulator-only** evidence (`emulator_only: true` on every step). It is not phone evidence.

## Build and environment

- App source: `4b69c85cc473b658e632dabd2e28ad967ce32f9a` (main at dispatch).
- APK: `realEngineDebug`, SHA-256 `1876a620b77e48260ce1800f82e083d7d67342e7fa78b20ac9b572286b812e65`.
- Test APK: SHA-256 `1fd2532cbd3c12bf1e808fa79cc0909a988c0450614d60c28af7a365bb7d767e`.
- Toolchain lock SHA-256: `155275914ca1fb327594480017777a7b0dece343a5a8024702ab4e8173d80c12`.
- Stages: the main checkout's existing engine, Python and personal-search stages were reused read-only (`-PqbtEngineStage`, `-PqbtPythonStage`, `-PqbtPersonalSearchStage`). PRE matched all 12 packaged native libraries against the engine stage.
- Engine measured: qBittorrent 5.3.0, Web API 2.16.2.
- Device:
  - Named AVD `qbt-tooling-api35-arm64` (`emulator-5580`), Android 15 `AE3A.240806.019`, API 35, arm64-v8a, 4096-byte pages.
  - Default network is metered cellular.
  - The run used a dedicated Android test user 13 ("Q1"). It did not wipe the AVD, and no other profile's data was touched.
- Time: 2026-12-02 17:01–17:29 PKT, after a fresh emulator boot (`./scripts/dev.sh emulator`, no wipe).

## Command

```sh
source scripts/env.sh
(cd android && ./gradlew --offline :app:assembleRealEngineDebug :app:assembleRealEngineDebugAndroidTest \
  -PqbtEngineStage=<main>/build/m2-android/engine-stage \
  -PqbtPythonStage=<main>/build/packaged-search/python/stage \
  -PqbtPersonalSearchStage=<main>/build/torrent-harbor/personal-stage)
adb -s emulator-5580 install -r --user 13 <apk>; adb -s emulator-5580 install -r --user 13 <test apk>
cd scripts && QBT_LANE=Q python3 acceptance.py --sha256 <apk sha256> --source-sha <commit>
```

- Exit code 0.
- Results are in ignored `build/qa/run-4b69c85/results.json` and `events.jsonl`.
- 64 screenshots are in `build/qa/baseline-4b69c85/`.
- The evidence was scanned for the WebUI API key and host user names; none was found.
- `QBT_LANE` is required on main after `2d50e2b` (script-side lease check).

## Per-ID results

| ID | Result | Evidence (emulator) |
| --- | --- | --- |
| PRE | PASS | Installed hash equals the build hash. 12 stage libraries matched. API 35, arm64-v8a, 4 KB pages, user 13. No foreign engine processes. dataSync FGS timeout override unset. |
| A01 | PASS | Two cold starts, engine PIDs 3692 and 4009. Identity 5.3.0 / API 2.16.2. Ready in 10.4 s and 11.0 s. |
| A02 | PASS | Two in-app stop/start cycles: exit 0, state saved, process gone. PIDs 3692, 4009, 4261 and 4448 are all distinct. |
| A15 | PASS | Listener on 127.0.0.1 only. Authenticated request: v5.3.0. Refused with 401: no auth, foreign `Host`, cross-origin login, wrong credentials. Connection to the emulator's non-loopback address refused. The phone LAN probe is pending. |
| ISO | PASS | Discovery (DHT, PeX, LSD) and the managed-tracker overlay were turned off. Cellular and metered transfer choices were turned on, because the emulator's only network is metered cellular. All restored in CLEAN. |
| SET | PASS | Anonymous mode false → true → false through the Settings UI. The engine re-read value matches each time. |
| A03 | PASS | Owned loopback seeder, 4 MiB magnet: VIEW intent → explicit Add. 256 pieces verified. Device SHA-256 equals the fixture's. Seeder served 4194304 bytes. |
| A04 | PASS | Owned web seed, 2 MiB `.torrent` via DocumentsUI picker. SHA-256 matches. 2097152 bytes served. |
| A06 | PASS | Multi-file priorities at Add: alpha normal, beta skip, gamma high. Alpha raised to maximum in Details. Skipped file progress 0. Alpha and gamma checksums match. |
| A07 | PASS | Paused at 17 % (stoppedDL). Graceful engine restart (PID 4448 → 7008) restored stoppedDL at the same progress. Resume completed. Recheck observed `checking`, 512 pieces verified, checksum matches. |
| A08 | PASS | Malformed magnet, corrupt `.torrent`, 10 MiB+ file and `http://` URL rejected with a message. The engine's fetch of a non-torrent HTML URL created no row. Engine PID unchanged throughout. |
| A14 | PASS | Rotation recreated the activity. Background and return kept the engine PID. Rotation settings restored. |
| SEARCH | PASS | A temporary owned provider returned a result. Tapping it opened the Add confirmation without adding a torrent. Cancelled, and the provider was removed. |
| LOG-UI | PASS | Log screen, Copy toast, Engine self-check passed. |
| CLEAN | PASS | Four run torrents deleted with their files. Discovery, overlay and network choices restored. Media fixtures removed. Engine stopped. |
| LOG-REDACT | PASS | `LiveSettingsLogTest` checkpoints passed, through `redacted_copy` to `complete`. |

**Pending (not run):**

- Phone checks: A03-phone, A07-phone, A09, A11, A15-phone.
- A10 service timeout, long-duration.
- A13 export (no export UI on `4b69c85`).
- A19 16 KB page size.
- A21 phone resource use.
- A05 v2/hybrid formats (only v1 fixtures were used).

## Defects and observations (recorded, not fixed)

1. **Transfers list: a new row at the top is not scrolled into view.** With the default sort (Added on, descending), a newly added torrent lands above the viewport. The lazy list stays anchored on the previous first row. Evidence: `35-transfers-newest-row-above-viewport.png`; A07 `new_row_visible_without_scroll: false`.
2. **Add screen keeps a rejected input after system Back.** After a rejected corrupt file, leaving with Back and reopening Add shows the stale rejected file instead of the chooser. Only Cancel clears it (`AddTorrentViewModel.cancel()`). Evidence: `45-add-reopened-stale-rejected-file.png`; A08 `stale_input_after_back: true`.
3. Note: the default network choices (Wi-Fi only, unmetered) hold every transfer as "Paused by network policy" on a cellular-only device. This works as designed; it is a test-environment prerequisite.
4. Note: `torrents/fetchMetadata` returns 202 for a non-torrent HTML URL. No row is created. The asynchronous failure reporting was not inspected.

# Emulator acceptance attempt — 2026-11-19

> Superseded by the 2026-12-02 run above for A01–A04, A06–A08, A14 and A15 (emulator scope).

**Result: 0 passed; 12 FAIL (blocked by the absent Android engine).**
The requested real-engine end-to-end verification could not be performed: the default
`realEngineDebug` APK builds, installs and opens, but its Engine screen says `FAILED` /
`engine not packaged`, with no runtime version. UI-2 added the `:engine` foreground-service
skeleton; it attempts to load `qbtengine`, which is not packaged (PLAN.md M2/M3 are not done).
The flavor name is not engine evidence. Everything below is emulator evidence; there is no phone evidence.
The earlier 2026-11-15 attempt (APK `eb0abef9…`) also recorded 12 FAIL; it is superseded by this record
and remains in git history.

## Build and environment

- App source baseline: `1589a97395772e910493431def6d6be22d5d580f` (UI-2); this record adds no code or engine.
- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- APK: `android/app/build/outputs/apk/realEngine/debug/app-realEngine-debug.apk`.
- Toolchain lock SHA-256: `7747b5e704c2db1724b319d21ca384be9f3404ee21aae2a12be0d874a51d7333`.
- Named AVD: `qbt-tooling-api35-arm64`, `emulator-5580`; Android 15, API 35, arm64-v8a, 4096-byte pages.
- Expected engine pin: qBittorrent 5.3.0, `9213075dd5f7b352208361c6a84c1c115efc898e`.
- Measured Engine-screen version: **unavailable**. No API identity was obtained.
- APK native inventory: `libandroidx.graphics.path.so`, `libdatastore_shared_counter.so`; no qBittorrent, Qt or engine JNI library.
- Host doctor: exit 0, ready/build_ready true. Default run: exit 0, build/lint/install/UI checks passed.
- Acceptance recorder `./scripts/dev.sh e2e`: exit 1 (12 FAIL). A passing setup is not a passing acceptance result.

## Fixture and setup

Executed from the repository root (host interpreter path redacted as `python3`):

```sh
./scripts/dev.sh doctor
./scripts/dev.sh run
python3 scripts/fixture_server.py        # separate session; stopped after the run
adb -s emulator-5580 exec-out "printf 'GET /fixture.bin HTTP/1.0\r\n\r\n' | toybox nc -w 5 -W 5 10.0.2.2 8765"
./scripts/dev.sh e2e
adb -s emulator-5580 logcat -d -v brief QbtEngine:I '*:S'
adb -s emulator-5580 shell dumpsys activity exit-info org.qbittorrent.android.debug
```

The retained owned random 2 MiB fixture from the previous attempt was reused and verified by the helper.
Payload SHA-256: `d7ad5ae9c6d34c747e37e097b44b130018ce39866e4c81088d4d9ad69548034e`. Metainfo (ignored, `build/tooling/e2e/fixture/`):
v1 `d50d7ca0…`, v2 `b55742bd…`, hybrid `e5cda0f6…` (file SHA-256 prefixes).
The server bound only `127.0.0.1:8765`; metainfo/magnets point to `http://10.0.2.2:8765/` (web seed, HTTP ranges).
The emulator shell fetched all 2097152 bytes via 10.0.2.2 and the SHA-256 matched. This is fixture
reachability evidence, not an app torrent download. The helper is a web seed, not a BEP 9 metadata peer.

Setup evidence (ignored, under `build/tooling/e2e/`): `doctor.raw.log`, `run.raw.log`, `fixture-server.jsonl`,
`fixture-reachability.json`, `e2e-run.raw.log`, `results.json`, `qbtengine-events.raw.log`, `exit-info.raw.log`.

## Service observation (supporting A01/A02/A15)

`QbtEngine` events show each `:engine` service process going `STOPPED → STARTING → FAILED(ENGINE_NOT_PACKAGED)`
within about 100 ms, then ending itself; exit-info records `:engine` exits as `SIGNALED` status 9 (the
deliberate UI-2 self-termination after publishing failure). No engine bound a port, so no control endpoint
or API key existed to probe. Events contain no credentials or paths.

## Per-ID results

FAIL means the pass condition was not met; blocked portions were not executed. Each JSON excerpt contains
command exit codes and output, filtered app UI nodes and targeted `QbtTooling` events. `pidof ...:engine`
returning 1 means no engine PID at sampling time. In command blocks `$ADB` is `adb -s emulator-5580`;
repeated identical commands are counted. No SAF export, exported-file checksum, control-port forward,
LAN probe or authenticated API probe is claimed.

### A01 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: API and Engine screen report the pinned qBittorrent identity/build.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. APK native entries contain only AndroidX helpers, no qBittorrent/Qt/JNI engine.
- Not executed: Real-engine scenario cannot execute on this APK.
- Redacted log excerpt: `build/tooling/e2e/A01.json`.
- Observation time (UTC): `2026-11-19T14:06:02.933882+00:00`.

```sh
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A02 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Three cold starts and stops reach bounded engine readiness without duplicates/aborts.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. Three app cold starts returned to missing-engine UI; no :engine PID.
- Not executed: Engine stop/readiness/duplicate-engine/native-abort checks unavailable.
- Redacted log excerpt: `build/tooling/e2e/A02.json`.
- Observation time (UTC): `2026-11-19T14:06:16.717156+00:00`.

```sh
$ADB shell 'am force-stop org.qbittorrent.android.debug'  # 3 invocations
$ADB shell 'am start -W -n org.qbittorrent.android.debug/org.qbittorrent.android.MainActivity'  # 3 invocations
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'  # 4 invocations
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'  # 4 invocations
$ADB shell 'pidof org.qbittorrent.android.debug:engine'  # 3 invocations
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A03 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Owned 2 MiB fixture downloads on Android and its SHA-256 matches.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. No Add/transfer UI; the fixture remains on the Mac; no Android checksum exists.
- Not executed: Real-engine scenario cannot execute on this APK.
- Redacted log excerpt: `build/tooling/e2e/A03.json`.
- Observation time (UTC): `2026-11-19T14:06:18.700129+00:00`.

```sh
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A04 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Fixture magnet is accepted; metadata progress/errors are visible.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. Fixture hybrid magnet intent delivered; Engine gate remains; no metadata UI.
- Not executed: Metadata exchange not exercised; HTTP web seed is not a BEP9 peer.
- Redacted log excerpt: `build/tooling/e2e/A04.json`.
- Observation time (UTC): `2026-11-19T14:06:21.018534+00:00`.

```sh
$ADB shell 'am start -W -a android.intent.action.VIEW -d '"'"'magnet:?xt=urn%3Abtih%3A4e8ddfa045ef5fe23319dd28437cc39a486eca50&xt=urn%3Abtmh%3A1220563c2b49a1d3ac3aaea8c0eda18b028e583e128b492cd7f0c177b0ed5da1d74a&dn=fixture.bin&xs=http%3A%2F%2F10.0.2.2%3A8765%2Fhybrid.torrent&ws=http%3A%2F%2F10.0.2.2%3A8765%2Ffixture.bin'"'"' -n org.qbittorrent.android.debug/org.qbittorrent.android.MainActivity'
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A05 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: v1, v2 and hybrid fixtures each transfer and match SHA-256.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. One fixture has v1/v2/hybrid metainfo; no Android format intake/transfer is available.
- Not executed: Real-engine scenario cannot execute on this APK.
- Redacted log excerpt: `build/tooling/e2e/A05.json`.
- Observation time (UTC): `2026-11-19T14:06:23.013803+00:00`.

```sh
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A06 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Multi-file deselection and priorities are honored.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. No file-selection/priorities UI. The 2 MiB fixture is single-file.
- Not executed: Multi-file fixture and priority operations require the missing engine/intake.
- Redacted log excerpt: `build/tooling/e2e/A06.json`.
- Observation time (UTC): `2026-11-19T14:06:25.009460+00:00`.

```sh
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A07 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Pause/restart restores resume data/pieces and recheck completes.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. No torrent, verified pieces, pause/recheck controls or resume state.
- Not executed: Real-engine scenario cannot execute on this APK.
- Redacted log excerpt: `build/tooling/e2e/A07.json`.
- Observation time (UTC): `2026-11-19T14:06:27.008088+00:00`.

```sh
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A08 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Malformed magnet, corrupt/oversize metainfo and unsupported URL have recoverable errors.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. Malformed magnet and unsupported URL intents leave Engine gate; no validation feedback.
- Not executed: Corrupt/oversize metainfo intake is absent and was not exercised.
- Redacted log excerpt: `build/tooling/e2e/A08.json`.
- Observation time (UTC): `2026-11-19T14:06:31.552688+00:00`.

```sh
$ADB shell 'am start -W -a android.intent.action.VIEW -d '"'"'magnet:?xt=invalid'"'"' -n org.qbittorrent.android.debug/org.qbittorrent.android.MainActivity'
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'  # 2 invocations
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'  # 2 invocations
$ADB shell 'am start -W -a android.intent.action.VIEW -d ftp://127.0.0.1/unsupported.torrent -n org.qbittorrent.android.debug/org.qbittorrent.android.MainActivity'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A11 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Wi-Fi/cellular transitions obey effective engine transfer policy.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. Emulator Wi-Fi and data toggled off/on through adb; original settings restored.
- Not executed: No transfer/effective network policy; emulator cellular is not physical radio evidence.
- Redacted log excerpt: `build/tooling/e2e/A11.json`.
- Observation time (UTC): `2026-11-19T14:06:38.038044+00:00`.

```sh
$ADB shell 'settings get global wifi_on'  # 4 invocations
$ADB shell 'settings get global mobile_data'  # 4 invocations
$ADB shell 'svc wifi disable'
$ADB shell 'svc data disable'
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'  # 3 invocations
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'  # 3 invocations
$ADB shell 'svc data enable'  # 2 invocations
$ADB shell 'svc wifi enable'  # 2 invocations
$ADB shell 'settings put global wifi_on 1'
$ADB shell 'settings put global mobile_data 1'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A13 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Completed multi-file SAF export matches adb shell sha256sum; cancel/revocation recover safely.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. No completed torrent/export UI; no SAF picker or exported files.
- Not executed: SAF tree export, adb shell sha256sum, cancellation and revocation NOT RUN.
- Redacted log excerpt: `build/tooling/e2e/A13.json`.
- Observation time (UTC): `2026-11-19T14:06:40.050147+00:00`.

```sh
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A14 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Engine session survives rotation, background and activity recreation appropriately.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. Rotation and task/activity recreation keep missing-engine UI; settings restored.
- Not executed: No engine session exists whose survival could be checked.
- Redacted log excerpt: `build/tooling/e2e/A14.json`.
- Observation time (UTC): `2026-11-19T14:06:47.738693+00:00`.

```sh
$ADB shell 'settings get system accelerometer_rotation'  # 2 invocations
$ADB shell 'settings get system user_rotation'  # 2 invocations
$ADB shell 'settings put system accelerometer_rotation 0'
$ADB shell 'settings put system user_rotation 1'
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'  # 3 invocations
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'  # 3 invocations
$ADB shell 'settings put system user_rotation 0'  # 2 invocations
$ADB shell 'input keyevent KEYCODE_HOME'
$ADB shell 'am start -W -f 0x10008000 -n org.qbittorrent.android.debug/org.qbittorrent.android.MainActivity'
$ADB shell 'settings put system accelerometer_rotation 1'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

### A15 — FAIL

- APK SHA-256: `44b6b143114cfc7b5897d2d816c64c390c315f4285894b5851c80f87d084971f`.
- Engine version from screen: unavailable (`FAILED: engine not packaged (no version displayed)`).
- Expected: Authenticated loopback works; missing key/invalid origin refused; non-loopback unreachable.
- Observed: Engine screen reports FAILED / engine not packaged; no runtime version. No :engine PID; app service inventory captured. No runtime control endpoint/port/key is exposed by this build.
- Not executed: adb forward, Mac unauthenticated/invalid-origin probe and emulator non-loopback probe NOT RUN: no engine port. Connection refusal on an invented port would not prove isolation.
- Redacted log excerpt: `build/tooling/e2e/A15.json`.
- Observation time (UTC): `2026-11-19T14:06:49.789035+00:00`.

```sh
$ADB shell 'pidof org.qbittorrent.android.debug:engine'
$ADB shell 'dumpsys activity services org.qbittorrent.android.debug'
$ADB shell 'uiautomator dump /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'cat /data/local/tmp/qbt-tooling-ui.xml'
$ADB shell 'logcat -d -v brief -t 80 QbtTooling:I '"'"'*:S'"'"''
```

## Notes and limits

- A04: the fixture hybrid magnet was delivered by VIEW intent; the app has no intake, so it was neither accepted nor rejected.
- A11: original `wifi_on=1`, `mobile_data=1`; observed 0/0 while disabled; restored to 1/1. Emulator radios are not phone evidence.
- A13: no completed torrent or export UI exists, so no SAF tree export or `adb shell sha256sum` comparison was possible.
- A14: original `user_rotation=0`, `accelerometer_rotation=1`; rotated to 1 and back, backgrounded and recreated the task with `-f 0x10008000`; settings restored.
- A15: no engine port exists. `adb forward`, the Mac no-key probe and the emulator non-loopback probe were NOT run;
  a refusal on an invented port would not prove isolation, so none was substituted.

No retry with a different fixture or weaker check was made. No emulator wipe, alternate AVD/port, app data
reset, global log clearing, phone installation or desktop qBittorrent change was performed.

Required next prerequisite: native M2/M3 (packaged `qbtengine` with JNI/Qt/core start/stop) and UI-3+
transfer/storage/export integration; then `scripts/e2e.py` needs real scenario drivers, since it currently
refuses any Engine screen other than the missing-engine gate.

# M4-lifecycle acceptance — 2026-11-29

Tested on `qbt-tooling-api35-arm64` (Android 15/API 35, 4096-byte pages) with
notifications denied. The final realEngineDebug APK SHA-256 was
`892928bdda4b8d803dce37a81f885b7525a3583ac4479f9516d797b096b04e99`.
Authenticated identity was qBittorrent 5.3.0 / Web API 2.16.2.

- **A10 — partial.** ActivityManager fired a real `dataSync` timeout under a 42-second
  override. The native engine reported `saved=true` and exit 0 for the empty profile,
  the process exited, and Engine showed the resumable budget result. The SystemUI boot
  ANR dialog temporarily covered that screen. Android refused the explicit restart in a
  fresh process after the duration was restored. The app displayed the rejection and
  kept running. Launch after the emulator reboot succeeded. Active-transfer resume was
  unrun. Evidence `build/m4-lifecycle/system-timeout-observed.json` and
  `post-timeout-restart.jsonl` in the same directory.
- **A14 — pass.** Home/return and 90° activity recreation preserved the same authenticated
  engine process and Transfers screen. Stop stayed visible in both layouts. The rotation
  settings and notification permission were restored. Evidence
  `build/m4-lifecycle/final-physical-restart.jsonl`, `02-final-rotated.png` and
  `07-background-return.png` in the same directory.

# Add-input hardening acceptance — 2026-11-29

- **A08 — partial.** On `qbt-tooling-api35-arm64` (API 35, 4096-byte pages), APK
  SHA-256 `b17a97f322f734eeaa54fe095a148e13897247853a6bbc798790cb37c44e8d12`
  matched the installed base APK. Existing benign rejected magnet fixtures returned
  HTTP 400 from both Add and metadata fetch. Authenticated qBittorrent 5.3.0 /
  Web API 2.16.2 continued to respond in PID 3751, with no torrent added. Android
  Add showed rejection text for the same magnet fixtures and plain HTTP and FTP.
  The valid hybrid reached explicit confirmation and was cancelled. See
  `build/add-input-hardening/runtime-report.json`. Live corrupt and oversize
  `.torrent` cases, provider failures, and further URL variants remain open.

## Physical phone PH1 — 2026-12-03

vivo X300 Pro (V2514), OriginOS 6, Android 16/API 36, ARM64, 4,096-byte pages. USB and Wi-Fi. The owner enabled Torrent Harbor's high background power allowance. Autostart was left out of this run. Stay awake was off for the longest locked-display interval.

| Build | Source | SHA-256 | Phone checks |
| --- | --- | --- | --- |
| A | Q2 pre-UI-R2, `d43caf2` | `940120cf9b30ecbac4f3a86a0343ca198a4a0dd212efbf77753db41845d297d3` | 1, 3–7 |
| B | Q2 UI-R2/UI-R3, `25bc9f4` | `e0372d24453d9918d82441b4c46a8d35e7f547ca12d9a1ee1e61206b6bab8793` | 2 |

| PH1 check | Result | Phone evidence |
| --- | --- | --- |
| 1 · Cold launch and endpoint | Pass | Authenticated qBittorrent 5.3.0 and Web API 2.16.2 on loopback. Unauthenticated, foreign Host and cross-origin probes returned HTTP 401. |
| 2 · Search and previews | Partial | With Bitsearch on and AcademicTorrents off, Sintel and Debian arm64 netinst completed. Big Buck Bunny retained 197 results at the 45 s deadline. Sintel's magnet and a LimeTorrents detail page each reached the 11-file Add preview. |
| 3 · Legal download and pause/resume | Pass | Sintel completed at 129,302,391 bytes. Pause held progress, resume advanced and the MP4 SHA-256 matched the verified reference. |
| 4 · Background and force-stop | Partial | Big Buck Bunny advanced with the display off for about five minutes in the same PID before a brief display wake. Ten continuous minutes remain unverified. Both transfers resumed automatically after force-stop but rolled back from 30.8% to 1.6% and from 80.1% to 0.04%, respectively (lane N). |
| 5 · Export | Pass | All 11 files exported to `Documents/TorrentHarbor-PH1/Sintel` matched the app copies in size and SHA-256 via ADB. |
| 6 · Delete keep/remove files | Pass | Deleting Sintel kept its files. Deleting the completed Big Buck Bunny with file deletion on removed its three files. Both transfers disappeared from the list. |
| 7 · Settings and Log | Pass | Settings and Log opened. Visible Log entries and PID-scoped captures contained zero matches for the active WebUI credentials or credential patterns searched. |

Build B remains installed. The app is usable for supervised transfers. Full phone MVP qualification remains open on search completion, the uninterrupted screen-off interval and forced-restart progress preservation. Per-query timing, provider counts and redacted evidence references are in the [PH1 handoff](handoffs/2026-12-03-PH1.md).

## Physical phone PH2 — 2026-12-03

vivo X300 Pro, Android 16/API 36, ARM64, 4,096-byte pages. Continued on the installed Build B (`25bc9f4`, SHA-256 `e0372d24453d9918d82441b4c46a8d35e7f547ca12d9a1ee1e61206b6bab8793`).

- **Specialist search · Pass.** Nyaa.si, NekoBT and Anime Tosho returned 1,000, 50 and 75 rows for Sousou no Frieren. YTS returned two rows for Nosferatu 1922. No provider error or timeout was observed in the four sequential jobs.
- **Ten-minute screen-off · Pass.** From **2026-12-03 17:00:02 PKT** through **2026-12-03 17:10:02 PKT**, the monitor recorded 21 samples at 30-second intervals. Screen states were OFF. The last-wake marker was unchanged. The engine kept the same PID and foreground service. Wi-Fi and USB power stayed available. The Sintel seed remained complete with zero payload downloaded. Reported payload upload increased by 0 bytes. Evidence in `02-screen-off.jsonl`, `monitor-events.jsonl` and the pre-lock app-only screenshot `02-sintel-seeding-before-lock.png`.
- **Android dataSync budget · Baseline recorded.** Baseline **2026-12-03 17:10:03 PKT**. Engine PID **5525**. Sintel was **stalledUP** with 100% complete, zero bytes remaining, 0 bytes downloaded, and 0 bytes uploaded. The package service showed **isForeground=true**, type **0x00000001 (dataSync)**. Battery **65%**, charging over USB, Wi-Fi default, screen off. Earliest collection **2026-12-04 00:10:03 PKT**. No sampling is scheduled between these checkpoints. Timeout and Start recovery are pending collection. Evidence in `03-unplug-baseline.jsonl`.

See the [PH2 handoff](handoffs/2026-12-03-PH2.md) for timing evidence and the reconnect collection.

## Physical phone PH3 — 2026-12-07

vivo X300 Pro, Android 16/API 36, ARM64, 4 KB pages. Q3's realEngine candidate from `4e5cd9e`, SHA-256 `9b621bdb68f0db0db5acbc19c6f46f169b3da003dde503578bdbe0d0e975ad32`, installed in place.

| Check | Result | Phone evidence |
| --- | --- | --- |
| PH2 baseline follow-up | Inconclusive | Original Build B engine PID exited about 6 h 43 min after baseline. Package exit history recorded SIGKILL with an unknown reason. Retained App Log events did not establish a dataSync timeout. |
| Upgrade and engine service | Pass | Installed base matched the Q3 digest. Authenticated qBittorrent 5.3.0 / API 2.16.2. Foreground service reported specialUse only. Sintel and the ten enabled providers persisted. |
| Search and cache | Pass | Four requested queries reached Done within 14.17–19.05 s in the UI. A second Sintel search showed 166 cached rows by 2.44 s without a new engine job. Anime-category routing selected the three specialist providers and reached Done with 927 deduplicated rows. |
| Force-stop recovery | Pass | After three minutes, Big Buck Bunny was 16.53% complete. The restored download counter rolled back by 4.14 MB, about 16 seconds at the measured rate. A new engine PID auto-resumed and advanced from 15.70% post-check to 16.65%. |
| Seven-hour specialUse soak | Inconclusive | December 7 baseline at 12:11:35 PKT, PID 25494, specialUse, 20% battery. At 01:23:05 PKT on December 8, PID 12154 was foreground specialUse, battery 46% with Wi-Fi, and Sintel complete. Device uptime placed a reboot at about 20:05 PKT on December 7. No timeout marker was observed. |

The tested phone flows passed. The reboot prevented verifying a continuous seven-hour engine lifetime. **Waived by the owner on 2026-12-08:** the soak is no longer an MVP requirement; an engine stop is an accepted risk because the app resumes from the last one-minute save when reopened. See the [PH3 handoff](handoffs/2026-12-07-PH3.md) for raw counts, timings and evidence.

## Physical phone PH4 — 2026-12-08

vivo X300 Pro (V2514), Android 16/API 36, ARM64, 4 KB pages. R1 release 1.0.0-mvp was installed alongside debug. APK SHA-256 `829e0b883957034014bb1912db3e777615322ad5b93178db67126ebbcc29b78e`, signing certificate SHA-256 `d62d50e056b2d74e52576c428426362da62206147017b357cbad8ad27bad229c`. Installed base matched the named APK.

| Check | Result | Observation |
| --- | --- | --- |
| Release startup | Pass | Transfers showed Running and the exact release engine service reported foreground type `0x40000000` (specialUse). Debug remained installed. |
| Search | Pass | Sintel showed a first row by 4.68 s and finished by 18.48 s with 121 rows. |
| Non-debuggable | Pass | `run-as` exited 1 with “package not debuggable.” |
| Add and complete legal torrent | Partial | The 7.15 MiB NASA Blue Marble torrent previewed and added. It stalled at 0.0% and did not complete during the 110-second check. |
| Export and restart restoration | Blocked | Requires a completed transfer and reconnect. |
| Log credential check | Unrun | The phone dropped off USB and the owner paused testing. |

Initial daily-use sign-off was **NO-GO at this checkpoint**. See the [PH4 handoff](handoffs/2026-12-08-PH4.md).


### PH4 resumed — 2026-12-08

Same R1 release APK and phone. Wi-Fi was the default network. No product code changed.

| Check | Result | Observation |
| --- | --- | --- |
| NASA Blue Marble HTTPS-only fixture | Unresolved · lane N | The original release transfer remained Stalled at 0.0% with zero connections. Its exported metainfo retained the NASA HTTPS URL and had no announce trackers. Debug's authenticated API showed the same web seed and only disabled private-discovery rows. Debug also stalled at 0%. |
| Big Buck Bunny from Search | Pass | App Log history showed `12:24:23 PKT · Add failed: Engine rejected conflicting operation`. The TorrentsCSV reproduction reached enabled Add by 2.25 s, three-file metadata by 4.68 s, and the expected transfer after one Add tap. The transfer was 100% at the 122.48 s sample. The historical conflict did not recur. |
| Export | Pass | All three files under `Documents/TorrentHarbor-PH4/Big Buck Bunny/` matched the app copies in size and SHA-256. |
| Force-stop and restore | Pass | Release PID changed from 26542 to 22817. The specialUse foreground service and exact completed transfer at 100% were restored. Debug PID remained 12154. |
| Release Log | Pass for inspected rows | 75 App and Engine rows scanned through the end. Zero credential-pattern matches. |

**GO for daily peer-backed use on the tested vivo.** The HTTPS-only stall and historical Add conflict are recorded in the [PH4 handoff](handoffs/2026-12-08-PH4.md).
