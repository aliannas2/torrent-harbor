# UI test tags

Stable `Modifier.testTag` values that tests and device drivers use to find UI nodes. Since UI-R0, `MainActivity` sets
`testTagsAsResourceId = true` at the root of the app. Each tag below therefore also appears as the `resource-id`
of its node in a UI Automator dump. `scripts/dev.py smoke` relies on this to find the self-check.

Rules:

- New tags use `<screen>.<element>` in lower snake case, for example `transfers.fab_add`. Tags for repeated items
  end in the item key, for example `transfers.row.<hash>`.
- Tags in the tables below are a contract with lane Q. To rename one, update this file, the JVM and instrumented
  tests, and `scripts/` in the same change.
- Tags hold only synthetic or structural identifiers. Never put torrent names, paths, URLs or credentials in a tag.
  The only exception is the info-hash in row keys, which the screen already shows.
- Use visible text in tests only where the text itself is the requirement, such as the fixture labelling.

## Shell (`ui/components/Tags.kt`)

| Tag | Node |
| --- | --- |
| `nav.transfers`, `nav.search`, `nav.settings` | Bottom navigation items. Shown only on the three top-level destinations. |
| `shell.back` | Back arrow in the top bar of a pushed screen (content description "Back"). |
| `shell.engine_chip` | Engine status chip in the top bar of top-level screens. Opens Engine. |
| `shell.policy_banner` | Network-policy banner under the Transfers speed row, shown when policy is PAUSED or ERROR. |
| `gate` | Engine-not-running state that replaces engine-backed content. |
| `gate.start` | Start engine button in the gate. |
| `gate.open_fixture` | "Open fixture transfer list (NO ENGINE)". Present only in `fakeEngine` builds. |
| `open-log` | Opens the log, from the gate and from Engine → Diagnostics. |
| `fixture-banner` | "FIXTURE DATA — NO ENGINE" banner. Shown on every screen that reads fixture data. |

## Engine (pushed from the chip)

| Tag | Node |
| --- | --- |
| `engine.hero` | Large state label and reason. |
| `engine.start`, `engine.stop` | Engine start and stop buttons. |
| `network-policy-state` | Network policy line. |
| `engine.self_check` | "Run storage self-check" button under Diagnostics. Records the `self_check` app event. |
| `engine.self_check_result` | Result line, "Self-check passed" or "Self-check failed". |

## Transfers

| Tag | Node |
| --- | --- |
| `transfers.search_toggle`, `transfers.search` | Shows the name filter field, and the field itself. |
| `transfers.menu` | Overflow menu, with items `transfers.menu.pause_all`, `transfers.menu.resume_all`, `transfers.menu.log`, `transfers.menu.stop_engine`. |
| `transfers.speed_summary` | Global ↓/↑ speed row. |
| `transfers.alt_speed` | Alternative speed limit toggle (content description "Alternative speed limits"). |
| `transfers.sort` | Sort button, with items `transfers.sort.<SortKey>`. |
| `transfers.filter.<StatusFilter>` | Status filter chips, for example `transfers.filter.DOWNLOADING`. |
| `transfers.list` | The `LazyColumn`. Tests scroll it with `performScrollToKey(<hash>)`. |
| `transfers.row.<hash>` | One torrent row. Its item key is the info-hash. |
| `transfers.selection_bar` | Multi-select top bar. Its actions use the content descriptions "Start", "Stop", "Delete" and "More actions". |
| `transfers.empty` | Empty-list state. |
| `transfers.fab_add` | Add torrent button. |
| `transfer-message`, `delete-files`, `confirm-delete` | Snackbar text and the delete dialog. These tags are unchanged. |

## Settings

| Tag | Node |
| --- | --- |
| `settings.dynamic_color` | "Use wallpaper colours" switch. Shown only on Android 12 and later. |

The Settings form, Details, Log, Add, Search and Plugins screens keep their existing tags (`settings-*`, `setting-*`,
`details-*`, `log-*`, `add-*`, `provider-query`, `run-search`, …). UI-R1 to UI-R3 will move them to this scheme.

## Renamed or removed in UI-R0

| Before | After |
| --- | --- |
| `transfer-list` | `transfers.list` |
| `row-<hash>` | `transfers.row.<hash>` |
| `filter-<NAME>` | `transfers.filter.<NAME>` |
| `sort-button` | `transfers.sort` |
| `speed-header` | `transfers.speed_summary` |
| `selection-bar` | `transfers.selection_bar` |
| `search` | `transfers.search` (shown by `transfers.search_toggle`) |
| `add-torrent` | `transfers.fab_add` |
| `open-provider-search` | `nav.search` |
| `open-settings` | `nav.settings` |
| `open-engine` | `shell.engine_chip` |
| `open-log` on Transfers | `transfers.menu` → `transfers.menu.log` (`open-log` remains in the gate and in Engine) |
| `engine-back`, `details-back`, `log-back`, `settings-back` | `shell.back` |
| Self-check text button in the `MainActivity` footer | `engine.self_check` in Engine → Diagnostics |
