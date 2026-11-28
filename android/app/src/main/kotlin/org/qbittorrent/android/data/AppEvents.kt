// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data

import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.engine.NetworkPolicyState
import org.qbittorrent.android.engine.FailureReason

/** What produced an app event. [POLICY] and [EXPORT] are hooks for the M4 service and export packages. */
enum class AppEventCategory { ENGINE, POLICY, ADD, IMPORT, SETTINGS, EXPORT }

@Serializable
data class AppEvent(val id: Long, val timeMillis: Long, val severity: LogSeverity, val category: AppEventCategory, val message: String)

/** Where UI-side sources record app events. */
fun interface AppEventSink {
    fun record(category: AppEventCategory, severity: LogSeverity, message: String)
    companion object { val None = AppEventSink { _, _, _ -> } }
}

/**
 * Bounded app-event history (UI-PLAN 5.8): the newest [capacity] events, persisted as JSON lines
 * in an app-private [file]. Messages are redacted before they are kept, so the file never holds a
 * credential. Loading and writing run on [io]; events recorded before the file is read are kept
 * after the loaded ones. An unreadable file or line is skipped, never fatal.
 */
class AppEventLog(
    private val file: File?,
    private val capacity: Int = APP_EVENT_CAPACITY,
    private val clock: () -> Long = System::currentTimeMillis,
    io: CoroutineDispatcher = Dispatchers.IO,
) : AppEventSink {
    private val _events = MutableStateFlow<List<AppEvent>>(emptyList())
    val events: StateFlow<List<AppEvent>> = _events.asStateFlow()
    private val json = Json { ignoreUnknownKeys = true }
    private val writes = Channel<Unit>(Channel.CONFLATED)
    @Volatile private var loaded = false

    init {
        require(capacity > 0)
        CoroutineScope(SupervisorJob() + io).launch {
            val stored = file?.let(::read).orEmpty()
            _events.update { pending ->
                val maxId = stored.maxOfOrNull { it.id } ?: -1
                (stored + pending.mapIndexed { i, e -> e.copy(id = maxId + 1 + i) }).takeLast(capacity)
            }
            loaded = true
            if (file != null) for (ignored in writes) write(file, _events.value)
        }
    }

    override fun record(category: AppEventCategory, severity: LogSeverity, message: String) {
        val text = redactLog(message)
        _events.update { list ->
            val id = (list.lastOrNull()?.id ?: -1) + 1
            (list + AppEvent(id, clock(), severity, category, text)).takeLast(capacity)
        }
        writes.trySend(Unit)
    }

    /** True once the persisted history has been merged; for tests and diagnostics. */
    val isLoaded: Boolean get() = loaded

    private fun read(file: File): List<AppEvent> = try {
        if (!file.exists()) emptyList() else file.readLines().mapNotNull { line ->
            try { json.decodeFromString(AppEvent.serializer(), line) } catch (_: SerializationException) { null }
                catch (_: IllegalArgumentException) { null }
        }.sortedBy { it.id }.takeLast(capacity)
    } catch (_: IOException) { emptyList() }

    private fun write(file: File, events: List<AppEvent>) {
        try {
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(events.joinToString("") { json.encodeToString(AppEvent.serializer(), it) + "\n" })
            if (!tmp.renameTo(file)) tmp.delete()
        } catch (_: IOException) { }
    }
}

const val APP_EVENT_CAPACITY = 2_000

/**
 * Records engine transitions observed by the UI process (UI-side source; the service itself does
 * not record yet). Process-scoped so an activity recreation re-observing the same state adds
 * nothing. The controller's placeholder state before the service reports is the baseline and is
 * not recorded.
 */
class EngineEventRecorder(private val sink: AppEventSink) {
    private var last: String? = key(EngineState.Failed(
        FailureReason.ENGINE_NOT_PACKAGED))
    private var policyPaused = false

    @Synchronized fun observe(state: EngineState) {
        val key = key(state)
        val running = state as? EngineState.Running
        if (key != last) {
            last = key
            when (state) {
                EngineState.Starting -> sink.record(AppEventCategory.ENGINE, LogSeverity.INFO, "Engine starting")
                is EngineState.Running -> sink.record(AppEventCategory.ENGINE, LogSeverity.INFO,
                    "Engine running: qBittorrent ${state.version}, Web API ${state.apiVersion}, loopback port ${state.port}")
                EngineState.Stopping -> sink.record(AppEventCategory.ENGINE, LogSeverity.INFO, "Engine stopping")
                is EngineState.Stopped -> sink.record(AppEventCategory.ENGINE, LogSeverity.INFO,
                    "Engine stopped" + (state.reason?.let { ": $it" } ?: "") + if (state.resumable) " (resumable)" else "")
                is EngineState.Failed -> sink.record(AppEventCategory.ENGINE, LogSeverity.CRITICAL,
                    "Engine failed: ${state.reason.name}" + if (state.resumable) " (resumable)" else "")
            }
        }
        val paused = when (running?.networkPolicy) {
            NetworkPolicyState.PAUSED -> true
            NetworkPolicyState.ALLOWED, null -> false
            else -> policyPaused
        }
        if (running != null && paused != policyPaused) sink.record(AppEventCategory.POLICY,
            if (paused) LogSeverity.WARNING else LogSeverity.INFO,
            if (paused) "Transfers paused by network policy" else "Network policy allows transfers again")
        policyPaused = paused
    }

    private fun key(state: EngineState) = when (state) {
        is EngineState.Running -> "running-${state.port}-${state.startedAtMillis}"
        else -> state.toString()
    }
}
