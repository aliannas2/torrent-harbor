// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import androidx.lifecycle.SavedStateHandle
import java.io.ByteArrayInputStream
import java.io.File
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.api.endpoints.AddOptions
import org.qbittorrent.android.api.endpoints.AppApi
import org.qbittorrent.android.api.endpoints.TorrentsApi
import org.qbittorrent.android.api.model.AddResult
import org.qbittorrent.android.api.model.Metadata
import org.qbittorrent.android.data.*
import org.qbittorrent.android.ui.add.*

private val json = Json { ignoreUnknownKeys = true }
internal fun parsedFixture(name: String): Metadata = json.decodeFromString<List<Metadata>>(fixture(name)).single()
internal fun metadataFixture(name: String): Metadata = json.decodeFromString<Metadata>(fixture(name))
internal val addedFixture: AddResult get() = json.decodeFromString(fixture("add"))

/** Labelled test double for engine calls; records every request so tests can prove nothing was added early. */
internal class FakeAddRepository(var parsed: Metadata? = parsedFixture("parseMetadata")) : AddTorrentRepository {
    val calls = mutableListOf<String>()
    val options = mutableListOf<AddOptions>()
    var parseError: ApiError? = null
    var addError: ApiError? = null
    val fetches = ArrayDeque<Any>()
    var lastFetch: Any = metadataFixture("metadata-pending")
    var free = 100L * 1024 * 1024 * 1024
    /** When set, add calls are recorded and then held until the test completes it. */
    var addGate: CompletableDeferred<Unit>? = null
    override val fixture = true
    override suspend fun parseFile(bytes: ByteArray): Metadata {
        calls += "parse ${bytes.size}"
        parseError?.let { throw it }
        return parsed!!
    }
    override suspend fun fetchMetadata(source: String): Metadata {
        calls += "fetch $source"
        val next = fetches.removeFirstOrNull() ?: lastFetch
        lastFetch = next
        if (next is ApiError) throw next
        return next as Metadata
    }
    override suspend fun addFile(bytes: ByteArray, options: AddOptions): AddResult {
        calls += "addFile ${bytes.size}"; this.options += options
        addGate?.await()
        addError?.let { throw it }
        return addedFixture
    }
    override suspend fun addUrl(source: String, options: AddOptions): AddResult {
        calls += "addUrl $source"; this.options += options
        addGate?.await()
        addError?.let { throw it }
        return addedFixture
    }
    override suspend fun categories() = listOf("Linux")
    override suspend fun tags() = listOf("fixture")
    override suspend fun freeSpace(path: String) = free
    val adds get() = calls.filter { it.startsWith("add") }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AddTorrentViewModelTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dispatcher = StandardTestDispatcher()
    private lateinit var staging: TorrentStaging
    private val magnet = "magnet:?xt=urn:btih:${"c".repeat(40)}&dn=FIXTURE"
    private val savePath = "/data/fixture/files/downloads"

    @Before fun setUp() { Dispatchers.setMain(dispatcher); staging = TorrentStaging(File(tmp.root, "import"), limit = 64) }
    @After fun tearDown() = Dispatchers.resetMain()

    /** Content "provider" backed by bytes; staging limit is 64 bytes for the size cases. */
    private fun model(handle: SavedStateHandle = SavedStateHandle(), content: ByteArray? = ByteArray(32) { 1 }, declared: Long? = null,
                      events: AppEventSink = AppEventSink.None) =
        AddTorrentViewModel(handle, staging, { _ ->
            StagedContent(staging.stage(declared) { content?.let(::ByteArrayInputStream) }, "FIXTURE.torrent")
        }, listOf(savePath), events)

    private fun stagedFiles() = File(tmp.root, "import").list()?.toList().orEmpty()

    @Test fun missingExplicitRootRequiresAChoiceAndNewInputUsesTheDefault() = runTest(dispatcher) {
        val vm = model()
        val repo = FakeAddRepository()
        val alternate = "/external/fixture/downloads"
        vm.bind(repo)
        vm.updateSavePaths(listOf(savePath, alternate), alternate)
        vm.receive(Incoming.Text(magnet), external = false)
        runCurrent()
        assertEquals(alternate, vm.state.value.savePath)
        vm.setSavePath(savePath)
        vm.updateSavePaths(listOf(alternate), alternate)
        runCurrent()
        assertFalse(vm.state.value.canSubmit)
        vm.submit()
        runCurrent()
        assertTrue(repo.adds.isEmpty())
        vm.receive(Incoming.Text(magnet), external = false)
        runCurrent()
        assertEquals(alternate, vm.state.value.savePath)
    }

