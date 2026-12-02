// SPDX-License-Identifier: GPL-3.0-or-later
@file:OptIn(ExperimentalCoroutinesApi::class)

package org.qbittorrent.android.data.export

import java.io.IOException
import java.security.MessageDigest
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TorrentExporterTest {
    private val save = "/data/app/downloads"
    private val album = mapOf(
        "Album/cd1/01.flac" to Pattern(1, 300_000),
        "Album/cd1/02.flac" to Pattern(2, 70_001),
        "Album/cover.jpg" to Pattern(3, 4_096),
        "Album/empty.txt" to Pattern(4, 0),
    )

    private fun plan(files: Map<String, Pattern>) = ExportPlan("a".repeat(40),
        files.keys.mapIndexed { index, name -> PlannedFile(index, name, "$save/$name", files.getValue(name).length) })

    private fun exporter(scope: TestScope, files: Map<String, Pattern>, buffer: Int = 16 * 1024) =
        TorrentExporter(FakeSource(files.mapKeys { "$save/${it.key}" }), StandardTestDispatcher(scope.testScheduler), buffer)

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test fun copiesMultiFileLayoutAndVerifiesEveryFile() = runTest {
        val tree = FakeTree()
        val seen = mutableListOf<ExportProgress>()
        val outcome = exporter(this, album).export(plan(album), tree) { seen += it }

        assertTrue(outcome is ExportOutcome.Completed)
        assertEquals(listOf("Album/", "Album/cd1/", "Album/cd1/01.flac", "Album/cd1/02.flac", "Album/cover.jpg",
            "Album/empty.txt"), tree.listing())
        album.forEach { (path, content) -> assertArrayEquals(path, content.bytes(), tree.find(path)!!.bytes) }
        val exported = outcome.summary.exported
        assertEquals(album.keys.toList(), exported.map { it.destinationPath })
        album.values.zip(exported).forEach { (content, file) -> assertEquals(sha256(content.bytes()), file.sha256) }
        assertEquals(sha256(ByteArray(0)), exported.last().sha256)
        assertEquals(0L, tree.find("Album/empty.txt")!!.bytes.size.toLong())
        assertTrue("no temporary names remain", tree.listing().none { "th-export" in it })
        val copying = seen.filter { it.phase == ExportPhase.COPYING }.map { it.doneBytes }
        assertEquals(copying.sorted(), copying)
        assertEquals(374_097L, seen.last().totalBytes)
        assertEquals(374_097L, copying.last())
    }

    @Test fun cancelMidFileRemovesOnlyThePartialFile() = runTest {
        val tree = FakeTree()
        lateinit var job: Job
        var outcome: ExportOutcome? = null
        job = launch {
            outcome = exporter(this@runTest, album).export(plan(album), tree) {
                if (it.phase == ExportPhase.COPYING && it.fileIndex == 1 && it.fileBytes >= 32 * 1024) job.cancel()
            }
        }
        advanceUntilIdle()

        assertTrue(job.isCancelled)
        assertNull(outcome)
        assertEquals(listOf("Album/", "Album/cd1/", "Album/cd1/01.flac"), tree.listing())
        assertEquals(listOf("th-export-1.partial"), tree.deleted)
        assertArrayEquals(album.getValue("Album/cd1/01.flac").bytes(), tree.find("Album/cd1/01.flac")!!.bytes)
    }

    @Test fun runnerRethrowsCancellation() = runTest {
        val tree = FakeTree()
        val catalog = FakeCatalog(save, album)
        val runner = ExportRunner(ExportPlanner(catalog, FakeSource(album.mapKeys { "$save/${it.key}" })), exporter(this, album))
        lateinit var job: Job
        var thrown: Throwable? = null
        job = launch {
            try { runner.run(catalog.hash, tree) { if (it.fileIndex == 2) job.cancel() } }
            catch (error: CancellationException) { thrown = error }
        }
        advanceUntilIdle()
        assertTrue(thrown is CancellationException)
        assertFalse(tree.listing().any { "cover" in it || "th-export" in it })
    }

    @Test fun permissionRevokedMidCopyFailsWithChooseDestination() = runTest {
        val tree = FakeTree()
        tree.onWrite = { written -> if (written >= 320_000) tree.status = DestinationStatus.PERMISSION_REVOKED }
        val outcome = exporter(this, album).export(plan(album), tree)

        outcome as ExportOutcome.Failed
        assertEquals(ExportFailure.PERMISSION_REVOKED, outcome.failure)
        assertEquals(ExportRecovery.CHOOSE_DESTINATION, outcome.failure.recovery)
        assertEquals(listOf("Album/cd1/01.flac"), outcome.summary.exported.map { it.relativePath })
    }

    @Test fun revokedOrMissingDestinationFailsBeforeCopying() = runTest {
        for ((status, failure) in listOf(DestinationStatus.PERMISSION_REVOKED to ExportFailure.PERMISSION_REVOKED,
            DestinationStatus.UNAVAILABLE to ExportFailure.DESTINATION_UNAVAILABLE)) {
            val tree = FakeTree().also { it.status = status }
            val outcome = exporter(this, album).export(plan(album), tree) as ExportOutcome.Failed
            assertEquals(failure, outcome.failure)
            assertTrue(outcome.summary.exported.isEmpty())
        }
    }

    @Test fun volumeRemovedMidCopyOffersRetryOrAnotherDestination() = runTest {
        val tree = FakeTree()
        tree.onWrite = { written ->
            if (written >= 100_000) { tree.status = DestinationStatus.UNAVAILABLE; throw IOException("EIO") }
        }
        val outcome = exporter(this, album).export(plan(album), tree) as ExportOutcome.Failed
        assertEquals(ExportFailure.DESTINATION_UNAVAILABLE, outcome.failure)
        assertEquals(ExportRecovery.RETRY_OR_CHOOSE_DESTINATION, outcome.failure.recovery)
        assertTrue(outcome.summary.exported.isEmpty())
    }

    @Test fun fullVolumeAndReportedSpaceMapToInsufficientSpace() = runTest {
        val small = FakeTree().also { it.available = 1_000 }
        assertEquals(ExportFailure.INSUFFICIENT_SPACE,
            (exporter(this, album).export(plan(album), small) as ExportOutcome.Failed).failure)
        assertTrue(small.listing().isEmpty())

        val full = FakeTree().also { tree -> tree.onWrite = { if (it > 0) throw IOException("write failed: ENOSPC (No space left on device)") } }
        assertEquals(ExportFailure.INSUFFICIENT_SPACE,
            (exporter(this, album).export(plan(album), full) as ExportOutcome.Failed).failure)
        assertTrue(full.listing().none { "th-export" in it })
    }

    @Test fun keepBothSuffixesConflictingFolderAndFileCaseInsensitively() = runTest {
        val tree = FakeTree()
        tree.put("album/old.txt", byteArrayOf(9))
        tree.put("Single.BIN", byteArrayOf(7))
        val single = mapOf("single.bin" to Pattern(5, 1_000))
        exporter(this, album).export(plan(album), tree)
        exporter(this, single).export(plan(single), tree)
        exporter(this, single).export(plan(single), tree)

        assertTrue("Album (1)/cd1/01.flac" in tree.listing())
        assertEquals(listOf("old.txt"), tree.find("album")!!.children.map { it.name })
        assertArrayEquals(byteArrayOf(7), tree.find("Single.BIN")!!.bytes)
        assertArrayEquals(single.getValue("single.bin").bytes(), tree.find("single (1).bin")!!.bytes)
        assertArrayEquals(single.getValue("single.bin").bytes(), tree.find("single (2).bin")!!.bytes)
    }

    @Test fun skipLeavesExistingFilesAndMergesFolders() = runTest {
        val tree = FakeTree()
        tree.put("Album/cover.jpg", byteArrayOf(1, 2, 3))
        val outcome = exporter(this, album).export(plan(album), tree, ConflictPolicy.SKIP) as ExportOutcome.Completed

        assertEquals(listOf("Album/cover.jpg"), outcome.summary.skipped)
        assertEquals(3, outcome.summary.exported.size)
        assertArrayEquals(byteArrayOf(1, 2, 3), tree.find("Album/cover.jpg")!!.bytes)
        assertTrue(tree.listing().none { "(1)" in it })
    }

    @Test fun replaceSwapsTheOldFileOnlyAfterVerification() = runTest {
        val tree = FakeTree()
        tree.put("Album/cover.jpg", byteArrayOf(1, 2, 3))
        exporter(this, album).export(plan(album), tree, ConflictPolicy.REPLACE) as ExportOutcome.Completed
        assertArrayEquals(album.getValue("Album/cover.jpg").bytes(), tree.find("Album/cover.jpg")!!.bytes)
        assertEquals(1, tree.listing().count { "cover" in it })

        val failing = FakeTree().also { tree -> tree.corrupt = { it == "th-export-2.partial" } }
        val kept = failing.put("Album/cover.jpg", byteArrayOf(1, 2, 3))
        val outcome = exporter(this, album).export(plan(album), failing, ConflictPolicy.REPLACE) as ExportOutcome.Failed
        assertEquals(ExportFailure.VERIFICATION_FAILED, outcome.failure)
        assertEquals(2, outcome.summary.exported.size)
        assertArrayEquals(byteArrayOf(1, 2, 3), kept.bytes)
        assertEquals(listOf("Album/", "Album/cd1/", "Album/cd1/01.flac", "Album/cd1/02.flac", "Album/cover.jpg"), failing.listing())
    }

    @Test fun providerWithoutRenameWritesFinalNamesDirectly() = runTest {
        val tree = FakeTree(supportsRename = false)
        tree.put("Album/cover.jpg", byteArrayOf(1))
        val outcome = exporter(this, album).export(plan(album), tree) as ExportOutcome.Completed

        assertEquals("Album (1)/cover.jpg", outcome.summary.exported[2].destinationPath)
        assertTrue(tree.listing().none { "th-export" in it })
        assertArrayEquals(album.getValue("Album/cd1/02.flac").bytes(), tree.find("Album (1)/cd1/02.flac")!!.bytes)
    }

    @Test fun corruptedCopyFailsVerificationAndIsRemoved() = runTest {
        val tree = FakeTree().also { it.corrupt = { true } }
        val outcome = exporter(this, album).export(plan(album), tree) as ExportOutcome.Failed
        assertEquals(ExportFailure.VERIFICATION_FAILED, outcome.failure)
        assertEquals(listOf("Album/", "Album/cd1/"), tree.listing())
    }

    @Test fun changedOrMissingSourceFailsAsSourceUnavailable() = runTest {
        val source = FakeSource(album.mapKeys { "$save/${it.key}" })
        source.lengthOverride["$save/Album/cover.jpg"] = 4_095
        val dispatcher = StandardTestDispatcher(testScheduler)
        val changed = TorrentExporter(source, dispatcher).export(plan(album), FakeTree()) as ExportOutcome.Failed
        assertEquals(ExportFailure.SOURCE_UNAVAILABLE, changed.failure)
        assertEquals(2, changed.summary.exported.size)

        source.lengthOverride.clear(); source.failOpen = true
        val tree = FakeTree()
        val gone = TorrentExporter(source, dispatcher).export(plan(album), tree) as ExportOutcome.Failed
        assertEquals(ExportFailure.SOURCE_UNAVAILABLE, gone.failure)
        assertTrue(tree.listing().none { "th-export" in it })
    }

    /**
     * 2.25 GiB (above Int.MAX_VALUE) plus a zero-byte file; content is compared while written, not stored.
     * Hashing that much is real CPU time (about 40 s), so the whole-test deadline is raised for parallel runs.
     */
    @Test fun multiGibFileIsStreamedAndVerified() = runTest(timeout = 5.minutes) {
        val big = Pattern(42, 9L * 1024 * 1024 * 1024 / 4)
        val files = mapOf("Big/disc.iso" to big, "Big/zero" to Pattern(6, 0))
        val tree = FakeTree(largeContent = big)
        var maxDone = 0L
        val outcome = exporter(this, files, buffer = 1024 * 1024).export(plan(files), tree) { maxDone = maxOf(maxDone, it.doneBytes) }

        outcome as ExportOutcome.Completed
        val iso = tree.find("Big/disc.iso")!!
        assertEquals(big.length, iso.largeLength)
        assertTrue("written bytes match the source pattern", iso.largeIntact)
        assertEquals(big.length, outcome.summary.exported[0].size)
        assertEquals(64, outcome.summary.exported[0].sha256.length)
        assertEquals(0L, outcome.summary.exported[1].size)
        assertEquals(big.length, maxDone)
        assertTrue(big.length > Int.MAX_VALUE)
    }
}
