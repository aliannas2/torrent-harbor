// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android
import org.junit.Test
import org.junit.Assert.*
import org.qbittorrent.android.engine.*
class EngineStateTest {
    @Test fun missingEngineCannotBeRunning() {
        val state: EngineState = EngineState.Failed(FailureReason.ENGINE_NOT_PACKAGED)
        assertFalse(state is EngineState.Running)
        assertEquals(FailureReason.ENGINE_NOT_PACKAGED, (state as EngineState.Failed).reason)
    }
}
