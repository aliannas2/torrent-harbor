#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""M2-android-libtorrent: shared libtorrent 2.0.14 for arm64-v8a / API 30.

Requires the project-local host tools (scripts/host_tools.py ndk ninja cmake) and the staged
OpenSSL prefix (scripts/android_libs.py all). libtorrent and Boost are exported with `git archive`
from the verified .deps checkouts *including their required nested sources* (libtorrent
deps/try_signal, Boost's module gitlinks); the checkouts stay untouched. Outputs go below ignored
build/m2-android/:
  boost/arm64-v8a       Boost 1.88.0 header subset + CMake package (static helper archives only)
  libtorrent/arm64-v8a  libtorrent-rasterbar.so, headers, CMake package, notices
Steps: boost, libtorrent, inventory, consumer, sources (or all). Nothing is run on a device.
"""
import argparse
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))
import android_libs as libs  # noqa: E402
import fetch_upstream  # noqa: E402
import host_tools  # noqa: E402
from android_libs import (ABI, API, CMAKE, JOBS, NDK_BIN, NINJA, OUT, PREFIX, SRC, WORK,
                          elf_problems, elf_report, fresh, leaked_paths, record, rel,
                          run)  # noqa: E402

LOCK = host_tools.LOCK
LT_VERSION = LOCK["libtorrent"]["version"]
BOOST_VERSION = LOCK["boost"]["version"]
BOOST_PREFIX = OUT / "boost" / ABI
LT_PREFIX = OUT / "libtorrent" / ABI
LIBRARY = "libtorrent-rasterbar.so"
CXX_RUNTIME = "libc++_shared.so"
CXX_STANDARD = str(LOCK["common_build"]["cxx_standard"])
BOOST_CMAKE_DIR = BOOST_PREFIX / f"lib/cmake/Boost-{BOOST_VERSION}"
LT_CMAKE_DIR = LT_PREFIX / "lib/cmake/LibtorrentRasterbar"
# Boost libraries included directly by libtorrent 2.0.14 (src/, include/, deps/try_signal) and by
# qBittorrent 5.3.0 (src/: circular_buffer, multi_index); Boost's CMake adds their dependencies.
BOOST_LIBRARIES = ("asio", "circular_buffer", "config", "crc", "date_time", "functional",
                   "intrusive", "logic", "multi_index", "multiprecision", "optional", "pool",
                   "predef", "range", "smart_ptr", "system", "utility", "variant")
# Project libraries libtorrent-rasterbar.so must need, besides libc++_shared and NDK libraries.
EXPECTED_NEEDED = {"libssl_3.so", "libcrypto_3.so"}
# libtorrent feature options: lock build_policy plus deprecated-functions=OFF, which qBittorrent's
# upstream CI uses for every libtorrent build (.github/workflows/ci_*.yaml).
LT_OPTIONS = {"BUILD_SHARED_LIBS": "ON", "static_runtime": "OFF", "encryption": "ON",
              "gnutls": "OFF", "dht": "ON", "exceptions": "ON", "deprecated-functions": "OFF",
              "build_tests": "OFF", "build_examples": "OFF", "build_tools": "OFF",
              "python-bindings": "OFF", "python-egg-info": "OFF"}
# Public definitions the installed package must (not) export to consumers.
REQUIRED_DEFINES = {"TORRENT_USE_OPENSSL", "TORRENT_USE_LIBCRYPTO", "TORRENT_SSL_PEERS",
                    "TORRENT_LINKING_SHARED", "TORRENT_NO_DEPRECATE", "BOOST_ASIO_ENABLE_CANCELIO",
                    "BOOST_ASIO_NO_DEPRECATED"}
FORBIDDEN_DEFINES = {"TORRENT_DISABLE_ENCRYPTION", "TORRENT_DISABLE_DHT", "TORRENT_USE_GNUTLS",
                     "TORRENT_USE_LIBGCRYPT", "TORRENT_EXPORT_EXTRA", "TORRENT_USE_ASSERTS"}
# Internal (hidden) symbols in .symtab proving encryption and try_signal were compiled in.
COMPILED_IN = {"encryption": r"libtorrent::dh_key_exchange::", "rc4": r"libtorrent::rc4_handler::",
               "ssl_streams": r"libtorrent::ssl_stream<", "try_signal": r"sig::detail::"}
# OpenSSL functions libtorrent-rasterbar.so must import dynamically (TLS, host-name check,
# TORRENT_USE_LIBCRYPTO hashing, CSPRNG). Symbol versions are stripped before comparing.
OPENSSL_IMPORTS = ("SSL_CTX_new", "SSL_connect", "SSL_CTX_set_verify", "X509_check_host",
                   "SHA1_Init", "SHA256_Init", "RAND_bytes")


def prefix_flags():
    prefix_map = f"-ffile-prefix-map={ROOT}=."
    return [f"-DCMAKE_C_FLAGS={prefix_map}", f"-DCMAKE_CXX_FLAGS={prefix_map}",
            f"-DCMAKE_CXX_STANDARD={CXX_STANDARD}", "-DCMAKE_CXX_STANDARD_REQUIRED=ON",
            f"-DCMAKE_IGNORE_PREFIX_PATH={';'.join(host_tools.FOREIGN_PREFIXES)}",
            "-DCMAKE_FIND_USE_PACKAGE_REGISTRY=OFF",
            "-DCMAKE_FIND_USE_SYSTEM_PACKAGE_REGISTRY=OFF",
            "-DFETCHCONTENT_FULLY_DISCONNECTED=ON"]


def openssl_flags():
    lib = PREFIX / "lib"
    return [f"-DOPENSSL_ROOT_DIR={PREFIX}", f"-DOPENSSL_INCLUDE_DIR={PREFIX}/include",
            f"-DOPENSSL_SSL_LIBRARY={lib}/libssl_3.so",
            f"-DOPENSSL_CRYPTO_LIBRARY={lib}/libcrypto_3.so", "-DOPENSSL_USE_STATIC_LIBS=OFF"]


def require_inputs():
    libs.require_toolchain()
    manifest = json.loads(libs.MANIFEST.read_text()) if libs.MANIFEST.exists() else {}
    if "inventory" not in manifest or not (PREFIX / "lib/libssl_3.so").is_file():
        raise SystemExit("Staged OpenSSL missing; run scripts/android_libs.py all first")


# --- Source export -----------------------------------------------------------------------

def export_tree(name):
    """Export a verified checkout and every required nested checkout; return (dest, report)."""
    entry = fetch_upstream.load_inputs()[name]
    deps = ROOT / ".deps"
    report = fetch_upstream.ensure(entry, deps, verify_only=True)
    dest = SRC / name
    fresh(dest)
    repos = [("", report["commit"])] + [(s["path"], s["commit"]) for s in report["submodules"]]
    for path, commit in repos:
        source = deps / name / path if path else deps / name
        target = dest / path if path else dest
        target.mkdir(parents=True, exist_ok=True)
        archive = subprocess.run(["git", "-C", str(source), "archive", "--format=tar", commit],
                                 stdout=subprocess.PIPE, check=True).stdout
        subprocess.run(["tar", "-x", "-C", str(target)], input=archive, check=True)
    problems = export_problems(dest, report)
    if problems:
        raise SystemExit(f"{name}: export incomplete:\n  " + "\n  ".join(problems))
    return dest, entry, {"commit": report["commit"], "nested_exported": len(repos) - 1,
                         "nested": {s["path"]: s["commit"] for s in report["submodules"]},
                         "excluded": sorted(e["path"] for e in report["excluded"]),
                         "license_sha256": report["license"]["sha256"]}


def export_problems(dest, report):
    problems = []
    for sub in report["submodules"]:
        path = dest / sub["path"]
        if not path.is_dir() or not any(p.name != ".git" for p in path.iterdir()):
            problems.append(f"required nested source {sub['path']} not exported")
    for excluded in report["excluded"]:
        path = dest / excluded["path"]
        if path.is_dir() and any(path.iterdir()):
            problems.append(f"excluded nested source {excluded['path']} is populated")
    return problems


# --- Builds ------------------------------------------------------------------------------

def step_boost(args):
    require_inputs()
    src, entry, provenance = export_tree("boost")
    work = WORK / "boost"
    fresh(work, BOOST_PREFIX)
    # Boost's install rules do not separate headers from compiled targets; asio pulls in the
    # compiled Context and Date_Time helpers. Building them static keeps every Boost .so out of
    # the prefix (libtorrent links only Boost::headers; checked by inventory and consumer).
    configure = [CMAKE, "--log-level=VERBOSE", "-S", src, "-B", work, *libs.toolchain_flags(),
                 *prefix_flags(), f"-DCMAKE_INSTALL_PREFIX={BOOST_PREFIX}",
                 f"-DBOOST_INCLUDE_LIBRARIES={';'.join(BOOST_LIBRARIES)}",
                 "-DBUILD_SHARED_LIBS=OFF", "-DBUILD_TESTING=OFF",
                 "-DBOOST_INSTALL_LAYOUT=system", "-DBOOST_ENABLE_MPI=OFF",
                 "-DBOOST_ENABLE_PYTHON=OFF"]
    out = run("boost", configure, capture=True)
    added = sorted(set(re.findall(r"Adding Boost (?:library|dependency) (\w+)", out)))
    if "BoostFetch" in out or "Fetching" in out:
        raise SystemExit("boost: configure attempted a download (BoostFetch)")
    run("boost", [CMAKE, "--build", work, "--parallel", JOBS])
    run("boost", [CMAKE, "--install", work])
    notices = BOOST_PREFIX / "share/licenses/boost"
    notices.mkdir(parents=True, exist_ok=True)
    shutil.copy2(src / entry["license_file"], notices / entry["license_file"])
    archives = sorted(p.name for p in (BOOST_PREFIX / "lib").glob("*.a"))
    record("boost", {"source": provenance, "prefix": rel(BOOST_PREFIX),
                     "included": list(BOOST_LIBRARIES), "configured_libraries": added,
                     "static_archives_not_linked": archives,
                     "configure": [libs.scrub(str(a)) for a in configure[2:]]})


def step_libtorrent(args):
    require_inputs()
    if not (BOOST_CMAKE_DIR / "BoostConfig.cmake").is_file():
        raise SystemExit("Boost prefix missing; run scripts/android_libtorrent.py boost first")
    src, entry, provenance = export_tree("libtorrent")
    work = WORK / "libtorrent"
    fresh(work, LT_PREFIX)
    configure = [CMAKE, "-S", src, "-B", work, *libs.toolchain_flags(), *prefix_flags(),
                 f"-DCMAKE_INSTALL_PREFIX={LT_PREFIX}", "-DCMAKE_EXPORT_COMPILE_COMMANDS=ON",
                 *[f"-D{k}={v}" for k, v in LT_OPTIONS.items()],
                 f"-DBoost_DIR={BOOST_CMAKE_DIR}", "-DBoost_NO_SYSTEM_PATHS=ON",
                 f"-DCMAKE_FIND_ROOT_PATH={BOOST_PREFIX};{PREFIX}", *openssl_flags()]
    out = run("libtorrent", configure, capture=True)
    cache = (work / "CMakeCache.txt").read_text()
    summary = feature_summary(out)
    problems = cache_problems(cache) + summary_problems(summary)
    if problems:
        raise SystemExit("libtorrent configure policy mismatch:\n  " + "\n  ".join(problems))
    run("libtorrent", [CMAKE, "--build", work, "--parallel", JOBS, "--verbose"])
    run("libtorrent", [CMAKE, "--install", work])
    notices = LT_PREFIX / "share/licenses/libtorrent"
    notices.mkdir(parents=True, exist_ok=True)
    for notice in ("LICENSE", "COPYING", "deps/try_signal/LICENSE"):
        shutil.copy2(src / notice, notices / notice.replace("/", "__"))
    flags = compile_flags(work / "compile_commands.json")
    record("libtorrent", {"source": provenance, "prefix": rel(LT_PREFIX),
                          "options": LT_OPTIONS, "resolved": resolved_cache(cache),
                          "feature_summary": summary,
                          "compile_flags_sample": flags,
                          "configure": [libs.scrub(str(a)) for a in configure[1:]]})


CACHE_KEYS = ("OPENSSL_SSL_LIBRARY", "OPENSSL_CRYPTO_LIBRARY", "OPENSSL_INCLUDE_DIR",
              "Boost_DIR", "boost_headers_DIR", "HAVE_CXX_ATOMICS_WITHOUT_LIB",
              "HAVE_CXX_ATOMICS64_WITHOUT_LIB", "GnuTLS_DIR", "GNUTLS_LIBRARY", "CMAKE_CXX_STANDARD")


def cache_value(cache, key):
    return (re.findall(rf"^{re.escape(key)}:\w+=(.*)$", cache, re.M) or [None])[0]


def resolved_cache(cache):
    return {k: libs.scrub(v) for k in CACHE_KEYS if (v := cache_value(cache, k)) is not None}


def cache_problems(cache, prefix=PREFIX, boost=BOOST_PREFIX):
    problems = []
    for key, want in LT_OPTIONS.items():
        got = cache_value(cache, key)
        if got != want:
            problems.append(f"option {key}: {got} != {want}")
    for key, want in (("OPENSSL_SSL_LIBRARY", f"{prefix}/lib/libssl_3.so"),
                      ("OPENSSL_CRYPTO_LIBRARY", f"{prefix}/lib/libcrypto_3.so"),
                      ("OPENSSL_INCLUDE_DIR", f"{prefix}/include"),
                      ("CMAKE_CXX_STANDARD", CXX_STANDARD)):
        if cache_value(cache, key) != want:
            problems.append(f"{key}: {cache_value(cache, key)} != {want}")
    for key in ("Boost_DIR", "boost_headers_DIR"):
        if not (cache_value(cache, key) or "").startswith(f"{boost}/"):
            problems.append(f"{key} outside the Boost prefix: {cache_value(cache, key)}")
    if cache_value(cache, "HAVE_CXX_ATOMICS_WITHOUT_LIB") != "1":
        problems.append("libatomic would be required (std::atomic check failed)")
    gnutls = cache_value(cache, "GNUTLS_LIBRARY")
    if gnutls and not gnutls.endswith("NOTFOUND"):
        problems.append(f"GnuTLS was found: {cache_value(cache, 'GNUTLS_LIBRARY')}")
    return problems


def feature_summary(out):
    """Parse CMake feature_summary() sections ("The following features have been enabled:")."""
    result, section = {}, None
    for line in out.splitlines():
        if m := re.match(r"^-- The following (.+?) ha(?:ve|s) been (\w+):", line):
            section = f"{m.group(1)} {m.group(2)}"
        elif section and (m := re.match(r"^ \* ([^,\s]+)", line)):
            result.setdefault(section, []).append(m.group(1))
        elif section and line.strip() and not line.startswith(" "):
            section = None
    return result


def summary_problems(summary):
    want = {"features enabled": {"BUILD_SHARED_LIBS", "encryption", "dht"},
            "features disabled": {"gnutls", "deprecated-functions", "static_runtime"},
            "RECOMMENDED packages found": {"OpenSSL"}, "REQUIRED packages found": {"Boost"}}
    problems = [f"feature summary '{k}' lacks {sorted(v - set(summary.get(k, [])))}"
                for k, v in want.items() if not v <= set(summary.get(k, []))]
    found = {p for k, v in summary.items() if "found" in k and "not" not in k for p in v}
    if found & {"GnuTLS", "LibGcrypt"}:
        problems.append(f"alternative crypto backend found: {sorted(found)}")
    return problems


def compile_flags(path):
    """Flags of one representative libtorrent compile (session_impl.cpp), paths scrubbed."""
    for item in json.loads(path.read_text()):
        if item["file"].endswith("src/session_impl.cpp"):
            words, keep = item["command"].split()[1:], []
            for i, word in enumerate(words):
                if word == "-isystem":
                    keep.append(f"-isystem {words[i + 1]}")
                elif word.startswith(("-D", "-std", "-O", "-g", "-f", "--target", "-W", "-I")) \
                        and not word.startswith("-Wno-"):
                    keep.append(word)
            return [libs.scrub(w) for w in keep]
    return []


# --- Inspection --------------------------------------------------------------------------

def project_needed(report):
    return {n for n in report["needed"] if n not in libs.SYSTEM_NEEDED and n != CXX_RUNTIME}


def lt_elf_problems(name, report, expected):
    problems = elf_problems(name, report)
    if project_needed(report) != expected:
        problems.append(f"{name}: NEEDED {report['needed']} (project libs "
                        f"{sorted(project_needed(report))} != {sorted(expected)})")
    if CXX_RUNTIME not in report["needed"]:
        problems.append(f"{name}: does not use the shared C++ runtime {CXX_RUNTIME}")
    if any(re.match(r"lib(z|boost_\w+|ssl|crypto|atomic)\.so", n) for n in report["needed"]):
        problems.append(f"{name}: depends on a system/unstaged library: {report['needed']}")
    return problems


def symbols(path, dynamic):
    nm = NDK_BIN / "llvm-nm"
    args = [nm, "-C", "--defined-only"] if not dynamic else [nm, "-D"]
    return run("lt-inventory", [*args, path], capture=True)


def symbol_problems(symtab, dynsym):
    problems = []
    compiled = {k: bool(re.search(p, symtab)) for k, p in COMPILED_IN.items()}
    problems += [f"not compiled in: {k}" for k, v in compiled.items() if not v]
    undefined = dict(re.findall(r"^\s+U ([^@\s]+)(?:@(\S+))?$", dynsym, re.M))
    problems += [f"OpenSSL import missing: {s}" for s in OPENSSL_IMPORTS if s not in undefined]
    versions = {}
    for version in undefined.values():
        versions[version or "unversioned"] = versions.get(version or "unversioned", 0) + 1
    return compiled, versions, problems


def package_problems(targets, config):
    problems = []
    defines = set(re.findall(r"INTERFACE_COMPILE_DEFINITIONS \"([^\"]*)\"", targets)[0]
                  .split(";")) if "INTERFACE_COMPILE_DEFINITIONS" in targets else set()
    links = (re.findall(r"INTERFACE_LINK_LIBRARIES \"([^\"]*)\"", targets) or [""])[0]
    missing = sorted(REQUIRED_DEFINES - defines)
    present = sorted(FORBIDDEN_DEFINES & defines)
    if missing:
        problems.append(f"package lacks definitions {missing}")
    if present:
        problems.append(f"package exports forbidden definitions {present}")
    if set(links.split(";")) != {"Threads::Threads", "OpenSSL::SSL", "Boost::headers"}:
        problems.append(f"package link interface {links!r}")
    deps = re.findall(r"^find_dependency\((.+)\)$", config, re.M)
    if sorted(deps) != ["Boost", "OpenSSL", "Threads"]:
        problems.append(f"package find_dependency calls {deps}")
    return sorted(defines), links, deps, problems


def step_inventory(args):
    problems = []
    path = LT_PREFIX / "lib" / LIBRARY
    if not path.is_file() or path.is_symlink():
        raise SystemExit(f"{LIBRARY}: missing or not a regular file; run the libtorrent step")
    lib_files = sorted(p.name for p in (LT_PREFIX / "lib").iterdir() if not p.is_dir())
    if lib_files != [LIBRARY]:
        problems.append(f"unexpected files in lib/: {lib_files}")
    report = dict(elf_report("lt-inventory", path), size=path.stat().st_size)
    problems += lt_elf_problems(LIBRARY, report, EXPECTED_NEEDED)
    leaks = leaked_paths(path)
    if leaks:
        problems.append(f"{LIBRARY}: embeds host paths {leaks}")
    dynsym = symbols(path, True)
    compiled, import_versions, sym_problems = symbol_problems(symbols(path, False), dynsym)
    problems += sym_problems
    exported = len([l for l in dynsym.splitlines() if re.match(r"\S+ [TWVDBR] ", l)])
    header = (LT_PREFIX / "include/libtorrent/version.hpp").read_text()
    version = re.search(r'#define LIBTORRENT_VERSION "([^"]+)"', header).group(1)
    if version != f"{LT_VERSION}.0" or f"{LT_VERSION}.0".encode() not in path.read_bytes():
        problems.append(f"version: header {version}, binary lacks {LT_VERSION}.0")
    boost_version = re.search(r'#define BOOST_LIB_VERSION "([^"]+)"',
                              (BOOST_PREFIX / "include/boost/version.hpp").read_text()).group(1)
    if boost_version != BOOST_VERSION.rsplit(".", 1)[0].replace(".", "_"):
        problems.append(f"Boost headers version {boost_version}")
    boost_shared = sorted(p.name for p in (BOOST_PREFIX / "lib").glob("*.so*"))
    if boost_shared:
        problems.append(f"Boost prefix contains shared libraries {boost_shared}")
    targets = (LT_CMAKE_DIR / "LibtorrentRasterbarTargets.cmake").read_text()
    config = (LT_CMAKE_DIR / "LibtorrentRasterbarConfig.cmake").read_text()
    defines, links, deps, pkg_problems = package_problems(targets, config)
    problems += pkg_problems
    for header_dir in (LT_PREFIX / "include", BOOST_PREFIX / "include"):
        leaking = [str(p.relative_to(header_dir)) for p in header_dir.rglob("*")
                   if p.is_file() and leaked_paths(p)]
        if leaking:
            problems.append(f"headers embed host paths: {leaking[:5]}")
    notices = sorted(str(p.relative_to(root)) for root in (LT_PREFIX, BOOST_PREFIX)
                     for p in (root / "share/licenses").rglob("*") if p.is_file())
    for want in ("share/licenses/libtorrent/LICENSE", "share/licenses/libtorrent/COPYING",
                 "share/licenses/libtorrent/deps__try_signal__LICENSE",
                 "share/licenses/boost/LICENSE_1_0.txt"):
        if want not in notices:
            problems.append(f"notice missing: {want}")
    pc = LT_PREFIX / "lib/pkgconfig/libtorrent-rasterbar.pc"
    pc_absolute = bool(pc.exists() and str(ROOT) in pc.read_text())
    if problems:
        raise SystemExit("libtorrent inventory failed:\n  " + "\n  ".join(problems))
    record("lt_inventory", {"prefix": rel(LT_PREFIX), "library": report, "lib_files": lib_files,
                            "compiled_in": compiled, "exported_dynamic_symbols": exported,
                            "openssl_imports_checked": list(OPENSSL_IMPORTS),
                            "import_symbol_versions": import_versions,
                            "imports_default_verify_paths":
                                "SSL_CTX_set_default_verify_paths" in dynsym,
                            "header_version": version, "boost_lib_version": boost_version,
                            "boost_shared_libraries": boost_shared,
                            "package": {"definitions": defines, "link_interface": links,
                                        "find_dependency": deps},
                            "pkgconfig_has_absolute_paths": pc_absolute, "notices": notices,
                            "host_path_leaks": []})


def step_consumer(args):
    require_inputs()
    work = WORK / "lt-consumer"
    fresh(work)
    configure = [CMAKE, "-S", ROOT / "native/android-libtorrent/consumer", "-B", work,
                 *libs.toolchain_flags(), *prefix_flags(),
                 f"-DLibtorrentRasterbar_DIR={LT_CMAKE_DIR}", f"-DBoost_DIR={BOOST_CMAKE_DIR}",
                 f"-DCMAKE_FIND_ROOT_PATH={LT_PREFIX};{BOOST_PREFIX};{PREFIX}",
                 *openssl_flags()]
    configure_out = run("lt-consumer", configure, capture=True)
    build_out = run("lt-consumer", [CMAKE, "--build", work, "--verbose"], capture=True)
    imported = dict(re.findall(r"qbt-lt-consumer: (\S+) -> (\S+)", configure_out))
    traced = libs.consumer_traced_libs(build_out)
    deps = run("lt-consumer", [NINJA, "-C", work, "-t", "deps"], capture=True)
    headers = sorted({h.strip() for h in deps.splitlines()
                      if re.search(r"/(libtorrent|boost|openssl)/[\w/.]+\.h(pp)?$", h)})
    outputs, problems = {}, []
    probe = "libqbt_android_libtorrent_probe.so"
    expectations = {probe: {LIBRARY, "libssl_3.so", "libcrypto_3.so"},
                    # Inherits libtorrent's PUBLIC link interface (OpenSSL::SSL).
                    "qbt_android_libtorrent_probe": {probe, LIBRARY, "libssl_3.so",
                                                     "libcrypto_3.so"}}
    for name, needed in expectations.items():
        outputs[name] = elf_report("lt-consumer", work / name)
        problems += lt_elf_problems(name, outputs[name], needed)
    problems += lt_consumer_problems(imported, traced, headers)
    if problems:
        raise SystemExit("libtorrent consumer link proof failed:\n  " + "\n  ".join(problems))
    record("lt_consumer", {"imported_targets": imported, "linker_trace": traced,
                           "header_roots": header_roots(headers), "outputs": outputs,
                           "scope": "compile/link only; not run on a device or emulator"})


def header_roots(headers):
    """Count resolved headers per (prefix, top-level directory)."""
    counts = {}
    for h in headers:
        m = re.search(r"^(.*?/include)/(libtorrent|boost|openssl)/", h)
        key = f"{libs.scrub(m.group(1))}/{m.group(2)}" if m else libs.scrub(h)
        counts[key] = counts.get(key, 0) + 1
    return counts


def lt_consumer_problems(imported, traced, headers, lt=LT_PREFIX, boost=BOOST_PREFIX,
                         prefix=PREFIX):
    problems = []
    want = {"LibtorrentRasterbar::torrent-rasterbar": f"{lt}/lib/{LIBRARY}",
            "OpenSSL::SSL": f"{prefix}/lib/libssl_3.so",
            "OpenSSL::Crypto": f"{prefix}/lib/libcrypto_3.so",
            "Boost::headers": f"{boost}/include"}
    for target, location in want.items():
        if imported.get(target) != location:
            problems.append(f"{target} imported from {imported.get(target) or 'nowhere'}")
    for path in (f"{lt}/lib/{LIBRARY}", f"{prefix}/lib/libssl_3.so",
                 f"{prefix}/lib/libcrypto_3.so"):
        if path not in traced:
            problems.append(f"linker trace lacks {path}: {traced}")
    foreign = [t for t in traced if re.search(r"/lib(torrent\S*|z|ssl\w*|crypto\w*|boost_\w+)"
                                              r"\.so$", t)
               and not t.startswith((f"{lt}/", f"{prefix}/"))]
    if foreign:
        problems.append(f"linker loaded libtorrent/OpenSSL from outside the prefixes: {foreign}")
    roots = {"libtorrent": f"{lt}/include/", "boost": f"{boost}/include/",
             "openssl": f"{prefix}/include/"}
    for kind, root in roots.items():
        mine = [h for h in headers if f"/{kind}/" in h]
        if not mine:
            problems.append(f"no {kind} header resolved: {headers[:5]}")
        stray = [h for h in mine if not h.startswith(root)]
        if stray:
            problems.append(f"{kind} headers outside {root}: {stray[:5]}")
    for header in (f"{lt}/include/libtorrent/session_params.hpp",
                   f"{boost}/include/boost/version.hpp",
                   f"{prefix}/include/openssl/opensslv.h"):
        if header not in headers:
            problems.append(f"{header} not used by the probe")
    return problems


def step_sources(args):
    for name in ("libtorrent", "boost"):
        fetch_upstream.ensure(fetch_upstream.load_inputs()[name], ROOT / ".deps",
                              verify_only=True)
    record("lt_sources", {"deps_after_build": {"libtorrent": "pristine", "boost": "pristine"}})


STEPS = {"boost": step_boost, "libtorrent": step_libtorrent, "inventory": step_inventory,
         "consumer": step_consumer, "sources": step_sources}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("steps", nargs="+", choices=[*STEPS, "all"])
    args = parser.parse_args(argv)
    for name in (list(STEPS) if "all" in args.steps else args.steps):
        started = time.monotonic()
        STEPS[name](args)
        print(json.dumps({"event": "step_time", "step": f"libtorrent:{name}",
                          "seconds": round(time.monotonic() - started, 1)}))


if __name__ == "__main__":
    main()
