# Native lifecycle bridge contract v1

Design agreed for UI-2/M3, 2026-11-15. It supersedes the generic `args` parameter and
ambiguous startup order formerly in UI-PLAN section 3.2. Routine torrent operations stay on
Web API v2.

**Implementation (M3-engine-start, 2026-11-22).** `libqbtengine.so` is built by
`scripts/android_engine.py` from the pinned core plus
[patch 0001](../native/patches/qbittorrent/0001-android-engine-library.patch) and
[native/android-engine](../native/android-engine). Device results and unrun checks are in
[IMPLEMENTATION-LOG.md](IMPLEMENTATION-LOG.md). Decisions taken against this contract:

- **Qt bootstrap.** Qt's service bootstrap (`QtServiceBase` → `startQtAndroidPlugin` /
  `startQtApplication`) is implemented in the Qt Gui Android platform plugin
  (`androidjnimain.cpp`), which the locked headless Qt does not build. `QtRuntime.prepare` gives
  Qt Core what `QtServiceLoader` would: `QtNative.setClassLoader`/`setService` and
  `HOME`/`TMPDIR`. It then loads `libQt6Core_arm64-v8a.so`, so Qt's own `JNI_OnLoad` runs
  `initJNI`, and then `libqbtengine.so`, whose `JNI_OnLoad` registers the four natives. Qt's
  Java classes come from the target Qt's `Qt6Android.jar` and `Qt6AndroidNetwork.jar`. Nothing
  calls a `main` symbol: the patch renames it to `qbtAndroidMain`, which one owner thread enters
  once per process.
- **Credentials.** In the patched `Application::exec`, `prepareWebUI` revalidates the loaded
  WebUI policy (the keys listed below, plus no HTTPS or custom headers), then calls
  `Preferences::setWebUIPassword` with this session's PBKDF2 hash before the WebUI exists.
  That replaces any stored hash, so a previous session's password never authenticates. The stock
  temporary-password generation and printing branch is not compiled. The plaintext is wiped
  after hashing; the hash at rest in the private profile is upstream behaviour.
- **Native RUNNING** is published only after `Session::restored` has created the WebUI and its
  listener bound (`webUIStarted`). A bind failure gives `BIND_FAILED`, and a policy violation
  gives `INVALID_CONFIG`; both queue the normal exit.
- **Stop** queues `QCoreApplication::exit` on the Qt thread. That is the same handler used by
  SIGTERM and `app/shutdown`, and it runs qBittorrent's `aboutToQuit` cleanup. A stop requested
  before `Application` exists cancels the start.
- **Trust.** At startup Qt's OpenSSL backend must report system CAs (fetched through
  `QtNative.getSSLCertificates`), otherwise `CA_INIT`. The same anchors are written atomically
  to `<configDir>/android-ca/system-ca.pem` and exposed through `SSL_CERT_FILE` for libtorrent's
  OpenSSL default verify paths. Peer verification stays enabled throughout.
- **Plugins.** Libraries are packaged extracted. Qt finds `libplugins_*.so` next to
  `libqbtengine.so` (located via `dladdr`). A missing SQLite driver or OpenSSL TLS backend fails
  with `QT_INIT`.
- **Exports and load order.** `libqbtengine.so` exports `JNI_OnLoad` plus the RTTI of `boost::`
  and `libtorrent::` types. Exception catches across the libtorrent boundary depend on both
  libraries binding to one RTTI definition. The engine must therefore stay the first library
  loaded that needs `libtorrent-rasterbar.so`. See "Engine library exception boundary (N1)" in
  [native/README.md](../native/README.md).
- **Logs.** A Qt message handler discards all Qt/qBittorrent messages. Logcat `QbtEngine`
  native events add `engine_tls_ready` (carries `ca_anchors`) to the event enum below.
  qBittorrent's own file log stays in the private profile.

## Kotlin/JNI surface

