// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.launch
import org.qbittorrent.android.R
import org.qbittorrent.android.data.DownloadStorageState
import org.qbittorrent.android.data.ManagedTrackerState
import org.qbittorrent.android.data.NetworkChoices
import org.qbittorrent.android.data.downloads.openDownloadFolder
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.ui.common.formatBytes
import org.qbittorrent.android.ui.components.FixtureBanner
import org.qbittorrent.android.ui.components.LoadingState
import org.qbittorrent.android.ui.components.NavigationPreferenceRow
import org.qbittorrent.android.ui.components.PreferenceRow
import org.qbittorrent.android.ui.components.SectionHeader
import org.qbittorrent.android.ui.components.SwitchPreferenceRow
import org.qbittorrent.android.ui.components.storageLabel
import org.qbittorrent.android.ui.theme.Spacing

object SettingsTags {
    const val HUB = "settings.hub"
    /** Content of an engine-preference sub-screen; absent while the engine gate replaces it. */
    const val CONTENT = "settings"
    const val SAVE = "settings-save"
    const val SAVED = "settings-saved"
    const val DISCARD = "settings-discard"
    const val LOAD_ERROR = "settings-load-error"
    const val SAVE_ERROR = "settings-save-error"
    const val UNSAVED = "settings.unsaved"
    const val DISCARD_CONFIRM = "settings.discard_dialog.confirm"
    const val DISCARD_KEEP = "settings.discard_dialog.keep"
    const val DYNAMIC_COLOR = "settings.dynamic_color"
    const val APPLIES_NOW = "settings.applies_now"
    const val OPEN_DOWNLOADS = "settings.open_downloads"
    const val USE_PUBLIC_DOWNLOADS = "settings.use_public_downloads"
    const val ABOUT = "settings.about"
    const val BACKGROUND_RUNNING = "settings.background_running"
    fun row(row: SettingsRow) = if (row == SettingsRow.BACKGROUND) BACKGROUND_RUNNING else "settings.row.${row.id}"
}

/** Hub rows; a row is shown only when the destination provides a summary for it. */
enum class SettingsRow(val id: String, @StringRes val title: Int, val icon: ImageVector) {
    STORAGE("storage", R.string.settings_page_storage, Icons.Outlined.Folder),
    BACKGROUND("background_running", R.string.settings_page_background, Icons.Outlined.BatteryChargingFull),
    SPEED("speed", R.string.settings_page_speed, Icons.Outlined.Speed),
    QUEUE("queue", R.string.settings_page_queue, Icons.Outlined.SwapVert),
    NETWORKS("networks", R.string.settings_page_networks, Icons.Outlined.Wifi),
    PRIVACY("privacy", R.string.settings_page_privacy, Icons.Outlined.Lock),
    TRACKERS("trackers", R.string.settings_page_trackers, Icons.Outlined.Hub),
    PLUGINS("plugins", R.string.settings_page_plugins, Icons.Outlined.Extension),
    LOG("log", R.string.log_title, Icons.AutoMirrored.Outlined.Article),
    ABOUT("about", R.string.settings_page_about, Icons.Outlined.Info),
}

private val GROUPS = listOf(
    R.string.settings_group_downloads to listOf(SettingsRow.STORAGE, SettingsRow.BACKGROUND, SettingsRow.SPEED, SettingsRow.QUEUE),
    R.string.settings_group_connection to listOf(SettingsRow.NETWORKS, SettingsRow.PRIVACY, SettingsRow.TRACKERS),
    R.string.settings_group_search to listOf(SettingsRow.PLUGINS),
    R.string.settings_group_app to listOf(SettingsRow.LOG, SettingsRow.ABOUT),
)

/**
 * Settings tab: grouped rows with current-value [summaries] that open sub-screens. [dynamicColor] is
 * null where wallpaper colour is unavailable; it applies immediately like every app-local setting.
 */
