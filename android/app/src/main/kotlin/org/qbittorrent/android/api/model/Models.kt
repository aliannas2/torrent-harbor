// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

// appcontroller.cpp: buildInfoAction / rotateAPIKeyAction. Keys never enter toString().
@Serializable class ApiKeyResponse(val apiKey: String) { override fun toString() = "ApiKeyResponse(redacted)" }
@Serializable data class BuildInfo(val qt: String, val libtorrent: String, val boost: String,
    val openssl: String, val zlib: String, val bitness: Int, val platform: String)

// synccontroller.cpp: entries are partial objects, not complete TorrentSummary rows.
// Keeping JsonNull preserves the distinction between omitted private state and explicit unknown.
@Serializable data class MainData(val rid: Int,
    @SerialName("full_update") val fullUpdate: Boolean = false,
    val torrents: Map<String, JsonObject> = emptyMap(),
    @SerialName("torrents_removed") val torrentsRemoved: List<String> = emptyList(),
    val categories: Map<String, JsonObject> = emptyMap(),
    @SerialName("categories_removed") val categoriesRemoved: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    @SerialName("tags_removed") val tagsRemoved: List<String> = emptyList(),
    val trackers: Map<String, List<String>> = emptyMap(),
    @SerialName("trackers_removed") val trackersRemoved: List<String> = emptyList(),
    @SerialName("server_state") val serverState: JsonObject? = null)

// serialize/serialize_torrent.{h,cpp}: decode only a complete row after sync merge.
@Serializable data class TorrentSummary(val name: String, val size: Long, val progress: Double,
    val state: String, val dlspeed: Long, val upspeed: Long, val eta: Long,
    @SerialName("num_seeds") val seeds: Int, @SerialName("num_leechs") val peers: Int,
    @SerialName("num_complete") val totalSeeds: Int, @SerialName("num_incomplete") val totalPeers: Int,
    val category: String, val tags: String, @SerialName("added_on") val addedOn: Long,
    @SerialName("completion_on") val completionOn: Long, @SerialName("save_path") val savePath: String,
    @SerialName("magnet_uri") val magnetUri: String, @SerialName("has_metadata") val hasMetadata: Boolean,
    @SerialName("private") val isPrivate: Boolean?, val ratio: Double,
    @SerialName("seq_dl") val sequential: Boolean, @SerialName("f_l_piece_prio") val firstLast: Boolean,
    @SerialName("force_start") val forceStart: Boolean,
    // Optional for the Details share-limit editor; absent keys never hide a row.
    @SerialName("ratio_limit") val ratioLimit: Double? = null,
    @SerialName("seeding_time_limit") val seedingTimeLimit: Int? = null,
    @SerialName("inactive_seeding_time_limit") val inactiveSeedingTimeLimit: Int? = null,
    // serialize_torrent.cpp `fromEnum` names; round-tripped when editing limits, never defaulted.
    @SerialName("share_limit_action") val shareLimitAction: String? = null,
    @SerialName("share_limits_mode") val shareLimitsMode: String? = null,
    @SerialName("content_path") val contentPath: String? = null,
    @SerialName("root_path") val rootPath: String? = null,
    @SerialName("download_path") val downloadPath: String? = null)

@Serializable data class TorrentProperties(val hash: String, val name: String,
    @SerialName("total_size") val totalSize: Long, val progress: Double, val eta: Long,
    @SerialName("save_path") val savePath: String, @SerialName("download_path") val downloadPath: String,
    @SerialName("dl_speed") val downloadSpeed: Long, @SerialName("up_speed") val uploadSpeed: Long,
    @SerialName("dl_limit") val downloadLimit: Long, @SerialName("up_limit") val uploadLimit: Long,
    @SerialName("share_ratio") val ratio: Double, val availability: Double,
    @SerialName("nb_connections") val connections: Int, @SerialName("nb_connections_limit") val connectionLimit: Int,
    @SerialName("addition_date") val addedOn: Long, @SerialName("completion_date") val completedOn: Long,
    @SerialName("pieces_num") val pieceCount: Int, @SerialName("pieces_have") val piecesHave: Int,
    @SerialName("piece_size") val pieceSize: Long, val comment: String,
    @SerialName("has_metadata") val hasMetadata: Boolean, @SerialName("private") val isPrivate: Boolean?,
    @SerialName("managed_trackers_excluded") val managedTrackersExcluded: Boolean? = null)

@Serializable data class TorrentFile(val index: Int, val name: String, val size: Long,
    val progress: Double, val priority: Int, val availability: Double,
    @SerialName("piece_range") val pieceRange: List<Int>, @SerialName("is_seed") val isSeed: Boolean? = null)

