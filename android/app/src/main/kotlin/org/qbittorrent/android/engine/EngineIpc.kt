// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

import android.os.Bundle

/** Same-UID, unexported Messenger IPC. No password, config path or raw exception on this boundary. */
internal object EngineIpc {
    const val REGISTER = 1
    const val STOP = 3
    const val STATE = 4
    const val TERMINAL_RECEIVED = 5
    fun encode(state: EngineState) = Bundle().apply {
        putString("state", when (state) {
            is EngineState.Stopped -> "STOPPED"
            EngineState.Starting -> "STARTING"
            is EngineState.Running -> "RUNNING"
            EngineState.Stopping -> "STOPPING"
            is EngineState.Failed -> "FAILED"
        })
        when (state) {
            is EngineState.Stopped -> { putString("reason", state.reason); putBoolean("resumable", state.resumable) }
            is EngineState.Failed -> { putString("reason", state.reason.name); putBoolean("resumable", state.resumable) }
            is EngineState.Running -> {
                putString("version", state.version); putString("api", state.apiVersion)
                putInt("port", state.port); putLong("started", state.startedAtMillis)
                putString("network_policy", state.networkPolicy.name)
                putStringArrayList("network_blocks", ArrayList(state.networkBlocks.map { it.name }))
                putString("download_path", state.downloadPath)
            }
            else -> Unit
        }
    }
    fun decode(data: Bundle): EngineState = when (data.getString("state")) {
        "STARTING" -> EngineState.Starting
        "STOPPING" -> EngineState.Stopping
        "STOPPED" -> EngineState.Stopped(data.getString("reason")?.takeIf { it == "budget" }, data.getBoolean("resumable"))
        "RUNNING" -> {
            require(data.getString("version") == "5.3.0" && data.getString("api") == "2.16.2" && data.getInt("port") in 1..65535)
            val policy = NetworkPolicyState.entries.firstOrNull { it.name == data.getString("network_policy") }
                ?: NetworkPolicyState.CHECKING
            EngineState.Running("5.3.0", "2.16.2", data.getInt("port"), data.getLong("started"), policy,
                data.getString("download_path"), data.getStringArrayList("network_blocks").orEmpty()
                    .mapNotNull { name -> NetworkBlock.entries.firstOrNull { it.name == name } }.toSet())
        }
        else -> EngineState.Failed(FailureReason.entries.firstOrNull { it.name == data.getString("reason") }
            ?: FailureReason.CORE_EXIT, data.getBoolean("resumable"))
    }
}
