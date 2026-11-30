// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import android.app.Application
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.api.endpoints.AppApi
import org.qbittorrent.android.api.endpoints.LogApi
import org.qbittorrent.android.api.endpoints.SyncApi
import org.qbittorrent.android.api.endpoints.SearchApi
import org.qbittorrent.android.api.endpoints.TorrentsApi
import org.qbittorrent.android.api.endpoints.TransferApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.qbittorrent.android.data.AddTorrentRepository
import org.qbittorrent.android.data.AppEventLog
import org.qbittorrent.android.data.NetworkSettings
import org.qbittorrent.android.data.ManagedTrackerSettings
import org.qbittorrent.android.data.DownloadStorage
import org.qbittorrent.android.data.approvedDownloadPath
import org.qbittorrent.android.data.EngineEventRecorder
import org.qbittorrent.android.data.ApiAddTorrentRepository
import org.qbittorrent.android.data.ApiDetailsRepository
import org.qbittorrent.android.data.ApiEngineLogRepository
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
    val networkSettings by lazy { NetworkSettings(this) }
    val managedTrackerSettings by lazy { ManagedTrackerSettings(this) }
    val downloadStorage by lazy { DownloadStorage(this) }
    private val credentials by lazy { Credentials(this) }

    /** Bounded app-event history shown on the Log screen (UI-PLAN 5.8); redacted when recorded. */
    val appEvents by lazy { AppEventLog(File(filesDir, "app-events.jsonl")) }

    /** Process-scoped, so a recreated activity re-observing the same engine state records nothing. */
    val engineEvents by lazy { EngineEventRecorder(appEvents) }

    /** Values that must never appear in copied or shared log text: the current Web API key. */
    suspend fun logSecrets(): List<String> = withContext(Dispatchers.IO) {
        listOfNotNull(try { credentials.read() } catch (_: EngineFailure) { null })
    }

    /** Null except in the labelled fakeEngine flavor. */
    val fixtureTransfers: TransferBackend? by lazy { fixtureTransferBackend(this) }

    /** Private copies of imported `.torrent` files (UI-4); never shared or exported. */
    val torrentStaging by lazy { TorrentStaging(File(cacheDir, "import")) }

    /** App-owned save roots offered by the add screen; matches EngineService's download directory. */
    val savePaths: List<String> get() = downloadStorage.roots().map { it.path }

    private fun client(port: Int) = QbtApiClient(port) { try { credentials.read() } catch (_: EngineFailure) { null } }

    private suspend fun validateDownloadPath(path: String, allowChild: Boolean) = withContext(Dispatchers.IO) {
        if (!approvedDownloadPath(path, savePaths, allowChild)) throw ApiError.BadRequest
    }

    fun liveSearch(port: Int) = SearchApi(client(port))

    fun liveAdd(port: Int): AddTorrentRepository = client(port).let {
        ApiAddTorrentRepository(TorrentsApi(it), AppApi(it)) { path -> validateDownloadPath(path, allowChild = false) }
    }

    /** Loopback Web API session for a RUNNING engine; an unreadable key surfaces as Unauthorized. */
    fun liveTransfers(port: Int): TransferBackend {
        val client = client(port)
        val torrents = TorrentsApi(client)
        val sync = SyncApi(client)
        val transfer = TransferApi(client)
        return TransferBackend(SyncRepository(sync::maindata), ApiTorrentRepository(torrents, transfer),
            ApiDetailsRepository(torrents, sync, transfer) { path -> validateDownloadPath(path, allowChild = true) },
            ApiSettingsRepository(AppApi(client)),
            ApiEngineLogRepository(LogApi(client)), fixture = false)
    }
}
