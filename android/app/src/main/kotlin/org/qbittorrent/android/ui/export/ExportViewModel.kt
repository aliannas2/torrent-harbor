// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.export

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.qbittorrent.android.R
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.data.export.ChosenFolder
import org.qbittorrent.android.data.export.ConflictPolicy
import org.qbittorrent.android.data.export.ExportCatalog
import org.qbittorrent.android.data.export.ExportFailure
import org.qbittorrent.android.data.export.ExportFolders
import org.qbittorrent.android.data.export.ExportJobs
import org.qbittorrent.android.data.export.ExportPhase
import org.qbittorrent.android.data.export.ExportRecovery
import org.qbittorrent.android.data.export.ExportState

/** Why a torrent cannot be exported yet; the screen explains it instead of offering Export. */
enum class NotReadyReason { NO_METADATA, DOWNLOADING, NO_WANTED_FILES }

/** The torrent as read from the authenticated `torrents/properties` and `torrents/files`. */
sealed interface TorrentLoad {
    data object Loading : TorrentLoad
    data class Ready(val name: String, val totalBytes: Long, val fileCount: Int) : TorrentLoad
    data class NotReady(val name: String, val reason: NotReadyReason, val progress: Double) : TorrentLoad
    data object NotFound : TorrentLoad
    data object Failed : TorrentLoad
}

data class ExportUiState(
    val torrent: TorrentLoad = TorrentLoad.Loading,
    val destination: ChosenFolder? = null,
    val policy: ConflictPolicy = ConflictPolicy.KEEP_BOTH,
    val job: ExportState = ExportState.Idle,
    /** Replace was chosen and waits for confirmation in the sheet. */
    val confirmReplace: Boolean = false,
    /** The picker returned nothing or its grant failed: explain the refused roots more prominently. */
    val pickerHint: Boolean = false,
    val openFolderFailed: Boolean = false,
) {
    val active: Boolean get() = job is ExportState.Queued || job is ExportState.Running
    val primary: PrimaryAction get() = when {
        torrent !is TorrentLoad.Ready || active -> PrimaryAction.NONE
        destination == null -> PrimaryAction.CHOOSE_FOLDER
        job is ExportState.Succeeded -> PrimaryAction.EXPORT_AGAIN
        else -> PrimaryAction.EXPORT
    }
}

enum class PrimaryAction { NONE, CHOOSE_FOLDER, EXPORT, EXPORT_AGAIN }

/** Actions offered under a failed export. */
data class RecoveryActions(val retry: Boolean, val chooseDestination: Boolean)

internal fun ExportRecovery.actions() = when (this) {
    ExportRecovery.NONE -> RecoveryActions(retry = false, chooseDestination = false)
    ExportRecovery.RETRY -> RecoveryActions(retry = true, chooseDestination = false)
    ExportRecovery.CHOOSE_DESTINATION -> RecoveryActions(retry = false, chooseDestination = true)
    ExportRecovery.RETRY_OR_CHOOSE_DESTINATION -> RecoveryActions(retry = true, chooseDestination = true)
}

@StringRes internal fun ExportFailure.message(): Int = when (this) {
    ExportFailure.ENGINE_UNAVAILABLE -> R.string.export_failure_engine
    ExportFailure.TORRENT_NOT_FOUND -> R.string.export_failure_not_found
    ExportFailure.NOT_COMPLETE -> R.string.export_failure_not_complete
    ExportFailure.SOURCE_UNAVAILABLE -> R.string.export_failure_source
    ExportFailure.INVALID_SOURCE -> R.string.export_failure_invalid_source
    ExportFailure.PERMISSION_REVOKED -> R.string.export_failure_permission
    ExportFailure.DESTINATION_UNAVAILABLE -> R.string.export_failure_destination
    ExportFailure.INSUFFICIENT_SPACE -> R.string.export_failure_space
    ExportFailure.VERIFICATION_FAILED -> R.string.export_failure_verification
    ExportFailure.IO -> R.string.export_failure_io
}

@StringRes internal fun ExportPhase.label(): Int = when (this) {
    ExportPhase.PREPARING -> R.string.export_phase_preparing
    ExportPhase.COPYING -> R.string.export_phase_copying
    ExportPhase.VERIFYING -> R.string.export_phase_verifying
}

