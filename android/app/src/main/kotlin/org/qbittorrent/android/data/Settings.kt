// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import org.qbittorrent.android.api.endpoints.AppApi

/** Engine preferences for the native Settings groups (UI-PLAN 5.5); one instance per engine session. */
interface SettingsRepository {
    val fixture: Boolean
    /** `app/preferences`, reduced to [SETTINGS_KEYS]; other keys (including credentials) are dropped. */
    suspend fun read(): JsonObject
    /** `app/setPreferences` with only [changes]; keys the app does not send keep their engine value. */
    suspend fun write(changes: JsonObject)
}

class ApiSettingsRepository(private val app: AppApi) : SettingsRepository {
    override val fixture = false
    override suspend fun read() = JsonObject(app.preferencesJson().filterKeys { it in SETTINGS_KEYS })
    override suspend fun write(changes: JsonObject) = app.setPreferences(changes)
}

/**
 * Keys verified against pinned qBittorrent 5.3.0 `src/webui/api/appcontroller.cpp`
 * (`preferences`/`setPreferences`). Speed limits are bytes/s on the wire (the session stores KiB,
 * so values are multiples of 1024); seeding times are minutes, -1 meaning no limit.
 */
val SETTINGS_KEYS = setOf(
    "dl_limit", "up_limit", "alt_dl_limit", "alt_up_limit",
    "scheduler_enabled", "schedule_from_hour", "schedule_from_min", "schedule_to_hour", "schedule_to_min", "scheduler_days",
    "queueing_enabled", "max_active_downloads", "max_active_uploads", "max_active_torrents",
    "max_ratio_enabled", "max_ratio", "max_seeding_time_enabled", "max_seeding_time",
    "max_inactive_seeding_time_enabled", "max_inactive_seeding_time", "share_limits_mode", "max_ratio_act",
    "dht", "pex", "lsd", "encryption", "anonymous_mode")

/**
 * Keys the engine reads together. Scheduler times apply only when hour and minute are both present;
 * `*_enabled:false` clears a share limit before its value key is considered.
 */
private val GROUPS: List<List<String>> = listOf(
    listOf("schedule_from_hour", "schedule_from_min"), listOf("schedule_to_hour", "schedule_to_min"),
    listOf("max_ratio_enabled", "max_ratio"), listOf("max_seeding_time_enabled", "max_seeding_time"),
    listOf("max_inactive_seeding_time_enabled", "max_inactive_seeding_time"))

/** `Scheduler::Days` in `src/base/preferences.h`: EveryDay=0, Weekday, Weekend, Monday=3 … Sunday=9. */
val SCHEDULER_DAYS = 0..9
/** `SessionImpl::setEncryption`: 0 allow (ON), 1 require (FORCED), 2 disable (OFF). */
val ENCRYPTION_MODES = 0..2
/** `max_ratio_act` write switch: 0 Stop, 1 Remove, 2 EnableSuperSeeding, 3 RemoveWithContent. */
val SHARE_ACTIONS = 0..3
/** `Utils::String::fromEnum(ShareLimitsMode)` for the global limits; the session never stores Default. */
val SHARE_MODES = listOf("MatchAny", "MatchAll")

/** Largest KiB/s value whose bytes/s form fits the engine's `int`. */
const val MAX_LIMIT_KIB = Int.MAX_VALUE / 1024

enum class SettingField { DL_LIMIT, UP_LIMIT, ALT_DL_LIMIT, ALT_UP_LIMIT, SCHEDULE_FROM, SCHEDULE_TO,
    MAX_DOWNLOADS, MAX_UPLOADS, MAX_TORRENTS, MAX_RATIO, MAX_SEEDING, MAX_INACTIVE }

/** An optional limit: when [enabled] is false the [value] text is kept only as the next default. */
data class Limit(val enabled: Boolean, val value: String)
data class ClockTime(val hour: String, val minute: String)

/**
 * Editable view of the native preference subset. A null field means the engine did not report a
 * usable value; its control is hidden and its keys are never sent.
 */
