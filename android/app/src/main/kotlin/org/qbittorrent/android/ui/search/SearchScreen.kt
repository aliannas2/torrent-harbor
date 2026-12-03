// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FilterAltOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.qbittorrent.android.ui.components.popupResourceIds
import org.qbittorrent.android.R
import org.qbittorrent.android.api.endpoints.SearchApi
import org.qbittorrent.android.api.endpoints.SearchPlugin
import org.qbittorrent.android.api.endpoints.SearchResult
import org.qbittorrent.android.data.search.RankedSearchResult
import org.qbittorrent.android.data.search.RecentSearches
import org.qbittorrent.android.data.search.SearchFilters
import org.qbittorrent.android.data.search.SearchRouting
import org.qbittorrent.android.ui.common.formatBytes
import org.qbittorrent.android.ui.components.EmptyState
import org.qbittorrent.android.ui.components.ErrorState
import org.qbittorrent.android.ui.components.LoadingState
import org.qbittorrent.android.ui.theme.Spacing
import org.qbittorrent.android.ui.theme.numeric

/** Search screen tags (docs/UI-TEST-TAGS.md). Result rows are tagged by position in the visible list. */
object SearchTags {
    const val SCREEN = "search"
    const val PLUGINS = "search.plugins"
    const val QUERY = "search.query"
    const val RUN = "search.run"
    const val STOP = "search.stop"
    const val REFRESH = "search.refresh"
    const val PROVIDERS = "search.providers"
    const val PROVIDERS_SHEET = "search.providers_sheet"
    const val PROVIDERS_ALL = "search.providers.all"
    const val CATEGORY = "search.category"
    const val HIDE_ZERO_SEEDS = "search.hide_zero_seeds"
    const val MINIMUM_SIZE = "search.minimum_size"
    const val SORT = "search.sort"
    const val STATUS = "search.status"
    const val RESULTS = "search.results"
    const val EMPTY = "search.empty"
    const val ERROR = "search.error"
    fun provider(name: String) = "search.provider.$name"
    fun category(id: String) = "search.category.$id"
    fun sort(sort: SearchSort) = "search.sort.${sort.name.lowercase()}"
    fun result(index: Int) = "search.result.$index"
    fun minimumSize(bytes: Long) = "search.minimum_size.$bytes"
    const val PREPARING = "search.preparing"
    const val PREPARE_ERROR = "search.prepare_error"
}

/** What the Search screen can ask for; [SearchRoute] binds these to a [SearchController]. */
class SearchActions(
    val setQuery: (String) -> Unit = {},
    val search: () -> Unit = {},
    val stop: () -> Unit = {},
    val setProviders: (Set<String>) -> Unit = {},
    val setCategory: (String) -> Unit = {},
    val setSort: (SearchSort) -> Unit = {},
    val reloadPlugins: () -> Unit = {},
    val setFilters: (SearchFilters) -> Unit = {},
    val refresh: () -> Unit = {},
)

/** F2's minimum-size choices: any, 100 MiB, 1 GiB. */
val MINIMUM_SIZES = listOf(0L, 100L * 1024 * 1024, 1024L * 1024 * 1024)

private val FormSaver = listSaver<SearchForm, String>(
    save = { listOf(it.query, it.providers.joinToString("\n"), it.category, it.sort.name, it.filters.hideZeroSeeders.toString(),
        it.filters.minimumSizeBytes.toString()) },
    restore = { SearchForm(it[0], it[1].split('\n').filter(String::isNotEmpty).toSet(), it[2], SearchSort.valueOf(it[3]),
        SearchFilters(it[4].toBoolean(), it[5].toLong())) },
)

/**
 * Binds one engine session's [SearchApi] to the screen. [onSelect] receives the chosen row and owns
 * what happens next (S1's resolve step, then Add); the screen shows progress and its [ApiError].
 */
