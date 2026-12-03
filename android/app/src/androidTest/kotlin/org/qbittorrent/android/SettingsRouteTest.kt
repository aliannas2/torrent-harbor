// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.qbittorrent.android.api.model.MainData
import org.qbittorrent.android.data.DetailsRepository
import org.qbittorrent.android.data.EngineLogRepository
import org.qbittorrent.android.data.SettingsRepository
import org.qbittorrent.android.data.SyncRepository
import org.qbittorrent.android.data.TorrentRepository
import org.qbittorrent.android.data.TransferBackend
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.ui.navigation.QbtNavHost
import org.qbittorrent.android.ui.theme.QbtTheme

// Synthetic app/preferences subset shaped like pinned qBittorrent 5.3.0 appcontroller.cpp; no engine runs.
private fun prefs(dlLimit: Int) = JsonObject(Json.parseToJsonElement("""{"up_limit":0,"dht":true,"pex":true,
    "lsd":true,"encryption":0,"anonymous_mode":false}""").jsonObject + ("dl_limit" to JsonPrimitive(dlLimit)))

/** One engine incarnation's preferences; [holdWrite] models a response that arrives after STOP. */
private class SessionSettings(private val store: JsonObject) : SettingsRepository {
    override val fixture = false
    @Volatile var reads = 0
    val writes = CopyOnWriteArrayList<JsonObject>()
    @Volatile var writeStarted = false
    var holdWrite: CompletableDeferred<Unit>? = null
    override suspend fun read(): JsonObject { reads++; return store }
    override suspend fun write(changes: JsonObject) {
        writeStarted = true
        holdWrite?.let { withContext(NonCancellable) { it.await() } }
        writes += changes
    }
}

internal inline fun <reified T> unused(): T = Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
    error("not used by this route test: ${method.name}")
} as T

/** Drives the real hub → Speed route through RUNNING → STOPPED → RUNNING on the same port. */
class SettingsRouteTest {
    @get:Rule val compose = createComposeRule()

    private fun dlLimitShows(text: String) = compose.onAllNodes(hasTestTag("setting-dl_limit") and hasText(text))
        .fetchSemanticsNodes().isNotEmpty()

    @Test fun restartOnTheSamePortDiscardsTheLateWriteAndShowsFreshValues() {
        val sessions = listOf(SessionSettings(prefs(102_400)), SessionSettings(prefs(204_800)))
        val ports = CopyOnWriteArrayList<Int>()
        val state = mutableStateOf<EngineState>(EngineState.Running("5.3.0", "2.15.1", 8080, startedAtMillis = 1))
        val live: (Int) -> TransferBackend = { port ->
            val settings = sessions[ports.size].also { ports += port }
            TransferBackend(SyncRepository({ rid -> MainData(rid = rid + 1) }), unused<TorrentRepository>(),
                unused<DetailsRepository>(), settings, unused<EngineLogRepository>(), fixture = false)
        }
        compose.setContent { QbtTheme { QbtNavHost(state.value, live = live) } }

        compose.onNodeWithTag("nav.settings").performClick()
        compose.onNodeWithTag("settings.row.speed").performClick()
        compose.waitUntil(5_000) { dlLimitShows("100") }
        val old = sessions[0]
        val gate = CompletableDeferred<Unit>().also { old.holdWrite = it }
        compose.onNodeWithTag("setting-dl_limit").performTextReplacement("150")
        compose.onNodeWithTag("settings-save").assertIsEnabled().performClick()
        compose.waitUntil(5_000) { old.writeStarted }

        state.value = EngineState.Stopped()
        compose.waitForIdle()
        compose.onNodeWithTag("settings").assertDoesNotExist()

        state.value = EngineState.Running("5.3.0", "2.15.1", 8080, startedAtMillis = 2)
        compose.waitUntil(5_000) { dlLimitShows("200") }
        assertEquals(listOf(8080, 8080), ports)

        // The old engine's write completes late; it must not re-read through the old session or alter the new form.
        gate.complete(Unit)
        compose.waitUntil(5_000) { old.writes.isNotEmpty() }
        compose.waitForIdle()
        assertEquals(listOf(buildJsonObject { put("dl_limit", 153_600) }), old.writes.toList())
        assertEquals(1, old.reads)
        assertEquals(1, sessions[1].reads)
        compose.onNodeWithTag("settings-saved").assertDoesNotExist()
        compose.onNodeWithTag("settings-save").assertIsNotEnabled()
        assertTrue(dlLimitShows("200"))
    }
}
