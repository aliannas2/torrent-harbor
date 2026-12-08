// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui

import android.content.ClipboardManager
import androidx.compose.ui.test.*
import androidx.lifecycle.SavedStateHandle
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.util.TimeZone
import kotlinx.serialization.json.Json
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.qbittorrent.android.api.model.MainData
import org.qbittorrent.android.api.model.TorrentFile
import org.qbittorrent.android.api.model.TorrentPeers
import org.qbittorrent.android.api.model.TorrentProperties
import org.qbittorrent.android.api.model.Tracker
import org.qbittorrent.android.data.DetailsRepository
import org.qbittorrent.android.data.DownloadRoot
import org.qbittorrent.android.data.EngineLogRepository
import org.qbittorrent.android.data.TransferBackend
import org.qbittorrent.android.ui.components.Tags
import org.qbittorrent.android.data.MainDataSource
import org.qbittorrent.android.data.ShareLimits
import org.qbittorrent.android.data.SharePolicy
import org.qbittorrent.android.data.SyncRepository
import org.qbittorrent.android.data.TorrentRepository
import org.qbittorrent.android.ui.details.DetailsTags
import org.qbittorrent.android.ui.export.ExportTags
import org.qbittorrent.android.ui.details.DetailsDialog
import org.qbittorrent.android.ui.details.DetailsTab
import org.qbittorrent.android.ui.details.TorrentDetailsRoute
import org.qbittorrent.android.ui.details.TorrentDetailsViewModel
import org.qbittorrent.android.ui.theme.HarborTheme
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

// Synthetic responses shaped like the pinned qBittorrent 5.3.0 controllers; not captured, no engine.
private const val HASH = "0000000000000000000000000000000000000003"
private const val NAME = "Synthetic Sessions — Harbor Lights (Live Recordings, 2024) [FLAC 24-bit]"
private val json = Json { ignoreUnknownKeys = true }
private const val ROOT = "/storage/emulated/0/Android/data/org.example.fixture/files/downloads"
private const val SAVE = "$ROOT/Music"

private fun mainFull(state: String, progress: Double = 0.624) = """{"rid":1,"full_update":true,"torrents":{"$HASH":{"name":"$NAME","size":1288490188,
    "progress":$progress,"state":"$state","dlspeed":1572864,"upspeed":122880,"eta":1260,"num_seeds":14,"num_leechs":3,
    "num_complete":52,"num_incomplete":9,"category":"Music","tags":"","added_on":1733097600,"completion_on":-1,
    "save_path":"$SAVE","magnet_uri":"magnet:?xt=urn:btih:$HASH",
    "has_metadata":true,"private":false,"ratio":0.18,"seq_dl":false,"f_l_piece_prio":false,"force_start":false,
    "ratio_limit":-2,"seeding_time_limit":-2,"inactive_seeding_time_limit":-2}}}"""
private fun properties(progress: Double) = """{"hash":"$HASH","name":"$NAME","total_size":1288490188,"progress":$progress,"eta":1260,
    "save_path":"$SAVE","download_path":"",
    "dl_speed":1572864,"up_speed":122880,"dl_limit":-1,"up_limit":524288,"share_ratio":0.18,"availability":3.412,
    "nb_connections":17,"nb_connections_limit":100,"addition_date":1733097600,"completion_date":-1,"pieces_num":1229,
    "pieces_have":767,"piece_size":1048576,"comment":"Synthetic fixture for UI goldens","has_metadata":true,"private":false}"""
private val files = """[
    {"index":0,"name":"Harbor Lights/Disc 1/01 - Opening.flac","size":104857600,"progress":1.0,"priority":1,"availability":1.0,"piece_range":[0,99]},
    {"index":1,"name":"Harbor Lights/Disc 1/02 - Low Tide.flac","size":157286400,"progress":0.72,"priority":6,"availability":1.0,"piece_range":[100,249]},
    {"index":2,"name":"Harbor Lights/Disc 2/01 - Lighthouse.flac","size":209715200,"progress":0.15,"priority":1,"availability":1.0,"piece_range":[250,449]},
    {"index":3,"name":"Harbor Lights/cover.jpg","size":3145728,"progress":1.0,"priority":1,"availability":1.0,"piece_range":[450,452]},
    {"index":4,"name":"Harbor Lights/notes.txt","size":4096,"progress":0.0,"priority":0,"availability":1.0,"piece_range":[453,453]}]"""
