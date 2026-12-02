// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.data.SyncRepository
import org.qbittorrent.android.data.TorrentRepository
import org.qbittorrent.android.ui.common.formatBytes
import org.qbittorrent.android.ui.common.formatEta
import org.qbittorrent.android.ui.transfers.*

internal class RecordingTorrents : TorrentRepository {
    val calls = mutableListOf<String>()
    var failWith: ApiError? = null
    private fun record(call: String) { failWith?.let { throw it }; calls += call }
    override suspend fun start(hashes: List<String>) = record("start $hashes")
    override suspend fun stop(hashes: List<String>) = record("stop $hashes")
    override suspend fun recheck(hashes: List<String>) = record("recheck $hashes")
    override suspend fun delete(hashes: List<String>, deleteFiles: Boolean) = record("delete $hashes deleteFiles=$deleteFiles")
    override suspend fun setCategory(hashes: List<String>, category: String) = record("category $hashes $category")
    override suspend fun setTags(hashes: List<String>, tags: List<String>) = record("tags $hashes $tags")
    override suspend fun setForceStart(hashes: List<String>, enabled: Boolean) = record("force $hashes $enabled")
    override suspend fun toggleSequential(hashes: List<String>) = record("sequential $hashes")
    override suspend fun startAll() = record("startAll")
    override suspend fun stopAll() = record("stopAll")
    override suspend fun toggleAltSpeedLimits() = record("altSpeed")
}

internal fun hash(c: Char) = c.toString().repeat(40)

/** Five torrents across the filter groups; added_on order differs from name order. */
internal val listFull = """{"rid":1,"full_update":true,"torrents":{
    "${hash('a')}":${row("Alpha", "downloading", 0.4, dlspeed = 300, addedOn = 3, category = "Linux", tags = "iso, fixture")},
    "${hash('b')}":${row("bravo", "uploading", 1.0, dlspeed = 0, addedOn = 5, category = "Linux", tags = "fixture")},
    "${hash('c')}":${row("Charlie", "stoppedDL", 0.1, dlspeed = 0, addedOn = 1, category = "Media", forceStart = true)},
    "${hash('d')}":${row("Delta", "error", 0.6, dlspeed = 0, addedOn = 4)},
    "${hash('e')}":${row("Echo", "stoppedUP", 1.0, dlspeed = 0, addedOn = 2, category = "Media", tags = "fixture")}},
    "categories":{"Linux":{},"Media":{}},"tags":["fixture","iso"],
    "server_state":{"dl_info_speed":300,"up_info_speed":7,"use_alt_speed_limits":true}}"""

