// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.model.LogMessage
import org.qbittorrent.android.data.*
import org.qbittorrent.android.ui.log.*

private val sourceRows: List<LogMessage> = Json.decodeFromString(ListSerializer(LogMessage.serializer()), fixture("log-main"))

// Gated and polling coroutines run in backgroundScope: a failed assertion must fail the test,
// not leave runTest waiting on a reply held in NonCancellable.

/**
 * One engine process's `Logger` as pinned 5.3.0 implements it: ids from a per-process counter
 * starting at 0, a ring of [capacity] messages and `getMessages(lastKnownId)` returning everything
 * for -1 or a gap wider than the ring, nothing for a cursor at or past the counter, else the tail.
 * `LogController::mainAction` then drops types whose flag is false. [hold] keeps the next response
 * back, ignoring cancellation, to model a reply arriving after the caller moved on.
 */
private class FakeLogger(private val capacity: Int = 20_000) : EngineLogRepository {
    override val fixture = false
    private val ring = ArrayDeque<LogMessage>()
    private var counter = 0
    val requests = mutableListOf<Pair<Int, Set<LogSeverity>>>()
    var hold: CompletableDeferred<Unit>? = null
    var failure: ApiError? = null

    fun add(type: LogSeverity, message: String, seconds: Long = 1_763_900_000L + counter) {
        ring.addLast(LogMessage(counter++, seconds, type.flag, message))
        if (ring.size > capacity) ring.removeFirst()
    }

    override suspend fun messages(lastKnownId: Int, severities: Set<LogSeverity>): List<LogMessage> {
        requests += lastKnownId to severities
        val snapshot = getMessages(lastKnownId)
        hold?.let { gate -> hold = null; withContext(NonCancellable) { gate.await() } }
        failure?.let { throw it }
        return snapshot.filter { LogSeverity.of(it.type) in severities }
    }

    private fun getMessages(lastKnownId: Int): List<LogMessage> {
        val diff = counter - lastKnownId - 1
        return when {
            lastKnownId == -1 || diff >= ring.size -> ring.toList()
            diff <= 0 -> emptyList()
            else -> ring.toList().takeLast(diff)
        }
    }
}

class LogViewModelTest {
    private val all = LogSeverity.entries.toSet()

    private fun engine(vararg types: LogSeverity) = FakeLogger().apply { types.forEach { add(it, "synthetic ${it.name}") } }

    @Test fun pagesByLastKnownIdAndAppendsOnlyNewRows() = runTest {
        val logger = engine(LogSeverity.NORMAL, LogSeverity.INFO, LogSeverity.WARNING)
        val vm = LogViewModel(MutableStateFlow(emptyList())).apply { bind("8080-1", logger) }
        assertTrue(vm.refresh())
        assertEquals(listOf(0, 1, 2), vm.state.value.engineRows.map { it.id })
        assertEquals(2, vm.state.value.cursor)
        logger.add(LogSeverity.CRITICAL, "synthetic new")
        vm.refresh()
        assertEquals(listOf(-1 to all, 2 to all), logger.requests)
        assertEquals(listOf(0, 1, 2, 3), vm.state.value.engineRows.map { it.id })
        vm.refresh()
        assertEquals(3, logger.requests.last().first)
        assertEquals(4, vm.state.value.engineRows.size)
    }

    @Test fun severityChangeSendsFlagsAndRestartsFromMinusOne() = runTest {
        val logger = engine(LogSeverity.NORMAL, LogSeverity.WARNING, LogSeverity.CRITICAL)
        val vm = LogViewModel(MutableStateFlow(emptyList())).apply { bind("8080-1", logger) }
        vm.refresh()
        vm.toggleSeverity(LogSeverity.NORMAL)
        assertEquals(-1, vm.state.value.cursor)
        assertTrue(vm.state.value.engineRows.isEmpty())
        vm.refresh()
        assertEquals(-1 to setOf(LogSeverity.INFO, LogSeverity.WARNING, LogSeverity.CRITICAL), logger.requests.last())
        assertEquals(listOf(1, 2), vm.state.value.engineRows.map { it.id })
        // No flag selected: nothing to ask the engine for.
        LogSeverity.entries.filter { it in vm.state.value.severities }.forEach(vm::toggleSeverity)
        vm.refresh()
        assertEquals(2, logger.requests.size)
    }

