#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""M2-host-tools: verified NDK plus pinned host CMake, Ninja and Qt tools.

Everything is written below ignored build/m2-host/. Sources are exported with
`git archive` from the verified .deps checkouts, which stay untouched. Builds run
with a sanitized environment so Homebrew tools/libraries cannot be picked up.
Steps: ndk, ninja, cmake, qt, smoke, verify (or all). Never installs system-wide.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import time
import zipfile

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))
import fetch_upstream  # noqa: E402

OUT = ROOT / "build/m2-host"
DOWNLOADS, LOGS, SRC, WORK = OUT / "downloads", OUT / "logs", OUT / "src", OUT / "work"
PREFIX = OUT / "prefix"
QT_PREFIX = PREFIX / "qt-host"
NDK_HOME = OUT / "ndk/android-ndk-r27c"
MANIFEST = OUT / "manifest.json"
LOCK = json.loads((ROOT / "sources/toolchain-lock.json").read_text())["native"]
JOBS = str(os.cpu_count() or 4)
FOREIGN_PREFIXES = ("/opt/homebrew", "/usr/local")
CMAKE_ISOLATION = [f"-DCMAKE_IGNORE_PREFIX_PATH={';'.join(FOREIGN_PREFIXES)}",
                   "-DCMAKE_FIND_USE_PACKAGE_REGISTRY=OFF",
                   "-DCMAKE_FIND_USE_SYSTEM_PACKAGE_REGISTRY=OFF",
                   "-DCMAKE_FIND_FRAMEWORK=FIRST", "-DCMAKE_OSX_ARCHITECTURES=arm64"]
QTBASE_FLAGS = ["-DCMAKE_BUILD_TYPE=Release", "-DBUILD_SHARED_LIBS=ON",
                "-DQT_BUILD_TESTS=OFF", "-DQT_BUILD_EXAMPLES=OFF", "-DQT_ALLOW_DOWNLOAD=OFF",
                "-DFEATURE_framework=OFF", "-DFEATURE_gui=OFF", "-DFEATURE_widgets=OFF",
                "-DFEATURE_dbus=OFF", "-DFEATURE_openssl=OFF", "-DFEATURE_icu=OFF",
                "-DFEATURE_glib=OFF", "-DFEATURE_zstd=OFF", "-DFEATURE_system_zlib=ON",
                "-DFEATURE_system_pcre2=OFF", "-DFEATURE_system_doubleconversion=OFF",
                "-DFEATURE_system_libb2=OFF", "-DFEATURE_system_sqlite=OFF"]
QTTOOLS_FLAGS = ["-DCMAKE_BUILD_TYPE=Release", "-DQT_BUILD_TESTS=OFF",
                 "-DQT_BUILD_EXAMPLES=OFF", "-DQT_ALLOW_DOWNLOAD=OFF", "-DFEATURE_clang=OFF",
                 "-DFEATURE_qdoc=OFF", "-DFEATURE_assistant=OFF", "-DFEATURE_designer=OFF",
                 "-DFEATURE_linguist=ON"]
# Apple clang 21 (CLT/Xcode 26-27) reports __has_builtin(__yield) but requires <arm_acle.h>;
# Qt 6.10.0 qyieldcpu.h calls __yield() without it. Force-include the compiler's own header
# for the host-only build instead of patching Qt sources.
QT_HOST_COMPAT = [f"-DCMAKE_{lang}_FLAGS=-include arm_acle.h"
                  for lang in ("C", "CXX", "OBJC", "OBJCXX")]


def rel(path):
    return os.path.relpath(path, ROOT)


def env():
    """Minimal environment: project prefix first, then only Apple system paths."""
    # DEVELOPER_DIR lets the Qt step select full Xcode without changing the global xcode-select.
    keep = {k: os.environ[k] for k in ("HOME", "TMPDIR", "USER", "LANG", "TERM", "DEVELOPER_DIR")
            if k in os.environ}
    keep["PATH"] = os.pathsep.join([str(PREFIX / "bin"), "/usr/bin", "/bin", "/usr/sbin", "/sbin"])
    keep["LC_ALL"] = "en_US.UTF-8"  # Qt tools warn and switch under "C"
    return keep


