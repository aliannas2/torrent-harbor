// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.qbittorrent.android.ui.navigation.QbtNavHost
import org.qbittorrent.android.ui.theme.QbtTheme
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.engine.FailureReason

class MainActivity : ComponentActivity() {
    private val controller get() = (application as QbtApplication).engineController
    private var startOnLaunch = false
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
        startOnLaunch = savedInstanceState == null
        enableEdgeToEdge()
        // External intents have filters only. Confirmation/import handling belongs to UI-4.
        event("activity_created", if (savedInstanceState == null) "cold_start" else "recreated")
        setContent {
            QbtTheme {
                var passed by rememberSaveable { mutableStateOf<Boolean?>(null) }
                var checking by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()
                Scaffold { padding ->
                    Column(Modifier.fillMaxSize().padding(padding).padding(16.dp),
                           verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        val engineState by controller.state.collectAsStateWithLifecycle()
                        LaunchedEffect(engineState) { event("engine_state", "observed") }
                        val app = application as QbtApplication
                        // Bounded so the transfer list scrolls inside the remaining height.
                        Box(Modifier.weight(1f, fill = false)) {
                            QbtNavHost(engineState, controller::start, controller::stop, app.fixtureTransfers, app::liveTransfers)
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
        controller.connect()
        if (startOnLaunch) { startOnLaunch = false; controller.start() }
    }
    override fun onStop() { controller.disconnect(); super.onStop() }
}
