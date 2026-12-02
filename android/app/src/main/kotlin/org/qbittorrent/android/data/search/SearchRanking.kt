// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.search

import java.net.URLDecoder
import java.text.Normalizer
import org.qbittorrent.android.api.endpoints.SearchCategory
import org.qbittorrent.android.api.endpoints.SearchPlugin
import org.qbittorrent.android.api.endpoints.SearchResult

data class SearchFilters(
    val hideZeroSeeders: Boolean = false,
    val minimumSizeBytes: Long = 0,
)

data class RankedSearchResult(val result: SearchResult, val otherProviders: List<String>)

private val marks = Regex("\\p{M}+")
private val words = Regex("[\\p{L}\\p{N}]+")
private val episode = Regex("s[0-9]{2,}e[0-9]{2,}")
private val year = Regex("(?:19|20)[0-9]{2}")
private val exactTopic = Regex("xt(?:\\.[0-9]*)?", RegexOption.IGNORE_CASE)
private val v1Hex = Regex("[a-f0-9]{40}")
private val v1Base32 = Regex("[a-z2-7]{32}")
private val v2Topic = Regex("1220[a-f0-9]{64}")
private const val base32 = "abcdefghijklmnopqrstuvwxyz234567"
private const val hex = "0123456789abcdef"

private fun tokens(text: String): List<String> {
    val folded = Normalizer.normalize(text, Normalizer.Form.NFKD).uppercase().lowercase()
    return words.findAll(marks.replace(folded, "")).map { it.value }.toList()
}

private fun queryWeights(query: String): Map<String, Int> = tokens(query).associateWith {
    when {
        episode.matches(it) -> 4
        year.matches(it) -> 2
        else -> 1
    }
}

private fun score(weights: Map<String, Int>, title: Collection<String>): Int =
    title.toSet().sumOf { weights[it] ?: 0 }

fun queryMatchScore(query: String, title: String): Int = score(queryWeights(query), tokens(title))

/** Search results have no category field. Apply the category through SearchApi.start. */
fun searchCategories(plugins: List<SearchPlugin>, provider: String): List<SearchCategory> =
    plugins.asSequence()
        .filter { it.enabled && (provider == "enabled" || it.name == provider) }
        .flatMap { it.supportedCategories.asSequence() }
        .filter { it.id != "all" }
        .distinctBy { it.id }
        .sortedBy { it.name }
        .toList()

fun rankSearchResults(
    query: String,
    results: List<SearchResult>,
    filters: SearchFilters = SearchFilters(),
    sortBySeeds: Boolean = false,
): List<RankedSearchResult> {
    val weights = queryWeights(query)
    val relevance = compareByDescending<Candidate> { it.matchScore }.then(copyOrder)
    val order = if (sortBySeeds) {
        compareByDescending<Candidate> { it.seeders }.then(relevance)
    } else {
        relevance
    }
    return groupDuplicates(results.mapIndexed { index, row ->
        val name = tokens(row.fileName)
        Candidate(index, row, name, score(weights, name))
    })
        .filter { group ->
            val row = group.best.row
            (!filters.hideZeroSeeders || row.nbSeeders != 0L) &&
                (filters.minimumSizeBytes <= 0 || row.fileSize >= filters.minimumSizeBytes)
        }
        .sortedWith { first, second -> order.compare(first.best, second.best) }
        .map { group ->
            RankedSearchResult(group.best.row, (group.providers - group.best.provider).sorted())
        }
}

private data class Candidate(
    val index: Int,
    val row: SearchResult,
    val name: List<String>,
    val matchScore: Int,
) {
    val seeders = row.nbSeeders.coerceAtLeast(-1)
    val provider = row.engineName.ifBlank { row.siteUrl }
}

private val copyOrder = compareByDescending<Candidate> { it.seeders }
    .thenByDescending { it.row.fileSize > 0 }
    .thenBy { it.index }

