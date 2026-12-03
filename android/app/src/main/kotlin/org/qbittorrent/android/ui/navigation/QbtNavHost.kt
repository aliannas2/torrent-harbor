// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import org.qbittorrent.android.R
import org.qbittorrent.android.api.endpoints.SearchApi
import org.qbittorrent.android.data.AddTorrentRepository
import org.qbittorrent.android.data.AppEventLog
import org.qbittorrent.android.data.AppEventSink
import org.qbittorrent.android.data.DownloadStorage
import org.qbittorrent.android.data.SearchDownloadResolver
import org.qbittorrent.android.data.ManagedTrackerSettings
import org.qbittorrent.android.data.NetworkSettings
import org.qbittorrent.android.data.TransferBackend
import org.qbittorrent.android.data.awaitAnyTorrent
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.ui.add.AddTorrentScreen
import org.qbittorrent.android.ui.add.AddTorrentViewModel
import org.qbittorrent.android.ui.add.Submission
import org.qbittorrent.android.ui.common.EngineGate
import org.qbittorrent.android.ui.components.EngineStatusChip
import org.qbittorrent.android.ui.components.EngineStoppedState
import org.qbittorrent.android.ui.components.HarborScaffold
import org.qbittorrent.android.ui.components.HarborTopBar
import org.qbittorrent.android.ui.components.SwitchPreferenceRow
import org.qbittorrent.android.ui.components.Tags
import org.qbittorrent.android.ui.details.TorrentDetailsRoute
import org.qbittorrent.android.ui.details.TorrentDetailsViewModel
import org.qbittorrent.android.ui.engine.EngineScreen
import org.qbittorrent.android.ui.export.exportDestinations
import org.qbittorrent.android.ui.log.LogRoute
import org.qbittorrent.android.ui.log.LogViewModel
import org.qbittorrent.android.ui.log.logBinding
import org.qbittorrent.android.ui.plugins.PluginsScreen
import org.qbittorrent.android.ui.search.SearchRoute
import org.qbittorrent.android.ui.search.SearchTags
import org.qbittorrent.android.ui.settings.SettingsScreen
import org.qbittorrent.android.ui.settings.SettingsViewModel
import org.qbittorrent.android.ui.settings.settingsBinding
import org.qbittorrent.android.ui.theme.AppearanceSettings
import org.qbittorrent.android.ui.theme.Spacing
import org.qbittorrent.android.ui.theme.dynamicColorAvailable
import org.qbittorrent.android.ui.transfers.TransferListRoute
import org.qbittorrent.android.ui.transfers.TransferListViewModel

/** One shared sync snapshot per engine session, so list, details and post-add agree on incarnations. */
private class SessionBackend(val backend: TransferBackend) : ViewModel()

internal const val TRANSFERS = "transfers"
internal const val SEARCH = "search"
internal const val SETTINGS = "settings"

private data class TopLevel(val route: String, val label: Int, val selected: ImageVector, val icon: ImageVector, val tag: String)

private val TOP_LEVEL = listOf(
    TopLevel(TRANSFERS, R.string.nav_transfers, Icons.AutoMirrored.Filled.List, Icons.AutoMirrored.Outlined.List, Tags.NAV_TRANSFERS),
    TopLevel(SEARCH, R.string.nav_search, Icons.Filled.Search, Icons.Outlined.Search, Tags.NAV_SEARCH),
    TopLevel(SETTINGS, R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings, Tags.NAV_SETTINGS),
)

/**
 * App shell: Transfers, Search and Settings are top-level tabs with the engine chip; every other
 * destination is pushed above them with a back arrow and no navigation bar.
 *
 * [fixture] exists only in the fakeEngine flavor. It shows labelled fixture rows in Transfers
 * while the engine itself stays FAILED; it never makes the engine look RUNNING.
 * [selfCheck] backs Engine → Diagnostics; the activity records its `self_check` event.
 */