    @Test fun externalMagnetWaitsAtGateAndOnlyConfirmationAdds() = runTest(dispatcher) {
        val vm = model()
        vm.receive(Incoming.Text(magnet), external = true)
        runCurrent()
        assertEquals(1, vm.openRequests.value)
        assertTrue(vm.state.value.input!!.external)
        assertFalse("engine not RUNNING: no Add", vm.state.value.canSubmit)
        vm.submit()
        val repo = FakeAddRepository()
        vm.bind(repo)
        runCurrent()
        assertTrue("magnets are not fetched without the user's request", repo.calls.none { it.startsWith("fetch") })
        assertTrue(repo.adds.isEmpty())
        assertEquals(Preview.Idle, vm.state.value.preview)
        assertTrue(vm.state.value.canSubmit)
        vm.submit()
        runCurrent()
        assertEquals(listOf("addUrl $magnet"), repo.adds)
        val sent = repo.options.single()
        assertEquals(savePath, sent.savePath)
        assertFalse(sent.stopped)
        assertTrue("no metadata, no priorities", sent.filePriorities.isEmpty())
        val added = vm.state.value.submission as Submission.Added
        assertEquals("FIXTURE", added.name)
        assertTrue(added.fixture)
        assertNull(vm.state.value.input)
    }

    @Test fun magnetPreviewPollsUntilMetadataAndSendsChosenPriorities() = runTest(dispatcher) {
        val vm = model()
        val repo = FakeAddRepository().apply {
            fetches.addAll(listOf(metadataFixture("metadata-pending"), metadataFixture("metadata-pending"), metadataFixture("metadata-magnet-ready")))
        }
        vm.bind(repo); vm.receive(Incoming.Text(magnet), external = false); runCurrent()
        vm.fetchMetadata(); runCurrent()
        assertTrue(vm.state.value.preview is Preview.Pending)
        advanceTimeBy(AddTorrentViewModel.METADATA_POLL_MILLIS); runCurrent()
        assertTrue(vm.state.value.preview is Preview.Pending)
        advanceTimeBy(AddTorrentViewModel.METADATA_POLL_MILLIS); runCurrent()
        val ready = vm.state.value
        assertTrue(ready.preview is Preview.Ready)
        assertEquals(3, repo.calls.count { it.startsWith("fetch") })
        assertEquals(listOf(1, 1), ready.priorities)
        assertEquals(3145728L, ready.selectedSize)
        val b = ready.tree.single { it.name == "b.bin" }
        vm.setPriority(b, FilePriority.SKIP)
        vm.setPriority(ready.tree.single { it.name == "a.bin" }, FilePriority.HIGH)
        assertEquals(2097152L, vm.state.value.selectedSize)
        vm.setCategory("Linux"); vm.toggleTag("fixture"); vm.setCategory("not offered"); vm.toggleTag("not offered")
        vm.setStart(false); vm.setSequential(true); vm.setFirstLast(true)
        assertTrue(repo.adds.isEmpty())
        vm.submit(); runCurrent()
        assertEquals(listOf("addUrl $magnet"), repo.adds)
        assertEquals(AddOptions(savePath, "Linux", listOf("fixture"), stopped = true, sequential = true, firstLast = true,
            filePriorities = listOf(6, 0)), repo.options.single())
        advanceTimeBy(10 * AddTorrentViewModel.METADATA_POLL_MILLIS); runCurrent()
        assertEquals("polling stops after metadata", 3, repo.calls.count { it.startsWith("fetch") })
    }

    @Test fun httpsLinkRejectedByEngineCannotBeAdded() = runTest(dispatcher) {
        val vm = model()
        val repo = FakeAddRepository().apply { fetches += ApiError.BadRequest }
        vm.bind(repo); vm.receive(Incoming.Text("https://example.invalid/FIXTURE.torrent"), external = true); runCurrent()
        assertTrue(vm.state.value.canSubmit)
        vm.fetchMetadata(); runCurrent()
        assertEquals(Preview.Rejected(ApiError.BadRequest), vm.state.value.preview)
        assertFalse(vm.state.value.canSubmit)
        vm.submit(); runCurrent()
        assertTrue(repo.adds.isEmpty())
    }

