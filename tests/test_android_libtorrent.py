# SPDX-License-Identifier: GPL-3.0-or-later
"""Configure-policy, export, symbol, package and link-proof gates in android_libtorrent
(no toolchain, no build)."""
from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).parents[1] / "scripts"))
import android_libtorrent as alt

LT = "/work/libtorrent/arm64-v8a"
BOOST = "/work/boost/arm64-v8a"
PREFIX = "/work/prefix/arm64-v8a"
SYSROOT = "/ndk/sysroot/usr/lib/aarch64-linux-android/30"


def cache(**overrides):
    values = {**{f"{k}:BOOL": v for k, v in alt.LT_OPTIONS.items()},
              "OPENSSL_SSL_LIBRARY:FILEPATH": f"{PREFIX}/lib/libssl_3.so",
              "OPENSSL_CRYPTO_LIBRARY:FILEPATH": f"{PREFIX}/lib/libcrypto_3.so",
              "OPENSSL_INCLUDE_DIR:PATH": f"{PREFIX}/include",
              "CMAKE_CXX_STANDARD:UNINITIALIZED": alt.CXX_STANDARD,
              "Boost_DIR:PATH": f"{BOOST}/lib/cmake/Boost-1.88.0",
              "boost_headers_DIR:PATH": f"{BOOST}/lib/cmake/boost_headers-1.88.0",
              "HAVE_CXX_ATOMICS_WITHOUT_LIB:INTERNAL": "1"}
    values.update(overrides)
    return "\n".join(f"{k}={v}" for k, v in values.items())


class CachePolicyTest(unittest.TestCase):
    def check(self, text):
        return alt.cache_problems(text, prefix=PREFIX, boost=BOOST)

    def test_policy_cache_passes(self):
        self.assertEqual(self.check(cache()), [])

    def test_rejects_disabled_encryption_and_static_build(self):
        problems = " ".join(self.check(cache(**{"encryption:BOOL": "OFF",
                                                "BUILD_SHARED_LIBS:BOOL": "OFF"})))
        self.assertIn("encryption", problems)
        self.assertIn("BUILD_SHARED_LIBS", problems)

    def test_rejects_foreign_openssl_boost_and_gnutls(self):
        text = cache(**{"OPENSSL_SSL_LIBRARY:FILEPATH": "/opt/homebrew/lib/libssl.dylib",
                        "Boost_DIR:PATH": "/opt/homebrew/lib/cmake/Boost-1.88.0",
                        "GNUTLS_LIBRARY:FILEPATH": f"{SYSROOT}/libgnutls.so"})
        problems = " ".join(self.check(text))
        for text in ("OPENSSL_SSL_LIBRARY", "Boost_DIR", "GnuTLS"):
            self.assertIn(text, problems)

    def test_notfound_gnutls_and_libatomic_requirement(self):
        ok = cache(**{"GNUTLS_LIBRARY:FILEPATH": "GNUTLS_LIBRARY-NOTFOUND"})
        self.assertEqual(self.check(ok), [])
        bad = cache(**{"HAVE_CXX_ATOMICS_WITHOUT_LIB:INTERNAL": ""})
        self.assertIn("libatomic", " ".join(self.check(bad)))


SUMMARY_LOG = """-- The following features have been enabled:

 * BUILD_SHARED_LIBS, build libtorrent as a shared library
 * dht, enable support for Mainline DHT
 * encryption, Enables encryption in libtorrent

-- The following RECOMMENDED packages have been found:

 * OpenSSL, Full-strength general purpose cryptography library, <https://www.openssl.org/>

-- The following REQUIRED packages have been found:

 * Threads
 * boost_headers (required version == 1.88.0)
 * Boost

-- The following features have been disabled:

 * static_runtime, build libtorrent with static runtime
 * deprecated-functions, enable deprecated functions for backwards compatibility
 * gnutls, build using GnuTLS instead of OpenSSL

-- Configuring done
"""


class FeatureSummaryTest(unittest.TestCase):
    def test_parses_sections_and_passes(self):
        summary = alt.feature_summary(SUMMARY_LOG)
        self.assertEqual(summary["REQUIRED packages found"], ["Threads", "boost_headers", "Boost"])
        self.assertEqual(alt.summary_problems(summary), [])

    def test_rejects_missing_openssl_and_gnutls_backend(self):
        log = SUMMARY_LOG.replace(" * OpenSSL,", " * GnuTLS,").replace(" * encryption,", " * x,")
        problems = " ".join(alt.summary_problems(alt.feature_summary(log)))
        for text in ("OpenSSL", "encryption", "alternative crypto backend"):
            self.assertIn(text, problems)


class ExportProblemsTest(unittest.TestCase):
    def test_requires_populated_nested_and_empty_excluded(self):
        with tempfile.TemporaryDirectory() as tmp:
            dest = Path(tmp)
            (dest / "deps/try_signal").mkdir(parents=True)
            (dest / "deps/asio-gnutls").mkdir(parents=True)
            report = {"submodules": [{"path": "deps/try_signal"}],
                      "excluded": [{"path": "deps/asio-gnutls"}]}
            self.assertIn("try_signal", " ".join(alt.export_problems(dest, report)))
            (dest / "deps/try_signal/try_signal.cpp").write_text("")
            self.assertEqual(alt.export_problems(dest, report), [])
            (dest / "deps/asio-gnutls/x.hpp").write_text("")
            self.assertIn("asio-gnutls", " ".join(alt.export_problems(dest, report)))


