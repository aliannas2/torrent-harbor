# macOS setup and local testing runbook

Initial read-only inventory refreshed: 2026-11-15. The inventory below records the earlier planning review. The subsequent owner-requested macOS tooling setup and emulator POC are documented in [TOOLING.md](TOOLING.md); use that page for current development commands and verified results. This page retains the future native-build checklist and its conditional templates. The tooling POC does not complete PLAN.md M1–M3.

## M0/M1 refresh — 2026-11-15

Ran `python3 scripts/doctor.py` before and after `source scripts/env.sh`.
Host: macOS 26.6.2 ARM64; Apple Clang 21.0.0, macOS SDK 26.5; command-line
Apple tools selected. Git 2.50.1; Python 3.14.7. The default system Java launcher
still cannot find a runtime; the project environment selects Homebrew JDK
17.0.21.0.3 successfully. SDK platforms 34/35 and build tools 34.0.0/35.0.0 remain
installed. NDK and SDK CMake lists are empty; CMake/Ninja remain absent on PATH.
Workspace filesystem has about 200 GiB available. No native tools were installed.
Docker daemon was not checked because the selected build route is macOS source.

The running named AVD is Android 15/API 35, ARM64, 4096-byte pages, 5.3 GiB free
in `/data`; see [TARGET-DEVICE.md](TARGET-DEVICE.md). No connected physical phone.
This is host/device inventory only, without a native build or engine runtime.

M1 now selects Qt 6.10.0 / NDK r27c / CMake 3.30.5 / Ninja 1.12.1 and exact native
source revisions in [the lock](../sources/toolchain-lock.json). See
[PORT-REVIEW.md](PORT-REVIEW.md) for the source strategy and remaining build gates.
The tables below retain the original planning inventory where explicitly marked
as historical; use this refresh and TOOLING.md for current observations.

## M2-inputs refresh — 2026-11-19

Ran `./scripts/dev.sh doctor` (exit 0, UI scope ready) and `source scripts/env.sh; python3 scripts/doctor.py`, which now reports a `native_lock` comparison. macOS 26.6.2 ARM64, Apple Clang 21.0.0, SDK 26.5, Git 2.50.1, Python 3.14.7, JDK 17.0.21.0.3 via the project environment. About 161 GiB free.

| Locked native tool | Locked | Found | Next build session |
| --- | --- | --- | --- |
| NDK | r27c 27.2.12479018 | absent (`ndk/` empty) | Retrieve archive, check published SHA-1, record local SHA-256 |
| CMake | 3.30.5 | 4.5.0 (Homebrew, fixture host only) | Build from fetched `.deps/cmake` or install exact release; explicit path |
| Ninja | 1.12.1 | 1.13.2 (Homebrew, fixture host only) | Build from fetched `.deps/ninja` or install exact release |
| Host Qt | 6.10.0 qtbase + qttools | 6.12.0 (Homebrew, fixture host only) | Build host tools from fetched `.deps/qtbase`/`.deps/qttools` |

The Homebrew tools serve `sources/host-fixture-lock.json` only and must not satisfy the native lock. All nine M2 Git sources are now fetched and verified in `.deps/` (about 1.6 GiB); see [native/README.md](../native/README.md). Nothing was installed.

## M2-host-tools refresh — 2026-11-22

Project-local tools now come from `scripts/host_tools.py` (see [native/README.md](../native/README.md)). `doctor.py` `native_lock` reports NDK 27.2.12479018 (read from `source.properties`), CMake 3.30.5, Ninja 1.12.1 and host Qt 6.10.0 under `build/m2-host/`, all matching the lock (`missing_or_mismatched` empty).

Host Qt 6.10.0 needs full Xcode for qtbase configure. Xcode 27.2 (27B52, macOS SDK 27.2) is installed from the App Store with its license accepted and first-launch components installed. It is selected per command with `DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer`; `xcode-select -p` still returns Command Line Tools 26.6. Apple clang is 21.0.0 in both. Homebrew CMake 4.5.0, Ninja 1.13.2 and Qt 6.12.0 remain for the host-fixture workflow only; Homebrew `mas` 7.0.0 was added to install Xcode. `build/m2-host` uses about 4.5 GiB; about 148 GiB is free.

