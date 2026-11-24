// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.qbittorrent.android.data.*
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.engine.FailureReason

class AppEventLogTest {
    private val dir: File = Files.createTempDirectory("app-events").toFile()
    @After fun cleanUp() { dir.deleteRecursively() }

    private fun TestScope.log(file: File? = File(dir, "app-events.jsonl"), capacity: Int = APP_EVENT_CAPACITY) =
        AppEventLog(file, capacity, clock = { testScheduler.currentTime }, io = StandardTestDispatcher(testScheduler))

    @Test fun keepsTheNewest2000Events() = runTest {
        val log = log()
        advanceUntilIdle()
        repeat(APP_EVENT_CAPACITY + 5) { log.record(AppEventCategory.ADD, LogSeverity.INFO, "synthetic $it") }
        advanceUntilIdle()
        val events = log.events.value
        assertEquals(2_000, events.size)
        assertEquals("synthetic 5", events.first().message)
        assertEquals(2_004L, events.last().id)
        assertEquals(2_000, File(dir, "app-events.jsonl").readLines().size)
    }

    @Test fun historySurvivesAProcessAndEarlyEventsFollowIt() = runTest {
        val first = log()
        advanceUntilIdle()
        first.record(AppEventCategory.ENGINE, LogSeverity.INFO, "Engine running")
        first.record(AppEventCategory.SETTINGS, LogSeverity.WARNING, "Settings save failed")
        advanceUntilIdle()
        // A new process records before its loader has read the file.
        val second = log()
        second.record(AppEventCategory.ENGINE, LogSeverity.INFO, "Engine starting")
        assertFalse(second.isLoaded)
        advanceUntilIdle()
        assertTrue(second.isLoaded)
        assertEquals(listOf("Engine running", "Settings save failed", "Engine starting"), second.events.value.map { it.message })
        assertEquals(listOf(0L, 1L, 2L), second.events.value.map { it.id })
        assertEquals(3, File(dir, "app-events.jsonl").readLines().size)
    }

    @Test fun unreadableLinesAreSkipped() = runTest {
        File(dir, "app-events.jsonl").writeText(
            """{"id":4,"timeMillis":1,"severity":"INFO","category":"ENGINE","message":"kept"}""" + "\n" +
            "not json\n" +
            """{"id":5,"timeMillis":2,"severity":"LOUD","category":"ENGINE","message":"unknown severity"}""" + "\n")
        val log = log()
        advanceUntilIdle()
        assertEquals(listOf("kept"), log.events.value.map { it.message })
        log.record(AppEventCategory.ADD, LogSeverity.INFO, "next")
        assertEquals(5L, log.events.value.last().id)
    }

    @Test fun messagesAreRedactedBeforeTheyAreKeptOrWritten() = runTest {
        val log = log()
        advanceUntilIdle()
        log.record(AppEventCategory.ADD, LogSeverity.WARNING,
            "Add failed for magnet:?xt=urn:btih:synthetic&tr=https://t.invalid/a?passkey=SYNTHETICPASSKEY01 key qbt_SYNTHETICabcdefghijklmnopqrstu")
        advanceUntilIdle()
        val stored = File(dir, "app-events.jsonl").readText()
        listOf("SYNTHETICPASSKEY01", "urn:btih:synthetic", "SYNTHETICabcdef").forEach {
            assertFalse("$it kept", it in log.events.value.single().message)
            assertFalse("$it written", it in stored)
        }
    }
}

class EngineEventRecorderTest {
    private val recorded = mutableListOf<Triple<AppEventCategory, LogSeverity, String>>()
    private val recorder = EngineEventRecorder { c, s, m -> recorded += Triple(c, s, m) }
    private fun running(startedAt: Long, paused: Boolean = false) = EngineState.Running("v5.3.0", "2.11.2", 8080, startedAt, paused)

    @Test fun recordsTransitionsOnceAndNotThePlaceholder() {
        recorder.observe(EngineState.Failed(FailureReason.ENGINE_NOT_PACKAGED))
        assertTrue("placeholder before the service reports", recorded.isEmpty())
        recorder.observe(EngineState.Starting)
        recorder.observe(running(1))
        // A recreated activity observes the same state again.
        recorder.observe(running(1))
        recorder.observe(EngineState.Stopping)
        recorder.observe(EngineState.Stopped())
        // Same port, new process.
        recorder.observe(running(2))
        recorder.observe(EngineState.Failed(FailureReason.ENGINE_NOT_PACKAGED, resumable = true))
        assertEquals(listOf("Engine starting", "Engine running: qBittorrent v5.3.0, Web API 2.11.2, loopback port 8080",
            "Engine stopping", "Engine stopped", "Engine running: qBittorrent v5.3.0, Web API 2.11.2, loopback port 8080",
            "Engine failed: ENGINE_NOT_PACKAGED (resumable)"), recorded.map { it.third })
        assertEquals(LogSeverity.CRITICAL, recorded.last().second)
    }

    @Test fun recordsPolicyPauseAndResumeWithinASession() {
        recorder.observe(running(1))
        recorder.observe(running(1, paused = true))
        recorder.observe(running(1, paused = true))
        recorder.observe(running(1, paused = false))
        recorder.observe(running(1, paused = true))
        recorder.observe(EngineState.Stopped())
        // A new session starts unpaused; nothing was resumed by policy.
        recorder.observe(running(2))
        assertEquals(listOf(AppEventCategory.ENGINE, AppEventCategory.POLICY, AppEventCategory.POLICY, AppEventCategory.POLICY,
            AppEventCategory.ENGINE, AppEventCategory.ENGINE), recorded.map { it.first })
        assertEquals(listOf("Transfers paused by network policy", "Network policy allows transfers again",
            "Transfers paused by network policy"), recorded.filter { it.first == AppEventCategory.POLICY }.map { it.third })
    }
}

class LogRedactionTest {
    @Test fun removesCredentialsAndKeepsOrdinaryText() {
        val key = "qbt_SYNTHETICabcdefghijklmnopqrstu"
        val cases = mapOf(
            "Tracker: \"https://t.invalid/announce?passkey=SYNTHETIC1&info=x\" ok" to "Tracker: \"https://t.invalid/announce?[redacted]\" ok",
            "udp://t.invalid:80/0123456789abcdef0123456789abcdef/announce" to "udp://t.invalid:80/[redacted]/announce",
            "magnet:?xt=urn:btih:0123&tr=udp://t.invalid" to "magnet:?[redacted]",
            "Authorization: Bearer $key" to "Authorization: Bearer [redacted]",
            "Cookie: QBT_SID_8080=synthetic-session; Path=/" to "Cookie: QBT_SID_8080=[redacted]; Path=/",
            "api_key: \"synthetic value\" and password=hunter2synthetic" to "api_key: [redacted] and password=[redacted]",
            "key $key in text" to "key qbt_[redacted] in text",
            // Ordinary words containing credential fragments are left alone.
            "Considering: 3 peers inside: 2; Outside: 1" to "Considering: 3 peers inside: 2; Outside: 1",
            "Saved to /data/user/0/org.qbittorrent.android/files/downloads/FIXTURE Alpha" to
                "Saved to /data/user/0/org.qbittorrent.android/files/downloads/FIXTURE Alpha",
        )
        cases.forEach { (input, expected) -> assertEquals(input, expected, redactLog(input)) }
        assertEquals("opaque [redacted] value", redactLog("opaque SYNTHETIC-SECRET-xyz value", listOf("SYNTHETIC-SECRET-xyz", "ab")))
    }
}
