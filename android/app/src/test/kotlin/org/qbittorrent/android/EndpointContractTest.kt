// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import java.net.InetAddress
import java.net.URLDecoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import okhttp3.mockwebserver.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.api.endpoints.*
import org.qbittorrent.android.data.ApiDetailsRepository
import org.qbittorrent.android.data.ShareLimits
import org.qbittorrent.android.data.SharePolicy

// Expected requests are hand-written from pinned controllers, independent of endpoint implementation.
data class EndpointCase(val path: String, val method: String, val fields: Map<String,String> = emptyMap(),
    val response: String = "", val multipart: Boolean = false, val cookie: Boolean = false,
    val invoke: suspend (QbtApiClient) -> Unit) { override fun toString() = path }

@RunWith(Parameterized::class)
class EndpointContractTest(private val case: EndpointCase) {
    @Test fun sendsPinnedContract() = runTest {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            server.enqueue(MockResponse().setBody(case.response))
            case.invoke(QbtApiClient(server.port) { "synthetic-test-token" })
            val request = checkNotNull(server.takeRequest(2, TimeUnit.SECONDS))
            assertEquals(case.method, request.method)
            assertEquals("/api/v2/${case.path}", request.requestUrl!!.encodedPath)
            assertEquals(if (case.cookie) null else "Bearer synthetic-test-token", request.getHeader("Authorization"))
            assertEquals("http://127.0.0.1:${server.port}", request.getHeader("Origin"))
            if (case.method == "GET") {
                assertEquals(case.fields, request.requestUrl!!.queryParameterNames.associateWith { request.requestUrl!!.queryParameter(it)!! })
            } else if (case.multipart) {
                assertTrue(request.getHeader("Content-Type")!!.startsWith("multipart/form-data; boundary="))
                val body = request.body.readUtf8()
                assertTrue(body.contains("name=\"torrents\"; filename=\"import.torrent\""))
                assertTrue(body.contains("application/x-bittorrent"))
                assertTrue(body.contains("synthetic-bytes"))
                val boundary = request.getHeader("Content-Type")!!.substringAfter("boundary=")
                val fields = body.split("--$boundary").mapNotNull { part ->
                    val name = Regex("name=\"([^\"]+)\"").find(part)?.groupValues?.get(1)
                    if (name == null || name == "torrents") null
                    else name to part.substringAfter("\r\n\r\n").removeSuffix("\r\n")
                }.toMap()
                assertEquals(case.fields, fields)
            } else {
                val body = request.body.readUtf8()
                val fields = if (body.isEmpty()) emptyMap() else body.split('&').associate {
                    val parts = it.split('=', limit=2)
                    URLDecoder.decode(parts[0], "UTF-8") to URLDecoder.decode(parts[1], "UTF-8")
                }
                assertEquals(case.fields, fields)
            }
        } finally { server.shutdown() }
    }
    companion object {
        @JvmStatic @Parameterized.Parameters(name="{0}") fun cases(): List<Array<Any>> {
            val h = "hash1|hash2"
            val one = "hash1"
            val cases = mutableListOf<EndpointCase>()
            fun add(path: String, method: String, fields: Map<String,String> = emptyMap(), response: String = "",
                    multipart: Boolean = false, cookie: Boolean = false, call: suspend (QbtApiClient)->Unit) {
                cases += EndpointCase(path,method,fields,response,multipart,cookie,call)
            }
            add("app/version","GET",response="v5.3.0") { AppApi(it).version() }
            add("app/webapiVersion","GET",response="2.16.2") { AppApi(it).webapiVersion() }
            add("app/buildInfo","GET",response=fixture("buildInfo")) { AppApi(it).buildInfo() }
            add("app/preferences","GET",response=fixture("preferences")) { AppApi(it).preferences() }
            add("app/defaultSavePath","GET",response="/fixture/downloads") { AppApi(it).defaultSavePath() }
            add("app/getFreeSpaceAtPath","GET",mapOf("path" to "/fixture/space + ü"),"8589934592") { AppApi(it).getFreeSpaceAtPath("/fixture/space + ü") }
            add("app/setPreferences","POST",mapOf("json" to "{\"dl_limit\":123}")) { AppApi(it).setPreferences(buildJsonObject { put("dl_limit",123) }) }
            add("app/shutdown","POST") { AppApi(it).shutdown() }
            add("app/rotateAPIKey","POST",response="{\"apiKey\":\"synthetic-test-token\"}",cookie=true) { AppApi(it).rotateAPIKey() }
            add("auth/login","POST",mapOf("username" to "user + ü", "password" to "synthetic&=input"),cookie=true) { AuthApi(it).login("user + ü","synthetic&=input") }
            add("auth/logout","POST",cookie=true) { AuthApi(it).logout() }
            add("sync/maindata","GET",mapOf("rid" to "7"),fixture("maindata-delta")) { SyncApi(it).maindata(7) }
            add("sync/torrentPeers","GET",mapOf("hash" to one,"rid" to "9"),fixture("torrentPeers")) { SyncApi(it).torrentPeers(one,9) }
            add("transfer/info","GET",response=fixture("transfer")) { TransferApi(it).info() }
            // logcontroller.cpp mainAction: four parseBool flags (default true) and last_known_id (default -1); all sent explicitly.
            add("log/main","GET",mapOf("normal" to "true","info" to "false","warning" to "true","critical" to "false","last_known_id" to "-1"),fixture("log-main")) {
                LogApi(it).main(-1, normal = true, info = false, warning = true, critical = false) }
            add("log/main","GET",mapOf("normal" to "false","info" to "true","warning" to "false","critical" to "true","last_known_id" to "10"),fixture("log-main")) {
                LogApi(it).main(10, normal = false, info = true, warning = false, critical = true) }
            add("transfer/speedLimitsMode","GET",response="1") { TransferApi(it).speedLimitsMode() }
            add("transfer/toggleSpeedLimitsMode","POST") { TransferApi(it).toggleSpeedLimitsMode() }
            add("transfer/setSpeedLimitsMode","POST",mapOf("mode" to "1")) { TransferApi(it).setSpeedLimitsMode(true) }
            add("transfer/pauseSession","POST") { TransferApi(it).pauseSession() }
            add("transfer/resumeSession","POST") { TransferApi(it).resumeSession() }
            add("transfer/pauseSession","POST",mapOf("networkPolicy" to "true")) { TransferApi(it).pauseSession(networkPolicy = true) }
            add("transfer/resumeSession","POST",mapOf("networkPolicy" to "true")) { TransferApi(it).resumeSession(networkPolicy = true) }
            add("transfer/banPeers","POST",mapOf("peers" to "192.0.2.1:6881|192.0.2.2:6881")) { TransferApi(it).banPeers(listOf("192.0.2.1:6881","192.0.2.2:6881")) }
            add("torrents/properties","GET",mapOf("hash" to one),fixture("properties")) { TorrentsApi(it).properties(one) }
            add("torrents/files","GET",mapOf("hash" to one),fixture("files")) { TorrentsApi(it).files(one) }
            add("torrents/trackers","GET",mapOf("hash" to one),fixture("trackers")) { TorrentsApi(it).trackers(one) }
            add("torrents/pieceStates","GET",mapOf("hash" to one),"[0,1,2]") { TorrentsApi(it).pieceStates(one) }
            add("torrents/categories","GET",response="{\"Test\":{\"name\":\"Test\",\"savePath\":\"/fixture/downloads\"}}") { TorrentsApi(it).categories() }
            add("torrents/tags","GET",response="[\"fixture\"]") { TorrentsApi(it).tags() }
            add("torrents/export","GET",mapOf("hash" to one),"synthetic-bytes") { TorrentsApi(it).export(one) }
            add("torrents/fetchMetadata","POST",mapOf("source" to "magnet:?xt=urn:btih:synthetic&dn=a+b"),fixture("metadata-pending")) { TorrentsApi(it).fetchMetadata("magnet:?xt=urn:btih:synthetic&dn=a+b") }
            add("torrents/parseMetadata","POST",response=fixture("parseMetadata"),multipart=true) { TorrentsApi(it).parseMetadata("synthetic-bytes".toByteArray()) }
            val options = AddOptions("/fixture/downloads", "Test", listOf("a","b"), true, true, true, listOf(0,1,6))
            val optionFields = mapOf("savepath" to "/fixture/downloads", "category" to "Test", "tags" to "a,b", "stopped" to "true",
                "sequentialDownload" to "true", "firstLastPiecePrio" to "true", "filePriorities" to "0,1,6")
            add("torrents/add","POST",optionFields+mapOf("urls" to "magnet:synthetic\nhttps://example.invalid/a.torrent"),fixture("add")) { TorrentsApi(it).addUrls(listOf("magnet:synthetic","https://example.invalid/a.torrent"),options) }
            // Uploads never carry filePriorities (addAction answers 400); an empty field is skipped upstream.
            add("torrents/add","POST",optionFields+mapOf("filePriorities" to ""),fixture("add"),multipart=true) { TorrentsApi(it).addFile("synthetic-bytes".toByteArray(),options.copy(filePriorities = emptyList())) }
            add("torrents/start","POST",mapOf("hashes" to h)) { TorrentsApi(it).start(h) }
            add("torrents/stop","POST",mapOf("hashes" to "all")) { TorrentsApi(it).stop("all") }
            add("torrents/recheck","POST",mapOf("hashes" to h)) { TorrentsApi(it).recheck(h) }
            add("torrents/reannounce","POST",mapOf("hashes" to h)) { TorrentsApi(it).reannounce(h) }
            add("torrents/reannounce","POST",mapOf("hashes" to one,"urls" to "https%3A%2F%2Fa.invalid%2Fannounce%3Fp%3D%C3%A9")) { TorrentsApi(it).reannounce(one,listOf("https://a.invalid/announce?p=é")) }
            add("torrents/toggleSequentialDownload","POST",mapOf("hashes" to h)) { TorrentsApi(it).toggleSequentialDownload(h) }
            add("torrents/toggleFirstLastPiecePrio","POST",mapOf("hashes" to h)) { TorrentsApi(it).toggleFirstLastPiecePrio(h) }
            add("torrents/delete","POST",mapOf("hashes" to h,"deleteFiles" to "false")) { TorrentsApi(it).delete(h) }
            add("torrents/setCategory","POST",mapOf("hashes" to h,"category" to "Test")) { TorrentsApi(it).setCategory(h,"Test") }
            add("torrents/setTags","POST",mapOf("hashes" to h,"tags" to "a,b")) { TorrentsApi(it).setTags(h,listOf("a","b")) }
            add("torrents/setForceStart","POST",mapOf("hashes" to h,"value" to "true")) { TorrentsApi(it).setForceStart(h,true) }
            add("torrents/setDownloadLimit","POST",mapOf("hashes" to h,"limit" to "1024")) { TorrentsApi(it).setDownloadLimit(h,1024) }
            add("torrents/setUploadLimit","POST",mapOf("hashes" to h,"limit" to "2048")) { TorrentsApi(it).setUploadLimit(h,2048) }
            add("torrents/setShareLimits","POST",mapOf("hashes" to h,"ratioLimit" to "1.5","seedingTimeLimit" to "30","inactiveSeedingTimeLimit" to "10","shareLimitsMode" to "Default","shareLimitAction" to "Default")) { TorrentsApi(it).setShareLimits(h,1.5,30,10,"Default","Default") }
            // Details edits round-trip the torrent's serialized share_limit_action/share_limits_mode.
            add("torrents/setShareLimits","POST",mapOf("hashes" to one,"ratioLimit" to "2.5","seedingTimeLimit" to "-1","inactiveSeedingTimeLimit" to "30","shareLimitsMode" to "MatchAll","shareLimitAction" to "RemoveWithContent")) {
                ApiDetailsRepository(TorrentsApi(it), SyncApi(it), TransferApi(it)).setShareLimits(one, ShareLimits(2.5, -1, 30), SharePolicy("RemoveWithContent", "MatchAll")) }
            add("torrents/setLocation","POST",mapOf("hashes" to h,"location" to "/fixture/downloads")) { TorrentsApi(it).setLocation(h,"/fixture/downloads") }
            add("torrents/rename","POST",mapOf("hash" to one,"name" to "New name ü")) { TorrentsApi(it).rename(one,"New name ü") }
            add("torrents/filePrio","POST",mapOf("hash" to one,"id" to "0|2","priority" to "6")) { TorrentsApi(it).filePrio(one,listOf(0,2),6) }
            add("torrents/renameFile","POST",mapOf("hash" to one,"oldPath" to "a/b","newPath" to "a/c")) { TorrentsApi(it).renameFile(one,"a/b","a/c") }
            add("torrents/renameFolder","POST",mapOf("hash" to one,"oldPath" to "a","newPath" to "b")) { TorrentsApi(it).renameFolder(one,"a","b") }
            add("torrents/addTrackers","POST",mapOf("hash" to one,"urls" to "https://a.invalid/announce\nhttps://b.invalid/announce")) { TorrentsApi(it).addTrackers(one,listOf("https://a.invalid/announce","https://b.invalid/announce")) }
            add("torrents/editTracker","POST",mapOf("hash" to one,"url" to "https://a.invalid/announce","newUrl" to "https://b.invalid/announce","tier" to "2")) { TorrentsApi(it).editTracker(one,"https://a.invalid/announce","https://b.invalid/announce",2) }
            // torrentscontroller.cpp splits on '|' and percent-decodes each item, so each URL is encoded first.
            add("torrents/removeTrackers","POST",mapOf("hash" to one,"urls" to "https%3A%2F%2Fa.invalid%2Fannounce|udp%3A%2F%2Fb.invalid%3A80%2Fa%3Fk%3Dx%7Cy")) { TorrentsApi(it).removeTrackers(one,listOf("https://a.invalid/announce","udp://b.invalid:80/a?k=x|y")) }
            return cases.map { arrayOf<Any>(it) }
        }
    }
}
