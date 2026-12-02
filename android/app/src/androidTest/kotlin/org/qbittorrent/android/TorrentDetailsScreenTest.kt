// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.SavedStateHandle
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.qbittorrent.android.api.model.MainData
import org.qbittorrent.android.api.model.TorrentFile
import org.qbittorrent.android.api.model.TorrentPeers
import org.qbittorrent.android.api.model.TorrentProperties
import org.qbittorrent.android.api.model.Tracker
import org.qbittorrent.android.data.DetailsRepository
import org.qbittorrent.android.data.MainDataSource
import org.qbittorrent.android.data.ShareLimits
import org.qbittorrent.android.data.SharePolicy
import org.qbittorrent.android.data.SyncRepository
import org.qbittorrent.android.data.TorrentRepository
import org.qbittorrent.android.ui.details.DetailsTags
import org.qbittorrent.android.ui.details.DetailsTab
import org.qbittorrent.android.ui.details.TorrentDetailsRoute
import org.qbittorrent.android.ui.details.TorrentDetailsViewModel
import org.qbittorrent.android.ui.theme.QbtTheme

// Synthetic responses shaped like the pinned qBittorrent 5.3.0 controllers; not captured, no engine.
private val h = "d".repeat(40)
private val json = Json { ignoreUnknownKeys = true }
private val mainFull = """{"rid":1,"full_update":true,"torrents":{"$h":{"name":"Delta fixture","size":6656,"progress":0.5,
    "state":"downloading","dlspeed":2048,"upspeed":0,"eta":60,"num_seeds":1,"num_leechs":2,"num_complete":3,"num_incomplete":4,
    "category":"","tags":"","added_on":1,"completion_on":-1,"save_path":"/fixture","magnet_uri":"magnet:?xt=urn:btih:$h",
    "has_metadata":true,"private":false,"ratio":0,"seq_dl":false,"f_l_piece_prio":false,"force_start":false}}}"""
private val properties = """{"hash":"$h","name":"Delta fixture","total_size":6656,"progress":0.5,"eta":60,"save_path":"/fixture",
    "download_path":"","dl_speed":2048,"up_speed":0,"dl_limit":-1,"up_limit":-1,"share_ratio":0.0,"availability":1.0,
    "nb_connections":2,"nb_connections_limit":100,"addition_date":1700000000,"completion_date":-1,"pieces_num":8,
    "pieces_have":4,"piece_size":1024,"comment":"","has_metadata":true,"private":false}"""
private val files = """[{"index":0,"name":"Album/disc1/01.flac","size":3072,"progress":1.0,"priority":1,"availability":1.0,"piece_range":[0,2]},
    {"index":1,"name":"Album/cover.jpg","size":3584,"progress":0.1,"priority":0,"availability":1.0,"piece_range":[3,7]}]"""
private val trackers = """[{"url":"** [DHT] **","tier":-1,"status":2,"msg":"","num_peers":3,"num_seeds":0,"num_leeches":0,"num_downloaded":0},
    {"url":"udp://tracker.example.invalid:6969/announce","tier":0,"status":4,"msg":"timed out","num_peers":-1,"num_seeds":-1,
     "num_leeches":-1,"num_downloaded":-1,"updating":false}]"""
private val peers = """{"rid":1,"full_update":true,"peers":{
    "192.0.2.10:6881":{"client":"Synthetic A","progress":0.5,"dl_speed":2048,"up_speed":0,"flags":"D","flags_desc":"","connection":"BT","ip":"192.0.2.10","port":6881},
    "synthetic.b32.i2p":{"client":"Synthetic I2P","progress":0.1,"dl_speed":0,"up_speed":0,"flags":"","flags_desc":"","connection":"I2P"}}}"""

private class OneShot(vararg responses: String) : MainDataSource {
    private val queue = ArrayDeque(responses.toList())
    override suspend fun maindata(rid: Int): MainData =
        queue.removeFirstOrNull()?.let { json.decodeFromString(MainData.serializer(), it) } ?: MainData(rid = rid)
}

private class Calls : TorrentRepository, DetailsRepository {
    val calls = mutableListOf<String>()
    private fun r(call: String) { synchronized(calls) { calls += call } }
    override suspend fun start(hashes: List<String>) = r("start")
    override suspend fun stop(hashes: List<String>) = r("stop")
    override suspend fun recheck(hashes: List<String>) = r("recheck")
    override suspend fun delete(hashes: List<String>, deleteFiles: Boolean) = r("delete $deleteFiles")
    override suspend fun setCategory(hashes: List<String>, category: String) = r("category")
    override suspend fun setTags(hashes: List<String>, tags: List<String>) = r("tags")
    override suspend fun setForceStart(hashes: List<String>, enabled: Boolean) = r("force")
    override suspend fun toggleSequential(hashes: List<String>) = r("sequential")
    override suspend fun startAll() = r("startAll")
    override suspend fun stopAll() = r("stopAll")
    override suspend fun toggleAltSpeedLimits() = r("alt")
    override suspend fun properties(hash: String) = json.decodeFromString(TorrentProperties.serializer(), properties)
    override suspend fun pieceStates(hash: String) = listOf(2, 2, 2, 2, 1, 0, 0, 0)
    override suspend fun files(hash: String): List<TorrentFile> = json.decodeFromString(files)
    override suspend fun trackers(hash: String): List<Tracker> = json.decodeFromString(trackers)
    override suspend fun peers(hash: String, rid: Int) =
        if (rid == 0) json.decodeFromString(TorrentPeers.serializer(), peers) else TorrentPeers(rid = rid)
    override suspend fun export(hash: String) = ByteArray(0)
    override suspend fun reannounce(hash: String, urls: List<String>) = r("reannounce $urls")
    override suspend fun setDownloadLimit(hash: String, bytesPerSecond: Long) = r("dl $bytesPerSecond")
    override suspend fun setUploadLimit(hash: String, bytesPerSecond: Long) = r("up $bytesPerSecond")
    override suspend fun setShareLimits(hash: String, limits: ShareLimits, policy: SharePolicy) = r("share")
    override suspend fun setLocation(hash: String, location: String) = r("location")
    override suspend fun rename(hash: String, name: String) = r("rename")
    override suspend fun filePriority(hash: String, indexes: List<Int>, priority: Int) = r("filePrio $indexes $priority")
    override suspend fun renameFile(hash: String, oldPath: String, newPath: String) = r("renameFile")
    override suspend fun renameFolder(hash: String, oldPath: String, newPath: String) = r("renameFolder")
    override suspend fun addTrackers(hash: String, urls: List<String>) = r("addTrackers")
    override suspend fun editTracker(hash: String, url: String, newUrl: String, tier: Int) = r("editTracker")
    override suspend fun removeTrackers(hash: String, urls: List<String>) = r("removeTrackers $urls")
    override suspend fun banPeers(peers: List<String>) = r("ban $peers")
}

