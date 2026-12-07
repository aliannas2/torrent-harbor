# VERSION: 2.0
# SPDX-License-Identifier: GPL-3.0-or-later
"""Search the YTS public movie API for all available torrent variants."""

import json
import re
from time import monotonic
from urllib.parse import unquote, urlencode
from urllib.request import ProxyHandler, Request, build_opener

from novaprinter import prettyPrinter


class yts:
    name = "YTS"
    url = "https://yts.pw"
    supported_categories = {"all": "", "movies": ""}
    page_size = 50

    def search(self, what, cat="all"):
        query = unquote(what).strip()
        if not query:
            return
        opener = build_opener(ProxyHandler({}))
        deadline = monotonic() + 11
        seen = set()
        page = 1
        while (remaining := deadline - monotonic()) > 0:
            params = urlencode({"query_term": query, "limit": self.page_size, "page": page})
            request = Request(f"{self.url}/api/v2/list_movies.json?{params}", headers={
                "User-Agent": "Torrent Harbor search/1.0",
                "Accept": "application/json",
            })
            with opener.open(request, timeout=min(4, remaining)) as response:
                payload = json.load(response)
            if payload.get("status") != "ok":
                raise ValueError("YTS API did not return a successful response")
            data = payload["data"]
            movies = data.get("movies") or []
            if not movies:
                break
            for movie in movies:
                self.emit_movie(movie, seen)
            if page * data["limit"] >= data["movie_count"]:
                break
            page += 1

    def emit_movie(self, movie, seen):
        title = movie.get("title_long") or f"{movie['title']} ({movie['year']})"
        for torrent in movie.get("torrents") or []:
            info_hash = torrent.get("hash", "").lower()
            if not re.fullmatch(r"[0-9a-f]{40}", info_hash) or info_hash in seen:
                continue
            seen.add(info_hash)
            variant = " ".join(torrent[key] for key in ("quality", "type", "video_codec") if torrent.get(key))
            name = f"{title} {variant}".strip()
            prettyPrinter({
                "link": f"magnet:?xt=urn:btih:{info_hash}&" + urlencode({"dn": name}),
                "name": name,
                "size": torrent.get("size_bytes", -1),
                "seeds": torrent.get("seeds", -1),
                "leech": torrent.get("peers", -1),
                "engine_url": self.url,
                "desc_link": f"{self.url}/movies/{movie['slug']}" if movie.get("slug") else self.url,
                "pub_date": torrent.get("date_uploaded_unix", -1),
            })