@Composable
fun SearchRoute(api: SearchApi, openPlugins: () -> Unit, onSelect: suspend (SearchResult) -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var saved by rememberSaveable(stateSaver = FormSaver) { mutableStateOf(SearchForm()) }
    val controller = remember(api) { SearchController(api.asSearchEngine(), scope, saved, RecentSearches.shared) }
    DisposableEffect(controller) { onDispose { controller.stop() } }
    LaunchedEffect(controller) {
        controller.loadPlugins()
        controller.state.collect { saved = it.form }
    }
    val state by controller.state.collectAsState()
    val results = remember(state.results, state.searchedQuery, state.form.sort, state.form.filters) { visibleResults(state) }
    SearchScreen(state, results, remember(controller) {
        SearchActions(controller::setQuery, controller::search, controller::stop, controller::setProviders,
            controller::setCategory, controller::setSort, controller::loadPlugins, controller::setFilters, controller::refresh)
    }, { controller.select(it, onSelect) }, openPlugins, modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(state: SearchUiState, results: List<RankedSearchResult>, actions: SearchActions, onSelect: (SearchResult) -> Unit,
                 openPlugins: () -> Unit, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    val run = { focus.clearFocus(); actions.search() }
    Column(modifier.fillMaxSize().testTag(SearchTags.SCREEN)) {
        SearchBar(
            inputField = {
                SearchBarDefaults.InputField(state.form.query, actions.setQuery, { if (state.canSearch) run() },
                    expanded = false, onExpandedChange = {}, modifier = Modifier.testTag(SearchTags.QUERY),
                    placeholder = { Text(stringResource(R.string.search_query), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = run, enabled = state.canSearch, modifier = Modifier.testTag(SearchTags.RUN)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = stringResource(R.string.provider_search))
                        }
                    })
            },
            expanded = false, onExpandedChange = {},
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.l),
            windowInsets = WindowInsets(0),
        ) {}
        val plugins = state.plugins.orEmpty()
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.l, vertical = Spacing.s),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (plugins.size > 1) ProvidersChip(plugins, state.form.providers, actions.setProviders)
            if (state.categories.isNotEmpty()) CategoryChip(state, actions.setCategory)
            SortChip(state.form.sort, actions.setSort)
            val filters = state.form.filters
            FilterChip(filters.hideZeroSeeders, { actions.setFilters(filters.copy(hideZeroSeeders = !filters.hideZeroSeeders)) },
                { Text(stringResource(R.string.search_hide_zero_seeds), maxLines = 1) }, Modifier.testTag(SearchTags.HIDE_ZERO_SEEDS),
                leadingIcon = if (filters.hideZeroSeeders) ({ Icon(Icons.Filled.Check, contentDescription = null) }) else null)
            MinimumSizeChip(filters.minimumSizeBytes) { actions.setFilters(filters.copy(minimumSizeBytes = it)) }
        }
        state.preparing?.let { PreparingRow(it) }
        state.prepareFailure?.let { PrepareErrorBanner(it) }
        when {
            state.pluginsFailed -> ErrorState(stringResource(R.string.search_failed), actions.reloadPlugins, Modifier.testTag(SearchTags.ERROR))
            state.plugins == null -> LoadingState(stringResource(R.string.search_loading_providers))
            plugins.isEmpty() -> EmptyState(Icons.Outlined.Extension, stringResource(R.string.search_no_providers),
                Modifier.testTag(SearchTags.EMPTY), stringResource(R.string.search_no_providers_body)) {
                FilledTonalButton(onClick = openPlugins) { Text(stringResource(R.string.plugins_title)) }
            }
            state.phase == SearchPhase.Idle -> EmptyState(Icons.Filled.Search, stringResource(R.string.search_empty_title),
                Modifier.testTag(SearchTags.EMPTY), stringResource(R.string.search_empty_body))
            state.phase == SearchPhase.Failed && state.results.isEmpty() ->
                ErrorState(stringResource(R.string.search_failed), run.takeIf { state.canSearch }, Modifier.testTag(SearchTags.ERROR))
            state.phase == SearchPhase.Done && state.results.isEmpty() -> EmptyState(Icons.Filled.SearchOff,
                stringResource(R.string.search_no_results), Modifier.testTag(SearchTags.EMPTY), stringResource(R.string.search_no_results_body)) {
                if (state.cachedAgeMs != null) RefreshButton(state, actions.refresh)
            }
            state.phase == SearchPhase.Capped && state.results.isEmpty() -> EmptyState(Icons.Filled.SearchOff,
                stringResource(R.string.search_capped_empty), Modifier.testTag(SearchTags.EMPTY), pluralStringResource(
                    R.plurals.search_capped_empty_body, CAP_MINUTES, CAP_MINUTES)) { RefreshButton(state, actions.refresh, R.string.search_try_again) }
            !state.running && results.isEmpty() -> EmptyState(Icons.Filled.FilterAltOff,
                stringResource(R.string.search_no_filter_matches), Modifier.testTag(SearchTags.EMPTY))
            else -> {
                SearchStatus(state, results.size, actions)
                val names = plugins.associate { it.name to it.fullName }
                LazyColumn(Modifier.fillMaxSize().testTag(SearchTags.RESULTS)) {
                    itemsIndexed(results, key = { index, _ -> index }) { index, ranked ->
                        ResultRow(ranked, names, state.preparing == null, Modifier.testTag(SearchTags.result(index))) { onSelect(ranked.result) }
                    }
                }
            }
        }
    }
}

