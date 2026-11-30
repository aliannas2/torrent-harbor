#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""M3-engine-start: the genuine qBittorrent 5.3.0 core as the Android JNI library libqbtengine.so.

Builds on the accepted M2 prefixes and configure policy (scripts/android_qbittorrent.py). The
pinned qBittorrent tree is exported with `git archive`, the reviewed patches in
native/patches/qbittorrent/ are applied with `git apply --check` first (any reject fails), and
native/android-engine wraps it with the lifecycle JNI bridge. Outputs (ignored):
  build/m2-android/work/engine          build tree
  build/m2-android/engine-stage         jniLibs/arm64-v8a, jars, assets/native-licenses, symbols,
                                        stage.json (Gradle: -PqbtEngineStage=<this dir>)
Steps: engine, inventory, stage, apk, sources (or all = engine inventory stage sources).
`apk` verifies an APK that Gradle built from the stage; it does not build or install anything.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time
import zipfile

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))
import android_libs as libs  # noqa: E402
import android_libtorrent as lt  # noqa: E402
import android_qbittorrent as aqb  # noqa: E402
import android_qt as aq  # noqa: E402
import fetch_upstream  # noqa: E402
import host_tools  # noqa: E402
from android_libs import (ABI, CMAKE, JOBS, NDK_BIN, OUT, PREFIX, WORK, elf_problems, elf_report,
                          fresh, leaked_paths, record, rel, run)  # noqa: E402

BUILD = WORK / "engine"
STAGE = OUT / "engine-stage"
JNI_DIR = STAGE / "jniLibs" / ABI
LIBRARY = "libqbtengine.so"
PATCH_DIR = ROOT / "native/patches/qbittorrent"
WRAPPER = ROOT / "native/android-engine"
QT = aq.QT_TARGET
# Qt for Android Java classes required by Qt Core's JNI_OnLoad (QtNative, QtInputDelegate,
# extras) and by QtNetwork/TLS (system CAs, proxy). Taken from the verified target Qt prefix.
JARS = ("Qt6Android.jar", "Qt6AndroidNetwork.jar")
EXPORTED = {"JNI_OnLoad"}
APK = ROOT / "android/app/build/outputs/apk/realEngine/debug/app-realEngine-debug.apk"
# Native libraries other dependencies (AndroidX) put into the APK.
THIRD_PARTY_APK_LIBS = {"libdatastore_shared_counter.so", "libandroidx.graphics.path.so"}


def patches():
    found = sorted(PATCH_DIR.glob("*.patch"))
    if not found:
        raise SystemExit(f"No patches in {rel(PATCH_DIR)}")
    return found


def apply_patches(src):
    applied = []
    # The export lives inside this repository's work tree; without a ceiling, git would run in
    # repository mode and silently skip paths outside the current directory.
    isolate = {"GIT_CEILING_DIRECTORIES": str(src.parent)}
    for patch in patches():
        for command in (["git", "apply", "--check", "--verbose", patch],
                        ["git", "apply", "--verbose", patch]):
            out = run("engine", command, cwd=src, capture=True, extra_env=isolate)
            if "Skipped patch" in out or "Applied patch" not in out and "--check" not in command:
                raise SystemExit(f"engine: {patch.name} did not apply cleanly:\n{out[-1500:]}")
        applied.append({"patch": rel(patch), "sha256": host_tools.sha(patch)})
    # Fail closed if the build would silently use unpatched behavior.
    markers = {"src/app/CMakeLists.txt": "add_library(qbt_app SHARED)",
               "src/app/main.cpp": "int qbtAndroidMain(int argc, char *argv[])",
               "src/app/application.cpp": "QbtAndroid::prepareWebUI()"}
    for path, marker in markers.items():
        if marker not in (src / path).read_text():
            raise SystemExit(f"engine: patch marker missing in {path}")
    return applied


def configure_flags(src):
    flags = [f for f in aqb.configure_flags() if not f.startswith("-DCMAKE_EXE_LINKER_FLAGS=")]
    return [*flags, f"-DQBT_SOURCE_DIR={src}",
            "-DCMAKE_SHARED_LINKER_FLAGS=-Wl,--trace -Wl,--no-allow-shlib-undefined"]


