// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.qbittorrent.android.R
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.engine.FailureReason
import org.qbittorrent.android.ui.theme.StatusTone
import org.qbittorrent.android.ui.theme.tone

/** Short, human engine status for the top bar; the Engine screen keeps the full wording. */
internal data class ChipStatus(val label: Int, val tone: StatusTone, val icon: ImageVector)

internal fun chipStatus(state: EngineState): ChipStatus = when (state) {
    is EngineState.Running -> if (state.policyPaused) ChipStatus(R.string.chip_policy_paused, StatusTone.PAUSED, Icons.Filled.PauseCircle)
        else ChipStatus(R.string.chip_running, StatusTone.DOWNLOADING, Icons.Filled.CheckCircle)
    EngineState.Starting -> ChipStatus(R.string.chip_starting, StatusTone.CHECKING, Icons.Filled.HourglassTop)
    EngineState.Stopping -> ChipStatus(R.string.chip_stopping, StatusTone.CHECKING, Icons.Filled.HourglassTop)
    is EngineState.Stopped -> ChipStatus(R.string.chip_stopped, StatusTone.PAUSED, Icons.Filled.StopCircle)
    is EngineState.Failed -> if (state.reason == FailureReason.ENGINE_NOT_PACKAGED)
        ChipStatus(R.string.chip_no_engine, StatusTone.ERROR, Icons.Filled.Error)
        else ChipStatus(R.string.chip_failed, StatusTone.ERROR, Icons.Filled.Error)
}

@Composable
fun EngineStatusChip(state: EngineState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val status = chipStatus(state)
    val colors = MaterialTheme.colorScheme.tone(status.tone)
    val label = stringResource(status.label)
    // The short label fits beside the title at large font scales; the description keeps the full wording.
    val description = stringResource(R.string.chip_description,
        if ((state as? EngineState.Running)?.policyPaused == true) stringResource(R.string.policy_paused) else label)
    AssistChip(onClick = onClick, label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = modifier.testTag(Tags.ENGINE_CHIP).semantics { contentDescription = description },
        leadingIcon = { Icon(status.icon, contentDescription = null, Modifier.size(18.dp), tint = colors.accent) },
        colors = AssistChipDefaults.assistChipColors(containerColor = colors.container, labelColor = colors.content),
        border = null)
}
