// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import org.qbittorrent.android.R
import org.qbittorrent.android.data.DownloadRoot
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.engine.NetworkPolicyState
import org.qbittorrent.android.ui.components.EngineHero
import org.qbittorrent.android.ui.components.NavigationPreferenceRow
import org.qbittorrent.android.ui.components.NetworkPolicyBanner
import org.qbittorrent.android.ui.components.PreferenceRow
import org.qbittorrent.android.ui.components.SectionHeader
import org.qbittorrent.android.ui.components.ValuePreferenceRow
import org.qbittorrent.android.ui.components.storageLabel
import org.qbittorrent.android.ui.theme.Spacing

/**
 * Pushed Engine screen: status hero, session details, start/stop and Diagnostics. [selfCheck]
 * runs the private-cache probe; the caller records the `self_check` app event.
 */
@Composable
fun EngineScreen(state: EngineState, modifier: Modifier = Modifier, start: () -> Unit = {}, stop: () -> Unit = {},
                 openLog: (() -> Unit)? = null, selfCheck: (suspend () -> Boolean)? = null,
                 storageRoots: List<DownloadRoot> = emptyList(), openNetworks: (() -> Unit)? = null) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = Spacing.s)) {
        EngineHero(state, Modifier.padding(horizontal = Spacing.l))
        Row(Modifier.padding(Spacing.l), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (state is EngineState.Failed || state is EngineState.Stopped) {
                Button(onClick = start, Modifier.testTag("engine.start")) { Text(stringResource(R.string.engine_start_action)) }
            } else if (state is EngineState.Running || state == EngineState.Starting) {
                OutlinedButton(onClick = stop, Modifier.testTag("engine.stop")) { Text(stringResource(R.string.engine_stop_action)) }
            }
        }
        if (state is EngineState.Running) {
            NetworkPolicyBanner(state.networkPolicy, state.networkBlocks, Modifier.padding(horizontal = Spacing.l), openNetworks)
            SectionHeader(stringResource(R.string.engine_details))
            ValuePreferenceRow(stringResource(R.string.engine_version), state.version)
            ValuePreferenceRow(stringResource(R.string.engine_api), state.apiVersion)
            ValuePreferenceRow(stringResource(R.string.engine_port), state.port.toString())
            // The path itself is only shown as secondary text in Settings -> Storage.
            state.downloadPath?.let { ValuePreferenceRow(stringResource(R.string.engine_download_path), stringResource(storageLabel(it, storageRoots))) }
            PreferenceRow(stringResource(R.string.engine_network)) { NetworkPolicyLabel(state.networkPolicy) }
        }
        SectionHeader(stringResource(R.string.engine_diagnostics))
        if (selfCheck != null) SelfCheck(selfCheck)
        if (openLog != null) NavigationPreferenceRow(stringResource(R.string.open_log), openLog,
            Modifier.testTag("open-log"), icon = Icons.AutoMirrored.Filled.Article)
    }
}

@Composable
private fun SelfCheck(selfCheck: suspend () -> Boolean) {
    // Saved across recreation and backgrounding so the smoke driver can read the result after relaunch.
    var result by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var running by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.padding(horizontal = Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text(stringResource(R.string.check_help), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        FilledTonalButton(onClick = { running = true; scope.launch { result = selfCheck(); running = false } },
            enabled = !running, modifier = Modifier.testTag("engine.self_check")) { Text(stringResource(R.string.self_check)) }
        result?.let { passed ->
            Row(Modifier.testTag("engine.self_check_result"), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Icon(if (passed) Icons.Filled.CheckCircle else Icons.Filled.Error, contentDescription = null,
                    tint = if (passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                Text(stringResource(if (passed) R.string.check_passed else R.string.check_failed))
            }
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
    Text(stringResource(label), Modifier.testTag("network-policy-state"), style = MaterialTheme.typography.bodyMedium,
        color = if (state == NetworkPolicyState.ERROR) MaterialTheme.colorScheme.error
        else MaterialTheme.colorScheme.onSurfaceVariant)
}
