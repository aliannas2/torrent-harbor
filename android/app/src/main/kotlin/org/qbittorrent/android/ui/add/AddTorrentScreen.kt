// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.add

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.qbittorrent.android.R
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.data.AddSource
import org.qbittorrent.android.data.FilePriority
import org.qbittorrent.android.data.Incoming
import org.qbittorrent.android.data.InputRejection
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.ui.common.formatBytes
import org.qbittorrent.android.ui.components.EngineHero

/** MIME types offered by the system picker; providers often label `.torrent` as octet-stream. */
val TORRENT_MIME_TYPES = arrayOf("application/x-bittorrent", "application/octet-stream")

@Composable
fun AddTorrentScreen(viewModel: AddTorrentViewModel, engine: EngineState, start: () -> Unit, stop: () -> Unit,
                     close: () -> Unit, showTransfers: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.receive(Incoming.Content(uri.toString()), external = false)
    }
    LazyColumn(modifier.fillMaxSize().testTag("add-screen"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.fixture) item { Banner(stringResource(R.string.add_added_fixture), "add-fixture-banner") }
        when (val submission = state.submission) {
            is Submission.Added -> {
                item { AddedCard(submission, { viewModel.finish(); showTransfers() }, { viewModel.finish(); close() }) }
                return@LazyColumn
            }
            is Submission.Failed -> item {
                Banner(submissionError(submission.error), "add-error", stringResource(R.string.dismiss), viewModel::dismissSubmissionError)
            }
            else -> {}
        }
        state.rejection?.let { item { Banner(rejectionText(it), "add-rejection") } }
        val input = state.input
        if (input == null) {
            item { InputChooser(state.staging, { viewModel.receive(Incoming.Text(it), external = false) },
                { picker.launch(TORRENT_MIME_TYPES) }) }
            item { OutlinedButton(onClick = { viewModel.cancel(); close() }, Modifier.testTag("add-cancel")) {
                Text(stringResource(R.string.add_cancel)) } }
            return@LazyColumn
        }
        if (input.external) item { Banner(stringResource(R.string.add_external_notice), "add-external-notice") }
        item { SourceCard(input.source) }
        if (!state.engineBound) {
            item { Text(stringResource(R.string.add_input_kept), Modifier.testTag("add-input-kept")) }
            item {
                EngineHero(engine)
                if (engine is EngineState.Failed || engine is EngineState.Stopped) Button(onClick = start, Modifier.padding(top = 8.dp)) {
                    Text(stringResource(R.string.engine_start_action))
                } else if (engine == EngineState.Starting) OutlinedButton(onClick = stop, Modifier.padding(top = 8.dp)) {
                    Text(stringResource(R.string.engine_stop_action))
                }
            }
        } else {
            if ((engine as? EngineState.Running)?.policyPaused == true) item { Text(stringResource(R.string.policy_paused)) }
            item { PreviewStatus(state, input.source, viewModel) }
            if (state.ready != null) {
                item {
                    Text(stringResource(R.string.add_files), fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.add_total_size, formatBytes(state.ready!!.metadata.info!!.length),
                        formatBytes(state.selectedSize)), Modifier.testTag("add-selected-size"))
                }
                items(state.tree, key = { it.key }) { node -> FileRow(node, state.priorities, viewModel) }
                if (state.noFilesSelected) item {
                    Text(stringResource(R.string.add_no_files), Modifier.testTag("add-no-files"), color = MaterialTheme.colorScheme.error)
                }
            }
            item { Options(state, viewModel) }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { viewModel.cancel(); close() }, Modifier.testTag("add-cancel")) {
                    Text(stringResource(R.string.add_cancel))
                }
                // Explicit confirmation: the only path to torrents/add. Absent while the engine is not RUNNING.
                if (state.engineBound) Button(onClick = viewModel::submit, enabled = state.canSubmit,
                    modifier = Modifier.testTag("add-confirm")) { Text(stringResource(R.string.add_confirm)) }
                if (state.submission == Submission.Submitting) Text(stringResource(R.string.add_submitting))
            }
        }
    }
}

@Composable
private fun Banner(text: String, tag: String, action: String? = null, onAction: () -> Unit = {}) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth().testTag(tag)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f))
            if (action != null) TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
private fun InputChooser(staging: Boolean, submitText: (String) -> Unit, chooseFile: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().testTag("add-paste-field"),
            label = { Text(stringResource(R.string.add_paste_label)) }, maxLines = 4)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { submitText(text) }, enabled = !staging, modifier = Modifier.testTag("add-paste-use")) {
                Text(stringResource(R.string.add_paste_use))
            }
            OutlinedButton(onClick = chooseFile, enabled = !staging, modifier = Modifier.testTag("add-choose-file")) {
                Text(stringResource(R.string.add_choose_file))
            }
        }
        if (staging) Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.add_staging))
        }
    }
}

@Composable
private fun SourceCard(source: AddSource) {
    Card(Modifier.fillMaxWidth().testTag("add-source")) {
        Column(Modifier.padding(16.dp)) {
            val (kind, label) = when (source) {
                is AddSource.Magnet -> R.string.add_source_magnet to (source.displayName ?: stringResource(R.string.add_source_unnamed))
                is AddSource.Url -> R.string.add_source_url to source.label
                is AddSource.File -> R.string.add_source_file to "${source.displayName} (${formatBytes(source.size)})"
            }
            Text(stringResource(kind), style = MaterialTheme.typography.labelMedium)
            Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("add-source-label"))
        }
    }
}

