#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Probe the pinned qBittorrent providers on a Mac and save local audit evidence."""

import argparse
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from dataclasses import asdict, dataclass
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
from statistics import median
import subprocess
import tempfile
import time
import unicodedata
from urllib.parse import unquote, urlsplit

ROOT = Path(__file__).resolve().parents[1]
QUERIES = {
    "film": "Sintel 2010",
    "tv": "Cosmos S01E01",
    "linux": "Debian arm64 netinst",
    "anime": "Sousou no Frieren",
    "software": "LibreOffice Linux",
    "music": "Nine Inch Nails The Slip",
}
STARTER = Path("android/app/src/realEngine/assets/search")
NOVA_SOURCE = Path("src/searchengine/nova3")
NOVA_PATCHES = ("0006-android-nova-search.patch", "0007-android-search-provider-policy.patch")
# Use the pinned runner's import and search functions in one process per probe.
# Observing urllib also catches failures that the pinned helpers swallow.
PROBE = """
import json, sys, urllib.parse, urllib.request
sys.path.insert(0, sys.argv[1])
import nova2
counts = {"responses": 0, "errors": 0}
original_open = urllib.request.OpenerDirector.open

def observe(self, *args, **kwargs):
    try:
        response = original_open(self, *args, **kwargs)
    except OSError:
        counts["errors"] += 1
        raise
    if response.getcode() is not None:
        counts["responses"] += 1
    return response

urllib.request.OpenerDirector.open = observe
try:
    engine = nova2.import_engine(sys.argv[2])
    if engine is None:
        sys.exit(3)
    ok = nova2.run_search((engine, urllib.parse.quote(sys.argv[3]), nova2.Category.all))
    sys.exit(0 if ok else 1)
finally:
    print("AUDIT_HTTP " + json.dumps(counts), file=sys.stderr)
"""


@dataclass(frozen=True)
class Row:
    engineName: str
    fileUrl: str
    fileName: str
    fileSize: int
    nbSeeders: int
    nbLeechers: int
    siteUrl: str
    detail: str


def tokens(text):
    folded = unicodedata.normalize("NFKD", text).upper().lower()
    clean = "".join(char for char in folded if not unicodedata.category(char).startswith("M"))
    return tuple(re.findall(r"[^\W_]+", clean))


def match_score(query, title):
    title_tokens = set(tokens(title))
    return sum(
        4 if re.fullmatch(r"s[0-9]{2,}e[0-9]{2,}", token) else
        2 if re.fullmatch(r"(?:19|20)[0-9]{2}", token) else 1
        for token in set(tokens(query)) & title_tokens
    )


def top_matches(query, rows):
    top = rows[:10]
    total = match_score(query, query)
    return {"matched": sum(match_score(query, row.fileName) == total for row in top),
            "sampled": len(top)}


def int_field(value, default):
    try:
        parsed = int(value)
        if not -(2**63) <= parsed < 2**63:
            return default
        return parsed
    except ValueError:
        return default


def parse_rows(provider, stdout):
    rows = []
    for line in stdout.split("\n"):
        fields = line.strip().split("|")
        if len(fields) < 6:
            continue
        link, name, size, seeds, leechers, site, detail, *_ = (part.strip() for part in [*fields, ""])
        rows.append(Row(provider, link, unquote(name), int_field(size, 0),
                        int_field(seeds, -1), int_field(leechers, -1), site, detail))
    return rows


def link_kind(row):
    try:
        uri = urlsplit(row.fileUrl)
    except ValueError:
        return "other"
    if uri.scheme == "magnet":
        return "magnet"
    if row.detail and unquote(row.fileUrl) == unquote(row.detail):
        return "detail"
    if uri.scheme in {"http", "https"}:
        return "torrent" if unquote(uri.path).lower().endswith(".torrent") else "other_http"
    return "other"


