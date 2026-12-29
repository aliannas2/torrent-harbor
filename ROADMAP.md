# Roadmap

Torrent Harbor 1.1.0 runs the real qBittorrent 5.3.0 engine on Android. It covers search across more than ten sources, file preview, background downloading, easy access to finished files and export. These are the next areas of work, roughly in priority order. Open an issue to discuss any of them before starting.

## Next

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

## Implemented

- **Public Downloads folder.** New torrents default to `Download/Torrent Harbor` when the user grants Android's All files access. Without it, downloads remain in app storage. Existing torrents are not moved; users can change the default in Settings → Storage.

## Not planned

- A remote control for qBittorrent on a PC or server (other apps already do this well).
- A replacement BitTorrent engine.
- Ads, analytics or paid tiers.