Proposed owner: `org.qbittorrent.android.engine.NativeBridge`, an instance owned
only by EngineService. JNI registration in `JNI_OnLoad` caches JavaVM, class-loader
and class references with checked failures; no Activity reference is retained.
Registration uses the Kotlin class path (`BRIDGE_CLASS` in `bridge.cpp`), which is
independent of the installed application ID (`io.github.aliannas2.torrentharbor`).

```kotlin
private external fun startNative(configDir: String, dataDir: String, initialWebUiPassword: String,
                                 privateRoot: String, filesRoot: String, externalFilesRoot: String,
                                 publicDownloadsRoot: String): Boolean
external fun requestStop(): Unit
external fun state(): Int
external fun lastError(): String?
```

JNI registers a seven-string start descriptor and the three no-argument methods
with `RegisterNatives`. Kotlin's `start` supplies the four context roots. Preserve
the class/methods in shrinker rules when implementation lands. Do not expose
arbitrary arguments, commands or JavaScript entry points.

| Call | Required behavior |
| --- | --- |
| `start` | Nonblocking acceptance: true means one worker accepted startup, never API readiness. Atomically STOPPED→STARTING before returning. false on validation failure, duplicate start or a consumed process; store a bounded error. Duplicate calls must leave the active engine's state intact. |
| `requestStop` | Thread-safe, nonblocking, idempotent. Queue qBittorrent's graceful shutdown on its Qt owner/event thread. STARTING cancellation must work before the event loop becomes ready. Never destroy Qt/session objects on the JNI caller thread. |
| `state` | Atomic snapshot: 0 STOPPED, 1 STARTING, 2 RUNNING, 3 STOPPING, 4 FAILED. Native RUNNING means event loop/session/listener initialized; public UI RUNNING additionally requires authenticated API identity checks. |
| `lastError` | null absent failure, otherwise bounded sanitized `CODE: fixed explanation` (<=512 characters), stable until a new accepted startup. No upstream exception text, paths, inputs or credentials. |

Errors include INVALID_PATH, INVALID_CONFIG, INVALID_CREDENTIAL, ALREADY_STARTED,
PROCESS_RESTART_REQUIRED, JNI_INIT, QT_INIT, CA_INIT, BIND_FAILED, CORE_START,
CORE_EXIT and STOP_TIMEOUT. Caller-side API failures add AUTH_FAILED,
IDENTITY_MISMATCH and READY_TIMEOUT. Diagnostic code must not echo parameters.
Recoverable rejection of a duplicate call must not turn RUNNING into FAILED.

## Paths, configuration and credentials

`configDir` is an absolute app-internal, private engine **profile root**. Use the
pinned `Private::CustomProfile` convention: `<configDir>/qBittorrent/config/`
contains `qBittorrent.conf`; `<configDir>/qBittorrent/data/` owns resume/state.
Do not mistake the root for the config-file directory. `dataDir` is the absolute
**download root**, separate from resume state. It defaults to the shared
`Download/Torrent Harbor` directory when Android's All files access is granted;
otherwise it uses mounted external app-specific storage, with an internal
alternative. Kotlin passes canonical Android context paths for the private
profile parent, the internal and mounted external files directories, and the
public Downloads root (empty when access is not granted). JNI requires the exact
`noBackupFilesDir/engine` profile and one of the approved download roots,
canonical paths, separate private profile directories and a writable download
root. JNI also checks the
configured QSettings default against the validated root before startup.

EngineConfigWriter atomically writes overrides before each start using QSettings
INI semantics, preserving unrelated settings. `src/base/preferences.cpp` and `settingsstorage.cpp` use literal logical keys;
`WebUI/Address` serializes as `Address` in `[WebUI]`, without a
`Preferences/` prefix. The reference port uses older `[Preferences]` keys; do
not copy that layout into 5.3.0. A future
QSettings round-trip test is required; a hand-built slash-key file is insufficient.
Enforce Enabled=true, Address=127.0.0.1, chosen Port, LocalHostAuth=true,
AuthSubnetWhitelistEnabled=false, CSRFProtection=true, HostHeaderValidation=true,
ServerDomains=127.0.0.1, UseUPnP=false, AlternativeUIEnabled=false and a random
Username. Disable reverse-proxy trust. Revalidate before binding, including on
restart after Advanced settings changes. This restricts control traffic only;
torrent peer networking has a separate policy.

