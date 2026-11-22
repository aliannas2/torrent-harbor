#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""M2-android-qbittorrent: compile and link pinned qBittorrent 5.3.0 for arm64-v8a / API 30.

Consumes the verified target prefixes (scripts/android_libs.py, android_qt.py,
android_libtorrent.py) and the host Qt tools (moc, rcc, lrelease via QT_HOST_PATH). qBittorrent is
exported with `git archive` from the verified .deps checkout, which stays untouched; no patch is
applied (native/patches/ stays empty). Outputs go below ignored build/m2-android/:
  work/qbittorrent              build tree (qbittorrent-nox, generated resources, logs)
  qbittorrent/arm64-v8a         installed qbittorrent-nox, notices
Steps: qbittorrent, inventory, resources, closure, sources (or all). The result is the upstream
headless executable linked for Android; it is not a JNI library, not packaged and not run.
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
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))
import android_libs as libs  # noqa: E402
import android_libtorrent as lt  # noqa: E402
import android_qt as aq  # noqa: E402
import fetch_upstream  # noqa: E402
import host_tools  # noqa: E402
from android_libs import (ABI, API, CMAKE, JOBS, NDK_BIN, NDK_HOME, NINJA, OUT, PREFIX, WORK,
                          elf_problems, elf_report, fresh, leaked_paths, record, rel,
                          run)  # noqa: E402

LOCK = host_tools.LOCK
QBT_VERSION = LOCK["qbittorrent"]["version"]
QT = aq.QT_TARGET
QT_HOST = host_tools.QT_PREFIX
QBT_PREFIX = OUT / "qbittorrent" / ABI
BUILD = WORK / "qbittorrent"
EXE = "qbittorrent-nox"
CXX_RUNTIME = "libc++_shared.so"
SYSROOT_LIB = NDK_HOME / "toolchains/llvm/prebuilt/darwin-x86_64/sysroot/usr/lib/aarch64-linux-android"
# Locked qbittorrent_cmake_options. DBUS only exists on Linux/FreeBSD; it is passed for the
# record and must not appear as enabled.
OPTIONS = {k: "ON" if v else "OFF" for k, v in LOCK["qbittorrent_cmake_options"].items()}
QT_LIBS = {f"libQt6{m}_{ABI}.so" for m in ("Core", "Network", "Sql", "Xml")}
# Project libraries qbittorrent-nox must need directly (besides libc++_shared/NDK libraries).
EXPECTED_NEEDED = {"libtorrent-rasterbar.so", "libssl_3.so", "libcrypto_3.so", "libqbt_z.so",
                   *QT_LIBS}
# Qt plugins qBittorrent loads at runtime: QSQLITE (keyvaluedatastorage, dbresumedatastorage)
# and the OpenSSL TLS backend (QSslSocket). QNetworkInformation is not used.
RUNTIME_PLUGINS = (f"plugins/sqldrivers/libplugins_sqldrivers_qsqlite_{ABI}.so",
                   f"plugins/tls/libplugins_tls_qopensslbackend_{ABI}.so")
# qrc files compiled into qbt_app / qbt_webui (relative to the source tree or build tree).
QRC_FILES = ("src/icons/icons.qrc", "src/searchengine/searchengine.qrc",
             "build:src/lang/lang.qrc", "src/webui/www/webui.qrc",
             "build:src/webui/www/translations/webui_translations.qrc")
# Files that carry upstream notices; staged under share/licenses/qbittorrent/.
NOTICE_FILES = ("COPYING", "COPYING.GPLv2", "COPYING.GPLv3", "AUTHORS",
                "src/base/3rdparty/lua/include/lua/lua.h",
                "src/base/3rdparty/luabridge/LuaBridge/LuaBridge.h",
                "src/base/3rdparty/expected.hpp", "src/app/localpeer.h", "src/app/localpeer.cpp")


