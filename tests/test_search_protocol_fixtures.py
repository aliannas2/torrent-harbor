# SPDX-License-Identifier: GPL-3.0-or-later
import importlib.util
import json
import shutil
import subprocess
import tempfile
import time
import unittest
from pathlib import Path

from scripts.search_audit import NOVA_SOURCE, apply_android_nova_patches, prepare_runner

SPEC = importlib.util.spec_from_file_location(
    'search_protocol_fixtures', Path(__file__).parents[1] / 'scripts/search_protocol_fixtures.py')
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)
SOURCE = MODULE.default_source()
PYTHON = shutil.which('python3')


@unittest.skipUnless((SOURCE / '.git').exists(), f'pinned qBittorrent source not at {SOURCE} (set QBT_SOURCE)')
class SearchProtocolFixtureDriftTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.fixtures = Path(self.tmp.name) / 'search-protocol'
        shutil.copytree(MODULE.FIXTURES, self.fixtures)

    def tearDown(self):
        self.tmp.cleanup()

    def edit_json(self, name, mutate):
        path = self.fixtures / name
        data = json.loads(path.read_text(encoding='utf-8'))
        mutate(data)
        path.write_text(json.dumps(data, ensure_ascii=False), encoding='utf-8')

    def test_committed_fixtures_match_pinned_emitter(self):
        self.assertEqual([], MODULE.check(MODULE.FIXTURES, SOURCE, PYTHON))

    def test_detects_changed_emitter_bytes(self):
        stream = self.fixtures / 'streams/all-fields.bin'
        stream.write_bytes(stream.read_bytes().replace(b'|120|', b'|121|'))
        problems = MODULE.check(self.fixtures, SOURCE, PYTHON)
        self.assertTrue(any('drifted from committed bytes' in p for p in problems), problems)

    def test_detects_changed_synthetic_input(self):
        self.edit_json(MODULE.INPUTS, lambda d: d['cases'][0]['records'][0].update(seeds=1))
        problems = MODULE.check(self.fixtures, SOURCE, PYTHON)
        self.assertTrue(any(p.startswith('all-fields: emitter output drifted') for p in problems), problems)

    def test_detects_upstream_hash_change(self):
        rel = 'src/base/search/searchhandler.cpp'
        self.edit_json(MODULE.EXPECTED, lambda d: d['upstream']['source_sha256'].update({rel: '0' * 64}))
        problems = MODULE.check(self.fixtures, SOURCE, PYTHON)
        self.assertTrue(any(rel in p and p.startswith('expected') for p in problems), problems)

    def test_split_chunks_must_reassemble_observed_stream(self):
        chunk = self.fixtures / 'chunks/unicode-split.2.bin'
        data = chunk.read_bytes()[:-1]
        chunk.write_bytes(data)
        self.edit_json(MODULE.EXPECTED, lambda d: d['cases'][2]['chunks'][1].update(sha256=MODULE.sha256(data)))
        problems = MODULE.check(self.fixtures, SOURCE, PYTHON)
        self.assertIn('unicode-split-two-chunks: chunks no longer concatenate to streams/unicode.bin', problems)

    def test_requires_basis_labels(self):
        self.edit_json(MODULE.EXPECTED, lambda d: d['cases'][0].pop('outcome_basis'))
        problems = MODULE.check(self.fixtures, SOURCE, PYTHON)
        self.assertTrue(any('outcome_basis' in p for p in problems), problems)


@unittest.skipUnless((SOURCE / '.git').exists(), f'pinned qBittorrent source not at {SOURCE} (set QBT_SOURCE)')
class AndroidSearchProtocolTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        temp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(temp.cleanup)
        cls.root = Path(temp.name)
        cls.runner = cls.root / NOVA_SOURCE
        manifest = cls.root / 'manifest.json'
        manifest.write_text('{}')
        prepare_runner(SOURCE, cls.root, cls.runner, manifest, ['torrentscsv'])
        apply_android_nova_patches(cls.root, 'working-tree')
        cls.jobs = json.loads((MODULE.FIXTURES / 'android-jobs.json').read_text())

    def write_provider(self, name, body):
        (self.runner / 'engines' / f'{name}.py').write_text(
            f"""from novaprinter import prettyPrinter
import socket
import time

class {name}:
    def search(self, query):
        assert socket.getdefaulttimeout() == 12
{body}
""")

    def search(self, providers, timeout):
        return subprocess.run(
            [PYTHON, '-I', '-B', '-X', 'utf8', self.runner / 'nova2.py', ','.join(providers), 'all', 'synthetic'],
            cwd=self.root, capture_output=True, text=True, timeout=timeout,
        )

    def test_concurrent_writes_keep_long_records_intact(self):
        job = self.jobs['concurrent']
        names = job['providers']
        (self.runner / 'engines/_barrier.py').write_text(
            f'from threading import Barrier\nready = Barrier({len(names)}, timeout=5)\n')
        expected = []
        for name in names:
            title = 'x' * job['title_length']
            self.write_provider(name, f"""        from engines._barrier import ready
        ready.wait()
        for i in range({job['rows_per_provider']}):
            prettyPrinter(dict(link='https://fixture.invalid/{name}/' + str(i),
                name='{name}-' + str(i) + ':{title}', size=21, seeds=3, leech=2,
                engine_url='https://fixture.invalid', desc_link='', pub_date=-1))""")
            expected.extend(f'https://fixture.invalid/{name}/{i}|{name}-{i}%3A{title}|21|3|2|'
                            'https://fixture.invalid||-1' for i in range(job['rows_per_provider']))
        result = self.search(names, timeout=12)
        self.assertEqual(result.returncode, job['exit_code'], result.stderr)
        self.assertEqual(result.stderr, '')
        self.assertTrue(result.stdout.endswith('\n'))
        self.assertCountEqual(result.stdout.splitlines(), expected)

    def test_provider_deadline_ends_process_and_keeps_completed_rows(self):
        job = self.jobs['timeout']
        self.write_provider('fast', """        prettyPrinter(dict(link='https://fixture.invalid/fast',
            name='fast-0', size=1, seeds=0, leech=0, engine_url='https://fixture.invalid'))""")
        self.write_provider('slow', '        time.sleep(60)')
        start = time.monotonic()
        result = self.search(job['providers'], timeout=job['deadline_seconds'] + 5)
        self.assertGreaterEqual(time.monotonic() - start, job['deadline_seconds'])
        self.assertEqual(result.returncode, job['exit_code'], result.stderr)
        self.assertEqual(result.stderr.strip(), job['stderr'])
        self.assertEqual([line.split('|')[1] for line in result.stdout.splitlines()], job['retained_titles'])
        self.assertTrue(result.stdout.endswith('\n'))


if __name__ == '__main__':
    unittest.main()
