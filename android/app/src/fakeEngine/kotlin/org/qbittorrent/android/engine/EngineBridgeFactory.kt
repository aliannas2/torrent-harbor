// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

/** Test-only flavor. Never reports a working engine. No native calls or listener. */
internal fun loadEngineBridge(): LifecycleBridge = object : LifecycleBridge {
    override fun start(configDir: String, dataDir: String, initialWebUiPassword: String) = false
    override fun requestStop() = Unit
    override fun state() = 4
    override fun lastError() = "ENGINE_NOT_PACKAGED: engine not packaged"
}
