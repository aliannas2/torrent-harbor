// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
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
import org.qbittorrent.android.data.SharePolicy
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
    /** The next read or write suspends (cancellably, like the real client) until its gate completes. */
    var holdRead: CompletableDeferred<Unit>? = null
    var holdWrite: CompletableDeferred<Unit>? = null

    // The outcome is fixed when the request is sent; a held response arrives later.
    private suspend fun <T> read(call: String, value: () -> T): T {
        reads += call
        val failure = failReads
        val result = if (failure == null) value() else null
        holdRead?.also { holdRead = null }?.await()
        failure?.let { throw it }
        @Suppress("UNCHECKED_CAST") return result as T
    }
    private suspend fun write(call: String) {
        holdWrite?.also { holdWrite = null }?.await()
        failWrites?.let { throw it }; writes += call
    }
    override suspend fun properties(hash: String) = read("properties") { properties }
    override suspend fun pieceStates(hash: String) = read("pieceStates") { if (failPieces) throw ApiError.Conflict; pieces }
    override suspend fun files(hash: String) = read("files") { files }
    override suspend fun trackers(hash: String) = read("trackers") { trackers }
    override suspend fun peers(hash: String, rid: Int) = read("peers rid=$rid") { peerResponses.removeFirstOrNull() ?: TorrentPeers(rid = rid) }
    override suspend fun export(hash: String) = read("export") { exported }
    override suspend fun reannounce(hash: String, urls: List<String>) = write("reannounce $urls")
    override suspend fun setDownloadLimit(hash: String, bytesPerSecond: Long) = write("dlLimit $bytesPerSecond")
    override suspend fun setUploadLimit(hash: String, bytesPerSecond: Long) = write("upLimit $bytesPerSecond")
    override suspend fun setShareLimits(hash: String, limits: ShareLimits, policy: SharePolicy) =
        write("share ratioLimit=${limits.ratio} seedingTimeLimit=${limits.seedingMinutes} " +
            "inactiveSeedingTimeLimit=${limits.inactiveMinutes} shareLimitAction=${policy.action} shareLimitsMode=${policy.mode}")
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
        reload(vm)
        return vm
    }
    /** One tick for the visible tab without the poll loop; retry() only wakes a started loop. */
    private fun TestScope.reload(vm: TorrentDetailsViewModel) { launch { vm.refresh() }; advanceUntilIdle() }
    private val TorrentDetailsViewModel.ui get() = state.value

    @Test fun folderIsAvailableBeforeMetadataDuringDownloadAndAfterCompletion() = runTest(dispatcher) {
        val source = ScriptedSource(
            """{"rid":1,"full_update":true,"torrents":{"$a":${row("Fixture", "metaDL", 0.0)
                .replace("\"has_metadata\":true", "\"has_metadata\":false")}}}""",
            """{"rid":2,"torrents":{"$a":{"state":"downloading","has_metadata":true,"progress":0.4,
                "content_path":"/fixture/Season/film.mp4","root_path":"/fixture/Season"}}}""",
            """{"rid":3,"torrents":{"$a":{"state":"stoppedUP","progress":1.0}}}""",
            removeA,
        )
        val vm = model(source = source)
        assertEquals("/fixture", vm.ui.openFolderPath)
        assertNull(vm.ui.openSingleFilePath)
        reload(vm)
        assertEquals("/fixture/Season", vm.ui.openFolderPath)
        assertNull(vm.ui.openSingleFilePath)
        reload(vm)
        assertEquals("/fixture/Season/film.mp4", vm.ui.openSingleFilePath)
        reload(vm)
        assertNull(vm.ui.openFolderPath)
        assertNull(vm.ui.openSingleFilePath)
    }

    @Test fun completedIndividualFileCanOpenInAnIncompleteMultifileTorrent() = runTest(dispatcher) {
        val source = ScriptedSource(
            """{"rid":1,"full_update":true,"torrents":{"$a":${row("Fixture")}}}""",
            """{"rid":2,"torrents":{"$a":{"content_path":"/fixture/incomplete/Season",
                "root_path":"/fixture/incomplete/Season","download_path":"/fixture/incomplete"}}}""",
            """{"rid":3,"torrents":{"$a":{"progress":1.0,"state":"uploading"}}}""",
        )
        details.files = listOf(
            TorrentFile(0, "Season/film.mp4", 25, 1.0, 1, 1.0, listOf(0, 0)),
            TorrentFile(1, "Season/notes.txt", 25, 0.3, 1, 1.0, listOf(0, 0)),
        )
        val vm = model(source = source)
        vm.selectTab(DetailsTab.FILES)
        reload(vm)
        val (folder, film, notes) = requireNotNull(vm.ui.files)
        assertEquals("/fixture/incomplete/Season", vm.ui.openFolderPath)
        assertEquals("/fixture/incomplete/Season/film.mp4", vm.ui.openFilePath(film))
        assertNull(vm.ui.openFilePath(folder))
        assertNull(vm.ui.openFilePath(notes))
        reload(vm)
        assertNull(vm.ui.openSingleFilePath)
    }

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
        vm.selectTab(DetailsTab.FILES); reload(vm)
        assertEquals(listOf("UI-1 owned fixture"), vm.ui.files?.map { it.name })
        vm.selectTab(DetailsTab.TRACKERS); reload(vm)
        assertTrue(vm.ui.trackers!!.all { it.sticky })
        vm.selectTab(DetailsTab.PEERS); reload(vm)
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
        val vm = model().apply { selectTab(DetailsTab.FILES) }.also { reload(it) }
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
        val vm = model().apply { selectTab(DetailsTab.FILES) }.also { reload(it) }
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
        val vm = model().apply { selectTab(DetailsTab.FILES) }.also { reload(it) }
        details.failWrites = ApiError.Conflict
        vm.setFilePriority(vm.ui.files!![4], FilePriority.HIGH); advanceUntilIdle()
        assertEquals(DetailsMessage.Failed(DetailAction.FILE_PRIORITY, ApiError.Conflict), vm.ui.message)
    }

    @Test fun trackersTabKeepsStickyRowsReadOnlyAndEditsValidatedEntries() = runTest(dispatcher) {
        val vm = model().apply { selectTab(DetailsTab.TRACKERS) }.also { reload(it) }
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
        val vm = model().apply { selectTab(DetailsTab.TRACKERS) }.also { reload(it) }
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
        reload(vm)
        details.failReads = ApiError.NotFound
        reload(vm)
        assertEquals(ApiError.NotFound, vm.ui.tabError)
        details.failReads = null
        details.reads.clear()
        reload(vm)
        assertEquals(listOf("peers rid=0"), details.reads)
        assertNull(vm.ui.tabError)
    }

    @Test fun peersCountIncompleteEntriesAndBanOnlyAddressablePeersAfterConfirmation() = runTest(dispatcher) {
        details.peerResponses += decoded<TorrentPeers>("torrentPeers-mixed")
        val vm = model().apply { selectTab(DetailsTab.PEERS) }.also { reload(it) }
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

    @Test fun limitLocationAndRenameDialogsValidateBeforeSending() = runTest(dispatcher) {
        val vm = model()
        vm.requestDownloadLimit()
        assertEquals(DetailsDialog.Limit(upload = false, bytesPerSecond = -1), vm.ui.dialog)
        vm.confirmLimit("-5")
        assertEquals(true, (vm.ui.dialog as DetailsDialog.Limit).invalid)
        vm.confirmLimit("512")
        vm.requestUploadLimit(); vm.confirmLimit(" ")

        vm.requestLocation()
        vm.confirmLocation("/sdcard/Download", "")
        assertEquals(true, (vm.ui.dialog as DetailsDialog.Location).invalid)
        vm.confirmLocation(roots[0], "../up")
        vm.confirmLocation(roots[0], "Linux")

        vm.requestRename(); vm.confirmRename("bad\nname")
        assertEquals(true, (vm.ui.dialog as DetailsDialog.Rename).invalid)
        vm.confirmRename(" Renamed ")
        advanceUntilIdle()
        assertEquals(listOf("dlLimit 524288", "upLimit 0", "location ${roots[0]}/Linux", "rename Renamed"), details.writes)
        assertNull(parseLimitKiB("9999999999"))
    }

    /** serialize_torrent.cpp policy keys with non-default values, as maindata reports them. */
    private fun policyRow(action: String?, mode: String?) = row("Alpha", "uploading", 1.0, addedOn = 3).trimEnd('}') +
        ""","ratio_limit":2.5,"seeding_time_limit":600,"inactive_seeding_time_limit":-1""" +
        (action?.let { ""","share_limit_action":"$it"""" } ?: "") + (mode?.let { ""","share_limits_mode":"$it"""" } ?: "") + "}"
    private fun withPolicy(action: String?, mode: String?) =
        """{"rid":1,"full_update":true,"torrents":{"$a":${policyRow(action, mode)}}}"""

    @Test fun shareLimitEditsKeepTheTorrentsLimitReachedPolicy() = runTest(dispatcher) {
        val vm = model(source = ScriptedSource(withPolicy("RemoveWithContent", "MatchAll"),
            """{"rid":2,"torrents":{"$a":{"share_limit_action":"EnableSuperSeeding"}}}"""))
        vm.requestShareLimits()
        val dialog = vm.ui.dialog as DetailsDialog.Share
        assertEquals(ShareLimits(2.5, 600, ShareLimits.NONE), dialog.current)
        assertEquals(SharePolicy("RemoveWithContent", "MatchAll"), dialog.policy)
        vm.confirmShareLimits(ShareMode.CUSTOM)
        assertEquals(true, (vm.ui.dialog as DetailsDialog.Share).invalid)
        vm.confirmShareLimits(ShareMode.CUSTOM, ratio = "1.5", inactiveMinutes = "30")
        advanceUntilIdle()
        // A partial maindata update changes only the action; the merged row keeps the mode.
        reload(vm)
        vm.requestShareLimits(); vm.confirmShareLimits(ShareMode.UNLIMITED)
        vm.requestShareLimits(); vm.confirmShareLimits(ShareMode.GLOBAL)
        advanceUntilIdle()
        assertEquals(listOf(
            "share ratioLimit=1.5 seedingTimeLimit=-1 inactiveSeedingTimeLimit=30 shareLimitAction=RemoveWithContent shareLimitsMode=MatchAll",
            "share ratioLimit=-1.0 seedingTimeLimit=-1 inactiveSeedingTimeLimit=-1 shareLimitAction=EnableSuperSeeding shareLimitsMode=MatchAll",
            "share ratioLimit=-2.0 seedingTimeLimit=-2 inactiveSeedingTimeLimit=-2 shareLimitAction=Default shareLimitsMode=Default"),
            details.writes)
        assertNull(customShareLimits("abc", "", ""))
        assertNull(customShareLimits("", "-1", ""))
    }

    @Test fun missingOrUnknownSharePolicyIsNeverOverwritten() = runTest(dispatcher) {
        for ((action, mode) in listOf(null to "MatchAll", "Stop" to null, "Pause" to "MatchAny")) {
            val vm = model(source = ScriptedSource(withPolicy(action, mode)))
            vm.requestShareLimits()
            assertNull((vm.ui.dialog as DetailsDialog.Share).policy)
            vm.confirmShareLimits(ShareMode.CUSTOM, ratio = "1")
            assertEquals(true, (vm.ui.dialog as DetailsDialog.Share).unknownPolicy)
            vm.confirmShareLimits(ShareMode.UNLIMITED)
            assertTrue(vm.ui.dialog is DetailsDialog.Share)
            vm.dismissDialog()
        }
        advanceUntilIdle()
        assertEquals(emptyList<String>(), details.writes)
        assertNull(SharePolicy.of("Default", "default"))
    }

    @Test fun delayedResponseAfterATabSwitchCannotChangeTheVisibleTab() = runTest(dispatcher) {
        details.peerResponses += decoded<TorrentPeers>("torrentPeers")
        val vm = model().apply { selectTab(DetailsTab.PEERS) }
        details.reads.clear()
        val peersGate = CompletableDeferred<Unit>()
        details.holdRead = peersGate; details.failReads = ApiError.NotFound
        vm.startPolling(); runCurrent()
        vm.retry(); runCurrent()                       // queued on the owner: no second request
        assertEquals(listOf("peers rid=0"), details.reads)
        details.failReads = null
        val trackersGate = CompletableDeferred<Unit>()
        // The stale failure resumes before the tab collector can cancel its job.
        peersGate.complete(Unit)
        vm.selectTab(DetailsTab.TRACKERS)
        details.holdRead = trackersGate
        runCurrent()
        assertEquals(listOf("peers rid=0", "trackers"), details.reads)
        assertNull(vm.ui.tabError)
        trackersGate.complete(Unit); runCurrent()
        assertNotNull(vm.ui.trackers)
        assertNull(vm.ui.tabError)
        // Back on Peers the stream restarts at rid 0 and then follows its own response only.
        details.reads.clear()
        vm.selectTab(DetailsTab.PEERS); runCurrent()
        advanceTimeBy(2_100)
        vm.stopPolling()
        assertEquals(listOf("peers rid=0", "peers rid=1"), details.reads)
        assertEquals(1, vm.ui.peers!!.size)
    }

    @Test fun postActionRefreshWakesTheVisibleTabWithoutAParallelPeersRead() = runTest(dispatcher) {
        details.peerResponses += decoded<TorrentPeers>("torrentPeers")
        val vm = model().apply { selectTab(DetailsTab.PEERS) }
        details.reads.clear()
        val gate = CompletableDeferred<Unit>()
        details.holdRead = gate
        vm.startPolling(); runCurrent()
        vm.reannounce(); vm.retry(); runCurrent()
        assertEquals(listOf("reannounce []"), details.writes)
        assertEquals(listOf("peers rid=0"), details.reads)
        gate.complete(Unit); runCurrent()
        // One immediate tick for both requests, continuing the stream from the applied rid.
        assertEquals(listOf("peers rid=0", "peers rid=1"), details.reads)
        advanceTimeBy(1_900)
        assertEquals(2, details.reads.size)
        vm.stopPolling()
    }

    @Test fun actionCompletingAfterStopDoesNotRestartReads() = runTest(dispatcher) {
        val vm = model()
        vm.startPolling(); runCurrent()
        val readGate = CompletableDeferred<Unit>()
        advanceTimeBy(1_000)
        details.holdRead = readGate; details.failReads = ApiError.NotFound
        advanceTimeBy(1_100)                            // a tick's properties read is in flight
        val writeGate = CompletableDeferred<Unit>()
        details.holdWrite = writeGate
        vm.reannounce(); runCurrent()
        vm.stopPolling()
        details.failReads = null
        details.reads.clear()
        readGate.complete(Unit); writeGate.complete(Unit)
        vm.retry()
        advanceTimeBy(20_000)
        assertEquals(DetailsMessage.Sent(DetailAction.REANNOUNCE, false), vm.ui.message)
        assertEquals(listOf("reannounce []"), details.writes)
        assertEquals(emptyList<String>(), details.reads)
        assertNull(vm.ui.tabError)
        // STARTED again: exactly one tick now, then the normal interval.
        vm.startPolling(); runCurrent()
        assertEquals(listOf("properties", "pieceStates"), details.reads)
        vm.stopPolling()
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
        vm.selectTab(DetailsTab.FILES); reload(vm)
        assertEquals(ApiError.NotFound, vm.ui.tabError)
        vm.selectTab(DetailsTab.TRACKERS)
        assertNull(vm.ui.tabError)
    }

    @Test fun removedTorrentBlocksActionsEvenWhenTheSameHashReturns() = runTest(dispatcher) {
        val vm = model(removeA, readdA)
        vm.requestDelete()
        reload(vm)
        assertTrue(vm.ui.removed)
        assertNull(vm.ui.dialog)
        assertEquals("Alpha", vm.ui.torrent?.name)
        reload(vm)
        assertTrue(vm.ui.removed)
        details.reads.clear()
        vm.start(); vm.requestRecheck(); vm.reannounce(); launch { vm.refresh() }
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
        reload(vm)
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
