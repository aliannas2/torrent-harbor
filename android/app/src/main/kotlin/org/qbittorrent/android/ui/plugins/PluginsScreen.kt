// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.plugins

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.qbittorrent.android.R
import org.qbittorrent.android.api.endpoints.SearchApi
import org.qbittorrent.android.api.endpoints.SearchPlugin

@Composable
internal fun PluginsScreen(api: SearchApi, close: () -> Unit) {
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

    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row {
                TextButton(onClick = close) { Text(stringResource(R.string.details_back)) }
                Text(stringResource(R.string.plugins_title), style = MaterialTheme.typography.headlineSmall)
            }
            OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !busy && installed != null) {
                Text(stringResource(R.string.plugins_import))
            }
        }
        if (failure) item {
            Text(stringResource(R.string.plugins_failed), color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { scope.launch { action { true } } }, enabled = !busy) {
                Text(stringResource(R.string.retry))
            }
        }
        if (installed != null) {
            item { Text(stringResource(R.string.plugins_installed), style = MaterialTheme.typography.titleMedium) }
            if (installed.orEmpty().isEmpty()) item { Text(stringResource(R.string.search_no_providers)) }
            items(installed.orEmpty(), key = { it.name }) { plugin ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(plugin.fullName, style = MaterialTheme.typography.titleMedium)
                        if (plugin.url.isNotBlank()) Text(plugin.url)
                        if (plugin.version.isNotBlank()) Text(stringResource(R.string.plugins_version, plugin.version))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                scope.launch { action {
                                    api.setEnabled(plugin.name, !plugin.enabled)
                                    api.plugins().any { it.name == plugin.name && it.enabled != plugin.enabled }
                                } }
                            }, enabled = !busy) {
                                Text(stringResource(if (plugin.enabled) R.string.plugins_disable else R.string.plugins_enable))
                            }
                            TextButton(onClick = { removing = plugin }, enabled = !busy) {
                                Text(stringResource(R.string.plugins_remove))
                            }
                        }
                    }
                }
            }
            if (installed.orEmpty().none { it.name == PluginSource.Debian.id }) {
                item {
                    Text(stringResource(R.string.plugins_catalog), style = MaterialTheme.typography.titleMedium)
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(PluginSource.Debian.name, style = MaterialTheme.typography.titleMedium)
                            Text(PluginSource.Debian.website)
                            Text(stringResource(R.string.plugins_debian_description))
                            Button(onClick = { pending = PluginSource.Debian }, enabled = !busy) {
                                Text(stringResource(R.string.plugins_install))
                            }
                        }
                    }
                }
            }
        }
    }

    pending?.let { source ->
        val isLocal = source is PluginSource.Import
        AlertDialog(onDismissRequest = { pending = null },
            title = { Text(stringResource(R.string.plugins_confirm_install, source.name)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (isLocal) stringResource(R.string.plugins_local_source) else PluginSource.Debian.website)
                    Text(stringResource(if (isLocal) R.string.plugins_unreviewed else R.string.plugins_reviewed))
                    Text(stringResource(R.string.plugins_same_uid))
                }
            },
            confirmButton = {
                Button(onClick = {
                    pending = null
                    scope.launch { action { installer.install(api, source) } }
                }) { Text(stringResource(R.string.plugins_install)) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(stringResource(R.string.add_cancel)) } })
    }
    removing?.let { plugin ->
        AlertDialog(onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.plugins_confirm_remove, plugin.fullName)) },
            confirmButton = {
                Button(onClick = {
                    removing = null
                    scope.launch { action {
                        api.remove(plugin.name)
                        api.plugins().none { it.name == plugin.name }
                    } }
                }) { Text(stringResource(R.string.plugins_remove)) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(R.string.add_cancel)) } })
    }
}