@OptIn(ExperimentalCoroutinesApi::class)
class TransferListViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val torrents = RecordingTorrents()
    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.model(vararg responses: Any, fixture: Boolean = false): TransferListViewModel {
        val viewModel = TransferListViewModel(SyncRepository(ScriptedSource(listFull, *responses), fixture), torrents)
        viewModel.retry()
        advanceUntilIdle()
        return viewModel
    }
    private fun TestScope.modelWithSync(vararg responses: Any): Pair<TransferListViewModel, SyncRepository> {
        val sync = SyncRepository(ScriptedSource(listFull, *responses))
        val viewModel = TransferListViewModel(sync, torrents)
        viewModel.retry()
        advanceUntilIdle()
        return viewModel to sync
    }
    private val removeA = """{"rid":2,"torrents_removed":["${hash('a')}"]}"""
    private val readdA = """{"rid":3,"torrents":{"${hash('a')}":${row("Alpha", "downloading", 0.4, addedOn = 6)}}}"""
    private fun TransferListViewModel.names() = state.value.rows.map { it.torrent.name }

    @Test fun defaultSortIsNewestFirstAndSortKeysToggleDirection() = runTest(dispatcher) {
        val vm = model()
        assertEquals(listOf("bravo", "Delta", "Alpha", "Echo", "Charlie"), vm.names())
        assertEquals(true, vm.state.value.server.altSpeedLimits)
        vm.setSort(SortKey.NAME); advanceUntilIdle()
        assertEquals(listOf("Alpha", "bravo", "Charlie", "Delta", "Echo"), vm.names())
        vm.setSort(SortKey.NAME); advanceUntilIdle()
        assertEquals(listOf("Echo", "Delta", "Charlie", "bravo", "Alpha"), vm.names())
        vm.setSort(SortKey.PROGRESS); advanceUntilIdle()
        assertEquals(listOf("bravo", "Echo", "Delta", "Alpha", "Charlie"), vm.names())
        vm.setSort(SortKey.DOWNLOAD_SPEED); advanceUntilIdle()
        assertEquals("Alpha", vm.names().first())
        vm.setSort(SortKey.STATE); vm.setSort(SortKey.STATE); advanceUntilIdle()
        assertEquals(listOf("Alpha", "bravo", "Charlie", "Echo", "Delta"), vm.names())
    }

    @Test fun statusCategoryTagAndSearchFiltersCombine() = runTest(dispatcher) {
        val vm = model()
        fun filtered(filter: StatusFilter): Set<String> { vm.setFilter(filter); advanceUntilIdle(); return vm.names().toSet() }
        assertEquals(setOf("Alpha", "Charlie"), filtered(StatusFilter.DOWNLOADING))
        assertEquals(setOf("bravo"), filtered(StatusFilter.SEEDING))
        assertEquals(setOf("bravo", "Echo"), filtered(StatusFilter.COMPLETED))
        assertEquals(setOf("Charlie", "Echo"), filtered(StatusFilter.PAUSED))
        assertEquals(setOf("Delta"), filtered(StatusFilter.ERRORED))
        assertEquals(5, filtered(StatusFilter.ALL).size)
        vm.setCategory("Media"); advanceUntilIdle()
        assertEquals(setOf("Charlie", "Echo"), vm.names().toSet())
        vm.setCategory(null); vm.setTag("fixture"); advanceUntilIdle()
        assertEquals(setOf("Alpha", "bravo", "Echo"), vm.names().toSet())
        vm.setQuery("  BRA "); advanceUntilIdle()
        assertEquals(listOf("bravo"), vm.names())
        assertEquals(listOf("Linux", "Media"), vm.state.value.categories)
        assertEquals(5, vm.state.value.totalCount)
    }

    @Test fun filterCountsMatchEachFilterUnderOtherControls() = runTest(dispatcher) {
        val vm = model()
        fun counts() = vm.state.value.filterCounts
        assertEquals(mapOf(StatusFilter.ALL to 5, StatusFilter.DOWNLOADING to 2, StatusFilter.SEEDING to 1,
            StatusFilter.COMPLETED to 2, StatusFilter.PAUSED to 2, StatusFilter.ERRORED to 1), counts())
        // The chosen status filter narrows the list but not the counts offered by the other chips.
        vm.setFilter(StatusFilter.ERRORED); advanceUntilIdle()
        assertEquals(1, vm.names().size)
        assertEquals(2, counts()[StatusFilter.DOWNLOADING])
        vm.setCategory("Media"); advanceUntilIdle()
        assertEquals(mapOf(StatusFilter.ALL to 2, StatusFilter.DOWNLOADING to 1, StatusFilter.SEEDING to 0,
            StatusFilter.COMPLETED to 1, StatusFilter.PAUSED to 2, StatusFilter.ERRORED to 0), counts())
        vm.setCategory(null); vm.setTag("fixture"); vm.setQuery("ech"); advanceUntilIdle()
        assertEquals(1, counts()[StatusFilter.ALL])
        assertEquals(1, counts()[StatusFilter.PAUSED])
        assertEquals(0, counts()[StatusFilter.DOWNLOADING])
    }

    @Test fun selectionDrivesBulkActionsAndPrunesRemovedTorrents() = runTest(dispatcher) {
        val vm = model("""{"rid":2,"torrents_removed":["${hash('b')}"]}""")
        vm.longPress(hash('a')); vm.toggleSelection(hash('b')); advanceUntilIdle()
        assertEquals(setOf(hash('a'), hash('b')), vm.state.value.selection)
        vm.retry(); advanceUntilIdle()
        assertEquals(setOf(hash('a')), vm.state.value.selection)
        vm.toggleSelection(hash('c')); vm.stop(); advanceUntilIdle()
        assertEquals(listOf("stop [${hash('a')}, ${hash('c')}]"), torrents.calls)
        assertTrue(vm.state.value.selection.isEmpty())
        vm.setFilter(StatusFilter.PAUSED); vm.longPress(hash('c')); vm.selectAllVisible(); advanceUntilIdle()
        assertEquals(setOf(hash('c'), hash('e')), vm.state.value.selection)
        vm.toggleSelection(hash('c')); vm.toggleSelection(hash('e')); advanceUntilIdle()
        assertFalse(vm.state.value.selecting)
    }

    @Test fun reAddedTorrentIsNotReselectedForBulkActions() = runTest(dispatcher) {
        val (vm, sync) = modelWithSync(removeA, readdA)
        vm.longPress(hash('a')); vm.toggleSelection(hash('c')); advanceUntilIdle()
        sync.refresh(); advanceUntilIdle()
        assertEquals(setOf(hash('c')), vm.state.value.selection)
        sync.refresh(); advanceUntilIdle()
        assertTrue(hash('a') in vm.state.value.rows.map { it.hash })
        assertEquals(setOf(hash('c')), vm.state.value.selection)  // Unaffected selection is kept.
        vm.stop(); vm.requestDelete(); advanceUntilIdle()
        assertEquals(listOf(hash('c')), vm.state.value.dialog?.hashes)
        vm.confirmDialog(); advanceUntilIdle()
        assertEquals(listOf("stop [${hash('c')}]", "delete [${hash('c')}] deleteFiles=false"), torrents.calls)
        vm.longPress(hash('a')); vm.stop(); advanceUntilIdle()  // Fresh selection works.
        assertEquals("stop [${hash('a')}]", torrents.calls.last())
    }

    @Test fun selectionIsNotResurrectedWhenRemovalAndReturnArriveBeforePruning() = runTest(dispatcher) {
        val (vm, sync) = modelWithSync(removeA, readdA)
        vm.longPress(hash('a')); advanceUntilIdle()
        sync.refresh(); sync.refresh()  // Both polls land before the ViewModel's collector runs.
        vm.stop(); vm.requestRecheck()
        assertNull(vm.state.value.dialog)
        advanceUntilIdle()
        assertTrue(torrents.calls.isEmpty())
    }

    @Test fun confirmationOpenedBeforeRemovalCannotDeleteReAddedTorrent() = runTest(dispatcher) {
        val (vm, sync) = modelWithSync(removeA, readdA)
        vm.requestDelete(listOf(hash('a'))); vm.setDeleteFiles(true); advanceUntilIdle()
        sync.refresh(); advanceUntilIdle()
        assertNull(vm.state.value.dialog)  // Its only target vanished, so the sheet closes.
        sync.refresh(); advanceUntilIdle()
        assertNull(vm.state.value.dialog)
        vm.confirmDialog(); advanceUntilIdle()
        assertTrue(torrents.calls.isEmpty())
        vm.requestDelete(listOf(hash('a'))); advanceUntilIdle()  // Fresh confirmation, files kept by default.
        vm.confirmDialog(); advanceUntilIdle()
        assertEquals(listOf("delete [${hash('a')}] deleteFiles=false"), torrents.calls)
    }

    @Test fun staleConfirmationSkipsReAddedTorrentButKeepsOtherTargets() = runTest(dispatcher) {
        val (vm, sync) = modelWithSync(removeA, readdA)
        vm.longPress(hash('a')); vm.longPress(hash('c')); vm.requestDelete(); vm.setDeleteFiles(true); advanceUntilIdle()
        sync.refresh(); sync.refresh()  // Removal and return both precede pruning and confirmation.
        vm.confirmDialog(); advanceUntilIdle()
        assertEquals(listOf("delete [${hash('c')}] deleteFiles=true"), torrents.calls)
        assertTrue(hash('a') in vm.state.value.rows.map { it.hash })
    }

    @Test fun deleteDefaultsToKeepingFilesEveryTime() = runTest(dispatcher) {
        val vm = model()
        vm.requestDelete(listOf(hash('a'))); advanceUntilIdle()
        (vm.state.value.dialog as PendingDialog.Delete).let { assertEquals(listOf(hash('a')), it.hashes); assertFalse(it.deleteFiles) }
        vm.confirmDialog(); advanceUntilIdle()
        vm.requestDelete(listOf(hash('c'))); vm.setDeleteFiles(true); vm.confirmDialog(); advanceUntilIdle()
        vm.requestDelete(listOf(hash('d'))); advanceUntilIdle()
        assertEquals(false, (vm.state.value.dialog as PendingDialog.Delete).deleteFiles)
        vm.dismissDialog(); advanceUntilIdle()
        assertNull(vm.state.value.dialog)
        assertEquals(listOf("delete [${hash('a')}] deleteFiles=false", "delete [${hash('c')}] deleteFiles=true"), torrents.calls)
    }

    @Test fun rowAndGlobalActionsMapToRepository() = runTest(dispatcher) {
        val vm = model()
        val one = listOf(hash('a'))
        vm.start(one); vm.requestRecheck(one); vm.confirmDialog()
        vm.requestCategory(one); vm.confirmDialog(category = "Media")
        vm.requestTags(one); advanceUntilIdle()
        (vm.state.value.dialog as PendingDialog.Tags).let { assertEquals(one, it.hashes); assertEquals(setOf("iso", "fixture"), it.current) }
        vm.confirmDialog(tags = setOf("iso"))
        vm.setForceStart(one); vm.setForceStart(listOf(hash('c'))); vm.toggleSequential(one)
        vm.startAll(); vm.stopAll(); vm.toggleAltSpeed()
        advanceUntilIdle()
        assertEquals(listOf("start $one", "recheck $one", "category $one Media", "tags $one [iso]",
            "force $one true", "force [${hash('c')}] false", "sequential $one", "startAll", "stopAll", "altSpeed"), torrents.calls)
        assertEquals(TransferMessage.Sent(TorrentAction.ALT_SPEED, 5, fixture = false), vm.state.value.message)
    }

    @Test fun failedActionAndFixtureAcknowledgementAreReported() = runTest(dispatcher) {
        val fixtureVm = model(fixture = true)
        fixtureVm.stop(listOf(hash('a'))); advanceUntilIdle()
        assertEquals(TransferMessage.Sent(TorrentAction.STOP, 1, fixture = true), fixtureVm.state.value.message)
        assertTrue(fixtureVm.state.value.fixture)
        torrents.failWith = ApiError.Conflict
        fixtureVm.start(listOf("f".repeat(40)))  // unknown hash: no-op, no request
        fixtureVm.start(listOf(hash('a'))); advanceUntilIdle()
        assertEquals(TransferMessage.Failed(TorrentAction.START, ApiError.Conflict), fixtureVm.state.value.message)
        fixtureVm.dismissMessage(); advanceUntilIdle()
        assertNull(fixtureVm.state.value.message)
    }

    @Test fun pollingRunsOnlyWhileStarted() = runTest(dispatcher) {
        val source = ScriptedSource(listFull)
        val vm = TransferListViewModel(SyncRepository(source), torrents)
        vm.startSync(); vm.startSync()
        advanceTimeBy(3_100)
        assertEquals(listOf(0, 1, 1), source.requestedRids)
        vm.stopSync()
        advanceTimeBy(10_000)
        assertEquals(3, source.requestedRids.size)
        assertEquals(5, vm.state.value.totalCount)
    }

    @Test fun unitsUseBinaryPrefixesAndEtaSentinel() {
        assertEquals("1.50 MiB", formatBytes(1_572_864))
        assertEquals("1023 B", formatBytes(1023))
        assertEquals("∞", formatEta(8_640_000))
        assertEquals("1h 30m", formatEta(5_400))
    }
}
