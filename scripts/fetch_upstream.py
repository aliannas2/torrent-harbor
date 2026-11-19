#!/usr/bin/env python3
"""Fetch and verify pinned source; never build or execute downloaded code.

Inputs come from sources/upstreams.json and the native Git pins in
sources/toolchain-lock.json. Nested gitlinks are classified by the lock's
`gitlinks` policy and checked out at the exact commit recorded by their parent.
"""
import argparse
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
COMMIT = re.compile(r"[0-9a-f]{40}")
# Deferred inputs are locked but belong to a later milestone.
DEFERRED = {"python": "M6 embedded search runtime; not an M2 transfer-core input"}
NATIVE_GIT = ("cmake", "ninja", "zlib", "openssl", "boost", "libtorrent")
GROUPS = {"m2-native": ("qbittorrent", "cmake", "ninja", "qtbase", "qttools", "zlib",
                        "openssl", "boost", "libtorrent")}
FETCH_TIMEOUT = 1800
JOBS = 8


class Refused(SystemExit):
    """Verification failure; the checkout is left untouched."""


def git(*args, cwd=None, timeout=180):
    # Never let fetched content trigger external filters or alternate transports.
    config = ["-c", "protocol.ext.allow=never", "-c", "core.hooksPath=/dev/null",
              "-c", "filter.lfs.smudge=", "-c", "filter.lfs.process=", "-c", "filter.lfs.required=false"]
    return subprocess.check_output(["git", *config, *args], cwd=cwd, text=True,
                                   timeout=timeout, stderr=subprocess.PIPE).strip()


def load_inputs(root=ROOT):
    upstreams = json.loads((root / "sources/upstreams.json").read_text())
    native = json.loads((root / "sources/toolchain-lock.json").read_text())["native"]
    inputs = {}
    for name, entry in upstreams.items():
        if name != "schema_version":
            inputs[name] = dict(entry, name=name, strict=entry.get("role") == "required engine source")
    if native["qbittorrent"]["commit"] != inputs["qbittorrent"]["commit"]:
        raise Refused("qBittorrent pin differs between upstreams.json and toolchain-lock.json")
    for name, entry in native["qt"]["modules"].items():
        inputs[name] = dict(entry, name=name, strict=True)
    for name in NATIVE_GIT:
        inputs[name] = dict(native[name], name=name, strict=True)
    for entry in inputs.values():
        if not COMMIT.fullmatch(entry["commit"]):
            raise Refused(f"{entry['name']}: expected an immutable 40-character commit")
    return inputs


def resolve_url(parent, url):
    """Resolve a .gitmodules URL the way Git does for a superproject remote."""
    if not url.startswith(("./", "../")):
        return url
    base = parent.rstrip("/")
    while url.startswith(("./", "../")):
        if url.startswith("./"):
            url = url[2:]
        else:
            base, url = base.rsplit("/", 1)[0], url[3:]
    return f"{base}/{url}"


def safe_path(path):
    parts = PurePosixPath(path).parts
    if not parts or path.startswith("/") or any(p in ("..", ".git", ".") for p in parts):
        raise Refused(f"Unsafe gitlink path: {path!r}")
    return path


def read_gitlinks(repo, prefix, parent_url):
    """Return {top-relative path: (commit, resolved url)} for gitlinks at HEAD."""
    links = {}
    for record in git("ls-tree", "-r", "-z", "HEAD", cwd=repo).split("\0"):
        if record.startswith("160000 commit "):
            meta, path = record.split("\t", 1)
            links[safe_path(path)] = meta.split()[2]
    if not links:
        return {}
    # Read .gitmodules from the pinned commit, not from a possibly edited worktree.
    try:
        raw = git("config", "--blob", "HEAD:.gitmodules", "-z", "--get-regexp",
                  r"^submodule\..*\.(path|url)$", cwd=repo)
    except subprocess.CalledProcessError:
        raw = ""
    names = {}
    for item in filter(None, raw.split("\0")):
        key, value = item.split("\n", 1)
        section, field = key.rsplit(".", 1)
        names.setdefault(section, {})[field] = value
    urls = {v["path"]: v.get("url") for v in names.values() if "path" in v}
    result = {}
    for path, commit in links.items():
        if not urls.get(path):
            raise Refused(f"Gitlink {prefix}{path} has no .gitmodules URL")
        result[prefix + path] = (commit, resolve_url(parent_url, urls[path]))
    return result


