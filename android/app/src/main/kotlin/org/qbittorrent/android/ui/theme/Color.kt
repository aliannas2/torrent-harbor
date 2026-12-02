// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** Launcher icon colours (res/mipmap-xxxhdpi/ic_torrent_harbor.png): navy field and teal ring. */
val HarborNavy = Color(0xFF1B2A4E)
val HarborTeal = Color(0xFF3DBE8E)

/**
 * Fallback schemes when wallpaper colour is off or unavailable: tonal palettes from the teal
 * seed, with a navy-blue tertiary so seeding reads apart from downloading.
 */
internal val HarborLightColors = lightColorScheme(
    primary = Color(0xFF006C4F), onPrimary = Color.White,
    primaryContainer = Color(0xFF8AF8C9), onPrimaryContainer = Color(0xFF002116),
    inversePrimary = Color(0xFF6DDBAE),
    secondary = Color(0xFF4C6359), onSecondary = Color.White,
    secondaryContainer = Color(0xFFCEE9DB), onSecondaryContainer = Color(0xFF082018),
    tertiary = Color(0xFF3F5F90), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD6E3FF), onTertiaryContainer = Color(0xFF001B3E),
    error = Color(0xFFBA1A1A), onError = Color.White,
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF5FBF6), onBackground = Color(0xFF171D1A),
    surface = Color(0xFFF5FBF6), onSurface = Color(0xFF171D1A),
    surfaceVariant = Color(0xFFDBE5DE), onSurfaceVariant = Color(0xFF404944),
    inverseSurface = Color(0xFF2C322F), inverseOnSurface = Color(0xFFECF2ED),
    outline = Color(0xFF707973), outlineVariant = Color(0xFFBFC9C2),
    surfaceDim = Color(0xFFD6DBD7), surfaceBright = Color(0xFFF5FBF6),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFEFF5F0),
    surfaceContainer = Color(0xFFE9EFEA), surfaceContainerHigh = Color(0xFFE4EAE5),
    surfaceContainerHighest = Color(0xFFDEE4DF),
)

internal val HarborDarkColors = darkColorScheme(
    primary = Color(0xFF6DDBAE), onPrimary = Color(0xFF003827),
    primaryContainer = Color(0xFF00513B), onPrimaryContainer = Color(0xFF8AF8C9),
    inversePrimary = Color(0xFF006C4F),
    secondary = Color(0xFFB3CCBF), onSecondary = Color(0xFF1E352C),
    secondaryContainer = Color(0xFF354C42), onSecondaryContainer = Color(0xFFCEE9DB),
    tertiary = Color(0xFFA8C8FF), onTertiary = Color(0xFF07305F),
    tertiaryContainer = Color(0xFF254777), onTertiaryContainer = Color(0xFFD6E3FF),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0F1512), onBackground = Color(0xFFDEE4DF),
    surface = Color(0xFF0F1512), onSurface = Color(0xFFDEE4DF),
    surfaceVariant = Color(0xFF404944), onSurfaceVariant = Color(0xFFBFC9C2),
    inverseSurface = Color(0xFFDEE4DF), inverseOnSurface = Color(0xFF2C322F),
    outline = Color(0xFF89938D), outlineVariant = Color(0xFF404944),
    surfaceDim = Color(0xFF0F1512), surfaceBright = Color(0xFF353B38),
    surfaceContainerLowest = Color(0xFF0A0F0D), surfaceContainerLow = Color(0xFF171D1A),
    surfaceContainer = Color(0xFF1B211E), surfaceContainerHigh = Color(0xFF252B28),
    surfaceContainerHighest = Color(0xFF303633),
)