def require_inputs():
    libs.require_toolchain()
    manifest = json.loads(libs.MANIFEST.read_text()) if libs.MANIFEST.exists() else {}
    missing = [s for s in ("inventory", "qt_inventory", "lt_inventory") if s not in manifest]
    if missing:
        raise SystemExit(f"Target prefixes not verified ({missing}); run android_libs.py all, "
                         "android_qt.py all and android_libtorrent.py all first")
    for path in (PREFIX / "lib/libqbt_z.so", QT / f"lib/libQt6Core_{ABI}.so",
                 lt.LT_PREFIX / f"lib/{lt.LIBRARY}", QT_HOST / "libexec/rcc",
                 QT_HOST / "bin/lrelease"):
        if not path.is_file():
            raise SystemExit(f"Missing input {rel(path)}")


def java_env():
    """JAVA_HOME/ANDROID_SDK_ROOT as for the Qt build (Qt's Android CMake support reads them)."""
    extra = aq.java_env()
    extra.pop("DEVELOPER_DIR", None)
    return extra


def source_epoch():
    return int(subprocess.run(["git", "-C", str(ROOT / ".deps/qbittorrent"), "log", "-1",
                               "--format=%ct", LOCK["qbittorrent"]["commit"]],
                              capture_output=True, text=True, check=True).stdout.strip())


def configure_flags():
    lib = PREFIX / "lib"
    return [*libs.toolchain_flags(), *lt.prefix_flags(), f"-DCMAKE_INSTALL_PREFIX={QBT_PREFIX}",
            "-DCMAKE_EXPORT_COMPILE_COMMANDS=ON", "-DVERBOSE_CONFIGURE=ON",
            *[f"-D{k}={v}" for k, v in OPTIONS.items()],
            f"-DQt6_DIR={QT}/lib/cmake/Qt6", f"-DQT_HOST_PATH={QT_HOST}",
            f"-DQT_HOST_PATH_CMAKE_DIR={QT_HOST}/lib/cmake",
            f"-DCMAKE_FIND_ROOT_PATH={QT};{lt.LT_PREFIX};{lt.BOOST_PREFIX};{PREFIX}",
            f"-DLibtorrentRasterbar_DIR={lt.LT_CMAKE_DIR}", f"-DBoost_DIR={lt.BOOST_CMAKE_DIR}",
            f"-DOpenSSL_DIR={lib}/cmake/OpenSSL", *lt.openssl_flags(),
            f"-DZLIB_INCLUDE_DIR={PREFIX}/include", f"-DZLIB_LIBRARY={lib}/libqbt_z.so",
            # Linker evidence and an undefined-symbol gate for every directly linked library.
            "-DCMAKE_EXE_LINKER_FLAGS=-Wl,--trace -Wl,--no-allow-shlib-undefined"]


# --- Build -------------------------------------------------------------------------------

def step_qbittorrent(args):
    require_inputs()
    src, entry = libs.export("qbittorrent")
    fresh(BUILD, QBT_PREFIX)
    # rcc embeds each file's mtime; generated .qm files would carry the build time. Pin every
    # resource timestamp to the source commit (qtbase rcc.cpp honours SOURCE_DATE_EPOCH).
    epoch = source_epoch()
    extra = dict(java_env(), SOURCE_DATE_EPOCH=str(epoch))
    configure = [CMAKE, "-S", src, "-B", BUILD, *configure_flags()]
    out = run("qbittorrent", configure, capture=True, extra_env=extra)
    cache = (BUILD / "CMakeCache.txt").read_text()
    summary = lt.feature_summary(out)
    problems = cache_problems(cache) + summary_problems(summary)
    if problems:
        raise SystemExit("qBittorrent configure policy mismatch:\n  " + "\n  ".join(problems))
    build_out = run("qbittorrent", [CMAKE, "--build", BUILD, "--parallel", JOBS, "--verbose"],
                    capture=True, extra_env=extra)
    (libs.LOGS / "qbittorrent-link.txt").write_text(libs.scrub(link_section(build_out)))
    run("qbittorrent", [CMAKE, "--install", BUILD], extra_env=extra)
    notices = QBT_PREFIX / "share/licenses/qbittorrent"
    notices.mkdir(parents=True, exist_ok=True)
    for notice in NOTICE_FILES:
        shutil.copy2(src / notice, notices / notice.replace("/", "__"))
    warnings = len(re.findall(r": warning: ", build_out))
    record("qbittorrent", {"source": {"commit": entry["commit"], "version": QBT_VERSION},
                           "prefix": rel(QBT_PREFIX), "options": OPTIONS,
                           "resolved": resolved_cache(cache), "feature_summary": summary,
                           "compiler_warnings": warnings, "patches": [],
                           "source_date_epoch": epoch,
                           "configure": [libs.scrub(str(a)) for a in configure[1:]]})


