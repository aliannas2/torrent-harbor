// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.qbittorrent.android.api.ApiError
import kotlinx.serialization.builtins.ListSerializer
import org.qbittorrent.android.api.model.LogMessage
import org.qbittorrent.android.api.model.MainData
import org.qbittorrent.android.api.model.TorrentFile
import org.qbittorrent.android.api.model.TorrentPeers
import org.qbittorrent.android.api.model.TorrentProperties
import org.qbittorrent.android.api.model.Tracker

/**
 * fakeEngine only: replays a bundled synthetic `sync/maindata` sequence (full snapshot, partial
 * update, removal) so the transfer list can be inspected without an engine. Actions are
 * acknowledged but never sent anywhere; the UI labels both rows and actions as fixture data.
 */
internal fun fixtureTransferBackend(context: Context): TransferBackend? {
    val json = Json { ignoreUnknownKeys = true }
    val root = context.assets.open("fixtures/transfer-list.json").use { json.parseToJsonElement(it.readBytes().decodeToString()) }
    val responses = root.jsonObject.getValue("responses").jsonArray.map { json.decodeFromJsonElement(MainData.serializer(), it) }
    val source = MainDataSource { rid ->
        responses.firstOrNull { it.rid > rid && (rid != 0 || it.fullUpdate) } ?: MainData(rid = rid)
    }
    val details = context.assets.open("fixtures/details.json").use { json.parseToJsonElement(it.readBytes().decodeToString()) }
    return TransferBackend(SyncRepository(source, fixture = true), FixtureTorrentRepository(),
        FixtureDetailsRepository(details.jsonObject.getValue("torrents").jsonObject, json),
        FixtureSettingsRepository(context.assets.open("fixtures/settings.json").use {
            json.parseToJsonElement(it.readBytes().decodeToString()).jsonObject.getValue("response").jsonObject
        }), FixtureEngineLogRepository(context.assets.open("fixtures/log-main.json").use {
            json.decodeFromJsonElement(ListSerializer(LogMessage.serializer()),
                json.parseToJsonElement(it.readBytes().decodeToString()).jsonObject.getValue("response"))
        }), fixture = true)
}

/**
 * fakeEngine only: a synthetic `log/main` buffer paged and filtered as `Logger::getMessages` and
 * `LogController::mainAction` do. Every message is labelled FIXTURE; there is no engine.
 */
private class FixtureEngineLogRepository(private val buffer: List<LogMessage>) : EngineLogRepository {
    override val fixture = true
    override suspend fun messages(lastKnownId: Int, severities: Set<LogSeverity>) =
        buffer.filter { it.id > lastKnownId && LogSeverity.of(it.type) in severities }
}

/**
 * fakeEngine only: synthetic `app/preferences`. Writes are merged into this in-memory copy so the
 * re-read shows them; nothing is sent to an engine and the screen is labelled "Fixture only".
 */
private class FixtureSettingsRepository(private var prefs: JsonObject) : SettingsRepository {
    override val fixture = true
    override suspend fun read() = JsonObject(prefs.filterKeys { it in SETTINGS_KEYS })
    override suspend fun write(changes: JsonObject) { prefs = JsonObject(prefs + changes) }
}

/**
 * fakeEngine only: per-hash synthetic Details responses. Actions are recorded in memory and never
 * sent anywhere; the screen labels every result "Fixture only". Export never produces a file.
 */
private class FixtureDetailsRepository(private val torrents: JsonObject, private val json: Json) : DetailsRepository {
    val recorded = mutableListOf<String>()
    private fun entry(hash: String) = torrents[hash]?.jsonObject ?: throw ApiError.NotFound
    private fun <T> decode(element: JsonElement, serializer: kotlinx.serialization.KSerializer<T>) = json.decodeFromJsonElement(serializer, element)

    override suspend fun properties(hash: String) = decode(entry(hash).getValue("properties"), TorrentProperties.serializer())
    override suspend fun pieceStates(hash: String): List<Int> {
        val p = properties(hash)
        return List(p.pieceCount) { i -> if (i < p.piecesHave) 2 else if (i == p.piecesHave) 1 else 0 }
    }
    override suspend fun files(hash: String): List<TorrentFile> = entry(hash).getValue("files").jsonArray.map { decode(it, TorrentFile.serializer()) }
    override suspend fun trackers(hash: String): List<Tracker> = entry(hash).getValue("trackers").jsonArray.map { decode(it, Tracker.serializer()) }
    override suspend fun peers(hash: String, rid: Int): TorrentPeers {
        val sequence = entry(hash).getValue("peers").jsonArray.map { decode(it, TorrentPeers.serializer()) }
        return sequence.firstOrNull { it.rid > rid && (rid != 0 || it.fullUpdate) } ?: TorrentPeers(rid = rid)
    }
    override suspend fun export(hash: String): ByteArray = throw ApiError.Conflict
    private fun record(call: String) { recorded += call }
    override suspend fun reannounce(hash: String, urls: List<String>) = record("reannounce")
    override suspend fun setDownloadLimit(hash: String, bytesPerSecond: Long) = record("setDownloadLimit")
    override suspend fun setUploadLimit(hash: String, bytesPerSecond: Long) = record("setUploadLimit")
    override suspend fun setShareLimits(hash: String, limits: ShareLimits, policy: SharePolicy) = record("setShareLimits")
    override suspend fun setLocation(hash: String, location: String) = record("setLocation")
    override suspend fun rename(hash: String, name: String) = record("rename")
    override suspend fun filePriority(hash: String, indexes: List<Int>, priority: Int) = record("filePrio")
    override suspend fun renameFile(hash: String, oldPath: String, newPath: String) = record("renameFile")
    override suspend fun renameFolder(hash: String, oldPath: String, newPath: String) = record("renameFolder")
    override suspend fun addTrackers(hash: String, urls: List<String>) = record("addTrackers")
    override suspend fun editTracker(hash: String, url: String, newUrl: String, tier: Int) = record("editTracker")
    override suspend fun removeTrackers(hash: String, urls: List<String>) = record("removeTrackers")
    override suspend fun banPeers(peers: List<String>) = record("banPeers")
}

private class FixtureTorrentRepository : TorrentRepository {
    override suspend fun start(hashes: List<String>) = Unit
    override suspend fun stop(hashes: List<String>) = Unit
    override suspend fun recheck(hashes: List<String>) = Unit
    override suspend fun delete(hashes: List<String>, deleteFiles: Boolean) = Unit
    override suspend fun setCategory(hashes: List<String>, category: String) = Unit
    override suspend fun setTags(hashes: List<String>, tags: List<String>) = Unit
    override suspend fun setForceStart(hashes: List<String>, enabled: Boolean) = Unit
    override suspend fun toggleSequential(hashes: List<String>) = Unit
    override suspend fun startAll() = Unit
    override suspend fun stopAll() = Unit
    override suspend fun toggleAltSpeedLimits() = Unit
}
