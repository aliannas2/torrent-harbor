// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import org.qbittorrent.android.R
import org.qbittorrent.android.api.endpoints.SearchApi
import org.qbittorrent.android.data.Incoming
import org.qbittorrent.android.ui.search.SearchScreen
import org.qbittorrent.android.ui.plugins.PluginsScreen
import kotlinx.coroutines.flow.MutableStateFlow
import org.qbittorrent.android.data.AddTorrentRepository
import org.qbittorrent.android.data.AppEventLog
import org.qbittorrent.android.data.AppEventSink
import org.qbittorrent.android.data.NetworkSettings
import org.qbittorrent.android.data.ManagedTrackerSettings
import org.qbittorrent.android.data.DownloadStorage
import org.qbittorrent.android.data.TransferBackend
import org.qbittorrent.android.data.awaitAnyTorrent
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.ui.add.AddTorrentScreen
import org.qbittorrent.android.ui.add.AddTorrentViewModel
import org.qbittorrent.android.ui.add.Submission
import org.qbittorrent.android.ui.common.EngineGate
import org.qbittorrent.android.ui.details.TorrentDetailsRoute
import org.qbittorrent.android.ui.details.TorrentDetailsViewModel
import org.qbittorrent.android.ui.engine.EngineScreen
import org.qbittorrent.android.ui.log.LogRoute
import org.qbittorrent.android.ui.log.LogViewModel
import org.qbittorrent.android.ui.log.logBinding
import org.qbittorrent.android.ui.settings.SettingsScreen
import org.qbittorrent.android.ui.settings.SettingsViewModel
import org.qbittorrent.android.ui.settings.settingsBinding
import org.qbittorrent.android.ui.transfers.TransferListRoute
import org.qbittorrent.android.ui.transfers.TransferListViewModel

/** One shared sync snapshot per engine session, so list, details and post-add agree on incarnations. */
private class SessionBackend(val backend: TransferBackend) : ViewModel()

/**
 * [fixture] exists only in the fakeEngine flavor. It opens the transfer list with labelled
 * fixture data while the engine itself stays FAILED; it never makes the engine look RUNNING.
 */