@StringRes internal fun NotReadyReason.message(): Int = when (this) {
    NotReadyReason.NO_METADATA -> R.string.export_not_ready_metadata
    NotReadyReason.DOWNLOADING -> R.string.export_not_ready_downloading
    NotReadyReason.NO_WANTED_FILES -> R.string.export_not_ready_no_files
}

/** Same completeness rule as ExportPlanner: metadata, progress 1 and every wanted file complete. */
internal suspend fun loadTorrent(catalog: ExportCatalog, hash: String): TorrentLoad = try {
    val properties = catalog.properties(hash)
    val wanted = catalog.files(hash).filter { it.priority > 0 }
    when {
        !properties.hasMetadata -> TorrentLoad.NotReady(properties.name, NotReadyReason.NO_METADATA, properties.progress)
        wanted.isEmpty() -> TorrentLoad.NotReady(properties.name, NotReadyReason.NO_WANTED_FILES, properties.progress)
        properties.progress < 1.0 || wanted.any { it.progress < 1.0 } ->
            TorrentLoad.NotReady(properties.name, NotReadyReason.DOWNLOADING, properties.progress)
        else -> TorrentLoad.Ready(properties.name, wanted.sumOf { it.size }, wanted.size)
    }
} catch (error: CancellationException) { throw error
} catch (_: ApiError.NotFound) { TorrentLoad.NotFound
} catch (_: ApiError) { TorrentLoad.Failed }

/**
 * Export screen state (UI-7). The torrent comes only from the authenticated API through
 * [catalog]; jobs run in WorkManager, so leaving the screen never cancels them.
 */
class ExportViewModel(
    private val hash: String,
    private val catalog: ExportCatalog,
    private val jobs: ExportJobs,
    private val folders: ExportFolders,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ExportUiState())
    val state: StateFlow<ExportUiState> = mutableState.asStateFlow()
    private var loading: Job? = null

    init {
        reload()
        refreshDestination()
        viewModelScope.launch {
            jobs.state(hash).collect { job ->
                mutableState.update { it.copy(job = job) }
                // A revoked grant or a missing volume changes what the destination row can show.
                if (job is ExportState.Failed) refreshDestination()
            }
        }
    }

    fun reload() {
        loading?.cancel()
        mutableState.update { it.copy(torrent = TorrentLoad.Loading) }
        loading = viewModelScope.launch {
            val torrent = loadTorrent(catalog, hash)
            mutableState.update { it.copy(torrent = torrent) }
        }
    }

    private fun refreshDestination() {
        viewModelScope.launch {
            val folder = withContext(io) { folders.remembered() }
            mutableState.update { it.copy(destination = folder) }
        }
    }

    /** Result of the tree picker; null when the user backed out (or a root was refused). */
    fun onFolderPicked(tree: String?) {
        if (tree == null) { mutableState.update { it.copy(pickerHint = true) }; return }
        viewModelScope.launch {
            val folder = withContext(io) { folders.choose(tree) }
            mutableState.update {
                if (folder == null) it.copy(pickerHint = true)
                else it.copy(destination = folder, pickerHint = false, openFolderFailed = false)
            }
        }
    }

    fun selectPolicy(policy: ConflictPolicy) = mutableState.update {
        if (policy == ConflictPolicy.REPLACE && it.policy != ConflictPolicy.REPLACE) it.copy(confirmReplace = true)
        else it.copy(policy = policy, confirmReplace = false)
    }

    fun confirmReplace() = mutableState.update { it.copy(policy = ConflictPolicy.REPLACE, confirmReplace = false) }

    fun dismissReplace() = mutableState.update { it.copy(confirmReplace = false) }

    /** Export and Retry: does nothing without a ready torrent and a destination, or while a job runs. */
    fun export() {
        val current = state.value
        val destination = current.destination ?: return
        if (current.torrent !is TorrentLoad.Ready || current.active) return
        jobs.start(hash, destination.tree, current.policy)
    }

    fun cancel() = jobs.cancel(hash)

    fun onOpenFolderFailed() = mutableState.update { it.copy(openFolderFailed = true) }
}
