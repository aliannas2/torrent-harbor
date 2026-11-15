// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android
import kotlinx.serialization.json.*
internal fun fixture(name: String): String {
    val text = checkNotNull(object {}.javaClass.getResource("/api/$name.json")).readText()
    val root = Json.parseToJsonElement(text).jsonObject
    check(root.getValue("_provenance").jsonObject.getValue("status").jsonPrimitive.content == "derived from source, not captured")
    return root.getValue("response").toString()
}
