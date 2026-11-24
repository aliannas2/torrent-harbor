// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.log

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import androidx.lifecycle.ViewModel
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.model.LogMessage
import org.qbittorrent.android.data.AppEvent
import org.qbittorrent.android.data.EngineLogRepository
import org.qbittorrent.android.data.LogSeverity
import org.qbittorrent.android.data.redactLog

enum class LogSource { ENGINE, APP }

/** One displayed row; engine timestamps (seconds) are converted to milliseconds. */
data class LogRow(val key: String, val timeMillis: Long, val severity: LogSeverity, val source: LogSource,
                  val label: String, val message: String)

data class LogUiState(
    /** An engine session is bound; false while the engine is not RUNNING. */
    val bound: Boolean = false,
    val fixture: Boolean = false,
    /** Engine rows of the bound session, oldest first, at most [ENGINE_ROW_LIMIT]. */
    val engineRows: List<LogMessage> = emptyList(),
    /** `last_known_id` for the next request; -1 requests the whole engine buffer. */
    val cursor: Int = -1,
    val loaded: Boolean = false,
    val error: ApiError? = null,
    val severities: Set<LogSeverity> = LogSeverity.entries.toSet(),
    val sources: Set<LogSource> = LogSource.entries.toSet(),
)

/** Engine rows kept for display; the engine's own buffer holds up to 20,000 (`MAX_LOG_MESSAGES`). */
const val ENGINE_ROW_LIMIT = 5_000
/** Upper bound of copied or shared text, well under the Binder transaction limit. */
const val EXPORT_MAX_CHARS = 256 * 1024

/**
 * Log screen (UI-PLAN 5.8). Engine rows come from `log/main` paged by `last_known_id`; app events
 * come from the bounded app history. Severity flags are sent to the engine (as the WebUI does), so
 * changing them, or binding a new engine session, resets the cursor and the engine rows. Results
 * from an earlier session or filter are discarded. [poll] runs only while the screen is visible.
 */
class LogViewModel(
    private val appEvents: StateFlow<List<AppEvent>>,
    private val intervalMillis: Long = 1_500,
    private val backoffMillis: Long = 5_000,
) : ViewModel() {
    private val _state = MutableStateFlow(LogUiState())
    val state: StateFlow<LogUiState> = _state.asStateFlow()
    val events: StateFlow<List<AppEvent>> get() = appEvents

    private var session: String? = null
    private var repository: EngineLogRepository? = null
    private var generation = 0L
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val bindings = MutableStateFlow(0L)

    /** [session] is one engine incarnation (port and start time); null while no engine is RUNNING. */
    fun bind(session: String?, repository: EngineLogRepository?) {
        if (session == this.session && repository === this.repository) return
        this.session = session
        this.repository = repository
        generation++
        _state.update { LogUiState(bound = repository != null, fixture = repository?.fixture == true,
            severities = it.severities, sources = it.sources) }
        bindings.value = generation
    }

    fun toggleSeverity(severity: LogSeverity) {
        generation++
        _state.update { s ->
            val severities = if (severity in s.severities) s.severities - severity else s.severities + severity
            // The engine filters by these flags, so earlier rows and the cursor no longer apply.
            s.copy(severities = severities, engineRows = emptyList(), cursor = -1, loaded = false, error = null)
        }
        wake.trySend(Unit)
    }

    fun toggleSource(source: LogSource) {
        _state.update { s -> s.copy(sources = if (source in s.sources) s.sources - source else s.sources + source) }
        wake.trySend(Unit)
    }

    /** Requests an immediate read after an error instead of waiting for the backoff. */
    fun retry() { wake.trySend(Unit) }

    /**
     * Lifecycle-owned polling; cancel it (leave STARTED) to stop all reads. Each bound session gets
     * its own loop, and the previous one is cancelled without waiting, so a reply still pending from
     * a stopped engine cannot delay the new session's reads (it is discarded when it arrives).
     */
    suspend fun poll(): Unit = coroutineScope {
        var loop: Job? = null
        bindings.collect { loop?.cancel(); loop = launch { pollSession() } }
    }

    private suspend fun pollSession() {
        while (true) {
            // Wake-ups queued before this read are answered by it.
            wake.tryReceive()
            val ok = refresh()
            withTimeoutOrNull(if (ok) intervalMillis else backoffMillis) { wake.receive() }
        }
    }

    /** One `log/main` request for the bound session; false after an error. */
    suspend fun refresh(): Boolean {
        val repo = repository ?: return true
        val request = _state.value
        if (LogSource.ENGINE !in request.sources || request.severities.isEmpty()) return true
        val owner = generation
        val messages = try { repo.messages(request.cursor, request.severities) } catch (e: ApiError) {
            if (owner == generation) _state.update { it.copy(error = e) }
            return false
        }
        if (owner != generation) return true
        _state.update { s ->
            val fresh = messages.filter { it.id > s.cursor }.sortedBy { it.id }
            s.copy(engineRows = (s.engineRows + fresh).takeLast(ENGINE_ROW_LIMIT),
                cursor = maxOf(s.cursor, fresh.lastOrNull()?.id ?: s.cursor), loaded = true, error = null)
        }
        return true
    }

    fun rows(): List<LogRow> = logRows(_state.value, appEvents.value)

    /** Redacted plain text of the filtered rows, newest kept when over [maxChars]. */
    fun exportText(secrets: Collection<String>, zone: ZoneId = ZoneId.systemDefault(), maxChars: Int = EXPORT_MAX_CHARS): String =
        logExport(rows(), secrets, zone, maxChars)
}