def probe(python, runner, output, provider, query_id, timeout):
    files = output / provider
    files.mkdir(exist_ok=True)
    start = time.monotonic()
    with tempfile.TemporaryDirectory(dir=output) as profile:
        env = {key: value for key, value in os.environ.items() if key.lower() != "qbt_socks_proxy"}
        env.update(HOME=profile, XDG_CONFIG_HOME=profile, TMPDIR=profile)
        try:
            result = subprocess.run(
                [python, "-I", "-B", "-X", "utf8", "-c", PROBE, runner, provider, QUERIES[query_id]],
                cwd=profile, env=env, capture_output=True, timeout=timeout,
            )
            stdout, stderr, exit_code = result.stdout, result.stderr, result.returncode
        except subprocess.TimeoutExpired as error:
            stdout, stderr, exit_code = error.stdout or b"", error.stderr or b"", None
    elapsed_ms = round((time.monotonic() - start) * 1000)
    (files / (query_id + ".out")).write_bytes(stdout)
    (files / (query_id + ".err")).write_bytes(stderr)
    return measure_probe(provider, query_id, stdout, stderr, exit_code, elapsed_ms)


def measure_probe(provider, query_id, stdout, stderr, exit_code, elapsed_ms):
    emitted = parse_rows(provider, stdout.decode("utf-8", errors="replace"))
    # Unconfigured Jackett deliberately prints configuration diagnostics as Nova rows.
    rows = [row for row in emitted if not (
        provider == "jackett" and row.fileUrl == row.siteUrl and row.fileName.startswith("Jackett:")
    )]
    diagnostics = len(emitted) - len(rows)
    counts = {"responses": 0, "errors": 0}
    for line in stderr.splitlines():
        if line.startswith(b"AUDIT_HTTP "):
            counts = json.loads(line.removeprefix(b"AUDIT_HTTP "))
    if exit_code is None:
        status = "timeout"
    elif exit_code == 3:
        status = "import_error"
    elif diagnostics and not rows:
        status = "configuration_error"
    elif exit_code != 0 or (counts["errors"] and not rows):
        status = "error"
    elif counts["errors"]:
        status = "partial"
    elif counts["responses"] or rows:
        status = "reachable"
    else:
        status = "unconfirmed"
    metrics = {"status": status, "ms": elapsed_ms, **counts, "rows": len(rows), "diagnostics": diagnostics,
               "known_seeds": sum(row.nbSeeders >= 0 for row in rows),
               "link_kinds": dict(Counter(map(link_kind, rows))),
               "top10": top_matches(QUERIES[query_id], rows)}
    return rows, metrics


def prepare_runner(source, personal, destination, manifest_path, selected=()):
    pin = json.loads((ROOT / "sources/upstreams.json").read_text())["qbittorrent"]["commit"]
    revision = subprocess.check_output(["git", "-C", source, "rev-parse", "HEAD"], text=True).strip()
    if revision != pin:
        raise ValueError("qBittorrent source checkout differs from the lock")
    destination.mkdir(parents=True)
    # Read the exact Git objects. A dirty or untracked local provider cannot enter this runner.
    for filename in ("nova2.py", "novaprinter.py", "helpers.py", "socks.py"):
        (destination / filename).write_bytes(subprocess.check_output(
            ["git", "-C", source, "show", f"{pin}:{NOVA_SOURCE / filename}"]))
    engines = destination / "engines"
    engines.mkdir()
    manifest = {name: entry for name, entry in json.loads(manifest_path.read_text()).items()
                if not entry.get("retired")}
    starter = sorted((ROOT / STARTER).glob("*.py"))
    bundled = {path.stem: path for path in [*starter, ROOT / STARTER / "catalog/debian.py"]}
    if overlaps := manifest.keys() & bundled.keys():
        raise ValueError(f"Personal providers would shadow bundled providers: {sorted(overlaps)}")
    names = set(selected) if selected else manifest.keys() | bundled.keys()
    if unknown := names - (manifest.keys() | bundled.keys()):
        raise ValueError(f"Unknown or retired audit providers: {sorted(unknown)}")
    for name in sorted(names & manifest.keys()):
        if not re.fullmatch(r"[a-z][a-z0-9_]{0,49}", name):
            raise ValueError(f"Invalid provider name: {name}")
        metadata = manifest[name]
        script_dir = ROOT / "sources/search" if metadata.get("local") else personal
        data = (script_dir / f"{name}.py").read_bytes()
        if hashlib.sha256(data).hexdigest() != metadata["sha256"]:
            raise ValueError(f"{name} differs from {manifest_path.name}")
        (engines / f"{name}.py").write_bytes(data)
    for name in names & bundled.keys():
        path = bundled[name]
        shutil.copyfile(path, engines / path.name)
    # Use the same starter defaults as PythonRuntime; the catalog is opt-in.
    runtime = (ROOT / "android/app/src/main/kotlin/org/qbittorrent/android/engine/PythonRuntime.kt").read_text()
    starter_defaults = re.search(r'private val bundledProviders = listOf\(([^)]*)\)', runtime)
    if starter_defaults is None:
        raise ValueError("Cannot read Android bundled provider defaults")
    enabled = set(re.findall(r'"([a-z][a-z0-9_]*)"', starter_defaults[1]))
    enabled |= {name for name, entry in manifest.items() if entry["enabled"]}
    return sorted(names), sorted(names & enabled)


