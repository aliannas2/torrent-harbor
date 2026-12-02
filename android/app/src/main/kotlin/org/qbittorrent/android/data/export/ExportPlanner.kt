// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.export

import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.endpoints.TorrentsApi
import org.qbittorrent.android.api.model.TorrentFile
import org.qbittorrent.android.api.model.TorrentProperties

/** The authenticated engine API is the only source of the file list and completion state. */
interface ExportCatalog {
    suspend fun properties(hash: String): TorrentProperties
    suspend fun files(hash: String): List<TorrentFile>
}

class ApiExportCatalog(private val torrents: TorrentsApi) : ExportCatalog {
    override suspend fun properties(hash: String) = torrents.properties(hash)
    override suspend fun files(hash: String) = torrents.files(hash)
}

/** Read-only access to engine-owned source files. */
interface ExportSource {
    /** The canonical source path for an engine-reported file, or null when it is not inside an app-owned root. */
    fun resolve(savePath: String, relativePath: String): String?
    /** -1 when the file is missing or not a regular file. */
    fun length(path: String): Long
    fun open(path: String): InputStream
}

/** Files under the app-owned download roots (DownloadStorage); symlinks and `..` never resolve. */
class AppOwnedFiles(private val roots: () -> List<String>) : ExportSource {
    override fun resolve(savePath: String, relativePath: String): String? = try {
        val base = File(savePath)
        val file = File(base, relativePath)
        val canonical = file.canonicalFile
        if (!base.isAbsolute || base.path != savePath || canonical.path != file.path) null
        else canonical.path.takeIf { path -> roots().any { root -> path.startsWith(root.trimEnd('/') + "/") } }
    } catch (_: IOException) { null }

    override fun length(path: String): Long = File(path).let { if (it.isFile) it.length() else -1 }
    override fun open(path: String): InputStream = FileInputStream(path)
}

private val TORRENT_ID = Regex("[0-9a-f]{40}|[0-9a-f]{64}")

/** Valid segments of an engine `torrents/files` name, or null for an unsafe path. */
internal fun exportSegments(name: String): List<String>? = name.split('/').takeIf { segments ->
    segments.all { it.isNotEmpty() && it != "." && it != ".." && it.none { c -> c.code < 32 || c == '\\' } }
}

/**
 * Builds the export plan for one torrent from `torrents/properties` and `torrents/files`
 * (pinned 5.3.0 torrentscontroller.cpp: `name` is the logical path relative to `save_path`).
 * Only wanted (priority > 0) files are exported, and every one must be complete.
 */
class ExportPlanner(private val catalog: ExportCatalog, private val source: ExportSource) {
    suspend fun plan(hash: String): ExportPlan {
        if (!TORRENT_ID.matches(hash)) throw ExportException(ExportFailure.TORRENT_NOT_FOUND)
        val (properties, files) = try {
            catalog.properties(hash) to catalog.files(hash)
        } catch (error: CancellationException) { throw error
        } catch (_: ApiError.NotFound) { throw ExportException(ExportFailure.TORRENT_NOT_FOUND)
        } catch (error: ApiError) { throw ExportException(ExportFailure.ENGINE_UNAVAILABLE, error) }
        if (!properties.hasMetadata || properties.progress < 1.0) throw ExportException(ExportFailure.NOT_COMPLETE)
        val wanted = files.filter { it.priority > 0 }
        if (wanted.isEmpty() || wanted.any { it.progress < 1.0 }) throw ExportException(ExportFailure.NOT_COMPLETE)
        val seen = HashSet<String>()
        val planned = wanted.sortedBy { it.index }.map { file ->
            if (file.size < 0 || exportSegments(file.name) == null || !seen.add(file.name))
                throw ExportException(ExportFailure.INVALID_SOURCE)
            val path = source.resolve(properties.savePath, file.name) ?: throw ExportException(ExportFailure.INVALID_SOURCE)
            PlannedFile(file.index, file.name, path, file.size)
        }
        return ExportPlan(hash, planned)
    }
}
