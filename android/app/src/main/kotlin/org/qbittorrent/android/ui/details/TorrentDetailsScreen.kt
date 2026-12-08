// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.details

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import android.content.ClipData
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.qbittorrent.android.R
import org.qbittorrent.android.api.model.TorrentProperties
import org.qbittorrent.android.api.model.TorrentSummary
import org.qbittorrent.android.api.model.Tracker
import org.qbittorrent.android.data.FilePriority
import org.qbittorrent.android.data.PeerRow
import org.qbittorrent.android.data.ShareLimits
import org.qbittorrent.android.ui.common.formatBytes
import org.qbittorrent.android.ui.common.formatEta
import org.qbittorrent.android.ui.common.formatPercent
import org.qbittorrent.android.ui.common.formatSpeed
import org.qbittorrent.android.ui.components.Banner
import org.qbittorrent.android.ui.components.FixtureBanner
import org.qbittorrent.android.ui.components.HarborScaffold
import org.qbittorrent.android.ui.components.HarborTopBar
import org.qbittorrent.android.ui.components.StatTile
import org.qbittorrent.android.ui.theme.Spacing
import org.qbittorrent.android.ui.components.StateChip
import org.qbittorrent.android.ui.components.storageLocation
import org.qbittorrent.android.ui.components.popupResourceIds
import org.qbittorrent.android.data.DownloadRoot
import org.qbittorrent.android.data.downloads.openDownloadFolder
import org.qbittorrent.android.data.downloads.openDownloadedFile

private val numeric = TextStyle(fontFeatureSettings = "tnum")

/** Polls only while this destination is at least STARTED, and only the visible tab. */
@Composable
fun TorrentDetailsRoute(viewModel: TorrentDetailsViewModel, close: () -> Unit, modifier: Modifier = Modifier,
                        roots: List<DownloadRoot> = emptyList(), openExportFiles: (String) -> Unit = {}) {
    LifecycleStartEffect(viewModel) {
        viewModel.startPolling()
        onStopOrDispose { viewModel.stopPolling() }
    }
    TorrentDetailsScreen(viewModel, close, modifier, roots, openExportFiles)
}

/** Overflow groups that open a second step; UI-only state, the dialogs themselves stay in the ViewModel. */
private enum class DetailsSheet { LIMITS, LOCATION }

