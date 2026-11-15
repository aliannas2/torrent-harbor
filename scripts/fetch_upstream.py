#!/usr/bin/env python3
"""Fetch pinned source; never build or execute downloaded code."""
import argparse
import json
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]


def git(*args, cwd=None):
    return subprocess.check_output(
        ["git", *args], cwd=cwd, text=True, timeout=180
    ).strip()


def main():
    lock = json.loads((ROOT / "sources/upstreams.json").read_text())
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("name", choices=[k for k in lock if k != "schema_version"])
    args = parser.parse_args()
    entry = lock[args.name]
    pin = entry["commit"]
    if not re.fullmatch(r"[0-9a-f]{40}", pin):
        raise SystemExit("Expected an immutable 40-character commit")
    deps = ROOT / ".deps"
    deps.mkdir(exist_ok=True)
    dest = deps / args.name
    if dest.exists():
        if dest.is_symlink() or not (dest / ".git").is_dir():
            raise SystemExit(f"Refusing unexpected dependency path: {dest}")
        if git("rev-parse", "HEAD", cwd=dest) != pin:
            raise SystemExit(f"Existing checkout differs from pin; left untouched: {dest}")
        if git("status", "--porcelain", "--untracked-files=all", cwd=dest):
            raise SystemExit(f"Existing checkout has changes; left untouched: {dest}")
        if git("remote", "get-url", "origin", cwd=dest) != entry["url"]:
            raise SystemExit("Existing checkout has an unexpected origin")
        print(f"Already at pinned source: {dest} ({pin})")
        return
    # Download into a temporary directory so failures never leave a partial checkout.
    tmp = Path(tempfile.mkdtemp(prefix=f".{args.name}-", dir=deps))
    try:
        git("init", "-q", str(tmp))
        git("remote", "add", "origin", entry["url"], cwd=tmp)
        git("fetch", "--depth=1", "origin", pin, cwd=tmp)
        git("-c", "advice.detachedHead=false", "checkout", "--detach", "FETCH_HEAD", cwd=tmp)
        if git("rev-parse", "HEAD", cwd=tmp) != pin:
            raise SystemExit("Fetched source does not match the pinned commit")
        tmp.rename(dest)
    finally:
        if tmp.exists():
            shutil.rmtree(tmp)
    print(f"Fetched source only: {dest} ({pin})")


if __name__ == "__main__":
    main()
