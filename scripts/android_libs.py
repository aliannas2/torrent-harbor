#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""M2-android-libs: shared zlib 1.3.1 and OpenSSL 3.5.9 for arm64-v8a / API 30.

Uses only the project-local NDK r27c, CMake and Ninja from build/m2-host (scripts/host_tools.py).
Sources are exported with `git archive` from the verified .deps checkouts, which stay untouched.
Outputs go below ignored build/m2-android/; the staged target prefix is
build/m2-android/prefix/arm64-v8a. Steps: zlib, openssl, inventory, consumer (or all).
Nothing is installed on a device or run on the target.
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
import fetch_upstream  # noqa: E402
import host_tools  # noqa: E402
from host_tools import android_note, field, sha  # noqa: E402

OUT = ROOT / "build/m2-android"
LOGS, SRC, WORK = OUT / "logs", OUT / "src", OUT / "work"
ABI = host_tools.LOCK["abi_baseline"]
API = host_tools.LOCK["native_api"]
PREFIX = OUT / "prefix" / ABI
MANIFEST = OUT / "manifest.json"
NDK_HOME = host_tools.NDK_HOME
NDK_BIN = NDK_HOME / "toolchains/llvm/prebuilt/darwin-x86_64/bin"
CMAKE, NINJA = host_tools.PREFIX / "bin/cmake", host_tools.PREFIX / "bin/ninja"
JOBS = host_tools.JOBS
PAGE_FLAGS = host_tools.LOCK["common_build"]["non_cmake_linker_flags"]
# Android names: see native/android-libs/{zlib/CMakeLists.txt,openssl/50-qbt-android.conf}.
SONAMES = {"libqbt_z.so": "zlib", "libcrypto_3.so": "openssl", "libssl_3.so": "openssl"}
# NDK stable system libraries the staged libraries may depend on, besides each other.
SYSTEM_NEEDED = {"libc.so", "libdl.so", "libm.so", "liblog.so"}
EXPECTED_NEEDED = {"libqbt_z.so": set(), "libcrypto_3.so": set(),
                   "libssl_3.so": {"libcrypto_3.so"}}
OPENSSL_CONFIGURE = ["shared", "no-module", "no-tests", "no-apps", "no-docs", "no-zlib",
                     f"-D__ANDROID_API__={API}", "-g", "-fdebug-compilation-dir=.",
                     # Compiled into libcrypto (OPENSSLDIR/ENGINESDIR); absent on Android.
                     "--prefix=/usr/local", "--openssldir=/usr/local/ssl", "--libdir=lib",
                     *PAGE_FLAGS]


def rel(path):
    return os.path.relpath(path, ROOT)


def env(ndk_first=False):
    keep = {k: os.environ[k] for k in ("HOME", "TMPDIR", "USER", "TERM") if k in os.environ}
    paths = [str(host_tools.PREFIX / "bin"), "/usr/bin", "/bin", "/usr/sbin", "/sbin"]
    keep["PATH"] = os.pathsep.join(([str(NDK_BIN)] if ndk_first else []) + paths)
    keep["LC_ALL"] = "C"
    keep["ANDROID_NDK_ROOT"] = str(NDK_HOME)
    return keep


def run(step, command, cwd=None, capture=False, check=True, ndk_first=False, extra_env=None):
    LOGS.mkdir(parents=True, exist_ok=True)
    log = LOGS / f"{step}.log"
    with log.open("a") as f:
        f.write(f"\n$ (cd {rel(cwd or ROOT)}) {' '.join(map(str, command))}\n")
        f.flush()
        result = subprocess.run([str(c) for c in command], cwd=cwd,
                                env=dict(env(ndk_first), **(extra_env or {})),
                                text=True, stdout=subprocess.PIPE if capture else f,
                                stderr=subprocess.STDOUT)
        if capture:
            f.write(result.stdout)
    if check and result.returncode:
        tail = (result.stdout if capture else log.read_text())[-3000:]
        raise SystemExit(f"{step}: command failed ({result.returncode}); see {rel(log)}\n{tail}")
    return result.stdout if capture else result.returncode


def scrub(text):
    return text.replace(str(ROOT), "<repo>").replace(str(Path.home()), "~")


