// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

/** Lifecycle only. EngineService is the sole production caller. See docs/NATIVE-BRIDGE.md. */
interface LifecycleBridge {
    fun start(configDir: String, dataDir: String, initialWebUiPassword: String): Boolean
    fun requestStop()
    fun state(): Int
    fun lastError(): String?
}

class NativeBridge private constructor(private val service: android.app.Service) : LifecycleBridge {
    override fun start(configDir: String, dataDir: String, initialWebUiPassword: String): Boolean {
        val storage = (service.application as org.qbittorrent.android.QbtApplication).downloadStorage
        return startNative(configDir, dataDir, initialWebUiPassword, service.noBackupFilesDir.canonicalPath,
            service.filesDir.canonicalPath, storage.externalFilesParent()?.path.orEmpty(),
            storage.roots(create = false).firstOrNull { it.publicDownloads }?.path.orEmpty())
    }

    private external fun startNative(configDir: String, dataDir: String, initialWebUiPassword: String,
                                     privateRoot: String, filesRoot: String, externalFilesRoot: String,
                                     publicDownloadsRoot: String): Boolean
    external override fun requestStop()
    external override fun state(): Int
    external override fun lastError(): String?

    companion object {
        /** Qt Core first, so its JNI_OnLoad initialises Qt's JNI state; then the bridge. */
        fun load(service: android.app.Service): NativeBridge {
            QtRuntime.prepare(service)
            System.loadLibrary("Qt6Core_arm64-v8a")
            System.loadLibrary("qbtengine")
            return NativeBridge(service)
        }
    }
}
