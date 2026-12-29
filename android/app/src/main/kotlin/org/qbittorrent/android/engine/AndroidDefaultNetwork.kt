// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow

/** Called and collected on the engine service's main dispatcher. */
internal fun defaultNetwork(context: Context) = callbackFlow {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val tracker = DefaultNetwork<Network>()
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            tracker.available(network)?.let { trySend(it) }
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            tracker.capabilities(network, capabilities.toLink())?.let { trySend(it) }
        }

        override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
            tracker.blocked(network, blocked)?.let { trySend(it) }
        }

        override fun onLost(network: Network) {
            tracker.lost(network)?.let { trySend(it) }
        }
    }
    try {
        manager.registerDefaultNetworkCallback(callback, Handler(Looper.getMainLooper()))
    } catch (_: SecurityException) {
        trySend(NetworkLink())
        awaitClose()
        return@callbackFlow
    }
    // Registration delivers a current default's capabilities and blocked status. A device
    // already offline has no initial onLost, so seed that case outside the callbacks.
    if (manager.activeNetwork == null) trySend(NetworkLink())
    awaitClose { manager.unregisterNetworkCallback(callback) }
}.buffer(Channel.CONFLATED)

private fun NetworkCapabilities.toLink(): NetworkLink {
    // For VPNs Android may expose inherited transports and metering in the default
    // capabilities. No public underlying-network list on the supported SDKs.
    return NetworkLink(
        wifi = hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
        cellular = hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
        metered = !hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
        usable = hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED),
        unsupported = OTHER_TRANSPORTS.any { hasTransport(it) },
    )
}

// These are inlined transport IDs. hasTransport returns false for IDs unknown to the device.
@SuppressLint("InlinedApi")
private val OTHER_TRANSPORTS = intArrayOf(
    NetworkCapabilities.TRANSPORT_ETHERNET, NetworkCapabilities.TRANSPORT_BLUETOOTH,
    NetworkCapabilities.TRANSPORT_LOWPAN, NetworkCapabilities.TRANSPORT_WIFI_AWARE,
    NetworkCapabilities.TRANSPORT_USB, NetworkCapabilities.TRANSPORT_THREAD, NetworkCapabilities.TRANSPORT_SATELLITE,
)
