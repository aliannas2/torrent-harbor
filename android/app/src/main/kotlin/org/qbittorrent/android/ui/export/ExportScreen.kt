// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.export

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import org.qbittorrent.android.R
import org.qbittorrent.android.data.export.ConflictPolicy
import org.qbittorrent.android.data.export.ExportPhase
import org.qbittorrent.android.data.export.ExportState
import org.qbittorrent.android.ui.common.formatBytes
import org.qbittorrent.android.ui.common.formatPercent
import org.qbittorrent.android.ui.components.EmptyState
import org.qbittorrent.android.ui.components.ErrorState
import org.qbittorrent.android.ui.components.FixtureBanner
import org.qbittorrent.android.ui.components.HarborScaffold
import org.qbittorrent.android.ui.components.HarborTopBar
import org.qbittorrent.android.ui.components.LoadingState
import org.qbittorrent.android.ui.components.PreferenceRow
import org.qbittorrent.android.ui.components.SectionHeader
import org.qbittorrent.android.ui.components.StateChip
import org.qbittorrent.android.ui.theme.Spacing
import org.qbittorrent.android.ui.theme.numeric

/** Test tags; the contract with lane Q is docs/UI-TEST-TAGS.md. */
object ExportTags {
    const val SCREEN = "export.screen"
    const val SUMMARY = "export.summary"
    const val UNAVAILABLE = "export.unavailable"
    const val CHECK_AGAIN = "export.check_again"
    const val DESTINATION = "export.destination"
    const val DESTINATION_CHANGE = "export.destination_change"
    const val DESTINATION_HINT = "export.destination_hint"
    const val POLICY_KEEP_BOTH = "export.policy.keep_both"
    const val POLICY_SKIP = "export.policy.skip"
    const val POLICY_REPLACE = "export.policy.replace"
    const val REPLACE_SHEET = "export.replace_sheet"
    const val REPLACE_CONFIRM = "export.replace_confirm"
    const val REPLACE_DISMISS = "export.replace_dismiss"
    const val PROGRESS = "export.progress"
    const val CANCEL = "export.cancel"
    const val RESULT = "export.result"
    const val OPEN_FOLDER = "export.open_folder"
    const val FAILURE = "export.failure"
    const val RETRY = "export.retry"
    const val CHOOSE_AGAIN = "export.choose_again"
    const val START = "export.start"

    fun policy(policy: ConflictPolicy) = when (policy) {
        ConflictPolicy.KEEP_BOTH -> POLICY_KEEP_BOTH
        ConflictPolicy.SKIP -> POLICY_SKIP
        ConflictPolicy.REPLACE -> POLICY_REPLACE
    }
}

/** Everything the stateless screen can ask for; [ExportRoute] binds it to the ViewModel and the picker. */
class ExportActions(
    val back: () -> Unit = {},
    val reload: () -> Unit = {},
    val chooseFolder: () -> Unit = {},
    val selectPolicy: (ConflictPolicy) -> Unit = {},
    val confirmReplace: () -> Unit = {},
    val dismissReplace: () -> Unit = {},
    val export: () -> Unit = {},
    val cancel: () -> Unit = {},
    val openFolder: () -> Unit = {},
)

/**
 * UI-7 export screen. [torrentState] is the qBittorrent state from the session snapshot when known;
 * [fixture] labels fakeEngine data.
 */
@Composable
fun ExportScreen(state: ExportUiState, actions: ExportActions, modifier: Modifier = Modifier,
                 torrentState: String? = null, fixture: Boolean = false) {
    HarborScaffold(topBar = { HarborTopBar(stringResource(R.string.export_title), onBack = actions.back) },
        modifier = modifier.testTag(ExportTags.SCREEN)) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (fixture) FixtureBanner()
            when (val torrent = state.torrent) {
                TorrentLoad.Loading -> LoadingState(stringResource(R.string.export_loading))
                TorrentLoad.NotFound -> ErrorState(stringResource(R.string.export_failure_not_found), retry = null)
                TorrentLoad.Failed -> ErrorState(stringResource(R.string.export_load_failed), retry = actions.reload)
                is TorrentLoad.NotReady -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    TorrentHeader(torrent.name, null, torrentState)
                    HorizontalDivider()
                    val reason = if (torrent.reason == NotReadyReason.DOWNLOADING)
                        stringResource(torrent.reason.message(), formatPercent(torrent.progress))
                    else stringResource(torrent.reason.message())
                    EmptyState(Icons.Filled.HourglassEmpty, stringResource(R.string.export_unavailable_title),
                        Modifier.testTag(ExportTags.UNAVAILABLE), body = reason) {
                        FilledTonalButton(actions.reload, Modifier.testTag(ExportTags.CHECK_AGAIN)) {
                            Text(stringResource(R.string.export_check_again))
                        }
                    }
                }
                is TorrentLoad.Ready -> {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        TorrentHeader(torrent.name, pluralStringResource(R.plurals.export_summary, torrent.fileCount,
                            formatBytes(torrent.totalBytes), torrent.fileCount), torrentState)
                        // Progress, result and recovery come first so they stay visible at large font scales.
                        JobSection(state, actions)
                        HorizontalDivider()
                        DestinationSection(state, actions)
                        PolicySection(state, actions)
                    }
                    BottomBar(state, actions)
                }
            }
        }
    }
    if (state.confirmReplace) ConfirmSheet(stringResource(R.string.export_replace_title), stringResource(R.string.export_replace_body),
        stringResource(R.string.export_replace_confirm), onConfirm = actions.confirmReplace, onDismiss = actions.dismissReplace,
        modifier = Modifier.testTag(ExportTags.REPLACE_SHEET), destructive = true)
}

