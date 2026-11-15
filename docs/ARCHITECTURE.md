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

qBittorrent is a C++/Qt application rather than a drop-in Android SDK. JNI initialization, Qt runtime packaging, networking/TLS, storage, and Android background execution require integration work. A foreground service owns engine lifetime; closing a WebView must not silently terminate transfers. A local API endpoint still needs authentication and protection against other apps and untrusted WebView navigation.

One repository keeps Android shell changes and native patches reviewable together. Keep upstream source pinned and unmodified in `.deps/`; place reviewed patches under `native/patches/` and apply them to a separate build tree. Pin all transitive native dependencies when selecting the build baseline. No Git submodules are required.

The Yizhou147 Android port is an implementation reference with existing patches and build tooling. Evaluate its claims, committed binaries, dependency compatibility, passwords, signing behavior, and network bindings before adopting code. It is not an official qBittorrent Android release and no APK from it has been installed or tested here.
