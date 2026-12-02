// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.export

import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

sealed interface ExportOutcome {
    val summary: ExportSummary
    data class Completed(override val summary: ExportSummary) : ExportOutcome
    data class Failed(val failure: ExportFailure, override val summary: ExportSummary) : ExportOutcome
}

/**
 * Streams planned files into an [ExportDestination], preserving the torrent's relative layout.
 *
 * Each file is written under a temporary name, read back and compared by size and SHA-256 with
 * the bytes read from the source, then renamed to its final name. Providers that cannot rename
 * get the final name directly. A cancelled or failed file is deleted; verified files stay.
 * Sources are only read. Cancellation is cooperative per buffer and is rethrown after cleanup.
 */
class TorrentExporter(
    private val source: ExportSource,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val bufferSize: Int = DEFAULT_BUFFER_BYTES,
) {
    init { require(bufferSize > 0) }

    suspend fun export(
        plan: ExportPlan,
        destination: ExportDestination,
        policy: ConflictPolicy = ConflictPolicy.KEEP_BOTH,
        progress: (ExportProgress) -> Unit = {},
    ): ExportOutcome = withContext(io) { Session(plan, destination, policy, progress).run() }

    private inner class Session(
        private val plan: ExportPlan,
        private val destination: ExportDestination,
        private val policy: ConflictPolicy,
        private val progress: (ExportProgress) -> Unit,
    ) {
        private val exported = mutableListOf<ExportedFile>()
        private val skipped = mutableListOf<String>()
        private val directories = HashMap<String, Directory>()
        private val total = plan.totalBytes
        private var done = 0L
        private var inFlight: DocRef? = null

        private fun summary() = ExportSummary(exported.toList(), skipped.toList())

        suspend fun run(): ExportOutcome = try {
            progress(ExportProgress(ExportPhase.PREPARING, fileCount = plan.files.size, totalBytes = total))
            if (destination.status() != DestinationStatus.OK) throw ExportException(classify(null))
            val free = destination.availableBytes()
            if (free != null && free < total) throw ExportException(ExportFailure.INSUFFICIENT_SPACE)
            val root = Directory(destination.root(), "", fresh = false)
            plan.files.forEachIndexed { index, file -> exportFile(root, index, file) }
            ExportOutcome.Completed(summary())
        } catch (error: CancellationException) {
            withContext(NonCancellable) { discardInFlight() }
            throw error
        } catch (error: ExportException) {
            discardInFlight()
            ExportOutcome.Failed(error.failure, summary())
        } catch (error: Exception) {
            // Provider failures arrive as IOException, SecurityException or runtime exceptions.
            discardInFlight()
            ExportOutcome.Failed(classify(error), summary())
        }

        private fun classify(error: Exception?): ExportFailure {
            when (try { destination.status() } catch (_: Exception) { DestinationStatus.UNAVAILABLE }) {
                DestinationStatus.PERMISSION_REVOKED -> return ExportFailure.PERMISSION_REVOKED
                DestinationStatus.UNAVAILABLE -> return ExportFailure.DESTINATION_UNAVAILABLE
                DestinationStatus.OK -> Unit
            }
            return when {
                error is SecurityException -> ExportFailure.PERMISSION_REVOKED
                error is IOException && error.message.orEmpty().let { "ENOSPC" in it || "No space" in it } ->
                    ExportFailure.INSUFFICIENT_SPACE
                else -> ExportFailure.IO
            }
        }

        private fun discardInFlight() {
            val document = inFlight ?: return
            inFlight = null
            try { destination.delete(document) } catch (_: Exception) { }
        }

        private suspend fun exportFile(root: Directory, index: Int, file: PlannedFile) {
            yield()
            val segments = exportSegments(file.relativePath) ?: throw ExportException(ExportFailure.INVALID_SOURCE)
            var directory = root
            for (depth in 0 until segments.size - 1) {
                val key = segments.subList(0, depth + 1).joinToString("/")
                val parent = directory
                directory = directories.getOrPut(key) { openDirectory(parent, segments[depth]) }
            }
            val name = segments.last()
            val existing = directory.find(name)
            var replacing: DocRef? = null
            val target = when {
                existing == null -> name
                policy == ConflictPolicy.SKIP -> {
                    skipped += file.relativePath
                    done += file.size
                    report(ExportPhase.COPYING, index, file.size, file.size)
                    return
                }
                policy == ConflictPolicy.REPLACE && !existing.isDirectory -> { replacing = existing; name }
                else -> directory.uniqueName(name, isDirectory = false)
            }
            if (source.length(file.sourcePath) != file.size) throw ExportException(ExportFailure.SOURCE_UNAVAILABLE)

            var staged = destination.createFile(directory.ref, "th-export-${file.index}.partial")
            inFlight = staged
            val direct = !staged.canRename
            if (direct) {
                // Without rename support the final name is written directly; REPLACE removes the old file first.
                discardInFlight()
                replacing?.let { destination.delete(it); directory.remove(it) }
                replacing = null
                staged = destination.createFile(directory.ref, target)
                inFlight = staged
            }
            val sha256 = copy(index, file, staged)
            verify(index, file, staged, sha256)
            val final = if (direct) staged else {
                replacing?.let {
                    // The verified copy is kept even if the following rename fails.
                    inFlight = null
                    if (!destination.delete(it)) throw ExportException(ExportFailure.IO)
                    directory.remove(it)
                }
                destination.rename(staged, target) ?: throw ExportException(ExportFailure.IO)
            }
            inFlight = null
            directory.add(final)
            exported += ExportedFile(file.relativePath, directory.child(final.name), file.size, sha256)
        }

        private fun openDirectory(parent: Directory, name: String): Directory {
            val existing = parent.find(name)
            if (existing != null && existing.isDirectory && policy != ConflictPolicy.KEEP_BOTH)
                return Directory(existing, parent.child(existing.name), fresh = false)
            val target = if (existing == null) name else parent.uniqueName(name, isDirectory = true)
            val created = destination.createDirectory(parent.ref, target)
            parent.add(created)
            return Directory(created, parent.child(created.name), fresh = true)
        }

        private suspend fun copy(index: Int, file: PlannedFile, target: DocRef): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(bufferSize)
            var copied = 0L
            report(ExportPhase.COPYING, index, 0, file.size)
            val input = try { source.open(file.sourcePath) } catch (error: IOException) {
                throw ExportException(ExportFailure.SOURCE_UNAVAILABLE, error)
            }
            input.use {
                destination.openOutput(target).use { output ->
                    while (true) {
                        yield()
                        val read = try { input.read(buffer) } catch (error: IOException) {
                            throw ExportException(ExportFailure.SOURCE_UNAVAILABLE, error)
                        }
                        if (read < 0) break
                        if (read > file.size - copied) throw ExportException(ExportFailure.SOURCE_UNAVAILABLE)
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        copied += read
                        done += read
                        report(ExportPhase.COPYING, index, copied, file.size)
                    }
                }
            }
            if (copied != file.size) throw ExportException(ExportFailure.SOURCE_UNAVAILABLE)
            return digest.digest().toHex()
        }

        private suspend fun verify(index: Int, file: PlannedFile, target: DocRef, expected: String) {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(bufferSize)
            var length = 0L
            report(ExportPhase.VERIFYING, index, 0, file.size)
            destination.openInput(target).use { input ->
                while (true) {
                    yield()
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                    length += read
                    if (length > file.size) throw ExportException(ExportFailure.VERIFICATION_FAILED)
                    report(ExportPhase.VERIFYING, index, length, file.size)
                }
            }
            if (length != file.size || digest.digest().toHex() != expected)
                throw ExportException(ExportFailure.VERIFICATION_FAILED)
        }

        private fun report(phase: ExportPhase, index: Int, fileBytes: Long, fileSize: Long) {
            progress(ExportProgress(phase, index, plan.files.size, fileBytes, fileSize, done, total))
        }

        /** Names compare case-insensitively: shared storage and FAT volumes fold case. */
        private inner class Directory(val ref: DocRef, val path: String, fresh: Boolean) {
            private var entries: HashMap<String, DocRef>? = if (fresh) HashMap() else null
            private fun entries() = entries ?: HashMap<String, DocRef>().also { map ->
                destination.children(ref).forEach { map[key(it.name)] = it }
                entries = map
            }
            fun find(name: String) = entries()[key(name)]
            fun add(document: DocRef) { entries()[key(document.name)] = document }
            fun remove(document: DocRef) { entries().remove(key(document.name)) }
            fun child(name: String) = if (path.isEmpty()) name else "$path/$name"
            fun uniqueName(name: String, isDirectory: Boolean): String {
                val dot = name.lastIndexOf('.')
                val (base, extension) = if (!isDirectory && dot > 0) name.substring(0, dot) to name.substring(dot) else name to ""
                for (n in 1..MAX_SUFFIX) {
                    val candidate = "$base ($n)$extension"
                    if (find(candidate) == null) return candidate
                }
                throw ExportException(ExportFailure.IO)
            }
            private fun key(name: String) = name.lowercase(Locale.ROOT)
        }
    }

    companion object {
        const val DEFAULT_BUFFER_BYTES = 256 * 1024
        private const val MAX_SUFFIX = 9_999
    }
}

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
