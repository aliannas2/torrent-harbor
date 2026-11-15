# Android qBittorrent customization plan

Last updated: 2026-11-15. Status: planning and repository bootstrap only.

## 1. Goal and boundaries

Build a customized Android application that downloads and seeds directly on the phone using the real qBittorrent application/session core and its libtorrent engine. The Android app must operate without the Mac or a remote server. Keep the app, Android integration, native patches, build scripts, and documentation in this repository.

The first usable release should provide local torrent/magnet input, file selection, progress, pause/resume, controlled background transfers, session recovery, and export of completed files. Subsequent customization should cover UI, bandwidth/network policies, categories, trackers, and search.

This plan authorizes no implementation, dependency installation, phone installation, or runtime configuration changes by itself. A later implementation task can execute the relevant phases. No Android APK or runtime is currently implemented. Desktop qBittorrent configuration remains outside this project.

### Product decisions

| Decision | Position | Status |
| --- | --- | --- |
| Download location | Android device itself | Confirmed by owner |
| Engine | Genuine qBittorrent core above libtorrent | Confirmed project requirement |
| Repository model | One repository; pinned dependencies in ignored `.deps/` | Established |
| First ABI | `arm64-v8a` | Proposed baseline |
| Initial interface | Android shell around bundled qBittorrent WebUI | Proposed; minimizes duplicated engine behavior |
| First storage model | App-owned filesystem paths, then explicit export | Proposed; storage gate below |
| Distribution | Personal debug/sideload build first | Proposed; store publication is a separate decision |
| Phone model, Android version and available space | Inventory at implementation time | Unknown |
| Native UI redesign, theme and branding | Decide after first functional baseline | Deferred |
| Search implementation | Separate feasibility/security decision after core works | Deferred |

### Initial scope exclusions

Do not start by writing a replacement BitTorrent engine, shipping a remote-only controller, supporting every ABI/Android version, importing the Mac's settings/history/plugins, or promising unrestricted background seeding. A native Compose interface, arbitrary plugin installation, media playback, cloud control, and app-store publication are later product decisions.

## 2. Evidence and current baseline

| Item | Verified state | What it does not prove |
| --- | --- | --- |
| Repository | Private GitHub repository with source bootstrap and documentation | Android application functionality |
| qBittorrent source | `release-5.3.0`, commit `9213075dd5f7b352208361c6a84c1c115efc898e`; fetched and pin checked | Android portability or a successful native build |
| Source bootstrap | Repeat invocation recognizes the unchanged pinned source | Builds, transitive dependencies, or patch compatibility |
| Community Android port | URL and commit recorded in `sources/upstreams.json` | Its code, binaries, runtime claims, or suitability are not yet validated here |
| Mac host | Apple Silicon; SDK 34/35; Homebrew JDK 21 executable verified | A complete Android toolchain |
| Missing host setup at inventory time | NDK and SDK CMake absent; CMake/Ninja not on PATH; system Java launcher unconfigured | Toolchain choices should still be made before installation |
| Target phone | Not inventoried for this project | API level, page size, ABI, storage, or OEM background behavior |

Treat [sources/upstreams.json](sources/upstreams.json) as the source-pin record and [docs/HOST-SETUP.md](docs/HOST-SETUP.md) as historical host evidence. Refresh inventory before implementation.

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
    Shell --> Web[Bundled local WebUI]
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

Phases are sequential at their exit gates. UI design and documentation can proceed independently after the native boundary is understood, but APK usability depends on native feasibility and storage/lifecycle correctness. Each phase ends with a small reviewable commit and a record of commands, versions, results, and unresolved failures.

### M0 — Confirm target and inventory

Dependencies: none. Status: pending beyond the existing Mac inventory.

