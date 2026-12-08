# VERSION: 1.5
# Torrent Harbor changes: parse a single public search page with bounded I/O.
# AUTHORS: BurningMop (burning.mop@yandex.com)

# LICENSING INFORMATION
# Permission is hereby granted, free of charge, to any person obtaining a copy
# of this software and associated documentation files (the "Software"), to deal
# in the Software without restriction, including without limitation the rights
# to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
# copies of the Software, and to permit persons to whom the Software is
# furnished to do so, subject to the following conditions:
#
# The above copyright notice and this permission notice shall be included in
# all copies or substantial portions of the Software.
#
# THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
# IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
# FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
# AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
# LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
# OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
# SOFTWARE.

from datetime import datetime
from html.parser import HTMLParser

from pathlib import Path
from time import time
from urllib.error import HTTPError
from urllib.parse import unquote, urlencode, urljoin
from urllib.request import Request, build_opener

from novaprinter import prettyPrinter

class bitsearch(object):
    url = 'https://bitsearch.to'
    name = 'Bit Search'
    supported_categories = {
        'all': 'all'
    }

    class MyHtmlParser(HTMLParser):

        def error(self, message):
            pass

        MAIN, DIV, SPAN, A = ('main', 'div', 'span', 'a')

        search_results_main_class_name = 'mx-auto'
        search_results_list_class_name = 'space-y-4'
        search_results_item_container_class_name = 'bg-white'
        search_results_item_class_name = 'items-start'
        search_results_torrent_info_class_name = 'flex-1'
        search_results_item_metadata_class_name = 'items-center'
        search_results_item_metadata_numbers_class_name = 'font-medium'
        search_results_item_download_class_name = 'space-y-2'
        search_results_item_mobile_download_class_name = 'sm:hidden'

        def __init__(self, url):
            HTMLParser.__init__(self)

            self.url = url
            self.row = {}

            self.column = 0
            self.metadata = 0

            self.insideMain = False
            self.insideSearchResultList = False
            self.insideSearchResultItemContainer = False
            self.insideSearchResultItem = False
            self.insideTorrentInfo = False
            self.insideName = False
            self.insideStats = False
            self.insideSwarm = False
            self.insideDownload = False
            self.insideMobileDownload = False
            self.shouldGetName = False
            self.shouldGetData = False

        def handle_starttag(self, tag, attrs):
            params = dict(attrs)
            cssClasses = params.get('class', '')

            if tag == self.MAIN and self.search_results_main_class_name in cssClasses:
                self.insideMain = True
                return

            if self.insideMain and tag == self.DIV and self.search_results_list_class_name in cssClasses:
                self.insideSearchResultList = True
                return

            if self.insideSearchResultList and tag == self.DIV and self.search_results_item_container_class_name in cssClasses:
                self.insideSearchResultItemContainer = True
                self.row = {}
                return

            if self.insideSearchResultItemContainer and tag == self.DIV and self.search_results_item_class_name in cssClasses:
                self.insideSearchResultItem = True
                return

            if self.insideSearchResultItem and tag == self.DIV and self.search_results_torrent_info_class_name in cssClasses:
                self.insideTorrentInfo = True
                return

            if self.insideSearchResultItem and tag == self.DIV and self.search_results_item_metadata_class_name in cssClasses:
                if self.metadata == 0:
                    self.insideName = True
                    self.metadata = 1
                    return
                if self.metadata == 1:
                    # stats
                    self.insideName = False
                    self.insideStats = True
                    self.column = 0
                    self.metadata = 2
                    return
                if self.metadata == 2:
                    # swarm
                    self.insideStats = False
                    self.insideSwarm = True
                    self.column = 0
                    self.metadata = 3
                    return

            if self.insideName and tag == self.A:
                self.shouldGetName = True
                self.row['desc_link'] = urljoin(self.url, params.get('href', ''))
                return

            if self.insideStats and tag == self.SPAN and len(cssClasses) == 0:
                self.column += 1
                self.shouldGetData = True
                return

            if self.insideSwarm and tag == self.SPAN and self.search_results_item_metadata_numbers_class_name in cssClasses:
                self.column += 1
                self.shouldGetData = True
                return

            if self.insideSearchResultItem and tag == self.DIV and self.search_results_item_download_class_name in cssClasses:
                self.insideDownload = True
                return

            if self.insideSearchResultItemContainer and tag == self.DIV and self.search_results_item_mobile_download_class_name in cssClasses:
                self.insideMobileDownload = True
                return

            if self.insideDownload and tag == self.A:
                href = params.get('href', '')
                if href.startswith('magnet:?xt=urn:btih:'):
                    self.row['link'] = href
                return

        def handle_data(self, data):
            if self.shouldGetName:
                self.row['name'] = data.strip()
                self.shouldGetName = False
                return

            if self.insideStats and self.shouldGetData:
                if self.column == 2:
                    self.row['size'] = data.replace(' ', '')
                    self.shouldGetData = False
                    return
                if self.column == 3:
                    try:
                        self.row['pub_date'] = int(datetime.strptime(data.strip(), "%m/%d/%Y").timestamp())
                    except ValueError:
                        pass
                    self.shouldGetData = False
                    return

            if self.insideSwarm and self.shouldGetData:
                if self.column == 1:
                    self.row['seeds'] = data
                    self.shouldGetData = False
                    return
                if self.column == 2:
                    self.row['leech'] = data
                    self.shouldGetData = False
                    return

        def handle_endtag(self, tag):
            if self.insideSwarm and tag == self.DIV:
                self.insideSwarm = False
                self.column = 0
                self.metadata = 0
                return

            if self.insideTorrentInfo and tag == self.DIV and not self.insideName and not self.insideStats and not self.insideSwarm:
                self.insideTorrentInfo = False
                return

            if self.insideDownload and tag == self.DIV:
                self.insideDownload = False
                return

            if self.insideMobileDownload and tag == self.DIV:
                self.insideMobileDownload = False
                return

            if (tag == self.DIV
                    and not self.insideDownload
                    and not self.insideTorrentInfo
                    and not self.insideMobileDownload
                    and self.insideSearchResultItem):
                self.insideSearchResultItem = False
                return

            if tag == self.DIV and not self.insideSearchResultItem and self.insideSearchResultItemContainer:
                self.insideSearchResultItemContainer = False
                self.row['engine_url'] = self.url
                if all(key in self.row for key in ('link', 'name', 'size', 'seeds', 'leech')):
                    prettyPrinter(self.row)
                self.column = 0
                self.metadata = 0
                return

            if tag == self.DIV and not self.insideSearchResultItem and self.insideSearchResultList:
                self.insideSearchResultList = False
                return

            if tag == self.MAIN and self.insideMain:
                self.insideMain = False
                return

    def search(self, what, cat='all'):
        query = unquote(what).strip()
        if not query:
            return
        cooldown = Path(__file__).resolve().parent.parent / ".bitsearch-retry-after"
        try:
            if float(cooldown.read_text()) > time():
                return
        except (OSError, ValueError):
            pass
        params = urlencode({'q': query, 'page': 1})
        request = Request(f'{self.url}/search?{params}', headers={
            'User-Agent': 'Torrent Harbor search/1.0',
            'Accept': 'text/html',
        })
        opener = build_opener()
        parser = self.MyHtmlParser(self.url)
        try:
            with opener.open(request, timeout=6) as response:
                parser.feed(response.read().decode('utf-8', 'replace'))
        except HTTPError as error:
            if error.code == 429:
                seconds = error.headers.get("Retry-After", "")
                delay = min(60, int(seconds)) if seconds.isascii() and seconds.isdecimal() else 8
                try:
                    cooldown.write_text(str(time() + delay))
                except OSError:
                    pass
            raise
        parser.close()
