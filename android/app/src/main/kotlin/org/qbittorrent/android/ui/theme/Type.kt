// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle

internal val HarborTypography = Typography()

/** Tabular figures: polled speeds, sizes and percentages keep their width so rows do not jitter. */
val Numeric = TextStyle(fontFeatureSettings = "tnum")

fun TextStyle.numeric(): TextStyle = merge(Numeric)
