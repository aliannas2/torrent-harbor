#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Offline nova3 search-result protocol fixtures.

`generate` runs the pinned upstream ``novaprinter.prettyPrinter`` (qBittorrent
release-5.3.0) on synthetic records and records its exact stdout bytes.
`check` detects drift: pinned commit, upstream source hashes, emitter bytes,
chunk files and expected-outcome labelling. Consumer expectations are authored
data derived from the pinned C++ source; this tool does not reimplement the C++
parser and never judges them by parsing.
"""
import argparse
import hashlib
import json
import os
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
FIXTURES = ROOT / "tests/fixtures/search-protocol"
INPUTS = "emitter-inputs.json"
OBSERVED = "emitter-observed.json"
EXPECTED = "expected-consumer.json"
# Upstream files whose behaviour the fixtures encode. A hash change means the
# observed bytes or the source-derived expectations need review.
TRACKED_SOURCES = (
    "src/searchengine/nova3/novaprinter.py",
    "src/searchengine/nova3/nova2.py",
    "src/base/search/searchhandler.cpp",
    "src/base/search/searchhandler.h",
    "src/base/utils/bytearray.cpp",
    "src/base/utils/foreignapps.h",
)
# Same interpreter flags SearchHandler passes (foreignapps.h:40-41).
PYTHON_FLAGS = ("-I", "-Xutf8=1")
BASIS = {"observed", "source-derived", "hand-authored"}

DRIVER = r"""
import json, sys
sys.dont_write_bytecode = True
sys.path.insert(0, sys.argv[1])
import novaprinter
for record in json.loads(sys.stdin.read()):
    try:
        novaprinter.prettyPrinter(record)
    except Exception as exc:
        sys.stderr.write(json.dumps({"type": type(exc).__name__, "message": str(exc)}) + "\n")
        sys.exit(3)