@Composable
fun TorrentDetailsScreen(viewModel: TorrentDetailsViewModel, close: () -> Unit, modifier: Modifier = Modifier,
                         roots: List<DownloadRoot> = emptyList(), openExportFiles: (String) -> Unit = {}) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.closed) { if (state.closed) close() }
    val context = LocalContext.current
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-bittorrent")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        viewModel.export { bytes ->
            withContext(Dispatchers.IO) {
                (context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()).use { it.write(bytes) }
            }
        }
    }
    val export = {
        if (state.fixture) viewModel.recordFixtureExport()
        else if (viewModel.canExport) exporter.launch(exportName(state.torrent?.name))
    }
    var sheet by rememberSaveable { mutableStateOf<DetailsSheet?>(null) }
    HarborScaffold(modifier = modifier.testTag(DetailsTags.SCREEN), topBar = {
        HarborTopBar(state.torrent?.name ?: state.hash, onBack = close, titleLines = 2,
            titleModifier = Modifier.testTag(DetailsTags.NAME)) {
            StartStopToggle(state, viewModel)
            DetailsOverflow(state, viewModel, export, openSheet = { sheet = it }, openExportFiles = { openExportFiles(state.hash) })
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).padding(horizontal = Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (state.fixture) FixtureBanner()
            if (state.removed) Banner(stringResource(R.string.details_removed), MaterialTheme.colorScheme.errorContainer,
                stringResource(R.string.details_back), close, Modifier.testTag(DetailsTags.REMOVED))
            state.syncError?.let { error ->
                Banner(stringResource(R.string.sync_error, error.message.orEmpty()), MaterialTheme.colorScheme.errorContainer,
                    stringResource(R.string.retry), viewModel::retry)
            }
            state.tabError?.let { error ->
                Banner(stringResource(R.string.details_tab_error, error.message.orEmpty()), MaterialTheme.colorScheme.errorContainer,
                    stringResource(R.string.retry), viewModel::retry, Modifier.testTag(DetailsTags.TAB_ERROR))
            }
            state.message?.let { message ->
                Banner(messageText(message), MaterialTheme.colorScheme.secondaryContainer, stringResource(R.string.dismiss),
                    viewModel::dismissMessage, Modifier.testTag(DetailsTags.MESSAGE))
            }
            state.torrent?.let { HeaderCard(it, state.pieces) }
            PrimaryTabRow(selectedTabIndex = state.tab.ordinal) {
                DetailsTab.entries.forEach { tab ->
                    // Content overload: the text slot's fixed 16 dp padding truncates "Overview" at font scale 1.3.
                    Tab(state.tab == tab, { viewModel.selectTab(tab) }, Modifier.testTag(DetailsTags.tab(tab))) {
                        Box(Modifier.heightIn(min = 48.dp).padding(horizontal = Spacing.xs), contentAlignment = Alignment.Center) {
                            Text(stringResource(tab.label), style = MaterialTheme.typography.titleSmall, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag(DetailsTags.content(state.tab)),
                contentPadding = PaddingValues(bottom = Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                when {
                    !state.loaded && state.torrent == null -> item { Text(stringResource(R.string.details_loading)) }
                    else -> when (state.tab) {
                        DetailsTab.GENERAL -> overviewTab(state, roots)
                        DetailsTab.FILES -> filesTab(state, viewModel)
                        DetailsTab.TRACKERS -> trackersTab(state, viewModel)
                        DetailsTab.PEERS -> peersTab(state, viewModel)
                    }
                }
            }
        }
    }
    sheet?.let { DetailsActionSheet(it, state.actionable, viewModel, dismiss = { sheet = null }) }
    state.dialog?.let { DetailsDialogHost(it, viewModel) }
}

private fun exportName(name: String?): String =
    (name?.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")?.trim()?.take(120)?.ifEmpty { null } ?: "torrent") + ".torrent"

/** Stopped torrents (TorrentImpl::isStopped) offer Start; every other state offers Stop. */
/**
 * Why "Export files…" is unavailable, or null when it is allowed. Mirrors F1a's ExportPlanner check
 * (complete and with metadata); the properties response wins over the list row when both are known.
 */
@StringRes
internal fun exportFilesBlocked(torrent: TorrentSummary?, properties: TorrentProperties?): Int? {
    val metadata = properties?.hasMetadata ?: torrent?.hasMetadata ?: false
    val progress = properties?.progress ?: torrent?.progress ?: 0.0
    return when {
        !metadata -> R.string.details_export_files_no_metadata
        progress < 1.0 -> R.string.details_export_files_incomplete
        else -> null
    }
}

private fun isStopped(state: String) = state == "stoppedDL" || state == "stoppedUP"

@Composable
private fun StartStopToggle(state: DetailsUiState, viewModel: TorrentDetailsViewModel) {
    val torrent = state.torrent ?: return
    if (isStopped(torrent.state)) IconButton(viewModel::start, Modifier.testTag(DetailsTags.TOGGLE_START), enabled = state.actionable) {
        Icon(Icons.Filled.PlayArrow, stringResource(R.string.action_start))
    } else IconButton(viewModel::stop, Modifier.testTag(DetailsTags.TOGGLE_STOP), enabled = state.actionable) {
        Icon(Icons.Filled.Pause, stringResource(R.string.action_stop))
    }
}

@Composable
private fun DetailsOverflow(state: DetailsUiState, viewModel: TorrentDetailsViewModel, export: () -> Unit,
                            openSheet: (DetailsSheet) -> Unit, openExportFiles: () -> Unit) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val copied = stringResource(R.string.magnet_copied)
    val enabled = state.actionable
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }, Modifier.testTag(DetailsTags.MENU)) {
            Icon(Icons.Filled.MoreVert, stringResource(R.string.action_more))
        }
        DropdownMenu(open, { open = false }, Modifier.popupResourceIds()) {
            @Composable fun item(label: Int, tag: String, on: Boolean = enabled, danger: Boolean = false,
                                 supporting: Int? = null, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
                val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                DropdownMenuItem({
                    Column {
                        Text(stringResource(label), color = if (on) color else Color.Unspecified)
                        supporting?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }
                    }
                }, { open = false; onClick() }, Modifier.testTag(tag), enabled = on, trailingIcon = trailing)
            }
            item(R.string.downloads_open_folder, DetailsTags.MENU_OPEN_FOLDER, on = state.openFolderPath != null) {
                viewModel.state.value.openFolderPath?.let { path -> scope.launch { openDownloadFolder(context, path) } }
            }
            item(R.string.downloads_open_file, DetailsTags.MENU_OPEN_FILE, on = state.openSingleFilePath != null) {
                viewModel.state.value.openSingleFilePath?.let { path -> scope.launch { openDownloadedFile(context, path) } }
            }
            HorizontalDivider()
            item(R.string.details_menu_limits, DetailsTags.MENU_LIMITS) { openSheet(DetailsSheet.LIMITS) }
            item(R.string.details_menu_location_rename, DetailsTags.MENU_LOCATION_RENAME) { openSheet(DetailsSheet.LOCATION) }
            HorizontalDivider()
            item(R.string.action_recheck, DetailsTags.MENU_RECHECK, onClick = viewModel::requestRecheck)
            item(R.string.details_reannounce, DetailsTags.MENU_REANNOUNCE, onClick = viewModel::reannounce)
            item(R.string.action_force_start, DetailsTags.MENU_FORCE_START, trailing = if (state.torrent?.forceStart == true) {
                { Icon(Icons.Filled.Check, null) } } else null, onClick = viewModel::toggleForceStart)
            HorizontalDivider()
            item(R.string.details_export, DetailsTags.MENU_EXPORT, on = enabled && state.torrent?.hasMetadata == true, onClick = export)
            val exportBlocked = exportFilesBlocked(state.torrent, state.properties)
            item(R.string.details_menu_export_files, DetailsTags.MENU_EXPORT_FILES, on = enabled && exportBlocked == null,
                supporting = exportBlocked, onClick = openExportFiles)
            item(R.string.action_copy_magnet, DetailsTags.MENU_COPY_MAGNET, on = true) {
                state.torrent?.magnetUri?.let { magnet ->
                    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("magnet", magnet))) }
                    Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                }
            }
            HorizontalDivider()
            item(R.string.details_menu_delete, DetailsTags.MENU_DELETE, danger = true, onClick = viewModel::requestDelete)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailsActionSheet(sheet: DetailsSheet, enabled: Boolean, viewModel: TorrentDetailsViewModel, dismiss: () -> Unit) {
    val title = if (sheet == DetailsSheet.LIMITS) R.string.details_menu_limits else R.string.details_menu_location_rename
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(dismiss, Modifier.popupResourceIds().testTag(if (sheet == DetailsSheet.LIMITS) DetailsTags.LIMITS_SHEET else DetailsTags.LOCATION_SHEET),
        sheetState = sheetState) {
        Text(stringResource(title).removeSuffix("…"), Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.s),
            style = MaterialTheme.typography.titleMedium)
        @Composable fun row(label: Int, tag: String, onClick: () -> Unit) =
            ListItem({ Text(stringResource(label)) }, Modifier.fillMaxWidth()
                .clickable(enabled = enabled) {
                    scope.launch { sheetState.hide() }.invokeOnCompletion { dismiss(); onClick() }
                }.testTag(tag),
                colors = ListItemDefaults.colors(containerColor = Color.Transparent))
        if (sheet == DetailsSheet.LIMITS) {
            row(R.string.details_download_limit, DetailsTags.LIMIT_DOWNLOAD, viewModel::requestDownloadLimit)
            row(R.string.details_upload_limit, DetailsTags.LIMIT_UPLOAD, viewModel::requestUploadLimit)
            row(R.string.details_share_limits, DetailsTags.LIMIT_SHARE, viewModel::requestShareLimits)
        } else {
            row(R.string.details_location, DetailsTags.LOCATION_MOVE, viewModel::requestLocation)
            row(R.string.details_rename, DetailsTags.LOCATION_RENAME, viewModel::requestRename)
        }
        Spacer(Modifier.height(Spacing.l))
    }
}

