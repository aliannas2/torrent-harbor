// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.add

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.qbittorrent.android.ui.components.popupResourceIds
import org.qbittorrent.android.R
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.data.AddSource
import org.qbittorrent.android.data.DownloadRoot
import org.qbittorrent.android.data.FilePriority
import org.qbittorrent.android.data.Incoming
import org.qbittorrent.android.data.InputRejection
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.ui.common.formatBytes
import org.qbittorrent.android.ui.components.EngineHero
import org.qbittorrent.android.ui.components.NetworkPolicyBanner
import org.qbittorrent.android.ui.components.storageLocation
import org.qbittorrent.android.ui.theme.Spacing
import org.qbittorrent.android.ui.theme.numeric

/** MIME types offered by the system picker; providers often label `.torrent` as octet-stream. */
val TORRENT_MIME_TYPES = arrayOf("application/x-bittorrent", "application/octet-stream")

/** Add screen tags (docs/UI-TEST-TAGS.md). File keys are the flattened tree keys ("0", "folder/"). */
object AddTags {
    const val SCREEN = "add"
    const val LIST = "add.list"
    const val FIXTURE_BANNER = "add.fixture_banner"
    const val ERROR = "add.error"
    const val REJECTION = "add.rejection"
    const val PASTE_FIELD = "add.paste.field"
    const val PASTE_USE = "add.paste.use"
    const val CHOOSE_FILE = "add.choose_file"
    const val EXTERNAL_NOTICE = "add.external_notice"
    const val SOURCE = "add.source"
    const val SOURCE_LABEL = "add.source.label"
    const val INPUT_KEPT = "add.input_kept"
    const val FILES = "add.files"
    const val PREVIEW = "add.preview"
    const val FETCH = "add.fetch"
    const val FETCH_STOP = "add.fetch.stop"
    const val PREVIEW_WAITING = "add.preview.waiting"
    const val PREVIEW_REJECTED = "add.preview.rejected"
    const val PREVIEW_FAILED = "add.preview.failed"
    const val PREVIEW_RETRY = "add.preview.retry"
    const val NO_FILES = "add.no_files"
    const val DESTINATION = "add.destination"
    const val DESTINATION_SHEET = "add.destination_sheet"
    const val FREE_SPACE = "add.free_space"
    const val LOW_SPACE = "add.low_space"
    const val OPTION_START = "add.option.start"
    const val OPTION_SEQUENTIAL = "add.option.sequential"
    const val OPTION_FIRST_LAST = "add.option.first_last"
    const val SUMMARY = "add.summary"
    const val CANCEL = "add.cancel"
    const val CONFIRM = "add.confirm"
    const val RESULT = "add.result"
    const val SHOW_TRANSFERS = "add.result.show_transfers"
    fun file(key: String) = "add.file.$key"
    fun priority(key: String, priority: Int) = "add.file.$key.priority." + when (priority) {
        FilePriority.SKIP -> "skip"
        FilePriority.HIGH -> "high"
        else -> "normal"
    }
    fun destination(index: Int) = "add.destination.$index"
}

