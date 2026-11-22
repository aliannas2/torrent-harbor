# SPDX-License-Identifier: GPL-3.0-or-later
"""Configure-policy and link-proof gates in android_qt (no toolchain, no build)."""
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).parents[1] / "scripts"))
import android_qt as aq

QT = "/work/qt/arm64-v8a"
PREFIX = "/work/prefix/arm64-v8a"
SYSROOT = "/ndk/sysroot/usr/lib/aarch64-linux-android/30"
SUMMARY = "\n".join(f"  {label} {'.' * 8} {value}" for label, value in aq.SUMMARY_POLICY.items())
CACHE = "\n".join(f"{key}:INTERNAL={value}" for key, value in aq.CACHE_POLICY.items())


class SummaryPolicyTest(unittest.TestCase):
    def test_policy_summary_passes(self):
        self.assertEqual(aq.summary_problems(SUMMARY, CACHE), [])

    def test_rejects_bundled_zlib_runtime_openssl_and_missing_cxx20(self):
        summary = SUMMARY.replace("Using system zlib ........ yes", "Using system zlib ........ no")
        cache = CACHE.replace("QT_FEATURE_openssl_runtime:INTERNAL=OFF",
                              "QT_FEATURE_openssl_runtime:INTERNAL=ON") \
            .replace("QT_FEATURE_cxx20:INTERNAL=ON\n", "")
        problems = " ".join(aq.summary_problems(summary, cache))
        for text in ("Using system zlib", "openssl_runtime", "cxx20"):
            self.assertIn(text, problems)


class NoticeProblemsTest(unittest.TestCase):
    sbom = ("PackageName: QSQLiteDriverPlugin_Attribution_sqlite\n"
            "PackageLicenseConcluded: blessing\n"
            "PackageLicenseConcluded: LicenseRef-Qt-Commercial OR LGPL-3.0-only\n"
            "PackageLicenseDeclared: NOASSERTION\n")

    def test_all_sbom_licenses_staged_passes(self):
        staged = ["blessing.txt", "LicenseRef-Qt-Commercial.txt", "LGPL-3.0-only.txt"]
        self.assertEqual(aq.notice_problems(self.sbom, staged), [])

    def test_rejects_missing_text_and_sqlite_attribution(self):
        sbom = self.sbom.replace("QSQLiteDriverPlugin_Attribution_sqlite", "Core")
        problems = " ".join(aq.notice_problems(sbom, ["LGPL-3.0-only.txt"]))
        self.assertIn("blessing", problems)
        self.assertIn("SQLite", problems)


class QtNeededTest(unittest.TestCase):
    def report(self, needed):
        return {"class": "ELF64", "machine": "AArch64", "type": "DYN (Shared object file)",
                "soname": aq.CORE, "needed": needed, "runpath": [],
                "load_alignments": ["0x4000"], "android_note": {"api_level": aq.API}}

    def test_core_with_staged_zlib_passes(self):
        needed = ["libqbt_z.so", "liblog.so", "libc++_shared.so", "libc.so"]
        self.assertEqual(aq.qt_elf_problems(aq.CORE, self.report(needed), {"libqbt_z.so"}), [])

    def test_plugin_without_soname_passes_but_library_must_have_one(self):
        plugin = f"plugins/tls/libplugins_tls_qopensslbackend_{aq.ABI}.so"
        report = dict(self.report(["libQt6Core_arm64-v8a.so", "libc.so"]), soname=None)
        self.assertEqual(aq.qt_elf_problems(plugin, report, {aq.CORE}), [])
        self.assertIn("SONAME", " ".join(aq.qt_elf_problems(aq.CORE, report, {aq.CORE})))

    def test_rejects_ndk_system_zlib(self):
        problems = " ".join(aq.qt_elf_problems(aq.CORE, self.report(["libz.so", "libc.so"]),
                                               {"libqbt_z.so"}))
        self.assertIn("system libz.so", problems)
        self.assertIn("NEEDED", problems)


class QtConsumerProblemsTest(unittest.TestCase):
    imported = {**{f"Qt6::{m}": f"{QT}/lib/libQt6{m}_arm64-v8a.so"
                   for m in ("Core", "Network", "Sql", "Xml")},
                "Qt6::QTlsBackendOpenSSLPlugin": f"{QT}/plugins/tls/libtls.so",
                "Qt6::QSQLiteDriverPlugin": f"{QT}/plugins/sqldrivers/libsqlite.so",
                "ZLIB::ZLIB": f"{PREFIX}/lib/libqbt_z.so",
                "OpenSSL::SSL": f"{PREFIX}/lib/libssl_3.so",
                "OpenSSL::Crypto": f"{PREFIX}/lib/libcrypto_3.so"}
    traced = sorted([*(f"{QT}/lib/{n}" for n in aq.LIBS), f"{PREFIX}/lib/libqbt_z.so",
                     f"{PREFIX}/lib/libssl_3.so", f"{PREFIX}/lib/libcrypto_3.so",
                     f"{SYSROOT}/libc.so"])
    headers = [f"{QT}/include/QtCore/{aq.QT_VERSION}/QtCore/private/qtcore-config_p.h",
               f"{QT}/include/QtNetwork/qsslsocket.h", f"{PREFIX}/include/zlib.h"]

    def check(self, imported=None, traced=None, headers=None):
        return aq.qt_consumer_problems(imported or self.imported, traced or self.traced,
                                       headers or self.headers, QT, PREFIX)

    def test_staged_selection_passes(self):
        self.assertEqual(self.check(), [])

    def test_rejects_sysroot_zlib_and_foreign_qt(self):
        traced = [t for t in self.traced if "qbt_z" not in t] + \
            [f"{SYSROOT}/libz.so", "/opt/homebrew/lib/libQt6Core.so"]
        imported = dict(self.imported, **{"ZLIB::ZLIB": f"{SYSROOT}/libz.so"})
        problems = " ".join(self.check(imported=imported, traced=traced))
        for text in ("ZLIB::ZLIB imported", "lacks staged", "outside the prefixes"):
            self.assertIn(text, problems)

    def test_rejects_missing_private_header(self):
        problems = " ".join(self.check(headers=self.headers[1:]))
        self.assertIn("qtcore-config_p.h", problems)


if __name__ == "__main__":
    unittest.main()
