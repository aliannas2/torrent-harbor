// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/** Wallpaper (Material You) colour exists from Android 12; older devices always use the brand scheme. */
val dynamicColorAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
fun HarborTheme(darkTheme: Boolean = isSystemInDarkTheme(), dynamicColor: Boolean = true, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = when {
        dynamicColor && dynamicColorAvailable -> if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> HarborDarkColors
        else -> HarborLightColors
    }
    MaterialTheme(colorScheme = colors, typography = HarborTypography, shapes = HarborShapes, content = content)
}

/** Kept for screen tests written against the pre-redesign theme name. */
@Composable
fun QbtTheme(content: @Composable () -> Unit) = HarborTheme(content = content)
