# Architecture decision: one repository, local engine

Decision date: 2026-11-15. Requirement: downloads execute directly on Android.

```mermaid
flowchart TD
    UI[Android shell and embedded WebUI] -->|Authenticated loopback API| QBT[qBittorrent core in Android service]
    QBT --> LT[libtorrent]
    LT --> NET[Peers, DHT and trackers]
    QBT --> DATA[Android-accessible filesystem and session state]
```

This is the planned runtime, not an implemented integration. Keep the real qBittorrent application/session logic above libtorrent. Using libtorrent alone would produce a different client; controlling the Mac would not provide local Android downloads.

The current [UI foundation](TOOLING.md) replaces the Java tooling POC with Kotlin/Compose under the Kotlin package `org.qbittorrent.android`, installed as application ID `io.github.aliannas2.torrentharbor` (debug suffix `.debug`). It opens the Engine screen in `FAILED` with reason “engine not packaged.” An authenticated loopback-only API client is unit-tested with source-derived edge cases and isolated host captures, but is not connected to a native engine. UI-2 adds an unexported `:engine` service, Messenger IPC, lifecycle logic, private configuration writer, Keystore store and JNI declarations. Its missing-library path fails explicitly and ends its own process. There is no qBittorrent core/JNI implementation, control listener, WebView or transfer capability. AndroidX native helpers are packaged for ARM64 only. M2 produced a linked ARM64 Android executable from the pinned sources. M3 will integrate the JNI shared library into the shell.

qBittorrent is a C++/Qt application rather than a drop-in Android SDK. JNI initialization, Qt runtime packaging, networking/TLS, storage, and Android background execution require integration work. A foreground service owns engine lifetime; closing a WebView must not silently terminate transfers. A local API endpoint still needs authentication and protection against other apps and untrusted WebView navigation.

One repository keeps Android shell changes and native patches reviewable together. Keep upstream source pinned and unmodified in `.deps/`; place reviewed patches under `native/patches/` and apply them to a separate build tree. Pin all transitive native dependencies when selecting the build baseline. No Git submodules are required.

The Yizhou147 Android port is an implementation reference with existing patches and build tooling. Evaluate its claims, committed binaries, dependency compatibility, passwords, signing behavior, and network bindings before adopting code. It is not an official qBittorrent Android release and no APK from it has been installed or tested here.

## Planned compatibility services

Keep Python search compatibility separate from the core's Lua plugin engine. The default release includes a reviewed preinstalled search pack and an embedded Android Python runtime; adapting the upstream process-based search runner is an explicit feasibility gate. A separate same-UID worker isolates crashes but is not a security boundary. Lua hooks retain the pinned engine contract, with unsupported desktop execution rejected explicitly. See PLAN.md section 10.

Reuse the core's tracker-list URL support and add only the validation, scheduling and provenance gaps needed for daily best-effort refresh. Supplemental public trackers apply only after public metadata is known; preserve original/user trackers and exclude private torrents. Background list fetching must not start the transfer engine. See PLAN.md section 11. These are planned components, not implemented functionality.

The user interface layer (native Compose screens, loopback API client, WebView fallback, service binding) is specified in [UI-PLAN.md](UI-PLAN.md).

## M0/M1 source decision

The owner-selected first validation target is the existing named API-35 ARM64
AVD; phone and 16 KB gates remain open. See [TARGET-DEVICE.md](TARGET-DEVICE.md).
Use the [reviewed source baseline](PORT-REVIEW.md) and
[JNI contract v1](NATIVE-BRIDGE.md): a foreground service in a fresh `:engine`
process owns one Qt lifetime; routine operations remain authenticated loopback
API calls. No reference binary, shell or Qt JNI workaround has been imported.