def run(step, command, cwd=None, capture=False, check=True):
    """Run a logged command; return stdout when capture=True."""
    LOGS.mkdir(parents=True, exist_ok=True)
    log = LOGS / f"{step}.log"
    with log.open("a") as f:
        f.write(f"\n$ (cd {rel(cwd or ROOT)}) {' '.join(map(str, command))}\n")
        f.flush()
        result = subprocess.run([str(c) for c in command], cwd=cwd, env=env(), text=True,
                                stdout=subprocess.PIPE if capture else f,
                                stderr=subprocess.STDOUT)
        if capture:
            f.write(result.stdout)
    if check and result.returncode:
        tail = (result.stdout if capture else log.read_text())[-3000:]
        raise SystemExit(f"{step}: command failed ({result.returncode}); see {rel(log)}\n{tail}")
    return result.stdout if capture else result.returncode


def sha(path, algo="sha256"):
    h = hashlib.new(algo)
    with open(path, "rb") as f:
        for block in iter(lambda: f.read(1 << 20), b""):
            h.update(block)
    return h.hexdigest()


def record(step, data):
    manifest = json.loads(MANIFEST.read_text()) if MANIFEST.exists() else {"schema_version": 1}
    manifest[step] = dict(data, recorded=time.strftime("%Y-%m-%dT%H:%M:%S%z"))
    text = json.dumps(manifest, indent=2).replace(str(ROOT), "<repo>")
    MANIFEST.write_text(text.replace(str(Path.home()), "~") + "\n")
    print(json.dumps({"event": f"{step}_passed", **data}).replace(str(ROOT), "<repo>"))


def fresh(*paths):
    for path in paths:
        if path.exists():
            shutil.rmtree(path)
        path.mkdir(parents=True)


def export(name):
    """Verify the pristine checkout, then export it to a disposable source copy."""
    entry = fetch_upstream.load_inputs()[name]
    fetch_upstream.ensure(entry, ROOT / ".deps", verify_only=True)
    dest = SRC / name
    fresh(dest)
    source = ROOT / ".deps" / name
    archive = subprocess.run(["git", "-C", str(source), "archive", "--format=tar", "HEAD"],
                             stdout=subprocess.PIPE, check=True).stdout
    subprocess.run(["tar", "-x", "-C", str(dest)], input=archive, check=True)
    return dest, entry["commit"]


def macho_report(path):
    archs = run("inspect", ["lipo", "-archs", path], capture=True).split()
    links = [line.split(" (")[0].strip() for line in
             run("inspect", ["otool", "-L", path], capture=True).splitlines()[1:]]
    foreign = [l for l in links if l.startswith(FOREIGN_PREFIXES)]
    if foreign:
        raise SystemExit(f"{rel(path)} links outside the project/system: {foreign}")
    return {"path": rel(path), "archs": archs, "sha256": sha(path),
            "non_system_links": [l for l in links if not l.startswith(("/usr/lib/", "/System/"))]}


# --- NDK ---------------------------------------------------------------------------------