def record(step, data):
    manifest = json.loads(MANIFEST.read_text()) if MANIFEST.exists() else {"schema_version": 1}
    manifest[step] = dict(data, recorded=time.strftime("%Y-%m-%dT%H:%M:%S%z"))
    MANIFEST.write_text(scrub(json.dumps(manifest, indent=2)) + "\n")
    print(scrub(json.dumps({"event": f"{step}_passed", **data})))


def fresh(*paths):
    for path in paths:
        if path.exists():
            shutil.rmtree(path)
        path.mkdir(parents=True)


def export(name):
    entry = fetch_upstream.load_inputs()[name]
    fetch_upstream.ensure(entry, ROOT / ".deps", verify_only=True)
    dest = SRC / name
    fresh(dest)
    archive = subprocess.run(["git", "-C", str(ROOT / ".deps" / name), "archive", "--format=tar",
                              "HEAD"], stdout=subprocess.PIPE, check=True).stdout
    subprocess.run(["tar", "-x", "-C", str(dest)], input=archive, check=True)
    return dest, entry


def stage_license(name, src, entry):
    dest = PREFIX / "share/licenses" / name
    dest.mkdir(parents=True, exist_ok=True)
    for license_file in entry.get("license_files") or [entry["license_file"]]:
        shutil.copy2(src / license_file, dest / Path(license_file).name)


def require_toolchain():
    host = host_tools.MANIFEST
    data = json.loads(host.read_text()) if host.exists() else {}
    missing = [s for s in ("ndk", "cmake", "ninja") if s not in data]
    if missing or not (NDK_BIN / f"aarch64-linux-android{API}-clang").exists():
        raise SystemExit(f"Project-local toolchain missing {missing}; run "
                         "scripts/host_tools.py ndk ninja cmake first")
    return data


def toolchain_flags():
    return [f"-DCMAKE_TOOLCHAIN_FILE={NDK_HOME}/build/cmake/android.toolchain.cmake",
            f"-DANDROID_ABI={ABI}", f"-DANDROID_PLATFORM=android-{API}",
            f"-DANDROID_STL={host_tools.LOCK['common_build']['ANDROID_STL']}",
            "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON", "-DCMAKE_BUILD_TYPE=RelWithDebInfo",
            "-G", "Ninja", f"-DCMAKE_MAKE_PROGRAM={NINJA}"]


# --- Builds ------------------------------------------------------------------------------

def step_zlib(args):
    require_toolchain()
    src, entry = export("zlib")
    work = WORK / "zlib"
    fresh(work)
    configure = [CMAKE, "-S", ROOT / "native/android-libs/zlib", "-B", work, *toolchain_flags(),
                 f"-DZLIB_SOURCE_DIR={src}", f"-DCMAKE_INSTALL_PREFIX={PREFIX}",
                 f"-DCMAKE_C_FLAGS=-ffile-prefix-map={ROOT}=."]
    run("zlib", configure)
    run("zlib", [CMAKE, "--build", work, "--verbose"])
    run("zlib", [CMAKE, "--install", work])
    stage_license("zlib", src, entry)
    record("zlib", {"commit": entry["commit"], "version": entry["version"],
                    "library": rel(PREFIX / "lib/libqbt_z.so"),
                    "configure": [str(a) for a in configure[1:]]})


