#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""M3-page-size: offline 16 KB packaging audit of an assembled APK.

Reads the APK only; nothing is extracted, installed or run on a device. For every lib/<abi>/*.so
it checks that the ELF is ARM64 and that each PT_LOAD segment has p_align >= 16 KiB with
p_offset congruent to p_vaddr. ZIP placement is checked against the manifest's
extractNativeLibs: extracted libraries may be compressed, while libraries loaded directly from
the APK must be stored and start on a 16 KiB boundary. Every library must have a recorded
build owner. This is packaging evidence only, not proof that a 16 KB device loads the code.

  python3 scripts/apk_page_size.py APK [--sha256 HEX] [--aapt2 PATH] [--report FILE]
Exit status 0 = no problems, 1 = problems (listed with the owning build step).
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import struct
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[1]
PAGE = 16384
ABI = "arm64-v8a"
EM_AARCH64 = 183
PT_LOAD = 1

QT = "M2 target Qt 6.10.0 (scripts/android_qt.py)"
OWNERS = {
    "libpython3.13.so": "pinned Android CPython (scripts/android_python.sh)",
    "libqbtpython.so": "Android Python launcher (native/android-python)",
    "libQt6Core_arm64-v8a.so": QT,
    "libQt6Network_arm64-v8a.so": QT,
    "libQt6Sql_arm64-v8a.so": QT,
    "libQt6Xml_arm64-v8a.so": QT,
    "libplugins_sqldrivers_qsqlite_arm64-v8a.so": QT,
    "libplugins_tls_qopensslbackend_arm64-v8a.so": QT,
    "libqbt_z.so": "M2-android-libs zlib 1.3.1 (scripts/android_libs.py)",
    "libcrypto_3.so": "M2-android-libs OpenSSL 3.5.9 (scripts/android_libs.py)",
    "libssl_3.so": "M2-android-libs OpenSSL 3.5.9 (scripts/android_libs.py)",
    "libtorrent-rasterbar.so": "M2 libtorrent (scripts/android_libtorrent.py)",
    "libqbtengine.so": "M3-engine-start JNI core (native/android-engine, engine stage)",
    "libc++_shared.so": "NDK r27c prebuilt, copied by the M3 engine stage",
    "libandroidx.graphics.path.so": "Gradle AAR androidx.graphics:graphics-path (prebuilt)",
    "libdatastore_shared_counter.so": "Gradle AAR androidx.datastore:datastore-core-android (prebuilt)",
}


def sha256(path):
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for block in iter(lambda: handle.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


def load_segments(data):
    """PT_LOAD segments of an ELF64 little-endian image, or raise ValueError."""
    if data[:4] != b"\x7fELF":
        raise ValueError("not an ELF file")
    if data[4] != 2 or data[5] != 1:
        raise ValueError("not ELF64 little-endian")
    machine, = struct.unpack_from("<H", data, 0x12)
    if machine != EM_AARCH64:
        raise ValueError(f"e_machine {machine}, expected AArch64 ({EM_AARCH64})")
    phoff, = struct.unpack_from("<Q", data, 0x20)
    phentsize, phnum = struct.unpack_from("<HH", data, 0x36)
    loads = []
    for index in range(phnum):
        (p_type, _flags, offset, vaddr, _paddr, _filesz, _memsz,
         align) = struct.unpack_from("<IIQQQQQQ", data, phoff + index * phentsize)
        if p_type == PT_LOAD:
            loads.append({"offset": offset, "vaddr": vaddr, "align": align})
    if not loads:
        raise ValueError("no PT_LOAD segments")
    return loads


def elf_problems(loads):
    problems = []
    for seg in loads:
        align = seg["align"]
        if align < PAGE or align & (align - 1):
            problems.append(f"LOAD at offset {seg['offset']:#x} p_align {align:#x} < {PAGE:#x}")
        elif seg["offset"] % align != seg["vaddr"] % align:
            problems.append(f"LOAD at offset {seg['offset']:#x} not congruent to vaddr "
                            f"{seg['vaddr']:#x} modulo {align:#x}")
    return problems


def data_offset(apk, info):
    """Offset of an entry's data: local header + name + local extra (which may differ)."""
    apk.seek(info.header_offset)
    header = apk.read(30)
    if header[:4] != b"PK\x03\x04":
        raise ValueError(f"{info.filename}: bad local file header")
    name_len, extra_len = struct.unpack_from("<HH", header, 26)
    return info.header_offset + 30 + name_len + extra_len


def zip_problems(name, method, offset, extract_native_libs):
    stored = method == zipfile.ZIP_STORED
    if not extract_native_libs and not stored:
        return ["compressed but extractNativeLibs=false (must be stored for in-APK loading)"]
    if stored and offset % PAGE:
        return [f"stored at data offset {offset:#x}, not {PAGE}-byte aligned"]
    return []


def find_aapt2():
    sdks = [os.environ.get(k) for k in ("ANDROID_HOME", "ANDROID_SDK_ROOT")]
    sdks.append(str(Path.home() / "Library/Android/sdk"))
    for sdk in filter(None, sdks):
        tools = sorted(Path(sdk, "build-tools").glob("*/aapt2"),
                       key=lambda p: [int(x) for x in re.findall(r"\d+", p.parent.name)])
        if tools:
            return tools[-1]
    raise SystemExit("aapt2 not found; pass --aapt2 or set ANDROID_HOME")


