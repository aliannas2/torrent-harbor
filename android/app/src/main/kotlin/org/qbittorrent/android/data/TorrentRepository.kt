// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data

import org.qbittorrent.android.api.endpoints.TorrentsApi
import org.qbittorrent.android.api.endpoints.TransferApi

/** Transfer-list actions. Selections are explicit hashes; only the global actions use `all`. */
interface TorrentRepository {
    suspend fun start(hashes: List<String>)
    suspend fun stop(hashes: List<String>)
    suspend fun recheck(hashes: List<String>)
    suspend fun delete(hashes: List<String>, deleteFiles: Boolean)
    suspend fun setCategory(hashes: List<String>, category: String)
    suspend fun setTags(hashes: List<String>, tags: List<String>)
    suspend fun setForceStart(hashes: List<String>, enabled: Boolean)
    suspend fun toggleSequential(hashes: List<String>)
    suspend fun startAll()
    suspend fun stopAll()
    suspend fun toggleAltSpeedLimits()
}

/** torrentscontroller.cpp splits `hashes` on `|`; `all` is reserved for the global actions. */
class ApiTorrentRepository(private val torrents: TorrentsApi, private val transfer: TransferApi) : TorrentRepository {
    private fun join(hashes: List<String>): String {
        require(hashes.isNotEmpty() && hashes.none { it == "all" || '|' in it })
        return hashes.joinToString("|")
    }
    override suspend fun start(hashes: List<String>) = torrents.start(join(hashes))
    override suspend fun stop(hashes: List<String>) = torrents.stop(join(hashes))
    override suspend fun recheck(hashes: List<String>) = torrents.recheck(join(hashes))
    override suspend fun delete(hashes: List<String>, deleteFiles: Boolean) = torrents.delete(join(hashes), deleteFiles)
    override suspend fun setCategory(hashes: List<String>, category: String) = torrents.setCategory(join(hashes), category)
    override suspend fun setTags(hashes: List<String>, tags: List<String>) = torrents.setTags(join(hashes), tags)
    override suspend fun setForceStart(hashes: List<String>, enabled: Boolean) = torrents.setForceStart(join(hashes), enabled)
    override suspend fun toggleSequential(hashes: List<String>) = torrents.toggleSequentialDownload(join(hashes))
    override suspend fun startAll() = torrents.start("all")
    override suspend fun stopAll() = torrents.stop("all")
    override suspend fun toggleAltSpeedLimits() = transfer.toggleSpeedLimitsMode()
}

/** One engine session's transfer data. [fixture] backends exist only in the fakeEngine flavor. */
class TransferBackend(val sync: SyncRepository, val torrents: TorrentRepository, val details: DetailsRepository,
                      val settings: SettingsRepository, val log: EngineLogRepository, val fixture: Boolean)
