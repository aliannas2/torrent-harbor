# Roadmap

Torrent Harbor 1.1.0 runs the real qBittorrent 5.3.0 engine on Android. It covers search across more than ten sources, file preview, background downloading, easy access to finished files and export. These are the next areas of work, roughly in priority order. Open an issue to discuss any of them before starting.

## Next

- **Save to the public Downloads folder (optional).** Let users choose to save straight into `Download/Torrent Harbor`, visible in every file manager. Today downloads live in app storage and are reached through the Files app integration or Export. This needs Android's all-files access, so it must be opt-in, and moving existing torrents needs care.
- **Clearer add errors.** When the engine refuses an add, for example because the torrent is already in your list, say why and offer to open the existing transfer.
- **Web-seed-only torrents.** Torrents whose only source is an HTTPS web seed can stall at 0% on some phones. Find the cause in the engine's web-seed path.
- **Search quality.** Rank newer releases first for unversioned software and Linux queries. Retire providers that stop working; SolidTorrents is currently blocked. Add a searchable music source with seed counts.
- **Small UI fixes.** For example, the + button overlaps the empty-state Search button while the battery card is shown.

## Later

- **RSS feeds and automatic downloads**, using qBittorrent's RSS engine and download rules.
- **Torrent creator**: make a .torrent from files on the phone.
- **16 KB memory-page devices**: verify and ship builds for newer phones that use 16 KB pages.
- **More devices and Android versions**: wider phone testing, and reports from users on different manufacturers' battery managers.
- **Wi-Fi-only and scheduling options** for downloads.
- **Translations.**

## Not planned

- A remote control for qBittorrent on a PC or server (other apps already do this well).
- A replacement BitTorrent engine.
- Ads, analytics or paid tiers.
