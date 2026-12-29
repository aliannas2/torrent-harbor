# UI test tags

Stable `Modifier.testTag` values that tests and device drivers use to find UI nodes. Since UI-R0, `MainActivity` sets
`testTagsAsResourceId = true` at the root of the app. Each tag below therefore also appears as the `resource-id`
of its node in a UI Automator dump. `scripts/dev.py smoke` relies on this to find the self-check.

Menus (`DropdownMenu`) and modal bottom sheets open in their own window and do not inherit the root
flag, so their content sets it again with `Modifier.popupResourceIds()` (`ui/components/Tags.kt`);
`DetailsInteractionTest.overflowMenuItemsAreResourceIdsInTheirPopupWindow` guards it. Since U-T1 every
`AlertDialog` does the same, so dialog tags (`confirm-*`, `*-input`, `share-*`, `delete-files`) are resource IDs
too; `DetailsInteractionTest.recheckDialogButtonIsAResourceIdInItsDialogWindow` and
`ShellNavigationTest.transfersDeleteDialogTagsAreResourceIdsInTheDialogWindow` guard it. New dialogs must set
`modifier = Modifier.popupResourceIds()`.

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
| `shell.policy_banner` | Network-policy banner naming each reason transfers are held. Shown when policy is PAUSED or ERROR on Transfers, Engine and Settings → Networks, and when PAUSED on Add. |
| `shell.policy_banner.settings` | Opens Settings → Networks. Present only when a transfer-network switch can clear the hold; never on the Networks page itself. |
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
| `transfers.row.menu_open_folder` | "Open downloads folder" item in a row's ⋮ menu (not in the multi-select menu). Same action as `details.menu_open_folder`; disabled for fixture data. |
| `transfers.selection_bar` | Multi-select top bar. Its actions use the content descriptions "Start", "Stop", "Delete" and "More actions". |
| `transfers.empty` | Empty-list state. |
| `transfers.fab_add` | Add torrent button. |
| `transfer-message`, `delete-files`, `confirm-delete` | Snackbar text and the delete dialog (resource IDs since U-T1). The selection Recheck, Category and Tags dialogs have no button tags; match their text. |

## Settings (`ui/settings/SettingsHub.kt` `SettingsTags`, since UI-R3)

Settings is a hub of rows that push sub-screens. Every sub-screen has a back arrow (`shell.back`).

| Tag | Node |
| --- | --- |
| `settings.hub` | Hub list (top-level Settings destination with the nav bar). |
| `settings.row.<id>` | Hub rows: `storage`, `speed`, `queue`, `networks`, `privacy`, `trackers`, `plugins`, `log`, `about`. A row is shown only when its page is available (stores present; `plugins` needs the live search API). |
| `settings.dynamic_color` | "Use wallpaper colours" switch on the hub. Shown only on Android 12 and later. |
| `settings` | Engine form content on the Speed, Queue and Privacy pages (kept name). |
| `setting-<field>`, `setting-<tag>-<value>` | Engine fields and choice options (unchanged). |
| `settings-save`, `settings-discard`, `settings-saved`, `settings-load-error`, `settings-save-error` | Save bar and status on the engine pages (kept names). Save sends only the current page's keys. |
| `settings.unsaved` | Save bar text "n unsaved changes". |
| `settings.discard_dialog.confirm`, `settings.discard_dialog.keep` | Discard dialog opened by Back or the back arrow when the page has edits (resource IDs via `popupResourceIds`). |
| `settings.applies_now` | Note on Storage, Networks and Trackers that changes apply immediately. |
| `storage-external`, `storage-internal`, `storage-effective-path`, `storage-free-space` | Storage page (unchanged). |
| `settings.open_downloads` | Storage page button "Open downloads folder" (F4): opens the Torrent Harbor downloads root in the system Files app. |
| `network-wifi`, `network-cellular`, `network-metered` | Networks page (unchanged). |
| `setting-trackers-automatic`, `setting-trackers-apply`, `trackers-refresh` | Trackers page. |
| `settings.about` | About page content. |