CACHE_KEYS = ("Qt6_DIR", "Qt6Core_DIR", "Qt6CorePrivate_DIR", "Qt6Network_DIR", "Qt6Sql_DIR",
              "Qt6Xml_DIR", "Qt6LinguistTools_DIR", "LibtorrentRasterbar_DIR", "Boost_DIR",
              "boost_headers_DIR", "OpenSSL_DIR", "OPENSSL_SSL_LIBRARY", "OPENSSL_CRYPTO_LIBRARY",
              "OPENSSL_INCLUDE_DIR", "ZLIB_LIBRARY", "ZLIB_LIBRARY_RELEASE", "ZLIB_INCLUDE_DIR",
              "CMAKE_BUILD_TYPE", "CMAKE_CXX_STANDARD")


def resolved_cache(cache):
    return {k: libs.scrub(v) for k in CACHE_KEYS
            if (v := lt.cache_value(cache, k)) is not None}


def cache_problems(cache, qt=QT, qt_host=QT_HOST, lt_prefix=lt.LT_PREFIX, boost=lt.BOOST_PREFIX,
                   prefix=PREFIX):
    problems = []
    for key, want in OPTIONS.items():
        got = lt.cache_value(cache, key)
        if key == "DBUS" and got is None:
            continue  # option only defined on Linux/FreeBSD; absent means not built
        if got != want:
            problems.append(f"option {key}: {got} != {want}")
    if lt.cache_value(cache, "CMAKE_BUILD_TYPE") != "RelWithDebInfo":
        problems.append(f"CMAKE_BUILD_TYPE {lt.cache_value(cache, 'CMAKE_BUILD_TYPE')}")
    roots = {"Qt6_DIR": qt, "Qt6Core_DIR": qt, "Qt6CorePrivate_DIR": qt, "Qt6Network_DIR": qt,
             "Qt6Sql_DIR": qt, "Qt6Xml_DIR": qt, "Qt6LinguistTools_DIR": qt_host,
             "LibtorrentRasterbar_DIR": lt_prefix, "Boost_DIR": boost,
             "boost_headers_DIR": boost, "OpenSSL_DIR": prefix}
    for key, root in roots.items():
        if not (lt.cache_value(cache, key) or "").startswith(f"{root}/"):
            problems.append(f"{key} outside {root}: {lt.cache_value(cache, key)}")
    zlib = lt.cache_value(cache, "ZLIB_LIBRARY_RELEASE") or lt.cache_value(cache, "ZLIB_LIBRARY")
    if zlib != f"{prefix}/lib/libqbt_z.so":
        problems.append(f"zlib resolved to {zlib}")
    if lt.cache_value(cache, "ZLIB_INCLUDE_DIR") != f"{prefix}/include":
        problems.append(f"ZLIB_INCLUDE_DIR {lt.cache_value(cache, 'ZLIB_INCLUDE_DIR')}")
    return problems


