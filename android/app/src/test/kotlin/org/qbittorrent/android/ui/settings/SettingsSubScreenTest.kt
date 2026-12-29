// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.qbittorrent.android.ui.createJvmComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.qbittorrent.android.data.DownloadRoot
import org.qbittorrent.android.data.DownloadStorageState
import org.qbittorrent.android.data.ManagedTrackerState
import org.qbittorrent.android.data.NetworkChoices
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.ui.Shell
import org.qbittorrent.android.ui.backend
import org.qbittorrent.android.ui.components.Tags
import org.qbittorrent.android.ui.running
import org.qbittorrent.android.ui.theme.HarborTheme
import org.robolectric.RobolectricTestRunner

private const val EXTERNAL = "/storage/emulated/0/Android/data/org.example.fixture/files/downloads"
private const val INTERNAL = "/data/user/0/org.example.fixture/files/downloads"

/** Save semantics per Settings sub-screen: engine pages save their own edits; app-local pages apply at once. */
@RunWith(RobolectricTestRunner::class)
class SettingsSubScreenTest {
    @get:Rule val compose = createJvmComposeRule()

    private fun page(page: EnginePage, repo: RecordingSettings = RecordingSettings(), onBack: () -> Unit = {}): SettingsViewModel {
        val vm = SettingsViewModel().apply { bind("s1", repo) }
        compose.setContent { HarborTheme(dynamicColor = false) { EngineSettingsScreen(vm, page, onBack) } }
        compose.waitUntil(5_000) { repo.reads == 1 && vm.state.value.form != null }
        return vm
    }

    private fun saveAndAwait(repo: RecordingSettings) {
        compose.onNodeWithTag(SettingsTags.SAVE).assertIsEnabled().performClick()
        compose.waitUntil(5_000) { repo.writes.isNotEmpty() && repo.reads == 2 }
        compose.onNodeWithTag(SettingsTags.SAVED).assertIsDisplayed()
        compose.onNodeWithTag(SettingsTags.SAVE).assertIsNotEnabled()
    }

    @Test fun speedSavesOnlyItsEditThenRereads() {
        val repo = RecordingSettings()
        page(EnginePage.SPEED, repo)
        compose.onNodeWithTag(SettingsTags.SAVE).assertIsNotEnabled()
        compose.onNodeWithTag("setting-dl_limit").performTextReplacement("250")
        compose.onNodeWithTag(SettingsTags.UNSAVED).assertIsDisplayed()
        saveAndAwait(repo)
        assertEquals(listOf(buildJsonObject { put("dl_limit", 256_000) }), repo.writes)
    }

    @Test fun queueSavesOnlyItsEdit() {
        val repo = RecordingSettings()
        page(EnginePage.QUEUE, repo)
        compose.onNodeWithTag("setting-max_downloads").performScrollTo().performTextReplacement("4")
        saveAndAwait(repo)
        assertEquals(listOf(buildJsonObject { put("max_active_downloads", 4) }), repo.writes)
    }

    @Test fun privacySavesEncryptionAndPeerDiscovery() {
        val repo = RecordingSettings()
        page(EnginePage.PRIVACY, repo)
        compose.onNodeWithTag("setting-encryption").performScrollTo().performClick()
        compose.onNodeWithTag("setting-encryption-1").performClick()
        compose.onNodeWithTag("setting-dht").performScrollTo().performClick()
        saveAndAwait(repo)
        assertEquals(listOf(buildJsonObject { put("dht", false); put("encryption", 1) }), repo.writes)
    }

    @Test fun backWithEditsAsksAndDiscardRevertsWithoutWriting() {
        val repo = RecordingSettings()
        var backs = 0
        val vm = page(EnginePage.SPEED, repo) { backs++ }
        compose.onNodeWithTag("setting-dl_limit").performTextReplacement("250")
        compose.onNodeWithTag(Tags.BACK).performClick()
        assertEquals(0, backs)
        compose.onNodeWithTag(SettingsTags.DISCARD_CONFIRM).assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(1, backs)
        assertTrue(vm.state.value.changes.isEmpty())
        assertTrue(repo.writes.isEmpty())
    }

    @Test fun keepEditingStaysWithTheEdit() {
        var backs = 0
        page(EnginePage.SPEED) { backs++ }
        compose.onNodeWithTag("setting-dl_limit").performTextReplacement("250")
        compose.onNodeWithTag(Tags.BACK).performClick()
        compose.onNodeWithTag(SettingsTags.DISCARD_KEEP).performClick()
        compose.onNodeWithTag(SettingsTags.DISCARD_CONFIRM).assertDoesNotExist()
        compose.onNode(hasTestTag("setting-dl_limit") and hasText("250")).assertExists()
        assertEquals(0, backs)
    }

    @Test fun backWithoutEditsLeavesAtOnce() {
        var backs = 0
        page(EnginePage.PRIVACY) { backs++ }
        compose.onNodeWithTag(Tags.BACK).performClick()
        compose.onNodeWithTag(SettingsTags.DISCARD_CONFIRM).assertDoesNotExist()
        assertEquals(1, backs)
    }

