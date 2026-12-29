// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.util.TimeZone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.qbittorrent.android.ui.createJvmComposeRule
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.qbittorrent.android.api.endpoints.SearchPlugin
import org.qbittorrent.android.api.model.LogMessage
import org.qbittorrent.android.data.AppEvent
import org.qbittorrent.android.data.AppEventCategory
import org.qbittorrent.android.data.DownloadRoot
import org.qbittorrent.android.data.DownloadStorageState
import org.qbittorrent.android.data.EngineLogRepository
import org.qbittorrent.android.data.LogSeverity
import org.qbittorrent.android.data.ManagedTrackerState
import org.qbittorrent.android.data.NetworkChoices
import org.qbittorrent.android.ui.components.EngineStatusChip
import org.qbittorrent.android.ui.components.HarborScaffold
import org.qbittorrent.android.ui.components.HarborTopBar
import org.qbittorrent.android.ui.log.LogScreen
import org.qbittorrent.android.ui.log.LogViewModel
import org.qbittorrent.android.ui.plugins.InstallPluginDialog
import org.qbittorrent.android.ui.plugins.PluginSource
import org.qbittorrent.android.ui.plugins.PluginsPage
import org.qbittorrent.android.ui.plugins.RemovePluginDialog
import org.qbittorrent.android.ui.running
import org.qbittorrent.android.ui.theme.HarborTheme
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val EXTERNAL = "/storage/emulated/0/Android/data/org.example.fixture/files/downloads"
private const val INTERNAL = "/data/user/0/org.example.fixture/files/downloads"
private const val PUBLIC = "/storage/emulated/0/Download/Torrent Harbor"

private val PLUGINS = listOf(
    SearchPlugin("fixturealpha", "Fixture Alpha", enabled = true, url = "https://alpha.example", version = "1.4"),
    SearchPlugin("fixturebravo", "Fixture Bravo", enabled = false, url = "https://bravo.example", version = "2.0"),
)

private object FixtureEngineLog : EngineLogRepository {
    override val fixture = false
    override suspend fun messages(lastKnownId: Int, severities: Set<LogSeverity>) = listOf(
        LogMessage(1, 1_764_662_400, LogSeverity.NORMAL.flag, "qBittorrent v5.3.0 started"),
        LogMessage(2, 1_764_662_401, LogSeverity.INFO.flag, "Successfully listening on IP. Port: 50123"),
        LogMessage(3, 1_764_662_460, LogSeverity.WARNING.flag, "Tracker unreachable: udp://tracker.example:6969"),
    ).filter { it.id > lastKnownId }
}