def step_engine(args):
    aqb.require_inputs()
    src, entry = libs.export("qbittorrent")
    applied = apply_patches(src)
    fresh(BUILD)
    epoch = aqb.source_epoch()
    extra = dict(aqb.java_env(), SOURCE_DATE_EPOCH=str(epoch))
    configure = [CMAKE, "-S", WRAPPER, "-B", BUILD, *configure_flags(src)]
    out = run("engine", configure, capture=True, extra_env=extra)
    cache = (BUILD / "CMakeCache.txt").read_text()
    problems = aqb.cache_problems(cache) + aqb.summary_problems(lt.feature_summary(out))
    if problems:
        raise SystemExit("engine configure policy mismatch:\n  " + "\n  ".join(problems))
    build_out = run("engine", [CMAKE, "--build", BUILD, "--parallel", JOBS, "--verbose"],
                    capture=True, extra_env=extra)
    (libs.LOGS / "engine-link.txt").write_text(libs.scrub(link_section(build_out)))
    warnings = sorted(set(libs.scrub(m) for m in re.findall(r"^(\S+: warning: .*)$", build_out,
                                                           re.M)))
    record("engine", {"source": {"commit": entry["commit"]}, "patches": applied,
                      "source_date_epoch": epoch, "resolved": aqb.resolved_cache(cache),
                      "compiler_warnings": warnings,
                      "configure": [libs.scrub(str(a)) for a in configure[1:]]})


def link_section(build_out):
    lines = build_out.splitlines()
    start = next((i for i, l in enumerate(lines) if f"-o {LIBRARY} " in l and "clang++" in l), None)
    if start is None:
        return ""
    end = start + 1
    while end < len(lines) and not lines[end].startswith("["):
        end += 1
    return "\n".join(lines[start:end]) + "\n"


# --- Inspection --------------------------------------------------------------------------

def defined_dynamic_symbols(path):
    out = run("engine-inventory", [NDK_BIN / "llvm-nm", "-D", "--defined-only", path], capture=True)
    return sorted({l.split()[-1].split("@")[0] for l in out.splitlines() if l.strip()})


def engine_problems(report, exported):
    problems = elf_problems(LIBRARY, report)
    needed = aqb.project_needed(report)
    if needed != aqb.EXPECTED_NEEDED:
        problems.append(f"NEEDED project libraries {sorted(needed)} != "
                        f"{sorted(aqb.EXPECTED_NEEDED)}")
    if aqb.CXX_RUNTIME not in report["needed"] or "liblog.so" not in report["needed"]:
        problems.append(f"NEEDED lacks libc++_shared.so/liblog.so: {report['needed']}")
    if set(exported) != EXPORTED:
        problems.append(f"exported symbols {exported[:10]} != {sorted(EXPORTED)}")
    return problems


def step_inventory(args):
    path = BUILD / LIBRARY
    if not path.is_file():
        raise SystemExit(f"{LIBRARY} missing; run the engine step")
    report = dict(elf_report("engine-inventory", path), size=path.stat().st_size)
    exported = defined_dynamic_symbols(path)
    problems = engine_problems(report, exported)
    if leaked_paths(path):
        problems.append(f"{LIBRARY}: embeds host paths {leaked_paths(path)}")
    symtab = run("engine-inventory", [NDK_BIN / "llvm-nm", "-C", "--defined-only", path],
                 capture=True)
    for symbol in ("qbtAndroidMain", "QbtAndroid::applicationCreated", "QbtAndroid::prepareWebUI",
                   "Application::exec()", "BitTorrent::SessionImpl::"):
        if symbol not in symtab:
            problems.append(f"{LIBRARY}: {symbol} not compiled in")
    if re.search(r"^\S+ T main$", symtab, re.M):
        problems.append(f"{LIBRARY}: defines main()")
    link_text = (libs.LOGS / "engine-link.txt").read_text().replace("<repo>", str(ROOT))
    traced, link_issues = aqb.link_problems(link_text)
    problems += link_issues
    data = path.read_bytes()
    if b"5.3.0" not in data:
        problems.append(f"{LIBRARY}: version string missing")
    if problems:
        raise SystemExit("engine inventory failed:\n  " + "\n  ".join(problems))
    record("engine_inventory", {"library": report, "exported_symbols": exported,
                                "linker_trace": [libs.scrub(t) for t in traced],
                                "host_path_leaks": []})