@Composable
fun QbtNavHost(state: EngineState, start: () -> Unit = {}, stop: () -> Unit = {},
               fixture: TransferBackend? = null, live: (Int) -> TransferBackend = { error("no live backend") },
               add: AddTorrentViewModel? = null, liveAdd: (Int) -> AddTorrentRepository = { error("no live backend") },
               savePaths: List<String> = emptyList(), appEvents: AppEventLog? = null,
               logSecrets: suspend () -> List<String> = { emptyList() },
               networkSettings: NetworkSettings? = null, downloadStorage: DownloadStorage? = null,
               liveSearch: ((Int) -> SearchApi)? = null, managedTrackerSettings: ManagedTrackerSettings? = null) {
    val nav = rememberNavController()
    val running = state is EngineState.Running
    val runningState = state as? EngineState.Running
    val port = runningState?.port
    val storage = downloadStorage?.states?.collectAsStateWithLifecycle(initialValue = null)?.value
    val currentRoots = if (downloadStorage == null) savePaths else storage?.roots.orEmpty().map { it.path }
    val effectiveRoot = if (downloadStorage == null) savePaths.firstOrNull()
        else runningState?.downloadPath ?: storage?.selected
    LaunchedEffect(add, currentRoots, effectiveRoot) {
        if (downloadStorage != null) add?.updateSavePaths(currentRoots, effectiveRoot)
    }
    // One engine incarnation; a restart on the same port is still a new session.
    val session = (state as? EngineState.Running)?.let { "${it.port}-${it.startedAtMillis}" }
    // Activity-scoped: a new engine session gets a fresh client and in-memory snapshot.
    val owner = checkNotNull(LocalViewModelStoreOwner.current)
    val liveBackend = port?.let { p ->
        viewModel<SessionBackend>(owner, key = "backend-$session", factory = viewModelFactory { initializer { SessionBackend(live(p)) } }).backend
    }
    val backend = liveBackend ?: fixture
    val openDetails: (String) -> Unit = { hash -> nav.navigate("torrent/$hash") { launchSingleTop = true } }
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
    val openSettings: () -> Unit = { nav.navigate("settings") { launchSingleTop = true } }
    val openEngine: () -> Unit = { nav.navigate("engine-status") { launchSingleTop = true } }
    val openLog: () -> Unit = { nav.navigate("log") { launchSingleTop = true } }
    val events = appEvents?.let { it as AppEventSink } ?: AppEventSink.None
    NavHost(nav, startDestination = startDestination) {
        composable("engine") {
            EngineScreen(state, start, stop, openFixture = fixture?.let { { nav.navigate("transfers") } }, openLog = openLog,
                openSettings = openSettings.takeIf { networkSettings != null })
        }
        composable("engine-status") {
            EngineScreen(state, start, stop, openLog = openLog, openSettings = openSettings, close = { nav.popBackStack() })
        }
        composable("search") {
            EngineGate(state) {
                val api = remember(session) { port?.let { liveSearch?.invoke(it) } }
                if (api != null && add != null) SearchScreen(api, { nav.popBackStack() },
                    { nav.navigate("plugins") { launchSingleTop = true } }) { url ->
                    add.receive(Incoming.Text(url), external = false)
                }
            }
        }
        composable("plugins") {
            EngineGate(state) {
                val api = remember(session) { port?.let { liveSearch?.invoke(it) } }
                if (api != null) PluginsScreen(api) { nav.popBackStack() }
            }
        }
        composable("add") {
            if (add == null) EngineGate(state) {} else {
                // A new engine session (port) discards the preview; the pending input itself is kept.
                LaunchedEffect(port) { add.bind(port?.let(liveAdd)) }
                val addState by add.state.collectAsStateWithLifecycle()
                val added = (addState.submission as? Submission.Added)?.takeIf { !it.fixture && it.ids.isNotEmpty() }
                val sync = liveBackend?.sync
                val lifecycle = LocalLifecycleOwner.current.lifecycle
                // Open Details only once a returned torrent ID is a row in this session's snapshot, polling while visible.
                if (added != null && sync != null) LaunchedEffect(added, sync) {
                    lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                        val hash = sync.awaitAnyTorrent(added.ids) ?: return@repeatOnLifecycle
                        add.finish()
                        nav.navigate("transfers") { popUpTo("add") { inclusive = true }; launchSingleTop = true }
                        openDetails(hash)
                    }
                }
                AddTorrentScreen(add, state, start, stop, close = { nav.popBackStack() },
                    showTransfers = { nav.navigate("transfers") { popUpTo("add") { inclusive = true }; launchSingleTop = true } })
            }
        }
        composable("transfers") {
            when {
                liveBackend != null -> {
                    val viewModel: TransferListViewModel = viewModel(key = "transfers-$session",
                        factory = viewModelFactory { initializer { TransferListViewModel(liveBackend.sync, liveBackend.torrents) } })
                    EngineGate(state) {
                        TransferListRoute(viewModel, openAdd = openAdd, openDetails = openDetails,
                            openSettings = openSettings, openLog = openLog, stopEngine = stop, networkPolicy = runningState?.networkPolicy, openEngine = openEngine,
                            openSearch = liveSearch?.let { { nav.navigate("search") { launchSingleTop = true } } })
                    }
                }
                fixture != null -> {
                    val viewModel: TransferListViewModel = viewModel(key = "transfers-fixture",
                        factory = viewModelFactory { initializer { TransferListViewModel(fixture.sync, fixture.torrents) } })
                    TransferListRoute(viewModel, openAdd = openAdd, openDetails = openDetails, openSettings = openSettings, openLog = openLog)
                }
                else -> EngineScreen(state, start, stop, openLog = openLog,
                    openSettings = openSettings.takeIf { networkSettings != null })
            }
        }
        composable("torrent/{hash}", listOf(navArgument("hash") { type = NavType.StringType })) { entry ->
            val hash = entry.arguments?.getString("hash").orEmpty()
            if (backend == null) EngineGate(state) {} else {
                val viewModel: TorrentDetailsViewModel = viewModel(key = "details-${session ?: "fixture"}-$hash",
                    factory = viewModelFactory { initializer {
                        TorrentDetailsViewModel(createSavedStateHandle(), hash, backend.sync, backend.torrents, backend.details, currentRoots)
                    } })
                LaunchedEffect(currentRoots) { viewModel.updateSavePaths(currentRoots) }
                val close: () -> Unit = { nav.popBackStack() }
                // Live details stay behind the engine gate; the fakeEngine fixture never claims RUNNING.
                if (liveBackend != null) EngineGate(state) { TorrentDetailsRoute(viewModel, close) } else TorrentDetailsRoute(viewModel, close)
            }
        }
        composable("settings") {
            // Entry-scoped: every visit reads app/preferences again; nothing outlives the destination.
            val viewModel: SettingsViewModel = viewModel(factory = viewModelFactory { initializer { SettingsViewModel(events) } })
            // Fixed on open: a live visit never falls back to fixture data when the engine stops.
            val liveVisit = rememberSaveable { fixture == null || liveBackend != null }
            val target = settingsBinding(liveVisit, session, liveBackend?.settings, fixture?.settings)
            // STOP binds null, discarding in-flight work; the next RUNNING session reads fresh values.
            LaunchedEffect(target) { viewModel.bind(target?.session, target?.repository) }
            val close: () -> Unit = { nav.popBackStack() }
            if (liveVisit && networkSettings == null) EngineGate(state) { SettingsScreen(viewModel, close) }
            else SettingsScreen(viewModel, close, networkSettings = networkSettings,
                storage = storage, effectiveDownloadPath = runningState?.downloadPath,
                selectDownloadRoot = downloadStorage?.let { { path -> it.select(path) } },
                managedTrackers = managedTrackerSettings, engineRunning = running)
        }
        composable("log") {
            // Entry-scoped; the app-event history itself is process-wide.
            val viewModel: LogViewModel = viewModel(factory = viewModelFactory {
                initializer { LogViewModel(appEvents?.events ?: MutableStateFlow(emptyList())) }
            })
            val liveVisit = rememberSaveable { fixture == null || liveBackend != null }
            val target = logBinding(liveVisit, session, liveBackend?.log, fixture?.log)
            // Not gated: app events stay readable while stopped. STOP binds null and drops engine rows; a
            // new session, even on the same port, starts again from last_known_id = -1.
            LaunchedEffect(target) { viewModel.bind(target?.session, target?.repository) }
            LogRoute(viewModel, logSecrets, close = { nav.popBackStack() })
        }
        listOf("advanced", "export/{hash}").forEach { route ->
            composable(route) { EngineGate(state) { Text(stringResource(R.string.placeholder)) } }
        }
    }
}
