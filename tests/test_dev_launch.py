# SPDX-License-Identifier: GPL-3.0-or-later
import importlib.util
from pathlib import Path
import unittest
from unittest.mock import patch

SPEC = importlib.util.spec_from_file_location('qbt_dev', Path(__file__).parents[1] / 'scripts/dev.py')
DEV = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(DEV)


class LaunchWaitTest(unittest.TestCase):
    def test_timeout_needs_both_ui_assertions_and_a_live_process(self):
        with patch.object(DEV, 'adb', side_effect=['Status: timeout', 'synthetic-pid']), \
             patch.object(DEV, 'wait_ui') as ui, patch.object(DEV, 'emit') as emit:
            DEV.launch()
            self.assertEqual([(('FAILED',), {}), (('engine not packaged',), {})], ui.call_args_list)
            self.assertEqual('launch_wait_timeout', emit.call_args_list[0].args[0])
            self.assertEqual('application_started', emit.call_args_list[1].args[0])

    def test_timeout_with_missing_ui_is_failure(self):
        with patch.object(DEV, 'adb', return_value='Status: timeout'), \
             patch.object(DEV, 'wait_ui', side_effect=RuntimeError('Expected UI missing')), \
             patch.object(DEV, 'emit') as emit:
            with self.assertRaisesRegex(RuntimeError, 'Expected UI missing'):
                DEV.launch()
            self.assertFalse(any(c.args[0] == 'application_started' for c in emit.call_args_list))

    def test_timeout_with_dead_process_is_failure(self):
        with patch.object(DEV, 'adb', side_effect=['Status: timeout', '']), \
             patch.object(DEV, 'wait_ui'), patch.object(DEV, 'emit'):
            with self.assertRaisesRegex(RuntimeError, 'process disappeared'):
                DEV.launch()


if __name__ == '__main__':
    unittest.main()
