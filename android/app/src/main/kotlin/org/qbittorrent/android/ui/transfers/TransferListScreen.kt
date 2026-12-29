// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.transfers

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import org.qbittorrent.android.data.downloads.downloadFolderPath
import org.qbittorrent.android.data.downloads.openDownloadFolder
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.qbittorrent.android.R
import org.qbittorrent.android.data.ServerState
import org.qbittorrent.android.engine.NetworkBlock
import org.qbittorrent.android.engine.NetworkPolicyState
import org.qbittorrent.android.ui.common.formatBytes
import org.qbittorrent.android.ui.common.formatEta
import org.qbittorrent.android.ui.common.formatPercent
import org.qbittorrent.android.ui.components.Banner
import org.qbittorrent.android.ui.components.EmptyState
import org.qbittorrent.android.ui.components.FixtureBanner
import org.qbittorrent.android.ui.components.HarborScaffold
import org.qbittorrent.android.ui.components.HarborTopBar
import org.qbittorrent.android.ui.components.LoadingState
import org.qbittorrent.android.ui.components.NetworkPolicyBanner
import org.qbittorrent.android.ui.components.SpeedDirection
import org.qbittorrent.android.ui.components.SpeedText
import org.qbittorrent.android.ui.components.StateChip
import org.qbittorrent.android.ui.components.torrentStateLabel
import org.qbittorrent.android.ui.components.popupResourceIds
import org.qbittorrent.android.ui.theme.Spacing
import org.qbittorrent.android.ui.theme.numeric
import org.qbittorrent.android.ui.theme.tone

/** Polls `sync/maindata` only while this destination is at least STARTED. */
@Composable
fun TransferListRoute(viewModel: TransferListViewModel, modifier: Modifier = Modifier, openAdd: (() -> Unit)? = null,
                      openDetails: (String) -> Unit = {}, openLog: (() -> Unit)? = null, stopEngine: (() -> Unit)? = null,
                      networkPolicy: NetworkPolicyState? = null, networkBlocks: Set<NetworkBlock> = emptySet(),
                      openNetworks: (() -> Unit)? = null, openSearch: (() -> Unit)? = null,
                      chip: @Composable () -> Unit = {}) {
    LifecycleStartEffect(viewModel) {
        viewModel.startSync()
        onStopOrDispose { viewModel.stopSync() }
    }
    TransferListScreen(viewModel, modifier, openAdd, openDetails, openLog, stopEngine, networkPolicy, networkBlocks,
        openNetworks, openSearch, chip)
}

