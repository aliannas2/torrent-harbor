// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.search

import org.qbittorrent.android.api.endpoints.SearchResult

/**
 * In-memory recent search results (F3), never persisted. The same query, category and provider set
 * within [ttlMs] reuse the rows. Times come from the caller's monotonic clock.
 */
class RecentSearches(private val ttlMs: Long = TTL_MS, private val capacity: Int = CAPACITY) {
    data class Key(val query: String, val category: String, val providers: Set<String>)

    /** [complete] is false when the search stopped at the soft cap with the rows so far. */
    data class Entry(val rows: List<SearchResult>, val at: Long, val complete: Boolean)

    private val entries = LinkedHashMap<Key, Entry>()

    @Synchronized fun get(key: Key, now: Long): Entry? {
        val entry = entries[key] ?: return null
        if (now - entry.at >= ttlMs) { entries.remove(key); return null }
        return entry
    }

    @Synchronized fun put(key: Key, rows: List<SearchResult>, complete: Boolean, now: Long) {
        entries.remove(key)
        entries[key] = Entry(rows, now, complete)
        entries.keys.removeAll { entries.getValue(it).at <= now - ttlMs }
        while (entries.size > capacity) entries.remove(entries.keys.first())
    }

    companion object {
        const val TTL_MS = 5 * 60_000L
        const val CAPACITY = 6

        /** Case and surrounding spaces do not change a search; the provider set is unordered. */
        fun key(query: String, category: String, providers: Set<String>) = Key(query.trim().lowercase(), category, providers.toSet())

        /** Process-wide cache, so leaving and reopening Search within five minutes still hits. */
        val shared = RecentSearches()
    }
}
