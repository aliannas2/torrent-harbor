// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.qbittorrent.android.api.model.MainData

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
    return TransferBackend(SyncRepository(source, fixture = true), FixtureTorrentRepository(), fixture = true)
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
