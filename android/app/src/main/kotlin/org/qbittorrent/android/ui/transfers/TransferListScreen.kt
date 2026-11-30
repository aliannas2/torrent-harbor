// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.transfers

import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.qbittorrent.android.R
import org.qbittorrent.android.engine.NetworkPolicyState
import org.qbittorrent.android.ui.engine.NetworkPolicyLabel
import org.qbittorrent.android.data.ServerState
import org.qbittorrent.android.ui.common.formatBytes
import org.qbittorrent.android.ui.common.formatEta
import org.qbittorrent.android.ui.common.formatPercent
import org.qbittorrent.android.ui.common.formatSpeed

private val numeric = TextStyle(fontFeatureSettings = "tnum")

/** Polls `sync/maindata` only while this destination is at least STARTED. */
@Composable
fun TransferListRoute(viewModel: TransferListViewModel, modifier: Modifier = Modifier, openAdd: (() -> Unit)? = null,
                      openDetails: (String) -> Unit = {}, openSettings: (() -> Unit)? = null,
                      openLog: (() -> Unit)? = null, stopEngine: (() -> Unit)? = null,
                       networkPolicy: NetworkPolicyState? = null, openEngine: (() -> Unit)? = null, openSearch: (() -> Unit)? = null) {
    LifecycleStartEffect(viewModel) {
        viewModel.startSync()
        onStopOrDispose { viewModel.stopSync() }
    }
    TransferListScreen(viewModel, modifier, openAdd, openDetails, openSettings, openLog, stopEngine, networkPolicy, openEngine, openSearch)
}

@Composable
fun TransferListScreen(viewModel: TransferListViewModel, modifier: Modifier = Modifier, openAdd: (() -> Unit)? = null,
                       openDetails: (String) -> Unit = {}, openSettings: (() -> Unit)? = null,
                       openLog: (() -> Unit)? = null, stopEngine: (() -> Unit)? = null,
                       networkPolicy: NetworkPolicyState? = null, openEngine: (() -> Unit)? = null, openSearch: (() -> Unit)? = null) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.fixture) FixtureBanner()
        if (openAdd != null || openSettings != null || openLog != null || stopEngine != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (openAdd != null) Button(onClick = openAdd, Modifier.testTag("add-torrent")) {
                    Text(stringResource(R.string.add_torrent))
                }
                if (openSearch != null) OutlinedButton(onClick = openSearch, Modifier.testTag("open-provider-search")) {
                    Text(stringResource(R.string.provider_search))
                }
                if (openSettings != null) OutlinedButton(onClick = openSettings, Modifier.testTag("open-settings")) {
                    Text(stringResource(R.string.open_settings))
                }
                if (openLog != null) OutlinedButton(onClick = openLog, Modifier.testTag("open-log")) {
                    Text(stringResource(R.string.open_log))
                }
                if (stopEngine != null) OutlinedButton(onClick = stopEngine) {
                    Text(stringResource(R.string.engine_stop_action))
                }
            }
        }
        if (networkPolicy != null || openEngine != null) Row(verticalAlignment = Alignment.CenterVertically) {
            if (networkPolicy != null) Box(Modifier.weight(1f)) { NetworkPolicyLabel(networkPolicy) }
            if (openEngine != null) TextButton(onClick = openEngine, Modifier.testTag("open-engine")) {
                Text(stringResource(R.string.engine_title))
            }
        }
        SpeedHeader(state.server, viewModel::toggleAltSpeed, viewModel::stopAll, viewModel::startAll)
        if (state.selecting) SelectionBar(state.selection.size, viewModel)
        else ListControlsBar(state, viewModel)
        state.error?.let { error ->
            Banner(stringResource(R.string.sync_error, error.message.orEmpty()), MaterialTheme.colorScheme.errorContainer,
                stringResource(R.string.retry), viewModel::retry)
        }
        if (state.incompleteRows > 0) Text(pluralStringResource(R.plurals.incomplete_rows, state.incompleteRows, state.incompleteRows),
            color = MaterialTheme.colorScheme.error)
        state.message?.let { message ->
            Banner(messageText(message), MaterialTheme.colorScheme.secondaryContainer,
                stringResource(R.string.dismiss), viewModel::dismissMessage, Modifier.testTag("transfer-message"))
        }
        when {
            !state.loaded -> Text(stringResource(R.string.loading_transfers))
            state.totalCount == 0 -> Text(stringResource(R.string.empty))
            state.rows.isEmpty() -> Text(stringResource(R.string.no_matches))
            else -> LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("transfer-list")) {
                items(state.rows, key = { it.hash }) { row ->
                    TransferRowItem(row, row.hash in state.selection, state.selecting, viewModel, openDetails)
                    HorizontalDivider()
                }
            }
        }
    }
    state.dialog?.let { TransferDialog(it, state, viewModel) }
}