    @Test fun linkMayBeAddedAfterStoppingPendingFetch() = runTest(dispatcher) {
        val vm = model()
        val repo = FakeAddRepository().apply { lastFetch = metadataFixture("metadata-url-pending") }
        val url = "https://example.invalid/FIXTURE.torrent"
        vm.bind(repo); vm.receive(Incoming.Text(url), external = false); runCurrent()
        vm.fetchMetadata(); runCurrent()
        vm.stopFetching()
        advanceTimeBy(5 * AddTorrentViewModel.METADATA_POLL_MILLIS); runCurrent()
        assertEquals(1, repo.calls.count { it.startsWith("fetch") })
        vm.submit(); runCurrent()
        assertEquals(listOf("addUrl $url"), repo.adds)
        assertEquals("example.invalid/FIXTURE.torrent", (vm.state.value.submission as Submission.Added).name)
    }

    @Test fun stagedFileParsesAndDefaultPrioritiesUploadTheFile() = runTest(dispatcher) {
        val vm = model()
        val repo = FakeAddRepository()
        vm.receive(Incoming.Content("content://fixture/1"), external = true); runCurrent()
        assertEquals("FIXTURE.torrent", (vm.state.value.input!!.source as AddSource.File).displayName)
        assertEquals(1, stagedFiles().size)
        assertTrue("file is not parsed before the engine runs", vm.state.value.preview == Preview.Idle && !vm.state.value.canSubmit)
        vm.bind(repo); runCurrent()
        assertEquals(listOf("parse 32"), repo.calls)
        assertTrue(vm.state.value.preview is Preview.Ready)
        vm.submit(); runCurrent()
        assertEquals(listOf("parse 32", "addFile 32"), repo.calls)
        assertTrue(repo.options.single().filePriorities.isEmpty())
        assertEquals("Synthetic fixture", (vm.state.value.submission as Submission.Added).name)
        assertTrue("staged copy removed after success", stagedFiles().isEmpty())
    }

    @Test fun stagedFileWithCustomPrioritiesReparsesAndAddsByInfoHash() = runTest(dispatcher) {
        val vm = model()
        val multi = parsedFixture("parseMetadata-multi")
        val repo = FakeAddRepository(multi)
        vm.bind(repo); vm.receive(Incoming.Content("content://fixture/2"), external = false); runCurrent()
        val state = vm.state.value
        assertEquals("filename-filter priority from the engine is kept", listOf(1, 1, 0), state.priorities)
        assertEquals(listOf("FIXTURE multi-file/", "FIXTURE multi-file/video/", "0", "1", "2"), state.tree.map { it.key })
        vm.setPriority(state.tree.single { it.key == "FIXTURE multi-file/video/" }, FilePriority.HIGH)
        vm.submit(); runCurrent()
        assertEquals(listOf("parse 32", "parse 32", "addUrl ${multi.infohashV2}"), repo.calls)
        assertEquals(listOf(6, 6, 0), repo.options.single().filePriorities)
    }

    @Test fun allFilesSkippedBlocksSubmission() = runTest(dispatcher) {
        val vm = model()
        val repo = FakeAddRepository(parsedFixture("parseMetadata-multi"))
        vm.bind(repo); vm.receive(Incoming.Content("content://fixture/3"), external = false); runCurrent()
        vm.setPriority(vm.state.value.tree.first(), FilePriority.SKIP)
        assertTrue(vm.state.value.noFilesSelected)
        assertFalse(vm.state.value.canSubmit)
        vm.submit(); runCurrent()
        assertTrue(repo.adds.isEmpty())
    }

    @Test fun corruptTorrentIsRejectedByEngineAndNeverAdded() = runTest(dispatcher) {
        val vm = model()
        val repo = FakeAddRepository().apply { parseError = ApiError.BadRequest }
        vm.bind(repo); vm.receive(Incoming.Content("content://fixture/corrupt"), external = true); runCurrent()
        assertEquals(Preview.Rejected(ApiError.BadRequest), vm.state.value.preview)
        assertFalse(vm.state.value.canSubmit)
        vm.submit(); runCurrent()
        assertTrue(repo.adds.isEmpty())
        vm.cancel()
        assertTrue(stagedFiles().isEmpty())
    }

