# Feature parity ledger skeleton

2026-11-15. Source mappings refer to qBittorrent 5.3.0 commit
`9213075dd5f7b352208361c6a84c1c115efc898e`. **Every runtime result is NOT RUN.**
Existing source-derived API fixtures/client tests do not pass Android acceptance.
Controller paths below are under `src/webui/api/`; core paths under `src/base/`.
Verify each action's parameters and build guards before implementation.

| PLAN section 9 family | Pinned source/API starting point | Android adaptation / gap | Gate / test IDs | Result |
| --- | --- | --- | --- | --- |
| Input and transfer | torrentscontroller: add, parseMetadata, fetchMetadata, start, stop, delete, recheck; synccontroller: maindata | SAF staging, confirmed intents, HTTPS validation, genuine local session, v1/v2/hybrid fixtures | Core; A01–A08, A16 | NOT RUN |
| Contents | torrentscontroller: files, filePrio, renameFile, renameFolder, setLocation, toggleSequentialDownload, toggleFirstLastPiecePrio | App-owned paths, move failure recovery, show metadata/priority state | Core selection / Full controls; A06, A12, A26 | NOT RUN |
| Organization | torrentscontroller: categories, tags, setCategory, setTags, setAutoManagement | Compose filters/bulk actions, category paths restricted to allowed roots | Full; A26 | NOT RUN |
| Queues and limits | torrentscontroller: priority/speed/share-limit actions; appcontroller: preferences, setPreferences; transfercontroller | Schedule timezone/midnight, preserve ratio decisions across restart | Full; A07, A26 | NOT RUN |
| Peer/network controls | synccontroller: torrentPeers; transfercontroller: banPeers; app preferences; bittorrent/sessionimpl.cpp | Reachability, permission/network changes, private semantics and IP-filter imports | Full; A11, A17, A26 | NOT RUN |
| Trackers and web seeds | torrentscontroller: trackers, webseeds, addTrackers, editTracker, removeTrackers, reannounce; sessionimpl.cpp: updateTrackersFromURL | HTTPS CA, tiers/passkeys, public-only supplemental tracker guard and persistent provenance | Core interoperability / Full management; A16–A18, A27 | NOT RUN |
| Privacy/network policy | appcontroller preferences/networkInterfaceList; transfercontroller pauseSession/resumeSession | Wi-Fi default, cellular opt-in, user-pause preservation, VPN/proxy DNS scope; no kill-switch claim | Full; A11, A15–A17, A26 | NOT RUN |
| RSS | rsscontroller.h/.cpp; rss/ | Feed/rule UI, explicit enablement, dedup and best-effort service lifetime | Full; A25–A26 | NOT RUN |
| Search | searchcontroller.h/.cpp; search/searchhandler.cpp, searchpluginmanager.cpp; src/searchengine/nova3 | Embedded Python worker replacing QProcess; trusted-code import, bounded cancel, reviewed pack | Full; A22–A23, A28–A29 | NOT RUN |
| Lua plugins | plugins/plugin.cpp, pluginsengine.cpp, luafunctions.cpp; vendored lua/luabridge | No Lua Web API controller; add authenticated narrow management/invoke surface, deny desktop exec, audit hooks | Full compatibility / Conditional desktop hooks; A23–A24, A26 | NOT RUN |
| Creation/sharing | torrentcreatorcontroller.h/.cpp; torrentscontroller export; bittorrent/torrentcreator* | Stage document-provider inputs, create/re-import/checksum, SAF export/copy magnet | Full; A05, A13, A26 | NOT RUN |
| Files and automation | app/log controllers; session/profile/settings; scanfoldermonitor* | Private resume/config, owned watch dir, completion notifications, export, migration/backup exclusions | Full; A07, A09–A10, A12–A14, A20–A21 | NOT RUN |
| Port mapping | app preferences; bittorrent/sessionimpl.cpp | Expose core UPnP/NAT-PMP controls/status; router/CGNAT success separate | Full controls; A26 | NOT RUN |
| Desktop-specific actions | plugins/luafunctions.cpp; utils/foreignapps.cpp; autorun/shutdown paths | Desktop binaries, shell/system shutdown and arbitrary watches unavailable; explicit capability errors and narrow Android replacements | Conditional; A24, A26 | NOT RUN |
| Extra networking/UI | app preferences/core network settings; webui resources | No bundled I2P router, unsupported transport promises, alternate WebUI or LAN endpoint; keep visibly unavailable | Conditional; A15, A26 | NOT RUN |

Cross-cutting: A02 lifecycle, A09–A10 Android limits, A14 recreation, A15 control
isolation, A19 16 KB, A20 upgrade, A21 resource cost and A29 Mac-disconnected
independence remain unexecuted. M5 cannot mark Full rows complete.

For each future test append: source/patch/lock digest; APK hash; environment
(OS/ABI/page size and sanitized model); exact steps; expected/observed result;
date; redacted evidence path; pass/fail/open issue. Split family rows into
individual cases as implemented. Never replace NOT RUN with source-review success.