private val trackers = """[
    {"url":"** [DHT] **","tier":-1,"status":2,"msg":"","num_peers":41,"num_seeds":0,"num_leeches":0,"num_downloaded":0},
    {"url":"** [PeX] **","tier":-1,"status":2,"msg":"","num_peers":6,"num_seeds":0,"num_leeches":0,"num_downloaded":0},
    {"url":"https://tracker.example.invalid/announce","tier":0,"status":2,"msg":"","num_peers":12,"num_seeds":10,
     "num_leeches":2,"num_downloaded":310,"updating":false},
    {"url":"udp://tracker.example.invalid:6969/announce","tier":1,"status":4,"msg":"timed out","num_peers":-1,"num_seeds":-1,
     "num_leeches":-1,"num_downloaded":-1,"updating":false}]"""
private val peers = """{"rid":1,"full_update":true,"peers":{
    "192.0.2.10:6881":{"client":"Synthetic A 5.0","progress":1.0,"dl_speed":838860,"up_speed":0,"flags":"D X","flags_desc":"","connection":"BT","ip":"192.0.2.10","port":6881},
    "198.51.100.7:51413":{"client":"Synthetic B 4.6","progress":0.48,"dl_speed":409600,"up_speed":61440,"flags":"D U","flags_desc":"","connection":"μTP","ip":"198.51.100.7","port":51413},
    "203.0.113.25:6889":{"client":"Synthetic C 2.0","progress":0.91,"dl_speed":324404,"up_speed":0,"flags":"D","flags_desc":"","connection":"BT","ip":"203.0.113.25","port":6889},
    "synthetic.b32.i2p":{"client":"Synthetic I2P","progress":0.1,"dl_speed":0,"up_speed":61440,"flags":"U","flags_desc":"","connection":"I2P"}}}"""

private class FirstThenEmpty(private val first: String) : MainDataSource {
    private var sent = false
    override suspend fun maindata(rid: Int): MainData =
        if (sent) MainData(rid = rid) else json.decodeFromString(MainData.serializer(), first).also { sent = true }
}

/** Serves the synthetic Details responses and records every write. */
internal class GoldenDetails(private val progress: Double = 0.624) : TorrentRepository, DetailsRepository {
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
    override suspend fun properties(hash: String) = json.decodeFromString(TorrentProperties.serializer(), properties(progress))
    override suspend fun pieceStates(hash: String) = List(1229) { if (it < 767) 2 else if (it < 830) 1 else 0 }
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

/** Hosts Details as the nav host does (live, RUNNING), with deterministic dates for the goldens. */
private class DetailsHost(private val compose: androidx.compose.ui.test.junit4.ComposeContentTestRule, private val progress: Double = 0.624) {
    val backend = GoldenDetails(progress)
    var closed = false
    val exported = mutableListOf<String>()
    private val zone = TimeZone.getDefault()

    fun show(dark: Boolean = false, state: String = "downloading"): TorrentDetailsViewModel {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        val model = TorrentDetailsViewModel(SavedStateHandle(), HASH, SyncRepository(FirstThenEmpty(mainFull(state, progress))), backend, backend,
            listOf(ROOT))
        compose.setContent { HarborTheme(darkTheme = dark, dynamicColor = false) {
            TorrentDetailsRoute(model, close = { closed = true }, roots = listOf(DownloadRoot(external = true, path = ROOT)),
                openExportFiles = { exported += it })
        } }
        compose.waitUntil(5_000) { model.state.value.properties != null && model.state.value.pieces != null }
        return model
    }

