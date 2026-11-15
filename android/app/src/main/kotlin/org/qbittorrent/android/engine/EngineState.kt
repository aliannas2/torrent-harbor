// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

// UI contract only. No service or stub native bridge is packaged here.
sealed interface EngineState {
    data class Stopped(val reason: String? = null, val resumable: Boolean = false) : EngineState
    data object Starting : EngineState
    data class Running(val version: String, val apiVersion: String, val port: Int,
                       val startedAtMillis: Long, val policyPaused: Boolean = false) : EngineState
    data object Stopping : EngineState
    data class Failed(val reason: FailureReason) : EngineState
}
enum class FailureReason { ENGINE_NOT_PACKAGED }
