// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data

import android.content.ContentResolver
import android.provider.OpenableColumns
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.qbittorrent.android.ui.add.StagedContent

/** Display names are shown, never used as paths: separators and control characters are removed. */
fun sanitizeDisplayName(name: String?): String =
    name.orEmpty().filterNot { it == '/' || it == '\\' || it.isISOControl() }.trim().take(120).ifEmpty { "torrent" }

/** Copies a granted `content://` URI into [staging] on the IO dispatcher; other schemes are refused. */
suspend fun stageContentUri(resolver: ContentResolver, staging: TorrentStaging, uriString: String): StagedContent =
    withContext(Dispatchers.IO) {
        val uri = uriString.toUri()
        if (uri.scheme != ContentResolver.SCHEME_CONTENT)
            return@withContext StagedContent(TorrentStaging.Result.Rejected(InputRejection.UNSUPPORTED_INTENT), "")
        var name: String? = null
        var size: Long? = null
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 && !cursor.isNull(it) }
                        ?.let { name = cursor.getString(it) }
                    cursor.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !cursor.isNull(it) }
                        ?.let { size = cursor.getLong(it).takeIf { s -> s >= 0 } }
                }
            }
        } catch (_: SecurityException) {
            return@withContext StagedContent(TorrentStaging.Result.Rejected(InputRejection.FILE_UNREADABLE), "")
        } catch (_: IllegalArgumentException) {
            // Providers without OpenableColumns; the bounded copy still applies.
        }
        StagedContent(staging.stage(size) { resolver.openInputStream(uri) }, sanitizeDisplayName(name))
    }
