// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

sealed interface EngineState {
    data class Stopped(val reason: String? = null, val resumable: Boolean = false) : EngineState
    data object Starting : EngineState
    data class Running(val version: String, val apiVersion: String, val port: Int,
                       val startedAtMillis: Long,
                       val networkPolicy: NetworkPolicyState = NetworkPolicyState.CHECKING,
                       val downloadPath: String? = null,
                       /** Why [networkPolicy] is PAUSED; empty in every other policy state. */
                       val networkBlocks: Set<NetworkBlock> = emptySet()) : EngineState {
        val policyPaused: Boolean get() = networkPolicy == NetworkPolicyState.PAUSED
    }
    data object Stopping : EngineState
    data class Failed(val reason: FailureReason, val resumable: Boolean = false) : EngineState
}

/** Fixed codes only; upstream errors, paths and credentials never become state or UI text. */
enum class FailureReason {
    ENGINE_NOT_PACKAGED, INVALID_PATH, INVALID_CONFIG, INVALID_CREDENTIAL, ALREADY_STARTED,
    PROCESS_RESTART_REQUIRED, JNI_INIT, QT_INIT, CA_INIT, BIND_FAILED, CREDENTIAL_STORE, CORE_START,
    CORE_EXIT, AUTH_FAILED, IDENTITY_MISMATCH, READY_TIMEOUT, STOP_TIMEOUT, KILLED, FOREGROUND_START_DENIED, STORAGE_UNAVAILABLE;
    companion object {
        fun fromNative(error: String?): FailureReason = entries.firstOrNull {
            it.name == error?.take(512)?.substringBefore(':')
        } ?: CORE_START
    }
}

class EngineFailure(val reason: FailureReason) : Exception(reason.name)
