// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import org.qbittorrent.android.R
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.ui.engine.EngineScreen

@Composable
fun EngineGate(state: EngineState, content: @Composable () -> Unit) {
    if (state is EngineState.Running) {
        if (state.policyPaused) Text(stringResource(R.string.policy_paused))
        content()
    } else EngineScreen(state)
}
@Composable fun EmptyState() { Text(stringResource(R.string.empty)) }
@Composable fun ErrorState() { Text(stringResource(R.string.error)) }