@Composable
fun SettingsHub(summaries: Map<SettingsRow, String>, open: (SettingsRow) -> Unit, modifier: Modifier = Modifier,
                fixture: Boolean = false, dynamicColor: Boolean? = null, setDynamicColor: (Boolean) -> Unit = {}) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = Spacing.l).testTag(SettingsTags.HUB)) {
        if (fixture) FixtureBanner(Modifier.padding(horizontal = Spacing.l))
        GROUPS.forEach { (title, rows) ->
            val shown = rows.filter { it in summaries }
            val appearance = title == R.string.settings_group_app && dynamicColor != null
            if (shown.isEmpty() && !appearance) return@forEach
            SectionHeader(stringResource(title), Modifier.padding(top = Spacing.s))
            if (appearance) SwitchPreferenceRow(stringResource(R.string.appearance_dynamic), dynamicColor == true, setDynamicColor,
                Modifier.testTag(SettingsTags.DYNAMIC_COLOR), stringResource(R.string.appearance_dynamic_summary), Icons.Outlined.Palette)
            shown.forEach { row ->
                NavigationPreferenceRow(stringResource(row.title), { open(row) }, Modifier.testTag(SettingsTags.row(row)),
                    summary = summaries.getValue(row), icon = row.icon)
            }
        }
    }
}

@Composable
private fun AppliesNow() = Text(stringResource(R.string.settings_applies_now),
    Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s).testTag(SettingsTags.APPLIES_NOW),
    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun ErrorLine(text: String) = Text(text, Modifier.padding(horizontal = Spacing.l, vertical = Spacing.xs),
    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)

/**
 * Settings → Storage: the human label first, the path only as secondary text. [effective] is the
 * folder the running engine uses; [freeBytes] belongs to the displayed root.
 */
@Composable
fun StorageSettingsPage(storage: DownloadStorageState?, effective: String?, freeBytes: Long?, saving: Boolean, failed: Boolean,
                    select: (String) -> Unit, modifier: Modifier = Modifier,
                    usePublicDownloads: () -> Unit = {}, accessSettingsUnavailable: Boolean = false,
                    accessNotGranted: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        AppliesNow()
        Column(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.xs)) {
            Text(stringResource(R.string.downloads_storage_explanation), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.downloads_public_access_hint), Modifier.padding(top = Spacing.xs),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { scope.launch { openDownloadFolder(context) } },
                modifier = Modifier.testTag(SettingsTags.OPEN_DOWNLOADS)) {
                Text(stringResource(R.string.downloads_open_root))
            }
            OutlinedButton(onClick = usePublicDownloads, enabled = !saving,
                modifier = Modifier.testTag(SettingsTags.USE_PUBLIC_DOWNLOADS)) {
                Text(stringResource(if (storage?.roots?.any { it.publicDownloads } == true)
                    R.string.downloads_use_public else R.string.downloads_enable_public))
            }
            if (accessSettingsUnavailable) ErrorLine(stringResource(R.string.downloads_access_settings_unavailable))
            if (accessNotGranted) ErrorLine(stringResource(R.string.downloads_access_not_granted))
        }
        if (storage == null) {
            LoadingState(stringResource(R.string.storage_loading))
            return@Column
        }
        val displayed = effective ?: storage.selected
        SectionHeader(stringResource(R.string.settings_section_current_folder))
        if (displayed != null) {
            Column(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.xs)) {
                Text(stringResource(storageLabel(displayed, storage.roots)), style = MaterialTheme.typography.titleMedium)
                Text(displayed, Modifier.testTag("storage-effective-path"), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (freeBytes != null) Text(stringResource(R.string.storage_available_space, formatBytes(freeBytes)),
                    Modifier.testTag("storage-free-space"), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (storage.selected != null && storage.availableSelection == null)
            ErrorLine(stringResource(R.string.storage_selected_unavailable, storage.selected))
        if (effective != null && storage.availableSelection != null && effective != storage.selected)
            Text(stringResource(R.string.storage_applying), Modifier.padding(horizontal = Spacing.l), style = MaterialTheme.typography.bodySmall)
        if (failed) ErrorLine(stringResource(R.string.storage_save_error))
        SectionHeader(stringResource(R.string.settings_section_choose_folder), Modifier.padding(top = Spacing.s))
        if (storage.roots.isEmpty()) Text(stringResource(R.string.storage_no_roots), Modifier.padding(horizontal = Spacing.l))
        storage.roots.forEach { root ->
            val selected = root.path == storage.selected
            val label = when {
                root.publicDownloads -> R.string.storage_public_downloads
                root.external -> R.string.storage_external
                else -> R.string.storage_internal
            }
            val tag = when {
                root.publicDownloads -> "storage-public-downloads"
                root.external -> "storage-external"
                else -> "storage-internal"
            }
            PreferenceRow(stringResource(label),
                Modifier.selectable(selected, enabled = !saving, role = Role.RadioButton) { select(root.path) }
                    .testTag(tag),
                summary = root.path) {
                RadioButton(selected = selected, onClick = null, enabled = !saving)
            }
        }
    }
}

/** Settings → Networks: when transfers may run. [choices] is null until the stored choice is read. */
@Composable
fun NetworkSettingsPage(choices: NetworkChoices?, failed: Boolean, update: ((NetworkChoices) -> NetworkChoices) -> Unit,
                    modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        AppliesNow()
        if (failed) ErrorLine(stringResource(R.string.settings_network_save_error))
        if (choices == null) {
            LoadingState(stringResource(R.string.settings_network_unavailable))
            return@Column
        }
        SectionHeader(stringResource(R.string.settings_network))
        SwitchPreferenceRow(stringResource(R.string.settings_network_wifi), choices.wifi, { on -> update { it.copy(wifi = on) } },
            Modifier.testTag("network-wifi"), icon = Icons.Outlined.Wifi)
        SwitchPreferenceRow(stringResource(R.string.settings_network_cellular), choices.cellular, { on -> update { it.copy(cellular = on) } },
            Modifier.testTag("network-cellular"), icon = Icons.Outlined.SignalCellularAlt)
        SwitchPreferenceRow(stringResource(R.string.settings_network_metered), choices.metered, { on -> update { it.copy(metered = on) } },
            Modifier.testTag("network-metered"), stringResource(R.string.settings_network_metered_summary), icon = Icons.Outlined.DataUsage)
    }
}

