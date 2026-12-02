// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.api

// Deliberately omit server bodies, URLs, keys and exception causes from diagnostics.
sealed class ApiError(message: String) : Exception(message) {
    data object Unauthorized : ApiError("Engine authentication required")
    data object Forbidden : ApiError("Engine access denied; reconnect required")
    data object NotFound : ApiError("Engine resource not found")
    data object Conflict : ApiError("Engine rejected conflicting operation")
    data object BadRequest : ApiError("Engine rejected input")
    data object EngineDown : ApiError("Engine unavailable")
    data object Parse : ApiError("Invalid engine response")
    data object Io : ApiError("Engine connection failed")
    /** Display-only diagnostic from the local search downloader. */
    class SearchDownload(val providerMessage: String) : ApiError("Search plugin download failed")
    class Http(val status: Int) : ApiError("Engine HTTP error $status")
}
