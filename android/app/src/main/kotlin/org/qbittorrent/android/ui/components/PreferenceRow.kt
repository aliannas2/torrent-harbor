// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.qbittorrent.android.ui.theme.Spacing
import org.qbittorrent.android.ui.theme.numeric

/** Base row: optional icon, title, summary and a trailing slot; 56 dp minimum height. */
@Composable
fun PreferenceRow(title: String, modifier: Modifier = Modifier, summary: String? = null, icon: ImageVector? = null,
                  trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = Spacing.l, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(Spacing.l))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (summary != null) Text(summary, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
}

@Composable
fun SwitchPreferenceRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier,
                        summary: String? = null, icon: ImageVector? = null, enabled: Boolean = true) {
    PreferenceRow(title, modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange), summary, icon) {
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
fun NavigationPreferenceRow(title: String, onClick: () -> Unit, modifier: Modifier = Modifier, summary: String? = null,
                            icon: ImageVector? = null) {
    PreferenceRow(title, modifier.clickable(role = Role.Button, onClick = onClick), summary, icon) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }
}

@Composable
fun ValuePreferenceRow(title: String, value: String, modifier: Modifier = Modifier, icon: ImageVector? = null,
                       onClick: (() -> Unit)? = null) {
    PreferenceRow(title, if (onClick != null) modifier.clickable(role = Role.Button, onClick = onClick) else modifier,
        icon = icon) {
        Text(value, style = MaterialTheme.typography.bodyMedium.numeric(), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SliderPreferenceRow(title: String, value: Float, onValueChange: (Float) -> Unit, valueLabel: String,
                        modifier: Modifier = Modifier, range: ClosedFloatingPointRange<Float> = 0f..1f, steps: Int = 0) {
    Column(modifier.fillMaxWidth().padding(horizontal = Spacing.l, vertical = Spacing.s)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(valueLabel, style = MaterialTheme.typography.bodyMedium.numeric())
        }
        Slider(value, onValueChange, valueRange = range, steps = steps)
    }
}
