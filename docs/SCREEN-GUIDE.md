# Torrent Harbor — screen and button names

Use these names when you ask for a change, for example: *"On **Add torrent**, put a **Save to row** above **Files**."*
You can also say "on the **Transfers** screen, the **⋮ menu on a row**, add …".

Screenshots are the app's own test captures (light theme) and show **fixture data**, which is why they say "FIXTURE".
The real app looks the same without that pink banner. Image paths are relative to this file.

**Map of the app**

```
Bottom bar:  Transfers ── Search ── Settings
Transfers → tap a row → Details (Overview | Files | Trackers | Peers) → Export
Transfers → "+" → Add torrent
Search → tap a result → Add torrent
Top-bar status chip → Engine
Settings → Storage / Speed limits / Queue and sharing / Networks / Privacy and encryption /
           Trackers / Search plugins / Background running / Log / About and licences
```

---

## 1. Transfers screen (home)

![Transfers](../android/app/src/test/screenshots/transfers_downloading_light.png)

| Name to use | What it is |
| --- | --- |
| **Top bar** | Title "Transfers" |
| **Engine chip** | Pill at the top right ("Running", "Paused", "No engine"). Opens the Engine screen |
| **Name filter** (magnifier) | Shows a search box to filter your torrents by name |
| **Overflow menu** (⋮ top right) | Pause all, Resume all, Log, Stop engine |
| **Network banner** | Banner "Transfers are paused" with the reasons, and a **Network settings** button |
| **Fixture banner** | Pink "FIXTURE DATA" banner (test builds only) |
| **Speed summary** | The ↓ / ↑ speed line |
| **Alt-speed button** (gauge icon) | Turns alternative speed limits on or off |
| **Sort button** (lines icon) | Sort the list |
| **Status chips** | All, Downloading, Seeding, Completed, … with counts. Scroll sideways |
| **Torrent row** | Name, status tag, percent, speeds, progress bar, size, ETA, seeds, peers. Tap opens Details. Long-press starts multi-select |
| **Row ⋮ menu** | Per-torrent actions menu on the right of a row |
| **Add button** (green "+") | Opens Add torrent |
| **Battery card** | Dismissible card above the bottom bar when Android restricts the app |
| **Bottom bar** | Transfers, Search, Settings |

**Multi-select bar** (after long-press): ![](../android/app/src/test/screenshots/transfers_multiselect_light.png)
Actions: **Start**, **Stop**, **Delete**, **More actions** (Recheck, Category, Tags).

**Empty state**: ![](../android/app/src/test/screenshots/transfers_empty_light.png) "No transfers" message.

**Paused banner (new)**: ![](../android/app/src/test/screenshots/transfers_policy_paused_light.png)

---

## 2. Torrent Details screen

Opened from a row. Header card has the progress bar and the pieces bar.

![Details overview](../android/app/src/test/screenshots/details_overview_light.png)

| Name to use | What it is |
| --- | --- |
| **Back arrow** | Returns to the previous screen |
| **Torrent name** | Two-line title |
| **Start/Stop button** (⏸ / ▶) | Pauses or resumes this torrent |
| **Details overflow** (⋮) | Limits, Location and rename, Recheck, Reannounce, Force start, Export…, Open folder, Open file, Copy magnet, Delete… |
| **Header card** | Percent, status tag, progress bar, pieces bar |
| **Tabs** | **Overview**, **Files**, **Trackers**, **Peers** |
| **Stat tiles** (Overview) | Size, ETA, Download/Upload speed, Save path (**Copy full path**), Download/Upload limit, Share ratio, Connections, Pieces, Availability, Added/Completed on |

**Files tab**: ![](../android/app/src/test/screenshots/details_files_light.png) — file tree rows, each with a **priority button** (Skip, Normal, High, Maximum) and a **rename pencil**.
**Trackers tab**: ![](../android/app/src/test/screenshots/details_trackers_light.png) — **Add tracker**, **Reannounce all**, and per tracker **Edit**, **Remove**, **Reannounce**.
**Peers tab**: ![](../android/app/src/test/screenshots/details_peers_light.png) — peer rows with a **Ban** button.
**Delete sheet**: ![](../android/app/src/test/screenshots/details_delete_sheet_light.png) — **Also delete files** switch, **Cancel**, **Delete**.
**Overflow menu**: ![](../android/app/src/test/screenshots/details_downloads_menu_light.png)

---

## 3. Add torrent screen

Opened from the green "+" or by tapping a Search result.

![Add torrent](../android/app/src/test/screenshots/add_file_tree_light.png)

| Name to use | What it is |
| --- | --- |
| **Back arrow** | Leaves without adding |
| **Paste box** + **Use** | Paste a magnet link or https link (shown when there is no input yet) |
| **Choose file** | Pick a .torrent file |
| **Source card** | Shows the file name or magnet name |
| **Fetch file list** / **Stop** | Loads the file list from a magnet |
| **Files list** | Tree of files, each with **Skip / Normal / High** chips |
| **Save to row** | Folder picker. Opens the **destination sheet**; shows free space and a low-space warning |
| **Options** | **Start torrent** switch, **Sequential download** switch, **First and last pieces first** switch, **Category** chips, **Tags** chips |
| **Summary line** | "1 of 1 file · 4.00 GiB" |
| **Cancel** / **Add** buttons | Bottom bar |
| **Added card** | After adding, with **Show in Transfers** |