`initialWebUiPassword` is a new 32-character SecureRandom credential supplied on
each process startup (including restarts). Username is random, 16 characters,
and stored privately for the current session. Password is passed only in memory,
never via environment, command line, config plaintext or Logcat. The bridge must
patch `Application` before WebUI construction to supply a PBKDF2 hash generated
with `Utils::Password::PBKDF2::generate`, overriding an old stored hash for this
session. The stock headless code **generates and prints** a temporary password;
it does not accept our password argument or an existing public environment
variable. Suppress that plaintext printing path. This is required new work.
Keep password only in service memory for cookie login/Advanced sessions; erase
native transient copies after initialization. JVM Strings cannot guarantee secure
erasure; do not retain extra references. Only the API key is persisted through
Keystore-backed storage. Upstream also persists its engine API key in private
settings; exclude all engine credentials/configuration from backup/export.

## Startup, readiness and shutdown

1. Service uses a fresh `:engine` process per engine lifetime, with an unexported
   bound service and narrow Binder commands/state. No credential extras in intents.
   Same UID gives crash isolation, not a security sandbox. UI API calls remain
   loopback HTTP. UI-2 must implement IPC, not assume a local Binder cast.
2. On a background dispatcher, choose a loopback ephemeral port and close the
   reservation; write overrides. This has a bind race: EADDRINUSE fails closed,
   without binding all interfaces or accepting a pre-existing unrelated server.
3. Generate current-session credentials, call `start`. JNI starts one Qt owner
   thread/event loop with a validated profile, CA trust and packaged plugins.
   Qt Android service/bootstrap support is the first implementation approach;
   do not blindly strip Qt's JNI initialization as the reference does. Use a
   gated service-entry shim to receive start parameters before entering the
   qBittorrent Application. Qt service loading may already invoke the shared
   library entry: JNI must never call main a second time. Evaluate Android-only
   QAndroidService base adaptation; create exactly one Qt application.
4. Probe at 250 ms intervals within **one 20 s overall deadline**, including login,
   API-key rotation and identity. Use bounded requests, no redirect/proxy. With a
   persisted key, try Bearer. Without a valid key, cookie-login with this session's
   credentials, POST `app/rotateAPIKey`, parse `{"apiKey":"…"}`, persist encrypted,
   logout the bootstrap cookie. Then probe with the new Bearer key.
5. Publish UI RUNNING only after authenticated `app/webapiVersion == 2.16.2` and
   `app/version == v5.3.0` (normalize only the optional leading v). Listener/native
   RUNNING or HTTP 200 alone is insufficient. Reject unexpected identities.
   The Android native session starts with its network-policy hold active through
   torrent restoration. After authenticated readiness the service explicitly
   applies its first decision. Unknown or disallowed inputs retain the hold.
6. Timeout/auth/identity failure requests stop, reports FAILED and ends this engine
   process after bounded cleanup. Retry is explicit and gets a fresh process.

Advanced gets a separate cookie through current in-memory credentials; the
bootstrap logout must not invalidate the Advanced cookie accidentally. API-key
rotation in Advanced surfaces Reconnect; explicit restart generates new login
credentials and restores Bearer access. No auth bypass or silent key rotation.

For the personal build, the engine selects `specialUse` on API 34 and above
and `dataSync` on earlier versions. See [the service type decision](N4-ENGINE-FOREGROUND.md).
The generated session configuration requests periodic resume saves every minute.
Unexpected process death can still lose progress made after the last completed save.

