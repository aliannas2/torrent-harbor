// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.plugins

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.qbittorrent.android.R
import org.qbittorrent.android.api.endpoints.SearchApi
import org.qbittorrent.android.api.endpoints.SearchPlugin
import org.qbittorrent.android.ui.components.Banner
import org.qbittorrent.android.ui.components.EmptyState
import org.qbittorrent.android.ui.components.HarborScaffold
import org.qbittorrent.android.ui.components.HarborTopBar
import org.qbittorrent.android.ui.components.LoadingState
import org.qbittorrent.android.ui.components.PreferenceRow
import org.qbittorrent.android.ui.components.SectionHeader
import org.qbittorrent.android.ui.components.popupResourceIds
import org.qbittorrent.android.ui.theme.Spacing

object PluginsTags {
    const val SCREEN = "plugins"
    const val IMPORT = "plugins.import"
    const val BUSY = "plugins.busy"
    const val ERROR = "plugins.error"
    const val EMPTY = "plugins.empty"
    const val INSTALL_DEBIAN = "plugins.install.debian"
    const val CONFIRM_INSTALL = "plugins.confirm_install"
    const val CONFIRM_REMOVE = "plugins.confirm_remove"
    const val DIALOG_CANCEL = "plugins.dialog_cancel"
    fun enable(name: String) = "plugins.enable.$name"
    fun remove(name: String) = "plugins.remove.$name"
}

/** Holds the engine's provider list and every change to it; each change re-reads the list from the engine. */
@Composable
internal fun PluginsScreen(api: SearchApi, back: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val installer = remember(context) { PluginInstaller(context) }
    val scope = rememberCoroutineScope()
    var installed by remember(api) { mutableStateOf<List<SearchPlugin>?>(null) }
    var busy by remember(api) { mutableStateOf(true) }
    var failure by remember(api) { mutableStateOf(false) }
    var pending by remember(api) { mutableStateOf<PluginSource?>(null) }
    var removing by remember(api) { mutableStateOf<SearchPlugin?>(null) }

    suspend fun action(update: suspend () -> Boolean) {
        busy = true
        try {
            failure = !update()
            installed = api.plugins().sortedBy { it.fullName.lowercase() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failure = true
        } finally {
            busy = false
        }
    }

    LaunchedEffect(api) { action { true } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { action { pending = installer.inspect(uri); true } }
    }

    PluginsPage(installed, busy, failure, back, modifier,
        import = { picker.launch(arrayOf("*/*")) },
        retry = { scope.launch { action { true } } },
        toggle = { plugin ->
            scope.launch { action {
                api.setEnabled(plugin.name, !plugin.enabled)
                api.plugins().any { it.name == plugin.name && it.enabled != plugin.enabled }
            } }
        },
        remove = { removing = it },
        installDebian = { pending = PluginSource.Debian })

    pending?.let { source ->
        InstallPluginDialog(source, dismiss = { pending = null }, confirm = {
            pending = null
            scope.launch { action { installer.install(api, source) } }
        })
    }
    removing?.let { plugin ->
        RemovePluginDialog(plugin, dismiss = { removing = null }, confirm = {
            removing = null
            scope.launch { action {
                api.remove(plugin.name)
                api.plugins().none { it.name == plugin.name }
            } }
        })
    }
}

/** Stateless page: Import in the top bar, a switch and remove button per provider, and the reviewed catalog. */
@Composable
internal fun PluginsPage(installed: List<SearchPlugin>?, busy: Boolean, failure: Boolean, back: () -> Unit,
                         modifier: Modifier = Modifier, import: () -> Unit = {}, retry: () -> Unit = {},
                         toggle: (SearchPlugin) -> Unit = {}, remove: (SearchPlugin) -> Unit = {}, installDebian: () -> Unit = {}) {
    HarborScaffold(modifier = modifier, topBar = {
        HarborTopBar(stringResource(R.string.plugins_title), onBack = back, actions = {
            IconButton(onClick = import, enabled = !busy && installed != null, modifier = Modifier.testTag(PluginsTags.IMPORT)) {
                Icon(Icons.Outlined.FileOpen, contentDescription = stringResource(R.string.plugins_import))
            }
        })
    }) { padding -> PluginsList(installed, busy, failure, padding, retry, toggle, remove, installDebian) }
}

@Composable
private fun PluginsList(installed: List<SearchPlugin>?, busy: Boolean, failure: Boolean, padding: PaddingValues,
                        retry: () -> Unit, toggle: (SearchPlugin) -> Unit, remove: (SearchPlugin) -> Unit,
                        installDebian: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).testTag(PluginsTags.SCREEN),
        contentPadding = PaddingValues(bottom = Spacing.l)) {
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth().testTag(PluginsTags.BUSY)) }
        if (failure) item {
            Banner(stringResource(R.string.plugins_failed), MaterialTheme.colorScheme.errorContainer,
                stringResource(R.string.retry), retry, Modifier.padding(Spacing.l).testTag(PluginsTags.ERROR))
        }
        if (installed == null) {
            if (busy) item { LoadingState(stringResource(R.string.plugins_loading)) }
            return@LazyColumn
        }
        item { SectionHeader(stringResource(R.string.plugins_installed)) }
        if (installed.isEmpty()) item {
            EmptyState(Icons.Outlined.Extension, stringResource(R.string.plugins_empty_title), Modifier.testTag(PluginsTags.EMPTY),
                body = stringResource(R.string.plugins_empty_body))
        }
        items(installed, key = { it.name }) { plugin -> PluginRow(plugin, busy, toggle, remove) }
        if (installed.none { it.name == PluginSource.Debian.id }) {
            item { SectionHeader(stringResource(R.string.plugins_catalog)) }
            item {
                PreferenceRow(PluginSource.Debian.name, summary = "${PluginSource.Debian.website}\n" +
                    stringResource(R.string.plugins_debian_description)) {
                    TextButton(onClick = installDebian, enabled = !busy, modifier = Modifier.testTag(PluginsTags.INSTALL_DEBIAN)) {
                        Text(stringResource(R.string.plugins_install))
                    }
                }
            }
        }
    }
}

