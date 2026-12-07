#!/usr/bin/env bash
# Upload a Torrent Harbor APK and its .sha256 to the site bucket's download/ prefix.
# Run by the owner only, with their own AWS profile, after choosing a distribution option
# (see docs/handoffs/2026-12-07-W1.md). Never run from CI; APKs stay out of Git.
#
# Usage:
#   TH_SITE_BUCKET=<bucket> AWS_PROFILE=<profile> scripts/publish_apk.sh --private <path/to/app.apk>
#   TH_SITE_BUCKET=<bucket> AWS_PROFILE=<profile> scripts/publish_apk.sh --public  <path/to/app.apk>
#
#   --private  upload under download/<random 32-hex>/ (unlinked, noindex; obscurity, not security)
#   --public   upload under download/ (only after the provider-pack licence review and with
#              the corresponding GPL source offered)
#
# Environment:
#   TH_SITE_BUCKET  required; the `site_bucket` output of web/infra
#   TH_SITE_DOMAIN  optional; default torrentharbor.annasali.cloud
set -euo pipefail

usage() { sed -n '2,17p' "$0" | sed 's/^# \{0,1\}//'; exit 2; }

[ $# -eq 2 ] || usage
mode=$1
apk=$2
case "$mode" in
  --private | --public) ;;
  *) usage ;;
esac

bucket=${TH_SITE_BUCKET:?Set TH_SITE_BUCKET to the site_bucket output of web/infra}
domain=${TH_SITE_DOMAIN:-torrentharbor.annasali.cloud}

[ -f "$apk" ] || { echo "No such file: $apk" >&2; exit 1; }
case "$apk" in
  *.apk) ;;
  *) echo "Expected an .apk file: $apk" >&2; exit 1 ;;
esac
command -v aws >/dev/null || { echo "aws CLI not found" >&2; exit 1; }

name=$(basename "$apk")
case "$name" in
  *[!A-Za-z0-9._-]*) echo "APK file name must match [A-Za-z0-9._-]+: $name" >&2; exit 1 ;;
esac

if [ "$mode" = --private ]; then
  token=$(openssl rand -hex 16)
  prefix="download/$token"
else
  prefix="download"
fi

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
(cd "$(dirname "$apk")" && shasum -a 256 "$name") >"$tmp/$name.sha256"

aws s3 cp "$apk" "s3://$bucket/$prefix/$name" \
  --content-type application/vnd.android.package-archive \
  --content-disposition "attachment; filename=\"$name\"" \
  --cache-control "public, max-age=300" \
  --only-show-errors
aws s3 cp "$tmp/$name.sha256" "s3://$bucket/$prefix/$name.sha256" \
  --content-type "text/plain; charset=utf-8" \
  --cache-control "public, max-age=300" \
  --only-show-errors

echo "SHA-256: $(cut -d' ' -f1 "$tmp/$name.sha256")"
echo "APK:     https://$domain/$prefix/$name"
echo "SHA-256: https://$domain/$prefix/$name.sha256"
