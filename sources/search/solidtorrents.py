# VERSION: 3.0
# SPDX-License-Identifier: GPL-3.0-or-later
"""Search the public SolidTorrents JSON API."""

import json
import re
from urllib.parse import unquote, urlencode
from urllib.request import ProxyHandler, Request, build_opener

from novaprinter import prettyPrinter


class solidtorrents:
    name = "SolidTorrents"
    url = "https://solidtorrents.sorip.info"
    supported_categories = {"all": ""}

    def search(self, what, cat="all"):
        query = unquote(what).strip()
        if not query:
            return
        params = urlencode({"q": query, "limit": 50})
        request = Request(f"{self.url}/api/v1/search?{params}", headers={
            "User-Agent": "Torrent Harbor search/1.0",
            "Accept": "application/json",
        })
        opener = build_opener(ProxyHandler({}))
        with opener.open(request, timeout=6) as response:
            payload = json.load(response)
        if payload.get("success") is not True:
            raise ValueError("SolidTorrents API did not return a successful response")

        for row in payload["results"]:
            info_hash = row.get("infohash", "").lower()
            if not re.fullmatch(r"[0-9a-f]{40}", info_hash) or not row.get("title"):
                continue
            prettyPrinter({
                "link": f"magnet:?xt=urn:btih:{info_hash}&" + urlencode({"dn": row["title"]}),
                "name": row["title"],
                "size": row.get("size", -1),
                "seeds": row.get("seeders", -1),
                "leech": row.get("leechers", -1),
                "engine_url": self.url,
                "desc_link": self.url,
            })
