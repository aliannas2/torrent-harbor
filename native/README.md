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

Qt 6.10.0 needs full Xcode on macOS (see "Host prerequisites" below). Select it per command with `DEVELOPER_DIR`, which `host_tools.py` passes through; the global `xcode-select` stays on Command Line Tools.

```sh
export DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer
python3 scripts/fetch_upstream.py m2-native --verify-only
python3 scripts/host_tools.py all     # ndk ninja cmake qt smoke verify, in that order (~9 min clean)
# or individually:
python3 scripts/host_tools.py ndk     # download if absent; size + SHA-1 before unzip; SHA-256; Pkg.Revision; host archs
python3 scripts/host_tools.py ninja   # configure.py --bootstrap -> prefix/bin/ninja
python3 scripts/host_tools.py cmake   # bootstrap --generator=Ninja --no-qt-gui -- -DBUILD_TESTING=OFF ... -> prefix/bin/cmake
python3 scripts/host_tools.py qt      # qtbase + qttools host build -> prefix/qt-host (needs xcodebuild)
python3 scripts/host_tools.py smoke   # NDK toolchain, android-30 arm64-v8a c++_shared, native/toolchain-smoke
python3 scripts/host_tools.py verify  # exercise moc/rcc/lrelease/lupdate, check Qt feature policy, re-verify .deps
python3 scripts/doctor.py             # native_lock reads project-local tools and NDK source.properties
python3 -m unittest tests.test_host_tools
```

The ninja, cmake, qt and smoke steps each delete and rebuild their own source copy, work tree and outputs. The ndk step reuses a verified archive and extracted tree.

### Host prerequisites

- Command Line Tools are enough for the NDK, Ninja, CMake and the smoke build.
- Qt 6.10.0 qtbase configure runs `xcrun xcodebuild -version` unconditionally (`cmake/QtAutoDetectHelpers.cmake` → `_qt_internal_get_xcode_version_raw`) and aborts without full Xcode. The `qt` step probes this first and stops with `BLOCKED` before exporting anything. Verified with Xcode 27.2 (27B52, macOS SDK 27.2), installed from the App Store, then `sudo xcodebuild -license accept` and `sudo xcodebuild -runFirstLaunch` with `DEVELOPER_DIR` set.

### Host compatibility settings (no Qt source patches)

- `CMAKE_FIND_FRAMEWORK=FIRST` (the macOS default). With `LAST`, `find_library(Network)` matched the SDK's `usr/lib/libnetwork.tbd` on the case-insensitive filesystem, so Qt left `FWNetwork` NOTFOUND and generation failed.
- `-include arm_acle.h` in `CMAKE_{C,CXX,OBJC,OBJCXX}_FLAGS` for the Qt host build only. Apple clang 21 (both CLT 26.6 and Xcode 27.2) reports `__has_builtin(__yield)` but rejects the call without `<arm_acle.h>`; Qt 6.10.0 (and 6.10.1) `qyieldcpu.h` calls it without the header. The flag supplies the compiler's own declaration; the generated code is the AArch64 `yield` instruction.
- `LC_ALL=en_US.UTF-8`, since Qt tools warn and switch under `C`.

| Output (relative to repo) | Result on 2026-11-22 |
| --- | --- |
| `build/m2-host/ndk/android-ndk-r27c` | r27c, `Pkg.Revision` 27.2.12479018; archive 836128272 bytes, SHA-1 `0217c10f…7297` (lock), SHA-256 `8c568545…c3b7`; LLVM binaries universal x86_64+arm64; clang 18.0.3 |
| `build/m2-host/prefix/bin/ninja` | 1.12.1, arm64, system libraries only |
| `build/m2-host/prefix/bin/cmake` | 3.30.5, arm64, system libraries only (macOS SDK libcurl; other third-party libs bundled) |
| `build/m2-host/work/toolchain-smoke` | `libqbt_toolchain_smoke.so` and executable: ELF64 AArch64, `--target=aarch64-none-linux-android30`, NEEDED `libc++_shared.so`, LOAD alignment 0x4000, Android note API 30 / r27c / 12479018 |
| `build/m2-host/prefix/qt-host` | Qt 6.10.0 qtbase + qttools (Linguist), arm64, Apple clang 21.0.0 (Xcode 27.2). `libexec/moc`, `libexec/rcc`, `bin/lupdate`, `bin/lrelease`, `bin/androiddeployqt`; QtCore links only Apple system libraries and `/usr/lib/libz` |

The Qt step uses the locked policy: shared, no GUI/Widgets/DBus/OpenSSL/ICU, `FEATURE_zstd=OFF`, system zlib, bundled PCRE2/double-conversion/SQLite/libb2, `QT_ALLOW_DOWNLOAD=OFF`. For qttools it builds only Linguist (clang, qdoc, assistant and designer off). `verify` then checks:

- each tool reports Qt 6.10.0 (`moc`/`rcc --version`, `lupdate`/`lrelease -version`);
- the qtbase `config.summary` shows system zlib yes, Zstandard no, Gui/Widgets/D-Bus/OpenSSL no;
- moc generates a metaobject;
- `rcc --compress-algo zlib` compresses a 78000-byte payload to 390 bytes, and `--compress-algo zstd` is rejected ("Zstandard support not compiled in");
- lupdate extracts a `tr()` string;
- lrelease writes a `.qm` file;
- `.deps/{cmake,ninja,qtbase,qttools}` are still pristine.

`androiddeployqt` is installed and launches; it is not exercised until packaging (M3).

## Android target libraries (M2-android-libs)

`scripts/android_libs.py` cross-builds the locked shared zlib 1.3.1 and OpenSSL 3.5.9 (libcrypto, libssl) for arm64-v8a / API 30 with only the project-local tools from `build/m2-host` (NDK r27c, CMake 3.30.5, Ninja 1.12.1; run the `host_tools.py` `ndk ninja cmake` steps first). It works like `host_tools.py`: offline `.deps` verification, `git archive` export to `build/m2-android/src/<name>`, a minimal environment (`PATH=<NDK bin>:prefix/bin:/usr/bin:/bin:/usr/sbin:/sbin`, `ANDROID_NDK_ROOT`, `LC_ALL=C`), logs in `build/m2-android/logs/<step>.log` and results in `build/m2-android/manifest.json`. The target prefix `build/m2-android/prefix/arm64-v8a` is separate from the host prefix. Upstream sources are not patched; the wrappers live in [android-libs/](android-libs/).

```sh
python3 scripts/android_libs.py all        # clean prefix, then zlib openssl inventory consumer sources (~2 min)
python3 scripts/android_libs.py zlib       # android-libs/zlib wrapper -> lib/libqbt_z.so + include/zlib.h, zconf.h
python3 scripts/android_libs.py openssl    # Configure qbt-android-arm64; make build_libs; make install_dev (DESTDIR staging)
python3 scripts/android_libs.py inventory  # llvm-readelf checks, versions, host-path scan, licenses
python3 scripts/android_libs.py consumer   # android-libs/consumer compile/link proof against the prefix
python3 scripts/android_libs.py sources    # re-verify .deps/zlib and .deps/openssl are pristine
python3 -m unittest tests.test_android_libs
```

Each build step deletes and recreates its own source copy and work tree. `all` also empties the target prefix first.

