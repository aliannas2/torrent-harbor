// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.engine

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.qbittorrent.android.R
import org.qbittorrent.android.engine.EngineState

@Composable
fun EngineScreen(state: EngineState) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.engine_title), style = MaterialTheme.typography.headlineMedium)
            val label = when (state) {
                is EngineState.Stopped -> R.string.engine_stopped
                EngineState.Starting -> R.string.engine_starting
                is EngineState.Running -> R.string.engine_running
                EngineState.Stopping -> R.string.engine_stopping
                is EngineState.Failed -> R.string.engine_failed
            }
            Text(stringResource(label), color = if (state is EngineState.Failed)
                MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            when (state) {
                is EngineState.Failed -> {
                    Text(stringResource(R.string.engine_not_packaged))
                    Text(stringResource(R.string.engine_unavailable))
                }
                is EngineState.Stopped -> state.reason?.let { Text(it) }
                is EngineState.Running -> Text(state.version)
                else -> LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}
