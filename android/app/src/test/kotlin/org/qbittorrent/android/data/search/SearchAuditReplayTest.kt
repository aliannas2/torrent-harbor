// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.search

import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.qbittorrent.android.api.endpoints.SearchResult

/** Opt-in host replay of search_audit.py captures through the production ranker. */
class SearchAuditReplayTest {
    @Test fun replayAuditThroughProductionRanking() {
        val directory = System.getenv("QBT_SEARCH_AUDIT_DIR")
        assumeNotNull(directory)
        val audit = File(requireNotNull(directory))
        val inputs = Json.decodeFromString<List<Input>>(audit.resolve("ranking-input.json").readText())
        assertEquals(listOf("film", "tv", "linux", "anime", "software", "music"), inputs.map { it.id })
        val report = inputs.associate { input ->
            val ranked = rankSearchResults(input.query, input.results).map { it.result }
            input.id to Comparison(
                before = metrics(input.query, input.results, input.results.size - ranked.size),
                after = metrics(input.query, ranked, 0),
            )
        }
        audit.resolve("ranking-aggregates.json").writeText(Json.encodeToString(report) + "\n")
    }

    private fun metrics(query: String, rows: List<SearchResult>, duplicates: Int): Metrics {
        val fullScore = queryMatchScore(query, query)
        val top = rows.take(10)
        return Metrics(rows.size, rows.count { it.nbSeeders >= 0 }, rows.count { it.nbSeeders == 0L },
            rows.count { it.fileSize <= 0 }, duplicates, top.size,
            top.count { queryMatchScore(query, it.fileName) == fullScore })
    }

    @Serializable private data class Input(val id: String, val query: String, val results: List<SearchResult>)
    @Serializable private data class Comparison(val before: Metrics, val after: Metrics)
    @Serializable private data class Metrics(
        val rows: Int,
        val knownSeeds: Int,
        val zeroSeeds: Int,
        val unknownSize: Int,
        val duplicates: Int,
        val topSampled: Int,
        val topMatched: Int,
    )
}