@Composable
private fun PreviewStatus(state: AddUiState, source: AddSource, viewModel: AddTorrentViewModel) {
    Column(Modifier.testTag("add-preview")) {
        when (val preview = state.preview) {
            Preview.Idle -> if (source !is AddSource.File) {
                Text(stringResource(R.string.add_fetch_note), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = viewModel::fetchMetadata, Modifier.testTag("add-fetch")) { Text(stringResource(R.string.add_fetch)) }
            }
            Preview.Loading, is Preview.Pending -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (preview is Preview.Pending) R.string.add_preview_pending else R.string.add_preview_loading),
                        Modifier.testTag("add-preview-waiting"))
                }
                if (source !is AddSource.File) TextButton(onClick = viewModel::stopFetching, Modifier.testTag("add-fetch-stop")) {
                    Text(stringResource(R.string.add_fetch_stop))
                }
            }
            is Preview.Rejected -> Text(stringResource(R.string.add_preview_rejected), Modifier.testTag("add-preview-rejected"),
                color = MaterialTheme.colorScheme.error)
            is Preview.Failed -> {
                Text(stringResource(R.string.add_preview_failed, preview.error.message.orEmpty()), Modifier.testTag("add-preview-failed"),
                    color = MaterialTheme.colorScheme.error)
                TextButton(onClick = viewModel::retryPreview) { Text(stringResource(R.string.add_preview_retry)) }
            }
            is Preview.Ready -> {}
        }
    }
}

@Composable
private fun FileRow(node: FileNode, priorities: List<Int>, viewModel: AddTorrentViewModel) {
    val values = node.files.map { priorities.getOrNull(it) }.toSet()
    val current = values.singleOrNull()
    Column(Modifier.fillMaxWidth().padding(start = (node.depth * 16).dp).testTag("file-${node.key}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text((if (node.folder) "▸ " else "") + node.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontWeight = if (node.folder) FontWeight.Bold else FontWeight.Normal)
            Text(formatBytes(node.size), style = MaterialTheme.typography.bodySmall)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(FilePriority.SKIP to R.string.add_priority_skip, FilePriority.NORMAL to R.string.add_priority_normal,
                FilePriority.HIGH to R.string.add_priority_high).forEach { (priority, label) ->
                FilterChip(current == priority, { viewModel.setPriority(node, priority) }, { Text(stringResource(label)) },
                    Modifier.testTag("prio-${node.key}-$priority"))
            }
            if (current == null) Text(stringResource(R.string.add_priority_mixed), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun Options(state: AddUiState, viewModel: AddTorrentViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.add_save_path), fontWeight = FontWeight.Bold)
        if (state.savePath !in state.savePaths) {
            Text(stringResource(R.string.add_save_unavailable), color = MaterialTheme.colorScheme.error)
        }
        state.savePaths.forEach { path ->
            FilterChip(state.savePath == path, { viewModel.setSavePath(path) }, { Text(path, maxLines = 1, overflow = TextOverflow.Ellipsis) })
        }
        state.freeSpace?.let { Text(stringResource(R.string.add_free_space, formatBytes(it)), Modifier.testTag("add-free-space")) }
        if (state.lowSpace) Text(stringResource(R.string.add_low_space), Modifier.testTag("add-low-space"), color = MaterialTheme.colorScheme.error)
        if (state.categories.isNotEmpty()) {
            Text(stringResource(R.string.add_category), fontWeight = FontWeight.Bold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(state.category.isEmpty(), { viewModel.setCategory("") }, { Text(stringResource(R.string.add_category_none)) })
                state.categories.forEach { FilterChip(state.category == it, { viewModel.setCategory(it) }, { Text(it) }) }
            }
        }
        if (state.tags.isNotEmpty()) {
            Text(stringResource(R.string.add_tags), fontWeight = FontWeight.Bold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                state.tags.forEach { FilterChip(it in state.selectedTags, { viewModel.toggleTag(it) }, { Text("#$it") }) }
            }
        }
        Toggle(R.string.add_start, state.start, "add-start", viewModel::setStart)
        Toggle(R.string.add_sequential, state.sequential, "add-sequential", viewModel::setSequential)
        Toggle(R.string.add_first_last, state.firstLast, "add-first-last", viewModel::setFirstLast)
    }
}

@Composable
private fun Toggle(label: Int, checked: Boolean, tag: String, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = set).testTag(tag),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** The fixture label for [Submission.Added.fixture] is the screen-level banner. */
@Composable
private fun AddedCard(added: Submission.Added, showTransfers: () -> Unit, close: () -> Unit) {
    Card(Modifier.fillMaxWidth().testTag("add-result")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(if (added.pending > 0 && added.ids.isEmpty()) R.string.add_added_pending else R.string.add_added, added.name))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = showTransfers, Modifier.testTag("add-show-transfers")) { Text(stringResource(R.string.add_show_transfers)) }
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