def classify(entry, links):
    policy = entry.get("gitlinks", {})
    required, excluded = policy.get("required", []), policy.get("excluded", {})
    want, skip = {}, {}
    for path, value in links.items():
        if path in excluded:
            skip[path] = value
        elif required == "all" or path in required:
            want[path] = value
        else:
            raise Refused(f"{entry['name']}: unclassified gitlink {path}; review and lock it first")
    return want, skip


def check_url(parent, url):
    scheme = parent.split("://", 1)[0]
    if scheme not in ("https", "file") or url.split("://", 1)[0] != scheme:
        raise Refused(f"Refusing submodule URL {url!r} (parent scheme {scheme})")


def checkout(path, url, commit):
    path.mkdir(parents=True, exist_ok=True)
    git("init", "-q", str(path))
    git("remote", "add", "origin", url, cwd=path)
    git("fetch", "-q", "--depth=1", "--no-tags", "origin", commit, cwd=path, timeout=FETCH_TIMEOUT)
    git("-c", "advice.detachedHead=false", "checkout", "-q", "--detach", "FETCH_HEAD", cwd=path)
    if git("rev-parse", "HEAD", cwd=path) != commit:
        raise Refused(f"Fetched source does not match the pinned commit: {path}")


def is_populated(path):
    return path.is_dir() and any(path.iterdir())


def status(path, strict):
    args = ["status", "--porcelain", "--untracked-files=all", "--ignore-submodules=none"]
    return git(*args, *(["--ignored"] if strict else []), cwd=path)


def verify_repo(path, url, commit, strict, label):
    if path.is_symlink() or not (path / ".git").is_dir() or (path / ".git").is_symlink():
        raise Refused(f"{label}: missing or unexpected checkout at {path}; left untouched")
    if git("remote", "get-url", "origin", cwd=path) != url:
        raise Refused(f"{label}: unexpected origin; left untouched")
    if git("rev-parse", "HEAD", cwd=path) != commit:
        raise Refused(f"{label}: checkout differs from pin; left untouched")
    changes = status(path, strict)
    if changes:
        first = changes.splitlines()[0]
        raise Refused(f"{label}: checkout has changes ({first.strip()}); left untouched")


def walk(entry, top, fetch):
    """Verify (or populate, when fetch=True) the tree and return its provenance report."""
    strict = entry["strict"]
    if not fetch:
        verify_repo(top, entry["url"], entry["commit"], strict, entry["name"])
    report = {"submodules": [], "excluded": []}
    level = [("", top, entry["url"])]
    while level:
        found = {}
        for prefix, repo, url in level:
            found.update(read_gitlinks(repo, prefix, url))
        want, skip = classify(entry, found)
        for path, (commit, url) in sorted(skip.items()):
            if is_populated(top / path):
                raise Refused(f"{entry['name']}: excluded submodule {path} is populated; left untouched")
            report["excluded"].append({"path": path, "commit": commit, "url": url,
                                       "reason": entry["gitlinks"]["excluded"][path]})
        for path, (commit, url) in want.items():
            check_url(entry["url"], url)
            if not fetch and not is_populated(top / path):
                raise Refused(f"{entry['name']}: missing required submodule {path}; left untouched")
        if fetch:
            with ThreadPoolExecutor(JOBS) as pool:
                list(pool.map(lambda item: checkout(top / item[0], item[1][1], item[1][0]),
                              want.items()))
        for path, (commit, url) in sorted(want.items()):
            verify_repo(top / path, url, commit, strict, f"{entry['name']}:{path}")
            report["submodules"].append({"path": path, "commit": commit, "url": url})
        level = [(f"{path}/", top / path, url) for path, (_, url) in want.items()]
    if fetch:
        verify_repo(top, entry["url"], entry["commit"], strict, entry["name"])
    if entry.get("license_file"):
        license_path = top / entry["license_file"]
        if not license_path.is_file() or license_path.is_symlink():
            raise Refused(f"{entry['name']}: license file {entry['license_file']} missing")
        actual = hashlib.sha256(license_path.read_bytes()).hexdigest()
        if actual != entry["license_file_sha256"]:
            raise Refused(f"{entry['name']}: license file hash differs from lock")
        report["license"] = {"file": entry["license_file"], "sha256": actual}
    if not strict:
        ignored = git("status", "--porcelain", "--ignored", cwd=top)
        report["ignored_content"] = [l[3:] for l in ignored.splitlines() if l.startswith("!! ")]
    return report


