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


def native_inventory(sdk, tools):
    """Compare host state with the M1 native lock; reports, never installs."""
    native = json.loads((ROOT / "sources/toolchain-lock.json").read_text())["native"]
    ndk_dir = sdk / "ndk" / native["ndk"]["revision"]
    qmake = shutil.which("qmake") or "/opt/homebrew/opt/qtbase/bin/qmake"
    found = {
        "ndk": native["ndk"]["revision"] if (ndk_dir / "source.properties").is_file() else None,
        "cmake": version([tools["cmake"], "--version"]) if tools["cmake"] else None,
        "ninja": version([tools["ninja"], "--version"]) if tools["ninja"] else None,
        "qt_host": version([qmake, "-query", "QT_VERSION"]) if Path(qmake).is_file() else None,
    }
    locked = {"ndk": native["ndk"]["revision"], "cmake": native["cmake"]["version"],
              "ninja": native["ninja"]["version"], "qt_host": native["qt"]["host_version"]}
    tools_report = {name: {"locked": locked[name], "found": found[name],
                           "matches_lock": found[name] == locked[name]} for name in locked}
    deps = ROOT / ".deps"
    sources = {name: (deps / name / ".git").is_dir() for name in
               ("qbittorrent", "qtbase", "qttools", "cmake", "ninja", "zlib", "openssl",
                "boost", "libtorrent")}
    return {"tools": tools_report,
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