/** Top-level Transfers tab; [chip] is the shell's engine status chip. Test tags: docs/UI-TEST-TAGS.md. */
@Composable
fun TransferListScreen(viewModel: TransferListViewModel, modifier: Modifier = Modifier, openAdd: (() -> Unit)? = null,
                       openDetails: (String) -> Unit = {}, openLog: (() -> Unit)? = null, stopEngine: (() -> Unit)? = null,
                       networkPolicy: NetworkPolicyState? = null, networkBlocks: Set<NetworkBlock> = emptySet(),
                       openNetworks: (() -> Unit)? = null, openSearch: (() -> Unit)? = null,
                       chip: @Composable () -> Unit = {}) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var searching by rememberSaveable { mutableStateOf(false) }
    val closeSearch = { searching = false; viewModel.setQuery("") }
    BackHandler(state.selecting) { viewModel.clearSelection() }
    BackHandler(searching && !state.selecting, closeSearch)
    HarborScaffold(modifier = modifier,
        topBar = {
            if (state.selecting) SelectionTopBar(state.selection.size, viewModel)
            else HarborTopBar(stringResource(R.string.transfers_title)) {
                chip()
                IconButton(onClick = { if (searching) closeSearch() else searching = true }, Modifier.testTag("transfers.search_toggle")) {
                    Icon(if (searching) Icons.Filled.SearchOff else Icons.Filled.Search,
                        stringResource(if (searching) R.string.transfers_close_search else R.string.transfers_search))
                }
                OverflowMenu(viewModel, openLog, stopEngine)
            }
        },
        floatingActionButton = {
            if (openAdd != null && !state.selecting) FloatingActionButton(onClick = openAdd, Modifier.testTag("transfers.fab_add")) {
                Icon(Icons.Filled.Add, stringResource(R.string.add_torrent))
            }
        }) { padding ->
        val listState = rememberTopPinnedListState(state.rows.firstOrNull()?.hash)
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            if (state.fixture) FixtureBanner()
            SpeedSummary(state.server, viewModel::toggleAltSpeed) { SortMenu(state.controls, viewModel::setSort) }
            val banners = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.xs)
            NetworkPolicyBanner(networkPolicy, networkBlocks, banners, openNetworks)
            if (searching) OutlinedTextField(state.controls.query, viewModel::setQuery,
                Modifier.fillMaxWidth().padding(horizontal = Spacing.l, vertical = Spacing.xs).testTag("transfers.search"),
                placeholder = { Text(stringResource(R.string.search_hint)) }, singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) })
            FilterChips(state, viewModel)
            state.error?.let { error ->
                Banner(stringResource(R.string.sync_error, error.message.orEmpty()), MaterialTheme.colorScheme.errorContainer,
                    stringResource(R.string.retry), viewModel::retry, banners)
            }
            if (state.incompleteRows > 0) Text(pluralStringResource(R.plurals.incomplete_rows, state.incompleteRows, state.incompleteRows),
                banners, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            state.message?.let { message ->
                Banner(messageText(message), MaterialTheme.colorScheme.secondaryContainer,
                    stringResource(R.string.dismiss), viewModel::dismissMessage, banners.testTag("transfer-message"))
            }
            when {
                !state.loaded -> LoadingState(stringResource(R.string.loading_transfers))
                state.totalCount == 0 -> EmptyState(Icons.Filled.Download, stringResource(R.string.empty),
                    Modifier.testTag("transfers.empty"), stringResource(R.string.transfers_empty_body)) {
                    if (openAdd != null) Button(onClick = openAdd) { Text(stringResource(R.string.add_torrent)) }
                    if (openSearch != null) OutlinedButton(onClick = openSearch) { Text(stringResource(R.string.provider_search)) }
                }
                state.rows.isEmpty() -> EmptyState(Icons.Filled.SearchOff, stringResource(R.string.no_matches))
                else -> LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("transfers.list"), listState,
                    contentPadding = PaddingValues(bottom = FAB_CLEARANCE)) {
                    items(state.rows, key = { it.hash }) { row ->
                        TransferRowItem(row, row.hash in state.selection, state.selecting, !state.fixture, viewModel, openDetails)
                        HorizontalDivider(Modifier.padding(start = Spacing.l))
                    }
                }
            }
        }
    }
    state.dialog?.let { TransferDialog(it, state, viewModel) }
}

/** Session totals; the arrows carry direction, so colour is never the only cue. */
@Composable
private fun SpeedSummary(server: ServerState, toggleAlt: () -> Unit, trailing: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = Spacing.l, end = Spacing.xs).testTag("transfers.speed_summary"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
        val style = MaterialTheme.typography.titleMedium
        SpeedText(server.downloadSpeed, SpeedDirection.DOWN, style = style, color = MaterialTheme.colorScheme.primary)
        SpeedText(server.uploadSpeed, SpeedDirection.UP, style = style, color = MaterialTheme.colorScheme.tertiary)
        Spacer(Modifier.weight(1f))
        if (server.altSpeedLimits) Text(stringResource(R.string.alt_speed_on), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.secondary)
        IconToggleButton(server.altSpeedLimits, { toggleAlt() }, Modifier.testTag("transfers.alt_speed")) {
            Icon(Icons.Filled.Speed, stringResource(R.string.alt_speed))
        }
        trailing()
    }
}

@Composable
private fun FilterChips(state: TransferListUiState, viewModel: TransferListViewModel) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.l),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        StatusFilter.entries.forEach { filter ->
            val label = stringResource(filter.label)
            val count = state.filterCounts[filter]
            FilterChip(state.controls.filter == filter, { viewModel.setFilter(filter) },
                { Text(if (count == null) label else stringResource(R.string.filter_with_count, label, count), style = LocalTextStyle.current.numeric()) },
                Modifier.testTag("transfers.filter.${filter.name}"))
        }
        if (state.categories.isNotEmpty()) {
            VerticalDivider(Modifier.height(32.dp).align(Alignment.CenterVertically))
            FilterChip(state.controls.category == null, { viewModel.setCategory(null) }, { Text(stringResource(R.string.category_all)) })
            state.categories.forEach { category ->
                FilterChip(state.controls.category == category, { viewModel.setCategory(category) }, { Text(category) })
            }
        }
        if (state.tags.isNotEmpty()) {
            VerticalDivider(Modifier.height(32.dp).align(Alignment.CenterVertically))
            FilterChip(state.controls.tag == null, { viewModel.setTag(null) }, { Text(stringResource(R.string.tag_all)) })
            state.tags.forEach { tag -> FilterChip(state.controls.tag == tag, { viewModel.setTag(tag) }, { Text("#$tag") }) }
        }
    }
}