/** Filtered rows, newest first. Engine and app sources are filtered client-side here too. */
fun logRows(state: LogUiState, events: List<AppEvent>): List<LogRow> {
    val engine = if (LogSource.ENGINE !in state.sources) emptyList() else state.engineRows.mapNotNull { m ->
        val severity = LogSeverity.of(m.type)?.takeIf { it in state.severities } ?: return@mapNotNull null
        LogRow("e-${m.id}", m.timestamp * 1000, severity, LogSource.ENGINE, "Engine", m.message)
    }
    val app = if (LogSource.APP !in state.sources) emptyList() else events.filter { it.severity in state.severities }.map { e ->
        LogRow("a-${e.id}", e.timeMillis, e.severity, LogSource.APP, "App · ${e.category.name.lowercase()}", e.message)
    }
    return (engine + app).sortedWith(compareByDescending<LogRow> { it.timeMillis }
        .thenByDescending { it.key.substringAfter('-').toLongOrNull() ?: 0 })
}

private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

/** [rows] are newest first; the text is oldest first and keeps the newest lines within [maxChars]. */
fun logExport(rows: List<LogRow>, secrets: Collection<String>, zone: ZoneId, maxChars: Int): String {
    val lines = ArrayDeque<String>()
    var size = 0
    for (row in rows) {
        val line = redactLog("${TIME.format(Instant.ofEpochMilli(row.timeMillis).atZone(zone))} ${row.severity.name} " +
            "[${row.label}] ${row.message.replace('\n', ' ')}", secrets)
        if (size + line.length + 1 > maxChars) break
        lines.addFirst(line); size += line.length + 1
    }
    val header = "qBittorrent for Android log (redacted), ${lines.size} of ${rows.size} entries"
    return (listOf(header) + lines).joinToString("\n")
}

data class LogBinding(val session: String, val repository: EngineLogRepository)

/** As for Settings: a live visit binds only a RUNNING [session] and never the fakeEngine fixture. */
fun logBinding(live: Boolean, session: String?, liveRepository: EngineLogRepository?, fixture: EngineLogRepository?): LogBinding? =
    if (live) session?.let { s -> liveRepository?.let { LogBinding(s, it) } }
    else fixture?.let { LogBinding("fixture", it) }
