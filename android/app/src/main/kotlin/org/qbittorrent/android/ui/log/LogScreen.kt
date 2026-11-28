// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.log

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.qbittorrent.android.R
import org.qbittorrent.android.data.LogSeverity
import org.qbittorrent.android.ui.transfers.Banner
import org.qbittorrent.android.ui.transfers.FixtureBanner

private val SEVERITY_LABELS = mapOf(LogSeverity.NORMAL to R.string.log_severity_normal, LogSeverity.INFO to R.string.log_severity_info,
    LogSeverity.WARNING to R.string.log_severity_warning, LogSeverity.CRITICAL to R.string.log_severity_critical)
private val SHOWN_TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")

/** Polls `log/main` only while this destination is at least STARTED; copy and share go to the platform. */
@Composable
fun LogRoute(viewModel: LogViewModel, secrets: suspend () -> List<String>, close: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.poll() } }
    val context = LocalContext.current
    val copied = stringResource(R.string.log_copied)
    val shareTitle = stringResource(R.string.log_share_title)
    LogScreen(viewModel, secrets, close,
        copy = { text ->
            context.getSystemService(ClipboardManager::class.java)
                ?.setPrimaryClip(ClipData.newPlainText(shareTitle, text))
            Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
        },
        share = { text ->
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            context.startActivity(Intent.createChooser(send, shareTitle))
        })
}

/** [copy] and [share] receive only text already passed through [org.qbittorrent.android.data.redactLog]. */
@Composable
fun LogScreen(viewModel: LogViewModel, secrets: suspend () -> List<String>, close: () -> Unit,
              copy: (String) -> Unit, share: (String) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val events by viewModel.events.collectAsStateWithLifecycle()
    val rows = remember(state, events) { logRows(state, events) }
    val scope = rememberCoroutineScope()
    val export: ((String) -> Unit) -> Unit = { deliver ->
        scope.launch {
            val sensitive = secrets()
            withContext(Dispatchers.Main.immediate) { deliver(viewModel.exportText(sensitive)) }
        }
    }
    Column(modifier.fillMaxSize().testTag("log"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.fixture) FixtureBanner()
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = close, Modifier.testTag("log-back")) { Text(stringResource(R.string.details_back)) }
            Text(stringResource(R.string.log_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { export(copy) }, Modifier.testTag("log-copy")) { Text(stringResource(R.string.log_copy)) }
            TextButton(onClick = { export(share) }, Modifier.testTag("log-share")) { Text(stringResource(R.string.log_share)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LogSource.entries.forEach { source ->
                FilterChip(selected = source in state.sources, onClick = { viewModel.toggleSource(source) },
                    label = { Text(stringResource(if (source == LogSource.ENGINE) R.string.log_source_engine else R.string.log_source_app)) },
                    modifier = Modifier.testTag("log-source-${source.name.lowercase()}"))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            LogSeverity.entries.forEach { severity ->
                FilterChip(selected = severity in state.severities, onClick = { viewModel.toggleSeverity(severity) },
                    label = { Text(stringResource(SEVERITY_LABELS.getValue(severity))) },
                    modifier = Modifier.testTag("log-severity-${severity.name.lowercase()}"))
            }
        }
        Text(stringResource(R.string.log_redaction_note), style = MaterialTheme.typography.bodySmall)
        if (!state.bound && LogSource.ENGINE in state.sources)
            Text(stringResource(R.string.log_engine_unavailable), Modifier.testTag("log-engine-unavailable"),
                style = MaterialTheme.typography.bodySmall)
        state.error?.let { error ->
            Banner(stringResource(R.string.log_error, error.message.orEmpty()), MaterialTheme.colorScheme.errorContainer,
                stringResource(R.string.retry), viewModel::retry, Modifier.testTag("log-error"))
        }
        if (state.bound && !state.loaded && state.error == null && LogSource.ENGINE in state.sources && state.severities.isNotEmpty())
            Text(stringResource(R.string.log_loading), style = MaterialTheme.typography.bodySmall)
        if (rows.isEmpty()) Text(stringResource(R.string.log_empty), Modifier.testTag("log-empty"))
        LazyColumn(Modifier.weight(1f).testTag("log-list"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(rows, key = { it.key }) { row -> LogRowItem(row) }
        }
    }
}

@Composable
private fun LogRowItem(row: LogRow) {
    val color = when (row.severity) {
        LogSeverity.CRITICAL -> MaterialTheme.colorScheme.error
        LogSeverity.WARNING -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Column(Modifier.fillMaxWidth().testTag("log-row-${row.key}")) {
        Text("${SHOWN_TIME.format(Instant.ofEpochMilli(row.timeMillis).atZone(ZoneId.systemDefault()))} · " +
            "${stringResource(SEVERITY_LABELS.getValue(row.severity))} · ${row.label}",
            style = MaterialTheme.typography.labelSmall, color = color)
        // On screen as received: the user's own device; redaction applies when text leaves the app.
        Text(row.message, style = MaterialTheme.typography.bodySmall)
    }
}
