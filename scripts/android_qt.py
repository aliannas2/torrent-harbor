#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""M2-android-qt: target qtbase 6.10.0 for arm64-v8a / API 30.

Requires the project-local host tools (scripts/host_tools.py) and the staged zlib/OpenSSL prefix
(scripts/android_libs.py all). qtbase is exported with `git archive` from the verified .deps
checkout, which stays untouched. Outputs go below ignored build/m2-android/; the target Qt prefix
is build/m2-android/qt/arm64-v8a (separate from the library prefix that android_libs.py wipes).
Steps: qt, inventory, consumer, sources (or all). Nothing is installed on a device or run.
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
from android_libs import (ABI, API, CMAKE, JOBS, LOGS, NINJA, OUT, PREFIX, WORK, elf_problems,
                          elf_report, fresh, leaked_paths, record, rel, run)  # noqa: E402

QT_TARGET = OUT / "qt" / ABI
FULL_LOCK = json.loads((ROOT / "sources/toolchain-lock.json").read_text())
QT_VERSION = host_tools.LOCK["qt"]["target_version"]
JDK_HOME = Path(os.environ.get("QBT_JDK_HOME",
                               "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"))
SDK_HOME = Path(os.environ.get("QBT_SDK_HOME", Path.home() / "Library/Android/sdk"))
JAVA_PLATFORM = f"android-{FULL_LOCK['compile_sdk']}"
# Qt-for-Android library names carry the ABI suffix; the SONAME matches the file name.
LIBS = {f"libQt6{m}_{ABI}.so": m for m in ("Core", "Network", "Sql", "Xml")}
PLUGINS = {f"plugins/tls/libplugins_tls_qopensslbackend_{ABI}.so": "TLS OpenSSL backend",
           f"plugins/sqldrivers/libplugins_sqldrivers_qsqlite_{ABI}.so": "SQLite driver"}
CXX_RUNTIME = "libc++_shared.so"
CORE = f"libQt6Core_{ABI}.so"
NETWORK = f"libQt6Network_{ABI}.so"
# Project libraries (besides libc++_shared and NDK system libraries) each output must need.
EXPECTED_NEEDED = {
    CORE: {"libqbt_z.so"},
    NETWORK: {CORE, "libqbt_z.so", "libssl_3.so", "libcrypto_3.so"},  # zlib: HTTP decoding
    f"libQt6Sql_{ABI}.so": {CORE},
    f"libQt6Xml_{ABI}.so": {CORE},
    f"plugins/tls/libplugins_tls_qopensslbackend_{ABI}.so":
        {CORE, NETWORK, "libssl_3.so", "libcrypto_3.so"},
    f"plugins/sqldrivers/libplugins_sqldrivers_qsqlite_{ABI}.so": {CORE, f"libQt6Sql_{ABI}.so"},
    # Built by default on Android with Network; inventoried so no dependency goes unchecked.
    f"plugins/tls/libplugins_tls_qcertonlybackend_{ABI}.so": {CORE, NETWORK},
    f"plugins/networkinformation/libplugins_networkinformation_qandroidnetworkinformation_{ABI}"
    ".so": {CORE, NETWORK},
}
OFF = ("gui", "widgets", "dbus", "concurrent", "testlib", "zstd", "icu", "glib",
       "system_pcre2", "system_doubleconversion", "system_libb2", "system_sqlite",
       "sql_odbc", "sql_psql", "sql_mysql", "sql_mimer", "sql_db2", "sql_ibase", "sql_oci")
ON = ("cxx20", "network", "sql", "xml", "sql_sqlite", "system_zlib")
# config.summary label -> required value (labels as printed by qtbase 6.10.0). C++20 is not
# printed in the summary, so it is checked through CACHE_POLICY instead.
SUMMARY_POLICY = {"Building shared libraries": "yes", "Using system zlib": "yes",
                  "Zstandard support": "no", "Qt Gui": "no", "Qt Widgets": "no",
                  "Qt D-Bus": "no", "Qt Concurrent": "no", "Qt Network": "yes",
                  "Qt Sql": "yes", "Qt Xml": "yes", "OpenSSL": "yes",
                  "Qt directly linked to OpenSSL": "yes", "SQLite": "yes", "ICU": "no",
                  "Using 16KB page sizes in Android": "yes"}
