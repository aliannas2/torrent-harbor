# SPDX-License-Identifier: GPL-3.0-or-later
"""Patch application, ELF/export and APK gates in android_engine (no toolchain, no build)."""
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest import mock

sys.path.insert(0, str(Path(__file__).parents[1] / "scripts"))
import android_engine as ae

ROOT = Path(__file__).parents[1]
QBT = ROOT / ".deps/qbittorrent"


class PatchTest(unittest.TestCase):
    def test_patch_header_records_provenance(self):
        text = (ae.PATCH_DIR / "0001-android-engine-library.patch").read_text()
        for field in ("9213075dd5f7b352208361c6a84c1c115efc898e", "License:", "Origin:",
                      "QBT_ANDROID_ENGINE"):
            self.assertIn(field, text)

    @unittest.skipUnless((QBT / ".git").is_dir(), "pinned qBittorrent checkout not fetched")
    def test_patches_apply_inside_a_parent_repository(self):
        # The export sits inside a Git work tree; git must not skip paths silently.
        with tempfile.TemporaryDirectory() as tmp:
            outer = Path(tmp)
            subprocess.run(["git", "init", "-q", str(outer)], check=True)
            src = outer / "build/src/qbittorrent"
            src.mkdir(parents=True)
            archive = subprocess.run(["git", "-C", str(QBT), "archive", "HEAD", "src/app"],
                                     stdout=subprocess.PIPE, check=True).stdout
            subprocess.run(["tar", "-x", "-C", str(src)], input=archive, check=True)
            logs = outer / "logs"
            with mock.patch.object(ae.libs, "LOGS", logs):
                applied = ae.apply_patches(src)
            self.assertEqual(len(applied), len(ae.patches()))
            self.assertIn("add_library(qbt_app SHARED)", (src / "src/app/CMakeLists.txt").read_text())

    def test_missing_marker_fails_closed(self):
        with tempfile.TemporaryDirectory() as tmp:
            src = Path(tmp)
            with mock.patch.object(ae, "patches", return_value=[]), \
                    self.assertRaises(SystemExit):
                for path in ("src/app/CMakeLists.txt", "src/app/main.cpp", "src/app/application.cpp"):
                    (src / path).parent.mkdir(parents=True, exist_ok=True)
                    (src / path).write_text("unpatched")
                ae.apply_patches(src)


class EngineProblemsTest(unittest.TestCase):
    def report(self, needed, **overrides):
        base = {"class": "ELF64", "machine": "AArch64", "type": "DYN (Shared object file)",
                "soname": ae.LIBRARY, "needed": needed, "runpath": [],
                "load_alignments": ["0x4000"], "android_note": {"api_level": ae.libs.API}}
        return dict(base, **overrides)

    good = [*sorted(ae.aqb.EXPECTED_NEEDED), "liblog.so", "libc++_shared.so", "libc.so"]

    def test_expected_library_passes(self):
        self.assertEqual(ae.engine_problems(self.report(self.good), ["JNI_OnLoad"]), [])

    def test_rejects_extra_exports_wrong_soname_and_missing_liblog(self):
        needed = [n for n in self.good if n != "liblog.so"]
        text = " ".join(ae.engine_problems(self.report(needed, soname="libqbt_app.so"),
                                           ["JNI_OnLoad", "main", "_ZN11Application4execEv"]))
        for word in ("SONAME", "liblog", "exported symbols"):
            self.assertIn(word, text)


class ApkProblemsTest(unittest.TestCase):
    stage = {"libraries": {"libqbtengine.so": {}, "libQt6Core_arm64-v8a.so": {}}}
    entries = ["lib/arm64-v8a/libqbtengine.so", "lib/arm64-v8a/libQt6Core_arm64-v8a.so",
               "lib/arm64-v8a/libdatastore_shared_counter.so", "classes.dex"]
    dex = ("Lorg/qtproject/qt/android/QtNative;Lorg/qtproject/qt/android/QtInputDelegate;"
           "Lorg/qtproject/qt/android/network/QtNetwork;"
           "Lorg/qbittorrent/android/engine/NativeBridge;")
    manifest = "A: http://schemas.android.com/apk/res/android:extractNativeLibs(0x010104ea)=true\n"

    def test_matching_apk_passes(self):
        self.assertEqual(ae.apk_problems(self.entries, self.stage, self.dex, self.manifest), [])

    def test_rejects_missing_lib_other_abi_missing_qt_classes_and_compressed_in_apk(self):
        entries = self.entries[1:] + ["lib/x86_64/libqbtengine.so", "lib/arm64-v8a/libfoo.so"]
        dex = self.dex.replace("QtNative", "Other")
        manifest = self.manifest.replace("=true", "=false")
        text = " ".join(ae.apk_problems(entries, self.stage, dex, manifest))
        for word in ("lacks staged", "other ABIs", "unexpected native", "QtNative", "extractNativeLibs"):
            self.assertIn(word, text)


class DeviceConfigTest(unittest.TestCase):
    def test_config_gate(self):
        sys.path.insert(0, str(ROOT / "scripts"))
        import engine_device as ed
        values = {"Enabled": "true", "Address": "127.0.0.1", "LocalHostAuth": "true",
                  "AuthSubnetWhitelistEnabled": "false", "CSRFProtection": "true",
                  "HostHeaderValidation": "true", "ServerDomains": "127.0.0.1",
                  "UseUPnP": "false", "AlternativeUIEnabled": "false",
                  "ReverseProxySupportEnabled": "false", "HTTPS\\Enabled": "false",
                  "Username": "AbCdEfGhIjKlMn_-", "Password_PBKDF2": '"@ByteArray(x:y)"'}
        self.assertEqual(ed.config_problems(values), [])
        bad = dict(values, Address="0.0.0.0", LocalHostAuth="false", Username="admin")
        text = " ".join(ed.config_problems(bad))
        for word in ("Address", "LocalHostAuth", "Username"):
            self.assertIn(word, text)

    def test_idle_cached_test_process_is_not_busy(self):
        import engine_device as ed
        idle = ("  *APP* UID 10151 ProcessRecord{1 2:example.fixture.test/u0a151}\n"
                "    Proc # 2: cch    b/ /CRE  -------  t: 0 2:example.fixture.test (cch-rec)\n")
        self.assertEqual(ed.instrumentation_busy(idle, ["/usr/bin/python3 other.py"]), [])
        active = idle + "    instr=ActiveInstrumentation{3 example.fixture.test/Runner}\n"
        self.assertTrue(ed.instrumentation_busy(active, []))
        self.assertTrue(ed.instrumentation_busy(idle, ["adb shell am instrument -w x/y"]))

    def test_notification_grant_is_read_for_the_current_user_only(self):
        import engine_device as ed
        dump = ("    User 0: installed=true\n"
                "        android.permission.POST_NOTIFICATIONS: granted=true, flags=[ ]\n"
                "    User 12: installed=true\n"
                "        android.permission.POST_NOTIFICATIONS: granted=false, flags=[ ]\n")
        self.assertTrue(ed.notifications_granted(dump, "0"))
        self.assertFalse(ed.notifications_granted(dump, "12"))
        self.assertFalse(ed.notifications_granted(dump, "1"))


if __name__ == "__main__":
    unittest.main()