/**
 * UI-R3 Settings, Log and Plugins goldens from synthetic values; the app-local stores are not used, so
 * paths and versions are fixed. Re-record: ./gradlew recordRoborazziRealEngineDebug -Proborazzi.test.verify=false
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel5)
class SettingsScreenshotTest(private val variant: Variant) {
    enum class Variant(val suffix: String, val dark: Boolean, val fontScale: Float) {
        LIGHT("light", false, 1f), DARK("dark", true, 1f), FONT_130("font130", false, 1.3f)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = Variant.entries.map { arrayOf<Any>(it) }
    }

    @get:Rule val compose = createJvmComposeRule()
    private val zone = TimeZone.getDefault()

    @Before fun utc() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    @After fun restore() = TimeZone.setDefault(zone)

    private fun show(content: @Composable () -> Unit) {
        RuntimeEnvironment.setFontScale(variant.fontScale)
        compose.setContent { HarborTheme(darkTheme = variant.dark, dynamicColor = false) { content() } }
        compose.waitForIdle()
    }

    /** The shell's pushed-screen frame for app-local pages that do not draw their own bar. */
    @Composable
    private fun Pushed(title: String, content: @Composable () -> Unit) {
        HarborScaffold(topBar = { HarborTopBar(title, onBack = {}) }) { p ->
            Box(Modifier.fillMaxSize().padding(p).consumeWindowInsets(p)) { content() }
        }
    }

    private fun capture(scene: String) = compose.onRoot().captureRoboImage("src/test/screenshots/${scene}_${variant.suffix}.png")
    private fun captureScreen(scene: String) = captureScreenRoboImage("src/test/screenshots/${scene}_${variant.suffix}.png")

    private fun engine(page: EnginePage, edit: Boolean = false) {
        val repo = RecordingSettings()
        val vm = SettingsViewModel().apply { bind("s1", repo) }
        show { EngineSettingsScreen(vm, page, back = {}) }
        compose.waitUntil(5_000) { vm.state.value.form != null }
        if (edit) compose.onNodeWithTag("setting-dl_limit").performTextReplacement("2048")
        compose.waitForIdle()
    }

    @Test fun hub() {
        show {
            HarborScaffold(topBar = { HarborTopBar("Settings", actions = { EngineStatusChip(running(), {}) }) }) { p ->
                Box(Modifier.fillMaxSize().padding(p).consumeWindowInsets(p)) {
                    SettingsHub(mapOf(
                        SettingsRow.STORAGE to "Shared storage",
                        SettingsRow.SPEED to "↓ Unlimited · ↑ 100 KiB/s",
                        SettingsRow.QUEUE to "Queueing on · up to 3 active downloads",
                        SettingsRow.NETWORKS to "Allowed: Wi-Fi",
                        SettingsRow.PRIVACY to "Allow encryption",
                        SettingsRow.TRACKERS to "Automatic tracker list updates on",
                        SettingsRow.PLUGINS to "Install, enable and remove search providers",
                        SettingsRow.LOG to "Engine and app events",
                        SettingsRow.ABOUT to "Version and licences",
                    ), open = {}, dynamicColor = false)
                }
            }
        }
        compose.onNodeWithTag(SettingsTags.HUB).assertIsDisplayed()
        capture("settings_hub")
    }

    @Test fun speed() { engine(EnginePage.SPEED); capture("settings_speed") }

    @Test fun speedUnsaved() {
        engine(EnginePage.SPEED, edit = true)
        compose.onNodeWithTag(SettingsTags.UNSAVED).assertIsDisplayed()
        capture("settings_speed_unsaved")
    }

    @Test fun discardDialog() {
        engine(EnginePage.SPEED, edit = true)
        compose.onNodeWithTag(org.qbittorrent.android.ui.components.Tags.BACK).performClick()
        compose.onNodeWithTag(SettingsTags.DISCARD_CONFIRM).assertIsDisplayed()
        compose.waitForIdle()
        captureScreen("settings_discard_dialog")
    }

    @Test fun queue() { engine(EnginePage.QUEUE); capture("settings_queue") }

    @Test fun privacy() { engine(EnginePage.PRIVACY); capture("settings_privacy") }

    @Test fun storage() {
        show {
            Pushed("Storage") {
                val roots = listOf(DownloadRoot(true, PUBLIC, publicDownloads = true), DownloadRoot(true, EXTERNAL),
                    DownloadRoot(false, INTERNAL))
                StorageSettingsPage(DownloadStorageState(PUBLIC, roots), PUBLIC, 12L shl 30,
                    saving = false, failed = false, select = {})
            }
        }
        compose.onNodeWithTag(SettingsTags.OPEN_DOWNLOADS).assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithTag(SettingsTags.USE_PUBLIC_DOWNLOADS).assertIsDisplayed().assertIsEnabled()
        capture("settings_storage")
    }

    @Test fun networks() {
        show { Pushed("Networks") { NetworkSettingsPage(NetworkChoices(), failed = false, update = {}) } }
        capture("settings_networks")
    }

    @Test fun trackers() {
        val urls = List(24) { "udp://tracker$it.example:6969/announce" }
        show { Pushed("Trackers") { TrackerSettingsPage(ManagedTrackerState(urls = urls), "2 Dec 2026, 10:15", failed = false,
            engineRunning = true, update = {}) } }
        capture("settings_trackers")
    }

    @Test fun about() {
        show { Pushed("About") { AboutPage("Torrent Harbor", "0.3-fixture", running()) } }
        capture("settings_about")
    }

    @Test fun log() {
        val events = MutableStateFlow(listOf(
            AppEvent(1, 1_764_662_402_000, LogSeverity.INFO, AppEventCategory.ENGINE, "Engine running on loopback"),
            AppEvent(2, 1_764_662_470_000, LogSeverity.CRITICAL, AppEventCategory.ADD, "Could not add fixture.torrent"),
        ))
        val vm = LogViewModel(events).apply { bind("s1", FixtureEngineLog) }
        runBlocking { vm.refresh() }
        show { LogScreen(vm, secrets = { emptyList() }, copy = {}, share = {}, back = {}) }
        capture("settings_log")
    }

    @Test fun plugins() {
        show { PluginsPage(PLUGINS, busy = false, failure = false, back = {}) }
        capture("settings_plugins")
    }

    @Test fun pluginInstallDialog() {
        show {
            PluginsPage(PLUGINS, busy = false, failure = false, back = {})
            InstallPluginDialog(PluginSource.Debian, confirm = {}, dismiss = {})
        }
        captureScreen("plugins_install_dialog")
    }

    @Test fun pluginRemoveDialog() {
        show {
            PluginsPage(PLUGINS, busy = false, failure = false, back = {})
            RemovePluginDialog(PLUGINS.first(), confirm = {}, dismiss = {})
        }
        captureScreen("plugins_remove_dialog")
    }
}