1. Record the intended phone's model, Android/API version, ABI, page size, free space, and relevant OEM battery behavior. Use read-only inspection; do not infer this project's target from another personal project.
2. Confirm whether the first device can be tested locally and how to collect redacted logs. Identify an emulator alternative for early checks, while retaining a real-phone gate.
3. Refresh host inventory with `python3 scripts/doctor.py`; select the existing JDK explicitly if appropriate. Check Docker daemon availability only if choosing a container build path.
4. Define the personal distribution channel, intended minimum OS, and desired behavior when background execution is limited. Keep these as recorded decisions rather than implicit manifest defaults.
5. Set practical resource limits for the prototype: active torrents, disk reserve, network default, and session recovery behavior. Values remain proposed until measured/confirmed.

Deliverables: `docs/TARGET-DEVICE.md`, refreshed host notes and initial compatibility matrix. Do not commit device serials, accounts, IP histories, or private logs.

Exit gate: a named target configuration and a feasible validation route exist. Missing device access does not block source review, but blocks claims about phone behavior.

### M1 — Review Android port options and choose a baseline

Dependencies: M0 product constraints; source review can start without a connected phone.

1. Fetch the pinned official source using the existing bootstrap. Optionally fetch `android-port-reference` for review; do not execute its workflows/build scripts before inspection.
2. Review the community port's JNI bridge, qBittorrent patch series, Qt changes, build scripts, binary artifacts, signing configuration, CA handling, storage defaults, service lifecycle and network bindings.
3. Compare its 5.3.0 changes to the exact official source. Identify fixes essential to Android separately from optional interface changes and historical workarounds.
4. Evaluate source compatibility and maintenance cost. Prefer a small reviewed patch series over importing every version variant, prebuilt `.so`, or framework modification.
5. Record accepted/rejected approaches in `docs/PORT-REVIEW.md`. If the reference cannot be built or reviewed adequately, keep it reference-only and specify the missing bridge work.
6. Complete the lock record: exact Git commits/archive checksums; Qt host and target versions; libtorrent/Boost/OpenSSL/zlib; NDK revision; Android compile/target/min SDK; Gradle/AGP/Kotlin; JDK; CMake/Ninja; build flags; license provenance.
7. Decide initial qBittorrent options from its real build system: `GUI=OFF`, `WEBUI=ON` are candidates. Inspect plugin/Lua dependencies and stacktrace support; disable optional components only with a documented rationale.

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

1. Bundle the selected WebUI locally, with its version/license and exact source provenance. Verify assets match the engine API and require no CDN for ordinary operation.
2. Restrict WebView navigation to the intended local UI. Open external descriptions in an external browser; avoid exposing broad JavaScript-to-native bridges. Handle downloads and file chooser callbacks deliberately.
3. Add random per-install engine credentials and authenticated loopback sessions. Preserve host-header/origin/CSRF protections, refuse invalid origins and block unintended LAN access to the control API.
4. Support magnet intents and explicit `.torrent` import with a confirmation screen: destination, files/priorities, total size when known, and network policy. Do not silently start downloads from an external intent.
5. Expose transfer progress, metadata retrieval, seed/peer counts, errors, pause/resume, removal, recheck, file priorities and engine start/stop. Distinguish removing a task from deleting its data.
6. Refresh state after rotation, WebView recreation and engine restart. Prevent stale UI state from presenting a stopped engine as active.
7. Complete a small owned/freely distributable fixture transfer. Verify final SHA-256 and session restoration across a controlled stop/restart. Test v1, v2 and hybrid formats if the chosen baseline claims all three.

Deliverables: first usable debug APK, API smoke tests, input-validation tests and checksum-verified transfer evidence.

Exit gate: add → receive metadata → select files → download → verify checksum → pause/resume/restart → access/export file works entirely on Android.

### M6 — Add requested customization

Dependencies: M5. Agree priorities before implementing the deferred choices below.