def step_openssl(args):
    require_toolchain()
    src, entry = export("openssl")
    work, stage = WORK / "openssl", WORK / "openssl-stage"
    fresh(work, stage)
    # Relative Configure path + -fdebug-compilation-dir keep build paths out of the binaries
    # (OpenSSL compiles its CFLAGS and source paths into libcrypto).
    configure = ["perl", os.path.relpath(src / "Configure", work),
                 f"--config={os.path.relpath(ROOT / 'native/android-libs/openssl/50-qbt-android.conf', work)}",
                 "qbt-android-arm64", *OPENSSL_CONFIGURE]
    run("openssl", configure, cwd=work, ndk_first=True)
    # Make-time CPPFLAGS reach every compile but not buildinf.h (it uses the CPPFLAGS_Q frozen
    # at Configure time), so the prefix map strips NDK/build paths from DWARF without itself
    # being embedded in OpenSSL_version(OPENSSL_CFLAGS).
    make_flags = [f"CPPFLAGS=-D__ANDROID_API__={API} -ffile-prefix-map={ROOT}=."]
    # mkbuildinf.pl compiles "built on: <date>" into libcrypto; pin it to the source commit.
    epoch = subprocess.run(["git", "-C", str(ROOT / ".deps/openssl"), "log", "-1", "--format=%ct",
                            entry["commit"]], capture_output=True, text=True,
                           check=True).stdout.strip()
    date_env = {"SOURCE_DATE_EPOCH": epoch}
    run("openssl", ["make", f"-j{JOBS}", "build_libs", *make_flags], cwd=work, ndk_first=True,
        extra_env=date_env)
    run("openssl", ["make", "install_dev", f"DESTDIR={stage}", *make_flags], cwd=work,
        ndk_first=True, extra_env=date_env)
    staged = stage / "usr/local"
    for sub in ("include/openssl", "lib/cmake/OpenSSL", "lib/pkgconfig"):
        target = PREFIX / sub
        if target.exists():
            shutil.rmtree(target)
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copytree(staged / sub, target, symlinks=True)
    removed = []
    for path in sorted((staged / "lib").iterdir()):
        if path.is_dir():
            continue
        if path.suffix == ".a":  # shared-only runtime policy
            removed.append(path.name)
            continue
        dest = PREFIX / "lib" / path.name
        if dest.exists() or dest.is_symlink():
            dest.unlink()
        shutil.copy2(path, dest, follow_symlinks=False)
    relocated = relocate_pkgconfig(PREFIX / "lib/pkgconfig")
    stage_license("openssl", src, entry)
    makefile = (work / "Makefile").read_text()
    make_vars = {k: (re.search(rf"^{k}=(.*)$", makefile, re.M) or [None, None])[1]
                 for k in ("CC", "CPPFLAGS", "CFLAGS", "LDFLAGS", "OPENSSLDIR")}
    record("openssl", {"commit": entry["commit"], "version": entry["version"],
                       "target": "qbt-android-arm64 (inherits android-arm64)",
                       "configure": configure[2:], "staged_not_shipped": removed,
                       "pkgconfig_relocated": relocated, "source_date_epoch": int(epoch),
                       "make_flags": [scrub(f) for f in make_flags], "make_variables": make_vars})


def relocate_pkgconfig(directory):
    """Make the .pc files relative to their own location instead of /usr/local."""
    changed = []
    for pc in sorted(directory.glob("*.pc")):
        text = pc.read_text()
        new = re.sub(r"^prefix=.*$", "prefix=${pcfiledir}/../..", text, count=1, flags=re.M)
        if new != text:
            pc.write_text(new)
            changed.append(pc.name)
    return changed


# --- Inspection --------------------------------------------------------------------------

def elf_report(step, path):
    readelf = NDK_BIN / "llvm-readelf"
    header = run(step, [readelf, "-h", path], capture=True)
    dynamic = run(step, [readelf, "-d", path], capture=True)
    segments = run(step, [readelf, "-lW", path], capture=True)
    notes = run(step, [readelf, "-n", path], capture=True)
    return {"class": field(header, "Class"), "machine": field(header, "Machine"),
            "type": field(header, "Type"),
            "soname": (re.findall(r"\(SONAME\)\s+Library soname: \[(.+?)\]", dynamic) or [None])[0],
            "needed": re.findall(r"\(NEEDED\)\s+Shared library: \[(.+?)\]", dynamic),
            "runpath": re.findall(r"\((?:RUNPATH|RPATH)\)\s+Library \w+: \[(.+?)\]", dynamic),
            "load_alignments": [l.split()[-1] for l in segments.splitlines()
                                if l.strip().startswith("LOAD")],
            "android_note": android_note(notes), "sha256": sha(path)}


