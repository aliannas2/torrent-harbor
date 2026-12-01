#!/usr/bin/env python3
"""Stage the exact provider scripts from the tested Mac installation."""

import argparse
import hashlib
import json
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path, help="Directory containing the provider .py files")
    parser.add_argument("stage", type=Path, help="New stage directory, preferably under build/")
    args = parser.parse_args()
    manifest = Path(__file__).resolve().parents[1] / "sources/personal-search.json"
    providers = json.loads(manifest.read_text())
    checked = []
    for name, entry in providers.items():
        script = args.source / f"{name}.py"
        data = script.read_bytes()
        if hashlib.sha256(data).hexdigest() != entry["sha256"]:
            parser.error(f"{script.name} differs from the tested copy")
        checked.append((script.name, entry["enabled"], data))

    args.stage.mkdir(parents=True, exist_ok=False)
    assets = args.stage / "assets/personal-search"
    for filename, enabled, data in checked:
        group = assets / ("enabled" if enabled else "disabled")
        group.mkdir(parents=True, exist_ok=True)
        (group / filename).write_bytes(data)
    print(f"Staged {len(checked)} personal search providers in {args.stage}")


if __name__ == "__main__":
    main()