data class SettingsForm(
    val dlLimit: String? = null, val upLimit: String? = null, val altDlLimit: String? = null, val altUpLimit: String? = null,
    val schedulerEnabled: Boolean? = null, val scheduleFrom: ClockTime? = null, val scheduleTo: ClockTime? = null,
    val schedulerDays: Int? = null,
    val queueingEnabled: Boolean? = null, val maxDownloads: String? = null, val maxUploads: String? = null,
    val maxTorrents: String? = null,
    val ratio: Limit? = null, val seedingTime: Limit? = null, val inactiveTime: Limit? = null,
    val shareMode: String? = null, val shareAction: Int? = null,
    val dht: Boolean? = null, val pex: Boolean? = null, val lsd: Boolean? = null,
    val encryption: Int? = null, val anonymous: Boolean? = null,
) {
    companion object {
        fun from(prefs: JsonObject): SettingsForm {
            fun p(key: String) = prefs[key] as? JsonPrimitive
            fun bool(key: String) = p(key)?.takeIf { !it.isString }?.booleanOrNull
            fun int(key: String) = p(key)?.takeIf { !it.isString }?.intOrNull
            fun kib(key: String) = int(key)?.let { (maxOf(it, 0) / 1024).toString() }
            fun time(hour: String, min: String) = int(hour)?.let { h -> int(min)?.let { m -> ClockTime(pad(h), pad(m)) } }
            fun limit(enabled: String, key: String, fallback: String) = bool(enabled)?.let { on ->
                p(key)?.takeIf { !it.isString }?.doubleOrNull?.let { Limit(on, if (on) number(it) else fallback) }
            }
            return SettingsForm(
                dlLimit = kib("dl_limit"), upLimit = kib("up_limit"), altDlLimit = kib("alt_dl_limit"), altUpLimit = kib("alt_up_limit"),
                schedulerEnabled = bool("scheduler_enabled"),
                scheduleFrom = time("schedule_from_hour", "schedule_from_min"), scheduleTo = time("schedule_to_hour", "schedule_to_min"),
                schedulerDays = int("scheduler_days")?.takeIf { it in SCHEDULER_DAYS },
                queueingEnabled = bool("queueing_enabled"), maxDownloads = int("max_active_downloads")?.toString(),
                maxUploads = int("max_active_uploads")?.toString(), maxTorrents = int("max_active_torrents")?.toString(),
                // Disabled limits start from the WebUI defaults (ratio 1, 1440 minutes).
                ratio = limit("max_ratio_enabled", "max_ratio", "1"),
                seedingTime = limit("max_seeding_time_enabled", "max_seeding_time", "1440"),
                inactiveTime = limit("max_inactive_seeding_time_enabled", "max_inactive_seeding_time", "1440"),
                shareMode = p("share_limits_mode")?.takeIf { it.isString }?.content?.takeIf { it in SHARE_MODES },
                shareAction = int("max_ratio_act")?.takeIf { it in SHARE_ACTIONS },
                dht = bool("dht"), pex = bool("pex"), lsd = bool("lsd"),
                encryption = int("encryption")?.takeIf { it in ENCRYPTION_MODES }, anonymous = bool("anonymous_mode"))
        }
        private fun pad(value: Int) = value.toString().padStart(2, '0')
        private fun number(value: Double) =
            if (value == Math.floor(value) && kotlin.math.abs(value) < 1e15) value.toLong().toString() else value.toString()
    }
}

/** Wire values for the encoded controls, plus the encoded fields whose text is not valid. */
data class EncodedSettings(val values: Map<String, JsonPrimitive>, val invalid: Set<SettingField>)

/**
 * Encodes the controls that differ from [original] (the form as read from the engine), or every
 * present control when [original] is null. Untouched controls are never re-encoded, so a lossy
 * read (e.g. 1536 B/s shown as 1 KiB) or an unusable engine value cannot produce a change or block
 * a save. A multi-key control (schedule time, share limit) is encoded as a whole.
 */
