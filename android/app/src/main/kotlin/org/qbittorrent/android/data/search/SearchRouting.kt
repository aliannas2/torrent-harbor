// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.search

import org.qbittorrent.android.api.endpoints.SearchPlugin

/**
 * Which enabled providers a search runs on, by category (F3). The engine still applies the category:
 * nova2 skips a plugin whose `supported_categories` lacks it, so routing only narrows the plugin set.
 */
object SearchRouting {
    const val ANIME = "anime"

    /** Plugins that index only anime: used for the Anime category, elsewhere only when the user picks them. */
    val ANIME_ONLY = setOf("animetosho", "nekobt", "nyaasi")

    fun isAnimeOnly(name: String) = name in ANIME_ONLY

    /**
     * Providers for [category]; [chosen] empty means every enabled provider. Picks that are no longer enabled are ignored. Never empty while one is enabled.
     * - Anime: the anime-only providers among those chosen or enabled; otherwise those offering the anime category.
     * - Any other category with no explicit choice: anime-only providers are left out (Movies keeps YTS).
     * - An explicit choice is kept as picked outside Anime.
     */
    fun providers(plugins: List<SearchPlugin>, category: String, chosen: Set<String>): Set<String> {
        val enabled = plugins.filter { it.enabled }
        val names = enabled.mapTo(mutableSetOf()) { it.name }
        val picked = chosen intersect names
        val pool = picked.ifEmpty { names }
        return when {
            category == ANIME -> (pool intersect ANIME_ONLY).ifEmpty {
                enabled.filter { it.name in pool && it.supportedCategories.any { c -> c.id == ANIME } }.mapTo(mutableSetOf()) { it.name }
            }.ifEmpty { pool }
            picked.isEmpty() -> pool.filterNotTo(mutableSetOf(), ::isAnimeOnly).ifEmpty { pool }
            else -> pool
        }
    }
}
