// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.search

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.endpoints.SearchApi
import org.qbittorrent.android.api.endpoints.SearchCategory
import org.qbittorrent.android.api.endpoints.SearchPage
import org.qbittorrent.android.api.endpoints.SearchPlugin
import org.qbittorrent.android.api.endpoints.SearchResult
import org.qbittorrent.android.data.search.RankedSearchResult
import org.qbittorrent.android.data.search.RecentSearches
import org.qbittorrent.android.data.search.SearchFilters
import org.qbittorrent.android.data.search.SearchRouting
import org.qbittorrent.android.data.search.rankSearchResults
import org.qbittorrent.android.data.search.searchCategories

/** The engine calls the Search screen needs; [SearchApi] in the app, a fake in tests. */
interface SearchEngine {
    suspend fun plugins(): List<SearchPlugin>
    suspend fun start(query: String, category: String, plugins: String): Int
    suspend fun results(job: Int, offset: Int): SearchPage
    suspend fun delete(job: Int)
    /** How many of the job's providers have finished; null when the engine does not report it (Web API 2.x). */
    suspend fun providerProgress(job: Int): ProviderProgress? = null
}

data class ProviderProgress(val done: Int, val total: Int)

fun SearchApi.asSearchEngine(): SearchEngine = object : SearchEngine {
    override suspend fun plugins() = this@asSearchEngine.plugins()
    override suspend fun start(query: String, category: String, plugins: String) = this@asSearchEngine.start(query, category, plugins)
    override suspend fun results(job: Int, offset: Int) = this@asSearchEngine.results(job, offset)
    override suspend fun delete(job: Int) = this@asSearchEngine.delete(job)
}

enum class SearchSort { RELEVANCE, SEEDS, SIZE }

/** What the user typed and picked; saved across configuration changes by the route. An empty [providers] means every enabled one. */
data class SearchForm(val query: String = "", val providers: Set<String> = emptySet(), val category: String = ALL,
                      val sort: SearchSort = SearchSort.RELEVANCE, val filters: SearchFilters = SearchFilters()) {
    companion object { const val ALL = "all" }
}

sealed interface SearchPhase {
    data object Idle : SearchPhase
    data object Running : SearchPhase
    data object Done : SearchPhase
    data object Stopped : SearchPhase
    /** Stopped by the soft cap ([SearchController.SOFT_CAP_MS]); the rows so far stay. */
    data object Capped : SearchPhase
    data object Failed : SearchPhase
}

data class SearchUiState(
    val form: SearchForm = SearchForm(),
    /** Enabled providers; null while loading. */
    val plugins: List<SearchPlugin>? = null,
    val pluginsFailed: Boolean = false,
    val phase: SearchPhase = SearchPhase.Idle,
    /** Rows in engine order, as received. */
    val results: List<SearchResult> = emptyList(),
    /** The query [results] were searched for; ranking scores titles against it, not against the text being typed. */
    val searchedQuery: String = "",
    /** The result the engine is resolving into an Add input (S1); rows and Search are disabled meanwhile. */
    val preparing: SearchResult? = null,
    /** Why the last selection could not be prepared; null when it succeeded or was dismissed by a new action. */
    val prepareFailure: PrepareFailure? = null,
    /** Time since the running search started, updated on each poll. */
    val elapsedMs: Long = 0,
    val progress: ProviderProgress? = null,
    /** Set when [results] came from [RecentSearches]: how old they were when shown. */
    val cachedAgeMs: Long? = null,
) {
    val running get() = phase == SearchPhase.Running
    val canSearch get() = !running && preparing == null && !plugins.isNullOrEmpty() && form.query.isNotBlank()
    val categories get() = categoriesFor(plugins.orEmpty(), form.providers)
    /** The selected category, or [SearchForm.ALL] when the providers changed and no longer offer it. */
    val category get() = form.category.takeIf { id -> categories.any { it.id == id } } ?: SearchForm.ALL
}

/** [providerMessage] is the search plugin's own diagnostic when it gave one. */
data class PrepareFailure(val providerMessage: String?)

/** Categories offered by the chosen providers (all enabled ones when none is chosen), without "all"; F2's per-provider rule. */
fun categoriesFor(plugins: List<SearchPlugin>, providers: Set<String>): List<SearchCategory> =
    if (providers.isEmpty()) searchCategories(plugins, "enabled")
    else providers.flatMap { searchCategories(plugins, it) }.distinctBy { it.id }.sortedBy { it.name }

/** `search/start` plugins argument: "enabled" or names joined by "|". */
fun pluginsArgument(providers: Set<String>): String = if (providers.isEmpty()) "enabled" else providers.sorted().joinToString("|")

/**
 * Rows to show: F2's ranking (relevance or seeds, duplicates merged, filters applied) in the data layer.
 * Size order re-sorts the ranked rows largest first; unknown sizes go last.
 */
fun visibleResults(state: SearchUiState): List<RankedSearchResult> {
    val ranked = rankSearchResults(state.searchedQuery, state.results, state.form.filters, sortBySeeds = state.form.sort == SearchSort.SEEDS)
    return if (state.form.sort == SearchSort.SIZE) ranked.sortedByDescending { it.result.fileSize } else ranked
}