### Build settings

- **zlib**: [android-libs/zlib/CMakeLists.txt](android-libs/zlib/CMakeLists.txt) includes the unmodified upstream `CMakeLists.txt` with the NDK toolchain file, `ANDROID_PLATFORM=android-30`, `ANDROID_STL=c++_shared`, flexible page sizes and RelWithDebInfo. Examples and the static `zlibstatic` target are not built; upstream's `zlib.map` version script is kept.
- **OpenSSL**: `Configure --config=`[android-libs/openssl/50-qbt-android.conf](android-libs/openssl/50-qbt-android.conf) `qbt-android-arm64 shared no-module no-tests no-apps no-docs no-zlib -D__ANDROID_API__=30 -g -fdebug-compilation-dir=. --prefix=/usr/local --openssldir=/usr/local/ssl --libdir=lib -Wl,-z,max-page-size=16384`.
  - The target inherits upstream `android-arm64` and only sets `shlib_variant => "_3"`. The compiler is the NDK's `aarch64-linux-android30-clang`.
  - `no-module` builds the legacy provider into libcrypto, so nothing is loaded from `MODULESDIR`.
  - `no-zlib`: TLS compression stays off.
  - Configure runs out of tree with a relative path. The DWARF prefix map is passed only as a make-time `CPPFLAGS` override, because `buildinf.h` records the Configure-time flags (`OpenSSL_version(OPENSSL_CFLAGS)`) and must not contain build paths.
  - `SOURCE_DATE_EPOCH` is the pinned commit time (1790690700), so `built on:` and the binaries are reproducible.
- **Compiled-in paths**: `/usr/local/ssl` (OPENSSLDIR) and `/usr/local/lib/{engines-3,ossl-modules}` are fixed strings, not the build prefix, and do not exist on Android. The default file trust store is therefore empty; TLS trust must come from the Android system store as the lock's TLS policy requires (to be configured with Qt in a later step). Installation goes through a DESTDIR staging directory and the results are copied into the target prefix.
- **Shared-only**: `libcrypto.a`/`libssl.a` are staged but not copied. The `libssl.so`/`libcrypto.so` symlinks are development links for the linker and OpenSSL's CMake package; packaging must ship only the `_3` files. The `.pc` files are rewritten to `prefix=${pcfiledir}/../..`.

### Android library names

| File / SONAME | Why |
| --- | --- |
| `libqbt_z.so` | `libz.so` is a public Android system library already loaded in app processes. The bionic linker matches already-loaded libraries by SONAME, so a bundled `libz.so` would resolve to the platform copy. APKs also only package `lib*.so` names, which rules out `libz.so.1`. Downstream CMake must set `ZLIB_LIBRARY`/`ZLIB_INCLUDE_DIR` explicitly. |
| `libcrypto_3.so`, `libssl_3.so` | Qt 6.10 on Android loads OpenSSL as `libssl_3.so`/`libcrypto_3.so` (`qsslsocket_openssl_symbols.cpp`, suffix `_` + major version). The names also avoid the platform's private `libcrypto.so`/`libssl.so`. |

These names are based on reading the bionic/Qt sources and have not been checked on a device.

The NDK sysroot ships its own `zlib.h` (1.3.0.1) and `libz.so`/`libz.a`, so a plain `find_package(ZLIB)` silently picks the system copy. The consumer sets the paths explicitly and checks `ZLIB_VERNUM == 0x1310` at compile time.

### Checks and result (2026-11-22)

`inventory` uses `llvm-readelf -h/-d/-lW/-n` and fails unless every library meets all of these:

- ELF64 AArch64 DYN, with SONAME equal to the file name;
- project NEEDED entries as expected (`libssl_3.so` → `libcrypto_3.so` only); the remaining entries are NDK system libraries;
- no RPATH/RUNPATH;
- every LOAD segment aligned to at least 0x4000;
- Android note API 30;
- version strings matching the headers;
- no repo, home, `/Users/` or Homebrew path anywhere in the file;
- both license files staged under `share/licenses/`.

| File in `build/m2-android/prefix/arm64-v8a/lib` | Bytes (with `-g`, unstripped) | NEEDED | LOAD align | SHA-256 |
| --- | --- | --- | --- | --- |
| `libqbt_z.so` | 327312 | libm, libdl, libc | 0x4000 | `fbac1fdf…5765` |
| `libcrypto_3.so` | 20163480 | libdl, libc | 0x4000 | `4044ee95…212b` |
| `libssl_3.so` | 5041808 | `libcrypto_3.so`, libdl, libc | 0x4000 | `ad113837…5443` |

All three carry the Android note API 30 / r27c / 12479018. Two consecutive clean `all` runs produced byte-identical libraries.

The consumer ([android-libs/consumer](android-libs/consumer)) builds `libqbt_android_libs_probe.so` and a PIE executable with the pinned CMake/Ninja/NDK. The probe calls zlib `compress2`/`uncompress`, EVP SHA-256 and `SSL_CTX_new(TLS_client_method())`. `consumer` fails unless all of the following hold:

- the imported `ZLIB::ZLIB`, `OpenSSL::SSL` and `OpenSSL::Crypto` locations are inside the prefix;
- the `ld.lld --trace` output lists the staged `libqbt_z.so`, `libssl.so` and `libcrypto.so`, and no zlib/OpenSSL library from anywhere else;
- `ninja -t deps` shows `zlib.h`, `zconf.h` and `openssl/{ssl,evp,opensslv}.h` resolved from the prefix;
- the probe library's NEEDED is `libqbt_z.so`, `libssl_3.so`, `libcrypto_3.so` and never `libz.so`.

The executable also links the three libraries with `-Wl,--no-allow-shlib-undefined`, so lld proves their undefined symbols resolve against each other and the API-30 NDK stubs (a deliberately broken library fails this check).

Not covered: nothing is run on an emulator or device, OpenSSL's own test suite is not built (`no-tests`), and debug info is not stripped yet (that is packaging, M3).

## Android target Qt (M2-android-qt)

`scripts/android_qt.py` cross-builds the locked qtbase 6.10.0 for arm64-v8a / API 30. It needs:

- the project-local host tools from `build/m2-host`: NDK r27c, CMake 3.30.5, Ninja 1.12.1 and the host Qt 6.10.0 tools via `QT_HOST_PATH`;
- the staged zlib/OpenSSL prefix (`android_libs.py all` must have passed).

It reuses the `android_libs.py` helpers: offline `.deps` verification, `git archive` export to `build/m2-android/src/qtbase`, the same minimal environment, logs in `build/m2-android/logs/qt*.log` and results in `build/m2-android/manifest.json` (`qt`, `qt_inventory`, `qt_consumer`, `qt_sources`). The install prefix is `build/m2-android/qt/arm64-v8a`, separate from the library prefix that `android_libs.py all` empties. qtbase is not patched.

```sh
export DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer  # only probed by qtbase autodetect (see below)
# optional overrides: QBT_JDK_HOME (default Homebrew openjdk@17), QBT_SDK_HOME (default ~/Library/Android/sdk)
python3 scripts/android_qt.py all        # qt inventory consumer sources (~2.5 min on this Mac)
python3 scripts/android_qt.py qt         # check JDK/SDK/Xcode/inputs, configure + policy gate, build, install, stage notices
python3 scripts/android_qt.py inventory  # ELF, headers, CorePrivate package, feature defines, notices/SBOM, host-path scan
python3 scripts/android_qt.py consumer   # android-qt/consumer compile/link proof against both prefixes
python3 scripts/android_qt.py sources    # re-verify .deps/qtbase is pristine
python3 -m unittest tests.test_android_qt
```