### Background running and battery card (`ui/battery/BatteryCard.kt` `BatteryTags`, since U-B1)

| Tag | Node |
| --- | --- |
| `settings.background_running` | Hub row "Background running" (Downloads group) showing Unrestricted / Restricted. Not a `settings.row.*` tag. |
| `settings.background_page`, `settings.background_status` | Background running page and its merged status row. |
| `battery.card` | Dismissible card above the nav bar, on Transfers only (never on pushed Add, Export or Details screens), while the app is battery-restricted and not snoozed. |
| `battery.allow` | Fires `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` for this package (card and page). |
| `battery.not_now`, `battery.never` | Snooze for 7 days; stop asking. |
| `battery.app_settings` | "Open app battery settings" (`ACTION_APPLICATION_DETAILS_SETTINGS`); replaces Allow on the card when the request intent is unavailable, always on the page. |
| `battery.oem_card`, `battery.oem_done` | One-time follow-up card after Allow granted the exemption: open app battery settings (vivo hint) or Done. |

### Plugins (`ui/plugins/PluginsScreen.kt` `PluginsTags`, since UI-R3)

| Tag | Node |
| --- | --- |
| `plugins` | Plugins list. |
| `plugins.import` | Top-bar import action (file icon). |
| `plugins.busy`, `plugins.error`, `plugins.empty` | Loading row, error banner, empty state. |
| `plugins.install.debian` | Bundled provider install button. |
| `plugins.enable.<name>`, `plugins.remove.<name>` | Per-plugin switch and remove button. |
| `plugins.confirm_install`, `plugins.confirm_remove`, `plugins.dialog_cancel` | Install and remove dialogs (resource IDs via `popupResourceIds`). |

### Log

All `log-*` tags are unchanged. `log-copy` and `log-share` are now top-bar icon buttons with content descriptions
"Copy" and "Share"; the filter chips are one horizontally scrolling row.

## Details (`ui/details/DetailsTags.kt`, since UI-R1)

| Tag | Node |
| --- | --- |
| `details` | Screen root. |
| `details.name` | Two-line torrent name in the top bar. |
| `details.action.start`, `details.action.stop` | Start/Stop toggle icon (content description "Start" or "Stop"). Start shows only for stopped torrents. |
| `details.menu` | Overflow (content description "More actions"). Items: `details.menu.limits`, `details.menu.location_rename`, `details.menu.recheck`, `details.menu.reannounce`, `details.menu.force_start`, `details.menu.export`, `details.menu.export_files` (enabled only for a complete torrent with metadata; otherwise disabled with the reason as supporting text; opens `export/{hash}`), `details.menu.copy_magnet`, `details.menu.delete`. |
| `details.menu_open_folder`, `details.menu_open_file` | Overflow items added by F4 (underscore names as dispatched). Open folder is enabled in any transfer state while the torrent is loaded and not removed, and opens the torrent's folder in the system Files app through the `<appId>.documents` provider, falling back to its root. Open file is enabled only for a completed single-file torrent with metadata (not `missingFiles`) and opens it through a chooser with a read-only grant. |
| `details.limits_sheet` | Limits sheet, with rows `details.limits.download`, `details.limits.upload`, `details.limits.share`. |
| `details.location_sheet` | Location & rename sheet, with rows `details.location.move`, `details.location.rename`. |
| `details.delete_sheet` | Delete confirmation sheet, with `delete-files` (off by default), `details.delete.cancel` and `confirm-delete`. |
| `details.header`, `details.header.progress`, `details.header.pieces` | Header card, its progress bar and its pieces bar. |
| `details.tab.<tab>` | Tabs: `overview`, `files`, `trackers`, `peers`. |
| `details.<tab>` | Scrolling content of the selected tab, for example `details.overview`. |
| `details.stat.download_limit`, `details.stat.upload_limit`, `details.stat.share_limits`, `details.stat.save_path` | Overview stat tiles that tests read. |
| `details.file.<key>` | File tree row. Children: `.priority` (opens the menu), `.rename` (pencil icon, content description "Rename"). |
| `details.file.priority.<name>` | Priority menu items: `skip`, `normal`, `high`, `maximum`. |
| `details.trackers.add`, `details.trackers.reannounce_all` | Trackers tab actions. |
| `details.tracker.<url>` | Tracker card. Children: `.edit`, `.remove`, `.reannounce`. |
| `details.peer.<key>` | Peer row. Child: `.ban`. |
| `details.removed`, `details.tab_error`, `details.message` | Removed state, tab load error and snackbar text. |

