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
import org.qbittorrent.android.engine.NetworkPolicyState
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

    @Test fun userinfoAndJsonPasskeysAreNotWrittenToTheEventFile() = runTest {
        val log = log()
        advanceUntilIdle()
        log.record(AppEventCategory.ADD, LogSeverity.WARNING, "Add failed: https://synthuser:SYNTH-USERINFO-PW@t.invalid/announce")
        log.record(AppEventCategory.ADD, LogSeverity.WARNING, """Rejected {"passkey":"SYNTH-JSON-PK\"tail","n":1}""")
        log.record(AppEventCategory.ADD, LogSeverity.WARNING, """Nested "{\"passkey\":\"SYNTH-NESTED-PK\"}"""")
        advanceUntilIdle()
        val file = File(dir, "app-events.jsonl")
        val stored = file.readText()
        listOf("synthuser", "SYNTH-USERINFO-PW", "SYNTH-JSON-PK", "tail", "SYNTH-NESTED-PK").forEach {
            assertFalse("$it written", it in stored)
            assertFalse("$it kept", log.events.value.any { e -> it in e.message })
        }
        // The file still parses and a new process reads the redacted messages back.
        val reloaded = log(file)
        advanceUntilIdle()
        assertEquals(listOf("Add failed: https://[redacted]@t.invalid/announce", """Rejected {"passkey":"[redacted]","n":1}""",
            """Nested "{\"passkey\":\"[redacted]\"}""""), reloaded.events.value.map { it.message })
    }
}

class EngineEventRecorderTest {
    private val recorded = mutableListOf<Triple<AppEventCategory, LogSeverity, String>>()
    private val recorder = EngineEventRecorder { c, s, m -> recorded += Triple(c, s, m) }
    private fun running(startedAt: Long, paused: Boolean = false) = EngineState.Running("v5.3.0", "2.11.2", 8080, startedAt,
        if (paused) NetworkPolicyState.PAUSED else NetworkPolicyState.ALLOWED)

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
            "api_key: \"synthetic value\" and password=hunter2synthetic" to "api_key: \"[redacted]\" and password=[redacted]",
            "key $key in text" to "key qbt_[redacted] in text",
            // Ordinary words containing credential fragments are left alone.
            "Considering: 3 peers inside: 2; Outside: 1" to "Considering: 3 peers inside: 2; Outside: 1",
            "Saved to /data/user/0/io.github.aliannas2.torrentharbor/files/downloads/FIXTURE Alpha" to
                "Saved to /data/user/0/io.github.aliannas2.torrentharbor/files/downloads/FIXTURE Alpha",
        )
        cases.forEach { (input, expected) -> assertEquals(input, expected, redactLog(input)) }
        assertEquals("opaque [redacted] value", redactLog("opaque SYNTHETIC-SECRET-xyz value", listOf("SYNTHETIC-SECRET-xyz", "ab")))
    }

    @Test fun removesUrlUserinfoPasswords() {
        val cases = mapOf(
            "Tracker https://synthuser:SYNTH-PASS-1@t.invalid/announce" to "Tracker https://[redacted]@t.invalid/announce",
            // Percent-escaped userinfo, and an unescaped '/', '?' and '@' that a careless source may log.
            "http://u%40x:SYNTH%2FPASS%3F2%40@t.invalid:80/a" to "http://[redacted]@t.invalid:80/a",
            "http://u:SYNTH/PA?SS@3@t.invalid/a" to "http://[redacted]@t.invalid/a",
            // JSON-escaped slashes.
            """{"url":"https:\/\/u:SYNTH-PASS-4@t.invalid\/a"}""" to """{"url":"https:\/\/[redacted]@t.invalid\/a"}""",
            "ftp://:SYNTH-PASS-5@t.invalid" to "ftp://[redacted]@t.invalid",
        )
        cases.forEach { (input, expected) -> assertEquals(input, expected, redactLog(input)) }
    }

    @Test fun removesQuotedJsonPasskeysIncludingEscapedValues() {
        val cases = mapOf(
            """{"passkey":"SYNTH-PK-1","name":"FIXTURE Alpha"}""" to """{"passkey":"[redacted]","name":"FIXTURE Alpha"}""",
            """{ "tracker_passkey" : "SYNTH PK 2" }""" to """{ "tracker_passkey" : "[redacted]" }""",
            // An escaped quote and a trailing escaped backslash inside the value.
            """{"passkey":"SYN\"TH-PK-3\\","x":1}""" to """{"passkey":"[redacted]","x":1}""",
            // JSON inside a JSON string, with an escaped quote in the inner value.
            """"{\"passkey\":\"SYN\\\"TH-PK-4\",\"x\":1}"""" to """"{\"passkey\":\"[redacted]\",\"x\":1}"""",
            "{'passkey': 'SYNTH PK 5'}" to "{'passkey': '[redacted]'}",
            """{"passkey":12345678}""" to """{"passkey":[redacted]}""",
            """{"Password":"SYNTH,PW;6"}""" to """{"Password":"[redacted]"}""",
        )
        cases.forEach { (input, expected) -> assertEquals(input, expected, redactLog(input)) }
    }

    @Test fun knownSecretsAreFoundInEscapedForms() {
        val secret = "syn\"th/pw x"
        assertEquals("""a "[redacted]" b [redacted] c [redacted] d [redacted]""",
            redactLog("""a "syn\"th\/pw x" b syn\"th/pw x c syn%22th%2Fpw+x d syn%22th%2Fpw%20x""", listOf(secret)))
    }

    @Test fun benignTextIsUnchanged() {
        listOf(
            "Contact admin@t.invalid about https://t.invalid/announce",
            """{"name":"FIXTURE Alpha","state":"stalledUP","num_seeds":3,"tracker":"udp://t.invalid:80/announce"}""",
            """Peer 10.0.0.2:6881 said "inside": 2, "Outside": 1""",
            "Password reset is not required; passkey support enabled",
            """Moved "FIXTURE \"Bravo\"" to /storage/emulated/0/Download""",
        ).forEach { assertEquals(it, redactLog(it)) }
    }
}