class TorrentDetailsScreenTest {
    @get:Rule val compose = createComposeRule()
    private val backend = Calls()
    private var closed = false

    private fun show(fixture: Boolean = false): TorrentDetailsViewModel {
        val sync = SyncRepository(OneShot(mainFull), fixture)
        val model = TorrentDetailsViewModel(SavedStateHandle(), h, sync, backend, backend, listOf("/fixture"))
        // The route polls the visible tab while the test activity is STARTED, as in the app.
        compose.setContent { QbtTheme { TorrentDetailsRoute(model, close = { closed = true }) } }
        compose.waitUntil(5_000) { model.state.value.properties != null }
        return model
    }
    /** Selecting a tab starts its first poll; wait for that tab's data rather than the empty list. */
    private fun open(tab: DetailsTab, loadedTag: String) {
        compose.onNodeWithTag(DetailsTags.tab(tab)).performClick()
        compose.onNodeWithTag(DetailsTags.content(tab)).assertExists()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(loadedTag).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun waitForCall(call: String) = compose.waitUntil(5_000) { synchronized(backend.calls) { call in backend.calls } }

    @Test fun generalTabShowsPropertiesPiecesAndConfirmsDelete() {
        show()
        compose.onNodeWithTag(DetailsTags.NAME).assertTextEquals("Delta fixture")
        compose.onNodeWithTag(DetailsTags.PIECES).assertExists()
        compose.onNodeWithTag("fixture-banner").assertDoesNotExist()
        compose.onNodeWithTag(DetailsTags.MENU).performClick()
        compose.onNodeWithTag(DetailsTags.MENU_DELETE).performClick()
        compose.onNodeWithTag("delete-files").assertIsOff()
        compose.onNodeWithTag("confirm-delete").performClick()
        waitForCall("delete false")
        compose.waitUntil(5_000) { closed }
    }

    @Test fun filesTabShowsTreeAndSetsPriority() {
        show()
        open(DetailsTab.FILES, DetailsTags.file("Album/"))
        compose.onNodeWithTag(DetailsTags.file("Album/")).assertIsDisplayed()
        compose.onNodeWithText("Album", substring = true).assertIsDisplayed()
        compose.onNodeWithText("01.flac").assertIsDisplayed()
        compose.onNodeWithTag(DetailsTags.filePriority("Album/disc1/")).performClick()
        compose.onNodeWithTag(DetailsTags.priority("high")).performClick()
        waitForCall("filePrio [0] 6")
    }

    @Test fun trackersTabHidesStickyEditsAndConfirmsRemoval() {
        show()
        val udp = "udp://tracker.example.invalid:6969/announce"
        open(DetailsTab.TRACKERS, DetailsTags.tracker(udp))
        compose.onNodeWithTag(DetailsTags.tracker("** [DHT] **")).assertExists()
        compose.onNodeWithTag(DetailsTags.trackerEdit("** [DHT] **")).assertDoesNotExist()
        compose.onNodeWithText("timed out").assertIsDisplayed()
        compose.onNodeWithTag(DetailsTags.trackerRemove(udp)).performClick()
        compose.onNodeWithTag("confirm-remove-tracker").performClick()
        waitForCall("removeTrackers [$udp]")
    }

    @Test fun peersTabBansOnlyAddressablePeersAfterConfirmation() {
        show()
        open(DetailsTab.PEERS, DetailsTags.peer("192.0.2.10:6881"))
        compose.onNodeWithTag(DetailsTags.peerBan("synthetic.b32.i2p")).assertDoesNotExist()
        compose.onNodeWithTag(DetailsTags.peerBan("192.0.2.10:6881")).performClick()
        assertFalse(backend.calls.any { it.startsWith("ban") })
        compose.onNodeWithTag("confirm-ban").performClick()
        waitForCall("ban [192.0.2.10:6881]")
    }

    @Test fun fixtureDetailsAreLabelledAndActionsAreOnlyRecorded() {
        show(fixture = true)
        compose.onNodeWithTag("fixture-banner").assertIsDisplayed()
        compose.onNodeWithTag(DetailsTags.TOGGLE_STOP).performClick()
        waitForCall("stop")
        compose.onNodeWithTag(DetailsTags.MESSAGE).assertExists()
        compose.onNodeWithText("Fixture only", substring = true).assertIsDisplayed()
    }
}