def summary_problems(summary):
    want = {"features enabled": {"WEBUI", "PLUGINS"},
            "features disabled": {"GUI", "STACKTRACE", "TESTING"}}
    problems = [f"feature summary '{k}' lacks {sorted(v - set(summary.get(k, [])))}"
                for k, v in want.items() if not v <= set(summary.get(k, []))]
    if "DBUS" in summary.get("features enabled", []):
        problems.append("DBUS enabled")
    return problems


def link_section(build_out):
    """The qbittorrent-nox link command and its lld --trace output."""
    lines = build_out.splitlines()
    start = next((i for i, l in enumerate(lines) if f"-o {EXE} " in l and "clang++" in l), None)
    if start is None:
        return ""
    end = start + 1
    while end < len(lines) and not lines[end].startswith("["):
        end += 1
    return "\n".join(lines[start:end]) + "\n"


# --- Inspection --------------------------------------------------------------------------

def project_needed(report):
    return {n for n in report["needed"] if n not in libs.SYSTEM_NEEDED and n != CXX_RUNTIME}


def exe_problems(report, expected=EXPECTED_NEEDED):
    problems = elf_problems(EXE, report)
    if project_needed(report) != expected:
        problems.append(f"{EXE}: NEEDED {report['needed']} (project libs "
                        f"{sorted(project_needed(report))} != {sorted(expected)})")
    if CXX_RUNTIME not in report["needed"]:
        problems.append(f"{EXE}: does not use {CXX_RUNTIME}")
    if any(re.fullmatch(r"lib(z|ssl|crypto|boost_\w+|atomic|Qt6\w+)\.so", n)
           for n in report["needed"]):
        problems.append(f"{EXE}: depends on a system/unstaged library: {report['needed']}")
    return problems


def link_problems(link_text, qt=QT, lt_prefix=lt.LT_PREFIX, prefix=PREFIX):
    traced = libs.consumer_traced_libs(link_text)
    problems = []
    want = {*(f"{qt}/lib/{n}" for n in QT_LIBS), f"{lt_prefix}/lib/{lt.LIBRARY}",
            f"{prefix}/lib/libqbt_z.so"}
    missing = sorted(w for w in want if w not in traced)
    if missing:
        problems.append(f"linker trace lacks {missing}")
    if not any(t in traced for t in (f"{prefix}/lib/libssl_3.so", f"{prefix}/lib/libssl.so")) \
            or not any(t in traced for t in (f"{prefix}/lib/libcrypto_3.so",
                                             f"{prefix}/lib/libcrypto.so")):
        problems.append("linker trace lacks the staged OpenSSL libraries")
    foreign = [t for t in traced
               if re.search(r"/lib(z|qbt_z|ssl\w*|crypto\w*|Qt6\w+|torrent\S*|boost_\w+)\.so$", t)
               and not t.startswith((f"{qt}/", f"{lt_prefix}/", f"{prefix}/"))]
    if foreign:
        problems.append(f"linker loaded project libraries from elsewhere: {foreign}")
    if "--no-allow-shlib-undefined" not in link_text:
        problems.append("link did not use --no-allow-shlib-undefined")
    return traced, problems


HEADER_KINDS = {"Qt": r"/(Qt(Core|Network|Sql|Xml)|QtCore/[\d.]+/QtCore/private)/",
                "libtorrent": r"/libtorrent/", "boost": r"/boost/", "openssl": r"/openssl/",
                "zlib": r"/(zlib|zconf)\.h$"}


def header_problems(headers, qt=QT, lt_prefix=lt.LT_PREFIX, boost=lt.BOOST_PREFIX,
                    prefix=PREFIX):
    roots = {"Qt": f"{qt}/include/", "libtorrent": f"{lt_prefix}/include/",
             "boost": f"{boost}/include/", "openssl": f"{prefix}/include/",
             "zlib": f"{prefix}/include/"}
    counts, problems = {}, []
    for kind, pattern in HEADER_KINDS.items():
        mine = [h for h in headers if re.search(pattern, h) and "/src/" not in h.split("/include/")[0]
                and "/work/qbittorrent/" not in h]
        counts[kind] = len(mine)
        if not mine:
            problems.append(f"no {kind} header resolved")
        stray = [h for h in mine if not h.startswith(roots[kind])]
        if stray:
            problems.append(f"{kind} headers outside {roots[kind]}: {stray[:5]}")
    return counts, problems


