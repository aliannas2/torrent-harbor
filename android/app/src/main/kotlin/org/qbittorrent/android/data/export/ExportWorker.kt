// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.export

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.qbittorrent.android.QbtApplication
import org.qbittorrent.android.R
import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.api.endpoints.TorrentsApi
import org.qbittorrent.android.data.AppEventCategory
import org.qbittorrent.android.data.LogSeverity
import org.qbittorrent.android.engine.Credentials
import org.qbittorrent.android.engine.EngineFailure
import org.qbittorrent.android.engine.EngineState

/**
 * Copies one completed torrent to a persisted SAF tree. Runs in the UI process and talks to the
 * engine only through its authenticated loopback API. It never starts the engine. Not retried
 * automatically: the user chooses Retry or another destination from the failure.
 */
class ExportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val hash = inputData.getString(KEY_HASH)
        val tree = inputData.getString(KEY_TREE)?.let(Uri::parse)
        val policy = ConflictPolicy.entries.firstOrNull { it.name == inputData.getString(KEY_POLICY) }
        if (hash == null || tree == null || policy == null) return finish(ExportState.Failed(ExportFailure.IO))
        promote(null)
        val app = applicationContext as QbtApplication
        val port = runningPort(app) ?: return finish(ExportState.Failed(ExportFailure.ENGINE_UNAVAILABLE))
        val credentials = Credentials(app)
        val client = QbtApiClient(port) { try { credentials.read() } catch (_: EngineFailure) { null } }
        val source = AppOwnedFiles { app.downloadStorage.roots().map { it.path } }
        val runner = ExportRunner(ExportPlanner(ApiExportCatalog(TorrentsApi(client)), source), TorrentExporter(source))
        val latest = MutableStateFlow<ExportProgress?>(null)
        val state = coroutineScope {
            val publisher = launch {
                latest.filterNotNull().collect { progress ->
                    setProgress(workDataOf(*ExportWorkData.encode(ExportState.Running(progress)).toList().toTypedArray()))
                    promote(progress)
                    delay(PROGRESS_INTERVAL_MILLIS)
                }
            }
            try { runner.run(hash, SafExportDestination(app, tree), policy) { latest.value = it } }
            finally { publisher.cancel() }
        }
        val summary = when (state) {
            is ExportState.Succeeded -> "Export finished: ${state.exportedFiles} copied and verified, ${state.skippedFiles} skipped"
            is ExportState.Failed -> "Export failed (${state.failure.name}) after ${state.exportedFiles} verified files"
            else -> null
        }
        summary?.let { app.appEvents.record(AppEventCategory.EXPORT,
            if (state is ExportState.Succeeded) LogSeverity.INFO else LogSeverity.WARNING, it) }
        return finish(state)
    }

    private fun finish(state: ExportState): Result {
        val output = workDataOf(*ExportWorkData.encode(state).toList().toTypedArray())
        return if (state is ExportState.Succeeded) Result.success(output) else Result.failure(output)
    }

    /** The engine port, only if the engine is already RUNNING; the binding is observed for a bounded time. */
    private suspend fun runningPort(app: QbtApplication): Int? {
        withContext(Dispatchers.Main) { app.engineController.connect() }
        return withTimeoutOrNull(ENGINE_WAIT_MILLIS) {
            app.engineController.state.filterIsInstance<EngineState.Running>().first().port
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(null)

    /** Foreground keeps a long copy alive; refused promotion (background start limits) still exports. */
    private suspend fun promote(progress: ExportProgress?) {
        if (!foregroundAllowed) return
        try { setForeground(foregroundInfo(progress)) }
        catch (_: IllegalStateException) { foregroundAllowed = false }
        catch (_: SecurityException) { foregroundAllowed = false }
    }

    private var foregroundAllowed = true

    private fun foregroundInfo(progress: ExportProgress?): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL,
            applicationContext.getString(R.string.export_notification_channel), NotificationManager.IMPORTANCE_LOW))
        val builder = Notification.Builder(applicationContext, CHANNEL).setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(applicationContext.getString(R.string.export_notification_title))
            .setOngoing(true).setOnlyAlertOnce(true)
        if (progress == null || progress.totalBytes <= 0) builder.setProgress(0, 0, true)
        else builder.setProgress(PROGRESS_MAX, (progress.doneBytes * PROGRESS_MAX / progress.totalBytes).toInt(), false)
        return ForegroundInfo(NOTIFICATION_ID, builder.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        const val KEY_HASH = "hash"
        const val KEY_TREE = "tree"
        const val KEY_POLICY = "policy"
        private const val CHANNEL = "export"
        private const val NOTIFICATION_ID = 0x7e7
        private const val PROGRESS_MAX = 1000
        private const val PROGRESS_INTERVAL_MILLIS = 500L
        private const val ENGINE_WAIT_MILLIS = 10_000L
    }
}
