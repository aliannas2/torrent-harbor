// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.data.NetworkChoices

enum class NetworkPolicyState { CHECKING, ALLOWED, PAUSED, ERROR }

internal data class NetworkLink(
    val wifi: Boolean = false,
    val cellular: Boolean = false,
    val metered: Boolean = true,
    val usable: Boolean = false,
) {
    fun allows(choices: NetworkChoices?): Boolean =
        usable && choices != null && (wifi || cellular) &&
            (!wifi || choices.wifi) && (!cellular || choices.cellular) && (!metered || choices.metered)
}

/** Android delivers capabilities and blocked status separately. Ignore events from old defaults. */
internal class DefaultNetwork<T : Any> {
    private var current: T? = null
    private var link: NetworkLink? = null
    private var blocked: Boolean? = null

    fun available(id: T): NetworkLink? {
        if (id == current) return null
        current = id
        link = null
        blocked = null
        return NetworkLink()
    }

    fun capabilities(id: T, value: NetworkLink): NetworkLink? {
        if (id != current) return null
        link = value
        return observation()
    }

    fun blocked(id: T, value: Boolean): NetworkLink? {
        if (id != current) return null
        blocked = value
        return observation()
    }

    fun lost(id: T): NetworkLink? {
        if (id != current) return null
        current = null
        link = null
        blocked = null
        return NetworkLink()
    }

    private fun observation() = link?.let { value -> blocked?.let { if (it) NetworkLink() else value } }
}

/** Owns one engine lifetime. Serialize idempotent hold updates, including a possibly lost reply. */
internal class NetworkPolicy(
    private val setHold: suspend (Boolean) -> Unit,
    private val publish: (NetworkPolicyState) -> Unit,
    private val retryMillis: Long = 2_000,
) {
    suspend fun run(blocked: Flow<Boolean>): Unit = coroutineScope {
        val latest = blocked.stateIn(this, SharingStarted.Eagerly, null)
        var mayOwnHold = false
        while (isActive) {
            val target = latest.first { it != null } == true
            val success = try {
                if (target || mayOwnHold) {
                    // A failed pause may already have reached Qt. The native resume path can
                    // only clear the policy hold, so reconciliation is safe in either outcome.
                    if (target) mayOwnHold = true
                    setHold(target)
                    if (!target) mayOwnHold = false
                }
                true
            } catch (_: ApiError) { false }
            if (latest.value != target) continue
            publish(when {
                !success -> NetworkPolicyState.ERROR
                target -> NetworkPolicyState.PAUSED
                else -> NetworkPolicyState.ALLOWED
            })
            if (success) latest.first { it != target }
            else withTimeoutOrNull(retryMillis) { latest.first { it != target } }
        }
    }
}