Dialog-internal tags are unchanged and, since U-T1, resource IDs: `confirm-*`, `limit-input`, `name-input`, `trackers-input`, `tracker-url`,
`tracker-tier`, `location-subfolder`, `share-*`, `delete-files`, `confirm-delete`.

File, tracker and peer tags still embed the engine's file key, tracker URL and peer key, as the pre-UI-R1 tags
did. This is a known exception to the "no paths or URLs" rule. Replacing them with synthetic indices is left for a
separate change with lane Q.

## Add (`ui/add/AddTorrentScreen.kt` `AddTags`, since UI-R2)

| Tag | Node |
| --- | --- |
| `add` | Screen root (list plus bottom bar). |
| `add.list` | Scrolling content; use it for `performScrollToNode`. |
| `add.fixture_banner`, `add.error`, `add.rejection`, `add.external_notice`, `add.input_kept` | Notices: fixture label, submission error, rejected input, external-app input, input kept while the engine is down. |
| `add.paste.field`, `add.paste.use`, `add.choose_file` | Input chooser, shown while there is no input. |
| `add.source`, `add.source.label` | Source card and its title (file name, magnet `dn` or link host/path). |
| `add.files`, `add.preview` | Files section and its status line. |
| `add.fetch`, `add.fetch.stop`, `add.preview.waiting` | Tonal "Fetch file list" button, Stop, and the waiting-for-metadata text. In-app magnets fetch automatically once; external magnets and https links show `add.fetch`. |
| `add.preview.rejected`, `add.preview.failed`, `add.preview.retry` | Engine rejection (HTTP 400/415/422), other failure, Retry. |
| `add.file.<key>` | File tree row. Priority chips: `add.file.<key>.priority.skip`, `.normal`, `.high`. |
| `add.no_files` | "No files selected" warning. |
| `add.destination`, `add.destination_sheet`, `add.destination.<i>` | "Save to" row (storage label › folder), its sheet and the sheet's radio rows by index. |
| `add.free_space`, `add.low_space` | Free space line and the low-space warning on the destination row. |
| `add.option.start`, `add.option.sequential`, `add.option.first_last` | Option switches. |
| `add.summary`, `add.cancel`, `add.confirm` | Bottom bar: "n of m files · size", Cancel, Add. The bar is outside `add.list`; no scrolling is needed. |
| `add.result`, `add.result.show_transfers` | Added card and its "Show in Transfers" button. |

## Search (`ui/search/SearchScreen.kt` `SearchTags`, since UI-R2)

| Tag | Node |
| --- | --- |
| `search` | Screen root. |
| `search.plugins` | Top-bar Plugins icon (content description "Plugins"). |
| `search.query`, `search.run` | Search bar field and its run icon (content description "Search"; the keyboard Search action also runs). |
| `search.providers`, `search.providers_sheet`, `search.providers.all`, `search.provider.<name>` | Providers chip (shown with more than one enabled provider), its sheet, the "All enabled providers" row and one row per plugin name. |
| `search.category`, `search.category.<id>` | Category chip and its menu items (`all` plus provider category ids). |
| `search.sort`, `search.sort.<relevance\|seeds\|size>` | Sort chip and its menu items. |
| `search.hide_zero_seeds` | F2 filter chip hiding results with zero seeders (tag kept from F2). |
| `search.minimum_size`, `search.minimum_size.<bytes>` | F2 minimum-size chip (tag kept from F2) and its menu items (`0`, `104857600`, `1073741824`). |
| `search.preparing` | S1 progress row while the selected result is resolved into an Add input; rows and `search.run` are disabled meanwhile. |
| `search.prepare_error` | Error banner with the provider's message (or a generic one) when preparing a result failed; cleared by the next search or selection. |
| `search.status`, `search.stop` | Status row and Stop while running: "Searching…", then "Still searching… (m:ss)", or "n of m providers done" when the engine reports it; after the soft cap "Showing results so far" (F3). |
| `search.refresh` | Refresh on recent (cached) results, a capped search, or its empty state; runs the search on the engine again (F3). |
| `search.results`, `search.result.<index>` | Results list and rows by position in the visible (ranked) list; tag kept from S1. Tapping a row hands it to the S1 resolve step, then Add. |
| `search.empty`, `search.error` | Empty states (idle, no providers, no results) and the plugin-load error. |


