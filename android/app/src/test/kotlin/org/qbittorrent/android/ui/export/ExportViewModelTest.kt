// SPDX-License-Identifier: GPL-3.0-or-later
@file:OptIn(ExperimentalCoroutinesApi::class)

package org.qbittorrent.android.ui.export

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.model.TorrentFile
import org.qbittorrent.android.data.export.ChosenFolder
import org.qbittorrent.android.data.export.ConflictPolicy
import org.qbittorrent.android.data.export.ExportFailure
import org.qbittorrent.android.data.export.ExportFolders
import org.qbittorrent.android.data.export.ExportJobs
import org.qbittorrent.android.data.export.ExportPhase
import org.qbittorrent.android.data.export.ExportProgress
import org.qbittorrent.android.data.export.ExportRecovery
import org.qbittorrent.android.data.export.ExportState
import org.qbittorrent.android.data.export.FakeCatalog
import org.qbittorrent.android.data.export.Pattern

private class FakeJobs : ExportJobs {
    val flow = MutableStateFlow<ExportState>(ExportState.Idle)
    val started = mutableListOf<Triple<String, String, ConflictPolicy>>()
    val cancelled = mutableListOf<String>()
    override fun state(hash: String) = flow
    override fun start(hash: String, tree: String, policy: ConflictPolicy) { started += Triple(hash, tree, policy) }
    override fun cancel(hash: String) { cancelled += hash }
}

private class FakeFolders(var current: ChosenFolder?) : ExportFolders {
    var grantable = true
    override fun remembered() = current
    override fun choose(tree: String) =
        if (grantable) ChosenFolder(tree, "Picked", canOpen = true).also { current = it } else null
}

class ExportViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val catalog = FakeCatalog("/data/app/downloads", mapOf("Set/a.bin" to Pattern(1, 10), "Set/b.bin" to Pattern(2, 20)))
    private val documents = ChosenFolder("content://tree/documents", "Documents", canOpen = true)
    private val jobs = FakeJobs()
    private val folders = FakeFolders(documents)

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun model(hash: String = catalog.hash) = ExportViewModel(hash, catalog, jobs, folders, io = dispatcher)

    private fun file(index: Int, size: Long, progress: Double, priority: Int) =
        TorrentFile(index, "Set/$index.bin", size, progress, priority, 1.0, listOf(0, 0))

    @Test fun loadTorrentCountsOnlyWantedFilesWhenComplete() = runTest(dispatcher) {
        catalog.files = listOf(file(0, 10, 1.0, 1), file(1, 99, 0.0, 0), file(2, 20, 1.0, 7))
        assertEquals(TorrentLoad.Ready("synthetic", 30, 2), loadTorrent(catalog, catalog.hash))
    }

    @Test fun loadTorrentExplainsWhyExportIsUnavailable() = runTest(dispatcher) {
        catalog.hasMetadata = false
        assertEquals(NotReadyReason.NO_METADATA, (loadTorrent(catalog, catalog.hash) as TorrentLoad.NotReady).reason)
        catalog.hasMetadata = true
        catalog.progress = 0.5
        assertEquals(TorrentLoad.NotReady("synthetic", NotReadyReason.DOWNLOADING, 0.5), loadTorrent(catalog, catalog.hash))
        catalog.progress = 1.0
        catalog.files = listOf(file(0, 10, 1.0, 1), file(1, 10, 0.4, 1))
        assertEquals(NotReadyReason.DOWNLOADING, (loadTorrent(catalog, catalog.hash) as TorrentLoad.NotReady).reason)
        catalog.files = listOf(file(0, 10, 1.0, 0))
        assertEquals(NotReadyReason.NO_WANTED_FILES, (loadTorrent(catalog, catalog.hash) as TorrentLoad.NotReady).reason)
    }

    @Test fun loadTorrentMapsApiErrors() = runTest(dispatcher) {
        assertEquals(TorrentLoad.NotFound, loadTorrent(catalog, "f".repeat(40)))
        catalog.error = ApiError.Io
        assertEquals(TorrentLoad.Failed, loadTorrent(catalog, catalog.hash))
        catalog.error = ApiError.Unauthorized
        assertEquals(TorrentLoad.Failed, loadTorrent(catalog, catalog.hash))
    }

    @Test fun recoveryClassesMapToActions() {
        assertEquals(RecoveryActions(retry = false, chooseDestination = false), ExportRecovery.NONE.actions())
        assertEquals(RecoveryActions(retry = true, chooseDestination = false), ExportRecovery.RETRY.actions())
        assertEquals(RecoveryActions(retry = false, chooseDestination = true), ExportRecovery.CHOOSE_DESTINATION.actions())
        assertEquals(RecoveryActions(retry = true, chooseDestination = true), ExportRecovery.RETRY_OR_CHOOSE_DESTINATION.actions())
        assertEquals(ExportFailure.entries.size, ExportFailure.entries.map { it.message() }.toSet().size)
    }

    @Test fun primaryActionFollowsTorrentDestinationAndJob() {
        val ready = ExportUiState(torrent = TorrentLoad.Ready("t", 1, 1), destination = documents)
        assertEquals(PrimaryAction.EXPORT, ready.primary)
        assertEquals(PrimaryAction.CHOOSE_FOLDER, ready.copy(destination = null).primary)
        assertEquals(PrimaryAction.NONE, ready.copy(torrent = TorrentLoad.NotReady("t", NotReadyReason.DOWNLOADING, 0.5)).primary)
        assertEquals(PrimaryAction.NONE, ready.copy(job = ExportState.Queued).primary)
        assertEquals(PrimaryAction.NONE, ready.copy(job = ExportState.Running(ExportProgress(ExportPhase.COPYING))).primary)
        assertEquals(PrimaryAction.EXPORT_AGAIN, ready.copy(job = ExportState.Succeeded(2, 0, 30)).primary)
        assertEquals(PrimaryAction.EXPORT, ready.copy(job = ExportState.Failed(ExportFailure.IO)).primary)
        assertEquals(PrimaryAction.EXPORT, ready.copy(job = ExportState.Cancelled).primary)
    }

    @Test fun loadsTorrentAndRememberedDestination() = runTest(dispatcher) {
        val vm = model()
        assertEquals(TorrentLoad.Loading, vm.state.value.torrent)
        advanceUntilIdle()
        assertEquals(TorrentLoad.Ready("synthetic", 30, 2), vm.state.value.torrent)
        assertEquals(documents, vm.state.value.destination)
        assertEquals(PrimaryAction.EXPORT, vm.state.value.primary)
    }

    @Test fun reloadPicksUpCompletion() = runTest(dispatcher) {
        catalog.progress = 0.2
        val vm = model()
        advanceUntilIdle()
        assertTrue(vm.state.value.torrent is TorrentLoad.NotReady)
        catalog.progress = 1.0
        vm.reload()
        advanceUntilIdle()
        assertTrue(vm.state.value.torrent is TorrentLoad.Ready)
    }

    @Test fun pickerResultUpdatesDestinationOrShowsHint() = runTest(dispatcher) {
        folders.current = null
        val vm = model()
        advanceUntilIdle()
        assertEquals(PrimaryAction.CHOOSE_FOLDER, vm.state.value.primary)

        vm.onFolderPicked(null)
        assertTrue(vm.state.value.pickerHint)

        folders.grantable = false
        vm.onFolderPicked("content://tree/refused")
        advanceUntilIdle()
        assertTrue(vm.state.value.pickerHint)
        assertNull(vm.state.value.destination)

        folders.grantable = true
        vm.onOpenFolderFailed()
        vm.onFolderPicked("content://tree/sub")
        advanceUntilIdle()
        assertEquals("content://tree/sub", vm.state.value.destination?.tree)
        assertFalse(vm.state.value.pickerHint)
        assertFalse(vm.state.value.openFolderFailed)
    }

    @Test fun replaceNeedsConfirmation() = runTest(dispatcher) {
        val vm = model()
        advanceUntilIdle()
        vm.selectPolicy(ConflictPolicy.REPLACE)
        assertTrue(vm.state.value.confirmReplace)
        assertEquals(ConflictPolicy.KEEP_BOTH, vm.state.value.policy)
        vm.dismissReplace()
        assertFalse(vm.state.value.confirmReplace)
        assertEquals(ConflictPolicy.KEEP_BOTH, vm.state.value.policy)

        vm.selectPolicy(ConflictPolicy.REPLACE)
        vm.confirmReplace()
        assertEquals(ConflictPolicy.REPLACE, vm.state.value.policy)
        assertFalse(vm.state.value.confirmReplace)

        vm.selectPolicy(ConflictPolicy.SKIP)
        assertEquals(ConflictPolicy.SKIP, vm.state.value.policy)
        assertFalse(vm.state.value.confirmReplace)
    }

    @Test fun exportStartsWithDestinationAndPolicyOnlyWhenAllowed() = runTest(dispatcher) {
        catalog.progress = 0.5
        val vm = model()
        advanceUntilIdle()
        vm.export()
        assertTrue(jobs.started.isEmpty())

        catalog.progress = 1.0
        vm.reload()
        advanceUntilIdle()
        vm.selectPolicy(ConflictPolicy.SKIP)
        vm.export()
        assertEquals(listOf(Triple(catalog.hash, documents.tree, ConflictPolicy.SKIP)), jobs.started)

        jobs.flow.value = ExportState.Running(ExportProgress(ExportPhase.COPYING, 0, 2, 5, 10, 5, 30))
        advanceUntilIdle()
        vm.export()
        assertEquals(1, jobs.started.size)
        vm.cancel()
        assertEquals(listOf(catalog.hash), jobs.cancelled)
    }

    @Test fun failedJobRefreshesDestinationAfterRevocation() = runTest(dispatcher) {
        val vm = model()
        advanceUntilIdle()
        folders.current = null
        jobs.flow.value = ExportState.Failed(ExportFailure.PERMISSION_REVOKED)
        advanceUntilIdle()
        assertEquals(ExportState.Failed(ExportFailure.PERMISSION_REVOKED), vm.state.value.job)
        assertNull(vm.state.value.destination)
        assertEquals(PrimaryAction.CHOOSE_FOLDER, vm.state.value.primary)
    }
}
