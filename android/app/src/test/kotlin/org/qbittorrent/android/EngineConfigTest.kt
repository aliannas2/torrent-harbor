// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.qbittorrent.android.engine.*

class EngineConfigTest {
    @get:Rule val temp = TemporaryFolder()
    private val username = "a".repeat(16)
    @Test fun writesCorrectProfileAndPreservesUnrelatedQtValues() {
        val root = temp.root.canonicalFile
        val profile = File(root, "engine"); val downloads = File(root, "downloads")
        val config = File(profile, "qBittorrent/config/qBittorrent.conf")
        config.parentFile.mkdirs()
        config.writeText("[WebUI]\nAddress=*\nLocalHostAuth=false\nAPIKey=@ByteArray(opaque)\n[Other]\nKey=preserved\n")
        EngineConfigWriter(root, listOf(downloads)).write(profile, downloads, 54321, username)
        val result = config.readText()
        assertTrue(result.contains("Address=127.0.0.1")); assertTrue(result.contains("LocalHostAuth=true"))
        assertTrue(result.contains("APIKey=@ByteArray(opaque)")); assertTrue(result.contains("Key=preserved"))
        assertTrue(result.contains("Session\\DefaultSavePath=\"${downloads.path}\""))
        assertFalse(result.contains("[Preferences]")); assertFalse(result.contains("Password"))
        assertTrue(File(profile, "qBittorrent/data").isDirectory)
        // Host QSettings round-trip harness reads this actual JVM writer output, not a hand-built INI.
        System.getenv("QBT_CONFIG_EVIDENCE")?.let { File(it).writeText(result) }
    }
    @Test fun setsOneMinuteResumeIntervalForNewAndExistingProfiles() {
        val setting = "Session\\SaveResumeDataInterval"
        val initial = EngineConfigWriter.rewrite("", 1234, username, "/owned")
        val existing = initial.replace("$setting=1", "$setting=60")
        val restarted = EngineConfigWriter.rewrite(existing, 4321, username, "/owned")
        for (config in listOf(initial, restarted)) {
            val bitTorrent = config.substringAfter("[BitTorrent]\n").substringBefore("\n[")
            assertEquals(listOf("$setting=1"), bitTorrent.lines().filter { it.startsWith("$setting=") })
        }
    }

    @Test fun repeatedWriteKeepsOneGroupAndOverridesAdvancedChanges() {
        val first = EngineConfigWriter.rewrite("[WebUI]\nAddress=*\n", 1234, username, "/owned/path")
        val second = EngineConfigWriter.rewrite(first.replace("CSRFProtection=true", "CSRFProtection=false"), 4321, username, "/owned/path")
        assertEquals(1, Regex("\\[WebUI]").findAll(second).count())
        assertTrue(second.contains("Port=4321")); assertTrue(second.contains("CSRFProtection=true"))
    }
    @Test fun personalProviderDefaultsMergeOnceWithExistingDisabledProviders() {
        val original = "[SearchEngines]\ndisabledEngines=custom, torlock\nOther=preserved\n"
        val defaults = setOf("jackett", "torlock")
        val first = EngineConfigWriter.rewrite(original, 1234, username, "/owned", initialDisabledProviders = defaults)
        val retry = EngineConfigWriter.rewrite(first, 1234, username, "/owned", initialDisabledProviders = defaults)
        assertEquals(listOf("disabledEngines=custom, torlock, jackett"),
            retry.lineSequence().filter { it.startsWith("disabledEngines=") }.toList())
        assertTrue(retry.contains("Other=preserved\n"))
        val userChoice = first.replace("custom, torlock, jackett", "custom, torlock")
        assertTrue(EngineConfigWriter.rewrite(userChoice, 1234, username, "/owned")
            .contains("disabledEngines=custom, torlock\n"))
    }
    @Test fun ambiguousIniFailsClosed() {
        for (text in listOf("[WebUI]\n%41ddress=*", "[WebUI]\nAddress=*\n[WebUI]\nAddress=*", "[WebUI]\nOther=abc\\",
            "[General]\nWebUI\\Address=*", "[WebUI\\HTTPS]\nEnabled=true")) {
            try { EngineConfigWriter.rewrite(text, 1234, username, "/owned"); fail("Ambiguous input accepted") }
            catch (_: IllegalArgumentException) { }
        }
    }
    @Test fun symlinkEscapeIsRejectedWithoutWriting() {
        val root = temp.newFolder("owned").canonicalFile
        val outside = temp.newFolder("outside").canonicalFile
        Files.createSymbolicLink(File(root, "escape").toPath(), outside.toPath())
        try {
            EngineConfigWriter(root, listOf(File(root, "downloads"))).write(File(root, "escape/profile"), File(root, "downloads"), 1234, username)
            fail("Symlink accepted")
        } catch (failure: EngineFailure) { assertEquals(FailureReason.INVALID_PATH, failure.reason) }
        assertFalse(File(outside, "profile").exists())
    }
    @Test fun relativeAndOverlappingRootsAreRejected() {
        for (profile in listOf(File("relative"), File(temp.root.canonicalFile, "downloads/profile"))) {
            try {
                EngineConfigWriter(temp.root.canonicalFile, listOf(File(temp.root.canonicalFile, "downloads")))
                    .write(profile, File(temp.root.canonicalFile, "downloads"), 1234, username)
                fail("Unsafe path accepted")
            } catch (_: EngineFailure) { }
        }
    }
    @Test fun chosenPortCanBeBoundOnlyOnLoopback() {
        val port = chooseLoopbackPort()
        ServerSocket(port, 1, InetAddress.getByName("127.0.0.1")).use {
            assertTrue(it.inetAddress.isLoopbackAddress)
            assertEquals(port, it.localPort)
        }
    }
    @Test fun credentialsAreFreshCorrectLengthAndSafeForIni() {
        val usernames = (1..100).map { SessionCredentials.generate(16) }
        assertEquals(100, usernames.toSet().size)
        assertTrue(usernames.all { it.matches(Regex("[A-Za-z0-9_-]{16}")) })
        assertEquals(32, SessionCredentials.generate(32).length)
    }
}