CACHE_POLICY = {"QT_FEATURE_cxx20": "ON", "QT_FEATURE_openssl_linked": "ON",
                "QT_FEATURE_openssl_runtime": "OFF", "QT_FEATURE_system_zlib": "ON",
                "QT_FEATURE_zstd": "OFF", "QT_FEATURE_sql_sqlite": "ON",
                "QT_FEATURE_system_sqlite": "OFF"}
SBOM = f"sbom/qtbase-{QT_VERSION}.spdx"
# Qt's install-time SPDX SBOM lists every bundled attribution per built target with SPDX
# license IDs; qtbase LICENSES/ holds the matching texts. SQLite (public domain "blessing") also
# keeps its upstream attribution record as the lock requires.
NOTICE_FILES = ("src/3rdparty/sqlite/qt_attribution.json",)


def java_env():
    extra = {"JAVA_HOME": str(JDK_HOME), "ANDROID_SDK_ROOT": str(SDK_HOME),
             "PATH": os.pathsep.join([str(JDK_HOME / "bin"), libs.env()["PATH"]])}
    # qtbase autodetect runs `xcrun xcodebuild -version` on macOS hosts before the Android
    # toolchain is applied; Xcode is only probed, never used to compile target code.
    if "DEVELOPER_DIR" in os.environ:
        extra["DEVELOPER_DIR"] = os.environ["DEVELOPER_DIR"]
    return extra


def require_inputs():
    libs.require_toolchain()
    manifest = json.loads(libs.MANIFEST.read_text()) if libs.MANIFEST.exists() else {}
    if "inventory" not in manifest or not (PREFIX / "lib/libqbt_z.so").is_file():
        raise SystemExit("Staged zlib/OpenSSL missing; run scripts/android_libs.py all first")
    probe = subprocess.run(["xcrun", "xcodebuild", "-version"], capture_output=True, text=True,
                           env=dict(libs.env(), **java_env()))
    if probe.returncode:
        raise SystemExit("qt: BLOCKED - qtbase configure needs full Xcode (xcodebuild) on macOS; "
                         "export DEVELOPER_DIR as for scripts/host_tools.py qt")
    if not (host_tools.QT_PREFIX / "libexec/moc").exists():
        raise SystemExit("Host Qt missing; run scripts/host_tools.py qt first")
    version = subprocess.run([JDK_HOME / "bin/java", "-version"], capture_output=True,
                             text=True).stderr
    want = FULL_LOCK["jdk"]["java_version"]
    if f'"{want}"' not in version:
        raise SystemExit(f"JDK at {JDK_HOME} is not {want} (set QBT_JDK_HOME): {version[:200]}")
    props = SDK_HOME / "platforms" / JAVA_PLATFORM / "source.properties"
    revision = host_tools.field(props.read_text().replace("=", ": "), "Pkg.Revision") \
        if props.exists() else None
    if revision != str(FULL_LOCK["compile_sdk_revision"]):
        raise SystemExit(f"{JAVA_PLATFORM} revision {revision} at {SDK_HOME} does not match lock "
                         "(set QBT_SDK_HOME)")
    return {"jdk": want, "java_platform": JAVA_PLATFORM, "platform_revision": revision,
            "android_jar_sha256": host_tools.sha(props.parent / "android.jar")}


def qt_configure_flags():
    lib, inc = PREFIX / "lib", PREFIX / "include"
    prefix_map = f"-ffile-prefix-map={ROOT}=."
    return [*libs.toolchain_flags(), f"-DCMAKE_INSTALL_PREFIX={QT_TARGET}",
            f"-DQT_HOST_PATH={host_tools.QT_PREFIX}", f"-DANDROID_SDK_ROOT={SDK_HOME}",
            f"-DQT_ANDROID_API_USED_FOR_JAVA={JAVA_PLATFORM}",
            "-DBUILD_SHARED_LIBS=ON", "-DQT_BUILD_TESTS=OFF", "-DQT_BUILD_EXAMPLES=OFF",
            "-DQT_ALLOW_DOWNLOAD=OFF", f"-DCMAKE_C_FLAGS={prefix_map}",
            # CMake's file(ARCHIVE_CREATE) stamps the build time into the gzip header of the
            # embedded MIME database; the external `gzip -nc9` path omits it (reproducible Core).
            "-DQT_AVOID_CMAKE_ARCHIVING_API=ON",
            f"-DCMAKE_CXX_FLAGS={prefix_map}",
            *[f"-DFEATURE_{f}=OFF" for f in OFF], *[f"-DFEATURE_{f}=ON" for f in ON],
            "-DINPUT_openssl=linked", f"-DOPENSSL_ROOT_DIR={PREFIX}",
            f"-DOPENSSL_INCLUDE_DIR={inc}", f"-DOPENSSL_SSL_LIBRARY={lib}/libssl_3.so",
            f"-DOPENSSL_CRYPTO_LIBRARY={lib}/libcrypto_3.so",
            f"-DZLIB_INCLUDE_DIR={inc}", f"-DZLIB_LIBRARY={lib}/libqbt_z.so",
            f"-DCMAKE_IGNORE_PREFIX_PATH={';'.join(host_tools.FOREIGN_PREFIXES)}",
            "-DCMAKE_FIND_USE_PACKAGE_REGISTRY=OFF",
            "-DCMAKE_FIND_USE_SYSTEM_PACKAGE_REGISTRY=OFF"]


