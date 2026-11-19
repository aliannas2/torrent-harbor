// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import android.app.Application
import org.qbittorrent.android.engine.EngineController

// Lazy: the :engine process does not construct the UI graph.
class QbtApplication : Application() {
    val engineController by lazy { EngineController(this) }
}
