// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

import android.app.Service
import android.system.Os
import java.io.File
import java.io.FileNotFoundException

internal object PythonRuntime {
    private const val BUNDLED_PROVIDER = "torrentscsv.py"

    fun executable(service: Service): String? =
        File(service.applicationInfo.nativeLibraryDir, "libqbtpython.so").takeIf { it.isFile }?.path

    fun prepare(service: Service, profile: File) {
        val home = File(service.noBackupFilesDir.canonicalFile, "python")
        val lib = privateDirectory(File(home, "lib"))
        copyAsset(service, "python/python313.zip", File(lib, "python313.zip"))
        Os.setenv("QBT_PYTHON_HOME", home.path, true)
        Os.setenv("LD_LIBRARY_PATH", service.applicationInfo.nativeLibraryDir, true)
        // The isolated Python process uses the verified Android CA bundle exported by the engine.
        Os.setenv("SSL_CERT_FILE", File(profile, "android-ca/system-ca.pem").path, true)

        val nova = File(profile, "qBittorrent/data/nova3")
        val engines = privateDirectory(File(nova, "engines"))
        val marker = File(nova, ".bundled-torrentscsv-v1")
        if (!marker.exists()) {
            val provider = File(engines, BUNDLED_PROVIDER)
            if (!provider.exists()) copyAsset(service, "search/$BUNDLED_PROVIDER", provider)
            marker.createNewFile()
        }
    }

    private fun privateDirectory(directory: File): File {
        if (directory.canonicalFile != directory || (!directory.mkdirs() && !directory.isDirectory))
            throw EngineFailure(FailureReason.INVALID_PATH)
        return directory
    }

    private fun copyAsset(service: Service, source: String, destination: File) {
        val temporary = File.createTempFile(".asset-", ".tmp", destination.parentFile)
        try {
            service.assets.open(source).use { input -> temporary.outputStream().use { input.copyTo(it) } }
            check(temporary.renameTo(destination))
        } catch (e: FileNotFoundException) {
            throw EngineFailure(FailureReason.INVALID_CONFIG)
        } finally {
            temporary.delete()
        }
    }
}
