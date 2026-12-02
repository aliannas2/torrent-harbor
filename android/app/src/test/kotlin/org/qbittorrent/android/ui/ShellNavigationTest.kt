// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.qbittorrent.android.engine.EngineState
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val ALPHA = "0000000000000000000000000000000000000001"
private val FIXTURE_HASHES = (1..6).map { "%040d".format(it) }

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel5)
class ShellNavigationTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temp = TemporaryFolder()

    private fun show(state: EngineState, fixture: Boolean = false, live: Boolean = false, selfCheck: (suspend () -> Boolean)? = null) {
        val fixtureBackend = if (fixture) backend(fixture = true) else null
        val liveBackend = if (live) backend(fixture = false) else null
        val add = addModel(temp.newFolder())
        compose.setContent { Shell(state, false, fixtureBackend, liveBackend, add, selfCheck) }
        compose.waitForIdle()
    }

    @Test fun pushedEngineScreenHidesNavigationBarAndReturnsWithBack() {
        show(running(), live = true)
        compose.onNodeWithTag("nav.transfers").assertIsDisplayed()
        compose.onNodeWithTag("shell.back").assertDoesNotExist()

        compose.onNodeWithTag("shell.engine_chip").performClick()
        compose.onNodeWithTag("engine.hero").assertIsDisplayed()
        compose.onNodeWithTag("nav.transfers").assertDoesNotExist()

        compose.onNodeWithTag("shell.back").performClick()
        compose.onNodeWithTag("nav.transfers").assertIsDisplayed()
        compose.onNodeWithTag("transfers.list").assertDoesNotExist()
        compose.onNodeWithText("No torrents").assertIsDisplayed()
    }

    @Test fun tabsSwitchTopLevelDestinationsAndKeepTheBar() {
        show(running(), live = true)
        compose.onNodeWithTag("nav.settings").performClick()
        compose.onNodeWithTag("nav.settings").assertIsSelected()
        compose.onNodeWithTag("shell.back").assertDoesNotExist()
        compose.onNodeWithTag("nav.transfers").performClick()
        compose.onNodeWithTag("nav.transfers").assertIsSelected()
        compose.onNodeWithText("No torrents").assertIsDisplayed()
    }

    @Test fun selfCheckRunsFromEngineDiagnostics() {
        var runs = 0
        show(running(), live = true, selfCheck = { runs++; false })
        compose.onNodeWithTag("shell.engine_chip").performClick()
        compose.onNodeWithTag("engine.self_check_result").assertDoesNotExist()

        compose.onNodeWithTag("engine.self_check").performScrollTo().performClick()
        compose.onNodeWithTag("engine.self_check_result").performScrollTo().assertIsDisplayed()
        assertEquals(1, runs)
    }

    /** The path `scripts/dev.py smoke` drives by resource-id on the POC, which has no packaged engine. */
    @Test fun smokePathReachesSelfCheckWithoutScrolling() {
        show(notPackaged, selfCheck = { true })
        compose.onNodeWithText("FAILED").assertIsDisplayed()
        compose.onNodeWithText("engine not packaged").assertIsDisplayed()
        compose.onNodeWithTag("shell.engine_chip").performClick()
        compose.onNodeWithText("FAILED").assertIsDisplayed()
        compose.onNodeWithText("engine not packaged").assertIsDisplayed()
        compose.onNodeWithTag("engine.self_check").assertIsDisplayed().performClick()
        compose.onNodeWithText("Self-check passed").assertIsDisplayed()
    }

    @Test fun gateOffersFixtureOnlyWhenEngineIsNotRunning() {
        show(notPackaged, fixture = true)
        compose.onNodeWithTag("gate").assertIsDisplayed()
        compose.onNodeWithText("Open fixture transfer list (NO ENGINE)").assertIsDisplayed()
        compose.onNodeWithTag("gate.open_fixture").performClick()
        compose.onNodeWithTag("fixture-banner").assertIsDisplayed()
        compose.onNodeWithTag("transfers.list").assertIsDisplayed()
    }

    @Test fun fixtureListScrollsToEveryRowByKey() {
        show(notPackaged, fixture = true)
        compose.onNodeWithTag("gate.open_fixture").performClick()
        compose.onNodeWithTag("transfers.row.$ALPHA").assertIsDisplayed()

        val list = compose.onNodeWithTag("transfers.list")
        for (hash in FIXTURE_HASHES.reversed()) {
            list.performScrollToKey(hash)
            compose.onNodeWithTag("transfers.row.$hash").assertIsDisplayed()
        }
    }
}
