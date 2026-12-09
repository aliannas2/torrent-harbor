# Torrent Harbor web page

Static one-page site for Torrent Harbor: plain HTML and CSS, with no framework, build step, client-side scripts, cookies, external fonts or CDNs. The only `<script>` is a JSON-LD data block, which the CSP does not need to allow. The page follows the system light or dark setting and is laid out for phones from 320 px wide.

| File | Purpose |
| --- | --- |
| `index.html` | The page. Claims match accepted handoffs (Q3, PH3, R1); pending checks are labelled. |
| `styles.css` | Layout, light and dark colours, focus styles. |
| `screenshots/` | Release-APK captures from the lite ARM64 emulator, 540x1200 WebP, light and dark. Content is Big Buck Bunny (CC BY 3.0, credited on the page). |
| `og-image.jpg` | 1200x630 social card (Open Graph / Twitter). |
| `apple-touch-icon.png` | 180 px home-screen icon rendered from `favicon.svg`. |
| `404.html` | Not-found page served by CloudFront for missing paths (noindex). |
| `robots.txt` | Allows search engines and named AI crawlers (GPTBot, OAI-SearchBot, ClaudeBot, Google-Extended, PerplexityBot and others); keeps `/download/` out; points to the sitemap. |
| `sitemap.xml` | Home page with its images, and `llms.txt`. |
| `llms.txt` | Plain-text summary for AI agents ([llmstxt.org](https://llmstxt.org) format). Keep it in sync with the page. |
| `c7b9f4e2a1d8463e9f0c5b2a8e4d1c73.txt` | Public IndexNow verification key notified on deploy by `.github/workflows/site.yml`. |

## Search and AI discoverability

The head carries a description, canonical URL, Open Graph and Twitter card tags, and JSON-LD (`WebSite`, `MobileApplication` and `FAQPage`). The FAQ section repeats the `FAQPage` answers in visible HTML; change both together. Every claim must match an accepted handoff.

## Preview locally

```sh
python3 -m http.server 8080 --directory site
```

## Hosting and deploy

Served at https://torrentharbor.org (registered in Route 53, same AWS account) from a private S3 bucket (prefix `site/`) behind CloudFront with Origin Access Control. Security headers (HSTS, CSP without inline code, `X-Frame-Options: DENY`) come from a CloudFront response-headers policy. `www.torrentharbor.org` and the first address, `torrentharbor.annasali.cloud`, answer on the same distribution and 301-redirect to `torrentharbor.org` with the same path, so old page and APK links keep working. Infrastructure lives in `web/infra/` (its own Terraform root and Terraform Cloud workspace `torrent-harbor-web-prod`).

`.github/workflows/site.yml` deploys on pushes to `main` that touch `site/**`: it assumes the OIDC role (no AWS keys in GitHub), runs `aws s3 sync site s3://<bucket>/site --delete` (excluding this README; `*.txt` and `*.webp` are synced separately with explicit `text/plain; charset=utf-8` and `image/webp` types) and invalidates the distribution. It needs the repository variables `AWS_ROLE_ARN`, `SITE_BUCKET` and `CF_DISTRIBUTION_ID` from the `github_actions_variables` Terraform output. The role can write only `site/*`.

## Updating screenshots

Capture on the lite AVD (lease first) with the release APK, SystemUI demo mode (clock 12:00, full battery, no notifications) and only freely licensed content such as Big Buck Bunny. Then convert and keep the alt text in `index.html` in sync:

```sh
magick shot.png -resize 540x -strip /tmp/s.png && cwebp -q 82 -m 6 /tmp/s.png -o site/screenshots/<name>_light.webp
```

Never use phone screenshots, copyrighted titles or anything with personal data.

## Download section and download counts

The Download section links the public release APK. No APK is committed or built in CI: APKs stay out of Git (`*.apk` is ignored). The owner uploads an APK with `scripts/publish_apk.sh --private|--public <apk>`, which writes it and its `.sha256` to `s3://<bucket>/download/` (served with `X-Robots-Tag: noindex`).

Downloads are counted server-side, with no scripts on the page: CloudFront standard logging writes request logs to a private bucket (`web/infra/logs.tf`) without client IP, port, country, user agent, referrer, cookie or query fields, and S3 deletes them after 90 days. Count them with:

```sh
TH_LOGS_BUCKET=$(terraform -chdir=web/infra output -raw logs_bucket) AWS_PROFILE=<profile> scripts/apk_downloads.sh --days 30
```

The footer's privacy note describes this; update it if the logging changes.
