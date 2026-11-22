// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.api.model.TorrentFile
import org.qbittorrent.android.api.model.TorrentPeers
import org.qbittorrent.android.api.model.TorrentProperties
import org.qbittorrent.android.api.model.Tracker
import org.qbittorrent.android.data.DetailsRepository
import org.qbittorrent.android.data.FilePriority
import org.qbittorrent.android.data.ShareLimits
import org.qbittorrent.android.data.SyncRepository
import org.qbittorrent.android.data.awaitAnyTorrent
import org.qbittorrent.android.ui.details.*

private val client = QbtApiClient(8080) { null }
private inline fun <reified T> decoded(name: String): T = client.decode(fixture(name).toByteArray())
private inline fun <reified T> captured(name: String): T {
    val text = checkNotNull(object {}.javaClass.getResource("/api/captured/$name.json")).readText()
    return client.decode(Json.parseToJsonElement(text).jsonObject.getValue("response").toString().toByteArray())
}

/** Serves the source-derived fixtures and records every endpoint call in order. */
internal class FixtureDetails : DetailsRepository {
    val reads = mutableListOf<String>()
    val writes = mutableListOf<String>()
    var properties: TorrentProperties = decoded("properties")
    var pieces: List<Int> = List(16) { if (it < 4) 2 else if (it == 4) 1 else 0 }
    var files: List<TorrentFile> = decoded("files-multi")
    var trackers: List<Tracker> = decoded("trackers-states")
    val peerResponses = ArrayDeque<TorrentPeers>()
    var failReads: ApiError? = null
    var failPieces = false
    var failWrites: ApiError? = null
    var exported = byteArrayOf(1, 2, 3)

    private fun <T> read(call: String, value: () -> T): T { reads += call; failReads?.let { throw it }; return value() }
    private fun write(call: String) { failWrites?.let { throw it }; writes += call }
    override suspend fun properties(hash: String) = read("properties") { properties }
    override suspend fun pieceStates(hash: String) = read("pieceStates") { if (failPieces) throw ApiError.Conflict; pieces }
    override suspend fun files(hash: String) = read("files") { files }
    override suspend fun trackers(hash: String) = read("trackers") { trackers }
    override suspend fun peers(hash: String, rid: Int) = read("peers rid=$rid") { peerResponses.removeFirstOrNull() ?: TorrentPeers(rid = rid) }
    override suspend fun export(hash: String) = read("export") { exported }
    override suspend fun reannounce(hash: String, urls: List<String>) = write("reannounce $urls")
    override suspend fun setDownloadLimit(hash: String, bytesPerSecond: Long) = write("dlLimit $bytesPerSecond")
    override suspend fun setUploadLimit(hash: String, bytesPerSecond: Long) = write("upLimit $bytesPerSecond")
    override suspend fun setShareLimits(hash: String, limits: ShareLimits) = write("share $limits")
    override suspend fun setLocation(hash: String, location: String) = write("location $location")
    override suspend fun rename(hash: String, name: String) = write("rename $name")
    override suspend fun filePriority(hash: String, indexes: List<Int>, priority: Int) = write("filePrio $indexes $priority")
    override suspend fun renameFile(hash: String, oldPath: String, newPath: String) = write("renameFile $oldPath -> $newPath")
    override suspend fun renameFolder(hash: String, oldPath: String, newPath: String) = write("renameFolder $oldPath -> $newPath")
    override suspend fun addTrackers(hash: String, urls: List<String>) = write("addTrackers $urls")
    override suspend fun editTracker(hash: String, url: String, newUrl: String, tier: Int) = write("editTracker $url -> $newUrl tier=$tier")
    override suspend fun removeTrackers(hash: String, urls: List<String>) = write("removeTrackers $urls")
    override suspend fun banPeers(peers: List<String>) = write("ban $peers")
}

