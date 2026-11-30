// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.MultiProcessDataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream

@Serializable
data class ManagedTrackerState(
    val automatic: Boolean = true,
    val apply: Boolean = true,
    val urls: List<String>? = null,
    val etag: String? = null,
    val sha256: String? = null,
    val lastAttempt: Long = 0,
    val lastSuccess: Long = 0,
    val nextAttempt: Long = 0,
    val failed: Boolean = false,
    val request: Long = 0,
    val handledRequest: Long = 0,
)

class ManagedTrackerSettings(context: Context) {
    private val store = MultiProcessDataStoreFactory.create(
        serializer = TrackerStateSerializer,
        corruptionHandler = ReplaceFileCorruptionHandler { ManagedTrackerState() },
        produceFile = { File(context.noBackupFilesDir, "managed-trackers.json") },
    )
    val state = store.data

    suspend fun update(transform: (ManagedTrackerState) -> ManagedTrackerState) {
        store.updateData { transform(it) }
    }
}

private object TrackerStateSerializer : Serializer<ManagedTrackerState> {
    private val json = Json { ignoreUnknownKeys = true }
    override val defaultValue = ManagedTrackerState()

    override suspend fun readFrom(input: InputStream): ManagedTrackerState =
        try { json.decodeFromString(input.readBytes().decodeToString()) }
        catch (e: SerializationException) { throw CorruptionException("Invalid tracker cache", e) }

    override suspend fun writeTo(t: ManagedTrackerState, output: OutputStream) {
        output.write(json.encodeToString(ManagedTrackerState.serializer(), t).encodeToByteArray())
    }
}
