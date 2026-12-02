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


class ApplicationIdTest(unittest.TestCase):
    def test_gradle_lock_tooling_and_instrumentation_agree(self):
        root = Path(__file__).parents[1]
        gradle = (root / 'android/app/build.gradle').read_text()
        base = DEV.LOCK['application_id']
        self.assertIn(f"applicationId '{base}'", gradle)
        self.assertIn("namespace 'org.qbittorrent.android'", gradle)
        self.assertNotEqual('org.qbittorrent.android', base)
        self.assertEqual(f'{base}.debug', DEV.APP)
        self.assertEqual(f'{base}.fakeEngine.debug', DEV.FAKE_APP)
        live = (root / 'android/app/src/androidTestRealEngine').rglob('*.kt')
        text = ''.join(p.read_text() for p in live)
        self.assertNotIn('org.qbittorrent.android.debug', text)
        self.assertIn(f'"{DEV.APP}"', text)


class WaitTagTest(unittest.TestCase):
    def test_matches_resource_id_not_visible_text(self):
        screen = [{'text': 'engine.self_check', 'resource-id': ''},
                  {'text': 'Run storage self-check', 'resource-id': 'engine.self_check', 'bounds': '[0,0][10,10]'}]
        with patch.object(DEV, 'nodes', return_value=screen):
            self.assertEqual('Run storage self-check', DEV.wait_tag('engine.self_check')['text'])

    def test_missing_tag_times_out(self):
        with patch.object(DEV, 'nodes', return_value=[{'text': 'Run storage self-check'}]), \
             patch.object(DEV.time, 'sleep'):
            with self.assertRaisesRegex(RuntimeError, 'tag not visible: engine.self_check'):
                DEV.wait_tag('engine.self_check', timeout=0.01)


if __name__ == '__main__':
    unittest.main()
