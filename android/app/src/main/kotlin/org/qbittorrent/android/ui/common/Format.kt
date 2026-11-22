// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.common

import java.util.Locale

private val units = listOf("B", "KiB", "MiB", "GiB", "TiB", "PiB")

/** Binary prefixes, matching the engine WebUI. */
fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "?"
    if (bytes < 1024) return "$bytes B"
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) { value /= 1024; unit++ }
    return String.format(Locale.ROOT, if (value < 10) "%.2f %s" else if (value < 100) "%.1f %s" else "%.0f %s", value, units[unit])
}

fun formatSpeed(bytesPerSecond: Long) = formatBytes(bytesPerSecond) + "/s"

/** src/base/types.h: MAX_ETA = 8640000 seconds (100 days) is the engine's "infinite" sentinel. */
const val ETA_INFINITE = 8_640_000L

fun formatEta(seconds: Long): String = when {
    seconds < 0 || seconds >= ETA_INFINITE -> "∞"
    seconds < 60 -> "${seconds}s"
    seconds < 3_600 -> "${seconds / 60}m ${seconds % 60}s"
    seconds < 86_400 -> "${seconds / 3_600}h ${seconds % 3_600 / 60}m"
    else -> "${seconds / 86_400}d ${seconds % 86_400 / 3_600}h"
}

fun formatPercent(progress: Double): String = String.format(Locale.ROOT, "%.1f%%", (progress.coerceIn(0.0, 1.0) * 100))
