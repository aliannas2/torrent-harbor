// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.export

import android.os.Bundle
import android.util.Log
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.qbittorrent.android.R

/**
 * Temporary F1a test hook until the F1b export screen exists. Debug builds only; callers need
 * DUMP (the adb shell). Unpolished on purpose:
 *
 *   adb shell am start -n <app id>/org.qbittorrent.android.data.export.ExportDebugActivity \
 *       --es hash <torrent id> [--ez reuse true] [--es policy KEEP_BOTH|SKIP|REPLACE] [--ez cancel true]
 *
 * Without `reuse` (or without a persisted last destination) it opens the system tree picker.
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

    companion object { const val TAG = "TH-export" }
}
