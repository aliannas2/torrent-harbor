// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.api.endpoints
import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.api.model.*

/** synccontroller.cpp: independent rid streams for main data and each torrent's peers. */
class SyncApi(private val client: QbtApiClient) {
    suspend fun maindata(rid: Int): MainData = client.decode(client.get("sync", "maindata", mapOf("rid" to rid.toString())))
    suspend fun torrentPeers(hash: String, rid: Int): TorrentPeers = client.decode(client.get("sync", "torrentPeers", mapOf("hash" to hash, "rid" to rid.toString())))
}
