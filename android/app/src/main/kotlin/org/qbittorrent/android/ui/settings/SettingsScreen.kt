// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.settings

import android.os.StatFs
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.qbittorrent.android.ui.components.popupResourceIds
import org.qbittorrent.android.R
import org.qbittorrent.android.data.ClockTime
import org.qbittorrent.android.data.DownloadStorageState
import org.qbittorrent.android.data.Limit
import org.qbittorrent.android.data.ManagedTrackerSettings
import org.qbittorrent.android.data.ManagedTrackerState
import org.qbittorrent.android.data.NetworkChoices
import org.qbittorrent.android.data.NetworkSettings
import org.qbittorrent.android.data.SettingField
import org.qbittorrent.android.data.SettingsForm
import org.qbittorrent.android.ui.common.formatBytes
import org.qbittorrent.android.ui.components.Banner
import org.qbittorrent.android.ui.components.FixtureBanner
import org.qbittorrent.android.ui.components.storageLabel

private val DAYS = listOf(R.string.days_every, R.string.days_weekdays, R.string.days_weekends, R.string.days_monday,
    R.string.days_tuesday, R.string.days_wednesday, R.string.days_thursday, R.string.days_friday, R.string.days_saturday,
    R.string.days_sunday)
private val ENCRYPTION = listOf(R.string.encryption_allow, R.string.encryption_require, R.string.encryption_disable)
// Values follow the max_ratio_act switch; order follows the WebUI selector.
private val ACTIONS = listOf(0 to R.string.share_action_stop, 1 to R.string.share_action_remove,
    3 to R.string.share_action_remove_files, 2 to R.string.share_action_super_seed)
private val MODES = listOf("MatchAny" to R.string.share_mode_any, "MatchAll" to R.string.share_mode_all)

@Composable
fun SettingsScreen(viewModel: SettingsViewModel, modifier: Modifier = Modifier,
                   networkSettings: NetworkSettings? = null, storage: DownloadStorageState? = null,
                   effectiveDownloadPath: String? = null, selectDownloadRoot: (suspend (String) -> Unit)? = null,
                   managedTrackers: ManagedTrackerSettings? = null, engineRunning: Boolean = false) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(modifier.fillMaxSize().testTag("settings"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.fixture) FixtureBanner()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            Button(onClick = viewModel::save, enabled = state.canSave, modifier = Modifier.testTag("settings-save")) {
                Text(stringResource(if (state.saving) R.string.settings_saving else R.string.settings_save))
            }
        }
        state.loadError?.let { error ->
            Banner(stringResource(if (state.saved) R.string.settings_reread_error else R.string.settings_load_error, error.message.orEmpty()),
                MaterialTheme.colorScheme.errorContainer, stringResource(R.string.retry), viewModel::reload,
                Modifier.testTag("settings-load-error"))
        }
        state.saveError?.let { error ->
            Banner(stringResource(R.string.settings_save_error, error.message.orEmpty()), MaterialTheme.colorScheme.errorContainer,
                stringResource(R.string.retry), viewModel::save, Modifier.testTag("settings-save-error"))
        }
        if (state.saved && state.loadError == null) Text(
            stringResource(if (state.fixture) R.string.settings_saved_fixture else R.string.settings_saved),
            Modifier.testTag("settings-saved"), color = MaterialTheme.colorScheme.primary)
        val form = state.form
        if (form == null && state.loading) Text(stringResource(R.string.settings_loading))
        if (form != null && state.changes.isNotEmpty() && !state.saving)
            TextButton(onClick = viewModel::discard, Modifier.testTag("settings-discard")) {
                Text(stringResource(R.string.settings_discard))
            }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (selectDownloadRoot != null) DownloadSettingsGroup(storage, effectiveDownloadPath, selectDownloadRoot)
            if (networkSettings != null) NetworkSettingsGroup(networkSettings)
            if (managedTrackers != null) ManagedTrackersGroup(managedTrackers, engineRunning)
            if (form != null) SettingsGroups(form, state.invalid, !state.saving, viewModel::edit)
        }
    }
}

