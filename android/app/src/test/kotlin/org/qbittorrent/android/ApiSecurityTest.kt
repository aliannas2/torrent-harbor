// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import okhttp3.mockwebserver.*
import org.junit.*
import org.junit.Assert.*
import org.qbittorrent.android.api.*
import org.qbittorrent.android.api.endpoints.*

class ApiSecurityTest {
    private lateinit var server: MockWebServer
    @Before fun setup() { server = MockWebServer(); server.start(InetAddress.getByName("127.0.0.1"),0) }
    @After fun cleanup() { server.shutdown() }
    @Test fun missingKeyNeverSendsUnauthenticatedNativeCall() = runTest {
        try { AppApi(QbtApiClient(server.port) { null }).version(); fail() }
        catch (error: ApiError) { assertSame(ApiError.Unauthorized,error) }
        assertEquals(0,server.requestCount)
    }
    @Test fun corruptKeyIsRejectedWithoutEchoingHeaderValue() = runTest {
        try { AppApi(QbtApiClient(server.port) { "synthetic\nsecret" }).version(); fail() }
        catch (error: ApiError) {
            assertSame(ApiError.Unauthorized,error)
            assertFalse(error.toString().contains("secret"))
        }
        assertEquals(0,server.requestCount)
    }
    @Test fun bearerReadFromProviderForEveryCall() = runTest {
        var key = "synthetic-one"
        val api = AppApi(QbtApiClient(server.port) { key })
        repeat(2) { server.enqueue(MockResponse().setBody("v5.3.0")) }
        api.version(); key="synthetic-two"; api.version()
        assertEquals("Bearer synthetic-one",server.takeRequest().getHeader("Authorization"))
        assertEquals("Bearer synthetic-two",server.takeRequest().getHeader("Authorization"))
    }
    @Test fun preferencesWriteUsesAFreshLoopbackConnection() = runTest {
        val api = AppApi(QbtApiClient(server.port) { "synthetic" })
        server.enqueue(MockResponse().setBody("{}"))
        server.enqueue(MockResponse())
        api.preferencesJson()
        api.setPreferences(buildJsonObject { put("anonymous_mode", true) })
        val read = checkNotNull(server.takeRequest(2, TimeUnit.SECONDS))
        val write = checkNotNull(server.takeRequest(2, TimeUnit.SECONDS))
        assertEquals("GET", read.method)
        assertEquals("POST", write.method)
        assertEquals(0, write.sequenceNumber)
        assertEquals(2, server.requestCount)
    }
    @Test fun redirectsAreRejectedWithoutForwardingCredentials() = runTest {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location","http://example.invalid/"))
        try { AppApi(QbtApiClient(server.port) { "synthetic" }).version(); fail() }
        catch (error: ApiError.Http) { assertEquals(302,error.status) }
        assertEquals(1,server.requestCount)
    }
    @Test fun cookieBootstrapRetainsCsrfOriginAndClearsAfterLogout() = runTest {
        val client = QbtApiClient(server.port) { null }
        server.enqueue(MockResponse().setHeader("Set-Cookie","QBT_SID_fixture=synthetic; HttpOnly; Path=/").setBody("Ok."))
        server.enqueue(MockResponse().setBody("{\"apiKey\":\"synthetic\"}"))
        server.enqueue(MockResponse())
        server.enqueue(MockResponse().setBody("2.16.2"))
        AuthApi(client).login("synthetic-user","synthetic-password")
        AppApi(client).rotateAPIKey(); AuthApi(client).logout(); AppApi(client).webapiVersion(cookieSession=true)
        val login=server.takeRequest(); val rotate=server.takeRequest(); val logout=server.takeRequest(); val probe=server.takeRequest()
        assertNull(login.getHeader("Authorization"))
        assertEquals("QBT_SID_fixture=synthetic",rotate.getHeader("Cookie"))
        assertEquals("http://127.0.0.1:${server.port}",rotate.getHeader("Origin"))
        assertEquals("http://127.0.0.1:${server.port}/",rotate.getHeader("Referer"))
        assertEquals("QBT_SID_fixture=synthetic",logout.getHeader("Cookie"))
        assertNull(probe.getHeader("Cookie"))
    }
    @Test fun loginAcceptsCapturedNoContentSuccess() = runTest {
        val client = QbtApiClient(server.port) { null }
        server.enqueue(MockResponse().setResponseCode(204)
            .setHeader("Set-Cookie", "QBT_SID_fixture=synthetic; HttpOnly; Path=/"))
        server.enqueue(MockResponse().setBody("{\"apiKey\":\"synthetic\"}"))
        AuthApi(client).login("synthetic-user", "synthetic-password")
        AppApi(client).rotateAPIKey()
        assertNull(server.takeRequest().getHeader("Authorization"))
        assertEquals("QBT_SID_fixture=synthetic",server.takeRequest().getHeader("Cookie"))
    }
    @Test fun unrelatedOrForeignCookiesNeverUsed() = runTest {
        val client=QbtApiClient(server.port) { null }
        server.enqueue(MockResponse().addHeader("Set-Cookie","QBT_SID_foreign=synthetic; Domain=example.invalid; Path=/")
            .addHeader("Set-Cookie","other=synthetic; Path=/"))
        server.enqueue(MockResponse().setBody("2.16.2"))
        AuthApi(client).login("synthetic","synthetic"); AppApi(client).webapiVersion(cookieSession=true)
        server.takeRequest(); assertNull(server.takeRequest().getHeader("Cookie"))
    }
    @Test fun httpErrorsAreTypedAndDoNotIncludeServerSecrets() = runTest {
        val expected=mapOf(400 to ApiError.BadRequest,401 to ApiError.Unauthorized,403 to ApiError.Forbidden,
            404 to ApiError.NotFound,409 to ApiError.Conflict,415 to ApiError.BadRequest,500 to ApiError.EngineDown,503 to ApiError.EngineDown)
        val api=AppApi(QbtApiClient(server.port) { "synthetic" })
        expected.forEach { (status,error) ->
            server.enqueue(MockResponse().setResponseCode(status).setBody("synthetic-sensitive-server-body"))
            try { api.version(); fail() } catch (actual: ApiError) {
                assertSame(error,actual); assertFalse(actual.toString().contains("sensitive")); assertNull(actual.cause)
            }
        }
    }
    @Test fun forbiddenClearsCookieWithoutAuthFallback() = runTest {
        val client=QbtApiClient(server.port) { "synthetic" }
        server.enqueue(MockResponse().setHeader("Set-Cookie","QBT_SID_fixture=synthetic; Path=/"))
        server.enqueue(MockResponse().setResponseCode(403))
        server.enqueue(MockResponse().setBody("2.16.2"))
        AuthApi(client).login("synthetic","synthetic")
        try { AppApi(client).version(); fail() } catch (_: ApiError.Forbidden) { }
        AppApi(client).webapiVersion(cookieSession=true)
        server.takeRequest(); server.takeRequest(); assertNull(server.takeRequest().getHeader("Cookie"))
        assertEquals(3,server.requestCount)
    }
    @Test fun malformedResponseMapsToParse() = runTest {
        server.enqueue(MockResponse().setBody("not-json"))
        try { SyncApi(QbtApiClient(server.port) { "synthetic" }).maindata(0); fail() }
        catch (error: ApiError) { assertSame(ApiError.Parse,error) }
    }
    @Test fun rejectedInputErrorFixtureMapsWithoutEchoingBody() = runTest {
        val fixture=Json.parseToJsonElement(fixture("error")).jsonObject
        server.enqueue(MockResponse().setResponseCode(fixture.getValue("status").jsonPrimitive.int)
            .setBody(fixture.getValue("body").jsonPrimitive.content))
        try { TorrentsApi(QbtApiClient(server.port) { "synthetic" }).properties("bad"); fail() }
        catch (error: ApiError) { assertSame(ApiError.BadRequest,error) }
    }
    @Test fun pendingMetadataAndAddResponsesAccept202() = runTest {
        val api=TorrentsApi(QbtApiClient(server.port) { "synthetic" })
        server.enqueue(MockResponse().setResponseCode(202).setBody(fixture("metadata-url-pending")))
        server.enqueue(MockResponse().setResponseCode(202).setBody(fixture("add-pending")))
        assertNull(api.fetchMetadata("https://example.invalid/test.torrent").info)
        assertEquals(1,api.addUrls(listOf("magnet:synthetic"),AddOptions("/fixture/downloads")).pendingCount)
    }
    @Test fun securityPreferencesCannotBeWrittenByNativeSubset() = runTest {
        val api=AppApi(QbtApiClient(server.port) { "synthetic" })
        listOf("bypass_local_auth","web_ui_address","web_ui_csrf_protection_enabled","web_ui_host_header_validation_enabled").forEach { key ->
            try { api.setPreferences(buildJsonObject { put(key,false) }); fail() }
            catch (_: IllegalArgumentException) { }
        }
        assertEquals(0,server.requestCount)
    }
    @Test fun invalidNumericAndModeResponsesAreParseErrors() = runTest {
        val client=QbtApiClient(server.port) { "synthetic" }
        server.enqueue(MockResponse().setBody("invalid")); server.enqueue(MockResponse().setBody("true"))
        try { AppApi(client).getFreeSpaceAtPath("/fixture/downloads"); fail() } catch (_: ApiError.Parse) { }
        try { TransferApi(client).speedLimitsMode(); fail() } catch (_: ApiError.Parse) { }
    }
    @Test fun closedLoopbackPortMapsToEngineDown() = runTest {
        val port=ServerSocket(0,0,InetAddress.getByName("127.0.0.1")).use { it.localPort }
        try { AppApi(QbtApiClient(port) { "synthetic" }).version(); fail() }
        catch (error: ApiError) { assertSame(ApiError.EngineDown,error) }
    }
}
