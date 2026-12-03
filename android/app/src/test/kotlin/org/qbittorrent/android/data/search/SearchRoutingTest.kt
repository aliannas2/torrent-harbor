// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.search

import org.junit.Assert.assertEquals
import org.junit.Test
import org.qbittorrent.android.api.endpoints.SearchCategory
import org.qbittorrent.android.api.endpoints.SearchPlugin

/** The PH1 provider set with each plugin's declared categories, trimmed to what routing reads. */
private fun plugin(name: String, vararg categories: String, enabled: Boolean = true) =
    SearchPlugin(name, name, enabled, categories.map { SearchCategory(it, it) })

private val ph1 = listOf(
    plugin("animetosho", "anime"), plugin("nekobt", "anime"), plugin("nyaasi", "anime", "movies", "music", "tv"),
    plugin("bitsearch", "anime", "movies", "tv"), plugin("internetarchive", "movies", "music"),
    plugin("limetorrents", "anime", "movies"), plugin("piratebay", "movies", "music", "tv"),
    plugin("snowfl", "anime", "movies"), plugin("torrentscsv"), plugin("yts", "movies"),
)
private val general = setOf("bitsearch", "internetarchive", "limetorrents", "piratebay", "snowfl", "torrentscsv", "yts")

class SearchRoutingTest {
    private fun route(category: String, chosen: Set<String> = emptySet(), plugins: List<SearchPlugin> = ph1) =
        SearchRouting.providers(plugins, category, chosen)

    @Test fun animeSearchesOnlyTheAnimeProviders() {
        assertEquals(setOf("animetosho", "nekobt", "nyaasi"), route("anime"))
        assertEquals("a pick narrows the anime set", setOf("nyaasi"), route("anime", setOf("nyaasi", "piratebay")))
        assertEquals("no anime-only pick: the picked providers that offer Anime", setOf("bitsearch"), route("anime", setOf("bitsearch", "yts")))
        val noAnimeOnly = ph1.filterNot { SearchRouting.isAnimeOnly(it.name) }
        assertEquals(setOf("bitsearch", "limetorrents", "snowfl"), route("anime", plugins = noAnimeOnly))
    }

    @Test fun moviesAndAllLeaveAnimeOnlyProvidersOutUnlessPicked() {
        assertEquals("Movies keeps YTS", general, route("movies"))
        assertEquals(general, route("all"))
        assertEquals(general, route("music"))
        assertEquals("an explicit pick is respected", setOf("nyaasi", "yts"), route("all", setOf("nyaasi", "yts")))
        assertEquals(setOf("nyaasi"), route("tv", setOf("nyaasi")))
    }

    @Test fun neverRoutesToNothingWhileAProviderIsEnabled() {
        val animeOnly = ph1.filter { SearchRouting.isAnimeOnly(it.name) }
        assertEquals("only anime-only providers enabled", setOf("animetosho", "nekobt", "nyaasi"), route("all", plugins = animeOnly))
        assertEquals("a vanished pick falls back to every enabled one", general, route("all", setOf("gone")))
        val disabled = ph1.map { if (it.name == "yts") it.copy(enabled = false) else it }
        assertEquals(general - "yts", route("movies", plugins = disabled))
        assertEquals(emptySet<String>(), route("all", plugins = emptyList()))
    }
}