"""


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def default_source() -> Path:
    env = os.environ.get("QBT_SOURCE")
    return Path(env) if env else ROOT / ".deps/qbittorrent"


def pinned_commit() -> str:
    return json.loads((ROOT / "sources/upstreams.json").read_text())["qbittorrent"]["commit"]


def verify_source(src: Path) -> dict:
    """Require the pinned commit with unmodified tracked files; return their hashes."""
    if not (src / ".git").exists():
        raise SystemExit(f"qBittorrent source not found at {src}; set QBT_SOURCE or run scripts/fetch_upstream.py")
    head = subprocess.run(["git", "-C", str(src), "rev-parse", "HEAD"], check=True,
                          capture_output=True, text=True).stdout.strip()
    if head != pinned_commit():
        raise SystemExit(f"qBittorrent source at {head}, expected pinned {pinned_commit()}")
    dirty = subprocess.run(["git", "-C", str(src), "status", "--porcelain", "--", *TRACKED_SOURCES],
                           check=True, capture_output=True, text=True).stdout
    if dirty.strip():
        raise SystemExit(f"tracked upstream files modified:\n{dirty}")
    return {rel: sha256((src / rel).read_bytes()) for rel in TRACKED_SOURCES}


def python_version(python: str) -> list:
    out = subprocess.run([python, *PYTHON_FLAGS, "-c", "import sys; print(list(sys.version_info[:3]))"],
                         check=True, capture_output=True, text=True).stdout
    version = json.loads(out)
    if version < [3, 13]:
        raise SystemExit(f"{python} is {version}; pinned nova3 requires Python >= 3.13")
    return version


def run_emitter(python: str, src: Path, records: list) -> dict:
    with tempfile.TemporaryDirectory() as cwd:
        proc = subprocess.run([python, *PYTHON_FLAGS, "-c", DRIVER, str(src.resolve() / "src/searchengine/nova3")],
                              input=json.dumps(records).encode(), capture_output=True, cwd=cwd,
                              env={"PATH": os.environ.get("PATH", ""), "LC_ALL": "C"}, timeout=60)
    error = None
    if proc.returncode == 3:
        error = json.loads(proc.stderr.decode().strip().splitlines()[-1])
    elif proc.returncode != 0:
        raise SystemExit(f"emitter driver failed ({proc.returncode}): {proc.stderr.decode()}")
    return {"exit": proc.returncode, "stdout": proc.stdout, "error": error}


def load(fixtures: Path, name: str):
    return json.loads((fixtures / name).read_text(encoding="utf-8"))


def generate(fixtures: Path, src: Path, python: str) -> dict:
    hashes = verify_source(src)
    version = python_version(python)
    inputs = load(fixtures, INPUTS)
    (fixtures / "streams").mkdir(exist_ok=True)
    cases = []
    for case in inputs["cases"]:
        result = run_emitter(python, src, case["records"])
        entry = {"id": case["id"], "exit": result["exit"], "error": result["error"]}
        if result["stdout"]:
            rel = f"streams/{case['id']}.bin"
            (fixtures / rel).write_bytes(result["stdout"])
            entry.update(stdout=rel, sha256=sha256(result["stdout"]))
        else:
            entry.update(stdout=None, sha256=sha256(b""))
        cases.append(entry)
    observed = {
        "schema_version": 1,
        "basis": "observed",
        "upstream": {"repository": "https://github.com/qbittorrent/qBittorrent.git",
                     "ref": "release-5.3.0", "commit": pinned_commit(), "source_sha256": hashes},
        "emitter": {"module": "src/searchengine/nova3/novaprinter.py", "function": "prettyPrinter",
                    "interpreter_flags": list(PYTHON_FLAGS), "generated_with_python": version},
        "cases": cases,
    }
    (fixtures / OBSERVED).write_text(json.dumps(observed, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    return {"event": "generated", "cases": len(cases)}


def check(fixtures: Path, src: Path, python: str) -> list:
    """Return a list of drift problems (empty when everything matches)."""
    problems = []
    hashes = verify_source(src)
    python_version(python)
    observed = load(fixtures, OBSERVED)
    expected = load(fixtures, EXPECTED)
    inputs = {c["id"]: c for c in load(fixtures, INPUTS)["cases"]}

    if observed["upstream"]["commit"] != pinned_commit():
        problems.append("emitter-observed.json commit differs from sources/upstreams.json")
    for label, recorded in (("observed", observed["upstream"]["source_sha256"]),
                            ("expected", expected["upstream"]["source_sha256"])):
        for rel, digest in hashes.items():
            if recorded.get(rel) != digest:
                problems.append(f"{label} fixtures recorded {rel} sha256 {recorded.get(rel)}, source has {digest}")

    if set(inputs) != {c["id"] for c in observed["cases"]}:
        problems.append("emitter-inputs.json and emitter-observed.json case ids differ")
    streams = {}
    for case in observed["cases"]:
        if case["id"] not in inputs:
            continue
        fresh = run_emitter(python, src, inputs[case["id"]]["records"])
        if fresh["exit"] != case["exit"] or fresh["error"] != case["error"]:
            problems.append(f"{case['id']}: emitter exit/error drifted to {fresh['exit']} {fresh['error']}")
        committed = (fixtures / case["stdout"]).read_bytes() if case["stdout"] else b""
        if sha256(committed) != case["sha256"]:
            problems.append(f"{case['id']}: committed stream does not match recorded sha256")
        if fresh["stdout"] != committed:
            problems.append(f"{case['id']}: emitter output drifted from committed bytes")
        if case["stdout"]:
            streams[case["stdout"]] = committed

    for case in expected["cases"]:
        cid = case.get("id", "?")
        if case.get("input_basis") not in BASIS or case.get("outcome_basis") not in BASIS:
            problems.append(f"{cid}: input_basis/outcome_basis must be one of {sorted(BASIS)}")
        if not case.get("source_refs") and case.get("outcome_basis") == "source-derived":
            problems.append(f"{cid}: source-derived outcome needs source_refs")
        chunks = []
        for chunk in case["chunks"]:
            path = fixtures / chunk["file"]
            if not path.is_file():
                problems.append(f"{cid}: missing chunk {chunk['file']}")
                continue
            data = path.read_bytes()
            if sha256(data) != chunk["sha256"]:
                problems.append(f"{cid}: chunk {chunk['file']} sha256 changed")
            if not isinstance(chunk.get("results_after_chunk"), list):
                problems.append(f"{cid}: chunk {chunk['file']} needs results_after_chunk")
            chunks.append(data)
        if "split_of" in case:
            if case["split_of"] not in streams:
                problems.append(f"{cid}: split_of {case['split_of']} is not an observed emitter stream")
            elif b"".join(chunks) != streams[case["split_of"]]:
                problems.append(f"{cid}: chunks no longer concatenate to {case['split_of']}")
        if case["input_basis"] == "observed" and "split_of" not in case:
            for chunk in case["chunks"]:
                if chunk["file"] not in streams:
                    problems.append(f"{cid}: observed input {chunk['file']} is not an emitter stream")
    return problems


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("command", choices=("generate", "check"))
    parser.add_argument("--qbt-source", type=Path, default=default_source(),
                        help="pinned qBittorrent checkout (default: $QBT_SOURCE or .deps/qbittorrent)")
    parser.add_argument("--python", default=os.environ.get("QBT_SEARCH_PYTHON", sys.executable),
                        help="Python >= 3.13 used to run the upstream emitter")
    parser.add_argument("--fixtures", type=Path, default=FIXTURES)
    args = parser.parse_args(argv)
    src = args.qbt_source.resolve()
    if args.command == "generate":
        print(json.dumps(generate(args.fixtures, src, args.python)))
        return 0
    problems = check(args.fixtures, src, args.python)
    print(json.dumps({"event": "check", "ok": not problems, "problems": problems,
                      "emitter_cases": len(load(args.fixtures, OBSERVED)["cases"]),
                      "consumer_cases": len(load(args.fixtures, EXPECTED)["cases"])}, ensure_ascii=False))
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
