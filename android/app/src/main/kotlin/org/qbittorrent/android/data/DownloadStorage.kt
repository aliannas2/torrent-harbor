// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data

import android.content.Context
import android.os.Environment
import android.os.storage.StorageManager
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.MultiProcessDataStoreFactory
import androidx.datastore.core.Serializer
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

data class DownloadRoot(val external: Boolean, val path: String)
data class DownloadStorageState(val selected: String?, val roots: List<DownloadRoot>) {
    val availableSelection get() = roots.firstOrNull { it.path == selected }
}

class DownloadStorage(private val context: Context) {
    val profile get() = File(context.noBackupFilesDir.canonicalFile, "engine")

    private val selection = MultiProcessDataStoreFactory.create(
        serializer = DownloadSelection,
        produceFile = { File(context.noBackupFilesDir, "download-root") },
    )

    val states = combine(selection.data, callbackFlow {
        val manager = context.getSystemService(StorageManager::class.java)
        val callback = object : StorageManager.StorageVolumeCallback() {
            override fun onStateChanged(volume: android.os.storage.StorageVolume) { trySend(Unit) }
        }
        manager.registerStorageVolumeCallback(context.mainExecutor, callback)
        trySend(Unit)
        awaitClose { manager.unregisterStorageVolumeCallback(callback) }
    }.buffer(Channel.CONFLATED)) { saved, _ ->
        resolveDownloadStorage(saved.ifEmpty { null }, if (saved.isEmpty()) configuredPath() else null, roots())
    }.catch { error ->
        if (error !is IOException) throw error
        emit(DownloadStorageState(null, emptyList()))
    }.flowOn(Dispatchers.IO)

    /** Call on IO. A vanished selection stays selected and requires an explicit change. */
    suspend fun forStartup(): DownloadStorageState {
        val roots = roots()
        val selected = selection.updateData {
            it.ifEmpty { resolveDownloadStorage(null, configuredPath(), roots).selected.orEmpty() }
        }
        return DownloadStorageState(selected.ifEmpty { null }, roots)
    }

    suspend fun select(path: String) = withContext(Dispatchers.IO) {
        if (roots().none { it.path == path }) throw IOException("Download root unavailable")
        selection.updateData { path }
        Unit
    }

    fun roots(create: Boolean = true): List<DownloadRoot> = listOfNotNull(
        externalFilesParent()?.let { writableDownloads(it, external = true, create = create) },
        writableDownloads(context.filesDir, external = false, create = create),
    )

    fun externalFilesParent(): File? = try {
        context.getExternalFilesDir(null)?.takeIf {
            Environment.getExternalStorageState(it) == Environment.MEDIA_MOUNTED
        }?.canonicalFile
    } catch (_: IOException) { null }
      catch (_: IllegalArgumentException) { null }

    private fun configuredPath(): String? {
        val config = File(profile, "qBittorrent/config/qBittorrent.conf")
        if (!config.exists()) return null
        // A pre-storage-roots profile always had an internal default unless its config
        // was explicitly edited. Read only the pinned QSettings key needed for migration.
        if (config.canonicalFile != config || config.length() > 1024 * 1024)
            throw IOException("Invalid engine profile")
        return configuredDownloadPath(config.readText()) ?: File(context.filesDir.canonicalFile, "downloads").path
    }
}

private object DownloadSelection : Serializer<String> {
    override val defaultValue = ""
    override suspend fun readFrom(input: InputStream): String {
        val path = input.readBytes().decodeToString()
        if (path.length > 4096 || path.any { it.code < 32 })
            throw CorruptionException("Invalid download root selection")
        return path
    }
    override suspend fun writeTo(t: String, output: OutputStream) { output.write(t.encodeToByteArray()) }
}

internal fun resolveDownloadStorage(saved: String?, configured: String?, roots: List<DownloadRoot>) =
    DownloadStorageState(saved ?: configured ?: (roots.firstOrNull { it.external } ?: roots.firstOrNull())?.path, roots)

internal fun configuredDownloadPath(ini: String): String? {
    var section = ""
    return ini.lineSequence().firstNotNullOfOrNull { raw ->
        val line = raw.trim()
        if (line.startsWith('[')) section = line
        if (section != "[BitTorrent]" || line.substringBefore('=').trim() != "Session\\DefaultSavePath") null
        else line.substringAfter('=').trim().removeSurrounding("\"").trimEnd('/').ifEmpty { null }
    }
}

internal fun approvedDownloadPath(path: String, roots: List<String>, allowChild: Boolean): Boolean = try {
    val file = File(path)
    path.none { it.code < 32 || it == '\\' } &&
        file.isAbsolute && file.path == path && file.canonicalFile == file && roots.any { root ->
        path == root || (allowChild && file.parent == root && (!file.exists() || file.isDirectory))
    }
} catch (_: IOException) { false }

internal fun writableDownloads(parent: File, external: Boolean, create: Boolean = true): DownloadRoot? = try {
    val directory = File(parent.canonicalFile, "downloads")
    if (directory.canonicalFile != directory || (!directory.isDirectory && (!create || (!directory.mkdirs() && !directory.isDirectory))) ||
        !directory.canWrite() || !directory.canExecute()) null
    else DownloadRoot(external, directory.path)
} catch (_: IOException) { null }
