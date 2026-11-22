// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.transfers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.model.TorrentSummary
import org.qbittorrent.android.data.ServerState
import org.qbittorrent.android.data.SyncRepository
import org.qbittorrent.android.data.SyncSnapshot
import org.qbittorrent.android.data.TorrentRepository

/** Status filters follow TorrentImpl::isDownloading/isUploading/isCompleted/isStopped/isErrored. */
enum class StatusFilter(val states: Set<String>?) {
    ALL(null),
    DOWNLOADING(setOf("downloading", "metaDL", "forcedMetaDL", "stalledDL", "checkingDL", "stoppedDL", "queuedDL", "forcedDL")),
    SEEDING(setOf("uploading", "stalledUP", "checkingUP", "queuedUP", "forcedUP")),
    COMPLETED(setOf("uploading", "stalledUP", "checkingUP", "stoppedUP", "queuedUP", "forcedUP")),
    PAUSED(setOf("stoppedDL", "stoppedUP")),
    ERRORED(setOf("error", "missingFiles"));
    fun matches(state: String) = states == null || state in states
}

enum class SortKey { NAME, PROGRESS, STATE, ADDED_ON, DOWNLOAD_SPEED }

enum class TorrentAction { START, STOP, RECHECK, DELETE, SET_CATEGORY, SET_TAGS, FORCE_START,
    SEQUENTIAL, START_ALL, STOP_ALL, ALT_SPEED }

data class ListControls(val filter: StatusFilter = StatusFilter.ALL, val category: String? = null,
                        val tag: String? = null, val query: String = "",
                        val sort: SortKey = SortKey.ADDED_ON, val descending: Boolean = true)

data class TransferRow(val hash: String, val torrent: TorrentSummary) {
    val tags: List<String> get() = torrent.tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }
}

sealed interface PendingDialog {
    data class Delete(val hashes: List<String>, val deleteFiles: Boolean = false) : PendingDialog
    data class Recheck(val hashes: List<String>) : PendingDialog
    data class Category(val hashes: List<String>, val current: String) : PendingDialog
    data class Tags(val hashes: List<String>, val current: Set<String>) : PendingDialog
}

sealed interface TransferMessage {
    /** Fixture backends never reach an engine; the UI says so explicitly. */
    data class Sent(val action: TorrentAction, val count: Int, val fixture: Boolean) : TransferMessage
    data class Failed(val action: TorrentAction, val error: ApiError) : TransferMessage
}

data class TransferListUiState(
    val rows: List<TransferRow> = emptyList(),
    val totalCount: Int = 0,
    val controls: ListControls = ListControls(),
    val selection: Set<String> = emptySet(),
    val categories: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val server: ServerState = ServerState(),
    val loaded: Boolean = false,
    val error: ApiError? = null,
    val incompleteRows: Int = 0,
    val fixture: Boolean = false,
    val dialog: PendingDialog? = null,
    val message: TransferMessage? = null,
) { val selecting get() = selection.isNotEmpty() }

private val stateRank = listOf(
    setOf("downloading", "forcedDL", "metaDL", "forcedMetaDL"), setOf("stalledDL"), setOf("queuedDL"),
    setOf("checkingDL", "checkingUP", "checkingResumeData", "allocating", "moving"),
    setOf("uploading", "forcedUP"), setOf("stalledUP"), setOf("queuedUP"),
    setOf("stoppedDL"), setOf("stoppedUP"), setOf("error", "missingFiles"))
internal fun rankOf(state: String) = stateRank.indexOfFirst { state in it }.let { if (it < 0) stateRank.size else it }

/** Pure list derivation; ties fall back to name then hash so the order is stable across polls. */
internal fun visibleRows(snapshot: SyncSnapshot, controls: ListControls): List<TransferRow> {
    val query = controls.query.trim()
    val rows = snapshot.torrents.map { (hash, torrent) -> TransferRow(hash, torrent) }.filter { row ->
        controls.filter.matches(row.torrent.state) &&
            (controls.category == null || row.torrent.category == controls.category) &&
            (controls.tag == null || controls.tag in row.tags) &&
            (query.isEmpty() || row.torrent.name.contains(query, ignoreCase = true))
    }
    val primary: Comparator<TransferRow> = when (controls.sort) {
        SortKey.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.torrent.name }
        SortKey.PROGRESS -> compareBy { it.torrent.progress }
        SortKey.STATE -> compareBy { rankOf(it.torrent.state) }
        SortKey.ADDED_ON -> compareBy { it.torrent.addedOn }
        SortKey.DOWNLOAD_SPEED -> compareBy { it.torrent.dlspeed }
    }
    val ordered = if (controls.descending) primary.reversed() else primary
    return rows.sortedWith(ordered.thenBy(String.CASE_INSENSITIVE_ORDER) { it.torrent.name }.thenBy { it.hash })
}

class TransferListViewModel(private val sync: SyncRepository, private val torrents: TorrentRepository) : ViewModel() {
    private val controls = MutableStateFlow(ListControls())
    private val selection = MutableStateFlow<Set<String>>(emptySet())
    private val dialog = MutableStateFlow<PendingDialog?>(null)
    private val message = MutableStateFlow<TransferMessage?>(null)
    private var syncJob: Job? = null

