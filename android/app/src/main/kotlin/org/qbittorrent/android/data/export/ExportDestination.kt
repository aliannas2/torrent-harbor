// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.export

import java.io.InputStream
import java.io.OutputStream

/** A document in the destination tree. [id] is opaque to the exporter. */
data class DocRef(val id: String, val name: String, val isDirectory: Boolean, val canRename: Boolean = false)

enum class DestinationStatus { OK, PERMISSION_REVOKED, UNAVAILABLE }

/**
 * The user-chosen export tree. The Android implementation is [SafExportDestination]; JVM tests use
 * an in-memory provider. Any call may throw IOException, SecurityException or a provider runtime
 * exception. The exporter then asks [status] to classify the failure. Names given to create/rename
 * are display names; providers may adjust them and the returned [DocRef.name] is authoritative.
 */
interface ExportDestination {
    fun status(): DestinationStatus
    fun root(): DocRef
    fun children(directory: DocRef): List<DocRef>
    fun createDirectory(parent: DocRef, name: String): DocRef
    fun createFile(parent: DocRef, name: String): DocRef
    fun openOutput(file: DocRef): OutputStream
    fun openInput(file: DocRef): InputStream
    fun delete(document: DocRef): Boolean
    /** Null when the provider cannot rename this document. */
    fun rename(document: DocRef, name: String): DocRef?
    /** Free bytes on the destination volume, or null when the provider does not report them. */
    fun availableBytes(): Long?
}
