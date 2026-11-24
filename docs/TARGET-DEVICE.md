# M0 target and validation route

Recorded 2026-11-15. The owner selected the **existing AVD** for current development
("avd is already setup. Check that and start working"). No physical phone is
connected or selected for this project. This record does not infer a phone from
another project. M0's named development target and validation route are established;
physical-phone inventory and OEM qualification remain explicit release gates.

## Read-only observations

| Property | Named development target |
| --- | --- |
| AVD | `qbt-tooling-api35-arm64` (confirmed with `adb emu avd name`) |
| Profile / reported model | Locked `pixel_7` profile / Android SDK built for arm64 |
| OS / API | Android 15 / 35 |
| ABI list | `arm64-v8a` |
| Page size | 4096 bytes (`getconf PAGE_SIZE`) |
| `/data` filesystem | 5.8 GiB total, 304 MiB used, 5.3 GiB available at inspection |
| Power state | Global low-power setting `0`; deep device-idle state `ACTIVE` |
| OEM battery policy | AOSP emulator only; no phone/OEM evidence |
| Current app | UI tooling only; no native-engine check was performed |

Commands: SDK `adb devices -l`, then explicit selection of the already reserved
emulator for `emu avd name`, `shell getprop ro.product.model`,
`ro.build.version.release`, `ro.build.version.sdk`, `ro.product.cpu.abilist`,
`getconf PAGE_SIZE`, `df -h /data`, `settings get global low_power`, and
`dumpsys deviceidle get deep`. Only read-only commands were sent. Device-list
serials and raw logs are deliberately omitted. No emulator reset, app install,
engine execution, download or phone mutation occurred in this work package.

## Product baseline for implementation

- Personal debug/sideload distribution; no public-store release decision.
- Keep min API 30, compile/target API 35 and ARM64 only, matching the shell lock.
  API 30 is intended support, not tested native compatibility. Do not copy the
  reference port's native API 35 build into a min-30 APK.
- Start/stop from user action, no boot start or automatic recovery loop. When the
  platform limits background work, save session state, stop gracefully and show a
  resumable stopped state. Service type/timeout implementation remains M4.
- App-owned real filesystem transfer paths, private engine config/resume state,
  explicit SAF export; no all-files permission or guessed SAF filesystem paths.
- Proposed prototype limits: one active download, one active seed, two total active
  torrents, 500 MiB disk reserve, 10 MiB torrent import limit, Wi-Fi/unmetered by
  default, cellular opt-in. These are implementation defaults to measure, not
  observed resource guarantees. Emulator networking is a fixture route and does
  not validate phone Wi-Fi/cellular policy.
- Restore resume data after an explicit restart; preserve user-paused state and
  never delete content or start transfers merely because an intent arrived.

## Compatibility and evidence route

| Environment | Purpose | Current evidence / remaining gate |
| --- | --- | --- |
| macOS ARM64 | Source review, later source builds and owned fixtures | Inventory refreshed; no native build |
| Named API 35 ARM64 AVD, 4 KB | First native startup/API/lifecycle and deterministic transfer | Inventory only in this task; M2/M3/M5 pending |
| API 30 ARM64 | Claimed minimum-OS qualification | Not provisioned/tested; retain as future gate |
| 16 KB ARM64 | ELF/ZIP alignment plus actual native load | M3 APK `f8e1f752…cb8be` passes the offline ELF/ZIP audit (`scripts/apk_page_size.py`, 14/14 libraries). Actual 16 KB load pending: no matching environment exercised; A19 open |
| Intended physical phone | Transfers, OEM screen-off, storage provider, thermal/battery, network changes, independence | Model/OS/ABI/page size/free space unknown; no phone evidence |

Use existing targeted tooling for the named AVD; never redirect its port to another
AVD. M3 will extend it for genuine engine events. Capture only app-tagged events,
app exit reasons and relevant memory; review/redact before committing reports.
Record APK/source/lock hashes with future runtime checks. Preserve credentials,
tracker URLs/passkeys, filenames, device identifiers and runtime configuration in
ignored evidence only. A 4 KB AVD cannot pass the 16 KB or phone gates.

See [HOST-SETUP.md](HOST-SETUP.md) for this task's host refresh and
[PORT-REVIEW.md](PORT-REVIEW.md) for the selected source strategy.
