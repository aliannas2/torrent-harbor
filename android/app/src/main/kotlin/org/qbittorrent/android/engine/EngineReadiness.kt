// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

import kotlinx.coroutines.delay
import org.qbittorrent.android.api.*
import org.qbittorrent.android.api.endpoints.*

/** Called inside EngineRuntime's single overall startup deadline. No anonymous private probes. */
class EngineReadiness(private val keys: ApiKeyStore) {
    suspend fun await(session: EngineSession) {
        var key = keys.read()
        val client = QbtApiClient(session.port, requestTimeoutMillis = 1000) { key }
        val app = AppApi(client)
        val auth = AuthApi(client)
        suspend fun identity() {
            val api = app.webapiVersion()
            val version = app.version().removePrefix("v")
            if (api != AppApi.EXPECTED_API_VERSION || version != "5.3.0")
                throw EngineFailure(FailureReason.IDENTITY_MISMATCH)
        }
        try {
            while (true) {
                try {
                    if (key != null) {
                        try { identity(); return }
                        catch (_: ApiError.Unauthorized) { key = null }
                        catch (_: ApiError.Forbidden) { key = null }
                    }
                    // A stored key is tried once; only current random credentials may bootstrap.
                    auth.login(session.username, session.password)
                    try {
                        key = app.rotateAPIKey().apiKey
                        if (key.isNullOrBlank()) throw EngineFailure(FailureReason.AUTH_FAILED)
                        keys.write(key!!)
                    } finally { auth.logout() }
                    identity()
                    return
                } catch (_: ApiError.EngineDown) { delay(250) }
                  catch (_: ApiError.Io) { delay(250) }
                  catch (_: ApiError.Unauthorized) { throw EngineFailure(FailureReason.AUTH_FAILED) }
                  catch (_: ApiError.Forbidden) { throw EngineFailure(FailureReason.AUTH_FAILED) }
                  catch (_: ApiError) { throw EngineFailure(FailureReason.CORE_START) }
            }
        } finally { client.clearSession() }
    }
}
