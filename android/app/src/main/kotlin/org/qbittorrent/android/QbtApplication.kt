// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import android.app.Application
import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.api.endpoints.AppApi
import org.qbittorrent.android.api.endpoints.SyncApi
import org.qbittorrent.android.api.endpoints.TorrentsApi
import org.qbittorrent.android.api.endpoints.TransferApi
import org.qbittorrent.android.data.AddTorrentRepository
import org.qbittorrent.android.data.ApiAddTorrentRepository
import org.qbittorrent.android.data.ApiDetailsRepository
import org.qbittorrent.android.data.ApiSettingsRepository
import org.qbittorrent.android.data.ApiTorrentRepository
import org.qbittorrent.android.data.SyncRepository
import org.qbittorrent.android.data.TorrentStaging
import org.qbittorrent.android.data.TransferBackend
import org.qbittorrent.android.data.fixtureTransferBackend
import org.qbittorrent.android.engine.Credentials
import org.qbittorrent.android.engine.EngineFailure
import org.qbittorrent.android.engine.EngineController
import java.io.File

// Lazy: the :engine process does not construct the UI graph.
class QbtApplication : Application() {
    val engineController by lazy { EngineController(this) }
    private val credentials by lazy { Credentials(this) }

    /** Null except in the labelled fakeEngine flavor. */
    val fixtureTransfers: TransferBackend? by lazy { fixtureTransferBackend(this) }

    /** Private copies of imported `.torrent` files (UI-4); never shared or exported. */
    val torrentStaging by lazy { TorrentStaging(File(cacheDir, "import")) }

    /** App-owned save roots offered by the add screen; matches EngineService's download directory. */
    val savePaths: List<String> get() = listOf(File(filesDir.canonicalFile, "downloads").path)

    private fun client(port: Int) = QbtApiClient(port) { try { credentials.read() } catch (_: EngineFailure) { null } }

    fun liveAdd(port: Int): AddTorrentRepository = client(port).let { ApiAddTorrentRepository(TorrentsApi(it), AppApi(it)) }

    /** Loopback Web API session for a RUNNING engine; an unreadable key surfaces as Unauthorized. */
    fun liveTransfers(port: Int): TransferBackend {
        val client = client(port)
        val torrents = TorrentsApi(client)
        val sync = SyncApi(client)
        val transfer = TransferApi(client)
        return TransferBackend(SyncRepository(sync::maindata), ApiTorrentRepository(torrents, transfer),
            ApiDetailsRepository(torrents, sync, transfer), ApiSettingsRepository(AppApi(client)), fixture = false)
    }
}
