# SPDX-License-Identifier: GPL-3.0-or-later
import hashlib
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

from scripts.stage_personal_search import stage_pack


class StagePersonalSearchTest(unittest.TestCase):
    def setUp(self):
        temporary = TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.source = Path(temporary.name) / "source"
        self.source.mkdir()
        self.stage = Path(temporary.name) / "stage"
        self.script = b"# upstream notice\n"
        self.notice = b"Full upstream license text\n"
        self.entry = {
            "enabled": True,
            "license": "MIT",
            "license_notice": "Preserve upstream attribution.",
            "sha256": hashlib.sha256(self.script).hexdigest(),
        }

    def test_stages_only_active_exact_bytes_and_notices(self):
        for name in ("enabled", "disabled", "retired", "unlisted"):
            (self.source / f"{name}.py").write_bytes(self.script)
        (self.source / "enabled.LICENSE").write_bytes(self.notice)
        manifest = {
            "enabled": dict(self.entry, license_sha256=hashlib.sha256(self.notice).hexdigest()),
            "disabled": dict(self.entry, enabled=False),
            "retired": {"enabled": False, "retired": True},
            "missing": {"enabled": False, "retired": True},
        }
        self.assertEqual(stage_pack(self.source, self.stage, manifest), 2)
        root = self.stage / "assets/personal-search"
        self.assertEqual({str(p.relative_to(root)) for p in root.rglob("*") if p.is_file()}, {
            "enabled/enabled.py", "disabled/disabled.py", "licenses/enabled.txt", "licenses/disabled.txt",
        })
        self.assertEqual((root / "enabled/enabled.py").read_bytes(), self.script)
        self.assertTrue((root / "licenses/enabled.txt").read_bytes().endswith(self.notice))

    def test_validates_every_input_before_creating_stage(self):
        (self.source / "example.py").write_bytes(self.script)
        manifest = {"example": dict(self.entry, license_sha256="0" * 64)}
        (self.source / "example.LICENSE").write_bytes(self.notice)
        with self.assertRaisesRegex(ValueError, "example.LICENSE"):
            stage_pack(self.source, self.stage, manifest)
        with self.assertRaisesRegex(ValueError, "example.py"):
            stage_pack(self.source, self.stage, {"example": dict(self.entry, sha256="0" * 64)})
        self.assertFalse(self.stage.exists())

    def test_repository_provider_uses_pinned_local_source_and_project_license(self):
        project = self.source.parent / "project"
        local = project / "sources/search"
        local.mkdir(parents=True)
        (local / "example.py").write_bytes(self.script)
        (project / "LICENSE").write_bytes(self.notice)
        manifest = {"example": dict(self.entry, local=True, license_path="project:LICENSE",
                                    license_sha256=hashlib.sha256(self.notice).hexdigest())}
        with patch("scripts.stage_personal_search.ROOT", project):
            self.assertEqual(stage_pack(self.source, self.stage, manifest), 1)
        root = self.stage / "assets/personal-search"
        self.assertEqual((root / "enabled/example.py").read_bytes(), self.script)
        self.assertTrue((root / "licenses/example.txt").read_bytes().endswith(self.notice))

    def test_rejects_enabled_retirement(self):
        with self.assertRaisesRegex(ValueError, "Retired provider is enabled"):
            stage_pack(self.source, self.stage, {"example": {"enabled": True, "retired": True}})


if __name__ == "__main__":
    unittest.main()
