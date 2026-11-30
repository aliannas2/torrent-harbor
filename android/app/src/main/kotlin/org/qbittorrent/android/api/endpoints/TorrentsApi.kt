// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.api.endpoints

import kotlinx.serialization.json.JsonObject
import okhttp3.MultipartBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.qbittorrent.android.api.*
import org.qbittorrent.android.api.model.*
import org.qbittorrent.android.data.TorrentStaging

/** src/webui/api/torrentscontroller.cpp: parameter casing and delimiters follow the pin. */
class TorrentsApi(private val client: QbtApiClient) {
    suspend fun properties(hash: String): TorrentProperties = client.decode(client.get("torrents", "properties", mapOf("hash" to hash)))
    suspend fun files(hash: String): List<TorrentFile> = client.decode(client.get("torrents", "files", mapOf("hash" to hash)))
    suspend fun trackers(hash: String): List<Tracker> = client.decode(client.get("torrents", "trackers", mapOf("hash" to hash)))
    suspend fun excludeManagedTrackers(hash: String, exclude: Boolean) {
        client.post("torrents", "setManagedTrackersExcluded", mapOf("hash" to hash, "exclude" to exclude.toString()))
    }
    suspend fun pieceStates(hash: String): List<Int> = client.decode(client.get("torrents", "pieceStates", mapOf("hash" to hash)))
    suspend fun categories(): Map<String, JsonObject> = client.decode(client.get("torrents", "categories"))
    suspend fun tags(): List<String> = client.decode(client.get("torrents", "tags"))
    suspend fun export(hash: String): ByteArray = client.get("torrents", "export", mapOf("hash" to hash))
    suspend fun fetchMetadata(source: String): Metadata = client.decode(client.post("torrents", "fetchMetadata", mapOf("source" to source)))
    suspend fun parseMetadata(bytes: ByteArray): List<Metadata> {
        val result: List<Metadata> = client.decode(client.upload("torrents", "parseMetadata", uploadBody(bytes)))
        if (result.any { it.hash == null || it.info == null }) throw ApiError.Parse
        return result
    }
    suspend fun addUrls(urls: List<String>, options: AddOptions): AddResult =
        client.decode(client.post("torrents", "add", options.fields() + ("urls" to urls.joinToString("\n"))))
    /** addAction rejects `filePriorities` with uploads; use [addUrls] with the parsed info-hash instead. */
    suspend fun addFile(bytes: ByteArray, options: AddOptions): AddResult {
        require(options.filePriorities.isEmpty())
        return client.decode(client.upload("torrents", "add", uploadBody(bytes, options.fields())))
    }

