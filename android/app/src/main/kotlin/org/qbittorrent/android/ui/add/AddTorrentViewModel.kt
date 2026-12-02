// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.add

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.endpoints.AddOptions
import org.qbittorrent.android.api.endpoints.SearchResult
import org.qbittorrent.android.api.model.Metadata
import org.qbittorrent.android.api.model.MetadataFile
import org.qbittorrent.android.data.AddSource
import org.qbittorrent.android.data.AddTorrentRepository
import org.qbittorrent.android.data.FilePriority
import org.qbittorrent.android.data.Incoming
import org.qbittorrent.android.data.AppEventCategory
import org.qbittorrent.android.data.AppEventSink
import org.qbittorrent.android.data.InputRejection
import org.qbittorrent.android.data.LogSeverity
import org.qbittorrent.android.data.InputResult
import org.qbittorrent.android.data.SearchDownloadResolver
import org.qbittorrent.android.data.TorrentStaging
import org.qbittorrent.android.data.addKey
import org.qbittorrent.android.data.parseTextInput

/** Input kept across the engine gate and process recreation; [external] marks another app's intent. */
data class PendingInput(val source: AddSource, val external: Boolean)

sealed interface Preview {
    /** Magnets and links: nothing is fetched until the user asks (the engine would contact peers/hosts). */
    data object Idle : Preview
    data object Loading : Preview
    data class Pending(val hash: String?) : Preview
    data class Ready(val metadata: Metadata) : Preview
    /** The engine refused the input itself (A08): corrupt metainfo, unparsable magnet, non-torrent URL. */
    data class Rejected(val error: ApiError) : Preview
    data class Failed(val error: ApiError) : Preview
}

sealed interface Submission {
    data object Idle : Submission
    data object Submitting : Submission
    data class Added(val name: String, val ids: List<String>, val pending: Int, val fixture: Boolean) : Submission
    data class Failed(val error: ApiError) : Submission
}

/** One row of the flattened file tree; folders carry every file index beneath them. */
data class FileNode(val key: String, val name: String, val depth: Int, val folder: Boolean,
                    val files: List<Int>, val size: Long)

data class AddUiState(
    val input: PendingInput? = null,
    val rejection: InputRejection? = null,
    val staging: Boolean = false,
    val engineBound: Boolean = false,
    val fixture: Boolean = false,
    val preview: Preview = Preview.Idle,
    val tree: List<FileNode> = emptyList(),
    val priorities: List<Int> = emptyList(),
    val savePaths: List<String> = emptyList(),
    val savePath: String = "",
    val categories: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val category: String = "",
    val selectedTags: Set<String> = emptySet(),
    val start: Boolean = true,
    val sequential: Boolean = false,
    val firstLast: Boolean = false,
    val freeSpace: Long? = null,
    val submission: Submission = Submission.Idle,
) {
    val ready get() = preview as? Preview.Ready
    val selectedSize: Long get() = ready?.metadata?.info?.files?.withIndex()
        ?.filter { priorities.getOrNull(it.index) != FilePriority.SKIP }?.sumOf { it.value.length } ?: 0L
    val noFilesSelected get() = ready != null && priorities.isNotEmpty() && priorities.all { it == FilePriority.SKIP }
    val lowSpace get() = freeSpace != null && freeSpace - selectedSize < LOW_SPACE_RESERVE_BYTES
    /** The Add button is the explicit confirmation; nothing reaches `torrents/add` before it. */
    val canSubmit: Boolean get() {
        val source = input?.source ?: return false
        if (!engineBound || staging || submission == Submission.Submitting || savePath !in savePaths || noFilesSelected) return false
        return when (preview) {
            is Preview.Ready -> true
            Preview.Loading, is Preview.Rejected -> false
            // A staged file must pass parseMetadata first; magnets and links may be added without a preview.
            Preview.Idle, is Preview.Pending, is Preview.Failed -> source !is AddSource.File
        }
    }

    companion object {
        /** Owner default (UI-PLAN section 11): warn below this much space after the selected files. */
        const val LOW_SPACE_RESERVE_BYTES = 500L * 1024 * 1024
    }
}

/** Result of copying a content URI: staging outcome plus a sanitized display name. */
data class StagedContent(val result: TorrentStaging.Result, val displayName: String)

