# Torrent Harbor web page

Static one-page site for Torrent Harbor: plain HTML and CSS, with no framework, build step, scripts, analytics, cookies, external fonts or CDNs. The page follows the system light or dark setting.

| File | Purpose |
| --- | --- |
| `index.html` | The page. Claims match accepted handoffs (Q3, PH3, R1); pending checks are labelled. |
| `styles.css` | Layout, light and dark colours, focus styles. |
| `screenshots/` | Roborazzi goldens from `android/app/src/test/screenshots/`, resized to 540 px wide. Synthetic fixture data only. |
| `404.html` | Not-found page served by CloudFront for missing paths (noindex). |
| `robots.txt` | Keeps `/download/` out of crawlers. |

## Preview locally

```sh
python3 -m http.server 8080 --directory site
```

## Hosting and deploy

Served at https://torrentharbor.org (registered in Route 53, same AWS account) from a private S3 bucket (prefix `site/`) behind CloudFront with Origin Access Control. Security headers (HSTS, CSP without inline code, `X-Frame-Options: DENY`) come from a CloudFront response-headers policy. `www.torrentharbor.org` and the first address, `torrentharbor.annasali.cloud`, answer on the same distribution and 301-redirect to `torrentharbor.org` with the same path, so old page and APK links keep working. Infrastructure lives in `web/infra/` (its own Terraform root and Terraform Cloud workspace `torrent-harbor-web-prod`).

`.github/workflows/site.yml` deploys on pushes to `main` that touch `site/**`: it assumes the OIDC role (no AWS keys in GitHub), runs `aws s3 sync site s3://<bucket>/site --delete` (excluding this README) and invalidates the distribution. It needs the repository variables `AWS_ROLE_ARN`, `SITE_BUCKET` and `CF_DISTRIBUTION_ID` from the `github_actions_variables` Terraform output. The role can write only `site/*`.

## Updating screenshots

Re-copy the light and dark goldens after a UI change and keep the alt text in `index.html` in sync:

```sh
sips --resampleWidth 540 android/app/src/test/screenshots/<name>_light.png --out site/screenshots/<name>_light.png
```

Never use phone screenshots, `build/` evidence or anything with personal data.

## Download section

`<section id="download" hidden>` is off by default. No APK is committed, built in CI or uploaded: APKs stay out of Git (`*.apk` is ignored). The owner uploads an APK with `scripts/publish_apk.sh --private|--public <apk>`, which writes it and its `.sha256` to `s3://<bucket>/download/` (served with `X-Robots-Tag: noindex`). Enable the section only for the distribution option the owner has chosen; see the W1 handoff.
