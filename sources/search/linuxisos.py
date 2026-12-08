# VERSION: 1.0
# SPDX-License-Identifier: GPL-3.0-or-later
"""Find Linux installation images with swarm counts from Bitsearch's public JSON index."""

import json
import re
from urllib.parse import unquote, urlencode
from urllib.request import Request, build_opener

from novaprinter import prettyPrinter


class linuxisos:
    name = "Linux ISO Search"
    url = "https://bitsearch.eu"
    supported_categories = {"all": "", "software": ""}

    def search(self, what, cat="all"):
        query = unquote(what).strip()
        terms = set(re.findall(r"[a-z0-9]+", query.casefold()))
        if not terms:
            return
        params = urlencode({"q": query, "category": 5, "subCategory": 4, "limit": 50})
        request = Request(f"{self.url}/api/v1/search?{params}", headers={
            "User-Agent": "Torrent Harbor search/1.0", "Accept": "application/json",
        })
        with build_opener().open(request, timeout=6) as response:
            data = json.load(response)
        if data.get("success") is not True:
            raise ValueError("Bitsearch API did not return a successful response")
        for row in data["results"]:
            title = row.get("title") or ""
            info_hash = (row.get("infohash") or "").lower()
            if not title.casefold().endswith(".iso") or not re.fullmatch(r"[0-9a-f]{40}", info_hash):
                continue
            if not terms <= set(re.findall(r"[a-z0-9]+", title.casefold())):
                continue
            prettyPrinter({
                "link": f"magnet:?xt=urn:btih:{info_hash}&" + urlencode({"dn": title}),
                "name": title, "size": row.get("size") or -1,
                "seeds": row.get("seeders", -1), "leech": row.get("leechers", -1),
                "engine_url": self.url, "desc_link": self.url,
            })
