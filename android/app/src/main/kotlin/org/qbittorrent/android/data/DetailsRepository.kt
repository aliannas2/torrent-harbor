// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.qbittorrent.android.api.endpoints.SyncApi
import org.qbittorrent.android.api.endpoints.TorrentsApi
import org.qbittorrent.android.api.endpoints.TransferApi
import org.qbittorrent.android.api.model.Peer
import org.qbittorrent.android.api.model.TorrentFile
import org.qbittorrent.android.api.model.TorrentPeers
import org.qbittorrent.android.api.model.TorrentProperties
import org.qbittorrent.android.api.model.Tracker

/** torrentscontroller.cpp `setShareLimits`: -2 uses the global limit, -1 means no limit. */
data class ShareLimits(val ratio: Double, val seedingMinutes: Int, val inactiveMinutes: Int) {
    companion object {
        const val GLOBAL = -2
        const val NONE = -1
        val Global = ShareLimits(GLOBAL.toDouble(), GLOBAL, GLOBAL)
        val Unlimited = ShareLimits(NONE.toDouble(), NONE, NONE)
    }
}

/**
 * The limit-reached policy that `setShareLimits` writes alongside the limits. The values are the
 * Q_ENUM key names from sharelimits.h, as serialize_torrent.cpp emits them. The controller parses
 * with `toEnum(…, Default)`, so a missing or unknown name would silently reset the policy; [of]
 * returns null for those instead.
 */
data class SharePolicy(val action: String, val mode: String) {
    companion object {
        val ACTIONS = listOf("Default", "Stop", "Remove", "RemoveWithContent", "EnableSuperSeeding")
        val MODES = listOf("Default", "MatchAny", "MatchAll")
        val Default = SharePolicy("Default", "Default")
        fun of(action: String?, mode: String?): SharePolicy? =
            if (action in ACTIONS && mode in MODES) SharePolicy(action!!, mode!!) else null
    }
}

/** Per-torrent reads and actions for the Details tabs (UI-PLAN 5.4). One hash per call. */
interface DetailsRepository {
    suspend fun properties(hash: String): TorrentProperties
    suspend fun pieceStates(hash: String): List<Int>
    suspend fun files(hash: String): List<TorrentFile>
    suspend fun trackers(hash: String): List<Tracker>
    suspend fun managedTrackersExcluded(hash: String): Boolean? = null
    suspend fun excludeManagedTrackers(hash: String, exclude: Boolean) {}
    suspend fun peers(hash: String, rid: Int): TorrentPeers
    suspend fun export(hash: String): ByteArray
    suspend fun reannounce(hash: String, urls: List<String> = emptyList())
    suspend fun setDownloadLimit(hash: String, bytesPerSecond: Long)
    suspend fun setUploadLimit(hash: String, bytesPerSecond: Long)
    suspend fun setShareLimits(hash: String, limits: ShareLimits, policy: SharePolicy)
    suspend fun setLocation(hash: String, location: String)
    suspend fun rename(hash: String, name: String)
    suspend fun filePriority(hash: String, indexes: List<Int>, priority: Int)
    suspend fun renameFile(hash: String, oldPath: String, newPath: String)
    suspend fun renameFolder(hash: String, oldPath: String, newPath: String)
    suspend fun addTrackers(hash: String, urls: List<String>)
    suspend fun editTracker(hash: String, url: String, newUrl: String, tier: Int)
    suspend fun removeTrackers(hash: String, urls: List<String>)
    /** `ip:port`, or `[ipv6]:port`; transfercontroller.cpp ignores entries without an IP. */
    suspend fun banPeers(peers: List<String>)
}

