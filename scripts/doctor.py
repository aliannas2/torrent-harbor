#!/usr/bin/env python3
"""Read-only host inventory; does not install tools or contact a device."""
import json
import os
import re
from pathlib import Path
import platform
import shutil
import subprocess


ROOT = Path(__file__).resolve().parents[1]


def version(command, pattern=r"(\d+(?:\.\d+)+)"):
    try:
        result = subprocess.run(command, capture_output=True, text=True, timeout=15)
    except (OSError, subprocess.TimeoutExpired):
        return None
    match = re.search(pattern, result.stdout + result.stderr)
    return match.group(1) if result.returncode == 0 and match else None


def pkg_revision(ndk_dir):
    """Read Pkg.Revision from an NDK's source.properties; None when absent."""
    path = ndk_dir / "source.properties"
    if not path.is_file():
        return None
    for line in path.read_text().splitlines():
        key, _, value = line.partition("=")
        if key.strip() == "Pkg.Revision":
            return value.strip()
    return None


def native_inventory(sdk, tools):
    """Compare host state with the M1 native lock; reports, never installs."""
    native = json.loads((ROOT / "sources/toolchain-lock.json").read_text())["native"]
    host = ROOT / "build/m2-host"
    prefix = host / "prefix"
    local = {
        "ndk": (host / "ndk/android-ndk-r27c", None),
        "cmake": (prefix / "bin/cmake", ["--version"]),
        "ninja": (prefix / "bin/ninja", ["--version"]),
        "qt_host": (prefix / "qt-host/bin/qtpaths", ["--qt-query", "QT_VERSION"]),
    }
    path_qmake = shutil.which("qmake") or "/opt/homebrew/opt/qtbase/bin/qmake"
    on_path = {"ndk": pkg_revision(sdk / "ndk" / native["ndk"]["revision"]),
               "cmake": version([tools["cmake"], "--version"]) if tools["cmake"] else None,
               "ninja": version([tools["ninja"], "--version"]) if tools["ninja"] else None,
               "qt_host": version([path_qmake, "-query", "QT_VERSION"])
               if Path(path_qmake).is_file() else None}
    locked = {"ndk": native["ndk"]["revision"], "cmake": native["cmake"]["version"],
              "ninja": native["ninja"]["version"], "qt_host": native["qt"]["host_version"]}
    tools_report = {}
    for name, (path, args) in local.items():
        found = pkg_revision(path) if args is None else (
            version([str(path), *args]) if path.is_file() else None)
        tools_report[name] = {"locked": locked[name], "project_local": found,
                              "path": os.path.relpath(path, ROOT),
                              "matches_lock": found == locked[name],
                              "outside_project": on_path[name]}
    deps = ROOT / ".deps"
    sources = {name: (deps / name / ".git").is_dir() for name in
               ("qbittorrent", "qtbase", "qttools", "cmake", "ninja", "zlib", "openssl",
                "boost", "libtorrent")}
    return {"tools": tools_report,
            "tool_note": "project_local is authoritative; outside_project (PATH/SDK, e.g. the "
                         "host-fixture Homebrew tools) is informational and never selected",
            "host_tools_manifest": os.path.relpath(host / "manifest.json", ROOT)
            if (host / "manifest.json").is_file() else None,
            "missing_or_mismatched": sorted(k for k, v in tools_report.items() if not v["matches_lock"]),
            "apple_clang": version(["clang", "--version"], r"clang version (\S+)"),
            "macos_sdk": version(["xcrun", "--show-sdk-version"]),
            "source_checkouts_present": sources,
            "source_verification": "presence only; run scripts/fetch_upstream.py m2-native --verify-only",
            "free_gib": round(shutil.disk_usage(ROOT).free / 2**30, 1)}


def inspect():
    sdk = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
               or Path.home() / "Library/Android/sdk").expanduser()
    report = {"host": platform.system(), "architecture": platform.machine(),
              "sdk": str(sdk), "sdk_exists": sdk.is_dir()}
    report["tools"] = {name: shutil.which(name) for name in
                       ("git", "java", "cmake", "ninja", "docker", "sdkmanager", "avdmanager")}
    report["sdk_executables"] = {name: str(sdk / folder / name)
                                 if (sdk / folder / name).is_file() else None
                                 for name, folder in (("adb", "platform-tools"), ("emulator", "emulator"))}
    for label, folder in (("platforms", "platforms"), ("build_tools", "build-tools"),
                          ("ndk_versions", "ndk"), ("sdk_cmake_versions", "cmake")):
        path = sdk / folder
        report[label] = sorted(p.name for p in path.iterdir() if p.is_dir()) if path.is_dir() else []
    report["system_images"] = sorted(str(p.relative_to(sdk / "system-images"))
                                    for p in (sdk / "system-images").glob("*/*/*/source.properties"))
    java = report["tools"]["java"]
    if java:
        result = subprocess.run([java, "-version"], capture_output=True, text=True, timeout=15)
        report["java_version"] = (result.stderr or result.stdout).strip()
    report["native_lock"] = native_inventory(sdk, report["tools"])
    report["note"] = "Inventory only; no Android build or device compatibility is proven."
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    inspect()
