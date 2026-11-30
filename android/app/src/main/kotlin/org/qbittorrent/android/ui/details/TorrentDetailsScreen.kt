// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.details

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import org.qbittorrent.android.ui.transfers.Banner
import org.qbittorrent.android.ui.transfers.FixtureBanner
import org.qbittorrent.android.ui.transfers.StateChip

private val numeric = TextStyle(fontFeatureSettings = "tnum")

/** Polls only while this destination is at least STARTED, and only the visible tab. */
@Composable
fun TorrentDetailsRoute(viewModel: TorrentDetailsViewModel, close: () -> Unit, modifier: Modifier = Modifier) {
    LifecycleStartEffect(viewModel) {
        viewModel.startPolling()
        onStopOrDispose { viewModel.stopPolling() }
    }
    TorrentDetailsScreen(viewModel, close, modifier)
}

@Composable
fun TorrentDetailsScreen(viewModel: TorrentDetailsViewModel, close: () -> Unit, modifier: Modifier = Modifier) {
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
    Column(modifier.fillMaxSize().testTag("details"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.fixture) FixtureBanner()
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = close, Modifier.testTag("details-back")) { Text(stringResource(R.string.details_back)) }
            Text(state.torrent?.name ?: state.hash, Modifier.weight(1f).testTag("details-name"), maxLines = 2,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            state.torrent?.let { StateChip(it.state) }
        }
        if (state.removed) Banner(stringResource(R.string.details_removed), MaterialTheme.colorScheme.errorContainer,
            stringResource(R.string.details_back), close, Modifier.testTag("details-removed"))
        state.syncError?.let { error ->
            Banner(stringResource(R.string.sync_error, error.message.orEmpty()), MaterialTheme.colorScheme.errorContainer,
                stringResource(R.string.retry), viewModel::retry)
        }
        state.tabError?.let { error ->
            Banner(stringResource(R.string.details_tab_error, error.message.orEmpty()), MaterialTheme.colorScheme.errorContainer,
                stringResource(R.string.retry), viewModel::retry, Modifier.testTag("details-tab-error"))
        }
        state.message?.let { message ->
            Banner(messageText(message), MaterialTheme.colorScheme.secondaryContainer, stringResource(R.string.dismiss),
                viewModel::dismissMessage, Modifier.testTag("details-message"))
        }
        PrimaryTabRow(selectedTabIndex = state.tab.ordinal) {
            DetailsTab.entries.forEach { tab ->
                Tab(state.tab == tab, { viewModel.selectTab(tab) }, Modifier.testTag("tab-${tab.name}"),
                    text = { Text(stringResource(tab.label)) })
            }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("details-${state.tab.name}"),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when {
                !state.loaded && state.torrent == null -> item { Text(stringResource(R.string.details_loading)) }
                else -> when (state.tab) {
                    DetailsTab.GENERAL -> generalTab(state, viewModel, export)
                    DetailsTab.FILES -> filesTab(state, viewModel)
                    DetailsTab.TRACKERS -> trackersTab(state, viewModel)
                    DetailsTab.PEERS -> peersTab(state, viewModel)
                }
            }
        }
    }
    state.dialog?.let { DetailsDialogHost(it, viewModel) }
}

private fun exportName(name: String?): String =
    (name?.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")?.trim()?.take(120)?.ifEmpty { null } ?: "torrent") + ".torrent"

private fun LazyListScope.generalTab(state: DetailsUiState, viewModel: TorrentDetailsViewModel, export: () -> Unit) {
    val torrent = state.torrent
    val properties = state.properties
    item { GeneralActions(state, viewModel, export) }
    if (torrent == null) return
    item {
        LinearProgressIndicator(progress = { torrent.progress.toFloat().coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(4.dp), drawStopIndicator = {})
    }
    state.pieces?.takeIf { it.isNotEmpty() }?.let { pieces -> item { PiecesBar(pieces) } }
    item { GeneralFields(torrent, properties) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GeneralActions(state: DetailsUiState, viewModel: TorrentDetailsViewModel, export: () -> Unit) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val copied = stringResource(R.string.magnet_copied)
    val enabled = state.actionable
    FlowRow(Modifier.fillMaxWidth().testTag("general-actions"), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        @Composable fun action(label: Int, tag: String, onClick: () -> Unit, on: Boolean = enabled) =
            OutlinedButton(onClick, Modifier.testTag("action-$tag"), enabled = on) { Text(stringResource(label)) }
        action(R.string.action_start, "start", viewModel::start)
        action(R.string.action_stop, "stop", viewModel::stop)
        action(R.string.action_force_start, "force-start", viewModel::toggleForceStart)
        action(R.string.action_recheck, "recheck", viewModel::requestRecheck)
        action(R.string.details_reannounce, "reannounce", viewModel::reannounce)
        action(R.string.details_download_limit, "download-limit", viewModel::requestDownloadLimit)
        action(R.string.details_upload_limit, "upload-limit", viewModel::requestUploadLimit)
        action(R.string.details_share_limits, "share-limits", viewModel::requestShareLimits)
        action(R.string.details_location, "location", viewModel::requestLocation)
        action(R.string.details_rename, "rename", viewModel::requestRename)
        action(R.string.details_export, "export", export, on = enabled && state.torrent?.hasMetadata == true)
        action(R.string.action_copy_magnet, "copy-magnet", {
            state.torrent?.magnetUri?.let { magnet ->
                scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("magnet", magnet))) }
                Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
            }
        })
        action(R.string.action_delete, "delete", viewModel::requestDelete)
    }
}