@Composable
private fun HeaderCard(torrent: TorrentSummary, pieces: List<Int>?) {
    Card(Modifier.fillMaxWidth().testTag(DetailsTags.HEADER),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Text(formatPercent(torrent.progress), Modifier.testTag(DetailsTags.PROGRESS),
                    style = MaterialTheme.typography.headlineMedium.merge(numeric))
                Spacer(Modifier.weight(1f))
                StateChip(torrent.state)
            }
            LinearProgressIndicator(progress = { torrent.progress.toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp), trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                drawStopIndicator = {})
            pieces?.takeIf { it.isNotEmpty() }?.let { PiecesBar(it) }
        }
    }
}

@Composable
private fun PiecesBar(pieces: List<Int>) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().height(8.dp).clip(MaterialTheme.shapes.extraSmall).testTag(DetailsTags.PIECES)) {
        pieces.forEach { piece ->
            Box(Modifier.weight(1f).fillMaxHeight().background(when (piece) {
                2 -> colors.primary
                1 -> colors.tertiary
                else -> colors.surfaceContainerHighest
            }))
        }
    }
}

/** One stat in the Overview grid; [wide] tiles take the whole row (paths, comments, long policies). */
private class Stat(val label: Int, val value: String, val tag: String? = null, val wide: Boolean = false, val copy: String? = null)

