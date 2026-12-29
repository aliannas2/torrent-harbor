// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.downloads

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Path
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.webkit.MimeTypeMap
import java.io.FileNotFoundException
import org.qbittorrent.android.QbtApplication
import org.qbittorrent.android.R

class DownloadsProvider : DocumentsProvider() {
    private val app get() = requireNotNull(context).applicationContext as QbtApplication
    private val documents = DownloadDocuments { app.downloadStorage.roots(create = false) }

    override fun onCreate() = true

    override fun queryRoots(projection: Array<out String>?): Cursor =
        MatrixCursor(projection ?: rootColumns).apply {
            newRow()
                .add(Root.COLUMN_ROOT_ID, DOWNLOADS_ROOT)
                .add(Root.COLUMN_DOCUMENT_ID, DOWNLOADS_ROOT)
                .add(Root.COLUMN_TITLE, app.getString(R.string.downloads_provider_title))
                .add(Root.COLUMN_ICON, R.mipmap.ic_torrent_harbor)
                .add(Root.COLUMN_FLAGS, Root.FLAG_LOCAL_ONLY or Root.FLAG_SUPPORTS_IS_CHILD)
        }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor =
        MatrixCursor(projection ?: documentColumns).apply { addDocument(documentId) }

    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor {
        if (parentDocumentId != DOWNLOADS_ROOT && documents.resolve(parentDocumentId)?.isDirectory != true)
            throw FileNotFoundException()
        return MatrixCursor(projection ?: documentColumns).apply {
            documents.children(parentDocumentId).forEach { id ->
                // A transfer or volume can disappear after it was listed.
                try { addDocument(id) } catch (_: FileNotFoundException) { }
            }
        }
    }

    override fun getDocumentType(documentId: String): String {
        if (documentId == DOWNLOADS_ROOT) return Document.MIME_TYPE_DIR
        val file = documents.resolve(documentId) ?: throw FileNotFoundException()
        return if (file.isDirectory) Document.MIME_TYPE_DIR else mimeType(file.name)
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean =
        documents.ancestors(documentId)?.dropLast(1)?.contains(parentDocumentId) == true

    // DocumentsUI asks for breadcrumbs when opening a document URI directly.
    override fun findDocumentPath(parentDocumentId: String?, childDocumentId: String): Path {
        val path = documents.ancestors(childDocumentId) ?: throw FileNotFoundException()
        if (parentDocumentId == null) return Path(DOWNLOADS_ROOT, path)
        val start = path.indexOf(parentDocumentId)
        if (start < 0) throw FileNotFoundException()
        return Path(null, path.drop(start))
    }

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException()
        signal?.throwIfCanceled()
        val file = documents.resolve(documentId)?.takeIf { it.isFile } ?: throw FileNotFoundException()
        try {
            val fd = Os.open(file.path, OsConstants.O_RDONLY or OsConstants.O_NOFOLLOW or OsConstants.O_NONBLOCK, 0)
            try {
                val descriptor = ParcelFileDescriptor.dup(fd)
                try {
                    // Check the opened inode's path too, in case a parent was replaced after lookup.
                    if (!OsConstants.S_ISREG(Os.fstat(fd).st_mode) ||
                        Os.readlink("/proc/self/fd/${descriptor.fd}") != file.path ||
                        documents.resolve(documentId) != file) throw FileNotFoundException()
                    return descriptor
                } catch (failure: Exception) {
                    descriptor.close()
                    throw failure
                }
            } finally {
                Os.close(fd)
            }
        } catch (failure: ErrnoException) {
            throw FileNotFoundException().also { it.initCause(failure) }
        }
    }

    private fun MatrixCursor.addDocument(id: String) {
        val file = if (id == DOWNLOADS_ROOT) null else documents.resolve(id) ?: throw FileNotFoundException()
        val name = when (id) {
            DOWNLOADS_ROOT -> app.getString(R.string.downloads_provider_title)
            "public" -> app.getString(R.string.storage_public_downloads)
            "external" -> app.getString(R.string.storage_external)
            "internal" -> app.getString(R.string.storage_internal)
            else -> requireNotNull(file).name
        }
        val directory = file == null || file.isDirectory
        newRow()
            .add(Document.COLUMN_DOCUMENT_ID, id)
            .add(Document.COLUMN_DISPLAY_NAME, name)
            .add(Document.COLUMN_MIME_TYPE, if (directory) Document.MIME_TYPE_DIR else mimeType(name))
            .add(Document.COLUMN_FLAGS, 0)
            .add(Document.COLUMN_SIZE, file?.takeUnless { directory }?.length())
            .add(Document.COLUMN_LAST_MODIFIED, file?.lastModified()?.takeIf { it > 0 })
    }

    companion object {
        private val rootColumns = arrayOf(Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE,
            Root.COLUMN_ICON, Root.COLUMN_FLAGS)
        private val documentColumns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_FLAGS, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
    }
}

internal fun mimeType(name: String): String =
    downloadMimeType(name, MimeTypeMap.getSingleton()::getMimeTypeFromExtension)
