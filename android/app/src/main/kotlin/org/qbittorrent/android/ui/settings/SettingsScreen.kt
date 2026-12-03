// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.qbittorrent.android.R
import org.qbittorrent.android.data.ClockTime
import org.qbittorrent.android.data.Limit
import org.qbittorrent.android.data.SettingField
import org.qbittorrent.android.data.SettingsForm
import org.qbittorrent.android.ui.components.Banner
import org.qbittorrent.android.ui.components.FixtureBanner
import org.qbittorrent.android.ui.components.HarborScaffold
import org.qbittorrent.android.ui.components.HarborTopBar
import org.qbittorrent.android.ui.components.LoadingState
import org.qbittorrent.android.ui.components.PreferenceRow
import org.qbittorrent.android.ui.components.SectionHeader
import org.qbittorrent.android.ui.components.SwitchPreferenceRow
import org.qbittorrent.android.ui.components.popupResourceIds
import org.qbittorrent.android.ui.theme.Spacing

internal val DAYS = listOf(R.string.days_every, R.string.days_weekdays, R.string.days_weekends, R.string.days_monday,
    R.string.days_tuesday, R.string.days_wednesday, R.string.days_thursday, R.string.days_friday, R.string.days_saturday,
    R.string.days_sunday)
internal val ENCRYPTION = listOf(R.string.encryption_allow, R.string.encryption_require, R.string.encryption_disable)
// Values follow the max_ratio_act switch; order follows the WebUI selector.
private val ACTIONS = listOf(0 to R.string.share_action_stop, 1 to R.string.share_action_remove,
    3 to R.string.share_action_remove_files, 2 to R.string.share_action_super_seed)
private val MODES = listOf("MatchAny" to R.string.share_mode_any, "MatchAll" to R.string.share_mode_all)

/** Sub-screens backed by `app/preferences`; each saves only what was edited on it. */
enum class EnginePage(val id: String, @StringRes val title: Int) {
    SPEED("speed", R.string.settings_page_speed),
    QUEUE("queue", R.string.settings_page_queue),
    PRIVACY("privacy", R.string.settings_page_privacy),
}

/**
 * One engine-preference sub-screen over the Settings destination's shared [viewModel]: Save sends the
 * existing diff and re-reads. Leaving with unsaved edits asks first and then discards them, so the
 * next sub-screen starts from the last engine read and Save never carries another page's edits.
 */
