# SPDX-License-Identifier: GPL-3.0-or-later
"""Fetch/verify behavior against disposable local Git fixtures (no network)."""
import hashlib
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).parents[1] / "scripts"))
import fetch_upstream as fu

ENV = {"GIT_CONFIG_NOSYSTEM": "1", "GIT_CONFIG_GLOBAL": os.devnull,
       "GIT_AUTHOR_NAME": "fixture", "GIT_AUTHOR_EMAIL": "fixture@example.invalid",
       "GIT_COMMITTER_NAME": "fixture", "GIT_COMMITTER_EMAIL": "fixture@example.invalid"}


def run(*args, cwd):
    return subprocess.check_output(["git", *args], cwd=cwd, text=True).strip()


def commit(repo, files, message):
    for name, text in files.items():
        (repo / name).parent.mkdir(parents=True, exist_ok=True)
        (repo / name).write_text(text)
    staged = [*files, *([".gitmodules"] if (repo / ".gitmodules").exists() else [])]
    run("add", "--", *staged, cwd=repo)
    run("commit", "-q", "-m", message, cwd=repo)
    return run("rev-parse", "HEAD", cwd=repo)


def link(repo, path, sha, url):
    with (repo / ".gitmodules").open("a") as f:
        f.write(f'[submodule "{path}"]\n\tpath = {path}\n\turl = {url}\n')
    run("update-index", "--add", "--cacheinfo", f"160000,{sha},{path}", cwd=repo)


