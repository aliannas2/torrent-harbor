// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.settings

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.qbittorrent.android.data.SETTINGS_KEYS
import org.qbittorrent.android.data.SettingsRepository

// Synthetic app/preferences subset shaped like pinned qBittorrent 5.3.0 appcontroller.cpp; not captured, no engine.
internal val fixturePrefs = Json.parseToJsonElement("""{"dl_limit":0,"up_limit":102400,"alt_dl_limit":10240,"alt_up_limit":10240,
    "scheduler_enabled":false,"schedule_from_hour":8,"schedule_from_min":0,"schedule_to_hour":20,"schedule_to_min":0,
    "scheduler_days":0,"queueing_enabled":true,"max_active_downloads":3,"max_active_uploads":3,"max_active_torrents":5,
    "max_ratio_enabled":true,"max_ratio":2,"max_seeding_time_enabled":false,"max_seeding_time":-1,
    "max_inactive_seeding_time_enabled":false,"max_inactive_seeding_time":-1,"share_limits_mode":"MatchAny",
    "max_ratio_act":0,"dht":true,"pex":true,"lsd":true,"encryption":0,"anonymous_mode":false}""").jsonObject

/** Records every write and read; reads return the stored values after earlier writes. */
internal class RecordingSettings(var store: JsonObject = fixturePrefs, override val fixture: Boolean = false) : SettingsRepository {
    val writes = mutableListOf<JsonObject>()
    var reads = 0
    override suspend fun read(): JsonObject { reads++; return JsonObject(store.filterKeys { it in SETTINGS_KEYS }) }
    override suspend fun write(changes: JsonObject) { writes += changes; store = JsonObject(store + changes) }
}