class ApiDetailsRepository(private val torrents: TorrentsApi, private val sync: SyncApi,
                           private val transfer: TransferApi,
                           private val validatePath: suspend (String) -> Unit = {}) : DetailsRepository {
    private fun single(hash: String) = hash.also { require(it.isNotEmpty() && it != "all" && '|' !in it) }
    override suspend fun properties(hash: String) = torrents.properties(single(hash))
    override suspend fun pieceStates(hash: String) = torrents.pieceStates(single(hash))
    override suspend fun files(hash: String) = torrents.files(single(hash))
    override suspend fun trackers(hash: String) = torrents.trackers(single(hash))
    override suspend fun managedTrackersExcluded(hash: String): Boolean? =
        properties(hash).takeIf { it.isPrivate != true }?.managedTrackersExcluded
    override suspend fun excludeManagedTrackers(hash: String, exclude: Boolean) =
        torrents.excludeManagedTrackers(single(hash), exclude)
    override suspend fun peers(hash: String, rid: Int) = sync.torrentPeers(single(hash), rid)
    override suspend fun export(hash: String) = torrents.export(single(hash))
    override suspend fun reannounce(hash: String, urls: List<String>) = torrents.reannounce(single(hash), urls)
    override suspend fun setDownloadLimit(hash: String, bytesPerSecond: Long) = torrents.setDownloadLimit(single(hash), bytesPerSecond)
    override suspend fun setUploadLimit(hash: String, bytesPerSecond: Long) = torrents.setUploadLimit(single(hash), bytesPerSecond)
    override suspend fun setShareLimits(hash: String, limits: ShareLimits, policy: SharePolicy) = torrents.setShareLimits(single(hash),
        limits.ratio, limits.seedingMinutes, limits.inactiveMinutes, mode = policy.mode, action = policy.action)
    override suspend fun setLocation(hash: String, location: String) {
        validatePath(location)
        torrents.setLocation(single(hash), location)
    }
    override suspend fun rename(hash: String, name: String) = torrents.rename(single(hash), name)
    override suspend fun filePriority(hash: String, indexes: List<Int>, priority: Int) =
        torrents.filePrio(single(hash), indexes.also { require(it.isNotEmpty()) }, priority)
    override suspend fun renameFile(hash: String, oldPath: String, newPath: String) = torrents.renameFile(single(hash), oldPath, newPath)
    override suspend fun renameFolder(hash: String, oldPath: String, newPath: String) = torrents.renameFolder(single(hash), oldPath, newPath)
    override suspend fun addTrackers(hash: String, urls: List<String>) = torrents.addTrackers(single(hash), urls.also { require(it.isNotEmpty()) })
    override suspend fun editTracker(hash: String, url: String, newUrl: String, tier: Int) = torrents.editTracker(single(hash), url, newUrl, tier)
    override suspend fun removeTrackers(hash: String, urls: List<String>) = torrents.removeTrackers(single(hash), urls)
    override suspend fun banPeers(peers: List<String>) = transfer.banPeers(peers.also { list -> require(list.isNotEmpty() && list.none { '|' in it }) })
}

data class PeerRow(val key: String, val peer: Peer) {
    /** transfercontroller.cpp `banPeers` parses `ip:port` or `[ipv6]:port`; I2P peers cannot be banned. */
    val banAddress: String? get() {
        val ip = peer.ip?.takeIf { it.isNotEmpty() } ?: return null
        val port = peer.port ?: return null
        return if (':' in ip) "[$ip]:$port" else "$ip:$port"
    }
}

/**
 * `sync/torrentPeers` merge state. Entries are partial objects like maindata; the engine keeps
 * one rid stream per session, so callers start again from rid 0 for every torrent or tab visit.
 */
data class PeersState(val hash: String, val rid: Int = 0, val raw: Map<String, JsonObject> = emptyMap()) {
    fun apply(data: TorrentPeers): PeersState {
        val base = if (data.fullUpdate) emptyMap() else raw
        val merged = base.toMutableMap()
        data.peers.forEach { (key, value) -> merged[key] = JsonObject((merged[key] ?: emptyMap()) + value) }
        return PeersState(hash, data.rid, merged - data.peersRemoved.toSet())
    }

    /** Decoded rows sorted by download speed; incomplete merged entries are counted, not guessed. */
    fun rows(): Pair<List<PeerRow>, Int> {
        var incomplete = 0
        val rows = raw.mapNotNull { (key, value) ->
            try { PeerRow(key, json.decodeFromJsonElement(Peer.serializer(), value)) }
            catch (_: SerializationException) { incomplete++; null }
            catch (_: IllegalArgumentException) { incomplete++; null }
        }.sortedWith(compareByDescending<PeerRow> { it.peer.downloadSpeed }.thenByDescending { it.peer.uploadSpeed }.thenBy { it.key })
        return rows to incomplete
    }

    private companion object { val json = Json { ignoreUnknownKeys = true } }
}