## 1. Original planning inventory (historical)

| Item | Observed state | Next action |
| --- | --- | --- |
| Host | macOS, Apple Silicon `arm64` | Use native Apple Silicon tools and ARM64 emulator images |
| Apple command-line tools | `xcode-select -p` returns `/Library/Developer/CommandLineTools` | Verify compiler/SDK versions against chosen Qt host build |
| Git/Python | Repository bootstrap and doctor run successfully | Record exact versions in build evidence |
| Android SDK | `~/Library/Android/sdk`; platforms 34/35 and build-tools 34.0.0/35.0.0 | Select compile/target SDK deliberately; existing packages do not select the baseline |
| Java | `/usr/bin/java` cannot find a registered runtime; Homebrew JDK 21.0.11 runs directly | Select compatible JDK explicitly, do not rely on system launcher |
| JDK 17 | Absent at checked Homebrew path | Install only if chosen Qt/Gradle path requires it |
| NDK/CMake/Ninja | No SDK NDK/CMake; CMake/Ninja absent from PATH | Install pinned versions after M1 |
| Android Studio | Absent at `/Applications/Android Studio.app` and user Applications path | Install Apple Silicon edition for local debugging; location check is not an exhaustive app search |
| SDK CLI/emulator/images | `cmdline-tools`, `emulator`, `system-images` absent in selected SDK | Install CLI and an ARM64 AVD baseline |
| Platform tools | SDK directory present | Verify `adb version`; do not assume a connected/authorized device |
| Disk | About 214 GiB available on workspace filesystem at review | Reserve an initial 60–100 GiB build/cache budget; estimate, not a measured build requirement |
| Docker | CLI present; daemon not checked | Optional isolated fixtures/fallback builder only |
| Phone | Not queried or installed | Read-only inventory in M0; phone install is a later explicit implementation task |

## 2. Tooling checklist and version selection

Prefer a native macOS build first. Linux containers are a documented fallback only if reviewed port tooling requires Linux; on Apple Silicon also resolve container architecture/emulation. Neither Docker nor a desktop qBittorrent installation is required for the Android product.

| Tool/input | Purpose and required lock evidence |
| --- | --- |
| Xcode command-line tools, Apple Clang, macOS SDK | Host Qt tools and native build utilities; record versions; full Xcode only if selected Qt path requires it |
| Git, Python 3, curl, archive utilities, patch | Source bootstrap, provenance, checksum/patch verification; review downloaded tooling before execution |
| Homebrew or verified vendor packages | Optional delivery mechanism for missing host tools; record installed versions, not just unversioned brew commands |
| Android Studio Apple Silicon | Kotlin/JNI editing, Logcat, debugger, APK Analyzer, profiler and Device Manager; record release/build |
| JDK | Gradle/AGP/Qt packaging compatibility; lock major and distribution/version; host Java is separate from Android runtime |
| Android command-line tools | `sdkmanager`, `avdmanager`; record package revision and accept licenses interactively |
| Android platform-tools | `adb` for install/logs/device inspection; record version |
| SDK platform/build-tools | Compile API, AAPT2, D8, `zipalign`, `apksigner`; compile/target/min SDK are distinct decisions |
| NDK side-by-side | Android Clang, sysroot, `llvm-readelf`, `llvm-nm`, LLDB/ndk-stack; lock full revision |
| CMake and Ninja | Host/Android configure/build; one explicit selected path/version, no accidental PATH mixing |
| Gradle wrapper, AGP, Kotlin | Commit wrapper and distribution SHA-256; exact dependency versions and verification metadata; no global Gradle requirement |
| Qt source + matching host tools and Android target build | Pin source commit and modules; host `moc`/`rcc` execute on macOS, target Qt libraries execute on Android |
| qBittorrent/libtorrent/Boost/OpenSSL/zlib | Exact commits/archive hashes, Android build flags, CA handling and licenses |
| Lua/LuaBridge | Preserve vendored pinned-core revisions/notices; verify `PLUGINS=ON` builds and runtime hooks |
| Android CPython + standard library/plugin dependencies | Separate from host Python; pin source and any wheels; build ARM64 extensions if needed |
| Emulator and ARM64 system image | Lock image package/revision/API; ordinary 4 KB and a supported 16 KB testing route |
| AndroidX test tools | Instrumentation runner, lifecycle/UI tests and WorkManager tests if used; pin through Gradle |
| Test fixture utilities | Owned torrent generator/peer, HTTP(S) web seed/tracker/list/RSS fixture server, local test CA and checksum tools |
| Signing | Local debug identity; owner-controlled release keystore outside Git; `apksigner verify` for artifacts |

