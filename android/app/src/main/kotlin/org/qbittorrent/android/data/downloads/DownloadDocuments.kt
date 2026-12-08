// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.downloads

import java.io.File
import java.io.IOException
import java.nio.file.InvalidPathException
import java.util.Locale
import org.qbittorrent.android.data.DownloadRoot

internal const val DOWNLOADS_ROOT = "downloads"

/** IDs encode the storage kind and an exact relative path, independent of the active save location. */
internal class DownloadDocuments(private val roots: () -> List<DownloadRoot>) {
    private fun rootFiles() = roots().mapNotNull { root ->
        val file = canonicalItem(File(root.path))?.takeIf { it.isDirectory } ?: return@mapNotNull null
        (if (root.external) "external" else "internal") to file
    }.toMap()

    fun resolve(id: String): File? = resolve(id, rootFiles())

    private fun resolve(id: String, roots: Map<String, File>): File? {
        val kind = id.substringBefore('/')
        val root = roots[kind] ?: return null
        if (kind == id) return root
        val relative = id.substringAfter('/')
        if (relative.split('/').any { it.isEmpty() || it == "." || it == ".." ||
                it.any { char -> char == '\\' || char.code < 32 } }) return null
        return canonicalItem(File(root, relative))?.takeIf { it.toPath().startsWith(root.toPath()) }
    }

    fun idFor(file: File): String? {
        val canonical = canonicalItem(file)?.toPath() ?: return null
        val roots = rootFiles()
        for ((kind, root) in roots) {
            if (!canonical.startsWith(root.toPath())) continue
            val relative = root.toPath().relativize(canonical).toString()
            val id = if (relative.isEmpty()) kind else "$kind/$relative"
            if (resolve(id, roots) == file) return id
        }
        return null
    }

    fun children(id: String): List<String> {
        val roots = rootFiles()
        if (id == DOWNLOADS_ROOT) return roots.keys.toList()
        val directory = resolve(id, roots)?.takeIf { it.isDirectory } ?: return emptyList()
        return directory.list().orEmpty().mapNotNull { name ->
            "$id/$name".takeIf { resolve(it, roots) != null }
        }.sorted()
    }

    fun ancestors(id: String): List<String>? {
        if (id == DOWNLOADS_ROOT) return listOf(id)
        if (resolve(id) == null) return null
        val path = generateSequence(id) { it.substringBeforeLast('/', "").ifEmpty { null } }
        return listOf(DOWNLOADS_ROOT) + path.toList().asReversed()
    }

    private fun canonicalItem(file: File): File? = try {
        file.takeIf { it.isAbsolute && it.toPath().toRealPath() == it.toPath() && (it.isDirectory || it.isFile) }
    } catch (_: IOException) { null }
      catch (_: SecurityException) { null }
      catch (_: InvalidPathException) { null }
}

internal fun downloadMimeType(name: String, lookup: (String) -> String?): String =
    name.substringAfterLast('.', "").lowercase(Locale.ROOT).takeIf { it.isNotEmpty() }
        ?.let(lookup) ?: "application/octet-stream"