def ensure(entry, deps, verify_only=False):
    try:
        return _ensure(entry, deps, verify_only)
    except subprocess.CalledProcessError as error:
        detail = (error.stderr or "").strip().splitlines()[-1:] or [str(error)]
        raise Refused(f"{entry['name']}: git failed: {detail[0]}; left untouched") from None
    except subprocess.TimeoutExpired:
        raise Refused(f"{entry['name']}: git timed out; left untouched") from None


def _ensure(entry, deps, verify_only):
    dest = deps / entry["name"]
    base = {"name": entry["name"], "url": entry["url"], "commit": entry["commit"], "path": str(dest)}
    if dest.exists() or dest.is_symlink():
        if dest.is_symlink() or not (dest / ".git").is_dir():
            raise Refused(f"Refusing unexpected dependency path: {dest}")
        return dict(base, action="verified", **walk(entry, dest, fetch=False))
    if verify_only:
        raise Refused(f"{entry['name']}: not present at {dest}")
    deps.mkdir(parents=True, exist_ok=True)
    # Download into a temporary directory so failures never leave a partial checkout.
    tmp = Path(tempfile.mkdtemp(prefix=f".{entry['name']}-", dir=deps))
    try:
        checkout(tmp, entry["url"], entry["commit"])
        report = walk(entry, tmp, fetch=True)
        tmp.rename(dest)
    finally:
        if tmp.exists():
            shutil.rmtree(tmp)
    return dict(base, action="fetched", **report)


def describe(result):
    verb = "Fetched source only" if result["action"] == "fetched" else "Already at pinned source"
    extra = f"; {len(result['submodules'])} submodules, {len(result['excluded'])} excluded"
    if result.get("license"):
        extra += f"; license {result['license']['file']} verified"
    return f"{verb}: {result['path']} ({result['commit']}){extra}"


def main(argv=None):
    inputs = load_inputs()
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("names", nargs="+", metavar="name",
                        choices=sorted([*inputs, *GROUPS, *DEFERRED]),
                        help=f"input or group: {', '.join(sorted([*inputs, *GROUPS]))}")
    parser.add_argument("--verify-only", action="store_true",
                        help="check existing checkouts without network access")
    parser.add_argument("--deps-dir", type=Path, default=ROOT / ".deps",
                        help="source root (default: .deps); never a build tree")
    parser.add_argument("--report", type=Path, help="write JSON provenance report")
    args = parser.parse_args(argv)
    names = []
    for name in args.names:
        if name in DEFERRED:
            parser.error(f"{name} is deferred: {DEFERRED[name]}")
        for item in GROUPS.get(name, (name,)):
            if item not in names:
                names.append(item)
    deps = args.deps_dir.resolve()
    if deps == ROOT / "build" or ROOT / "build" in deps.parents:
        parser.error("dependency sources must stay outside writable build trees")
    results = []
    try:
        for name in names:
            result = ensure(inputs[name], deps, args.verify_only)
            results.append(result)
            print(describe(result))
            if result.get("ignored_content"):
                print(f"Warning: {name} has ignored files outside the pinned source: "
                      f"{', '.join(result['ignored_content'])}", file=sys.stderr)
    finally:
        if args.report:
            args.report.parent.mkdir(parents=True, exist_ok=True)
            args.report.write_text(json.dumps({"schema_version": 1, "deps_dir": str(deps),
                                               "complete": len(results) == len(names),
                                               "requested": names, "results": results}, indent=2) + "\n")


if __name__ == "__main__":
    main()