def tool_text(build=BUILD):
    """ninja commands (lrelease) plus CMake autogen info files (moc/rcc run via cmake_autogen)."""
    commands = run("qbt-inventory", [NINJA, "-C", build, "-t", "commands"], capture=True)
    info = "\n".join(p.read_text() for p in build.rglob("*Info.json")
                     if "_autogen.dir" in str(p))
    return commands + "\n" + info


def tool_problems(text, qt_host=QT_HOST):
    used = {}
    for tool in ("moc", "rcc", "lrelease"):
        paths = sorted(set(re.findall(rf'([^\s"]*/{tool})["\s]', text)))
        used[tool] = paths
    problems = [f"{tool} not run from host Qt: {paths}" for tool, paths in used.items()
                if not paths or any(not p.startswith(f"{qt_host}/") for p in paths)]
    return {k: [libs.scrub(p) for p in v] for k, v in used.items()}, problems


def step_inventory(args):
    exe = BUILD / EXE
    installed = QBT_PREFIX / "bin" / EXE
    if not exe.is_file() or not installed.is_file():
        raise SystemExit(f"{EXE} missing; run the qbittorrent step")
    problems = []
    if host_tools.sha(exe) != host_tools.sha(installed):
        problems.append("installed executable differs from the build output")
    report = dict(elf_report("qbt-inventory", installed), size=installed.stat().st_size)
    problems += exe_problems(report)
    if report["soname"] is not None:
        problems.append(f"{EXE} has a SONAME {report['soname']}")
    leaks = leaked_paths(installed)
    if leaks:
        problems.append(f"{EXE}: embeds host paths {leaks}")
    data = installed.read_bytes()
    version_ok = f"v{QBT_VERSION}".encode() in data or QBT_VERSION.encode() in data
    if not version_ok:
        problems.append(f"{EXE}: version {QBT_VERSION} string not found")
    link_text = (libs.LOGS / "qbittorrent-link.txt").read_text()
    link_text = link_text.replace("<repo>", str(ROOT)).replace("~", str(Path.home()))
    traced, link_issues = link_problems(link_text)
    problems += link_issues
    deps = run("qbt-inventory", [NINJA, "-C", BUILD, "-t", "deps"], capture=True)
    headers = sorted({h.strip() for h in deps.splitlines() if h.startswith("    ")})
    header_counts, header_issues = header_problems(headers)
    problems += header_issues
    tools, tool_issues = tool_problems(tool_text())
    problems += tool_issues
    defines = compile_defines(BUILD / "compile_commands.json")
    for want in ("DISABLE_GUI", "ENABLE_PLUGINS", "QBT_USES_LIBTORRENT2", "TORRENT_USE_OPENSSL",
                 "TORRENT_LINKING_SHARED", "TORRENT_NO_DEPRECATE"):
        if want not in defines:
            problems.append(f"compile definition {want} missing")
    for unwanted in ("DISABLE_WEBUI", "STACKTRACE", "QBT_USES_DBUS", "TORRENT_USE_ASSERTS",
                     "QBT_USES_GETRANDOM"):
        if unwanted in defines:
            problems.append(f"unexpected compile definition {unwanted}")
    notices = sorted(p.name for p in (QBT_PREFIX / "share/licenses/qbittorrent").iterdir())
    missing = [n.replace("/", "__") for n in NOTICE_FILES if n.replace("/", "__") not in notices]
    if missing:
        problems.append(f"notices missing: {missing}")
    if problems:
        raise SystemExit("qBittorrent inventory failed:\n  " + "\n  ".join(problems))
    record("qbt_inventory", {"executable": rel(installed), "elf": report,
                             "linker_trace": [libs.scrub(t) for t in traced],
                             "header_counts": header_counts, "host_tools": tools,
                             "compile_definitions": sorted(defines), "notices": notices,
                             "host_path_leaks": []})


