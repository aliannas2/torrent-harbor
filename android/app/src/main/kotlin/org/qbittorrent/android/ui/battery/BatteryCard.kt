// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.battery

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.qbittorrent.android.R
import org.qbittorrent.android.ui.components.PreferenceRow
import org.qbittorrent.android.ui.theme.Spacing

object BatteryTags {
    const val CARD = "battery.card"
    const val ALLOW = "battery.allow"
    const val NOT_NOW = "battery.not_now"
    const val NEVER = "battery.never"
    const val APP_SETTINGS = "battery.app_settings"
    const val OEM_CARD = "battery.oem_card"
    const val OEM_DONE = "battery.oem_done"
    const val PAGE = "settings.background_page"
    const val STATUS = "settings.background_status"
}

/** The system screen that asks to exempt this package; sideload-only use, see the U-B1 handoff. */
@SuppressLint("BatteryLife")
private fun requestIntent(context: Context) =
    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.fromParts("package", context.packageName, null))

/** App info, where phone makers such as vivo put their own background-power switch. No OEM-private intents. */
private fun appSettingsIntent(context: Context) =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

private fun Context.tryStart(intent: Intent) = try { startActivity(intent); true }
    catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }

private class BatteryActions(val allow: () -> Unit, val openAppSettings: () -> Unit)

@Composable
private fun batteryActions(viewModel: BatteryViewModel): BatteryActions {
    val context = LocalContext.current
    return BatteryActions(
        allow = { if (context.tryStart(requestIntent(context))) viewModel.requestOpened() else viewModel.requestUnavailable() },
        openAppSettings = { context.tryStart(appSettingsIntent(context)); viewModel.oemStepDone() },
    )
}

/** Shell slot: the prompt card while restricted, or the one-time phone-maker step right after Allow. */
@Composable
fun BatteryPromptRoute(viewModel: BatteryViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val actions = batteryActions(viewModel)
    when {
        state.prompt -> BatteryCard(state.requestUnavailable, actions.allow, actions.openAppSettings,
            viewModel::notNow, viewModel::neverAsk, modifier)
        state.oemStep -> BatteryOemCard(actions.openAppSettings, viewModel::oemStepDone, modifier)
    }
}

@Composable
private fun PromptCard(tag: String, icon: @Composable () -> Unit, title: String, modifier: Modifier,
                       content: @Composable () -> Unit) {
    Card(modifier.fillMaxWidth().testTag(tag),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(start = Spacing.l, end = Spacing.m, top = Spacing.m, bottom = Spacing.xs),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                icon()
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

/**
 * Asks to let the app run without battery restrictions. [requestUnavailable] swaps Allow for the app's battery
 * settings when the system request screen cannot be opened. The copy promises fewer interruptions, never
 * unlimited background downloads.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatteryCard(requestUnavailable: Boolean, allow: () -> Unit, openAppSettings: () -> Unit, notNow: () -> Unit,
                neverAsk: () -> Unit, modifier: Modifier = Modifier) {
    PromptCard(BatteryTags.CARD, { Icon(Icons.Outlined.BatteryAlert, contentDescription = null) },
        stringResource(R.string.battery_card_title), modifier) {
        Text(stringResource(R.string.battery_card_body), style = MaterialTheme.typography.bodyMedium)
        if (requestUnavailable) {
            Text(stringResource(R.string.battery_request_unavailable), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.battery_oem_hint), style = MaterialTheme.typography.bodySmall)
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            TextButton(onClick = neverAsk, Modifier.testTag(BatteryTags.NEVER)) { Text(stringResource(R.string.battery_never)) }
            TextButton(onClick = notNow, Modifier.testTag(BatteryTags.NOT_NOW)) { Text(stringResource(R.string.battery_not_now)) }
            if (requestUnavailable) Button(onClick = openAppSettings, Modifier.testTag(BatteryTags.APP_SETTINGS)) {
                Text(stringResource(R.string.battery_app_settings))
            } else Button(onClick = allow, Modifier.testTag(BatteryTags.ALLOW)) { Text(stringResource(R.string.battery_allow)) }
        }
    }
}

/** After the system exemption: phone makers such as vivo keep their own background-power switch in app info. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatteryOemCard(openAppSettings: () -> Unit, done: () -> Unit, modifier: Modifier = Modifier) {
    PromptCard(BatteryTags.OEM_CARD, { Icon(Icons.Outlined.BatteryChargingFull, contentDescription = null) },
        stringResource(R.string.battery_oem_title), modifier) {
        Text(stringResource(R.string.battery_oem_body), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.battery_oem_hint), style = MaterialTheme.typography.bodySmall)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            TextButton(onClick = done, Modifier.testTag(BatteryTags.OEM_DONE)) { Text(stringResource(R.string.battery_done)) }
            Button(onClick = openAppSettings, Modifier.testTag(BatteryTags.APP_SETTINGS)) {
                Text(stringResource(R.string.battery_app_settings))
            }
        }
    }
}

@Composable
fun backgroundRunningSummary(unrestricted: Boolean) = stringResource(
    if (unrestricted) R.string.settings_background_unrestricted else R.string.settings_background_restricted)

@Composable
fun BackgroundRunningRoute(viewModel: BatteryViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val actions = batteryActions(viewModel)
    BackgroundRunningPage(state.unrestricted, state.requestUnavailable, actions.allow, actions.openAppSettings, modifier)
}

/** Settings → Background running: the current exemption and the same two actions as the card. */
@Composable
fun BackgroundRunningPage(unrestricted: Boolean, requestUnavailable: Boolean, allow: () -> Unit, openAppSettings: () -> Unit,
                          modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = Spacing.l).testTag(BatteryTags.PAGE)) {
        PreferenceRow(stringResource(R.string.settings_background_status), Modifier.semantics(mergeDescendants = true) {}.testTag(BatteryTags.STATUS),
            summary = backgroundRunningSummary(unrestricted),
            icon = if (unrestricted) Icons.Outlined.BatteryChargingFull else Icons.Outlined.BatteryAlert)
        Column(Modifier.padding(horizontal = Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Text(stringResource(R.string.battery_card_body), style = MaterialTheme.typography.bodyMedium)
            if (!unrestricted) {
                if (requestUnavailable) Text(stringResource(R.string.battery_request_unavailable), style = MaterialTheme.typography.bodyMedium)
                else Button(onClick = allow, Modifier.testTag(BatteryTags.ALLOW)) { Text(stringResource(R.string.battery_allow)) }
            }
            Text(stringResource(R.string.battery_oem_hint), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = openAppSettings, Modifier.testTag(BatteryTags.APP_SETTINGS)) {
                Text(stringResource(R.string.battery_app_settings))
            }
            Text(stringResource(R.string.settings_background_caveat), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