    @Test fun lateResponseForAnEarlierFilterIsDiscarded() = runTest {
        val logger = engine(LogSeverity.NORMAL, LogSeverity.WARNING)
        val vm = LogViewModel(MutableStateFlow(emptyList())).apply { bind("8080-1", logger) }
        val gate = CompletableDeferred<Unit>().also { logger.hold = it }
        val late = backgroundScope.launch { vm.refresh() }
        runCurrent()
        vm.toggleSeverity(LogSeverity.WARNING)
        gate.complete(Unit); late.join()
        assertTrue(vm.state.value.engineRows.isEmpty())
        assertEquals(-1, vm.state.value.cursor)
    }

    @Test fun samePortRestartResetsCursorAndDropsTheOldSessionsLateReply() = runTest {
        val old = engine(LogSeverity.NORMAL, LogSeverity.INFO, LogSeverity.INFO, LogSeverity.WARNING, LogSeverity.NORMAL, LogSeverity.INFO)
        val vm = LogViewModel(MutableStateFlow(emptyList())).apply { bind("8080-1", old) }
        vm.refresh()
        assertEquals(5, vm.state.value.cursor)
        old.add(LogSeverity.CRITICAL, "synthetic old session")
        val gate = CompletableDeferred<Unit>().also { old.hold = it }
        val late = backgroundScope.launch { vm.refresh() }
        runCurrent()
        vm.bind(null, null)
        assertFalse(vm.state.value.bound)
        assertTrue(vm.state.value.engineRows.isEmpty())
        // The new process restarts ids at 0, so its counter is below the old cursor.
        val restarted = engine(LogSeverity.NORMAL, LogSeverity.INFO)
        vm.bind("8080-2", restarted)
        gate.complete(Unit); late.join()
        assertTrue("old reply must not land in the new session", vm.state.value.engineRows.isEmpty())
        assertEquals(-1, vm.state.value.cursor)
        vm.refresh()
        assertEquals(-1, restarted.requests.single().first)
        assertEquals(listOf("synthetic NORMAL", "synthetic INFO"), vm.state.value.engineRows.map { it.message })
        // A stale cursor would have hidden the new session completely.
        assertTrue(restarted.messages(5, all).isEmpty())
    }

    @Test fun stoppedEngineMakesNoRequestsAndKeepsAppEvents() = runTest {
        val events = MutableStateFlow(listOf(AppEvent(0, 1_000, LogSeverity.INFO, AppEventCategory.ENGINE, "Engine stopped")))
        val logger = engine(LogSeverity.NORMAL)
        val vm = LogViewModel(events).apply { bind("8080-1", logger); bind(null, null) }
        assertTrue(vm.refresh())
        assertTrue(logger.requests.isEmpty())
        assertEquals(listOf("a-0"), vm.rows().map { it.key })
    }

    @Test fun errorsBelongToTheirSession() = runTest {
        val failing = engine(LogSeverity.NORMAL).apply { failure = ApiError.EngineDown }
        val vm = LogViewModel(MutableStateFlow(emptyList())).apply { bind("8080-1", failing) }
        assertFalse(vm.refresh())
        assertEquals(ApiError.EngineDown, vm.state.value.error)
        val gate = CompletableDeferred<Unit>().also { failing.hold = it }
        val late = backgroundScope.launch { vm.refresh() }
        runCurrent()
        vm.bind("8080-2", engine(LogSeverity.NORMAL))
        gate.complete(Unit); late.join()
        assertNull("a failure from the stopped session must not mark the new one", vm.state.value.error)
        failing.failure = null
    }

    @Test fun keepsOnlyTheNewestEngineRows() = runTest {
        val logger = FakeLogger().apply { repeat(ENGINE_ROW_LIMIT + 250) { add(LogSeverity.NORMAL, "synthetic $it") } }
        val vm = LogViewModel(MutableStateFlow(emptyList())).apply { bind("8080-1", logger) }
        vm.refresh()
        assertEquals(ENGINE_ROW_LIMIT, vm.state.value.engineRows.size)
        assertEquals(250, vm.state.value.engineRows.first().id)
        assertEquals(ENGINE_ROW_LIMIT + 249, vm.state.value.cursor)
    }

