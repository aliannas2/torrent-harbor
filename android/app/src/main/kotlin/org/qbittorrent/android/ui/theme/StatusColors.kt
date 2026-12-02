// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

/** Semantic torrent-state groups (UI-PLAN section 7); every chip also carries a text label. */
enum class StatusTone { DOWNLOADING, SEEDING, PAUSED, ERROR, CHECKING }

data class ToneColors(val container: Color, val content: Color, val accent: Color)

fun ColorScheme.tone(tone: StatusTone): ToneColors = when (tone) {
    StatusTone.DOWNLOADING -> ToneColors(primaryContainer, onPrimaryContainer, primary)
    StatusTone.SEEDING -> ToneColors(tertiaryContainer, onTertiaryContainer, tertiary)
    StatusTone.PAUSED -> ToneColors(surfaceContainerHighest, onSurfaceVariant, outline)
    StatusTone.ERROR -> ToneColors(errorContainer, onErrorContainer, error)
    StatusTone.CHECKING -> ToneColors(secondaryContainer, onSecondaryContainer, secondary)
}