class FetchUpstreamTest(unittest.TestCase):
    def setUp(self):
        self.saved = {k: os.environ.get(k) for k in ENV}
        os.environ.update(ENV)
        self.tmp = Path(tempfile.mkdtemp(prefix="fetch-fixture-"))
        self.srv = self.tmp / "srv"
        self.deps = self.tmp / "deps"
        repos = {}
        for name in ("leaf", "child", "optional", "parent"):
            repos[name] = self.srv / name
            run("init", "-q", "-b", "main", str(repos[name]), cwd=self.tmp)
        self.leaf = commit(repos["leaf"], {"leaf.txt": "leaf\n"}, "leaf")
        link(repos["child"], "nested/leaf", self.leaf, "../leaf")
        self.old_child = commit(repos["child"], {"child.txt": "v1\n"}, "child v1")
        self.child = commit(repos["child"], {"child.txt": "v2\n"}, "child v2")
        self.optional = commit(repos["optional"], {"o.txt": "o\n"}, "optional")
        link(repos["parent"], "deps/child", self.child, "../child")
        link(repos["parent"], "deps/optional", self.optional, f"file://{repos['optional']}")
        self.license_text = "fixture license\n"
        self.parent = commit(repos["parent"], {"LICENSE": self.license_text,
                                               ".gitignore": "*.o\n"}, "parent")
        self.entry = {
            "name": "dep", "url": f"file://{repos['parent']}", "commit": self.parent,
            "strict": True, "license_file": "LICENSE",
            "license_file_sha256": hashlib.sha256(self.license_text.encode()).hexdigest(),
            "gitlinks": {"required": ["deps/child", "deps/child/nested/leaf"],
                         "excluded": {"deps/optional": "fixture optional"}}}
        self.dest = self.deps / "dep"

    def tearDown(self):
        subprocess.run(["chmod", "-R", "u+w", str(self.tmp)], check=False)
        subprocess.run(["rm", "-rf", str(self.tmp)], check=False)
        for key, value in self.saved.items():
            if value is None:
                os.environ.pop(key, None)
            else:
                os.environ[key] = value

    def fetched(self):
        return fu.ensure(self.entry, self.deps)

    def assert_refused(self, fragment, entry=None):
        before = sorted(str(p) for p in self.deps.rglob("*")) if self.deps.exists() else []
        with self.assertRaises(fu.Refused) as caught:
            fu.ensure(entry or self.entry, self.deps)
        self.assertIn(fragment, str(caught.exception))
        after = sorted(str(p) for p in self.deps.rglob("*")) if self.deps.exists() else []
        self.assertEqual(before, after, "refusal must leave the source tree untouched")

    def test_fresh_fetch_then_repeat_verification(self):
        result = self.fetched()
        self.assertEqual("fetched", result["action"])
        self.assertEqual(self.leaf, run("rev-parse", "HEAD", cwd=self.dest / "deps/child/nested/leaf"))
        self.assertEqual(["deps/child", "deps/child/nested/leaf"],
                         [s["path"] for s in result["submodules"]])
        self.assertEqual(f"file://{self.srv}/leaf", result["submodules"][1]["url"])
        self.assertEqual("deps/optional", result["excluded"][0]["path"])
        self.assertFalse(any((self.dest / "deps/optional").iterdir()))
        self.assertEqual("verified", self.fetched()["action"])
        self.assertEqual(["dep"], [p.name for p in self.deps.iterdir()])

    def test_wrong_origin_is_refused(self):
        self.fetched()
        run("remote", "set-url", "origin", "file:///elsewhere", cwd=self.dest)
        self.assert_refused("unexpected origin")
        run("remote", "set-url", "origin", f"file://{self.srv}/parent", cwd=self.dest)
        run("remote", "set-url", "origin", "file:///elsewhere", cwd=self.dest / "deps/child")
        self.assert_refused("dep:deps/child: unexpected origin")

    def test_wrong_revision_is_refused(self):
        self.fetched()
        self.assert_refused("differs from pin", dict(self.entry, commit=self.leaf))

    def test_dirty_tracked_untracked_and_ignored_content_is_refused(self):
        self.fetched()
        (self.dest / "LICENSE").write_text("edited\n")
        self.assert_refused("checkout has changes")
        run("checkout", "-q", "--", "LICENSE", cwd=self.dest)
        (self.dest / "build.o").write_text("object\n")
        self.assert_refused("checkout has changes (!! build.o)")
        (self.dest / "build.o").unlink()
        (self.dest / "deps/child/nested/leaf/new.txt").write_text("untracked\n")
        self.assert_refused("checkout has changes")

    def test_missing_and_mismatched_required_submodules_are_refused(self):
        self.fetched()
        leaf = self.dest / "deps/child/nested/leaf"
        subprocess.run(["rm", "-rf", str(leaf)], check=True)
        leaf.mkdir()
        self.assert_refused("missing required submodule deps/child/nested/leaf")
        subprocess.run(["rm", "-rf", str(self.dest)], check=True)
        self.fetched()
        child = self.dest / "deps/child"
        run("fetch", "-q", "--depth=1", "origin", self.old_child, cwd=child)
        run("checkout", "-q", "--detach", self.old_child, cwd=child)
        self.assert_refused("checkout has changes (M deps/child)")

    def test_populated_excluded_submodule_is_refused(self):
        self.fetched()
        (self.dest / "deps/optional/o.txt").write_text("o\n")
        self.assert_refused("excluded submodule deps/optional is populated")

    def test_unclassified_gitlink_fails_before_creating_destination(self):
        policy = {"required": ["deps/child"], "excluded": {"deps/optional": "x"}}
        self.assert_refused("unclassified gitlink deps/child/nested/leaf",
                            dict(self.entry, gitlinks=policy))
        self.assertFalse(self.deps.exists() and any(self.deps.iterdir()))

    def test_unpinned_or_unreachable_commit_and_license_mismatch_leave_nothing(self):
        self.assert_refused("git failed", dict(self.entry, commit="0" * 40))
        self.assert_refused("license file hash differs", dict(self.entry, license_file_sha256="0" * 64))
        self.assertFalse(any(self.deps.iterdir()))

    def test_submodule_url_must_keep_parent_scheme(self):
        with self.assertRaises(fu.Refused):
            fu.check_url("https://github.com/x/y.git", "file:///tmp/evil")
        with self.assertRaises(fu.Refused):
            fu.check_url("https://github.com/x/y.git", "ext::sh -c touch% /tmp/pwned")
        self.assertEqual("https://github.com/boostorg/config.git",
                         fu.resolve_url("https://github.com/boostorg/boost.git", "../config.git"))

    def test_verify_only_does_not_fetch(self):
        with self.assertRaises(fu.Refused) as caught:
            fu.ensure(self.entry, self.deps, verify_only=True)
        self.assertIn("not present", str(caught.exception))
        self.assertFalse(self.dest.exists())

    def test_cli_rejects_deferred_input_and_build_tree_destination(self):
        for argv in (["python"], ["zlib", "--deps-dir", str(fu.ROOT / "build/deps")]):
            with self.assertRaises(SystemExit) as caught:
                with open(os.devnull, "w") as sink:
                    saved, sys.stderr = sys.stderr, sink
                    try:
                        fu.main(argv)
                    finally:
                        sys.stderr = saved
            self.assertEqual(2, caught.exception.code)


if __name__ == "__main__":
    unittest.main()
