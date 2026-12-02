// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.search

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.qbittorrent.android.R
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.endpoints.SearchApi
import org.qbittorrent.android.api.endpoints.SearchPlugin
import org.qbittorrent.android.api.endpoints.SearchResult
import org.qbittorrent.android.data.search.SearchFilters
import org.qbittorrent.android.data.search.rankSearchResults
import org.qbittorrent.android.data.search.searchCategories
import org.qbittorrent.android.ui.common.formatBytes

@Composable
fun SearchScreen(api: SearchApi, openPlugins: () -> Unit, select: suspend (SearchResult) -> Unit) {
    val focus = LocalFocusManager.current
    var plugins by remember(api) { mutableStateOf<List<SearchPlugin>?>(null) }
    var loadError by remember(api) { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var provider by rememberSaveable { mutableStateOf("enabled") }
    var category by rememberSaveable { mutableStateOf("all") }
    var sortSeeds by rememberSaveable { mutableStateOf(false) }
    var hideZeroSeeders by rememberSaveable { mutableStateOf(false) }
    var minimumSize by rememberSaveable { mutableLongStateOf(0L) }
    var request by remember(api) { mutableStateOf<SearchRequest?>(null) }
    var results by remember(api) { mutableStateOf(emptyList<SearchResult>()) }
    var running by remember(api) { mutableStateOf(false) }
    var searchError by remember(api) { mutableStateOf(false) }

    var selected by remember(api) { mutableStateOf<SearchResult?>(null) }
    var downloadError by remember(api) { mutableStateOf<ApiError?>(null) }
    LaunchedEffect(selected) {
        val item = selected ?: return@LaunchedEffect
        try { select(item) }
        catch (error: ApiError) { downloadError = error }
        finally { selected = null }
    }

    LaunchedEffect(api) {
        try {
            val enabled = api.plugins().filter { it.enabled }
            if (provider != "enabled" && enabled.none { it.name == provider }) {
                provider = "enabled"
                category = "all"
            }
            plugins = enabled
        }
        catch (_: ApiError) { loadError = true }
    }
    LaunchedEffect(request) {
        val current = request ?: return@LaunchedEffect
        running = true
        searchError = false
        results = emptyList()
        var job: Int? = null
        try {
            withTimeout(45_000) {
                val id = api.start(current.query, current.category, current.provider)
                job = id
                do {
                    val page = api.results(id, results.size)
                    results = results + page.results
                    if (page.status == "Running" && results.size >= page.total) delay(500)
                } while (results.size < 5000 && (page.status == "Running" || results.size < page.total))
            }
        } catch (_: ApiError) { searchError = true }
          catch (_: TimeoutCancellationException) { searchError = true }
        finally {
            job?.let { id ->
                withContext(NonCancellable) {
                    try { api.delete(id) } catch (_: ApiError) { }
                }
            }
            running = false
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            TextButton(onClick = openPlugins) { Text(stringResource(R.string.plugins_title)) }
        }
        OutlinedTextField(query, { query = it }, label = { Text(stringResource(R.string.search_query)) },
            singleLine = true, modifier = Modifier.fillMaxWidth().testTag("provider-query"))
        val enabled = plugins.orEmpty()
        if (enabled.size > 1) {
            SearchChoice(enabled.associate { it.name to it.fullName } +
                ("enabled" to stringResource(R.string.search_all_providers)), provider) {
                provider = it
                category = "all"
            }
        }
        val categories = searchCategories(enabled, provider).associate { it.id to it.name }
        val effectiveCategory = category.takeIf { it in categories } ?: "all"
        if (categories.isNotEmpty()) {
            SearchChoice(mapOf("all" to stringResource(R.string.search_all_categories)) + categories,
                effectiveCategory, Modifier.testTag("search.category")) { category = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                focus.clearFocus()
                downloadError = null
                request = SearchRequest(query.trim(), effectiveCategory, provider)
            },
                enabled = !running && selected == null && enabled.isNotEmpty() && query.isNotBlank(), modifier = Modifier.testTag("run-search")) {
                Text(stringResource(R.string.provider_search))
            }
            FilterChip(sortSeeds, { sortSeeds = !sortSeeds }, { Text(stringResource(R.string.search_sort_seeds)) })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(hideZeroSeeders, { hideZeroSeeders = !hideZeroSeeders },
                { Text(stringResource(R.string.search_hide_zero_seeds)) },
                modifier = Modifier.testTag("search.hide_zero_seeds"))
            val sizes = listOf(100L * 1024 * 1024, 1024L * 1024 * 1024)
            val sizeChoices = mapOf("0" to stringResource(R.string.search_any_size)) +
                sizes.associate { it.toString() to stringResource(R.string.search_minimum_size, formatBytes(it)) }
            SearchChoice(sizeChoices, minimumSize.toString(), Modifier.testTag("search.minimum_size")) {
                minimumSize = it.toLong()
            }
        }
        val visible = remember(request, results, hideZeroSeeders, minimumSize, sortSeeds) {
            rankSearchResults(request?.query.orEmpty(), results,
                SearchFilters(hideZeroSeeders, minimumSize), sortBySeeds = sortSeeds)
        }
        when {
            loadError || searchError -> Text(stringResource(R.string.search_failed), color = MaterialTheme.colorScheme.error)
            running -> Text(stringResource(R.string.search_running))
            plugins?.isEmpty() == true -> Text(stringResource(R.string.search_no_providers))
            request != null && results.isEmpty() -> Text(stringResource(R.string.search_no_results))
            request != null && visible.isEmpty() -> Text(stringResource(R.string.search_no_filter_matches))
        }
        if (selected != null) Text(stringResource(R.string.search_preparing_download))
        downloadError?.let { error ->
            Text((error as? ApiError.SearchDownload)?.providerMessage
                ?: stringResource(R.string.search_prepare_failed), color = MaterialTheme.colorScheme.error)
        }
        val providerNames = enabled.associate { it.name to it.fullName }
        LazyColumn {
            itemsIndexed(visible) { index, ranked ->
                val item = ranked.result
                val providers = listOf(item.engineName.ifBlank { item.siteUrl }) + ranked.otherProviders
                val providerName = providers.filter { it.isNotBlank() }.joinToString { providerNames[it] ?: it }
                val unknown = stringResource(R.string.search_unknown)
                OutlinedCard(
                    onClick = {
                        downloadError = null
                        selected = item
                    },
                    enabled = selected == null,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp).testTag("search.result.$index"),
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(item.fileName, style = MaterialTheme.typography.titleMedium)
                        Text(providerName)
                        Text(if (item.fileSize > 0) formatBytes(item.fileSize) else unknown)
                        Text(stringResource(R.string.search_counts,
                            item.nbSeeders.takeIf { it >= 0 }?.toString() ?: unknown,
                            item.nbLeechers.takeIf { it >= 0 }?.toString() ?: unknown))
                    }
                }
            }
        }
    }
}

private class SearchRequest(val query: String, val category: String, val provider: String)

@Composable
private fun SearchChoice(
    options: Map<String, String>, selection: String, modifier: Modifier = Modifier, choose: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = modifier) { Text(options[selection].orEmpty()) }
        DropdownMenu(open, { open = false }) {
            options.forEach { (id, label) ->
                DropdownMenuItem({ Text(label) }, { open = false; choose(id) })
            }
        }
    }
}
