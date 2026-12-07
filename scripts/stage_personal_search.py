#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Stage the verified provider scripts for the optional personal APK."""

import argparse
import hashlib
import json
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
MANIFEST_PATH = ROOT / "sources/personal-search.json"


def read_verified(path, expected):
    data = path.read_bytes()
    if hashlib.sha256(data).hexdigest() != expected:
        raise ValueError(f"{path.name} differs from its manifest digest")
    return data


def stage_pack(source, stage, providers):
    checked = []
    for name, entry in providers.items():
        if entry.get("retired"):
            if entry["enabled"]:
                raise ValueError(f"Retired provider is enabled: {name}")
            continue
        if not re.fullmatch(r"[a-z][a-z0-9_]{0,49}", name):
            raise ValueError(f"Invalid provider name: {name}")
        script_dir = ROOT / "sources/search" if entry.get("local") else source
        script = read_verified(script_dir / f"{name}.py", entry["sha256"])
        notice = f"{entry['license']}\n{entry['license_notice']}\n".encode()
        if "license_sha256" in entry:
            license_file = script_dir / f"{name}.LICENSE"
            if entry.get("license_path") == "project:LICENSE":
                license_file = ROOT / "LICENSE"
            license_text = read_verified(license_file, entry["license_sha256"])
            notice += b"\n" + license_text
        checked.append((name, entry["enabled"], script, notice))

    stage.mkdir(parents=True, exist_ok=False)
    assets = stage / "assets/personal-search"
    licenses = assets / "licenses"
    licenses.mkdir(parents=True)
    for name, enabled, script, notice in checked:
        group = assets / ("enabled" if enabled else "disabled")
        group.mkdir(exist_ok=True)
        (group / f"{name}.py").write_bytes(script)
        (licenses / f"{name}.txt").write_bytes(notice)
    return len(checked)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path, help="Directory containing pinned .py and .LICENSE files")
    parser.add_argument("stage", type=Path, help="New stage directory, preferably under build/")
    args = parser.parse_args()
    try:
        providers = json.loads(MANIFEST_PATH.read_text())
        count = stage_pack(args.source, args.stage, providers)
    except (OSError, ValueError) as error:
        parser.error(str(error))
    print(f"Staged {count} personal search providers in {args.stage}")


if __name__ == "__main__":
    main()
