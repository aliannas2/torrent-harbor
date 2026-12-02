// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.export

/** Plans through the authenticated API, then exports. Returns a terminal state; cancellation is rethrown. */
class ExportRunner(private val planner: ExportPlanner, private val exporter: TorrentExporter) {
    suspend fun run(
        hash: String,
        destination: ExportDestination,
        policy: ConflictPolicy = ConflictPolicy.KEEP_BOTH,
        progress: (ExportProgress) -> Unit = {},
    ): ExportState {
        progress(ExportProgress(ExportPhase.PREPARING))
        val plan = try { planner.plan(hash) } catch (error: ExportException) { return ExportState.Failed(error.failure) }
        return when (val outcome = exporter.export(plan, destination, policy, progress)) {
            is ExportOutcome.Completed -> ExportState.Succeeded(
                outcome.summary.exported.size, outcome.summary.skipped.size, outcome.summary.exportedBytes)
            is ExportOutcome.Failed -> ExportState.Failed(outcome.failure, outcome.summary.exported.size)
        }
    }
}

/** WorkManager progress/output values (counts and fixed codes only; well under the 10 KB Data limit). */
internal object ExportWorkData {
    private const val STATE = "export.state"
    private const val PHASE = "export.phase"
    private const val FILE_INDEX = "export.fileIndex"
    private const val FILE_COUNT = "export.fileCount"
    private const val FILE_BYTES = "export.fileBytes"
    private const val FILE_SIZE = "export.fileSize"
    private const val DONE_BYTES = "export.doneBytes"
    private const val TOTAL_BYTES = "export.totalBytes"
    private const val EXPORTED = "export.exported"
    private const val SKIPPED = "export.skipped"
    private const val BYTES = "export.bytes"
    private const val FAILURE = "export.failure"

    fun encode(state: ExportState): Map<String, Any> = when (state) {
        is ExportState.Running -> state.progress.let {
            mapOf(STATE to "running", PHASE to it.phase.name, FILE_INDEX to it.fileIndex, FILE_COUNT to it.fileCount,
                FILE_BYTES to it.fileBytes, FILE_SIZE to it.fileSize, DONE_BYTES to it.doneBytes, TOTAL_BYTES to it.totalBytes)
        }
        is ExportState.Succeeded -> mapOf(STATE to "succeeded", EXPORTED to state.exportedFiles,
            SKIPPED to state.skippedFiles, BYTES to state.exportedBytes)
        is ExportState.Failed -> mapOf(STATE to "failed", FAILURE to state.failure.name, EXPORTED to state.exportedFiles)
        ExportState.Cancelled -> mapOf(STATE to "cancelled")
        ExportState.Queued -> mapOf(STATE to "queued")
        ExportState.Idle -> mapOf(STATE to "idle")
    }

    /** Null for missing or unrecognised values (for example data written by another app version). */
    fun decode(values: Map<String, Any?>): ExportState? {
        fun long(key: String) = values[key] as? Long
        fun int(key: String) = values[key] as? Int
        return when (values[STATE]) {
            "running" -> ExportState.Running(ExportProgress(
                ExportPhase.entries.firstOrNull { it.name == values[PHASE] } ?: return null,
                int(FILE_INDEX) ?: 0, int(FILE_COUNT) ?: 0, long(FILE_BYTES) ?: 0,
                long(FILE_SIZE) ?: 0, long(DONE_BYTES) ?: 0, long(TOTAL_BYTES) ?: 0))
            "succeeded" -> ExportState.Succeeded(int(EXPORTED) ?: 0, int(SKIPPED) ?: 0, long(BYTES) ?: 0)
            "failed" -> ExportState.Failed(
                ExportFailure.entries.firstOrNull { it.name == values[FAILURE] } ?: ExportFailure.IO, int(EXPORTED) ?: 0)
            "cancelled" -> ExportState.Cancelled
            "queued" -> ExportState.Queued
            "idle" -> ExportState.Idle
            else -> null
        }
    }
}