@Composable
private fun SortMenu(controls: ListControls, onSort: (SortKey) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = stringResource(R.string.sort_button, stringResource(controls.sort.label),
        stringResource(if (controls.descending) R.string.sort_descending else R.string.sort_ascending))
    Box {
        IconButton(onClick = { open = true }, Modifier.testTag("transfers.sort")) {
            Icon(Icons.AutoMirrored.Filled.Sort, current)
        }
        DropdownMenu(open, { open = false }, Modifier.popupResourceIds()) {
            SortKey.entries.forEach { key ->
                val selected = key == controls.sort
                DropdownMenuItem({ Text(stringResource(key.label)) }, { open = false; onSort(key) },
                    Modifier.testTag("transfers.sort.${key.name}"),
                    trailingIcon = if (selected) {
                        { Icon(if (controls.descending) Icons.Filled.ArrowDownward else Icons.Filled.ArrowUpward,
                            stringResource(if (controls.descending) R.string.sort_descending else R.string.sort_ascending)) }
                    } else null)
            }
        }
    }
}

@Composable
private fun OverflowMenu(viewModel: TransferListViewModel, openLog: (() -> Unit)?, stopEngine: (() -> Unit)?) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, Modifier.testTag("transfers.menu")) {
            Icon(Icons.Filled.MoreVert, stringResource(R.string.transfers_more))
        }
        DropdownMenu(open, { open = false }, Modifier.popupResourceIds()) {
            @Composable fun item(@StringRes label: Int, icon: ImageVector, tag: String, action: () -> Unit) =
                DropdownMenuItem({ Text(stringResource(label)) }, { open = false; action() }, Modifier.testTag(tag),
                    leadingIcon = { Icon(icon, contentDescription = null) })
            item(R.string.pause_all, Icons.Filled.Pause, "transfers.menu.pause_all", viewModel::stopAll)
            item(R.string.resume_all, Icons.Filled.PlayArrow, "transfers.menu.resume_all", viewModel::startAll)
            if (openLog != null) item(R.string.open_log, Icons.AutoMirrored.Filled.Article, "transfers.menu.log", openLog)
            if (stopEngine != null) item(R.string.engine_stop_action, Icons.Filled.PowerSettingsNew, "transfers.menu.stop_engine", stopEngine)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopBar(count: Int, viewModel: TransferListViewModel) {
    TopAppBar(
        title = { Text(pluralStringResource(R.plurals.selected_count, count, count), style = MaterialTheme.typography.titleMedium.numeric()) },
        modifier = Modifier.testTag("transfers.selection_bar"),
        navigationIcon = {
            IconButton(onClick = viewModel::clearSelection) { Icon(Icons.Filled.Close, stringResource(R.string.clear_selection)) }
        },
        actions = {
            IconButton(onClick = { viewModel.start() }) { Icon(Icons.Filled.PlayArrow, stringResource(R.string.action_start)) }
            IconButton(onClick = { viewModel.stop() }) { Icon(Icons.Filled.Pause, stringResource(R.string.action_stop)) }
            IconButton(onClick = { viewModel.requestDelete() }) { Icon(Icons.Filled.Delete, stringResource(R.string.action_delete)) }
            ActionMenu(stringResource(R.string.action_more), magnet = null, viewModel, hashes = null, selectionMode = true)
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.secondaryContainer,
            titleContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            navigationIconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            actionIconContentColor = MaterialTheme.colorScheme.onSecondaryContainer))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TransferRowItem(row: TransferRow, selected: Boolean, selecting: Boolean, canOpenFolder: Boolean,
                            viewModel: TransferListViewModel,
                            openDetails: (String) -> Unit) {
    val torrent = row.torrent
    val tone = MaterialTheme.colorScheme.tone(torrentStateLabel(torrent.state).second)
    val secondary = MaterialTheme.typography.bodySmall.numeric()
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp)
        .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
        .combinedClickable(onClick = { if (selecting) viewModel.toggleSelection(row.hash) else openDetails(row.hash) },
            onLongClick = { viewModel.longPress(row.hash) })
        .semantics { this.selected = selected }
        .testTag("transfers.row.${row.hash}")
        .padding(start = Spacing.l, end = Spacing.xs, top = Spacing.m, bottom = Spacing.m),
        verticalAlignment = Alignment.CenterVertically) {
        if (selecting) {
            Icon(if (selected) Icons.Filled.CheckCircle else Icons.Outlined.Circle, contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
            Spacer(Modifier.width(Spacing.m))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(torrent.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            // Wraps the speeds below the state at large font scales instead of squeezing them.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                itemVerticalAlignment = Alignment.CenterVertically) {
                StateChip(torrent.state)
                Text(formatPercent(torrent.progress), style = MaterialTheme.typography.labelLarge.numeric())
                SpeedText(torrent.dlspeed, SpeedDirection.DOWN, style = secondary)
                SpeedText(torrent.upspeed, SpeedDirection.UP, style = secondary)
            }
            LinearProgressIndicator(progress = { torrent.progress.toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(4.dp), color = tone.accent,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, drawStopIndicator = {})
            Text(stringResource(R.string.row_stats, formatBytes(torrent.size), formatEta(torrent.eta), torrent.seeds,
                torrent.totalSeeds, torrent.peers, torrent.totalPeers), style = secondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ActionMenu(stringResource(R.string.row_actions, torrent.name), torrent.magnetUri, viewModel, listOf(row.hash),
            folderPath = torrent.downloadFolderPath.takeIf { canOpenFolder })
    }
}

/** [hashes] null applies to the current selection. */
@Composable
private fun ActionMenu(description: String, magnet: String?, viewModel: TransferListViewModel,
                       hashes: List<String>?, selectionMode: Boolean = false, folderPath: String? = null) {
    var open by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val copied = stringResource(R.string.magnet_copied)
    val scope = rememberCoroutineScope()
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, description) }
        DropdownMenu(open, { open = false }, Modifier.popupResourceIds()) {
            @Composable fun item(@StringRes label: Int, action: () -> Unit) =
                DropdownMenuItem({ Text(stringResource(label)) }, { open = false; action() })
            if (!selectionMode) {
                item(R.string.action_start) { viewModel.start(hashes) }
                item(R.string.action_stop) { viewModel.stop(hashes) }
            }
            if (!selectionMode) DropdownMenuItem({ Text(stringResource(R.string.downloads_open_folder)) },
                { open = false; folderPath?.let { scope.launch { openDownloadFolder(context, it) } } },
                Modifier.testTag("transfers.row.menu_open_folder"), enabled = folderPath != null)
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
        is PendingDialog.Delete -> AlertDialog(onDismissRequest = viewModel::dismissDialog, modifier = Modifier.popupResourceIds(),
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
        is PendingDialog.Recheck -> AlertDialog(onDismissRequest = viewModel::dismissDialog, modifier = Modifier.popupResourceIds(),
            title = { Text(stringResource(R.string.recheck_title)) },
            text = { Text(pluralStringResource(R.plurals.recheck_body, dialog.hashes.size, dialog.hashes.size)) },
            confirmButton = { TextButton({ viewModel.confirmDialog() }) { Text(stringResource(R.string.action_recheck)) } },
            dismissButton = { TextButton(viewModel::dismissDialog) { Text(stringResource(R.string.cancel)) } })
        is PendingDialog.Category -> {
            var choice by remember(dialog) { mutableStateOf(dialog.current) }
            AlertDialog(onDismissRequest = viewModel::dismissDialog, modifier = Modifier.popupResourceIds(),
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
            AlertDialog(onDismissRequest = viewModel::dismissDialog, modifier = Modifier.popupResourceIds(),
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

/** FAB height plus its margin and a gap, so the scrolled-to-end last row sits fully above the Add button. */
private val FAB_CLEARANCE = 56.dp + Spacing.l + Spacing.xl

/**
 * Lazy lists keep the previous first key in place, so a row inserted at index 0 (e.g. "Added on, descending")
 * would land above the viewport. When the user was at the very top, stay at the top instead.
 */
@Composable
internal fun rememberTopPinnedListState(firstKey: Any?): LazyListState {
    val state = rememberLazyListState()
    val shownFirstKey = remember { arrayOfNulls<Any>(1) }
    if (firstKey != shownFirstKey[0]) {
        if (state.isAtTop()) state.requestScrollToItem(0)
        shownFirstKey[0] = firstKey
    }
    return state
}

/** Read once when the first key changes; observing it would recompose on every scroll frame. */
private fun LazyListState.isAtTop() =
    Snapshot.withoutReadObservation { firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0 }