def step_ndk(args):
    ndk = LOCK["ndk"]
    archive = DOWNLOADS / Path(ndk["url"]).name
    DOWNLOADS.mkdir(parents=True, exist_ok=True)
    if not archive.exists():
        part = archive.with_suffix(".zip.part")
        run("ndk", ["curl", "--fail", "--location", "--proto", "=https", "--tlsv1.2", "--retry",
                    "3", "--continue-at", "-", "--silent", "--show-error", "-o", part, ndk["url"]])
        part.rename(archive)
    size = archive.stat().st_size
    if size != ndk["archive_size_bytes"]:
        raise SystemExit(f"NDK archive size {size} != locked {ndk['archive_size_bytes']}; not extracted")
    sha1 = sha(archive, "sha1")
    if sha1 != ndk["repository_sha1"]:
        raise SystemExit(f"NDK archive SHA-1 {sha1} != locked {ndk['repository_sha1']}; not extracted")
    sha256 = sha(archive)
    with zipfile.ZipFile(archive) as z:
        names = z.namelist()
    tops = {n.split("/", 1)[0] for n in names}
    unsafe = [n for n in names if n.startswith("/") or ".." in Path(n).parts]
    if unsafe or tops != {NDK_HOME.name}:
        raise SystemExit(f"Unexpected NDK archive layout: tops={sorted(tops)} unsafe={unsafe[:3]}")
    if not NDK_HOME.exists():
        NDK_HOME.parent.mkdir(parents=True, exist_ok=True)
        tmp = Path(tempfile.mkdtemp(prefix=".ndk-", dir=NDK_HOME.parent))
        try:
            run("ndk", ["unzip", "-q", archive, "-d", tmp])
            (tmp / NDK_HOME.name).rename(NDK_HOME)
        finally:
            shutil.rmtree(tmp, ignore_errors=True)
    props = {k.strip(): v.strip() for k, v in (line.split("=", 1) for line in
             (NDK_HOME / "source.properties").read_text().splitlines() if "=" in line)}
    revision = props.get("Pkg.Revision", "").strip()
    if revision != ndk["revision"]:
        raise SystemExit(f"NDK Pkg.Revision {revision!r} != locked {ndk['revision']}")
    bin_dir = NDK_HOME / "toolchains/llvm/prebuilt/darwin-x86_64/bin"
    host_bins = {}
    for tool in ("clang", "lld", "llvm-readelf", "llvm-objdump"):
        target = (bin_dir / tool).resolve()
        host_bins[tool] = {"path": rel(target),
                           "file": run("ndk", ["file", "-b", target], capture=True).splitlines()[0],
                           "archs": run("ndk", ["lipo", "-archs", target], capture=True).split()}
    native = all("arm64" in v["archs"] for v in host_bins.values())
    clang = run("ndk", [bin_dir / "clang", "--version"], capture=True).splitlines()[0]
    record("ndk", {"archive": rel(archive), "size_bytes": size, "sha1": sha1, "sha256": sha256,
                   "ndk_home": rel(NDK_HOME), "pkg_revision": revision,
                   "pkg_desc": props.get("Pkg.Desc", "").strip(),
                   "notice_present": (NDK_HOME / "NOTICE").is_file(),
                   "host_binaries": host_bins, "runs_natively_on_arm64": native,
                   "clang_version": clang})


# --- Ninja / CMake -----------------------------------------------------------------------

def step_ninja(args):
    src, commit = export("ninja")
    work = WORK / "ninja"
    fresh(work)
    run("ninja", [sys.executable, src / "configure.py", "--bootstrap"], cwd=work)
    (PREFIX / "bin").mkdir(parents=True, exist_ok=True)
    shutil.copy2(work / "ninja", PREFIX / "bin/ninja")
    version = run("ninja", [PREFIX / "bin/ninja", "--version"], capture=True).strip()
    if version != LOCK["ninja"]["version"]:
        raise SystemExit(f"Built Ninja reports {version}, locked {LOCK['ninja']['version']}")
    record("ninja", {"source_commit": commit, "version": version,
                     "configure": ["configure.py", "--bootstrap"],
                     "python": sys.version.split()[0], "binary": macho_report(PREFIX / "bin/ninja")})


def step_cmake(args):
    if not (PREFIX / "bin/ninja").is_file():
        raise SystemExit("Build the pinned Ninja first: scripts/host_tools.py ninja")
    src, commit = export("cmake")
    work = WORK / "cmake"
    fresh(work)
    flags = ["-DCMAKE_BUILD_TYPE=Release", "-DBUILD_TESTING=OFF", *CMAKE_ISOLATION]
    bootstrap = [src / "bootstrap", f"--prefix={PREFIX}", f"--parallel={JOBS}",
                 "--generator=Ninja", "--no-qt-gui", "--", *flags]
    run("cmake", bootstrap, cwd=work)
    run("cmake", [PREFIX / "bin/ninja", "-j", JOBS], cwd=work)
    run("cmake", [PREFIX / "bin/ninja", "install"], cwd=work)
    first = run("cmake", [PREFIX / "bin/cmake", "--version"], capture=True).splitlines()[0]
    if first != f"cmake version {LOCK['cmake']['version']}":
        raise SystemExit(f"Built CMake reports {first!r}")
    record("cmake", {"source_commit": commit, "version": first.split()[-1],
                     "configure": ["bootstrap", *[str(a) for a in bootstrap[1:]]],
                     "binary": macho_report(PREFIX / "bin/cmake")})


