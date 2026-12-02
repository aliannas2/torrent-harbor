// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.api

import java.io.IOException
import java.net.ConnectException
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.*

/** One per engine session. No persistent cookies, logging interceptor, redirects or remote base URL. */
class QbtApiClient(port: Int, requestTimeoutMillis: Long = 25_000, private val apiKey: () -> String?) {
    init { require(port in 1..65535 && requestTimeoutMillis in 1..25_000) }
    private val origin = HttpUrl.Builder().scheme("http").host("127.0.0.1").port(port).build()
    private val cookieJar = SessionCookies(origin)
    private val http = OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
        // The embedded qBittorrent server drops idle connections after 7 seconds.
        // Keep each loopback call fresh so a Save after an idle form needs no write retry.
        .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(5, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(requestTimeoutMillis, TimeUnit.MILLISECONDS).cookieJar(cookieJar).build()
    val json = Json { ignoreUnknownKeys = true }

    suspend fun get(scope: String, action: String, params: Map<String, String> = emptyMap(),
                    cookieSession: Boolean = false): ByteArray = request(scope, action, params, null, cookieSession)

    suspend fun post(scope: String, action: String, params: Map<String, String> = emptyMap(),
                     cookieSession: Boolean = false): ByteArray = request(scope, action, emptyMap(),
        FormBody.Builder().apply { params.forEach { (key, value) -> add(key, value) } }.build(), cookieSession)

    /** Only the download resolver opts in to displaying a local plugin's error body. */
    internal suspend fun postSearchDownload(params: Map<String, String>): ByteArray =
        request("search", "prepareDownload", emptyMap(),
            FormBody.Builder().apply { params.forEach { (key, value) -> add(key, value) } }.build(),
            cookieSession = false, showSearchError = true)

    suspend fun upload(scope: String, action: String, body: MultipartBody): ByteArray =
        request(scope, action, emptyMap(), body, false)

    fun clearSession() { cookieJar.clear() }

    inline fun <reified T> decode(bytes: ByteArray): T = try {
        json.decodeFromString<T>(bytes.toString(Charsets.UTF_8))
    } catch (_: SerializationException) { throw ApiError.Parse }
      catch (_: IllegalArgumentException) { throw ApiError.Parse }

    suspend fun text(scope: String, action: String, params: Map<String, String> = emptyMap(),
                     cookieSession: Boolean = false): String = get(scope, action, params, cookieSession).toString(Charsets.UTF_8)

    private suspend fun request(scope: String, action: String, params: Map<String, String>,
                                body: RequestBody?, cookieSession: Boolean, showSearchError: Boolean = false): ByteArray = withContext(Dispatchers.IO) {
        require(scope.matches(Regex("[a-z]+")) && action.matches(Regex("[A-Za-z]+")))
        val url = origin.newBuilder().addPathSegments("api/v2/$scope/$action").apply {
            params.forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()
        val builder = Request.Builder().url(url)
            // Preserve source CSRF/Host validation for cookie bootstrap.
            .header("Origin", origin.toString().removeSuffix("/"))
            .header("Referer", origin.toString())
        if (!cookieSession) {
            val key = apiKey()?.takeIf { it.isNotBlank() } ?: throw ApiError.Unauthorized
            // OkHttp's invalid-header exception echoes the value. Reject corrupt keys safely first.
            if (key.any { it <= ' ' || it >= '\u007f' }) throw ApiError.Unauthorized
            builder.header("Authorization", "Bearer $key")
        }
        if (body != null) builder.post(body)
        try {
            suspendCancellableCoroutine { continuation ->
                val call = http.newCall(builder.build())
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (continuation.isActive) continuation.resumeWithException(
                            if (e is ConnectException) ApiError.EngineDown else ApiError.Io)
                    }
                    override fun onResponse(call: Call, response: Response) {
                        try {
                            val bytes = response.use { readResponse(it, showSearchError) }
                            continuation.resume(bytes)
                        } catch (error: Exception) {
                            if (continuation.isActive) continuation.resumeWithException(
                                if (error is IOException) ApiError.Io else error)
                        }
                    }
                })
            }
        } catch (_: ConnectException) { throw ApiError.EngineDown }
          catch (_: IOException) { throw ApiError.Io }
    }

    private fun readResponse(response: Response, showSearchError: Boolean): ByteArray {
                if (!response.isSuccessful) {
                    if (response.code == 401 || response.code == 403) cookieJar.clear()
                    if (showSearchError && response.code in setOf(400, 415)) {
                        val body = response.peekBody(4096).string()
                        val message = body.lineSequence().lastOrNull { it.isNotBlank() }
                            ?.filterNot { it.isISOControl() }?.trim()?.take(512)
                        if (!message.isNullOrEmpty()) throw ApiError.SearchDownload(message)
                    }
                    throw when (response.code) {
                        400, 415, 422 -> ApiError.BadRequest
                        401 -> ApiError.Unauthorized
                        403 -> ApiError.Forbidden
                        404 -> ApiError.NotFound
                        409 -> ApiError.Conflict
                        in 500..599 -> ApiError.EngineDown
                        else -> ApiError.Http(response.code)
                    }
                }
                val source = response.body?.source() ?: throw ApiError.Parse
                // Bound responses before allocation; exports larger than this need UI-7 streaming.
                if (source.request(MAX_RESPONSE_BYTES + 1) && source.buffer.size > MAX_RESPONSE_BYTES) throw ApiError.Parse
                return source.readByteArray()
    }

    private class SessionCookies(private val origin: HttpUrl) : CookieJar {
        private var cookies = emptyList<Cookie>()
        @Synchronized override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            if (url.host == origin.host && url.port == origin.port) {
                this.cookies = cookies.filter { it.name.startsWith("QBT_SID_") && it.matches(origin) }
            }
        }
        @Synchronized override fun loadForRequest(url: HttpUrl): List<Cookie> =
            if (url.host == origin.host && url.port == origin.port) cookies.filter {
                it.expiresAt > System.currentTimeMillis() && it.matches(url)
            } else emptyList()
        @Synchronized fun clear() { cookies = emptyList() }
    }
    companion object { const val MAX_RESPONSE_BYTES = 16L * 1024 * 1024 }
}
