// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.api.endpoints.AppApi
import org.qbittorrent.android.api.endpoints.LogApi
import org.qbittorrent.android.api.model.LogMessage
import org.qbittorrent.android.data.AppEventCategory
import org.qbittorrent.android.data.LogSeverity
import org.qbittorrent.android.engine.Credentials
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.ui.components.Tags
import org.qbittorrent.android.ui.settings.SettingsRow
import org.qbittorrent.android.ui.settings.SettingsTags

/** Run only through scripts/ui6_live.py, which verifies the named AVD and installed APK. */
class LiveSettingsLogTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val app get() = compose.activity.application as QbtApplication
    private val controller get() = app.engineController
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val clipboard get() = app.getSystemService(ClipboardManager::class.java)
    private var clipboardUsed = false

    @Test fun settingsLogAndOrdinaryEngineRestart() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("ui6Live") == "true")
        check(app.packageName == "io.github.aliannas2.torrentharbor.debug")
        val old = awaitEngine()
        awaitTag(NAV_SETTINGS).assertIsDisplayed()
        val first = client(old)
        network {
            identity(first)
            check(first.decode<List<JsonObject>>(first.get("torrents", "info")).isEmpty()) {
                "The named AVD needs an empty transfer list for this check"
            }
        }
        status("authenticated engine=5.3.0 api=2.16.2 pid=${old.pid}")

        var priorClip: ClipData? = null
        try {
            val original = verifySettings(old)
            openHubRow("log", "log")
            awaitClipboardFocus()
            priorClip = compose.runOnIdle { clipboard.primaryClip }
            clipboardUsed = true
            val oldSessionRow = verifyLiveLog(old, original)
            verifyRedactedCopy()
            back(HUB)
            pressStop()
            waitStopped(old.pid)
            status("normal_stop pid=${old.pid} exited=true")

            // Engine -> Diagnostics keeps the log reachable while the engine is stopped.
            awaitTag("engine.start")
            tapScrolled("open-log"); awaitTag("log").assertIsDisplayed()
            awaitTag("log-engine-unavailable")
            click("log-source-app")
            awaitTag("log-empty")
            back("engine.start")
            click("engine.start")
            val fresh = awaitEngine()
            awaitTag("engine.stop").assertIsDisplayed()
            back(HUB)
            check(fresh.pid != old.pid) { "Engine PID was reused" }
            val second = client(fresh)
            network { identity(second) }
            status("restart engine=5.3.0 api=2.16.2 pid=${fresh.pid}")

            openPrivacy()
            assertSetting(original)
            compose.onNodeWithTag("settings-save").assertIsNotEnabled()
            check(network { preference(fresh) } == original)
            status("fresh_settings original=$original")
            back(HUB)

            openHubRow("log", "log")
            click("log-source-app")
            val freshPage = network { page(fresh, -1) }
            check(freshPage.isNotEmpty() && freshPage.none { oldSessionRow.message == it.message })
            val firstFreshRow = freshPage.minBy { it.id }
            check(firstFreshRow.id < oldSessionRow.id) { "Expected startup rows below the old session cursor" }
            showLogRow(firstFreshRow)
            val exported = copyLog()
            check(engineLines(exported).isNotEmpty() && oldSessionRow.message !in exported) {
                "The restarted app log must show fresh engine rows without the old preference event"
            }
            status("fresh_log first_id=${firstFreshRow.id} rows=${freshPage.size} old_row_absent=true")
            back(HUB)
            pressStop()
            waitStopped(fresh.pid)
            status("complete")
        } finally {
            try {
                if (clipboardUsed) {
                    awaitClipboardFocus()
                    compose.runOnIdle {
                        if (priorClip == null) clipboard.clearPrimaryClip() else clipboard.setPrimaryClip(priorClip)
                    }
                }
            } finally {
                // Failure cleanup after the preference's own finally. Use the ordinary shutdown path.
                if (controller.state.value is EngineState.Running) {
                    val pid = devicePid()
                    instrumentation.runOnMainSync { controller.stop() }
                    waitStopped(pid)
                }
            }
        }
    }

    private fun verifySettings(lifetime: Lifetime): Boolean {
        val original = network { preference(lifetime) }
        status("settings_baseline original=$original")
        openPrivacy()
        assertSetting(original)
        compose.onNodeWithTag("settings-save").assertIsNotEnabled()
        try {
            // Reproduce leaving the form idle past qBittorrent's 7 s keep-alive and 2 s scan.
            SystemClock.sleep(10_000)
            changeSetting(!original)
            check(network { preference(lifetime) } == !original) { "Engine did not read back the changed value" }
            status("settings_changed value=${!original}")
            changeSetting(original)
        } finally {
            // If a UI assertion or Save fails, restore through the independent authenticated
            // client. Always check the read-back, even if the UI already restored the value.
            network { restore(lifetime, original) }
            status("settings_restored value=$original")
        }
        back(HUB)
        return original
    }

    private fun changeSetting(value: Boolean) {
        compose.onNodeWithTag("setting-$PREFERENCE").performScrollTo().performClick()
        click("settings-save")
        compose.waitUntil(WAIT) {
            compose.onAllNodesWithTag("settings-saved").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithTag("settings-save")
                    .filter(isNotEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("settings-saved").assertIsDisplayed()
        assertSetting(value)
    }

    private fun assertSetting(value: Boolean) {
        val node = awaitTag("setting-$PREFERENCE").performScrollTo().assertIsDisplayed()
        if (value) node.assertIsOn() else node.assertIsOff()
    }

    private fun verifyLiveLog(lifetime: Lifetime, original: Boolean): LogMessage {
        click("log-source-app")
        val initial = network { page(lifetime, -1) }
        check(initial.isNotEmpty() && initial.map { it.id }.distinct().size == initial.size)
        val lastKnownId = initial.maxOf { it.id }
        showLogRow(initial.maxBy { it.id })
        val oldLines = engineLines(copyLog())
        check(oldLines.isNotEmpty())
        status("log_initial cursor=-1 rows=${initial.size} last_id=$lastKnownId")

        // SessionImpl logs each change to the same reversible preference. Leave Log open so
        // the real destination must pick up the new rows through its existing poller.
        val message = if (original) "Anonymous mode: OFF" else "Anonymous mode: ON"
        val delta = network {
            try {
                writePreference(lifetime, !original)
                check(preference(lifetime) == !original)
            } finally {
                restore(lifetime, original)
            }
            page(lifetime, lastKnownId)
        }
        check(delta.all { it.id > lastKnownId })
        val probe = delta.single { it.message == message }
        check(network { page(lifetime, probe.id) }.none { it.id <= probe.id || it.message == message })
        showLogRow(probe)
        val exported = copyLog()
        check(engineLines(exported).count { it.endsWith(message) } == oldLines.count { it.endsWith(message) } + 1) {
            "Expected one new preference event"
        }
        val after = engineLines(exported).groupingBy { it }.eachCount()
        check(oldLines.groupingBy { it }.eachCount().all { (line, count) -> after[line] == count }) {
            "Existing engine log lines were removed or duplicated"
        }
        status("log_delta cursor=$lastKnownId rows=${delta.size} probe_id=${probe.id} no_duplicates=true restored=$original")
        return probe
    }

    private fun verifyRedactedCopy() {
        val marker = "UI6-COPY-" + UUID.randomUUID()
        val synthetic = "synthetic-" + UUID.randomUUID()
        click("log-source-app")
        app.appEvents.record(AppEventCategory.SETTINGS, LogSeverity.INFO,
            "$marker https://ui6.invalid/announce?passkey=$synthetic")
        val exported = copyLog()
        check(exported.lineSequence().any { marker in it && "https://ui6.invalid/announce?[redacted]" in it })
        check(synthetic !in exported) { "Synthetic credential leaked in clipboard export" }
        check(network { Credentials(app).read()?.let { it !in exported } == true }) {
            "Clipboard export contained a key or the key check was unavailable"
        }
        status("redacted_copy synthetic_removed=true key_absent=true")
    }

    private fun showLogRow(row: LogMessage) {
        val key = "e-${row.id}"
        val list = awaitTag("log-list")
        // Wait by semantics for the real poll. Scroll by key before checking viewport visibility.
        compose.waitUntil(WAIT) {
            val node = list.fetchSemanticsNode()
            node.config.getOrNull(SemanticsProperties.IndexForKey)?.invoke(key)
                ?.let { it >= 0 } == true
        }
        list.performScrollToKey(key)
        compose.onNodeWithTag("log-row-$key").assertIsDisplayed()
    }

    private fun copyLog(): String {
        awaitClipboardFocus()
        compose.runOnIdle { clipboard.clearPrimaryClip() }
        click("log-copy")
        var result: String? = null
        compose.waitUntil(WAIT) {
            result = compose.runOnIdle { clipboard.primaryClip?.getItemAt(0)?.text?.toString() }
            result?.startsWith("qBittorrent for Android log (redacted)") == true
        }
        return checkNotNull(result)
    }

    private fun awaitClipboardFocus() =
        compose.waitUntil("foreground app window for clipboard access", WAIT) {
            compose.runOnIdle { compose.activity.hasWindowFocus() }
        }

    private fun engineLines(export: String) = export.lineSequence().filter { " [Engine] " in it }.toList()

    private data class Lifetime(val port: Int, val pid: Int)

    private fun awaitEngine(): Lifetime {
        var found: Lifetime? = null
        compose.waitUntil(WAIT) {
            val state = controller.state.value as? EngineState.Running
            val pid = controller.servicePid
            if (state != null && pid != null && pid == devicePid()) found = Lifetime(state.port, pid)
            found != null
        }
        return checkNotNull(found)
    }

    private fun client(lifetime: Lifetime) = QbtApiClient(lifetime.port) { Credentials(app).read() }

    private suspend fun identity(client: QbtApiClient) {
        val api = AppApi(client)
        check(api.version().trim().removePrefix("v") == "5.3.0" && api.webapiVersion().trim() == "2.16.2") {
            "Unexpected authenticated engine identity"
        }
    }

    // Each independent read-back starts a new connection. The screen uses its own session client.
    private suspend fun preference(lifetime: Lifetime): Boolean =
        AppApi(client(lifetime)).preferencesJson()[PREFERENCE]?.jsonPrimitive?.booleanOrNull
            ?: error("Expected boolean preference")

    private suspend fun writePreference(lifetime: Lifetime, value: Boolean) =
        AppApi(client(lifetime)).setPreferences(buildJsonObject { put(PREFERENCE, value) })

    private suspend fun restore(lifetime: Lifetime, original: Boolean) {
        if (preference(lifetime) != original) writePreference(lifetime, original)
        check(preference(lifetime) == original) { "Original preference was not restored" }
    }

    private suspend fun page(lifetime: Lifetime, cursor: Int): List<LogMessage> =
        LogApi(client(lifetime)).main(cursor, normal = true, info = true, warning = true, critical = true)

    private fun devicePid(): Int? = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand("pidof io.github.aliannas2.torrentharbor.debug:engine")
    ).bufferedReader().use { it.readText().trim().toIntOrNull() }

    private fun waitStopped(pid: Int?) {
        compose.waitUntil(WAIT) { controller.state.value is EngineState.Stopped && devicePid() == null }
        check(pid != null)
    }

    /** Stop lives on the Engine screen, pushed from the top-bar chip of a top-level destination. */
    private fun pressStop() {
        click(ENGINE_CHIP)
        awaitTag("engine.stop")
        click("engine.stop")
    }

    /** The anonymous-mode toggle is on Settings -> Privacy since UI-R3. */
    private fun openPrivacy() = openHubRow("privacy", "settings")

    private fun openHubRow(row: String, destination: String) {
        if (compose.onAllNodesWithTag(HUB).fetchSemanticsNodes().isEmpty()) click(NAV_SETTINGS)
        awaitTag(HUB)
        tapScrolled(SettingsTags.row(SettingsRow.entries.single { it.id == row }))
        awaitTag(destination).assertIsDisplayed()
    }

    /** Pushed screens return with the top-bar back arrow; [destination] proves where it landed. */
    private fun back(destination: String) {
        click(BACK)
        awaitTag(destination).assertIsDisplayed()
    }

    private fun tapScrolled(tag: String) = awaitTag(tag).performScrollTo().assertIsDisplayed().performClick()
    private fun awaitTag(tag: String): SemanticsNodeInteraction {
        compose.waitUntil(WAIT) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        return compose.onNodeWithTag(tag)
    }
    private fun click(tag: String) = compose.onNodeWithTag(tag).assertIsDisplayed().performClick()
    private fun <T> network(block: suspend () -> T): T = runBlocking { withTimeout(WAIT) { block() } }

    private fun status(value: String) {
        instrumentation.sendStatus(2, Bundle().apply { putString("qbt_ui6", value) })
    }

    private companion object {
        const val WAIT = 45_000L
        const val PREFERENCE = "anonymous_mode"
        const val NAV_SETTINGS = Tags.NAV_SETTINGS
        const val ENGINE_CHIP = Tags.ENGINE_CHIP
        const val HUB = SettingsTags.HUB
        const val BACK = Tags.BACK
    }
}