def elf_problems(name, report, expected_needed=None):
    problems = []
    if report["class"] != "ELF64" or report["machine"] != "AArch64":
        problems.append(f"not ELF64 AArch64: {report['class']} {report['machine']}")
    if report["type"] and not report["type"].startswith("DYN"):
        problems.append(f"not a shared object: {report['type']}")
    if name.endswith(".so") and report["soname"] != name:  # executables (PIE) have no SONAME
        problems.append(f"SONAME {report['soname']} != file name")
    if not report["load_alignments"] or any(int(a, 16) < 0x4000
                                            for a in report["load_alignments"]):
        problems.append(f"LOAD alignment below 16 KiB: {report['load_alignments']}")
    if report["android_note"].get("api_level") != API:
        problems.append(f"Android note API {report['android_note'].get('api_level')} != {API}")
    if report["runpath"]:
        problems.append(f"RPATH/RUNPATH set: {report['runpath']}")
    if expected_needed is not None:
        project = {n for n in report["needed"] if n not in SYSTEM_NEEDED}
        if project != expected_needed:
            problems.append(f"NEEDED {report['needed']} (project libs {sorted(project)} != "
                            f"{sorted(expected_needed)})")
    return [f"{name}: {p}" for p in problems]


def leaked_paths(path):
    data = Path(path).read_bytes()
    needles = {str(ROOT), str(Path.home()), "/Users/", "/opt/homebrew"}
    return sorted(n for n in needles if n.encode() in data)


def step_inventory(args):
    lib = PREFIX / "lib"
    files = sorted(p.name for p in lib.iterdir() if not p.is_dir())
    reports, problems = {}, []
    for name in SONAMES:
        path = lib / name
        if not path.is_file() or path.is_symlink():
            problems.append(f"{name}: missing or not a regular file")
            continue
        reports[name] = elf_report("inventory", path)
        reports[name]["size"] = path.stat().st_size
        problems += elf_problems(name, reports[name], EXPECTED_NEEDED[name])
        leaks = leaked_paths(path)
        if leaks:
            problems.append(f"{name}: embeds host paths {leaks}")
    extras = [f for f in files if f not in SONAMES and not (lib / f).is_symlink()]
    if extras:
        problems.append(f"unexpected non-symlink files in lib/: {extras}")
    for pc in (lib / "pkgconfig").glob("*.pc"):
        if "/usr/local" in pc.read_text() or str(ROOT) in pc.read_text():
            problems.append(f"{pc.name}: absolute prefix left in pkg-config file")
    headers = {
        "zlib": re.search(r'#define ZLIB_VERSION "([^"]+)"',
                          (PREFIX / "include/zlib.h").read_text()).group(1),
        "openssl": re.search(r"# define OPENSSL_FULL_VERSION_STR \"([^\"]+)\"",
                             (PREFIX / "include/openssl/opensslv.h").read_text()).group(1)}
    strings = {}
    for name, pattern in (("libqbt_z.so", rb"\0(1\.3\.1)\0"),  # zlibVersion() literal
                          ("libcrypto_3.so", rb"OpenSSL (\d[\d.]+) \d+ \w+ \d{4}"),
                          ("libcrypto_3.so:OPENSSLDIR", rb'OPENSSLDIR: "([^"]+)"')):
        path = lib / name.split(":")[0]
        match = re.search(pattern, path.read_bytes()) if path.exists() else None
        strings[name] = match.group(1).decode() if match else None
    if headers != {"zlib": "1.3.1", "openssl": "3.5.9"} or strings["libqbt_z.so"] != "1.3.1" \
            or strings["libcrypto_3.so"] != "3.5.9":
        problems.append(f"version mismatch: headers {headers}, binaries {strings}")
    licenses = sorted(str(p.relative_to(PREFIX)) for p in (PREFIX / "share/licenses").rglob("*")
                      if p.is_file())
    if problems:
        raise SystemExit("Inventory failed:\n  " + "\n  ".join(problems))
    record("inventory", {"prefix": rel(PREFIX), "lib_files": files, "libraries": reports,
                         "headers": headers, "binary_strings": strings, "licenses": licenses,
                         "host_path_leaks": []})


