# VERSION: 1.0
# SPDX-License-Identifier: GPL-3.0-or-later
"""Search the public YourBittorrent JSON API."""

import json
import re
from urllib.parse import unquote, urlencode
from urllib.request import ProxyHandler, Request, build_opener

from novaprinter import prettyPrinter


class yourbittorrent:
    name = "YourBittorrent"
    url = "https://yourbittorrent.com"
    supported_categories = {
        "all": "", "movies": "1", "music": "2", "tv": "3", "games": "4",
        "software": "5", "anime": "6", "books": "8", "pictures": "9",
    }

    def search(self, what, cat="all"):
        query = unquote(what).strip()[:100]
        if not query:
            return
        params = {"q": query, "limit": 50, "sort": "seeds"}
        if category := self.supported_categories[cat]:
            params["category"] = category

        request = Request(f"{self.url}/api/search.json?{urlencode(params)}", headers={
            "User-Agent": "Torrent Harbor search/1.0",
            "Accept": "application/json",
        })
        opener = build_opener(ProxyHandler({}))
        with opener.open(request, timeout=6) as response:
            payload = json.load(response)
        if payload.get("status") != "ok":
            raise ValueError("YourBittorrent API did not return a successful response")

        for row in payload["results"]:
            info_hash = row.get("infohash", "").lower()
            if not re.fullmatch(r"[0-9a-f]{40}", info_hash) or not row.get("name"):
                continue
            prettyPrinter({
                "link": f"magnet:?xt=urn:btih:{info_hash}&" + urlencode({"dn": row["name"]}),
                "name": row["name"],
                "size": row.get("size_bytes", -1),
                "seeds": row.get("seeds", -1),
                "leech": row.get("peers", -1),
                "engine_url": self.url,
                "desc_link": row.get("url") or self.url,
                "pub_date": row.get("added", -1),
            })