@Composable
fun EngineSettingsScreen(viewModel: SettingsViewModel, page: EnginePage, back: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirmLeave by remember { mutableStateOf(false) }
    val dirty = state.changes.isNotEmpty() && !state.saving
    val leave = { if (dirty) confirmLeave = true else back() }
    BackHandler(enabled = dirty) { confirmLeave = true }
    HarborScaffold(modifier = modifier, topBar = { HarborTopBar(stringResource(page.title), onBack = leave) },
        bottomBar = { if (state.form != null) SaveBar(state, viewModel::save, viewModel::discard) }) { p ->
        Column(Modifier.fillMaxSize().padding(p).consumeWindowInsets(p).testTag(SettingsTags.CONTENT)) {
            if (state.fixture) FixtureBanner(Modifier.padding(horizontal = Spacing.l))
            SettingsStatus(state, viewModel::reload, viewModel::save)
            val form = state.form
            if (form == null) {
                if (state.loading) LoadingState(stringResource(R.string.settings_loading))
                return@Column
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = Spacing.l)) {
                Text(stringResource(R.string.settings_engine_saves), Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val enabled = !state.saving
                when (page) {
                    EnginePage.SPEED -> SpeedPage(form, state.invalid, enabled, viewModel::edit)
                    EnginePage.QUEUE -> QueuePage(form, state.invalid, enabled, viewModel::edit)
                    EnginePage.PRIVACY -> PrivacyPage(form, enabled, viewModel::edit)
                }
            }
        }
    }
    if (confirmLeave) AlertDialog(onDismissRequest = { confirmLeave = false }, modifier = Modifier.popupResourceIds(),
        title = { Text(stringResource(R.string.settings_discard_title)) },
        text = { Text(stringResource(R.string.settings_discard_body)) },
        confirmButton = {
            TextButton(onClick = { confirmLeave = false; viewModel.discard(); back() }, Modifier.testTag(SettingsTags.DISCARD_CONFIRM),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                Text(stringResource(R.string.settings_discard_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = { confirmLeave = false }, Modifier.testTag(SettingsTags.DISCARD_KEEP)) {
                Text(stringResource(R.string.settings_keep_editing))
            }
        })
}

@Composable
private fun SettingsStatus(state: SettingsUiState, reload: () -> Unit, save: () -> Unit) {
    val padded = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.xs)
    state.loadError?.let { error ->
        Banner(stringResource(if (state.saved) R.string.settings_reread_error else R.string.settings_load_error, error.message.orEmpty()),
            MaterialTheme.colorScheme.errorContainer, stringResource(R.string.retry), reload, padded.testTag(SettingsTags.LOAD_ERROR))
    }
    state.saveError?.let { error ->
        Banner(stringResource(R.string.settings_save_error, error.message.orEmpty()), MaterialTheme.colorScheme.errorContainer,
            stringResource(R.string.retry), save, padded.testTag(SettingsTags.SAVE_ERROR))
    }
    if (state.saved && state.loadError == null) Text(
        stringResource(if (state.fixture) R.string.settings_saved_fixture else R.string.settings_saved),
        padded.testTag(SettingsTags.SAVED), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun SaveBar(state: SettingsUiState, save: () -> Unit, discard: () -> Unit) {
    val count = state.changes.size
    Surface(tonalElevation = 3.dp) {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Spacing.l, vertical = Spacing.s),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Text(if (count > 0) pluralStringResource(R.plurals.settings_unsaved_changes, count, count) else "",
                Modifier.weight(1f).testTag(SettingsTags.UNSAVED), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (count > 0 && !state.saving) TextButton(onClick = discard, Modifier.testTag(SettingsTags.DISCARD)) {
                Text(stringResource(R.string.settings_discard))
            }
            Button(onClick = save, enabled = state.canSave, modifier = Modifier.testTag(SettingsTags.SAVE)) {
                Text(stringResource(if (state.saving) R.string.settings_saving else R.string.settings_save))
            }
        }
    }
}

@Composable
private fun SpeedPage(form: SettingsForm, invalid: Set<SettingField>, enabled: Boolean, edit: ((SettingsForm) -> SettingsForm) -> Unit) {
    SectionHeader(stringResource(R.string.settings_section_global))
    Speed(R.string.settings_dl_limit, form.dlLimit, SettingField.DL_LIMIT, invalid, enabled) { v -> edit { it.copy(dlLimit = v) } }
    Speed(R.string.settings_up_limit, form.upLimit, SettingField.UP_LIMIT, invalid, enabled) { v -> edit { it.copy(upLimit = v) } }
    SectionHeader(stringResource(R.string.settings_section_alternative))
    Speed(R.string.settings_alt_dl_limit, form.altDlLimit, SettingField.ALT_DL_LIMIT, invalid, enabled) { v -> edit { it.copy(altDlLimit = v) } }
    Speed(R.string.settings_alt_up_limit, form.altUpLimit, SettingField.ALT_UP_LIMIT, invalid, enabled) { v -> edit { it.copy(altUpLimit = v) } }
    if (form.dlLimit != null || form.upLimit != null) Hint(R.string.settings_speed_hint)
    if (form.schedulerEnabled == null && form.scheduleFrom == null && form.scheduleTo == null && form.schedulerDays == null) return
    SectionHeader(stringResource(R.string.settings_section_schedule))
    form.schedulerEnabled?.let { on ->
        Toggle(R.string.settings_scheduler, on, "scheduler_enabled", enabled) { v -> edit { it.copy(schedulerEnabled = v) } }
    }
    val scheduling = enabled && form.schedulerEnabled != false
    form.scheduleFrom?.let { t -> Clock(R.string.settings_schedule_from, t, SettingField.SCHEDULE_FROM in invalid, "schedule_from", scheduling) { v -> edit { it.copy(scheduleFrom = v) } } }
    form.scheduleTo?.let { t -> Clock(R.string.settings_schedule_to, t, SettingField.SCHEDULE_TO in invalid, "schedule_to", scheduling) { v -> edit { it.copy(scheduleTo = v) } } }
    form.schedulerDays?.let { days ->
        Choice(R.string.settings_schedule_days, DAYS.indices.map { it to DAYS[it] }, days, "scheduler_days", scheduling) { v -> edit { it.copy(schedulerDays = v) } }
    }
}

@Composable
private fun QueuePage(form: SettingsForm, invalid: Set<SettingField>, enabled: Boolean, edit: ((SettingsForm) -> SettingsForm) -> Unit) {
    SectionHeader(stringResource(R.string.settings_queue))
    form.queueingEnabled?.let { on -> Toggle(R.string.settings_queueing, on, "queueing_enabled", enabled) { v -> edit { it.copy(queueingEnabled = v) } } }
    val queueing = enabled && form.queueingEnabled != false
    Count(R.string.settings_max_downloads, form.maxDownloads, SettingField.MAX_DOWNLOADS, invalid, queueing) { v -> edit { it.copy(maxDownloads = v) } }
    Count(R.string.settings_max_uploads, form.maxUploads, SettingField.MAX_UPLOADS, invalid, queueing) { v -> edit { it.copy(maxUploads = v) } }
    Count(R.string.settings_max_torrents, form.maxTorrents, SettingField.MAX_TORRENTS, invalid, queueing) { v -> edit { it.copy(maxTorrents = v) } }
    if (form.maxDownloads != null) Hint(R.string.settings_queue_hint)
    SectionHeader(stringResource(R.string.settings_section_share))
    form.ratio?.let { l -> LimitRow(R.string.settings_max_ratio, null, l, SettingField.MAX_RATIO in invalid, "max_ratio", enabled, KeyboardType.Decimal) { v -> edit { it.copy(ratio = v) } } }
    form.seedingTime?.let { l -> LimitRow(R.string.settings_max_seeding, R.string.unit_minutes, l, SettingField.MAX_SEEDING in invalid, "max_seeding_time", enabled) { v -> edit { it.copy(seedingTime = v) } } }
    form.inactiveTime?.let { l -> LimitRow(R.string.settings_max_inactive, R.string.unit_minutes, l, SettingField.MAX_INACTIVE in invalid, "max_inactive_seeding_time", enabled) { v -> edit { it.copy(inactiveTime = v) } } }
    form.shareMode?.let { mode -> Choice(R.string.settings_share_mode, MODES, mode, "share_limits_mode", enabled) { v -> edit { it.copy(shareMode = v) } } }
    form.shareAction?.let { action -> Choice(R.string.settings_share_action, ACTIONS, action, "max_ratio_act", enabled) { v -> edit { it.copy(shareAction = v) } } }
}

@Composable
private fun PrivacyPage(form: SettingsForm, enabled: Boolean, edit: ((SettingsForm) -> SettingsForm) -> Unit) {
    SectionHeader(stringResource(R.string.settings_section_peers))
    form.dht?.let { on -> Toggle(R.string.settings_dht, on, "dht", enabled) { v -> edit { it.copy(dht = v) } } }
    form.pex?.let { on -> Toggle(R.string.settings_pex, on, "pex", enabled) { v -> edit { it.copy(pex = v) } } }
    form.lsd?.let { on -> Toggle(R.string.settings_lsd, on, "lsd", enabled) { v -> edit { it.copy(lsd = v) } } }
    SectionHeader(stringResource(R.string.settings_privacy))
    form.encryption?.let { mode ->
        Choice(R.string.settings_encryption, ENCRYPTION.indices.map { it to ENCRYPTION[it] }, mode, "encryption", enabled) { v -> edit { it.copy(encryption = v) } }
    }
    form.anonymous?.let { on -> Toggle(R.string.settings_anonymous, on, "anonymous_mode", enabled) { v -> edit { it.copy(anonymous = v) } } }
}

@Composable private fun Hint(@StringRes label: Int) =
    Text(stringResource(label), Modifier.padding(horizontal = Spacing.l, vertical = Spacing.xs), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Toggle(@StringRes label: Int, checked: Boolean, tag: String, enabled: Boolean, onChange: (Boolean) -> Unit) =
    SwitchPreferenceRow(stringResource(label), checked, onChange, Modifier.testTag("setting-$tag"), enabled = enabled)

@Composable
private fun NumberField(@StringRes label: Int, value: String, error: Boolean, tag: String, enabled: Boolean,
                        modifier: Modifier = Modifier, @StringRes suffix: Int? = null,
                        keyboard: KeyboardType = KeyboardType.Number, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, modifier.testTag("setting-$tag"), enabled = enabled, singleLine = true, isError = error,
        label = { Text(stringResource(label)) }, suffix = suffix?.let { { Text(stringResource(it)) } },
        supportingText = if (error) { { Text(stringResource(R.string.settings_invalid)) } } else null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard))
}

private val fieldPadding = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.xs)