def apply_android_nova_patches(tree, revision):
    """Replay the Android Nova patches against the pinned files in an isolated tree."""
    env = dict(os.environ, GIT_CEILING_DIRECTORIES=str(tree.parent))
    for name in NOVA_PATCHES:
        relative = Path("native/patches/qbittorrent") / name
        patch = ((ROOT / relative).read_bytes() if revision == "working-tree" else
                 subprocess.check_output(["git", "-C", ROOT, "show", f"{revision}:{relative}"]))
        subprocess.run(["git", "apply", f"--include={NOVA_SOURCE}/*.py", "-"],
                       cwd=tree, input=patch, env=env, check=True)
    nova = tree / NOVA_SOURCE / "nova2.py"
    source = nova.read_text()
    android_dispatch = 'if sys.platform == "android":'
    if source.count(android_dispatch) != 1:
        raise ValueError("Expected one Android Nova dispatch branch")
    # Select Android's branch without changing sys.platform for Python or provider imports.
    nova.write_text(source.replace(android_dispatch, "if True:"))


def audit_android_search(python, runner, providers, query, timeout, output, index):
    env = {key: value for key, value in os.environ.items() if key.lower() != "qbt_socks_proxy"}
    with tempfile.TemporaryDirectory(dir=output) as profile:
        env.update(HOME=profile, XDG_CONFIG_HOME=profile, TMPDIR=profile)
        start = time.monotonic()
        try:
            result = subprocess.run(
                [python, "-I", "-B", "-X", "utf8", runner / "nova2.py", ",".join(providers), "all", query],
                cwd=profile, env=env, capture_output=True, timeout=timeout,
            )
            stdout, stderr, exit_code = result.stdout, result.stderr, result.returncode
        except subprocess.TimeoutExpired as error:
            stdout, stderr, exit_code = error.stdout or b"", error.stderr or b"", None
        elapsed_ms = round((time.monotonic() - start) * 1000)
    (output / f"job-{index}.out").write_bytes(stdout)
    (output / f"job-{index}.err").write_bytes(stderr)
    return {"query": query, "ms": elapsed_ms, "exit_code": exit_code,
            "rows": len(parse_rows("", stdout.decode("utf-8", errors="replace")))}


def summarize(providers, probes):
    reports = {}
    for provider in providers:
        checks = [probes[provider, query][1] for query in QUERIES]
        reports[provider] = {
            "statuses": dict(Counter(check["status"] for check in checks)),
            "rows": sum(check["rows"] for check in checks),
            "known_seeds": sum(check["known_seeds"] for check in checks),
            "median_ms": median(check["ms"] for check in checks),
            "links": dict(sum((Counter(check["link_kinds"]) for check in checks), Counter())),
            "queries": {query: probes[provider, query][1] for query in QUERIES},
        }
    return reports


