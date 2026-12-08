// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.details

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.model.MetadataFile
import org.qbittorrent.android.api.model.TorrentFile
import org.qbittorrent.android.api.model.TorrentProperties
import org.qbittorrent.android.api.model.TorrentSummary
import org.qbittorrent.android.api.model.Tracker
import org.qbittorrent.android.data.FilePriority
import org.qbittorrent.android.data.DetailsRepository
import org.qbittorrent.android.data.PeerRow
import org.qbittorrent.android.data.PeersState
import org.qbittorrent.android.data.ShareLimits
import org.qbittorrent.android.data.SharePolicy
import org.qbittorrent.android.data.SyncRepository
import org.qbittorrent.android.data.SyncSnapshot
import org.qbittorrent.android.data.TorrentRepository
import org.qbittorrent.android.data.downloads.downloadFolderPath
import org.qbittorrent.android.data.downloads.downloadedFilePath
import org.qbittorrent.android.data.downloads.singleDownloadPath
import org.qbittorrent.android.ui.add.buildFileTree

enum class DetailsTab { GENERAL, FILES, TRACKERS, PEERS }

enum class DetailAction { START, STOP, FORCE_START, RECHECK, REANNOUNCE, LOCATION, RENAME, EXPORT, DELETE,
    DOWNLOAD_LIMIT, UPLOAD_LIMIT, SHARE_LIMITS, FILE_PRIORITY, RENAME_FILE, ADD_TRACKERS, EDIT_TRACKER,
    REMOVE_TRACKER, MANAGED_TRACKERS, BAN_PEER }

enum class ShareMode { GLOBAL, UNLIMITED, CUSTOM }

/** A files-tab row: [indexes] are engine file indexes, [path] the engine-relative path. */
data class FileRow(val key: String, val name: String, val path: String, val depth: Int, val folder: Boolean,
                   val indexes: List<Int>, val size: Long, val progress: Double, val priority: Int)

internal fun fileRows(files: List<TorrentFile>): List<FileRow> {
    val ordered = files.sortedBy { it.index }
    return buildFileTree(ordered.map { MetadataFile(it.name, it.size) }).map { node ->
        val members = node.files.map { ordered[it] }
        val size = members.sumOf { it.size }
        val done = members.sumOf { it.size * it.progress.coerceIn(0.0, 1.0) }
        FileRow(node.key, node.name, if (node.folder) node.key.trimEnd('/') else members.single().name, node.depth,
            node.folder, members.map { it.index }, size,
            if (size > 0) done / size else members.minOfOrNull { it.progress } ?: 0.0,
            members.map { it.priority }.distinct().singleOrNull() ?: FilePriority.MIXED)
    }
}

/** `torrents/pieceStates`: 0 missing, 1 downloading, 2 downloaded. Buckets keep the bar bounded. */
internal fun bucketPieces(states: List<Int>, buckets: Int = 120): List<Int> {
    if (states.isEmpty()) return emptyList()
    val count = minOf(buckets, states.size)
    return List(count) { bucket ->
        val slice = states.subList(bucket * states.size / count, (bucket + 1) * states.size / count)
        when { slice.all { it == 2 } -> 2; slice.any { it != 0 } -> 1; else -> 0 }
    }
}

/** A single path segment for renameFile/renameFolder and location sub-folders. */
internal fun validName(name: String): String? =
    name.trim().takeIf { it.isNotEmpty() && it != "." && it != ".." && it.none { c -> c == '/' || c == '\\' || c.code < 0x20 } }

/** Limit dialogs take KiB/s; blank or 0 means unlimited (the engine maps 0 to -1). */
internal fun parseLimitKiB(text: String): Long? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return 0
    val value = trimmed.toLongOrNull() ?: return null
    return if (value in 0..(Int.MAX_VALUE / 1024)) value * 1024 else null
}

/** Only app-owned roots, optionally with one validated sub-folder; never an arbitrary path. */
internal fun appOwnedLocation(roots: List<String>, root: String, subfolder: String): String? {
    if (root !in roots) return null
    if (subfolder.isBlank()) return root
    return validName(subfolder)?.let { "$root/$it" }
}

