// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui

import androidx.compose.ui.test.*
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.engine.NetworkBlock
import org.qbittorrent.android.engine.NetworkPolicyState
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val ALPHA = "0000000000000000000000000000000000000001"
private const val BRAVO = "0000000000000000000000000000000000000002"

/**
 * UI-R0 goldens under src/test/screenshots, verified by every unit-test run. Re-record after an
 * intended visual change: ./gradlew recordRoborazziRealEngineDebug -Proborazzi.test.verify=false
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel5)
class ShellScreenshotTest(private val variant: Variant) {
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

    private fun show(state: EngineState, fixture: Boolean = false, live: Boolean = false, selfCheck: (suspend () -> Boolean)? = null) {
        RuntimeEnvironment.setFontScale(variant.fontScale)
        val fixtureBackend = if (fixture) backend(fixture = true) else null
        val liveBackend = if (live) backend(fixture = false) else null
        val add = addModel(temp.newFolder())
        compose.setContent { Shell(state, variant.dark, fixtureBackend, liveBackend, add, selfCheck) }
        compose.waitForIdle()
    }

    private fun capture(scene: String) = compose.onRoot().captureRoboImage("src/test/screenshots/${scene}_${variant.suffix}.png")

    @Test fun shellGate() {
        show(notPackaged, fixture = true)
        compose.onNodeWithTag("gate").assertIsDisplayed()
        capture("shell_gate")
    }

    @Test fun transfersDownloading() {
        show(notPackaged, fixture = true)
        compose.onNodeWithTag("gate.open_fixture").performClick()
        compose.onNodeWithTag("transfers.row.$ALPHA").assertIsDisplayed()
        capture("transfers_downloading")
    }

    @Test fun transfersDownloadingScrolledToEnd() {
        show(notPackaged, fixture = true)
        compose.onNodeWithTag("gate.open_fixture").performClick()
        compose.onNodeWithTag("transfers.list").performScrollToIndex(5)
        compose.onNodeWithTag("transfers.list").performTouchInput { swipeUp() }
        compose.waitForIdle()
        capture("transfers_downloading_end")
    }

    @Test fun transfersMultiSelect() {
        show(notPackaged, fixture = true)
        compose.onNodeWithTag("gate.open_fixture").performClick()
        compose.onNodeWithTag("transfers.row.$ALPHA").performTouchInput { longClick() }
        compose.onNodeWithTag("transfers.row.$BRAVO").performClick()
        compose.onNodeWithTag("transfers.selection_bar").assertIsDisplayed()
        capture("transfers_multiselect")
    }

    @Test fun transfersEmpty() {
        show(running(), live = true)
        compose.onNodeWithText("No torrents").assertIsDisplayed()
        capture("transfers_empty")
    }

    @Test fun transfersPolicyPaused() {
        show(running(NetworkPolicyState.PAUSED, setOf(NetworkBlock.CELLULAR, NetworkBlock.METERED)), live = true)
        compose.onNodeWithTag("shell.policy_banner").assertIsDisplayed()
        capture("transfers_policy_paused")
    }

    @Test fun engineDiagnostics() {
        show(running(), live = true, selfCheck = { true })
        compose.onNodeWithTag("shell.engine_chip").performClick()
        compose.onNodeWithTag("engine.self_check").performScrollTo().performClick()
        compose.onNodeWithTag("engine.self_check_result").assertExists()
        capture("engine_diagnostics")
    }
}