@Composable
fun AddTorrentScreen(viewModel: AddTorrentViewModel, engine: EngineState, start: () -> Unit, stop: () -> Unit,
                     close: () -> Unit, showTransfers: () -> Unit, modifier: Modifier = Modifier,
                     roots: List<DownloadRoot> = emptyList(), openNetworks: (() -> Unit)? = null) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.receive(Incoming.Content(uri.toString()), external = false)
    }
    // Once per input: after Stop or a failure the user decides; a new input may fetch again.
    var autoFetched by rememberSaveable(state.input) { mutableStateOf(false) }
    val autoFetch = !autoFetched && shouldAutoFetch(state, engine)
    LaunchedEffect(autoFetch) {
        if (autoFetch) { autoFetched = true; viewModel.fetchMetadata() }
    }
    var destinations by rememberSaveable { mutableStateOf(false) }
    val cancel = { viewModel.cancel(); close() }
    Column(Modifier.fillMaxSize().testTag(AddTags.SCREEN)) {
        LazyColumn(modifier.weight(1f).fillMaxWidth().testTag(AddTags.LIST), contentPadding = PaddingValues(vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            if (state.fixture) item { Notice(stringResource(R.string.add_added_fixture), AddTags.FIXTURE_BANNER, error = true) }
            when (val submission = state.submission) {
                is Submission.Added -> {
                    item { AddedCard(submission, { viewModel.finish(); showTransfers() }, { viewModel.finish(); close() }) }
                    return@LazyColumn
                }
                is Submission.Failed -> item {
                    Notice(submissionError(submission.error), AddTags.ERROR, error = true, action = stringResource(R.string.dismiss),
                        onAction = viewModel::dismissSubmissionError)
                }
                else -> {}
            }
            state.rejection?.let { item { Notice(rejectionText(it), AddTags.REJECTION, error = true) } }
            val input = state.input
            if (input == null) {
                item { InputChooser(state.staging, { viewModel.receive(Incoming.Text(it), external = false) },
                    { picker.launch(TORRENT_MIME_TYPES) }) }
                return@LazyColumn
            }
            if (input.external) item { Notice(stringResource(R.string.add_external_notice), AddTags.EXTERNAL_NOTICE) }
            item { SourceCard(input.source) }
            if (!state.engineBound) {
                item { Text(stringResource(R.string.add_input_kept), Modifier.testTag(AddTags.INPUT_KEPT)) }
                item {
                    EngineHero(engine)
                    if (engine is EngineState.Failed || engine is EngineState.Stopped) Button(onClick = start, Modifier.padding(top = Spacing.s)) {
                        Text(stringResource(R.string.engine_start_action))
                    } else if (engine == EngineState.Starting) OutlinedButton(onClick = stop, Modifier.padding(top = Spacing.s)) {
                        Text(stringResource(R.string.engine_stop_action))
                    }
                }
                return@LazyColumn
            }
            if (engine is EngineState.Running && engine.policyPaused) item {
                NetworkPolicyBanner(engine.networkPolicy, engine.networkBlocks, openSettings = openNetworks)
            }
            item { Header(stringResource(R.string.add_files), Modifier.testTag(AddTags.FILES)) }
            item { PreviewStatus(state, input.source, viewModel) }
            if (state.ready != null) {
                items(state.tree, key = { it.key }) { node -> FileRow(node, state.priorities, viewModel) }
                if (state.noFilesSelected) item {
                    Text(stringResource(R.string.add_no_files), Modifier.testTag(AddTags.NO_FILES), color = MaterialTheme.colorScheme.error)
                }
            }
            item { Header(stringResource(R.string.add_save_path)) }
            item { DestinationRow(state, roots) { destinations = true } }
            item { Header(stringResource(R.string.add_options)) }
            item { Options(state, viewModel) }
        }
        if (state.submission !is Submission.Added) BottomBar(state, cancel, viewModel::submit)
    }
    if (destinations) DestinationSheet(state, roots, { viewModel.setSavePath(it); destinations = false }) { destinations = false }
}

@Composable
private fun Header(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(top = Spacing.s), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Notice(text: String, tag: String, error: Boolean = false, action: String? = null, onAction: () -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    Surface(color = if (error) colors.errorContainer else colors.secondaryContainer, shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().testTag(tag)) {
        Row(Modifier.padding(start = Spacing.m, end = Spacing.xs, top = Spacing.m, bottom = Spacing.m),
            verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f).padding(end = Spacing.s), style = MaterialTheme.typography.bodyMedium,
                color = if (error) colors.onErrorContainer else colors.onSecondaryContainer)
            if (action != null) TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
private fun InputChooser(staging: Boolean, submitText: (String) -> Unit, chooseFile: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().testTag(AddTags.PASTE_FIELD),
            label = { Text(stringResource(R.string.add_paste_label)) }, leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null) },
            maxLines = 4)
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Button(onClick = { submitText(text) }, enabled = !staging, modifier = Modifier.testTag(AddTags.PASTE_USE)) {
                Text(stringResource(R.string.add_paste_use))
            }
            OutlinedButton(onClick = chooseFile, enabled = !staging, modifier = Modifier.testTag(AddTags.CHOOSE_FILE)) {
                Text(stringResource(R.string.add_choose_file))
            }
        }
        if (staging) Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp)); Spacer(Modifier.width(Spacing.s)); Text(stringResource(R.string.add_staging))
        }
    }
}