# --- Staging -------------------------------------------------------------------------------

def closure_files():
    """libqbtengine.so, its NEEDED closure and the runtime Qt plugins (packaged names)."""
    roots = [BUILD / LIBRARY] + [QT / p for p in aqb.RUNTIME_PLUGINS]
    files, queue = {}, list(roots)
    while queue:
        path = queue.pop(0)
        if path.name in files:
            continue
        files[path.name] = path
        for needed in elf_report("engine-stage", path)["needed"]:
            found = aqb.resolve(needed)
            if found is None:
                raise SystemExit(f"stage: {needed} not found")
            if str(found).startswith(str(aqb.SYSROOT_LIB / str(libs.API))):
                continue  # Android platform library
            queue.append(found)
    return files


def step_stage(args):
    files = closure_files()
    fresh(STAGE)
    JNI_DIR.mkdir(parents=True)
    symbols = STAGE / "symbols" / ABI
    symbols.mkdir(parents=True)
    strip = NDK_BIN / "llvm-strip"
    staged, problems = {}, []
    for name, source in sorted(files.items()):
        shutil.copy2(source, symbols / name)  # unstripped, for symbolisation; not packaged
        run("engine-stage", [strip, "--strip-debug", "-o", JNI_DIR / name, source])
        report = elf_report("engine-stage", JNI_DIR / name)
        if any(int(a, 16) < 0x4000 for a in report["load_alignments"]):
            problems.append(f"{name}: LOAD alignment {report['load_alignments']}")
        if leaked_paths(JNI_DIR / name):
            problems.append(f"{name}: host paths")
        staged[name] = {"source": rel(source), "sha256": report["sha256"],
                        "size": (JNI_DIR / name).stat().st_size,
                        "unstripped_sha256": host_tools.sha(source)}
    jars = STAGE / "jars"
    jars.mkdir()
    for jar in JARS:
        shutil.copy2(QT / "jar" / jar, jars / jar)
    licenses = STAGE / "assets" / "native-licenses"  # packaged as APK assets
    notice_sets = {"qbittorrent": aqb.QBT_PREFIX / "share/licenses/qbittorrent",
                   "libtorrent": lt.LT_PREFIX / "share/licenses/libtorrent",
                   "boost": lt.BOOST_PREFIX / "share/licenses/boost",
                   "qtbase": QT / "share/licenses/qtbase",
                   "openssl": PREFIX / "share/licenses/openssl",
                   "zlib": PREFIX / "share/licenses/zlib",
                   "ndk": aqb.QBT_PREFIX / "share/licenses/ndk"}
    for name, source in notice_sets.items():
        if not source.is_dir():
            problems.append(f"notice set {name} missing at {rel(source)}")
            continue
        shutil.copytree(source, licenses / name)
    shutil.copy2(QT / aq.SBOM, licenses / "qtbase" / Path(aq.SBOM).name)
    for patch in patches():
        (licenses / "qbittorrent-android-patches").mkdir(exist_ok=True)
        shutil.copy2(patch, licenses / "qbittorrent-android-patches" / patch.name)
    if problems:
        raise SystemExit("stage failed:\n  " + "\n  ".join(problems))
    manifest = {"abi": ABI, "libraries": staged,
                "jars": {j: host_tools.sha(jars / j) for j in JARS},
                "license_files": sorted(str(p.relative_to(licenses)) for p in licenses.rglob("*")
                                        if p.is_file())}
    (STAGE / "stage.json").write_text(json.dumps(manifest, indent=2) + "\n")
    record("engine_stage", {"stage": rel(STAGE), "libraries": sorted(staged),
                            "packaged_bytes": sum(v["size"] for v in staged.values()),
                            "jars": manifest["jars"],
                            "license_files": len(manifest["license_files"])})


# --- APK verification ------------------------------------------------------------------------