/** Settings → Trackers: the managed public tracker list. [lastRefresh] is already formatted for display. */
@Composable
fun TrackerSettingsPage(state: ManagedTrackerState?, lastRefresh: String?, failed: Boolean, engineRunning: Boolean,
                    update: ((ManagedTrackerState) -> ManagedTrackerState) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        AppliesNow()
        SectionHeader(stringResource(R.string.trackers_managed_title))
        if (state == null) return@Column
        SwitchPreferenceRow(stringResource(R.string.trackers_automatic), state.automatic, { on -> update { it.copy(automatic = on) } },
            Modifier.testTag("setting-trackers-automatic"), stringResource(R.string.trackers_network_hint))
        SwitchPreferenceRow(stringResource(R.string.trackers_apply), state.apply, { on -> update { it.copy(apply = on) } },
            Modifier.testTag("setting-trackers-apply"))
        SectionHeader(stringResource(R.string.settings_section_tracker_list), Modifier.padding(top = Spacing.s))
        val urls = state.urls
        PreferenceRow(if (urls == null) stringResource(R.string.trackers_bundled) else stringResource(R.string.trackers_cached, urls.size),
            summary = lastRefresh?.let { stringResource(R.string.trackers_last_refresh, it) })
        val pending = state.request != state.handledRequest
        if (pending) Text(stringResource(R.string.trackers_pending), Modifier.padding(horizontal = Spacing.l), style = MaterialTheme.typography.bodyMedium)
        if (failed || state.failed) ErrorLine(stringResource(R.string.trackers_failed))
        OutlinedButton(onClick = { update { it.copy(request = it.request + 1) } }, enabled = engineRunning && !pending,
            modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s).testTag("trackers-refresh")) {
            Text(stringResource(R.string.trackers_refresh))
        }
    }
}

