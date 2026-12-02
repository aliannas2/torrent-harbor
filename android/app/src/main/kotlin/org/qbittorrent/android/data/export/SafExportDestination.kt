// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.export

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream

/**
 * A persisted `ACTION_OPEN_DOCUMENT_TREE` grant, accessed only through DocumentsContract and
 * ContentResolver streams. The tree URI is never converted into a filesystem path.
 */
class SafExportDestination(context: Context, private val tree: Uri) : ExportDestination {
    private val resolver: ContentResolver = context.contentResolver
    private val rootUri = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    override fun status(): DestinationStatus {
        if (!hasPersistedGrant(resolver, tree)) return DestinationStatus.PERMISSION_REVOKED
        return try {
            resolver.query(rootUri, arrayOf(Document.COLUMN_DOCUMENT_ID), null, null, null)?.use {
                if (it.moveToFirst()) DestinationStatus.OK else DestinationStatus.UNAVAILABLE
            } ?: DestinationStatus.UNAVAILABLE
        } catch (_: SecurityException) { DestinationStatus.PERMISSION_REVOKED
        } catch (_: Exception) { DestinationStatus.UNAVAILABLE }
    }

    override fun root(): DocRef = describe(rootUri)

    override fun children(directory: DocRef): List<DocRef> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, directory.id)
        return resolver.query(uri, PROJECTION, null, null, null)?.use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.toDocRef()) }
        } ?: throw FileNotFoundException("Destination listing unavailable")
    }

    override fun createDirectory(parent: DocRef, name: String) = create(parent, Document.MIME_TYPE_DIR, name)
    override fun createFile(parent: DocRef, name: String) = create(parent, "application/octet-stream", name)

    override fun openOutput(file: DocRef): OutputStream =
        resolver.openOutputStream(uri(file), "w") ?: throw FileNotFoundException("Destination file unavailable")

    override fun openInput(file: DocRef): InputStream =
        resolver.openInputStream(uri(file)) ?: throw FileNotFoundException("Destination file unavailable")

    override fun delete(document: DocRef): Boolean = DocumentsContract.deleteDocument(resolver, uri(document))

    override fun rename(document: DocRef, name: String): DocRef? {
        if (!document.canRename) return null
        val renamed = DocumentsContract.renameDocument(resolver, uri(document), name)
        return describe(renamed ?: uri(document))
    }

    /** DocumentsContract exposes free space per root, not per tree; providers vary, so this is not guessed. */
    override fun availableBytes(): Long? = null

    private fun uri(document: DocRef) = DocumentsContract.buildDocumentUriUsingTree(tree, document.id)

    private fun create(parent: DocRef, mime: String, name: String): DocRef {
        val created = DocumentsContract.createDocument(resolver, uri(parent), mime, name)
            ?: throw FileNotFoundException("Destination refused create")
        return describe(created)
    }

    private fun describe(uri: Uri): DocRef = resolver.query(uri, PROJECTION, null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.toDocRef() else null
    } ?: throw FileNotFoundException("Destination document unavailable")

    private fun android.database.Cursor.toDocRef(): DocRef {
        val flags = getInt(3)
        return DocRef(getString(0), getString(1).orEmpty(), getString(2) == Document.MIME_TYPE_DIR,
            canRename = flags and Document.FLAG_SUPPORTS_RENAME != 0)
    }

    companion object {
        private val PROJECTION = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_FLAGS)
        const val GRANT_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        fun hasPersistedGrant(resolver: ContentResolver, tree: Uri) = resolver.persistedUriPermissions.any {
            it.uri == tree && it.isReadPermission && it.isWritePermission
        }
    }
}
