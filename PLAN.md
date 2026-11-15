# Implementation plan

## Current state

Repository setup is complete. The official qBittorrent source baseline is 5.3.0, pinned in `sources/upstreams.json`. The community Android port is recorded separately for review; its README claims are not device evidence for this project. Dependency versions and Android patches must be proven together before locking a build matrix.

## 1. Prove the core on Android

- Review the pinned community port's native bridge, Qt patches, storage handling, lifecycle, licenses, and build scripts against official 5.3.0.
- Choose and pin a compatible libtorrent, Qt, Boost, OpenSSL, NDK, JDK, Gradle, and Android SDK set. Do not assume the community 5.3.0 dependency matrix meets upstream minimums.
- Build from source for `arm64-v8a`; avoid committing or trusting prebuilt shared libraries as the baseline.
- Produce a minimal native-library/foreground-service APK and verify actual qBittorrent version via its local API.
- Verify clean launch and shutdown, TLS certificate loading, JNI failures, C++ exception boundaries, Android linker/page-size compatibility, and process restart.

Exit gate: an Android device starts and stops the genuine core without a Mac/server dependency. Save build commands and device observations before claiming support.

## 2. Integrate the app

- Kotlin Android shell with foreground-service notification, explicit start/stop, lifecycle recovery, and network/battery behavior.
- Start with embedded qBittorrent WebUI to minimize duplicated behavior. Bind the API to loopback; use random per-install credentials and preserve origin/CSRF/host-header checks.
- Support magnet intents and `.torrent` document input. Validate Android storage access: qBittorrent needs filesystem paths; a Storage Access Framework content URI is not a native path.
- Use app-owned storage initially; implement user-selected storage only after verifying access, persistence, and export behavior.

## 3. Functional proof

- Transfer a small owned or freely distributable test file, verify its checksum, pause/resume, stop/restart, and restore session state.
- Check Wi-Fi loss/recovery, background execution, screen-off, low storage, invalid magnets, corrupt torrent files, and notification controls.
- Verify DHT, PeX, trackers, bandwidth limits, and certificate failures. Do not disable TLS verification to pass tests.
- Test the intended phone and record OS/ABI; an emulator run alone does not prove phone compatibility.

## 4. Customization

Decide UI, search, tracker management, categories, themes, limits, and scheduling with the owner. Desktop Python search plugins need a separate Android runtime and security design; do not copy the Mac plugins or credentials into the app. Automatic public tracker additions must preserve private-torrent semantics.

## 5. Repeatable builds

Document reproducible native and APK builds, add focused CI once the baseline is proven, retain source/license notices, and keep signing keys outside Git. A debug APK is not a release-signing setup. Split repositories only if the native core or UI later needs an independent release/ownership lifecycle.
