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

## Host tools and NDK (M2-host-tools)

`scripts/host_tools.py` sets up the locked NDK and builds the pinned host tools under ignored `build/m2-host/`. It verifies each `.deps` checkout offline, exports it with `git archive` into `build/m2-host/src/<name>` (so `.deps` stays pristine), builds in `build/m2-host/work/<name>` and installs into `build/m2-host/prefix`. Commands run with `PATH=prefix/bin:/usr/bin:/bin:/usr/sbin:/sbin`, a minimal environment and `CMAKE_IGNORE_PREFIX_PATH=/opt/homebrew;/usr/local`; every built Mach-O is checked with `otool -L` to make sure nothing links Homebrew. The Homebrew CMake/Ninja/Qt used by the host-fixture workflow are not touched or selected. Each step appends to `build/m2-host/logs/<step>.log` and records results in `build/m2-host/manifest.json`, with the repo path replaced by `<repo>`.

```sh
python3 scripts/fetch_upstream.py m2-native --verify-only
python3 scripts/host_tools.py ndk     # download if absent; size + SHA-1 before unzip; SHA-256; Pkg.Revision; host archs
python3 scripts/host_tools.py ninja   # configure.py --bootstrap -> prefix/bin/ninja
python3 scripts/host_tools.py cmake   # bootstrap --generator=Ninja --no-qt-gui -- -DBUILD_TESTING=OFF ... -> prefix/bin/cmake
python3 scripts/host_tools.py smoke   # NDK toolchain, android-30 arm64-v8a c++_shared, native/toolchain-smoke
python3 scripts/host_tools.py qt      # qtbase + qttools host build -> prefix/qt-host (BLOCKED, see below)
python3 scripts/host_tools.py verify  # exercise moc/rcc/lrelease/lupdate, then re-verify .deps
python3 scripts/doctor.py             # native_lock now reads project-local tools and NDK source.properties
python3 -m unittest tests.test_host_tools
```

The ninja, cmake, qt and smoke steps each delete and rebuild their own source copy, work tree and outputs. The ndk step reuses a verified archive and extracted tree.

| Output (relative to repo) | Result on 2026-11-22 |
| --- | --- |
| `build/m2-host/ndk/android-ndk-r27c` | r27c, `Pkg.Revision` 27.2.12479018; archive 836128272 bytes, SHA-1 `0217c10f…7297` (lock), SHA-256 `8c568545…c3b7`; LLVM binaries universal x86_64+arm64; clang 18.0.3 |
| `build/m2-host/prefix/bin/ninja` | 1.12.1, arm64, system libraries only |
| `build/m2-host/prefix/bin/cmake` | 3.30.5, arm64, system libraries only (macOS SDK libcurl; other third-party libs bundled) |
| `build/m2-host/work/toolchain-smoke` | `libqbt_toolchain_smoke.so` and executable: ELF64 AArch64, `--target=aarch64-none-linux-android30`, NEEDED `libc++_shared.so`, LOAD alignment 0x4000, Android note API 30 / r27c / 12479018 |
| `build/m2-host/prefix/qt-host` | **Not built.** See blocker below. |

The Qt step uses the locked policy: shared, no GUI/Widgets/DBus/OpenSSL/ICU, `FEATURE_zstd=OFF`, system zlib, bundled PCRE2/double-conversion/SQLite, `QT_ALLOW_DOWNLOAD=OFF`. For qttools it builds only Linguist (clang, qdoc, assistant and designer off). `verify` then checks:

- each tool reports Qt 6.10.0;
- moc generates a metaobject;
- `rcc --compress-algo zlib` compresses a sample payload, and `--compress-algo zstd` is rejected;
- lupdate extracts a `tr()` string;
- lrelease writes a `.qm` file.

**Blocker:** qtbase 6.10.0 `cmake/QtAutoDetectHelpers.cmake` calls `_qt_internal_get_xcode_version_raw`, which runs `xcrun xcodebuild -version` and stops with a fatal error when it fails. Command Line Tools alone do not provide `xcodebuild`. Qt therefore needs full Xcode on this host. The `qt` step checks for `xcodebuild` first and stops with `BLOCKED` before exporting anything. The owner chose to install Xcode later instead of patching Qt.
