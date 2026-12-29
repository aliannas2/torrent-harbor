// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.qbittorrent.android.data.Incoming
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.ui.add.AddTorrentViewModel
import org.qbittorrent.android.ui.add.AddTags
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val ALPHA = "0000000000000000000000000000000000000001"
private val FIXTURE_HASHES = (1..6).map { "%040d".format(it) }

private fun hasTestTagStartingWith(prefix: String) =
    SemanticsMatcher("testTag starts with $prefix") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true }

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel5)
class ShellNavigationTest {
    @get:Rule val compose = createJvmComposeRule()
    @get:Rule val temp = TemporaryFolder()

    private fun show(state: EngineState, fixture: Boolean = false, live: Boolean = false, liveFixture: Boolean = false,
                     selfCheck: (suspend () -> Boolean)? = null): AddTorrentViewModel {
        val fixtureBackend = if (fixture) backend(fixture = true) else null
        // liveFixture: the fixture rows served as a running engine's list, so the Add button is shown.
        val liveBackend = if (live) backend(fixture = false, rows = liveFixture) else null
        val add = addModel(temp.newFolder())
        compose.setContent { Shell(state, false, fixtureBackend, liveBackend, add, selfCheck) }
        compose.waitForIdle()
        return add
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

    @Test fun lastRowScrollsFullyAboveTheAddButton() {
        show(running(), live = true, liveFixture = true)
        compose.onNodeWithTag("transfers.list").performScrollToIndex(FIXTURE_HASHES.size - 1)
        compose.waitForIdle()
        val rows = compose.onAllNodes(hasTestTagStartingWith("transfers.row.")).fetchSemanticsNodes()
        val lastBottom = rows.maxOf { it.boundsInRoot.bottom }
        val fabTop = compose.onNodeWithTag("transfers.fab_add").fetchSemanticsNode().boundsInRoot.top
        assertTrue("last row bottom $lastBottom overlaps FAB top $fabTop", lastBottom <= fabTop)
    }

    @Test fun systemBackFromAddForgetsRejectedInput() {
        val add = show(running(), live = true, liveFixture = true)
        compose.onNodeWithTag("transfers.fab_add").performClick()
        compose.runOnIdle { add.receive(Incoming.Text("not a torrent"), external = false) }
        compose.onNodeWithTag(AddTags.REJECTION).assertIsDisplayed()

        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("transfers.list").assertIsDisplayed()
        compose.onNodeWithTag("transfers.fab_add").performClick()
        compose.onNodeWithTag(AddTags.SCREEN).assertIsDisplayed()
        compose.onNodeWithTag(AddTags.REJECTION).assertDoesNotExist()
        compose.runOnIdle { assertEquals(null, add.state.value.input) }
    }

    @Test fun transfersDeleteDialogTagsAreResourceIdsInTheDialogWindow() {
        show(running(), live = true, liveFixture = true)
        compose.onNodeWithTag("transfers.row.$ALPHA").performTouchInput { longClick() }
        compose.onNodeWithTag("transfers.selection_bar").assertIsDisplayed()
        compose.onNodeWithContentDescription("Delete").performClick()
        for (tag in listOf("delete-files", "confirm-delete")) compose.onNodeWithTag(tag).assertIsResourceIdInItsWindow(tag)
    }

    @Test fun rowMenuOffersOpenFolderAsAResourceId() {
        show(running(), live = true, liveFixture = true)
        compose.onAllNodes(hasContentDescription("Actions for", substring = true)).onFirst().performClick()
        compose.onNodeWithTag("transfers.row.menu_open_folder").assertIsDisplayed()
            .assertIsResourceIdInItsWindow("transfers.row.menu_open_folder")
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
