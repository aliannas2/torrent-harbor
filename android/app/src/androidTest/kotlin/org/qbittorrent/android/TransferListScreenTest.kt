// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.qbittorrent.android.api.model.MainData
import org.qbittorrent.android.data.MainDataSource
import org.qbittorrent.android.data.SyncRepository
import org.qbittorrent.android.data.TorrentRepository
import org.qbittorrent.android.ui.theme.QbtTheme
import org.qbittorrent.android.ui.transfers.TransferListScreen
import org.qbittorrent.android.ui.transfers.TransferListViewModel

private val a = "a".repeat(40)
private val b = "b".repeat(40)
private val c = "c".repeat(40)

private fun row(name: String, state: String, progress: Double, addedOn: Long, dlspeed: Long = 0) = """
    {"name":"$name","size":1048576,"progress":$progress,"state":"$state","dlspeed":$dlspeed,"upspeed":0,"eta":8640000,
     "num_seeds":1,"num_leechs":2,"num_complete":3,"num_incomplete":4,"category":"","tags":"",
     "added_on":$addedOn,"completion_on":-1,"save_path":"/fixture","magnet_uri":"magnet:?xt=urn:btih:$name",
     "has_metadata":true,"private":false,"ratio":0,"seq_dl":false,"f_l_piece_prio":false,"force_start":false}"""

private val full = """{"rid":1,"full_update":true,"torrents":{
    "$a":${row("Alpha", "downloading", 0.25, addedOn = 2, dlspeed = 2048)},
    "$b":${row("Bravo", "uploading", 1.0, addedOn = 3)},
    "$c":${row("Charlie", "stoppedDL", 0.5, addedOn = 1)}},
    "server_state":{"dl_info_speed":2048,"up_info_speed":1024,"use_alt_speed_limits":false}}"""
private val partial = """{"rid":2,"torrents":{"$a":{"progress":0.75}}}"""
private val removal = """{"rid":3,"torrents_removed":["$b"]}"""

private class Script(vararg responses: String) : MainDataSource {
    private val queue = ArrayDeque(responses.toList())
    private val json = Json { ignoreUnknownKeys = true }
    override suspend fun maindata(rid: Int): MainData =
        queue.removeFirstOrNull()?.let { json.decodeFromString(MainData.serializer(), it) } ?: MainData(rid = rid)
}

private class Recorder : TorrentRepository {
    val calls = mutableListOf<String>()
    override suspend fun start(hashes: List<String>) { calls += "start $hashes" }
    override suspend fun stop(hashes: List<String>) { calls += "stop $hashes" }
    override suspend fun recheck(hashes: List<String>) { calls += "recheck $hashes" }
    override suspend fun delete(hashes: List<String>, deleteFiles: Boolean) { calls += "delete $hashes $deleteFiles" }
    override suspend fun setCategory(hashes: List<String>, category: String) { calls += "category $hashes" }
    override suspend fun setTags(hashes: List<String>, tags: List<String>) { calls += "tags $hashes" }
    override suspend fun setForceStart(hashes: List<String>, enabled: Boolean) { calls += "force $hashes" }
    override suspend fun toggleSequential(hashes: List<String>) { calls += "sequential $hashes" }
    override suspend fun startAll() { calls += "startAll" }
    override suspend fun stopAll() { calls += "stopAll" }
    override suspend fun toggleAltSpeedLimits() { calls += "altSpeed" }
}

class TransferListScreenTest {
    @get:Rule val compose = createComposeRule()
    private val torrents = Recorder()

    private val opened = mutableListOf<String>()
    private fun show(vararg responses: String, fixture: Boolean = false): SyncRepository {
        val sync = SyncRepository(Script(*responses), fixture)
        runBlocking { sync.refresh() }
        val model = TransferListViewModel(sync, torrents)
        compose.setContent { QbtTheme { TransferListScreen(model, openDetails = { opened += it }) } }
        compose.waitForIdle()
        return sync
    }
    private fun top(hash: String) = compose.onNodeWithTag("transfers.row.$hash").fetchSemanticsNode().boundsInRoot.top

    @Test fun fullSnapshotPartialUpdateAndRemovalAreVisible() {
        val sync = show(full, partial, removal)
        listOf("Alpha", "Bravo", "Charlie").forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        compose.onNodeWithText("25.0%").assertIsDisplayed()
        compose.onNode(hasText("↓ 2.00 KiB/s") and hasAnyAncestor(hasTestTag("transfers.speed_summary")), useUnmergedTree = true)
            .assertExists()
        runBlocking { sync.refresh() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("75.0%").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Alpha").assertIsDisplayed()
        compose.onNodeWithText("Bravo").assertIsDisplayed()
        runBlocking { sync.refresh() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Bravo").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Alpha").assertIsDisplayed()
        compose.onNodeWithText("Charlie").assertIsDisplayed()
    }

    @Test fun sortMenuReordersRows() {
        show(full)
        assertTrue(top(b) < top(a) && top(a) < top(c))  // Added on, newest first.
        compose.onNodeWithTag("transfers.sort").performClick()
        compose.onNodeWithText("Name").performClick()
        compose.waitForIdle()
        assertTrue(top(a) < top(b) && top(b) < top(c))
        compose.onNodeWithTag("transfers.filter.DOWNLOADING").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Bravo").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Charlie").assertIsDisplayed()
    }

