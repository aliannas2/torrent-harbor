// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.MultiProcessDataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

@Serializable
data class NetworkChoices(val wifi: Boolean = true, val cellular: Boolean = false, val metered: Boolean = false)

/** The UI writes and the engine service observes the same app-owned file across processes. */
class NetworkSettings(context: Context) {
    private val store = MultiProcessDataStoreFactory.create(
        serializer = NetworkChoicesSerializer,
        corruptionHandler = ReplaceFileCorruptionHandler { NetworkChoices() },
        produceFile = { File(context.filesDir, "network-policy.json") },
    )
    private val savedChoices: Flow<NetworkChoices?> = store.data
    val choices = savedChoices.retryWhen { cause, _ ->
        if (cause !is IOException) return@retryWhen false
        // Treat unreadable settings as unknown while retrying, rather than allow by default.
        emit(null)
        delay(2_000)
        true
    }

    suspend fun update(transform: (NetworkChoices) -> NetworkChoices) {
        store.updateData { transform(it) }
    }
}

private object NetworkChoicesSerializer : Serializer<NetworkChoices> {
    private val json = Json { ignoreUnknownKeys = true }
    override val defaultValue = NetworkChoices()

    override suspend fun readFrom(input: InputStream): NetworkChoices =
        try { json.decodeFromString(input.readBytes().decodeToString()) }
        catch (e: SerializationException) { throw CorruptionException("Invalid network settings", e) }

    override suspend fun writeTo(t: NetworkChoices, output: OutputStream) {
        output.write(json.encodeToString(NetworkChoices.serializer(), t).encodeToByteArray())
    }
}
