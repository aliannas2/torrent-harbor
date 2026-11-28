// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.engine

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.qbittorrent.android.R
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.engine.FailureReason
import org.qbittorrent.android.engine.NetworkPolicyState
import org.qbittorrent.android.engine.messageResource

@Composable
fun EngineScreen(state: EngineState, start: () -> Unit = {}, stop: () -> Unit = {}, openFixture: (() -> Unit)? = null,
                 openLog: (() -> Unit)? = null, openSettings: (() -> Unit)? = null, close: (() -> Unit)? = null) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (close != null) TextButton(onClick = close, Modifier.testTag("engine-back")) {
                Text(stringResource(R.string.details_back))
            }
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
                    Text(stringResource(state.messageResource()))
                    if (state.reason == FailureReason.ENGINE_NOT_PACKAGED) Text(stringResource(R.string.engine_unavailable))
                }
                is EngineState.Stopped -> if (state.reason != null) Text(stringResource(state.messageResource()))
                is EngineState.Running -> {
                    Text(state.version)
                    NetworkPolicyLabel(state.networkPolicy)
                }
                else -> LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            if (state is EngineState.Failed || state is EngineState.Stopped) {
                Button(onClick = start) { Text(stringResource(R.string.engine_start_action)) }
            } else if (state is EngineState.Running || state == EngineState.Starting) {
                Button(onClick = stop) { Text(stringResource(R.string.engine_stop_action)) }
            }
            // fakeEngine only: inspection of labelled fixture rows; the engine state above is unchanged.
            if (openFixture != null) OutlinedButton(onClick = openFixture) { Text(stringResource(R.string.fixture_open)) }
            if (openSettings != null) OutlinedButton(onClick = openSettings, Modifier.testTag("open-settings")) {
                Text(stringResource(R.string.open_settings))
            }
            // App events stay readable while the engine is not running.
            if (openLog != null) OutlinedButton(onClick = openLog, Modifier.testTag("open-log")) { Text(stringResource(R.string.open_log)) }
        }
    }
}

@Composable
internal fun NetworkPolicyLabel(state: NetworkPolicyState) {
    val label = when (state) {
        NetworkPolicyState.CHECKING -> R.string.policy_checking
        NetworkPolicyState.ALLOWED -> R.string.policy_allowed
        NetworkPolicyState.PAUSED -> R.string.policy_paused
        NetworkPolicyState.ERROR -> R.string.policy_error
    }
    Text(stringResource(label), Modifier.testTag("network-policy-state"),
        color = if (state == NetworkPolicyState.ERROR) MaterialTheme.colorScheme.error
        else MaterialTheme.colorScheme.onSurface)
}