The selected [Qt 6.10 Android matrix](https://doc.qt.io/qt-6.10/android.html)
uses NDK r27c `27.2.12479018`, JDK 17, Gradle 8.14.3 and AGP 8.10.1.
M1 selected exact Qt 6.10.0 host/target sources; the lock and port review now
replace the earlier candidate-only anchor. Do not install other candidate stacks.

Extend and verify `sources/toolchain-lock.json` during M2: tool versions/revisions/checksums, source commits, host architecture, target `arm64-v8a`, min/compile/target APIs, Qt modules, native build options, plugin lock digest and source license records. Use immutable commits for Git dependencies and checksummed exact releases for non-Git tools. Missing decisions block a reproducibility claim, not documentation work.

## 3. Setup sequence and command templates

1. Run the existing doctor and verify Xcode tools, free disk and host versions. Install missing Apple tools only if needed. Use the official [Android Studio install guide](https://developer.android.com/studio/install) for the Apple Silicon package; install SDK command-line tools in SDK Manager.
2. Complete the M1 lock. Install its JDK/CMake/Ninja and SDK packages, then configure a project-local environment script or current shell. Do not modify global Java configuration or the user's desktop torrent app.
3. Verify the selected SDK manager inventory and license acceptance. The templates below require variables copied from the reviewed lock; they intentionally fail when values are absent. They are not existing repository build helpers.

```sh
# Current-shell template: use the selected JDK, not an assumed default.
export JAVA_HOME="${QBT_JDK_HOME:?Set selected JDK home from the lock}"
export ANDROID_HOME="$HOME/Library/Android/sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
java -version
python3 scripts/doctor.py
xcode-select -p
clang --version
python3 --version
git --version

# QBT_SDKMANAGER points to the installed command-line tools executable.
"${QBT_SDKMANAGER:?Set sdkmanager path}" --list_installed
"$QBT_SDKMANAGER" --licenses
"$QBT_SDKMANAGER" \
  "platform-tools" \
  "platforms;android-${QBT_COMPILE_API:?Set locked API}" \
  "build-tools;${QBT_BUILD_TOOLS:?Set locked build tools}" \
  "ndk;${QBT_NDK_REVISION:?Set locked NDK}" \
  "cmake;${QBT_CMAKE_REVISION:?Set compatible SDK CMake package}" \
  "emulator" \
  "${QBT_SYSTEM_IMAGE:?Set locked ARM64 system image package}"
```

SDK packages such as platform-tools/emulator may be updated by the repository; record installed revisions and retain verified archives/cache where needed to reproduce the host. If the required CMake is not offered by SDK Manager, install its exact verified host release and record the explicit path instead. Avoid two unintentionally selected CMake installations.

4. Fetch pinned sources through the reviewed repository bootstrap. Build host Qt tools, target dependencies and the qBittorrent bridge in dependency order using wrappers to be implemented in M2. Inspect ELF architecture, dependencies and page alignment before packaging.
5. The shell Gradle application/wrapper already exists; integrate native packaging in M3. The planned commands `./gradlew --version`, `./gradlew :app:assembleDebug`, `./gradlew :app:lintDebug` and `./gradlew :app:connectedDebugAndroidTest` run from `android/` **only after that project exists**. Document the actual module names then. Collect native symbols and package checksums in ignored build/dist paths.

## 4. Emulator testing on this Mac

Create one ARM64 AVD through Device Manager or the selected `avdmanager`; choose the locked API/image rather than x86 translation. Verify acceleration with the SDK emulator's `-accel-check`; use macOS-supported virtualization, not Intel HAXM. Save the AVD configuration and image revision, without personal accounts, in the evidence record.

Before app installation, run `adb devices -l` and explicitly select the emulator serial for every command. Install only the built project APK during M3 implementation. Verify ABI, OS and page size, native loading, loopback API authentication, UI recreation and controlled service stop/start. Use a clean AVD snapshot for repeatability; do not wipe a personal phone as a test shortcut.

Use an ignored fixture directory for generated torrents and data. A project-owned fixture server can provide tracker-list responses, RSS, HTTPS web seeds and malformed cases. Reach the Mac from the AVD through the documented emulator host route or a targeted `adb reverse` mapping for TCP fixtures; do not assume those mappings forward UDP. Keep test-server credentials distinct from app control credentials. TLS-positive fixtures need a trusted test CA in a debug-only configuration; invalid certificates must still fail, and production trust must not be weakened.

Inspect all native libraries and APK ZIP alignment, then actually load them in a supported 16 KB environment. If the locked ARM64 image cannot exercise 16 KB pages, record the gap and use a supported device/image later; never treat static alignment inspection as runtime proof. Follow [Android's page-size guide](https://developer.android.com/guide/practices/page-sizes).

## 5. Real-phone validation and diagnostics

After M0 identifies the intended phone and installation work is requested, enable developer options/USB debugging and authorize this Mac on the phone. Choose its serial explicitly; do not commit serials or raw private logs. Example read-only inventory commands, once authorized:

```sh
adb -s "${QBT_DEVICE_SERIAL:?Select intended device}" shell getprop ro.product.cpu.abilist
adb -s "$QBT_DEVICE_SERIAL" shell getprop ro.build.version.sdk
adb -s "$QBT_DEVICE_SERIAL" shell getconf PAGE_SIZE
adb -s "$QBT_DEVICE_SERIAL" shell df -h /data
```

Then install the project's debug APK, start from a user action, and run PLAN.md's acceptance matrix. Use `adb logcat`, native symbols/`ndk-stack`, Android Studio LLDB, `dumpsys meminfo`, battery diagnostics and profiler traces as appropriate. Redact paths, tracker passkeys, credentials and torrent histories before sharing evidence.

Phone-only gates include screen-off/OEM battery behavior, Wi-Fi/cellular/VPN changes, thermal/battery cost, document-provider export, low storage, long transfers, upgrade/session recovery and Mac-disconnected operation. Test foreground-service timeouts in a dedicated test configuration using the [official timeout testing guidance](https://developer.android.com/develop/background-work/services/fgs/timeout), then restore test overrides. Do not equate a visible foreground notification with unlimited background seeding.

For deterministic networking, run a separately pinned test peer/server in an isolated fixture process or optional container. Do not start, reconfigure or reuse the desktop qBittorrent installation. Test public provider/trackers separately from deterministic checks so external outages do not obscure engine regressions.

## 6. Completion evidence

Each run records source/patch and lock digests, tool versions, exact commands, APK hash, redacted OS/ABI/page-size details, expected/observed results and unresolved gaps. Store binaries, full logs, runtime settings, generated torrents/data and keystores outside tracked source paths. Commit only sanitized reports. Repeat one clean build after the full baseline passes; distinguish repeatable procedure from byte-for-byte reproducibility.

Native host preparation is complete when the full M1 matrix resolves, licenses are accepted, sources verify and the ARM64 AVD boots. The shell-only tooling lock and emulator startup are tracked separately in [TOOLING.md](TOOLING.md). Native-build, emulator-transfer and real-phone gates remain pending.
