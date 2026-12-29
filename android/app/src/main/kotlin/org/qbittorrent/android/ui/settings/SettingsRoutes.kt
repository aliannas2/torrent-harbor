// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.os.StatFs
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.qbittorrent.android.R
import org.qbittorrent.android.data.DownloadStorageState
import org.qbittorrent.android.data.ManagedTrackerSettings
import org.qbittorrent.android.data.ManagedTrackerState
import org.qbittorrent.android.data.NetworkChoices
import org.qbittorrent.android.data.NetworkSettings
import org.qbittorrent.android.engine.EngineState

/** Storage with selection IO and free-space lookup; [select] persists the chosen root. */
@Composable
fun StorageSettingsRoute(storage: DownloadStorageState?, effective: String?, select: suspend (String) -> Unit,
                         selectPublicDownloads: suspend () -> Unit,
                         modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var accessSettingsUnavailable by remember { mutableStateOf(false) }
    var accessNotGranted by remember { mutableStateOf(false) }
    suspend fun applyPublicDownloads() {
        saving = true
        try {
            selectPublicDownloads()
            failed = false
            accessNotGranted = false
        } catch (_: IOException) {
            failed = true
        } finally {
            saving = false
        }
    }
    val accessSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        scope.launch {
            if (Environment.isExternalStorageManager()) applyPublicDownloads()
            else accessNotGranted = true
        }
    }
    val usePublicDownloads: () -> Unit = {
        accessSettingsUnavailable = false
        accessNotGranted = false
        if (Environment.isExternalStorageManager()) {
            scope.launch { applyPublicDownloads() }
        } else {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.fromParts("package", context.packageName, null))
            if (intent.resolveActivity(context.packageManager) == null) accessSettingsUnavailable = true
            else accessSettings.launch(intent)
        }
        Unit
    }
    val root = storage?.roots?.firstOrNull { it.path == (effective ?: storage.selected) }
    val freeBytes by produceState<Long?>(null, root) {
        value = root?.let {
            withContext(Dispatchers.IO) { try { StatFs(it.path).availableBytes } catch (_: IllegalArgumentException) { null } }
        }
    }
    StorageSettingsPage(storage, effective, freeBytes, saving, failed, modifier = modifier,
        usePublicDownloads = usePublicDownloads,
        accessSettingsUnavailable = accessSettingsUnavailable,
        accessNotGranted = accessNotGranted, select = { path ->
        saving = true
        scope.launch {
            try {
                select(path)
                failed = false
            } catch (_: IOException) {
                failed = true
            } finally {
                saving = false
            }
        }
    })
}

/** Networks over the app-owned policy store; each switch writes at once. */
@Composable
fun NetworkSettingsRoute(store: NetworkSettings, modifier: Modifier = Modifier) {
    val choices by store.choices.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    NetworkSettingsPage(choices, failed, modifier = modifier, update = { change: (NetworkChoices) -> NetworkChoices ->
        scope.launch {
            failed = try {
                store.update(change)
                false
            } catch (_: IOException) {
                true
            }
        }
    })
}

/** Trackers over the managed-tracker store; Refresh queues a request the engine service handles. */
@Composable
fun TrackerSettingsRoute(store: ManagedTrackerSettings, engineRunning: Boolean, modifier: Modifier = Modifier) {
    val value by store.state.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    val last = value?.lastSuccess?.takeIf { it > 0 }?.let { DateFormat.getDateTimeInstance().format(Date(it)) }
    TrackerSettingsPage(value, last, failed, engineRunning, modifier = modifier, update = { change: (ManagedTrackerState) -> ManagedTrackerState ->
        scope.launch {
            failed = try {
                store.update(change)
                false
            } catch (_: IOException) {
                true
            }
        }
    })
}

@Composable
fun AboutSettingsRoute(engine: EngineState, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val version = remember(context) {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }
    AboutPage(stringResource(R.string.app_name), version, engine, modifier)
}
