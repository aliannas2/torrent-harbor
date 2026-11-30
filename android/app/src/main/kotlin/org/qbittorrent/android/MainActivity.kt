// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.qbittorrent.android.data.incomingFromIntent
import org.qbittorrent.android.data.stageContentUri
import org.qbittorrent.android.ui.add.AddTorrentViewModel
import org.qbittorrent.android.ui.navigation.QbtNavHost
import org.qbittorrent.android.ui.theme.QbtTheme
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.engine.FailureReason

class MainActivity : ComponentActivity() {
    private val controller get() = (application as QbtApplication).engineController
    private var startOnLaunch = false
    private val addViewModel: AddTorrentViewModel by viewModels {
        viewModelFactory { initializer {
            val app = application as QbtApplication
            AddTorrentViewModel(createSavedStateHandle(), app.torrentStaging,
                { uri -> stageContentUri(app.contentResolver, app.torrentStaging, uri) }, emptyList(), app.appEvents)
        } }
    }

    /** Add intents only open the confirmation screen; they never add, and never auto-start the engine. */
    private fun handleAddIntent(intent: Intent?): Boolean {
        intent ?: return false
        val incoming = incomingFromIntent(intent.action, intent.dataString, intent.getStringExtra(Intent.EXTRA_TEXT),
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.toString()) ?: return false
        addViewModel.receive(incoming, external = true)
        event("add_intent", incoming::class.simpleName.orEmpty().lowercase())
        return true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAddIntent(intent)
    }
    private fun event(name: String, result: String) {
        val state = controller.state.value
        val stateName = when (state) {
            is EngineState.Failed -> "FAILED"
            is EngineState.Stopped -> "STOPPED"
            EngineState.Starting -> "STARTING"
            EngineState.Stopping -> "STOPPING"
            is EngineState.Running -> "RUNNING"
        }
        Log.i("QbtTooling", JSONObject().put("schema_version", 1).put("event", name)
            .put("result", result).put("engine_state", stateName)
            .put("reason", if (state is EngineState.Failed && state.reason == FailureReason.ENGINE_NOT_PACKAGED)
                "engine not packaged" else if (state is EngineState.Failed) state.reason.name else "NONE").toString())
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        event("activity_created", if (savedInstanceState == null) "cold_start" else "recreated")
        val addIntent = savedInstanceState == null && handleAddIntent(intent)
        startOnLaunch = savedInstanceState == null && !addIntent
        val app = application as QbtApplication
        // Abandoned staged copies older than a day; the input saved state still references is kept.
        lifecycleScope.launch(Dispatchers.IO) { app.torrentStaging.prune(STAGING_MAX_AGE_MILLIS, keep = addViewModel.pendingStagedId) }
        setContent {
            QbtTheme {
                var passed by rememberSaveable { mutableStateOf<Boolean?>(null) }
                var checking by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()
                Scaffold { padding ->
                    Column(Modifier.fillMaxSize().padding(padding).padding(16.dp),
                           verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        val engineState by controller.state.collectAsStateWithLifecycle()
                        LaunchedEffect(engineState) { event("engine_state", "observed"); app.engineEvents.observe(engineState) }
                        // Bounded so the transfer list scrolls inside the remaining height.
                        Box(Modifier.weight(1f, fill = false)) {
                            QbtNavHost(engineState, controller::start, controller::stop, app.fixtureTransfers, app::liveTransfers,
                                addViewModel, app::liveAdd, appEvents = app.appEvents, logSecrets = app::logSecrets,
                                networkSettings = app.networkSettings, downloadStorage = app.downloadStorage,
                                liveSearch = app::liveSearch, managedTrackerSettings = app.managedTrackerSettings)
                        }
                        Text(stringResource(R.string.check_help))
                        Button(enabled = !checking, onClick = {
                            checking = true
                            scope.launch {
                                passed = withContext(Dispatchers.IO) {
                                    var probe: java.io.File? = null
                                    try {
                                        probe = java.io.File.createTempFile("qbt-check-", ".tmp", cacheDir)
                                        probe.writeText("private cache check")
                                        probe.readText() == "private cache check"
                                    } catch (_: java.io.IOException) { false }
                                    finally { if (probe != null && !probe.delete()) event("storage_cleanup", "failed") }
                                }
                                event("self_check", if (passed == true) "passed" else "failed")
                                checking = false
                            }
                        }) { Text(stringResource(R.string.self_check)) }
                        passed?.let { Text(stringResource(if (it) R.string.check_passed else R.string.check_failed)) }
                    }
                }
            }
        }
    }
    override fun onResume() { super.onResume(); event("activity_resumed", "ready") }
    override fun onStart() {
        super.onStart()
        // The application controller keeps this non-auto-creating binding so it can receive
        // a terminal state even when the activity is rotating or in the background.
        controller.connect()
        if (startOnLaunch) { startOnLaunch = false; controller.start() }
    }

    private companion object { const val STAGING_MAX_AGE_MILLIS = 24L * 60 * 60 * 1000 }
}