internal fun buildFileTree(files: List<MetadataFile>): List<FileNode> {
    class Dir(val key: String, val name: String) {
        val dirs = LinkedHashMap<String, Dir>()
        val files = mutableListOf<Int>()
    }
    val root = Dir("", "")
    files.forEachIndexed { index, file ->
        val parts = file.path.split('/').filter { it.isNotEmpty() }
        var dir = root
        parts.dropLast(1).forEach { part -> val parent = dir; dir = parent.dirs.getOrPut(part) { Dir(parent.key + part + "/", part) } }
        dir.files += index
    }
    val out = mutableListOf<FileNode>()
    fun all(dir: Dir): List<Int> = dir.files + dir.dirs.values.flatMap { all(it) }
    fun walk(dir: Dir, depth: Int) {
        dir.dirs.values.forEach { child ->
            val indices = all(child).sorted()
            out += FileNode(child.key, child.name, depth, true, indices, indices.sumOf { files[it].length })
            walk(child, depth + 1)
        }
        dir.files.forEach { index ->
            out += FileNode("$index", files[index].path.substringAfterLast('/'), depth, false, listOf(index), files[index].length)
        }
    }
    walk(root, 0)
    return out
}

/**
 * Add-torrent confirmation flow (UI-PLAN 5.3). Activity-scoped so external intents and the engine gate
 * share one pending input. [bind] attaches the engine session; a new session discards preview state.
 */