@Composable
internal fun FixtureBanner() {
    Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth().testTag("fixture-banner")) {
        Column(Modifier.padding(12.dp)) {
            Text(stringResource(R.string.fixture_banner_title), fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer)
            Text(stringResource(R.string.fixture_banner_body), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}

@Composable
private fun SpeedHeader(server: ServerState, toggleAlt: () -> Unit, pauseAll: () -> Unit, resumeAll: () -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("speed-header")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.speed_down, formatSpeed(server.downloadSpeed)), style = numeric,
                color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(16.dp))
            Text(stringResource(R.string.speed_up, formatSpeed(server.uploadSpeed)), style = numeric,
                color = MaterialTheme.colorScheme.tertiary)
            Spacer(Modifier.weight(1f))
            val altLabel = stringResource(R.string.alt_speed)
            Row(Modifier.toggleable(server.altSpeedLimits, role = Role.Switch, onValueChange = { toggleAlt() })
                .semantics { contentDescription = altLabel }, verticalAlignment = Alignment.CenterVertically) {
                Text(altLabel, style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.width(4.dp))
                Switch(checked = server.altSpeedLimits, onCheckedChange = null)
            }
        }
        Row {
            TextButton(onClick = pauseAll) { Text(stringResource(R.string.pause_all)) }
            TextButton(onClick = resumeAll) { Text(stringResource(R.string.resume_all)) }
        }
    }
}

@Composable
private fun ListControlsBar(state: TransferListUiState, viewModel: TransferListViewModel) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(state.controls.query, viewModel::setQuery, Modifier.weight(1f).testTag("search"),
            placeholder = { Text(stringResource(R.string.search_hint)) }, singleLine = true)
        SortMenu(state.controls, viewModel::setSort)
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatusFilter.entries.forEach { filter ->
            FilterChip(state.controls.filter == filter, { viewModel.setFilter(filter) }, { Text(stringResource(filter.label)) },
                Modifier.testTag("filter-${filter.name}"))
        }
    }
    if (state.categories.isNotEmpty() || state.tags.isNotEmpty()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.categories.isNotEmpty()) {
                FilterChip(state.controls.category == null, { viewModel.setCategory(null) }, { Text(stringResource(R.string.category_all)) })
                state.categories.forEach { category ->
                    FilterChip(state.controls.category == category, { viewModel.setCategory(category) }, { Text(category) })
                }
            }
            if (state.tags.isNotEmpty()) {
                FilterChip(state.controls.tag == null, { viewModel.setTag(null) }, { Text(stringResource(R.string.tag_all)) })
                state.tags.forEach { tag -> FilterChip(state.controls.tag == tag, { viewModel.setTag(tag) }, { Text("#$tag") }) }
            }
        }
    }
}

@Composable
private fun SortMenu(controls: ListControls, onSort: (SortKey) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.testTag("sort-button")) {
            Text(stringResource(R.string.sort_button, stringResource(controls.sort.label),
                stringResource(if (controls.descending) R.string.sort_descending else R.string.sort_ascending)))
        }
        DropdownMenu(open, { open = false }) {
            SortKey.entries.forEach { key ->
                DropdownMenuItem({ Text(stringResource(key.label)) }, { open = false; onSort(key) })
            }
        }
    }
}

@Composable
private fun SelectionBar(count: Int, viewModel: TransferListViewModel) {
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 8.dp)
        .testTag("selection-bar"), verticalAlignment = Alignment.CenterVertically) {
        Text(pluralStringResource(R.plurals.selected_count, count, count), fontWeight = FontWeight.Bold)
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.End) {
            TextButton({ viewModel.start() }) { Text(stringResource(R.string.action_start)) }
            TextButton({ viewModel.stop() }) { Text(stringResource(R.string.action_stop)) }
            TextButton({ viewModel.requestDelete() }) { Text(stringResource(R.string.action_delete)) }
        }
        ActionMenu(stringResource(R.string.action_more), magnet = null, viewModel, hashes = null, selectionMode = true)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TransferRowItem(row: TransferRow, selected: Boolean, selecting: Boolean, viewModel: TransferListViewModel,
                            openDetails: (String) -> Unit) {
    val torrent = row.torrent
    Column(Modifier.fillMaxWidth().heightIn(min = 72.dp)
        .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
        .combinedClickable(onClick = { if (selecting) viewModel.toggleSelection(row.hash) else openDetails(row.hash) },
            onLongClick = { viewModel.longPress(row.hash) })
        .semantics { this.selected = selected }
        .testTag("row-${row.hash}")
        .padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(torrent.name, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall)
            ActionMenu(stringResource(R.string.row_actions, torrent.name), torrent.magnetUri, viewModel, listOf(row.hash))
        }
        LinearProgressIndicator(progress = { torrent.progress.toFloat().coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(4.dp), drawStopIndicator = {})
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StateChip(torrent.state)
            Text(formatPercent(torrent.progress), style = numeric)
            Text(stringResource(R.string.speed_down, formatSpeed(torrent.dlspeed)), style = numeric)
            Text(stringResource(R.string.speed_up, formatSpeed(torrent.upspeed)), style = numeric)
        }
        Text(stringResource(R.string.row_stats, formatBytes(torrent.size), formatEta(torrent.eta), torrent.seeds,
            torrent.totalSeeds, torrent.peers, torrent.totalPeers), style = MaterialTheme.typography.bodySmall.merge(numeric))
    }
}