The `qt` step deletes and recreates the source copy, the work tree and the install prefix.

### Prerequisites checked before configuring

- **JDK**: Qt for Android builds its Java parts (`Qt6Android.jar`, `Qt6AndroidNetwork.jar`, `Qt6AndroidNetworkInformationBackend.jar`) even without Gui, so it needs `javac`.
  - The step requires `java -version` to report the lock's `17.0.21.0.3`.
  - `/usr/bin/java` is a non-working macOS stub, so `JAVA_HOME` and `PATH` are set explicitly.
- **Android SDK platform**: `QT_ANDROID_API_USED_FOR_JAVA=android-35` (lock `compile_sdk`). The step requires `platforms/android-35` revision 2 (lock `compile_sdk_revision`); `android.jar` SHA-256 is `4566663c…619b`.
- **Full Xcode**: qtbase autodetect runs `xcrun xcodebuild -version` before the Android toolchain is applied (`APPLE` is still the host value at that point). The first attempt failed this way without `DEVELOPER_DIR`. Xcode is only probed; all target code is compiled by the NDK clang.

### Configure settings

The configure uses `android_libs.toolchain_flags()`: NDK toolchain file, arm64-v8a, android-30, `c++_shared`, flexible page sizes, RelWithDebInfo, Ninja. On top of that:

- `QT_HOST_PATH=build/m2-host/prefix/qt-host`, `ANDROID_SDK_ROOT`, `BUILD_SHARED_LIBS=ON`, tests/examples off, `QT_ALLOW_DOWNLOAD=OFF`.
- `FEATURE_cxx20=ON`; `network`, `sql`, `xml`, `sql_sqlite` ON (bundled SQLite).
- OFF: `gui`, `widgets`, `dbus`, `concurrent`, `testlib`, `zstd`, `icu`, `glib`, `system_pcre2`, `system_doubleconversion`, `system_libb2`, `system_sqlite`, and the other SQL drivers (`odbc`, `psql`, `mysql`, `mimer`, `db2`, `ibase`, `oci`).
- **OpenSSL**: `INPUT_openssl=linked` (this also turns `openssl_runtime` off). `OPENSSL_ROOT_DIR`, `OPENSSL_INCLUDE_DIR`, `OPENSSL_SSL_LIBRARY` and `OPENSSL_CRYPTO_LIBRARY` point at the staged `libssl_3.so`/`libcrypto_3.so`.
- **zlib**: `FEATURE_system_zlib=ON` with `ZLIB_LIBRARY=<prefix>/lib/libqbt_z.so` and `ZLIB_INCLUDE_DIR=<prefix>/include`. Without these, the NDK sysroot `libz.so` 1.3.0.1 would be found.
- **Isolation**: `CMAKE_IGNORE_PREFIX_PATH=/opt/homebrew;/usr/local`, package registries off. `-ffile-prefix-map=<repo>=.` keeps the checkout path out of DWARF.
- **Reproducibility**: `QT_AVOID_CMAKE_ARCHIVING_API=ON`. CMake's `file(ARCHIVE_CREATE)` writes the build time into the gzip header of Core's embedded MIME database (`.qtmimedatabase`), so Core differed between clean builds. Qt's external `gzip -nc9` path (`/usr/bin/gzip`) writes MTIME 0. The database is not XML-minified on this path because xmlstarlet is not used, which makes it slightly larger.

After configuring, the step fails unless both of these match the lock policy:

- `config.summary`: shared yes; system zlib yes; Zstandard no; Gui/Widgets/D-Bus/Concurrent no; Network/Sql/Xml yes; OpenSSL yes, directly linked yes; SQLite yes; ICU no; 16KB pages yes.
- `CMakeCache.txt`: `QT_FEATURE_cxx20`, `openssl_linked` and `system_zlib` ON; `openssl_runtime`, `zstd` and `system_sqlite` OFF; `sql_sqlite` ON. C++20 is not printed in the 6.10 summary, which made the second attempt's summary-only gate fail.

The resolved `ZLIB_LIBRARY`, `OPENSSL_*_LIBRARY` and `javac` are recorded in the manifest.

### Outputs, checks and result (2026-11-22)

Qt for Android names libraries and plugins with an `_arm64-v8a` suffix. Libraries have SONAME equal to the file name. Plugins are `dlopen()`ed modules without a SONAME.

| File in `build/m2-android/qt/arm64-v8a` | Bytes (RelWithDebInfo, unstripped) | Project NEEDED (plus NDK libc, libm, libdl, liblog, libc++_shared) | SHA-256 |
| --- | --- | --- | --- |
| `lib/libQt6Core_arm64-v8a.so` | 76085824 | `libqbt_z.so` | `82bbd075…216a` |
| `lib/libQt6Network_arm64-v8a.so` | 31084000 | Core, `libqbt_z.so`, `libssl_3.so`, `libcrypto_3.so` | `72b9b019…b910` |
| `lib/libQt6Sql_arm64-v8a.so` | 4844392 | Core | `9c361e4a…88f0` |
| `lib/libQt6Xml_arm64-v8a.so` | 1582016 | Core | `15d8af48…9523` |
| `plugins/tls/libplugins_tls_qopensslbackend_arm64-v8a.so` | 5080720 | Core, Network, `libssl_3.so`, `libcrypto_3.so` | `de86a77c…f886` |
| `plugins/sqldrivers/libplugins_sqldrivers_qsqlite_arm64-v8a.so` | 7203528 | Core, Sql | `e2410845…8754` |
| `plugins/tls/libplugins_tls_qcertonlybackend_arm64-v8a.so` | 1969128 | Core, Network | `8150c19e…8c0f` |
| `plugins/networkinformation/libplugins_networkinformation_qandroidnetworkinformation_arm64-v8a.so` | 803360 | Core, Network | `735eb2b6…c899` |

The last two plugins are built by default with Network on Android. They are inventoried so that no dependency goes unchecked; whether to ship them is a packaging (M3) decision.

`inventory` fails unless all of these hold:

- **Per ELF file**: ELF64 AArch64 DYN; SONAME as above; exactly the project NEEDED listed and never `libz.so`; no RPATH/RUNPATH; every LOAD aligned to at least 0x4000; Android note API 30 (r27c); no repo, home, `/Users/` or Homebrew path.
- **Headers and packages**: `include/QtCore/6.10.0/QtCore/private/qtcore-config_p.h` (the private header qBittorrent includes) and `lib/cmake/Qt6CorePrivate` are present; so are the Network/Sql/Xml headers and the three Android jars.
- **Feature defines**: `QT_FEATURE_cxx20` and `QT_FEATURE_openssl_linked` (`qconfig.h`) and `QT_FEATURE_system_zlib` (`qconfig_p.h`) are 1.
- **Notices**: qtbase's `LICENSES/` (38 texts) and the SQLite `qt_attribution.json` are staged under `share/licenses/qtbase/`.
  - Qt's install-time SPDX SBOM `sbom/qtbase-6.10.0.spdx` lists every bundled attribution per built target. Examples: Core's pcre2, double-conversion, blake2, tinycbor, forkfd, sha3, Unicode data and tika mimetypes; Network's libpsl/PSL data; the SQLite plugin's sqlite (`blessing`).
  - Every SPDX license ID in the SBOM has a staged text, and the SBOM contains no host paths.

