// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.qbittorrent.android.R
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.engine.FailureReason
import org.qbittorrent.android.engine.NetworkBlock
import org.qbittorrent.android.engine.NetworkPolicyState
import org.qbittorrent.android.engine.messageResource
import org.qbittorrent.android.ui.theme.Spacing
import org.qbittorrent.android.ui.theme.tone

@Composable
fun LoadingState(text: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        CircularProgressIndicator()
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Centered icon, title, optional body and actions (for example Add / Search on an empty list). */
@Composable
fun EmptyState(icon: ImageVector, title: String, modifier: Modifier = Modifier, body: String? = null,
               actions: @Composable RowScope.() -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        Icon(icon, contentDescription = null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (body != null) Text(body, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), content = actions)
    }
}

@Composable
fun ErrorState(message: String, retry: (() -> Unit)?, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        Icon(Icons.Filled.ErrorOutline, contentDescription = null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.error)
        Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        if (retry != null) FilledTonalButton(onClick = retry) { Text(stringResource(R.string.retry)) }
    }
}

/**
 * Engine not RUNNING. The uppercase state label ("FAILED", "STOPPED") and the reason text are
 * separate text nodes: device drivers and tests match them exactly.
 */
@Composable
fun EngineStoppedState(state: EngineState, modifier: Modifier = Modifier, start: (() -> Unit)? = null,
                       openLog: (() -> Unit)? = null, openFixture: (() -> Unit)? = null) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.l).testTag(Tags.GATE),
        verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
        EngineHero(state)
        if (start != null && (state is EngineState.Failed || state is EngineState.Stopped)) {
            Button(onClick = start, Modifier.fillMaxWidth().testTag(Tags.GATE_START)) { Text(stringResource(R.string.engine_start_action)) }
        }
        // fakeEngine only: inspection of labelled fixture rows; the engine state above is unchanged.
        if (openFixture != null) OutlinedButton(onClick = openFixture, Modifier.fillMaxWidth().testTag(Tags.GATE_FIXTURE)) {
            Icon(Icons.Filled.Science, contentDescription = null)
            Spacer(Modifier.width(Spacing.s))
            Text(stringResource(R.string.fixture_open))
        }
        // App events stay readable while the engine is not running.
        if (openLog != null) TextButton(onClick = openLog, Modifier.testTag(Tags.OPEN_LOG)) { Text(stringResource(R.string.open_log)) }
    }
}

/** Status hero shared by the gate and the Engine screen. */
@Composable
fun EngineHero(state: EngineState, modifier: Modifier = Modifier, details: @Composable ColumnScope.() -> Unit = {}) {
    val status = chipStatus(state)
    val colors = MaterialTheme.colorScheme.tone(status.tone)
    ElevatedCard(modifier.fillMaxWidth().testTag("engine.hero"),
        colors = CardDefaults.elevatedCardColors(containerColor = colors.container, contentColor = colors.content)) {
        Column(Modifier.padding(Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(status.icon, contentDescription = null, Modifier.size(32.dp), tint = colors.accent)
                Spacer(Modifier.width(Spacing.m))
                Column {
                    Text(stringResource(R.string.engine_title), style = MaterialTheme.typography.labelLarge)
                    Text(stringResource(stateLabel(state)), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
            }
            when (state) {
                is EngineState.Failed -> {
                    Text(stringResource(state.messageResource()), style = MaterialTheme.typography.titleMedium)
                    if (state.reason == FailureReason.ENGINE_NOT_PACKAGED) Text(stringResource(R.string.engine_unavailable),
                        style = MaterialTheme.typography.bodyMedium)
                }
                is EngineState.Stopped -> if (state.reason != null) Text(stringResource(state.messageResource()))
                EngineState.Starting, EngineState.Stopping -> LinearProgressIndicator(Modifier.fillMaxWidth())
                is EngineState.Running -> {}
            }
            details()
        }
    }
}

internal fun stateLabel(state: EngineState) = when (state) {
    is EngineState.Stopped -> R.string.engine_stopped
    EngineState.Starting -> R.string.engine_starting
    is EngineState.Running -> R.string.engine_running
    EngineState.Stopping -> R.string.engine_stopping
    is EngineState.Failed -> R.string.engine_failed
}

/**
 * Names what is holding transfers. [openSettings] is offered only when a transfer-network switch would help;
 * the Networks page itself passes null.
 */
@Composable
fun NetworkPolicyBanner(policy: NetworkPolicyState?, blocks: Set<NetworkBlock>, modifier: Modifier = Modifier,
                        openSettings: (() -> Unit)? = null) {
    if (policy != NetworkPolicyState.PAUSED && policy != NetworkPolicyState.ERROR) return
    val paused = policy == NetworkPolicyState.PAUSED
    val content = MaterialTheme.colorScheme.onSecondaryContainer
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth().testTag(Tags.POLICY_BANNER)) {
        Row(Modifier.padding(Spacing.m)) {
            Icon(Icons.Filled.PauseCircle, contentDescription = null, tint = content)
            Spacer(Modifier.width(Spacing.m))
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                if (paused) {
                    Text(stringResource(R.string.policy_blocked_title), style = MaterialTheme.typography.titleSmall, color = content)
                    val reasons = if (blocks.isEmpty()) listOf(R.string.policy_paused_body) else blocks.sorted().map(::blockText)
                    reasons.forEach { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = content) }
                } else Text(stringResource(R.string.policy_error), style = MaterialTheme.typography.bodyMedium, color = content)
                if (paused && openSettings != null && (blocks.isEmpty() || blocks.any { it.setting }))
                    TextButton(onClick = openSettings, Modifier.align(Alignment.End).testTag(Tags.POLICY_SETTINGS)) {
                        Text(stringResource(R.string.policy_open_settings))
                    }
            }
        }
    }
}

private fun blockText(block: NetworkBlock) = when (block) {
    NetworkBlock.OFFLINE -> R.string.policy_blocked_offline
    NetworkBlock.SYSTEM -> R.string.policy_blocked_system
    NetworkBlock.UNSUPPORTED -> R.string.policy_blocked_unsupported
    NetworkBlock.SETTINGS_UNREAD -> R.string.settings_network_unavailable
    NetworkBlock.WIFI -> R.string.policy_blocked_wifi
    NetworkBlock.CELLULAR -> R.string.policy_blocked_cellular
    NetworkBlock.METERED -> R.string.policy_blocked_metered
}

/** fakeEngine data is always labelled; never restyle this into something that could read as live. */
@Composable
fun FixtureBanner(modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = modifier.fillMaxWidth().testTag(Tags.FIXTURE_BANNER)) {
        Row(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Science, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Spacer(Modifier.width(Spacing.m))
            Column {
                Text(stringResource(R.string.fixture_banner_title), fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer)
                Text(stringResource(R.string.fixture_banner_body), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
}

/** One-line message with an action (retry, dismiss). */
@Composable
fun Banner(text: String, color: Color, action: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    Surface(color = color, shape = MaterialTheme.shapes.small, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = Spacing.m, end = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}
