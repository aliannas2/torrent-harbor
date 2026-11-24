// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.api.endpoints

import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.api.model.LogMessage

/**
 * logcontroller.cpp `mainAction`: each severity flag defaults to true and is parsed with
 * `Utils::String::parseBool` ("true"/"false"); `last_known_id` excludes ids <= it, -1 returns the
 * whole buffer. The four flags are always sent explicitly.
 */
class LogApi(private val client: QbtApiClient) {
    suspend fun main(lastKnownId: Int, normal: Boolean, info: Boolean, warning: Boolean, critical: Boolean): List<LogMessage> =
        client.decode(client.get("log", "main", mapOf("normal" to normal.toString(), "info" to info.toString(),
            "warning" to warning.toString(), "critical" to critical.toString(), "last_known_id" to lastKnownId.toString())))
}