## Export (`ui/export/ExportScreen.kt`, lane F)

Route `export/{hash}`. Constants live in `ExportTags`.

| Tag | Node |
| --- | --- |
| `export.screen` | Export screen root. |
| `export.summary` | Torrent name, total size, file count and state chip. |
| `export.unavailable` | "Export isn't available yet" state for a torrent that is not complete. |
| `export.check_again` | Reloads the torrent from the API in the unavailable state. |
| `export.destination` | Destination row: the folder's display name or "No folder chosen". |
| `export.destination_change` | Choose/Change button; opens the system folder picker. |
| `export.destination_hint` | Explains that the storage root and Download are refused as export folders. |
| `export.policy.keep_both`, `export.policy.skip`, `export.policy.replace` | Conflict-policy radio rows. |
| `export.replace_sheet`, `export.replace_confirm`, `export.replace_dismiss` | Replace confirmation sheet and its buttons. |
| `export.progress` | Queued or running card: phase, bytes and file number. |
| `export.cancel` | Cancels the running export. |
| `export.result` | Completed card (files and size copied, skipped files) or the cancelled notice. |
| `export.open_folder` | Opens the destination in the system file manager when the provider supports it. |
| `export.failure` | Failed card with the failure message and its recovery actions. |
| `export.retry` | Retries with the same destination and policy. |
| `export.choose_again` | Chooses another destination after a failure. |
| `export.start` | Bottom-bar primary action: Choose folder, Export or Export again. |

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

## Renamed or removed in UI-R1

| Before | After |
| --- | --- |
| `details-name` | `details.name` |
| `action-start`, `action-stop` | `details.action.start`, `details.action.stop` |
| `action-download-limit`, `action-upload-limit`, `action-share-limits` | `details.menu.limits` → `details.limits.download` / `.upload` / `.share` |
| `action-location`, `action-rename` | `details.menu.location_rename` → `details.location.move` / `.rename` |
| `action-recheck`, `action-reannounce`, `action-force-start`, `action-export`, `action-copy-magnet`, `action-delete` | `details.menu.recheck`, `.reannounce`, `.force_start`, `.export`, `.copy_magnet`, `.delete` |
| `general-actions` | Removed. Actions moved to the toggle and the overflow. |
| `field-progress`, `pieces-bar` | `details.header.progress`, `details.header.pieces` |
| `field-download-limit`, `field-upload-limit`, `field-share-limits`, `field-save-path` | `details.stat.*` |
| `tab-<TAB>` | `details.tab.<tab>` (the General tab is now `overview`, text "Overview") |
| `details-<TAB>` | `details.<tab>` |
| `file-<key>`, `file-priority-<key>`, `file-rename-<key>` | `details.file.<key>`, `.priority`, `.rename` |
| `priority-<n>` | `details.file.priority.<name>` |
| `trackers-add`, `trackers-reannounce` | `details.trackers.add`, `details.trackers.reannounce_all` |
| `tracker-<url>`, `tracker-edit-<url>`, `tracker-remove-<url>`, `tracker-reannounce-<url>` | `details.tracker.<url>`, `.edit`, `.remove`, `.reannounce` |
| `peer-<key>`, `ban-<key>` | `details.peer.<key>`, `.ban` |
| `details-removed`, `details-tab-error`, `details-message` | `details.removed`, `details.tab_error`, `details.message` |