def compile_defines(path):
    defines = set()
    for item in json.loads(path.read_text()):
        defines |= set(re.findall(r"(?:^|\s)-D(\w+)", item["command"]))
    return defines


# --- Resources -----------------------------------------------------------------------------

def parse_resource_struct(source):
    """Return {'files', 'dirs', 'zlib', 'zstd', 'raw'} from an rcc-generated qrc_*.cpp."""
    match = re.search(r"qt_resource_struct\[\] = \{(.*?)\};", source, re.S)
    if not match:
        return None
    data = bytes(int(b, 16) for b in re.findall(r"0x([0-9a-fA-F]{1,2})", match.group(1)))
    # rcc writes `int version = N;` before registering; format 3 entries are 22 bytes.
    version = int((re.search(r"int version = (\d+);", source) or [None, "3"])[1])
    size = 14 if version == 1 else 22
    counts = {"files": 0, "dirs": 0, "zlib": 0, "zstd": 0, "raw": 0, "format": version,
              "timestamps_ms": set()}
    for offset in range(0, len(data) - size + 1, size):
        flags = int.from_bytes(data[offset + 4:offset + 6], "big")
        if flags & 0x02:
            counts["dirs"] += 1
            continue
        counts["files"] += 1
        if version >= 2:
            counts["timestamps_ms"].add(int.from_bytes(data[offset + 14:offset + 22], "big"))
        if flags & 0x04:
            counts["zstd"] += 1
        elif flags & 0x01:
            counts["zlib"] += 1
        else:
            counts["raw"] += 1
    return counts


def rcc_list(qrc):
    """Check the declared files and keep rcc diagnostics separate from its path list."""
    for entry in ET.parse(qrc).iterfind(".//file"):
        if not entry.text or not (qrc.parent / entry.text).is_file():
            raise SystemExit(f"{qrc}: missing resource {entry.text!r}")
    result = subprocess.run([QT_HOST / "libexec/rcc", "--list", qrc], capture_output=True,
                            text=True, env=dict(libs.env(), LC_ALL="en_US.UTF-8"))
    if result.returncode:
        raise SystemExit(f"{qrc}: rcc failed ({result.returncode}): {result.stderr.strip()}")
    if result.stderr:
        print(result.stderr, file=sys.stderr, end="")
    paths = result.stdout.splitlines()
    for path in paths:
        if not Path(path).is_file():
            raise SystemExit(f"{qrc}: rcc listed a missing resource {path!r}")
    return paths


