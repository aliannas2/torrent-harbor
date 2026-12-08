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
        "bitsearch" to setOf(
            "21b856f02ebcc28497a020539e80d347d5df5b6e2d6997d42cb5f9d90ab2a895",
            "e185275420fded21a0366513f655a009e95137f4ed2cc4a56362cad4bb7b7ff3",
        ),
        "debian" to setOf(
            "84e6e8411d268ab54e89a81f29c52c94da83330ebc81942287e5dd8a47b1d4df",
            "61abc1b3eb508379d4c1403ef1ca388dfd9295ad885b9e4b4dd6039baac4d7f2",
        ),
        "eztv" to setOf(
            "6281d4781b873db927637dedabec68bb756c52948f7af244a5213d119d0c4905",
        ),
        "internetarchive" to setOf(
            "3e1963078cdaf5f8719113421571cc47940ba271dd8f0b7fdd96d828cfca328d",
            "4dba05fdc60145d7888f61144891a46cf45a0d35e7279698f9be32e99d19bf61",
        ),
        "limetorrents" to setOf(
            "aca3fbc4956970474a66295f5e61f02532bcdf5399ae97c144bf826a7c8fddce",
            "5ad08bd95a86c78f457997ea55394e38fa5ce85cd96cae1a500fd46a3231ef62",
        ),
        "nekobt" to setOf(
            "29aba65332f19823208c1186d4366b5d909f0cab4043a6876f204e417819964a",
        ),
        "solidtorrents" to setOf(
            "50647572c3cd1ff9a06360fb6fd16b3324ea40c5ecada7e365488992a75f93c3",
        ),
        "yourbittorrent" to setOf(
            "4b31669abd82aba557b21fa992cc68064cca052172b16ea7236c067914df25fc",
        ),
        "yts" to setOf(
            "cb066319b5f6092621b21debc4303d937bacd2bdaef643f1740a516145cbfb9e",
            "8b0635c505f5c49558daef82c0b362b1ae0d7d107ea99b8cec380c667baf593d",
        ),
    )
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
        upgradeProvider(service, File(engines, "debian.py"), "search/catalog/debian.py", previousBundledDigests.getValue("debian"))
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

    private fun upgradeProvider(service: Service, provider: File, asset: String, previousDigests: Set<String>) {
        if (matchesProviderDigest(provider, previousDigests)) copyAsset(service, asset, provider)
    }

    internal fun matchesProviderDigest(provider: File, expected: Set<String>): Boolean {
        if (!provider.isFile || provider.length() > 1_000_000) return false
        val bytes = MessageDigest.getInstance("SHA-256").digest(provider.readBytes())
        return bytes.joinToString("") { "%02x".format(it) } in expected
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
