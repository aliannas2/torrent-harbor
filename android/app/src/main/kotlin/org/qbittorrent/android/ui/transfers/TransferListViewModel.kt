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

/** Hash to [SyncSnapshot.incarnations] value; an entry applies only to that torrent instance. */
typealias Targets = Map<String, Long>

/** Keeps entries whose torrent is still the same instance; a removed or re-added hash drops out. */
internal fun Targets.live(snapshot: SyncSnapshot): Targets =
    filter { (hash, incarnation) -> hash in snapshot.torrents && snapshot.incarnations[hash] == incarnation }

sealed interface PendingDialog {
    /** Torrent instances the user confirmed against; never re-resolved to a returning hash. */
    val targets: Targets
    val hashes: List<String> get() = targets.keys.toList()
    fun withTargets(targets: Targets): PendingDialog

    data class Delete(override val targets: Targets, val deleteFiles: Boolean = false) : PendingDialog {
        override fun withTargets(targets: Targets) = copy(targets = targets)
    }
    data class Recheck(override val targets: Targets) : PendingDialog {
        override fun withTargets(targets: Targets) = copy(targets = targets)
    }
    data class Category(override val targets: Targets, val current: String) : PendingDialog {
        override fun withTargets(targets: Targets) = copy(targets = targets)
    }
    data class Tags(override val targets: Targets, val current: Set<String>) : PendingDialog {
        override fun withTargets(targets: Targets) = copy(targets = targets)
    }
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
    /** Rows each status filter would show under the current category, tag and query. */
    val filterCounts: Map<StatusFilter, Int> = emptyMap(),
) { val selecting get() = selection.isNotEmpty() }

private val stateRank = listOf(
    setOf("downloading", "forcedDL", "metaDL", "forcedMetaDL"), setOf("stalledDL"), setOf("queuedDL"),
    setOf("checkingDL", "checkingUP", "checkingResumeData", "allocating", "moving"),
    setOf("uploading", "forcedUP"), setOf("stalledUP"), setOf("queuedUP"),
    setOf("stoppedDL"), setOf("stoppedUP"), setOf("error", "missingFiles"))
internal fun rankOf(state: String) = stateRank.indexOfFirst { state in it }.let { if (it < 0) stateRank.size else it }