# --- Qt host tools -----------------------------------------------------------------------

def cmake_build(step, src, work, flags, prefix):
    cmake, ninja = PREFIX / "bin/cmake", PREFIX / "bin/ninja"
    configure = [cmake, "-S", src, "-B", work, "-G", "Ninja", f"-DCMAKE_MAKE_PROGRAM={ninja}",
                 f"-DCMAKE_INSTALL_PREFIX={prefix}", *flags, *CMAKE_ISOLATION]
    run(step, configure)
    run(step, [cmake, "--build", work, "--parallel", JOBS])
    run(step, [cmake, "--install", work])
    return [str(a) for a in configure[1:]]


def step_qt(args):
    for tool in ("cmake", "ninja"):
        if not (PREFIX / "bin" / tool).is_file():
            raise SystemExit(f"Build the pinned {tool} first")
    # qtbase's Apple autodetect runs `xcrun xcodebuild -version` unconditionally and aborts
    # without full Xcode; fail before exporting/building so the blocker is explicit.
    probe = subprocess.run(["xcrun", "xcodebuild", "-version"], env=env(), text=True,
                           capture_output=True)
    if probe.returncode:
        raise SystemExit("qt: BLOCKED - Qt 6.10.0 requires full Xcode (xcodebuild) on macOS; "
                         f"xcrun reported: {(probe.stderr or probe.stdout).strip()}")
    qtbase, base_commit = export("qtbase")
    qttools, tools_commit = export("qttools")
    fresh(WORK / "qtbase", WORK / "qttools")
    if QT_PREFIX.exists():
        shutil.rmtree(QT_PREFIX)
    base_cfg = cmake_build("qt", qtbase, WORK / "qtbase", [*QTBASE_FLAGS, *QT_HOST_COMPAT],
                           QT_PREFIX)
    tools_cfg = cmake_build("qt", qttools, WORK / "qttools",
                            [*QTTOOLS_FLAGS, *QT_HOST_COMPAT, f"-DCMAKE_PREFIX_PATH={QT_PREFIX}"],
                            QT_PREFIX)
    shutil.copy2(WORK / "qtbase/config.summary", LOGS / "qtbase-config.summary")
    record("qt", {"qtbase_commit": base_commit, "qttools_commit": tools_commit,
                  "xcode": " ".join(probe.stdout.split()),
                  "prefix": rel(QT_PREFIX), "qtbase_configure": base_cfg,
                  "qttools_configure": tools_cfg,
                  "summary_features": qt_summary_features()})


QT_SUMMARY_LABELS = ("Using system zlib", "Zstandard support", "Qt Gui", "Qt Widgets", "Qt D-Bus",
                     "OpenSSL", "Qt Network", "Qt Sql", "Using system libb2", "ICU")


def qt_summary_features():
    summary = (LOGS / "qtbase-config.summary").read_text()
    return {k: feature(summary, k) for k in QT_SUMMARY_LABELS}


def feature(summary, label):
    for line in summary.splitlines():
        if line.strip().startswith(label + " "):
            return line.split()[-1]
    return None


# --- Smoke build and verification --------------------------------------------------------

