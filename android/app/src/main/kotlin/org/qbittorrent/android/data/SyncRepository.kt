// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.model.MainData
import org.qbittorrent.android.api.model.TorrentSummary

/** `sync/maindata` provider; `SyncApi::maindata` in production, bundled fixtures in fakeEngine only. */
fun interface MainDataSource { suspend fun maindata(rid: Int): MainData }

/** Typed subset of synccontroller.cpp `server_state`; absent keys keep zero/unknown defaults. */
data class ServerState(val downloadSpeed: Long = 0, val uploadSpeed: Long = 0,
                       val downloadLimit: Long = 0, val uploadLimit: Long = 0,
                       val altSpeedLimits: Boolean = false, val connectionStatus: String = "",
                       val freeSpace: Long? = null)

data class SyncSnapshot(
    val rid: Int = 0,
    val torrents: Map<String, TorrentSummary> = emptyMap(),
    /** Hashes whose merged row still lacks required fields; never rendered as a guess. */
    val incompleteRows: Set<String> = emptySet(),
    val serverState: ServerState = ServerState(),
    val categories: Set<String> = emptySet(),
    val tags: Set<String> = emptySet(),
    val trackers: Map<String, List<String>> = emptyMap(),
    /**
     * Per-hash identity of the current torrent entry. A hash that disappears and later returns
     * gets a new value, so selections and confirmations made for the old entry cannot match it.
     */
    val incarnations: Map<String, Long> = emptyMap(),
    val loaded: Boolean = false,
    val error: ApiError? = null,
    /** True only for the fakeEngine fixture source; the UI must label such data. */
    val fixture: Boolean = false,
)

/**
 * Raw merge state per synccontroller.cpp: torrent, category and server entries are partial
 * objects, so keys are merged without discarding unchanged fields. Kept in memory only.
 */
internal data class MainDataState(
    val rid: Int = 0,
    val torrents: Map<String, JsonObject> = emptyMap(),
    val categories: Map<String, JsonObject> = emptyMap(),
    val tags: Set<String> = emptySet(),
    val trackers: Map<String, List<String>> = emptyMap(),
    val serverState: JsonObject = JsonObject(emptyMap()),
    val incarnations: Map<String, Long> = emptyMap(),
    val lastIncarnation: Long = 0,
) {
    fun apply(data: MainData): MainDataState {
        val base = if (data.fullUpdate) MainDataState() else this
        val torrents = base.torrents.mergeEntries(data.torrents) - data.torrentsRemoved.toSet()
        // Identity survives only while the hash stays present; a full update re-listing a present
        // torrent keeps it, while any return after absence or removal is a new entry.
        var last = lastIncarnation
        val incarnations = torrents.keys.associateWith { hash ->
            this.incarnations[hash]?.takeIf { hash in this.torrents } ?: ++last
        }
        return MainDataState(
            rid = data.rid,
            torrents = torrents,
            categories = base.categories.mergeEntries(data.categories) - data.categoriesRemoved.toSet(),
            tags = base.tags + data.tags - data.tagsRemoved.toSet(),
            trackers = base.trackers + data.trackers - data.trackersRemoved.toSet(),
            serverState = data.serverState?.let { JsonObject(base.serverState + it) } ?: base.serverState,
            incarnations = incarnations,
            lastIncarnation = last,
        )
    }

    private fun Map<String, JsonObject>.mergeEntries(updates: Map<String, JsonObject>) =
        toMutableMap().also { merged ->
            updates.forEach { (key, value) -> merged[key] = JsonObject((merged[key] ?: emptyMap()) + value) }
        }

    fun snapshot(fixture: Boolean): SyncSnapshot {
        val decoded = mutableMapOf<String, TorrentSummary>()
        val incomplete = mutableSetOf<String>()
        torrents.forEach { (hash, row) ->
            try { decoded[hash] = json.decodeFromJsonElement(TorrentSummary.serializer(), row) }
            catch (_: SerializationException) { incomplete += hash }
            catch (_: IllegalArgumentException) { incomplete += hash }
        }
        return SyncSnapshot(rid, decoded, incomplete, serverState.toServerState(), categories.keys,
            tags, trackers, incarnations, loaded = true, error = null, fixture = fixture)
    }

    private fun JsonObject.toServerState() = ServerState(
        downloadSpeed = long("dl_info_speed") ?: 0, uploadSpeed = long("up_info_speed") ?: 0,
        downloadLimit = long("dl_rate_limit") ?: 0, uploadLimit = long("up_rate_limit") ?: 0,
        altSpeedLimits = (get("use_alt_speed_limits") as? JsonPrimitive)?.booleanOrNull ?: false,
        connectionStatus = (get("connection_status") as? JsonPrimitive)?.takeIf { it.isString }?.content ?: "",
        freeSpace = long("free_space_on_disk"),
    )
    private fun JsonObject.long(key: String) = (get(key) as? JsonPrimitive)?.longOrNull

    private companion object { val json = Json { ignoreUnknownKeys = true } }
}

/**
 * Single owner of the in-memory transfer snapshot (UI-PLAN 3.4). The engine remains the only
 * torrent database; nothing here is persisted.
 */
class SyncRepository(
    private val source: MainDataSource,
    private val fixture: Boolean = false,
    private val intervalMillis: Long = 1_500,
    private val backoffMillis: Long = 5_000,
) {
    private val mutex = Mutex()
    private var state = MainDataState()
    private var failures = 0
    private val mutableSnapshot = MutableStateFlow(SyncSnapshot(fixture = fixture))
    val snapshot: StateFlow<SyncSnapshot> = mutableSnapshot.asStateFlow()

    /** One poll. Errors keep the last good snapshot and its rid; they never clear rows. */
    suspend fun refresh(): Boolean = mutex.withLock {
        try {
            state = state.apply(source.maindata(state.rid))
            failures = 0
            mutableSnapshot.value = state.snapshot(fixture)
            true
        } catch (error: ApiError) {
            failures++
            mutableSnapshot.update { it.copy(error = error) }
            false
        }
    }

    /** Delay before the next poll: 1.5 s, or 5 s after three consecutive failures. */
    fun nextDelayMillis(): Long = if (failures >= 3) backoffMillis else intervalMillis

    /** Runs until the caller's scope is cancelled (screen stopped or engine not RUNNING). */
    suspend fun pollWhileActive(): Nothing {
        while (true) {
            refresh()
            delay(nextDelayMillis())
        }
    }
}

/**
 * Post-add navigation (UI-PLAN 5.3/5.4): polls until one of the `added_torrent_ids` is a complete
 * row in the snapshot. Null after [attempts] polls; the caller keeps its fallback.
 */
suspend fun SyncRepository.awaitAnyTorrent(ids: Collection<String>, attempts: Int = 40): String? {
    if (ids.isEmpty()) return null
    repeat(attempts) { attempt ->
        if (attempt > 0) delay(nextDelayMillis())
        refresh()
        ids.firstOrNull { it in snapshot.value.torrents }?.let { return it }
    }
    return null
}
