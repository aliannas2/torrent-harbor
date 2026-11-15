#!/usr/bin/env python3
"""Read-only host inventory; does not install tools or contact a device."""
import json
import os
from pathlib import Path
import platform
import shutil
import subprocess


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
    report["note"] = "Inventory only; no Android build or device compatibility is proven."
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    inspect()