    @Test fun oversizeEmptyAndUnsupportedInputsAreRejected() = runTest(dispatcher) {
        model(content = ByteArray(65)).run {
            receive(Incoming.Content("content://fixture/big"), external = true); runCurrent()
            assertEquals(InputRejection.FILE_TOO_LARGE, state.value.rejection); assertNull(state.value.input)
        }
        model(content = ByteArray(1), declared = 1_000).run {
            receive(Incoming.Content("content://fixture/declared"), external = true); runCurrent()
            assertEquals(InputRejection.FILE_TOO_LARGE, state.value.rejection)
        }
        model(content = ByteArray(0)).run {
            receive(Incoming.Content("content://fixture/empty"), external = true); runCurrent()
            assertEquals(InputRejection.FILE_EMPTY, state.value.rejection)
        }
        model(content = null).run {
            receive(Incoming.Content("content://fixture/unreadable"), external = true); runCurrent()
            assertEquals(InputRejection.FILE_UNREADABLE, state.value.rejection)
        }
        model().run {
            receive(Incoming.Unsupported, external = true)
            assertEquals(InputRejection.UNSUPPORTED_INTENT, state.value.rejection)
            receive(Incoming.Text("magnet:?xt=urn:btih:short"), external = true)
            assertEquals(InputRejection.MALFORMED_MAGNET, state.value.rejection)
            receive(Incoming.Text("http://example.invalid/a.torrent"), external = true)
            assertEquals(InputRejection.UNSUPPORTED_URL, state.value.rejection)
            assertNull(state.value.input)
        }
        assertTrue(stagedFiles().isEmpty())
    }

    @Test fun recordsImportAndAddOutcomesWithoutNamesOrLinks() = runTest(dispatcher) {
        val events = mutableListOf<Triple<AppEventCategory, LogSeverity, String>>()
        val vm = model(events = { c, s, m -> events += Triple(c, s, m) })
        val repo = FakeAddRepository().apply { addError = ApiError.Conflict }
        vm.bind(repo)
        vm.receive(Incoming.Text("http://example.invalid/a.torrent?passkey=SYNTHETIC"), external = true)
        vm.receive(Incoming.Content("content://fixture/dup"), external = false); runCurrent()
        vm.submit(); runCurrent()
        repo.addError = null
        vm.dismissSubmissionError(); vm.submit(); runCurrent()
        assertTrue(vm.state.value.submission is Submission.Added)
        val added = vm.state.value.submission as Submission.Added
        assertEquals(listOf(
            Triple(AppEventCategory.ADD, LogSeverity.WARNING, "Input rejected: UNSUPPORTED_URL"),
            Triple(AppEventCategory.IMPORT, LogSeverity.INFO, "Imported a .torrent file (32 bytes)"),
            Triple(AppEventCategory.ADD, LogSeverity.WARNING, "Add failed: Engine rejected conflicting operation"),
            Triple(AppEventCategory.ADD, LogSeverity.INFO,
                "FIXTURE Add confirmed: ${added.ids.size} added, ${added.pending} pending metadata")), events)
        val tooLarge = mutableListOf<Triple<AppEventCategory, LogSeverity, String>>()
        model(content = ByteArray(65), events = { c, s, m -> tooLarge += Triple(c, s, m) })
            .receive(Incoming.Content("content://fixture/big"), external = false); runCurrent()
        assertEquals(listOf(Triple(AppEventCategory.IMPORT, LogSeverity.WARNING, "Input rejected: FILE_TOO_LARGE")), tooLarge)
    }

    @Test fun conflictAndEngineDownKeepInputForRetry() = runTest(dispatcher) {
        val vm = model()
        val repo = FakeAddRepository().apply { addError = ApiError.Conflict }
        vm.bind(repo); vm.receive(Incoming.Content("content://fixture/dup"), external = false); runCurrent()
        vm.submit(); runCurrent()
        assertEquals(Submission.Failed(ApiError.Conflict), vm.state.value.submission)
        assertNotNull(vm.state.value.input)
        assertEquals(1, stagedFiles().size)
        repo.addError = ApiError.EngineDown
        vm.submit(); runCurrent()
        assertEquals(Submission.Failed(ApiError.EngineDown), vm.state.value.submission)
        repo.addError = null
        vm.dismissSubmissionError()
        vm.submit(); runCurrent()
        assertTrue(vm.state.value.submission is Submission.Added)
        assertEquals(3, repo.adds.size)
    }