    fun open(tab: DetailsTab, loadedTag: String) {
        compose.onNodeWithTag(DetailsTags.tab(tab)).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(loadedTag).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    fun restore() = TimeZone.setDefault(zone)
}

/** UI-R1 Details goldens (docs/UI-REDESIGN.md section 4) in light, dark and font scale 1.3. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel5)
class DetailsScreenshotTest(private val variant: ShellScreenshotTest.Variant) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = ShellScreenshotTest.Variant.entries.map { arrayOf<Any>(it) }
    }

    @get:Rule val compose = createJvmComposeRule()
    private val host = DetailsHost(compose)

    @Before fun scale() = RuntimeEnvironment.setFontScale(variant.fontScale)
    @After fun restore() = host.restore()

    private fun show() = host.show(variant.dark)
    private fun capture(scene: String) = compose.onRoot().captureRoboImage("src/test/screenshots/${scene}_${variant.suffix}.png")

    @Test fun overview() {
        show()
        compose.onNodeWithTag(DetailsTags.STAT_SAVE_PATH).assertExists()
        capture("details_overview")
    }

    @Test fun downloadsMenu() {
        show()
        compose.onNodeWithTag(DetailsTags.MENU).performClick()
        compose.onNodeWithTag(DetailsTags.MENU_OPEN_FOLDER).assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithTag(DetailsTags.MENU_OPEN_FILE).assertIsDisplayed().assertIsNotEnabled()
        compose.waitForIdle()
        captureScreenRoboImage("src/test/screenshots/details_downloads_menu_${variant.suffix}.png")
    }

    @Test fun files() {
        show()
        host.open(DetailsTab.FILES, DetailsTags.file("Harbor Lights/"))
        capture("details_files")
    }

    @Test fun trackers() {
        show()
        host.open(DetailsTab.TRACKERS, DetailsTags.tracker("https://tracker.example.invalid/announce"))
        capture("details_trackers")
    }

    @Test fun peers() {
        show()
        host.open(DetailsTab.PEERS, DetailsTags.peer("192.0.2.10:6881"))
        capture("details_peers")
    }

    /** The sheet is its own window; capture the whole screen rather than the compose root. */
    @Test fun deleteSheet() {
        show()
        compose.onNodeWithTag(DetailsTags.MENU).performClick()
        compose.onNodeWithTag(DetailsTags.MENU_DELETE).performClick()
        compose.onNodeWithTag("delete-files").assertIsOff()
        compose.waitForIdle()
        captureScreenRoboImage("src/test/screenshots/details_delete_sheet_${variant.suffix}.png")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel5)
class DetailsInteractionTest {
    @get:Rule val compose = createJvmComposeRule()
    private val host = DetailsHost(compose)

    @After fun restore() = host.restore()

    private fun waitForCall(call: String) = compose.waitUntil(5_000) { synchronized(host.backend.calls) { call in host.backend.calls } }

    @Test fun deleteFromOverflowKeepsFilesByDefault() {
        host.show()
        compose.onNodeWithTag(DetailsTags.MENU).performClick()
        compose.onNodeWithTag(DetailsTags.MENU_DELETE).performClick()
        compose.onNodeWithTag(DetailsTags.DELETE_SHEET).assertExists()
        compose.onNodeWithTag("delete-files").assertIsOff()
        compose.onNodeWithTag("confirm-delete").performClick()
        waitForCall("delete false")
        compose.waitUntil(5_000) { host.closed }
    }

    @Test fun cancellingTheDeleteSheetSendsNothing() {
        val model = host.show()
        compose.onNodeWithTag(DetailsTags.MENU).performClick()
        compose.onNodeWithTag(DetailsTags.MENU_DELETE).performClick()
        compose.onNodeWithTag("delete-files").performClick().assertIsOn()
        compose.onNodeWithTag(DetailsTags.DELETE_CANCEL).performClick()
        compose.waitUntil(5_000) { model.state.value.dialog == null }
        assertTrue(host.backend.calls.none { it.startsWith("delete") })
    }

    /**
     * The limit and rename dialogs hold a focused text field whose cursor never lets Compose idle under
     * Robolectric, so these tests stop the clock after tapping the sheet row and check the ViewModel's dialog.
     */
    private fun tapSheetRow(menu: String, row: String, model: TorrentDetailsViewModel): DetailsDialog? {
        compose.onNodeWithTag(DetailsTags.MENU).performClick()
        compose.onNodeWithTag(menu).performClick()
        compose.onNodeWithTag(row).assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag(row).performClick()
        compose.mainClock.advanceTimeBy(2_000)
        return model.state.value.dialog
    }

    @Test fun limitsSheetOpensTheDownloadLimitDialog() {
        val model = host.show()
        val dialog = tapSheetRow(DetailsTags.MENU_LIMITS, DetailsTags.LIMIT_DOWNLOAD, model)
        assertTrue(dialog is DetailsDialog.Limit && !dialog.upload)
    }