    @Test fun pollReadsOnlyWhileItsCoroutineRuns() = runTest {
        val logger = engine(LogSeverity.NORMAL)
        val vm = LogViewModel(MutableStateFlow(emptyList()), intervalMillis = 1_500, backoffMillis = 5_000).apply { bind("8080-1", logger) }
        // A filter change made before polling starts is answered by the first read, not a second one.
        vm.toggleSource(LogSource.APP)
        val visible = backgroundScope.launch { vm.poll() }
        runCurrent()
        assertEquals(1, logger.requests.size)
        advanceTimeBy(1_501)
        assertEquals(2, logger.requests.size)
        // A filter change wakes the loop at once instead of waiting for the interval.
        vm.toggleSeverity(LogSeverity.INFO)
        runCurrent()
        assertEquals(3, logger.requests.size)
        assertEquals(-1, logger.requests.last().first)
        visible.cancel()
        advanceTimeBy(60_000)
        assertEquals("no reads after STOP", 3, logger.requests.size)
    }

    @Test fun aReplyPendingFromTheStoppedEngineDoesNotDelayTheNewSession() = runTest {
        val old = engine(LogSeverity.NORMAL)
        val vm = LogViewModel(MutableStateFlow(emptyList())).apply { bind("8080-1", old) }
        val visible = backgroundScope.launch { vm.poll() }
        runCurrent()
        val gate = CompletableDeferred<Unit>().also { old.hold = it }
        advanceTimeBy(1_501)
        assertEquals("second read is pending", 2, old.requests.size)
        vm.bind(null, null)
        val restarted = engine(LogSeverity.INFO)
        vm.bind("8080-2", restarted)
        runCurrent()
        assertEquals(-1, restarted.requests.single().first)
        assertEquals(listOf("synthetic INFO"), vm.state.value.engineRows.map { it.message })
        gate.complete(Unit)
        advanceTimeBy(1_501)
        assertEquals(listOf("synthetic INFO"), vm.state.value.engineRows.map { it.message })
        assertEquals("the stopped engine is not read again", 2, old.requests.size)
        visible.cancel()
    }

    @Test fun errorsBackOffUntilRetry() = runTest {
        val logger = engine(LogSeverity.NORMAL).apply { failure = ApiError.Io }
        val vm = LogViewModel(MutableStateFlow(emptyList()), intervalMillis = 1_500, backoffMillis = 5_000).apply { bind("8080-1", logger) }
        val visible = backgroundScope.launch { vm.poll() }
        runCurrent()
        advanceTimeBy(4_000)
        assertEquals(1, logger.requests.size)
        logger.failure = null
        vm.retry()
        runCurrent()
        assertEquals(2, logger.requests.size)
        assertNull(vm.state.value.error)
        visible.cancel()
    }

    @Test fun mergesSourcesNewestFirstAndFiltersAppEventsBySeverity() = runTest {
        val events = MutableStateFlow(listOf(
            AppEvent(0, 1_763_900_000_500, LogSeverity.INFO, AppEventCategory.ENGINE, "Engine running"),
            AppEvent(1, 1_763_900_002_500, LogSeverity.WARNING, AppEventCategory.ADD, "Add failed")))
        val logger = FakeLogger().apply { sourceRows.forEach { add(LogSeverity.of(it.type)!!, it.message, it.timestamp) } }
        val vm = LogViewModel(events).apply { bind("8080-1", logger) }
        vm.refresh()
        assertEquals(listOf("e-3", "a-1", "e-2", "e-1", "a-0", "e-0"), vm.rows().map { it.key })
        vm.toggleSeverity(LogSeverity.WARNING)
        vm.refresh()
        assertEquals(listOf("e-3", "e-1", "a-0", "e-0"), vm.rows().map { it.key })
        vm.toggleSource(LogSource.ENGINE)
        assertEquals(listOf("a-0"), vm.rows().map { it.key })
        val requests = logger.requests.size
        vm.refresh()
        assertEquals("engine source off: no reads", requests, logger.requests.size)
        vm.toggleSource(LogSource.APP)
        assertTrue(vm.rows().isEmpty())
    }

