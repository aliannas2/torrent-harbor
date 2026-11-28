// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Service lifecycle logic, independent of Android. Commands are confined to the service dispatcher.
 * Exactly one native lifetime per process. Tests inject bridges; production never substitutes one.
 */
class EngineRuntime(
    private val scope: CoroutineScope,
    private val loadBridge: suspend () -> LifecycleBridge,
    private val prepare: suspend () -> EngineSession,
    private val ready: suspend (EngineSession) -> Unit,
    private val now: () -> Long,
    private val terminal: () -> Unit,
    private val startTimeoutMillis: Long = 20_000,
    private val stopTimeoutMillis: Long = 10_000,
    private val bridgeDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutableState = MutableStateFlow<EngineState>(EngineState.Stopped())
    val state = mutableState.asStateFlow()
    private var consumed = false
    private var bridge: LifecycleBridge? = null
    private var job: Job? = null
    private var stopping = false
    // Kept only in this service process for the later Advanced cookie-login flow.
    private var currentSession: EngineSession? = null

    fun start(enterForeground: () -> Unit = {}) {
        if (consumed) return
        consumed = true
        mutableState.value = EngineState.Starting
        job = scope.launch {
            try {
                enterForeground()
                withTimeout(startTimeoutMillis) {
                    bridge = try { loadBridge() } catch (_: UnsatisfiedLinkError) {
                        throw EngineFailure(FailureReason.ENGINE_NOT_PACKAGED)
                    }
                    val session = prepare()
                    currentSession = session
                    if (!withContext(bridgeDispatcher) {
                            bridge!!.start(session.profile.path, session.downloads.path, session.password)
                        })
                        throw EngineFailure(FailureReason.fromNative(bridge!!.lastError()))
                    // Do not send credentials to a competing listener in the port-reservation race.
                    // Native RUNNING confirms our listener bound; API identity still gates UI RUNNING.
                    while (bridge!!.state() != 2) {
                        if (bridge!!.state() == 4 || bridge!!.state() == 0)
                            throw EngineFailure(FailureReason.fromNative(bridge!!.lastError()))
                        delay(250)
                    }
                    coroutineScope {
                        val monitor = launch {
                            while (isActive) {
                                if (bridge!!.state() == 4 || bridge!!.state() == 0)
                                    throw EngineFailure(FailureReason.CORE_START)
                                delay(250)
                            }
                        }
                        try { ready(session) } finally { monitor.cancel() }
                    }
                    if (bridge!!.state() != 2) throw EngineFailure(FailureReason.CORE_EXIT)
                    mutableState.value = EngineState.Running("5.3.0", "2.16.2", session.port, now())
                }
                while (isActive) {
                    if (bridge!!.state() != 2) throw EngineFailure(FailureReason.CORE_EXIT)
                    delay(250)
                }
            } catch (_: TimeoutCancellationException) { finish(FailureReason.READY_TIMEOUT) }
              catch (cancelled: CancellationException) { throw cancelled }
              catch (failure: EngineFailure) { finish(failure.reason) }
              catch (_: Exception) { finish(FailureReason.CORE_START) }
              catch (_: LinkageError) { finish(FailureReason.CORE_START) }
        }
    }

    fun stop(budget: Boolean = false) {
        if (stopping) return
        val hadLifetime = consumed
        consumed = true
        stopping = true
        job?.cancel()
        job = scope.launch {
            mutableState.value = EngineState.Stopping
            val clean = cleanup()
            mutableState.value = if (clean) EngineState.Stopped(if (budget) "budget" else null, hadLifetime)
                else EngineState.Failed(FailureReason.STOP_TIMEOUT, true)
            terminal()
        }
    }

    private suspend fun finish(reason: FailureReason) {
        if (stopping) return
        stopping = true
        val clean = cleanup()
        mutableState.value = EngineState.Failed(if (clean) reason else FailureReason.STOP_TIMEOUT, bridge != null)
        terminal()
    }

    private suspend fun cleanup(): Boolean {
        currentSession = null
        val native = bridge ?: return true
        return try {
            native.requestStop()
            withTimeoutOrNull(stopTimeoutMillis) {
                while (native.state() != 0 && native.state() != 4) delay(50)
                true
            } ?: false
        } catch (_: Exception) { false }
          catch (_: LinkageError) { false }
    }
}