private fun LazyListScope.overviewTab(state: DetailsUiState, roots: List<DownloadRoot>) {
    val torrent = state.torrent ?: return
    item(key = "overview") { OverviewGrid(torrent, state.properties, roots) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OverviewGrid(torrent: TorrentSummary, properties: TorrentProperties?, roots: List<DownloadRoot>) {
    val none = stringResource(R.string.details_none)
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val copied = stringResource(R.string.details_path_copied)
    val savePath = properties?.savePath ?: torrent.savePath
    val location = storageLocation(savePath, roots)
    val stats = buildList {
        add(Stat(R.string.details_size, formatBytes(properties?.totalSize ?: torrent.size)))
        add(Stat(R.string.details_eta, formatEta(properties?.eta ?: torrent.eta)))
        add(Stat(R.string.details_download_speed, stringResource(R.string.speed_down, formatSpeed(properties?.downloadSpeed ?: torrent.dlspeed))))
        add(Stat(R.string.details_upload_speed, stringResource(R.string.speed_up, formatSpeed(properties?.uploadSpeed ?: torrent.upspeed))))
        add(Stat(R.string.details_save_path, stringResource(location.label),
            DetailsTags.STAT_SAVE_PATH, wide = true, copy = savePath))
        properties?.let { p ->
            add(Stat(R.string.details_download_limit, limitText(p.downloadLimit), DetailsTags.STAT_DOWNLOAD_LIMIT))
            add(Stat(R.string.details_upload_limit, limitText(p.uploadLimit), DetailsTags.STAT_UPLOAD_LIMIT))
            add(Stat(R.string.details_ratio, if (p.ratio < 0) "∞" else String.format(Locale.ROOT, "%.2f", p.ratio)))
            add(Stat(R.string.details_connections, if (p.connectionLimit > 0) "${p.connections} / ${p.connectionLimit}" else "${p.connections}"))
            if (p.hasMetadata) add(Stat(R.string.details_pieces,
                stringResource(R.string.details_pieces_value, p.piecesHave, p.pieceCount, formatBytes(p.pieceSize))))
            add(Stat(R.string.details_availability, if (p.availability < 0) none else String.format(Locale.ROOT, "%.3f", p.availability)))
            add(Stat(R.string.details_added_on, dateText(p.addedOn) ?: none))
            add(Stat(R.string.details_completed_on, dateText(p.completedOn) ?: none))
        }
        add(Stat(R.string.details_share_limits, shareText(torrent), DetailsTags.STAT_SHARE_LIMITS, wide = true))
        properties?.comment?.takeIf { it.isNotBlank() }?.let { add(Stat(R.string.details_comment, it, wide = true)) }
    }
    // Pair narrow tiles two per row; a wide tile (or an unpaired narrow one) takes the full row.
    val rows = mutableListOf<List<Stat>>()
    stats.forEach { stat ->
        val last = rows.lastOrNull()
        if (!stat.wide && last != null && last.size == 1 && !last[0].wide) rows[rows.lastIndex] = last + stat
        else rows += listOf(stat)
    }
    Column(Modifier.fillMaxWidth().padding(top = Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                row.forEach { stat ->
                    val tile = Modifier.weight(1f).fillMaxHeight()
                        .then(stat.tag?.let { Modifier.testTag(it) } ?: Modifier)
                    if (stat.copy == null) {
                        StatTile(stringResource(stat.label), stat.value, tile)
                    } else {
                        val copyPath = {
                            scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("path", stat.copy))) }
                            Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                        }
                        Surface(tile.clip(MaterialTheme.shapes.medium).combinedClickable(
                            onLongClickLabel = stringResource(R.string.details_copy_path),
                            onClickLabel = stringResource(R.string.details_copy_path),
                            onClick = copyPath, onLongClick = copyPath),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium) {
                            Column(Modifier.padding(Spacing.m)) {
                                Text(stringResource(stat.label), style = MaterialTheme.typography.labelMedium)
                                Text(stat.value, style = MaterialTheme.typography.titleMedium)
                                Text(stat.copy, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(stringResource(R.string.details_copy_path), color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = Spacing.s))
                            }
                        }
                    }
                }
                if (row.size == 1 && !row[0].wide) Spacer(Modifier.weight(1f))
            }
        }
        if (properties?.isPrivate == true) Text(stringResource(R.string.details_private), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun limitText(limit: Long) = if (limit <= 0) stringResource(R.string.details_unlimited) else formatSpeed(limit)

@Composable
private fun shareText(torrent: TorrentSummary): String {
    val ratio = torrent.ratioLimit ?: return stringResource(R.string.details_none)
    val seeding = torrent.seedingTimeLimit ?: return stringResource(R.string.details_none)
    val inactive = torrent.inactiveSeedingTimeLimit ?: return stringResource(R.string.details_none)
    return when {
        ratio <= ShareLimits.GLOBAL && seeding <= ShareLimits.GLOBAL && inactive <= ShareLimits.GLOBAL -> stringResource(R.string.details_share_global)
        ratio == ShareLimits.NONE.toDouble() && seeding == ShareLimits.NONE && inactive == ShareLimits.NONE -> stringResource(R.string.details_share_none)
        else -> {
            val none = stringResource(R.string.details_none)
            fun minutes(value: Int) = if (value < 0) none else null
            stringResource(R.string.details_share_custom,
                if (ratio < 0) none else String.format(Locale.ROOT, "%.2f", ratio),
                minutes(seeding) ?: stringResource(R.string.details_minutes, seeding),
                minutes(inactive) ?: stringResource(R.string.details_minutes, inactive))
        }
    }
}

private fun dateText(epochSeconds: Long): String? = epochSeconds.takeIf { it > 0 }?.let {
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it * 1000))
}

private fun LazyListScope.filesTab(state: DetailsUiState, viewModel: TorrentDetailsViewModel) {
    val files = state.files ?: return item { Text(stringResource(R.string.details_loading)) }
    if (files.isEmpty()) return item { Text(stringResource(R.string.details_files_empty)) }
    items(files, key = { it.key }) { row ->
        FileRowItem(row, state.actionable, state.openFilePath(row) != null, viewModel)
    }
}

@Composable
private fun FileRowItem(row: FileRow, enabled: Boolean, canOpen: Boolean, viewModel: TorrentDetailsViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val openFile = if (canOpen) Modifier.clickable(onClickLabel = stringResource(R.string.downloads_open_file)) {
        viewModel.state.value.openFilePath(row)?.let { path -> scope.launch { openDownloadedFile(context, path) } }
    } else Modifier
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(start = (row.depth * 16).dp).testTag(DetailsTags.file(row.key)).then(openFile),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Icon(if (row.folder) Icons.Outlined.Folder else Icons.AutoMirrored.Outlined.InsertDriveFile, null,
                Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(row.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (canOpen) Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary)
        }
        LinearProgressIndicator(progress = { row.progress.toFloat().coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(4.dp), trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            drawStopIndicator = {})
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.details_file_stats, formatBytes(row.size), formatPercent(row.progress)),
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall.merge(numeric))
            Box {
                TextButton({ open = true }, Modifier.testTag(DetailsTags.filePriority(row.key)), enabled = enabled) {
                    Text(stringResource(R.string.details_file_priority, stringResource(priorityLabel(row.priority))))
                }
                DropdownMenu(open, { open = false }, Modifier.popupResourceIds()) {
                    FilePriority.choices.forEach { priority ->
                        DropdownMenuItem({ Text(stringResource(priorityLabel(priority))) },
                            { open = false; viewModel.setFilePriority(row, priority) },
                            Modifier.testTag(DetailsTags.priority(priorityName(priority))))
                    }
                }
            }
            IconButton({ viewModel.requestRenameFile(row) }, Modifier.testTag(DetailsTags.fileRename(row.key)), enabled = enabled) {
                Icon(Icons.Outlined.Edit, stringResource(R.string.details_file_rename))
            }
        }
    }
}

