# Agent kickoff: starting development and autonomous end-to-end testing

Last updated: 2026-11-15. Copy the prompts below into a fresh agent session (Opus, GPT or similar). Each prompt is self-contained; the agent must still read the referenced files.

## How the pieces fit

| Track | Plan | Can start now | Blocked on |
| --- | --- | --- | --- |
| Native engine (M0-M3) | PLAN.md sections 4, 12; docs/HOST-SETUP.md | Yes: M0 device record, M1 port review and lock | M2 needs NDK/CMake/Qt installation; M3 needs M2 |
| Android UI (UI-0 to UI-6) | docs/UI-PLAN.md section 9 | Yes, with fixtures and the labelled `fakeEngine` flavor | Nothing |
| UI integration (UI-7, UI-8) | docs/UI-PLAN.md | No | M3 bridge and M4 storage contract |
| Tooling loop | docs/TOOLING.md, scripts/dev.sh | Working today for the POC app id | Must be generalized to the new app id in UI-0 |

Both tracks write to `docs/IMPLEMENTATION-LOG.md` (one dated entry per package) and commit in small units. Run the two tracks in separate sessions or separate worktrees; they touch different directories (`native/`, `sources/` versus `android/app/`).

## Prompt 1: UI track, first session (UI-0 and UI-1)

```text
You are implementing the Android UI for this repository. Read, in order: AGENTS.md, README.md,
PLAN.md sections 1-5, docs/ARCHITECTURE.md, docs/UI-PLAN.md (all of it), docs/TOOLING.md,
sources/toolchain-lock.json. Then read docs/IMPLEMENTATION-LOG.md to see what is already done.

Goal of this session: complete work packages UI-0 and UI-1 from docs/UI-PLAN.md section 9.

Constraints:
- Follow docs/UI-PLAN.md section 10 (Do / Do not) literally. Do not weaken auth, do not add a
  JavaScript bridge, do not persist torrent rows, do not describe the fakeEngine flavor as working.
- Keep Gradle 8.14.3, AGP 8.10.1 and JDK 17 from sources/toolchain-lock.json. Add Kotlin, Compose
  and the dependencies listed in UI-PLAN section 4 with exact versions in
  android/gradle/libs.versions.toml, then refresh android/gradle/verification-metadata.xml with
  ./gradlew --write-verification-metadata sha256 help and review the diff before committing.
- Replace the Java POC activity with the Kotlin/Compose app. Rename the application id to
  org.qbittorrent.android (debug suffix .debug) and update scripts/dev.py, sources/toolchain-lock.json
  and docs/TOOLING.md so `./scripts/dev.sh run`, `smoke` and `diagnose` target the new app. Keep the
  structured Logcat event tag mechanism; the smoke check must now assert the Engine screen renders
  state FAILED with reason "engine not packaged" in the default debug flavor.
- Verify every endpoint and JSON key against .deps/qbittorrent/src/webui/api/ before writing a
  model. If .deps/qbittorrent is missing, run `python3 scripts/fetch_upstream.py qbittorrent`.
- Capture API fixtures by building the pinned source as qbittorrent-nox on the Mac into an isolated
  temporary profile (never the owner's desktop qBittorrent). If that build is not feasible in this
  session, write fixtures from the serializer source and mark each fixture header
  "derived from source, not captured"; record this in the log.

Verification loop for every change, in this order, all from the repository root:
1. ./scripts/dev.sh doctor
2. (cd android && ./gradlew :app:testDebugUnitTest :app:lintDebug)
3. ./scripts/dev.sh run
4. ./scripts/dev.sh smoke
5. ./scripts/dev.sh diagnose and read build/tooling/diagnostics.json and screenshot.png
On any failure: read build/tooling/build.log or emulator.log, make one focused fix, repeat only the
failed step, then rerun the full loop before committing. Never wipe the emulator, change the AVD,
clear global logs, or reinstall other apps as recovery.

Finish by: appending a dated entry to docs/IMPLEMENTATION-LOG.md (commands run, versions, test
counts, what remains unverified), committing in small commits with messages naming the UI-PLAN
package, and reporting exactly which Done criteria from UI-PLAN section 9 are met and which are not.
Do not claim the app downloads anything.
```

## Prompt 2: UI track, continuing sessions (UI-2 to UI-6)

