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