private fun priorityName(priority: Int) = when (priority) {
    FilePriority.SKIP -> "skip"
    FilePriority.NORMAL -> "normal"
    FilePriority.HIGH -> "high"
    FilePriority.MAXIMUM -> "maximum"
    else -> priority.toString()
}

private fun priorityLabel(priority: Int) = when (priority) {
    FilePriority.SKIP -> R.string.details_priority_skip
    FilePriority.NORMAL -> R.string.details_priority_normal
    FilePriority.HIGH -> R.string.details_priority_high
    FilePriority.MAXIMUM -> R.string.details_priority_maximum
    else -> R.string.details_priority_mixed
}

private fun LazyListScope.trackersTab(state: DetailsUiState, viewModel: TorrentDetailsViewModel) {
    state.managedTrackersExcluded?.let { excluded ->
        item {
            OutlinedButton(onClick = { viewModel.setManagedTrackersExcluded(!excluded) }, enabled = state.actionable) {
                Text(stringResource(if (excluded) R.string.trackers_opt_in else R.string.trackers_opt_out))
            }
        }
    }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(viewModel::requestAddTrackers, Modifier.testTag(DetailsTags.TRACKERS_ADD), enabled = state.actionable) {
                Text(stringResource(R.string.details_trackers_add))
            }
            OutlinedButton(viewModel::reannounce, Modifier.testTag(DetailsTags.TRACKERS_REANNOUNCE), enabled = state.actionable) {
                Text(stringResource(R.string.details_trackers_reannounce_all))
            }
        }
    }
    val trackers = state.trackers ?: return item { Text(stringResource(R.string.details_loading)) }
    items(trackers, key = { it.url }) { tracker -> TrackerItem(tracker, state.actionable, viewModel) }
}

@Composable
private fun TrackerItem(tracker: Tracker, enabled: Boolean, viewModel: TorrentDetailsViewModel) {
    val none = stringResource(R.string.details_none)
    fun count(value: Int) = if (value < 0) none else value.toString()
    Card(Modifier.fillMaxWidth().testTag(DetailsTags.tracker(tracker.url)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(tracker.url, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(stringResource(if (tracker.updating == true) R.string.tracker_updating else trackerStatus(tracker.status)),
                style = MaterialTheme.typography.labelMedium, color = when (tracker.status) {
                    2 -> MaterialTheme.colorScheme.primary
                    4, 5, 6 -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                })
            Text(stringResource(R.string.details_tracker_stats, if (tracker.tier < 0) none else tracker.tier.toString(),
                count(tracker.peers), count(tracker.seeds), count(tracker.leeches), count(tracker.downloaded)),
                style = MaterialTheme.typography.bodySmall.merge(numeric))
            if (tracker.msg.isNotBlank()) Text(tracker.msg, style = MaterialTheme.typography.bodySmall)
            if (!tracker.sticky) Row {
                TextButton({ viewModel.requestEditTracker(tracker) }, Modifier.testTag(DetailsTags.trackerEdit(tracker.url)), enabled = enabled) { Text(stringResource(R.string.details_tracker_edit)) }
                TextButton({ viewModel.requestRemoveTracker(tracker) }, Modifier.testTag(DetailsTags.trackerRemove(tracker.url)), enabled = enabled) { Text(stringResource(R.string.details_tracker_remove)) }
                TextButton({ viewModel.reannounceTracker(tracker) }, Modifier.testTag(DetailsTags.trackerReannounce(tracker.url)), enabled = enabled) { Text(stringResource(R.string.details_reannounce)) }
            }
        }
    }
}

/** TrackerEndpointState (trackerentrystatus.h) plus 0 for the disabled DHT/PeX/LSD rows. */
private fun trackerStatus(status: Int) = when (status) {
    0 -> R.string.tracker_disabled
    1 -> R.string.tracker_not_contacted
    2 -> R.string.tracker_working
    4 -> R.string.tracker_not_working
    5 -> R.string.tracker_error
    6 -> R.string.tracker_unreachable
    else -> R.string.tracker_unknown
}

private fun LazyListScope.peersTab(state: DetailsUiState, viewModel: TorrentDetailsViewModel) {
    if (state.incompletePeers > 0) item {
        Text(pluralStringResource(R.plurals.details_incomplete_peers, state.incompletePeers, state.incompletePeers),
            color = MaterialTheme.colorScheme.error)
    }
    val peers = state.peers ?: return item { Text(stringResource(R.string.details_loading)) }
    if (peers.isEmpty()) return item { Text(stringResource(R.string.details_peers_empty)) }
    items(peers, key = { it.key }) { row -> PeerItem(row, state.actionable, viewModel) }
}

@Composable
private fun PeerItem(row: PeerRow, enabled: Boolean, viewModel: TorrentDetailsViewModel) {
    val peer = row.peer
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerLow)
        .padding(horizontal = Spacing.m, vertical = Spacing.s).testTag(DetailsTags.peer(row.key)), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(row.key, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.details_peer_stats, peer.client.ifEmpty { "?" }, formatPercent(peer.progress),
                formatSpeed(peer.downloadSpeed), formatSpeed(peer.uploadSpeed)),
                style = MaterialTheme.typography.bodySmall.merge(numeric), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.details_peer_flags, peer.connection, peer.flags), style = MaterialTheme.typography.bodySmall)
        }
        if (row.banAddress != null) TextButton({ viewModel.requestBan(row) }, Modifier.testTag(DetailsTags.peerBan(row.key)), enabled = enabled) {
            Text(stringResource(R.string.details_peer_ban))
        }
    }
}

