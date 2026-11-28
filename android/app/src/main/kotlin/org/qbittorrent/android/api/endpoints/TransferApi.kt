// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.api.endpoints
import org.qbittorrent.android.api.*
import org.qbittorrent.android.api.model.TransferInfo

/** transfercontroller.cpp: alternative speed mode is plain text 0/1, not JSON Boolean. */
class TransferApi(private val client: QbtApiClient) {
    suspend fun info(): TransferInfo = client.decode(client.get("transfer", "info"))
    suspend fun speedLimitsMode(): Boolean = when (client.text("transfer", "speedLimitsMode")) {
        "0" -> false; "1" -> true; else -> throw ApiError.Parse
    }
    suspend fun toggleSpeedLimitsMode() { client.post("transfer", "toggleSpeedLimitsMode") }
    suspend fun setSpeedLimitsMode(enabled: Boolean) { client.post("transfer", "setSpeedLimitsMode", mapOf("mode" to if (enabled) "1" else "0")) }
    suspend fun pauseSession(networkPolicy: Boolean = false) {
        client.post("transfer", "pauseSession", holdParameters(networkPolicy))
    }
    suspend fun resumeSession(networkPolicy: Boolean = false) {
        client.post("transfer", "resumeSession", holdParameters(networkPolicy))
    }
    private fun holdParameters(networkPolicy: Boolean) =
        if (networkPolicy) mapOf("networkPolicy" to "true") else emptyMap()
    suspend fun banPeers(peers: List<String>) { client.post("transfer", "banPeers", mapOf("peers" to peers.joinToString("|"))) }
}
