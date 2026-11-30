// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.endpoints.AppApi
import org.qbittorrent.android.data.ManagedTrackerSettings
import org.qbittorrent.android.data.ManagedTrackerState
import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.URISyntaxException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal const val TRACKER_LIMIT = 20
private const val MAX_KIB = 256L
private const val MAX_RESPONSE = MAX_KIB * 1024
private const val DAY = 24 * 60 * 60 * 1000L
private const val RETRY = 30 * 60 * 1000L
private const val SOURCE = "https://raw.githubusercontent.com/ngosang/trackerslist/master/trackers_best.txt"

internal fun parseTrackers(body: String): List<String> {
    require(body.toByteArray().size <= MAX_RESPONSE)
    val values = body.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
    require(values.isNotEmpty() && values.size <= 256)
    for (text in values) {
        require(text.length <= 1024 && text.none { it.isISOControl() })
        val uri = try { URI(text) } catch (e: URISyntaxException) { throw IllegalArgumentException("Invalid tracker URI", e) }
        val host = uri.host?.lowercase()?.removeSuffix(".")
        require(uri.scheme in setOf("udp", "http", "https") && host != null &&
            ('.' in host || ':' in host) && !host.endsWith(".local") && !host.endsWith(".localhost") &&
            uri.rawUserInfo == null && uri.rawFragment == null && uri.rawPath.isNotEmpty() &&
            (uri.port in 1..65535 || (uri.port == -1 && uri.scheme != "udp")))
        // Numeric addresses can be checked without DNS, including when offline.
        if (':' in host || host.all { it.isDigit() || it == '.' })
            require(publicAddress(InetAddress.getByName(host)))
    }
    return values.distinct()
}

internal fun publicAddress(address: InetAddress): Boolean {
    if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
        address.isSiteLocalAddress || address.isMulticastAddress) return false
    val bytes = address.address.map { it.toInt() and 255 }
    if (address is Inet6Address) {
        // Global unicast only. This also excludes unique-local and IPv4-mapped addresses.
        return bytes[0] in 0x20..0x3f && bytes.take(4) != listOf(0x20, 1, 0x0d, 0xb8)
    }
    val (first, second, third) = bytes
    return first in 1..223 &&
        !(first == 100 && second in 64..127) &&
        !(first == 192 && second == 0 && third in listOf(0, 2)) &&
        !(first == 198 && second in 18..19) &&
        !(first == 198 && second == 51 && third == 100) &&
        !(first == 203 && second == 0 && third == 113)
}

internal class ManagedTrackers(
    private val context: Context,
    private val settings: ManagedTrackerSettings,
    private val api: AppApi,
) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    suspend fun run() = withContext(Dispatchers.IO) {
        val bundled = context.assets.open("trackers/starter.txt").bufferedReader().use { parseTrackers(it.readText()) }
        var applied: List<String>? = null
        val ticks = flow { while (true) { emit(System.currentTimeMillis()); delay(60_000) } }
        val saved = settings.state.retryWhen { cause, _ ->
            if (cause !is IOException) return@retryWhen false
            emit(ManagedTrackerState(automatic = false))
            delay(2_000)
            true
        }
        combine(saved, ticks) { state, _ -> state }.collect { state ->
            val expected = if (state.apply) (state.urls ?: bundled).take(TRACKER_LIMIT) else emptyList()
            if (applied != expected) {
                try {
                    api.setManagedTrackers(expected)
                    applied = expected
                } catch (_: ApiError) {
                    return@collect
                }
            }
            val now = System.currentTimeMillis()
            val requested = state.request != state.handledRequest
            if (!requested && (!state.automatic || now < state.nextAttempt)) return@collect
            val network = eligibleNetwork() ?: return@collect
            try {
                val snapshot = fetch(network, state.etag)
                val at = System.currentTimeMillis()
                settings.update {
                    it.copy(urls = snapshot?.urls ?: it.urls, etag = snapshot?.etag ?: it.etag.takeIf { snapshot == null },
                        sha256 = snapshot?.sha256 ?: it.sha256, lastAttempt = at, lastSuccess = at,
                        nextAttempt = at + DAY + (0..3_600_000L).random(), failed = false, handledRequest = state.request)
                }
            } catch (_: IOException) {
                recordFailure(state.request, now)
            } catch (_: IllegalArgumentException) {
                recordFailure(state.request, now)
            }
        }
    }

    private fun eligibleNetwork(): Network? {
        val network = connectivity.activeNetwork ?: return null
        val capabilities = connectivity.getNetworkCapabilities(network) ?: return null
        return network.takeIf {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
    }

    @Throws(IOException::class)
    private fun fetch(network: Network, etag: String?): Snapshot? {
        val client = OkHttpClient.Builder()
            .socketFactory(network.socketFactory)
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> = network.getAllByName(hostname).toList()
            })
            .followRedirects(false).followSslRedirects(false)
            .callTimeout(20, TimeUnit.SECONDS).build()
        val request = Request.Builder().url(SOURCE).apply {
            if (etag != null) header("If-None-Match", etag)
        }.build()
        client.newCall(request).execute().use { response ->
            if (response.code == 304 && etag != null) return null
            if (!response.isSuccessful) throw IOException("Tracker source rejected")
            val body = response.body ?: throw IOException("Tracker source empty")
            val buffer = body.source()
            require(!buffer.request(MAX_RESPONSE + 1))
            val bytes = buffer.readByteArray()
            val urls = parseTrackers(bytes.decodeToString(throwOnInvalidSequence = true))
                .asSequence().filter { url ->
                    val host = URI(url).host
                    val addresses = try { network.getAllByName(host) } catch (_: IOException) { emptyArray() }
                    addresses.isNotEmpty() && addresses.all(::publicAddress)
                }.take(TRACKER_LIMIT).toList()
            require(urls.isNotEmpty())
            if (eligibleNetwork() != network) throw IOException("Tracker network changed")
            val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            return Snapshot(urls, response.header("ETag"), sha)
        }
    }

    private suspend fun recordFailure(request: Long, now: Long) {
        settings.update { it.copy(lastAttempt = now, nextAttempt = now + RETRY, failed = true, handledRequest = request) }
    }

    private data class Snapshot(val urls: List<String>, val etag: String?, val sha256: String)
}
