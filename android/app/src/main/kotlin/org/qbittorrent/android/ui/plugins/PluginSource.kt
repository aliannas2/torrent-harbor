// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.plugins

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.qbittorrent.android.api.endpoints.SearchApi
import java.io.File
import java.io.IOException

internal sealed interface PluginSource {
    val id: String
    val name: String

    data object Debian : PluginSource {
        override val id = "debian"
        override val name = "Debian"
        const val website = "https://cdimage.debian.org/"
    }
    data class Import(override val id: String, val uri: Uri) : PluginSource {
        override val name = "$id.py"
    }
}

internal class PluginInstaller(private val context: Context) {
    suspend fun inspect(uri: Uri): PluginSource.Import = withContext(Dispatchers.IO) {
        require(uri.scheme == "content")
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
        require(name != null && Regex("[a-z][a-z0-9_]{0,49}\\.py").matches(name))
        PluginSource.Import(name.removeSuffix(".py"), uri)
    }

    suspend fun install(api: SearchApi, source: PluginSource): Boolean = withContext(Dispatchers.IO) {
        val installed = api.plugins()
        if (installed.any { it.name == source.id }) return@withContext false
        val directory = kotlin.io.path.createTempDirectory(context.cacheDir.toPath(), "search-plugin-").toFile()
        val file = File(directory, "${source.id}.py")
        try {
            val input = when (source) {
                is PluginSource.Debian -> context.assets.open("search/catalog/debian.py")
                is PluginSource.Import -> context.contentResolver.openInputStream(source.uri)
                    ?: throw IOException("Provider document unavailable")
            }
            input.use { stream ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_BYTES)
                        output.write(buffer, 0, count)
                    }
                    require(total > 0)
                }
            }
            api.install(file.path)
            api.plugins().any { it.name == source.id }
        } finally {
            file.delete()
            directory.delete()
        }
    }

    private companion object {
        const val MAX_BYTES = 256 * 1024
    }
}
