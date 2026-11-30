# VERSION: 1.0
# SPDX-License-Identifier: GPL-3.0-or-later
"""Search Debian's official ARM64 installer torrent directory."""

import re
from urllib.parse import unquote, urljoin

from helpers import retrieve_url
from novaprinter import prettyPrinter


class debian:
    name = "Debian"
    url = "https://cdimage.debian.org/"
    supported_categories = {"all": "", "software": ""}

    def search(self, what, cat="all"):
        directory = urljoin(self.url, "debian-cd/current/arm64/bt-cd/")
        terms = unquote(what).casefold().split()
        listing = retrieve_url(directory)
        filenames = re.findall(r'href="(debian-[\d.]+-arm64-[a-z0-9-]+\.iso\.torrent)"', listing)
        for name in dict.fromkeys(filenames):
            title = name.removesuffix(".iso.torrent").replace("-", " ")
            if all(term in title for term in terms):
                prettyPrinter({
                    "link": urljoin(directory, name),
                    "name": title,
                    "size": -1,
                    "seeds": -1,
                    "leech": -1,
                    "engine_url": self.url,
                    "desc_link": directory,
                })
