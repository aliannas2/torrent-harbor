// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import org.qbittorrent.android.R
import org.qbittorrent.android.ui.theme.Spacing

/**
 * Per-destination scaffold inside the app shell. The shell's NavigationBar already consumes the
 * bottom inset on top-level destinations; pushed screens get the system-bar inset here.
 */
@Composable
fun HarborScaffold(topBar: @Composable () -> Unit, modifier: Modifier = Modifier,
                   floatingActionButton: @Composable () -> Unit = {}, content: @Composable (PaddingValues) -> Unit) {
    Scaffold(modifier, topBar = topBar, floatingActionButton = floatingActionButton, content = content)
}

/** [onBack] marks a pushed screen (back arrow); top-level screens pass the engine chip in [actions]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HarborTopBar(title: String, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null,
                 actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = modifier,
        navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack, Modifier.testTag(Tags.BACK)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.details_back))
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(horizontal = Spacing.l, vertical = Spacing.s), style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary)
}
