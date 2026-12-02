// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.export

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** A remembered destination tree as the screen may show it: a display name, never a path. */
data class ChosenFolder(val tree: String, val displayName: String?, val canOpen: Boolean)

/** Export jobs for one torrent each; the screen observes [state]. */
interface ExportJobs {
    fun state(hash: String): Flow<ExportState>
    fun start(hash: String, tree: String, policy: ConflictPolicy)
    fun cancel(hash: String)
}

/** The persisted destination tree. Both calls may query the document provider. */
interface ExportFolders {
    /** The last chosen tree while its persisted grant exists; null means "choose destination". */
    fun remembered(): ChosenFolder?
    /** Persists the grant of an `ACTION_OPEN_DOCUMENT_TREE` result; null when it cannot be taken. */
    fun choose(tree: String): ChosenFolder?
}

/**
 * Entry point for the export screen (F1b). Jobs run in [ExportWorker], one unique job per
 * torrent, so leaving the screen does not cancel them. [state] is what the screen observes.
 */
class ExportRepository(context: Context) : ExportJobs, ExportFolders {
    private val appContext = context.applicationContext
    private val workManager get() = WorkManager.getInstance(appContext)
    private val preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    /** Persist the grant from an `ACTION_OPEN_DOCUMENT_TREE` result and remember it as the last destination. */
    fun rememberDestination(tree: Uri) {
        appContext.contentResolver.takePersistableUriPermission(tree, SafExportDestination.GRANT_FLAGS)
        preferences.edit { putString(LAST_DESTINATION, tree.toString()) }
    }

    /** The last chosen tree while its persisted grant still exists; null means "choose destination". */
    fun lastDestination(): Uri? = preferences.getString(LAST_DESTINATION, null)?.let(Uri::parse)
        ?.takeIf { SafExportDestination.hasPersistedGrant(appContext.contentResolver, it) }

    override fun remembered(): ChosenFolder? = lastDestination()?.let(::describe)

    override fun choose(tree: String): ChosenFolder? = try {
        tree.toUri().also(::rememberDestination).let(::describe)
    } catch (_: SecurityException) { null }

    override fun start(hash: String, tree: String, policy: ConflictPolicy) = start(hash, tree.toUri(), policy)

    /** The provider's display name of the tree root; a provider error leaves it unnamed. */
    private fun describe(tree: Uri): ChosenFolder {
        val name = try {
            val document = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            appContext.contentResolver.query(document, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (_: SecurityException) { null } catch (_: IllegalArgumentException) { null }
        return ChosenFolder(tree.toString(), name?.takeIf { it.isNotBlank() }, tree.authority in BROWSABLE_AUTHORITIES)
    }

    /** Does nothing while an export of the same torrent is queued or running. */
    fun start(hash: String, tree: Uri, policy: ConflictPolicy = ConflictPolicy.KEEP_BOTH) {
        val request = OneTimeWorkRequestBuilder<ExportWorker>()
            .setInputData(workDataOf(ExportWorker.KEY_HASH to hash, ExportWorker.KEY_TREE to tree.toString(),
                ExportWorker.KEY_POLICY to policy.name))
            .addTag(TAG)
            .build()
        workManager.enqueueUniqueWork(workName(hash), ExistingWorkPolicy.KEEP, request)
    }

    override fun cancel(hash: String) { workManager.cancelUniqueWork(workName(hash)) }

    override fun state(hash: String): Flow<ExportState> = workManager.getWorkInfosForUniqueWorkFlow(workName(hash)).map { infos ->
        val info = infos.firstOrNull { !it.state.isFinished } ?: infos.lastOrNull()
        exportState(info?.state, info?.progress?.keyValueMap.orEmpty(), info?.outputData?.keyValueMap.orEmpty())
    }

    companion object {
        const val TAG = "completed-file-export"
        private const val PREFERENCES = "export"
        private const val LAST_DESTINATION = "last_tree"
        internal fun workName(hash: String) = "export:$hash"
        /** Providers whose folders the system Files app (DocumentsUI) opens with `ACTION_VIEW`. */
        private val BROWSABLE_AUTHORITIES = setOf("com.android.externalstorage.documents",
            "com.android.providers.downloads.documents")
    }
}

/** Maps one WorkManager record to the screen state. */
internal fun exportState(status: WorkInfo.State?, progress: Map<String, Any?>, output: Map<String, Any?>): ExportState =
    when (status) {
        null -> ExportState.Idle
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> ExportState.Queued
        WorkInfo.State.RUNNING -> ExportWorkData.decode(progress) as? ExportState.Running
            ?: ExportState.Running(ExportProgress(ExportPhase.PREPARING))
        WorkInfo.State.SUCCEEDED -> ExportWorkData.decode(output) as? ExportState.Succeeded
            ?: ExportState.Failed(ExportFailure.IO)
        WorkInfo.State.FAILED -> ExportWorkData.decode(output) as? ExportState.Failed ?: ExportState.Failed(ExportFailure.IO)
        WorkInfo.State.CANCELLED -> ExportState.Cancelled
    }
