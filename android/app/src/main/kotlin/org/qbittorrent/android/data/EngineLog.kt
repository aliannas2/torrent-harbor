// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data

import org.qbittorrent.android.api.endpoints.LogApi
import org.qbittorrent.android.api.model.LogMessage

/** `Log::MsgType` in pinned 5.3.0 `src/base/logger.h`; app events reuse the same scale. */
enum class LogSeverity(val flag: Int) {
    NORMAL(0x1), INFO(0x2), WARNING(0x4), CRITICAL(0x8);
    companion object { fun of(flag: Int) = entries.firstOrNull { it.flag == flag } }
}

/** `log/main` for one engine session. Message ids restart at 0 in every engine process. */
interface EngineLogRepository {
    val fixture: Boolean
    /** Messages with id > [lastKnownId] (-1 for the whole buffer) whose severity is in [severities]. */
    suspend fun messages(lastKnownId: Int, severities: Set<LogSeverity>): List<LogMessage>
}

class ApiEngineLogRepository(private val log: LogApi) : EngineLogRepository {
    override val fixture = false
    override suspend fun messages(lastKnownId: Int, severities: Set<LogSeverity>) = log.main(lastKnownId,
        LogSeverity.NORMAL in severities, LogSeverity.INFO in severities,
        LogSeverity.WARNING in severities, LogSeverity.CRITICAL in severities)
}