/** Bundled components and their SPDX licence expressions as locked in sources/host-fixture-lock.json; interim until the licence review. */
private val COMPONENTS = listOf(
    "qBittorrent" to "GPL-2.0-or-later WITH OpenSSL exception",
    "libtorrent-rasterbar" to "BSD-3-Clause",
    "Qt 6" to "LGPL-3.0-only OR GPL-2.0-only OR GPL-3.0-only",
    "Boost" to "BSL-1.0",
    "OpenSSL" to "Apache-2.0",
    "zlib" to "Zlib",
)

/** Settings → About: app and engine versions and the licences of what the app bundles. */
@Composable
fun AboutPage(appName: String, version: String, engine: EngineState, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = Spacing.l).testTag(SettingsTags.ABOUT)) {
        Column(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(appName, style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.about_version, version), style = MaterialTheme.typography.bodyLarge)
            Text(if (engine is EngineState.Running) stringResource(R.string.about_engine, engine.version, engine.apiVersion)
                else stringResource(R.string.about_engine_stopped), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.about_licence_app), Modifier.padding(top = Spacing.s), style = MaterialTheme.typography.bodyMedium)
        }
        SectionHeader(stringResource(R.string.about_components))
        COMPONENTS.forEach { (name, licence) -> PreferenceRow(name, summary = licence) }
        Text(stringResource(R.string.about_components_note), Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Hub summaries for the engine-preference rows; [stopped] means a live visit with no RUNNING engine. */
@Composable
internal fun engineSummaries(state: SettingsUiState, stopped: Boolean): Map<SettingsRow, String> {
    val form = state.form
    val unavailable = when {
        form != null -> null
        state.loadError != null -> stringResource(R.string.settings_summary_engine_error)
        stopped || !state.bound -> stringResource(R.string.settings_summary_engine_stopped)
        else -> stringResource(R.string.settings_loading)
    }
    if (unavailable != null || form == null) return EnginePage.entries.associate { rowOf(it) to unavailable.orEmpty() }
    val unlimited = stringResource(R.string.settings_unlimited)
    @Composable fun speed(value: String?) = value?.takeIf { it != "0" }?.let { stringResource(R.string.settings_kib_value, it) } ?: unlimited
    return mapOf(
        SettingsRow.SPEED to stringResource(R.string.settings_summary_speed, speed(form.dlLimit), speed(form.upLimit)),
        SettingsRow.QUEUE to when (form.queueingEnabled) {
            true -> stringResource(R.string.settings_summary_queue_on, form.maxDownloads.orEmpty())
            false -> stringResource(R.string.settings_summary_queue_off)
            null -> stringResource(R.string.settings_queue)
        },
        SettingsRow.PRIVACY to (form.encryption?.let { ENCRYPTION.getOrNull(it) }?.let { stringResource(it) }
            ?: stringResource(R.string.settings_privacy)),
    )
}

internal fun rowOf(page: EnginePage) = when (page) {
    EnginePage.SPEED -> SettingsRow.SPEED
    EnginePage.QUEUE -> SettingsRow.QUEUE
    EnginePage.PRIVACY -> SettingsRow.PRIVACY
}

@Composable
internal fun networkSummary(choices: NetworkChoices?): String {
    choices ?: return stringResource(R.string.settings_network_unavailable)
    val allowed = buildList {
        if (choices.wifi) add(stringResource(R.string.network_name_wifi))
        if (choices.cellular) add(stringResource(R.string.network_name_cellular))
        if (choices.metered) add(stringResource(R.string.network_name_metered))
    }
    return if (allowed.isEmpty()) stringResource(R.string.settings_summary_networks_none)
        else stringResource(R.string.settings_summary_networks, allowed.joinToString(", "))
}

@Composable
internal fun storageSummary(storage: DownloadStorageState?, effective: String?): String {
    storage ?: return stringResource(R.string.storage_loading)
    val path = effective ?: storage.selected ?: return stringResource(R.string.storage_no_roots)
    return stringResource(storageLabel(path, storage.roots))
}

@Composable
internal fun trackerSummary(state: ManagedTrackerState?): String =
    stringResource(if (state?.automatic != false) R.string.settings_summary_trackers_on else R.string.settings_summary_trackers_off)
