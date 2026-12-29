// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import org.qbittorrent.android.R
import org.qbittorrent.android.data.DownloadRoot
import org.qbittorrent.android.ui.common.formatSpeed
import org.qbittorrent.android.ui.theme.Spacing
import org.qbittorrent.android.ui.theme.StatusTone
import org.qbittorrent.android.ui.theme.numeric
import org.qbittorrent.android.ui.theme.tone

enum class SpeedDirection { DOWN, UP }

/** "↓ 1.50 MiB/s" in tabular figures; the arrow carries direction, so colour is never the only cue. */
@Composable
fun SpeedText(bytesPerSecond: Long, direction: SpeedDirection, modifier: Modifier = Modifier,
              style: TextStyle = MaterialTheme.typography.bodyMedium, color: Color = Color.Unspecified) {
    val format = if (direction == SpeedDirection.DOWN) R.string.speed_down else R.string.speed_up
    Text(stringResource(format, formatSpeed(bytesPerSecond)), modifier, style = style.numeric(), color = color)
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.padding(Spacing.m)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium.numeric())
        }
    }
}

/** qBittorrent torrent state → label and semantic tone (UI-PLAN section 7). */
internal fun torrentStateLabel(state: String): Pair<Int, StatusTone> = when (state) {
    "downloading" -> R.string.state_downloading to StatusTone.DOWNLOADING
    "forcedDL" -> R.string.state_forced to StatusTone.DOWNLOADING
    "forcedUP" -> R.string.state_forced to StatusTone.SEEDING
    "metaDL", "forcedMetaDL" -> R.string.state_metadata to StatusTone.CHECKING
    "stalledDL" -> R.string.state_stalled to StatusTone.DOWNLOADING
    "stalledUP" -> R.string.state_stalled to StatusTone.SEEDING
    "queuedDL", "queuedUP" -> R.string.state_queued to StatusTone.PAUSED
    "checkingDL", "checkingUP", "checkingResumeData", "allocating" -> R.string.state_checking to StatusTone.CHECKING
    "moving" -> R.string.state_moving to StatusTone.CHECKING
    "uploading" -> R.string.state_seeding to StatusTone.SEEDING
    "stoppedDL", "stoppedUP" -> R.string.state_stopped to StatusTone.PAUSED
    "error" -> R.string.state_error to StatusTone.ERROR
    "missingFiles" -> R.string.state_missing_files to StatusTone.ERROR
    else -> R.string.state_unknown to StatusTone.PAUSED
}

@Composable
fun StateChip(state: String, modifier: Modifier = Modifier) {
    val (label, tone) = torrentStateLabel(state)
    val colors = MaterialTheme.colorScheme.tone(tone)
    Surface(modifier, shape = MaterialTheme.shapes.extraSmall, color = colors.container, contentColor = colors.content) {
        Text(stringResource(label), Modifier.padding(horizontal = Spacing.s, vertical = 2.dp),
            style = MaterialTheme.typography.labelMedium, color = LocalContentColor.current)
    }
}

/**
 * Human name of a download folder (UI-REDESIGN section 2). Paths that match no current root are
 * classified by their location so a vanished root is still named; anything else is "Other folder".
 */
@StringRes
fun storageLabel(path: String, roots: List<DownloadRoot>): Int {
    val root = roots.firstOrNull { it.path == path }
    if (root?.publicDownloads == true) return R.string.storage_public_downloads
    val external = root?.external
        ?: when {
            "/Android/data/" in path -> true
            path.startsWith("/data/") -> false
            else -> null
        }
    return when (external) {
        true -> R.string.storage_external
        false -> R.string.storage_internal
        null -> R.string.storage_other
    }
}

/** Human storage label of a folder plus its path below the matching download root; [relative] is null at the root. */
data class StorageLocation(@StringRes val label: Int, val relative: String?)

private val appDownloads = Regex("^(.*/files/downloads)(/|$)")

/**
 * Splits [path] at the longest download root that contains it. A root that is not listed now (an
 * unmounted volume, or fixture data) is recognised by the app's own `files/downloads` layout; any other
 * path is "Other folder" with the full path as the folder.
 */
fun storageLocation(path: String, roots: List<DownloadRoot>): StorageLocation {
    val folder = path.trimEnd('/')
    val root = roots.map { it.path.trimEnd('/') }.filter { folder == it || folder.startsWith("$it/") }.maxByOrNull { it.length }
        ?: appDownloads.find(folder)?.groupValues?.get(1)
        ?: return StorageLocation(R.string.storage_other, folder.ifEmpty { null })
    val label = storageLabel(roots.firstOrNull { it.path.trimEnd('/') == root }?.path ?: root, roots)
    return StorageLocation(label, folder.removePrefix(root).trimStart('/').ifEmpty { null })
}