@Serializable data class Tracker(val url: String, val tier: Int, val status: Int, val msg: String,
    @SerialName("num_peers") val peers: Int, @SerialName("num_seeds") val seeds: Int,
    @SerialName("num_leeches") val leeches: Int, @SerialName("num_downloaded") val downloaded: Int,
    val updating: Boolean? = null, @SerialName("next_announce") val nextAnnounce: Long? = null,
    @SerialName("min_announce") val minAnnounce: Long? = null,
    val endpoints: List<JsonObject> = emptyList())

@Serializable data class TorrentPeers(val rid: Int,
    @SerialName("full_update") val fullUpdate: Boolean = false,
    val peers: Map<String, JsonObject> = emptyMap(),
    @SerialName("peers_removed") val peersRemoved: List<String> = emptyList(),
    @SerialName("show_flags") val showFlags: Boolean? = null)

@Serializable data class Peer(val client: String, val progress: Double,
    @SerialName("dl_speed") val downloadSpeed: Long, @SerialName("up_speed") val uploadSpeed: Long,
    val flags: String, @SerialName("flags_desc") val flagsDescription: String,
    val connection: String, val ip: String? = null, val port: Int? = null,
    @SerialName("i2p_dest") val i2pDestination: String? = null,
    val downloaded: Long? = null, val uploaded: Long? = null, val country: String? = null)

@Serializable data class TransferInfo(@SerialName("dl_info_speed") val downloadSpeed: Long,
    @SerialName("up_info_speed") val uploadSpeed: Long, @SerialName("dl_info_data") val downloaded: Long,
    @SerialName("up_info_data") val uploaded: Long, @SerialName("dl_rate_limit") val downloadLimit: Long,
    @SerialName("up_rate_limit") val uploadLimit: Long, @SerialName("dht_nodes") val dhtNodes: Long,
    @SerialName("connection_status") val connectionStatus: String)

@Serializable data class AddResult(@SerialName("success_count") val successCount: Int,
    @SerialName("failure_count") val failureCount: Int, @SerialName("pending_count") val pendingCount: Int,
    @SerialName("added_torrent_ids") val addedTorrentIds: List<String>)

// fetchMetadata permits {} or hash-only responses while pending (HTTP 202).
@Serializable data class Metadata(val hash: String? = null,
    @SerialName("infohash_v1") val infohashV1: String? = null,
    @SerialName("infohash_v2") val infohashV2: String? = null,
    val info: MetadataInfo? = null, val trackers: List<MetadataTracker> = emptyList(),
    val webseeds: List<String> = emptyList(), val comment: String? = null,
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("creation_date") val creationDate: Long? = null)
@Serializable data class MetadataInfo(val name: String, val length: Long,
    @SerialName("piece_length") val pieceLength: Long, @SerialName("pieces_num") val piecesNum: Int,
    @SerialName("private") val isPrivate: Boolean, val files: List<MetadataFile>)
@Serializable data class MetadataFile(val path: String, val length: Long, val priority: Int? = null)
@Serializable data class MetadataTracker(val url: String, val tier: Int)

// Typed native subset only. Unknown fields (including web_ui_api_key) are ignored, never retained.
@Serializable data class Preferences(
    val dl_limit: Int, val up_limit: Int, val alt_dl_limit: Int, val alt_up_limit: Int,
    val scheduler_enabled: Boolean, val schedule_from_hour: Int, val schedule_from_min: Int,
    val schedule_to_hour: Int, val schedule_to_min: Int, val scheduler_days: Int,
    val save_path: String, val temp_path_enabled: Boolean, val temp_path: String,
    val queueing_enabled: Boolean, val max_active_downloads: Int, val max_active_uploads: Int,
    val max_active_torrents: Int, val dht: Boolean, val pex: Boolean, val lsd: Boolean,
    val encryption: Int, val anonymous_mode: Boolean,
    val max_ratio_enabled: Boolean, val max_ratio: Double, val max_seeding_time_enabled: Boolean,
    val max_seeding_time: Int, val max_inactive_seeding_time_enabled: Boolean,
    val max_inactive_seeding_time: Int, val max_ratio_act: Int)

/**
 * One `log/main` entry (pinned 5.3.0 `logcontroller.cpp`). [timestamp] is seconds since the epoch:
 * `Logger::addMessage` stores `currentSecsSinceEpoch()` (the controller comment says milliseconds,
 * the WebUI multiplies by 1000). [type] is a `Log::MsgType` flag.
 */
@Serializable data class LogMessage(val id: Int, val timestamp: Long, val type: Int, val message: String)