class AddTorrentViewModel(
    private val handle: SavedStateHandle,
    private val staging: TorrentStaging,
    private val stageContent: suspend (String) -> StagedContent,
    savePaths: List<String>,
    /** App-event history; records outcomes only, never URLs, magnet links or torrent names. */
    private val events: AppEventSink = AppEventSink.None,
) : ViewModel() {
    private val _state = MutableStateFlow(AddUiState(savePaths = savePaths, savePath = savePaths.firstOrNull().orEmpty()))
    val state: StateFlow<AddUiState> = _state.asStateFlow()
    /** Incremented whenever an intent or picker delivers input; the NavHost navigates to `add`. */
    val openRequests: StateFlow<Int> = handle.getStateFlow(KEY_OPEN, 0)

    private var defaultSavePath = savePaths.firstOrNull().orEmpty()
    private var explicitSavePath: String? = null
    private var repository: AddTorrentRepository? = null
    private var previewJob: Job? = null
    private var submitJob: Job? = null
    /** Advanced whenever the pending input is replaced or cleared; late results from older inputs are discarded. */
    private var generation = 0L
    /** Staged files an in-flight submission may still read; their deletion waits for that submission. */
    private val submittingFiles = mutableMapOf<String, Int>()

    init {
        restore()?.let { input ->
            val file = input.source as? AddSource.File
            if (file != null && !staging.exists(file.stagedId)) reject(InputRejection.FILE_MISSING)
            else _state.update { it.copy(input = input) }
        }
    }

    /** Id of the staged file saved state still references; pruning keeps it. */
    val pendingStagedId: String? get() = (_state.value.input?.source as? AddSource.File)?.stagedId

    fun receive(incoming: Incoming, external: Boolean) {
        handle[KEY_OPEN] = openRequests.value + 1
        when (incoming) {
            is Incoming.Text -> when (val result = parseTextInput(incoming.text)) {
                is InputResult.Accepted -> setInput(PendingInput(result.source, external))
                is InputResult.Rejected -> reject(result.reason)
            }
            is Incoming.Content -> {
                clearInput()
                _state.update { it.copy(staging = true, rejection = null, submission = Submission.Idle) }
                val owner = generation
                // Not cancelled on replacement: a cancelled copy could finish without its id reaching us.
                viewModelScope.launch {
                    val staged = stageContent(incoming.uri)
                    if (owner != generation) {
                        // Replaced or cancelled meanwhile: remove only this copy and leave the newer input alone.
                        (staged.result as? TorrentStaging.Result.Staged)?.let { staging.delete(it.id) }
                        return@launch
                    }
                    _state.update { it.copy(staging = false) }
                    when (val result = staged.result) {
                        is TorrentStaging.Result.Staged -> {
                            events.record(AppEventCategory.IMPORT, LogSeverity.INFO, "Imported a .torrent file (${result.size} bytes)")
                            setInput(PendingInput(AddSource.File(result.id, staged.displayName, result.size), external))
                        }
                        is TorrentStaging.Result.Rejected -> reject(result.reason)
                    }
                }
            }
            Incoming.Unsupported -> reject(InputRejection.UNSUPPORTED_INTENT)
        }
    }

    suspend fun receiveSearchResult(result: SearchResult, resolver: SearchDownloadResolver) {
        val owner = generation
        val source = resolver.resolve(result, staging)
        if (owner != generation) {
            (source as? AddSource.File)?.let { staging.delete(it.stagedId) }
            return
        }
        setInput(PendingInput(source, external = false))
        handle[KEY_OPEN] = openRequests.value + 1
    }

    /** Engine session for preview and submission; null while the engine is not RUNNING. */
    fun bind(repository: AddTorrentRepository?) {
        if (repository === this.repository) return
        this.repository = repository
        previewJob?.cancel(); submitJob?.cancel()
        _state.update { it.copy(engineBound = repository != null, fixture = repository?.fixture == true,
            preview = Preview.Idle, tree = emptyList(), priorities = emptyList(), categories = emptyList(),
            tags = emptyList(), category = "", selectedTags = emptySet(), freeSpace = null,
            submission = if (it.submission is Submission.Added) it.submission else Submission.Idle) }
        if (repository == null) return
        viewModelScope.launch {
            val categories = try { repository.categories() } catch (_: ApiError) { emptyList() }
            val tags = try { repository.tags() } catch (_: ApiError) { emptyList() }
            if (this@AddTorrentViewModel.repository === repository) _state.update { it.copy(categories = categories, tags = tags) }
        }
        refreshFreeSpace()
        autoPreview()
    }

    /** Explicit "Fetch file list" for magnets and links; polls like the upstream WebUI (1 s). */
    fun fetchMetadata() {
        val repo = repository ?: return
        val source = when (val s = _state.value.input?.source) {
            is AddSource.Magnet -> s.uri
            is AddSource.Url -> s.url
            else -> return
        }
        previewJob?.cancel()
        _state.update { it.copy(preview = Preview.Loading) }
        previewJob = viewModelScope.launch {
            while (true) {
                val metadata = try { repo.fetchMetadata(source) } catch (error: ApiError) {
                    showPreviewError(error); return@launch
                }
                if (metadata.info != null) { showReady(metadata); return@launch }
                _state.update { it.copy(preview = Preview.Pending(metadata.hash)) }
                delay(METADATA_POLL_MILLIS)
            }
        }
    }

    fun stopFetching() {
        previewJob?.cancel()
        _state.update { if (it.preview is Preview.Loading || it.preview is Preview.Pending) it.copy(preview = Preview.Idle) else it }
    }

    fun retryPreview() { if (_state.value.input?.source is AddSource.File) autoPreview() else fetchMetadata() }

    fun setPriority(node: FileNode, priority: Int) {
        if (priority !in OFFERED_PRIORITIES) return
        _state.update { state ->
            state.copy(priorities = state.priorities.mapIndexed { index, value -> if (index in node.files) priority else value })
        }
    }

    fun updateSavePaths(paths: List<String>, defaultPath: String?) {
        defaultSavePath = defaultPath.orEmpty()
        val selected = explicitSavePath ?: defaultSavePath
        val old = _state.value
        if (old.savePaths == paths && old.savePath == selected) return
        _state.update { it.copy(savePaths = paths, savePath = selected, freeSpace = null) }
        refreshFreeSpace()
    }

    fun setSavePath(path: String) {
        if (path !in _state.value.savePaths) return
        explicitSavePath = path
        _state.update { it.copy(savePath = path, freeSpace = null) }
        refreshFreeSpace()
    }
    fun setCategory(category: String) = _state.update { if (category.isEmpty() || category in it.categories) it.copy(category = category) else it }
    fun toggleTag(tag: String) = _state.update {
        if (tag !in it.tags) it else it.copy(selectedTags = if (tag in it.selectedTags) it.selectedTags - tag else it.selectedTags + tag)
    }
    fun setStart(enabled: Boolean) = _state.update { it.copy(start = enabled) }
    fun setSequential(enabled: Boolean) = _state.update { it.copy(sequential = enabled) }
    fun setFirstLast(enabled: Boolean) = _state.update { it.copy(firstLast = enabled) }

    /** The confirmation. Only this call submits; intents, staging and previews never add. */
    fun submit() {
        val state = _state.value
        val repo = repository ?: return
        val input = state.input ?: return
        if (!state.canSubmit) return
        previewJob?.cancel()
        val ready = state.ready?.metadata
        val custom = ready != null && state.priorities.any { it != FilePriority.NORMAL }
        val options = AddOptions(savePath = state.savePath, category = state.category, tags = state.selectedTags.sorted(),
            stopped = !state.start, sequential = state.sequential, firstLast = state.firstLast,
            filePriorities = if (custom) state.priorities else emptyList())
        _state.update { it.copy(submission = Submission.Submitting) }
        val owner = generation
        val file = (input.source as? AddSource.File)?.stagedId
        file?.let { submittingFiles[it] = (submittingFiles[it] ?: 0) + 1 }
        submitJob = viewModelScope.launch {
            var released = false
            try {
                val result = when (val source = input.source) {
                    is AddSource.File -> {
                        val bytes = staging.read(source.stagedId)
                        if (bytes == null) {
                            if (owner == generation) { _state.update { it.copy(submission = Submission.Idle) }; reject(InputRejection.FILE_MISSING) }
                            return@launch
                        }
                        if (custom) {
                            // addAction refuses filePriorities with uploads. Re-parse to refresh the engine's
                            // metadata cache, then add by info-hash exactly as the upstream WebUI does.
                            val parsed = repo.parseFile(bytes)
                            if (parsed.addKey() != ready!!.addKey()) throw ApiError.Parse
                            repo.addUrl(parsed.addKey(), options)
                        } else repo.addFile(bytes, options)
                    }
                    is AddSource.Magnet -> repo.addUrl(source.uri, options)
                    is AddSource.Url -> repo.addUrl(source.url, options)
                }
                val name = ready?.info?.name ?: when (val source = input.source) {
                    is AddSource.File -> source.displayName
                    is AddSource.Magnet -> source.displayName.orEmpty()
                    is AddSource.Url -> source.label
                }
                // A late result for a replaced input must not clear or mark the newer pending input.
                if (owner != generation) return@launch
                file?.let(::releaseSubmittingFile); released = true
                clearInput()
                _state.update { it.copy(submission = Submission.Added(name, result.addedTorrentIds, result.pendingCount, repo.fixture)) }
                events.record(AppEventCategory.ADD, LogSeverity.INFO, (if (repo.fixture) "FIXTURE " else "") +
                    "Add confirmed: ${result.addedTorrentIds.size} added, ${result.pendingCount} pending metadata")
            } catch (error: ApiError) {
                // Input stays staged so the user can retry or cancel.
                if (owner == generation) {
                    _state.update { it.copy(submission = Submission.Failed(error)) }
                    events.record(AppEventCategory.ADD, LogSeverity.WARNING, "Add failed: ${error.message}")
                }
            } finally {
                if (file != null && !released) {
                    releaseSubmittingFile(file)
                    if (owner != generation && file !in submittingFiles) staging.delete(file)
                }
            }
        }
    }

    fun dismissSubmissionError() = _state.update { if (it.submission is Submission.Failed) it.copy(submission = Submission.Idle) else it }

    /** Leaves the flow: stops polling, deletes the staged copy and forgets the input. Nothing is added. */
    fun cancel() {
        previewJob?.cancel(); submitJob?.cancel()
        clearInput()
        _state.update { it.copy(rejection = null, staging = false, submission = Submission.Idle) }
    }

    /** After a successful add the screen is left; the next entry starts empty. */
    fun finish() = _state.update { it.copy(submission = Submission.Idle, rejection = null) }

    private fun setInput(input: PendingInput) {
        clearInput()
        save(input)
        explicitSavePath = null
        _state.update { it.copy(input = input, rejection = null, staging = false, submission = Submission.Idle,
            savePath = defaultSavePath, freeSpace = null) }
        refreshFreeSpace()
        autoPreview()
    }

    private fun releaseSubmittingFile(id: String) {
        val count = submittingFiles[id] ?: return
        if (count > 1) submittingFiles[id] = count - 1 else submittingFiles.remove(id)
    }

    private fun reject(reason: InputRejection) {
        val category = if (reason in IMPORT_REJECTIONS) AppEventCategory.IMPORT else AppEventCategory.ADD
        events.record(category, LogSeverity.WARNING, "Input rejected: ${reason.name}")
        clearInput()
        _state.update { it.copy(rejection = reason, staging = false, submission = Submission.Idle) }
    }

    private fun clearInput() {
        generation++
        previewJob?.cancel()
        (_state.value.input?.source as? AddSource.File)?.stagedId?.takeIf { it !in submittingFiles }?.let(staging::delete)
        save(null)
        _state.update { it.copy(input = null, preview = Preview.Idle, tree = emptyList(), priorities = emptyList()) }
    }

    /** Staged files are parsed locally by the engine (no network), so preview starts automatically. */
    private fun autoPreview() {
        val repo = repository ?: return
        val file = _state.value.input?.source as? AddSource.File ?: return
        previewJob?.cancel()
        _state.update { it.copy(preview = Preview.Loading) }
        val owner = generation
        previewJob = viewModelScope.launch {
            val bytes = staging.read(file.stagedId) ?: run { if (owner == generation) reject(InputRejection.FILE_MISSING); return@launch }
            try { showReady(repo.parseFile(bytes)) } catch (error: ApiError) { showPreviewError(error) }
        }
    }

    private fun showReady(metadata: Metadata) {
        val files = metadata.info?.files.orEmpty()
        _state.update { it.copy(preview = Preview.Ready(metadata), tree = buildFileTree(files),
            priorities = files.map { file -> file.priority?.takeIf { p -> p in OFFERED_PRIORITIES } ?: FilePriority.NORMAL }) }
    }

    private fun showPreviewError(error: ApiError) = _state.update {
        it.copy(preview = if (error == ApiError.BadRequest || error == ApiError.Parse) Preview.Rejected(error) else Preview.Failed(error))
    }

    private fun refreshFreeSpace() {
        val repo = repository ?: return
        val path = _state.value.savePath.takeIf { it in _state.value.savePaths } ?: return
        viewModelScope.launch {
            val free = try { repo.freeSpace(path) } catch (_: ApiError) { null }
            if (repository === repo && _state.value.savePath == path && path in _state.value.savePaths) _state.update { it.copy(freeSpace = free) }
        }
    }

    private fun save(input: PendingInput?) {
        val source = input?.source
        handle[KEY_KIND] = when (source) { is AddSource.Magnet -> "magnet"; is AddSource.Url -> "url"; is AddSource.File -> "file"; null -> null }
        handle[KEY_VALUE] = when (source) { is AddSource.Magnet -> source.uri; is AddSource.Url -> source.url; is AddSource.File -> source.stagedId; null -> null }
        handle[KEY_NAME] = (source as? AddSource.File)?.displayName
        handle[KEY_SIZE] = (source as? AddSource.File)?.size
        handle[KEY_EXTERNAL] = input?.external
    }

    /** Re-validates saved values; a tampered or stale entry is dropped rather than trusted. */
    private fun restore(): PendingInput? {
        val value = handle.get<String>(KEY_VALUE) ?: return null
        val external = handle.get<Boolean>(KEY_EXTERNAL) ?: true
        val source = when (handle.get<String>(KEY_KIND)) {
            "magnet", "url" -> (parseTextInput(value) as? InputResult.Accepted)?.source
            "file" -> if (TorrentStaging.isValidId(value)) AddSource.File(value, handle.get<String>(KEY_NAME).orEmpty(),
                handle.get<Long>(KEY_SIZE) ?: 0L) else null
            else -> null
        }
        if (source == null) { save(null); return null }
        return PendingInput(source, external)
    }

    companion object {
        const val METADATA_POLL_MILLIS = 1_000L
        /** Skip/Normal/High in the UI; Maximum (7) from metadata is kept as-is. */
        private val OFFERED_PRIORITIES = setOf(FilePriority.SKIP, FilePriority.NORMAL, FilePriority.HIGH, 7)
        private const val KEY_KIND = "add.kind"
        private const val KEY_VALUE = "add.value"
        private const val KEY_NAME = "add.name"
        private const val KEY_SIZE = "add.size"
        private const val KEY_EXTERNAL = "add.external"
        private const val KEY_OPEN = "add.open"
    }
}

private val IMPORT_REJECTIONS = setOf(InputRejection.FILE_TOO_LARGE, InputRejection.FILE_EMPTY, InputRejection.FILE_UNREADABLE)