@Composable
private fun SourceCard(source: AddSource) {
    val (icon, kind, label) = when (source) {
        is AddSource.Magnet -> Triple(Icons.Outlined.Link, R.string.add_source_magnet, source.displayName ?: stringResource(R.string.add_source_unnamed))
        is AddSource.Url -> Triple(Icons.Outlined.Link, R.string.add_source_url, source.label)
        is AddSource.File -> Triple(Icons.Outlined.Description, R.string.add_source_file, source.displayName)
    }
    ElevatedCard(Modifier.fillMaxWidth().testTag(AddTags.SOURCE)) {
        Row(Modifier.padding(Spacing.l), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(Spacing.l))
            Column(Modifier.weight(1f)) {
                Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.testTag(AddTags.SOURCE_LABEL))
                val type = stringResource(kind)
                Text(if (source is AddSource.File) "$type · ${formatBytes(source.size)}" else type,
                    style = MaterialTheme.typography.bodySmall.numeric(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PreviewStatus(state: AddUiState, source: AddSource, viewModel: AddTorrentViewModel) {
    Column(Modifier.fillMaxWidth().testTag(AddTags.PREVIEW), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        when (val preview = state.preview) {
            Preview.Idle -> if (source !is AddSource.File) {
                FilledTonalButton(onClick = viewModel::fetchMetadata, Modifier.fillMaxWidth().testTag(AddTags.FETCH)) {
                    Text(stringResource(R.string.add_fetch))
                }
                Text(stringResource(R.string.add_fetch_note), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Preview.Loading, is Preview.Pending -> {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(if (preview is Preview.Pending) R.string.add_preview_pending else R.string.add_preview_loading),
                        Modifier.weight(1f).testTag(AddTags.PREVIEW_WAITING), style = MaterialTheme.typography.bodyMedium)
                    if (source !is AddSource.File) TextButton(onClick = viewModel::stopFetching, Modifier.testTag(AddTags.FETCH_STOP)) {
                        Text(stringResource(R.string.add_fetch_stop))
                    }
                }
            }
            is Preview.Rejected -> PreviewProblem(stringResource(R.string.add_preview_rejected), AddTags.PREVIEW_REJECTED)
            is Preview.Failed -> PreviewProblem(stringResource(R.string.add_preview_failed, preview.error.message.orEmpty()),
                AddTags.PREVIEW_FAILED) {
                TextButton(onClick = viewModel::retryPreview, Modifier.testTag(AddTags.PREVIEW_RETRY)) {
                    Text(stringResource(R.string.add_preview_retry))
                }
            }
            is Preview.Ready -> Text(stringResource(R.string.add_total_size, formatBytes(preview.metadata.info!!.length),
                formatBytes(state.selectedSize)), style = MaterialTheme.typography.bodyMedium.numeric(),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PreviewProblem(text: String, tag: String, action: @Composable () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        Spacer(Modifier.width(Spacing.m))
        Text(text, Modifier.weight(1f).testTag(tag), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        action()
    }
}

@Composable
private fun FileRow(node: FileNode, priorities: List<Int>, viewModel: AddTorrentViewModel) {
    val current = node.files.map { priorities.getOrNull(it) }.toSet().singleOrNull()
    Column(Modifier.fillMaxWidth().padding(start = (node.depth * 16).dp).testTag(AddTags.file(node.key))) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (node.folder) Icons.Outlined.Folder else Icons.AutoMirrored.Outlined.InsertDriveFile, contentDescription = null,
                Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(Spacing.s))
            Text(node.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontWeight = if (node.folder) FontWeight.Medium else FontWeight.Normal)
            Text(formatBytes(node.size), style = MaterialTheme.typography.bodySmall.numeric(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.padding(start = 28.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically) {
            listOf(FilePriority.SKIP to R.string.add_priority_skip, FilePriority.NORMAL to R.string.add_priority_normal,
                FilePriority.HIGH to R.string.add_priority_high).forEach { (priority, label) ->
                FilterChip(current == priority, { viewModel.setPriority(node, priority) }, { Text(stringResource(label)) },
                    Modifier.testTag(AddTags.priority(node.key, priority)))
            }
            if (current == null) Text(stringResource(R.string.add_priority_mixed), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun DestinationRow(state: AddUiState, roots: List<DownloadRoot>, open: () -> Unit) {
    val available = state.savePath in state.savePaths
    OutlinedCard(onClick = open, modifier = Modifier.fillMaxWidth().testTag(AddTags.DESTINATION)) {
        Row(Modifier.padding(Spacing.l), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(Spacing.l))
            Column(Modifier.weight(1f)) {
                Text(if (available) locationText(state.savePath, roots) else stringResource(R.string.add_save_unavailable),
                    style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (available) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
                if (available) state.freeSpace?.let {
                    Text(stringResource(R.string.add_free_space, formatBytes(it)), Modifier.testTag(AddTags.FREE_SPACE),
                        style = MaterialTheme.typography.bodySmall.numeric(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (state.lowSpace) Text(stringResource(R.string.add_low_space), Modifier.testTag(AddTags.LOW_SPACE),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Icon(Icons.Outlined.UnfoldMore, contentDescription = stringResource(R.string.add_destination_change))
        }
    }
}

@Composable
private fun locationText(path: String, roots: List<DownloadRoot>): String {
    val location = storageLocation(path, roots)
    val label = stringResource(location.label)
    return location.relative?.let { stringResource(R.string.details_save_path_value, label, it) } ?: label
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DestinationSheet(state: AddUiState, roots: List<DownloadRoot>, choose: (String) -> Unit, dismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = dismiss, modifier = Modifier.popupResourceIds().testTag(AddTags.DESTINATION_SHEET)) {
        Text(stringResource(R.string.add_save_path), Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s),
            style = MaterialTheme.typography.titleMedium)
        state.savePaths.forEachIndexed { index, path ->
            val selected = path == state.savePath
            Row(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) { choose(path) }
                .heightIn(min = 56.dp).padding(horizontal = Spacing.l, vertical = Spacing.s).testTag(AddTags.destination(index)),
                verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected, onClick = null)
                Spacer(Modifier.width(Spacing.l))
                Column(Modifier.weight(1f)) {
                    Text(locationText(path, roots), style = MaterialTheme.typography.bodyLarge)
                    Text(path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(Spacing.xl))
    }
}

@Composable
private fun Options(state: AddUiState, viewModel: AddTorrentViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        if (state.categories.isNotEmpty()) {
            Text(stringResource(R.string.add_category), style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                FilterChip(state.category.isEmpty(), { viewModel.setCategory("") }, { Text(stringResource(R.string.add_category_none)) })
                state.categories.forEach { FilterChip(state.category == it, { viewModel.setCategory(it) }, { Text(it) }) }
            }
        }
        if (state.tags.isNotEmpty()) {
            Text(stringResource(R.string.add_tags), style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                state.tags.forEach { FilterChip(it in state.selectedTags, { viewModel.toggleTag(it) }, { Text("#$it") }) }
            }
        }
        Toggle(R.string.add_start, state.start, AddTags.OPTION_START, viewModel::setStart)
        Toggle(R.string.add_sequential, state.sequential, AddTags.OPTION_SEQUENTIAL, viewModel::setSequential)
        Toggle(R.string.add_first_last, state.firstLast, AddTags.OPTION_FIRST_LAST, viewModel::setFirstLast)
    }
}

@Composable
private fun Toggle(label: Int, checked: Boolean, tag: String, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(checked, role = Role.Switch, onValueChange = set).testTag(tag),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Summary, Cancel and the explicit Add confirmation; Add is absent while the engine is not RUNNING. */
@Composable
private fun BottomBar(state: AddUiState, cancel: () -> Unit, submit: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = Spacing.l, vertical = Spacing.m),
            verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            summary(state)?.let {
                Text(it, Modifier.testTag(AddTags.SUMMARY), style = MaterialTheme.typography.bodyMedium.numeric(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = cancel, Modifier.weight(1f).testTag(AddTags.CANCEL)) { Text(stringResource(R.string.add_cancel)) }
                if (state.input != null && state.engineBound) Button(onClick = submit, enabled = state.canSubmit,
                    modifier = Modifier.weight(1f).testTag(AddTags.CONFIRM)) {
                    if (state.submission == Submission.Submitting) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(Spacing.s))
                    }
                    Text(stringResource(R.string.add_confirm))
                }
            }
        }
    }
}

@Composable
private fun summary(state: AddUiState): String? {
    if (state.input == null || !state.engineBound) return null
    if (state.submission == Submission.Submitting) return stringResource(R.string.add_submitting)
    val ready = state.ready ?: return stringResource(R.string.add_summary_unknown)
    val total = ready.metadata.info?.files?.size ?: 0
    val selected = (0 until total).count { state.priorities.getOrNull(it) != FilePriority.SKIP }
    return pluralStringResource(R.plurals.add_summary, total, selected, total, formatBytes(state.selectedSize))
}

/** The fixture label for [Submission.Added.fixture] is the screen-level banner. */
@Composable
private fun AddedCard(added: Submission.Added, showTransfers: () -> Unit, close: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth().testTag(AddTags.RESULT)) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(Spacing.m))
                Text(stringResource(if (added.pending > 0 && added.ids.isEmpty()) R.string.add_added_pending else R.string.add_added, added.name),
                    style = MaterialTheme.typography.bodyLarge)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Button(onClick = showTransfers, Modifier.testTag(AddTags.SHOW_TRANSFERS)) { Text(stringResource(R.string.add_show_transfers)) }
                TextButton(onClick = close) { Text(stringResource(R.string.dismiss)) }
            }
        }
    }
}

@Composable
private fun submissionError(error: ApiError) = when (error) {
    ApiError.BadRequest, ApiError.Parse -> stringResource(R.string.add_error_rejected)
    ApiError.Conflict -> stringResource(R.string.add_error_conflict)
    ApiError.EngineDown, ApiError.Io -> stringResource(R.string.add_error_engine)
    else -> stringResource(R.string.add_error_other, error.message.orEmpty())
}

@Composable
private fun rejectionText(reason: InputRejection) = stringResource(when (reason) {
    InputRejection.EMPTY -> R.string.add_reject_empty
    InputRejection.TOO_LONG -> R.string.add_reject_too_long
    InputRejection.MULTIPLE_LINKS -> R.string.add_reject_multiple
    InputRejection.MALFORMED_MAGNET -> R.string.add_reject_magnet
    InputRejection.UNSUPPORTED_URL -> R.string.add_reject_url
    InputRejection.UNRECOGNIZED -> R.string.add_reject_unrecognized
    InputRejection.FILE_TOO_LARGE -> R.string.add_reject_file_large
    InputRejection.FILE_EMPTY -> R.string.add_reject_file_empty
    InputRejection.FILE_UNREADABLE -> R.string.add_reject_file_unreadable
    InputRejection.FILE_MISSING -> R.string.add_reject_file_missing
    InputRejection.UNSUPPORTED_INTENT -> R.string.add_reject_intent
})