def step_consumer(args):
    require_toolchain()
    work = WORK / "consumer"
    fresh(work)
    configure = [CMAKE, "-S", ROOT / "native/android-libs/consumer", "-B", work,
                 *toolchain_flags(), f"-DQBT_ANDROID_LIBS_PREFIX={PREFIX}"]
    configure_out = run("consumer", configure, capture=True)
    build_out = run("consumer", [CMAKE, "--build", work, "--verbose"], capture=True)
    imported = dict(re.findall(r"qbt-consumer: (\S+) -> (\S+)", configure_out))
    traced = consumer_traced_libs(build_out)
    deps = run("consumer", [NINJA, "-C", work, "-t", "deps"], capture=True)
    headers = sorted({h.strip() for h in deps.splitlines()
                      if re.search(r"/(zlib|zconf)\.h$|/openssl/(ssl|evp|opensslv)\.h$", h)})
    outputs, problems = {}, []
    staged = {"libqbt_z.so", "libssl_3.so", "libcrypto_3.so"}
    expectations = {"libqbt_android_libs_probe.so": staged,
                    "qbt_android_libs_probe": {"libqbt_android_libs_probe.so", *staged}}
    for name, needed in expectations.items():
        outputs[name] = elf_report("consumer", work / name)
        problems += elf_problems(name, outputs[name], needed)
    problems += consumer_problems(imported, traced, headers, outputs, PREFIX)
    if problems:
        raise SystemExit("Consumer link proof failed:\n  " + "\n  ".join(problems))
    record("consumer", {"imported_targets": imported, "linker_trace": traced,
                        "header_dependencies": headers, "outputs": outputs,
                        "scope": "compile/link only; not run on a device or emulator"})


def consumer_traced_libs(build_out):
    """Shared libraries ld.lld reported via --trace (lines that are plain .so paths)."""
    return sorted({line.strip() for line in build_out.splitlines()
                   if re.fullmatch(r"\S+\.so", line.strip())})


def consumer_problems(imported, traced, headers, outputs, prefix):
    problems = []
    prefix = str(prefix)
    for target in ("ZLIB::ZLIB", "OpenSSL::Crypto", "OpenSSL::SSL"):
        location = imported.get(target, "")
        if not location.startswith(prefix + "/lib/"):
            problems.append(f"{target} imported from {location or 'nowhere'}")
    project = [t for t in traced if re.search(r"/lib(qbt_z|z|ssl\w*|crypto\w*)\.so$", t)]
    # OpenSSL's CMake package links through the libssl.so/libcrypto.so dev symlinks; DT_NEEDED
    # still records the _3 SONAME (checked separately).
    for names in (("libqbt_z.so",), ("libssl_3.so", "libssl.so"),
                  ("libcrypto_3.so", "libcrypto.so")):
        if not any(f"{prefix}/lib/{n}" in project for n in names):
            problems.append(f"linker trace has no staged {names[0]}: {project}")
    foreign = [t for t in project if not t.startswith(prefix + "/")]
    if foreign:
        problems.append(f"linker loaded zlib/OpenSSL from outside the prefix: {foreign}")
    for header in ("zlib.h", "openssl/ssl.h"):
        if f"{prefix}/include/{header}" not in headers:
            problems.append(f"{header} not resolved from the prefix: {headers}")
    if any(not h.startswith(prefix + "/") for h in headers):
        problems.append(f"zlib/OpenSSL headers outside the prefix: {headers}")
    probe = outputs.get("libqbt_android_libs_probe.so", {})
    if "libz.so" in probe.get("needed", []):
        problems.append("probe library depends on the system libz.so")
    return problems


def step_sources(args):
    for name in ("zlib", "openssl"):
        fetch_upstream.ensure(fetch_upstream.load_inputs()[name], ROOT / ".deps", verify_only=True)
    record("sources", {"deps_after_build": {"zlib": "pristine", "openssl": "pristine"}})


STEPS = {"zlib": step_zlib, "openssl": step_openssl, "inventory": step_inventory,
         "consumer": step_consumer, "sources": step_sources}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("steps", nargs="+", choices=[*STEPS, "all"])
    args = parser.parse_args(argv)
    if "all" in args.steps:
        fresh(PREFIX)
        steps = list(STEPS)
    else:
        steps = args.steps
    for name in steps:
        started = time.monotonic()
        STEPS[name](args)
        print(json.dumps({"event": "step_time", "step": name,
                          "seconds": round(time.monotonic() - started, 1)}))


if __name__ == "__main__":
    main()