def apk_problems(entries, stage, dex_text, manifest_text):
    problems = []
    libs_in_apk = {n.split("/")[-1]: n for n in entries if n.startswith(f"lib/{ABI}/")}
    other_abis = sorted({n.split("/")[1] for n in entries if n.startswith("lib/")} - {ABI})
    if other_abis:
        problems.append(f"APK contains other ABIs: {other_abis}")
    missing = sorted(set(stage["libraries"]) - set(libs_in_apk))
    extra = sorted(set(libs_in_apk) - set(stage["libraries"]) - THIRD_PARTY_APK_LIBS)
    if missing:
        problems.append(f"APK lacks staged libraries: {missing}")
    if extra:
        problems.append(f"APK has unexpected native libraries: {extra}")
    for cls in ("Lorg/qtproject/qt/android/QtNative;", "Lorg/qtproject/qt/android/QtInputDelegate;",
                "Lorg/qtproject/qt/android/network/QtNetwork;",
                "Lorg/qbittorrent/android/engine/NativeBridge;"):
        if cls not in dex_text:
            problems.append(f"dex lacks {cls}")
    if 'extractNativeLibs' not in manifest_text or "=true" not in manifest_text.split(
            "extractNativeLibs", 1)[1][:40]:
        problems.append("android:extractNativeLibs is not true")
    return problems


def step_apk(args):
    if not APK.is_file():
        raise SystemExit(f"{rel(APK)} missing; build :app:assembleRealEngineDebug with the stage")
    stage = json.loads((STAGE / "stage.json").read_text())
    if args.python_stage:
        python_libs = args.python_stage / "jniLibs" / ABI
        for name in ("libpython3.13.so", "libqbtpython.so"):
            stage["libraries"][name] = {"sha256": host_tools.sha(python_libs / name)}
    with zipfile.ZipFile(APK) as apk:
        entries = apk.namelist()
        dex_text = "".join(apk.read(n).decode("latin-1") for n in entries
                           if re.fullmatch(r"classes\d*\.dex", n))
        mismatched, compressed = [], []
        for name, info in stage["libraries"].items():
            entry = f"lib/{ABI}/{name}"
            if entry not in entries:
                continue
            if hashlib.sha256(apk.read(entry)).hexdigest() != info["sha256"]:
                mismatched.append(name)
            if apk.getinfo(entry).compress_type != zipfile.ZIP_STORED:
                compressed.append(name)
        if args.python_stage:
            for name in ("python313.zip", "CPython-LICENSE.txt"):
                entry = "assets/python/" + name
                if hashlib.sha256(apk.read(entry)).hexdigest() != host_tools.sha(args.python_stage / entry):
                    mismatched.append(entry)
        licenses = sorted(n for n in entries if n.startswith("assets/native-licenses/"))
    aapt2 = sorted((aq.SDK_HOME / "build-tools").glob("*/aapt2"))[-1]
    manifest = run("engine-apk", [aapt2, "dump", "xmltree", "--file", "AndroidManifest.xml", APK],
                   capture=True)
    problems = apk_problems(entries, stage, dex_text, manifest)
    if mismatched:
        problems.append(f"APK libraries differ from the stage: {mismatched}")
    if len(licenses) != len(stage["license_files"]):
        problems.append(f"APK has {len(licenses)} license assets, stage {len(stage['license_files'])}")
    if problems:
        raise SystemExit("APK verification failed:\n  " + "\n  ".join(problems))
    record("engine_apk", {"apk": rel(APK), "sha256": host_tools.sha(APK),
                          "bytes": APK.stat().st_size,
                          "native_libraries": sorted(n for n in entries if n.startswith("lib/")),
                          "compressed_libraries": len(compressed),
                          "extract_native_libs": True, "license_assets": len(licenses),
                          "matches_stage": True})


def step_sources(args):
    fetch_upstream.ensure(fetch_upstream.load_inputs()["qbittorrent"], ROOT / ".deps",
                          verify_only=True)
    record("engine_sources", {"deps_after_build": {"qbittorrent": "pristine"}})


STEPS = {"engine": step_engine, "inventory": step_inventory, "stage": step_stage,
         "apk": step_apk, "sources": step_sources}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("steps", nargs="+", choices=[*STEPS, "all"])
    parser.add_argument("--python-stage", type=Path, help="Verify the optional Android Python stage in the APK")
    args = parser.parse_args(argv)
    steps = ["engine", "inventory", "stage", "sources"] if "all" in args.steps else args.steps
    for name in steps:
        started = time.monotonic()
        STEPS[name](args)
        print(json.dumps({"event": "step_time", "step": f"engine:{name}",
                          "seconds": round(time.monotonic() - started, 1)}))


if __name__ == "__main__":
    main()
