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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.qbittorrent.android.ui.navigation.QbtNavHost
import org.qbittorrent.android.ui.theme.QbtTheme

class MainActivity : ComponentActivity() {
    private fun event(name: String, result: String) {
        Log.i("QbtTooling", JSONObject().put("schema_version", 1).put("event", name)
            .put("result", result).put("engine_state", "FAILED")
            .put("reason", "engine not packaged").toString())
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                        QbtNavHost((application as QbtApplication).engineState)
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
}