private class DuplicateGroup(var best: Candidate) {
    val providers = mutableSetOf<String>()

    fun add(candidate: Candidate) {
        if (candidate.provider.isNotBlank()) providers += candidate.provider
        if (copyOrder.compare(candidate, best) < 0) best = candidate
    }
}

private data class SizeAnchor(val bytes: Long, val group: DuplicateGroup)

private fun groupDuplicates(candidates: List<Candidate>): List<DuplicateGroup> {
    val sorted = candidates.sortedWith(copyOrder)
    val hashes = sorted.map { magnetHashes(it.row.fileUrl) }
    val parents = IntArray(sorted.size) { it }
    val firstByHash = mutableMapOf<String, Int>()

    fun root(index: Int): Int {
        var current = index
        while (parents[current] != current) {
            parents[current] = parents[parents[current]]
            current = parents[current]
        }
        return current
    }

    // A hybrid magnet joins results sharing either of its infohashes.
    hashes.forEachIndexed { index, topics ->
        topics.forEach { hash ->
            firstByHash.putIfAbsent(hash, index)?.let { previous ->
                val first = root(previous)
                val second = root(index)
                parents[maxOf(first, second)] = minOf(first, second)
            }
        }
    }

    val byRoot = mutableMapOf<Int, DuplicateGroup>()
    val byName = mutableMapOf<List<String>, MutableList<SizeAnchor>>()

    fun addAnchor(candidate: Candidate, group: DuplicateGroup) {
        if (candidate.name.isNotEmpty() && candidate.row.fileSize > 0) {
            byName.getOrPut(candidate.name) { mutableListOf() }
                .add(SizeAnchor(candidate.row.fileSize, group))
        }
    }

    sorted.forEachIndexed { index, candidate ->
        if (hashes[index].isNotEmpty()) {
            val group = byRoot.getOrPut(root(index)) { DuplicateGroup(candidate) }
            group.add(candidate)
            addAnchor(candidate, group)
        }
    }

    val groups = byRoot.values.toMutableList()
    sorted.forEachIndexed { index, candidate ->
        if (hashes[index].isEmpty()) {
            val size = candidate.row.fileSize
            val match = if (size > 0) byName[candidate.name]?.firstOrNull { anchor ->
                val largest = maxOf(size, anchor.bytes)
                largest - minOf(size, anchor.bytes) <= largest / 100
            } else null
            val group = match?.group ?: DuplicateGroup(candidate).also {
                groups += it
                addAnchor(candidate, it)
            }
            group.add(candidate)
        }
    }
    return groups
}

private fun magnetHashes(link: String): Set<String> {
    if (!link.startsWith("magnet:?", ignoreCase = true)) return emptySet()
    return link.substring(8).substringBefore('#').split('&').asSequence()
        .filter { exactTopic.matches(it.substringBefore('=')) }
        .mapNotNull { param ->
            try {
                URLDecoder.decode(param.substringAfter('=', ""), "UTF-8").lowercase()
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        .mapNotNull { topic ->
            val digest = topic.substringAfterLast(':')
            when (topic.substringBeforeLast(':')) {
                "urn:btih" -> when {
                    v1Hex.matches(digest) -> "v1:$digest"
                    v1Base32.matches(digest) -> "v1:${base32ToHex(digest)}"
                    else -> null
                }
                "urn:btmh" -> digest.takeIf(v2Topic::matches)?.let { "v2:${it.drop(4)}" }
                else -> null
            }
        }
        .toSet()
}

private fun base32ToHex(value: String): String = buildString(40) {
    var buffer = 0
    var bits = 0
    for (char in value) {
        buffer = (buffer shl 5) or base32.indexOf(char)
        bits += 5
        if (bits >= 8) {
            bits -= 8
            val byte = (buffer shr bits) and 0xff
            append(hex[byte shr 4])
            append(hex[byte and 0xf])
        }
    }
}
