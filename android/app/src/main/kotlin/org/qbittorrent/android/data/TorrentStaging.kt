// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID

/**
 * Private `.torrent` staging under `cacheDir/import`. Content is copied with a hard size limit before
 * the engine sees it, so a hostile provider cannot make the app buffer an unbounded stream.
 */
class TorrentStaging(private val dir: File, val limit: Long = MAX_TORRENT_FILE_BYTES) {
    sealed interface Result {
        data class Staged(val id: String, val size: Long) : Result
        data class Rejected(val reason: InputRejection) : Result
    }

    /** [declaredSize] is the provider's claim (may be absent or wrong); the copy is bounded regardless. */
    fun stage(declaredSize: Long?, open: () -> InputStream?): Result {
        if (declaredSize != null && declaredSize > limit) return Result.Rejected(InputRejection.FILE_TOO_LARGE)
        if (!dir.isDirectory && !dir.mkdirs()) return Result.Rejected(InputRejection.FILE_UNREADABLE)
        val id = UUID.randomUUID().toString()
        val partial = File(dir, "$id.part")
        try {
            val copied = (open() ?: return Result.Rejected(InputRejection.FILE_UNREADABLE)).use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > limit) return Result.Rejected(InputRejection.FILE_TOO_LARGE)
                        output.write(buffer, 0, read)
                    }
                    total
                }
            }
            if (copied == 0L) return Result.Rejected(InputRejection.FILE_EMPTY)
            if (!partial.renameTo(file(id))) return Result.Rejected(InputRejection.FILE_UNREADABLE)
            return Result.Staged(id, copied)
        } catch (_: IOException) {
            return Result.Rejected(InputRejection.FILE_UNREADABLE)
        } catch (_: SecurityException) {
            // Revoked or missing URI grant.
            return Result.Rejected(InputRejection.FILE_UNREADABLE)
        } finally {
            partial.delete()
        }
    }

    /** Takes ownership of one verified result from the engine's private cache. */
    internal fun adoptPrepared(path: String): Result {
        val file = File(path)
        return try {
            val parent = file.parentFile?.canonicalFile
            if (file.name != "prepared.torrent" || parent == null || !PREPARED_DIR.matches(parent.name) ||
                parent.parentFile != dir.canonicalFile.parentFile || file.canonicalFile != File(parent, file.name) ||
                !file.isFile
            ) return Result.Rejected(InputRejection.FILE_UNREADABLE)
            val size = file.length()
            if (size == 0L) return Result.Rejected(InputRejection.FILE_EMPTY)
            if (size > limit) return Result.Rejected(InputRejection.FILE_TOO_LARGE)
            if (!dir.isDirectory && !dir.mkdirs()) return Result.Rejected(InputRejection.FILE_UNREADABLE)
            val id = UUID.randomUUID().toString()
            if (file.renameTo(file(id))) Result.Staged(id, size) else Result.Rejected(InputRejection.FILE_UNREADABLE)
        } catch (_: IOException) {
            Result.Rejected(InputRejection.FILE_UNREADABLE)
        } catch (_: SecurityException) {
            Result.Rejected(InputRejection.FILE_UNREADABLE)
        }
    }

    /** Null when the staged copy is gone (cache cleared, process restored later) or no longer valid. */
    fun read(id: String): ByteArray? {
        val file = file(id)
        return try {
            if (!file.isFile || file.length() == 0L || file.length() > limit) null else file.readBytes()
        } catch (_: IOException) { null }
    }

    fun exists(id: String) = file(id).isFile

    fun delete(id: String) { file(id).delete() }

    /** Removes abandoned copies; [keep] protects the input that saved state still references. */
    fun prune(olderThanMillis: Long, now: Long = System.currentTimeMillis(), keep: String? = null) {
        dir.listFiles()?.forEach { file ->
            if (file.name != keep?.let { "$it.torrent" } && now - file.lastModified() > olderThanMillis) file.delete()
        }
    }

    private fun file(id: String): File {
        require(ID.matches(id)) { "invalid staged id" }
        return File(dir, "$id.torrent")
    }

    companion object {
        /** Owner default (UI-PLAN section 11); also the `torrents/add` upload bound. */
        const val MAX_TORRENT_FILE_BYTES = 10L * 1024 * 1024
        private val PREPARED_DIR = Regex("qbt-search-[A-Za-z0-9]{6}")
        private val ID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        fun isValidId(id: String) = ID.matches(id)
    }
}
