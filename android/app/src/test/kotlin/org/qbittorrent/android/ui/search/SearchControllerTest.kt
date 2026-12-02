// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.search

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.endpoints.SearchCategory
import org.qbittorrent.android.api.endpoints.SearchPage
import org.qbittorrent.android.api.endpoints.SearchPlugin
import org.qbittorrent.android.api.endpoints.SearchResult
import org.qbittorrent.android.data.search.SearchFilters

internal fun searchRow(n: Int, seeds: Long = n.toLong(), size: Long = n * 1_000_000L, engine: String = "alpha") =
    SearchResult("FIXTURE result $n", "magnet:?xt=urn:btih:${n.toString().padStart(40, '0')}", size, seeds, 1, engine,
        "https://$engine.example.invalid")

internal val fixturePlugins = listOf(
    SearchPlugin("alpha", "Alpha fixture", true, listOf(SearchCategory("all", "All"), SearchCategory("movies", "Movies"))),
    SearchPlugin("beta", "Beta fixture", true, listOf(SearchCategory("all", "All"), SearchCategory("music", "Music"))),
)

/** Scripted engine: each `results` call returns the next page; the last page repeats. */
internal class FakeSearchEngine(var pages: List<SearchPage> = emptyList(), var plugins: List<SearchPlugin> = fixturePlugins) : SearchEngine {
    val calls = mutableListOf<String>()
    var resultsCalls = 0
    override suspend fun plugins() = plugins.also { calls += "plugins" }
    override suspend fun start(query: String, category: String, plugins: String): Int { calls += "start $query $category $plugins"; return 7 }
    override suspend fun results(job: Int, offset: Int): SearchPage {
        calls += "results $offset"
        return pages[minOf(resultsCalls++, pages.lastIndex)]
    }
    override suspend fun delete(job: Int) { calls += "delete $job" }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SearchControllerTest {
    @Test fun pagesUntilTheEngineFinishesThenDeletesTheJob() = runTest {
        val engine = FakeSearchEngine(listOf(
            SearchPage("Running", listOf(searchRow(1)), 1),
            SearchPage("Running", listOf(searchRow(2)), 2),
            SearchPage("Stopped", emptyList(), 2),
        ))
        val search = SearchController(engine, backgroundScope)
        search.loadPlugins(); runCurrent()
        search.setProviders(setOf("beta", "alpha"))
        search.setQuery("  fixture  ")
        search.search(); runCurrent()
        assertEquals(SearchPhase.Running, search.state.value.phase)
        assertEquals(1, search.state.value.results.size)
        advanceTimeBy(SearchController.POLL_MS * 4); runCurrent()
        assertEquals(SearchPhase.Done, search.state.value.phase)
        assertEquals(listOf(1, 2).map { searchRow(it) }, search.state.value.results)
        assertEquals("start fixture all alpha|beta", engine.calls[1])
        assertEquals("delete 7", engine.calls.last())
    }

    @Test fun stopKeepsTheRowsAndDeletesTheJob() = runTest {
        val engine = FakeSearchEngine(listOf(SearchPage("Running", listOf(searchRow(1)), 1)))
        val search = SearchController(engine, backgroundScope, SearchForm(query = "fixture"))
        search.loadPlugins(); runCurrent()
        search.search(); runCurrent()
        search.stop(); runCurrent()
        val polls = engine.resultsCalls
        advanceTimeBy(SearchController.POLL_MS * 4); runCurrent()
        assertEquals(SearchPhase.Stopped, search.state.value.phase)
        assertEquals(polls, engine.resultsCalls)
        assertEquals(listOf(searchRow(1)), search.state.value.results)
        assertEquals("delete 7", engine.calls.last())
    }

    @Test fun timeoutOrEngineErrorFails() = runTest {
        val engine = FakeSearchEngine(listOf(SearchPage("Running", emptyList(), 0)))
        val search = SearchController(engine, backgroundScope, SearchForm(query = "fixture"))
        search.loadPlugins(); runCurrent()
        search.search()
        advanceTimeBy(SearchController.TIMEOUT_MS + 1); runCurrent()
        assertEquals(SearchPhase.Failed, search.state.value.phase)
        assertEquals("delete 7", engine.calls.last())

        val broken = object : SearchEngine by engine { override suspend fun plugins(): List<SearchPlugin> = throw ApiError.Io }
        val failed = SearchController(broken, backgroundScope)
        failed.loadPlugins(); runCurrent()
        assertTrue(failed.state.value.pluginsFailed)
    }

    @Test fun categoriesFollowTheChosenProvidersAndVanishedProvidersAreDropped() = runTest {
        val engine = FakeSearchEngine()
        val search = SearchController(engine, backgroundScope, SearchForm(providers = setOf("beta", "gone"), category = "music"))
        search.loadPlugins(); runCurrent()
        assertEquals(setOf("beta"), search.state.value.form.providers)
        assertEquals(SearchForm.ALL, search.state.value.category)
        search.setCategory("music")
        assertEquals("music", search.state.value.category)
        search.setProviders(setOf("alpha"))
        assertEquals(listOf("movies"), search.state.value.categories.map { it.id })
        assertEquals("the chosen category is not offered by alpha", SearchForm.ALL, search.state.value.category)
        assertEquals("enabled", pluginsArgument(emptySet()))
    }

    @Test fun sortOrdersSeedsAndSizeLargestFirst() {
        val rows = listOf(searchRow(1, seeds = -1, size = 5), searchRow(2, seeds = 9, size = 1), searchRow(3, seeds = 3, size = 9))
        val state = SearchUiState(results = rows)
        fun order(s: SearchUiState) = visibleResults(s).map { rows.indexOf(it.result) + 1 }
        assertEquals("F2 breaks relevance ties by seeders", listOf(2, 3, 1), order(state))
        assertEquals(listOf(2, 3, 1), order(state.copy(form = SearchForm(sort = SearchSort.SEEDS))))
        assertEquals(listOf(3, 1, 2), order(state.copy(form = SearchForm(sort = SearchSort.SIZE))))
    }

    @Test fun rankingUsesTheSearchedQueryAndTheFormFilters() = runTest {
        val match = searchRow(2, seeds = 0, size = 500).copy(fileName = "FIXTURE harbor lights")
        val copy = match.copy(engineName = "beta", nbSeeders = 0)
        val engine = FakeSearchEngine(listOf(SearchPage("Stopped", listOf(searchRow(1), match, copy), 3)))
        val search = SearchController(engine, backgroundScope, SearchForm(query = "harbor lights"))
        search.loadPlugins(); runCurrent()
        search.search(); runCurrent()
        search.setQuery("something else")
        val ranked = visibleResults(search.state.value)
        assertEquals("best match first, scored against the searched query", match, ranked.first().result)
        assertEquals(listOf("beta"), ranked.first().otherProviders)
        assertEquals(2, ranked.size)
        search.setFilters(SearchFilters(hideZeroSeeders = true))
        assertEquals(listOf(searchRow(1)), visibleResults(search.state.value).map { it.result })
        search.setFilters(SearchFilters(minimumSizeBytes = 1_000))
        assertEquals(listOf(searchRow(1)), visibleResults(search.state.value).map { it.result })
    }

    @Test fun selectingPreparesOneResultAtATimeAndKeepsTheProviderError() = runTest {
        val engine = FakeSearchEngine(listOf(SearchPage("Stopped", emptyList(), 0)))
        val search = SearchController(engine, backgroundScope, SearchForm(query = "harbor lights"))
        search.loadPlugins(); runCurrent()
        val prepared = mutableListOf<SearchResult>()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        search.select(searchRow(1)) { prepared += it; gate.await(); throw ApiError.SearchDownload("provider said no") }
        runCurrent()
        assertEquals(searchRow(1), search.state.value.preparing)
        assertEquals("Search waits for the selection", false, search.state.value.canSearch)
        search.select(searchRow(2)) { prepared += it }
        runCurrent()
        assertEquals("a second tap while preparing is ignored", listOf(searchRow(1)), prepared)
        gate.complete(Unit); runCurrent()
        assertEquals(null, search.state.value.preparing)
        assertEquals(PrepareFailure("provider said no"), search.state.value.prepareFailure)
        search.select(searchRow(2)) { throw ApiError.Io }
        runCurrent()
        assertEquals("other errors fall back to the generic message", PrepareFailure(null), search.state.value.prepareFailure)
        search.search(); runCurrent()
        assertEquals("a new search clears the banner", null, search.state.value.prepareFailure)
    }
}
