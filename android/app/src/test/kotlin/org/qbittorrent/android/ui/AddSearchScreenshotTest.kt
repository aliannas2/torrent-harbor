// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.SavedStateHandle
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.qbittorrent.android.FakeAddRepository
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.endpoints.SearchCategory
import org.qbittorrent.android.api.endpoints.SearchPlugin
import org.qbittorrent.android.api.endpoints.SearchResult
import org.qbittorrent.android.data.DownloadRoot
import org.qbittorrent.android.data.Incoming
import org.qbittorrent.android.data.TorrentStaging
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.ui.add.AddTags
import org.qbittorrent.android.ui.add.AddTorrentScreen
import org.qbittorrent.android.ui.add.AddTorrentViewModel
import org.qbittorrent.android.ui.add.Preview
import org.qbittorrent.android.ui.add.StagedContent
import org.qbittorrent.android.ui.components.HarborScaffold
import org.qbittorrent.android.ui.components.HarborTopBar
import org.qbittorrent.android.data.search.SearchFilters
import org.qbittorrent.android.ui.search.MINIMUM_SIZES
import org.qbittorrent.android.ui.search.PrepareFailure
import org.qbittorrent.android.ui.search.ProviderProgress
import org.qbittorrent.android.ui.search.SearchActions
import org.qbittorrent.android.ui.search.SearchForm
import org.qbittorrent.android.ui.search.SearchPhase
import org.qbittorrent.android.ui.search.SearchScreen
import org.qbittorrent.android.ui.search.SearchSort
import org.qbittorrent.android.ui.search.SearchTags
import org.qbittorrent.android.ui.search.SearchUiState
import org.qbittorrent.android.ui.search.fixturePlugins
import org.qbittorrent.android.ui.search.visibleResults
import org.qbittorrent.android.ui.theme.HarborTheme
import org.qbittorrent.android.ui.theme.Spacing
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val ROOT = "/data/user/0/org.example.fixture/files/downloads"
private const val CARD = "/storage/emulated/0/Android/data/org.example.fixture/files/downloads"
private const val MAGNET = "magnet:?xt=urn:btih:0000000000000000000000000000000000000004&dn=Synthetic%20Harbor%20Lights"
private val running = EngineState.Running("5.3.0", "2.16.2", 1, 0)

/** Hosts Add as the nav host does: pushed screen, live RUNNING engine, synthetic repository. */
private class AddHost(private val compose: ComposeContentTestRule, private val dir: File) {
    val repo = FakeAddRepository()
    lateinit var model: AddTorrentViewModel

    fun show(dark: Boolean = false): AddTorrentViewModel {
        val staging = TorrentStaging(File(dir, "import"))
        model = AddTorrentViewModel(SavedStateHandle(), staging,
            { StagedContent(staging.stage(null) { ByteArrayInputStream(ByteArray(32) { 1 }) }, "Synthetic Harbor Lights.torrent") },
            listOf("$ROOT/Music", "$CARD/Music"))
        compose.setContent { HarborTheme(darkTheme = dark, dynamicColor = false) {
            HarborScaffold(topBar = { HarborTopBar("Add torrent", onBack = {}) }) { p ->
                AddTorrentScreen(model, running, {}, {}, close = {}, showTransfers = {}, Modifier.padding(p).padding(horizontal = Spacing.l),
                    roots = listOf(DownloadRoot(external = false, path = ROOT), DownloadRoot(external = true, path = CARD)))
            }
        } }
        compose.runOnIdle { model.bind(repo) }
        return model
    }

    fun receive(incoming: Incoming, external: Boolean = false, until: (Preview) -> Boolean) {
        compose.runOnIdle { model.receive(incoming, external) }
        compose.waitUntil(5_000) { until(model.state.value.preview) }
        compose.waitForIdle()
    }
}

private fun results(n: Int) = (1..n).map {
    SearchResult("Synthetic Harbor Lights — Live Recordings ${2018 + it} [FLAC]", "magnet:?xt=urn:btih:${it.toString().padStart(40, '0')}",
        it * 734_003_200L, if (it == 3) -1 else (60L - it * 7), if (it == 3) -1 else it * 3L, if (it % 2 == 0) "beta" else "alpha",
        "https://example.invalid/$it")
}

private val animePlugins = fixturePlugins + listOf("nyaasi" to "Nyaa.si", "yts" to "YTS").map { (name, full) ->
    SearchPlugin(name, full, true, listOf(SearchCategory("movies", "Movies")))
}

/** With 6+ rows, a second copy of row 1 from Beta shows how merged duplicates name both providers. */
private fun searchState(phase: SearchPhase, rows: Int, query: String = "harbor lights") =
    SearchUiState(SearchForm(query, sort = SearchSort.RELEVANCE), fixturePlugins, phase = phase,
        results = results(rows).let { r -> if (rows >= 6) r + r[0].copy(engineName = "beta") else r }, searchedQuery = query)