    @Test fun locationSheetOpensRename() {
        val model = host.show()
        assertTrue(tapSheetRow(DetailsTags.MENU_LOCATION_RENAME, DetailsTags.LOCATION_RENAME, model) is DetailsDialog.Rename)
    }

    @Test fun topBarTogglesBetweenStopAndStart() {
        host.show()
        compose.onNodeWithTag(DetailsTags.NAME).assertTextEquals(NAME)
        compose.onNodeWithTag(DetailsTags.TOGGLE_START).assertDoesNotExist()
        compose.onNodeWithTag(DetailsTags.TOGGLE_STOP).performClick()
        waitForCall("stop")
    }

    @Test fun stoppedTorrentOffersStart() {
        host.show(state = "stoppedDL")
        compose.onNodeWithTag(DetailsTags.TOGGLE_STOP).assertDoesNotExist()
        compose.onNodeWithTag(DetailsTags.TOGGLE_START).performClick()
        waitForCall("start")
        assertEquals(listOf("start"), host.backend.calls)
    }

    @Test fun incompleteTorrentShowsExportFilesDisabledWithItsReason() {
        host.show()
        compose.onNodeWithTag(DetailsTags.MENU).performClick()
        compose.onNodeWithTag(DetailsTags.MENU_EXPORT_FILES).assertIsNotEnabled()
            .assert(hasText("Available when the download is complete", substring = true))
    }

    private fun assertResourceIdInItsWindow(tag: String) = compose.onNodeWithTag(tag).assertIsResourceIdInItsWindow(tag)

    @Test fun overflowMenuItemsAreResourceIdsInTheirPopupWindow() {
        host.show()
        compose.onNodeWithTag(DetailsTags.MENU).performClick()
        assertResourceIdInItsWindow(DetailsTags.MENU_EXPORT_FILES)
    }

    @Test fun recheckDialogButtonIsAResourceIdInItsDialogWindow() {
        host.show()
        compose.onNodeWithTag(DetailsTags.MENU).performClick()
        compose.onNodeWithTag(DetailsTags.MENU_RECHECK).performClick()
        assertResourceIdInItsWindow("confirm-recheck")
    }

    @Test fun savePathShowsAndCopiesTheFullPath() {
        host.show()
        compose.onNodeWithTag(DetailsTags.STAT_SAVE_PATH, useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText(SAVE)))
            .performClick()
        val clipboard = RuntimeEnvironment.getApplication().getSystemService(ClipboardManager::class.java)
        compose.waitUntil(5_000) { clipboard.primaryClip?.getItemAt(0)?.text == SAVE }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel5)
class DetailsExportFilesTest {
    @get:Rule val compose = createJvmComposeRule()
    private val host = DetailsHost(compose, progress = 1.0)

    @After fun restore() = host.restore()

    /** The export route observes WorkManager; Robolectric skips the App Startup provider that initializes it. */
    @Before fun workManager() {
        val context = RuntimeEnvironment.getApplication()
        runCatching { WorkManager.getInstance(context) }.onFailure { WorkManager.initialize(context, Configuration.Builder().build()) }
    }

    @Test fun completeTorrentOpensExportFilesWithItsHash() {
        host.show(state = "stalledUP")
        compose.onNodeWithTag(DetailsTags.MENU).performClick()
        compose.onNodeWithTag(DetailsTags.MENU_EXPORT_FILES).assertIsEnabled().performClick()
        assertEquals(listOf(HASH), host.exported)
    }

    /** Through the real nav host: Transfers row → Details → Export files… lands on the export/{hash} destination. */
    @Test fun navHostRoutesExportFilesToTheExportDestination() {
        val backend = GoldenDetails(progress = 1.0)
        val live = TransferBackend(SyncRepository(FirstThenEmpty(mainFull("stalledUP", 1.0))), backend, backend,
            EmptySettings(false), unused<EngineLogRepository>(), fixture = false)
        compose.setContent { Shell(running(), live = live) }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("transfers.row.$HASH").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("transfers.row.$HASH").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(DetailsTags.STAT_SAVE_PATH).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(DetailsTags.MENU).performClick()
        compose.onNodeWithTag(DetailsTags.MENU_EXPORT_FILES).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(DetailsTags.SCREEN).fetchSemanticsNodes().isEmpty() }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(ExportTags.SCREEN).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(Tags.BACK).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(DetailsTags.SCREEN).fetchSemanticsNodes().isNotEmpty() }
    }
}
