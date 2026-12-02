// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import java.io.File
import java.net.InetAddress
import java.net.URLDecoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.api.endpoints.SearchApi
import org.qbittorrent.android.api.endpoints.SearchResult
import org.qbittorrent.android.data.AddSource
import org.qbittorrent.android.data.SearchDownloadResolver
import org.qbittorrent.android.data.TorrentStaging

class SearchDownloadTest {
    @get:Rule val temp = TemporaryFolder()
    private val result = SearchResult("fixture", "https://example.invalid/detail?x=A%2BB", 42, 0, 0,
        "owned_fixture", "https://example.invalid")

    @Test fun resolvesAndMovesTheFileIntoAddStaging() = withServer { api, server ->
        val cache = temp.newFolder("cache")
        val stagingDir = File(cache, "import")
        val staging = TorrentStaging(stagingDir)
        val engineDir = File(cache, "qbt-search-Abcd12").apply { mkdir() }
        val downloaded = File(engineDir, "prepared.torrent").apply { writeText("synthetic metainfo") }
        server.enqueue(MockResponse().setResponseCode(202).setBody("{}"))
        server.enqueue(MockResponse().setBody(sourceJson(downloaded.path)))
        server.enqueue(MockResponse().setResponseCode(204))

        val source = SearchDownloadResolver(api).resolve(result, staging) as AddSource.File

        assertFalse(downloaded.exists())
        assertEquals("synthetic metainfo", staging.read(source.stagedId)?.decodeToString())
        val fields = request(server, "prepareDownload")
        val id = requireNotNull(fields["requestId"])
        assertEquals(mapOf("requestId" to id, "pluginName" to result.engineName, "torrentUrl" to result.fileUrl), fields)
        assertEquals(mapOf("requestId" to id), request(server, "prepareDownload"))
        assertEquals(mapOf("requestId" to id), request(server, "discardPreparedDownload"))
        staging.delete(source.stagedId)
        assertFalse(staging.exists(source.stagedId))
    }

    @Test fun preservesTheMagnetAndDoesNotStageAFile() = withServer { api, server ->
        val magnet = "magnet:?xt=urn:btih:${"1".repeat(40)}&dn=Owned%20Fixture&tr=https%3A%2F%2Fexample.invalid"
        server.enqueue(MockResponse().setBody(sourceJson(magnet)))
        server.enqueue(MockResponse().setResponseCode(204))

        val dir = File(temp.root, "import")
        val source = SearchDownloadResolver(api).resolve(result.copy(fileUrl = magnet), TorrentStaging(dir))
        assertEquals(AddSource.Magnet(magnet, "Owned Fixture"), source)
        assertFalse(dir.exists())
        assertEquals(magnet, request(server, "prepareDownload")["torrentUrl"])
        request(server, "discardPreparedDownload")
    }

    @Test fun surfacesPluginFailureAndDiscardsTheRequest() = withServer { api, server ->
        server.enqueue(MockResponse().setResponseCode(202).setBody("{}"))
        server.enqueue(MockResponse().setResponseCode(415).setBody("Traceback\nRuntimeError: fixture failure\n"))
        server.enqueue(MockResponse().setResponseCode(204))

        val error = runCatching {
            SearchDownloadResolver(api).resolve(result, TorrentStaging(File(temp.root, "import")))
        }.exceptionOrNull() as ApiError.SearchDownload

        assertEquals("RuntimeError: fixture failure", error.providerMessage)
        assertEquals("Search plugin download failed", error.message)
        request(server, "prepareDownload")
        request(server, "prepareDownload")
        request(server, "discardPreparedDownload")
    }

    @Test fun refusesToMoveFilesFromOutsideTheEngineScratchDirectory() = withServer { api, server ->
        val cache = temp.newFolder("cache")
        val downloaded = File(temp.root, "prepared.torrent").apply { writeText("unexpected file") }
        server.enqueue(MockResponse().setBody(sourceJson(downloaded.path)))
        server.enqueue(MockResponse().setResponseCode(204))

        val error = runCatching {
            SearchDownloadResolver(api).resolve(result, TorrentStaging(File(cache, "import")))
        }.exceptionOrNull()

        assertEquals(ApiError.Parse, error)
        assertTrue(downloaded.isFile)
        request(server, "prepareDownload")
        request(server, "discardPreparedDownload")
    }

    private fun withServer(block: suspend (SearchApi, MockWebServer) -> Unit) = runTest {
        MockWebServer().use { server ->
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            // MockWebServer and OkHttp use real sockets. Keep the resolver's deadlines on the
            // same clock so virtual time cannot expire them before a response is dispatched.
            withContext(Dispatchers.Default) {
                block(SearchApi(QbtApiClient(server.port) { "fixture-key" }), server)
            }
        }
    }

    private fun sourceJson(source: String) = """{"source":${Json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(source))}}"""

    private fun request(server: MockWebServer, action: String): Map<String, String> {
        val request = checkNotNull(server.takeRequest(2, TimeUnit.SECONDS))
        assertEquals("POST", request.method)
        assertEquals("/api/v2/search/$action", request.path)
        assertEquals("Bearer fixture-key", request.getHeader("Authorization"))
        assertEquals("http://127.0.0.1:${server.port}", request.getHeader("Origin"))
        return request.body.readUtf8().split('&').associate { field ->
            val (key, value) = field.split('=', limit = 2)
            key to URLDecoder.decode(value, "UTF-8")
        }
    }
}