| Area | Planned capability | Verification requirement |
| --- | --- | --- |
| Appearance | Mobile layout, theme, readable progress and error states | Phone-sized interaction and accessibility checks |
| Organization | Categories/tags, filters and default paths | Engine remains authoritative; no duplicated torrent state |
| Limits | Bandwidth, active transfer limits and ratio/time-based stopping | Confirm effective engine settings and observed behavior |
| Network | Wi-Fi policy, cellular opt-in, optional schedule | Loss/switch/schedule tests; clear time-zone behavior |
| Trackers | View/edit; optional maintained public-list refresh | Validate schemes, deduplicate, retain original trackers, preserve private-torrent rules |
| Search | Android-compatible discovery with explicit add confirmation | Runtime/permission/source trust and result tests before enabling |

For tracker refresh, use bounded downloads, validate the response, retain the last known good list, expose update errors and allow disabling refresh. A tracker list helps peer discovery; it cannot improve the encoded quality of a media file or guarantee available seeds. Test private `.torrent` files and magnets while metadata is pending; never add public trackers to private torrents as a convenience shortcut.

For search, evaluate a small supported provider set or an isolated Python runtime capable of meeting the pinned qBittorrent requirements. Separate fetching results from adding a transfer. Do not assume the Mac's `.py` engines run on Android. Compare packaging/updates, subprocess support, dependency size, network errors and executable-code trust before choosing. Defer arbitrary third-party Python plugins until there is an explicit review, update and containment model. Avoid embedded provider credentials; support disabled/removed providers when endpoints fail.

Quality/resolution filters may sort metadata when available, but cannot validate a file's content, codec, provenance or playback capability until independently checked. Do not include copyrighted media downloads as repository test fixtures.

Deliverables: prioritized customization backlog, one decision record for search, tracker behavior tests and user-facing settings documentation.

Exit gate: each selected feature has observable acceptance evidence and a recovery path when an external provider/list fails. Unimplemented options remain identified as deferred.

### M7 — Harden, package and maintain

Dependencies: M5; M6 features enter this phase as selected.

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
| A22 | Search, when selected | Results load without auto-download; unavailable provider and malicious URL handled | Android |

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

All entries below are pending. Setup of the repository itself is complete; it does not complete any runtime milestone.

| ID | Work package | Depends on | Completion artifact |
| --- | --- | --- | --- |
| P01 | Target phone and product constraints | — | Target-device/compatibility record |
| P02 | Community port and license review | P01 scope | Port review and accepted patch list |
| P03 | Complete dependency/toolchain lock | P02 | Versioned lock plus build strategy |
| P04 | Host preparation and dependency bootstrap | P03 | Doctor output and verified sources |
| P05 | Source-based native ARM64 build | P04 | Library inventory, configure/build logs |
| P06 | Minimal Gradle app and JNI lifecycle bridge | P05 | Debug APK with real core startup |
| P07 | Foreground-service/type/timeout strategy | P01, P06 | Device lifecycle evidence |
| P08 | Filesystem staging, input import and export | P06 | Storage contract and fixture tests |
| P09 | Bundled WebUI and API isolation | P06 | Local authenticated mobile interface |
| P10 | First checksum-verified end-to-end transfer | P07–P09 | A01–A08 and export evidence |
| P11 | Network, private-torrent and TLS verification | P10 | Relevant acceptance results |
| P12 | UI/categories/limits customization | P10, priorities agreed | Per-feature evidence |
| P13 | Public tracker management | P11 | Refresh/private-torrent tests |
| P14 | Search runtime/provider decision and implementation | P10, priorities agreed | Decision record and A22 |
| P15 | Upgrade, resource and 16 KB qualification | P10; selected features | Phone compatibility report |
| P16 | CI, release signing and source/notices | P15 | Personal release candidate and build guide |

Record phase completion under an implementation log with links to commits and evidence; update this table only after the corresponding exit gate passes. Prefer M0 → M1 → M2 → M3 first. If the native port fails, resolve feasibility before investing in a complete UI or provider ecosystem.

## 8. Next implementation task

Start with **M0 and M1**: record the target phone constraints, review the pinned Android reference, and lock one native build matrix. The immediate result should be a reviewed source/patch decision and exact toolchain versions, followed by a minimal core-starting APK. Do not begin with search plugins or cosmetic customization.
