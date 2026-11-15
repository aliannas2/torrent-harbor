# SPDX-License-Identifier: GPL-3.0-or-later
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).parents[1] / "scripts"))
import e2e


class RedactionTest(unittest.TestCase):
    def test_ui_boolean_does_not_hide_actual_credentials(self):
        self.assertIn('password="false"', e2e.redact('<node password="false" />'))
        for secret in ('Bearer synthetic-secret', 'password=synthetic-secret',
                       'apikey=synthetic-secret', 'Set-Cookie: synthetic-secret'):
            with self.assertRaises(RuntimeError):
                e2e.redact('<node password="false" />' + secret)

    def test_home_and_repository_paths_are_redacted(self):
        result = e2e.redact(str(e2e.dev.ROOT / 'build/tooling') + ' ' + str(Path.home() / 'Library'))
        self.assertNotIn(str(Path.home()), result)
        self.assertIn('<repo>/build/tooling', result)

    def test_nested_ui_evidence_is_checked_before_json_escaping(self):
        value = {'commands': [{'stdout': '<node password="false" />'}]}
        self.assertEqual(value, e2e.sanitized(value))
        with self.assertRaises(RuntimeError):
            e2e.sanitized({'commands': [{'stdout': 'password=synthetic-secret'}]})


if __name__ == '__main__':
    unittest.main()
