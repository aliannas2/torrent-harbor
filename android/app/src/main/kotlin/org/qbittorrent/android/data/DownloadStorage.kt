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

data class DownloadRoot(val external: Boolean, val path: String, val publicDownloads: Boolean = false) {
    val documentsId get() = when {
        publicDownloads -> "public"
        external -> "external"
        else -> "internal"
    }
}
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
        val selected = decodeDownloadSelection(saved)
        resolveDownloadStorage(selected.path, if (selected.path == null) configuredPath() else null, roots(), selected.explicit)
    }.catch { error ->
        if (error !is IOException) throw error
        emit(DownloadStorageState(null, emptyList()))
    }.flowOn(Dispatchers.IO)

    /** Call on IO. A vanished selection stays selected and requires an explicit change. */
    suspend fun forStartup(): DownloadStorageState {
        val roots = roots()
        val selected = selection.updateData {
            val stored = decodeDownloadSelection(it)
            val resolved = resolveDownloadStorage(stored.path, if (stored.path == null) configuredPath() else null,
                roots, stored.explicit)
            if (stored.explicit) it else resolved.selected.orEmpty()
        }
        return DownloadStorageState(decodeDownloadSelection(selected).path, roots)
    }

    suspend fun select(path: String) = withContext(Dispatchers.IO) {
        if (roots().none { it.path == path }) throw IOException("Download root unavailable")
        selection.updateData { userSelectedDownloadPath(path) }
        Unit
    }

    suspend fun selectPublicDownloads() = withContext(Dispatchers.IO) {
        val root = roots().firstOrNull { it.publicDownloads } ?: throw IOException("Public Downloads access unavailable")
        selection.updateData { userSelectedDownloadPath(root.path) }
        Unit
    }

    fun roots(create: Boolean = true): List<DownloadRoot> = listOfNotNull(
        publicDownloadsDirectory()?.let {
            writableDownloadDirectory(File(it, PUBLIC_DOWNLOADS_FOLDER), external = true, publicDownloads = true, create = create)
        },
        externalFilesParent()?.let { writableDownloads(it, external = true, create = create) },
        writableDownloads(context.filesDir, external = false, create = create),
    )

    fun externalFilesParent(): File? = try {
        context.getExternalFilesDir(null)?.takeIf {
            Environment.getExternalStorageState(it) == Environment.MEDIA_MOUNTED
        }?.canonicalFile
    } catch (_: IOException) { null }
      catch (_: IllegalArgumentException) { null }

    @Suppress("DEPRECATION")
    private fun publicDownloadsDirectory(): File? {
        if (!Environment.isExternalStorageManager()) return null
        return try {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).canonicalFile
        } catch (_: IOException) { null }
          catch (_: IllegalArgumentException) { null }
          catch (_: SecurityException) { null }
    }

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
        decodeDownloadSelection(path)
        return path
    }
    override suspend fun writeTo(t: String, output: OutputStream) { output.write(t.encodeToByteArray()) }
}

internal data class StoredDownloadSelection(val path: String?, val explicit: Boolean)

internal fun decodeDownloadSelection(raw: String): StoredDownloadSelection {
    val explicit = raw.startsWith(USER_SELECTED_PREFIX)
    val path = if (explicit) raw.removePrefix(USER_SELECTED_PREFIX) else raw
    if (path.length > 4096 || path.any { it.code < 32 } || (explicit && path.isEmpty()))
        throw CorruptionException("Invalid download root selection")
    return StoredDownloadSelection(path.ifEmpty { null }, explicit)
}

private fun userSelectedDownloadPath(path: String) = "$USER_SELECTED_PREFIX$path"

internal fun resolveDownloadStorage(saved: String?, configured: String?, roots: List<DownloadRoot>,
                                   explicit: Boolean = false): DownloadStorageState {
    val public = roots.firstOrNull { it.publicDownloads }
    val current = saved ?: configured
    val migrateLegacyRoot = !explicit && current != null &&
        roots.any { !it.publicDownloads && it.path == current }
    val selected = if (migrateLegacyRoot && public != null) public.path
        else saved ?: configured ?: (public ?: roots.firstOrNull { it.external } ?: roots.firstOrNull())?.path
    return DownloadStorageState(selected, roots)
}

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
    writableDownloadDirectory(File(parent.canonicalFile, "downloads"), external, create = create)
} catch (_: IOException) { null }

internal fun writableDownloadDirectory(directory: File, external: Boolean, publicDownloads: Boolean = false,
                                       create: Boolean = true): DownloadRoot? = try {
    directory.parentFile?.canonicalFile?.let { parent ->
        val canonical = File(parent, directory.name)
        if (directory.canonicalFile != canonical ||
            (!canonical.isDirectory && (!create || (!canonical.mkdirs() && !canonical.isDirectory))) ||
            !canonical.canWrite() || !canonical.canExecute()) null
        else DownloadRoot(external, canonical.path, publicDownloads)
    }
} catch (_: IOException) { null }
  catch (_: SecurityException) { null }

private const val PUBLIC_DOWNLOADS_FOLDER = "Torrent Harbor"
private const val USER_SELECTED_PREFIX = "user:"