class SymbolProblemsTest(unittest.TestCase):
    symtab = ("0001 t libtorrent::dh_key_exchange::compute_secret(...)\n"
              "0002 t libtorrent::rc4_handler::encrypt(...)\n"
              "0003 t void libtorrent::ssl_stream<libtorrent::http_stream>::connected<...>\n"
              "0004 t sig::detail::handler(int, siginfo_t*, void*)\n")
    dynsym = "".join(f"                 U {s}@OPENSSL_3_3.0.0\n" for s in alt.OPENSSL_IMPORTS) \
        + "                 U __cxa_throw\n                 U memcpy@LIBC\n"

    def test_compiled_in_and_versioned_imports_pass(self):
        compiled, versions, problems = alt.symbol_problems(self.symtab, self.dynsym)
        self.assertEqual(problems, [])
        self.assertTrue(all(compiled.values()))
        self.assertEqual(versions["OPENSSL_3_3.0.0"], len(alt.OPENSSL_IMPORTS))

    def test_rejects_missing_encryption_try_signal_and_openssl(self):
        symtab = self.symtab.replace("dh_key_exchange", "x").replace("sig::detail", "y")
        _, _, problems = alt.symbol_problems(symtab, "                 U memcpy@LIBC\n")
        text = " ".join(problems)
        for word in ("encryption", "try_signal", "SSL_CTX_new"):
            self.assertIn(word, text)


class PackageProblemsTest(unittest.TestCase):
    defines = ";".join(sorted(alt.REQUIRED_DEFINES) + ["OPENSSL_NO_SSL3"])
    targets = (f'  INTERFACE_COMPILE_DEFINITIONS "{defines}"\n'
               '  INTERFACE_LINK_LIBRARIES "Threads::Threads;OpenSSL::SSL;Boost::headers"\n')
    config = "find_dependency(Threads)\nfind_dependency(OpenSSL)\nfind_dependency(Boost)\n"

    def test_expected_package_passes(self):
        self.assertEqual(alt.package_problems(self.targets, self.config)[3], [])

    def test_rejects_disabled_encryption_extra_link_and_missing_dependency(self):
        targets = self.targets.replace("TORRENT_USE_OPENSSL", "TORRENT_DISABLE_ENCRYPTION") \
            .replace("Boost::headers", "Boost::headers;atomic")
        config = self.config.replace("find_dependency(OpenSSL)\n", "")
        text = " ".join(alt.package_problems(targets, config)[3])
        for word in ("TORRENT_USE_OPENSSL", "TORRENT_DISABLE_ENCRYPTION", "atomic", "find_dep"):
            self.assertIn(word, text)


class LtElfProblemsTest(unittest.TestCase):
    def report(self, needed):
        return {"class": "ELF64", "machine": "AArch64", "type": "DYN (Shared object file)",
                "soname": alt.LIBRARY, "needed": needed, "runpath": [],
                "load_alignments": ["0x4000"], "android_note": {"api_level": alt.API}}

    def test_expected_needed_passes(self):
        needed = ["libdl.so", "libssl_3.so", "libcrypto_3.so", "libm.so", "libc++_shared.so",
                  "libc.so"]
        self.assertEqual(alt.lt_elf_problems(alt.LIBRARY, self.report(needed),
                                             alt.EXPECTED_NEEDED), [])

    def test_rejects_platform_openssl_libatomic_and_static_runtime(self):
        needed = ["libssl.so", "libcrypto.so", "libatomic.so", "libc.so"]
        text = " ".join(alt.lt_elf_problems(alt.LIBRARY, self.report(needed),
                                            alt.EXPECTED_NEEDED))
        for word in ("NEEDED", "libc++_shared", "system/unstaged"):
            self.assertIn(word, text)


class ConsumerProblemsTest(unittest.TestCase):
    imported = {"LibtorrentRasterbar::torrent-rasterbar": f"{LT}/lib/{alt.LIBRARY}",
                "OpenSSL::SSL": f"{PREFIX}/lib/libssl_3.so",
                "OpenSSL::Crypto": f"{PREFIX}/lib/libcrypto_3.so",
                "Boost::headers": f"{BOOST}/include"}
    traced = [f"{LT}/lib/{alt.LIBRARY}", f"{PREFIX}/lib/libssl_3.so",
              f"{PREFIX}/lib/libcrypto_3.so", f"{SYSROOT}/libc.so"]
    headers = [f"{LT}/include/libtorrent/session_params.hpp",
               f"{BOOST}/include/boost/version.hpp",
               f"{PREFIX}/include/openssl/opensslv.h"]

    def check(self, imported=None, traced=None, headers=None):
        return alt.lt_consumer_problems(imported or self.imported, traced or self.traced,
                                        headers or self.headers, lt=LT, boost=BOOST,
                                        prefix=PREFIX)

    def test_staged_resolution_passes(self):
        self.assertEqual(self.check(), [])

    def test_rejects_host_boost_and_foreign_openssl(self):
        headers = self.headers + ["/opt/homebrew/include/boost/asio.hpp"]
        traced = self.traced + ["/opt/homebrew/lib/libssl.so"]
        imported = dict(self.imported, **{"Boost::headers": "/opt/homebrew/include"})
        text = " ".join(self.check(imported, traced, headers))
        for word in ("Boost::headers", "boost headers outside", "outside the prefixes"):
            self.assertIn(word, text)

    def test_rejects_missing_trace_and_header(self):
        text = " ".join(self.check(traced=self.traced[1:], headers=self.headers[:2]))
        self.assertIn("linker trace lacks", text)
        self.assertIn("no openssl header", text)


if __name__ == "__main__":
    unittest.main()