/** Delete confirmation; deleting files stays off until the user turns it on (DetailsDialog.Delete). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeleteSheet(deleteFiles: Boolean, viewModel: TorrentDetailsViewModel) {
    val error = MaterialTheme.colorScheme.error
    ModalBottomSheet(viewModel::dismissDialog, Modifier.popupResourceIds().testTag(DetailsTags.DELETE_SHEET),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.xl).padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Text(stringResource(R.string.details_delete_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(if (deleteFiles) R.string.delete_files_warning else R.string.delete_keep_files),
                color = if (deleteFiles) error else MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).toggleable(deleteFiles, role = Role.Switch,
                onValueChange = viewModel::setDeleteFiles).padding(vertical = Spacing.s).testTag("delete-files"),
                verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.delete_files_switch), Modifier.weight(1f))
                Switch(checked = deleteFiles, onCheckedChange = null)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.End)) {
                TextButton(viewModel::dismissDialog, Modifier.testTag(DetailsTags.DELETE_CANCEL)) { Text(stringResource(R.string.cancel)) }
                Button(viewModel::confirmDelete, Modifier.testTag("confirm-delete"),
                    colors = ButtonDefaults.buttonColors(containerColor = error, contentColor = MaterialTheme.colorScheme.onError)) {
                    Text(stringResource(R.string.action_delete))
                }
            }
        }
    }
}

@Composable
private fun DetailsDialogHost(dialog: DetailsDialog, viewModel: TorrentDetailsViewModel) {
    val cancel = @Composable { TextButton(viewModel::dismissDialog) { Text(stringResource(R.string.cancel)) } }
    @Composable fun error(show: Boolean, text: Int) { if (show) Text(stringResource(text), color = MaterialTheme.colorScheme.error) }
    when (dialog) {
        DetailsDialog.Recheck -> AlertDialog(viewModel::dismissDialog, modifier = Modifier.popupResourceIds(),
            title = { Text(stringResource(R.string.recheck_title)) },
            text = { Text(stringResource(R.string.details_recheck_body)) },
            confirmButton = { TextButton(viewModel::confirmRecheck, Modifier.testTag("confirm-recheck")) { Text(stringResource(R.string.action_recheck)) } },
            dismissButton = cancel)
        is DetailsDialog.Delete -> DeleteSheet(dialog.deleteFiles, viewModel)
        is DetailsDialog.Limit -> {
            var text by remember(dialog.upload) { mutableStateOf(if (dialog.bytesPerSecond > 0) (dialog.bytesPerSecond / 1024).toString() else "") }
            AlertDialog(viewModel::dismissDialog, modifier = Modifier.popupResourceIds(),
                title = { Text(stringResource(if (dialog.upload) R.string.details_limit_title_upload else R.string.details_limit_title_download)) },
                text = {
                    Column {
                        OutlinedTextField(text, { text = it }, Modifier.testTag("limit-input"), singleLine = true,
                            label = { Text(stringResource(R.string.details_limit_label)) }, isError = dialog.invalid)
                        error(dialog.invalid, R.string.details_limit_invalid)
                    }
                },
                confirmButton = { TextButton({ viewModel.confirmLimit(text) }, Modifier.testTag("confirm-limit")) { Text(stringResource(R.string.save)) } },
                dismissButton = cancel)
        }
        is DetailsDialog.Share -> ShareDialog(dialog, viewModel, cancel)
        is DetailsDialog.Location -> {
            var root by remember { mutableStateOf(dialog.roots.firstOrNull { dialog.current == it }.orEmpty()) }
            var sub by remember { mutableStateOf("") }
            AlertDialog(viewModel::dismissDialog, modifier = Modifier.popupResourceIds(),
                title = { Text(stringResource(R.string.details_location_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.details_location_body), style = MaterialTheme.typography.bodySmall)
                        if (dialog.roots.isEmpty()) Text(stringResource(R.string.storage_no_roots))
                        dialog.roots.forEach { option ->
                            Row(Modifier.fillMaxWidth().selectable(root == option, role = Role.RadioButton, onClick = { root = option }),
                                verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(root == option, null)
                                Text(option, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        OutlinedTextField(sub, { sub = it }, Modifier.testTag("location-subfolder"), singleLine = true,
                            label = { Text(stringResource(R.string.details_location_subfolder)) }, isError = dialog.invalid)
                        error(dialog.invalid, R.string.details_location_invalid)
                    }
                },
                confirmButton = { TextButton({ viewModel.confirmLocation(root, sub) }, Modifier.testTag("confirm-location"), enabled = root in dialog.roots) { Text(stringResource(R.string.save)) } },
                dismissButton = cancel)
        }
        is DetailsDialog.Rename -> NameDialog(R.string.details_rename_title, dialog.current, dialog.invalid, viewModel::confirmRename, cancel, viewModel)
        is DetailsDialog.RenameFile -> NameDialog(R.string.details_file_rename_action, dialog.row.name, dialog.invalid,
            viewModel::confirmRenameFile, cancel, viewModel)
        is DetailsDialog.AddTrackers -> {
            var text by remember { mutableStateOf("") }
            AlertDialog(viewModel::dismissDialog, modifier = Modifier.popupResourceIds(),
                title = { Text(stringResource(R.string.details_tracker_add_action)) },
                text = {
                    Column {
                        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 120.dp).testTag("trackers-input"),
                            label = { Text(stringResource(R.string.details_trackers_label)) }, isError = dialog.invalid)
                        error(dialog.invalid, R.string.details_trackers_invalid)
                    }
                },
                confirmButton = { TextButton({ viewModel.confirmAddTrackers(text) }, Modifier.testTag("confirm-trackers")) { Text(stringResource(R.string.details_add)) } },
                dismissButton = cancel)
        }
        is DetailsDialog.EditTracker -> {
            var url by remember { mutableStateOf(dialog.tracker.url) }
            var tier by remember { mutableStateOf(dialog.tracker.tier.toString()) }
            AlertDialog(viewModel::dismissDialog, modifier = Modifier.popupResourceIds(),
                title = { Text(stringResource(R.string.details_tracker_edit_action)) },
                text = {
                    Column {
                        OutlinedTextField(url, { url = it }, Modifier.testTag("tracker-url"), singleLine = true,
                            label = { Text(stringResource(R.string.details_tracker_url_label)) }, isError = dialog.invalid)
                        OutlinedTextField(tier, { tier = it }, Modifier.testTag("tracker-tier"), singleLine = true,
                            label = { Text(stringResource(R.string.details_tracker_tier_label)) }, isError = dialog.invalid)
                        error(dialog.invalid, R.string.details_tracker_invalid)
                    }
                },
                confirmButton = { TextButton({ viewModel.confirmEditTracker(url, tier) }, Modifier.testTag("confirm-edit-tracker")) { Text(stringResource(R.string.save)) } },
                dismissButton = cancel)
        }
        is DetailsDialog.RemoveTracker -> AlertDialog(viewModel::dismissDialog, modifier = Modifier.popupResourceIds(),
            title = { Text(stringResource(R.string.details_tracker_remove_action)) },
            text = { Text(stringResource(R.string.details_remove_tracker_body, dialog.url)) },
            confirmButton = { TextButton(viewModel::confirmRemoveTracker, Modifier.testTag("confirm-remove-tracker")) { Text(stringResource(R.string.details_tracker_remove)) } },
            dismissButton = cancel)
        is DetailsDialog.BanPeer -> AlertDialog(viewModel::dismissDialog, modifier = Modifier.popupResourceIds(),
            title = { Text(stringResource(R.string.details_peer_ban_action)) },
            text = { Text(stringResource(R.string.details_ban_body, dialog.address)) },
            confirmButton = { TextButton(viewModel::confirmBan, Modifier.testTag("confirm-ban")) { Text(stringResource(R.string.details_peer_ban)) } },
            dismissButton = cancel)
    }
}

@Composable
private fun NameDialog(title: Int, current: String, invalid: Boolean, confirm: (String) -> Unit,
                       cancel: @Composable () -> Unit, viewModel: TorrentDetailsViewModel) {
    var text by remember(current) { mutableStateOf(current) }
    AlertDialog(viewModel::dismissDialog, modifier = Modifier.popupResourceIds(),
        title = { Text(stringResource(title)) },
        text = {
            Column {
                OutlinedTextField(text, { text = it }, Modifier.testTag("name-input"), singleLine = true,
                    label = { Text(stringResource(R.string.details_name_label)) }, isError = invalid)
                if (invalid) Text(stringResource(R.string.details_name_invalid), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton({ confirm(text) }, Modifier.testTag("confirm-name")) { Text(stringResource(R.string.save)) } },
        dismissButton = cancel)
}

@Composable
private fun ShareDialog(dialog: DetailsDialog.Share, viewModel: TorrentDetailsViewModel, cancel: @Composable () -> Unit) {
    val current = dialog.current
    var mode by remember { mutableStateOf(when {
        current == null || current == ShareLimits.Global -> ShareMode.GLOBAL
        current == ShareLimits.Unlimited -> ShareMode.UNLIMITED
        else -> ShareMode.CUSTOM
    }) }
    var ratio by remember { mutableStateOf(current?.ratio?.takeIf { it >= 0 }?.let { String.format(Locale.ROOT, "%.2f", it) } ?: "") }
    var seeding by remember { mutableStateOf(current?.seedingMinutes?.takeIf { it >= 0 }?.toString() ?: "") }
    var inactive by remember { mutableStateOf(current?.inactiveMinutes?.takeIf { it >= 0 }?.toString() ?: "") }
    AlertDialog(viewModel::dismissDialog, modifier = Modifier.popupResourceIds(),
        title = { Text(stringResource(R.string.details_share_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(ShareMode.GLOBAL to R.string.details_share_mode_global, ShareMode.UNLIMITED to R.string.details_share_mode_none,
                    ShareMode.CUSTOM to R.string.details_share_mode_custom).forEach { (option, label) ->
                    Row(Modifier.fillMaxWidth().selectable(mode == option, role = Role.RadioButton, onClick = { mode = option })
                        .testTag("share-${option.name}"), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(mode == option, null)
                        Text(stringResource(label))
                    }
                }
                if (mode == ShareMode.CUSTOM) {
                    OutlinedTextField(ratio, { ratio = it }, Modifier.testTag("share-ratio"), singleLine = true,
                        label = { Text(stringResource(R.string.details_share_ratio_label)) })
                    OutlinedTextField(seeding, { seeding = it }, Modifier.testTag("share-seeding"), singleLine = true,
                        label = { Text(stringResource(R.string.details_share_seeding_label)) })
                    OutlinedTextField(inactive, { inactive = it }, Modifier.testTag("share-inactive"), singleLine = true,
                        label = { Text(stringResource(R.string.details_share_inactive_label)) })
                }
                val policy = dialog.policy
                if (mode != ShareMode.GLOBAL) {
                    if (policy != null) Text(stringResource(R.string.details_share_policy, stringResource(shareActionLabel(policy.action)),
                        stringResource(shareModeLabel(policy.mode))), Modifier.testTag("share-policy"),
                        style = MaterialTheme.typography.bodySmall)
                    else Text(stringResource(R.string.details_share_policy_unknown), Modifier.testTag("share-policy-unknown"),
                        color = if (dialog.unknownPolicy) MaterialTheme.colorScheme.error else Color.Unspecified,
                        style = MaterialTheme.typography.bodySmall)
                }
                if (dialog.invalid) Text(stringResource(R.string.details_share_invalid), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton({ viewModel.confirmShareLimits(mode, ratio, seeding, inactive) }, Modifier.testTag("confirm-share")) {
            Text(stringResource(R.string.save)) } },
        dismissButton = cancel)
}

/** Labels from the pinned WebUI shareratio.html; [SharePolicy.of] admits only these names. */
private fun shareActionLabel(action: String) = when (action) {
    "Stop" -> R.string.details_share_action_stop
    "Remove" -> R.string.details_share_action_remove
    "RemoveWithContent" -> R.string.details_share_action_remove_content
    "EnableSuperSeeding" -> R.string.details_share_action_super_seed
    else -> R.string.details_share_action_default
}
private fun shareModeLabel(mode: String) = when (mode) {
    "MatchAny" -> R.string.details_share_mode_any
    "MatchAll" -> R.string.details_share_mode_all
    else -> R.string.details_share_mode_default
}

