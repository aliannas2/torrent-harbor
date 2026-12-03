// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.add

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.data.AddSource
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.engine.NetworkPolicyState

class AutoFetchTest {
    private val magnet = AddSource.Magnet("magnet:?xt=urn:btih:${"c".repeat(40)}&dn=FIXTURE", "FIXTURE")
    private val running = EngineState.Running("v5.3.0", "2.16.2", 1, 0L, NetworkPolicyState.ALLOWED)
    private val bound = AddUiState(input = PendingInput(magnet, external = false), engineBound = true)

    @Test fun inAppMagnetFetchesOnceTheEngineRunsAndBinds() {
        assertTrue(shouldAutoFetch(bound, running))
        assertFalse("not bound yet", shouldAutoFetch(bound.copy(engineBound = false), running))
        assertFalse(shouldAutoFetch(bound, EngineState.Starting))
    }

    @Test fun otherAppsLinksPolicyPauseAndStartedPreviewsKeepTheButton() {
        assertFalse("external intent", shouldAutoFetch(bound.copy(input = PendingInput(magnet, external = true)), running))
        assertFalse("https link contacts its host",
            shouldAutoFetch(bound.copy(input = PendingInput(AddSource.Url("https://example.invalid/a.torrent"), false)), running))
        assertFalse("policy paused", shouldAutoFetch(bound, running.copy(networkPolicy = NetworkPolicyState.PAUSED)))
        assertFalse(shouldAutoFetch(bound.copy(preview = Preview.Loading), running))
        assertFalse(shouldAutoFetch(bound.copy(preview = Preview.Failed(ApiError.Io)), running))
        assertFalse(shouldAutoFetch(bound.copy(submission = Submission.Submitting), running))
        assertFalse(shouldAutoFetch(AddUiState(engineBound = true), running))
    }
}
