// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.api.endpoints.AppApi
import org.qbittorrent.android.engine.Credentials
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.ui.add.AddTags

/** Run only on the named test AVD with a hash-verified, staged realEngineDebug APK. */
class LiveAddInputTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = compose.activity.application as QbtApplication
    private val controller get() = app.engineController
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun benignAddInputsAndEngineHealth() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveAddInput") == "true")
        check(app.packageName == "io.github.aliannas2.torrentharbor.debug")
        compose.waitUntil(WAIT) { controller.state.value is EngineState.Running && controller.servicePid != null }
        val port = (controller.state.value as EngineState.Running).port
        val pid = checkNotNull(controller.servicePid)
        val keyStore = Credentials(app)
        val client = QbtApiClient(port) { keyStore.read() }
        val fixtures = instrumentation.context.assets.open("inputs.json").bufferedReader().use {
            Json.parseToJsonElement(it.readText()).jsonObject.getValue("cases").jsonArray
        }.associate { entry ->
            val fixture = entry.jsonObject
            fixture.getValue("label").jsonPrimitive.content to fixture.getValue("input").jsonPrimitive.content
        }

        try {
            checkHealth(client, pid)
            status("baseline engine=5.3.0 api=2.16.2 pid=$pid torrents=0")
            runBlocking {
                // The pinned offline metadata export returns Conflict for a recognized but
                // uncached torrent id. Unlike fetchMetadata, it starts no metadata download.
                for (label in VALID_MAGNETS) {
                    try {
                        client.post("torrents", "saveMetadata", mapOf("source" to fixtures.getValue(label)))
                        error("Expected recognized but uncached metadata: $label")
                    } catch (e: ApiError.Conflict) {
                        // The engine parsed a valid id, with no existing metadata to export.
                    }
                }
            }
            status("native_supported recognized=${VALID_MAGNETS.size}")

            for (label in REJECTED_MAGNETS) {
                val input = fixtures.getValue(label)
                val key = checkNotNull(keyStore.read())
                assertMagnetError(port, key, "add", "urls", input)
                checkHealth(client, pid)
                assertMagnetError(port, key, "fetchMetadata", "source", input)
                checkHealth(client, pid)
            }
            status("native_rejection cases=${REJECTED_MAGNETS.size} endpoints=2 status=400 pid=$pid torrents=0")

            compose.onNodeWithTag("transfers.fab_add").assertIsDisplayed().performClick()
            for (label in REJECTED_MAGNETS + listOf("plain http", "ftp")) {
                paste(fixtures.getValue(label))
                val expected = if (label in REJECTED_MAGNETS) R.string.add_reject_magnet else R.string.add_reject_url
                inAddList(AddTags.REJECTION)
                compose.onNodeWithText(compose.activity.getString(expected)).assertIsDisplayed()
                inAddList(AddTags.PASTE_FIELD).assertIsDisplayed()
            }
            paste(fixtures.getValue("magnet hybrid xt.1 xt.2"))
            compose.onNodeWithTag(AddTags.CONFIRM).assertIsDisplayed().assertIsEnabled()
            checkHealth(client, pid)
            compose.onNodeWithTag(AddTags.CANCEL).assertIsDisplayed().performClick()
            status("android_add rejected=4 confirm_visible=true pid=$pid torrents=0")

            compose.onNodeWithTag("transfers.menu").assertIsDisplayed().performClick()
            compose.onNodeWithTag("transfers.menu.stop_engine").assertIsDisplayed().performClick()
            waitStopped()
            status("complete")
        } finally {
            if (controller.state.value is EngineState.Running) {
                instrumentation.runOnMainSync { controller.stop() }
                waitStopped()
            }
        }
    }

    private fun paste(value: String) {
        inAddList(AddTags.PASTE_FIELD).performTextReplacement(value)
        inAddList(AddTags.PASTE_USE).performClick()
    }

    private fun inAddList(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag(AddTags.LIST).performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag).assertIsDisplayed()
    }

    private fun checkHealth(client: QbtApiClient, pid: Int) = runBlocking {
        withTimeout(WAIT) {
            val api = AppApi(client)
            check(api.version().trim().removePrefix("v") == "5.3.0" && api.webapiVersion().trim() == "2.16.2")
            check(client.decode<List<JsonObject>>(client.get("torrents", "info")).isEmpty())
            check(controller.state.value is EngineState.Running && controller.servicePid == pid && enginePid() == pid)
        }
    }

    private fun assertMagnetError(port: Int, key: String, action: String, field: String, input: String) {
        val origin = "http://127.0.0.1:$port"
        val body = "$field=${URLEncoder.encode(input, "UTF-8")}".toByteArray()
        val connection = URL("$origin/api/v2/torrents/$action").openConnection(Proxy.NO_PROXY) as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 5_000
            connection.readTimeout = 15_000
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer $key")
            connection.setRequestProperty("Origin", origin)
            connection.setRequestProperty("Referer", "$origin/")
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
            val code = connection.responseCode
            check(code == 400) { "Expected HTTP 400 from $action, got $code" }
            val error = connection.errorStream.bufferedReader().use { it.readText() }
            check("Invalid or unsupported magnet link." in error && input !in error) {
                "$action did not return the sanitized magnet validation error"
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun enginePid() = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand("pidof io.github.aliannas2.torrentharbor.debug:engine")
    ).bufferedReader().use { it.readText().trim().toIntOrNull() }

    private fun waitStopped() =
        compose.waitUntil(WAIT) { controller.state.value is EngineState.Stopped && enginePid() == null }

    private fun status(value: String) {
        instrumentation.sendStatus(2, Bundle().apply { putString("qbt_add_input", value) })
    }

    private companion object {
        const val WAIT = 45_000L
        val VALID_MAGNETS = listOf("magnet v1 hex with dn", "magnet v1 base32", "magnet v2 btmh",
            "magnet hybrid xt.1 xt.2", "bare v1 hash", "bare v2 hash")
        val REJECTED_MAGNETS = listOf("magnet without xt", "magnet unknown topic")
    }
}