def step_smoke(args):
    ndk = json.loads(MANIFEST.read_text()).get("ndk") if MANIFEST.exists() else None
    if not ndk:
        raise SystemExit("Verify the NDK first: scripts/host_tools.py ndk")
    work = WORK / "toolchain-smoke"
    fresh(work)
    flags = [f"-DCMAKE_TOOLCHAIN_FILE={NDK_HOME}/build/cmake/android.toolchain.cmake",
             f"-DANDROID_ABI={LOCK['abi_baseline']}",
             f"-DANDROID_PLATFORM=android-{LOCK['native_api']}",
             f"-DANDROID_STL={LOCK['common_build']['ANDROID_STL']}",
             "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON", "-DCMAKE_BUILD_TYPE=RelWithDebInfo"]
    cmake, ninja = PREFIX / "bin/cmake", PREFIX / "bin/ninja"
    configure = [cmake, "-S", ROOT / "native/toolchain-smoke", "-B", work, "-G", "Ninja",
                 f"-DCMAKE_MAKE_PROGRAM={ninja}", *flags]
    run("smoke", configure)
    run("smoke", [cmake, "--build", work, "--verbose"])
    readelf = NDK_HOME / "toolchains/llvm/prebuilt/darwin-x86_64/bin/llvm-readelf"
    outputs = {}
    for name in ("libqbt_toolchain_smoke.so", "qbt_toolchain_smoke"):
        path = work / name
        header = run("smoke", [readelf, "-h", path], capture=True)
        dynamic = run("smoke", [readelf, "-d", path], capture=True)
        segments = run("smoke", [readelf, "-lW", path], capture=True)
        notes = run("smoke", [readelf, "-n", path], capture=True)
        loads = [l.split()[-1] for l in segments.splitlines() if l.strip().startswith("LOAD")]
        outputs[name] = {
            "class": field(header, "Class"), "machine": field(header, "Machine"),
            "type": field(header, "Type"),
            "needed": re.findall(r"\(NEEDED\)\s+Shared library: \[(.+?)\]", dynamic),
            "soname": (re.findall(r"\(SONAME\)\s+Library soname: \[(.+?)\]", dynamic) or [None])[0],
            "load_alignments": loads,
            "android_note": android_note(notes),
            "sha256": sha(path)}
        if outputs[name]["machine"] != "AArch64" or outputs[name]["class"] != "ELF64":
            raise SystemExit(f"{name}: unexpected ELF {outputs[name]}")
        if any(int(a, 16) < 0x4000 for a in loads):
            raise SystemExit(f"{name}: LOAD alignment below 16 KiB: {loads}")
        if outputs[name]["android_note"]["api_level"] != LOCK["native_api"]:
            raise SystemExit(f"{name}: Android note API differs: {outputs[name]['android_note']}")
    compiler_file = next(work.glob("CMakeFiles/*/CMakeCXXCompiler.cmake")).read_text()
    record("smoke", {"configure": [str(a) for a in configure[1:]],
                     "compiler": cmake_set(compiler_file, "CMAKE_CXX_COMPILER"),
                     "compiler_id": cmake_set(compiler_file, "CMAKE_CXX_COMPILER_VERSION"),
                     "compile_targets": sorted(set(re.findall(r"--target=(\S+)",
                                                              (LOGS / "smoke.log").read_text()))),
                     "outputs": outputs, "scope": "toolchain compile/link only; not run on a device"})


def field(text, key):
    match = re.search(rf"^\s*{key}:\s+(.+)$", text, re.M)
    return match.group(1).strip() if match else None


def cmake_set(text, key):
    match = re.search(rf'^set\({key} "(.*)"\)$', text, re.M)
    return match.group(1) if match else None


def android_note(notes):
    """Decode NT_VERSION 'Android' note: u32 API level, NDK version, NDK build."""
    match = re.search(r"description data: ([0-9a-f ]+)", notes)
    data = bytes.fromhex(match.group(1)) if match else b""
    if len(data) < 132:
        return {"api_level": None}
    text = lambda b: b.split(b"\0", 1)[0].decode()  # noqa: E731
    return {"api_level": int.from_bytes(data[:4], "little"), "ndk_version": text(data[4:68]),
            "ndk_build": text(data[68:132])}


