// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.api

import java.io.IOException
import java.net.ConnectException
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.*

/** One per engine session. No persistent cookies, logging interceptor, redirects or remote base URL. */
class QbtApiClient(port: Int, private val apiKey: () -> String?) {
    init { require(port in 1..65535) }
    private val origin = HttpUrl.Builder().scheme("http").host("127.0.0.1").port(port).build()
    private val cookieJar = SessionCookies(origin)
    private val http = OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(5, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS).cookieJar(cookieJar).build()
    val json = Json { ignoreUnknownKeys = true }

    suspend fun get(scope: String, action: String, params: Map<String, String> = emptyMap(),
                    cookieSession: Boolean = false): ByteArray = request(scope, action, params, null, cookieSession)

    suspend fun post(scope: String, action: String, params: Map<String, String> = emptyMap(),
                     cookieSession: Boolean = false): ByteArray = request(scope, action, emptyMap(),
        FormBody.Builder().apply { params.forEach { (key, value) -> add(key, value) } }.build(), cookieSession)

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
                                body: RequestBody?, cookieSession: Boolean): ByteArray = withContext(Dispatchers.IO) {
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
            http.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    if (response.code == 401 || response.code == 403) cookieJar.clear()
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
                source.readByteArray()
            }
        } catch (_: ConnectException) { throw ApiError.EngineDown }
          catch (_: IOException) { throw ApiError.Io }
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