@Composable
internal fun StateChip(state: String) {
    val colors = MaterialTheme.colorScheme
    val (label, color) = when (state) {
        "downloading" -> R.string.state_downloading to colors.primary
        "forcedDL", "forcedUP" -> R.string.state_forced to if (state == "forcedDL") colors.primary else colors.tertiary
        "metaDL", "forcedMetaDL" -> R.string.state_metadata to colors.secondary
        "stalledDL", "stalledUP" -> R.string.state_stalled to if (state == "stalledDL") colors.primary else colors.tertiary
        "queuedDL", "queuedUP" -> R.string.state_queued to colors.outline
        "checkingDL", "checkingUP", "checkingResumeData", "allocating" -> R.string.state_checking to colors.secondary
        "moving" -> R.string.state_moving to colors.secondary
        "uploading" -> R.string.state_seeding to colors.tertiary
        "stoppedDL", "stoppedUP" -> R.string.state_stopped to colors.outline
        "error" -> R.string.state_error to colors.error
        "missingFiles" -> R.string.state_missing_files to colors.error
        else -> R.string.state_unknown to colors.outline
    }
    Surface(shape = MaterialTheme.shapes.small, color = color) {
        Text(stringResource(label), Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            color = colors.surface, style = MaterialTheme.typography.labelSmall)
    }
}

/** [hashes] null applies to the current selection. */
@Composable
private fun ActionMenu(description: String, magnet: String?, viewModel: TransferListViewModel,
                       hashes: List<String>?, selectionMode: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val copied = stringResource(R.string.magnet_copied)
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.semantics { contentDescription = description }) { Text("⋮") }
        DropdownMenu(open, { open = false }) {
            @Composable fun item(@StringRes label: Int, action: () -> Unit) =
                DropdownMenuItem({ Text(stringResource(label)) }, { open = false; action() })
            if (!selectionMode) {
                item(R.string.action_start) { viewModel.start(hashes) }
                item(R.string.action_stop) { viewModel.stop(hashes) }
            }
            item(R.string.action_recheck) { viewModel.requestRecheck(hashes) }
            if (!selectionMode) item(R.string.action_delete) { viewModel.requestDelete(hashes) }
            item(R.string.action_category) { viewModel.requestCategory(hashes) }
            item(R.string.action_tags) { viewModel.requestTags(hashes) }
            item(R.string.action_force_start) { viewModel.setForceStart(hashes) }
            item(R.string.action_sequential) { viewModel.toggleSequential(hashes) }
            if (magnet != null) item(R.string.action_copy_magnet) {
                clipboard.setText(AnnotatedString(magnet))
                Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
            }
            if (selectionMode) {
                item(R.string.select_all) { viewModel.selectAllVisible() }
                item(R.string.clear_selection) { viewModel.clearSelection() }
            }
        }
    }
}