@Composable
private fun ManagedTrackersGroup(store: ManagedTrackerSettings, engineRunning: Boolean) {
    val value by store.state.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    fun update(change: (ManagedTrackerState) -> ManagedTrackerState) {
        scope.launch {
            failed = try {
                store.update(change)
                false
            } catch (_: IOException) { true }
        }
    }
    Header(R.string.trackers_managed_title)
    val state = value ?: return
    Toggle(R.string.trackers_automatic, state.automatic, "trackers-automatic", true) {
        on -> update { it.copy(automatic = on) }
    }
    Toggle(R.string.trackers_apply, state.apply, "trackers-apply", true) {
        on -> update { it.copy(apply = on) }
    }
    Text(stringResource(R.string.trackers_network_hint))
    val urls = state.urls
    Text(if (urls == null) stringResource(R.string.trackers_bundled)
        else stringResource(R.string.trackers_cached, urls.size))
    if (state.lastSuccess > 0) {
        val date = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(state.lastSuccess))
        Text(stringResource(R.string.trackers_last_refresh, date))
    }
    val pending = state.request != state.handledRequest
    if (pending) Text(stringResource(R.string.trackers_pending))
    if (failed || state.failed)
        Text(stringResource(R.string.trackers_failed), color = MaterialTheme.colorScheme.error)
    OutlinedButton(onClick = { update { it.copy(request = it.request + 1) } },
        enabled = engineRunning && !pending) { Text(stringResource(R.string.trackers_refresh)) }
}

