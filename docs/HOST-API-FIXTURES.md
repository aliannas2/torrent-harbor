# UI-1 isolated host API fixtures

The Android client has source-derived edge fixtures and twelve additional fixtures captured
from qBittorrent 5.3.0 at the pinned commit. This proves host build/API serialization and client
parsing. The Android application still reports `FAILED` with reason `engine not packaged`.
No Android native startup, foreground service, phone behavior or torrent transfer is established.

## Capture provenance

[The fixture host lock](../sources/host-fixture-lock.json) records the source commit, archive
hashes, Homebrew formula commits/hashes, ARM64 bottle hashes and observed build versions.
It is separate from the Android native matrix in [the tooling lock](../sources/toolchain-lock.json).
Host source: qBittorrent `9213075dd5f7b352208361c6a84c1c115efc898e`, libtorrent 2.0.11
`9d7443f467147d1784fb7516d2a882db1abb5a8b`, try_signal
`105cce59972f925a33aa6b1c3109e4cd3caf583d`, verified Boost 1.85.0 headers.

Measured `app/buildInfo`: Qt 6.12.0, libtorrent 2.0.11.0, Boost 1.85.0, OpenSSL 4.1.0,
zlib 1.2.12, 64-bit macOS. CMake 4.5.0 and Ninja 1.13.2 built the ARM64 binary with
`GUI=OFF`, `WEBUI=ON`, `PLUGINS=ON`, `STACKTRACE=OFF`. The fixture-only stacktrace choice
is not an Android release decision. Source-built libtorrent links existing OpenSSL 3.6.4;
qBittorrent/Qt link 4.1.0. This mixed host linkage is recorded for serialization testing,
and is not a proposed Android dependency selection or engine TLS qualification.

The qBittorrent build copies source into ignored `build/host-fixtures/qbt-source` because CMake
writes a version header. The pinned qBittorrent checkout remains clean. Source checkouts,
licenses, verified dependency archives, host binary and build/runtime output stay ignored.
The host binary was never installed into Applications or the owner's desktop installation.

## Repeating the verified procedure

Review upstream CMake files and the formula source at the recorded immutable commits before
executing third-party tooling. Do not install current package-manager versions without comparing
them to the fixture lock. The recorded host tooling installation was:

```sh
HOMEBREW_NO_AUTO_UPDATE=1 HOMEBREW_NO_INSTALL_CLEANUP=1 \
  HOMEBREW_NO_INSTALLED_DEPENDENTS_CHECK=1 \
  brew install --force-bottle cmake ninja qtbase qttools
```

That command can drift on another host; the lock is the version/checksum authority. Runtime
packages added included the Qt modules, their missing dependencies, OpenSSL 4.1.0 and the
2026-11-05 CA bundle. No Homebrew service was started. TLS verification stayed enabled.

Fetch the exact host libtorrent revision into `.deps/libtorrent-host`, initialize only its pinned
`deps/try_signal` submodule, and download the Boost archive URL/hash in the fixture lock to
`build/host-fixtures/boost-1.85.0.tar.xz`. These are source/bootstrap steps, not engine launch.
The build helper validates commits, clean Git sources, the archive checksum and tool versions:

```sh
./scripts/build_fixture_host.sh
/opt/homebrew/bin/python3 scripts/capture_api_fixtures.py \
  --binary build/host-fixtures/qbt-build/qbittorrent-nox.app/Contents/MacOS/qbittorrent-nox
/opt/homebrew/bin/python3 -B -m unittest discover -s tests -p test_capture_api_fixtures.py
```

The helpers use the explicitly configured host Python. The build helper does not install tools
or launch an engine. Logs are under `build/host-fixtures/`. Homebrew's split Qt tooling needs
an explicit `Qt6LinguistTools_DIR`, encoded in the build helper.

Capture validates the owned binary's SHA-256 manifest and refuses binaries outside this
repository's ignored fixture build tree. It launches with explicit `--profile` and `--configuration`
in a newly generated temporary directory. The real pinned startup has no initial-password CLI
or environment flag: the helper writes a random per-run username/password hash using the
source's PBKDF2-HMAC-SHA512 format (16-byte salt, 100000 iterations, 64-byte result).
It never writes the plaintext password or API key to logs, arguments, environment or fixtures.
Authentication, CSRF and Host-header validation stay enabled; the control and peer listeners bind
to loopback, and DHT/PeX/LSD/UPnP are disabled before startup and checked through the API.

The cookie login actually returns HTTP 204. After rotating the key and logging out, native
Bearer calls succeed and an unauthenticated private API call is refused with HTTP 403.
Owned 8192-byte metainfo is parsed by the engine and added stopped; no payload is downloaded
or seeded. Capture waits for `stoppedDL`, records a tag-only incremental sync response, then
requests graceful shutdown and verifies exit code zero. Only the helper's process/profile is
stopped/removed on failure; no owner app, profile, emulator data or other process is reset.

## Publishing and limitations

Successful capture writes sanitized response envelopes to ignored `build/host-fixtures/captured`.
Review them before copying selected files into
[the test-only captured fixture directory](../android/app/src/test/fixtures/api/captured).
Every envelope records source commit, engine/API versions, HTTP status, measured build info,
binary SHA-256 and normalization. Temporary profile prefixes are replaced with `/fixture/profile`;
preferences are restricted to the verified native subset, excluding engine credentials and other
sensitive fields. These are normalized captures, not byte-for-byte raw responses.

The older fixtures retain their **derived from source, not captured** headers and provide synthetic
large-size, nullable-field, pending and peer-data coverage. The captured peer response is empty,
and captured trackers are the disabled DHT/PeX/LSD rows; real peer/announce behavior remains
unverified. Fixtures are test resources and are not a second app torrent database or fake engine.

After fixture/code changes, run the full root doctor → unit/lint → run → smoke → diagnose loop and
inspect the diagnostics/screenshot. APK/emulator success still proves only the UI foundation.
