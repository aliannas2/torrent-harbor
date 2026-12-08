# VERSION: 4.17
# Torrent Harbor changes: use the current public index and emit magnet links.
# AUTHORS: Lima66
# CONTRIBUTORS: Diego de las Heras (ngosang@hotmail.es)

import codecs
import re
from datetime import datetime, timedelta
from html.parser import HTMLParser
from typing import Callable, Dict, List, Mapping, Match, Tuple, Union
from urllib.parse import quote, unquote, urlencode, urljoin, urlsplit
from urllib.request import Request, build_opener

from novaprinter import prettyPrinter


class limetorrents:
    url = "https://www.limetorrents.fun"
    name = "LimeTorrents"
    supported_categories = {'all': 'all',
                            'anime': 'anime',
                            'software': 'applications',
                            'games': 'games',
                            'movies': 'movies',
                            'music': 'music',
                            'tv': 'tv'}

    class MyHtmlParser(HTMLParser):
        """ Sub-class for parsing results """

        def error(self, message: str) -> None:
            pass

        A, TD, TR, HREF = ('a', 'td', 'tr', 'href')

        def __init__(self, url: str) -> None:
            HTMLParser.__init__(self)
            self.url = url
            self.current_item: Dict[str, object] = {}  # dict for found item
            self.inside_table = False
            self.inside_tr = False
            self.column_index = -1
            self.column_name: Union[str, None] = None  # key's name in current_item dict
            self.columns = ["name", "pub_date", "size", "seeds", "leech"]

            now = datetime.now().astimezone()
            self.date_parsers: Mapping[str, Callable[[Match[str]], datetime]] = {
                r"yesterday": lambda m: now - timedelta(days=1),
                r"last\s+month": lambda m: now - timedelta(days=30),
                r"(\d+)\s+years?": lambda m: now - timedelta(days=int(m[1]) * 365),
                r"(\d+)\s+months?": lambda m: now - timedelta(days=int(m[1]) * 30),
                r"(\d+)\s+days?": lambda m: now - timedelta(days=int(m[1])),
                r"(\d+)\s+hours?": lambda m: now - timedelta(hours=int(m[1])),
                r"(\d+)\s+minutes?": lambda m: now - timedelta(minutes=int(m[1])),
            }

        def handle_starttag(self, tag: str, attrs: List[Tuple[str, Union[str, None]]]) -> None:
            params = dict(attrs)

            if params.get('class') == 'table2':
                self.inside_table = True
            elif not self.inside_table:
                return

            if tag == self.TR and (params.get('bgcolor') == '#F4F4F4' or params.get('bgcolor') == '#FFFFFF'):
                self.inside_tr = True
                self.column_index = -1
                self.current_item = {"engine_url": self.url}
                self.info_hash = None
            elif not self.inside_tr:
                return

            if tag == self.TD:
                self.column_index += 1
                if self.column_index < len(self.columns):
                    self.column_name = self.columns[self.column_index]
                else:
                    self.column_name = None

            if self.column_name == "name" and tag == self.A and self.HREF in params:
                link = params["href"] or ""
                parsed = urlsplit(link)
                if parsed.hostname == "itorrents.net":
                    match = re.fullmatch(r"/torrent/([a-fA-F0-9]{40})\.torrent", parsed.path)
                    if match:
                        self.info_hash = match[1].lower()
                elif not parsed.netloc and parsed.path.endswith(".html"):
                    self.current_item["desc_link"] = urljoin(self.url, link)

        def handle_data(self, data: str) -> None:
            data = data.strip()
            if self.column_name and data:
                if self.column_name in ["size", "seeds", "leech"]:
                    data = data.replace(',', '')
                elif self.column_name == "pub_date":
                    timestamp = -1
                    for pattern, calc in self.date_parsers.items():
                        m = re.match(pattern, data, re.IGNORECASE)
                        if m:
                            timestamp = int(calc(m).timestamp())
                            break
                    data = str(timestamp)
                self.current_item[self.column_name] = data.strip()
                self.column_name = None

        def handle_endtag(self, tag: str) -> None:
            if tag == 'table':
                self.inside_table = False

            if self.inside_tr and tag == self.TR:
                self.inside_tr = False
                self.column_name = None
                if self.info_hash and all(key in self.current_item
                                          for key in ("name", "size", "seeds", "leech", "desc_link")):
                    self.current_item["link"] = f"magnet:?xt=urn:btih:{self.info_hash}&" + urlencode({
                        "dn": self.current_item["name"],
                    })
                    prettyPrinter(self.current_item)

    def search(self, query: str, cat: str = "all") -> None:
        terms = "-".join(unquote(query).split())
        if not terms:
            return
        category = self.supported_categories[cat]
        page_url = f"{self.url}/search/{category}/{quote(terms, safe='')}/seeds/1/"
        request = Request(page_url, headers={
            "User-Agent": "Torrent Harbor search/1.0",
            "Accept": "text/html",
        })
        opener = build_opener()
        parser = self.MyHtmlParser(self.url)
        with opener.open(request, timeout=6) as response:
            # Stream complete rows before a stalled response can discard the page.
            decoder = codecs.getincrementaldecoder("utf-8")("replace")
            while chunk := response.read1(16_384):
                parser.feed(decoder.decode(chunk))
            parser.feed(decoder.decode(b"", final=True))
        parser.close()
