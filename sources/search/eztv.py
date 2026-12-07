# VERSION: 2.0
# SPDX-License-Identifier: GPL-3.0-or-later
"""Find TV magnets by pairing TVmaze show IDs with the public EZTV API."""

import json
import re
from time import monotonic
from urllib.parse import unquote, urlencode
from urllib.request import ProxyHandler, Request, build_opener

from novaprinter import prettyPrinter


class eztv:
    name = "EZTV"
    url = "https://eztv.yt"
    supported_categories = {"all": "", "tv": ""}

    def search(self, what, cat="all"):
        query = unquote(what).strip()
        match = re.search(r"\bS(\d{1,2})E(\d{1,3})\b", query, re.IGNORECASE)
        if not match and cat == "all":
            return
        title = (query[:match.start()] if match else query).strip(" .-_")
        if not title:
            return

        opener = build_opener(ProxyHandler({}))
        deadline = monotonic() + 11
        shows = self.fetch(opener, "https://api.tvmaze.com/search/shows", {"q": title}, deadline)
        if not shows:
            return
        show = shows[0]["show"]
        if title.casefold() not in show["name"].casefold():
            return
        imdb_id = (show.get("externals") or {}).get("imdb")
        if not re.fullmatch(r"tt\d+", imdb_id or ""):
            return

        page = 1
        while deadline > monotonic():
            data = self.fetch(opener, f"{self.url}/api/get-torrents", {
                "imdb_id": imdb_id[2:], "limit": 100, "page": page,
            }, deadline)
            results = data.get("torrents") or []
            for row in results:
                if row.get("imdb_id") != imdb_id[2:]:
                    continue
                if match and (int(row["season"]), int(row["episode"])) != tuple(map(int, match.groups())):
                    continue
                if not row.get("magnet_url", "").startswith("magnet:?xt=urn:btih:"):
                    continue
                prettyPrinter({
                    "link": row["magnet_url"],
                    "name": row["title"],
                    "size": int(row.get("size_bytes") or -1),
                    "seeds": row.get("seeds", -1),
                    "leech": row.get("peers", -1),
                    "engine_url": self.url,
                    "desc_link": show["url"],
                    "pub_date": row.get("date_released_unix", -1),
                })
            if len(results) < 100 or page * 100 >= data.get("torrents_count", 0):
                break
            page += 1

    @staticmethod
    def fetch(opener, url, params, deadline):
        request = Request(f"{url}?{urlencode(params)}", headers={
            "User-Agent": "Torrent Harbor search/1.0",
            "Accept": "application/json",
        })
        with opener.open(request, timeout=min(4, max(0.01, deadline - monotonic()))) as response:
            return json.load(response)