private val CAP_MINUTES = (SearchController.SOFT_CAP_MS / 60_000).toInt()

/** Before this, a running search just says "Searching…"; after it, the elapsed time reassures that it is still going. */
private const val STILL_SEARCHING_MS = 10_000L

/** m:ss for the elapsed search time. */
internal fun formatElapsed(ms: Long): String = (ms / 1000).let { "%d:%02d".format(java.util.Locale.ROOT, it / 60, it % 60) }

@Composable
private fun SearchStatus(state: SearchUiState, count: Int, actions: SearchActions) {
    val counted = pluralStringResource(R.plurals.search_results, count, count)
    Column(Modifier.fillMaxWidth().testTag(SearchTags.STATUS)) {
        if (state.running) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = Spacing.l), verticalAlignment = Alignment.CenterVertically) {
            val age = state.cachedAgeMs
            val progress = state.progress
            val (text, error) = when {
                age != null && !state.running -> (age / 60_000).toInt().let { minutes ->
                    if (minutes == 0) stringResource(R.string.search_cached_now, counted)
                    else pluralStringResource(R.plurals.search_cached_minutes, minutes, minutes, counted)
                } to false
                state.phase == SearchPhase.Running -> when {
                    progress != null -> pluralStringResource(R.plurals.search_providers_progress, progress.total, progress.done, progress.total, counted)
                    state.elapsedMs >= STILL_SEARCHING_MS -> stringResource(R.string.search_still_searching, formatElapsed(state.elapsedMs), counted)
                    else -> stringResource(R.string.search_running_count, counted)
                } to false
                state.phase == SearchPhase.Capped -> stringResource(R.string.search_capped_count, counted) to false
                state.phase == SearchPhase.Stopped -> stringResource(R.string.search_stopped_count, counted) to false
                state.phase == SearchPhase.Failed -> stringResource(R.string.search_failed_count, counted) to true
                else -> counted to false
            }
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge.numeric(),
                color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.running) TextButton(onClick = actions.stop, Modifier.testTag(SearchTags.STOP)) { Text(stringResource(R.string.search_stop)) }
            else if (age != null || state.phase == SearchPhase.Capped) {
                TextButton(onClick = actions.refresh, Modifier.testTag(SearchTags.REFRESH), enabled = state.canSearch) {
                    Text(stringResource(R.string.search_refresh))
                }
            }
        }
    }
}

@Composable
private fun RefreshButton(state: SearchUiState, refresh: () -> Unit, label: Int = R.string.search_refresh) =
    FilledTonalButton(onClick = refresh, Modifier.testTag(SearchTags.REFRESH), enabled = state.canSearch) { Text(stringResource(label)) }

