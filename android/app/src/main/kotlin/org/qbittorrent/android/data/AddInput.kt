// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data

import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder

/**
 * A source the user may confirm. Validation here only rejects obviously unusable input (A08);
 * the engine stays the authority on torrent content (`torrents/parseMetadata`, `fetchMetadata`).
 */
sealed interface AddSource {
    /** [uri] is what the engine receives; [displayName] is the optional `dn` for display only. */
    data class Magnet(val uri: String, val displayName: String?) : AddSource
    data class Url(val url: String) : AddSource {
        /** Host and file name only; query strings can hold tracker passkeys. */
        val label: String get() = URI(url).let { uri ->
            uri.host + (uri.rawPath?.substringAfterLast('/')?.takeIf { it.isNotEmpty() }
                ?.let { "/" + (decode(it) ?: it) } ?: "")
        }
    }
    /** [stagedId] names `cacheDir/import/<id>.torrent`; never a caller-provided path. */
    data class File(val stagedId: String, val displayName: String, val size: Long) : AddSource
}

/** Recoverable input errors; each maps to fixed UI copy without echoing the input. */
enum class InputRejection {
    EMPTY, TOO_LONG, MULTIPLE_LINKS, MALFORMED_MAGNET, UNSUPPORTED_URL, UNRECOGNIZED,
    FILE_TOO_LARGE, FILE_EMPTY, FILE_UNREADABLE, FILE_MISSING, UNSUPPORTED_INTENT
}

sealed interface InputResult {
    data class Accepted(val source: AddSource) : InputResult
    data class Rejected(val reason: InputRejection) : InputResult
}

const val MAX_TEXT_INPUT_CHARS = 64 * 1024

private val v1Hex = Regex("[0-9a-fA-F]{40}")
private val v1Base32 = Regex("[A-Za-z2-7]{32}")
private val v2Hex = Regex("[0-9a-fA-F]{64}")

private fun decode(value: String): String? = try { URLDecoder.decode(value, "UTF-8") } catch (_: IllegalArgumentException) { null }

/** BEP 9 / BEP 52 exact-topic forms that `lt::parse_magnet_uri` accepts. */
private fun validTopic(xt: String): Boolean {
    return when {
        xt.startsWith("urn:btih:") -> xt.substring(9).let { v1Hex.matches(it) || v1Base32.matches(it) }
        xt.startsWith("urn:btmh:1220") -> v2Hex.matches(xt.substring(13))
        else -> false
    }
}

/** Classifies pasted or shared text: one magnet, bare info-hash or `https://` link. */
fun parseTextInput(raw: String): InputResult {
    if (raw.length > MAX_TEXT_INPUT_CHARS) return InputResult.Rejected(InputRejection.TOO_LONG)
    val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.isEmpty()) return InputResult.Rejected(InputRejection.EMPTY)
    if (lines.size > 1) return InputResult.Rejected(InputRejection.MULTIPLE_LINKS)
    val text = lines.single()
    if (v1Hex.matches(text)) return InputResult.Accepted(AddSource.Magnet("magnet:?xt=urn:btih:${text.lowercase()}", null))
    if (v2Hex.matches(text)) return InputResult.Accepted(AddSource.Magnet("magnet:?xt=urn:btmh:1220${text.lowercase()}", null))
    val scheme = text.substringBefore(':', "").lowercase()
    return when {
        scheme == "magnet" -> parseMagnet(text)
        scheme == "https" -> parseHttps(text)
        scheme.isNotEmpty() && scheme.all { it.isLetterOrDigit() || it in "+-." } -> InputResult.Rejected(InputRejection.UNSUPPORTED_URL)
        else -> InputResult.Rejected(InputRejection.UNRECOGNIZED)
    }
}

private fun parseMagnet(text: String): InputResult {
    val malformed = InputResult.Rejected(InputRejection.MALFORMED_MAGNET)
    if (text.any { it.isWhitespace() || it.isISOControl() }) return malformed
    val query = text.substringAfter(':').takeIf { it.startsWith("?") }?.substring(1) ?: return malformed
    val params = query.split('&').filter { it.isNotEmpty() }.map { it.substringBefore('=') to it.substringAfter('=', "") }
    var hasSupportedTopic = false
    for ((key, value) in params) {
        // libtorrent treats the parameter name case-insensitively and strips numeric suffixes.
        if (!key.substringBefore('.').equals("xt", ignoreCase = true) ||
            key.substringAfter('.', "").any { it !in '0'..'9' }) continue
        val topic = decode(value) ?: return malformed
        // Unknown exact topics are ignored. Malformed BT topics are rejected even in hybrids.
        if (!topic.startsWith("urn:btih:") && !topic.startsWith("urn:btmh:")) continue
        if (!validTopic(topic)) return malformed
        hasSupportedTopic = true
    }
    if (!hasSupportedTopic) return malformed
    val name = params.firstOrNull { it.first == "dn" }?.second?.let(::decode)?.trim()?.take(256)?.takeIf { it.isNotEmpty() }
    return InputResult.Accepted(AddSource.Magnet("magnet:?$query", name))
}

private fun parseHttps(text: String): InputResult {
    val unsupported = InputResult.Rejected(InputRejection.UNSUPPORTED_URL)
    val uri = try { URI(text) } catch (_: URISyntaxException) { return unsupported }
    // Credentials in the authority are refused; the engine would send them to the host.
    if (!uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrEmpty() || uri.rawUserInfo != null) return unsupported
    if (uri.port != -1 && uri.port !in 1..65535) return unsupported
    return InputResult.Accepted(AddSource.Url(text))
}

/** An add request delivered by another app or the launcher; parsed from plain intent fields. */
sealed interface Incoming {
    data class Text(val text: String) : Incoming
    data class Content(val uri: String) : Incoming
    data object Unsupported : Incoming
}

/**
 * Intent-to-source mapping for the manifest filters. Returns null for non-add intents (launcher).
 * `file://` and other schemes are refused: only content URIs carry a grant we may read.
 */
fun incomingFromIntent(action: String?, data: String?, extraText: String?, extraStream: String?): Incoming? = when (action) {
    "android.intent.action.VIEW" -> when (data?.substringBefore(':')?.lowercase()) {
        null -> null
        "magnet" -> Incoming.Text(data)
        "content" -> Incoming.Content(data)
        else -> Incoming.Unsupported
    }
    "android.intent.action.SEND" -> when {
        extraStream != null -> if (extraStream.substringBefore(':').equals("content", ignoreCase = true))
            Incoming.Content(extraStream) else Incoming.Unsupported
        extraText != null -> Incoming.Text(extraText)
        else -> Incoming.Unsupported
    }
    else -> null
}
