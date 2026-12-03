// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.add

import org.qbittorrent.android.data.AddSource
import org.qbittorrent.android.engine.EngineState

/**
 * UI-R2 auto-fetch decision (UI-REDESIGN section 4). A magnet the user entered in this app fetches its
 * file list once on opening. Fetching contacts peers but never adds; Add stays the explicit
 * confirmation. Not automatic for another app's intent, for https links (that contacts the link's
 * host), while the network policy pauses transfers, or once a preview has started or failed: those
 * keep the "Fetch file list" button.
 */
fun shouldAutoFetch(state: AddUiState, engine: EngineState): Boolean {
    val input = state.input ?: return false
    return input.source is AddSource.Magnet && !input.external && state.engineBound &&
        engine is EngineState.Running && !engine.policyPaused &&
        state.preview == Preview.Idle && state.submission == Submission.Idle
}
