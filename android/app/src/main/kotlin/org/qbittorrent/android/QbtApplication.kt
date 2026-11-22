// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import android.app.Application
import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.api.endpoints.SyncApi
import org.qbittorrent.android.api.endpoints.TorrentsApi
import org.qbittorrent.android.api.endpoints.TransferApi
import org.qbittorrent.android.data.ApiTorrentRepository
import org.qbittorrent.android.data.SyncRepository
import org.qbittorrent.android.data.TransferBackend
import org.qbittorrent.android.data.fixtureTransferBackend
import org.qbittorrent.android.engine.Credentials
import org.qbittorrent.android.engine.EngineFailure
import org.qbittorrent.android.engine.EngineController

// Lazy: the :engine process does not construct the UI graph.
class QbtApplication : Application() {
    val engineController by lazy { EngineController(this) }
    private val credentials by lazy { Credentials(this) }

    /** Null except in the labelled fakeEngine flavor. */
    val fixtureTransfers: TransferBackend? by lazy { fixtureTransferBackend(this) }

    /** Loopback Web API session for a RUNNING engine; an unreadable key surfaces as Unauthorized. */
    fun liveTransfers(port: Int): TransferBackend {
        val client = QbtApiClient(port) { try { credentials.read() } catch (_: EngineFailure) { null } }
        return TransferBackend(SyncRepository(SyncApi(client)::maindata),
            ApiTorrentRepository(TorrentsApi(client), TransferApi(client)), fixture = false)
    }
}
