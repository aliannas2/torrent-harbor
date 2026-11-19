// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import androidx.navigation.compose.*
import org.qbittorrent.android.R
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.ui.common.EngineGate
import org.qbittorrent.android.ui.engine.EngineScreen

@Composable
fun QbtNavHost(state: EngineState, start: () -> Unit = {}, stop: () -> Unit = {}) {
    val nav = rememberNavController()
    NavHost(nav, startDestination = if (state is EngineState.Running) "transfers" else "engine") {
        composable("engine") { EngineScreen(state, start, stop) }
        listOf("transfers", "add?source={source}", "torrent/{hash}", "settings", "advanced", "export/{hash}", "log").forEach { route ->
            composable(route) { EngineGate(state) { Text(stringResource(R.string.placeholder)) } }
        }
    }
}
