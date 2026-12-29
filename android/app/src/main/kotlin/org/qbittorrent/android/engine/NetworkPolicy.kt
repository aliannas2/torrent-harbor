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

/** Why transfers may not use the default network. WIFI, CELLULAR and METERED each name a switch the user can turn on. */
enum class NetworkBlock(val setting: Boolean = false) {
    OFFLINE, SYSTEM, UNSUPPORTED, SETTINGS_UNREAD, WIFI(true), CELLULAR(true), METERED(true)
}

internal data class NetworkLink(
    val wifi: Boolean = false,
    val cellular: Boolean = false,
    val metered: Boolean = true,
    val usable: Boolean = false,
    val systemBlocked: Boolean = false,
    val unsupported: Boolean = false,
) {
    /** Every reason that has to be cleared, so a metered cellular link can name both of its switches. */
    fun blocks(choices: NetworkChoices?): Set<NetworkBlock> = when {
        systemBlocked -> setOf(NetworkBlock.SYSTEM)
        unsupported -> setOf(NetworkBlock.UNSUPPORTED)
        !usable -> setOf(NetworkBlock.OFFLINE)
        !wifi && !cellular -> setOf(NetworkBlock.UNSUPPORTED)
        choices == null -> setOf(NetworkBlock.SETTINGS_UNREAD)
        else -> buildSet {
            if (wifi && !choices.wifi) add(NetworkBlock.WIFI)
            if (cellular && !choices.cellular) add(NetworkBlock.CELLULAR)
            if (metered && !choices.metered) add(NetworkBlock.METERED)
        }
    }

    fun allows(choices: NetworkChoices?): Boolean = blocks(choices).isEmpty()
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

    private fun observation() = link?.let { value -> blocked?.let { if (it) NetworkLink(systemBlocked = true) else value } }
}

/** Owns one engine lifetime. Serialize idempotent hold updates, including a possibly lost reply. */
internal class NetworkPolicy(
    private val setHold: suspend (Boolean) -> Unit,
    private val publish: (NetworkPolicyState) -> Unit,
    private val retryMillis: Long = 2_000,
) {
    suspend fun run(blocked: Flow<Boolean>): Unit = coroutineScope {
        val latest = blocked.stateIn(this, SharingStarted.Eagerly, null)
        while (isActive) {
            val target = latest.first { it != null } == true
            val success = try {
                // The native session starts held. Send the first decision explicitly, and
                // reconcile to the latest decision even if the previous reply was lost.
                setHold(target)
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
