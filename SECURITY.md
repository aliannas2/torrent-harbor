# Security policy

## Reporting a vulnerability

Please report security problems privately through GitHub's [private vulnerability reporting](https://github.com/aliannas2/torrent-harbor/security/advisories/new). Don't open a public issue.

Include the app version, your phone and Android version, what an attacker could do, and steps to reproduce. The maintainer aims to acknowledge reports within a week and will credit you in the fix unless you prefer otherwise.

## Supported versions

Only the latest release on [torrentharbor.org](https://torrentharbor.org/#download) receives fixes.

## What's in scope

- The Android app, including the engine's loopback control API (authentication, CSRF and Host-header checks), credential storage, the downloads documents provider and file export.
- The native integration and patches in `native/`.
- The build and release tooling in `scripts/`.

Bugs in upstream qBittorrent, libtorrent, Qt, OpenSSL or Python belong with those projects. Tell us as well if Torrent Harbor ships an affected version.

## Verifying downloads

Each release APK on torrentharbor.org is published with its SHA-256 checksum. It is signed with a certificate whose SHA-256 fingerprint is `d62d50e056b2d74e52576c428426362da62206147017b357cbad8ad27bad229c`. Check both before installing an APK from anywhere else.
