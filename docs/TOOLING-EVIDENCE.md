# Verified macOS tooling POC

Verified on 2026-11-15. Scope: host setup and a real Android **test application** running in a visible emulator. The genuine qBittorrent engine is not integrated.

## Host and build baseline

| Component | Observed version/state |
| --- | --- |
| Host | macOS 26.6.2, Apple Silicon ARM64 |
| Apple command-line tools | `/Library/Developer/CommandLineTools`; Apple Clang 21.0.0 |
| Host Python | 3.14.7; standard-library helpers, minimum 3.11 |
| Gradle JDK | Homebrew OpenJDK 17.0.21.0.3; explicitly selected locally |
| Android Studio | 2026.2.2.9, rabbit2-patch1; Apple Silicon package installed |
| Android CLI | 20.0; existing reviewed Homebrew files copied unchanged into SDK |
| Platform tools | 37.0.0; existing installation |
| Compile / target / min APIs | 35 / 35 / 30 for the tooling POC |
| SDK platform / build tools | API 35 revision 2 / 35.0.0; existing packages reused |
| Gradle / AGP | 8.14.3 / 8.10.1; wrapper and dependencies verified |
| Emulator | 37.2.13; Hypervisor.Framework acceleration |
| AVD | `qbt-tooling-api35-arm64`, Pixel 7 profile, 2048 MB RAM |
| System image | Stock AOSP API 35 ARM64, revision 2 |
| Observed runtime | Android API 35, ABI `arm64-v8a`, page size 4096 bytes |

The stock image was selected because this POC needs no Google APIs and its archive is smaller. No additional ABI or Android version was installed for testing. The AVD is in the standard user AVD directory, without a personal account. Android Studio is installed; its first-launch wizard and GUI project sync are not acceptance evidence from this run. The project has an ignored local `.gradle/config.properties` selecting JDK 17 through Android Studio's `GRADLE_LOCAL_JAVA_HOME` convention.

## Executed checks

| Check | Observed result |
| --- | --- |
| `./scripts/dev.sh doctor` | All tooling checks true; build ready |
| `./scripts/dev.sh emulator` | Visible ARM64 AVD booted; hardware acceleration verified |
| `./scripts/dev.sh build` | JDK 17 `assembleDebug` and `lintDebug` passed |
| `./scripts/dev.sh run` | Built APK installed only on the named AVD; visible activity and live process verified |
| `./scripts/dev.sh smoke` | Three cold process launches passed |
| Storage self-check | Button tapped; private temporary file write/read/delete passed |
| Structured events | Success event verified for the current app process |
| Background/return | App process and self-check result survived Home/return |
| `./scripts/dev.sh diagnose` | App events, targeted exit info, memory and screenshot collected |
| Bounded monitoring | Detected deliberate process stop, then detected the explicitly relaunched app |
| APK signature / alignment | `apksigner verify --verbose` and `zipalign -c 4` passed |
| APK contents | Min/target API 30/35; no networking permission or native libraries |
| Source diagnostics | Python compilation, shell syntax and editor Python diagnostics passed |

Lint has no errors. Its remaining warnings concern a newer available Gradle release and Android backup/data-extraction configuration. The Gradle pin remains deliberate; this cache-only POC disables application backup. The pinned AGP also reports Gradle deprecations; upgrading to Gradle 9 is not part of this verified baseline.

The VS Code task definitions mirror the validated CLI commands. This session's editor task-execution integration returned `No invocation context`, so actual execution used the terminal CLI. No task-UI or IDE profiling success is claimed.

## Artifact provenance

- APK: `../android/app/build/outputs/apk/debug/app-debug.apk` (ignored).
- APK SHA-256: `a754730df886a2e84cbe87d81ca2971a62b099bb83810d6bd9145c665459aa7c`.
- Tooling lock SHA-256: `c9fc0274367a464463615640497c58778658ed266404796ebc002bdf093446d5`.
- System image SHA-256: `1e6ae4fca6449c07278a333311f0ef29c5101d1e3e18ba48fbe9bd2dc5006926`; also matched Google's published archive SHA-1.
- Gradle wrapper/source/distribution checksums: [tooling lock](../sources/toolchain-lock.json).
- Exact retrieved build dependency hashes: [Gradle verification metadata](../android/gradle/verification-metadata.xml), enforced in subsequent builds.
- Debug signing: generated local Android debug identity outside Git; no upstream key used.
- Runtime reports, full logs and screenshots: ignored `../build/tooling/`.

## Setup issues resolved

1. Java's default network route timed out fetching Google SDK manifests. Project-scoped IPv4 selection allowed verified HTTPS to succeed. TLS verification was retained.
2. Large single-connection SDK/JDK downloads were slow. One-time ignored download helpers completed bounded HTTPS range transfers; the complete image and JDK bottle were checksum-verified before installation. These workarounds are not part of the maintained development CLI. SDK Manager discovered and registered the stock image after verified archive extraction.
3. Homebrew's external `avdmanager` selected its own SDK root. Copying the same reviewed CLI into the selected SDK made the image discoverable. No global shell profile or Java registration was changed.
4. A global Logcat tail could omit recent app events. Filtering the app tag first and then retaining its last 150 lines fixed diagnostic collection; the smoke gate verifies the structured self-check event.

Homebrew installed JDK 17 and its required dependencies. It added `icu4c@79` and `webp` and upgraded `brotli`, `libpng`, `freetype`, `libunistring`, `pcre2`, `glib`, `xorgproto`, `libx11`, `libxrender`, `cairo`, `harfbuzz`, `jpeg-turbo`, `lz4`, `libtiff` and `little-cms2`. Android Studio was installed as a cask. Existing JDKs remain available; project selection is explicit. The desktop qBittorrent installation and its configuration were not part of these commands.

## Remaining gates

The native Qt/NDK/CMake/libtorrent matrix, qBittorrent source build and JNI/service integration remain pending. No engine endpoint, transfer, foreground-service, 16 KB native-load or physical-phone result is claimed. The app's running status describes only the Android activity; the UI explicitly displays **Engine not integrated**. Follow [PLAN.md](../PLAN.md) for product gates and [TOOLING.md](TOOLING.md) for daily tooling.
