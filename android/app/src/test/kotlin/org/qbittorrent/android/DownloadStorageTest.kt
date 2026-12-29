// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.qbittorrent.android.data.*
import org.qbittorrent.android.engine.EngineConfigWriter
import org.qbittorrent.android.engine.EngineFailure
import org.qbittorrent.android.engine.FailureReason

class DownloadStorageTest {
    @get:Rule val temp = TemporaryFolder()
    private val publicDownloads = DownloadRoot(true, "/public/Download/Torrent Harbor", publicDownloads = true)
    private val external = DownloadRoot(true, "/external/downloads")
    private val internal = DownloadRoot(false, "/internal/downloads")

    @Test fun freshProfilePrefersPublicDownloadsThenAppStorageFallbacks() {
        assertEquals(publicDownloads, resolveDownloadStorage(null, null, listOf(publicDownloads, external, internal)).availableSelection)
        assertEquals(external, resolveDownloadStorage(null, null, listOf(internal, external)).availableSelection)
        assertEquals(internal, resolveDownloadStorage(null, null, listOf(internal)).availableSelection)
        assertNull(resolveDownloadStorage(null, null, emptyList()).availableSelection)
    }

    @Test fun previousProfileAndExplicitSelectionSurviveAvailabilityChanges() {
        val ini = "[BitTorrent]\nSession\\DefaultSavePath=\"${internal.path}/\"\n"
        val profile = configuredDownloadPath(ini)
        assertEquals(internal, resolveDownloadStorage(null, profile, listOf(external, internal)).availableSelection)
        val absent = resolveDownloadStorage(external.path, profile, listOf(internal))
        assertEquals(external.path, absent.selected)
        assertNull(absent.availableSelection)
        assertEquals(external, resolveDownloadStorage(absent.selected, profile, listOf(external, internal)).availableSelection)
        assertEquals(internal, resolveDownloadStorage(internal.path, external.path, listOf(external, internal)).availableSelection)
        assertNull(resolveDownloadStorage(null, "/unapproved", listOf(external, internal)).availableSelection)
    }

    @Test fun legacyAppRootMigratesToPublicDownloadsUnlessSelectionIsExplicit() {
        val roots = listOf(publicDownloads, external, internal)

        assertEquals(publicDownloads.path, resolveDownloadStorage(external.path, null, roots).selected)
        assertEquals(publicDownloads.path, resolveDownloadStorage(null, internal.path, roots).selected)
        assertEquals(external.path, resolveDownloadStorage(external.path, null, roots, explicit = true).selected)
        assertEquals(external.path, resolveDownloadStorage(external.path, null, listOf(external, internal)).selected)
        assertEquals(StoredDownloadSelection(external.path, true), decodeDownloadSelection("user:${external.path}"))
        assertEquals(StoredDownloadSelection(external.path, false), decodeDownloadSelection(external.path))
    }

    @Test fun catalogAndMutationValidationRejectSymlinksForeignPathsAndFiles() {
        val parent = temp.newFolder("files").canonicalFile
        val outside = temp.newFolder("outside").canonicalFile
        val root = checkNotNull(writableDownloads(parent, false)).path
        File(root, "not-directory").writeText("fixture")
        Files.createSymbolicLink(File(root, "escape").toPath(), outside.toPath())
        assertTrue(approvedDownloadPath(root, listOf(root), false))
        assertTrue(approvedDownloadPath("$root/folder", listOf(root), true))
        for (invalid in listOf("$root/escape", "$root/../outside", "$root/not-directory", "$root-other",
            "$root//folder", "$root/folder/nested", "content://fixture", outside.path)) {
            assertFalse(approvedDownloadPath(invalid, listOf(root), true))
        }
        val fakeParent = temp.newFolder("fake").canonicalFile
        Files.createSymbolicLink(File(fakeParent, "downloads").toPath(), outside.toPath())
        assertNull(writableDownloads(fakeParent, true))
    }

    @Test fun publicDownloadRootMustBeWritableAndNotASymlink() {
        val downloads = temp.newFolder("public-downloads").canonicalFile
        val root = File(downloads, "Torrent Harbor")
        assertEquals(DownloadRoot(true, root.path, publicDownloads = true),
            writableDownloadDirectory(root, external = true, publicDownloads = true))

        val outside = temp.newFolder("outside").canonicalFile
        val linked = File(downloads, "linked")
        Files.createSymbolicLink(linked.toPath(), outside.toPath())
        assertNull(writableDownloadDirectory(linked, external = true, publicDownloads = true))
    }

    @Test fun writerRequiresTheExactApprovedRoot() {
        val privateRoot = temp.newFolder("private").canonicalFile
        val filesRoot = temp.newFolder("files").canonicalFile
        val approved = File(filesRoot, "downloads")
        val config = EngineConfigWriter(privateRoot, listOf(approved))
        for (rejected in listOf(File(approved, "child"), filesRoot, File(filesRoot, "downloads-other"))) {
            try {
                config.write(File(privateRoot, "engine"), rejected, 8000, "a".repeat(16))
                fail("Unexpected root accepted")
            } catch (failure: EngineFailure) { assertEquals(FailureReason.INVALID_PATH, failure.reason) }
        }
        assertFalse(approved.exists())
    }
}