The non-binary CMake/qmake files (`lib/cmake/Qt6/qt.toolchain.cmake`, `Qt6Dependencies.cmake`, `mkspecs/*.pri`) record absolute NDK, SDK and staged-library paths. The prefix is a local build input, not a relocatable SDK. No `.so`, jar or header contains such a path.

The consumer ([android-qt/consumer](android-qt/consumer)) uses `find_package(Qt6 6.10.0 EXACT COMPONENTS Core CorePrivate Network Sql Xml)`, `ZLIB 1.3.1 EXACT` and `OpenSSL 3.5.9 EXACT`. It is configured with:

- `Qt6_DIR`, `QT_HOST_PATH`;
- `CMAKE_FIND_ROOT_PATH` set to the Qt prefix and the libs prefix;
- explicit `ZLIB_*`/`OPENSSL_*` paths.

`libqbt_android_qt_probe.so` includes `QtCore/private/qtcore-config_p.h` and `qconfig_p.h`, and fails to compile unless `QT_CONFIG(system_zlib)`. It calls QSslSocket, QSqlDatabase, QDomDocument, `zlibVersion()`, `OpenSSL_version()` and `TLS_method()`.

The PIE executable links the probe plus both plugin files with `-Wl,--no-allow-shlib-undefined`. lld therefore proves that every undefined symbol in Qt, the plugins and the staged libraries resolves against the two prefixes and the API-30 NDK stubs.

`consumer` fails unless all of these hold:

- all nine imported targets (four Qt modules, two plugins, `ZLIB::ZLIB`, `OpenSSL::SSL`, `OpenSSL::Crypto`) resolve inside the Qt or libs prefix;
- `ld.lld --trace` lists the four Qt libraries, `libqbt_z.so`, `libssl_3.so` and `libcrypto_3.so` from the prefixes, and no Qt/zlib/OpenSSL library from anywhere else;
- `ninja -t deps` shows the CorePrivate, QtNetwork, `zlib.h` and `openssl/ssl.h` headers resolved from the prefixes;
- the probe's NEEDED is exactly the four Qt modules, `libqbt_z.so`, `libssl_3.so` and `libcrypto_3.so` (plus NDK libraries).

**Downstream zlib rule (applies to libtorrent and qBittorrent).** The installed `Qt6Core` package does not pin zlib for shared builds. A negative-control configure that gave only the Qt prefix and no `ZLIB_*` hints showed what a downstream `find_package(ZLIB)` picks: the NDK sysroot `libz.so` 1.3.0.1. The consumer's `EXACT 1.3.1` request rejected it. Downstream builds must pass `ZLIB_LIBRARY`/`ZLIB_INCLUDE_DIR` explicitly.

**Repeatability.** Three consecutive clean builds after the archiving fix produced byte-identical files for all eight ELF outputs. Before the fix, only Core differed, and only in `.qtmimedatabase` and its build-id. `.deps/qtbase` stayed pristine.

**Not covered:**

- Nothing is run on an emulator or device. The Qt test suite is not built.
- Android system-trust TLS loading (`qsslsocket_openssl_android.cpp`, via JNI) and the lock's "no empty-store fallback" policy are runtime gates.
- Debug info is not stripped (packaging, M3).
- qBittorrent's target-side `Qt6LinguistTools` lookup (qttools) is not provided by this prefix. It must come from the host Qt via `QT_HOST_PATH` when qBittorrent is configured.

## Android target libtorrent (M2-android-libtorrent)

`scripts/android_libtorrent.py` cross-builds the locked libtorrent 2.0.14 as a shared library for arm64-v8a / API 30 against pinned Boost 1.88.0 and the staged OpenSSL 3.5.9. It needs the project-local NDK r27c, CMake 3.30.5 and Ninja 1.12.1 (`host_tools.py ndk ninja cmake`) and the staged libs prefix (`android_libs.py all`). It does not need Xcode, a JDK or the Qt prefixes. It reuses the `android_libs.py` helpers: same minimal environment, logs in `build/m2-android/logs/{boost,libtorrent,lt-inventory,lt-consumer}.log` and results in `build/m2-android/manifest.json` (`boost`, `libtorrent`, `lt_inventory`, `lt_consumer`, `lt_sources`). Neither upstream is patched.

```sh
python3 scripts/android_libtorrent.py all        # boost libtorrent inventory consumer sources (~2.5 min)
python3 scripts/android_libtorrent.py boost      # Boost header subset + CMake package -> build/m2-android/boost/arm64-v8a
python3 scripts/android_libtorrent.py libtorrent # configure + policy gate, build, install -> build/m2-android/libtorrent/arm64-v8a
python3 scripts/android_libtorrent.py inventory  # ELF, symbols, CMake package, versions, notices, host-path scan
python3 scripts/android_libtorrent.py consumer   # android-libtorrent/consumer compile/link proof against all three prefixes
python3 scripts/android_libtorrent.py sources    # re-verify .deps/libtorrent and .deps/boost are pristine
python3 -m unittest tests.test_android_libtorrent
```

The `boost` and `libtorrent` steps each delete and recreate their source copy, work tree and install prefix. `libtorrent` requires a completed `boost` step. Neither touches the libs or Qt prefixes.

### Nested sources

`git archive` does not descend into gitlinks, so the script exports nested sources itself. It first runs `fetch_upstream.ensure(..., verify_only=True)`. That verifies, offline, that the top checkout and every required nested checkout match the parent gitlink commits, have no local changes, and that the license hash matches the lock. The script then archives the top tree and each required nested checkout at its verified commit into `build/m2-android/src/<name>/<path>`. The export fails unless every required nested path is populated and every excluded path is empty.

| Input | Exported nested sources | Left out (lock `excluded`) |
| --- | --- | --- |
| libtorrent `aab2a10e` | `deps/try_signal` `105cce59` (compiled into the library) | `deps/asio-gnutls`, `simulation/libsimulator` |
| boost `199ef13d` | all 158 required gitlinks, including `tools/cmake`, `tools/boost_install`, `tools/build` | `more` and the 10 docs/lint tools |

### Build entry points reviewed

- **libtorrent `CMakeLists.txt`**:
  - It has no downloads, ExternalProject or `execute_process`. `bindings/` adds Python only when `python-bindings` is ON.
  - `find_package(OpenSSL)` is module mode and honours explicit `OPENSSL_*_LIBRARY`. GnuTLS and libgcrypt are only searched when `OpenSSL::SSL` is missing.
  - `find_package(Boost)` takes only `Boost::headers` for Boost ≥ 1.69.
  - `deps/try_signal/*.cpp` is compiled into the library.
  - The installed config calls `find_dependency(Threads|OpenSSL|Boost)`.
  - CMake's `Platform/Android.cmake` sets `CMAKE_PLATFORM_NO_VERSIONED_SONAME`, so the file and SONAME are both `libtorrent-rasterbar.so`. No `.so.2.0` exists, which APK packaging would not accept anyway.
