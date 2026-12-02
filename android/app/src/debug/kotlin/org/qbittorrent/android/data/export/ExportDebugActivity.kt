// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.export

import android.os.Bundle
import android.util.Log
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.qbittorrent.android.QbtApplication
import org.qbittorrent.android.R
import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.api.endpoints.TorrentsApi
import org.qbittorrent.android.engine.Credentials
import org.qbittorrent.android.engine.EngineFailure
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.ui.components.EngineStoppedState
import org.qbittorrent.android.ui.export.ExportRoute
import org.qbittorrent.android.ui.theme.HarborTheme

/**
 * Export test hook. Debug builds only; callers need DUMP (the adb shell).
 *
 *   adb shell am start -n <app id>/org.qbittorrent.android.data.export.ExportDebugActivity \
 *       --es hash <torrent id> [--ez screen true] [--ez reuse true] [--es policy KEEP_BOTH|SKIP|REPLACE] [--ez cancel true]
 *
 * `screen` hosts the real F1b export screen ([ExportRoute]) for a hash until the Details menu
 * offers "Export files…". Otherwise the headless F1a mode starts a job directly: without `reuse`
 * (or without a persisted last destination) it opens the system tree picker.
 * State changes are logged under [TAG] with counts and fixed codes only.
 */
class ExportDebugActivity : ComponentActivity() {
    private val repository by lazy { ExportRepository(this) }
    private lateinit var hash: String
    private lateinit var policy: ConflictPolicy
    private val pickTree = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree == null) { Log.i(TAG, "picker cancelled"); finish(); return@registerForActivityResult }
        repository.rememberDestination(tree)
        repository.start(hash, tree, policy)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hash = intent.getStringExtra("hash").orEmpty()
        policy = ConflictPolicy.entries.firstOrNull { it.name == intent.getStringExtra("policy") } ?: ConflictPolicy.KEEP_BOTH
        if (intent.getBooleanExtra("screen", false)) { showScreen(); return }
        val text = TextView(this).apply { setPadding(48, 48, 48, 48) }
        setContentView(text)
        if (intent.getBooleanExtra("cancel", false)) {
            repository.cancel(hash)
            Log.i(TAG, "cancel requested")
        } else if (savedInstanceState == null) {
            val last = repository.lastDestination()
            if (intent.getBooleanExtra("reuse", false) && last != null) repository.start(hash, last, policy)
            else pickTree.launch(null)
        }
        lifecycleScope.launch {
            repository.state(hash).collect { state ->
                Log.i(TAG, "state=$state")
                text.text = getString(R.string.export_debug_state, state.toString())
            }
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun showScreen() {
        enableEdgeToEdge()
        val app = application as QbtApplication
        app.engineController.connect()
        val credentials = Credentials(app)
        setContent {
            HarborTheme {
                val engine by app.engineController.state.collectAsStateWithLifecycle()
                Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                    when (val running = engine) {
                        is EngineState.Running -> {
                            val catalog = remember(running) {
                                ApiExportCatalog(TorrentsApi(QbtApiClient(running.port) {
                                    try { credentials.read() } catch (_: EngineFailure) { null }
                                }))
                            }
                            ExportRoute(hash, catalog, "debug-${running.port}-${running.startedAtMillis}-$hash", ::finish)
                        }
                        else -> EngineStoppedState(running)
                    }
                }
            }
        }
        lifecycleScope.launch { repository.state(hash).collect { Log.i(TAG, "state=$it") } }
    }

    companion object { const val TAG = "TH-export" }
}
