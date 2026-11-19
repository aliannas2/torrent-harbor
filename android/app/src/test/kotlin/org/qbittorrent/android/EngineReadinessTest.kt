// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import okhttp3.mockwebserver.*
import org.junit.Assert.*
import org.junit.Test
import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.engine.*

class EngineReadinessTest {
    private class Keys(var key: String? = null) : ApiKeyStore {
        override fun read() = key
        override fun write(key: String) { this.key = key }
    }
    private fun session(port: Int) = EngineSession(File("/owned/profile"), File("/owned/downloads"), port,
        "test-only-user00", "test-only-current-password")
    @Test fun bootstrapLogsInRotatesPersistsLogsOutThenVerifiesBearerIdentity() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(204).addHeader("Set-Cookie", "QBT_SID_test=test-only; Path=/"))
            server.enqueue(MockResponse().setBody("{\"apiKey\":\"test-only-key\"}"))
            server.enqueue(MockResponse().setBody(""))
            server.enqueue(MockResponse().setBody("2.16.2"))
            server.enqueue(MockResponse().setBody("v5.3.0"))
            val keys = Keys()
            EngineReadiness(keys).await(session(server.port))
            assertEquals("test-only-key", keys.key)
            val requests = (1..5).map { server.takeRequest(1, TimeUnit.SECONDS)!! }
            assertEquals(listOf("/api/v2/auth/login", "/api/v2/app/rotateAPIKey", "/api/v2/auth/logout",
                "/api/v2/app/webapiVersion", "/api/v2/app/version"), requests.map { it.path })
            assertNull(requests[0].getHeader("Authorization"))
            assertNotNull(requests[1].getHeader("Cookie"))
            assertEquals("Bearer test-only-key", requests[3].getHeader("Authorization"))
            assertNull(requests[3].getHeader("Cookie"))
        }
    }
    @Test fun validStoredKeySkipsCookieBootstrap() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("2.16.2")); server.enqueue(MockResponse().setBody("5.3.0"))
            EngineReadiness(Keys("test-only-key")).await(session(server.port))
            assertEquals(2, server.requestCount)
            assertEquals("Bearer test-only-key", server.takeRequest().getHeader("Authorization"))
        }
    }
    @Test fun invalidStoredKeyCanUseOnlyCurrentCookieCredentials() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(403))
            server.enqueue(MockResponse().setResponseCode(401))
            try { EngineReadiness(Keys("test-only-stale")).await(session(server.port)); fail("Auth accepted") }
            catch (failure: EngineFailure) { assertEquals(FailureReason.AUTH_FAILED, failure.reason) }
            assertEquals("/api/v2/app/webapiVersion", server.takeRequest().path)
            assertEquals("/api/v2/auth/login", server.takeRequest().path)
            assertEquals(2, server.requestCount)
        }
    }
    @Test fun wrongIdentityNeverSucceedsOrRotatesValidKey() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("2.16.2")); server.enqueue(MockResponse().setBody("v5.4.0"))
            try { EngineReadiness(Keys("test-only-key")).await(session(server.port)); fail("Wrong identity accepted") }
            catch (failure: EngineFailure) { assertEquals(FailureReason.IDENTITY_MISMATCH, failure.reason) }
            assertEquals(2, server.requestCount)
        }
    }
    @Test fun overallDeadlineCancelsSlowHttpCall() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("2.16.2").setBodyDelay(5, TimeUnit.SECONDS))
            val client = QbtApiClient(server.port) { "test-only-key" }
            val start = System.nanoTime()
            assertNull(withTimeoutOrNull(150) { client.text("app", "webapiVersion") })
            assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) < 1500)
        }
    }
}
