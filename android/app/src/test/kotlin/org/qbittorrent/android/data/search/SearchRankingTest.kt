// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.qbittorrent.android.api.endpoints.SearchCategory
import org.qbittorrent.android.api.endpoints.SearchPlugin
import org.qbittorrent.android.api.endpoints.SearchResult

class SearchRankingTest {
    @Test fun scoreNormalizesDiacriticsAndSeparatorsAndWeightsExactTokens() {
        val query = "Café Café S01E01 2024"
        assertEquals(7, queryMatchScore(query, "CAFE_S01E01.2024"))
        assertEquals(3, queryMatchScore(query, "Cafe.S01E02-2024"))
        assertEquals(1, queryMatchScore("Straße", "STRASSE"))
        assertEquals(0, queryMatchScore(query, "Cafeteria-as01e01-20244"))
    }

    @Test fun orderUsesMatchThenSeedsThenKnownPositiveSizeAndInputOrder() {
        val rows = listOf(
            row("first miss", 1, 80),
            row("match unknown", 90, -1),
            row("match unknown size", -1, 0),
            row("match with size", 1, 0),
            row("match malformed seeds", 1, -3),
        )
        val ranked = rankSearchResults("match", rows).map { it.result }
        assertEquals(listOf(rows[3], rows[2], rows[1], rows[4], rows[0]), ranked)
        assertEquals(rows.first(), rankSearchResults("match", rows, sortBySeeds = true).first().result)
    }

    @Test fun groupsHexBase32AndHybridMagnetsAndKeepsBestSeededCopy() {
        val v1 = "00112233445566778899aabbccddeeff00112233"
        val v2 = "a".repeat(64)
        val first = row("original", 0, 2, "alpha", "magnet:?XT.1=urn%3Abtih%3A$v1")
        val hybrid = row("hybrid", 42, 10, "beta",
            "magnet:?xt=urn:btih:AAISEM2EKVTHPCEZVK54ZXPO74ABCIRT&xt=urn:btmh:1220$v2")
        val best = row("alternate name", -1, 22, "gamma", "magnet:?xt=urn:btmh:1220$v2")
        val sameProvider = hybrid.copy(nbSeeders = 3)
        val group = rankSearchResults("original", listOf(first, best, hybrid, sameProvider)).single()
        assertEquals(best, group.result)
        assertEquals(listOf("alpha", "beta"), group.otherProviders)
    }

    @Test fun nameFallbackUsesSizesWithinOnePercentAndDoesNotMergeConflictingHashes() {
        val left = row("Café.Show", 9900, 5, "alpha", "magnet:?xt=urn:btih:${"a".repeat(40)}")
        val right = row("Café_Show", 10000, 6, "beta", "magnet:?xt=urn:btih:${"b".repeat(40)}")
        val strongest = row("Cafe Show", 10000, 7, "gamma")
        val different = row("Cafe.Show", 10102, 1, "delta")
        val unknown = row("Cafe Show", -1, 2, "epsilon")
        val groups = rankSearchResults("cafe", listOf(left, right, strongest, different, unknown))
        assertEquals(listOf(strongest, left, unknown, different), groups.map { it.result })
        assertEquals(listOf("beta"), groups.first().otherProviders)
        assertEquals(2, rankSearchResults("cafe", listOf(left, strongest.copy(fileSize = 10001))).size)
        assertEquals(1, rankSearchResults("cafe", listOf(left, strongest)).size)
    }

    @Test fun filtersCanHideKnownZerosAndRequireAPositiveSizeWithoutHidingUnknownSeeds() {
        val rows = listOf(row("zero", 100, 0), row("unknown", 100, -1),
            row("small", 99, 1), row("unsized", 0, 2))
        assertEquals(4, rankSearchResults("", rows).size)
        val ranked = rankSearchResults("", rows, SearchFilters(hideZeroSeeders = true, minimumSizeBytes = 100))
        assertEquals(listOf(rows[1]), ranked.map { it.result })
    }

    @Test fun categoriesComeFromApplicableEnabledProviders() {
        val all = SearchCategory("all", "All")
        val software = SearchCategory("software", "Software")
        val film = SearchCategory("movies", "Movies")
        val anime = SearchCategory("anime", "Anime")
        val plugins = listOf(
            SearchPlugin("first", "First", true, listOf(all, software)),
            SearchPlugin("second", "Second", true, listOf(all, software, film)),
            SearchPlugin("third", "Third", false, listOf(anime)),
        )
        assertEquals(listOf(film, software), searchCategories(plugins, "enabled"))
        assertEquals(listOf(software), searchCategories(plugins, "first"))
        assertFalse(searchCategories(plugins, "enabled").contains(anime))
    }

    private fun row(name: String, bytes: Long, seeds: Long, provider: String = "fixture", url: String = "") =
        SearchResult(name, url, bytes, seeds, -1, provider, "")
}
