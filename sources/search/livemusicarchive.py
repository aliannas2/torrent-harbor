# VERSION: 1.0
# SPDX-License-Identifier: GPL-3.0-or-later
"""Search downloadable recordings in the Internet Archive's Live Music Archive."""

import json
import re
from urllib.parse import unquote, urlencode
from urllib.request import Request, build_opener

from novaprinter import prettyPrinter


class livemusicarchive:
    name = "Live Music Archive"
    url = "https://archive.org/details/etree"
    supported_categories = {"all": "", "music": ""}

    def search(self, what, cat="all"):
        terms = re.findall(r"[^\W_]+", unquote(what))
        if not terms:
            return
        query = 'collection:etree AND format:"Archive BitTorrent" AND ' + " AND ".join(
            f'"{term}"' for term in terms
        )
        params = urlencode([
            ("q", query), ("fl[]", "identifier"), ("fl[]", "title"),
            ("fl[]", "item_size"), ("rows", 30), ("output", "json"),
        ])
        request = Request(f"https://archive.org/advancedsearch.php?{params}", headers={
            "User-Agent": "Torrent Harbor search/1.0", "Accept": "application/json",
        })
        with build_opener().open(request, timeout=6) as response:
            docs = json.load(response)["response"]["docs"]
        for doc in docs:
            identifier = doc.get("identifier", "")
            if not re.fullmatch(r"[a-zA-Z0-9_.-]+", identifier) or identifier in (".", ".."):
                continue
            title = doc.get("title") or identifier
            if isinstance(title, list):
                title = title[0]
            size = str(doc.get("item_size", ""))
            prettyPrinter({
                "link": f"https://archive.org/download/{identifier}/{identifier}_archive.torrent",
                "name": title, "size": int(size) if size.isdecimal() else -1,
                "seeds": -1, "leech": -1, "engine_url": self.url,
                "desc_link": f"https://archive.org/details/{identifier}",
            })
