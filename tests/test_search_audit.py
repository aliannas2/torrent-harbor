# SPDX-License-Identifier: GPL-3.0-or-later
import hashlib
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

from scripts.search_audit import link_kind, match_score, measure_probe, parse_rows, prepare_runner, top_matches


class SearchAuditTest(unittest.TestCase):
    def test_weighting_normalization_and_token_boundaries(self):
        query = "Café Café S01E01 2024"
        self.assertEqual(match_score(query, "CAFE_S01E01.2024"), 7)
        self.assertEqual(match_score(query, "Cafe.S01E02-2024"), 3)
        self.assertEqual(match_score("Straße", "STRASSE"), 1)
        self.assertEqual(match_score(query, "Cafeteria-as01e01-20244"), 0)

    def test_scores_only_the_first_ten_valid_rows(self):
        good = "magnet:?xt=demo|Caf%C3%A9-S01E01|21|0|5|https://example.test"
        bad = good.replace("S01E01", "S01E10").replace("|0|", "|unknown|")
        rows = parse_rows("fixture", "\n".join(["diagnostic", good, *([bad] * 9), good]))
        self.assertEqual(top_matches("cafe s01e01", rows), {"matched": 1, "sampled": 10})
        self.assertEqual(rows[0].nbSeeders, 0)
        self.assertEqual(rows[1].nbSeeders, -1)
        self.assertEqual(top_matches("cafe", []), {"matched": 0, "sampled": 0})

    def test_link_classification_does_not_fetch_links(self):
        links = [
            ("magnet:?xt=demo", ""),
            ("https://example.test/file.TORRENT?key=1", ""),
            ("https://example.test/detail/1", "https://example.test/detail/1"),
            ("https://example.test/download?id=1", "https://example.test/detail/1"),
            ("https%3A//example.test/detail/1", "https://example.test/detail/1"),
            ("https://example.test/detail%20page", "https://example.test/detail%20page"),
        ]
        rows = parse_rows("fixture", "\n".join(f"{link}|name|1|1|1|site|{detail}" for link, detail in links))
        self.assertEqual([link_kind(row) for row in rows], ["magnet", "torrent", "detail", "other_http", "detail", "detail"])

    def test_runner_can_select_one_provider_and_skips_retired_entries(self):
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            blob = b"# synthetic provider"
            (root / "kept.py").write_bytes(blob)
            manifest = root / "manifest.json"
            manifest.write_text(json.dumps({
                "kept": {"enabled": False, "sha256": hashlib.sha256(blob).hexdigest()},
                "unsupplied": {"enabled": False, "sha256": "0" * 64},
                "retired": {"enabled": False, "retired": True},
            }))
            runner = root / "runner"
            pin = "9213075dd5f7b352208361c6a84c1c115efc898e"
            with patch("scripts.search_audit.subprocess.check_output",
                       side_effect=lambda cmd, **kw: pin if kw.get("text") else b""):
                self.assertEqual(prepare_runner(root, root, runner, manifest, ["kept"]), (["kept"], []))
                with self.assertRaisesRegex(ValueError, "Unknown or retired"):
                    prepare_runner(root, root, root / "second", manifest, ["retired"])
            self.assertEqual({p.name for p in (runner / "engines").iterdir()}, {"kept.py"})

    def test_jackett_configuration_diagnostic_is_not_a_search_result(self):
        diagnostic = b"http://example.test|Jackett%3A%20configuration|-1|-1|-1|http://example.test"
        rows, metrics = measure_probe("jackett", "film", diagnostic, b"", 0, 150)
        self.assertEqual(rows, [])
        self.assertEqual((metrics["status"], metrics["diagnostics"]), ("configuration_error", 1))


if __name__ == "__main__":
    unittest.main()