    @Test fun hubRowsOpenPagesAndBackReturns() {
        val repo = RecordingSettings()
        compose.setContent { Shell(running(), live = backend(fixture = false, settings = repo)) }
        compose.onNodeWithTag("nav.settings").performClick()
        compose.onNodeWithTag(SettingsTags.HUB).assertIsDisplayed()
        // No app-local store is passed to this shell, so its rows are not offered.
        compose.onNodeWithTag(SettingsTags.row(SettingsRow.STORAGE)).assertDoesNotExist()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("↓ Unlimited · ↑ 100 KiB/s").fetchSemanticsNodes().isNotEmpty() }

        compose.onNodeWithTag(SettingsTags.row(SettingsRow.PRIVACY)).performClick()
        compose.onNodeWithTag("setting-dht").assertExists()
        compose.onNodeWithTag(Tags.BACK).performClick()
        compose.onNodeWithTag(SettingsTags.row(SettingsRow.ABOUT)).performScrollTo().performClick()
        compose.onNodeWithTag(SettingsTags.ABOUT).assertIsDisplayed()
        compose.onNodeWithText("qBittorrent 5.3.0 · Web API 2.16.2").assertIsDisplayed()
    }

    @Test fun liveEngineSubScreenIsGatedWhenTheEngineStops() {
        val state = mutableStateOf<EngineState>(running())
        val live = backend(fixture = false, settings = RecordingSettings())
        compose.setContent { Shell(state.value, live = live) }
        compose.onNodeWithTag("nav.settings").performClick()
        compose.onNodeWithTag(SettingsTags.row(SettingsRow.SPEED)).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("setting-dl_limit").fetchSemanticsNodes().isNotEmpty() }
        state.value = EngineState.Stopped()
        compose.waitForIdle()
        compose.onNodeWithTag(SettingsTags.CONTENT).assertDoesNotExist()
        compose.onNodeWithTag(Tags.BACK).assertIsDisplayed()
    }

    /** The route writes each change to the app store at once (its multi-process DataStore needs a device). */
    @Test fun networkSwitchesApplyAtOnceWithoutASaveBar() {
        var choices by mutableStateOf(NetworkChoices())
        compose.setContent { HarborTheme(dynamicColor = false) { NetworkSettingsPage(choices, failed = false, update = { choices = it(choices) }) } }
        compose.onNodeWithTag("network-cellular").assertIsOff().performClick()
        compose.onNodeWithTag("network-cellular").assertIsOn()
        compose.onNodeWithTag("network-metered").performClick()
        assertEquals(NetworkChoices(wifi = true, cellular = true, metered = true), choices)
        compose.onNodeWithTag(SettingsTags.APPLIES_NOW).assertIsDisplayed()
        compose.onNodeWithTag(SettingsTags.SAVE).assertDoesNotExist()
    }

    @Test fun storageSelectsTheTappedRootAndLocksWhileSaving() {
        val selected = mutableListOf<String>()
        val roots = listOf(DownloadRoot(true, EXTERNAL), DownloadRoot(false, INTERNAL))
        compose.setContent { HarborTheme(dynamicColor = false) {
            StorageSettingsPage(DownloadStorageState(EXTERNAL, roots), EXTERNAL, 12L shl 30, saving = false, failed = false,
                select = { selected += it })
        } }
        compose.onNodeWithTag("storage-external").assertIsSelected()
        compose.onNodeWithTag("storage-internal").performScrollTo().performClick()
        assertEquals(listOf(INTERNAL), selected)
        compose.onNodeWithTag("storage-effective-path").assertTextEquals(EXTERNAL)
    }

    @Test fun publicDownloadsCanBeSelectedFromStorageSettings() {
        val public = "/storage/emulated/0/Download/Torrent Harbor"
        var setupCalls = 0
        val roots = listOf(DownloadRoot(true, public, publicDownloads = true), DownloadRoot(true, EXTERNAL),
            DownloadRoot(false, INTERNAL))
        compose.setContent { HarborTheme(dynamicColor = false) {
            StorageSettingsPage(DownloadStorageState(public, roots), public, null, saving = false, failed = false,
                select = {}, usePublicDownloads = { setupCalls++ })
        } }

        compose.onNodeWithTag("storage-public-downloads").assertIsSelected()
        compose.onNodeWithTag("storage-public-downloads").assertTextContains("Downloads folder")
        compose.onNodeWithTag(SettingsTags.USE_PUBLIC_DOWNLOADS).performClick()
        assertEquals(1, setupCalls)
    }

    @Test fun trackerRefreshQueuesARequestOnlyWhileTheEngineRuns() {
        var state by mutableStateOf(ManagedTrackerState())
        var running by mutableStateOf(false)
        compose.setContent { HarborTheme(dynamicColor = false) {
            TrackerSettingsPage(state, null, failed = false, engineRunning = running, update = { state = it(state) })
        } }
        compose.onNodeWithTag("trackers-refresh").performScrollTo().assertIsNotEnabled()
        running = true
        compose.onNodeWithTag("trackers-refresh").assertIsEnabled().performClick()
        assertEquals(1L, state.request)
        compose.onNodeWithTag("trackers-refresh").assertIsNotEnabled()
        compose.onNodeWithTag("setting-trackers-apply").performClick()
        assertEquals(false, state.apply)
    }
}
