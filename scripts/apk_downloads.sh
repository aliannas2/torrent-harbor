#!/usr/bin/env bash
# Count Torrent Harbor APK downloads from the site's CloudFront access logs.
# The logs (web/infra/logs.tf) hold no client IPs, user agents or referrers, so this counts
# requests, not unique people. Read-only: it copies the logs locally and never changes AWS.
#
# Usage:
#   TH_LOGS_BUCKET=<bucket> AWS_PROFILE=<profile> scripts/apk_downloads.sh [--days N] [--dir DIR]
#   scripts/apk_downloads.sh --offline --dir DIR [--days N]
#
#   --days N    only count the last N days (default 30; logs are kept for 90)
#   --dir DIR   local copy of the logs (default build/apk-downloads/logs, ignored by Git)
#   --offline   skip the S3 sync and read DIR as it is
#
# Environment:
#   TH_LOGS_BUCKET  the `logs_bucket` output of web/infra (needed unless --offline)
#
# Columns per day and APK:
#   complete  GET 200 that sent at least 99% of the file
#   partial   GET 200 that stopped early (cancelled or interrupted)
#   ranges    GET 206 range requests (download managers and resumed downloads)
set -euo pipefail

usage() { sed -n '2,20p' "$0" | sed 's/^# \{0,1\}//'; exit 2; }

days=30
dir=build/apk-downloads/logs
offline=0
while [ $# -gt 0 ]; do
  case "$1" in
    --days) [ $# -ge 2 ] || usage; days=$2; shift 2 ;;
    --dir) [ $# -ge 2 ] || usage; dir=$2; shift 2 ;;
    --offline) offline=1; shift ;;
    -h | --help) usage ;;
    *) usage ;;
  esac
done
case "$days" in
  '' | *[!0-9]*) echo "--days must be a whole number" >&2; exit 2 ;;
esac

if [ "$offline" -eq 0 ]; then
  bucket=${TH_LOGS_BUCKET:?Set TH_LOGS_BUCKET to the logs_bucket output of web/infra}
  command -v aws >/dev/null || { echo "aws CLI not found" >&2; exit 1; }
  mkdir -p "$dir"
  aws s3 sync "s3://$bucket" "$dir" --only-show-errors
fi
[ -d "$dir" ] || { echo "No log directory: $dir" >&2; exit 1; }

python3 - "$dir" "$days" <<'PY'
import collections, datetime as dt, gzip, json, os, re, sys

root, days = sys.argv[1], int(sys.argv[2])
since = dt.datetime.now(dt.timezone.utc) - dt.timedelta(days=days)
apk = re.compile(r"^/download/(?:[0-9a-f]{32}/)?([A-Za-z0-9._-]+\.apk)$")


def records(path):
    with open(path, "rb") as f:
        magic = f.read(2)
    opener = gzip.open if magic == b"\x1f\x8b" else open
    with opener(path, "rt", encoding="utf-8", errors="replace") as f:
        text = f.read().strip()
    if not text:
        return
    if text.startswith("["):
        yield from json.loads(text)
        return
    for line in text.splitlines():
        line = line.strip()
        if line.startswith("{"):
            yield json.loads(line)


def when(rec):
    ts = rec.get("timestamp")
    if ts is not None:
        try:
            seconds = float(ts)
            return dt.datetime.fromtimestamp(seconds / 1000 if seconds > 1e11 else seconds, dt.timezone.utc)
        except ValueError:
            return dt.datetime.fromisoformat(str(ts).replace("Z", "+00:00"))
    return dt.datetime.fromisoformat(f"{rec['date']}T{rec['time']}+00:00")


def num(value):
    try:
        return int(value)
    except (TypeError, ValueError):
        return 0


counts = collections.defaultdict(lambda: [0, 0, 0])
files = 0
for base, _, names in os.walk(root):
    for name in names:
        files += 1
        for rec in records(os.path.join(base, name)):
            m = apk.match(rec.get("cs-uri-stem", ""))
            if not m or rec.get("cs-method") != "GET":
                continue
            t = when(rec)
            if t < since:
                continue
            status, sent, size = num(rec.get("sc-status")), num(rec.get("sc-bytes")), num(rec.get("sc-content-len"))
            row = counts[(t.date().isoformat(), m.group(1))]
            if status == 200:
                row[0 if size and sent >= size * 0.99 else 1] += 1
            elif status == 206:
                row[2] += 1

print(f"APK requests in the last {days} days ({files} log files read; requests, not unique people)")
if not counts:
    print("No APK downloads found.")
    sys.exit(0)
print(f"{'date':<10}  {'apk':<40} {'complete':>8} {'partial':>8} {'ranges':>8}")
total = [0, 0, 0]
for (day, name), row in sorted(counts.items()):
    print(f"{day:<10}  {name:<40} {row[0]:>8} {row[1]:>8} {row[2]:>8}")
    total = [a + b for a, b in zip(total, row)]
print(f"{'total':<10}  {'':<40} {total[0]:>8} {total[1]:>8} {total[2]:>8}")
PY
