// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.data.SettingField
import org.qbittorrent.android.data.SettingsForm
import org.qbittorrent.android.data.SettingsRepository
import org.qbittorrent.android.data.encode
import org.qbittorrent.android.data.settingsChanges

data class SettingsUiState(
    val bound: Boolean = false,
    val fixture: Boolean = false,
    val loading: Boolean = false,
    /** Last engine read; only [org.qbittorrent.android.data.SETTINGS_KEYS] are kept. */
    val base: JsonObject? = null,
    val form: SettingsForm? = null,
    val invalid: Set<SettingField> = emptySet(),
    val saving: Boolean = false,
    val saved: Boolean = false,
    /** Reading failed; after a successful write this means the re-read failed and [form] may be stale. */
    val loadError: ApiError? = null,
    val saveError: ApiError? = null,
) {
    val changes: JsonObject get() =
        if (base == null || form == null) JsonObject(emptyMap()) else settingsChanges(base, form.encode().values)
    val canSave: Boolean get() = !loading && !saving && loadError == null && invalid.isEmpty() && changes.isNotEmpty()
}

/**
 * Native Settings (UI-PLAN 5.5). Reads `app/preferences` when bound to an engine session, sends only
 * changed keys and re-reads after a write. Nothing is cached across sessions: [bind] with a new
 * session clears the state, and responses from an earlier session or request are discarded.
 */
class SettingsViewModel : ViewModel() {
    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    private var session: String? = null
    private var repository: SettingsRepository? = null
    private var job: Job? = null
    /** Advanced on every session change and request; a result applies only if its owner is still current. */
    private var generation = 0L

    /** [session] identifies one engine incarnation (port and start time); null while no engine is RUNNING. */
    fun bind(session: String?, repository: SettingsRepository?) {
        if (session == this.session && repository === this.repository) return
        this.session = session
        this.repository = repository
        generation++
        job?.cancel()
        _state.value = SettingsUiState(bound = repository != null, fixture = repository?.fixture == true)
        if (repository != null) load()
    }

    fun reload() { if (!_state.value.saving) load() }

    private fun load() {
        val repo = repository ?: return
        val owner = ++generation
        job?.cancel()
        _state.update { it.copy(loading = true, loadError = null, saveError = null) }
        job = viewModelScope.launch {
            val prefs = try { repo.read() } catch (e: ApiError) {
                if (owner == generation) _state.update { it.copy(loading = false, loadError = e) }
                return@launch
            }
            if (owner != generation) return@launch
            _state.update { it.copy(loading = false, base = prefs, form = SettingsForm.from(prefs), invalid = emptySet(), saved = false) }
        }
    }

    fun edit(transform: (SettingsForm) -> SettingsForm) {
        _state.update { s ->
            if (s.saving) return@update s
            val form = s.form?.let(transform) ?: return@update s
            s.copy(form = form, invalid = form.encode().invalid, saved = false, saveError = null)
        }
    }

    /** Restores the last engine read. */
    fun discard() {
        _state.update { s -> s.base?.takeIf { !s.saving }?.let { s.copy(form = SettingsForm.from(it), invalid = emptySet(), saveError = null) } ?: s }
    }

    fun save() {
        val repo = repository ?: return
        val current = _state.value
        if (current.saving || current.loading || current.loadError != null) return
        val form = current.form ?: return
        val encoded = form.encode()
        if (encoded.invalid.isNotEmpty()) { _state.update { it.copy(invalid = encoded.invalid) }; return }
        val changes = settingsChanges(current.base ?: return, encoded.values)
        if (changes.isEmpty()) return
        val owner = ++generation
        _state.update { it.copy(saving = true, saved = false, saveError = null) }
        job = viewModelScope.launch {
            try { repo.write(changes) } catch (e: ApiError) {
                if (owner == generation) _state.update { it.copy(saving = false, saveError = e) }
                return@launch
            }
            if (owner != generation) return@launch
            // The engine may clamp or ignore values, so the form shows what it reports after the write.
            val prefs = try { repo.read() } catch (e: ApiError) {
                if (owner == generation) _state.update { it.copy(saving = false, saved = true, loadError = e) }
                return@launch
            }
            if (owner != generation) return@launch
            _state.update { it.copy(saving = false, saved = true, base = prefs, form = SettingsForm.from(prefs), invalid = emptySet()) }
        }
    }
}