def step_resources(args):
    src = libs.SRC / "qbittorrent"
    epoch = source_epoch()
    generated = {p.name: p for p in BUILD.rglob("qrc_*.cpp")}
    report, problems = {}, []
    for spec in QRC_FILES:
        qrc = BUILD / spec[6:] if spec.startswith("build:") else src / spec
        name = f"qrc_{qrc.stem}.cpp"
        listed = rcc_list(qrc)
        cpp = generated.get(name)
        parsed = parse_resource_struct(cpp.read_text()) if cpp else None
        if parsed is None:
            problems.append(f"{spec}: no generated {name}")
            continue
        stamps = parsed.pop("timestamps_ms")
        report[spec] = dict(parsed, listed=len(listed), generated=rel(cpp))
        if stamps != {epoch * 1000}:
            problems.append(f"{spec}: resource timestamps {sorted(stamps)[:3]} != "
                            f"SOURCE_DATE_EPOCH {epoch}")
        if parsed["files"] != len(listed):
            problems.append(f"{spec}: {parsed['files']} embedded != {len(listed)} listed")
        if parsed["zstd"]:
            problems.append(f"{spec}: {parsed['zstd']} zstd-compressed entries (target has no zstd)")
    commands = run("qbt-resources", [NINJA, "-C", BUILD, "-t", "commands", EXE], capture=True)
    linked = sorted(set(re.findall(r"(\S*qrc_\w+\.cpp\.o)", commands)))
    for name in generated:
        if not any(name in l for l in linked):
            problems.append(f"{name} is not linked into {EXE}")
    translations = {}
    for label, ts_dir, qm_dir in (("app", src / "src/lang", BUILD / "src/lang"),
                                  ("webui", src / "src/webui/www/translations",
                                   BUILD / "src/webui/www/translations")):
        ts = sorted(p.stem for p in ts_dir.glob("*.ts"))
        qm = sorted(p.stem for p in qm_dir.glob("*.qm"))
        translations[label] = {"ts": len(ts), "qm": len(qm)}
        if not ts or ts != qm:
            problems.append(f"{label} translations: {len(ts)} .ts vs {len(qm)} .qm")
    searchengine = rcc_list(src / "src/searchengine/searchengine.qrc")
    engines = [l for l in searchengine if "/engines/" in l and l.endswith(".py")]
    if problems:
        raise SystemExit("qBittorrent resource check failed:\n  " + "\n  ".join(problems))
    record("qbt_resources", {"qrc": report, "linked_qrc_objects": len(linked),
                             "translations": translations,
                             "nova3_files": len(searchengine), "bundled_search_engines": engines,
                             "resource_timestamp": epoch,
                             "rcc_options": "--compress-algo best --threshold 5 (upstream "
                                            "CMAKE_AUTORCC_OPTIONS; host rcc has no zstd)"})


# --- Runtime closure ---------------------------------------------------------------------------

def search_dirs():
    return [lt.LT_PREFIX / "lib", QT / "lib", PREFIX / "lib", SYSROOT_LIB]


def resolve(name):
    for directory in search_dirs():
        path = directory / name
        if path.is_file() and not path.is_symlink():
            return path
    platform = SYSROOT_LIB / str(API) / name
    return platform if platform.exists() else None


# Staged notice set required for each closure component (relative to its build/m2-android prefix).
NDK_NOTICE = "toolchains/llvm/prebuilt/darwin-x86_64/NOTICE"  # LLVM incl. libc++ (Apache-2.0 WITH LLVM-exception)


def closure_notices():
    return {"qbittorrent-nox": QBT_PREFIX / "share/licenses/qbittorrent/COPYING",
            "libtorrent-rasterbar.so": lt.LT_PREFIX / "share/licenses/libtorrent/LICENSE",
            "boost (headers)": lt.BOOST_PREFIX / "share/licenses/boost/LICENSE_1_0.txt",
            "Qt libraries and plugins": QT / "share/licenses/qtbase/LICENSES/LGPL-3.0-only.txt",
            "Qt bundled attributions": QT / aq.SBOM,
            "libssl_3.so/libcrypto_3.so": PREFIX / "share/licenses/openssl/LICENSE.txt",
            "libqbt_z.so": PREFIX / "share/licenses/zlib/LICENSE",
            "libc++_shared.so": QBT_PREFIX / "share/licenses/ndk/llvm-NOTICE"}


def closure_problems(entries):
    problems = []
    for name, info in entries.items():
        if info["kind"] == "missing":
            problems.append(f"{name}: not found in any prefix or the API-{API} platform stubs")
        elif info["kind"] in ("project", "plugin", "cxx_runtime"):
            if any(int(a, 16) < 0x4000 for a in info["load_alignments"]):
                problems.append(f"{name}: LOAD alignment {info['load_alignments']}")
            if info.get("host_path_leaks"):
                problems.append(f"{name}: host paths {info['host_path_leaks']}")
            if info.get("runpath"):
                problems.append(f"{name}: RUNPATH {info['runpath']}")
    return problems