@Composable
fun QbtNavHost(state: EngineState, start: () -> Unit = {}, stop: () -> Unit = {},
               fixture: TransferBackend? = null, live: (Int) -> TransferBackend = { error("no live backend") },
               add: AddTorrentViewModel? = null, liveAdd: (Int) -> AddTorrentRepository = { error("no live backend") },
               savePaths: List<String> = emptyList(), appEvents: AppEventLog? = null,
               logSecrets: suspend () -> List<String> = { emptyList() },
               networkSettings: NetworkSettings? = null, downloadStorage: DownloadStorage? = null,
               liveSearch: ((Int) -> SearchApi)? = null, managedTrackerSettings: ManagedTrackerSettings? = null,
               selfCheck: (suspend () -> Boolean)? = null, appearance: AppearanceSettings? = null) {
    val nav = rememberNavController()
    val running = state is EngineState.Running
    val runningState = state as? EngineState.Running
    val port = runningState?.port
    val storage = downloadStorage?.states?.collectAsStateWithLifecycle(initialValue = null)?.value
    val currentRoots = if (downloadStorage == null) savePaths else storage?.roots.orEmpty().map { it.path }
    // Details labels its save path; without DownloadStorage (fixture) storageLocation infers the volume from the path.
    val detailsRoots = storage?.roots.orEmpty()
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
    if (add != null) {
        val requests by add.openRequests.collectAsStateWithLifecycle()
        var handled by rememberSaveable { mutableIntStateOf(0) }
        LaunchedEffect(requests) {
            if (requests <= handled) return@LaunchedEffect
            // The NavHost is composed inside the Scaffold's subcomposition, so on a cold intent its graph may
            // not be set yet when this effect starts; wait for the start destination before navigating.
            nav.currentBackStackEntryFlow.first()
            handled = requests
            nav.navigate("add") { launchSingleTop = true }
        }
    }
    val openAdd: (() -> Unit)? = add?.let { { nav.navigate("add") { launchSingleTop = true } } }
    val openEngine: () -> Unit = { nav.navigate("engine") { launchSingleTop = true } }
    val openLog: () -> Unit = { nav.navigate("log") { launchSingleTop = true } }
    val back: () -> Unit = { nav.popBackStack() }
    val chip: @Composable () -> Unit = { EngineStatusChip(state, openEngine) }
    val events = appEvents?.let { it as AppEventSink } ?: AppEventSink.None
    val route = nav.currentBackStackEntryAsState().value?.destination?.route

    // The navigation bar owns the bottom inset on tabs; pushed destinations take it in HarborScaffold.
    Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = { if (TOP_LEVEL.any { it.route == route }) HarborNavigationBar(nav, route) }) { shell ->
        NavHost(nav, startDestination = TRANSFERS, Modifier.padding(shell).consumeWindowInsets(shell)) {
            composable(TRANSFERS) {
                var showFixture by rememberSaveable { mutableStateOf(false) }
                when {
                    liveBackend != null -> {
                        val viewModel: TransferListViewModel = viewModel(key = "transfers-$session",
                            factory = viewModelFactory { initializer { TransferListViewModel(liveBackend.sync, liveBackend.torrents) } })
                        EngineGate(state) {
                            TransferListRoute(viewModel, openAdd = openAdd, openDetails = openDetails, openLog = openLog,
                                stopEngine = stop, networkPolicy = runningState?.networkPolicy, chip = chip,
                                openSearch = liveSearch?.let { { navigateTab(nav, SEARCH) } })
                        }
                    }
                    fixture != null && showFixture -> {
                        BackHandler { showFixture = false }
                        val viewModel: TransferListViewModel = viewModel(key = "transfers-fixture",
                            factory = viewModelFactory { initializer { TransferListViewModel(fixture.sync, fixture.torrents) } })
                        TransferListRoute(viewModel, openAdd = openAdd, openDetails = openDetails, openLog = openLog, chip = chip)
                    }
                    else -> HarborScaffold(topBar = { HarborTopBar(stringResource(R.string.transfers_title), actions = { chip() }) }) { p ->
                        EngineStoppedState(state, Modifier.padding(p).consumeWindowInsets(p), start = start, openLog = openLog,
                            openFixture = fixture?.let { { showFixture = true } })
                    }
                }
            }
            composable(SEARCH) {
                val api = remember(session) { port?.let { liveSearch?.invoke(it) } }
                val openPlugins = { nav.navigate("plugins") { launchSingleTop = true } }
                TopLevelScreen(stringResource(R.string.provider_search), chip, actions = {
                    IconButton(onClick = openPlugins, Modifier.testTag(SearchTags.PLUGINS)) {
                        Icon(Icons.Outlined.Extension, contentDescription = stringResource(R.string.plugins_title))
                    }
                }) {
                    EngineGate(state, start, openLog) {
                        // S1 resolves the selected result into an Add input; Add's confirmation is the only path to torrents/add.
                        if (api != null && add != null) {
                            val resolver = remember(api) { SearchDownloadResolver(api) }
                            SearchRoute(api, openPlugins, onSelect = { result -> add.receiveSearchResult(result, resolver) })
                        }
                    }
                }
            }
            composable(SETTINGS) {
                // Entry-scoped: every visit reads app/preferences again; nothing outlives the destination.
                val viewModel: SettingsViewModel = viewModel(factory = viewModelFactory { initializer { SettingsViewModel(events) } })
                // Fixed on open: a live visit never falls back to fixture data when the engine stops.
                val liveVisit = rememberSaveable { fixture == null || liveBackend != null }
                val target = settingsBinding(liveVisit, session, liveBackend?.settings, fixture?.settings)
                // STOP binds null, discarding in-flight work; the next RUNNING session reads fresh values.
                LaunchedEffect(target) { viewModel.bind(target?.session, target?.repository) }
                TopLevelScreen(stringResource(R.string.settings_title), chip) {
                    Column(Modifier.fillMaxSize()) {
                        if (appearance != null && dynamicColorAvailable) {
                            val dynamic by appearance.dynamicColor.collectAsState()
                            SwitchPreferenceRow(stringResource(R.string.appearance_dynamic), dynamic, appearance::setDynamicColor,
                                Modifier.testTag("settings.dynamic_color"), stringResource(R.string.appearance_dynamic_summary))
                            HorizontalDivider()
                        }
                        val content = Modifier.padding(horizontal = Spacing.l)
                        if (liveVisit && networkSettings == null) EngineGate(state, start, openLog) { SettingsScreen(viewModel, content) }
                        else SettingsScreen(viewModel, content, networkSettings = networkSettings,
                            storage = storage, effectiveDownloadPath = runningState?.downloadPath,
                            selectDownloadRoot = downloadStorage?.let { { path -> it.select(path) } },
                            managedTrackers = managedTrackerSettings, engineRunning = running)
                    }
                }
            }
            composable("engine") {
                PushedScreen(stringResource(R.string.engine_title), back) {
                    EngineScreen(state, start = start, stop = stop, openLog = openLog, selfCheck = selfCheck,
                        storageRoots = storage?.roots.orEmpty())
                }
            }
            composable("plugins") {
                PushedScreen(stringResource(R.string.plugins_title), back) {
                    EngineGate(state, start, openLog) {
                        val api = remember(session) { port?.let { liveSearch?.invoke(it) } }
                        if (api != null) PluginsScreen(api, Modifier.padding(horizontal = Spacing.l))
                    }
                }
            }
            composable("add") {
                // Back (arrow or system) leaves the flow like the visible exits: Cancel, or Close after an add.
                val leaveAdd: () -> Unit = {
                    add?.let { if (it.state.value.submission is Submission.Added) it.finish() else it.cancel() }
                    back()
                }
                BackHandler(onBack = leaveAdd)
                PushedScreen(stringResource(R.string.add_title), leaveAdd) {
                    if (add == null) EngineGate(state, start, openLog) {} else {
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
                                nav.navigate(TRANSFERS) { popUpTo("add") { inclusive = true }; launchSingleTop = true }
                                openDetails(hash)
                            }
                        }
                        AddTorrentScreen(add, state, start, stop, close = back,
                            showTransfers = { nav.navigate(TRANSFERS) { popUpTo("add") { inclusive = true }; launchSingleTop = true } },
                            modifier = Modifier.padding(horizontal = Spacing.l), roots = detailsRoots)
                    }
                }
            }
            composable("torrent/{hash}", listOf(navArgument("hash") { type = NavType.StringType })) { entry ->
                val hash = entry.arguments?.getString("hash").orEmpty()
                // Details draws its own top bar (name, Start/Stop, overflow); the gate keeps the plain pushed bar.
                val gated = @Composable { PushedScreen(stringResource(R.string.details_title), back) { EngineGate(state, start, openLog) {} } }
                if (backend == null) gated() else {
                    val viewModel: TorrentDetailsViewModel = viewModel(key = "details-${session ?: "fixture"}-$hash",
                        factory = viewModelFactory { initializer {
                            TorrentDetailsViewModel(createSavedStateHandle(), hash, backend.sync, backend.torrents, backend.details, currentRoots)
                        } })
                    LaunchedEffect(currentRoots) { viewModel.updateSavePaths(currentRoots) }
                    // Live details stay behind the engine gate; the fakeEngine fixture never claims RUNNING.
                    if (liveBackend != null && state !is EngineState.Running) gated() else TorrentDetailsRoute(viewModel, back, roots = detailsRoots,
                        openExportFiles = { nav.navigate("export/$it") { launchSingleTop = true } })
                }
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
                PushedScreen(stringResource(R.string.log_title), back) {
                    LogRoute(viewModel, logSecrets, Modifier.padding(horizontal = Spacing.l))
                }
            }
            exportDestinations(backend, session, back) { EngineGate(state, start, openLog) {} }
            composable("advanced") {
                PushedScreen("", back) { EngineGate(state, start, openLog) { Text(stringResource(R.string.placeholder)) } }
            }
        }
    }
}

