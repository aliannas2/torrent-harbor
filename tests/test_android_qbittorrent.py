# SPDX-License-Identifier: GPL-3.0-or-later
"""Configure-policy, link, header, tool, resource and closure gates in android_qbittorrent
(no toolchain, no build)."""
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).parents[1] / "scripts"))
import android_qbittorrent as aqb

QT = "/work/qt/arm64-v8a"
HOST = "/work/qt-host"
LT = "/work/libtorrent/arm64-v8a"
BOOST = "/work/boost/arm64-v8a"
PREFIX = "/work/prefix/arm64-v8a"
SYSROOT = "/ndk/sysroot/usr/lib/aarch64-linux-android/30"


def cache(**overrides):
    values = {**{f"{k}:BOOL": v for k, v in aqb.OPTIONS.items() if k != "DBUS"},
              "CMAKE_BUILD_TYPE:STRING": "RelWithDebInfo",
              **{f"{k}:PATH": f"{QT}/lib/cmake/{k[:-4]}" for k in
                 ("Qt6_DIR", "Qt6Core_DIR", "Qt6CorePrivate_DIR", "Qt6Network_DIR",
                  "Qt6Sql_DIR", "Qt6Xml_DIR")},
              "Qt6LinguistTools_DIR:PATH": f"{HOST}/lib/cmake/Qt6LinguistTools",
              "LibtorrentRasterbar_DIR:PATH": f"{LT}/lib/cmake/LibtorrentRasterbar",
              "Boost_DIR:PATH": f"{BOOST}/lib/cmake/Boost-1.88.0",
              "boost_headers_DIR:PATH": f"{BOOST}/lib/cmake/boost_headers-1.88.0",
              "OpenSSL_DIR:PATH": f"{PREFIX}/lib/cmake/OpenSSL",
              "ZLIB_LIBRARY:FILEPATH": f"{PREFIX}/lib/libqbt_z.so",
              "ZLIB_INCLUDE_DIR:PATH": f"{PREFIX}/include"}
    values.update(overrides)
    return "\n".join(f"{k}={v}" for k, v in values.items())


class CachePolicyTest(unittest.TestCase):
    def check(self, text):
        return aqb.cache_problems(text, qt=QT, qt_host=HOST, lt_prefix=LT, boost=BOOST,
                                  prefix=PREFIX)

    def test_locked_options_and_prefixes_pass(self):
        self.assertEqual(self.check(cache()), [])

    def test_rejects_gui_disabled_webui_and_debug(self):
        text = cache(**{"GUI:BOOL": "ON", "WEBUI:BOOL": "OFF",
                        "CMAKE_BUILD_TYPE:STRING": "Debug"})
        problems = " ".join(self.check(text))
        for word in ("GUI", "WEBUI", "CMAKE_BUILD_TYPE"):
            self.assertIn(word, problems)

    def test_rejects_sysroot_zlib_host_libtorrent_and_target_linguist(self):
        text = cache(**{"ZLIB_LIBRARY:FILEPATH": f"{SYSROOT}/libz.so",
                        "LibtorrentRasterbar_DIR:PATH": "/opt/homebrew/lib/cmake/Lt",
                        "Qt6LinguistTools_DIR:PATH": f"{QT}/lib/cmake/Qt6LinguistTools"})
        problems = " ".join(self.check(text))
        for word in ("zlib resolved", "LibtorrentRasterbar_DIR", "Qt6LinguistTools_DIR"):
            self.assertIn(word, problems)

    def test_dbus_enabled_is_rejected_but_absent_is_accepted(self):
        self.assertEqual(self.check(cache()), [])
        self.assertIn("DBUS", " ".join(self.check(cache(**{"DBUS:BOOL": "ON"}))))


class SummaryTest(unittest.TestCase):
    def test_summary(self):
        ok = {"features enabled": ["WEBUI", "PLUGINS"],
              "features disabled": ["GUI", "STACKTRACE", "TESTING"]}
        self.assertEqual(aqb.summary_problems(ok), [])
        bad = {"features enabled": ["WEBUI", "DBUS", "STACKTRACE"],
               "features disabled": ["GUI", "TESTING", "PLUGINS"]}
        text = " ".join(aqb.summary_problems(bad))
        for word in ("PLUGINS", "STACKTRACE", "DBUS"):
            self.assertIn(word, text)


class ExeProblemsTest(unittest.TestCase):
    def report(self, needed, **overrides):
        base = {"class": "ELF64", "machine": "AArch64", "type": "DYN (Shared object file)",
                "soname": None, "needed": needed, "runpath": [], "load_alignments": ["0x4000"],
                "android_note": {"api_level": aqb.API}}
        return dict(base, **overrides)

    good = [*sorted(aqb.EXPECTED_NEEDED), "liblog.so", "libc++_shared.so", "libc.so"]

    def test_expected_executable_passes(self):
        self.assertEqual(aqb.exe_problems(self.report(self.good)), [])

    def test_rejects_system_zlib_4k_pages_and_runpath(self):
        needed = [n for n in self.good if n != "libqbt_z.so"] + ["libz.so"]
        text = " ".join(aqb.exe_problems(self.report(needed, load_alignments=["0x1000"],
                                                     runpath=["/data/local"])))
        for word in ("NEEDED", "system/unstaged", "16 KiB", "RUNPATH"):
            self.assertIn(word, text)