def sbom_license_ids(sbom):
    ids = set()
    for value in re.findall(r"^(?:PackageLicenseConcluded|PackageLicenseDeclared|"
                            r"LicenseConcluded|LicenseInfoInFile): (.+)$", sbom, re.M):
        ids |= set(re.findall(r"[A-Za-z0-9.+-]+", value))
    return ids - {"OR", "AND", "WITH", "NOASSERTION", "NONE"}


def notice_problems(sbom, staged_licenses):
    missing = sorted(i for i in sbom_license_ids(sbom) if f"{i}.txt" not in staged_licenses)
    problems = [f"SBOM license IDs without staged text: {missing}"] if missing else []
    if "QSQLiteDriverPlugin_Attribution_sqlite" not in sbom:
        problems.append("SBOM lacks the bundled SQLite attribution")
    return problems


def summary_problems(summary, cache=""):
    problems = []
    for key, want in CACHE_POLICY.items():
        got = (re.findall(rf"^{key}:\w+=(.*)$", cache, re.M) or [None])[0]
        if got != want:
            problems.append(f"CMakeCache {key}: {got} != {want}")
    for label, want in SUMMARY_POLICY.items():
        got = host_tools.feature(summary, label)
        if got != want:
            problems.append(f"config.summary {label!r}: {got} != {want}")
    return problems


def step_qt(args):
    inputs = require_inputs()
    src, entry = libs.export("qtbase")
    work = WORK / "qtbase"
    fresh(work, QT_TARGET)
    extra = java_env()
    run("qt", [CMAKE, "-S", src, "-B", work, *qt_configure_flags()], extra_env=extra)
    summary = (work / "config.summary").read_text()
    (LOGS / "qtbase-config.summary").write_text(summary)
    cache = (work / "CMakeCache.txt").read_text()
    problems = summary_problems(summary, cache)
    if problems:
        raise SystemExit("Qt configure policy mismatch:\n  " + "\n  ".join(problems))
    run("qt", [CMAKE, "--build", work, "--parallel", str(JOBS)], extra_env=extra)
    run("qt", [CMAKE, "--install", work], extra_env=extra)
    dest = QT_TARGET / "share/licenses/qtbase"
    shutil.copytree(src / "LICENSES", dest / "LICENSES")
    for notice in NOTICE_FILES:
        shutil.copy2(src / notice, dest / notice.replace("/", "__"))
    resolved = dict(re.findall(r"^(ZLIB_LIBRARY_RELEASE|ZLIB_LIBRARY|OPENSSL_SSL_LIBRARY|"
                               r"OPENSSL_CRYPTO_LIBRARY|Java_JAVAC_EXECUTABLE):\w+=(.*)$",
                               cache, re.M))
    record("qt", {"source": {"commit": entry["commit"]}, "prefix": rel(QT_TARGET),
                  "host_qt": rel(host_tools.QT_PREFIX), **inputs,
                  "summary": {k: host_tools.feature(summary, k) for k in SUMMARY_POLICY},
                  "resolved": resolved})


# --- Inspection --------------------------------------------------------------------------

def project_needed(report):
    return {n for n in report["needed"] if n not in libs.SYSTEM_NEEDED and n != CXX_RUNTIME}


def qt_elf_problems(name, report, expected):
    # Qt plugins are dlopen()ed modules built without a SONAME; libraries must match file names.
    if name.startswith("plugins/") and report["soname"] is None:
        report = dict(report, soname=Path(name).name)
    problems = elf_problems(Path(name).name, report)
    if project_needed(report) != expected:
        problems.append(f"{name}: NEEDED {report['needed']} (project libs "
                        f"{sorted(project_needed(report))} != {sorted(expected)})")
    if "libz.so" in report["needed"]:
        problems.append(f"{name}: depends on the NDK system libz.so")
    return problems