    suspend fun start(hashes: String) { hashesAction("start", hashes) }
    suspend fun stop(hashes: String) { hashesAction("stop", hashes) }
    suspend fun recheck(hashes: String) { hashesAction("recheck", hashes) }
    /** Empty [urls] is a full reannounce (trackers plus DHT); otherwise only the listed trackers. */
    suspend fun reannounce(hashes: String, urls: List<String> = emptyList()) {
        hashesAction("reannounce", hashes, if (urls.isEmpty()) emptyMap() else mapOf("urls" to joinTrackerUrls(urls)))
    }
    suspend fun toggleSequentialDownload(hashes: String) { hashesAction("toggleSequentialDownload", hashes) }
    suspend fun toggleFirstLastPiecePrio(hashes: String) { hashesAction("toggleFirstLastPiecePrio", hashes) }
    suspend fun delete(hashes: String, deleteFiles: Boolean = false) { hashesAction("delete", hashes, mapOf("deleteFiles" to deleteFiles.toString())) }
    suspend fun setCategory(hashes: String, category: String) { hashesAction("setCategory", hashes, mapOf("category" to category)) }
    suspend fun setTags(hashes: String, tags: List<String>) { hashesAction("setTags", hashes, mapOf("tags" to tags.joinToString(","))) }
    suspend fun setForceStart(hashes: String, enabled: Boolean) { hashesAction("setForceStart", hashes, mapOf("value" to enabled.toString())) }
    suspend fun setDownloadLimit(hashes: String, limit: Long) { hashesAction("setDownloadLimit", hashes, mapOf("limit" to limit.toString())) }
    suspend fun setUploadLimit(hashes: String, limit: Long) { hashesAction("setUploadLimit", hashes, mapOf("limit" to limit.toString())) }
    suspend fun setShareLimits(hashes: String, ratioLimit: Double, seedingTimeLimit: Int,
                               inactiveSeedingTimeLimit: Int, mode: String, action: String) {
        hashesAction("setShareLimits", hashes, mapOf("ratioLimit" to ratioLimit.toString(),
            "seedingTimeLimit" to seedingTimeLimit.toString(), "inactiveSeedingTimeLimit" to inactiveSeedingTimeLimit.toString(),
            "shareLimitsMode" to mode, "shareLimitAction" to action))
    }
    suspend fun setLocation(hashes: String, location: String) { hashesAction("setLocation", hashes, mapOf("location" to location)) }
    suspend fun rename(hash: String, name: String) { hashAction("rename", hash, mapOf("name" to name)) }
    suspend fun filePrio(hash: String, ids: List<Int>, priority: Int) { hashAction("filePrio", hash, mapOf("id" to ids.joinToString("|"), "priority" to priority.toString())) }
    suspend fun renameFile(hash: String, oldPath: String, newPath: String) { hashAction("renameFile", hash, mapOf("oldPath" to oldPath, "newPath" to newPath)) }
    suspend fun renameFolder(hash: String, oldPath: String, newPath: String) { hashAction("renameFolder", hash, mapOf("oldPath" to oldPath, "newPath" to newPath)) }
    suspend fun addTrackers(hash: String, urls: List<String>) { hashAction("addTrackers", hash, mapOf("urls" to urls.joinToString("\n"))) }
    suspend fun editTracker(hash: String, url: String, newUrl: String, tier: Int) { hashAction("editTracker", hash, mapOf("url" to url, "newUrl" to newUrl, "tier" to tier.toString())) }
    suspend fun removeTrackers(hash: String, urls: List<String>) { hashAction("removeTrackers", hash, mapOf("urls" to joinTrackerUrls(urls))) }

    /** The pin splits `urls` on `|`, then percent-decodes each item, as the WebUI's encodeURIComponent expects. */
    private fun joinTrackerUrls(urls: List<String>): String {
        require(urls.isNotEmpty())
        return urls.joinToString("|") { encodeUriComponent(it) }
    }

    private suspend fun hashesAction(action: String, hashes: String, params: Map<String, String> = emptyMap()) {
        client.post("torrents", action, params + ("hashes" to hashes))
    }
    private suspend fun hashAction(action: String, hash: String, params: Map<String, String>) {
        client.post("torrents", action, params + ("hash" to hash))
    }
    private fun uploadBody(bytes: ByteArray, params: Map<String, String> = emptyMap()): MultipartBody {
        require(bytes.isNotEmpty() && bytes.size <= TorrentStaging.MAX_TORRENT_FILE_BYTES)
        return MultipartBody.Builder().setType(MultipartBody.FORM).apply {
            params.forEach { (key, value) -> addFormDataPart(key, value) }
            addFormDataPart("torrents", "import.torrent", bytes.toRequestBody("application/x-bittorrent".toMediaType()))
        }.build()
    }
}

private const val URI_COMPONENT_SAFE = "-_.!~*'()"

/** JavaScript encodeURIComponent: UTF-8 percent-encoding of everything except unreserved ASCII. */
internal fun encodeUriComponent(value: String): String = buildString {
    value.toByteArray(Charsets.UTF_8).forEach { byte ->
        val c = (byte.toInt() and 0xff).toChar()
        if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c in URI_COMPONENT_SAFE) append(c)
        else append('%').append("0123456789ABCDEF"[c.code shr 4]).append("0123456789ABCDEF"[c.code and 0xf])
    }
}

// addAction parameters (not preferences): savepath, stopped, sequentialDownload, filePriorities.
data class AddOptions(val savePath: String, val category: String = "", val tags: List<String> = emptyList(),
    val stopped: Boolean = true, val sequential: Boolean = false, val firstLast: Boolean = false,
    val filePriorities: List<Int> = emptyList()) {
    internal fun fields() = mapOf("savepath" to savePath, "category" to category, "tags" to tags.joinToString(","),
        "stopped" to stopped.toString(), "sequentialDownload" to sequential.toString(),
        "firstLastPiecePrio" to firstLast.toString(), "filePriorities" to filePriorities.joinToString(","))
}
