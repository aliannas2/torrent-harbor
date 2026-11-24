# SPDX-License-Identifier: GPL-3.0-or-later
"""Offline 16 KB packaging audit (apk_page_size) on synthetic ELF/ZIP inputs."""
from pathlib import Path
import struct
import sys
import tempfile
import unittest
import zipfile

sys.path.insert(0, str(Path(__file__).parents[1] / "scripts"))
import apk_page_size as aps


def elf(loads, machine=aps.EM_AARCH64):
    """Minimal ELF64 LE header plus program headers for (offset, vaddr, align) LOADs."""
    header = bytearray(64)
    header[:6] = b"\x7fELF\x02\x01"
    struct.pack_into("<H", header, 0x12, machine)
    struct.pack_into("<Q", header, 0x20, 64)
    struct.pack_into("<HH", header, 0x36, 56, len(loads))
    phdrs = b"".join(struct.pack("<IIQQQQQQ", aps.PT_LOAD, 5, o, v, v, 0, 0, a)
                     for o, v, a in loads)
    return bytes(header) + phdrs


GOOD = elf([(0, 0, 0x4000), (0x894a50, 0x898a50, 0x4000)])
OWNERS = {"libgood.so": "test owner", "libfour.so": "test owner"}


class AuditTest(unittest.TestCase):
    def apk(self, entries):
        """entries: (name, data, compress_type, pad) where pad shifts the entry by extra bytes."""
        path = Path(self.tmp.name) / "test.apk"
        with zipfile.ZipFile(path, "w") as archive:
            for name, data, compress, pad in entries:
                info = zipfile.ZipInfo(name)
                info.compress_type = compress
                info.extra = b"\0" * pad
                archive.writestr(info, data)
        return path

    def aligned_pad(self, name):
        return aps.PAGE - (30 + len(name)) % aps.PAGE

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)

    def test_extracted_compressed_16k_library_passes(self):
        apk = self.apk([("lib/arm64-v8a/libgood.so", GOOD, zipfile.ZIP_DEFLATED, 0)])
        libraries, problems = aps.audit(apk, True, OWNERS)
        self.assertEqual(problems, [])
        self.assertEqual(libraries[0]["owner"], "test owner")

    def test_in_apk_loading_requires_stored_and_page_aligned_data(self):
        name = "lib/arm64-v8a/libgood.so"
        aligned = self.apk([(name, GOOD, zipfile.ZIP_STORED, self.aligned_pad(name))])
        self.assertEqual(aps.audit(aligned, False, OWNERS)[1], [])
        misaligned = self.apk([(name, GOOD, zipfile.ZIP_STORED, 4)])
        self.assertIn("not 16384-byte aligned", " ".join(aps.audit(misaligned, False, OWNERS)[1]))
        compressed = self.apk([(name, GOOD, zipfile.ZIP_DEFLATED, 0)])
        self.assertIn("extractNativeLibs=false", " ".join(aps.audit(compressed, False, OWNERS)[1]))

    def test_reports_failing_entry_with_owner(self):
        bad = elf([(0, 0, 0x1000), (0x1a50, 0x2a50, 0x1000)])
        apk = self.apk([("lib/arm64-v8a/libgood.so", GOOD, zipfile.ZIP_DEFLATED, 0),
                        ("lib/arm64-v8a/libfour.so", bad, zipfile.ZIP_DEFLATED, 0)])
        problems = aps.audit(apk, True, OWNERS)[1]
        self.assertEqual(len(problems), 2)
        self.assertTrue(all(p.startswith("lib/arm64-v8a/libfour.so [test owner]: LOAD")
                            and "p_align 0x1000" in p for p in problems))

    def test_rejects_incongruent_load_wrong_machine_abi_and_unowned(self):
        apk = self.apk([
            ("lib/arm64-v8a/libgood.so", elf([(0x1000, 0x6000, 0x4000)]), zipfile.ZIP_DEFLATED, 0),
            ("lib/armeabi-v7a/libfour.so", elf([(0, 0, 0x4000)], machine=40),
             zipfile.ZIP_DEFLATED, 0),
            ("lib/arm64-v8a/libnew.so", GOOD, zipfile.ZIP_DEFLATED, 0)])
        problems = " ".join(aps.audit(apk, True, OWNERS)[1])
        for text in ("not congruent", "e_machine 40", "outside lib/arm64-v8a/",
                     "libnew.so [unowned]: no recorded build owner"):
            self.assertIn(text, problems)

    def test_apk_without_native_libraries_fails(self):
        apk = self.apk([("classes.dex", b"dex", zipfile.ZIP_DEFLATED, 0)])
        self.assertEqual(aps.audit(apk, True, OWNERS)[1], ["no native libraries under lib/arm64-v8a/"])


if __name__ == "__main__":
    unittest.main()
