# VERSION: 1.4.1
# AUTHORS: LightDestory (https://github.com/LightDestory) achernet (https://github.com/achernet)
# Android adaptation of the pinned AcademicTorrents 1.4 provider, GPL-3.0.
# Use the upstream database once per query. Counts absent from the database are unknown.
import re
import xml.etree.ElementTree as ET
from urllib.parse import unquote

from helpers import retrieve_url
from novaprinter import prettyPrinter


class academictorrents:
    url = "https://academictorrents.com/"
    name = "AcademicTorrents"
    supported_categories = {"all": "0"}

    def search(self, what, cat="all"):
        terms = unquote(what).casefold().split()
        database = ET.fromstring(retrieve_url(self.url + "database.xml", unescape_html_entities=False))
        for item in database.findall("channel/item"):
            title = item.findtext("title", "")
            description = item.findtext("description", "")
            if not all(term in (title + " " + description).casefold() for term in terms):
                continue
            infohash = item.findtext("infohash", "")
            if not re.fullmatch("[0-9a-f]{40}", infohash):
                continue
            size = item.findtext("size", "")
            prettyPrinter({
                "link": self.url + f"download/{infohash}.torrent",
                "name": title,
                "size": f"{size} B" if size.isdecimal() else -1,
                "seeds": -1,
                "leech": -1,
                "engine_url": self.url,
                "desc_link": self.url + "details/" + infohash,
            })
