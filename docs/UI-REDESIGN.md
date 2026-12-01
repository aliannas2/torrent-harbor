# Torrent Harbor UI redesign (UI-R)

Coordinator audit, 2026-12-01, at `1e5cc90`. This document supersedes the navigation rule in [UI-PLAN.md](UI-PLAN.md) section 5 ("Bottom bar is not used") and extends section 7 (Visual design). Everything else in UI-PLAN still applies: engine API contract, security rules, the `EngineGate` principle, and the do/don't lists in section 10. Owned by lane U ([AGENT-WORKFLOW.md](AGENT-WORKFLOW.md)).

## 1. Audit: what is wrong today

Evidence: screenshots under ignored `build/packaged-search/`, `build/first-download/`, `build/torrent-harbor/` and `build/preview-error/`, plus a code inspection.

| Problem | Where | Effect |
| --- | --- | --- |
| Tooling-POC footer "The self-check tests private cache storage only. / Run self-check" rendered under every screen | `MainActivity.kt` setContent `Column` around `QbtNavHost` | Uses about 15% of every screen and cuts off lists and Settings. `scripts/dev.py smoke` finds the button by this label |
| No `TopAppBar`, no `Icon` anywhere (`grep` finds 0 of each); no icons dependency | all `ui/**` | Text "Back" links, no visual hierarchy, nothing like an Android app |
| Transfer list header: five full-size buttons (Add, Search, Settings, Log, Stop engine) on two rows, a policy sentence, text "Pause all / Resume all", a half-width search field and a "Sort: Added on, descending" text link | `TransferListScreen.kt` | About 45% of the screen is controls before the first torrent |
| Details: 13 outlined buttons (Start, Stop, Force start, Recheck, Reannounce, 3 limits, Set location, Rename, Export, Copy magnet, Delete) in a flow row above the content | `TorrentDetailsScreen.kt` | Actions crowd out the content. Delete is styled the same as Copy magnet |
| Add: raw paths like `/storage/emulated/10/Android/data/org.qbittorrent.an…` as choice chips; the magnet shown in a filled box that looks like a text field; Cancel/Add buttons floating mid-screen | `AddTorrentScreen.kt` | Hard to read and it looks like a form error. The primary action is not anchored |
| Search: the provider and category selectors are stacked as wide outlined buttons, with a separate Search button; every row says "Seeds Unknown · Peers Unknown" | `SearchScreen.kt` | Low information density and repetitive text |
| Settings: one long scroll that mixes instantly applied app settings (storage, networks, trackers) with engine preferences that need **Save**, and a raw path as the folder label | `SettingsScreen.kt` | It is unclear what Save covers |
| Theme: 17 lines, default `Typography()`, no fallback seed or brand color, no spacing or shape tokens, no shared components (`EmptyState`/`ErrorState` are bare `Text`) | `ui/theme/QbtTheme.kt`, `ui/common/` | Each screen styles itself, which leads to drift |

The functional depth is good. The redesign changes structure and presentation, not behaviour.

## 2. Design direction

- **Brand.** Take colours from the launcher icon (`res/mipmap-xxxhdpi/ic_torrent_harbor.png`): navy field (about `#1B2A4E`) and teal ring (about `#3DBE8E`). Keep Material 3 dynamic colour on Android 12+. When dynamic colour is off or unavailable, use a scheme generated from the teal seed. Add an in-app toggle "Use wallpaper colours" (default on).
- **Content first, actions second.** Each screen has one primary action: a FAB or a filled button in a bottom bar. Use toolbar icons for frequent actions. Put the rest in an overflow menu or a bottom sheet. Show destructive actions in the error colour and confirm them in a sheet.
- **Human labels.** Name storage roots "Phone storage (app folder)" and "Private app storage". Show the path only as secondary text in Settings → Storage. Never show the package name in primary text.
- **Numbers.** Speeds, sizes, percentages and counts use tabular figures (`fontFeatureSettings = "tnum"`) so rows do not jitter while polling. Show unknown counts as "—" with one explanatory legend, not as "Unknown" repeated per field.
- **States.** Shared `LoadingState`, `EmptyState`, `ErrorState(retry)`, `EngineStoppedState` and `PolicyPausedBanner` components on every screen.
- **Accessibility.** 48 dp touch targets; a `contentDescription` on every icon-only control; state never shown by colour alone; layout must work at font scale 1.3 and in dark theme.

## 3. App shell and navigation

```text
┌───────────────────────────────┐
│ Torrent Harbor   [●Running] ⋮ │  top app bar; engine chip opens Engine sheet
├───────────────────────────────┤
│  screen content               │
│                         (+)   │  FAB on Transfers = Add torrent
├───────────────────────────────┤
│  ⇅ Transfers   ⌕ Search  ⚙ Settings │  NavigationBar (top-level only)
└───────────────────────────────┘
```

- **Top-level destinations** (bottom `NavigationBar`): Transfers, Search, Settings. Details, Add, Plugins, Log, Engine and Export are pushed screens with a back arrow. The navigation bar is hidden on pushed screens.
- **Engine status** is a chip in the top bar of every top-level destination (Running / Starting / Stopped / Failed / Paused by network policy). Tapping it opens the Engine screen (Start/Stop, version, port, uptime, diagnostics). `EngineGate` behaviour is unchanged.
- **Self-check** moves to Engine → Diagnostics ("Storage self-check"). It keeps its event name `self_check` and gets a stable tag, and `scripts/dev.py smoke` moves to the tag in the same change.
- **Settings hub**: a grouped list that opens sub-screens:
  - Storage
  - Networks
  - Speed & schedule
  - Queue & sharing
  - Privacy
  - Trackers
  - Search plugins
  - Log
  - About & licences
  - Advanced (WebView placeholder until UI-6 lands)

  Group rows show icons and current-value summaries. App-local settings apply immediately. Engine preferences save per sub-screen with the existing diff and re-read logic.

