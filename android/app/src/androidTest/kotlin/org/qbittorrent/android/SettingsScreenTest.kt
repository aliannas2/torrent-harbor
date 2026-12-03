// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.qbittorrent.android.data.SETTINGS_KEYS
import org.qbittorrent.android.data.SettingsRepository
import org.qbittorrent.android.ui.settings.EnginePage
import org.qbittorrent.android.ui.settings.EngineSettingsScreen
import org.qbittorrent.android.ui.settings.SettingsViewModel
import org.qbittorrent.android.ui.theme.QbtTheme

// Synthetic app/preferences subset shaped like pinned qBittorrent 5.3.0 appcontroller.cpp; not captured, no engine.
private val prefs = Json.parseToJsonElement("""{"dl_limit":0,"up_limit":102400,"alt_dl_limit":10240,"alt_up_limit":10240,
    "scheduler_enabled":false,"schedule_from_hour":8,"schedule_from_min":0,"schedule_to_hour":20,"schedule_to_min":0,
    "scheduler_days":0,"queueing_enabled":true,"max_active_downloads":3,"max_active_uploads":3,"max_active_torrents":5,
    "max_ratio_enabled":true,"max_ratio":2,"max_seeding_time_enabled":false,"max_seeding_time":-1,
    "max_inactive_seeding_time_enabled":false,"max_inactive_seeding_time":-1,"share_limits_mode":"MatchAny",
    "max_ratio_act":0,"dht":true,"pex":true,"lsd":true,"encryption":0,"anonymous_mode":false}""").jsonObject

private class Recording(var store: JsonObject) : SettingsRepository {
    override val fixture = true
    val writes = mutableListOf<JsonObject>()
    var reads = 0
    override suspend fun read(): JsonObject { reads++; return JsonObject(store.filterKeys { it in SETTINGS_KEYS }) }
    override suspend fun write(changes: JsonObject) { writes += changes; store = JsonObject(store + changes) }
}

/** Each engine sub-screen saves only its own edits, then re-reads; Speed and Privacy are covered on device. */
class SettingsScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun fixtureSpeedSavesOnlyChangedKeysAndIsLabelled() {
        val repo = Recording(prefs)
        val vm = SettingsViewModel().apply { bind("fixture", repo) }
        compose.setContent { QbtTheme { EngineSettingsScreen(vm, EnginePage.SPEED, back = {}) } }
        compose.onNodeWithTag("fixture-banner").assertIsDisplayed()
        compose.onNodeWithTag("settings-save").assertIsNotEnabled()
        compose.onNodeWithTag("setting-dl_limit").performTextReplacement("250")
        compose.onNodeWithTag("settings-save").assertIsEnabled().performClick()
        compose.waitUntil(5_000) { repo.writes.isNotEmpty() && repo.reads == 2 }
        assertEquals(listOf(buildJsonObject { put("dl_limit", 256000) }), repo.writes)
        compose.onNodeWithTag("settings-saved").assertIsDisplayed()
        compose.onNodeWithTag("settings-save").assertIsNotEnabled()
    }

    @Test fun privacySavesEncryptionAndDht() {
        val repo = Recording(prefs)
        val vm = SettingsViewModel().apply { bind("fixture", repo) }
        compose.setContent { QbtTheme { EngineSettingsScreen(vm, EnginePage.PRIVACY, back = {}) } }
        compose.onNodeWithTag("setting-encryption").performScrollTo().performClick()
        compose.onNodeWithTag("setting-encryption-1").performClick()
        compose.onNodeWithTag("setting-dht").performScrollTo().performClick()
        compose.onNodeWithTag("settings-save").assertIsEnabled().performClick()
        compose.waitUntil(5_000) { repo.writes.isNotEmpty() && repo.reads == 2 }
        assertEquals(listOf(buildJsonObject { put("dht", false); put("encryption", 1) }), repo.writes)
    }

    @Test fun invalidInputDisablesSave() {
        val vm = SettingsViewModel().apply { bind("fixture", Recording(prefs)) }
        compose.setContent { QbtTheme { EngineSettingsScreen(vm, EnginePage.QUEUE, back = {}) } }
        compose.onNodeWithTag("setting-max_downloads").performScrollTo().performTextReplacement("-3")
        compose.onNodeWithTag("settings-save").assertIsNotEnabled()
        compose.onNodeWithText("Enter a value in the allowed range.").assertExists()
    }
}
