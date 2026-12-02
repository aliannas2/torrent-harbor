// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.components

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
}