    @Test fun exportIsRedactedAndKeepsTheNewestLinesWithinTheBound() = runTest {
        val apiKey = "qbt_SYNTHETICabcdefghijklmnopqrstu"
        val logger = FakeLogger().apply {
            sourceRows.forEach { add(LogSeverity.of(it.type)!!, it.message, it.timestamp) }
            add(LogSeverity.INFO, "Cookie QBT_SID_8080=syntheticsessionvalue; key $apiKey; Bearer synthetic-bearer-value", 1_763_900_010)
        }
        val vm = LogViewModel(MutableStateFlow(emptyList())).apply { bind("8080-1", logger) }
        vm.refresh()
        val text = vm.exportText(listOf(apiKey), ZoneOffset.UTC)
        listOf("SYNTHETICPASSKEY01", "0123456789abcdefghij0123", "syntheticsessionvalue", apiKey, "SYNTHETICabcdef",
            "synthetic-bearer-value").forEach { assertFalse("$it leaked", it in text) }
        assertTrue("https://tracker.invalid/[redacted]/announce?[redacted]" in text)
        assertTrue("2025-11-23 12:13:20 NORMAL [Engine] qBittorrent v5.3.0 started. Process ID: 4242" in text)
        // Oldest first in the text, header first.
        val lines = text.lines()
        assertEquals("qBittorrent for Android log (redacted), 5 of 5 entries", lines.first())
        assertTrue(lines[1].contains("started"))
        val bounded = vm.exportText(emptyList(), ZoneOffset.UTC, maxChars = 200)
        assertTrue(bounded.lines().first().endsWith("of 5 entries"))
        assertTrue("newest kept", bounded.lines().last().contains("Cookie"))
        assertTrue(bounded.lines().drop(1).sumOf { it.length + 1 } <= 200)
    }

    @Test fun exportRemovesUserinfoAndQuotedJsonPasskeysFromEngineAndAppRows() = runTest {
        val logger = FakeLogger().apply {
            add(LogSeverity.WARNING, "Tracker error: http://synthuser:SYNTH-ENGINE-PW@t.invalid:80/announce", 1_763_900_001)
            add(LogSeverity.INFO, """Tracker reply {"passkey":"SYNTH-ENGINE\"PK","interval":1800}""", 1_763_900_002)
        }
        val events = MutableStateFlow(listOf(
            AppEvent(0, 1_763_900_003_000, LogSeverity.WARNING, AppEventCategory.ADD, "https:\\/\\/u:SYNTH-APP-PW@t.invalid"),
            AppEvent(1, 1_763_900_004_000, LogSeverity.WARNING, AppEventCategory.ADD, """"{\"passkey\":\"SYNTH-APP-PK\"}"""")))
        val vm = LogViewModel(events).apply { bind("8080-1", logger) }
        vm.refresh()
        val text = vm.exportText(emptyList(), ZoneOffset.UTC)
        listOf("synthuser", "SYNTH-ENGINE-PW", "SYNTH-ENGINE", "SYNTH-APP-PW", "SYNTH-APP-PK").forEach { assertFalse("$it leaked", it in text) }
        listOf("http://[redacted]@t.invalid:80/announce", """{"passkey":"[redacted]","interval":1800}""",
            "https:\\/\\/[redacted]@t.invalid", """"{\"passkey\":\"[redacted]\"}"""").forEach { assertTrue("$it missing", it in text) }
    }

    @Test fun liveVisitBindsOnlyARunningSessionAndNeverTheFixture() {
        val live = FakeLogger()
        val fixture = object : EngineLogRepository {
            override val fixture = true
            override suspend fun messages(lastKnownId: Int, severities: Set<LogSeverity>) = emptyList<LogMessage>()
        }
        assertEquals(LogBinding("8080-2", live), logBinding(true, "8080-2", live, fixture))
        assertNull(logBinding(true, null, null, fixture))
        assertEquals(LogBinding("fixture", fixture), logBinding(false, null, null, fixture))
    }
}