    @Test fun cancelStopsPollingDeletesStagedCopyAndClearsSavedState() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val vm = model(handle)
        val repo = FakeAddRepository()
        vm.bind(repo); vm.receive(Incoming.Text(magnet), external = true); runCurrent()
        vm.fetchMetadata(); runCurrent()
        vm.cancel()
        advanceTimeBy(5 * AddTorrentViewModel.METADATA_POLL_MILLIS); runCurrent()
        assertEquals(1, repo.calls.count { it.startsWith("fetch") })
        assertNull(vm.state.value.input)
        assertNull(handle.get<String>("add.value"))
        vm.receive(Incoming.Content("content://fixture/4"), external = false); runCurrent()
        assertEquals(1, stagedFiles().size)
        vm.cancel()
        assertTrue(stagedFiles().isEmpty())
        assertTrue(repo.adds.isEmpty())
    }

    @Test fun lateSuccessOfReplacedSubmissionLeavesNewInputPending() = runTest(dispatcher) {
        // B arrives after A's submission read its staged copy, or before it ran at all.
        for (bArrives in listOf("after-read", "before-read")) {
            val vm = model()
            val repo = FakeAddRepository().apply { addGate = CompletableDeferred() }
            vm.bind(repo); vm.receive(Incoming.Content("content://fixture/A"), external = false); runCurrent()
            assertTrue(vm.state.value.canSubmit)
            vm.submit()
            if (bArrives == "after-read") runCurrent()
            val magnetB = "magnet:?xt=urn:btih:${"d".repeat(40)}&dn=FIXTURE-B"
            vm.receive(Incoming.Text(magnetB), external = true); runCurrent()
            assertEquals("$bArrives: A still reads its own copy", listOf("parse 32", "addFile 32"), repo.calls)
            val filesWhileAInFlight = stagedFiles().size
            assertEquals(magnetB, (vm.state.value.input!!.source as AddSource.Magnet).uri)
            assertEquals(Submission.Idle, vm.state.value.submission)
            repo.addGate!!.complete(Unit); advanceUntilIdle()
            val state = vm.state.value
            assertEquals("$bArrives: late success leaves B pending", magnetB, (state.input?.source as? AddSource.Magnet)?.uri)
            assertEquals(Submission.Idle, state.submission)
            assertTrue(state.canSubmit)
            assertEquals("$bArrives: B is never submitted automatically", listOf("addFile 32"), repo.adds)
            assertEquals("$bArrives: A's copy is kept while A is in flight", 1, filesWhileAInFlight)
            assertTrue("$bArrives: A's copy is removed once its submission ends", stagedFiles().isEmpty())
            vm.submit(); advanceUntilIdle()
            assertEquals(listOf("addFile 32", "addUrl $magnetB"), repo.adds)
            assertEquals("FIXTURE-B", (vm.state.value.submission as Submission.Added).name)
        }
    }

    @Test fun lateFailureOfReplacedSubmissionLeavesNewInputPending() = runTest(dispatcher) {
        val vm = model()
        val repo = FakeAddRepository().apply { addGate = CompletableDeferred() }
        vm.bind(repo); vm.receive(Incoming.Text(magnet), external = false); runCurrent()
        vm.submit(); runCurrent()
        assertEquals(Submission.Submitting, vm.state.value.submission)
        val linkB = "https://example.invalid/FIXTURE-B.torrent"
        vm.receive(Incoming.Text(linkB), external = true); runCurrent()
        repo.addError = ApiError.Conflict
        repo.addGate!!.complete(Unit); advanceUntilIdle()
        val state = vm.state.value
        assertEquals("late failure is not shown on B", Submission.Idle, state.submission)
        assertEquals(linkB, (state.input!!.source as AddSource.Url).url)
        assertTrue(state.canSubmit)
        assertEquals("B is never submitted automatically", listOf("addUrl $magnet"), repo.adds)
        repo.addError = null
        vm.submit(); advanceUntilIdle()
        assertEquals(listOf("addUrl $magnet", "addUrl $linkB"), repo.adds)
        assertTrue(vm.state.value.submission is Submission.Added)
    }

    @Test fun textReplacingInFlightStagingIsConfirmableAndLateCopyOnlyCleansItsOwnFile() = runTest(dispatcher) {
        for (lateOutcome in listOf("staged", "too-large")) {
            val release = CompletableDeferred<Unit>()
            val vm = AddTorrentViewModel(SavedStateHandle(), staging, { _ ->
                release.await()
                if (lateOutcome == "staged") StagedContent(staging.stage(null) { ByteArrayInputStream(ByteArray(32) { 1 }) }, "FIXTURE-late.torrent")
                else StagedContent(TorrentStaging.Result.Rejected(InputRejection.FILE_TOO_LARGE), "FIXTURE-late.torrent")
            }, listOf(savePath))
            // An unrelated staged copy that must survive the late cleanup.
            val other = (staging.stage(null) { ByteArrayInputStream(ByteArray(8) { 2 }) } as TorrentStaging.Result.Staged).id
            vm.receive(Incoming.Content("content://fixture/slow"), external = true); runCurrent()
            assertTrue(vm.state.value.staging)
            vm.receive(Incoming.Text(magnet), external = false); runCurrent()
            assertFalse("$lateOutcome: replacement clears staging", vm.state.value.staging)
            val repo = FakeAddRepository()
            vm.bind(repo); runCurrent()
            assertTrue("$lateOutcome: confirmable once bound", vm.state.value.canSubmit)
            release.complete(Unit); advanceUntilIdle()
            val state = vm.state.value
            assertEquals(magnet, (state.input!!.source as AddSource.Magnet).uri)
            assertNull("$lateOutcome: late result does not reject the replacement", state.rejection)
            assertFalse(state.staging)
            assertTrue(state.canSubmit)
            assertEquals("$lateOutcome: only the late copy is removed", listOf("$other.torrent"), stagedFiles())
            assertTrue(repo.calls.none { it.startsWith("parse") || it.startsWith("add") })
            vm.submit(); advanceUntilIdle()
            assertEquals(listOf("addUrl $magnet"), repo.adds)
            staging.delete(other)
        }
    }

    @Test fun engineGateKeepsInputAndNewSessionResetsPreview() = runTest(dispatcher) {
        val vm = model()
        val first = FakeAddRepository().apply { fetches += metadataFixture("metadata-magnet-ready") }
        vm.bind(first); vm.receive(Incoming.Text(magnet), external = true); runCurrent()
        vm.fetchMetadata(); runCurrent()
        vm.setCategory("Linux")
        assertTrue(vm.state.value.preview is Preview.Ready)
        vm.bind(null)
        assertFalse(vm.state.value.engineBound)
        assertEquals(Preview.Idle, vm.state.value.preview)
        assertEquals("", vm.state.value.category)
        assertNotNull("input survives the engine gate", vm.state.value.input)
        val second = FakeAddRepository()
        vm.bind(second); runCurrent()
        assertEquals(Preview.Idle, vm.state.value.preview)
        assertTrue(second.calls.isEmpty())
        vm.submit(); runCurrent()
        assertTrue(first.adds.isEmpty())
        assertEquals(listOf("addUrl $magnet"), second.adds)
    }

    @Test fun savedStateRestoresValidInputOnly() = runTest(dispatcher) {
        val first = model(SavedStateHandle()).apply { receive(Incoming.Content("content://fixture/5"), external = true) }
        runCurrent()
        val id = (first.state.value.input!!.source as AddSource.File).stagedId
        val restored = model(SavedStateHandle(mapOf("add.kind" to "file", "add.value" to id, "add.name" to "FIXTURE.torrent",
            "add.size" to 32L, "add.external" to true)))
        assertEquals(first.state.value.input, restored.state.value.input)
        staging.delete(id)
        val missing = model(SavedStateHandle(mapOf("add.kind" to "file", "add.value" to id)))
        assertEquals(InputRejection.FILE_MISSING, missing.state.value.rejection)
        assertNull(missing.state.value.input)
        val tampered = SavedStateHandle(mapOf("add.kind" to "file", "add.value" to "../../shared_prefs/x"))
        assertNull(model(tampered).state.value.input)
        assertNull(tampered.get<String>("add.value"))
        val magnetRestored = model(SavedStateHandle(mapOf("add.kind" to "magnet", "add.value" to magnet, "add.external" to false)))
        assertEquals(PendingInput(AddSource.Magnet(magnet, "FIXTURE"), false), magnetRestored.state.value.input)
    }

    @Test fun lowFreeSpaceWarnsAgainstSelection() = runTest(dispatcher) {
        val vm = model()
        val repo = FakeAddRepository().apply { free = AddUiState.LOW_SPACE_RESERVE_BYTES + 1024 }
        vm.bind(repo); vm.receive(Incoming.Content("content://fixture/6"), external = false); runCurrent()
        assertTrue("4 GiB fixture exceeds free space minus reserve", vm.state.value.lowSpace)
        vm.setPriority(vm.state.value.tree.first(), FilePriority.SKIP)
        assertFalse(vm.state.value.lowSpace)
    }
}