@Composable
private fun PiecesBar(pieces: List<Int>) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().height(10.dp).testTag("pieces-bar")) {
        pieces.forEach { piece ->
            Box(Modifier.weight(1f).fillMaxHeight().background(when (piece) {
                2 -> colors.primary
                1 -> colors.tertiary
                else -> colors.surfaceVariant
            }))
        }
    }
}

@Composable
private fun GeneralFields(torrent: TorrentSummary, properties: TorrentProperties?) {
    val none = stringResource(R.string.details_none)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Field(R.string.details_progress, formatPercent(torrent.progress), "field-progress")
        Field(R.string.details_size, formatBytes(properties?.totalSize ?: torrent.size))
        Field(R.string.details_eta, formatEta(properties?.eta ?: torrent.eta))
        Field(R.string.details_speed, stringResource(R.string.speed_down, formatSpeed(properties?.downloadSpeed ?: torrent.dlspeed)) +
            "  " + stringResource(R.string.speed_up, formatSpeed(properties?.uploadSpeed ?: torrent.upspeed)))
        properties?.let { p ->
            Field(R.string.details_download_limit, limitText(p.downloadLimit), "field-download-limit")
            Field(R.string.details_upload_limit, limitText(p.uploadLimit), "field-upload-limit")
            Field(R.string.details_ratio, if (p.ratio < 0) "∞" else String.format(Locale.ROOT, "%.2f", p.ratio))
        }
        Field(R.string.details_share_limits, shareText(torrent), "field-share-limits")
        properties?.let { p ->
            if (p.hasMetadata) Field(R.string.details_pieces,
                stringResource(R.string.details_pieces_value, p.piecesHave, p.pieceCount, formatBytes(p.pieceSize)))
            Field(R.string.details_availability, if (p.availability < 0) none else String.format(Locale.ROOT, "%.3f", p.availability))
            Field(R.string.details_connections, if (p.connectionLimit > 0) "${p.connections} / ${p.connectionLimit}" else "${p.connections}")
            Field(R.string.details_added_on, dateText(p.addedOn) ?: none)
            Field(R.string.details_completed_on, dateText(p.completedOn) ?: none)
            if (p.isPrivate == true) Text(stringResource(R.string.details_private), style = MaterialTheme.typography.bodySmall)
        }
        Field(R.string.details_save_path, properties?.savePath ?: torrent.savePath, "field-save-path")
        properties?.comment?.takeIf { it.isNotBlank() }?.let { Field(R.string.details_comment, it) }
    }
}

