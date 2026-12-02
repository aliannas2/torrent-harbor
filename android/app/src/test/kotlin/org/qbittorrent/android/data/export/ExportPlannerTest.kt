// SPDX-License-Identifier: GPL-3.0-or-later
@file:OptIn(ExperimentalCoroutinesApi::class)

package org.qbittorrent.android.data.export

import androidx.work.WorkInfo
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.model.TorrentFile
import org.qbittorrent.android.api.model.TorrentProperties

/** `torrents/properties` + `torrents/files` for one synthetic torrent, as the engine reports them. */
class FakeCatalog(private val savePath: String, files: Map<String, Pattern>) : ExportCatalog {
    val hash = "0123456789abcdef0123456789abcdef01234567"
    var progress = 1.0
    var hasMetadata = true
    var error: ApiError? = null
    var files = files.entries.mapIndexed { index, (name, content) ->
        TorrentFile(index, name, content.length, 1.0, 1, 1.0, listOf(0, 0))
    }
    override suspend fun properties(hash: String): TorrentProperties {
        error?.let { throw it }
        if (hash != this.hash) throw ApiError.NotFound
        return TorrentProperties(hash, "synthetic", files.sumOf { it.size }, progress, 0, savePath, "", 0, 0, -1, -1,
            0.0, 0.0, 0, 100, 0, 0, 1, 1, 16_384, "", hasMetadata, false)
    }
    override suspend fun files(hash: String) = files
}

class ExportPlannerTest {
    @get:Rule val temp = TemporaryFolder()
    private val save = "/data/app/downloads"
    private val content = mapOf("Set/a.bin" to Pattern(1, 10), "Set/b.bin" to Pattern(2, 20), "Set/c.bin" to Pattern(3, 30))
    private val catalog = FakeCatalog(save, content)
    private val planner = ExportPlanner(catalog, FakeSource(content.mapKeys { "$save/${it.key}" }))

    private suspend fun failure(hash: String = catalog.hash) =
        try { planner.plan(hash); fail("expected failure"); null } catch (error: ExportException) { error.failure }

    @Test fun plansWantedFilesFromTheEngineApi() = runTest {
        catalog.files = catalog.files.map { if (it.index == 1) it.copy(priority = 0, progress = 0.2) else it }
        val plan = planner.plan(catalog.hash)
        assertEquals(listOf("Set/a.bin", "Set/c.bin"), plan.files.map { it.relativePath })
        assertEquals(listOf("$save/Set/a.bin", "$save/Set/c.bin"), plan.files.map { it.sourcePath })
        assertEquals(40L, plan.totalBytes)
    }

    @Test fun refusesIncompleteMissingAndUnreachableTorrents() = runTest {
        catalog.progress = 0.99
        assertEquals(ExportFailure.NOT_COMPLETE, failure())
        catalog.progress = 1.0; catalog.hasMetadata = false
        assertEquals(ExportFailure.NOT_COMPLETE, failure())
        catalog.hasMetadata = true
        catalog.files = catalog.files.map { if (it.index == 2) it.copy(progress = 0.5) else it }
        assertEquals(ExportFailure.NOT_COMPLETE, failure())
        assertEquals(ExportFailure.TORRENT_NOT_FOUND, failure("f".repeat(40)))
        assertEquals(ExportFailure.TORRENT_NOT_FOUND, failure("../etc"))
        catalog.error = ApiError.EngineDown
        assertEquals(ExportFailure.ENGINE_UNAVAILABLE, failure())
    }

    @Test fun refusesUnsafeEngineNames() = runTest {
        for (name in listOf("Set/../../escape", "/abs", "Set//a", "Set/./a", "Set\\a", "a\u0000b")) {
            catalog.files = listOf(TorrentFile(0, name, 1, 1.0, 1, 1.0, listOf(0, 0)))
            assertEquals(name, ExportFailure.INVALID_SOURCE, failure())
        }
    }