@Composable
private fun messageText(message: DetailsMessage): String = when (message) {
    is DetailsMessage.Sent -> stringResource(if (message.fixture) R.string.details_fixture else R.string.details_sent,
        stringResource(message.action.label))
    is DetailsMessage.Failed -> stringResource(R.string.details_failed, stringResource(message.action.label), message.error.message.orEmpty())
    DetailsMessage.WriteFailed -> stringResource(R.string.details_write_failed)
}

private val DetailsTab.label get() = when (this) {
    DetailsTab.GENERAL -> R.string.details_tab_general
    DetailsTab.FILES -> R.string.details_tab_files
    DetailsTab.TRACKERS -> R.string.details_tab_trackers
    DetailsTab.PEERS -> R.string.details_tab_peers
}

private val DetailAction.label get() = when (this) {
    DetailAction.START -> R.string.action_start
    DetailAction.STOP -> R.string.action_stop
    DetailAction.FORCE_START -> R.string.action_force_start
    DetailAction.RECHECK -> R.string.action_recheck
    DetailAction.REANNOUNCE -> R.string.details_reannounce
    DetailAction.MANAGED_TRACKERS -> R.string.trackers_managed_title
    DetailAction.LOCATION -> R.string.details_location
    DetailAction.RENAME -> R.string.details_rename
    DetailAction.EXPORT -> R.string.details_export
    DetailAction.DELETE -> R.string.action_delete
    DetailAction.DOWNLOAD_LIMIT -> R.string.details_download_limit
    DetailAction.UPLOAD_LIMIT -> R.string.details_upload_limit
    DetailAction.SHARE_LIMITS -> R.string.details_share_limits
    DetailAction.FILE_PRIORITY -> R.string.details_file_priority_action
    DetailAction.RENAME_FILE -> R.string.details_file_rename_action
    DetailAction.ADD_TRACKERS -> R.string.details_tracker_add_action
    DetailAction.EDIT_TRACKER -> R.string.details_tracker_edit_action
    DetailAction.REMOVE_TRACKER -> R.string.details_tracker_remove_action
    DetailAction.BAN_PEER -> R.string.details_peer_ban_action
}
