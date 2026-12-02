// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.qbittorrent.android.api.model.LogMessage
import org.qbittorrent.android.api.model.MainData
import org.qbittorrent.android.data.*
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.ui.log.LogScreen
import org.qbittorrent.android.ui.log.LogViewModel
import org.qbittorrent.android.ui.navigation.QbtNavHost
import org.qbittorrent.android.ui.theme.QbtTheme

/**
 * One engine process's `log/main` (pinned 5.3.0 logcontroller.cpp): ids restart at 0 per process,
 * `last_known_id` returns only newer ids and the flags filter by type. Synthetic rows; no engine runs.
 */
private class SessionLog(private val rows: List<LogMessage>) : EngineLogRepository {
    override val fixture = false
    val requests = CopyOnWriteArrayList<Int>()
    @Volatile var hold: CompletableDeferred<Unit>? = null
    override suspend fun messages(lastKnownId: Int, severities: Set<LogSeverity>): List<LogMessage> {
        requests += lastKnownId
        val reply = rows.filter { it.id > lastKnownId && LogSeverity.of(it.type) in severities }
        hold?.let { gate -> hold = null; withContext(NonCancellable) { gate.await() } }
        return reply
    }
}

private fun row(id: Int, type: LogSeverity, message: String) = LogMessage(id, 1_763_900_000L + id, type.flag, message)

class LogScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun shows(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test fun samePortRestartStartsOverAndKeepsAppEvents() {
        val sessions = listOf(SessionLog(listOf(row(0, LogSeverity.NORMAL, "SESSION ONE started"))),
            SessionLog(listOf(row(0, LogSeverity.INFO, "SESSION TWO started"))))
        val ports = CopyOnWriteArrayList<Int>()
        val events = AppEventLog(null).apply { record(AppEventCategory.ENGINE, LogSeverity.INFO, "Synthetic app event") }
        val state = mutableStateOf<EngineState>(EngineState.Running("5.3.0", "2.15.1", 8080, startedAtMillis = 1))
        val live: (Int) -> TransferBackend = { port ->
            val log = sessions[ports.size].also { ports += port }
            TransferBackend(SyncRepository({ rid -> MainData(rid = rid + 1) }), unused<TorrentRepository>(),
                unused<DetailsRepository>(), unused<SettingsRepository>(), log, fixture = false)
        }
        compose.setContent { QbtTheme { QbtNavHost(state.value, live = live, appEvents = events) } }

        compose.onNodeWithTag("transfers.menu").performClick()
        compose.onNodeWithTag("transfers.menu.log").performClick()
        compose.waitUntil(5_000) { shows("SESSION ONE started") }
        assertTrue(shows("Synthetic app event"))
        val old = sessions[0]
        val gate = CompletableDeferred<Unit>().also { old.hold = it }
        compose.waitUntil(5_000) { old.requests.size >= 2 }
        val oldReads = old.requests.size

        state.value = EngineState.Stopped()
        compose.waitUntil(5_000) { !shows("SESSION ONE started") }
        compose.onNodeWithTag("log-engine-unavailable").assertExists()
        assertTrue("app events stay readable while stopped", shows("Synthetic app event"))

        state.value = EngineState.Running("5.3.0", "2.15.1", 8080, startedAtMillis = 2)
        compose.waitUntil(5_000) { shows("SESSION TWO started") }
        assertEquals(listOf(8080, 8080), ports)
        assertEquals(-1, sessions[1].requests.first())

        // The stopped engine's pending reply arrives late; it must not reach the new session.
        gate.complete(Unit)
        compose.waitForIdle()
        assertFalse(shows("SESSION ONE started"))
        assertEquals(oldReads, old.requests.size)
    }

    @Test fun filtersAndCopiesRedactedText() {
        val apiKey = "qbt_SYNTHETICabcdefghijklmnopqrstu"
        val log = SessionLog(listOf(row(0, LogSeverity.NORMAL, "FIXTURE started"),
            row(1, LogSeverity.WARNING, "FIXTURE Tracker: https://t.invalid/announce?passkey=SYNTHETICPASSKEY01 key $apiKey")))
        val vm = LogViewModel(MutableStateFlow(listOf(AppEvent(0, 1_763_900_000_500, LogSeverity.INFO, AppEventCategory.ADD, "FIXTURE app add"))))
            .apply { bind("fixture", log) }
        val copied = CopyOnWriteArrayList<String>()
        compose.setContent { QbtTheme {
            LogScreen(vm, secrets = { listOf(apiKey) }, copy = { copied += it }, share = {})
        } }
        compose.runOnIdle { kotlinx.coroutines.runBlocking { vm.refresh() } }
        compose.onNodeWithTag("log-row-e-1").assertExists()
        compose.onNodeWithTag("log-row-a-0").assertExists()

        compose.onNodeWithTag("log-copy").performClick()
        compose.waitUntil(5_000) { copied.isNotEmpty() }
        val text = copied.single()
        assertTrue(text.contains("https://t.invalid/announce?[redacted]"))
        assertFalse(text.contains("SYNTHETICPASSKEY01"))
        assertFalse(text.contains(apiKey))
        assertTrue(text.contains("FIXTURE app add"))

        compose.onNodeWithTag("log-source-app").performClick()
        compose.onNodeWithTag("log-row-a-0").assertDoesNotExist()
        compose.onNodeWithTag("log-severity-warning").performClick()
        compose.runOnIdle { kotlinx.coroutines.runBlocking { vm.refresh() } }
        compose.onNodeWithTag("log-row-e-1").assertDoesNotExist()
        compose.onNodeWithTag("log-row-e-0").assertExists()
    }
}