    @Test fun appOwnedFilesResolvesOnlyInsideRootsWithoutSymlinks() {
        val root = temp.newFolder("root")
        val outside = temp.newFolder("outside").also { File(it, "secret").writeText("x") }
        File(root, "Set").mkdirs()
        File(root, "Set/a.bin").writeText("a")
        Files.createSymbolicLink(File(root, "Set/link").toPath(), File(outside, "secret").toPath())
        val files = AppOwnedFiles { listOf(root.canonicalPath) }
        val base = root.canonicalPath

        assertEquals("$base/Set/a.bin", files.resolve(base, "Set/a.bin"))
        assertEquals(1L, files.length("$base/Set/a.bin"))
        assertEquals(-1L, files.length("$base/Set"))
        assertNull(files.resolve(base, "Set/link"))
        assertNull(files.resolve(base, "Set/../../outside/secret"))
        assertNull(files.resolve(outside.canonicalPath, "secret"))
        assertNull(files.resolve("$base/", "Set/a.bin"))
        assertNull(files.resolve("relative", "Set/a.bin"))
    }

    @Test fun runnerReportsPlanningFailuresAndSuccessCounts() = runTest {
        val tree = FakeTree()
        val io = StandardTestDispatcher(testScheduler)
        val runner = ExportRunner(planner, TorrentExporter(FakeSource(content.mapKeys { "$save/${it.key}" }), io))
        tree.put("Set/b.bin", byteArrayOf(0))
        assertEquals(ExportState.Succeeded(2, 1, 40), runner.run(catalog.hash, tree, ConflictPolicy.SKIP))
        catalog.progress = 0.5
        assertEquals(ExportState.Failed(ExportFailure.NOT_COMPLETE), runner.run(catalog.hash, tree))
    }

    @Test fun workDataRoundTripsEveryState() {
        val states = listOf(ExportState.Idle, ExportState.Queued, ExportState.Cancelled,
            ExportState.Running(ExportProgress(ExportPhase.VERIFYING, 2, 3, 5_000_000_000, 6_000_000_000, 7_000_000_000, 8_000_000_000)),
            ExportState.Succeeded(3, 1, 5_000_000_000), ExportState.Failed(ExportFailure.PERMISSION_REVOKED, 2))
        states.forEach { assertEquals(it, ExportWorkData.decode(ExportWorkData.encode(it))) }
        assertNull(ExportWorkData.decode(emptyMap()))
        assertEquals(ExportState.Failed(ExportFailure.IO), ExportWorkData.decode(mapOf("export.state" to "failed", "export.failure" to "NEW")))
    }

    @Test fun workInfoMapsToScreenState() {
        val running = ExportWorkData.encode(ExportState.Running(ExportProgress(ExportPhase.COPYING, 1, 2, 3, 4, 5, 6)))
        val failed = ExportWorkData.encode(ExportState.Failed(ExportFailure.DESTINATION_UNAVAILABLE, 1))
        assertEquals(ExportState.Idle, exportState(null, emptyMap(), emptyMap()))
        assertEquals(ExportState.Queued, exportState(WorkInfo.State.ENQUEUED, emptyMap(), emptyMap()))
        assertEquals(ExportState.Running(ExportProgress(ExportPhase.PREPARING)), exportState(WorkInfo.State.RUNNING, emptyMap(), emptyMap()))
        assertEquals(ExportWorkData.decode(running), exportState(WorkInfo.State.RUNNING, running, emptyMap()))
        assertEquals(ExportWorkData.decode(failed), exportState(WorkInfo.State.FAILED, emptyMap(), failed))
        assertEquals(ExportState.Failed(ExportFailure.IO), exportState(WorkInfo.State.FAILED, emptyMap(), emptyMap()))
        assertEquals(ExportState.Cancelled, exportState(WorkInfo.State.CANCELLED, emptyMap(), emptyMap()))
        assertTrue(exportState(WorkInfo.State.SUCCEEDED, emptyMap(),
            ExportWorkData.encode(ExportState.Succeeded(1, 0, 9))) is ExportState.Succeeded)
    }
}
