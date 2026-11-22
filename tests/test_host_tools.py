# SPDX-License-Identifier: GPL-3.0-or-later
"""NDK archive gating and ELF note decoding in host_tools (no network, no build)."""
import copy
import hashlib
from pathlib import Path
import sys
import tempfile
import unittest
from unittest import mock
import zipfile

sys.path.insert(0, str(Path(__file__).parents[1] / "scripts"))
import host_tools as ht


class NdkGateTest(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp(prefix="ndk-gate-"))
        self.archive = self.tmp / "downloads/android-ndk-r27c-darwin.zip"
        self.archive.parent.mkdir()
        self.lock = copy.deepcopy(ht.LOCK)
        self.lock["ndk"]["url"] = "https://example.invalid/android-ndk-r27c-darwin.zip"
        self.patches = [mock.patch.object(ht, "DOWNLOADS", self.archive.parent),
                        mock.patch.object(ht, "NDK_HOME", self.tmp / "ndk/android-ndk-r27c"),
                        mock.patch.object(ht, "LOGS", self.tmp / "logs"),
                        mock.patch.object(ht, "LOCK", self.lock)]
        for p in self.patches:
            p.start()

    def tearDown(self):
        for p in self.patches:
            p.stop()
        import shutil
        shutil.rmtree(self.tmp)

    def write(self, entries):
        with zipfile.ZipFile(self.archive, "w") as z:
            for name in entries:
                z.writestr(name, "x")
        data = self.archive.read_bytes()
        self.lock["ndk"]["archive_size_bytes"] = len(data)
        self.lock["ndk"]["repository_sha1"] = hashlib.sha1(data).hexdigest()

    def refused(self, fragment):
        with self.assertRaises(SystemExit) as caught:
            ht.step_ndk(None)
        self.assertIn(fragment, str(caught.exception))
        self.assertFalse((self.tmp / "ndk/android-ndk-r27c").exists(), "must not extract")

    def test_size_and_sha1_mismatch_refuse_before_extraction(self):
        self.write(["android-ndk-r27c/source.properties"])
        self.lock["ndk"]["archive_size_bytes"] += 1
        self.refused("size")
        self.write(["android-ndk-r27c/source.properties"])
        self.lock["ndk"]["repository_sha1"] = "0" * 40
        self.refused("SHA-1")

    def test_unexpected_or_unsafe_layout_is_refused(self):
        self.write(["android-ndk-r27c/a", "other/b"])
        self.refused("Unexpected NDK archive layout")
        self.write(["android-ndk-r27c/../../escape"])
        self.refused("Unexpected NDK archive layout")


class AndroidNoteTest(unittest.TestCase):
    def test_decodes_api_level_and_ndk_identity(self):
        data = (30).to_bytes(4, "little") + b"r27c".ljust(64, b"\0") + b"12479018".ljust(64, b"\0")
        notes = "  Android  0x00000084  NT_VERSION (API level)\n    description data: " + \
            " ".join(f"{b:02x}" for b in data)
        self.assertEqual({"api_level": 30, "ndk_version": "r27c", "ndk_build": "12479018"},
                         ht.android_note(notes))
        self.assertEqual({"api_level": None}, ht.android_note("no note"))


class QtSummaryTest(unittest.TestCase):
    def test_reads_dot_leader_labels_not_section_headers(self):
        summary = ("Qt modules and options:\n  Qt Gui ......... no\n  Qt Sql ......... yes\n"
                   "  Zstandard support ...... no\n  Using system zlib ...... yes\n"
                   "Qt Sql:\n  SQL item models ........ yes\n")
        self.assertEqual("no", ht.feature(summary, "Qt Gui"))
        self.assertEqual("yes", ht.feature(summary, "Qt Sql"))
        self.assertEqual("no", ht.feature(summary, "Zstandard support"))
        self.assertIsNone(ht.feature(summary, "Gui"))


if __name__ == "__main__":
    unittest.main()