def step_closure(args):
    roots = [(QBT_PREFIX / "bin" / EXE, "executable")] + [(QT / p, "plugin")
                                                         for p in RUNTIME_PLUGINS]
    entries, queue = {}, list(roots)
    while queue:
        path, kind = queue.pop(0)
        name = path.name
        if name in entries:
            continue
        report = elf_report("qbt-closure", path)
        info = {"kind": kind, "path": libs.scrub(str(path)), "needed": report["needed"],
                "load_alignments": report["load_alignments"], "runpath": report["runpath"],
                "sha256": report["sha256"], "size": path.stat().st_size}
        if kind != "cxx_runtime":
            info["host_path_leaks"] = leaked_paths(path)
        entries[name] = info
        for needed in report["needed"]:
            if needed in entries:
                continue
            found = resolve(needed)
            if found is None:
                entries[needed] = {"kind": "missing"}
            elif str(found).startswith(str(SYSROOT_LIB / str(API))):
                entries[needed] = {"kind": "platform", "path": libs.scrub(str(found))}
            else:
                queue.append((found, "cxx_runtime" if needed == CXX_RUNTIME else "project"))
    problems = closure_problems(entries)
    ndk_notice = QBT_PREFIX / "share/licenses/ndk/llvm-NOTICE"
    ndk_notice.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(NDK_HOME / NDK_NOTICE, ndk_notice)
    notices = {k: rel(v) for k, v in closure_notices().items()}
    problems += [f"notice missing for {k}: {v}" for k, v in notices.items()
                 if not (ROOT / v).is_file()]
    # Link every packaged library and both plugins into one probe with
    # --no-allow-shlib-undefined: lld proves the whole closure resolves at API 30.
    work = WORK / "qbt-closure"
    fresh(work)
    (work / "main.cpp").write_text("int main() { return 0; }\n")
    shared = [QT / p for p in RUNTIME_PLUGINS] + [
        Path(e["path"].replace("<repo>", str(ROOT))) for n, e in entries.items()
        if e["kind"] == "project"]
    clang = NDK_BIN / "clang++"
    run("qbt-closure", [clang, f"--target=aarch64-linux-android{API}", "-fuse-ld=lld",
                               "-fPIE", "-pie",
                               "main.cpp", *shared, "-Wl,--no-allow-shlib-undefined",
                               "-Wl,--no-as-needed", *libs.PAGE_FLAGS, "-Wl,--trace",
                               "-o", "closure_probe"], cwd=work)
    if not (work / "closure_probe").exists():
        problems.append("closure linker produced no output")
    if problems:
        raise SystemExit("qBittorrent runtime closure failed:\n  " + "\n  ".join(problems))
    summary = {k: sorted(n for n, e in entries.items() if e["kind"] == k)
               for k in ("executable", "project", "plugin", "cxx_runtime", "platform")}
    total = sum(e.get("size", 0) for e in entries.values() if e["kind"] != "platform")
    record("qbt_closure", {"summary": summary, "entries": entries, "unstripped_bytes": total,
                           "notices": notices,
                           "closure_link": "passed (--no-allow-shlib-undefined, API "
                                           f"{API}, {len(shared)} shared objects)"})


def step_sources(args):
    fetch_upstream.ensure(fetch_upstream.load_inputs()["qbittorrent"], ROOT / ".deps",
                          verify_only=True)
    record("qbt_sources", {"deps_after_build": {"qbittorrent": "pristine"}})


STEPS = {"qbittorrent": step_qbittorrent, "inventory": step_inventory,
         "resources": step_resources, "closure": step_closure, "sources": step_sources}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("steps", nargs="+", choices=[*STEPS, "all"])
    args = parser.parse_args(argv)
    for name in (list(STEPS) if "all" in args.steps else args.steps):
        started = time.monotonic()
        STEPS[name](args)
        print(json.dumps({"event": "step_time", "step": f"qbittorrent:{name}",
                          "seconds": round(time.monotonic() - started, 1)}))


if __name__ == "__main__":
    main()