@Composable
private fun TorrentHeader(name: String, summary: String?, torrentState: String?) {
    Column(Modifier.fillMaxWidth().padding(Spacing.l).testTag(ExportTags.SUMMARY), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(name, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (summary != null) Text(summary, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium.numeric(),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (summary != null && torrentState != null) Spacer(Modifier.width(Spacing.s))
            if (torrentState != null) StateChip(torrentState)
        }
        if (summary != null) Text(stringResource(R.string.export_source_stays), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DestinationSection(state: ExportUiState, actions: ExportActions) {
    SectionHeader(stringResource(R.string.export_destination_section))
    val folder = state.destination
    val title = when {
        folder == null -> stringResource(R.string.export_destination_none)
        else -> folder.displayName ?: stringResource(R.string.export_destination_unnamed)
    }
    PreferenceRow(title, Modifier.testTag(ExportTags.DESTINATION), icon = Icons.Filled.Folder) {
        TextButton(actions.chooseFolder, Modifier.testTag(ExportTags.DESTINATION_CHANGE), enabled = !state.active) {
            Text(stringResource(if (folder == null) R.string.export_destination_choose else R.string.export_destination_change))
        }
    }
    // Android refuses the storage root and Download as tree roots; say so before and after the picker.
    if (folder == null || state.pickerHint) {
        val emphasized = state.pickerHint
        Surface(color = if (emphasized) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.l).testTag(ExportTags.DESTINATION_HINT)) {
            Row(Modifier.padding(if (emphasized) Spacing.m else Spacing.xs), verticalAlignment = Alignment.Top) {
                Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(Spacing.m))
                Text(stringResource(R.string.export_destination_hint), style = MaterialTheme.typography.bodyMedium,
                    color = if (emphasized) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PolicySection(state: ExportUiState, actions: ExportActions) {
    SectionHeader(stringResource(R.string.export_policy_section))
    listOf(
        Triple(ConflictPolicy.KEEP_BOTH, R.string.export_policy_keep_both, R.string.export_policy_keep_both_summary),
        Triple(ConflictPolicy.SKIP, R.string.export_policy_skip, R.string.export_policy_skip_summary),
        Triple(ConflictPolicy.REPLACE, R.string.export_policy_replace, R.string.export_policy_replace_summary),
    ).forEach { (policy, title, summary) ->
        val selected = state.policy == policy
        PreferenceRow(stringResource(title), Modifier.selectable(selected, enabled = !state.active, role = Role.RadioButton,
            onClick = { actions.selectPolicy(policy) }).testTag(ExportTags.policy(policy)), summary = stringResource(summary)) {
            RadioButton(selected = selected, onClick = null, enabled = !state.active)
        }
    }
}

@Composable
private fun JobSection(state: ExportUiState, actions: ExportActions) {
    when (val job = state.job) {
        ExportState.Idle -> {}
        ExportState.Queued -> StatusCard(ExportTags.PROGRESS) {
            Text(stringResource(R.string.export_queued), style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(Modifier.fillMaxWidth())
            CancelButton(actions)
        }
        is ExportState.Running -> StatusCard(ExportTags.PROGRESS) {
            val progress = job.progress
            Text(stringResource(progress.phase.label()), style = MaterialTheme.typography.titleMedium)
            if (progress.phase == ExportPhase.PREPARING || progress.totalBytes <= 0) LinearProgressIndicator(Modifier.fillMaxWidth())
            else LinearProgressIndicator({ (progress.doneBytes.toDouble() / progress.totalBytes).toFloat().coerceIn(0f, 1f) },
                Modifier.fillMaxWidth())
            if (progress.totalBytes > 0) Text(stringResource(R.string.export_progress_bytes, formatBytes(progress.doneBytes),
                formatBytes(progress.totalBytes)), style = MaterialTheme.typography.bodyMedium.numeric())
            if (progress.fileCount > 0) Text(stringResource(R.string.export_progress_file,
                (progress.fileIndex + 1).coerceAtMost(progress.fileCount), progress.fileCount),
                style = MaterialTheme.typography.bodySmall.numeric(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            CancelButton(actions)
        }
        is ExportState.Succeeded -> StatusCard(ExportTags.RESULT, Icons.Filled.CheckCircle, stringResource(R.string.export_done_title),
            MaterialTheme.colorScheme.primary) {
            Text(pluralStringResource(R.plurals.export_done_files, job.exportedFiles, job.exportedFiles, formatBytes(job.exportedBytes)),
                style = MaterialTheme.typography.bodyMedium.numeric())
            if (job.skippedFiles > 0) Text(pluralStringResource(R.plurals.export_done_skipped, job.skippedFiles, job.skippedFiles),
                style = MaterialTheme.typography.bodyMedium)
            if (state.destination?.canOpen == true) OutlinedButton(actions.openFolder, Modifier.testTag(ExportTags.OPEN_FOLDER)) {
                Text(stringResource(R.string.export_open_folder))
            }
            if (state.openFolderFailed) Text(stringResource(R.string.export_open_folder_failed), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is ExportState.Failed -> StatusCard(ExportTags.FAILURE, Icons.Filled.ErrorOutline, stringResource(R.string.export_failed_title),
            MaterialTheme.colorScheme.error) {
            Text(stringResource(job.failure.message()), style = MaterialTheme.typography.bodyMedium)
            if (job.exportedFiles > 0) Text(pluralStringResource(R.plurals.export_failed_partial, job.exportedFiles, job.exportedFiles),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val recovery = job.failure.recovery.actions()
            if (recovery.retry || recovery.chooseDestination) Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                // Retry needs a destination; after a revoked grant only "Choose destination" can help.
                if (recovery.retry && state.destination != null) FilledTonalButton(actions.export, Modifier.testTag(ExportTags.RETRY)) {
                    Text(stringResource(R.string.retry))
                }
                if (recovery.chooseDestination || state.destination == null) OutlinedButton(actions.chooseFolder,
                    Modifier.testTag(ExportTags.CHOOSE_AGAIN)) { Text(stringResource(R.string.export_choose_again)) }
            }
        }
        ExportState.Cancelled -> StatusCard(ExportTags.RESULT) {
            Text(stringResource(R.string.export_cancelled), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun CancelButton(actions: ExportActions) {
    OutlinedButton(actions.cancel, Modifier.testTag(ExportTags.CANCEL)) { Text(stringResource(R.string.export_cancel)) }
}

@Composable
private fun StatusCard(tag: String, icon: ImageVector? = null, title: String? = null, tint: Color = Color.Unspecified,
                       content: @Composable ColumnScope.() -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth().padding(Spacing.l).testTag(tag),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (title != null) Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, tint = tint)
                    Spacer(Modifier.width(Spacing.s))
                }
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            content()
        }
    }
}

@Composable
private fun BottomBar(state: ExportUiState, actions: ExportActions) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        val primary = state.primary
        val label = when (primary) {
            PrimaryAction.CHOOSE_FOLDER -> R.string.export_choose_folder
            PrimaryAction.EXPORT_AGAIN -> R.string.export_again
            PrimaryAction.EXPORT, PrimaryAction.NONE -> R.string.export_action
        }
        Button(if (primary == PrimaryAction.CHOOSE_FOLDER) actions.chooseFolder else actions.export,
            Modifier.fillMaxWidth().padding(horizontal = Spacing.l, vertical = Spacing.m).testTag(ExportTags.START),
            enabled = primary != PrimaryAction.NONE) { Text(stringResource(label)) }
    }
}

/** Confirmation for a destructive or irreversible choice; dismissing keeps the previous state. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
internal fun ConfirmSheet(title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit,
                          modifier: Modifier = Modifier, destructive: Boolean = false) {
    ModalBottomSheet(onDismiss, modifier, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        // The sheet is a separate window, so it needs its own flag for UI Automator to see the tags.
        Column(Modifier.semantics { testTagsAsResourceId = true }.fillMaxWidth().padding(horizontal = Spacing.l)
            .padding(bottom = Spacing.l).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.End)) {
                TextButton(onDismiss, Modifier.testTag(ExportTags.REPLACE_DISMISS)) { Text(stringResource(R.string.cancel)) }
                Button(onConfirm, Modifier.testTag(ExportTags.REPLACE_CONFIRM), colors = if (destructive)
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError) else ButtonDefaults.buttonColors()) {
                    Text(confirm)
                }
            }
        }
    }
}
