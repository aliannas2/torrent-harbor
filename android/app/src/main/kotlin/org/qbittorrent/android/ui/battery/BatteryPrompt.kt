// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.battery

import android.content.Context
import android.os.PowerManager
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Whether Android exempts this app from battery optimisation; a seam over [PowerManager] for tests. */
fun interface BatteryOptimizations {
    fun isUnrestricted(): Boolean
}

class SystemBatteryOptimizations(context: Context) : BatteryOptimizations {
    private val app = context.applicationContext
    override fun isUnrestricted() =
        app.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(app.packageName) == true
}

/** The user's answers to the background-running prompt. */
interface BatteryPromptStore {
    var snoozedUntilMillis: Long
    var neverAsk: Boolean
}

class PrefsBatteryPromptStore(context: Context) : BatteryPromptStore {
    private val prefs = context.getSharedPreferences("battery_prompt", Context.MODE_PRIVATE)
    override var snoozedUntilMillis: Long
        get() = prefs.getLong(KEY_SNOOZED_UNTIL, 0)
        set(value) = prefs.edit { putLong(KEY_SNOOZED_UNTIL, value) }
    override var neverAsk: Boolean
        get() = prefs.getBoolean(KEY_NEVER, false)
        set(value) = prefs.edit { putBoolean(KEY_NEVER, value) }

    private companion object {
        const val KEY_SNOOZED_UNTIL = "snoozed_until_millis"
        const val KEY_NEVER = "never_ask"
    }
}

/**
 * [prompt] shows the in-app card. [oemStep] is the one-time follow-up after the user granted the system
 * exemption from the card, pointing at the phone maker's own background setting. [requestUnavailable] means
 * the system request screen could not be opened, so the app battery settings are offered instead.
 */
data class BatteryUiState(
    val unrestricted: Boolean = false,
    val prompt: Boolean = false,
    val oemStep: Boolean = false,
    val requestUnavailable: Boolean = false,
)

/**
 * Background-running prompt. The exemption is re-read on every [refresh] (activity resume), so the card hides
 * once allowed. "Not now" snoozes for [SNOOZE_MILLIS]; the card returns by itself when the snooze ends.
 */
class BatteryViewModel(
    private val power: BatteryOptimizations,
    private val store: BatteryPromptStore,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val mutable = MutableStateFlow(BatteryUiState())
    val state: StateFlow<BatteryUiState> = mutable.asStateFlow()
    private var requested = false
    private var snoozeEnd: Job? = null

    init { refresh() }

    fun refresh() {
        val unrestricted = power.isUnrestricted()
        val justAllowed = requested && unrestricted
        if (unrestricted) requested = false
        val now = clock()
        val until = store.snoozedUntilMillis
        val asking = !unrestricted && !store.neverAsk
        mutable.update {
            it.copy(unrestricted = unrestricted, prompt = asking && now >= until, oemStep = it.oemStep || justAllowed)
        }
        snoozeEnd?.cancel()
        snoozeEnd = if (asking && until > now) viewModelScope.launch { delay(until - now); refresh() } else null
    }

    /** The system request screen was opened; its result arrives with the next [refresh]. */
    fun requestOpened() { requested = true }

    fun requestUnavailable() = mutable.update { it.copy(requestUnavailable = true) }

    fun notNow() {
        store.snoozedUntilMillis = clock() + SNOOZE_MILLIS
        refresh()
    }

    fun neverAsk() {
        store.neverAsk = true
        refresh()
    }

    fun oemStepDone() = mutable.update { it.copy(oemStep = false) }

    companion object { const val SNOOZE_MILLIS = 7L * 24 * 60 * 60 * 1000 }
}
