// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.api.endpoints

import kotlinx.serialization.Serializable
import org.qbittorrent.android.api.QbtApiClient

@Serializable
data class SearchCategory(val id: String, val name: String)

@Serializable
data class SearchPlugin(val name: String, val fullName: String, val enabled: Boolean,
                        val supportedCategories: List<SearchCategory> = emptyList(),
                        val url: String = "", val version: String = "")

@Serializable
data class SearchResult(val fileName: String, val fileUrl: String, val fileSize: Long,
                        val nbSeeders: Long, val nbLeechers: Long,
                        val engineName: String, val siteUrl: String)

@Serializable
internal data class SearchJob(val id: Int)

@Serializable
private data class PreparedDownload(val source: String? = null)

@Serializable
data class SearchPage(val status: String, val results: List<SearchResult>, val total: Int)

class SearchApi(private val client: QbtApiClient) {
    suspend fun plugins(): List<SearchPlugin> = client.decode(client.get("search", "plugins"))

    suspend fun start(query: String, category: String, plugins: String): Int =
        client.decode<SearchJob>(client.post("search", "start",
            mapOf("pattern" to query, "category" to category, "plugins" to plugins))).id

    suspend fun results(job: Int, offset: Int): SearchPage = client.decode(client.get("search", "results",
        mapOf("id" to job.toString(), "offset" to offset.toString(), "limit" to "100")))

    suspend fun delete(job: Int) {
        client.post("search", "delete", mapOf("id" to job.toString()))
    }

    /** With [result], starts resolution. With only [requestId], polls an existing request. */
    suspend fun prepareDownload(requestId: String, result: SearchResult? = null): String? {
        val params = buildMap {
            put("requestId", requestId)
            if (result != null) {
                put("torrentUrl", result.fileUrl)
                put("pluginName", result.engineName)
            }
        }
        return client.decode<PreparedDownload>(client.postSearchDownload(params)).source
    }

    suspend fun discardPreparedDownload(requestId: String) {
        client.post("search", "discardPreparedDownload", mapOf("requestId" to requestId))
    }

    suspend fun install(localPath: String) {
        client.post("search", "installPlugin", mapOf("sources" to localPath))
    }

    suspend fun setEnabled(name: String, enabled: Boolean) {
        client.post("search", "enablePlugin", mapOf("names" to name, "enable" to enabled.toString()))
    }

    suspend fun remove(name: String) {
        client.post("search", "uninstallPlugin", mapOf("names" to name))
    }
}
