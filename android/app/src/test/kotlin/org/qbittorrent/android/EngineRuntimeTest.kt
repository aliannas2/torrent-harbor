// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import org.qbittorrent.android.engine.*

@OptIn(ExperimentalCoroutinesApi::class)
class EngineRuntimeTest {
    private fun runtime(scope: CoroutineScope, load: suspend () -> LifecycleBridge,
                        prepare: suspend () -> EngineSession, ready: suspend (EngineSession) -> Unit,
                        now: () -> Long, terminal: () -> Unit) =
        EngineRuntime(scope, load, prepare, ready, now, terminal, bridgeDispatcher = Dispatchers.Unconfined)
    private class Stub : LifecycleBridge {
        var starts = 0
        var stops = 0
        var code = 0
        var accept = true
        var hangStop = false
        var startState = 2
        override fun start(configDir: String, dataDir: String, initialWebUiPassword: String): Boolean {
            starts++; code = if (accept) startState else 4; return accept
        }
        override fun requestStop() { stops++; if (!hangStop) code = 0 }
        override fun state() = code
        override fun lastError() = "INVALID_CONFIG: secret input that must never escape"
    }
    private val session = EngineSession(File("/private/profile"), File("/private/downloads"), 1234, "x".repeat(16), "y".repeat(32))
    @Test fun foregroundStartRejectionEndsTheServiceWithoutStartingNative() = runTest {
        var loads = 0
        var ends = 0
        val runtime = runtime(backgroundScope, { loads++; Stub() }, { session }, {}, { 0 }, { ends++ })
        runtime.start { throw EngineFailure(FailureReason.FOREGROUND_START_DENIED) }
        runCurrent()
        runtime.start()
        runCurrent()
        assertEquals(EngineState.Failed(FailureReason.FOREGROUND_START_DENIED), runtime.state.value)
        assertEquals(0, loads)
        assertEquals(1, ends)
    }
    @Test fun staleNotificationStopEndsIdleServiceWithoutLoadingOrRestartingNative() = runTest {
        var ends = 0
        val runtime = runtime(backgroundScope, { error("Must not load") }, { session }, {}, { 0 }, { ends++ })
        runtime.stop(); runtime.stop(); runCurrent(); runtime.start(); runCurrent()
        assertEquals(EngineState.Stopped(), runtime.state.value)
        assertEquals(1, ends)
    }
    @Test fun nativeStopDuringIdentityCannotPublishRunning() = runTest {
        val bridge = Stub()
        val runtime = runtime(backgroundScope, { bridge }, { session }, { bridge.code = 3 }, { 0 }, {})
        runtime.start(); runCurrent()
        assertEquals(EngineState.Failed(FailureReason.CORE_EXIT, true), runtime.state.value)
    }
    @Test fun noCredentialsAreSentUntilNativeConfirmsItsListenerBound() = runTest {
        val bridge = Stub().apply { startState = 1 }
        var probed = false
        val runtime = runtime(backgroundScope, { bridge }, { session }, { probed = true }, { 0 }, {})
        runtime.start(); runCurrent(); advanceTimeBy(500); runCurrent()
        assertFalse(probed)
        bridge.code = 4; advanceTimeBy(251); runCurrent()
        assertFalse(probed)
        assertEquals(EngineState.Failed(FailureReason.INVALID_CONFIG, true), runtime.state.value)
    }
    @Test fun startWaitsForAuthenticatedIdentityAndDuplicateStartDoesNothing() = runTest {
        val bridge = Stub(); var ends = 0
        val gate = CompletableDeferred<Unit>()
        val runtime = runtime(backgroundScope, { bridge }, { session }, { gate.await() }, { 42 }, { ends++ })
        runtime.start(); runtime.start(); runCurrent()
        assertEquals(EngineState.Starting, runtime.state.value)
        assertEquals(1, bridge.starts)
        gate.complete(Unit); runCurrent()
        assertEquals(EngineState.Running("5.3.0", "2.16.2", 1234, 42), runtime.state.value)
        runtime.stop(); runCurrent()
        assertEquals(EngineState.Stopped(resumable = true), runtime.state.value)
        runtime.start(); runCurrent()
        assertEquals(1, bridge.starts); assertEquals(1, ends)
    }
    @Test fun stubRejectsAndSanitizesError() = runTest {
        val bridge = Stub().apply { accept = false }
        var end = false
        val runtime = runtime(backgroundScope, { bridge }, { session }, { fail("Must not probe") }, { 0 }, { end = true })
        runtime.start(); runCurrent()
        assertEquals(EngineState.Failed(FailureReason.INVALID_CONFIG, true), runtime.state.value)
        assertEquals(1, bridge.stops); assertTrue(end)
        assertFalse(runtime.state.value.toString().contains("secret"))
    }
    @Test fun missingLibraryFailsWithoutConfigOrNetwork() = runTest {
        val runtime = runtime(backgroundScope, { throw UnsatisfiedLinkError("private path") },
            { error("No config") }, { error("No probe") }, { 0 }, {})
        runtime.start(); runCurrent()
        assertEquals(EngineState.Failed(FailureReason.ENGINE_NOT_PACKAGED), runtime.state.value)
    }
    @Test fun oneStartupDeadlineIncludesPreparationAndAuthentication() = runTest {
        val bridge = Stub()
        val runtime = runtime(backgroundScope, { bridge }, { delay(10_000); session },
            { delay(15_000) }, { 0 }, {})
        runtime.start(); runCurrent(); advanceTimeBy(20_001); runCurrent()
        assertEquals(EngineState.Failed(FailureReason.READY_TIMEOUT, true), runtime.state.value)
        assertEquals(1, bridge.stops)
    }
    @Test fun stopDuringStartingCancelsReadinessAndDoesNotPublishRunning() = runTest {
        val bridge = Stub()
        val runtime = runtime(backgroundScope, { bridge }, { session }, { awaitCancellation() }, { 0 }, {})
        runtime.start(); runCurrent(); runtime.stop(); runCurrent()
        assertEquals(EngineState.Stopped(resumable = true), runtime.state.value)
        assertEquals(1, bridge.stops)
    }
    @Test fun stopTimeoutDoesNotClaimPersistenceOrStopped() = runTest {
        val bridge = Stub().apply { hangStop = true }
        var ends = 0
        val runtime = runtime(backgroundScope, { bridge }, { session }, {}, { 0 }, { ends++ })
        runtime.start(); runCurrent(); runtime.stop(); runCurrent()
        assertEquals(EngineState.Stopping, runtime.state.value)
        advanceTimeBy(10_001); runCurrent()
        assertEquals(EngineState.Failed(FailureReason.STOP_TIMEOUT, true), runtime.state.value)
        assertEquals(1, ends)
    }
    @Test fun budgetStopsWithVisibleResumableReason() = runTest {
        val runtime = runtime(backgroundScope, { Stub() }, { session }, {}, { 0 }, {})
        runtime.start(); runCurrent(); runtime.stop(budget = true); runCurrent()
        assertEquals(EngineState.Stopped("budget", true), runtime.state.value)
    }
    @Test fun nativeExitFailsWithoutAutomaticRestart() = runTest {
        val bridge = Stub()
        val runtime = runtime(backgroundScope, { bridge }, { session }, {}, { 0 }, {})
        runtime.start(); runCurrent(); bridge.code = 4; advanceTimeBy(251); runCurrent()
        assertEquals(EngineState.Failed(FailureReason.CORE_EXIT, true), runtime.state.value)
        assertEquals(1, bridge.starts)
    }
    @Test fun identityFailureRequestsCleanup() = runTest {
        val bridge = Stub()
        val runtime = runtime(backgroundScope, { bridge }, { session },
            { throw EngineFailure(FailureReason.IDENTITY_MISMATCH) }, { 0 }, {})
        runtime.start(); runCurrent()
        assertEquals(EngineState.Failed(FailureReason.IDENTITY_MISMATCH, true), runtime.state.value)
        assertEquals(1, bridge.stops)
    }
}
