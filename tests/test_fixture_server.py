# SPDX-License-Identifier: GPL-3.0-or-later
import hashlib
from http.server import ThreadingHTTPServer
import importlib.util
from pathlib import Path
import tempfile
import threading
import unittest
import urllib.error
import urllib.request

SPEC = importlib.util.spec_from_file_location(
    "fixture_server", Path(__file__).parents[1] / "scripts/fixture_server.py")
FIXTURE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(FIXTURE)


class FixtureTest(unittest.TestCase):
    def test_existing_bytes_are_reused_and_tampering_is_rejected(self):
        (FIXTURE.ROOT / "build").mkdir(exist_ok=True)
        with tempfile.TemporaryDirectory(dir=FIXTURE.ROOT / "build") as tmp:
            path = Path(tmp)
            first = FIXTURE.prepare(path, 8765)
            original = (path / "fixture.bin").read_bytes()
            self.assertEqual(len(original), 2 * 1024 * 1024)
            self.assertEqual(first, FIXTURE.prepare(path, 8765))
            self.assertEqual(original, (path / "fixture.bin").read_bytes())
            (path / "fixture.bin").write_bytes(b"corrupt")
            with self.assertRaisesRegex(ValueError, "refusing to replace"):
                FIXTURE.prepare(path, 8765)
            self.assertEqual((path / "fixture.bin").read_bytes(), b"corrupt")

    def test_outside_build_is_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            with self.assertRaisesRegex(ValueError, "ignored build"):
                FIXTURE.prepare(Path(tmp), 8765)

    def test_http_full_range_and_no_traversal(self):
        (FIXTURE.ROOT / "build").mkdir(exist_ok=True)
        with tempfile.TemporaryDirectory(dir=FIXTURE.ROOT / "build") as tmp:
            path = Path(tmp)
            manifest = FIXTURE.prepare(path, 8765)
            with ThreadingHTTPServer(("127.0.0.1", 0), FIXTURE.handler(path)) as server:
                worker = threading.Thread(target=server.serve_forever)
                worker.start()
                try:
                    base = f"http://127.0.0.1:{server.server_port}"
                    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
                    with opener.open(base + "/fixture.bin") as response:
                        self.assertEqual(hashlib.sha256(response.read()).hexdigest(), manifest["sha256"])
                    request = urllib.request.Request(base + "/fixture.bin", headers={"Range": "bytes=16384-32767"})
                    with opener.open(request) as response:
                        self.assertEqual(response.status, 206)
                        self.assertEqual(response.headers["Content-Range"], "bytes 16384-32767/2097152")
                        self.assertEqual(response.read(), (path / "fixture.bin").read_bytes()[16384:32768])
                    for target, code in (("/../manifest.json", 404), ("/", 404)):
                        with self.assertRaises(urllib.error.HTTPError) as caught:
                            opener.open(base + target)
                        self.assertEqual(caught.exception.code, code)
                        caught.exception.close()
                    with self.assertRaises(urllib.error.HTTPError) as caught:
                        opener.open(urllib.request.Request(base + "/fixture.bin", headers={"Range": "bytes=3000000-"}))
                    self.assertEqual(caught.exception.code, 416)
                    caught.exception.close()
                finally:
                    server.shutdown()
                    worker.join()


if __name__ == "__main__":
    unittest.main()