@Composable
private fun Field(label: Int, value: String, tag: String? = null) {
    Row(Modifier.fillMaxWidth().then(if (tag != null) Modifier.testTag(tag) else Modifier)) {
        Text(stringResource(label), Modifier.weight(0.4f), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(0.6f), style = MaterialTheme.typography.bodyMedium.merge(numeric))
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
    items(files, key = { it.key }) { row -> FileRowItem(row, state.actionable, viewModel) }
}

@Composable
private fun FileRowItem(row: FileRow, enabled: Boolean, viewModel: TorrentDetailsViewModel) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(start = (row.depth * 16).dp).testTag("file-${row.key}")) {
        Text((if (row.folder) "📁 " else "") + row.name, style = MaterialTheme.typography.bodyMedium,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        LinearProgressIndicator(progress = { row.progress.toFloat().coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(3.dp), drawStopIndicator = {})
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.details_file_stats, formatBytes(row.size), formatPercent(row.progress)),
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall.merge(numeric))
            Box {
                TextButton({ open = true }, Modifier.testTag("file-priority-${row.key}"), enabled = enabled) {
                    Text(stringResource(R.string.details_file_priority, stringResource(priorityLabel(row.priority))))
                }
                DropdownMenu(open, { open = false }) {
                    FilePriority.choices.forEach { priority ->
                        DropdownMenuItem({ Text(stringResource(priorityLabel(priority))) },
                            { open = false; viewModel.setFilePriority(row, priority) },
                            Modifier.testTag("priority-$priority"))
                    }
                }
            }
            TextButton({ viewModel.requestRenameFile(row) }, Modifier.testTag("file-rename-${row.key}"), enabled = enabled) {
                Text(stringResource(R.string.details_file_rename))
            }
        }
    }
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
            OutlinedButton(viewModel::requestAddTrackers, Modifier.testTag("trackers-add"), enabled = state.actionable) {
                Text(stringResource(R.string.details_trackers_add))
            }
            OutlinedButton(viewModel::reannounce, Modifier.testTag("trackers-reannounce"), enabled = state.actionable) {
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
    Card(Modifier.fillMaxWidth().testTag("tracker-${tracker.url}")) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                TextButton({ viewModel.requestEditTracker(tracker) }, Modifier.testTag("tracker-edit-${tracker.url}"), enabled = enabled) { Text(stringResource(R.string.details_tracker_edit)) }
                TextButton({ viewModel.requestRemoveTracker(tracker) }, Modifier.testTag("tracker-remove-${tracker.url}"), enabled = enabled) { Text(stringResource(R.string.details_tracker_remove)) }
                TextButton({ viewModel.reannounceTracker(tracker) }, Modifier.testTag("tracker-reannounce-${tracker.url}"), enabled = enabled) { Text(stringResource(R.string.details_reannounce)) }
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
    Row(Modifier.fillMaxWidth().testTag("peer-${row.key}"), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(row.key, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.details_peer_stats, peer.client.ifEmpty { "?" }, formatPercent(peer.progress),
                formatSpeed(peer.downloadSpeed), formatSpeed(peer.uploadSpeed)),
                style = MaterialTheme.typography.bodySmall.merge(numeric), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.details_peer_flags, peer.connection, peer.flags), style = MaterialTheme.typography.bodySmall)
        }
        if (row.banAddress != null) TextButton({ viewModel.requestBan(row) }, Modifier.testTag("ban-${row.key}"), enabled = enabled) {
            Text(stringResource(R.string.details_peer_ban))
        }
    }
}

@Composable
private fun DetailsDialogHost(dialog: DetailsDialog, viewModel: TorrentDetailsViewModel) {
    val cancel = @Composable { TextButton(viewModel::dismissDialog) { Text(stringResource(R.string.cancel)) } }
    @Composable fun error(show: Boolean, text: Int) { if (show) Text(stringResource(text), color = MaterialTheme.colorScheme.error) }
    when (dialog) {
        DetailsDialog.Recheck -> AlertDialog(viewModel::dismissDialog,
            title = { Text(stringResource(R.string.recheck_title)) },
            text = { Text(stringResource(R.string.details_recheck_body)) },
            confirmButton = { TextButton(viewModel::confirmRecheck, Modifier.testTag("confirm-recheck")) { Text(stringResource(R.string.action_recheck)) } },
            dismissButton = cancel)
        is DetailsDialog.Delete -> AlertDialog(viewModel::dismissDialog,
            title = { Text(stringResource(R.string.details_delete_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(if (dialog.deleteFiles) R.string.delete_files_warning else R.string.delete_keep_files),
                        color = if (dialog.deleteFiles) MaterialTheme.colorScheme.error else Color.Unspecified)
                    Row(Modifier.fillMaxWidth().toggleable(dialog.deleteFiles, role = Role.Switch,
                        onValueChange = viewModel::setDeleteFiles).testTag("delete-files"), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.delete_files_switch), Modifier.weight(1f))
                        Switch(checked = dialog.deleteFiles, onCheckedChange = null)
                    }
                }
            },
            confirmButton = { TextButton(viewModel::confirmDelete, Modifier.testTag("confirm-delete")) { Text(stringResource(R.string.action_delete)) } },
            dismissButton = cancel)
        is DetailsDialog.Limit -> {
            var text by remember(dialog.upload) { mutableStateOf(if (dialog.bytesPerSecond > 0) (dialog.bytesPerSecond / 1024).toString() else "") }
            AlertDialog(viewModel::dismissDialog,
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
            AlertDialog(viewModel::dismissDialog,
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
            AlertDialog(viewModel::dismissDialog,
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
            AlertDialog(viewModel::dismissDialog,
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
        is DetailsDialog.RemoveTracker -> AlertDialog(viewModel::dismissDialog,
            title = { Text(stringResource(R.string.details_tracker_remove_action)) },
            text = { Text(stringResource(R.string.details_remove_tracker_body, dialog.url)) },
            confirmButton = { TextButton(viewModel::confirmRemoveTracker, Modifier.testTag("confirm-remove-tracker")) { Text(stringResource(R.string.details_tracker_remove)) } },
            dismissButton = cancel)
        is DetailsDialog.BanPeer -> AlertDialog(viewModel::dismissDialog,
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
    AlertDialog(viewModel::dismissDialog,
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
    AlertDialog(viewModel::dismissDialog,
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