- **zlib**: libtorrent 2.0.14 has no zlib include or link, and the staged OpenSSL is `no-zlib`. `libqbt_z.so` is therefore not a libtorrent input. It remains required for Qt and qBittorrent (see the downstream zlib rule above).
- **Boost superproject** (`CMakeLists.txt`, `tools/cmake/include/BoostRoot.cmake`, `BoostInstall.cmake`):
  - `BOOST_INCLUDE_LIBRARIES` selects libraries; their dependencies are scanned and added.
  - The only download code is `BoostFetch.cmake`, used by standalone library test builds. It is never included here, and the step fails if configure output mentions it. `FETCHCONTENT_FULLY_DISCONNECTED=ON` is also set.
  - Boost's install rules do not separate headers from compiled targets.

### Configure settings

Both builds use `android_libs.toolchain_flags()`: NDK toolchain, arm64-v8a, android-30, `c++_shared`, flexible page sizes, RelWithDebInfo, Ninja. On top of that:

- `CMAKE_CXX_STANDARD=20` (lock `common_build.cxx_standard`; qBittorrent's CI builds libtorrent the same way).
- `-ffile-prefix-map=<repo>=.`
- `CMAKE_IGNORE_PREFIX_PATH=/opt/homebrew;/usr/local`, package registries off.

**Boost**:

- `BOOST_INCLUDE_LIBRARIES` is the set libtorrent includes directly (asio, config, crc, date_time, functional, intrusive, logic, multi_index, multiprecision, optional, pool, predef, range, smart_ptr, system, utility, variant), plus `circular_buffer` and `multi_index` for qBittorrent 5.3.0. Boost adds dependencies, so 59 libraries are configured.
- `BUILD_SHARED_LIBS=OFF`, `BUILD_TESTING=OFF`, `BOOST_INSTALL_LAYOUT=system`, MPI and Python off.
- Asio pulls in the compiled Context and Date_Time helpers (plus Container and Random), so four static archives are installed: `libboost_{container,context,date_time,random}.a`. They are build by-products. libtorrent links only `Boost::headers`. The inventory fails if any Boost `.so` exists, and the consumer proves that no Boost library is linked.

**libtorrent**:

- Lock `build_policy`: `BUILD_SHARED_LIBS=ON`, `static_runtime=OFF`, `encryption=ON`, `build_tests/examples/tools=OFF`, `python-bindings=OFF`. Also `gnutls=OFF`, `dht=ON`, `exceptions=ON`.
- `deprecated-functions=OFF`. The lock does not specify this. qBittorrent's upstream CI (`.github/workflows/ci_*.yaml`) configures every libtorrent build this way, and it exports `TORRENT_NO_DEPRECATE` to consumers.
- `Boost_DIR=<boost prefix>/lib/cmake/Boost-1.88.0`, `Boost_NO_SYSTEM_PATHS=ON`.
- Explicit `OPENSSL_ROOT_DIR`, `OPENSSL_INCLUDE_DIR`, `OPENSSL_SSL_LIBRARY=<libs>/lib/libssl_3.so`, `OPENSSL_CRYPTO_LIBRARY=<libs>/lib/libcrypto_3.so`.
- `CMAKE_FIND_ROOT_PATH` is set to the Boost and libs prefixes.

After configuring, the step fails unless both of these hold:

- `CMakeCache.txt`:
  - every option above has its value;
  - OpenSSL resolves to the staged `_3` libraries and headers;
  - `Boost_DIR` and `boost_headers_DIR` are inside the Boost prefix;
  - the std::atomic check passed without libatomic;
  - no GnuTLS library was found.
- The CMake feature summary: shared/encryption/dht enabled; gnutls/deprecated-functions/static_runtime disabled; OpenSSL and Boost found; no GnuTLS or libgcrypt.

libtorrent's upstream `-Weverything` warnings are left as they are (they are not errors).

### Outputs, checks and result (2026-11-22)

| File | Bytes (RelWithDebInfo, unstripped) | NEEDED | LOAD align | SHA-256 |
| --- | --- | --- | --- | --- |
| `build/m2-android/libtorrent/arm64-v8a/lib/libtorrent-rasterbar.so` | 123096952 | `libssl_3.so`, `libcrypto_3.so`, `libc++_shared.so`, libdl, libm, libc | 0x4000 (4 LOAD) | `7eaa2dc0…d442` |

ELF64 AArch64 DYN, SONAME `libtorrent-rasterbar.so`, no RPATH/RUNPATH, Android note API 30 / r27c / 12479018. It exports 1811 dynamic symbols (hidden visibility). It imports 94 OpenSSL symbols, all versioned `OPENSSL_3_3.0.0` (the `_3` shlib variant), plus libc (`LIBC`, `LIBC_N`, `LIBC_R`) and libc++ symbols.

`inventory` fails unless all of these hold:

- **ELF**: the checks above, exactly the project NEEDED shown, `libc++_shared.so` present, and never `libz.so`, `libssl.so`, `libcrypto.so`, `libatomic.so` or a Boost library.
- **Compiled in** (`llvm-nm` of `.symtab`): `dh_key_exchange` and `rc4_handler` (encryption), `ssl_stream<…>` (TLS), and `sig::detail` (`deps/try_signal`).
- **OpenSSL imports**: `SSL_CTX_new`, `SSL_connect`, `SSL_CTX_set_verify`, `X509_check_host`, `SHA1_Init`, `SHA256_Init` and `RAND_bytes` are undefined dynamic symbols (`TORRENT_USE_LIBCRYPTO` hashing and TLS).
- **Versions**: `LIBTORRENT_VERSION` is `2.0.14.0` in `version.hpp` and in the binary; `BOOST_LIB_VERSION` is `1_88`.
- **Boost prefix**: contains no `.so`.
- **Installed CMake package** (`lib/cmake/LibtorrentRasterbar`):
  - the link interface is exactly `Threads::Threads;OpenSSL::SSL;Boost::headers`, and the config calls `find_dependency` for exactly Threads, OpenSSL and Boost;
  - the definitions include `TORRENT_USE_OPENSSL`, `TORRENT_USE_LIBCRYPTO`, `TORRENT_SSL_PEERS`, `TORRENT_LINKING_SHARED`, `TORRENT_NO_DEPRECATE` and `BOOST_ASIO_{ENABLE_CANCELIO,NO_DEPRECATED}`;
  - they never include `TORRENT_DISABLE_{ENCRYPTION,DHT}`, `TORRENT_USE_GNUTLS`, `TORRENT_USE_LIBGCRYPT`, `TORRENT_EXPORT_EXTRA` or an unconditional `TORRENT_USE_ASSERTS`.
- **Host paths**: none in the library or in any installed libtorrent or Boost header.
- **Notices**:
  - libtorrent `LICENSE`, `COPYING` and `deps/try_signal/LICENSE` are under `libtorrent/arm64-v8a/share/licenses/libtorrent/`.
  - Boost `LICENSE_1_0.txt` is under `boost/arm64-v8a/share/licenses/boost/`.
  - libtorrent's `LICENSE` also carries the notices for code compiled in: puff (zlib-style), ed25519 (zlib), Steve Reid SHA-1 (public domain) and Boost-licensed parts. Its Apple APSL-2.0 notice covers `aux_/route.h`, which the Android build installs but does not compile (`ninja -t deps` has no reference to it).

Package notes:

- The upstream package exports `$<$<CONFIG:Debug>:TORRENT_USE_ASSERTS>`. Consumers built as Debug would get a different ABI than this RelWithDebInfo library, so qBittorrent must be built RelWithDebInfo or Release.
- `lib/pkgconfig/libtorrent-rasterbar.pc` records absolute build paths. Like the Qt prefix, the libtorrent prefix is a local build input, not a relocatable SDK. The CMake package itself uses `_IMPORT_PREFIX`.

The consumer ([android-libtorrent/consumer](android-libtorrent/consumer)) uses `find_package(OpenSSL 3.5.9 EXACT)`, `Boost 1.88.0 EXACT CONFIG` and `LibtorrentRasterbar 2.0.14 EXACT CONFIG`. It is configured with:

- `LibtorrentRasterbar_DIR` and `Boost_DIR`;
- explicit `OPENSSL_*` paths;
- `CMAKE_FIND_ROOT_PATH` set to the three prefixes.

`libqbt_android_libtorrent_probe.so` is C++20 and fails to compile unless all of these hold:

- `LIBTORRENT_VERSION_NUM == 20014`, `BOOST_VERSION == 108800` and `OPENSSL_VERSION_NUMBER == 0x30500090`;
- `TORRENT_USE_OPENSSL`, `TORRENT_SSL_PEERS`, `TORRENT_LINKING_SHARED` and `TORRENT_NO_DEPRECATE` are defined;
- `TORRENT_DISABLE_ENCRYPTION` and `TORRENT_USE_GNUTLS` are not.

It calls `settings_pack` (forced encryption policy), `session_params`, `parse_magnet_uri`, `hasher` (SHA-1), `version()` and `OpenSSL_version()`. The PIE executable links it with `-Wl,--no-allow-shlib-undefined`, so lld proves that every undefined symbol in libtorrent, `libssl_3.so` and `libcrypto_3.so` resolves against the prefixes and the API-30 NDK stubs.

`consumer` fails unless all of these hold:

- `LibtorrentRasterbar::torrent-rasterbar`, `OpenSSL::SSL` and `OpenSSL::Crypto` resolve to exactly the staged files, and `Boost::headers` to `<boost prefix>/include`;
- `ld.lld --trace` lists the staged libtorrent, `libssl_3.so` and `libcrypto_3.so`, and no libtorrent/OpenSSL/zlib/Boost library from elsewhere;
- `ninja -t deps` resolves every libtorrent, Boost and OpenSSL header from its own prefix. The result was 63 libtorrent, 1041 Boost and 14 OpenSSL headers, with none from the NDK sysroot or Homebrew;
- the probe's NEEDED is exactly `libtorrent-rasterbar.so`, `libssl_3.so` and `libcrypto_3.so` (plus NDK libraries). The executable additionally needs the probe.

**Negative control.** With only `LibtorrentRasterbar_DIR` (no `OPENSSL_*`, no `Boost_DIR`), the consumer configure fails with “Could NOT find OpenSSL”. The installed package does not silently resolve a host or sysroot OpenSSL. qBittorrent must pass the same explicit hints.

**Repeatability.** Three clean builds (one manual sequence and two consecutive `all` runs) produced byte-identical `libtorrent-rasterbar.so`, the four Boost archives, the probe library and the executable. Each `all` run took about 3 minutes: Boost 61–66 s, libtorrent 101–107 s, inventory about 2 s, consumer 5 s, sources 18–27 s. `.deps/libtorrent` and `.deps/boost` (including all nested checkouts) stayed pristine.

**Not covered:**

- Nothing is run on an emulator or device; libtorrent's test suite is not built.
- Debug info is not stripped (M3).
- **TLS trust**: libtorrent imports `SSL_CTX_set_default_verify_paths`, and the staged OPENSSLDIR (`/usr/local/ssl`) does not exist on Android. Supplying the Android system trust store to libtorrent's tracker/web-seed TLS (lock policy "no empty-store fallback") is an open runtime gate for qBittorrent/M3.
- Whether qBittorrent 5.3.0 compiles against this package (deprecated-functions OFF, C++20) is verified in the next M2 step.

## Android qBittorrent core (M2-android-qbittorrent)

`scripts/android_qbittorrent.py` compiles and links the pinned qBittorrent 5.3.0 (`9213075d`) for arm64-v8a / API 30 in RelWithDebInfo. It uses the verified prefixes from the three steps above and the host Qt tools. **No Android patch is needed for compile and link:** the upstream tree is built unmodified, and [patches/](patches/) stays empty. The output is the upstream headless executable `qbittorrent-nox` (PIE). Turning `qbt_app` into a shared library behind the lifecycle JNI bridge is M3 (PORT-REVIEW patch 020 adaptation). Nothing is packaged or run.

```sh
python3 scripts/android_qbittorrent.py all          # qbittorrent inventory resources closure sources (~1.5 min)
python3 scripts/android_qbittorrent.py qbittorrent  # export, configure + policy gate, build, install, stage notices
python3 scripts/android_qbittorrent.py inventory    # ELF, NEEDED, linker trace, header roots, host tools, defines, notices
python3 scripts/android_qbittorrent.py resources    # embedded qrc contents/compression, translations
python3 scripts/android_qbittorrent.py closure      # runtime dependency closure + plugins, notices, whole-closure link
python3 scripts/android_qbittorrent.py sources      # re-verify .deps/qbittorrent is pristine
python3 -m unittest tests.test_android_qbittorrent
```

Prerequisites:

- the `android_libs.py all`, `android_qt.py all` and `android_libtorrent.py all` manifests;
- host `rcc`/`moc`/`lrelease` (`host_tools.py qt`);
- JDK/SDK as for `android_qt.py` (Qt's Android CMake support reads `JAVA_HOME`/`ANDROID_SDK_ROOT`). Xcode is not needed.

The `qbittorrent` step deletes and recreates `build/m2-android/src/qbittorrent`, `build/m2-android/work/qbittorrent` and the install prefix `build/m2-android/qbittorrent/arm64-v8a`. Upstream CMake writes `src/base/version.h` into the source tree, which is why the build uses the exported copy and never `.deps`.

### Build entry points reviewed

- `CMakeLists.txt`, `cmake/Modules/{CheckPackages,CommonConfig,FeatureOptionsSetup}.cmake`, `src/{app,base,webui}/CMakeLists.txt`, `src/base/3rdparty/{lua,luabridge}` and `dist/`.
  - For these options, nothing downloads or executes during configure. `FindQtTranslations` (qmake query) is macOS-only; `FindSystemd` is Linux-only.
  - `dist/unix` installs only the two man pages.
- `CheckPackages.cmake` sets `CMAKE_FIND_PACKAGE_PREFER_CONFIG ON`.
  - OpenSSL therefore resolves through the staged OpenSSL CMake config (`OpenSSL_DIR`), and lld links its `libssl.so`/`libcrypto.so` development symlinks. DT_NEEDED still records `libssl_3.so`/`libcrypto_3.so` (checked).
  - zlib has no config package, so `FindZLIB` uses the explicit `ZLIB_*` paths.
- `LinguistTools` is a required component. The target `Qt6Config.cmake` looks up `*Tools` packages under `QT_HOST_PATH`, so it resolves to the host Qt without a patch (PORT-REVIEW rejects patch 010).
- `qbt_app` is a plain `add_executable`, not `qt_add_executable`, so no Android deployment or APK logic runs.
- **Android-specific behaviour in unmodified sources:**
  - `CMAKE_SYSTEM_NAME` is `Android`, so the Linux-only `getrandom` check is skipped. `utils/random.cpp` uses `randomlayer_other.cpp`, which reads `/dev/urandom` and calls `qFatal` on failure (fails closed). This is not a patch item.
  - The DBUS option is only defined on Linux/FreeBSD, so it does not exist here.
- Resource compression:
  - Upstream `CMAKE_AUTORCC_OPTIONS` is `--compress-algo best --threshold 5`. The host rcc is built without zstd, so `best` yields zlib, which the target Qt supports.
  - This meets the PORT-REVIEW 040 policy without a source change. The `resources` step proves it per qrc.

### Configure settings

- `android_libs.toolchain_flags()` (NDK r27c, android-30, `c++_shared`, flexible pages, RelWithDebInfo, Ninja), plus C++20, `-ffile-prefix-map=<repo>=.`, and Homebrew/`/usr/local` ignored with registries off.
- Locked `qbittorrent_cmake_options`: `GUI=OFF WEBUI=ON PLUGINS=ON STACKTRACE=OFF TESTING=OFF DBUS=OFF`.
- Qt: `Qt6_DIR=<qt>/lib/cmake/Qt6`, `QT_HOST_PATH`, `QT_HOST_PATH_CMAKE_DIR`.
- `CMAKE_FIND_ROOT_PATH=<qt>;<libtorrent>;<boost>;<libs>`.
- Explicit `LibtorrentRasterbar_DIR`, `Boost_DIR`, `OpenSSL_DIR` plus `OPENSSL_*`, `ZLIB_LIBRARY=<libs>/lib/libqbt_z.so` and `ZLIB_INCLUDE_DIR`.
- `CMAKE_EXE_LINKER_FLAGS=-Wl,--trace -Wl,--no-allow-shlib-undefined`. lld records which libraries it opened and proves that every undefined symbol in the directly linked libraries resolves.

After configuring, the step fails unless:

- every locked option has its value (DBUS must be absent or OFF) and the build type is RelWithDebInfo;
- `Qt6{,Core,CorePrivate,Network,Sql,Xml}_DIR` are inside the target Qt prefix and `Qt6LinguistTools_DIR` is inside the host Qt;
- `LibtorrentRasterbar_DIR`, `Boost_DIR`/`boost_headers_DIR` and `OpenSSL_DIR` are inside their prefixes;
- zlib is `libqbt_z.so` with the staged include directory;
- the feature summary shows WEBUI and PLUGINS enabled and GUI, STACKTRACE and TESTING disabled.

### Outputs, checks and result (2026-11-22)

`build/m2-android/qbittorrent/arm64-v8a/bin/qbittorrent-nox` (identical to the build-tree output):

- 76430464 bytes, unstripped RelWithDebInfo; SHA-256 `d9f84288…1800`.
- ELF64 AArch64 PIE (DYN, no SONAME), no RPATH/RUNPATH, 4 LOAD segments aligned 0x4000, Android note API 30 / r27c / 12479018.
- NEEDED is exactly `libtorrent-rasterbar.so`, `libQt6{Core,Network,Sql,Xml}_arm64-v8a.so`, `libssl_3.so`, `libcrypto_3.so`, `libqbt_z.so`, `libc++_shared.so`, plus `liblog`, `libm`, `libdl` and `libc`.
- No repo, home, `/Users/` or Homebrew path; the `5.3.0` version string is present.
- 0 compiler warnings (upstream `-Wall -Wextra -pedantic-errors`, clang 18.0.3). CMake prints Qt's expected CorePrivate notice and notes that `OPENSSL_ROOT_DIR` and `FETCHCONTENT_FULLY_DISCONNECTED` went unused.

`inventory` fails unless all of these hold:

- **ELF**: the checks above.
- **Linker trace** (`build/m2-android/logs/qbittorrent-link.txt`, lld `--trace` with `--no-allow-shlib-undefined`): the four Qt libraries, libtorrent, `libqbt_z.so` and OpenSSL come from the staged prefixes, and no Qt/zlib/OpenSSL/libtorrent/Boost library comes from anywhere else.
- **Headers** (`ninja -t deps`): every Qt (364), libtorrent (112), Boost (1520), OpenSSL (77) and zlib (2) header resolves from its own prefix.
- **Host tools**: moc and rcc (CMake autogen info files) and lrelease (ninja commands) are the host Qt 6.10.0 binaries.
- **Compile definitions** include `DISABLE_GUI`, `ENABLE_PLUGINS`, `QBT_USES_LIBTORRENT2`, `TORRENT_USE_OPENSSL`, `TORRENT_LINKING_SHARED` and `TORRENT_NO_DEPRECATE`. They exclude `DISABLE_WEBUI`, `STACKTRACE`, `QBT_USES_DBUS`, `TORRENT_USE_ASSERTS` and `QBT_USES_GETRANDOM`.
- **Notices** staged under `share/licenses/qbittorrent/`:
  - `COPYING` (GPLv2+ source / GPLv3+ binary, with the OpenSSL linking exception), `COPYING.GPLv2`, `COPYING.GPLv3`;
  - `AUTHORS`, which credits third-party code, icons and the WebUI JS libraries;
  - the notice-carrying files `lua.h` (Lua 5.5.0, MIT), `LuaBridge.h` (MIT), `expected.hpp` (BSL-1.0) and `localpeer.{h,cpp}` (qtlocalpeer, mixed licenses).

`resources` parses each rcc-generated `qrc_*.cpp` (`qt_resource_struct`, format 3) and compares it with `rcc --list`:

| qrc | Files embedded = listed | zlib / uncompressed / zstd |
| --- | --- | --- |
| `src/icons/icons.qrc` | 366 | 363 / 3 / 0 |
| `src/searchengine/searchengine.qrc` (nova3 only, 0 engines) | 5 | 5 / 0 / 0 |
| `src/lang/lang.qrc` (generated) | 61 | 60 / 1 / 0 |
| `src/webui/www/webui.qrc` | 453 | 448 / 5 / 0 |
| `src/webui/www/translations/webui_translations.qrc` (generated) | 61 | 60 / 1 / 0 |

- All five qrc objects are linked into `qbittorrent-nox`.
- lrelease produced 61/61 `.qm` files for the application and 61/61 for the WebUI.
- Uncompressed entries are below upstream's `--threshold 5`.
- Every embedded resource timestamp equals `SOURCE_DATE_EPOCH`; the step fails otherwise.

**Reproducibility fix.** rcc stores each file's mtime. The `.qm` files generated during the build carried build-time mtimes, so three early builds produced different executables even though they passed every gate. The `qbittorrent` step now sets `SOURCE_DATE_EPOCH` to the qBittorrent commit time (1792360201) for configure and build; qtbase `src/tools/rcc/rcc.cpp` honours it. Source-tree resources already carried that time through `git archive`. After the fix, two consecutive clean `all` runs gave byte-identical `qbittorrent-nox` (`d9f84288…`) and closure probes.

`closure` walks NEEDED from `qbittorrent-nox` and the two Qt plugins qBittorrent loads at runtime: the SQLite driver (`QSQLITE`, used by `keyvaluedatastorage` and `dbresumedatastorage`) and the OpenSSL TLS backend. `QNetworkInformation` is not used, so that plugin and `certonly` are not part of the runtime closure.

| Runtime file | Bytes | Notice set |
| --- | --- | --- |
| `qbittorrent-nox` | 76430464 | qbittorrent `COPYING`, `AUTHORS`, vendored notices |
| `libtorrent-rasterbar.so` | 123096952 | libtorrent `LICENSE`/`COPYING`/try_signal; Boost `LICENSE_1_0.txt` |
| `libQt6{Core,Network,Sql,Xml}_arm64-v8a.so` | 76085824 / 31084000 / 4844392 / 1582016 | qtbase `LICENSES/`, SBOM, SQLite attribution |
| `libplugins_{sqldrivers_qsqlite,tls_qopensslbackend}_arm64-v8a.so` | 7203528 / 5080720 | (same) |
| `libssl_3.so`, `libcrypto_3.so` | 5041808 / 20163480 | OpenSSL `LICENSE.txt` |
| `libqbt_z.so` | 327312 | zlib `LICENSE` |
| `libc++_shared.so` (NDK r27c) | 1794776 | NDK LLVM `NOTICE`, staged as `share/licenses/ndk/llvm-NOTICE` |
| `libc`, `libdl`, `liblog`, `libm` | — | Android platform libraries (API-30 stubs) |

The unstripped total is 352735272 bytes.

- Every non-platform file passes the LOAD ≥ 0x4000, no-RUNPATH and no-host-path checks.
- A probe executable linked against all 10 shared objects (8 libraries plus 2 plugins) with `-Wl,--no-allow-shlib-undefined` succeeds. lld therefore proves the whole closure resolves against the API-30 NDK stubs.
- `.deps/qbittorrent` is pristine afterwards.

**Not covered:**

- Nothing is run on an emulator or device. qBittorrent's tests are not built (`TESTING=OFF`).
- **Executable vs JNI library**: the output is the upstream `qbittorrent-nox` executable. An app cannot rely on exec'ing it. M3 must build `qbt_app` as a shared library entered through the lifecycle bridge (docs/NATIVE-BRIDGE.md). That is the first expected Android patch, with the Qt service/bootstrap evaluation recorded in PORT-REVIEW.
- **Runtime gates**: Qt plugin discovery on Android; TLS trust for Qt and libtorrent (no system CA path is configured yet); loopback-only WebUI binding with generated credentials; private profile and download paths; desktop hooks (`qbt.exec`, autorun). Most are patch items listed in PORT-REVIEW.
- Debug info is not stripped (M3 packaging).

## APK 16 KB packaging audit (M3-page-size)

`scripts/apk_page_size.py` audits an assembled APK offline; it does not extract, install or run anything. Every `lib/*/*.so` must be under `lib/arm64-v8a/`, be an ELF64 AArch64 image and have each `PT_LOAD` `p_align` ≥ 16 KiB with `p_offset ≡ p_vaddr (mod p_align)`. ZIP placement follows the manifest `extractNativeLibs` read with SDK `aapt2`: extracted libraries may be compressed; with `false`, each library must be stored with its data at a 16 KiB file offset. Each library maps to a recorded build owner, and an unowned library fails the check, so new dependencies must be attributed. The JSON report goes to ignored `build/m3-page-size/report.json`.

```sh
python3 scripts/apk_page_size.py build/review/m3-realEngineDebug.apk \
  --sha256 f8e1f752b16cfdb0a177a22257ae5abc3c32dc4fbc40bb59e79be0d6b5dcb8be
python3 -m unittest tests.test_apk_page_size   # synthetic ELF/ZIP pass and failure cases
```

A pass is packaging evidence only. A19 also requires an actual native load on a 16 KB ARM64 environment.

## Engine library exception boundary (N1)

`libqbtengine.so` (built by `scripts/android_engine.py` from [android-engine/](android-engine/)) links against the shared `libtorrent-rasterbar.so`. libtorrent throws `boost::system::system_error` (and libtorrent types derived from it) from its own code, and the pinned qBittorrent sources catch them as `lt::system_error` in the engine. NDK r27c libc++ selects a catch clause by comparing `type_info` name addresses (`_LIBCPP_TYPEINFO_COMPARISON_IMPLEMENTATION == 1` on ELF). It has no string-compare fallback, so a catch matches only if both libraries resolve to the same RTTI object.

Boost declares these classes `BOOST_SYMBOL_VISIBLE`, so their header-instantiated `_ZTI`/`_ZTS` symbols are weak default-visibility definitions in both libraries. libtorrent (`-fvisibility=hidden`) still exports them and references them through dynamic `GLOB_DAT`/`ABS64` relocations. The engine's version script previously ended in `local: *` with only `JNI_OnLoad` global. That demoted the engine's copies to local symbols, so the two libraries used different RTTI objects. The catch never matched; the exception escaped a `noexcept` function and called `std::terminate`. `std::exception`/`std::runtime_error` catches worked because their RTTI is defined only in `libc++_shared.so`.

[exports.map](android-engine/exports.map) now also exports `_ZTI`/`_ZTS` for the `boost::` and `libtorrent::` namespaces (26 symbols at the pinned commits). Neither library uses `-Bsymbolic`. `NativeBridge` loads `libqbtengine.so` after Qt Core (which does not need libtorrent), so the engine is the root of the load group that brings in libtorrent. The Android linker therefore binds the engine's and libtorrent's references to one definition, as a desktop executable link does. That load order is part of the fix: libtorrent must not be loaded by an earlier, separate `dlopen`. Upstream catch sites need no source patch, and patch 0009 was removed. Patch 0002 stays because it adds controller behaviour (`BadParams` for invalid magnets), not only a catch.

Build checks in the `inventory` step:

- The engine exports only `JNI_OnLoad` plus Boost/libtorrent RTTI, including `boost::system::system_error`.
- Every Boost/libtorrent RTTI symbol that the engine defines and libtorrent exports is exported by the engine.
- Neither library has `DT_SYMBOLIC`, and libtorrent reaches `system_error`'s RTTI through a dynamic relocation.

`python3 scripts/android_engine.py probe` builds [exception-probe/](exception-probe/) against the stage. One source becomes two libraries: one linked with the engine's `exports.map`, and a control linked with the previous `JNI_OnLoad`-only map. It also builds a small runner that loads them with `dlopen`, as `System.loadLibrary` does. The probe throws from libtorrent and catches by type for four calls: `load_torrent_buffer`, `load_torrent_file`, `write_torrent_file` and `torrent_handle::connect_peer`. These are the operations behind the pinned catch sites. `probe-device` runs both variants on the named ARM64 AVD from `/data/local/tmp` (it needs the device lease). It passes only if every engine-map case reports `caught_by_type` and the control reproduces `missed_type_caught_base` (caught only through `std::runtime_error`).