def manifest_extract_native_libs(apk_path, aapt2):
    """extractNativeLibs from the compiled manifest; the platform default is true."""
    out = subprocess.run([str(aapt2), "dump", "xmltree", "--file", "AndroidManifest.xml",
                          str(apk_path)], check=True, capture_output=True, text=True).stdout
    match = re.search(r"extractNativeLibs\(0x010104ea\)=(true|false|0x0+|0xffffffff)", out)
    if not match:
        return True, "absent (platform default true)"
    return match.group(1) in ("true", "0xffffffff"), match.group(1)


def audit(apk_path, extract_native_libs, owners=OWNERS):
    libraries, problems = [], []
    with zipfile.ZipFile(apk_path) as archive, open(apk_path, "rb") as raw:
        for info in archive.infolist():
            parts = info.filename.split("/")
            if parts[0] != "lib" or not info.filename.endswith(".so"):
                continue
            name = parts[-1]
            entry = {"entry": info.filename, "owner": owners.get(name),
                     "compress_type": "stored" if info.compress_type == zipfile.ZIP_STORED
                     else "deflated" if info.compress_type == zipfile.ZIP_DEFLATED
                     else str(info.compress_type),
                     "data_offset": data_offset(raw, info), "problems": []}
            if len(parts) != 3 or parts[1] != ABI:
                entry["problems"].append(f"outside lib/{ABI}/")
            entry["problems"] += zip_problems(name, info.compress_type, entry["data_offset"],
                                              extract_native_libs)
            try:
                entry["loads"] = load_segments(archive.read(info))
                entry["problems"] += elf_problems(entry["loads"])
            except ValueError as error:
                entry["problems"].append(str(error))
            if entry["owner"] is None:
                entry["problems"].append("no recorded build owner")
            libraries.append(entry)
            problems += [f"{info.filename} [{entry['owner'] or 'unowned'}]: {p}"
                         for p in entry["problems"]]
    if not libraries:
        problems.append(f"no native libraries under lib/{ABI}/")
    return libraries, problems


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("apk", type=Path)
    parser.add_argument("--sha256", help="expected APK SHA-256; mismatch is a problem")
    parser.add_argument("--aapt2", type=Path)
    parser.add_argument("--report", type=Path, default=ROOT / "build/m3-page-size/report.json")
    args = parser.parse_args(argv)
    digest = sha256(args.apk)
    extract, raw_value = manifest_extract_native_libs(args.apk, args.aapt2 or find_aapt2())
    libraries, problems = audit(args.apk, extract)
    if args.sha256 and args.sha256.lower() != digest:
        problems.insert(0, f"APK SHA-256 {digest} != expected {args.sha256.lower()}")
    report = {"apk": str(args.apk), "sha256": digest, "page_size": PAGE,
              "extract_native_libs": extract, "extract_native_libs_raw": raw_value,
              "libraries": libraries, "problems": problems, "passed": not problems,
              "scope": "offline ELF/ZIP packaging only; 16 KB device load not exercised"}
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(report, indent=2) + "\n")
    print(f"sha256 {digest}  extractNativeLibs={raw_value}  libraries={len(libraries)}")
    for lib in libraries:
        aligns = ",".join(sorted({f"{s['align']:#x}" for s in lib.get("loads", [])}))
        status = "FAIL" if lib["problems"] else "ok"
        print(f"  {status:4} {lib['entry']}  {lib['compress_type']}@{lib['data_offset']:#x}"
              f"  LOAD align {aligns or '-'}  owner: {lib['owner'] or 'unowned'}")
    for problem in problems:
        print(f"PROBLEM {problem}", file=sys.stderr)
    print(f"{'PASS' if not problems else 'FAIL'}: {len(problems)} problem(s); report {args.report}")
    return 0 if not problems else 1


if __name__ == "__main__":
    sys.exit(main())