def step_inventory(args):
    reports, problems = {}, []
    for name, expected in EXPECTED_NEEDED.items():
        path = QT_TARGET / (name if "/" in name else f"lib/{name}")
        if not path.is_file() or path.is_symlink():
            problems.append(f"{name}: missing or not a regular file")
            continue
        reports[name] = elf_report("qt-inventory", path)
        reports[name]["size"] = path.stat().st_size
        problems += qt_elf_problems(name, reports[name], expected)
        leaks = leaked_paths(path)
        if leaks:
            problems.append(f"{name}: embeds host paths {leaks}")
    private = QT_TARGET / f"include/QtCore/{QT_VERSION}/QtCore/private"
    checks = {
        "core_private_headers": (private / "qtcore-config_p.h").is_file(),
        "core_private_cmake": (QT_TARGET / "lib/cmake/Qt6CorePrivate/Qt6CorePrivateConfig.cmake")
        .is_file(),
        "network_ssl_header": (QT_TARGET / "include/QtNetwork/qsslsocket.h").is_file(),
        "xml_header": (QT_TARGET / "include/QtXml/qdom.h").is_file(),
        "sql_header": (QT_TARGET / "include/QtSql/qsqldatabase.h").is_file(),
        "android_jars": sorted(p.name for p in (QT_TARGET / "jar").glob("*.jar")),
    }
    for key, value in checks.items():
        if not value:
            problems.append(f"{key}: missing")
    public = (QT_TARGET / "include/QtCore/qconfig.h").read_text()
    private_cfg = QT_TARGET / f"include/QtCore/{QT_VERSION}/QtCore/private/qconfig_p.h"
    privfeat = private_cfg.read_text() if private_cfg.exists() else ""
    defines = {"cxx20": "#define QT_FEATURE_cxx20 1" in public,
               "openssl_linked": "#define QT_FEATURE_openssl_linked 1" in public,
               "system_zlib": "#define QT_FEATURE_system_zlib 1" in privfeat}
    if not all(defines.values()):
        problems.append(f"installed feature defines: {defines}")
    notices = QT_TARGET / "share/licenses/qtbase"
    licenses = sorted(p.name for p in (notices / "LICENSES").glob("*.txt"))
    sbom_path = QT_TARGET / SBOM
    sbom = sbom_path.read_text() if sbom_path.is_file() else ""
    problems += notice_problems(sbom, licenses)
    if sbom and leaked_paths(sbom_path):
        problems.append(f"{SBOM}: embeds host paths {leaked_paths(sbom_path)}")
    for notice in NOTICE_FILES:
        if not (notices / notice.replace("/", "__")).is_file():
            problems.append(f"notice missing: {notice}")
    if problems:
        raise SystemExit("Qt inventory failed:\n  " + "\n  ".join(problems))
    record("qt_inventory", {"prefix": rel(QT_TARGET), "libraries": reports, "checks": checks,
                            "feature_defines": defines, "license_texts": len(licenses),
                            "sbom": {"path": SBOM, "sha256": host_tools.sha(sbom_path),
                                     "license_ids": sorted(sbom_license_ids(sbom))},
                            "host_path_leaks": []})