/**
 * One Search destination's provider search: loads enabled providers, starts a job on the providers
 * [SearchRouting] picks for the category, shows rows as they arrive until the engine finishes, the user
 * stops or the soft cap ([SOFT_CAP_MS], 5000 rows) is reached, and always deletes the job. Finished and
 * capped searches go to [cache]; the same search within five minutes reuses them until [refresh].
 * [now] is a monotonic millisecond clock.
 */
class SearchController(
    private val engine: SearchEngine,
    private val scope: CoroutineScope,
    form: SearchForm = SearchForm(),
    private val cache: RecentSearches = RecentSearches(),
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private val _state = MutableStateFlow(SearchUiState(form = form))
    val state: StateFlow<SearchUiState> = _state.asStateFlow()
    private var job: Job? = null

    fun loadPlugins() {
        scope.launch {
            try {
                val enabled = engine.plugins().filter { it.enabled }
                _state.update { s ->
                    val kept = s.form.providers.filterTo(mutableSetOf()) { name -> enabled.any { it.name == name } }
                    s.copy(plugins = enabled, pluginsFailed = false,
                        form = if (kept == s.form.providers) s.form else s.form.copy(providers = kept, category = SearchForm.ALL))
                }
            } catch (_: ApiError) { _state.update { it.copy(pluginsFailed = true) } }
        }
    }

    fun setQuery(query: String) = _state.update { it.copy(form = it.form.copy(query = query)) }
    fun setProviders(providers: Set<String>) = _state.update { it.copy(form = it.form.copy(providers = providers)) }
    fun setCategory(category: String) = _state.update { it.copy(form = it.form.copy(category = category)) }
    fun setSort(sort: SearchSort) = _state.update { it.copy(form = it.form.copy(sort = sort)) }
    fun setFilters(filters: SearchFilters) = _state.update { it.copy(form = it.form.copy(filters = filters)) }

    fun search() = search(useCache = true)

    /** Runs the shown search again on the engine instead of the recent results. */
    fun refresh() = search(useCache = false)

    private fun search(useCache: Boolean) {
        val current = _state.value
        if (!current.canSearch) return
        val query = current.form.query.trim()
        val category = current.category
        val enabled = current.plugins.orEmpty()
        val routed = SearchRouting.providers(enabled, category, current.form.providers)
        val plugins = if (current.form.providers.isEmpty() && routed.size == enabled.size) pluginsArgument(emptySet()) else pluginsArgument(routed)
        val key = RecentSearches.key(query, category, routed)
        val hit = if (useCache) cache.get(key, now()) else null
        if (hit != null) {
            _state.update { it.copy(phase = if (hit.complete) SearchPhase.Done else SearchPhase.Capped, results = hit.rows,
                searchedQuery = query, prepareFailure = null, progress = null, elapsedMs = 0, cachedAgeMs = now() - hit.at) }
            return
        }
        _state.update { it.copy(phase = SearchPhase.Running, results = emptyList(), searchedQuery = query, prepareFailure = null,
            progress = null, elapsedMs = 0, cachedAgeMs = null) }
        job = scope.launch {
            var id: Int? = null
            try {
                val started = now()
                id = engine.start(query, category, plugins)
                var rows = emptyList<SearchResult>()
                var capped = false
                while (true) {
                    val page = engine.results(id, rows.size)
                    rows = rows + page.results
                    val progress = engine.providerProgress(id)
                    _state.update { it.copy(results = rows, progress = progress, elapsedMs = now() - started) }
                    if (rows.size >= MAX_ROWS || (page.status != "Running" && rows.size >= page.total)) break
                    if (now() - started >= SOFT_CAP_MS) { capped = true; break }
                    if (page.status == "Running" && rows.size >= page.total) delay(POLL_MS)
                }
                cache.put(key, rows, complete = !capped, now())
                _state.update { it.copy(phase = if (capped) SearchPhase.Capped else SearchPhase.Done) }
            } catch (_: ApiError) { _state.update { it.copy(phase = SearchPhase.Failed) } }
            finally {
                id?.let { withContext(NonCancellable) { try { engine.delete(it) } catch (_: ApiError) { } } }
            }
        }
    }

    /**
     * Hands [result] to [prepare] (S1's resolve step, then Add), one selection at a time. An [ApiError]
     * becomes [SearchUiState.prepareFailure]; leaving the screen cancels the step with [scope].
     */
    fun select(result: SearchResult, prepare: suspend (SearchResult) -> Unit) {
        if (_state.value.preparing != null) return
        _state.update { it.copy(preparing = result, prepareFailure = null) }
        scope.launch {
            try { prepare(result) }
            catch (error: ApiError) { _state.update { it.copy(prepareFailure = PrepareFailure((error as? ApiError.SearchDownload)?.providerMessage)) } }
            finally { _state.update { it.copy(preparing = null) } }
        }
    }

    /** Stops polling and deletes the engine job; rows received so far stay. */
    fun stop() {
        if (!_state.value.running) return
        job?.cancel()
        _state.update { it.copy(phase = SearchPhase.Stopped) }
    }

    companion object {
        /** The search stops itself after this long and keeps the rows so far; PH1 saw slow providers still answering at 45 s. */
        const val SOFT_CAP_MS = 120_000L
        const val POLL_MS = 500L
        const val MAX_ROWS = 5000
    }
}
