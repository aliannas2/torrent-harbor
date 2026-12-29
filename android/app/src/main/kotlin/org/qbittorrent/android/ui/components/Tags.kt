// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId

/**
 * Shell-wide test tags, exposed as Android resource IDs (testTagsAsResourceId) so UI Automator
 * drivers can find them. The full contract with lane Q is docs/UI-TEST-TAGS.md.
 */
object Tags {
    const val BACK = "shell.back"
    const val ENGINE_CHIP = "shell.engine_chip"
    const val NAV_TRANSFERS = "nav.transfers"
    const val NAV_SEARCH = "nav.search"
    const val NAV_SETTINGS = "nav.settings"
    const val GATE = "gate"
    const val GATE_START = "gate.start"
    const val GATE_FIXTURE = "gate.open_fixture"
    const val OPEN_LOG = "open-log"
    const val FIXTURE_BANNER = "fixture-banner"
    const val POLICY_BANNER = "shell.policy_banner"
    const val POLICY_SETTINGS = "shell.policy_banner.settings"
}

/**
 * Menus and modal sheets are separate windows that do not inherit MainActivity's
 * testTagsAsResourceId, so their tags need this on the popup content to be resource IDs on device.
 */
fun Modifier.popupResourceIds(): Modifier = semantics { testTagsAsResourceId = true }
