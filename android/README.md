# Android tooling POC

Real Android Gradle application for testing the macOS build, emulator, launch and diagnostics workflow. The UI explicitly reports that the qBittorrent engine is not integrated. No torrents, networking permission, JNI libraries, WebUI, service or fixed credentials are included.

Run `../scripts/dev.sh run` from this directory, or `./scripts/dev.sh run` from the repository root. Open this directory in Android Studio through `./scripts/dev.sh studio` from the root. See [the tooling runbook](../docs/TOOLING.md).

The POC uses Android platform Java/widgets to avoid adding runtime libraries before the native boundary is reviewed. Its min API 30 is a tooling choice, not a final phone-support decision. Gradle/AGP and wrapper provenance live in [the partial tooling lock](../sources/toolchain-lock.json); Gradle wrapper files retain their Apache-2.0 notices and license. Application code is GPL-3.0-or-later.

Native integration still follows [PLAN.md](../PLAN.md) M1–M3 and must reuse the pinned genuine qBittorrent core.