@Composable
private fun TransferDialog(dialog: PendingDialog, state: TransferListUiState, viewModel: TransferListViewModel) {
    when (dialog) {
        is PendingDialog.Delete -> AlertDialog(onDismissRequest = viewModel::dismissDialog,
            title = { Text(pluralStringResource(R.plurals.delete_title, dialog.hashes.size, dialog.hashes.size)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(if (dialog.deleteFiles) R.string.delete_files_warning else R.string.delete_keep_files),
                        color = if (dialog.deleteFiles) MaterialTheme.colorScheme.error else Color.Unspecified)
                    Row(Modifier.fillMaxWidth().toggleable(dialog.deleteFiles, role = Role.Switch,
                        onValueChange = viewModel::setDeleteFiles).testTag("delete-files"),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.delete_files_switch), Modifier.weight(1f))
                        Switch(checked = dialog.deleteFiles, onCheckedChange = null)
                    }
                }
            },
            confirmButton = { TextButton({ viewModel.confirmDialog() }, Modifier.testTag("confirm-delete")) {
                Text(stringResource(R.string.action_delete)) } },
            dismissButton = { TextButton(viewModel::dismissDialog) { Text(stringResource(R.string.cancel)) } })
        is PendingDialog.Recheck -> AlertDialog(onDismissRequest = viewModel::dismissDialog,
            title = { Text(stringResource(R.string.recheck_title)) },
            text = { Text(pluralStringResource(R.plurals.recheck_body, dialog.hashes.size, dialog.hashes.size)) },
            confirmButton = { TextButton({ viewModel.confirmDialog() }) { Text(stringResource(R.string.action_recheck)) } },
            dismissButton = { TextButton(viewModel::dismissDialog) { Text(stringResource(R.string.cancel)) } })
        is PendingDialog.Category -> {
            var choice by remember(dialog) { mutableStateOf(dialog.current) }
            AlertDialog(onDismissRequest = viewModel::dismissDialog,
                title = { Text(stringResource(R.string.action_category)) },
                text = {
                    Column {
                        (listOf("") + state.categories).forEach { category ->
                            Row(Modifier.fillMaxWidth().selectable(choice == category, role = Role.RadioButton,
                                onClick = { choice = category }), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(choice == category, null)
                                Text(category.ifEmpty { stringResource(R.string.category_none) })
                            }
                        }
                    }
                },
                confirmButton = { TextButton({ viewModel.confirmDialog(category = choice) }) { Text(stringResource(R.string.save)) } },
                dismissButton = { TextButton(viewModel::dismissDialog) { Text(stringResource(R.string.cancel)) } })
        }
        is PendingDialog.Tags -> {
            var chosen by remember(dialog) { mutableStateOf(dialog.current) }
            AlertDialog(onDismissRequest = viewModel::dismissDialog,
                title = { Text(stringResource(R.string.action_tags)) },
                text = {
                    Column {
                        state.tags.forEach { tag ->
                            Row(Modifier.fillMaxWidth().toggleable(tag in chosen, role = Role.Checkbox,
                                onValueChange = { chosen = if (it) chosen + tag else chosen - tag }),
                                verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(tag in chosen, null)
                                Text(tag)
                            }
                        }
                    }
                },
                confirmButton = { TextButton({ viewModel.confirmDialog(tags = chosen) }) { Text(stringResource(R.string.save)) } },
                dismissButton = { TextButton(viewModel::dismissDialog) { Text(stringResource(R.string.cancel)) } })
        }
    }
}

@Composable
internal fun Banner(text: String, color: Color, action: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    Surface(color = color, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
private fun messageText(message: TransferMessage): String = when (message) {
    is TransferMessage.Sent -> {
        val name = stringResource(message.action.label)
        pluralStringResource(if (message.fixture) R.plurals.action_fixture else R.plurals.action_sent,
            message.count, name, message.count)
    }
    is TransferMessage.Failed -> stringResource(R.string.action_failed, stringResource(message.action.label), message.error.message.orEmpty())
}

private val StatusFilter.label get() = when (this) {
    StatusFilter.ALL -> R.string.filter_all
    StatusFilter.DOWNLOADING -> R.string.filter_downloading
    StatusFilter.SEEDING -> R.string.filter_seeding
    StatusFilter.COMPLETED -> R.string.filter_completed
    StatusFilter.PAUSED -> R.string.filter_paused
    StatusFilter.ERRORED -> R.string.filter_errored
}

private val SortKey.label get() = when (this) {
    SortKey.NAME -> R.string.sort_name
    SortKey.PROGRESS -> R.string.sort_progress
    SortKey.STATE -> R.string.sort_state
    SortKey.ADDED_ON -> R.string.sort_added
    SortKey.DOWNLOAD_SPEED -> R.string.sort_speed
}

private val TorrentAction.label get() = when (this) {
    TorrentAction.START -> R.string.action_start
    TorrentAction.STOP -> R.string.action_stop
    TorrentAction.RECHECK -> R.string.action_recheck
    TorrentAction.DELETE -> R.string.action_delete
    TorrentAction.SET_CATEGORY -> R.string.action_category
    TorrentAction.SET_TAGS -> R.string.action_tags
    TorrentAction.FORCE_START -> R.string.action_force_start
    TorrentAction.SEQUENTIAL -> R.string.action_sequential
    TorrentAction.START_ALL -> R.string.resume_all
    TorrentAction.STOP_ALL -> R.string.pause_all
    TorrentAction.ALT_SPEED -> R.string.alt_speed
}
