// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.export

/**
 * Completed-file export (PLAN.md M4 items 7–9, UI-PLAN 5.7 and 6.4). Files are copied from
 * app-owned engine storage into a user-chosen SAF document tree. The source stays in place
 * for seeding. State carries counts and fixed codes only, never torrent or file names.
 */
enum class ConflictPolicy {
    /** Default: an existing top-level file or folder keeps its name; the copy gets " (n)". */
    KEEP_BOTH,
    /** Existing files with the same name are left alone and not copied. Folders are merged. */
    SKIP,
    /** Existing files are replaced only after the new copy is verified. Folders are merged. */
    REPLACE,
}

/** What the screen can offer after a failure. */
enum class ExportRecovery { NONE, RETRY, CHOOSE_DESTINATION, RETRY_OR_CHOOSE_DESTINATION }

enum class ExportFailure(val recovery: ExportRecovery) {
    /** The engine is not RUNNING, or its authenticated API did not answer. */
    ENGINE_UNAVAILABLE(ExportRecovery.RETRY),
    TORRENT_NOT_FOUND(ExportRecovery.NONE),
    /** The engine reports missing metadata or an unfinished wanted file. */
    NOT_COMPLETE(ExportRecovery.NONE),
    /** A planned source file is missing, moving or changed size. */
    SOURCE_UNAVAILABLE(ExportRecovery.RETRY),
    /** The engine reported a path outside app-owned storage or an unsafe file name. */
    INVALID_SOURCE(ExportRecovery.NONE),
    /** The persisted tree permission is gone. */
    PERMISSION_REVOKED(ExportRecovery.CHOOSE_DESTINATION),
    /** The destination tree or its volume is missing. */
    DESTINATION_UNAVAILABLE(ExportRecovery.RETRY_OR_CHOOSE_DESTINATION),
    INSUFFICIENT_SPACE(ExportRecovery.RETRY_OR_CHOOSE_DESTINATION),
    /** Read-back size or SHA-256 did not match the copied source bytes. */
    VERIFICATION_FAILED(ExportRecovery.RETRY),
    IO(ExportRecovery.RETRY),
}

class ExportException(val failure: ExportFailure, cause: Throwable? = null) : Exception(failure.name, cause)

/** One completed, wanted torrent file. [relativePath] uses '/' and has validated segments. */
data class PlannedFile(val index: Int, val relativePath: String, val sourcePath: String, val size: Long)

data class ExportPlan(val hash: String, val files: List<PlannedFile>) {
    val totalBytes: Long get() = files.sumOf { it.size }
}

enum class ExportPhase { PREPARING, COPYING, VERIFYING }

/** [fileBytes] counts copied bytes while COPYING and read-back bytes while VERIFYING. */
data class ExportProgress(
    val phase: ExportPhase,
    val fileIndex: Int = 0,
    val fileCount: Int = 0,
    val fileBytes: Long = 0,
    val fileSize: Long = 0,
    val doneBytes: Long = 0,
    val totalBytes: Long = 0,
)

data class ExportedFile(val relativePath: String, val destinationPath: String, val size: Long, val sha256: String)

data class ExportSummary(val exported: List<ExportedFile> = emptyList(), val skipped: List<String> = emptyList()) {
    val exportedBytes: Long get() = exported.sumOf { it.size }
}

/** What the export screen observes per torrent. */
sealed interface ExportState {
    data object Idle : ExportState
    data object Queued : ExportState
    data class Running(val progress: ExportProgress) : ExportState
    data class Succeeded(val exportedFiles: Int, val skippedFiles: Int, val exportedBytes: Long) : ExportState
    data class Failed(val failure: ExportFailure, val exportedFiles: Int = 0) : ExportState
    /** The in-flight partial file was removed; already verified files stay in the destination. */
    data object Cancelled : ExportState
}