/** Tabs reset to Transfers below them; Settings is entry-scoped, so no tab state is saved or restored. */
private fun navigateTab(nav: NavHostController, route: String) = nav.navigate(route) {
    popUpTo(TRANSFERS)
    launchSingleTop = true
}

@Composable
private fun HarborNavigationBar(nav: NavHostController, current: String?) {
    NavigationBar {
        TOP_LEVEL.forEach { item ->
            val selected = current == item.route
            NavigationBarItem(selected = selected, onClick = { if (!selected) navigateTab(nav, item.route) },
                icon = { Icon(if (selected) item.selected else item.icon, contentDescription = null) },
                label = { Text(stringResource(item.label)) }, modifier = Modifier.testTag(item.tag))
        }
    }
}

@Composable
private fun TopLevelScreen(title: String, chip: @Composable () -> Unit, actions: @Composable RowScope.() -> Unit = {},
                           content: @Composable () -> Unit) {
    HarborScaffold(topBar = { HarborTopBar(title, actions = { actions(); chip() }) }) { p -> Inset(p, content) }
}

@Composable
private fun PushedScreen(title: String, back: () -> Unit, content: @Composable () -> Unit) {
    HarborScaffold(topBar = { HarborTopBar(title, onBack = back) }) { p -> Inset(p, content) }
}

@Composable
private fun Inset(padding: PaddingValues, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) { content() }
}
