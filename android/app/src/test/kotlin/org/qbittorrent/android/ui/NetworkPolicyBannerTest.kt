// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.qbittorrent.android.engine.EngineIpc
import org.qbittorrent.android.engine.NetworkBlock
import org.qbittorrent.android.engine.NetworkPolicyState
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NetworkPolicyBannerTest {
    @get:Rule val compose = createJvmComposeRule()

    private fun paused(vararg blocks: NetworkBlock) = running(NetworkPolicyState.PAUSED, blocks.toSet())

    @Test fun reasonsSurviveTheServiceBoundary() {
        val state = paused(NetworkBlock.CELLULAR, NetworkBlock.METERED)
        assertEquals(state, EngineIpc.decode(EngineIpc.encode(state)))
    }

    @Test fun bannerOpensNetworksAndTracksTheRemainingReasonThere() {
        var state by mutableStateOf(paused(NetworkBlock.CELLULAR, NetworkBlock.METERED))
        val live = backend(fixture = false)
        compose.setContent { Shell(state, live = live) }
        compose.onNodeWithText("Allow cellular transfers", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Allow metered transfers", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("shell.policy_banner.settings").performClick()
        compose.onNodeWithText("Networks").assertIsDisplayed()
        compose.onNodeWithTag("shell.policy_banner.settings").assertDoesNotExist()

        state = paused(NetworkBlock.METERED)
        compose.onNodeWithText("Allow cellular transfers", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Allow metered transfers", substring = true).assertIsDisplayed()

        state = running()
        compose.onNodeWithTag("shell.policy_banner").assertDoesNotExist()
    }

    @Test fun reasonsOutsideTheAppOfferNoSettingsButton() {
        val live = backend(fixture = false)
        compose.setContent { Shell(paused(NetworkBlock.OFFLINE), live = live) }
        compose.onNodeWithText("no usable internet connection", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("shell.policy_banner.settings").assertDoesNotExist()
    }
}
