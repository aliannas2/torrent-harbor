# Android qBittorrent customization plan

Last updated: 2026-11-15. Status: M0 development-target inventory and M1 source-baseline review complete; native builds/runtime remain pending. See [docs/TOOLING.md](docs/TOOLING.md) for the user-requested host/tooling experiment and its evidence.

## 1. Goal and boundaries

Build a customized Android application that downloads and seeds directly on the phone using the real qBittorrent application/session core and its libtorrent engine. The Android app must operate without the Mac or a remote server. Keep the app, Android integration, native patches, build scripts, and documentation in this repository.

The first usable release should provide local torrent/magnet input, file selection, progress, pause/resume, controlled background transfers, session recovery, and export of completed files. The complete personal release must also cover the feature-parity matrix below, existing compatible Python/Lua plugins, a preconfigured default search pack, and automatic public-tracker list updates. The first transfer APK is an intermediate milestone, not completion of this scope.

This plan authorizes no implementation, dependency installation, phone installation, or runtime configuration changes by itself. The subsequent owner request authorizes macOS tooling setup and an emulator test application. That isolated POC has no native engine and does not pass native build/runtime gates or the torrent acceptance matrix. The later native-track task completed the M0/M1 source review and lock, without installing/building native tools. No qBittorrent Android runtime is implemented. Desktop qBittorrent configuration remains outside this project.

### Product decisions

| Decision | Position | Status |
| --- | --- | --- |
| Download location | Android device itself | Confirmed by owner |
| Engine | Genuine qBittorrent core above libtorrent | Confirmed project requirement |
| Repository model | One repository; pinned dependencies in ignored `.deps/` | Established |
| First ABI | `arm64-v8a` | Selected M1 baseline |
| Initial interface | Native Kotlin/Compose screens over the loopback Web API, with the bundled WebUI in a WebView as an advanced escape hatch; see [docs/UI-PLAN.md](docs/UI-PLAN.md) | UI foundation exists; engine integration pending |
| First storage model | App-owned filesystem paths, then explicit export | Proposed; storage gate below |
| Distribution | Personal debug/sideload build first | Proposed; store publication is a separate decision |
| Development target / phone | Owner selected existing API-35 ARM64 AVD; 4 KB pages, 5.3 GiB free | M0 inventory in docs/TARGET-DEVICE.md; phone unknown |
| Theme and branding | Material 3 dynamic color placeholder; name/icon decided by owner | Deferred; UI plan ships a placeholder |
| Search implementation | On-device Python compatibility adapter and curated preinstalled provider pack | Required; feasibility in M1, delivery in M6 |
| Lua plugins | Preserve the pinned core plugin engine and supported hooks | Required compatibility track |
| Public tracker updates | Enabled by default for eligible public torrents; daily best-effort refresh | Required in M6 |

### Initial scope exclusions

Do not start by writing a replacement BitTorrent engine, shipping a remote-only controller, supporting every ABI/Android version, importing the Mac's settings/history/plugins, or promising unrestricted background seeding. Unrestricted desktop executable plugins, media playback, cloud control, and app-store publication are later product decisions. The native Compose interface is now planned in [docs/UI-PLAN.md](docs/UI-PLAN.md); it does not change engine, storage or lifecycle gates. Compatible existing Python/Lua plugins are in scope; universal desktop compatibility is not assumed.

## 2. Evidence and current baseline

| Item | Verified state | What it does not prove |
| --- | --- | --- |
| Repository | Private GitHub repository with source bootstrap and documentation | Android application functionality |
| qBittorrent source | `release-5.3.0`, commit `9213075dd5f7b352208361c6a84c1c115efc898e`; fetched and pin checked | Android portability or a successful native build |
| Source bootstrap | Repeat invocation recognizes the unchanged pinned source | Builds, transitive dependencies, or patch compatibility |
| Community Android port | Pinned source reviewed; five individual patch checks passed | No scripts/binaries/APKs executed; runtime claims unverified |
| Mac host | Apple Silicon; SDK 34/35; Homebrew JDK 21 executable verified | A complete Android toolchain |
| Missing host setup at inventory time | NDK and SDK CMake absent; CMake/Ninja not on PATH; system Java launcher unconfigured | Toolchain choices should still be made before installation |
| Development target | Existing API-35 ARM64 AVD inventoried at owner direction | Phone, 16 KB and OEM evidence remain pending |

Treat [sources/upstreams.json](sources/upstreams.json) as the source-pin record and [docs/HOST-SETUP.md](docs/HOST-SETUP.md) as refreshed host evidence and the macOS setup/testing runbook. Inventory was rechecked during this planning review; refresh again before installation.

### Source-verified dependency constraints

