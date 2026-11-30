// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.api.endpoints

import kotlinx.serialization.json.*
import org.qbittorrent.android.api.*
import org.qbittorrent.android.api.model.*

/** Source: src/webui/api/appcontroller.cpp at the upstream lock commit. */
class AppApi(private val client: QbtApiClient) {
    suspend fun version() = client.text("app", "version")
    suspend fun webapiVersion(cookieSession: Boolean = false) = client.text("app", "webapiVersion", cookieSession = cookieSession)
    suspend fun buildInfo(): BuildInfo = client.decode(client.get("app", "buildInfo"))
    suspend fun preferences(): Preferences = client.decode(client.get("app", "preferences"))
    /** Untyped `app/preferences` so missing or future keys do not fail a whole screen; callers keep only their subset. */
    suspend fun preferencesJson(): JsonObject = client.decode(client.get("app", "preferences"))
    suspend fun setPreferences(changes: JsonObject) {
        // Native UI may write only its verified subset; no auth/network-security overrides.
        require(changes.keys.all { it in WRITABLE_PREFERENCES })
        client.post("app", "setPreferences", mapOf("json" to changes.toString()))
    }
    suspend fun defaultSavePath() = client.text("app", "defaultSavePath")
    suspend fun setManagedTrackers(urls: List<String>) {
        client.post("app", "setManagedTrackers", mapOf("urls" to urls.joinToString("\n")))
    }
    suspend fun getFreeSpaceAtPath(path: String): Long =
        client.text("app", "getFreeSpaceAtPath", mapOf("path" to path)).toLongOrNull() ?: throw ApiError.Parse
    suspend fun shutdown() { client.post("app", "shutdown") }
    suspend fun rotateAPIKey(): ApiKeyResponse = client.decode(client.post("app", "rotateAPIKey", cookieSession = true))
    companion object {
        const val EXPECTED_API_VERSION = "2.16.2"
        val WRITABLE_PREFERENCES = setOf("dl_limit", "up_limit", "alt_dl_limit", "alt_up_limit",
            "scheduler_enabled", "schedule_from_hour", "schedule_from_min", "schedule_to_hour", "schedule_to_min",
            "scheduler_days", "save_path", "temp_path_enabled", "temp_path", "queueing_enabled",
            "max_active_downloads", "max_active_uploads", "max_active_torrents", "dht", "pex", "lsd", "encryption",
            "anonymous_mode", "max_ratio_enabled", "max_ratio", "max_ratio_act", "max_seeding_time_enabled",
            "max_seeding_time", "max_inactive_seeding_time_enabled", "max_inactive_seeding_time", "share_limits_mode")
    }
}
