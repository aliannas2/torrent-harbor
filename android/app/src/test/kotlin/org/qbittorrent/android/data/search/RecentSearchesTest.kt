// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.qbittorrent.android.api.endpoints.SearchResult

private fun row(n: Int) = SearchResult("FIXTURE $n", "magnet:?xt=urn:btih:${n.toString().padStart(40, '0')}", 1L, 1, 1, "alpha", "")

class RecentSearchesTest {
    @Test fun sameSearchWithinFiveMinutesHitsAndExpiresAfter() {
        val cache = RecentSearches()
        cache.put(RecentSearches.key("Harbor Lights", "all", setOf("b", "a")), listOf(row(1)), complete = true, now = 1_000)
        val hit = cache.get(RecentSearches.key("  harbor lights ", "all", setOf("a", "b")), now = 1_000 + RecentSearches.TTL_MS - 1)
        assertEquals(RecentSearches.Entry(listOf(row(1)), 1_000, true), hit)
        assertNull("other category", cache.get(RecentSearches.key("harbor lights", "movies", setOf("a", "b")), 1_000))
        assertNull("other providers", cache.get(RecentSearches.key("harbor lights", "all", setOf("a")), 1_000))
        assertNull("expired", cache.get(RecentSearches.key("harbor lights", "all", setOf("a", "b")), 1_000 + RecentSearches.TTL_MS))
    }

    @Test fun storingAgainReplacesAndTheOldestIsDroppedPastCapacity() {
        val cache = RecentSearches(capacity = 2)
        val keys = (1..3).map { RecentSearches.key("q$it", "all", emptySet()) }
        cache.put(keys[0], listOf(row(1)), complete = false, now = 0)
        cache.put(keys[0], emptyList(), complete = true, now = 5)
        assertEquals(RecentSearches.Entry(emptyList(), 5, true), cache.get(keys[0], 5))
        cache.put(keys[1], listOf(row(2)), complete = true, now = 6)
        cache.put(keys[2], listOf(row(3)), complete = true, now = 7)
        assertNull(cache.get(keys[0], 7))
        assertEquals(listOf(row(3)), cache.get(keys[2], 7)?.rows)
    }
}