@Composable
private fun PluginRow(plugin: SearchPlugin, busy: Boolean, toggle: (SearchPlugin) -> Unit, remove: (SearchPlugin) -> Unit) {
    val source = listOfNotNull(plugin.url.takeIf { it.isNotBlank() },
        plugin.version.takeIf { it.isNotBlank() }?.let { stringResource(R.string.plugins_version, it) }).joinToString(" · ")
    PreferenceRow(plugin.fullName, Modifier.toggleable(plugin.enabled, enabled = !busy, role = Role.Switch) { toggle(plugin) }
        .testTag(PluginsTags.enable(plugin.name)), summary = source.ifEmpty { null }) {
        IconButton(onClick = { remove(plugin) }, enabled = !busy, modifier = Modifier.testTag(PluginsTags.remove(plugin.name))) {
            Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.plugins_remove_named, plugin.fullName))
        }
        Switch(checked = plugin.enabled, onCheckedChange = null, enabled = !busy)
    }
}

@Composable
internal fun InstallPluginDialog(source: PluginSource, confirm: () -> Unit, dismiss: () -> Unit) {
    val isLocal = source is PluginSource.Import
    AlertDialog(onDismissRequest = dismiss, modifier = Modifier.popupResourceIds(),
        title = { Text(stringResource(R.string.plugins_confirm_install, source.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Text(if (isLocal) stringResource(R.string.plugins_local_source) else PluginSource.Debian.website)
                Text(stringResource(if (isLocal) R.string.plugins_unreviewed else R.string.plugins_reviewed),
                    color = if (isLocal) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.plugins_same_uid))
            }
        },
        confirmButton = {
            Button(onClick = confirm, Modifier.testTag(PluginsTags.CONFIRM_INSTALL)) { Text(stringResource(R.string.plugins_install)) }
        },
        dismissButton = {
            TextButton(onClick = dismiss, Modifier.testTag(PluginsTags.DIALOG_CANCEL)) { Text(stringResource(R.string.add_cancel)) }
        })
}

@Composable
internal fun RemovePluginDialog(plugin: SearchPlugin, confirm: () -> Unit, dismiss: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, modifier = Modifier.popupResourceIds(),
        title = { Text(stringResource(R.string.plugins_confirm_remove, plugin.fullName)) },
        confirmButton = {
            Button(onClick = confirm, Modifier.testTag(PluginsTags.CONFIRM_REMOVE),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError)) { Text(stringResource(R.string.plugins_remove)) }
        },
        dismissButton = {
            TextButton(onClick = dismiss, Modifier.testTag(PluginsTags.DIALOG_CANCEL)) { Text(stringResource(R.string.add_cancel)) }
        })
}
