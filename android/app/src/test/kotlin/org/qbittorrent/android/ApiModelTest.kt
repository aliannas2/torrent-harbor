// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import kotlinx.serialization.json.*
import org.junit.Test
import org.junit.Assert.*
import org.qbittorrent.android.api.*
import org.qbittorrent.android.api.model.*
import org.qbittorrent.android.data.LogSeverity

class ApiModelTest {
    private val client = QbtApiClient(8080) { null }
    private inline fun <reified T> parse(name: String): T = client.decode(fixture(name).toByteArray())
    @Test fun fullSyncContainsCompleteRowAndServerState() {
        val full = parse<MainData>("maindata-full")
        assertTrue(full.fullUpdate)
        val row = client.decode<TorrentSummary>(full.torrents.values.single().toString().toByteArray())
        assertEquals(4294967296L,row.size)
        assertEquals(8640000L,row.eta)
        assertFalse(row.isPrivate!!)
        assertEquals(8589934592L,full.serverState!!.getValue("free_space_on_disk").jsonPrimitive.long)
    }
    @Test fun deltasPreserveMissingVersusExplicitNull() {
        val delta = parse<MainData>("maindata-delta")
        assertFalse(delta.fullUpdate)
        val patch = delta.torrents.values.single()
        assertFalse(patch.containsKey("name"))
        assertEquals(JsonNull,patch.getValue("private"))
        assertEquals(1,delta.torrentsRemoved.size)
        assertEquals(listOf("Old"),delta.categoriesRemoved)
        assertEquals(listOf("old"),delta.tagsRemoved)
        assertEquals(1,delta.trackersRemoved.size)
    }
    @Test fun propertiesAndFilesUse64BitSizes() {
        assertEquals(4294967296L,parse<TorrentProperties>("properties").totalSize)
        val file = parse<List<TorrentFile>>("files").single()
        assertEquals(4294967296L,file.size)
        assertEquals(listOf(0,16383),file.pieceRange)
    }
    @Test fun stickyTrackersHaveNoEndpointsOrAnnounceTimes() {
        val trackers = parse<List<Tracker>>("trackers")
        assertNull(trackers.first().nextAnnounce)
        assertEquals(-1,trackers.first().tier)
        assertEquals("https://tracker.example.invalid/announce",trackers.last().url)
    }
    @Test fun metadataHasNestedFileTreeAndOptionalPriority() {
        val metadata = parse<List<Metadata>>("parseMetadata").single()
        assertEquals(4294967296L,metadata.info!!.length)
        assertNull(metadata.info.files.single().priority)
        assertEquals(4294967296L,metadata.info.files.single().length)
    }
    @Test fun metadataPendingCanBeHashOnlyOrEmpty() {
        assertNull(parse<Metadata>("metadata-pending").info)
        assertNull(parse<Metadata>("metadata-url-pending").hash)
    }
    @Test fun peerPatchesNeedNotContainClientOrAddress() {
        val peer = parse<TorrentPeers>("torrentPeers")
        assertTrue(peer.fullUpdate)
        assertEquals("192.0.2.1",client.decode<Peer>(peer.peers.values.single().toString().toByteArray()).ip)
        val delta = parse<TorrentPeers>("torrentPeers-delta")
        assertEquals(listOf("192.0.2.2:6881"),delta.peersRemoved)
        assertEquals(setOf("dl_speed"),delta.peers.values.single().keys)
    }
    @Test fun logMessagesUseSecondsAndSeverityFlags() {
        val rows = parse<List<LogMessage>>("log-main")
        assertEquals(listOf(7, 8, 9, 10), rows.map { it.id })
        // Logger::addMessage stores currentSecsSinceEpoch(); the WebUI multiplies by 1000.
        assertEquals(1763900000L, rows.first().timestamp)
        assertEquals(listOf(LogSeverity.NORMAL, LogSeverity.INFO, LogSeverity.WARNING, LogSeverity.CRITICAL), rows.map { LogSeverity.of(it.type) })
    }
    @Test fun preferencesIgnoreUnknownFieldsIncludingCredentials() {
        val prefs = Json.parseToJsonElement(fixture("preferences")).jsonObject
        val extra = JsonObject(prefs + ("future_field" to JsonPrimitive("ignored")))
        val result = client.decode<Preferences>(extra.toString().toByteArray())
        assertEquals(10240,result.alt_dl_limit)
        assertEquals(-1.0,result.max_ratio,0.0)
        assertFalse(result.toString().contains("ignored"))
    }
    @Test fun missingRequiredOrMalformedDataMapsToParseError() {
        listOf("{}","[]","not JSON").forEach {
            assertThrows(ApiError.Parse::class.java) { client.decode<TorrentProperties>(it.toByteArray()) }
        }
    }
    @Test fun wrongRequiredFieldTypeMapsToParseError() {
        assertThrows(ApiError.Parse::class.java) { client.decode<MainData>("{\"rid\":true}".toByteArray()) }
    }
    @Test fun addResultIncludesPendingCounterAndIds() {
        assertEquals(1,parse<AddResult>("add").addedTorrentIds.size)
        assertEquals(1,parse<AddResult>("add-pending").pendingCount)
        assertTrue(parse<AddResult>("add-pending").addedTorrentIds.isEmpty())
    }
    @Test fun transferAndBuildInformationUsePinnedShapes() {
        assertEquals(4294967296L,parse<TransferInfo>("transfer").downloaded)
        assertEquals(64,parse<BuildInfo>("buildInfo").bitness)
    }
    @Test fun keyResponseDoesNotExposeKeyInDiagnostics() {
        val key = client.decode<ApiKeyResponse>("{\"apiKey\":\"synthetic-test-token\"}".toByteArray())
        assertEquals("synthetic-test-token",key.apiKey)
        assertEquals("ApiKeyResponse(redacted)",key.toString())
    }
}
