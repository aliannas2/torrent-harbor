---
name: qbt-native-engine
description: Use for this repository's ARM64 qBittorrent core build, Qt/JNI packaging, engine service lifecycle, and emulator startup verification.
---

Start with the assigned exit criteria in PLAN.md and docs/PROJECT-STATUS.md. Use native/README.md for build stages, sources/toolchain-lock.json for pins, and docs/NATIVE-BRIDGE.md for the process and JNI contract. Paths here are relative to the repository root.

1. Identify the first affected boundary. Reuse verified host tools and target prefixes for incremental development. For changes to core linking or resource selection, run the applicable inventory, resources, closure and sources stages of scripts/android_qbittorrent.py. Run the clean build when the assignment requires reproducibility.
2. For packaging changes, inspect the assembled realEngine APK. Check the ARM64 library dependencies, Qt plugins, embedded resources and alignment in the delivered artifact. Keep ELF and ZIP inspection results separate from runtime evidence.
3. For startup changes, reserve the named AVD with the UI worker before installing. Follow docs/TOOLING.md and the assigned lifecycle checks. Verify authenticated app and API versions from the genuine core, then graceful stop and fresh-process restart. Preserve the fixture and missing-library checks for their respective flavors.
4. Record the tested artifact, environment, page size, commands and first failing boundary in the worker handoff. Keep credentials and raw runtime details in ignored build output. Record phone and 16 KB results only from a run on the matching environment.
