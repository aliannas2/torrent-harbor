// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.*
import org.qbittorrent.android.R
import org.qbittorrent.android.data.TransferBackend
import org.qbittorrent.android.engine.EngineState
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
               fixture: TransferBackend? = null, live: (Int) -> TransferBackend = { error("no live backend") }) {
    val nav = rememberNavController()
    NavHost(nav, startDestination = if (state is EngineState.Running) "transfers" else "engine") {
        composable("engine") {
            EngineScreen(state, start, stop, openFixture = fixture?.let { { nav.navigate("transfers") } })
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
                    EngineGate(state) { TransferListRoute(viewModel) }
                }
                fixture != null -> {
                    val viewModel: TransferListViewModel = viewModel(key = "transfers-fixture",
                        factory = viewModelFactory { initializer { TransferListViewModel(fixture.sync, fixture.torrents) } })
                    TransferListRoute(viewModel)
                }
                else -> EngineGate(state) {}
            }
        }
        listOf("add?source={source}", "torrent/{hash}", "settings", "advanced", "export/{hash}", "log").forEach { route ->
            composable(route) { EngineGate(state) { Text(stringResource(R.string.placeholder)) } }
        }
    }
}