Text changes that drivers matching visible text must follow: the "General" tab is "Overview"; Start and Stop are
icons with those content descriptions; Recheck, Reannounce and Delete are behind "More actions" (the delete item
reads "Delete…"); delete confirmation is a bottom sheet; file Rename is an icon with content description "Rename".

## Renamed or removed in UI-R2

Names follow the selectors lane Q proposed in `scripts/acceptance.py`.

| Before | After |
| --- | --- |
| `add-screen` | `add` (scroll with `add.list`) |
| `add-fixture-banner`, `add-error`, `add-rejection`, `add-external-notice`, `add-input-kept` | `add.fixture_banner`, `add.error`, `add.rejection`, `add.external_notice`, `add.input_kept` |
| `add-paste-field`, `add-paste-use`, `add-choose-file` | `add.paste.field`, `add.paste.use`, `add.choose_file` |
| `add-source`, `add-source-label` | `add.source`, `add.source.label` |
| `add-preview`, `add-fetch`, `add-fetch-stop`, `add-preview-waiting` | `add.preview`, `add.fetch`, `add.fetch.stop`, `add.preview.waiting` |
| `add-preview-rejected`, `add-preview-failed` | `add.preview.rejected`, `add.preview.failed` |
| `file-<key>`, `prio-<key>-<n>` | `add.file.<key>`, `add.file.<key>.priority.<skip\|normal\|high>` |
| `add-selected-size` | `add.summary` (bottom bar, "n of m files · size") |
| `add-no-files`, `add-free-space`, `add-low-space` | `add.no_files`, `add.free_space`, `add.low_space` |
| `add-start`, `add-sequential`, `add-first-last` | `add.option.start`, `add.option.sequential`, `add.option.first_last` |
| `add-cancel`, `add-confirm` | `add.cancel`, `add.confirm` (bottom bar, not in the list) |
| `add-result`, `add-show-transfers` | `add.result`, `add.result.show_transfers` |
| `provider-query`, `run-search` | `search.query`, `search.run` |

Text changes that drivers matching visible text must follow: the Search button is an arrow icon with content
description "Search"; Plugins is a top-bar icon with content description "Plugins"; the provider dropdown is a
chip ("All enabled providers" or "n providers") that opens a sheet and is hidden with a single provider; result
counts read "↑ ↓" with "—" for unknown values; an in-app magnet no longer shows "Fetch file list" (it fetches on
opening; Stop shows instead).

## Changed in UI-R3

No Settings, Log or network tags were renamed. Drivers must now open the page first: from `nav.settings`, tap
`settings.row.speed` (or `queue`, `privacy`) before waiting for `settings`/`settings-save`; `settings.row.networks`
for `network-*`; `settings.row.trackers` for `setting-trackers-*`; `settings.row.storage` for `storage-*`;
`settings.row.log` and `settings.row.plugins` are new entry points; `open-log` (Engine, stopped state) and
`search.plugins` still work.

## Changed in U-T1

No tags were renamed. All AlertDialogs (Details: recheck, limit, location, add/edit/remove tracker, ban peer,
rename, share limits; Transfers: delete, recheck, category, tags; Settings discard; Plugins) apply
`popupResourceIds()`, so `confirm-*`, `limit-input`, `name-input`, `trackers-input`, `tracker-url`, `tracker-tier`,
`location-subfolder`, `share-*`, `delete-files` and `confirm-delete` are now `resource-id`s on device and need no
text fallback. The realEngine `LiveSettingsLogTest` now navigates with `nav.settings`, `settings.row.privacy`,
`settings.row.log`, `shell.back`, `shell.engine_chip` and `engine.stop`/`engine.start` instead of the removed
`open-settings`, `settings-back` and `log-back`.

## Changed in U-B1

No tags were renamed. New: `settings.background_running` (hub row), `settings.background_page`,
`settings.background_status`, and the `battery.*` card tags above. Shell tests that start on Transfers see
`battery.card` only when a `BatteryViewModel` is passed and the app is restricted.
