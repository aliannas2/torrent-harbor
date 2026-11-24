# SPDX-License-Identifier: GPL-3.0-or-later
import importlib.util
import json
import shutil
import tempfile
import unittest
from pathlib import Path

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


if __name__ == '__main__':
    unittest.main()
