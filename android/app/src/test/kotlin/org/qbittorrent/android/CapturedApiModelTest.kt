// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import kotlinx.serialization.json.*
import org.junit.Test
import org.junit.Assert.*
import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.api.model.*

class CapturedApiModelTest {
    private val client = QbtApiClient(8080) { null }
    private fun envelope(name: String): JsonObject {
        val text = checkNotNull(javaClass.getResource("/api/captured/$name.json")).readText()
        val root = Json.parseToJsonElement(text).jsonObject
        val provenance = root.getValue("_provenance").jsonObject
        assertEquals("captured from pinned source-built host", provenance.getValue("status").jsonPrimitive.content)
        assertEquals("9213075dd5f7b352208361c6a84c1c115efc898e", provenance.getValue("commit").jsonPrimitive.content)
        assertEquals("2.16.2", provenance.getValue("webapi_version").jsonPrimitive.content)
        assertTrue(provenance.getValue("binary_sha256").jsonPrimitive.content.matches(Regex("[0-9a-f]{64}")))
        assertFalse(text.contains("/Users/"))
        assertFalse(text.contains("apiKey"))
        assertFalse(text.contains("web_ui_api_key"))
        return root
    }
    private inline fun <reified T> parse(name: String): T =
        client.decode(envelope(name).getValue("response").toString().toByteArray())
    @Test fun capturedFullSyncDecodesOwnedStoppedTorrent() {
        val full = parse<MainData>("maindata-full")
        assertTrue(full.fullUpdate)
        val row = client.decode<TorrentSummary>(full.torrents.values.single().toString().toByteArray())
        assertEquals("UI-1 owned fixture",row.name)
        assertEquals(8192L,row.size)
        assertEquals("stoppedDL",row.state)
        assertTrue(row.hasMetadata)
        assertEquals(0L,row.dlspeed)
        assertEquals(0L,row.upspeed)
    }
    @Test fun capturedDeltaContainsOnlyChangedTorrentField() {
        val delta = parse<MainData>("maindata-delta")
        assertFalse(delta.fullUpdate)
        assertEquals(setOf("tags"),delta.torrents.values.single().keys)
        assertEquals("captured",delta.torrents.values.single().getValue("tags").jsonPrimitive.content)
    }
    @Test fun capturedPropertiesAgreeWithOwnedMetainfo() {
        val props = parse<TorrentProperties>("properties")
        assertEquals(8192L,props.totalSize)
        assertEquals(8640000L,props.eta)
        assertEquals(false,props.isPrivate)
        assertTrue(props.savePath.startsWith("/fixture/profile/"))
    }
    @Test fun capturedFilesHaveTheActualSinglePieceRange() {
        val file = parse<List<TorrentFile>>("files").single()
        assertEquals(8192L,file.size)
        assertEquals(listOf(0,0),file.pieceRange)
        assertEquals(0.0,file.progress,0.0)
    }
    @Test fun capturedStickyTrackersAreDisabled() {
        val trackers = parse<List<Tracker>>("trackers")
        assertEquals(3,trackers.size)
        assertTrue(trackers.all { it.tier == -1 && it.status == 0 })
    }
    @Test fun capturedPreferencesShowDiscoveryDisabled() {
        val prefs = parse<Preferences>("preferences")
        assertFalse(prefs.dht); assertFalse(prefs.pex); assertFalse(prefs.lsd)
        assertEquals(0,prefs.dl_limit)
        assertTrue(prefs.save_path.startsWith("/fixture/profile/"))
    }
    @Test fun capturedMetadataIsParsedByTheEngine() {
        val metadata = parse<List<Metadata>>("parseMetadata").single()
        assertEquals(8192L,metadata.info!!.length)
        assertEquals("UI-1 owned fixture",metadata.info.name)
        assertEquals(8192L,metadata.info.files.single().length)
    }
    @Test fun capturedPeerResponseHasAnEmptyFullSnapshot() {
        val peers = parse<TorrentPeers>("torrentPeers")
        assertTrue(peers.fullUpdate)
        assertTrue(peers.peers.isEmpty())
    }
    @Test fun capturedTransferHasNoPayloadTransferred() {
        val transfer = parse<TransferInfo>("transfer")
        assertEquals(0L,transfer.downloaded)
        assertEquals(0L,transfer.uploaded)
        assertEquals(0L,transfer.dhtNodes)
    }
    @Test fun capturedBuildAndAddResultsUseThePinnedContracts() {
        val build = parse<BuildInfo>("buildInfo")
        assertEquals("macos",build.platform)
        assertEquals("6.12.0",build.qt)
        assertEquals("2.0.11.0",build.libtorrent)
        val added = parse<AddResult>("add")
        assertEquals(1,added.successCount)
        assertEquals(0,added.pendingCount)
        assertEquals(1,added.addedTorrentIds.size)
    }
    @Test fun capturedMissingHashRequestWasRejected() {
        val root = envelope("error")
        assertEquals(400,root.getValue("_provenance").jsonObject.getValue("http_status").jsonPrimitive.int)
        assertTrue(root.getValue("response").jsonPrimitive.content.contains("hash"))
    }
}