@androidx.compose.runtime.Composable
private fun SearchHost(state: SearchUiState, dark: Boolean, actions: SearchActions = SearchActions(), onSelect: (SearchResult) -> Unit = {}) =
    HarborTheme(darkTheme = dark, dynamicColor = false) {
        HarborScaffold(topBar = { HarborTopBar("Search", actions = {
            IconButton(onClick = {}) { Icon(Icons.Outlined.Extension, contentDescription = "Plugins") }
        }) }) { p ->
            SearchScreen(state, visibleResults(state), actions, onSelect, openPlugins = {}, Modifier.padding(p))
        }
    }

/** UI-R2 Add and Search goldens (docs/UI-REDESIGN.md section 4) in light, dark and font scale 1.3. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel5)
class AddSearchScreenshotTest(private val variant: ShellScreenshotTest.Variant) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = ShellScreenshotTest.Variant.entries.map { arrayOf<Any>(it) }
    }

    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()
    private val add by lazy { AddHost(compose, tmp.root) }

    @Before fun scale() = RuntimeEnvironment.setFontScale(variant.fontScale)

    private fun capture(scene: String) = compose.onRoot().captureRoboImage("src/test/screenshots/${scene}_${variant.suffix}.png")

    @Test fun addMagnetPending() {
        add.show(variant.dark)
        add.receive(Incoming.Text(MAGNET)) { it is Preview.Pending }
        compose.onNodeWithTag(AddTags.PREVIEW_WAITING).assertExists()
        capture("add_magnet_pending")
    }

    @Test fun addFileTree() {
        add.show(variant.dark)
        add.receive(Incoming.Content("content://fixture/1")) { it is Preview.Ready }
        capture("add_file_tree")
    }

    @Test fun addRejected415() {
        add.repo.parseError = ApiError.BadRequest
        add.show(variant.dark)
        add.receive(Incoming.Content("content://fixture/corrupt")) { it is Preview.Rejected }
        compose.onNodeWithTag(AddTags.PREVIEW_REJECTED).assertExists()
        capture("add_error_415")
    }

    /** The sheet is its own window; capture the whole screen rather than the compose root. */
    @Test fun addDestinationSheet() {
        add.show(variant.dark)
        add.receive(Incoming.Content("content://fixture/1")) { it is Preview.Ready }
        compose.onNodeWithTag(AddTags.LIST).performScrollToNode(hasTestTag(AddTags.DESTINATION))
        compose.onNodeWithTag(AddTags.DESTINATION).performClick()
        compose.onNodeWithTag(AddTags.DESTINATION_SHEET).assertExists()
        compose.waitForIdle()
        captureScreenRoboImage("src/test/screenshots/add_destination_sheet_${variant.suffix}.png")
    }

    @Test fun searchEmpty() {
        compose.setContent { SearchHost(SearchUiState(plugins = fixturePlugins), variant.dark) }
        compose.onNodeWithTag(SearchTags.EMPTY).assertExists()
        capture("search_empty")
    }

    @Test fun searchRunning() {
        compose.setContent { SearchHost(searchState(SearchPhase.Running, 3), variant.dark) }
        compose.onNodeWithTag(SearchTags.STOP).assertExists()
        capture("search_running")
    }

    @Test fun searchResults() {
        compose.setContent { SearchHost(searchState(SearchPhase.Done, 6), variant.dark) }
        capture("search_results")
    }

    @Test fun searchPreparing() {
        val state = searchState(SearchPhase.Done, 6)
        compose.setContent { SearchHost(state.copy(preparing = state.results[1]), variant.dark) }
        compose.onNodeWithTag(SearchTags.PREPARING).assertExists()
        capture("search_preparing")
    }

    @Test fun searchPrepareError() {
        val failure = PrepareFailure("Provider returned HTTP 404 for the download link")
        compose.setContent { SearchHost(searchState(SearchPhase.Done, 6).copy(prepareFailure = failure), variant.dark) }
        compose.onNodeWithTag(SearchTags.PREPARE_ERROR).assertExists()
        capture("search_prepare_error")
    }

    /** F3: past ten seconds without provider progress, the elapsed time shows the search is still going. */
    @Test fun searchStillSearching() {
        compose.setContent { SearchHost(searchState(SearchPhase.Running, 3).copy(elapsedMs = 75_000), variant.dark) }
        compose.onNodeWithText("Still searching… (1:15) · 3 results").assertExists()
        capture("search_still_searching")
    }

    @Test fun searchProviderProgress() {
        compose.setContent { SearchHost(searchState(SearchPhase.Running, 3).copy(progress = ProviderProgress(4, 10)), variant.dark) }
        compose.onNodeWithText("4 of 10 providers done · 3 results").assertExists()
        capture("search_provider_progress")
    }

    @Test fun searchCapped() {
        compose.setContent { SearchHost(searchState(SearchPhase.Capped, 6), variant.dark) }
        compose.onNodeWithTag(SearchTags.REFRESH).assertExists()
        capture("search_capped")
    }

    @Test fun searchCappedEmpty() {
        compose.setContent { SearchHost(searchState(SearchPhase.Capped, 0), variant.dark) }
        compose.onNodeWithTag(SearchTags.EMPTY).assertExists()
        capture("search_capped_empty")
    }

    @Test fun searchCached() {
        compose.setContent { SearchHost(searchState(SearchPhase.Done, 6).copy(cachedAgeMs = 3 * 60_000L), variant.dark) }
        compose.onNodeWithTag(SearchTags.REFRESH).assertExists()
        capture("search_cached")
    }

    @Test fun searchProvidersAnimeHint() {
        compose.setContent { SearchHost(SearchUiState(plugins = animePlugins), variant.dark) }
        compose.onNodeWithTag(SearchTags.PROVIDERS).performClick()
        compose.onNodeWithTag(SearchTags.PROVIDERS_SHEET).assertExists()
        compose.waitForIdle()
        captureScreenRoboImage("src/test/screenshots/search_providers_anime_${variant.suffix}.png")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel5)
class AddSearchInteractionTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()
    private val add by lazy { AddHost(compose, tmp.root) }

    @Test fun inAppMagnetFetchesItsFileListOnceAndAddsNothing() {
        add.show()
        add.receive(Incoming.Text(MAGNET)) { it is Preview.Pending }
        compose.onNodeWithTag(AddTags.FETCH_STOP).performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(Preview.Idle, add.model.state.value.preview)
            assertEquals(listOf("fetch"), add.repo.calls.map { it.substringBefore(' ') }.distinct())
            assert(add.repo.calls.none { it.startsWith("add") })
        }
        // Stop is respected: the fetch is not restarted automatically.
        compose.onNodeWithTag(AddTags.FETCH).assertExists()
    }

    @Test fun externalMagnetWaitsForTheFetchButton() {
        add.show()
        compose.runOnIdle { add.model.receive(Incoming.Text(MAGNET), external = true) }
        compose.onNodeWithTag(AddTags.FETCH).assertExists()
        compose.runOnIdle { assertEquals(emptyList<String>(), add.repo.calls) }
    }

    @Test fun destinationSheetChoosesTheSavePath() {
        add.show()
        add.receive(Incoming.Content("content://fixture/1")) { it is Preview.Ready }
        compose.onNodeWithTag(AddTags.LIST).performScrollToNode(hasTestTag(AddTags.DESTINATION))
        compose.onNodeWithTag(AddTags.DESTINATION).performClick()
        compose.onNodeWithTag(AddTags.destination(1)).performClick()
        compose.runOnIdle { assertEquals("$CARD/Music", add.model.state.value.savePath) }
        compose.onNodeWithTag(AddTags.DESTINATION_SHEET).assertDoesNotExist()
    }

    @Test fun selectingAResultHandsItToTheCallback() {
        val chosen = mutableListOf<SearchResult>()
        val state = searchState(SearchPhase.Done, 4)
        compose.setContent { SearchHost(state, dark = false, onSelect = { chosen += it }) }
        compose.onNodeWithTag(SearchTags.RESULTS).performScrollToNode(hasTestTag(SearchTags.result(2)))
        compose.onNodeWithTag(SearchTags.result(2)).performClick()
        assertEquals(listOf(visibleResults(state)[2].result), chosen)
    }

    @Test fun whilePreparingRowsAndSearchAreDisabled() {
        val chosen = mutableListOf<SearchResult>()
        val state = searchState(SearchPhase.Done, 4)
        compose.setContent { SearchHost(state.copy(preparing = state.results[0]), dark = false, onSelect = { chosen += it }) }
        compose.onNodeWithTag(SearchTags.result(1)).assertIsNotEnabled().performClick()
        compose.onNodeWithTag(SearchTags.RUN).assertIsNotEnabled()
        assertEquals(emptyList<SearchResult>(), chosen)
    }

    @Test fun stopAsksTheControllerToStop() {
        var stopped = 0
        compose.setContent { SearchHost(searchState(SearchPhase.Running, 2), dark = false, actions = SearchActions(stop = { stopped++ })) }
        compose.onNodeWithTag(SearchTags.STOP).performClick()
        assertEquals(1, stopped)
    }

    @Test fun refreshRerunsACachedSearch() {
        var refreshed = 0
        val state = searchState(SearchPhase.Done, 2).copy(cachedAgeMs = 30_000)
        compose.setContent { SearchHost(state, dark = false, actions = SearchActions(refresh = { refreshed++ })) }
        compose.onNodeWithText("Results from moments ago · 2 results").assertExists()
        compose.onNodeWithTag(SearchTags.REFRESH).performClick()
        assertEquals(1, refreshed)
    }

    @Test fun filterChipsHandTheDataLayerFilters() {
        val chosen = mutableListOf<SearchFilters>()
        compose.setContent { SearchHost(searchState(SearchPhase.Done, 3), dark = false, actions = SearchActions(setFilters = { chosen += it })) }
        compose.onNodeWithTag(SearchTags.HIDE_ZERO_SEEDS).performScrollTo().performClick()
        compose.onNodeWithTag(SearchTags.MINIMUM_SIZE).performScrollTo().performClick()
        compose.onNodeWithTag(SearchTags.minimumSize(MINIMUM_SIZES[2])).performClick()
        assertEquals(listOf(SearchFilters(hideZeroSeeders = true), SearchFilters(minimumSizeBytes = MINIMUM_SIZES[2])), chosen)
    }
}