def ranking_input(enabled, probes):
    # Replay a completed snapshot in provider order using the screen's row cap.
    comparison = []
    for query_id, query in QUERIES.items():
        rows = [row for provider in enabled for row in probes[provider, query_id][0]][:5000]
        results = [asdict(row) for row in rows]
        for result in results:
            del result["detail"]
        comparison.append({"id": query_id, "query": query, "results": results})
    return comparison


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=ROOT / ".deps/qbittorrent")
    parser.add_argument("--python", type=Path, required=True, help="Pinned host CPython executable")
    parser.add_argument("--personal-dir", type=Path, required=True)
    parser.add_argument("--manifest", type=Path, default=ROOT / "sources/personal-search.json")
    parser.add_argument("--provider", action="append", default=[], help="Audit only this provider (repeatable)")
    parser.add_argument("--output", type=Path, default=ROOT / "build/f2/audit")
    parser.add_argument("--timeout", type=int, default=25)
    parser.add_argument("--workers", type=int, default=6)
    parser.add_argument("--android-runner", metavar="REVISION",
                        help="Time aggregate Android Nova jobs from a Git revision or working-tree")
    parser.add_argument("--query", action="append", help="Aggregate search query (repeatable)")
    args = parser.parse_args()
    if args.query and not args.android_runner:
        parser.error("--query requires --android-runner")
    version = subprocess.check_output([args.python.resolve(), "--version"], text=True).strip()
    python_pin = json.loads((ROOT / "sources/toolchain-lock.json").read_text())["native"]["python"]
    # The native Python pin is separate from the tooling host Python.
    if version != f"Python {python_pin['version']}":
        parser.error(f"Expected the pinned CPython, got {version}")
    # Fail once on a broken host build, instead of attributing it to every provider.
    subprocess.run([args.python.resolve(), "-I", "-B", "-c",
                    "import ssl; assert ssl.create_default_context().get_ca_certs()"], check=True)
    if args.timeout <= 0 or args.workers <= 0:
        parser.error("--timeout and --workers must be positive")
    output = args.output.resolve()
    if not output.is_relative_to(ROOT / "build"):
        parser.error("Keep raw audit output under build/")
    output.mkdir(parents=True, mode=0o700)
    if args.android_runner:
        with tempfile.TemporaryDirectory(dir=output) as tmp:
            tree = Path(tmp)
            runner = tree / NOVA_SOURCE
            try:
                providers, enabled = prepare_runner(args.source.resolve(), args.personal_dir, runner,
                                                    args.manifest, args.provider)
                apply_android_nova_patches(tree, args.android_runner)
            except (OSError, ValueError, subprocess.CalledProcessError) as error:
                parser.error(str(error))
            selected = providers if args.provider else enabled
            queries = args.query or QUERIES.values()
            jobs = [audit_android_search(args.python.resolve(), runner, selected, query,
                                         args.timeout, output, index)
                    for index, query in enumerate(queries, 1)]
        report = {"python": version, "android_runner": args.android_runner,
                  "providers": selected, "jobs": jobs}
        (output / "android-timings.json").write_text(json.dumps(report, indent=2) + "\n")
        print(json.dumps(report, indent=2))
        return

    with tempfile.TemporaryDirectory(dir=output) as tmp, ThreadPoolExecutor(args.workers) as pool:
        runner = Path(tmp) / "nova3"
        try:
            providers, enabled = prepare_runner(args.source.resolve(), args.personal_dir, runner,
                                                args.manifest, args.provider)
        except (OSError, ValueError) as error:
            parser.error(str(error))
        # Run queries for a provider sequentially to avoid bursts against a single endpoint.
        def audit_provider(provider):
            return {(provider, query): probe(args.python.resolve(), runner, output,
                                              provider, query, args.timeout) for query in QUERIES}

        probes = {key: value for result in pool.map(audit_provider, providers)
                  for key, value in result.items()}
    report = {"python": version, "enabled_providers": enabled, "queries": QUERIES,
              "providers": summarize(providers, probes)}
    (output / "aggregates.json").write_text(json.dumps(report, indent=2) + "\n")
    (output / "ranking-input.json").write_text(json.dumps(ranking_input(enabled, probes)) + "\n")
    print(f"Saved {len(probes)} probes and aggregate metrics under {output}")


if __name__ == "__main__":
    main()
