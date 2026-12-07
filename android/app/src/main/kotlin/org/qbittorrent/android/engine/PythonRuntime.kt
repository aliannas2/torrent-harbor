// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

import android.app.Service
import android.system.Os
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest

internal object PythonRuntime {
    private val bundledProviders = listOf("limetorrents", "piratebay", "torrentscsv")
    // Installed but off by default (owner, 2026-12-03): slowest provider and no rows in the P1 audit.
    private val bundledDisabledProviders = listOf("academictorrents")
    private val previousBundledDigests = mapOf(
        "bitsearch" to "21b856f02ebcc28497a020539e80d347d5df5b6e2d6997d42cb5f9d90ab2a895",
        "internetarchive" to "3e1963078cdaf5f8719113421571cc47940ba271dd8f0b7fdd96d828cfca328d",
        "limetorrents" to "aca3fbc4956970474a66295f5e61f02532bcdf5399ae97c144bf826a7c8fddce",
        "yts" to "cb066319b5f6092621b21debc4303d937bacd2bdaef643f1740a516145cbfb9e",
    )
    private const val PREVIOUS_DEBIAN_DIGEST = "84e6e8411d268ab54e89a81f29c52c94da83330ebc81942287e5dd8a47b1d4df"
    private const val PERSONAL_ENABLED = "personal-search/enabled"
    private const val PERSONAL_DISABLED = "personal-search/disabled"

    fun executable(service: Service): String? =
        File(service.applicationInfo.nativeLibraryDir, "libqbtpython.so").takeIf { it.isFile }?.path

    fun prepare(service: Service, profile: File): Map<String, File> {
        val home = File(service.noBackupFilesDir.canonicalFile, "python")
        val lib = privateDirectory(File(home, "lib"))
        copyAsset(service, "python/python313.zip", File(lib, "python313.zip"))
        Os.setenv("QBT_PYTHON_HOME", home.path, true)
        Os.setenv("LD_LIBRARY_PATH", service.applicationInfo.nativeLibraryDir, true)
        // The isolated Python process uses the verified Android CA bundle exported by the engine.
        Os.setenv("SSL_CERT_FILE", File(profile, "android-ca/system-ca.pem").path, true)

        val nova = File(profile, "qBittorrent/data/nova3")
        val engines = privateDirectory(File(nova, "engines"))
        for (id in bundledProviders) installProvider(service, nova, engines, "search", "$id.py")
        for (id in bundledDisabledProviders) {
            installProvider(service, nova, engines, "search", "$id.py", disabledByDefault = true)
        }
        for (name in personalProviders(service, PERSONAL_ENABLED)) {
            installProvider(service, nova, engines, PERSONAL_ENABLED, name)
        }
        val disabled = personalProviders(service, PERSONAL_DISABLED)
        for (name in disabled) {
            installProvider(service, nova, engines, PERSONAL_DISABLED, name, disabledByDefault = true)
        }
        upgradeProvider(service, File(engines, "debian.py"), "search/catalog/debian.py", PREVIOUS_DEBIAN_DIGEST)
        return (disabled.map { it.removeSuffix(".py") } + bundledDisabledProviders).associateWith { pendingDisable(nova, it) }
            .filterValues { it.exists() }
    }

    private fun personalProviders(service: Service, directory: String): List<String> =
        service.assets.list(directory).orEmpty().filter { it.matches(Regex("[a-z][a-z0-9_]{0,49}\\.py")) }

    private fun pendingDisable(nova: File, id: String) = File(nova, ".bundled-$id-pending-disable")

    private fun installProvider(service: Service, nova: File, engines: File, directory: String,
                                name: String, disabledByDefault: Boolean = false) {
        val id = name.removeSuffix(".py")
        val marker = File(nova, ".bundled-$id-v1")
        val provider = File(engines, name)
        if (marker.exists()) {
            previousBundledDigests[id]?.let { upgradeProvider(service, provider, "$directory/$name", it) }
            return
        }
        if (!provider.exists()) {
            if (disabledByDefault) pendingDisable(nova, id).createNewFile()
            copyAsset(service, "$directory/$name", provider)
        }
        marker.createNewFile()
    }

    private fun upgradeProvider(service: Service, provider: File, asset: String, previousDigest: String) {
        if (matchesProviderDigest(provider, previousDigest)) copyAsset(service, asset, provider)
    }

    internal fun matchesProviderDigest(provider: File, expected: String): Boolean {
        if (!provider.isFile || provider.length() > 1_000_000) return false
        val bytes = MessageDigest.getInstance("SHA-256").digest(provider.readBytes())
        return bytes.joinToString("") { "%02x".format(it) } == expected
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
