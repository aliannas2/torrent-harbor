# Torrent Harbor web page

Static one-page site for Torrent Harbor: plain HTML and CSS, with no framework, build step, scripts, analytics, cookies, external fonts or CDNs. The page follows the system light or dark setting.

| File | Purpose |
| --- | --- |
| `index.html` | The page. Claims match accepted handoffs (Q3, PH3, R1); pending checks are labelled. |
| `styles.css` | Layout, light and dark colours, focus styles. |
| `screenshots/` | Roborazzi goldens from `android/app/src/test/screenshots/`, resized to 540 px wide. Synthetic fixture data only. |
| `vercel.json` | Static output (no build) plus a strict CSP and security headers. |

## Preview locally

```sh
python3 -m http.server 8080 --directory site
```

## Deploy

From the repository root, after `vercel login` (run by the owner; never commit tokens):

```sh
vercel deploy site/          # preview
vercel deploy site/ --prod   # production, only with the owner's approval
```

The `.vercel/` link folder created by the CLI is ignored by Git.

## Updating screenshots

Re-copy the light and dark goldens after a UI change and keep the alt text in `index.html` in sync:

```sh
sips --resampleWidth 540 android/app/src/test/screenshots/<name>_light.png --out site/screenshots/<name>_light.png
```

Never use phone screenshots, `build/` evidence or anything with personal data.

## Download section

`<section id="download" hidden>` is off by default. No APK is committed or uploaded: APKs stay out of Git (`*.apk` is ignored). Enable the section only for the distribution option the owner has chosen; see the W1 handoff for the open decision.
