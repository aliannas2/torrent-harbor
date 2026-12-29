// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.downloads

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.qbittorrent.android.data.DownloadRoot

class DownloadDocumentsTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun publicAndAppExternalRootsHaveDifferentDocumentIds() {
        val public = temp.newFolder("public").canonicalFile
        val external = temp.newFolder("external").canonicalFile
        val publicFile = File(public, "public.txt").apply { writeText("public") }
        val externalFile = File(external, "external.txt").apply { writeText("external") }
        val documents = DownloadDocuments {
            listOf(DownloadRoot(true, public.path, publicDownloads = true), DownloadRoot(true, external.path))
        }

        assertEquals("public/public.txt", documents.idFor(publicFile))
        assertEquals("external/external.txt", documents.idFor(externalFile))
        assertEquals(listOf("public", "external"), documents.children(DOWNLOADS_ROOT))
    }

    @Test fun documentIdsContainOnlyExactRelativePaths() {
        val root = temp.newFolder("downloads").canonicalFile
        val original = File(root, "title/film.mp4").apply { parentFile!!.mkdir(); writeText("fixture") }
        val sibling = temp.newFolder("downloads-sibling").canonicalFile
        val privateFile = File(sibling, "credentials").apply { writeText("private") }
        val documents = DownloadDocuments { listOf(DownloadRoot(true, root.path)) }
        assertEquals("external/title/film.mp4", documents.idFor(original))
        assertEquals(original, documents.resolve("external/title/film.mp4"))
        listOf(
            "../credentials", "external/../downloads-sibling/credentials", "external/title/../title/film.mp4",
            "/etc/passwd", "external//etc/passwd", "external/title//film.mp4", "external/title/./film.mp4",
            "external/title\\film.mp4", "external/title/film.mp4/", "external/title/film.mp4\u0000",
        ).forEach { assertNull(it, documents.resolve(it)) }
        assertNull(documents.idFor(privateFile))
        assertNull(documents.idFor(File(root, "title/../title/film.mp4")))
    }

    @Test fun listingOmitsSymlinksAndBuildsBreadcrumbs() {
        val root = temp.newFolder("downloads").canonicalFile
        val profile = temp.newFolder("engine").canonicalFile
        val media = File(root, "title").apply { mkdir() }
        val film = File(media, "film.MP4").apply { writeText("fixture") }
        val credentials = File(profile, "credentials").apply { writeText("private") }
        Files.createSymbolicLink(File(root, "engine").toPath(), profile.toPath())
        Files.createSymbolicLink(File(media, "leak").toPath(), credentials.toPath())
        Files.createSymbolicLink(File(media, "alias").toPath(), film.toPath())
        val documents = DownloadDocuments { listOf(DownloadRoot(false, root.path)) }
        assertEquals(listOf("internal"), documents.children(DOWNLOADS_ROOT))
        assertEquals(listOf("internal/title"), documents.children("internal"))
        assertEquals(listOf("internal/title/film.MP4"), documents.children("internal/title"))
        assertTrue(documents.children("internal/title/film.MP4").isEmpty())
        assertNull(documents.resolve("internal/engine/credentials"))
        assertNull(documents.resolve("internal/title/leak"))
        assertNull(documents.idFor(File(media, "alias")))
        assertEquals(listOf(DOWNLOADS_ROOT, "internal", "internal/title", "internal/title/film.MP4"),
            documents.ancestors("internal/title/film.MP4"))
    }

    @Test fun removedVolumeInvalidatesExistingIdsEvenWithFilesStillPresent() {
        val removable = temp.newFolder("external").canonicalFile
        val internal = temp.newFolder("internal").canonicalFile
        val file = File(removable, "movie.mp4").apply { writeText("fixture") }
        var roots = listOf(DownloadRoot(true, removable.path), DownloadRoot(false, internal.path))
        val documents = DownloadDocuments { roots }
        val id = documents.idFor(file)!!
        roots = roots.filterNot { it.external }
        assertNull(documents.resolve(id))
        assertNull(documents.idFor(file))
        assertNull(documents.ancestors(id))
        assertEquals(listOf("internal"), documents.children(DOWNLOADS_ROOT))
    }

    @Test fun mimeUsesCaseInsensitiveExtensionWithBinaryFallback() {
        val mimeMap = mapOf("mp4" to "video/mp4", "txt" to "text/plain", "jpeg" to "image/jpeg")
        assertEquals("video/mp4", downloadMimeType("some.file.MP4", mimeMap::get))
        assertEquals("text/plain", downloadMimeType("notes.txt", mimeMap::get))
        assertEquals("image/jpeg", downloadMimeType("photo.JpEg", mimeMap::get))
        listOf("README", "file.", "unknown.xyz").forEach {
            assertEquals("application/octet-stream", downloadMimeType(it, mimeMap::get))
        }
    }
}
