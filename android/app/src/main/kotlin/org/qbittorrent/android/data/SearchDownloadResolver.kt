// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data

import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.endpoints.SearchApi
import org.qbittorrent.android.api.endpoints.SearchResult

class SearchDownloadResolver(private val api: SearchApi) {
    suspend fun resolve(result: SearchResult, staging: TorrentStaging): AddSource {
        val requestId = UUID.randomUUID().toString()
        var stagedFile: AddSource.File? = null
        var handedOff = false
        try {
            val resolved = try {
                val source = withTimeoutOrNull(35_000) {
                    var candidate = api.prepareDownload(requestId, result)
                    while (candidate == null) {
                        delay(400)
                        candidate = api.prepareDownload(requestId)
                    }
                    candidate
                } ?: throw ApiError.Io
                if (source.startsWith("magnet:", ignoreCase = true)) {
                    (parseTextInput(source) as? InputResult.Accepted)?.source as? AddSource.Magnet
                        ?: throw ApiError.BadRequest
                } else {
                    withContext(Dispatchers.IO) {
                        val staged = staging.adoptPrepared(source) as? TorrentStaging.Result.Staged
                            ?: throw ApiError.Parse
                        AddSource.File(staged.id, sanitizeDisplayName(result.fileName), staged.size)
                            .also { stagedFile = it }
                    }
                }
            } finally {
                withContext(NonCancellable) {
                    withTimeoutOrNull(2_000) {
                        try { api.discardPreparedDownload(requestId) } catch (_: ApiError) { }
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            handedOff = true
            return resolved
        } finally {
            if (!handedOff) stagedFile?.let { staging.delete(it.stagedId) }
        }
    }
}