def step_verify(args):
    """Exercise the Qt host tools and re-check pristine sources."""
    bin_dir = QT_PREFIX / "bin"
    libexec = QT_PREFIX / "libexec"
    tools = {}
    for name in ("moc", "rcc", "lrelease", "lupdate", "androiddeployqt"):
        path = next((d / name for d in (libexec, bin_dir) if (d / name).is_file()), None)
        tools[name] = macho_report(path) if path else None
    missing = [n for n in ("moc", "rcc", "lrelease", "lupdate") if not tools[n]]
    if missing:
        raise SystemExit(f"Missing Qt host tools: {missing}")
    work = WORK / "qt-exercise"
    fresh(work)
    path = lambda n: ROOT / tools[n]["path"]  # noqa: E731
    # moc/rcc use QCommandLineParser (--version); the Linguist tools only accept -version.
    versions = {n: run("verify", [path(n), "--version" if n in ("moc", "rcc") else "-version"],
                       capture=True).strip().splitlines()[-1]
                for n in ("moc", "rcc", "lrelease", "lupdate")}
    for name, text in versions.items():
        if "6.10.0" not in text:
            raise SystemExit(f"{name} does not report Qt 6.10.0: {text!r}")
    (work / "widget.h").write_text('#include <QObject>\nclass Probe : public QObject {\n'
                                   '    Q_OBJECT\npublic:\n    QString label() const '
                                   '{ return tr("Engine probe"); }\nsignals:\n    void ready();\n};\n')
    run("verify", [path("moc"), work / "widget.h", "-o", work / "moc_widget.cpp"])
    moc_ok = "qt_meta_stringdata" in (work / "moc_widget.cpp").read_text() or \
        "qt_staticMetaObjectStaticContent" in (work / "moc_widget.cpp").read_text()
    payload = ("qBittorrent resource compression probe\n" * 2000).encode()
    (work / "payload.txt").write_bytes(payload)
    (work / "probe.qrc").write_text('<RCC><qresource prefix="/"><file>payload.txt</file>'
                                    '</qresource></RCC>\n')
    run("verify", [path("rcc"), "--binary", "--compress-algo", "zlib", "probe.qrc",
                   "-o", "probe.rcc"], cwd=work)
    zstd_rc = run("verify", [path("rcc"), "--binary", "--compress-algo", "zstd", "probe.qrc",
                             "-o", "probe-zstd.rcc"], cwd=work, check=False)
    lupdate_out = run("verify", [path("lupdate"), "widget.h", "-ts", "probe.ts"], cwd=work,
                      capture=True)
    ts = (work / "probe.ts").read_text()
    ts = ts.replace('<translation type="unfinished"></translation>',
                    "<translation>Engine probe (translated)</translation>")
    (work / "probe.ts").write_text(ts)
    run("verify", [path("lrelease"), "probe.ts", "-qm", "probe.qm"], cwd=work)
    qm = (work / "probe.qm").read_bytes()
    checks = {
        "moc_generated_metaobject": moc_ok,
        "rcc_zlib_compressed": (work / "probe.rcc").stat().st_size < len(payload) // 10,
        "rcc_zstd_rejected": zstd_rc != 0,
        "lupdate_extracted_source": "Engine probe" in ts and "<name>Probe</name>" in ts,
        "lrelease_wrote_qm": qm.startswith(bytes.fromhex("3cb86418caef9c95cd211cbf60a1bddd")),
    }
    if not all(checks.values()):
        raise SystemExit(f"Qt tool exercise failed: {checks}")
    sources = {}
    for name in ("cmake", "ninja", "qtbase", "qttools"):
        entry = fetch_upstream.load_inputs()[name]
        fetch_upstream.ensure(entry, ROOT / ".deps", verify_only=True)
        sources[name] = "pristine"
    features = qt_summary_features()
    policy = {"Using system zlib": "yes", "Zstandard support": "no", "Qt Gui": "no",
              "Qt Widgets": "no", "Qt D-Bus": "no", "OpenSSL": "no"}
    if any(features[k] != v for k, v in policy.items()):
        raise SystemExit(f"Qt host configuration differs from the lock policy: {features}")
    record("verify", {"tools": tools, "versions": versions, "checks": checks,
                      "qtbase_summary": features,
                      "rcc_sizes": {"payload": len(payload),
                                    "zlib_rcc": (work / "probe.rcc").stat().st_size},
                      "lupdate_summary": lupdate_out.strip().splitlines()[-1:],
                      "deps_after_build": sources})


STEPS = {"ndk": step_ndk, "ninja": step_ninja, "cmake": step_cmake, "qt": step_qt,
         "smoke": step_smoke, "verify": step_verify}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("steps", nargs="+", choices=[*STEPS, "all"])
    args = parser.parse_args(argv)
    steps = list(STEPS) if "all" in args.steps else args.steps
    for name in steps:
        started = time.monotonic()
        STEPS[name](args)
        print(json.dumps({"event": "step_time", "step": name,
                          "seconds": round(time.monotonic() - started, 1)}))


if __name__ == "__main__":
    main()