## 4. Screen targets

- **Transfers.** Top bar has search and sort icons; the overflow menu holds Pause all, Resume all, Alternative speed limits and Stop engine. Below it, a compact speed summary strip (↓ / ↑ totals, alt-speed indicator) and a horizontally scrolling filter chip row with counts. The list uses cards or list items:
  - line 1: name, plus a state chip
  - line 2: a 4 dp progress bar
  - line 3: percentage, speeds and ETA in tnum
  - line 4: size · seeds/peers

  Long-press selects multiple items and swaps the top bar for a contextual action bar. Empty state: "No torrents yet", with Add and Search buttons. FAB opens Add.
- **Details.** The top bar holds the torrent name (two lines), a Start/Stop icon toggle and an overflow menu grouped as: Limits… (sheet), Location & rename…, Recheck, Reannounce, Force start, Export .torrent, Copy magnet, Delete… (error colour, confirmation sheet with the "also delete files" choice, off by default). Below it, a header card with large percentage, state, progress and piece bar. A primary tab row: Overview / Files / Trackers / Peers. Overview shows stats as a 2-column grid of label/value tiles in tnum.
- **Add.** Pushed full-screen with a back arrow. Source card (icon, name and source type). For magnets without metadata, the file list fetches automatically after opening, as long as the confirmation flow allows that (fetching uses the network but never adds; keep the explicit Add confirmation). Otherwise show a prominent "Fetch file list" tonal button. Destination is a single selector row with a human label and free space, opening a sheet. Options (start immediately, sequential, first/last pieces) go in an "Options" section. The bottom app bar holds **Cancel** and **Add**, with the file count and size summary above them.
- **Search.** Material `SearchBar` at the top; below it a filter chip row (providers multi-select sheet, category, sort). Results are list items: title (two lines), then provider · size · seeds↑ peers↓ with "—" for unknowns. Tapping a result opens Add. The top bar links to Search plugins. Empty, searching (with progress and a Stop action) and error states.
- **Plugins.** A list with an enable switch per provider, a trust/source line, and Install from catalog / Import file actions in the top bar. Removal goes through a confirmation sheet.
- **Log.** Filter chips for source and severity, a monospace list, and Copy/Share in the top bar.
- **Engine.** A status hero card, details list, Start/Stop button, Diagnostics section (self-check, copy redacted diagnostics) and a link to Log.

## 5. Implementation shape

- `ui/theme/`: `HarborTheme` (colour schemes and dynamic toggle), `Type.kt` (scale plus a `Numeric` style with tnum), `Shape.kt`, `Spacing` tokens (4/8/12/16/24/32), `StatusColors` (the semantic mapping from UI-PLAN section 7).
- `ui/components/`:
  - layout: `HarborScaffold`, `HarborTopBar`, `EngineStatusChip`, `SectionHeader`
  - preferences: `PreferenceRow` (switch / navigation / value / slider)
  - data display: `StatTile`, `SpeedText`, `ProgressWithPieces`, `StateChip`, `StorageLabel`
  - interaction: `ConfirmSheet`
  - states: `LoadingState`, `EmptyState`, `ErrorState`
- Icons: `androidx.compose.material:material-icons-extended` at a pinned version, or a reviewed subset copied as vectors. Record the choice in the lock.
- ViewModels, repositories and API calls stay as they are. Change one only when a screen needs new derived state. Put that change in a separate commit with its test.
- **Screenshot tests**: Roborazzi on Robolectric (JVM, no device), pinned. A test per screen and per key state, in light, dark and font scale 1.3, fed by the existing `fakeEngine` fixtures. Commit the golden images under `android/app/src/test/screenshots/`. Run `verifyRoborazzi*` in the normal JVM test task so regressions fail locally. Screenshots of `fakeEngine` data must still show the "NO ENGINE" labelling where the app shows it.
- **Stable tags**: every interactive element gets `testTag("<screen>.<element>")` (for example `transfers.fab_add`, `details.menu.delete`, `engine.self_check`), with `testTagsAsResourceId = true` at the root. Record the full tag list in `docs/UI-TEST-TAGS.md` as the contract with lane Q.

## 6. Packages

| ID | Package | Depends on | Done when |
| --- | --- | --- | --- |
| UI-R0 | Design system, shell, navigation bar, engine chip, self-check relocation, stable tags and screenshot infrastructure. Transfers restyled as the reference screen | — | **Owner approval checkpoint**: Transfers in light and dark plus the shell, shown as screenshot goldens in the handoff. `dev.py smoke` uses the tag. All existing JVM and instrumentation tests pass |
| UI-R1 | Details (overflow grouping, header card, tabs, stat grid, delete sheet) | UI-R0 | Goldens for all four tabs and the delete sheet; existing Details tests pass |
| UI-R2 | Add and Search, including auto-fetch decision and destination sheet | UI-R0 | Goldens per state (magnet pending, file tree, error 415, search empty/running/results) |
| UI-R3 | Settings hub, sub-screens, Plugins, Log, Engine and About | UI-R0 | Save semantics unchanged and tested per sub-screen; goldens |
| UI-R4 | Polish pass: motion defaults, plurals, TalkBack labels, font scale 1.3 and dark-theme review of every golden; empty and error copy | UI-R1–R3 | Accessibility checklist in the handoff; lint has no new warnings |
| UI-R5 | Live verification on the real engine (lane Q runs the drivers by tag on the baseline AVD) | UI-R1–R4 merged | Updated device screenshots for each screen; driver migration complete |

Feature lanes (UI-7 export, later RSS and the torrent creator) build their screens with the UI-R0 components and do not start screen work before UI-R0 merges.
