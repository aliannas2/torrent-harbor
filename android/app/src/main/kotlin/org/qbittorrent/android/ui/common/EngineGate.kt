// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.common

import androidx.compose.runtime.Composable
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.ui.components.EngineStoppedState

/** Live content only while RUNNING; otherwise the engine state with optional recovery actions. */
@Composable
fun EngineGate(state: EngineState, start: (() -> Unit)? = null, openLog: (() -> Unit)? = null, content: @Composable () -> Unit) {
    if (state is EngineState.Running) content() else EngineStoppedState(state, start = start, openLog = openLog)
}