@Composable
private fun ResultRow(ranked: RankedSearchResult, names: Map<String, String>, enabled: Boolean, modifier: Modifier, select: () -> Unit) {
    val result = ranked.result
    val unknown = stringResource(R.string.search_unknown)
    // F2 merges duplicates; the row names the best copy's provider first, then the others.
    val provider = (listOf(result.engineName.ifBlank { result.siteUrl }) + ranked.otherProviders)
        .filter { it.isNotBlank() }.joinToString(", ") { names[it] ?: it }
    val size = if (result.fileSize > 0) formatBytes(result.fileSize) else unknown
    val counts = stringResource(R.string.search_counts, result.nbSeeders.takeIf { it >= 0 }?.toString() ?: unknown,
        result.nbLeechers.takeIf { it >= 0 }?.toString() ?: unknown)
    ListItem(
        headlineContent = { Text(result.fileName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(listOf(provider, size, counts).filter { it.isNotBlank() }.joinToString(" · "), maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium.numeric())
        },
        modifier = modifier.clickable(enabled = enabled, role = Role.Button, onClick = select).alpha(if (enabled) 1f else 0.6f),
    )
}

@Composable
private fun PreparingRow(result: SearchResult) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.l, vertical = Spacing.s).testTag(SearchTags.PREPARING),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.search_preparing_download), style = MaterialTheme.typography.labelLarge)
            Text(result.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PrepareErrorBanner(failure: PrepareFailure) {
    Surface(Modifier.fillMaxWidth().padding(horizontal = Spacing.l, vertical = Spacing.s).testTag(SearchTags.PREPARE_ERROR),
        shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer) {
        Row(Modifier.padding(Spacing.m), horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Icon(Icons.Outlined.ErrorOutline, contentDescription = null)
            Text(failure.providerMessage ?: stringResource(R.string.search_prepare_failed), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProvidersChip(plugins: List<SearchPlugin>, selected: Set<String>, choose: (Set<String>) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val label = when (selected.size) {
        0 -> stringResource(R.string.search_all_providers)
        1 -> plugins.firstOrNull { it.name in selected }?.fullName ?: selected.single()
        else -> pluralStringResource(R.plurals.search_providers_count, selected.size, selected.size)
    }
    FilterChip(selected.isNotEmpty(), { open = true }, { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        Modifier.testTag(SearchTags.PROVIDERS), trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) })
    if (open) ModalBottomSheet(onDismissRequest = { open = false }, modifier = Modifier.popupResourceIds().testTag(SearchTags.PROVIDERS_SHEET)) {
        Text(stringResource(R.string.search_providers_title), Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s),
            style = MaterialTheme.typography.titleMedium)
        CheckRow(stringResource(R.string.search_all_providers), selected.isEmpty(), Modifier.testTag(SearchTags.PROVIDERS_ALL)) {
            choose(emptySet())
        }
        HorizontalDivider()
        plugins.forEach { plugin ->
            val hint = if (SearchRouting.isAnimeOnly(plugin.name)) stringResource(R.string.search_provider_anime_only) else null
            CheckRow(plugin.fullName, plugin.name in selected, Modifier.testTag(SearchTags.provider(plugin.name)), hint) {
                // Picking every provider one by one is the same as "all enabled".
                val next = if (plugin.name in selected) selected - plugin.name else selected + plugin.name
                choose(if (next.size == plugins.size) emptySet() else next)
            }
        }
        Spacer(Modifier.height(Spacing.xl))
    }
}

@Composable
private fun CheckRow(text: String, checked: Boolean, modifier: Modifier, supporting: String? = null, toggle: () -> Unit) {
    Row(modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) { toggle() }.heightIn(min = 56.dp)
        .padding(horizontal = Spacing.l, vertical = if (supporting != null) Spacing.s else 0.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onCheckedChange = null)
        Spacer(Modifier.width(Spacing.l))
        Column {
            Text(text, style = MaterialTheme.typography.bodyLarge)
            supporting?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun CategoryChip(state: SearchUiState, choose: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val all = stringResource(R.string.search_all_categories)
    val current = state.categories.firstOrNull { it.id == state.category }?.name ?: all
    Box {
        FilterChip(state.category != SearchForm.ALL, { open = true }, { Text(current, maxLines = 1) },
            Modifier.testTag(SearchTags.CATEGORY), trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) })
        DropdownMenu(open, { open = false }, Modifier.popupResourceIds()) {
            DropdownMenuItem({ Text(all) }, { open = false; choose(SearchForm.ALL) }, Modifier.testTag(SearchTags.category(SearchForm.ALL)))
            state.categories.forEach { category ->
                DropdownMenuItem({ Text(category.name) }, { open = false; choose(category.id) }, Modifier.testTag(SearchTags.category(category.id)))
            }
        }
    }
}

@Composable
private fun SortChip(sort: SearchSort, choose: (SearchSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = @Composable { s: SearchSort -> stringResource(when (s) {
        SearchSort.RELEVANCE -> R.string.search_sort_relevance
        SearchSort.SEEDS -> R.string.search_sort_seeds
        SearchSort.SIZE -> R.string.search_sort_size
    }) }
    Box {
        FilterChip(sort != SearchSort.RELEVANCE, { open = true }, { Text(label(sort), maxLines = 1) }, Modifier.testTag(SearchTags.SORT),
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) })
        DropdownMenu(open, { open = false }, Modifier.popupResourceIds()) {
            SearchSort.entries.forEach { s ->
                DropdownMenuItem({ Text(label(s)) }, { open = false; choose(s) }, Modifier.testTag(SearchTags.sort(s)),
                    trailingIcon = if (s == sort) ({ Icon(Icons.Filled.Check, contentDescription = null) }) else null)
            }
        }
    }
}

@Composable
private fun MinimumSizeChip(bytes: Long, choose: (Long) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = @Composable { b: Long ->
        if (b <= 0) stringResource(R.string.search_any_size) else stringResource(R.string.search_minimum_size, formatBytes(b))
    }
    Box {
        FilterChip(bytes > 0, { open = true }, { Text(label(bytes), maxLines = 1) }, Modifier.testTag(SearchTags.MINIMUM_SIZE),
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) })
        DropdownMenu(open, { open = false }, Modifier.popupResourceIds()) {
            MINIMUM_SIZES.forEach { b ->
                DropdownMenuItem({ Text(label(b)) }, { open = false; choose(b) }, Modifier.testTag(SearchTags.minimumSize(b)),
                    trailingIcon = if (b == bytes) ({ Icon(Icons.Filled.Check, contentDescription = null) }) else null)
            }
        }
    }
}
