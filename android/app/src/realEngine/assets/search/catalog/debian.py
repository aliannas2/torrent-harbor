# VERSION: 1.1
# SPDX-License-Identifier: GPL-3.0-or-later
"""Search Debian's official ARM64 installer torrent directory."""

import re
from urllib.error import URLError
from urllib.parse import unquote, urljoin
from urllib.request import ProxyHandler, build_opener

from novaprinter import prettyPrinter


class debian:
    name = "Debian"
    url = "https://cdimage.debian.org/"
    supported_categories = {"all": "", "software": ""}
    mirrors = (url, "https://mirror.lstn.net/")

    def search(self, what, cat="all"):
        terms = set(re.findall(r"[a-z0-9]+", unquote(what).casefold()))
        if "debian" not in terms:
            return

        opener = build_opener(ProxyHandler({}))
        for host in self.mirrors:
            directory = urljoin(host, "debian-cd/current/arm64/bt-cd/")
            try:
                with opener.open(directory, timeout=4) as response:
                    filenames = re.findall(
                        r"debian-[\d.]+-arm64-[a-z0-9-]+\.iso\.torrent",
                        response.read(256_000).decode("utf-8", "replace"),
                    )
            except (TimeoutError, URLError):
                if host == self.mirrors[-1]:
                    raise
                continue
            if filenames:
                break
        else:
            return

        for filename in dict.fromkeys(filenames):
            title = filename.removesuffix(".iso.torrent").replace("-", " ")
            if terms <= set(re.findall(r"[a-z0-9]+", title)):
                prettyPrinter({
                    "link": urljoin(directory, filename),
                    "name": title,
                    "size": -1,
                    "seeds": -1,
                    "leech": -1,
                    "engine_url": self.url,
                    "desc_link": directory,
                })
