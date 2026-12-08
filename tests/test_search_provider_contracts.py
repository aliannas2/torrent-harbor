# SPDX-License-Identifier: GPL-3.0-or-later
"""Keep provider fixtures offline and assert the rows sent to Nova."""

import importlib.util
from io import BytesIO
import json
from pathlib import Path
import sys
from tempfile import TemporaryDirectory
from types import SimpleNamespace
import unittest
from unittest.mock import Mock, patch
from urllib.error import HTTPError
from urllib.request import ProxyHandler, build_opener
from urllib.parse import parse_qs, urlsplit

ROOT = Path(__file__).resolve().parents[1]
SEARCH = ROOT / "android/app/src/realEngine/assets/search"


def load_provider(path, emit):
    spec = importlib.util.spec_from_file_location(path.stem, path)
    module = importlib.util.module_from_spec(spec)
    with patch.dict(sys.modules, {"novaprinter": SimpleNamespace(prettyPrinter=emit)}):
        spec.loader.exec_module(module)
    return module


class FixtureRequest(Exception):
    pass


class SearchProviderContractsTest(unittest.TestCase):
    def setUp(self):
        self.emit = Mock()

    def test_provider_openers_keep_the_nova_https_proxy(self):
        sources = sorted((ROOT / "sources/search").glob("*.py"))
        sources += [SEARCH / "limetorrents.py", SEARCH / "catalog/debian.py"]
        for path in sources:
            with self.subTest(provider=path.stem):
                module = load_provider(path, self.emit)
                provider = getattr(module, path.stem)()
                proxy = "http://proxy.example.test:8888"

                def check_opener(*handlers):
                    opener = build_opener(*handlers)
                    self.assertTrue(any(isinstance(h, ProxyHandler) and h.proxies.get("https") == proxy
                                        for h in opener.handlers))
                    return Mock(open=Mock(side_effect=FixtureRequest))

                with patch("urllib.request.getproxies", return_value={"https": proxy}):
                    target = module if hasattr(module, "build_opener") else module.urllib.request
                    with patch.object(target, "build_opener", side_effect=check_opener):
                        with self.assertRaises(FixtureRequest):
                            provider.search("Debian%20S01E01")

    def test_bitsearch_rate_limit_cools_down_following_nova_invocations(self):
        source = ROOT / "sources/search/bitsearch.py"
        with TemporaryDirectory() as profile:
            path = Path(profile) / "engines" / source.name
            path.parent.mkdir()
            path.write_bytes(source.read_bytes())
            first = load_provider(path, self.emit)
            subsequent = load_provider(path, self.emit)
            limited = HTTPError("https://bitsearch.to", 429, "Too Many Requests", {"Retry-After": "6"}, BytesIO())
            self.addCleanup(limited.close)
            opener = Mock(open=Mock(side_effect=limited))
            with patch.object(first, "build_opener", return_value=opener), patch.object(first, "time", return_value=100):
                with self.assertRaises(HTTPError):
                    first.bitsearch().search("Fixture")
            with patch.object(subsequent, "build_opener") as later, patch.object(subsequent, "time", return_value=104):
                subsequent.bitsearch().search("Fixture")
                later.assert_not_called()
            opener.open.assert_called_once()

    def test_yts_visits_distinct_pages_and_emits_each_unique_variant(self):
        module = load_provider(ROOT / "sources/search/yts.py", self.emit)
        first = {"hash": "a" * 40, "quality": "720p", "size_bytes": 110, "seeds": 0}
        second = {"hash": "b" * 40, "quality": "1080p", "size_bytes": 220, "seeds": 4}
        movie = {"title_long": "Fixture film (2020)", "slug": "fixture-film"}
        opener = Mock()
        opener.open.side_effect = [
            BytesIO(json.dumps({"status": "ok", "data": {
                "limit": 1, "movie_count": 2, "movies": [dict(movie, torrents=torrents)],
            }}).encode()) for torrents in ([first], [first, second, {"hash": "invalid"}])
        ]
        with patch.object(module, "build_opener", return_value=opener):
            module.yts().search("Fixture%20film")
        url_queries = [parse_qs(urlsplit(call.args[0].full_url).query) for call in opener.open.call_args_list]
        self.assertEqual([q["page"] for q in url_queries], [["1"], ["2"]])
        rows = [call.args[0] for call in self.emit.call_args_list]
        self.assertEqual([(r["size"], r["seeds"]) for r in rows], [(110, 0), (220, 4)])
        self.assertEqual([r["link"].split("&")[0] for r in rows],
                         [f"magnet:?xt=urn:btih:{h}" for h in ("a" * 40, "b" * 40)])

    def test_limetorrents_emits_the_listed_hash_and_drops_rows_without_a_hash(self):
        module = load_provider(SEARCH / "limetorrents.py", self.emit)
        hash_value = "c" * 40
        result = '''
          <tr bgcolor="#FFFFFF"><td>
            {download}<a href="/fixture.html">Fixture film &amp; commentary</a></td>
            <td>1 year ago</td><td>630 MB</td><td>5</td><td>2</td>
          </tr>'''
        download = f'<a href="http://itorrents.net/torrent/{hash_value}.torrent?title=Fixture"></a>'
        parser = module.limetorrents.MyHtmlParser(module.limetorrents.url)
        parser.feed('<table class="table2">' + result.format(download=download) +
                    result.format(download="") + '</table>')
        self.emit.assert_called_once()
        row = self.emit.call_args.args[0]
        self.assertEqual(row["name"], "Fixture film & commentary")
        self.assertEqual(row["seeds"], "5")
        self.assertTrue(row["link"].startswith(f"magnet:?xt=urn:btih:{hash_value}&"))

    def test_debian_falls_back_and_skips_unrelated_queries(self):
        module = load_provider(SEARCH / "catalog/debian.py", self.emit)
        opener = Mock()
        filename = "debian-99.0.0-arm64-netinst.iso.torrent"
        opener.open.side_effect = [TimeoutError(), BytesIO(f'<a href="{filename}">{filename}</a>'.encode())]
        with patch.object(module, "build_opener", return_value=opener):
            module.debian().search("Fixture%20film")
            opener.open.assert_not_called()
            module.debian().search("Debian%20arm64%20netinst")
        self.assertEqual(opener.open.call_count, 2)
        self.emit.assert_called_once()
        row = self.emit.call_args.args[0]
        self.assertTrue(row["link"].endswith("/" + filename))
        self.assertEqual(row["seeds"], -1)