private val trackerSchemes = setOf("http", "https", "udp", "ws", "wss")
internal fun validTrackerUrl(url: String): Boolean = try {
    val uri = URI(url.trim())
    uri.scheme?.lowercase() in trackerSchemes && !uri.host.isNullOrEmpty()
} catch (_: URISyntaxException) { false }

/** Newline-separated input; one blank line starts the next tier (`parseTrackerEntries`). */
internal fun parseTrackerInput(text: String): List<String>? {
    val lines = text.lines().map { it.trim() }.dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }
    if (lines.isEmpty() || lines.any { it.isNotEmpty() && !validTrackerUrl(it) }) return null
    return lines.filterIndexed { i, line -> line.isNotEmpty() || lines[i - 1].isNotEmpty() }
}

/** DHT/PeX/LSD rows from torrentscontroller.cpp `getStickyTrackers`: read-only, never sent back. */
val Tracker.sticky: Boolean get() = tier < 0 || url.startsWith("** [")

sealed interface DetailsDialog {
    data object Recheck : DetailsDialog
    data class Delete(val deleteFiles: Boolean = false) : DetailsDialog
    data class Limit(val upload: Boolean, val bytesPerSecond: Long, val invalid: Boolean = false) : DetailsDialog
    /** [policy] is kept for custom and unlimited edits; [unknownPolicy] means the snapshot lacks a usable one. */
    data class Share(val current: ShareLimits?, val policy: SharePolicy?, val invalid: Boolean = false,
                     val unknownPolicy: Boolean = false) : DetailsDialog
    data class Location(val current: String, val roots: List<String>, val invalid: Boolean = false) : DetailsDialog
    data class Rename(val current: String, val invalid: Boolean = false) : DetailsDialog
    data class RenameFile(val row: FileRow, val invalid: Boolean = false) : DetailsDialog
    data class AddTrackers(val invalid: Boolean = false) : DetailsDialog
    data class EditTracker(val tracker: Tracker, val invalid: Boolean = false) : DetailsDialog
    data class RemoveTracker(val url: String) : DetailsDialog
    data class BanPeer(val address: String) : DetailsDialog
}

sealed interface DetailsMessage {
    /** Fixture backends never reach an engine; the UI says so explicitly. */
    data class Sent(val action: DetailAction, val fixture: Boolean) : DetailsMessage
    data class Failed(val action: DetailAction, val error: ApiError) : DetailsMessage
    /** The export destination could not be written; distinct from engine errors. */
    data object WriteFailed : DetailsMessage
}

data class DetailsUiState(
    val hash: String,
    val tab: DetailsTab = DetailsTab.GENERAL,
    val torrent: TorrentSummary? = null,
    val loaded: Boolean = false,
    /** The opened torrent instance left the snapshot, or its hash now belongs to a new instance. */
    val removed: Boolean = false,
    val properties: TorrentProperties? = null,
    val pieces: List<Int>? = null,
    val files: List<FileRow>? = null,
    val trackers: List<Tracker>? = null,
    val managedTrackersExcluded: Boolean? = null,
    val peers: List<PeerRow>? = null,
    val incompletePeers: Int = 0,
    val tabError: ApiError? = null,
    val syncError: ApiError? = null,
    val fixture: Boolean = false,
    val dialog: DetailsDialog? = null,
    val message: DetailsMessage? = null,
    /** Set after a confirmed delete succeeds; the screen leaves Details. */
    val closed: Boolean = false,
) {
    val actionable get() = torrent != null && !removed

    private val browsableTorrent get() = torrent?.takeIf { actionable && !fixture && !closed }
    val openFolderPath get() = browsableTorrent?.downloadFolderPath
    val openSingleFilePath get() = browsableTorrent?.takeIf {
        it.hasMetadata && it.progress >= 1.0 && it.state != "missingFiles"
    }?.singleDownloadPath

    fun openFilePath(row: FileRow): String? = browsableTorrent
        ?.takeIf { it.hasMetadata && it.state != "missingFiles" && !row.folder && row.progress >= 1.0 }
        ?.downloadedFilePath(row.path)
}

