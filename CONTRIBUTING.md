# Contributing to Torrent Harbor

Thanks for your interest in Torrent Harbor, a free, open-source and ad-free torrent app for Android. It runs the real qBittorrent engine on the phone. This guide covers how to get the app building, where to make changes, and how to get them merged.

The project is maintained by [@aliannas2](https://github.com/aliannas2). All changes land through pull requests that the maintainer reviews.

## Ways to help

- **Report bugs:** open an [issue](https://github.com/aliannas2/torrent-harbor/issues). Include your phone model, Android version, the app version (Settings) and the steps to reproduce. The app's Log screen helps too; remove anything private before you paste it.
- **Pick up roadmap work:** see [ROADMAP.md](ROADMAP.md). Comment on an issue or open one before starting larger work, so nobody duplicates effort.
- **Improve the UI:** this needs only Android Studio and the JDK, with no native build. See "Quick start" below.
- **Improve search providers:** see "Search providers".
- **Report security problems privately:** see [SECURITY.md](SECURITY.md). Don't use public issues for these.

## How the project is put together

| Path | What it is |
| --- | --- |
| `android/` | The Gradle project: Kotlin and Jetpack Compose app, loopback API client, engine foreground service and JNI bridge. |
| `native/` | qBittorrent and Qt integration for Android, reviewed patches (`native/patches/`) and build wrappers. |
| `scripts/` | Source fetching, native build stages, provider staging, emulator tooling. All Python and shell. |
| `sources/` | Pinned upstream sources (`upstreams.json`), search-provider manifest (`personal-search.json`) and project-owned providers (`sources/search/`). |
| `tests/` | Python tests for the tooling and the search providers. |
| `site/`, `web/infra/` | The torrentharbor.org website and its Terraform. |
| `docs/` | Architecture, plans, test logs and maintainer coordination notes. |

The app has two build flavours:

- **`fakeEngine`** uses an in-process fake engine. It builds with only the JDK and Android SDK and is the fastest way to work on screens, view models and navigation.
- **`realEngine`** packages the real qBittorrent engine, Qt, libtorrent, OpenSSL and an embedded Python for search. It needs the native stages described below.

Read [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the execution model and [docs/UI-PLAN.md](docs/UI-PLAN.md) for the screen-to-engine contract.

## Quick start (UI work, no native build)

You need:

- JDK 17
- Android SDK with platform 35 and build-tools
- Optional: Android Studio

```sh
git clone https://github.com/aliannas2/torrent-harbor.git
cd torrent-harbor
source scripts/env.sh   # on macOS: JDK 17 from Homebrew and the SDK in ~/Library/Android/sdk
                        # elsewhere, set QBT_JDK_HOME and QBT_SDK_HOME first
cd android
./gradlew :app:assembleFakeEngineDebug :app:testFakeEngineDebugUnitTest
```

Install `android/app/build/outputs/apk/fakeEngine/debug/app-fakeEngine-debug.apk` on an emulator or phone running Android 11 or later. The fake engine stands in for the real one, so screens, navigation and view models can be exercised without native code. It doesn't download anything.

## Full build with the real engine

The real engine is cross-compiled from pinned upstream sources. Each step verifies its inputs and writes only to the ignored `build/` and `.deps/` directories. The tooling is developed on macOS on Apple silicon; Qt's configure step needs full Xcode. Linux hosts are untested, and fixes there are welcome.

Run these steps in order. [native/README.md](native/README.md) documents each one, including its outputs and checks.

```sh
python3 scripts/doctor.py                      # host inventory (read-only)
python3 scripts/fetch_upstream.py m2-native    # pinned qBittorrent, Qt, libtorrent, Boost, OpenSSL, zlib, CMake, Ninja
python3 scripts/host_tools.py all              # NDK r27c, host CMake/Ninja/Qt
python3 scripts/android_libs.py all            # zlib, OpenSSL for arm64-v8a
python3 scripts/android_qt.py all              # Qt for Android
python3 scripts/android_libtorrent.py all      # Boost subset and libtorrent
python3 scripts/android_qbittorrent.py all     # qBittorrent core
python3 scripts/android_engine.py all          # engine library and stage (build/m2-android/engine-stage)
python3 scripts/fetch_upstream.py python       # pinned CPython source
scripts/android_python.sh                      # embedded CPython for search (build/packaged-search/python/stage)
```

Then build the app against the stages:

```sh
cd android
./gradlew :app:assembleRealEngineDebug :app:testRealEngineDebugUnitTest \
  -PqbtEngineStage="$PWD/../build/m2-android/engine-stage" \
  -PqbtPythonStage="$PWD/../build/packaged-search/python/stage" \
  -PqbtPersonalSearchStage="$PWD/../build/personal-stage"
```

Stage the search-provider pack with `python3 scripts/stage_personal_search.py <provider-source-dir> build/personal-stage`. Project-owned providers come from `sources/search/`; the rest are verified against the pinned SHA-256 in `sources/personal-search.json`.

Debug builds use the application ID `io.github.aliannas2.torrentharbor.debug`, so they install next to the release app without touching its data.

## Tests

- **JVM tests and screenshots:** `./gradlew :app:testFakeEngineDebugUnitTest` (or `testRealEngineDebugUnitTest`) runs unit tests, Robolectric tests and the Roborazzi screenshot comparisons in `android/app/src/test/screenshots/`. If you intentionally change a screen, re-record its goldens with `./gradlew recordRoborazziRealEngineDebug -Proborazzi.test.verify=false`, check the new images, and commit them with your change.
- **Python:** `python3 -m unittest discover -s tests`. Provider protocol tests need the pinned qBittorrent source: set `QBT_SOURCE=.deps/qbittorrent`. `test_fetch_upstream`'s CLI case currently fails; that's a known issue.
- **Emulator:** `./scripts/dev.sh doctor | run | smoke | diagnose` drives a named ARM64 emulator. See [docs/TOOLING.md](docs/TOOLING.md).
- Coroutine and lazy-list testing patterns used in this repo are written up in `.agents/skills/` (for example [testing-coroutines-with-runtest](.agents/skills/testing-coroutines-with-runtest/SKILL.md)).

Every pull request should pass the JVM suite for the flavour it touches. Include screenshots for visible changes.

## Search providers

Search runs qBittorrent's Python search plugins (the nova3 interface) inside the app. To add or fix a provider:

1. Use the site's public API or pages only. No logins, cookies, CAPTCHA solving, anti-bot circumvention or proxies baked into the plugin. Keep TLS verification on, and honour qBittorrent's proxy settings by using the default `urllib` opener.
2. Use only the Python standard library. Stay inside the 15-second search budget: one bounded request per search is the norm.
3. Give the plugin a clear licence. Project-owned plugins are GPL-3.0-or-later with an SPDX header. Third-party plugins are pinned by commit or SHA-256 in `sources/personal-search.json`, with their licence text.
4. Measure before and after with `python3 scripts/search_audit.py` (see its `--help`) and include the table in your pull request. New providers start disabled by default unless they reliably return relevant, seeded results.
5. Test only with legal queries, such as public-domain or Creative Commons titles and Linux images.

## Rules that keep the app safe

These are hard requirements. Pull requests that break them won't be merged.

- **Engine control stays local.** The engine API binds to loopback only, with per-install credentials, and keeps qBittorrent's CSRF and Host-header protections. No fixed passwords.
- **No tracking.** No ads, analytics, crash reporters or other third-party SDKs that send data off the phone.
- **TLS stays verified.** Never disable certificate checks.
- **No secrets in Git.** Never commit signing keys, keystores, credentials, runtime configs, torrent histories or downloaded content. `.gitignore` covers the usual cases.
- **Pinned, reviewed dependencies.** Upstream sources are pinned by immutable commit or checksum in `sources/upstreams.json`. Review third-party build scripts before running them. Keep original licences and notices.
- **Real engine only.** Torrent Harbor runs the genuine qBittorrent core. Don't replace it with a reimplementation or turn the app into a remote control.

## Pull requests

1. Fork the repository and create a branch from `main` (`fix/…`, `feat/…`).
2. Keep each pull request to one topic. Write commit subjects in the imperative ("Add …", "Fix …").
3. New source files start with `// SPDX-License-Identifier: GPL-3.0-or-later`, or `#` in Python and shell.
4. Describe what changed, how you tested it (commands and results), and any user-visible effect. Add screenshots for UI changes.
5. The maintainer reviews, may ask for changes, and merges.

By contributing, you agree that your contribution is licensed under GPL-3.0-or-later, the project's licence.

## Maintainer workflow

Much of the day-to-day development runs as parallel coding-agent sessions coordinated by the maintainer. Those notes live in [AGENTS.md](AGENTS.md), [docs/AGENT-WORKFLOW.md](docs/AGENT-WORKFLOW.md), [docs/PROJECT-STATUS.md](docs/PROJECT-STATUS.md) and `docs/handoffs/`. You don't need them to contribute. They are useful background on why things are the way they are.

## Conduct

Be respectful and constructive. Harassment or abuse isn't tolerated, and the maintainer may remove comments, close issues or block accounts that cross that line.
