// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.lifecycle.SavedStateHandle
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayInputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.endpoints.AddOptions
import org.qbittorrent.android.api.model.AddResult
import org.qbittorrent.android.api.model.Metadata
import org.qbittorrent.android.api.model.MetadataFile
import org.qbittorrent.android.api.model.MetadataInfo
import org.qbittorrent.android.data.*
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.engine.FailureReason
import org.qbittorrent.android.ui.add.AddTags
import org.qbittorrent.android.ui.add.AddTorrentScreen
import org.qbittorrent.android.ui.add.AddTorrentViewModel
import org.qbittorrent.android.ui.add.StagedContent
import org.qbittorrent.android.ui.theme.QbtTheme

private val V2 = "0".repeat(62) + "b2"
private fun fixtureMetadata(name: String, vararg files: Pair<String, Long>) = Metadata(hash = V2.take(40), infohashV2 = V2,
    info = MetadataInfo("FIXTURE $name", files.sumOf { it.second }, 262144, 1, false, files.map { MetadataFile(it.first, it.second) }))

/** Labelled double: records calls so the tests prove nothing is added before the Add tap. */
private class RecordingAdd(var parsed: Metadata? = null) : AddTorrentRepository {
    val calls = mutableListOf<String>()
    val priorities = mutableListOf<List<Int>>()
    var parseError: ApiError? = null
    val fetches = ArrayDeque<Metadata>()
    override val fixture = true
    override suspend fun parseFile(bytes: ByteArray): Metadata { calls += "parse"; parseError?.let { throw it }; return parsed!! }
    override suspend fun fetchMetadata(source: String): Metadata { calls += "fetch"; return fetches.removeFirstOrNull() ?: Metadata(hash = V2.take(40)) }
    override suspend fun addFile(bytes: ByteArray, options: AddOptions) = record("addFile", options)
    override suspend fun addUrl(source: String, options: AddOptions) = record("addUrl $source", options)
    override suspend fun categories() = emptyList<String>()
    override suspend fun tags() = emptyList<String>()
    override suspend fun freeSpace(path: String) = 64L * 1024 * 1024 * 1024
    private fun record(call: String, options: AddOptions): AddResult {
        calls += call; priorities += options.filePriorities
        return AddResult(1, 0, 0, listOf(V2.take(40)))
    }
    val adds get() = calls.filter { it.startsWith("add") }
}

class AddTorrentScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val staging = TorrentStaging(File(context.cacheDir, "import-test"))
    private val magnet = "magnet:?xt=urn:btih:${"c".repeat(40)}&dn=FIXTURE%20magnet"
    private var closed = false

    @After fun cleanUp() { File(context.cacheDir, "import-test").deleteRecursively() }

    private fun show(engine: EngineState, repo: AddTorrentRepository?): AddTorrentViewModel {
        val vm = AddTorrentViewModel(SavedStateHandle(), staging,
            { StagedContent(staging.stage(null) { ByteArrayInputStream(ByteArray(48) { 1 }) }, "FIXTURE.torrent") }, listOf("/fixture/downloads"))
        compose.setContent { QbtTheme { AddTorrentScreen(vm, engine, {}, {}, close = { closed = true }, showTransfers = {}) } }
        compose.runOnIdle { vm.bind(repo) }
        return vm
    }
    private val running = EngineState.Running("FIXTURE", "2.16.2", 1, 0)

    @Test fun failedGateKeepsExternalMagnetAndOffersNoAdd() {
        val vm = show(EngineState.Failed(FailureReason.ENGINE_NOT_PACKAGED), null)
        compose.runOnIdle { vm.receive(Incoming.Text(magnet), external = true) }
        compose.onNodeWithTag(AddTags.EXTERNAL_NOTICE).assertIsDisplayed()
        compose.onNodeWithText("FIXTURE magnet").assertIsDisplayed()
        compose.onNodeWithTag(AddTags.INPUT_KEPT).assertIsDisplayed()
        compose.onNodeWithText("FAILED").assertIsDisplayed()
        compose.onNodeWithText("engine not packaged").assertIsDisplayed()
        compose.onAllNodesWithTag(AddTags.CONFIRM).assertCountEquals(0)
    }

    @Test fun pastedMagnetIsAddedOnlyAfterConfirmation() {
        val repo = RecordingAdd()
        show(running, repo)
        compose.onNodeWithTag(AddTags.PASTE_FIELD).performTextInput(magnet)
        compose.onNodeWithTag(AddTags.PASTE_USE).performClick()
        compose.onNodeWithText("FIXTURE magnet").assertIsDisplayed()
        // UI-R2: an in-app magnet fetches its file list on opening; fetching never adds.
        compose.waitUntil(5_000) { repo.calls.contains("fetch") }
        compose.onNodeWithTag(AddTags.PREVIEW_WAITING).assertIsDisplayed()
        compose.runOnIdle { assertTrue(repo.adds.isEmpty()) }
        compose.onNodeWithTag(AddTags.CONFIRM).performClick()
        compose.waitUntil(5_000) { repo.adds.isNotEmpty() }
        assertEquals(listOf("addUrl $magnet"), repo.adds)
        compose.onNodeWithTag(AddTags.RESULT).assertIsDisplayed()
        compose.onNodeWithTag(AddTags.FIXTURE_BANNER).assertIsDisplayed()
    }

    @Test fun fileTreeSkipThenConfirmSendsPriorities() {
        val repo = RecordingAdd(fixtureMetadata("tree", "FIXTURE tree/a.bin" to 1024, "FIXTURE tree/b.bin" to 2048))
        val vm = show(running, repo)
        compose.runOnIdle { vm.receive(Incoming.Content("content://fixture/1"), external = true) }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(AddTags.file("1")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(AddTags.priority("1", FilePriority.SKIP)).performScrollTo().performClick()
        compose.onNodeWithTag(AddTags.SUMMARY).assertTextContains("1 of 2 files · 1.00 KiB", substring = true)
        compose.runOnIdle { assertTrue(repo.adds.isEmpty()) }
        compose.onNodeWithTag(AddTags.CONFIRM).performClick()
        compose.waitUntil(5_000) { repo.adds.isNotEmpty() }
        assertEquals(listOf("parse", "parse", "addUrl $V2"), repo.calls)
        assertEquals(listOf(1, 0), repo.priorities.single())
    }

    @Test fun skippingEveryFileDisablesAdd() {
        val repo = RecordingAdd(fixtureMetadata("tree", "FIXTURE tree/a.bin" to 1024))
        val vm = show(running, repo)
        compose.runOnIdle { vm.receive(Incoming.Content("content://fixture/2"), external = false) }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(AddTags.file("FIXTURE tree/")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(AddTags.priority("FIXTURE tree/", FilePriority.SKIP)).performScrollTo().performClick()
        compose.onNodeWithTag(AddTags.NO_FILES).assertExists()
        compose.onNodeWithTag(AddTags.CONFIRM).assertIsNotEnabled()
    }

    @Test fun corruptFileShowsEngineRejection() {
        val repo = RecordingAdd().apply { parseError = ApiError.BadRequest }
        val vm = show(running, repo)
        compose.runOnIdle { vm.receive(Incoming.Content("content://fixture/corrupt"), external = true) }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(AddTags.PREVIEW_REJECTED).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(AddTags.CONFIRM).assertIsNotEnabled()
        assertTrue(repo.adds.isEmpty())
    }

    @Test fun linkFetchWaitsForMetadataThenShowsFiles() {
        val repo = RecordingAdd().apply { fetches += Metadata(hash = V2.take(40)); fetches += fixtureMetadata("link", "FIXTURE link/x.bin" to 4096) }
        show(running, repo)
        compose.onNodeWithTag(AddTags.PASTE_FIELD).performTextInput("https://example.invalid/FIXTURE.torrent?passkey=secret")
        compose.onNodeWithTag(AddTags.PASTE_USE).performClick()
        compose.onNodeWithText("example.invalid/FIXTURE.torrent").assertIsDisplayed()
        compose.onAllNodesWithText("secret", substring = true).assertCountEquals(0)
        compose.onNodeWithTag(AddTags.FETCH).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(AddTags.file("0")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(2, repo.calls.count { it == "fetch" })
        assertTrue(repo.adds.isEmpty())
    }

    @Test fun rejectedInputAndCancelLeaveNothingStaged() {
        val repo = RecordingAdd(fixtureMetadata("cancel", "a.bin" to 1))
        val vm = show(running, repo)
        compose.onNodeWithTag(AddTags.PASTE_FIELD).performTextInput("http://example.invalid/a.torrent")
        compose.onNodeWithTag(AddTags.PASTE_USE).performClick()
        compose.onNodeWithText("Only https:// links are supported.").assertIsDisplayed()
        compose.runOnIdle { vm.receive(Incoming.Content("content://fixture/3"), external = false) }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(AddTags.file("0")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, File(context.cacheDir, "import-test").list()!!.size)
        compose.onNodeWithTag(AddTags.CANCEL).performClick()
        compose.runOnIdle { assertTrue(closed); assertNull(vm.state.value.input) }
        assertEquals(0, File(context.cacheDir, "import-test").list()!!.size)
        assertTrue(repo.adds.isEmpty())
    }
}

/** Real ContentResolver path: MediaStore Downloads rows owned by the test app, removed afterwards. */
class ContentStagingDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val staging = TorrentStaging(File(context.cacheDir, "import-device-test"))
    private val inserted = mutableListOf<Uri>()

    @After fun cleanUp() {
        inserted.forEach { context.contentResolver.delete(it, null, null) }
        File(context.cacheDir, "import-device-test").deleteRecursively()
    }

    private fun download(name: String, size: Int): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "application/x-bittorrent")
        }
        val uri = checkNotNull(context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
        inserted += uri
        context.contentResolver.openOutputStream(uri)!!.use { out ->
            val chunk = ByteArray(64 * 1024) { 1 }
            var left = size
            while (left > 0) { val n = minOf(left, chunk.size); out.write(chunk, 0, n); left -= n }
        }
        return uri
    }

    @Test fun stagesProviderFileWithSanitizedName() = runBlocking {
        val uri = download("FIXTURE-${System.nanoTime()}.torrent", 4096)
        val staged = stageContentUri(context.contentResolver, staging, uri.toString())
        val result = staged.result as TorrentStaging.Result.Staged
        assertEquals(4096L, result.size)
        assertTrue(staged.displayName.startsWith("FIXTURE-"))
        assertFalse(staged.displayName.contains('/'))
        assertEquals(4096, staging.read(result.id)!!.size)
    }

    @Test fun oversizeAndNonContentUrisAreRejected() = runBlocking {
        val uri = download("FIXTURE-big-${System.nanoTime()}.torrent", (TorrentStaging.MAX_TORRENT_FILE_BYTES + 1).toInt())
        assertEquals(TorrentStaging.Result.Rejected(InputRejection.FILE_TOO_LARGE),
            stageContentUri(context.contentResolver, staging, uri.toString()).result)
        assertEquals(TorrentStaging.Result.Rejected(InputRejection.UNSUPPORTED_INTENT),
            stageContentUri(context.contentResolver, staging, "file:///sdcard/Download/a.torrent").result)
        assertTrue(File(context.cacheDir, "import-device-test").list().orEmpty().isEmpty())
    }
}

/** External VIEW intent on the app: confirmation screen, engine gate kept FAILED, no Add button, nothing staged. */
class ExternalAddIntentTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun magnetIntentOpensGatedConfirmation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("magnet:?xt=urn:btih:${"c".repeat(40)}&dn=FIXTURE%20intent"))
            .setClass(context, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(intent).use {
            compose.waitUntil(15_000) { compose.onAllNodesWithText("engine not packaged").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag(AddTags.EXTERNAL_NOTICE).assertIsDisplayed()
            compose.onNodeWithText("FIXTURE intent").assertIsDisplayed()
            compose.onAllNodesWithTag(AddTags.CONFIRM).assertCountEquals(0)
            compose.onNodeWithTag(AddTags.CANCEL).performClick()
            compose.onAllNodesWithTag(AddTags.SCREEN).assertCountEquals(0)
        }
    }
}