@Composable
private fun DownloadSettingsGroup(storage: DownloadStorageState?, effective: String?, select: suspend (String) -> Unit) {
    Header(R.string.storage_settings_title)
    if (storage == null) {
        Hint(R.string.storage_loading)
        return
    }
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val displayed = effective ?: storage.selected
    if (displayed != null) {
        Text(stringResource(storageLabel(displayed, storage.roots)), style = MaterialTheme.typography.titleMedium)
        Text(displayed, Modifier.testTag("storage-effective-path"), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val available = storage.roots.firstOrNull { it.path == displayed }
    if (available != null) {
        val availableBytes by produceState<Long?>(null, available) {
            value = withContext(Dispatchers.IO) {
                try { StatFs(available.path).availableBytes } catch (_: IllegalArgumentException) { null }
            }
        }
        availableBytes?.let { bytes ->
            Text(stringResource(R.string.storage_available_space, formatBytes(bytes)),
                Modifier.testTag("storage-free-space"))
        }
    }
    if (storage.selected != null && storage.availableSelection == null) {
        Text(stringResource(R.string.storage_selected_unavailable, storage.selected), color = MaterialTheme.colorScheme.error)
    }
    if (effective != null && storage.availableSelection != null && effective != storage.selected) Hint(R.string.storage_applying)
    if (storage.roots.isEmpty()) Hint(R.string.storage_no_roots)
    if (failed) Text(stringResource(R.string.storage_save_error), color = MaterialTheme.colorScheme.error)
    for (root in storage.roots) {
        val label = if (root.external) R.string.storage_external else R.string.storage_internal
        FilterChip(selected = root.path == storage.selected, enabled = !saving,
            label = { Text(stringResource(label)) },
            modifier = Modifier.testTag(if (root.external) "storage-external" else "storage-internal"),
            onClick = {
                saving = true
                scope.launch {
                    try {
                        select(root.path)
                        failed = false
                    } catch (_: IOException) {
                        failed = true
                    } finally {
                        saving = false
                    }
                }
            })
    }
}

@Composable
private fun NetworkSettingsGroup(store: NetworkSettings) {
    val choices by store.choices.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    fun update(change: (NetworkChoices) -> NetworkChoices) {
        scope.launch {
            failed = try {
                store.update(change)
                false
            } catch (_: IOException) {
                true
            }
        }
    }
    Header(R.string.settings_network)
    if (failed) Text(stringResource(R.string.settings_network_save_error), color = MaterialTheme.colorScheme.error)
    val value = choices
    if (value == null) Text(stringResource(R.string.settings_network_unavailable))
    else {
        Toggle(R.string.settings_network_wifi, value.wifi, "network-wifi", true) { on -> update { it.copy(wifi = on) } }
        Toggle(R.string.settings_network_cellular, value.cellular, "network-cellular", true) { on -> update { it.copy(cellular = on) } }
        Toggle(R.string.settings_network_metered, value.metered, "network-metered", true) { on -> update { it.copy(metered = on) } }
    }
}

@Composable
private fun SettingsGroups(form: SettingsForm, invalid: Set<SettingField>, enabled: Boolean,
                           edit: ((SettingsForm) -> SettingsForm) -> Unit) {
    Header(R.string.settings_speed)
    Speed(R.string.settings_dl_limit, form.dlLimit, SettingField.DL_LIMIT, invalid, enabled) { v -> edit { it.copy(dlLimit = v) } }
    Speed(R.string.settings_up_limit, form.upLimit, SettingField.UP_LIMIT, invalid, enabled) { v -> edit { it.copy(upLimit = v) } }
    Speed(R.string.settings_alt_dl_limit, form.altDlLimit, SettingField.ALT_DL_LIMIT, invalid, enabled) { v -> edit { it.copy(altDlLimit = v) } }
    Speed(R.string.settings_alt_up_limit, form.altUpLimit, SettingField.ALT_UP_LIMIT, invalid, enabled) { v -> edit { it.copy(altUpLimit = v) } }
    if (form.dlLimit != null || form.upLimit != null) Hint(R.string.settings_speed_hint)
    form.schedulerEnabled?.let { on ->
        Toggle(R.string.settings_scheduler, on, "scheduler_enabled", enabled) { v -> edit { it.copy(schedulerEnabled = v) } }
    }
    val scheduling = enabled && form.schedulerEnabled != false
    form.scheduleFrom?.let { t -> Clock(R.string.settings_schedule_from, t, SettingField.SCHEDULE_FROM in invalid, "schedule_from", scheduling) { v -> edit { it.copy(scheduleFrom = v) } } }
    form.scheduleTo?.let { t -> Clock(R.string.settings_schedule_to, t, SettingField.SCHEDULE_TO in invalid, "schedule_to", scheduling) { v -> edit { it.copy(scheduleTo = v) } } }
    form.schedulerDays?.let { days ->
        Choice(R.string.settings_schedule_days, DAYS.indices.map { it to DAYS[it] }, days, "scheduler_days", scheduling) { v -> edit { it.copy(schedulerDays = v) } }
    }

    Header(R.string.settings_queue)
    form.queueingEnabled?.let { on -> Toggle(R.string.settings_queueing, on, "queueing_enabled", enabled) { v -> edit { it.copy(queueingEnabled = v) } } }
    val queueing = enabled && form.queueingEnabled != false
    Count(R.string.settings_max_downloads, form.maxDownloads, SettingField.MAX_DOWNLOADS, invalid, queueing) { v -> edit { it.copy(maxDownloads = v) } }
    Count(R.string.settings_max_uploads, form.maxUploads, SettingField.MAX_UPLOADS, invalid, queueing) { v -> edit { it.copy(maxUploads = v) } }
    Count(R.string.settings_max_torrents, form.maxTorrents, SettingField.MAX_TORRENTS, invalid, queueing) { v -> edit { it.copy(maxTorrents = v) } }
    if (form.maxDownloads != null) Hint(R.string.settings_queue_hint)
    form.ratio?.let { l -> LimitRow(R.string.settings_max_ratio, null, l, SettingField.MAX_RATIO in invalid, "max_ratio", enabled, KeyboardType.Decimal) { v -> edit { it.copy(ratio = v) } } }
    form.seedingTime?.let { l -> LimitRow(R.string.settings_max_seeding, R.string.unit_minutes, l, SettingField.MAX_SEEDING in invalid, "max_seeding_time", enabled) { v -> edit { it.copy(seedingTime = v) } } }
    form.inactiveTime?.let { l -> LimitRow(R.string.settings_max_inactive, R.string.unit_minutes, l, SettingField.MAX_INACTIVE in invalid, "max_inactive_seeding_time", enabled) { v -> edit { it.copy(inactiveTime = v) } } }
    form.shareMode?.let { mode -> Choice(R.string.settings_share_mode, MODES, mode, "share_limits_mode", enabled) { v -> edit { it.copy(shareMode = v) } } }
    form.shareAction?.let { action -> Choice(R.string.settings_share_action, ACTIONS, action, "max_ratio_act", enabled) { v -> edit { it.copy(shareAction = v) } } }

    Header(R.string.settings_privacy)
    form.dht?.let { on -> Toggle(R.string.settings_dht, on, "dht", enabled) { v -> edit { it.copy(dht = v) } } }
    form.pex?.let { on -> Toggle(R.string.settings_pex, on, "pex", enabled) { v -> edit { it.copy(pex = v) } } }
    form.lsd?.let { on -> Toggle(R.string.settings_lsd, on, "lsd", enabled) { v -> edit { it.copy(lsd = v) } } }
    form.encryption?.let { mode ->
        Choice(R.string.settings_encryption, ENCRYPTION.indices.map { it to ENCRYPTION[it] }, mode, "encryption", enabled) { v -> edit { it.copy(encryption = v) } }
    }
    form.anonymous?.let { on -> Toggle(R.string.settings_anonymous, on, "anonymous_mode", enabled) { v -> edit { it.copy(anonymous = v) } } }
}

@Composable private fun Header(@StringRes label: Int) =
    Text(stringResource(label), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary)

@Composable private fun Hint(@StringRes label: Int) =
    Text(stringResource(label), style = MaterialTheme.typography.bodySmall)

@Composable
private fun Toggle(@StringRes label: Int, checked: Boolean, tag: String, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange).padding(vertical = 4.dp).testTag("setting-$tag"),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked, null, enabled = enabled)
    }
}