Other states: [magnet pending](../android/app/src/test/screenshots/add_magnet_pending_light.png), [destination sheet](../android/app/src/test/screenshots/add_destination_sheet_light.png), [error 415](../android/app/src/test/screenshots/add_error_415_light.png).

---

## 4. Search screen

![Search](../android/app/src/test/screenshots/search_results_light.png)

| Name to use | What it is |
| --- | --- |
| **Plugins icon** (puzzle piece, top right) | Opens Search plugins |
| **Search bar** | Type the query |
| **Run button** (→ arrow in the bar) | Starts the search (keyboard Search key also works) |
| **Providers chip** | "All enabled providers" — opens a **providers sheet** |
| **Category chip** | "All categories" |
| **Sort chip** | Relevance, Seeds, Size |
| **Hide zero seeds chip** | Filters out dead results |
| **Minimum size chip** | Hides small results |
| **Status row** + **Stop** | While searching ("Searching…") |
| **Refresh** | Re-runs a cached or capped search |
| **Result row** | Title, provider, size, seeds↑ peers↓. Tap resolves the link and opens Add torrent |

---

## 5. Settings screen (hub)

![Settings](../android/app/src/test/screenshots/settings_hub_light.png)

Each row opens a page; every page has a **Back arrow**.

| Row name | Page | Screenshot |
| --- | --- | --- |
| **Storage** | Choose shared or private storage; **Open downloads folder** | [storage](../android/app/src/test/screenshots/settings_storage_light.png) |
| **Speed limits** | Download/upload limits, alt limits | [speed](../android/app/src/test/screenshots/settings_speed_light.png) |
| **Queue and sharing** | Active downloads, seeding rules | [queue](../android/app/src/test/screenshots/settings_queue_light.png) |
| **Networks** | **Allow Wi-Fi / cellular / metered transfers** switches | [networks](../android/app/src/test/screenshots/settings_networks_light.png) |
| **Privacy and encryption** | Encryption, DHT/PeX/LSD | [privacy](../android/app/src/test/screenshots/settings_privacy_light.png) |
| **Trackers** | Automatic tracker list, **Refresh** | [trackers](../android/app/src/test/screenshots/settings_trackers_light.png) |
| **Search plugins** | Install, enable, remove | [plugins](../android/app/src/test/screenshots/settings_plugins_light.png) |
| **Background running** | Battery status and **Allow** | [background](../android/app/src/test/screenshots/settings_background_restricted_light.png) |
| **Use wallpaper colours** | Switch on the hub itself (Android 12+) | |
| **Log** | Engine and app events; **Copy**, **Share**, filter chips | [log](../android/app/src/test/screenshots/settings_log_light.png) |
| **About and licences** | Version and licences | [about](../android/app/src/test/screenshots/settings_about_light.png) |

Speed, Queue and Privacy pages use a **save bar** at the bottom: **"n unsaved changes"**, **Discard**, **Save**.
Back with unsaved edits opens the **discard dialog** ([screenshot](../android/app/src/test/screenshots/settings_discard_dialog_light.png)) with **Keep editing** and **Discard**.
Storage, Networks and Trackers apply immediately.

**Networks page** (where the transfer block is cleared): the **Allow Wi-Fi transfers**, **Allow cellular transfers** and **Allow metered transfers** switches.

---

## 6. Engine screen

Open it with the **Engine chip** at the top of any main screen.

![Engine](../android/app/src/test/screenshots/engine_diagnostics_light.png)

| Name to use | What it is |
| --- | --- |
| **Engine status** | Large state label and reason |
| **Start engine** / **Stop engine** | Buttons |
| **Network policy line** | Current network rule state |
| **Network banner** | Same banner as on Transfers |
| **Diagnostics** | **Run storage self-check** and its result; **Open log** |

---

## 7. Export screen

Copies a finished torrent's files to a folder you choose. Open it from Details → overflow → **Export…**.

![Export](../android/app/src/test/screenshots/export_idle_light.png)

Parts: **Summary** (name, size, files), **Destination row** with **Choose/Change folder**, **If a file exists** options (**Keep both**, **Skip**, **Replace**), **Progress card** with **Cancel**, **Result card** with **Open folder**, **Failure card** with **Retry** or **Choose another folder**, and the bottom action **Choose folder / Export / Export again**.

---

## 8. Search plugins screen

Settings → **Search plugins**, or the puzzle icon on Search. Parts: **Import** (file icon, top right), plugin list with an **enable switch** and **Remove** button per plugin, **Install** for the bundled provider, and the **install / remove dialogs**.

![Plugins](../android/app/src/test/screenshots/settings_plugins_light.png)

---

## How to ask for a change

Say **screen → element → what you want**, for example:

- "**Transfers → Network banner**: also show the name of the Wi-Fi network."
- "**Add torrent → Save to row**: remember my last folder."
- "**Details → Overflow menu**: add 'Share torrent file'."
- "**Search → Result row**: show the number of files."
- "**Settings → Networks**: add a switch for hotspots."

If you can't name it, send a screenshot of your phone and circle the item. I can match it to the name here.