```text
Continue the Android UI implementation. Read AGENTS.md, docs/UI-PLAN.md and
docs/IMPLEMENTATION-LOG.md first; the log tells you which packages are done. Implement the next
incomplete package from UI-PLAN section 9 only (one package per session unless it is trivially
small). Use the same constraints and verification loop as the kickoff prompt in
docs/AGENT-KICKOFF.md Prompt 1. For UI-2, the NativeBridge Kotlin declarations must match
docs/NATIVE-BRIDGE.md if it exists; if it does not exist yet, declare the signature proposed in
UI-PLAN section 3.2 and record it in the log as a proposal awaiting the native track.
For UI-3 onward, extend scripts/dev.py smoke with one UI-automator assertion per new screen using
the fakeEngine flavor (build with -PqbtFlavor=fakeEngine) so every screen is exercised on the
emulator, while the default debug flavor keeps asserting FAILED(engine not packaged).
Stop after UI-6 and report; UI-7 and UI-8 need the native bridge.
```

## Prompt 3: Native track, first session (M0 and M1)

```text
You are implementing the native engine track. Read AGENTS.md, README.md, PLAN.md (all),
docs/ARCHITECTURE.md, docs/HOST-SETUP.md, docs/TOOLING.md, sources/upstreams.json and
docs/IMPLEMENTATION-LOG.md. Goal: complete PLAN.md M0 and M1.

Rules: read-only inspection of any connected phone; fetch the reference port with
`python3 scripts/fetch_upstream.py android-port-reference` and review its code before running any
of its scripts; do not run its build scripts or install its APKs; do not install NDK/Qt/CMake in this
session (that is M2 and needs the lock first); do not touch the desktop qBittorrent installation.

Deliverables: docs/TARGET-DEVICE.md, docs/PORT-REVIEW.md, docs/FEATURE-PARITY.md skeleton,
the native entries of sources/toolchain-lock.json (Qt, NDK, CMake, libtorrent, Boost, OpenSSL,
zlib, Python) with immutable commits or checksummed archives and licenses, and
docs/NATIVE-BRIDGE.md: the JNI contract the UI expects (start(configDir, dataDir, initialWebUiPassword),
requestStop(), state(), lastError(), plus the Logcat event schema), reconciled with
docs/UI-PLAN.md section 3.2. Append a dated entry to docs/IMPLEMENTATION-LOG.md and commit.
Do not claim any build or runtime result you did not execute.
```

## Prompt 4: Autonomous end-to-end test session (after M3 and UI-6)

```text
Run the end-to-end verification for the Android app with the real engine on the emulator.
Read AGENTS.md, PLAN.md section 5 (acceptance matrix), docs/UI-PLAN.md section 8,
docs/TOOLING.md and docs/IMPLEMENTATION-LOG.md.

Setup: ./scripts/dev.sh doctor, then ./scripts/dev.sh run with the default debug flavor (real
engine). Start a deterministic fixture on the Mac: build a small owned fixture torrent plus a local
web seed or peer using the fixture helper under scripts/ (create scripts/fixture_server.py if
absent: it must generate a random 2 MiB file, produce v1, v2 and hybrid .torrent files for it,
serve the file as an HTTP web seed on 127.0.0.1 and print the SHA-256). The emulator reaches the Mac
at 10.0.2.2.

Execute and record, one acceptance ID at a time: A01, A02, A03, A04 (magnet pointing at the fixture),
A05, A06, A07, A08, A11 (toggle emulator Wi-Fi/cellular with adb), A13 (export to a SAF tree on the
emulator and compare SHA-256 with adb shell sha256sum), A14 (rotate with adb shell settings and
recreate), A15 (probe the engine port from the Mac via adb forward and from the emulator's non-loopback
address; both must be refused without the key and the LAN one must be unreachable).
Drive the UI with adb shell uiautomator dump plus input tap/text, or extend scripts/dev.py with a
`e2e` command that encodes these steps; prefer the script so the run is repeatable.

For each ID write: APK SHA-256, engine version from the Engine screen, commands, expected, observed,
pass/fail, and the path of the redacted log excerpt under build/tooling/e2e/. Summarize in
docs/ACCEPTANCE-LOG.md (committed, redacted: no API key, no passkeys, no absolute Mac paths).
A failed step is reported as failed with evidence; do not retry with a different fixture or weaker
check to make it pass. Emulator results are emulator results; do not label them as phone evidence.
```

## What the agents must never do on their own

- Install to or inspect a physical phone beyond read-only `adb shell getprop` in M0.
- Wipe emulator data, delete the AVD, or change the AVD port.
- Download prebuilt native libraries or APKs from the community port.
- Modify `.deps/` checkouts; patches go to `native/patches/`.
- Commit anything under `build/`, `dist/`, `.deps/`, keystores, `local.properties`, runtime
  configs or captured downloads.
- Push to a branch other than the one they were started on, or force-push.