def step_consumer(args):
    require_inputs()
    work = WORK / "qt-consumer"
    fresh(work)
    lib = PREFIX / "lib"
    configure = [CMAKE, "-S", ROOT / "native/android-qt/consumer", "-B", work,
                 *libs.toolchain_flags(), f"-DQt6_DIR={QT_TARGET}/lib/cmake/Qt6",
                 f"-DQT_HOST_PATH={host_tools.QT_PREFIX}",
                 f"-DQT_HOST_PATH_CMAKE_DIR={host_tools.QT_PREFIX}/lib/cmake",
                 f"-DCMAKE_FIND_ROOT_PATH={QT_TARGET};{PREFIX}",
                 f"-DZLIB_INCLUDE_DIR={PREFIX}/include", f"-DZLIB_LIBRARY={lib}/libqbt_z.so",
                 f"-DOPENSSL_ROOT_DIR={PREFIX}", f"-DOPENSSL_INCLUDE_DIR={PREFIX}/include",
                 f"-DOPENSSL_SSL_LIBRARY={lib}/libssl_3.so",
                 f"-DOPENSSL_CRYPTO_LIBRARY={lib}/libcrypto_3.so",
                 f"-DQBT_QT_PLUGINS={QT_TARGET}/plugins",
                 f"-DCMAKE_IGNORE_PREFIX_PATH={';'.join(host_tools.FOREIGN_PREFIXES)}",
                 "-DCMAKE_FIND_USE_PACKAGE_REGISTRY=OFF"]
    configure_out = run("qt-consumer", configure, capture=True, extra_env=java_env())
    build_out = run("qt-consumer", [CMAKE, "--build", work, "--verbose"], capture=True,
                    extra_env=java_env())
    imported = dict(re.findall(r"qbt-qt-consumer: (\S+) -> (\S+)", configure_out))
    traced = libs.consumer_traced_libs(build_out)
    deps = run("qt-consumer", [NINJA, "-C", work, "-t", "deps"], capture=True)
    headers = sorted({h.strip() for h in deps.splitlines()
                      if re.search(r"/(qtcore-config_p|qsslsocket|qsqldatabase|qdom|"
                                   r"zlib|ssl)\.h$", h)})
    probe = "libqbt_android_qt_probe.so"
    output = elf_report("qt-consumer", work / probe)
    problems = qt_elf_problems(probe, output, {CORE, NETWORK, f"libQt6Sql_{ABI}.so",
                                               f"libQt6Xml_{ABI}.so", "libqbt_z.so",
                                               "libssl_3.so", "libcrypto_3.so"})
    problems += qt_consumer_problems(imported, traced, headers)
    if problems:
        raise SystemExit("Qt consumer link proof failed:\n  " + "\n  ".join(problems))
    record("qt_consumer", {"imported_targets": imported, "linker_trace": traced,
                           "header_dependencies": headers, "output": output,
                           "scope": "compile/link only; not run on a device or emulator"})


def qt_consumer_problems(imported, traced, headers, qt=QT_TARGET, prefix=PREFIX):
    problems = []
    for target in ("Qt6::Core", "Qt6::Network", "Qt6::Sql", "Qt6::Xml",
                   "Qt6::QTlsBackendOpenSSLPlugin", "Qt6::QSQLiteDriverPlugin"):
        if not imported.get(target, "").startswith(f"{qt}/"):
            problems.append(f"{target} imported from {imported.get(target) or 'nowhere'}")
    for target in ("ZLIB::ZLIB", "OpenSSL::SSL", "OpenSSL::Crypto"):
        if not imported.get(target, "").startswith(f"{prefix}/lib/"):
            problems.append(f"{target} imported from {imported.get(target) or 'nowhere'}")
    wanted = {*(f"{qt}/lib/{n}" for n in LIBS), f"{prefix}/lib/libqbt_z.so",
              f"{prefix}/lib/libssl_3.so", f"{prefix}/lib/libcrypto_3.so"}
    missing = sorted(w for w in wanted if w not in traced)
    if missing:
        problems.append(f"linker trace lacks staged libraries: {missing}")
    foreign = [t for t in traced if re.search(r"/lib(z|ssl\w*|crypto\w*|qbt_z|Qt6\w+)\.so$", t)
               and not t.startswith((f"{qt}/", f"{prefix}/"))]
    if foreign:
        problems.append(f"linker loaded Qt/zlib/OpenSSL from outside the prefixes: {foreign}")
    for header in (f"{qt}/include/QtCore/{QT_VERSION}/QtCore/private/qtcore-config_p.h",
                   f"{qt}/include/QtNetwork/qsslsocket.h", f"{prefix}/include/zlib.h"):
        if header not in headers:
            problems.append(f"{header} not used by the probe: {headers}")
    if any(not h.startswith((f"{qt}/", f"{prefix}/")) for h in headers):
        problems.append(f"Qt/zlib/OpenSSL headers outside the prefixes: {headers}")
    return problems


def step_sources(args):
    fetch_upstream.ensure(fetch_upstream.load_inputs()["qtbase"], ROOT / ".deps", verify_only=True)
    record("qt_sources", {"deps_after_build": {"qtbase": "pristine"}})


STEPS = {"qt": step_qt, "inventory": step_inventory, "consumer": step_consumer,
         "sources": step_sources}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("steps", nargs="+", choices=[*STEPS, "all"])
    args = parser.parse_args(argv)
    for name in (list(STEPS) if "all" in args.steps else args.steps):
        started = time.monotonic()
        STEPS[name](args)
        print(json.dumps({"event": "step_time", "step": f"qt:{name}",
                          "seconds": round(time.monotonic() - started, 1)}))


if __name__ == "__main__":
    main()