The pinned qBittorrent [INSTALL](https://github.com/qbittorrent/qBittorrent/blob/9213075dd5f7b352208361c6a84c1c115efc898e/INSTALL) and [CMakeLists.txt](https://github.com/qbittorrent/qBittorrent/blob/9213075dd5f7b352208361c6a84c1c115efc898e/CMakeLists.txt) were inspected locally. INSTALL lists these supported ranges/minimums:

| Component | Constraint in this source baseline | Planned action |
| --- | --- | --- |
| libtorrent-rasterbar | 1.2.19–1.2.x or 2.0.10–2.0.x | Start by evaluating the 2.0 series for v2 torrent support; pin an exact revision |
| Qt | 6.6.0–6.x | Select compatible source, host tools and Android runtime together |
| Boost | At least 1.76 | Pin source and build options |
| OpenSSL | At least 3.0.2 | Pin a maintained compatible revision and Android CA strategy |
| zlib | At least 1.2.11 | Record exact provenance and link strategy |
| CMake | At least 3.16 | Select a version compatible with Qt, NDK and build scripts |
| Python | At least 3.13.0, optional search runtime | Not needed for the first Android transfer milestone |

These are source constraints, not a final build matrix. Do not substitute requirements from current upstream `master` for the pinned release. Reconcile INSTALL, CMake checks, and actual configure output if they differ. Add all selected toolchains and transitive native dependencies to a versioned lock record before claiming repeatable builds.

## 3. Architecture and repository ownership

```mermaid
flowchart TD
    Shell[Android shell, notification and intents] --> Service[Foreground service and engine lifecycle]
    Shell --> Native[Native Compose screens]
    Shell --> Web[Engine WebUI in WebView, advanced only]
    Native -->|Authenticated loopback API| Core
    Service --> Bridge[Small JNI lifecycle bridge]
    Bridge --> Core[qBittorrent core with Qt runtime]
    Web -->|Authenticated loopback API| Core
    Core --> LT[libtorrent]
    LT --> Network[Peers, DHT, PeX and trackers]
    Core --> State[Private configuration and resume state]
    Core --> Files[App-owned transfer storage]
    Files --> Export[Explicit completed-file export]
```

The Android shell owns Android lifecycle, permissions, notifications, intents, and document access. qBittorrent owns torrents, resume data, file priorities, tracker state, limits, categories, and its Web API. Keep settings authoritative in the engine where applicable; avoid a second torrent database that can diverge from it.

Start with a narrow JNI interface: initialize, start, obtain readiness/error state, request graceful shutdown. Use qBittorrent's API for routine transfer operations. Decide in the native feasibility phase whether a dedicated `:engine` service process offers sufficient crash/lifecycle isolation to justify IPC and packaging complexity. Do not assume a Qt application instance can be destroyed and restarted repeatedly in the same process without proof.

The control API binds to loopback only. The BitTorrent peer listener has a separate networking role and needs deliberate Wi-Fi/cellular/VPN behavior. Do not confuse a loopback control API with restricting all torrent traffic to loopback.

### Intended layout as implementation grows

| Path | Ownership |
| --- | --- |
| `android/` | Gradle wrapper, application module, service, WebView, storage and intent adapters |
| `native/` | Native build wrappers, JNI bridge and integration configuration |
| `native/patches/` | Minimal ordered patches with upstream revision, origin, license and rationale |
| `sources/` | Immutable upstream pins and eventually the complete toolchain/dependency matrix |
| `scripts/` | Bootstrap, doctor, build/package helpers and verification entry points |
| `docs/` | Architecture decisions, build guide, port review and operating limitations |
| `tests/` | Focused API, lifecycle, input-validation and integration fixtures once code exists |
| `.deps/` | Ignored, untouched dependency checkouts |
| `build/` | Ignored patched worktrees, intermediate libraries and logs |
| `dist/` | Ignored APKs, checksums and local release evidence |

A separate dependency checkout does not create a separately owned product repository. No submodules are required. Reconsider a repository split only when the native integration or UI becomes independently released, independently owned, or reused by another product. Record a concrete reason before splitting.

## 4. Milestones and execution order

Phases are sequential at their exit gates. UI work packages UI-0 to UI-6 in [docs/UI-PLAN.md](docs/UI-PLAN.md) can proceed with fixtures and a labelled fake-engine flavor before M3, and documentation can proceed independently after the native boundary is understood, but APK usability depends on native feasibility and storage/lifecycle correctness. Each phase ends with a small reviewable commit and a record of commands, versions, results, and unresolved failures.

### M0 — Confirm target and inventory

Dependencies: none. Status: complete for the owner-selected AVD development target (2026-11-15); phone inventory remains a later gate. See [docs/TARGET-DEVICE.md](docs/TARGET-DEVICE.md).

1. Record the intended phone's model, Android/API version, ABI, page size, free space, and relevant OEM battery behavior. Use read-only inspection; do not infer this project's target from another personal project.
2. Confirm whether the first device can be tested locally and how to collect redacted logs. Identify an emulator alternative for early checks, while retaining a real-phone gate.
3. Refresh host inventory with `python3 scripts/doctor.py`; select the existing JDK explicitly if appropriate. Check Docker daemon availability only if choosing a container build path.
4. Define the personal distribution channel, intended minimum OS, and desired behavior when background execution is limited. Keep these as recorded decisions rather than implicit manifest defaults.
5. Set practical resource limits for the prototype: active torrents, disk reserve, network default, and session recovery behavior. Values remain proposed until measured/confirmed.

Deliverables: `docs/TARGET-DEVICE.md`, refreshed host notes and initial compatibility matrix. Do not commit device serials, accounts, IP histories, or private logs.

Exit gate: a named target configuration and a feasible validation route exist. Missing device access does not block source review, but blocks claims about phone behavior.

### M1 — Review Android port options and choose a baseline

Dependencies: M0 product constraints; source review can start without a connected phone. Status: source review, ARM64 baseline selection and build strategy complete (2026-11-15), see [docs/PORT-REVIEW.md](docs/PORT-REVIEW.md). Native configure/build compatibility remains unverified until M2; no implementation patches imported.

1. Fetch the pinned official source using the existing bootstrap. Optionally fetch `android-port-reference` for review; do not execute its workflows/build scripts before inspection.
2. Review the community port's JNI bridge, qBittorrent patch series, Qt changes, build scripts, binary artifacts, signing configuration, CA handling, storage defaults, service lifecycle and network bindings.
3. Compare its 5.3.0 changes to the exact official source. Identify fixes essential to Android separately from optional interface changes and historical workarounds.
4. Evaluate source compatibility and maintenance cost. Prefer a small reviewed patch series over importing every version variant, prebuilt `.so`, or framework modification.
5. Record accepted/rejected approaches in `docs/PORT-REVIEW.md`. If the reference cannot be built or reviewed adequately, keep it reference-only and specify the missing bridge work.
6. Complete the lock record: exact Git commits/archive checksums; Qt host and target versions; libtorrent/Boost/OpenSSL/zlib; NDK revision; Android compile/target/min SDK; Gradle/AGP/Kotlin; JDK; CMake/Ninja; build flags; license provenance.
7. Decide initial qBittorrent options from its real build system: `GUI=OFF`, `WEBUI=ON`, `PLUGINS=ON` are candidates. Preserve the vendored Lua/LuaBridge provenance. Review stacktrace support; a temporary plugin-disabled core prototype must not be labeled the complete release.
8. Perform the Python search integration design and Lua/WebUI API gap review now. Identify Android process-execution assumptions before locking Qt/Python/NDK; defer full provider rollout until M6, not this feasibility work.

Deliverables: port review, baseline decision, dependency/toolchain lock and patch inventory. Readiness claims in upstream READMEs remain attributed claims until reproduced.

Exit gate: one ARM64 source-based baseline has compatible versions and a build strategy. If the engine must move from 5.3.0, document why, change the pin explicitly, and re-evaluate patches and supported APIs.

### M2 — Prepare reproducible native build inputs

Dependencies: M1 baseline decision.

1. Install only the selected missing host tools/SDK components as part of an implementation task; document size and commands. Choose either a documented macOS path or a pinned Linux container path first.
2. Extend source bootstrap to support the selected dependency pins/checksums and required recursive submodules. Fail closed on a dirty checkout, wrong origin, wrong commit, failed checksum or missing submodule.
3. Build from ignored clean worktrees. Keep `.deps/` unmodified; apply an ordered patch series with no rejects and no silent fallback to a moving branch.
4. Build native dependencies with a consistent target ABI/API, C++ ABI, shared/static strategy and `libc++_shared` handling. Ensure host Qt tools are not confused with Android target libraries.
5. Separate source download, configure/build, and packaging commands so each can be retried and diagnosed. Cache by lock digest, ABI and build type; never let stale libraries satisfy a changed baseline.
6. Save configure output and library dependency inspection. Check symbols, runtime libraries, TLS plugins, resources/translations, dynamic library search paths, and absence of host-linked libraries.

Deliverables: source/patch verification, documented native build command and complete library inventory with source provenance.

Exit gate: one clean ARM64 native build succeeds from pinned inputs. Success at this gate proves compilation, not Android startup or transfers.

### M3 — Start and stop the genuine core on Android

Dependencies: M2.

1. Create the minimal Android Gradle project and checked-in wrapper; use one debug application ID unrelated to another app's signing identity.
2. Package required native libraries and resources only. Initialize JNI/Qt with valid JavaVM/class-loader handling, writable private paths, correct CA setup and explicit configuration location.
3. Run initialization off the UI thread. Design readiness as an API/version/health response with a bounded timeout and meaningful error reporting, rather than a fixed sleep.
4. Implement engine states: `STOPPED`, `STARTING`, `RUNNING`, `STOPPING`, `FAILED`. Enforce a single owner and prevent concurrent starts or duplicate sessions.
5. Begin/stop through a foreground service with notification controls. Verify repeated launch, UI recreation, app backgrounding and engine shutdown. Specify whether a stopped engine needs a fresh service process.
6. Handle cross-library exceptions and malformed input without native aborts. Review thread affinity and JNI reference lifetime rather than relying on broad exception suppression.
7. Check 4 KB and 16 KB environments, ELF/ZIP alignment, native library packaging and linker/TLS initialization. Android's 16 KB guidance requires rebuilding affected native components; inspect every packaged dependency, not just the JNI library. [Android page-size guidance](https://developer.android.com/guide/practices/page-sizes).

Deliverables: debug APK, native/API version evidence, startup/shutdown logs, minimal lifecycle results and failure diagnostics.

Exit gate: the real qBittorrent core starts and shuts down on Android; its reported version matches the locked source. No Mac/server dependency. No transfer capability claimed yet.

### M4 — Resolve foreground execution, networking and storage

Dependencies: M3; design decisions can begin in M0/M1.

1. Choose a foreground-service type appropriate to the actual use case and target SDK, with required permissions and a user-visible notification. A manifest declaration alone does not establish that the use case qualifies. [Android service types](https://developer.android.com/develop/background-work/services/fgs/service-types).
2. Account for Android 15+ target restrictions: background `dataSync` foreground services share a six-hour budget per 24-hour period. Implement timeout handling, save session state, stop cleanly and expose a resumable state. Do not assume another service type, lower target SDK, battery exemption or restart loop grants indefinite transfers. [Android foreground-service timeouts](https://developer.android.com/develop/background-work/services/fgs/timeout).
3. Test screen-off/Doze/OEM behavior on the intended phone. Define supported long-transfer/seeding behavior and its limits before release. Defer boot auto-start until platform restrictions and owner preference are resolved.
4. Establish a single network policy: initially propose Wi-Fi-only with cellular as explicit opt-in; handle loss, switching and return. Document VPN interface changes and binding behavior. Do not claim a VPN kill switch without proving it.
5. Place engine configuration, resume files and credentials in private storage. Use app-owned filesystem paths for first transfers; treat external app-specific storage availability separately from internal storage.
6. Import `.torrent` files through a document picker and copy them into controlled staging before parsing. Apply size limits and handle expired/revoked permissions.
7. Export completed data using Android-supported document/media APIs. SAF returns URIs managed by document providers; do not convert them into guessed filesystem paths or assume arbitrary providers support libtorrent random-access I/O. [Android documents and shared-storage guide](https://developer.android.com/training/data-storage/shared/documents-files).
8. Defer direct downloads into arbitrary SAF trees unless an appropriate storage backend/bridge is proven. Define staging-space needs, export cancellation, conflict handling, multi-file layout and whether an exported copy remains available for seeding.
9. Explain that app-owned content can be lost on uninstall, while exported files have their own lifecycle. On low storage or a missing volume, pause/error safely and retain recoverable state.

Deliverables: lifecycle/timeout decision, permission and network matrix, storage/export contract and device evidence.

Exit gate: controlled background behavior and a documented, tested path for accessing completed files. Long-running service limitations are visible and handled without restart loops or corruption.

### M5 — First usable torrent application

Dependencies: M3 and M4.

1. Ship the native Compose screens from docs/UI-PLAN.md for the Core flows. The engine's own WebUI is compiled into the core (`src/webui/www/webui.qrc`) and reachable only through the Advanced WebView screen; verify its assets match the engine API and need no CDN.
2. Restrict WebView navigation to the intended local UI. Open external descriptions in an external browser; avoid exposing broad JavaScript-to-native bridges. Handle downloads and file chooser callbacks deliberately.
3. Add random per-install engine credentials and authenticated loopback sessions. Preserve host-header/origin/CSRF protections, refuse invalid origins and block unintended LAN access to the control API.
4. Support magnet intents and explicit `.torrent` import with a confirmation screen: destination, files/priorities, total size when known, and network policy. Do not silently start downloads from an external intent.
5. Expose transfer progress, metadata retrieval, seed/peer counts, errors, pause/resume, removal, recheck, file priorities and engine start/stop. Distinguish removing a task from deleting its data.
6. Refresh state after rotation, WebView recreation and engine restart. Prevent stale UI state from presenting a stopped engine as active.
7. Complete a small owned/freely distributable fixture transfer. Verify final SHA-256 and session restoration across a controlled stop/restart. Test v1, v2 and hybrid formats if the chosen baseline claims all three.

Deliverables: first usable debug APK, API smoke tests, input-validation tests and checksum-verified transfer evidence.

Exit gate: add → receive metadata → select files → download → verify checksum → pause/resume/restart → access/export file works entirely on Android.

### M6 — Deliver desktop feature coverage, plugins and automatic trackers

Dependencies: M5 for integration; plugin feasibility and dependency selection start in M1. These are requested release requirements, not an optional backlog. Implement the feature matrix in section 9 and plugin/tracker contracts in sections 10–11.

1. Expose the existing engine settings and APIs through native screens (UI-9 in docs/UI-PLAN.md) with the Advanced WebView as fallback; fill specific API/UI gaps with small reviewed core extensions. Audit every feature against the pinned source, not the current desktop website.
2. Complete categories/tags, queues, schedules, share limits, RSS rules, torrent creation and advanced network/storage controls. Keep one authoritative engine state.
3. Package the on-device Python runtime, upstream search protocol adapter and reviewed default provider pack. Add install/remove/enable/disable/version/status controls for supported existing plugins.
4. Preserve Lua plugin installation, event hooks and invocation where Android-compatible. Add an authenticated control surface if the pinned Web API lacks one; never expose unrestricted native execution through the WebView.
5. Enable automatic tracker-list maintenance by default, with provenance, conservative public-only application and visible last-success/error state.
6. Run feature and provider tests with deterministic fixtures, then separately record live provider interoperability. Provider outages must not stop torrents or the rest of search.

Deliverables: completed feature ledger, plugin manifest and compatibility report, default-pack inventory, tracker updater evidence and phone-oriented settings documentation.

Exit gate: every required row is passed or explicitly recorded as a release-blocking gap. M5 alone does not meet the requested product scope. Any scope reduction requires a recorded owner decision.

### M7 — Harden, package and maintain

Dependencies: M5 and the required M6 feature set; packaging preparation can start earlier.

1. Test clean install, same-signature upgrade and configuration/resume migration. Back up state before migrations and make incompatible downgrades explicit.
2. Keep release signing keys/passwords outside Git. Debug signing is separate from release signing; changing signing identity generally prevents an in-place update. Do not inherit a reference project's fixed key or password.
3. Produce artifact checksums, dependency/license inventory, lock digest, source/patch references and build instructions. Distinguish a repeatable build procedure from proven byte-for-byte reproducibility.
4. Add focused CI for source/patch integrity, Kotlin/native checks, API/input tests and package inspection. Enable the expensive native-build job after the manual baseline works; keep device evidence distinct from CI success.
5. Document how to obtain corresponding source and notices for distributed GPL components. Review Qt modules and all reused code licenses at the actual selected revisions; do not infer obligations from a repository name.
6. Maintain one supported baseline initially. Upgrade one dependency boundary at a time, reapply/review patches, repeat native load, TLS, transfer, storage and lifecycle gates, and retain a known-good APK/source reference.
7. Prepare a limitations page: tested devices/OS, background budget behavior, storage/export limits, battery expectations and unsupported features. Review current distribution requirements if public publication is later requested.

Deliverables: installable personal release candidate, documented build/update process, license notices, compatibility evidence and release checklist.

Exit gate: the intended phone passes the acceptance matrix, state survives an upgrade, and a second clean build follows the documented procedure.

## 5. Acceptance matrix

Record actual observations with APK/source hash, device OS/ABI/page size, toolchain lock digest, steps, expected result, observed result and redacted logs. An unchecked row is pending, not passed.

| ID | Scenario | Pass condition | Required environment |
| --- | --- | --- | --- |
| A01 | Engine identity | API reports expected qBittorrent version/build | Android |
| A02 | Cold start/stop and repeat | Bounded readiness; no duplicate engine, native abort or stale running state | Emulator then phone |
| A03 | Small file transfer | Final checksum matches the fixture | Phone; controlled fixture |
| A04 | Magnet and metadata | Valid magnet accepted; pending metadata/errors visible | Android with reachable fixture peers |
| A05 | Format coverage | v1/v2/hybrid work for every claimed supported format | Android |
| A06 | Multi-file priorities | Deselected files and priorities behave as documented | Android |
| A07 | Pause/restart/recheck | Resume data restored; verified pieces preserved and recheck completes | Phone |
| A08 | Invalid input | Malformed magnet, corrupt/oversize torrent and unsupported URL produce recoverable errors | Android |
| A09 | Screen off/background | Intended policy maintained; limits and OEM interruption recorded | Phone |
| A10 | Service timeout | Timeout saves state and stops without crash/restart loop; manual resume works | Applicable Android target/API |
| A11 | Wi-Fi/cellular changes | Transfer behavior matches effective network policy | Phone |
| A12 | Storage exhaustion/loss | Safe pause/error; no silent deletion or corrupt final result | Controlled test storage |
| A13 | Export and revocation | Completed multi-file export works; cancellation/revoked access recover safely | Phone and document provider |
| A14 | UI recreation | Engine state survives activity rotation/background/recreation appropriately | Android |
| A15 | Control API isolation | Loopback login works; LAN/invalid-origin access denied; no fixed credential | Phone plus independent network probe |
| A16 | TLS | Valid HTTPS works; invalid certificates fail with useful errors | Controlled HTTPS tracker/web seed fixture |
| A17 | Private torrent | Public additions/DHT/PeX follow private semantics, including metadata transition | Controlled private torrent |
| A18 | Tracker refresh | Valid updates apply; invalid/empty responses retain last known good state | Local fixture server |
| A19 | 16 KB load/package | All native libs and APK packaging verified; actual load succeeds | 16 KB environment |
| A20 | Upgrade/restore | Same-key upgrade preserves compatible settings and session state | Phone |
| A21 | Resource use | Record peak/idle memory, CPU, battery, thermal state and disk; agree limits from measurements | Intended phone |
| A22 | Default Python search pack | Fresh install has enabled compatible providers; local runtime returns results; no auto-download; outage/cancel/timeout handled | Emulator then phone |
| A23 | Plugin lifecycle | Import, enable/disable, upgrade/rollback and removal preserve user choices and reject incompatible versions | Android |
| A24 | Lua compatibility | Reviewed event and invocable plugins work; timeout/error and unsupported desktop execution fail safely | Android |
| A25 | RSS automation | Fixture feed/filter preview, deduplication, explicit rule enablement, restart and network policy pass | Android |
| A26 | Feature parity | Every required section 9 row has source/API mapping and phone evidence | Phone |
| A27 | Scheduled tracker refresh | Stale startup, offline retry, atomic cache, user edits and public/private/pending metadata transitions pass | Android plus fixture server |
| A28 | Plugin containment | Hung/crashed Python worker leaves transfers running; credentials/data access boundary documented and tested | Android |
| A29 | Local independence | Installed app searches and downloads with Mac disconnected, using Internet only for providers/peers | Phone |

Use a local web seed or controlled peer as the deterministic transfer fixture; use public DHT/trackers only for separate interoperability checks. Public Internet failures must not make the core transfer test ambiguous. Never use a successful menu launch, APK compilation, HTTP 200 alone, or emulator-only success as proof of real-phone downloading.

## 6. Failure handling and rollback

| Failure | Required response |
| --- | --- |
| Dependency pin/checksum mismatch | Stop bootstrap/build; preserve existing checkout; fix provenance before retry |
| Patch rejects or ABI mismatch | Fail the build; do not silently omit patches or load stale libraries |
| Engine readiness failure | Surface a bounded diagnostic; stop failed service; allow an explicit retry |
| Native crash | Save redacted crash evidence and version matrix; reproduce before adding broad workarounds |
| Service budget or OEM stop | Persist session where possible; show resumable state; no invisible restart loop |
| Low space/export failure | Preserve recoverable source data and state; let the user retry/change destination |
| Tracker/search outage | Keep last known good settings; disable/retry provider independently of transfers |
| Bad upgrade | Restore compatible state backup or reinstall known-good same-signature build; do not assume downgrade compatibility |

Keep commit-sized changes so native, lifecycle, UI and provider regressions can be bisected. Do not reset user data or remove downloaded files as an automatic repair step. Reserve schema/version markers for persistent state migrations and test recovery before shipping them.

## 7. Implementation backlog and completion tracking

P01–P03 source/planning artifacts are complete for the owner-selected AVD target. P04 onward remain pending. Repository setup, source review and the separate tooling POC do not complete a native runtime milestone.

| ID | Work package | Depends on | Completion artifact |
| --- | --- | --- | --- |
| P01 | Development target and product constraints | — | Done for owner-selected AVD: docs/TARGET-DEVICE.md; phone gate open |
| P02 | Community port and license review | P01 scope | Done: docs/PORT-REVIEW.md; proposed patch dispositions, none imported |
| P03 | Native source baseline lock | P02 | Done: sources/toolchain-lock.json and port build strategy; build unverified |
| P04 | Host preparation and dependency bootstrap | P03 | Doctor output and verified sources |
| P05 | Source-based native ARM64 build | P04 | Library inventory, configure/build logs |
| P06 | Minimal Gradle app and JNI lifecycle bridge | P05 | Debug APK with real core startup |
| P07 | Foreground-service/type/timeout strategy | P01, P06 | Device lifecycle evidence |
| P08 | Filesystem staging, input import and export | P06 | Storage contract and fixture tests |
| P09 | Native UI (UI-0 to UI-7 in docs/UI-PLAN.md), loopback API client and Advanced WebView isolation | P06 for integration; UI-0 to UI-6 earlier with fixtures | Local authenticated native interface; A14/A15 |
| P10 | First checksum-verified end-to-end transfer | P07–P09 | A01–A08 and export evidence |
| P11 | Network, private-torrent and TLS verification | P10 | Relevant acceptance results |
| P12 | Required feature parity including RSS and creation | P10 | Section 9 feature ledger and A25–A26 |
| P13 | Default automatic public tracker management | P11 | Section 11 and A17–A18/A27 |
| P14 | Python/Lua compatibility and default plugin pack | P02/P03 design, P10 integration | Section 10 and A22–A24/A28–A29 |
| P15 | Upgrade, resource and 16 KB qualification | P10, P12–P14 | Phone compatibility report |
| P16 | CI, release signing and source/notices | P15 | Personal release candidate and build guide |

Record phase completion under an implementation log with links to commits and evidence; update this table only after the corresponding exit gate passes. Prefer M0 → M1 → M2 → M3 first. If the native port fails, resolve feasibility before investing in a complete UI or provider ecosystem.

## 8. Next implementation task

**M0/M1 source planning is recorded** in docs/TARGET-DEVICE.md and docs/PORT-REVIEW.md, with immutable native inputs in sources/toolchain-lock.json and the JNI contract in docs/NATIVE-BRIDGE.md. M2 covers installation of selected missing tools under the owner’s [standing tooling authorization](AGENTS.md#autonomous-tool-installation), verified source/patch preparation and the first native build. No native tool installation or build occurred in M0/M1. Do not skip M2/M3 gates or claim phone/16 KB compatibility from the existing AVD.

## 9. Feature-parity target

“Native” means the real C++ qBittorrent/Qt/libtorrent core runs inside the Android application, without root, Termux, a Mac service or a remote download server. The interface is native Compose over the loopback Web API, with the engine's WebUI embedded only as an advanced fallback; neither makes transfers remote.

Native engine behavior in all rows below remains unimplemented/unverified. `Core` is required for M5; `Full` is required for the complete personal release; `Conditional` needs additional platform support and must remain visibly unavailable until proven. Create `docs/FEATURE-PARITY.md` in M1 with each row mapped to the pinned API/source, Android adaptation, test ID and result.

| Feature family | Target behavior and Android adaptation | Gate |
| --- | --- | --- |
| Input and transfer | Magnets, torrent files and HTTPS torrent URLs; v1/v2/hybrid; metadata state; pause/resume/stop/remove; recheck and restart recovery | Core |
| Contents | Multi-file selection and priority; progress/availability; rename/move within supported storage; sequential and first/last piece options where supported | Core selection; Full advanced controls |
| Organization | Categories, tags, filters, sorting, bulk actions, auto-management and category paths | Full |
| Queues and limits | Download/seed queues, active limits, per-torrent/global speeds, alternative speed schedule, ratio/seed-time/inactive limits | Full |
| Peer/network controls | TCP/uTP, IPv4/IPv6, DHT, PeX, local discovery, encryption, connections/ports, peer status, bans and IP filtering | Full, subject to network reachability |
| Trackers and web seeds | UDP/HTTP/HTTPS announce, original tiers/passkeys, status/edit/reannounce, authenticated private trackers, web seeds, automatic public-list refresh | Core interoperability; Full management |
| Privacy/network policy | Wi-Fi/cellular policy, interface/IP binding, SOCKS/HTTP proxy where core-supported, proxy scope, VPN-change behavior | Full; no unverified kill-switch claim |
| RSS | Feed/folder management, item preview, refresh, download filters/rules, categories and duplicate prevention; background runs respect Android limits | Full |
| Search | Multi-provider search, categories, result sorting/filtering, details and explicit add confirmation; installed plugin manager | Full |
| Lua plugins | Compatible existing plugins, event hooks and explicit invocation with Android capability checks | Full compatibility surface; desktop-only hooks Conditional |
| Creation/sharing | Create v1/v2/hybrid torrents where baseline supports them; private flag, trackers/web seeds, piece settings; export torrent and copy magnet | Full; stage provider documents to real filesystem first |
| Files and automation | Completed export, save/incomplete paths, app-owned watched directory, logs/statistics, notifications and settings/session migration | Full |
| Port mapping | UPnP/NAT-PMP controls and observed mapping status | Full controls; success depends on router/CGNAT |
| Desktop-specific actions | Arbitrary shell commands, system shutdown/suspend, arbitrary filesystem watches, third-party desktop binaries | Conditional; Android notification/share actions can replace selected workflows |
| Extra networking/UI | I2P router integration, WebTorrent transports, alternative WebUI packages, LAN remote control | Conditional; no bundled router or default LAN endpoint |

Test schedules across midnight/time-zone changes, ratio stopping after restart, RSS duplicate suppression, torrent creation followed by re-import/checksum transfer, rename/move failure recovery and proxy DNS scope. File preview may hand off completed files to an Android viewer; it is not a guarantee of streaming playback or content quality.

## 10. Existing plugins and the default pack

### Compatibility surfaces and early risks

The pinned source has Python `nova3` search plugins and a separate Lua engine enabled by CMake `PLUGINS`. `src/base/search/searchhandler.cpp` launches Python through `QProcess`; `searchpluginmanager.cpp` also uses process execution for management. Android support needs an adapter for search, listing, installation, updates and torrent-result retrieval, not just a Python library copied into the APK. The official [Python Android guide](https://docs.python.org/3/using/android.html) describes embedding Python within an app and platform restrictions.

Preferred design: pin/build an Android CPython runtime meeting the baseline's Python >=3.13 constraint; keep the upstream `nova3` module contract and result format, and route execution through a dedicated Android service process with bounded IPC. Preserve compatible `.py` engines with minimal changes. Do not require a separate Python app or execute extracted desktop binaries. Prototype cancellation, imports, HTTPS CA validation, proxy handling, non-ASCII output and result downloading before promising compatibility. Any native Python extension needs an ARM64 Android build and license/pin entry.

A separate process under the same Android UID provides crash isolation, not a security sandbox. Evaluate an isolated-UID worker plus narrow network/data mediation in M1; document feasibility and performance. If that cannot support the provider API, limit automatic installation to reviewed code and clearly disclose trusted-code execution for manual imports. Never claim that Python restricted builtins alone contain arbitrary code. Keep engine credentials, resume data and download paths out of worker messages. Worker failure must not kill the transfer service.

The Lua engine has existing timeout checks and selected library exposure, but also functions such as `qbt.exec`; audit all exposed operations. Retain upstream limits, reject desktop-only commands with useful errors, and support Android equivalents only through explicit narrow adapters. A Python search plugin is not a Lua plugin. Track compatibility independently.

### Preinstalled pack policy

The desired default is **most of a named, reviewed common-provider shortlist already installed**, with all eligible no-account providers enabled for user-initiated search. Do not claim “most plugins” across an unbounded community ecosystem. The [community catalog](https://github.com/qbittorrent/search-plugins/wiki/Unofficial-search-plugins) is a discovery source, not proof of Android compatibility or a popularity ranking; it includes broken/unsupported entries.

During M1, enumerate the bundled upstream search engines plus maintained candidates from that catalog into `sources/plugins.json`. Each entry must contain ID/type, source repository, immutable commit/file hash, license/notice, upstream version, Python/Lua/core requirements, dependencies, domains, credential requirements, default state, review result and Android test result. Record shortlist size, compatible count and preinstalled count. Target all passing no-account candidates; if fewer than a majority of the agreed shortlist pass, record a release gap rather than silently shrinking the denominator.

| Candidate group | Planned default | Qualification |
| --- | --- | --- |
| Upstream-distributed `nova3` engines at the selected search-plugin commit | Preinstalled; no-account engines enabled after passing tests | Enumerate exact names/revisions in M1; no moving-branch downloads at first launch |
| Maintained public community providers | Preinstall the passing common-provider shortlist | Review maintenance, license, dependencies and reproducible result parsing; live checks separate from fixture tests |
| Academic Torrents provider listed in the catalog | Candidate for included dataset search | Pin and verify before enabling; catalog listing alone is insufficient |
| Jackett search adapter | Preinstalled if compatible, disabled with “needs configuration” status | Requires user-supplied service URL/API key; no bundled or assumed Jackett server |
| Account/private indexer plugins | Installable; disabled until configured | Credentials supplied by owner; respect provider authentication and private-torrent semantics |
| Lua automation plugins | Preinstall useful reviewed compatible candidates found in M1 | Do not enable destructive automation or pretend a common default Lua pack has been established |
| Plugins needing desktop executables/browser automation or unported native modules | Clearly unsupported until ported | Never silently fall back to Mac execution |

[Jackett's integration documentation](https://github.com/qbittorrent/search-plugins/wiki/How-to-configure-Jackett-plugin) describes a separate service and API key. It is optional discovery integration; the default local app must search through direct providers and transfer without it. Supporting a Jackett adapter does not mean embedding its indexer server or requiring remote torrent execution.

### Installation, updates and acceptance

Support local `.py`/Lua imports through SAF, and explicit HTTPS-source imports where supported. Show compatibility and trusted-code status before enabling. Keep provider config separate from code; never embed account credentials. Search does not contact providers until requested, and never automatically adds results.

Ship the initial pack as versioned assets with offline installation. Preserve user-disabled and removed plugins across app upgrades. Initially update code through reviewed, same-signature app releases; manual third-party updates remain explicit. If independent automatic plugin updates are later added, require a signed catalog with file hashes, staged checks, compatible versions and rollback. Tracker-data refresh is separate from executable-code updates. Adapt the upstream moving-branch updater so it cannot bypass this policy.

Qualification per default plugin: fresh install, categories, normal/empty/Unicode queries, result mapping, magnet/torrent retrieval, invalid TLS, rate limiting, timeout/cancel, malformed results, offline behavior and upgrade preserving preferences. Use parser fixtures for stable regression and timestamped live queries for interoperability. No claim of guaranteed future availability or total compatibility with all existing plugins.

## 11. Automatic tracker maintenance

Two separate behaviors are required: the core's normal announce/reannounce scheduling, and automatic refresh of supplemental public tracker addresses. Do not repeatedly force announces when a list updates.

The pinned core already exposes `add_trackers_from_url_enabled`, `add_trackers_url` and `add_trackers_url_list` in `src/webui/api/appcontroller.cpp`, backed by `SessionImpl::updateTrackersFromURL()`. Reuse this path where possible; first review its scheduler, validation/cache behavior, existing-torrent behavior and magnet metadata handling. The current source also adds supplemental trackers while fetching magnet metadata; the stricter private/pending policy below therefore requires an audited guard, not merely switching on a preference.

### Defaults and scheduling

- Enable managed public-list updates by default with a visible disable switch and per-torrent opt-out. Proposed initial source: the compact `trackers_best.txt` from [ngosang/trackerslist](https://github.com/ngosang/trackerslist), whose maintainer publishes daily updates. Review its license, pin an initial bundled snapshot/notice and fetch subsequent data over HTTPS. Do not bundle the whole list of special-network transports.
- Target a 24-hour interval with jitter and Wi-Fi/unmetered connectivity by default; check freshness on engine start and provide “Refresh now.” Android scheduling is best effort, not an exact daily alarm. If using WorkManager, it fetches/stages data only and must not start a torrent service just to refresh a list.
- Keep a single updater owner: prefer the existing core updater while running; add a thin Android scheduling adapter only for gaps. Deduplicate in-flight requests. Record attempt/success times, source URL, response hash/ETag, valid count, next eligibility and errors.
- No-network, Doze, force-stop or disabled background work can defer refresh. Catch up on next allowed launch; never promise updates while force-stopped. Transfers can continue using the last valid list.

### Validation and application contract

1. Fetch with verified TLS, bounded redirects/timeout and conditional HTTP requests. Proposed limits: 256 KiB response, 256 parsed entries, 20 supplemental trackers per torrent. Tune only after measurements.
2. Accept valid `udp`, `http`, `https` tracker URLs supported by the baseline. Reject malformed ports/hosts, embedded credentials, control characters, HTML/error bodies and unsupported schemes. Preserve path/query case and tokens; deduplicate without stripping passkeys. Automatically fetched lists must exclude loopback/private/link-local targets, including DNS resolution checks; explicit user LAN trackers remain a separate supported setting.
3. Parse into a temporary snapshot and commit atomically only after validation. An empty/invalid response never wipes the cache. Back off failed retries, expose errors and keep the last known good snapshot across restarts.
4. Apply additions only after metadata confirms a public torrent. For pending magnets, use their original trackers and the explicitly configured discovery policy; never inject the supplemental public list before private status is known. Private torrents retain original trackers/passkeys and core private DHT/PeX behavior, and never receive managed public additions.
5. Record which trackers were added by this feature per torrent. Refresh may remove/replace only its own managed entries; preserve original/user-added trackers, tiers and per-torrent exclusions. Persist provenance with session state, serialize changes against manual edits, and reconcile safely after restart. Existing eligible public torrents and newly added eligible public torrents both receive updates.
6. Disabling refresh stops future fetches; expose a separate “remove managed additions” action. Never delete original trackers on disable. Redact tracker passkeys and private URLs from logs and diagnostics.

Tests must cover valid/duplicate/oversize/HTML/empty lists, invalid TLS, redirect rejection, DNS private-address responses, offline recovery, unchanged ETag, interrupted writes, restart, user edits, existing/new torrents and the pending-to-private/public transition. List freshness and tracker reachability are different states. More trackers cannot guarantee seeds, faster transfers or better media quality.

## 12. macOS local development and evidence sequence

The complete host inventory, required tool families, compatibility selection, command templates and emulator/phone workflow live in [docs/HOST-SETUP.md](docs/HOST-SETUP.md). M2 is incomplete until that checklist is satisfied. Commands containing unset lock variables are templates, not a functioning build system.

Use this evidence order: repository/source bootstrap → pinned host/toolchain readiness → native ARM64 compilation → emulator startup/API/lifecycle → deterministic emulator transfer → intended phone transfer/background/storage → full feature/plugin/tracker qualification → upgrade/release. The Mac may host an isolated test peer/tracker/HTTPS fixture, but the shipped engine and Python runtime must execute on Android. Disconnect the Mac for the final independence test.

Largest unresolved risks: Qt/qBittorrent service integration; Python process-model changes; Lua control-surface and desktop-hook compatibility; Android storage and foreground execution; and provider availability. Investigate these before UI polish. Record actual effort after M1 rather than promising a completion date without a buildable native baseline.
