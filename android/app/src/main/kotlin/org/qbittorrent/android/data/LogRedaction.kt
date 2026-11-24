// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data

const val REDACTED = "[redacted]"

private val MAGNET = Regex("""(?i)\bmagnet:\?[^\s"'<>]*""")
private val URL_QUERY = Regex("""(?i)\b([a-z][a-z0-9+.-]*://[^\s?#"'<>]*)\?[^\s#"'<>]*""")
private val URL_PATH = Regex("""(?i)\b[a-z][a-z0-9+.-]*://[^\s"'<>]+""")
/** Tracker passkeys are often a long token path segment, e.g. `/announce/<32 hex>`. */
private val TOKEN_SEGMENT = Regex("""(?<=/)[A-Za-z0-9_-]{20,}(?=/|$|[?#])""")
/** `Utils::APIKey::generate`: "qbt_" plus 28 characters. */
private val API_KEY = Regex("""\bqbt_[A-Za-z0-9]{8,}""")
private val BEARER = Regex("""(?i)\bBearer\s+\S+""")
private val NAMED = Regex("""(?i)\b([\w-]*(?:passkey|api[_-]?key|authkey|token|secret|passw(?:or)?d|(?<![a-z])sid)[\w-]*)(\s*[=:]\s*)("[^"]*"|[^\s&;,]+)""")

/**
 * Redaction for copied, shared and stored log text: known [secrets] (the engine API key), API-key
 * shaped tokens, bearer headers, `name=value` credentials, magnet parameters, URL query strings
 * and long token path segments (tracker passkeys). Torrent names, paths and peer IPs are kept;
 * the user reviews the text before sharing.
 */
fun redactLog(text: String, secrets: Collection<String> = emptyList()): String {
    var out = text
    secrets.filter { it.length >= 4 }.sortedByDescending { it.length }.forEach { out = out.replace(it, REDACTED) }
    out = MAGNET.replace(out) { "magnet:?$REDACTED" }
    out = URL_QUERY.replace(out) { "${it.groupValues[1]}?$REDACTED" }
    out = URL_PATH.replace(out) { url -> TOKEN_SEGMENT.replace(url.value, REDACTED) }
    out = API_KEY.replace(out) { "qbt_$REDACTED" }
    out = BEARER.replace(out) { "Bearer $REDACTED" }
    out = NAMED.replace(out) { "${it.groupValues[1]}${it.groupValues[2]}$REDACTED" }
    return out
}