fun SettingsForm.encode(original: SettingsForm? = null): EncodedSettings {
    val values = mutableMapOf<String, JsonPrimitive>()
    val invalid = mutableSetOf<SettingField>()
    fun <T> edited(select: SettingsForm.() -> T) = original == null || original.select() != select()
    fun int(text: String, range: IntRange) = text.trim().toIntOrNull()?.takeIf { it in range }
    fun speed(key: String, select: SettingsForm.() -> String?, field: SettingField) {
        val text = select() ?: return
        if (!edited(select)) return
        int(text, 0..MAX_LIMIT_KIB)?.let { values[key] = JsonPrimitive(it * 1024) } ?: invalid.add(field)
    }
    fun count(key: String, select: SettingsForm.() -> String?, field: SettingField) {
        val text = select() ?: return
        if (!edited(select)) return
        // -1 is "no limit" for the queue maxima (SessionImpl clamps lower values to -1).
        int(text, -1..Int.MAX_VALUE)?.let { values[key] = JsonPrimitive(it) } ?: invalid.add(field)
    }
    fun clock(prefix: String, select: SettingsForm.() -> ClockTime?, field: SettingField) {
        val time = select() ?: return
        if (!edited(select)) return
        val h = int(time.hour, 0..23); val m = int(time.minute, 0..59)
        if (h == null || m == null) invalid.add(field)
        else { values["${prefix}_hour"] = JsonPrimitive(h); values["${prefix}_min"] = JsonPrimitive(m) }
    }
    fun bool(key: String, select: SettingsForm.() -> Boolean?) {
        select()?.takeIf { edited(select) }?.let { values[key] = JsonPrimitive(it) }
    }
    fun int(key: String, select: SettingsForm.() -> Int?) {
        select()?.takeIf { edited(select) }?.let { values[key] = JsonPrimitive(it) }
    }
    fun limit(enabledKey: String, key: String, select: SettingsForm.() -> Limit?, field: SettingField, parse: (String) -> Number?) {
        val limit = select() ?: return
        if (!edited(select)) return
        values[enabledKey] = JsonPrimitive(limit.enabled)
        if (!limit.enabled) { values[key] = JsonPrimitive(-1); return }
        parse(limit.value.trim())?.let { values[key] = JsonPrimitive(it) } ?: invalid.add(field)
    }
    speed("dl_limit", { dlLimit }, SettingField.DL_LIMIT); speed("up_limit", { upLimit }, SettingField.UP_LIMIT)
    speed("alt_dl_limit", { altDlLimit }, SettingField.ALT_DL_LIMIT); speed("alt_up_limit", { altUpLimit }, SettingField.ALT_UP_LIMIT)
    bool("scheduler_enabled") { schedulerEnabled }
    clock("schedule_from", { scheduleFrom }, SettingField.SCHEDULE_FROM); clock("schedule_to", { scheduleTo }, SettingField.SCHEDULE_TO)
    int("scheduler_days") { schedulerDays }
    bool("queueing_enabled") { queueingEnabled }
    count("max_active_downloads", { maxDownloads }, SettingField.MAX_DOWNLOADS)
    count("max_active_uploads", { maxUploads }, SettingField.MAX_UPLOADS)
    count("max_active_torrents", { maxTorrents }, SettingField.MAX_TORRENTS)
    limit("max_ratio_enabled", "max_ratio", { ratio }, SettingField.MAX_RATIO) { text ->
        text.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 } }
    limit("max_seeding_time_enabled", "max_seeding_time", { seedingTime }, SettingField.MAX_SEEDING) { text -> int(text, 0..Int.MAX_VALUE) }
    limit("max_inactive_seeding_time_enabled", "max_inactive_seeding_time", { inactiveTime }, SettingField.MAX_INACTIVE) { text ->
        int(text, 0..Int.MAX_VALUE) }
    shareMode?.takeIf { edited { shareMode } }?.let { values["share_limits_mode"] = JsonPrimitive(it) }
    int("max_ratio_act") { shareAction }
    bool("dht") { dht }; bool("pex") { pex }; bool("lsd") { lsd }
    int("encryption") { encryption }
    bool("anonymous_mode") { anonymous }
    return EncodedSettings(values, invalid)
}

/** The `app/setPreferences` keys derived from user edits of [form], and the edited fields that are not valid. */
data class SettingsEdits(val changes: JsonObject, val invalid: Set<SettingField>)

fun settingsEdits(base: JsonObject, form: SettingsForm): SettingsEdits {
    val encoded = form.encode(SettingsForm.from(base))
    return SettingsEdits(settingsChanges(base, encoded.values), encoded.invalid)
}

/** Keys whose encoded value differs from [base]; grouped keys are sent together when either changes. */
fun settingsChanges(base: JsonObject, values: Map<String, JsonPrimitive>): JsonObject {
    val changed = values.filter { (key, value) -> !same(base[key] as? JsonPrimitive, value) }.keys.toMutableSet()
    GROUPS.forEach { group -> if (group.any { it in changed }) changed += group.filter { it in values } }
    return JsonObject(values.filterKeys { it in changed }.toSortedMap())
}

private fun same(old: JsonPrimitive?, new: JsonPrimitive): Boolean = when {
    old == null -> false
    new.isString || old.isString -> old.isString && new.isString && old.content == new.content
    new.booleanOrNull != null -> old.booleanOrNull == new.booleanOrNull
    else -> old.doubleOrNull != null && old.doubleOrNull == new.doubleOrNull
}
