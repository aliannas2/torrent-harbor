# Source-derived API fixtures

Every JSON file wraps the synthetic response in `response`, preceded by a `_provenance`
header with **derived from source, not captured**, engine version and immutable commit.
This envelope is test metadata, not a Web API response format. The tests unwrap it.
No owner profile, real torrent, passkey, cookie, API key or downloaded data is included.

The host inventory lacks CMake, Qt, Boost and libtorrent, so a pinned-source
`qbittorrent-nox` build was not feasible in this session. `buildInfo` values are
source constraints, not measured library versions. These fixtures verify parser
contracts only; UI-1's captured-engine-fixture criterion remains open.

Before replacing these with captures, build an ignored clean copy of the pinned
source (CMake writes a version header), use an isolated temporary profile and
random credentials, bind WebUI to authenticated loopback with CSRF and Host checks,
and disable discovery/network activity except an explicit deterministic fixture.
Never run the owner's desktop installation or use its profile. Record actual build
versions, sanitize captures and mark their provenance as captured only after review.

Sources: pinned `src/webui/api/{app,auth,sync,torrents,transfer}controller.cpp`,
`serialize/serialize_torrent.{h,cpp}`. ETA sentinel `8640000`: `src/base/types.h`.

## 2026-11-15 captured supplements

The earlier source-derived files remain unchanged. Twelve additional normalized engine captures
are now in [captured/](captured/), with their own measured provenance headers; see
[the isolated host procedure](../../../../../../docs/HOST-API-FIXTURES.md).
They cover full/delta sync, properties, files, trackers, empty peers, preferences, metadata, add,
transfer info, build info and the missing-hash error. The binary was source-built from the pinned
commit and used a disposable authenticated loopback profile, with no payload transferred.

## UI-4 add-flow supplements

Source-derived, not captured: `parseMetadata-multi` (hybrid v1/v2 hashes, nested folders and a
filename-filter priority), `metadata-magnet-ready` (fetchMetadata after metadata arrives),
`add-conflict-error` (addAction answers 409 when nothing is added or pending), `parseMetadata-corrupt-error`
(BadData is 415 in `webapplication.cpp`) and `fetchMetadata-badsource-error` (400). The labelled
text inputs for paste and intents are in [../add/inputs.json](../add/inputs.json). Each case has a
label and the expected classification. Live 409/415 bodies are not yet captured.

## UI-5 details supplements

Source-derived, not captured:
- `files-multi` has nested folders, mixed priorities and an out-of-index-order response.
- `trackers-states` has sticky rows plus working (2), not working (4) and tracker error (5) entries across two tiers. Statuses come from `trackerentrystatus.h`.
- `torrentPeers-mixed` has IPv4, IPv6 and I2P peers plus one partial entry that cannot decode. Ban formats come from `transfercontroller.cpp`.

The Details tests also render the captured `properties`, `files`, `trackers` and empty `torrentPeers` responses.

## UI-6-settings supplement

`preferences-settings` is source-derived, not captured. It holds non-default speed, schedule
(Weekday), queue, share-limit (`MatchAll`, RemoveWithContent) and privacy (require encryption)
values in the units and enums from pinned `appcontroller.cpp`, `preferences.h` and `sessionimpl.cpp`.
It also includes a placeholder `web_ui_api_key` and a future key. Tests assert that the app drops
both and never sends them. The fakeEngine app uses its own labelled
`src/fakeEngine/assets/fixtures/settings.json`.

## UI-6-log supplement

`log-main` is source-derived, not captured. It holds one message of each `Log::MsgType` (1, 2, 4, 8)
with ids from the per-process counter and second-resolution timestamps, as written by pinned
`logger.cpp` and returned by `logcontroller.cpp`. Two messages carry a synthetic tracker passkey and a
synthetic `qbt_` API key for the redaction tests. The fakeEngine app uses its own labelled
`src/fakeEngine/assets/fixtures/log-main.json`.
