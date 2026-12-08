// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.downloads

import java.io.File
import org.qbittorrent.android.api.model.TorrentSummary

/**
 * Pinned TorrentImpl::contentPath() reports a single file, a multifile root directory,
 * or the actual storage directory for a flat multifile torrent.
 */
internal val TorrentSummary.singleDownloadPath: String?
    get() = contentPath?.takeIf { it.isNotEmpty() && it != rootPath && it != savePath && it != downloadPath }

internal val TorrentSummary.downloadFolderPath: String
    get() = singleDownloadPath?.let { File(it).parent }
        ?: contentPath?.takeIf { it.isNotEmpty() }
        ?: savePath

internal fun TorrentSummary.downloadedFilePath(relativePath: String): String? {
    val segments = relativePath.split('/')
    if (segments.any { it.isEmpty() || it == "." || it == ".." || it.any { char -> char == '\\' || char.code < 32 } })
        return null
    singleDownloadPath?.let { return it.takeIf { path -> path.endsWith("/$relativePath") } }

    val root = rootPath?.takeIf { it.isNotEmpty() }?.let(::File)
    if (root != null) {
        if (segments.size < 2 || segments.first() != root.name) return null
        return File(root, segments.drop(1).joinToString("/")).path
    }
    return File(downloadFolderPath, relativePath).path
}
