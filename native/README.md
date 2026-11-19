# Native integration

Official source is fetched to `.deps/qbittorrent`. Put reviewed Android patches in `patches/` and build wrappers here; preserve an untouched dependency checkout and apply patches to an ignored build tree. The reference port can be fetched to `.deps/android-port-reference` for comparison. Do not reuse precompiled libraries without establishing a source build.

## Source inputs (M2-inputs)

`scripts/fetch_upstream.py` retrieves Git sources only. It never runs upstream build scripts, hooks, LFS filters or `ext::` transports. Pins come from [sources/upstreams.json](../sources/upstreams.json) and the `native` section of [sources/toolchain-lock.json](../sources/toolchain-lock.json).

```sh
python3 scripts/doctor.py                     # host inventory incl. native_lock comparison (read-only)
python3 scripts/fetch_upstream.py m2-native   # qbittorrent, cmake, ninja, qtbase, qttools, zlib, openssl, boost, libtorrent
python3 scripts/fetch_upstream.py m2-native --verify-only --report build/m2-inputs/verify.json
python3 -m unittest tests.test_fetch_upstream # disposable local-Git refusal fixtures
```

Individual names also work (`python3 scripts/fetch_upstream.py libtorrent`). `python` is locked but deferred to M6 and is rejected. `--deps-dir` may point to a disposable directory; it must not be inside `build/`.

Each input is a separate checkout in `.deps/<name>`. A new fetch happens in a temporary directory and is renamed into place only after the full tree verifies. Nested sources are separate shallow repositories checked out at the exact commit recorded by the parent gitlink, with URLs from the pinned `.gitmodules` blob (relative URLs resolve against the parent origin; scheme changes are refused). Each gitlink must appear in the lock's `gitlinks` policy as required (`"all"` or a list) or excluded with a reason; an unclassified gitlink fails closed.

An existing checkout is refused, and left untouched, when its origin, HEAD or any required nested checkout differs, when tracked/untracked/ignored content exists (ignored content is warned, not refused, for the reference-only port), when a required submodule is empty, when an excluded submodule is populated, or when the locked license file hash differs.

| Input | Required gitlinks | Excluded gitlinks |
| --- | --- | --- |
| libtorrent | `deps/try_signal` | `deps/asio-gnutls` (GnuTLS), `simulation/libsimulator` (tests) |
| boost | all 158 others, including `tools/build`, `tools/cmake`, `tools/boost_install` | `more` and 10 docs/lint/report tools |
| openssl | none | 11 test/fuzz/provider submodules |
| qttools | none | `src/assistant/qlitehtml` |
| qbittorrent, qtbase, cmake, ninja, zlib | none present | — |

Fetched sources are inputs, not build trees. M2-build must copy/export them (for example `git archive`) into ignored `build/` trees before patching or configuring.

Not covered by this command: the NDK r27c archive (SHA-1 pin in the lock; compute a local SHA-256 on retrieval), host tool installation, qBittorrent `COPYING` hash (no hash is locked yet), and the M6 Python source.