@Composable
private fun Speed(@StringRes label: Int, value: String?, field: SettingField, invalid: Set<SettingField>, enabled: Boolean,
                  onChange: (String) -> Unit) {
    value ?: return
    NumberField(label, value, field in invalid, field.name.lowercase(), enabled, fieldPadding.fillMaxWidth(), R.string.unit_kib_s, onChange = onChange)
}

@Composable
private fun Count(@StringRes label: Int, value: String?, field: SettingField, invalid: Set<SettingField>, enabled: Boolean,
                  onChange: (String) -> Unit) {
    value ?: return
    NumberField(label, value, field in invalid, field.name.lowercase(), enabled, fieldPadding.fillMaxWidth(), onChange = onChange)
}

@Composable
private fun Clock(@StringRes label: Int, time: ClockTime, error: Boolean, tag: String, enabled: Boolean, onChange: (ClockTime) -> Unit) {
    Row(fieldPadding, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        NumberField(R.string.settings_hour, time.hour, error, "${tag}_hour", enabled, Modifier.width(96.dp)) { onChange(time.copy(hour = it)) }
        NumberField(R.string.settings_minute, time.minute, error, "${tag}_min", enabled, Modifier.width(96.dp)) { onChange(time.copy(minute = it)) }
    }
}

@Composable
private fun LimitRow(@StringRes label: Int, @StringRes suffix: Int?, limit: Limit, error: Boolean, tag: String, enabled: Boolean,
                     keyboard: KeyboardType = KeyboardType.Number, onChange: (Limit) -> Unit) {
    Toggle(label, limit.enabled, "${tag}_enabled", enabled) { onChange(limit.copy(enabled = it)) }
    if (limit.enabled) NumberField(label, limit.value, error, tag, enabled, fieldPadding.fillMaxWidth(), suffix, keyboard) {
        onChange(limit.copy(value = it))
    }
}

/** A value row that opens a menu; the current choice is the supporting text. */
@Composable
private fun <T> Choice(@StringRes label: Int, options: List<Pair<T, Int>>, selected: T, tag: String, enabled: Boolean,
                       onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        PreferenceRow(stringResource(label),
            Modifier.clickable(enabled = enabled, role = Role.DropdownList) { open = true }.testTag("setting-$tag"),
            summary = options.firstOrNull { it.first == selected }?.let { stringResource(it.second) } ?: selected.toString())
        DropdownMenu(open, { open = false }, Modifier.popupResourceIds()) {
            options.forEach { (value, text) ->
                DropdownMenuItem({ Text(stringResource(text)) }, { open = false; onSelect(value) },
                    Modifier.testTag("setting-$tag-$value"))
            }
        }
    }
}
