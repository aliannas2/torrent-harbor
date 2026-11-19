// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

/** Lifecycle only. EngineService is the sole production caller. See docs/NATIVE-BRIDGE.md. */
interface LifecycleBridge {
    fun start(configDir: String, dataDir: String, initialWebUiPassword: String): Boolean
    fun requestStop()
    fun state(): Int
    fun lastError(): String?
}

class NativeBridge : LifecycleBridge {
    external override fun start(configDir: String, dataDir: String, initialWebUiPassword: String): Boolean
    external override fun requestStop()
    external override fun state(): Int
    external override fun lastError(): String?

    companion object {
        fun load(): NativeBridge {
            System.loadLibrary("qbtengine")
            return NativeBridge()
        }
    }
}
