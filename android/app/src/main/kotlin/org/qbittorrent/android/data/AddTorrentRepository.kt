// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data

import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.endpoints.AddOptions
import org.qbittorrent.android.api.endpoints.AppApi
import org.qbittorrent.android.api.endpoints.TorrentsApi
import org.qbittorrent.android.api.model.AddResult
import org.qbittorrent.android.api.model.Metadata

/** base/bittorrent/downloadpriority.h values offered by the add screen. */
object FilePriority {
    const val SKIP = 0
    const val NORMAL = 1
    const val HIGH = 6
    const val MAXIMUM = 7
    /** UI-only marker for a folder whose files differ; never sent to the engine. */
    const val MIXED = -1
    /** The `filePrio` values the WebUI offers. */
    val choices = listOf(SKIP, NORMAL, HIGH, MAXIMUM)
}

/** Engine calls used by the add flow; [fixture] marks labelled test doubles, never the live engine. */
interface AddTorrentRepository {
    val fixture: Boolean get() = false
    /** `torrents/parseMetadata` for one staged file; also primes the engine's metadata cache. */
    suspend fun parseFile(bytes: ByteArray): Metadata
    /** `torrents/fetchMetadata`; `info == null` means pending (HTTP 202). */
    suspend fun fetchMetadata(source: String): Metadata
    suspend fun addFile(bytes: ByteArray, options: AddOptions): AddResult
    suspend fun addUrl(source: String, options: AddOptions): AddResult
    suspend fun categories(): List<String>
    suspend fun tags(): List<String>
    suspend fun freeSpace(path: String): Long
}

class ApiAddTorrentRepository(private val torrents: TorrentsApi, private val app: AppApi,
                              private val validatePath: suspend (String) -> Unit = {}) : AddTorrentRepository {
    override suspend fun parseFile(bytes: ByteArray): Metadata =
        torrents.parseMetadata(bytes).singleOrNull() ?: throw ApiError.Parse
    override suspend fun fetchMetadata(source: String) = torrents.fetchMetadata(source)
    override suspend fun addFile(bytes: ByteArray, options: AddOptions): AddResult {
        validatePath(options.savePath)
        return torrents.addFile(bytes, options)
    }
    override suspend fun addUrl(source: String, options: AddOptions): AddResult {
        validatePath(options.savePath)
        return torrents.addUrls(listOf(source), options)
    }
    override suspend fun categories() = torrents.categories().keys.sorted()
    override suspend fun tags() = torrents.tags().sorted()
    override suspend fun freeSpace(path: String): Long {
        validatePath(path)
        return app.getFreeSpaceAtPath(path)
    }
}

private val infoHash = Regex("[0-9a-f]{40}|[0-9a-f]{64}")

/** Same identifier the upstream WebUI submits after parseMetadata (`infohash_v2 || infohash_v1`). */
fun Metadata.addKey(): String {
    val key = infohashV2?.takeIf { it.isNotEmpty() } ?: infohashV1?.takeIf { it.isNotEmpty() } ?: hash
    return key?.takeIf { infoHash.matches(it) } ?: throw ApiError.Parse
}
