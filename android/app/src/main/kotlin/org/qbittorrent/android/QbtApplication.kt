// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import android.app.Application
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.engine.FailureReason

// Manual graph; the service and credentials arrive in UI-2.
class QbtApplication : Application() {
    val engineState: EngineState = EngineState.Failed(FailureReason.ENGINE_NOT_PACKAGED)
}
