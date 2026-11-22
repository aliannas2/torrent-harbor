# SPDX-License-Identifier: GPL-3.0-or-later
"""ELF/link-proof gates in android_libs (no toolchain, no build)."""
from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).parents[1] / "scripts"))
import android_libs as al

PREFIX = "/work/prefix/arm64-v8a"
SYSROOT = "/ndk/sysroot/usr/lib/aarch64-linux-android/30"


def report(**overrides):
    base = {"class": "ELF64", "machine": "AArch64", "type": "DYN (Shared object file)",
            "soname": "libssl_3.so", "needed": ["libcrypto_3.so", "libdl.so", "libc.so"],
            "runpath": [], "load_alignments": ["0x4000", "0x4000"],
            "android_note": {"api_level": al.API}}
    return dict(base, **overrides)


class ElfProblemsTest(unittest.TestCase):
    def test_expected_library_passes(self):
        self.assertEqual(al.elf_problems("libssl_3.so", report(), {"libcrypto_3.so"}), [])

    def test_rejects_unversioned_or_wrong_needed_and_4k_pages(self):
        bad = report(soname="libssl.so", needed=["libcrypto.so", "libc.so"],
                     load_alignments=["0x1000"], runpath=["/usr/local/lib"])
        problems = " ".join(al.elf_problems("libssl_3.so", bad, {"libcrypto_3.so"}))
        for text in ("SONAME", "NEEDED", "16 KiB", "RUNPATH"):
            self.assertIn(text, problems)

    def test_rejects_wrong_api_note(self):
        bad = report(android_note={"api_level": 21})
        self.assertTrue(al.elf_problems("libssl_3.so", bad, {"libcrypto_3.so"}))


class ConsumerProblemsTest(unittest.TestCase):
    imported = {"ZLIB::ZLIB": f"{PREFIX}/lib/libqbt_z.so",
                "OpenSSL::Crypto": f"{PREFIX}/lib/libcrypto.so",
                "OpenSSL::SSL": f"{PREFIX}/lib/libssl.so"}
    traced = [f"{PREFIX}/lib/libqbt_z.so", f"{PREFIX}/lib/libssl.so",
              f"{PREFIX}/lib/libcrypto.so", f"{SYSROOT}/libc.so"]
    headers = [f"{PREFIX}/include/zlib.h", f"{PREFIX}/include/openssl/ssl.h"]
    outputs = {"libqbt_android_libs_probe.so": {"needed": ["libqbt_z.so", "libssl_3.so",
                                                           "libcrypto_3.so"]}}

    def check(self, **changes):
        args = dict(imported=self.imported, traced=self.traced, headers=self.headers,
                    outputs=self.outputs, prefix=PREFIX)
        args.update(changes)
        return al.consumer_problems(**args)

    def test_staged_prefix_passes(self):
        self.assertEqual(self.check(), [])

    def test_sysroot_zlib_is_rejected(self):
        traced = [t for t in self.traced if "qbt_z" not in t] + [f"{SYSROOT}/libz.so"]
        headers = ["/ndk/sysroot/usr/include/zlib.h", self.headers[1]]
        outputs = {"libqbt_android_libs_probe.so": {"needed": ["libz.so", "libssl_3.so"]}}
        problems = " ".join(self.check(imported=dict(self.imported, **{
            "ZLIB::ZLIB": f"{SYSROOT}/libz.so"}), traced=traced, headers=headers,
            outputs=outputs))
        for text in ("ZLIB::ZLIB imported", "no staged libqbt_z.so", "outside the prefix",
                     "zlib.h not resolved", "system libz.so"):
            self.assertIn(text, problems)

    def test_trace_lines_are_only_shared_objects(self):
        log = (f"[3/4] Linking C shared library libqbt_android_libs_probe.so\n{PREFIX}/lib/"
               f"libssl.so\n  {SYSROOT}/libc.so \nprobe.c.o\nld.lld: warning: x.so\n")
        self.assertEqual(al.consumer_traced_libs(log),
                         sorted([f"{PREFIX}/lib/libssl.so", f"{SYSROOT}/libc.so"]))


class PkgconfigTest(unittest.TestCase):
    def test_prefix_becomes_relative(self):
        with tempfile.TemporaryDirectory() as tmp:
            pc = Path(tmp) / "libssl.pc"
            pc.write_text("prefix=/usr/local\nexec_prefix=${prefix}\nlibdir=${exec_prefix}/lib\n")
            self.assertEqual(al.relocate_pkgconfig(Path(tmp)), ["libssl.pc"])
            self.assertTrue(pc.read_text().startswith("prefix=${pcfiledir}/../..\n"))
            self.assertEqual(al.relocate_pkgconfig(Path(tmp)), [])


if __name__ == "__main__":
    unittest.main()
