// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data

import java.net.URLEncoder

const val REDACTED = "[redacted]"

private val MAGNET = Regex("""(?i)\bmagnet:\?[^\s"'<>]*""")
private val URL_QUERY = Regex("""(?i)\b($SCHEME[^\s?#"'<>]*)\?[^\s#"'<>]*""")
private val URL_PATH = Regex("""(?i)\b$SCHEME[^\s"'<>]+""")
/** Tracker passkeys are often a long token path segment, e.g. `/announce/<32 hex>`. */
private val TOKEN_SEGMENT = Regex("""(?<=/)[A-Za-z0-9_-]{20,}(?=/|$|[?#])""")
/** `Utils::APIKey::generate`: "qbt_" plus 28 characters. */
private val API_KEY = Regex("""\bqbt_[A-Za-z0-9]{8,}""")
private val BEARER = Regex("""(?i)\bBearer\s+\S+""")
/** `scheme://` also as JSON-escaped `scheme:\/\/`. */
private const val SCHEME = """[a-z][a-z0-9+.-]*:(?:\\?/){2}"""
/**
 * URL userinfo (`user:password@`), percent-escaped or not. Runs through the last `@` before a
 * delimiter so an unescaped `/`, `?` or `@` in a password cannot end the match early.
 */
private val USERINFO = Regex("""(?i)\b($SCHEME)[^\s"'<>]*@""")
private val KEY = """[\w-]*(?:passkey|api[_-]?key|authkey|token|secret|passw(?:or)?d|(?<![a-z])sid)[\w-]*"""
/** `\"…\"` (JSON inside a JSON string), `"…"` and `'…'` with escapes, or a bare value. */
private const val VALUE = """\\"(?:\\\\\\"|\\\\|[^\\]|\\[^"\\])*\\"|"(?:[^"\\]|\\.)*"|'(?:[^'\\]|\\.)*'|[^\s&;,}\]]+"""
/** `name=value`, `name: value` and JSON `"name": "value"`, including escaped JSON `\"name\":\"value\"`. */
private val NAMED = Regex("""(?i)\b($KEY)((?:\\?["'])?\s*[=:]\s*)($VALUE)""")

/**
 * Redaction for copied, shared and stored log text: known [secrets] (the engine API key), API-key
 * shaped tokens, bearer headers, `name=value` and JSON credentials, URL userinfo, magnet
 * parameters, URL query strings and long token path segments (tracker passkeys). Known secrets
 * are also matched in their JSON-escaped and URL-encoded forms. Torrent names, paths and peer IPs are kept;
 * the user reviews the text before sharing.
 */
fun redactLog(text: String, secrets: Collection<String> = emptyList()): String {
    var out = text
    secrets.filter { it.length >= 4 }.flatMap(::encodings).distinct().sortedByDescending { it.length }
        .forEach { out = out.replace(it, REDACTED) }
    out = USERINFO.replace(out) { "${it.groupValues[1]}$REDACTED@" }
    out = MAGNET.replace(out) { "magnet:?$REDACTED" }
    out = URL_QUERY.replace(out) { "${it.groupValues[1]}?$REDACTED" }
    out = URL_PATH.replace(out) { url -> TOKEN_SEGMENT.replace(url.value, REDACTED) }
    out = API_KEY.replace(out) { "qbt_$REDACTED" }
    out = BEARER.replace(out) { "Bearer $REDACTED" }
    out = NAMED.replace(out) {
        val value = it.groupValues[3]
        val quote = when { value.startsWith("\\\"") -> "\\\""; value[0] == '"' || value[0] == '\'' -> value.take(1); else -> "" }
        "${it.groupValues[1]}${it.groupValues[2]}$quote$REDACTED$quote"
    }
    return out
}

private fun encodings(secret: String): List<String> {
    val json = secret.replace("\\", "\\\\").replace("\"", "\\\"").replace("/", "\\/")
    val form = URLEncoder.encode(secret, Charsets.UTF_8.name())
    return listOf(secret, json, json.replace("\\/", "/"), form, form.replace("+", "%20"))
}
