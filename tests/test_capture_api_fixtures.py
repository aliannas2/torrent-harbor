# SPDX-License-Identifier: GPL-3.0-or-later
import importlib.util
import tempfile
import unittest
from pathlib import Path

SPEC = importlib.util.spec_from_file_location('fixture_capture', Path(__file__).parents[1] / 'scripts/capture_api_fixtures.py')
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)


class CaptureBoundaryTest(unittest.TestCase):
    def test_rejects_binary_outside_owned_build_tree(self):
        with tempfile.NamedTemporaryFile() as binary:
            with self.assertRaisesRegex(ValueError, 'source-built fixture'):
                MODULE.capture(Path(binary.name), Path('/unused'))

    def test_sanitizes_nested_temporary_profile_paths(self):
        root = Path('/fixture-temporary')
        value = {'files': [{'save_path': '/fixture-temporary/downloads'}]}
        self.assertEqual({'files': [{'save_path': '/fixture/profile/downloads'}]}, MODULE.sanitize(value, root))

    def test_sensitive_fields_fail_closed(self):
        for key in ('web_ui_api_key', 'apiKey', 'password', 'proxy_password', 'Cookie'):
            with self.subTest(key=key), self.assertRaises(ValueError):
                MODULE.sanitize({'nested': [{key: 'synthetic'}]}, Path('/fixture-temporary'))

    def test_paths_outside_profile_fail_closed(self):
        with self.assertRaises(ValueError):
            MODULE.sanitize({'path': str(Path.home() / 'private')}, Path('/fixture-temporary'))

    def test_passkey_urls_fail_closed(self):
        with self.assertRaises(ValueError):
            MODULE.sanitize('https://example.invalid/?passkey=synthetic', Path('/fixture-temporary'))

    def test_owned_metainfo_encoding_uses_sorted_byte_keys(self):
        self.assertEqual(b'd1:ai2e1:b3:fooe', MODULE.bencode({b'b': b'foo', b'a': 2}))
        with self.assertRaises(TypeError):
            MODULE.bencode('not a supported owned metainfo value')


if __name__ == '__main__':
    unittest.main()