Shutdown uses `requestStop` as the sole lifecycle command; authenticated
`app/shutdown` must converge on the same shutdown handler. Native enters STOPPING,
flushes resume/configuration, joins owned workers, then STOPPED only after main
returns. Service waits at most 10 s off the UI thread. On timeout report
STOP_TIMEOUT/possible incomplete save, end **only its own engine process**, and
never claim successful persistence. UI process stays available. Budget timeout
releases foreground status immediately, then uses the same bounded save path.
The app-scoped binding receives resumable STOPPED with reason=budget after native
completion, including while the activity is in the background. The service then
ends its process. If Android refuses foreground promotion on a subsequent start,
the service publishes FOREGROUND_START_DENIED and exits before loading JNI.
Native crashes are detected by Binder death and recorded
as resumable stopped/failed with a sanitized code; no automatic restart loop.
No repeated QCoreApplication creation is supported within the same process.
Native implementation must copy Java strings with checked UTF-16→UTF-8 conversion,
reject NULs rather than truncate, check every JNI/allocation failure, release local
references/UTF buffers with RAII, and never let a C++ exception cross JNI.

## Search result preparation

The authenticated loopback Web API accepts a POST to `search/prepareDownload`
with `requestId` (a UUID), `torrentUrl` and `pluginName`. Only installed,
enabled plugins are accepted. The action returns a magnet unchanged or runs
Nova's downloader under the same proxy settings as qBittorrent search. HTTP 202
means the downloader is still running. Poll with only `requestId` until HTTP
200 returns `{"source":"…"}` or HTTP 4xx returns an error message. The engine
allows 30 seconds for the plugin and validates torrent bytes before exposing a file.

Each downloader gets a separate temporary directory under the app's private
cache. The app moves a validated file into the regular Add staging directory
and discards the request with `search/discardPreparedDownload`. Cancel and
successful Add remove the staged file through the existing import lifecycle.
The engine expires unclaimed requests after five minutes. Preparation and
preview only resolve and read metadata. The Add button submits the transfer.

## Logcat JSON schema (planned)

Tag `QbtEngine`, one compact JSON object per line, version 1; <=2048 UTF-8 bytes.
The existing `QbtTooling` UI self-check events remain a distinct schema/tag.

```json
{"schema":1,"event":"engine_state","component":"native","pid":1234,"generation":1,"seq":3,"elapsed_ms":420,"state":"STARTING","reason":"NONE","resumable":false}
```

Required common fields: schema, event, component (`native` or `service`), pid,
generation (service lifetime counter), seq (monotonic per component/generation),
elapsed_ms (monotonic since start), state (five-state enum), reason (bounded
code), resumable (boolean). Event enum: engine_start_accepted, engine_state,
engine_api_ready, engine_error, engine_stop_requested, engine_stopped.
engine_api_ready is **service-only** after Bearer probes and additionally carries
engine_version, api_version, ABI and lock_sha256. engine_stopped may carry exit_code
and saved (boolean; true only after confirmed flush). engine_error carries
error_code; fixed explanatory copy is resolved in UI. PID and generations are
correlation data, not device identifiers. No credentials, cookies, password
hashes, paths, torrent hashes/names, URLs/passkeys, network addresses, config
dumps or raw Qt/qBittorrent messages. Do not pipe upstream stdout/stderr to Logcat;
install a filtering/sanitizing Qt log handler before initialization. Monitor
liveness and authenticated readiness separately.

Native session diagnostics include `engine_session_created` and
`engine_session_restored` with `policy_hold` and libtorrent's
`session_paused` state. Restoration also includes `torrent_count`.
`engine_session_resumed` reports the effective runtime resume, its
`by_network_policy` origin and libtorrent's resulting `session_paused` state.
These events describe session state. Payload traffic requires separate evidence.

M3 checks: duplicate/concurrent start; invalid paths/config; port race; wrong
identity; fresh/restart credentials; failed TLS CA initialization; graceful stop
while STARTING/RUNNING; stop timeout; Binder death; fresh-process restart; rotation;
API-key reconnect; sensitive-value log scanning. All remain unexecuted.