/**
 * Torrent details (UI-PLAN 5.4). Every 2 s while STARTED it refreshes `sync/maindata` (state,
 * removal and incarnation) and only the visible tab's endpoint. Actions apply to the torrent
 * instance that was opened; a hash that leaves and returns is shown as removed.
 *
 * The lifecycle-owned poll job is the only reader. Retry and post-action refresh only wake it,
 * so they never read while stopped. A response for a cancelled job or a tab that is no longer
 * visible is dropped before it can touch the tab error or the peers rid.
 */
class TorrentDetailsViewModel(
    private val handle: SavedStateHandle,
    val hash: String,
    private val sync: SyncRepository,
    private val torrents: TorrentRepository,
    private val details: DetailsRepository,
    private var savePaths: List<String>,
    private val intervalMillis: Long = 2_000,
) : ViewModel() {
    private val initialTab = handle.get<String>(TAB_KEY)?.let { name -> DetailsTab.entries.firstOrNull { it.name == name } }
        ?: DetailsTab.GENERAL
    private val _state = MutableStateFlow(DetailsUiState(hash, initialTab, fixture = sync.snapshot.value.fixture))
    val state: StateFlow<DetailsUiState> = _state.asStateFlow()
    private val tab = MutableStateFlow(initialTab)
    private var identity: Long? = null
    private var peers = PeersState(hash)
    private var pollJob: Job? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)

    init {
        viewModelScope.launch { sync.snapshot.collect(::observe) }
    }

    private fun observe(snapshot: SyncSnapshot) {
        val current = snapshot.incarnations[hash]?.takeIf { hash in snapshot.torrents || hash in snapshot.incompleteRows }
        if (identity == null && current != null && !_state.value.removed) identity = current
        val removed = _state.value.removed || (snapshot.loaded && (current == null || current != identity))
        _state.update {
            it.copy(torrent = if (removed) it.torrent else snapshot.torrents[hash] ?: it.torrent,
                loaded = it.loaded || snapshot.loaded, removed = removed, syncError = snapshot.error,
                fixture = snapshot.fixture, dialog = if (removed) null else it.dialog)
        }
    }

    /** The screen calls these from a lifecycle STARTED effect; nothing polls while stopped. */
    fun startPolling() {
        if (pollJob?.isActive == true) return
        pollJob = viewModelScope.launch {
            tab.collectLatest { visible ->
                // The engine keeps one torrentPeers rid per session: always restart from a full update.
                if (visible == DetailsTab.PEERS) peers = PeersState(hash)
                // This tick already covers a wake requested before it started.
                wake.tryReceive()
                while (tab.value == visible) {
                    refresh(visible)
                    withTimeoutOrNull(intervalMillis) { wake.receive() }
                }
            }
        }
    }
    fun stopPolling() { pollJob?.cancel(); pollJob = null }

    /** Asks the visible tab's poll job for an immediate tick; ignored while stopped. */
    private fun requestRefresh() { if (pollJob?.isActive == true) wake.trySend(Unit) }

    /** True when this read's tab is no longer visible; throws if its job was cancelled. */
    private suspend fun stale(visible: DetailsTab): Boolean {
        currentCoroutineContext().ensureActive()
        return tab.value != visible
    }

    fun selectTab(next: DetailsTab) {
        handle[TAB_KEY] = next.name
        _state.update { it.copy(tab = next, tabError = null) }
        tab.value = next
    }

    internal suspend fun refresh(visible: DetailsTab = tab.value) {
        sync.refresh()
        // Apply the new snapshot now rather than waiting for the collector, so the first tick loads the tab.
        observe(sync.snapshot.value)
        if (_state.value.removed || identity == null) return
        try {
            when (visible) {
                DetailsTab.GENERAL -> {
                    val properties = details.properties(hash)
                    // Optional bar: a failed or absent piece map never hides the properties.
                    val pieces = if (properties.hasMetadata) optional { bucketPieces(details.pieceStates(hash)) } else null
                    if (stale(visible)) return
                    _state.update { it.copy(properties = properties, pieces = pieces, tabError = null) }
                }
                DetailsTab.FILES -> details.files(hash).let { files ->
                    if (stale(visible)) return
                    _state.update { it.copy(files = fileRows(files), tabError = null) }
                }
                DetailsTab.TRACKERS -> details.trackers(hash).let { list ->
                    val exclusion = optional { details.managedTrackersExcluded(hash) }
                    if (stale(visible)) return
                    _state.update { it.copy(trackers = list, managedTrackersExcluded = exclusion, tabError = null) }
                }
                DetailsTab.PEERS -> {
                    val response = details.peers(hash, peers.rid)
                    if (stale(visible)) return
                    peers = peers.apply(response)
                    val (rows, incomplete) = peers.rows()
                    _state.update { it.copy(peers = rows, incompletePeers = incomplete, tabError = null) }
                }
            }
        } catch (error: ApiError) {
            if (stale(visible)) return
            if (visible == DetailsTab.PEERS) peers = PeersState(hash)
            _state.update { it.copy(tabError = error) }
        }
    }

    private suspend fun <T> optional(block: suspend () -> T): T? = try { block() } catch (_: ApiError) { null }

    fun retry() = requestRefresh()
    fun dismissMessage() = _state.update { it.copy(message = null) }
    fun dismissDialog() = _state.update { it.copy(dialog = null) }
    private fun open(dialog: DetailsDialog) { if (_state.value.actionable) _state.update { it.copy(dialog = dialog) } }
    private fun invalid(transform: (DetailsDialog) -> DetailsDialog) = _state.update { s -> s.copy(dialog = s.dialog?.let(transform)) }

    // General tab
    fun start() = run(DetailAction.START) { torrents.start(listOf(hash)) }
    fun stop() = run(DetailAction.STOP) { torrents.stop(listOf(hash)) }
    fun toggleForceStart() {
        val enable = _state.value.torrent?.forceStart != true
        run(DetailAction.FORCE_START) { torrents.setForceStart(listOf(hash), enable) }
    }
    fun reannounce() = run(DetailAction.REANNOUNCE) { details.reannounce(hash) }
    fun requestRecheck() = open(DetailsDialog.Recheck)
    /** "Also delete downloaded files" always starts off. */
    fun requestDelete() = open(DetailsDialog.Delete(deleteFiles = false))
    fun setDeleteFiles(enabled: Boolean) = invalid { (it as? DetailsDialog.Delete)?.copy(deleteFiles = enabled) ?: it }
    fun confirmRecheck() {
        if (_state.value.dialog !is DetailsDialog.Recheck) return
        dismissDialog()
        run(DetailAction.RECHECK) { torrents.recheck(listOf(hash)) }
    }
    fun confirmDelete() {
        val dialog = _state.value.dialog as? DetailsDialog.Delete ?: return
        dismissDialog()
        run(DetailAction.DELETE, closeOnSuccess = true) { torrents.delete(listOf(hash), dialog.deleteFiles) }
    }

    fun requestDownloadLimit() = open(DetailsDialog.Limit(upload = false, _state.value.properties?.downloadLimit ?: -1))
    fun requestUploadLimit() = open(DetailsDialog.Limit(upload = true, _state.value.properties?.uploadLimit ?: -1))
    fun confirmLimit(text: String) {
        val dialog = _state.value.dialog as? DetailsDialog.Limit ?: return
        val bytes = parseLimitKiB(text) ?: return invalid { dialog.copy(invalid = true) }
        dismissDialog()
        if (dialog.upload) run(DetailAction.UPLOAD_LIMIT) { details.setUploadLimit(hash, bytes) }
        else run(DetailAction.DOWNLOAD_LIMIT) { details.setDownloadLimit(hash, bytes) }
    }

    fun requestShareLimits() = _state.value.torrent.let { t ->
        open(DetailsDialog.Share(t?.let {
            if (t.ratioLimit != null && t.seedingTimeLimit != null && t.inactiveSeedingTimeLimit != null)
                ShareLimits(t.ratioLimit, t.seedingTimeLimit, t.inactiveSeedingTimeLimit) else null
        }, currentSharePolicy()))
    }
    private fun currentSharePolicy() = _state.value.torrent?.let { SharePolicy.of(it.shareLimitAction, it.shareLimitsMode) }
    /** Custom fields are optional individually (blank means no limit for it), but at least one is required. */
    fun confirmShareLimits(mode: ShareMode, ratio: String = "", seedingMinutes: String = "", inactiveMinutes: String = "") {
        val dialog = _state.value.dialog as? DetailsDialog.Share ?: return
        val limits = when (mode) {
            ShareMode.GLOBAL -> ShareLimits.Global
            ShareMode.UNLIMITED -> ShareLimits.Unlimited
            ShareMode.CUSTOM -> customShareLimits(ratio, seedingMinutes, inactiveMinutes)
        } ?: return invalid { dialog.copy(invalid = true, unknownPolicy = false) }
        // setShareLimits writes all six fields. Global hands the policy back to the session
        // defaults, as the WebUI does; other edits keep the torrent's current action and mode,
        // read from the latest snapshot.
        val policy = if (mode == ShareMode.GLOBAL) SharePolicy.Default
            else currentSharePolicy() ?: return invalid { dialog.copy(invalid = false, unknownPolicy = true) }
        dismissDialog()
        run(DetailAction.SHARE_LIMITS) { details.setShareLimits(hash, limits, policy) }
    }

    fun updateSavePaths(paths: List<String>) {
        savePaths = paths
        _state.update { state ->
            val dialog = state.dialog as? DetailsDialog.Location ?: return@update state
            state.copy(dialog = dialog.copy(roots = paths))
        }
    }

    fun requestLocation() = open(DetailsDialog.Location(_state.value.torrent?.savePath ?: "", savePaths))
    fun confirmLocation(root: String, subfolder: String) {
        val dialog = _state.value.dialog as? DetailsDialog.Location ?: return
        val location = appOwnedLocation(savePaths, root, subfolder) ?: return invalid { dialog.copy(invalid = true) }
        dismissDialog()
        run(DetailAction.LOCATION) { details.setLocation(hash, location) }
    }

    fun requestRename() = open(DetailsDialog.Rename(_state.value.torrent?.name ?: ""))
    fun confirmRename(name: String) {
        val dialog = _state.value.dialog as? DetailsDialog.Rename ?: return
        // The engine replaces newlines and rejects empty names; reject both before sending.
        val clean = name.trim().takeIf { it.isNotEmpty() && it.none { c -> c.code < 0x20 } }
            ?: return invalid { dialog.copy(invalid = true) }
        dismissDialog()
        run(DetailAction.RENAME) { details.rename(hash, clean) }
    }

    /** Export writes only after the user picked a destination; fixture data never produces a file. */
    val canExport get() = _state.value.let { it.actionable && !it.fixture && it.torrent?.hasMetadata == true }
    fun recordFixtureExport() {
        if (_state.value.fixture && _state.value.actionable) _state.update { it.copy(message = DetailsMessage.Sent(DetailAction.EXPORT, true)) }
    }
    fun export(write: suspend (ByteArray) -> Unit) { if (canExport) run(DetailAction.EXPORT, refreshAfter = false) { write(details.export(hash)) } }

    // Files tab
    fun setFilePriority(row: FileRow, priority: Int) {
        if (priority !in FilePriority.choices || row.indexes.isEmpty() || row.priority == priority) return
        run(DetailAction.FILE_PRIORITY) { details.filePriority(hash, row.indexes, priority) }
    }
    fun requestRenameFile(row: FileRow) = open(DetailsDialog.RenameFile(row))
    fun confirmRenameFile(name: String) {
        val dialog = _state.value.dialog as? DetailsDialog.RenameFile ?: return
        val clean = validName(name) ?: return invalid { dialog.copy(invalid = true) }
        val old = dialog.row.path
        val parent = old.substringBeforeLast('/', "")
        val new = if (parent.isEmpty()) clean else "$parent/$clean"
        dismissDialog()
        if (new == old) return
        run(DetailAction.RENAME_FILE) {
            if (dialog.row.folder) details.renameFolder(hash, old, new) else details.renameFile(hash, old, new)
        }
    }

    // Trackers tab
    fun setManagedTrackersExcluded(excluded: Boolean) {
        if (_state.value.managedTrackersExcluded != excluded)
            run(DetailAction.MANAGED_TRACKERS) { details.excludeManagedTrackers(hash, excluded) }
    }
    fun requestAddTrackers() = open(DetailsDialog.AddTrackers())
    fun confirmAddTrackers(text: String) {
        val dialog = _state.value.dialog as? DetailsDialog.AddTrackers ?: return
        val urls = parseTrackerInput(text) ?: return invalid { dialog.copy(invalid = true) }
        dismissDialog()
        run(DetailAction.ADD_TRACKERS) { details.addTrackers(hash, urls) }
    }
    fun requestEditTracker(tracker: Tracker) { if (!tracker.sticky) open(DetailsDialog.EditTracker(tracker)) }
    fun confirmEditTracker(url: String, tierText: String) {
        val dialog = _state.value.dialog as? DetailsDialog.EditTracker ?: return
        val newUrl = url.trim()
        val tier = tierText.trim().toIntOrNull()
        if (!validTrackerUrl(newUrl) || tier == null || tier !in 0..255) return invalid { dialog.copy(invalid = true) }
        dismissDialog()
        if (newUrl == dialog.tracker.url && tier == dialog.tracker.tier) return
        run(DetailAction.EDIT_TRACKER) { details.editTracker(hash, dialog.tracker.url, newUrl, tier) }
    }
    fun requestRemoveTracker(tracker: Tracker) { if (!tracker.sticky) open(DetailsDialog.RemoveTracker(tracker.url)) }
    fun confirmRemoveTracker() {
        val dialog = _state.value.dialog as? DetailsDialog.RemoveTracker ?: return
        dismissDialog()
        run(DetailAction.REMOVE_TRACKER) { details.removeTrackers(hash, listOf(dialog.url)) }
    }
    fun reannounceTracker(tracker: Tracker) {
        if (!tracker.sticky) run(DetailAction.REANNOUNCE) { details.reannounce(hash, listOf(tracker.url)) }
    }

    // Peers tab
    fun requestBan(row: PeerRow) { row.banAddress?.let { open(DetailsDialog.BanPeer(it)) } }
    fun confirmBan() {
        val dialog = _state.value.dialog as? DetailsDialog.BanPeer ?: return
        dismissDialog()
        run(DetailAction.BAN_PEER) { details.banPeers(listOf(dialog.address)) }
    }

    private fun run(action: DetailAction, closeOnSuccess: Boolean = false, refreshAfter: Boolean = true, block: suspend () -> Unit) {
        if (!_state.value.actionable) return
        viewModelScope.launch {
            // Re-validate at dispatch: the opened instance must still be the one in the snapshot.
            val snapshot = sync.snapshot.value
            if (identity == null || snapshot.incarnations[hash] != identity || hash !in snapshot.torrents) return@launch
            try {
                block()
                _state.update { it.copy(message = DetailsMessage.Sent(action, snapshot.fixture), closed = it.closed || closeOnSuccess) }
                if (refreshAfter && !closeOnSuccess) requestRefresh()
            } catch (error: ApiError) {
                _state.update { it.copy(message = DetailsMessage.Failed(action, error)) }
            } catch (_: IOException) {
                _state.update { it.copy(message = DetailsMessage.WriteFailed) }
            }
        }
    }

    private companion object { const val TAB_KEY = "details-tab" }
}

/** WebUI share-ratio dialog semantics; null when a field is malformed or no criterion is set. */
internal fun customShareLimits(ratio: String, seedingMinutes: String, inactiveMinutes: String): ShareLimits? {
    fun <T : Comparable<T>> field(text: String, parse: (String) -> T?, min: T, max: T): Result<T?> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return Result.success(null)
        val value = parse(trimmed)?.takeIf { it in min..max } ?: return Result.failure(IllegalArgumentException())
        return Result.success(value)
    }
    // The WebUI inputs only require min="0"; the upper bounds just keep values finite and Int-safe.
    val r = field(ratio, String::toDoubleOrNull, 0.0, 1_000_000.0).getOrElse { return null }
    val s = field(seedingMinutes, String::toIntOrNull, 0, Int.MAX_VALUE).getOrElse { return null }
    val i = field(inactiveMinutes, String::toIntOrNull, 0, Int.MAX_VALUE).getOrElse { return null }
    if (r == null && s == null && i == null) return null
    return ShareLimits(r ?: ShareLimits.NONE.toDouble(), s ?: ShareLimits.NONE, i ?: ShareLimits.NONE)
}