    val state: StateFlow<TransferListUiState> = combine(sync.snapshot, controls, selection, dialog, message) {
            snapshot, controls, selected, dialog, message ->
        TransferListUiState(
            rows = visibleRows(snapshot, controls),
            totalCount = snapshot.torrents.size,
            controls = controls,
            // Removed torrents can never stay selected or receive an action.
            selection = selected intersect snapshot.torrents.keys,
            categories = snapshot.categories.sorted(),
            tags = snapshot.tags.sorted(),
            server = snapshot.serverState,
            loaded = snapshot.loaded,
            error = snapshot.error,
            incompleteRows = snapshot.incompleteRows.size,
            fixture = snapshot.fixture,
            dialog = dialog,
            message = message,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, TransferListUiState(fixture = sync.snapshot.value.fixture))

    /** Poll only while the list is visible; the screen calls [stopSync] on lifecycle stop. */
    fun startSync() { if (syncJob?.isActive != true) syncJob = viewModelScope.launch { sync.pollWhileActive() } }
    fun stopSync() { syncJob?.cancel(); syncJob = null }
    fun retry() { viewModelScope.launch { sync.refresh() } }

    fun setFilter(filter: StatusFilter) = controls.update { it.copy(filter = filter) }
    fun setCategory(category: String?) = controls.update { it.copy(category = category) }
    fun setTag(tag: String?) = controls.update { it.copy(tag = tag) }
    fun setQuery(query: String) = controls.update { it.copy(query = query) }
    fun setSort(key: SortKey) = controls.update {
        if (it.sort == key) it.copy(descending = !it.descending) else it.copy(sort = key, descending = key != SortKey.NAME)
    }

    fun longPress(hash: String) = selection.update { current -> current + hash }
    fun toggleSelection(hash: String) = selection.update { if (hash in it) it - hash else it + hash }
    fun selectAllVisible() = selection.update { it + visibleRows(sync.snapshot.value, controls.value).map(TransferRow::hash) }
    fun clearSelection() { selection.value = emptySet() }
    fun dismissMessage() { message.value = null }

    private fun targets(hashes: List<String>?) = (hashes ?: selection.value.toList())
        .filter { it in sync.snapshot.value.torrents }

    fun start(hashes: List<String>? = null) = run(TorrentAction.START, targets(hashes)) { torrents.start(it) }
    fun stop(hashes: List<String>? = null) = run(TorrentAction.STOP, targets(hashes)) { torrents.stop(it) }
    fun toggleSequential(hashes: List<String>? = null) =
        run(TorrentAction.SEQUENTIAL, targets(hashes)) { torrents.toggleSequential(it) }
    fun setForceStart(hashes: List<String>? = null) {
        val targets = targets(hashes)
        // Enable unless every target is already forced; mirrors the WebUI toggle.
        val enable = !targets.all { sync.snapshot.value.torrents[it]?.forceStart == true }
        run(TorrentAction.FORCE_START, targets) { torrents.setForceStart(it, enable) }
    }
    fun startAll() = run(TorrentAction.START_ALL, null) { torrents.startAll() }
    fun stopAll() = run(TorrentAction.STOP_ALL, null) { torrents.stopAll() }
    fun toggleAltSpeed() = run(TorrentAction.ALT_SPEED, null) { torrents.toggleAltSpeedLimits() }

    fun requestRecheck(hashes: List<String>? = null) = open(targets(hashes)) { PendingDialog.Recheck(it) }
    /** "Also delete downloaded files" always starts off, every time the sheet opens. */
    fun requestDelete(hashes: List<String>? = null) = open(targets(hashes)) { PendingDialog.Delete(it, deleteFiles = false) }
    fun requestCategory(hashes: List<String>? = null) = open(targets(hashes)) { targets ->
        PendingDialog.Category(targets, targets.map { sync.snapshot.value.torrents.getValue(it).category }.distinct().singleOrNull() ?: "")
    }
    fun requestTags(hashes: List<String>? = null) = open(targets(hashes)) { targets ->
        PendingDialog.Tags(targets, targets.map { TransferRow(it, sync.snapshot.value.torrents.getValue(it)).tags.toSet() }
            .reduce { a, b -> a intersect b })
    }
    fun setDeleteFiles(enabled: Boolean) = dialog.update { (it as? PendingDialog.Delete)?.copy(deleteFiles = enabled) ?: it }
    fun dismissDialog() { dialog.value = null }

    fun confirmDialog(category: String? = null, tags: Set<String>? = null) {
        when (val pending = dialog.value ?: return) {
            is PendingDialog.Delete -> run(TorrentAction.DELETE, targets(pending.hashes)) { torrents.delete(it, pending.deleteFiles) }
            is PendingDialog.Recheck -> run(TorrentAction.RECHECK, targets(pending.hashes)) { torrents.recheck(it) }
            is PendingDialog.Category -> run(TorrentAction.SET_CATEGORY, targets(pending.hashes)) {
                torrents.setCategory(it, category ?: pending.current)
            }
            is PendingDialog.Tags -> run(TorrentAction.SET_TAGS, targets(pending.hashes)) {
                torrents.setTags(it, (tags ?: pending.current).sorted())
            }
        }
        dialog.value = null
    }

    private fun open(targets: List<String>, build: (List<String>) -> PendingDialog) {
        if (targets.isNotEmpty()) dialog.value = build(targets)
    }

    /** [targets] null marks a global action; an empty explicit selection is a no-op. */
    private fun run(action: TorrentAction, targets: List<String>?, block: suspend (List<String>) -> Unit) {
        if (targets != null && targets.isEmpty()) return
        viewModelScope.launch {
            try {
                block(targets.orEmpty())
                message.value = TransferMessage.Sent(action, targets?.size ?: sync.snapshot.value.torrents.size, sync.snapshot.value.fixture)
                if (targets != null) clearSelection()
                sync.refresh()
            } catch (error: ApiError) {
                message.value = TransferMessage.Failed(action, error)
            }
        }
    }
}