@OptIn(ExperimentalCoroutinesApi::class)
class TorrentDetailsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val torrents = RecordingTorrents()
    private val details = FixtureDetails()
    private val a = hash('a')
    private val roots = listOf("/storage/emulated/0/Android/data/app/files/Downloads")
    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val removeA = """{"rid":2,"torrents_removed":["$a"]}"""
    private val readdA = """{"rid":3,"torrents":{"$a":${row("Alpha", "downloading", 0.4, addedOn = 6)}}}"""

    private fun TestScope.model(vararg responses: Any, fixture: Boolean = false, handle: SavedStateHandle = SavedStateHandle(),
                                source: ScriptedSource = ScriptedSource(listFull, *responses)): TorrentDetailsViewModel {
        val vm = TorrentDetailsViewModel(handle, a, SyncRepository(source, fixture), torrents, details, roots)
        vm.retry()
        advanceUntilIdle()
        return vm
    }
    private val TorrentDetailsViewModel.ui get() = state.value

    @Test fun generalTabShowsPropertiesAndABoundedPiecesBar() = runTest(dispatcher) {
        val vm = model()
        assertEquals("Alpha", vm.ui.torrent?.name)
        assertEquals(4_294_967_296, vm.ui.properties?.totalSize)
        assertEquals(listOf(2, 2, 2, 2, 1) + List(11) { 0 }, vm.ui.pieces)
        assertEquals(listOf("properties", "pieceStates"), details.reads)
        assertEquals(120, bucketPieces(List(16_384) { if (it < 4_096) 2 else 0 }).size)
        assertEquals(listOf(2, 1, 0), bucketPieces(listOf(2, 2, 2, 1, 0, 0), buckets = 3))
    }

    @Test fun capturedEngineResponsesRenderOnEveryTab() = runTest(dispatcher) {
        details.properties = captured("properties")
        details.files = captured("files")
        details.trackers = captured("trackers")
        details.peerResponses += captured<TorrentPeers>("torrentPeers")
        val vm = model()
        assertEquals("UI-1 owned fixture", vm.ui.properties?.name)
        vm.selectTab(DetailsTab.FILES); vm.retry(); advanceUntilIdle()
        assertEquals(listOf("UI-1 owned fixture"), vm.ui.files?.map { it.name })
        vm.selectTab(DetailsTab.TRACKERS); vm.retry(); advanceUntilIdle()
        assertTrue(vm.ui.trackers!!.all { it.sticky })
        vm.selectTab(DetailsTab.PEERS); vm.retry(); advanceUntilIdle()
        assertEquals(emptyList<Any>(), vm.ui.peers)
    }

    @Test fun pollingFetchesOnlyTheVisibleTabAndStopsWhenNotStarted() = runTest(dispatcher) {
        val source = ScriptedSource(listFull)
        val vm = TorrentDetailsViewModel(SavedStateHandle(), a, SyncRepository(source), torrents, details, roots)
        vm.startPolling(); vm.startPolling()
        advanceTimeBy(2_100)
        assertEquals(listOf("properties", "pieceStates", "properties", "pieceStates"), details.reads)
        details.reads.clear()
        vm.selectTab(DetailsTab.TRACKERS)
        advanceTimeBy(2_100)
        assertEquals(listOf("trackers", "trackers"), details.reads)
        vm.stopPolling()
        val rids = source.requestedRids.size
        details.reads.clear()
        advanceTimeBy(20_000)
        assertEquals(emptyList<String>(), details.reads)
        assertEquals(rids, source.requestedRids.size)
    }

    @Test fun savedTabIsRestored() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        model(handle = handle).selectTab(DetailsTab.FILES)
        details.reads.clear()
        val restored = model(handle = handle)
        assertEquals(DetailsTab.FILES, restored.ui.tab)
        assertEquals(listOf("files"), details.reads)
    }

    @Test fun filesTabBuildsTreeWithWeightedProgressAndMixedFolderPriority() = runTest(dispatcher) {
        val vm = model().apply { selectTab(DetailsTab.FILES); retry() }
        advanceUntilIdle()
        val rows = vm.ui.files!!
        assertEquals(listOf("Album", "disc1", "01.flac", "02.flac", "cover.jpg", "notes.txt"), rows.map { it.name })
        val album = rows[0]
        assertEquals(listOf(0, 1, 2, 3), album.indexes)
        assertEquals(FilePriority.MIXED, album.priority)
        assertEquals((3072 + 1024 + 128) / 6656.0, album.progress, 1e-9)
        val disc = rows[1]
        assertEquals("Album/disc1", disc.path)
        assertEquals(FilePriority.NORMAL, disc.priority)
        assertEquals("Album/cover.jpg", rows[4].path)
        assertEquals(FilePriority.SKIP, rows[4].priority)

        vm.setFilePriority(disc, FilePriority.SKIP)
        vm.setFilePriority(disc, FilePriority.NORMAL)  // unchanged: no request
        vm.setFilePriority(disc, 3)                   // not a WebUI choice
        advanceUntilIdle()
        assertEquals(listOf("filePrio [0, 1] 0"), details.writes)
    }

    @Test fun fileAndFolderRenameKeepTheParentAndRejectSeparators() = runTest(dispatcher) {
        val vm = model().apply { selectTab(DetailsTab.FILES); retry() }
        advanceUntilIdle()
        val rows = vm.ui.files!!
        vm.requestRenameFile(rows[2])
        vm.confirmRenameFile("../evil")
        assertEquals(true, (vm.ui.dialog as DetailsDialog.RenameFile).invalid)
        vm.confirmRenameFile("  track1.flac ")
        vm.requestRenameFile(rows[1]); vm.confirmRenameFile("CD1")
        vm.requestRenameFile(rows[5]); vm.confirmRenameFile("notes.txt")  // same name: no request
        advanceUntilIdle()
        assertEquals(listOf("renameFile Album/disc1/01.flac -> Album/disc1/track1.flac",
            "renameFolder Album/disc1 -> Album/CD1"), details.writes)
        assertNull(vm.ui.dialog)
    }

    @Test fun filesWithoutMetadataReportTheEngineConflict() = runTest(dispatcher) {
        val vm = model().apply { selectTab(DetailsTab.FILES); retry() }
        advanceUntilIdle()
        details.failWrites = ApiError.Conflict
        vm.setFilePriority(vm.ui.files!![4], FilePriority.HIGH); advanceUntilIdle()
        assertEquals(DetailsMessage.Failed(DetailAction.FILE_PRIORITY, ApiError.Conflict), vm.ui.message)
    }

    @Test fun trackersTabKeepsStickyRowsReadOnlyAndEditsValidatedEntries() = runTest(dispatcher) {
        val vm = model().apply { selectTab(DetailsTab.TRACKERS); retry() }
        advanceUntilIdle()
        val list = vm.ui.trackers!!
        assertEquals(listOf(true, true, true, false, false, false), list.map { it.sticky })
        assertEquals(listOf(2, 4, 5), list.drop(3).map { it.status })
        vm.requestEditTracker(list[0]); vm.requestRemoveTracker(list[1]); vm.reannounceTracker(list[2])
        advanceUntilIdle()
        assertNull(vm.ui.dialog)
        assertEquals(emptyList<String>(), details.writes)

        val udp = list[4]
        vm.requestEditTracker(udp)
        vm.confirmEditTracker("ftp://x.invalid/announce", "1")
        assertEquals(true, (vm.ui.dialog as DetailsDialog.EditTracker).invalid)
        vm.confirmEditTracker(udp.url, "256")
        assertTrue(vm.ui.dialog is DetailsDialog.EditTracker)
        vm.confirmEditTracker(udp.url, "2")
        vm.requestRemoveTracker(list[5])
        assertEquals(DetailsDialog.RemoveTracker(list[5].url), vm.ui.dialog)
        vm.confirmRemoveTracker()
        vm.reannounceTracker(list[3])
        advanceUntilIdle()
        assertEquals(listOf("editTracker ${udp.url} -> ${udp.url} tier=2", "removeTrackers [${list[5].url}]",
            "reannounce [${list[3].url}]"), details.writes)
    }

    @Test fun addTrackersAcceptsTierBreaksAndRejectsInvalidUrls() = runTest(dispatcher) {
        val vm = model().apply { selectTab(DetailsTab.TRACKERS); retry() }
        advanceUntilIdle()
        vm.requestAddTrackers()
        vm.confirmAddTrackers("https://ok.invalid/announce\nnot a url")
        assertEquals(DetailsDialog.AddTrackers(invalid = true), vm.ui.dialog)
        vm.confirmAddTrackers("\nhttps://one.invalid/a\n\n\nudp://two.invalid:80\nwss://three.invalid/x\n")
        advanceUntilIdle()
        assertEquals(listOf("addTrackers [https://one.invalid/a, , udp://two.invalid:80, wss://three.invalid/x]"), details.writes)
        assertNull(parseTrackerInput("   \n "))
        assertFalse(validTrackerUrl("https:///nohost"))
    }

    @Test fun peersTabStartsAtRidZeroOnEveryVisitAndMergesDeltas() = runTest(dispatcher) {
        details.peerResponses += decoded<TorrentPeers>("torrentPeers")
        details.peerResponses += decoded<TorrentPeers>("torrentPeers-delta")
        val vm = model()
        details.reads.clear()
        vm.selectTab(DetailsTab.PEERS)
        vm.startPolling()
        advanceTimeBy(2_100)
        assertEquals(listOf("peers rid=0", "peers rid=1"), details.reads)
        val peer = vm.ui.peers!!.single()
        assertEquals(1024L, peer.peer.downloadSpeed)
        assertEquals("Synthetic peer", peer.peer.client)
        vm.selectTab(DetailsTab.GENERAL); advanceTimeBy(100)
        details.reads.clear()
        vm.selectTab(DetailsTab.PEERS); advanceTimeBy(100)
        vm.stopPolling()
        assertEquals(listOf("peers rid=0"), details.reads)
    }

    @Test fun peersFailureRestartsTheStreamFromAFullUpdate() = runTest(dispatcher) {
        val vm = model().apply { selectTab(DetailsTab.PEERS) }
        details.peerResponses += decoded<TorrentPeers>("torrentPeers")
        vm.retry(); advanceUntilIdle()
        details.failReads = ApiError.NotFound
        vm.retry(); advanceUntilIdle()
        assertEquals(ApiError.NotFound, vm.ui.tabError)
        details.failReads = null
        details.reads.clear()
        vm.retry(); advanceUntilIdle()
        assertEquals(listOf("peers rid=0"), details.reads)
        assertNull(vm.ui.tabError)
    }

    @Test fun peersCountIncompleteEntriesAndBanOnlyAddressablePeersAfterConfirmation() = runTest(dispatcher) {
        details.peerResponses += decoded<TorrentPeers>("torrentPeers-mixed")
        val vm = model().apply { selectTab(DetailsTab.PEERS); retry() }
        advanceUntilIdle()
        val rows = vm.ui.peers!!
        assertEquals(1, vm.ui.incompletePeers)
        assertEquals(listOf("Synthetic B", "Synthetic A", "Synthetic I2P"), rows.map { it.peer.client })
        assertEquals(listOf("[2001:db8::20]:51413", "192.0.2.10:6881", null), rows.map { it.banAddress })
        vm.requestBan(rows[2])
        assertNull(vm.ui.dialog)
        vm.requestBan(rows[0])
        advanceUntilIdle()
        assertEquals(emptyList<String>(), details.writes)
        vm.confirmBan(); advanceUntilIdle()
        assertEquals(listOf("ban [[2001:db8::20]:51413]"), details.writes)
        assertEquals(DetailsMessage.Sent(DetailAction.BAN_PEER, false), vm.ui.message)
    }

    @Test fun generalActionsMapToTheirEndpointsAndConfirmDestructiveOnes() = runTest(dispatcher) {
        val vm = model()
        vm.start(); vm.stop(); vm.toggleForceStart(); vm.reannounce()
        vm.requestRecheck()
        advanceUntilIdle()
        assertEquals(listOf("start [$a]", "stop [$a]", "force [$a] true"), torrents.calls)
        assertEquals(DetailsDialog.Recheck, vm.ui.dialog)
        vm.confirmRecheck(); advanceUntilIdle()
        assertEquals("recheck [$a]", torrents.calls.last())
        assertEquals(listOf("reannounce []"), details.writes)

        vm.requestDelete()
        assertEquals(DetailsDialog.Delete(deleteFiles = false), vm.ui.dialog)
        vm.setDeleteFiles(true); vm.dismissDialog(); vm.requestDelete()
        assertEquals(DetailsDialog.Delete(deleteFiles = false), vm.ui.dialog)
        vm.confirmDelete(); advanceUntilIdle()
        assertEquals("delete [$a] deleteFiles=false", torrents.calls.last())
        assertTrue(vm.ui.closed)
    }

    @Test fun limitShareLocationAndRenameDialogsValidateBeforeSending() = runTest(dispatcher) {
        val vm = model()
        vm.requestDownloadLimit()
        assertEquals(DetailsDialog.Limit(upload = false, bytesPerSecond = -1), vm.ui.dialog)
        vm.confirmLimit("-5")
        assertEquals(true, (vm.ui.dialog as DetailsDialog.Limit).invalid)
        vm.confirmLimit("512")
        vm.requestUploadLimit(); vm.confirmLimit(" ")

        vm.requestShareLimits()
        vm.confirmShareLimits(ShareMode.CUSTOM)
        assertEquals(true, (vm.ui.dialog as DetailsDialog.Share).invalid)
        vm.confirmShareLimits(ShareMode.CUSTOM, ratio = "1.5", inactiveMinutes = "30")
        vm.requestShareLimits(); vm.confirmShareLimits(ShareMode.GLOBAL)
        vm.requestShareLimits(); vm.confirmShareLimits(ShareMode.UNLIMITED)

        vm.requestLocation()
        vm.confirmLocation("/sdcard/Download", "")
        assertEquals(true, (vm.ui.dialog as DetailsDialog.Location).invalid)
        vm.confirmLocation(roots[0], "../up")
        vm.confirmLocation(roots[0], "Linux")

        vm.requestRename(); vm.confirmRename("bad\nname")
        assertEquals(true, (vm.ui.dialog as DetailsDialog.Rename).invalid)
        vm.confirmRename(" Renamed ")
        advanceUntilIdle()
        assertEquals(listOf("dlLimit 524288", "upLimit 0", "share ShareLimits(ratio=1.5, seedingMinutes=-1, inactiveMinutes=30)",
            "share ${ShareLimits.Global}", "share ${ShareLimits.Unlimited}", "location ${roots[0]}/Linux", "rename Renamed"),
            details.writes)
        assertNull(customShareLimits("abc", "", ""))
        assertNull(customShareLimits("", "-1", ""))
        assertNull(parseLimitKiB("9999999999"))
    }

    @Test fun exportWritesOnlyLiveMetadataAndReportsWriteFailures() = runTest(dispatcher) {
        val vm = model()
        assertTrue(vm.canExport)
        val written = mutableListOf<ByteArray>()
        vm.export { written += it }; advanceUntilIdle()
        assertArrayEquals(byteArrayOf(1, 2, 3), written.single())
        assertEquals(DetailsMessage.Sent(DetailAction.EXPORT, false), vm.ui.message)
        vm.export { throw java.io.IOException("disk full") }; advanceUntilIdle()
        assertEquals(DetailsMessage.WriteFailed, vm.ui.message)
    }

    @Test fun fixtureDataIsLabelledAndNeverExportsAFile() = runTest(dispatcher) {
        val vm = model(fixture = true)
        assertTrue(vm.ui.fixture)
        assertFalse(vm.canExport)
        vm.export { fail("fixture export must not write") }
        vm.recordFixtureExport()
        advanceUntilIdle()
        assertEquals(DetailsMessage.Sent(DetailAction.EXPORT, true), vm.ui.message)
        assertFalse("export" in details.reads)
        vm.stop(); advanceUntilIdle()
        assertEquals(DetailsMessage.Sent(DetailAction.STOP, true), vm.ui.message)
    }

    @Test fun tabErrorsAreReportedAndAMissingPieceMapDoesNotHideProperties() = runTest(dispatcher) {
        details.failPieces = true
        val vm = model()
        assertNotNull(vm.ui.properties)
        assertNull(vm.ui.pieces)
        assertNull(vm.ui.tabError)
        details.failReads = ApiError.NotFound
        vm.selectTab(DetailsTab.FILES); vm.retry(); advanceUntilIdle()
        assertEquals(ApiError.NotFound, vm.ui.tabError)
        vm.selectTab(DetailsTab.TRACKERS)
        assertNull(vm.ui.tabError)
    }

    @Test fun removedTorrentBlocksActionsEvenWhenTheSameHashReturns() = runTest(dispatcher) {
        val vm = model(removeA, readdA)
        vm.requestDelete()
        vm.retry(); advanceUntilIdle()
        assertTrue(vm.ui.removed)
        assertNull(vm.ui.dialog)
        assertEquals("Alpha", vm.ui.torrent?.name)
        vm.retry(); advanceUntilIdle()
        assertTrue(vm.ui.removed)
        details.reads.clear()
        vm.start(); vm.requestRecheck(); vm.reannounce(); vm.retry()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), torrents.calls)
        assertEquals(emptyList<String>(), details.writes)
        assertEquals(emptyList<String>(), details.reads)
        assertNull(vm.ui.dialog)
    }

    @Test fun confirmationOpenedBeforeRemovalCannotReachAReAddedTorrent() = runTest(dispatcher) {
        val source = ScriptedSource(listFull, removeA, readdA)
        val sync = SyncRepository(source)
        val vm = TorrentDetailsViewModel(SavedStateHandle(), a, sync, torrents, details, roots)
        vm.retry(); advanceUntilIdle()
        vm.requestRecheck()
        sync.refresh(); sync.refresh()  // removed and re-added before the collector observes either
        vm.confirmRecheck(); advanceUntilIdle()
        assertEquals(emptyList<String>(), torrents.calls)
    }

    @Test fun awaitAnyTorrentReturnsTheFirstIdOnceItIsInTheSnapshot() = runTest(dispatcher) {
        val added = """{"rid":2,"torrents":{"${hash('f')}":${row("Foxtrot")}}}"""
        val source = ScriptedSource("""{"rid":1,"full_update":true,"torrents":{}}""", """{"rid":1}""", added)
        val sync = SyncRepository(source)
        assertEquals(hash('f'), sync.awaitAnyTorrent(listOf(hash('9'), hash('f'))))
        assertEquals(listOf(0, 1, 1), source.requestedRids)
        assertNull(SyncRepository(ScriptedSource()).awaitAnyTorrent(listOf(hash('f')), attempts = 3))
        val untouched = ScriptedSource()
        assertNull(SyncRepository(untouched).awaitAnyTorrent(emptyList()))
        assertEquals(emptyList<Int>(), untouched.requestedRids)
    }
}