class LinkProblemsTest(unittest.TestCase):
    trace = "\n".join([*(f"{QT}/lib/{n}" for n in sorted(aqb.QT_LIBS)),
                       f"{LT}/lib/libtorrent-rasterbar.so", f"{PREFIX}/lib/libqbt_z.so",
                       f"{PREFIX}/lib/libssl.so", f"{PREFIX}/lib/libcrypto.so",
                       f"{SYSROOT}/libc.so"]) + "\nclang++ -Wl,--no-allow-shlib-undefined\n"

    def check(self, text):
        return aqb.link_problems(text, qt=QT, lt_prefix=LT, prefix=PREFIX)[1]

    def test_staged_trace_passes(self):
        self.assertEqual(self.check(self.trace), [])

    def test_rejects_foreign_qt_missing_zlib_and_no_undefined_gate(self):
        text = self.trace.replace(f"{PREFIX}/lib/libqbt_z.so", f"{SYSROOT}/libz.so") \
            .replace("--no-allow-shlib-undefined", "") + "/opt/homebrew/lib/libQt6Core.so\n"
        problems = " ".join(self.check(text))
        for word in ("libqbt_z.so", "elsewhere", "no-allow-shlib-undefined"):
            self.assertIn(word, problems)


class HeaderAndToolTest(unittest.TestCase):
    headers = [f"{QT}/include/QtCore/qstring.h", f"{LT}/include/libtorrent/session.hpp",
               f"{BOOST}/include/boost/asio.hpp", f"{PREFIX}/include/openssl/ssl.h",
               f"{PREFIX}/include/zlib.h"]

    def check(self, headers):
        return aqb.header_problems(headers, qt=QT, lt_prefix=LT, boost=BOOST, prefix=PREFIX)[1]

    def test_headers_from_prefixes_pass(self):
        self.assertEqual(self.check(self.headers), [])

    def test_rejects_sysroot_zlib_and_host_boost(self):
        headers = self.headers + ["/ndk/sysroot/usr/include/zlib.h",
                                  "/opt/homebrew/include/boost/version.hpp"]
        text = " ".join(self.check(headers))
        self.assertIn("zlib headers outside", text)
        self.assertIn("boost headers outside", text)

    def test_tools_must_come_from_host_qt(self):
        good = (f'"QT_MOC_EXECUTABLE" : "{HOST}/libexec/moc",\n'
                f'"RCC_EXECUTABLE" : "{HOST}/libexec/rcc",\n{HOST}/bin/lrelease -silent\n')
        self.assertEqual(aqb.tool_problems(good, qt_host=HOST)[1], [])
        bad = good.replace(f"{HOST}/libexec/rcc", "/opt/homebrew/bin/rcc")
        self.assertIn("rcc", " ".join(aqb.tool_problems(bad, qt_host=HOST)[1]))


def resource_source(entries):
    """Fake rcc output: list of (flags) for file entries under one root directory."""
    rows = ["0x0,0x0,0x0,0x0,0x0,0x2,0x0,0x0,0x0,0x1,0x0,0x0,0x0,0x1,"
            "0x0,0x0,0x0,0x0,0x0,0x0,0x0,0x0,"]
    for flags in entries:
        rows.append(f"0x0,0x0,0x0,0x10,0x0,{hex(flags)},0x0,0x0,0x0,0x1,0x0,0x0,0x0,0x0,"
                    "0x0,0x0,0x1,0xa1,0x50,0xfe,0x3b,0x28,")
    return ("static const unsigned char qt_resource_struct[] = {\n" + "\n".join(rows)
            + "\n};\n    int version = 3;\n")


class ResourceStructTest(unittest.TestCase):
    def test_counts_zlib_raw_and_zstd(self):
        parsed = aqb.parse_resource_struct(resource_source([0x1, 0x1, 0x0, 0x4]))
        self.assertEqual((parsed["files"], parsed["dirs"], parsed["zlib"], parsed["raw"],
                          parsed["zstd"]), (4, 1, 2, 1, 1))
        self.assertEqual(parsed["timestamps_ms"], {0x1a150fe3b28})

    def test_missing_struct(self):
        self.assertIsNone(aqb.parse_resource_struct("int x;"))


class ClosureProblemsTest(unittest.TestCase):
    def test_closure_gate(self):
        entries = {"libQt6Core_arm64-v8a.so": {"kind": "project", "load_alignments": ["0x4000"],
                                               "host_path_leaks": [], "runpath": []},
                   "libc.so": {"kind": "platform"}}
        self.assertEqual(aqb.closure_problems(entries), [])
        entries["libfoo.so"] = {"kind": "missing"}
        entries["libc++_shared.so"] = {"kind": "cxx_runtime", "load_alignments": ["0x1000"],
                                       "runpath": []}
        text = " ".join(aqb.closure_problems(entries))
        self.assertIn("libfoo.so", text)
        self.assertIn("libc++_shared.so", text)


if __name__ == "__main__":
    unittest.main()