    @Test fun tapOpensDetailsButTogglesSelectionWhileSelecting() {
        show(full)
        compose.onNodeWithTag("transfers.row.$b").performClick()
        assertEquals(listOf(b), opened)
        compose.onNodeWithTag("transfers.row.$a").performTouchInput { longClick() }
        compose.onNodeWithTag("transfers.row.$c").performClick()
        compose.onNodeWithText("2 selected").assertIsDisplayed()
        assertEquals(listOf(b), opened)
    }

    @Test fun longPressSelectsAndBulkActionTargetsSelection() {
        show(full)
        compose.onNodeWithTag("transfers.row.$a").performTouchInput { longClick() }
        compose.onNodeWithText("1 selected").assertIsDisplayed()
        compose.onNodeWithTag("transfers.row.$c").performClick()
        compose.onNodeWithText("2 selected").assertIsDisplayed()
        compose.onNodeWithTag("transfers.row.$a").assertIsSelected()
        compose.onNodeWithTag("transfers.row.$b").assertIsNotSelected()
        compose.onNodeWithContentDescription("Stop").performClick()
        compose.waitUntil(5_000) { torrents.calls.isNotEmpty() }
        assertEquals(listOf("stop [$a, $c]"), torrents.calls)
        compose.onNodeWithText("Stop sent for 2 torrents.").assertIsDisplayed()
        compose.onNodeWithTag("transfers.selection_bar").assertDoesNotExist()
    }

    @Test fun deleteSheetKeepsFilesByDefault() {
        show(full)
        compose.onNodeWithContentDescription("Actions for Alpha").performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("Delete 1 torrent?").assertIsDisplayed()
        compose.onNodeWithText("The torrent is removed from the list. Downloaded files stay on storage.").assertIsDisplayed()
        compose.onNodeWithText("Also delete downloaded files").assertIsDisplayed()
        compose.onNodeWithTag("delete-files").assertIsOff()
        compose.onNodeWithTag("confirm-delete").performClick()
        compose.waitUntil(5_000) { torrents.calls.isNotEmpty() }
        assertEquals(listOf("delete [$a] false"), torrents.calls)
    }

    @Test fun removalClosesStaleSheetAndReturningRowIsUnselected() {
        val readdB = """{"rid":4,"torrents":{"$b":${row("Bravo", "uploading", 1.0, addedOn = 3)}}}"""
        val sync = show(full, removal, readdB)
        compose.onNodeWithTag("transfers.row.$b").performTouchInput { longClick() }
        compose.onNodeWithTag("transfers.row.$c").performClick()
        compose.onNodeWithContentDescription("Delete").performClick()
        compose.onNodeWithText("Delete 2 torrents?").assertIsDisplayed()
        runBlocking { sync.refresh() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Delete 1 torrent?").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Cancel").performClick()
        runBlocking { sync.refresh() }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("transfers.row.$b").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("transfers.row.$b").assertIsNotSelected()
        compose.onNodeWithTag("transfers.row.$c").assertIsSelected()
        compose.onNodeWithText("1 selected").assertIsDisplayed()
        compose.onNodeWithContentDescription("Stop").performClick()
        compose.waitUntil(5_000) { torrents.calls.isNotEmpty() }
        assertEquals(listOf("stop [$c]"), torrents.calls)
    }

    @Test fun globalHeaderActionsAndFixtureLabel() {
        show(full, fixture = true)
        compose.onNodeWithTag("fixture-banner").assertIsDisplayed()
        compose.onNodeWithText("FIXTURE DATA — NO ENGINE").assertIsDisplayed()
        compose.onNodeWithTag("transfers.menu").performClick()
        compose.onNodeWithTag("transfers.menu.pause_all").performClick()
        compose.waitUntil(5_000) { torrents.calls.isNotEmpty() }
        compose.onNodeWithText("Fixture only: Pause all recorded for 3 torrents. Nothing was sent to an engine.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Alternative speed limits").assertIsOff().performClick()
        compose.waitUntil(5_000) { torrents.calls.size == 2 }
        assertEquals(listOf("stopAll", "altSpeed"), torrents.calls)
    }
}

/** fakeEngine app path: engine stays FAILED while the labelled fixture list replays full, delta and removal. */
class FixtureTransferRouteTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun fixtureListIsLabelledAndEngineStaysFailed() {
        check(compose.activity.packageName.contains("fakeEngine")) { "Requires the labelled fakeEngine flavor" }
        compose.waitUntil(15_000) { compose.onAllNodesWithText("engine not packaged").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("FAILED").assertIsDisplayed()
        compose.onNodeWithText("Open fixture transfer list (NO ENGINE)").performClick()
        compose.onNodeWithText("FIXTURE DATA — NO ENGINE").assertIsDisplayed()
        compose.waitUntil(15_000) { compose.onAllNodesWithText("FIXTURE Foxtrot queued").fetchSemanticsNodes().isEmpty() &&
            compose.onAllNodesWithText("57.0%").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("FIXTURE Alpha downloading").assertIsDisplayed()
        compose.onNodeWithText("FIXTURE Bravo seeding").assertIsDisplayed()
        val snapshot = (compose.activity.application as QbtApplication).fixtureTransfers!!.sync.snapshot.value
        assertEquals(3, snapshot.rid)
        assertEquals(5, snapshot.torrents.size)
        assertTrue(snapshot.fixture)
        val state = (compose.activity.application as QbtApplication).engineController.state.value
        assertTrue(state is org.qbittorrent.android.engine.EngineState.Failed)
    }
}
