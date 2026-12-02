// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.api.endpoints.AppApi
import org.qbittorrent.android.api.endpoints.TorrentsApi
import org.qbittorrent.android.api.model.AddResult
import org.qbittorrent.android.data.DownloadRoot
import org.qbittorrent.android.engine.Credentials
import org.qbittorrent.android.engine.EngineState

class LiveStorageRootsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = compose.activity.application as QbtApplication
    private val controller get() = app.engineController
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun settingsChangeRestartAndRestore() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveStorageRoots") == "true")
        val first = running()
        val initialPid = checkNotNull(controller.servicePid)
        val initialClient = client(first)
        val roots = app.downloadStorage.roots()
        check(roots.size == 2)
        val original = roots.single { it.path == savePath(initialClient) }
        val alternative = roots.single { it != original }
        check(first.downloadPath == original.path)
        val fixture = File.createTempFile("qbt-storage-fixture-", ".bin", File(original.path))
        var hash: String? = null
        var offlineFixture: File? = null
        var offlineHash: String? = null
        try {
            assertSettings(original)
            status("baseline pid=$initialPid external=${original.external}")
            val payload = byteArrayOf(17)
            fixture.writeBytes(payload)
            hash = addStoppedFixture(initialClient, fixture.name, payload)
            verifyFixture(initialClient, hash, fixture, original.path, payload, automatic = true)

            choose(alternative)
            expectPath(initialClient, alternative.path)
            assertSettings(alternative)
            verifyFixture(initialClient, hash, fixture, original.path, payload, automatic = false)
            status("changed external=${alternative.external}")
            closeSettings()
            stop()

            val restarted = start()
            val newPid = checkNotNull(controller.servicePid)
            check(initialPid != newPid)
            val fresh = client(restarted)
            expectPath(fresh, alternative.path)
            assertSettings(alternative)
            verifyFixture(fresh, hash, fixture, original.path, payload, automatic = false)
            status("restarted pid=$newPid external=${alternative.external}")

            // An automatic torrent added at the new default must also keep its path
            // if Settings changes the default while the engine is stopped.
            val second = File.createTempFile("qbt-storage-fixture-", ".bin", File(alternative.path))
            offlineFixture = second
            second.writeBytes(payload)
            offlineHash = addStoppedFixture(fresh, second.name, payload)
            verifyFixture(fresh, offlineHash, second, alternative.path, payload, automatic = true)
            closeSettings()
            stop()

            assertSettings(alternative)
            choose(original)
            runBlocking {
                withTimeout(WAIT) { app.downloadStorage.states.first { it.selected == original.path } }
            }
            closeSettings()
            val restored = start()
            val restoredPid = checkNotNull(controller.servicePid)
            check(restoredPid != initialPid && restoredPid != newPid)
            val restoredClient = client(restored)
            expectPath(restoredClient, original.path)
            assertSettings(original)
            verifyFixture(restoredClient, hash, fixture, original.path, payload, automatic = false)
            verifyFixture(restoredClient, offlineHash, second, alternative.path, payload, automatic = false)
            status("restored pid=$restoredPid external=${original.external}")
        } finally {
            // Restore the ordinary selection even if an assertion failed earlier.
            runBlocking { app.downloadStorage.select(original.path) }
            if (controller.state.value is EngineState.Stopped) {
                instrumentation.runOnMainSync { controller.start() }
            }
            try {
                val current = client(running())
                expectPath(current, original.path)
                runBlocking {
                    for (id in listOfNotNull(hash, offlineHash)) TorrentsApi(current).delete(id)
                }
            } finally {
                check(fixture.delete())
                offlineFixture?.let { check(it.delete()) }
                if (controller.state.value is EngineState.Running) {
                    if (compose.onAllNodesWithTag("settings-back").fetchSemanticsNodes().isNotEmpty()) closeSettings()
                    stop()
                }
            }
        }
        status("complete")
    }

    private fun start(): EngineState.Running {
        compose.onNodeWithText(compose.activity.getString(R.string.engine_start_action)).performClick()
        return running()
    }

    private fun running(): EngineState.Running {
        compose.waitUntil(WAIT) { controller.state.value is EngineState.Running && controller.servicePid != null }
        return controller.state.value as EngineState.Running
    }

    private fun client(state: EngineState.Running) = runBlocking {
        val keys = Credentials(app)
        QbtApiClient(state.port) { keys.read() }.also {
            check(AppApi(it).version().removePrefix("v") == "5.3.0")
            check(AppApi(it).webapiVersion() == "2.16.2")
        }
    }

    private fun savePath(client: QbtApiClient) = runBlocking {
        AppApi(client).preferencesJson().getValue("save_path").jsonPrimitive.content.trimEnd('/')
    }

    private fun expectPath(client: QbtApiClient, path: String) {
        compose.waitUntil(WAIT) { (controller.state.value as? EngineState.Running)?.downloadPath == path }
        check(savePath(client) == path)
    }

    private fun assertSettings(root: DownloadRoot) {
        if (compose.onAllNodesWithTag("settings-back").fetchSemanticsNodes().isEmpty()) {
            compose.onNodeWithTag("open-settings").performClick()
        }
        compose.onNodeWithTag("storage-effective-path").assertIsDisplayed().assertTextEquals(root.path)
        compose.waitUntil(WAIT) { compose.onAllNodesWithTag("storage-free-space").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("storage-free-space").assertIsDisplayed()
    }

    private fun choose(root: DownloadRoot) =
        compose.onNodeWithTag(if (root.external) "storage-external" else "storage-internal").assertIsDisplayed().performClick()

    private fun closeSettings() = compose.onNodeWithTag("settings-back").performClick()

    private fun stop() {
        compose.onNodeWithText(compose.activity.getString(R.string.engine_stop_action)).performClick()
        compose.waitUntil(WAIT) { controller.state.value is EngineState.Stopped }
        compose.waitUntil(WAIT) {
            ParcelFileDescriptor.AutoCloseInputStream(
                instrumentation.uiAutomation.executeShellCommand("pidof io.github.aliannas2.torrentharbor.debug:engine")
            ).bufferedReader().use { it.readText().isBlank() }
        }
    }

    private fun addStoppedFixture(client: QbtApiClient, name: String, payload: ByteArray): String = runBlocking {
        val piece = MessageDigest.getInstance("SHA-1").digest(payload)
        val meta = "d4:infod6:lengthi1e4:name${name.length}:$name" +
            "12:piece lengthi16384e6:pieces20:"
        val bytes = meta.encodeToByteArray() + piece + "ee".encodeToByteArray()
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("torrents", "fixture.torrent", bytes.toRequestBody("application/x-bittorrent".toMediaType()))
            .addFormDataPart("stopped", "true").addFormDataPart("autoTMM", "true").build()
        val result = client.decode<AddResult>(client.upload("torrents", "add", body))
        check(result.failureCount == 0)
        result.addedTorrentIds.single()
    }

    private fun verifyFixture(client: QbtApiClient, hash: String, file: File, root: String, payload: ByteArray,
                              automatic: Boolean) {
        compose.waitUntil(WAIT) {
            val row = runBlocking {
                client.decode<List<JsonObject>>(client.get("torrents", "info", mapOf("hashes" to hash))).singleOrNull()
            }
            row?.get("save_path")?.jsonPrimitive?.content?.trimEnd('/') == root &&
                row["auto_tmm"]?.jsonPrimitive?.booleanOrNull == automatic
        }
        check(file.readBytes().contentEquals(payload))
    }

    private fun status(value: String) {
        instrumentation.sendStatus(2, Bundle().apply { putString("qbt_storage_roots", value) })
    }

    private companion object { const val WAIT = 30_000L }
}