/** ApiAddTorrentRepository against labelled source-derived responses, including the A08 error statuses. */
class ApiAddTorrentRepositoryTest {
    private fun errorFixture(name: String): MockResponse {
        val response = Json.parseToJsonElement(fixture(name)).jsonObject
        return MockResponse().setResponseCode(response.getValue("status").jsonPrimitive.int)
            .setBody(response.getValue("body").jsonPrimitive.content)
    }

    private fun withServer(vararg responses: MockResponse, block: suspend (AddTorrentRepository, MockWebServer) -> Unit) = runTest {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            responses.forEach(server::enqueue)
            val client = QbtApiClient(server.port) { "synthetic-test-token" }
            block(ApiAddTorrentRepository(TorrentsApi(client), AppApi(client)), server)
        } finally { server.shutdown() }
    }

    @Test fun parsesSingleMetadataAndDerivesAddKey() = withServer(MockResponse().setBody(fixture("parseMetadata-multi"))) { repo, _ ->
        val metadata = repo.parseFile(ByteArray(8) { 1 })
        assertEquals("0".repeat(62) + "b2", metadata.addKey())
        assertEquals(3, metadata.info!!.files.size)
    }

    @Test fun corruptFileMapsToBadRequest() = withServer(errorFixture("parseMetadata-corrupt-error")) { repo, _ ->
        assertThrows(ApiError.BadRequest::class.java) { kotlinx.coroutines.runBlocking { repo.parseFile(ByteArray(8)) } }
    }

    @Test fun duplicateAddMapsToConflict() = withServer(errorFixture("add-conflict-error")) { repo, server ->
        try { repo.addUrl("c".repeat(40), AddOptions("/fixture")); fail("expected 409") } catch (e: ApiError) { assertEquals(ApiError.Conflict, e) }
        val body = checkNotNull(server.takeRequest(2, TimeUnit.SECONDS)).body.readUtf8()
        assertTrue(body.contains("urls=" + "c".repeat(40)))
    }

    @Test fun unparsableSourceMapsToBadRequest() = withServer(errorFixture("fetchMetadata-badsource-error")) { repo, _ ->
        try { repo.fetchMetadata("magnet:?xt=urn:btih:FIXTURE"); fail("expected 400") } catch (e: ApiError) { assertEquals(ApiError.BadRequest, e) }
    }

    @Test fun pendingFetchHasNoInfo() = withServer(MockResponse().setResponseCode(202).setBody(fixture("metadata-pending"))) { repo, _ ->
        assertNull(repo.fetchMetadata("magnet:?xt=urn:btih:" + "0".repeat(39) + "1").info)
    }

    @Test fun uploadsWithPrioritiesAreRefusedBeforeNetwork() = withServer() { repo, server ->
        try { repo.addFile(ByteArray(8), AddOptions("/fixture", filePriorities = listOf(0))); fail() } catch (_: IllegalArgumentException) {}
        try { repo.addFile(ByteArray((TorrentStaging.MAX_TORRENT_FILE_BYTES + 1).toInt()), AddOptions("/fixture")); fail() }
        catch (_: IllegalArgumentException) {}
        assertEquals(0, server.requestCount)
    }

    @Test fun addKeyRejectsMissingHash() {
        assertThrows(ApiError.Parse::class.java) { Metadata().addKey() }
        assertEquals("1".repeat(40), Metadata(hash = "x", infohashV1 = "1".repeat(40), infohashV2 = "").addKey())
    }
}