/** Count per status filter, keeping the other active controls so chip counts match the list. */
internal fun filterCounts(snapshot: SyncSnapshot, controls: ListControls): Map<StatusFilter, Int> {
    val query = controls.query.trim()
    val states = snapshot.torrents.values.filter { torrent ->
        (controls.category == null || torrent.category == controls.category) &&
            (controls.tag == null || controls.tag in TransferRow("", torrent).tags) &&
            (query.isEmpty() || torrent.name.contains(query, ignoreCase = true))
    }.map { it.state }
    return StatusFilter.entries.associateWith { filter -> states.count(filter::matches) }
}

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
    private val selection = MutableStateFlow<Targets>(emptyMap())
    private val dialog = MutableStateFlow<PendingDialog?>(null)
    private val message = MutableStateFlow<TransferMessage?>(null)
    private var syncJob: Job? = null

    val state: StateFlow<TransferListUiState> = combine(sync.snapshot, controls, selection, dialog, message) {
            snapshot, controls, selected, dialog, message ->
        TransferListUiState(
            rows = visibleRows(snapshot, controls),
            filterCounts = filterCounts(snapshot, controls),
            totalCount = snapshot.torrents.size,
            controls = controls,
            // Removed or re-added torrents can never stay selected or receive an action.
            selection = selected.live(snapshot).keys,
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

    init {
        // Drop stale intent as soon as a snapshot shows the torrent gone or replaced. Actions also
        // re-check incarnations, so a conflated snapshot cannot resurrect an old selection.
        viewModelScope.launch {
            sync.snapshot.collect { snapshot ->
                selection.update { it.live(snapshot) }
                dialog.update { pending ->
                    pending?.targets?.live(snapshot)?.takeIf { it.isNotEmpty() }?.let(pending::withTargets)
                }
            }
        }
    }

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

    private fun incarnation(hash: String): Long? =
        sync.snapshot.value.takeIf { hash in it.torrents }?.incarnations?.get(hash)

    fun longPress(hash: String) { incarnation(hash)?.let { id -> selection.update { it + (hash to id) } } }
    fun toggleSelection(hash: String) {
        val id = incarnation(hash) ?: return
        selection.update { if (it[hash] == id) it - hash else it + (hash to id) }
    }
    fun selectAllVisible() {
        val snapshot = sync.snapshot.value
        selection.update { it.live(snapshot) + visibleRows(snapshot, controls.value).associate { row -> row.hash to snapshot.incarnations.getValue(row.hash) } }
    }
    fun clearSelection() { selection.value = emptyMap() }
    fun dismissMessage() { message.value = null }

    /** Explicit row hashes are fresh intent on the current instance; otherwise the live selection. */
    private fun targets(hashes: List<String>?): Targets =
        hashes?.mapNotNull { hash -> incarnation(hash)?.let { hash to it } }?.toMap()
            ?: selection.value.live(sync.snapshot.value)

    fun start(hashes: List<String>? = null) = run(TorrentAction.START, targets(hashes)) { torrents.start(it) }
    fun stop(hashes: List<String>? = null) = run(TorrentAction.STOP, targets(hashes)) { torrents.stop(it) }
    fun toggleSequential(hashes: List<String>? = null) =
        run(TorrentAction.SEQUENTIAL, targets(hashes)) { torrents.toggleSequential(it) }
    fun setForceStart(hashes: List<String>? = null) {
        val targets = targets(hashes)
        // Enable unless every target is already forced; mirrors the WebUI toggle.
        val enable = !targets.keys.all { sync.snapshot.value.torrents[it]?.forceStart == true }
        run(TorrentAction.FORCE_START, targets) { torrents.setForceStart(it, enable) }
    }
    fun startAll() = run(TorrentAction.START_ALL, null) { torrents.startAll() }
    fun stopAll() = run(TorrentAction.STOP_ALL, null) { torrents.stopAll() }
    fun toggleAltSpeed() = run(TorrentAction.ALT_SPEED, null) { torrents.toggleAltSpeedLimits() }

    fun requestRecheck(hashes: List<String>? = null) = open(targets(hashes)) { PendingDialog.Recheck(it) }
    /** "Also delete downloaded files" always starts off, every time the sheet opens. */
    fun requestDelete(hashes: List<String>? = null) = open(targets(hashes)) { PendingDialog.Delete(it, deleteFiles = false) }
    fun requestCategory(hashes: List<String>? = null) = open(targets(hashes)) { targets ->
        PendingDialog.Category(targets, targets.keys.map { sync.snapshot.value.torrents.getValue(it).category }.distinct().singleOrNull() ?: "")
    }
    fun requestTags(hashes: List<String>? = null) = open(targets(hashes)) { targets ->
        PendingDialog.Tags(targets, targets.keys.map { TransferRow(it, sync.snapshot.value.torrents.getValue(it)).tags.toSet() }
            .reduce { a, b -> a intersect b })
    }
    fun setDeleteFiles(enabled: Boolean) = dialog.update { (it as? PendingDialog.Delete)?.copy(deleteFiles = enabled) ?: it }
    fun dismissDialog() { dialog.value = null }

    fun confirmDialog(category: String? = null, tags: Set<String>? = null) {
        when (val pending = dialog.value ?: return) {
            // Confirmed instances only; a hash that left and returned needs a new confirmation.
            is PendingDialog.Delete -> run(TorrentAction.DELETE, pending.targets) { torrents.delete(it, pending.deleteFiles) }
            is PendingDialog.Recheck -> run(TorrentAction.RECHECK, pending.targets) { torrents.recheck(it) }
            is PendingDialog.Category -> run(TorrentAction.SET_CATEGORY, pending.targets) {
                torrents.setCategory(it, category ?: pending.current)
            }
            is PendingDialog.Tags -> run(TorrentAction.SET_TAGS, pending.targets) {
                torrents.setTags(it, (tags ?: pending.current).sorted())
            }
        }
        dialog.value = null
    }

    private fun open(targets: Targets, build: (Targets) -> PendingDialog) {
        if (targets.isNotEmpty()) dialog.value = build(targets)
    }

    /** [targets] null marks a global action; an empty explicit selection is a no-op. */
    private fun run(action: TorrentAction, targets: Targets?, block: suspend (List<String>) -> Unit) {
        if (targets != null && targets.isEmpty()) return
        viewModelScope.launch {
            // Re-validate at dispatch: a poll may have replaced a target since the user's intent.
            val live = targets?.live(sync.snapshot.value)?.keys?.toList()
            if (live != null && live.isEmpty()) return@launch
            try {
                block(live.orEmpty())
                message.value = TransferMessage.Sent(action, live?.size ?: sync.snapshot.value.torrents.size, sync.snapshot.value.fixture)
                if (targets != null) clearSelection()
                sync.refresh()
            } catch (error: ApiError) {
                message.value = TransferMessage.Failed(action, error)
            }
        }
    }
}
