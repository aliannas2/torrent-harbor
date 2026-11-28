// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.security.MessageDigest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.api.endpoints.AddOptions
import org.qbittorrent.android.api.endpoints.AppApi
import org.qbittorrent.android.api.endpoints.TorrentsApi
import org.qbittorrent.android.api.endpoints.TransferApi
import org.qbittorrent.android.data.NetworkChoices
import org.qbittorrent.android.engine.Credentials
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.engine.NetworkPolicyState

/** Run with scripts/m4_network_policy.py, which verifies the APK and restores the AVD radios. */
class LiveNetworkPolicyTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = compose.activity.application as QbtApplication
    private val controller get() = app.engineController
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun androidDefaultNetworkAndNativePauseOwnership() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveNetworkPolicy") == "true")
        check(app.packageName == "org.qbittorrent.android.debug")
        val original = choices()
        var client: QbtApiClient? = null
        var added: String? = null
        var checksPassed = false
        try {
            waitDefault(null)
            waitPolicy(NetworkPolicyState.PAUSED)
            val pid = checkNotNull(controller.servicePid)
            val port = (controller.state.value as EngineState.Running).port
            val keys = Credentials(app)
            val api = QbtApiClient(port) { keys.read() }.also { client = it }
            runBlocking {
                val identity = AppApi(api)
                check(identity.version().trim().removePrefix("v") == "5.3.0")
                check(identity.webapiVersion().trim() == "2.16.2")
            }
            session(api, true)
            status("offline_startup pid=$pid engine=5.3.0 api=2.16.2")

            runBlocking { app.networkSettings.update { NetworkChoices() } }
            compose.onNodeWithTag("open-engine").performClick()
            showPolicy(R.string.policy_paused)
            compose.onNodeWithTag("engine-back").performClick()
            showPolicy(R.string.policy_paused)
            status("engine_and_transfers")

            shell("svc wifi enable")
            waitDefault(NetworkCapabilities.TRANSPORT_WIFI, metered = false)
            expect(api, NetworkPolicyState.ALLOWED, false)
            val torrents = TorrentsApi(api)
            val piece = MessageDigest.getInstance("SHA-1").digest(byteArrayOf(0))
            val info = "d6:lengthi1e4:name18:qbt-policy-fixture12:piece lengthi16384e6:pieces20:".encodeToByteArray() +
                piece + "e".encodeToByteArray()
            val metainfo = "d4:info".encodeToByteArray() + info + "e".encodeToByteArray()
            val hash = runBlocking {
                val result = torrents.addFile(metainfo, AddOptions(app.savePaths.single(), stopped = true))
                check(result.successCount + result.pendingCount == 1)
                result.addedTorrentIds.single()
            }
            added = hash
            stoppedTorrent(api, hash)
            status("wifi_return")

            setSwitch("wifi", true)
            expect(api, NetworkPolicyState.PAUSED, true)
            val transfer = TransferApi(api)
            runBlocking { transfer.pauseSession() }
            setSwitch("wifi", false)
            expect(api, NetworkPolicyState.ALLOWED, true)
            runBlocking { transfer.resumeSession() }
            session(api, false)
            stoppedTorrent(api, hash)
            status("manual_during_policy_preserved")

            runBlocking { transfer.pauseSession() }
            session(api, true)
            shell("svc wifi disable")
            waitDefault(null)
            expect(api, NetworkPolicyState.PAUSED, true)
            shell("svc wifi enable")
            waitDefault(NetworkCapabilities.TRANSPORT_WIFI, metered = false)
            expect(api, NetworkPolicyState.ALLOWED, true)
            runBlocking { transfer.resumeSession() }
            session(api, false)
            stoppedTorrent(api, hash)
            status("loss_return_manual_preserved")

            shell("svc wifi disable")
            shell("svc data enable")
            waitDefault(NetworkCapabilities.TRANSPORT_CELLULAR, metered = true)
            expect(api, NetworkPolicyState.PAUSED, true)
            runBlocking { transfer.resumeSession() }
            session(api, true)
            setSwitch("cellular", false)
            expect(api, NetworkPolicyState.PAUSED, true)
            setSwitch("metered", false)
            expect(api, NetworkPolicyState.ALLOWED, false)
            stoppedTorrent(api, hash)
            setSwitch("metered", true)
            expect(api, NetworkPolicyState.PAUSED, true)
            check(controller.servicePid == pid && shell("pidof org.qbittorrent.android.debug:engine") == pid.toString())
            status("metered_cellular_ui_switches_same_pid")
            checksPassed = true
        } finally {
            try {
                if (client != null && added != null) runBlocking { TorrentsApi(client).delete(added) }
            } finally {
                try {
                    runBlocking { app.networkSettings.update { original } }
                    check(choices() == original)
                    status("settings_restored")
                } finally {
                    if (controller.state.value is EngineState.Running) {
                        if (checksPassed) {
                            compose.onNodeWithText(compose.activity.getString(R.string.engine_stop_action)).performClick()
                        } else {
                            instrumentation.runOnMainSync { controller.stop() }
                        }
                        compose.waitUntil(WAIT) { controller.state.value is EngineState.Stopped }
                        compose.waitUntil(WAIT) { shell("pidof org.qbittorrent.android.debug:engine").isEmpty() }
                        if (checksPassed) status("normal_stop")
                    }
                }
            }
        }
        status("complete")
    }

    private fun choices(): NetworkChoices = runBlocking {
        withTimeout(WAIT) { app.networkSettings.choices.filterNotNull().first() }
    }

    private fun setSwitch(name: String, previouslyOn: Boolean) {
        compose.onNodeWithTag("open-settings").performClick()
        val toggle = compose.onNodeWithTag("setting-network-$name")
        if (previouslyOn) toggle.assertIsOn() else toggle.assertIsOff()
        toggle.performClick()
        compose.waitUntil(WAIT) {
            val value = choices()
            val on = when (name) {
                "wifi" -> value.wifi
                "cellular" -> value.cellular
                "metered" -> value.metered
                else -> error("Unknown test switch")
            }
            on != previouslyOn
        }
        compose.onNodeWithTag("settings-back").performClick()
    }

    private fun expect(client: QbtApiClient, policy: NetworkPolicyState, paused: Boolean) {
        waitPolicy(policy)
        showPolicy(if (policy == NetworkPolicyState.PAUSED) R.string.policy_paused else R.string.policy_allowed)
        session(client, paused)
    }

    private fun waitPolicy(policy: NetworkPolicyState) = compose.waitUntil(WAIT) {
        (controller.state.value as? EngineState.Running)?.networkPolicy == policy
    }

    private fun showPolicy(label: Int) = compose.onNodeWithTag("network-policy-state")
        .assertIsDisplayed().assertTextEquals(compose.activity.getString(label))

    private fun session(client: QbtApiClient, paused: Boolean) = eventually {
        val data = client.decode<JsonObject>(client.get("sync", "maindata", mapOf("rid" to "0")))
        data["server_state"]?.jsonObject?.get("session_state")?.jsonPrimitive?.booleanOrNull == paused
    }

    private fun stoppedTorrent(client: QbtApiClient, hash: String) = eventually {
        val rows = client.decode<List<JsonObject>>(client.get("torrents", "info", mapOf("hashes" to hash)))
        rows.singleOrNull()?.get("state")?.jsonPrimitive?.content == "stoppedDL"
    }

    private fun waitDefault(transport: Int?, metered: Boolean = true) = eventually {
        val manager = app.getSystemService(ConnectivityManager::class.java)
        val network = manager.activeNetwork
        if (transport == null) network == null else {
            val caps = manager.getNetworkCapabilities(network)
            caps?.hasTransport(transport) == true && manager.isActiveNetworkMetered == metered
        }
    }

    private fun eventually(check: suspend () -> Boolean) = runBlocking {
        withTimeout(WAIT) { while (!check()) delay(200) }
    }

    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command)
    ).bufferedReader().use { it.readText().trim() }

    private fun status(checkpoint: String) {
        instrumentation.sendStatus(2, Bundle().apply { putString("qbt_network_policy", checkpoint) })
    }

    private companion object { const val WAIT = 30_000L }
}
