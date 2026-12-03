// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom

/** Holds current-session credentials in memory only. Deliberately has no value-based toString. */
class EngineSession(val profile: File, val downloads: File, val port: Int,
                    val username: String, val password: String)

object SessionCredentials {
    private val random = SecureRandom()
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    fun generate(length: Int): String = buildString { repeat(length) { append(ALPHABET[random.nextInt(64)]) } }
}

fun chooseLoopbackPort(): Int = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }

/** Source: profile_p.cpp, preferences.cpp, bittorrent/sessionimpl.cpp at the pinned commit.
 * Preserve unrelated QSettings text verbatim. Reject ambiguous encodings/continuations instead
 * of guessing how Qt would resolve security keys. Native must validate again before binding.
 */
class EngineConfigWriter(private val privateRoot: File, private val downloadRoots: List<File>) {
    fun write(profile: File, downloads: File, port: Int, username: String, pythonExecutable: String? = null,
              initialDisabledProviders: Set<String> = emptySet()) {
        try {
            require(port in 1..65535 && username.matches(Regex("[A-Za-z0-9_-]{16}")))
            validate(profile, listOf(privateRoot))
            if (profile != File(privateRoot.canonicalFile, "engine")) throw EngineFailure(FailureReason.INVALID_PATH)
            if (downloads !in downloadRoots || downloads.canonicalFile != downloads || !downloads.isAbsolute)
                throw EngineFailure(FailureReason.INVALID_PATH)
            require(!profile.toPath().startsWith(downloads.toPath()) && !downloads.toPath().startsWith(profile.toPath()))
            val config = File(profile, "qBittorrent/config/qBittorrent.conf")
            validate(config, listOf(privateRoot))
            validate(File(profile, "qBittorrent/data"), listOf(privateRoot))
            val configDir = checkNotNull(config.parentFile)
            require(configDir.mkdirs() || configDir.isDirectory)
            require(downloads.mkdirs() || downloads.isDirectory)
            require(File(profile, "qBittorrent/data").mkdirs() || File(profile, "qBittorrent/data").isDirectory)
            val old = if (config.exists()) {
                require(config.length() <= 1024 * 1024)
                config.readText()
            } else ""
            val output = rewrite(old, port, username, downloads.absolutePath, pythonExecutable, initialDisabledProviders)
            val temp = File.createTempFile(".config-", ".tmp", configDir)
            try {
                java.io.FileOutputStream(temp).use { it.write(output.toByteArray()); it.fd.sync() }
                Files.move(temp.toPath(), config.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally { temp.delete() }
        } catch (_: IllegalArgumentException) { throw EngineFailure(FailureReason.INVALID_CONFIG) }
          catch (_: java.io.IOException) { throw EngineFailure(FailureReason.INVALID_CONFIG) }
    }

    private fun validate(file: File, roots: List<File>) {
        if (!file.isAbsolute || '\u0000' in file.path || file.absoluteFile != file.canonicalFile ||
            roots.none { file.toPath().startsWith(it.canonicalFile.toPath()) && file != it.canonicalFile })
            throw EngineFailure(FailureReason.INVALID_PATH)
    }

    companion object {
        fun rewrite(old: String, port: Int, username: String, downloadPath: String, pythonExecutable: String? = null,
                    initialDisabledProviders: Set<String> = emptySet()): String {
            val web = linkedMapOf("Enabled" to "true", "Address" to "127.0.0.1", "Port" to "$port",
                "LocalHostAuth" to "true", "AuthSubnetWhitelistEnabled" to "false", "CSRFProtection" to "true",
                "HostHeaderValidation" to "true", "ServerDomains" to "127.0.0.1", "UseUPnP" to "false",
                "AlternativeUIEnabled" to "false", "ReverseProxySupportEnabled" to "false",
                "CustomHTTPHeadersEnabled" to "false", "HTTPS\\Enabled" to "false", "Username" to username)
            // QSettings nested paths use backslashes inside a section, not literal slash keys.
            val session = linkedMapOf("Session\\DefaultSavePath" to quote(downloadPath),
                "Session\\TempPathEnabled" to "false",
                "Session\\SaveResumeDataInterval" to "1")
            val sections = linkedMapOf("WebUI" to web, "BitTorrent" to session)
            if (pythonExecutable != null)
                sections["Preferences"] = linkedMapOf("Search\\pythonExecutablePath" to quote(pythonExecutable))
            val disabledKey = "disabledEngines"
            if (initialDisabledProviders.isNotEmpty()) {
                require(initialDisabledProviders.all { it.matches(Regex("[a-z][a-z0-9_]{0,49}")) })
                sections["SearchEngines"] = linkedMapOf(disabledKey to initialDisabledProviders.sorted().joinToString(", "))
            }
            var section = "General"
            val seen = mutableSetOf<String>()
            val lines = old.removePrefix("\uFEFF").lineSequence().filter { line ->
                require(!line.endsWith('\\') && '\u0000' !in line)
                val trimmed = line.trim()
                if (trimmed.startsWith('[')) {
                    require(trimmed.endsWith(']'))
                    section = trimmed.substring(1, trimmed.length - 1)
                    require(section.none { it in "%/\\" } && section !in seen)
                    seen += section
                }
                val key = trimmed.substringBefore('=').trim()
                if (section == "General" && '=' in line) {
                    require(!key.startsWith("WebUI\\") && !key.startsWith("BitTorrent\\"))
                }
                // Reject alternate encoded keys that could shadow an override after Qt decoding.
                if (section in sections && '=' in line) require('%' !in key && '/' !in key)
                if (initialDisabledProviders.isNotEmpty() && section == "SearchEngines" && key == disabledKey) {
                    val overrides = sections.getValue(section)
                    val existing = line.substringAfter('=').trim()
                    if (existing.isNotEmpty() && existing != "@Invalid()") {
                        val previous = existing.split(',').map { it.trim() }
                        overrides[disabledKey] = (previous + initialDisabledProviders.sorted()).distinct().joinToString(", ")
                    }
                }
                !(section in sections && key in sections.getValue(section))
            }.toMutableList()
            // Insert into existing sections; never introduce duplicate groups.
            for ((group, overrides) in sections) {
                val start = lines.indexOfFirst { it.trim() == "[$group]" }
                val insert = if (start < 0) {
                    lines.add("[$group]"); lines.size
                } else (start + 1 until lines.size).firstOrNull { lines[it].trim().startsWith('[') } ?: lines.size
                lines.addAll(insert, overrides.map { (key, value) -> "$key=$value" })
            }
            return lines.joinToString("\n").trimEnd() + "\n"
        }
        private fun quote(value: String): String {
            require(value.none { it == '\u0000' || it == '\n' || it == '\r' })
            return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        }
    }
}