@Composable
private fun NumberField(@StringRes label: Int, value: String, error: Boolean, tag: String, enabled: Boolean,
                        modifier: Modifier = Modifier, @StringRes suffix: Int? = null,
                        keyboard: KeyboardType = KeyboardType.Number, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, modifier.testTag("setting-$tag"), enabled = enabled, singleLine = true, isError = error,
        label = { Text(stringResource(label)) }, suffix = suffix?.let { { Text(stringResource(it)) } },
        supportingText = if (error) { { Text(stringResource(R.string.settings_invalid)) } } else null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard))
}

@Composable
private fun Speed(@StringRes label: Int, value: String?, field: SettingField, invalid: Set<SettingField>, enabled: Boolean,
                  onChange: (String) -> Unit) {
    value ?: return
    NumberField(label, value, field in invalid, field.name.lowercase(), enabled, Modifier.fillMaxWidth(), R.string.unit_kib_s, onChange = onChange)
}

@Composable
private fun Count(@StringRes label: Int, value: String?, field: SettingField, invalid: Set<SettingField>, enabled: Boolean,
                  onChange: (String) -> Unit) {
    value ?: return
    NumberField(label, value, field in invalid, field.name.lowercase(), enabled, Modifier.fillMaxWidth(), onChange = onChange)
}

@Composable
private fun Clock(@StringRes label: Int, time: ClockTime, error: Boolean, tag: String, enabled: Boolean, onChange: (ClockTime) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(label), Modifier.weight(1f))
        NumberField(R.string.settings_hour, time.hour, error, "${tag}_hour", enabled, Modifier.width(96.dp)) { onChange(time.copy(hour = it)) }
        NumberField(R.string.settings_minute, time.minute, error, "${tag}_min", enabled, Modifier.width(96.dp)) { onChange(time.copy(minute = it)) }
    }
}

@Composable
private fun LimitRow(@StringRes label: Int, @StringRes suffix: Int?, limit: Limit, error: Boolean, tag: String, enabled: Boolean,
                     keyboard: KeyboardType = KeyboardType.Number, onChange: (Limit) -> Unit) {
    Toggle(label, limit.enabled, "${tag}_enabled", enabled) { onChange(limit.copy(enabled = it)) }
    if (limit.enabled) NumberField(label, limit.value, error, tag, enabled, Modifier.fillMaxWidth(), suffix, keyboard) {
        onChange(limit.copy(value = it))
    }
}

@Composable
private fun <T> Choice(@StringRes label: Int, options: List<Pair<T, Int>>, selected: T, tag: String, enabled: Boolean,
                       onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f))
        Box {
            OutlinedButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.testTag("setting-$tag")) {
                Text(options.firstOrNull { it.first == selected }?.let { stringResource(it.second) } ?: selected.toString())
            }
            DropdownMenu(open, { open = false }, Modifier.popupResourceIds()) {
                options.forEach { (value, text) ->
                    DropdownMenuItem({ Text(stringResource(text)) }, { open = false; onSelect(value) },
                        Modifier.testTag("setting-$tag-$value"))
                }
            }
        }
    }
}
