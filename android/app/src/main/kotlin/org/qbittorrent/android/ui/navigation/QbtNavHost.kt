// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.*
import org.qbittorrent.android.R
import org.qbittorrent.android.data.AddTorrentRepository
import org.qbittorrent.android.data.TransferBackend
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.ui.add.AddTorrentScreen
import org.qbittorrent.android.ui.add.AddTorrentViewModel
import org.qbittorrent.android.ui.common.EngineGate
import org.qbittorrent.android.ui.engine.EngineScreen
import org.qbittorrent.android.ui.transfers.TransferListRoute
import org.qbittorrent.android.ui.transfers.TransferListViewModel

/**
 * [fixture] exists only in the fakeEngine flavor. It opens the transfer list with labelled
 * fixture data while the engine itself stays FAILED; it never makes the engine look RUNNING.
 */
@Composable
fun QbtNavHost(state: EngineState, start: () -> Unit = {}, stop: () -> Unit = {},
               fixture: TransferBackend? = null, live: (Int) -> TransferBackend = { error("no live backend") },
               add: AddTorrentViewModel? = null, liveAdd: (Int) -> AddTorrentRepository = { error("no live backend") }) {
    val nav = rememberNavController()
    val running = state is EngineState.Running
    // Fixed for the host's lifetime: a changing start destination would reset the back stack and drop the add screen.
    val startDestination = remember { if (running) "transfers" else "engine" }
    LaunchedEffect(running) {
        if (running && nav.currentDestination?.route == "engine")
            nav.navigate("transfers") { popUpTo("engine") { inclusive = true } }
    }
    if (add != null) {
        val requests by add.openRequests.collectAsStateWithLifecycle()
        var handled by rememberSaveable { mutableIntStateOf(0) }
        LaunchedEffect(requests) {
            if (requests > handled) { handled = requests; nav.navigate("add") { launchSingleTop = true } }
        }
    }
    val openAdd: (() -> Unit)? = add?.let { { nav.navigate("add") { launchSingleTop = true } } }
    NavHost(nav, startDestination = startDestination) {
        composable("engine") {
            EngineScreen(state, start, stop, openFixture = fixture?.let { { nav.navigate("transfers") } })
        }
        composable("add") {
            if (add == null) EngineGate(state) {} else {
                val port = (state as? EngineState.Running)?.port
                // A new engine session (port) discards the preview; the pending input itself is kept.
                LaunchedEffect(port) { add.bind(port?.let(liveAdd)) }
                AddTorrentScreen(add, state, start, stop, close = { nav.popBackStack() },
                    showTransfers = { nav.navigate("transfers") { popUpTo("add") { inclusive = true }; launchSingleTop = true } })
            }
        }
        composable("transfers") {
            val running = state as? EngineState.Running
            when {
                running != null -> {
                    // A new engine session (port) gets a fresh client and in-memory snapshot.
                    val viewModel: TransferListViewModel = viewModel(key = "transfers-${running.port}",
                        factory = viewModelFactory { initializer {
                            live(running.port).let { TransferListViewModel(it.sync, it.torrents) }
                        } })
                    EngineGate(state) { TransferListRoute(viewModel, openAdd = openAdd) }
                }
                fixture != null -> {
                    val viewModel: TransferListViewModel = viewModel(key = "transfers-fixture",
                        factory = viewModelFactory { initializer { TransferListViewModel(fixture.sync, fixture.torrents) } })
                    TransferListRoute(viewModel, openAdd = openAdd)
                }
                else -> EngineGate(state) {}
            }
        }
        listOf("torrent/{hash}", "settings", "advanced", "export/{hash}", "log").forEach { route ->
            composable(route) { EngineGate(state) { Text(stringResource(R.string.placeholder)) } }
        }
    }
}
