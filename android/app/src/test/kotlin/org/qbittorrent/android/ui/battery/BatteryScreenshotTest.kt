// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.battery

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.qbittorrent.android.ui.Shell
import org.qbittorrent.android.ui.addModel
import org.qbittorrent.android.ui.backend
import org.qbittorrent.android.ui.components.HarborScaffold
import org.qbittorrent.android.ui.components.HarborTopBar
import org.qbittorrent.android.ui.components.Tags
import org.qbittorrent.android.ui.createJvmComposeRule
import org.qbittorrent.android.ui.running
import org.qbittorrent.android.ui.settings.SettingsTags
import org.qbittorrent.android.ui.theme.HarborTheme
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The prompt inside the real shell: where it appears, what its actions do, and the Settings row. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel5)
class BatteryShellTest {
    @get:Rule val compose = createJvmComposeRule()
    @get:Rule val temp = TemporaryFolder()
    private val power = FakePower()
    private val store = MemoryStore()

    private fun show(): BatteryViewModel {
        val battery = BatteryViewModel(power, store)
        val live = backend(fixture = false, rows = true)
        val add = addModel(temp.newFolder())
        compose.setContent { Shell(running(), live = live, add = add, battery = battery) }
        compose.waitForIdle()
        return battery
    }

    private fun nextStarted(): Intent? = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity

    @Test fun cardShowsOnTransfersButNeverOverAddOrOtherTabs() {
        show()
        compose.onNodeWithTag(BatteryTags.CARD).assertIsDisplayed()
        compose.onNodeWithTag("transfers.fab_add").performClick()
        compose.onNodeWithTag(BatteryTags.CARD).assertDoesNotExist()
        compose.onNodeWithTag(Tags.BACK).performClick()
        compose.onNodeWithTag(BatteryTags.CARD).assertIsDisplayed()
        compose.onNodeWithTag(Tags.NAV_SETTINGS).performClick()
        compose.onNodeWithTag(BatteryTags.CARD).assertDoesNotExist()
    }

    @Test fun notNowHidesTheCardAndSnoozes() {
        show()
        compose.onNodeWithTag(BatteryTags.NOT_NOW).performClick()
        compose.onNodeWithTag(BatteryTags.CARD).assertDoesNotExist()
        assertTrue(store.snoozedUntilMillis > System.currentTimeMillis())
    }

    @Test fun dontAskAgainHidesTheCardForGood() {
        show()
        compose.onNodeWithTag(BatteryTags.NEVER).performClick()
        compose.onNodeWithTag(BatteryTags.CARD).assertDoesNotExist()
        assertTrue(store.neverAsk)
    }

    @Test fun allowOpensTheSystemRequestThenThePhoneStepAfterGrant() {
        val battery = show()
        compose.onNodeWithTag(BatteryTags.ALLOW).performClick()
        val request = nextStarted()
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, request?.action)
        assertEquals(Uri.fromParts("package", RuntimeEnvironment.getApplication().packageName, null), request?.data)
        power.unrestricted = true
        battery.refresh()
        compose.onNodeWithTag(BatteryTags.CARD).assertDoesNotExist()
        compose.onNodeWithTag(BatteryTags.APP_SETTINGS).performClick()
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, nextStarted()?.action)
        compose.onNodeWithTag(BatteryTags.OEM_CARD).assertDoesNotExist()
    }

    @Test fun settingsRowShowsTheCurrentStateAndOpensThePage() {
        val battery = show()
        compose.onNodeWithTag(Tags.NAV_SETTINGS).performClick()
        compose.onNodeWithTag(SettingsTags.BACKGROUND_RUNNING).performScrollTo().assert(hasText("Restricted"))
        power.unrestricted = true
        battery.refresh()
        compose.onNodeWithTag(SettingsTags.BACKGROUND_RUNNING).assert(hasText("Unrestricted")).performClick()
        compose.onNodeWithTag(BatteryTags.STATUS).assert(hasText("Unrestricted"))
        compose.onNodeWithTag(BatteryTags.ALLOW).assertDoesNotExist()
        compose.onNodeWithTag(BatteryTags.APP_SETTINGS).performClick()
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, nextStarted()?.action)
    }
}

/**
 * U-B1 goldens: the card in the shell, its variants, the Settings row and page.
 * Re-record: ./gradlew recordRoborazziRealEngineDebug -Proborazzi.test.verify=false
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel5)
class BatteryScreenshotTest(private val variant: Variant) {
    enum class Variant(val suffix: String, val dark: Boolean, val fontScale: Float) {
        LIGHT("light", false, 1f), DARK("dark", true, 1f), FONT_130("font130", false, 1.3f)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = Variant.entries.map { arrayOf<Any>(it) }
    }

    @get:Rule val compose = createJvmComposeRule()
    @get:Rule val temp = TemporaryFolder()
    private val power = FakePower()

    private fun shell(prepare: BatteryViewModel.() -> Unit = {}) {
        RuntimeEnvironment.setFontScale(variant.fontScale)
        val battery = BatteryViewModel(power, MemoryStore()).apply(prepare)
        val live = backend(fixture = false, rows = true)
        val add = addModel(temp.newFolder())
        compose.setContent { Shell(running(), variant.dark, live = live, add = add, battery = battery) }
        compose.waitForIdle()
    }

    private fun page(unrestricted: Boolean) {
        RuntimeEnvironment.setFontScale(variant.fontScale)
        compose.setContent {
            HarborTheme(darkTheme = variant.dark, dynamicColor = false) {
                HarborScaffold(topBar = { HarborTopBar("Background running", onBack = {}) }) { p ->
                    Box(Modifier.fillMaxSize().padding(p).consumeWindowInsets(p)) {
                        BackgroundRunningPage(unrestricted, requestUnavailable = false, allow = {}, openAppSettings = {})
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun capture(scene: String) = compose.onRoot().captureRoboImage("src/test/screenshots/${scene}_${variant.suffix}.png")

    @Test fun transfersCard() {
        shell()
        compose.onNodeWithTag(BatteryTags.ALLOW).assertIsDisplayed()
        capture("battery_card")
    }

    @Test fun transfersCardWithoutSystemRequest() {
        shell { requestUnavailable() }
        compose.onNodeWithTag(BatteryTags.APP_SETTINGS).assertIsDisplayed()
        capture("battery_card_app_settings")
    }

    @Test fun phoneStepAfterAllow() {
        shell { requestOpened(); power.unrestricted = true; refresh() }
        compose.onNodeWithTag(BatteryTags.OEM_CARD).assertIsDisplayed()
        capture("battery_oem_card")
    }

    @Test fun settingsRow() {
        shell { neverAsk() }
        compose.onNodeWithTag(Tags.NAV_SETTINGS).performClick()
        compose.onNodeWithTag(SettingsTags.BACKGROUND_RUNNING).assertIsDisplayed()
        capture("settings_hub_background_running")
    }

    @Test fun pageRestricted() { page(unrestricted = false); capture("settings_background_restricted") }

    @Test fun pageUnrestricted() { page(unrestricted = true); capture("settings_background_unrestricted") }
}
