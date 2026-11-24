// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import java.net.InetAddress
import java.net.URLDecoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.*
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.api.endpoints.AppApi
import org.qbittorrent.android.data.*
import org.qbittorrent.android.ui.settings.SettingsBinding
import org.qbittorrent.android.ui.settings.SettingsViewModel
import org.qbittorrent.android.ui.settings.settingsBinding

private fun prefs(name: String) = Json.parseToJsonElement(fixture(name)).jsonObject
private fun captured(name: String): JsonObject {
    val text = checkNotNull(object {}.javaClass.getResource("/api/captured/$name.json")).readText()
    return Json.parseToJsonElement(text).jsonObject.getValue("response").jsonObject
}

/**
 * Engine-like preferences store. Reads return the [SETTINGS_KEYS] subset, as [ApiSettingsRepository]
 * does; writes merge into the full store, so keys the app never sends keep their values. Holds
 * ignore cancellation to model a response that arrives after the caller moved on.
 */
private class FixtureSettings(var store: JsonObject) : SettingsRepository {
    override val fixture = false
    var reads = 0
    val writes = mutableListOf<JsonObject>()
    var failRead: ApiError? = null
    var failWrite: ApiError? = null
    var holdRead: CompletableDeferred<Unit>? = null
    var holdWrite: CompletableDeferred<Unit>? = null

    override suspend fun read(): JsonObject {
        reads++
        val failure = failRead
        val snapshot = JsonObject(store.filterKeys { it in SETTINGS_KEYS })
        holdRead?.also { holdRead = null }?.let { withContext(NonCancellable) { it.await() } }
        failure?.let { throw it }
        return snapshot
    }
    override suspend fun write(changes: JsonObject) {
        holdWrite?.also { holdWrite = null }?.let { withContext(NonCancellable) { it.await() } }
        failWrite?.let { throw it }
        writes += changes
        store = JsonObject(store + changes)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.opened(repo: SettingsRepository, session: String = "8080-1"): SettingsViewModel =
        SettingsViewModel().also { it.bind(session, repo); advanceUntilIdle() }

    @Test fun readsOnOpenAndMapsVerifiedUnitsAndEnums() = runTest(dispatcher) {
        val repo = FixtureSettings(prefs("preferences-settings"))
        val vm = opened(repo)
        val form = checkNotNull(vm.state.value.form)
        assertEquals(1, repo.reads)
        // Bytes/s on the wire, KiB/s in the form.
        assertEquals(listOf("500", "0", "10", "20"), listOf(form.dlLimit, form.upLimit, form.altDlLimit, form.altUpLimit))
        assertEquals(ClockTime("07", "05"), form.scheduleFrom)
        assertEquals(ClockTime("23", "30"), form.scheduleTo)
        assertEquals(1, form.schedulerDays) // Scheduler::Days::Weekday
        assertEquals("-1", form.maxUploads)
        assertEquals(Limit(true, "1.5"), form.ratio)
        assertEquals(Limit(true, "1440"), form.seedingTime)
        assertEquals(Limit(false, "1440"), form.inactiveTime)
        assertEquals("MatchAll", form.shareMode)
        assertEquals(3, form.shareAction) // RemoveWithContent
        assertEquals(1, form.encryption) // Require
        assertEquals(listOf(true, false, false, true), listOf(form.dht, form.pex, form.lsd, form.anonymous))
        assertTrue(vm.state.value.changes.isEmpty())
        assertFalse(vm.state.value.canSave)
    }

    @Test fun capturedEnginePreferencesLoadWithoutChanges() = runTest(dispatcher) {
        val vm = opened(FixtureSettings(captured("preferences")))
        val form = checkNotNull(vm.state.value.form)
        assertEquals(listOf(false, false, false), listOf(form.dht, form.pex, form.lsd))
        assertEquals("10", form.altDlLimit)
        assertTrue(vm.state.value.changes.isEmpty())
    }

    @Test fun savesOnlyChangedKeysThenReReads() = runTest(dispatcher) {
        val repo = FixtureSettings(prefs("preferences-settings"))
        val vm = opened(repo)
        vm.edit { it.copy(dlLimit = "1000", pex = true, encryption = 2, shareAction = 2) }
        assertTrue(vm.state.value.canSave)
        vm.save()
        assertTrue(vm.state.value.saving)
        advanceUntilIdle()
        assertEquals(listOf(buildJsonObject {
            put("dl_limit", 1024000); put("encryption", 2); put("max_ratio_act", 2); put("pex", true)
        }), repo.writes)
        assertEquals(2, repo.reads)
        val state = vm.state.value
        assertTrue(state.saved); assertFalse(state.saving)
        assertEquals("1000", state.form!!.dlLimit)
        assertTrue(state.changes.isEmpty())
        // Keys outside the native subset stay in the engine untouched and never enter app state.
        assertEquals(JsonPrimitive("kept-by-engine"), repo.store["future_engine_setting"])
        assertFalse(state.toString().contains("synthetic-placeholder-not-a-key"))
        assertFalse(state.toString().contains("future_engine_setting"))
    }

    @Test fun pairedKeysAreSentTogetherAndDisabledLimitsClear() = runTest(dispatcher) {
        val repo = FixtureSettings(prefs("preferences-settings"))
        val vm = opened(repo)
        vm.edit { it.copy(scheduleFrom = ClockTime("07", "45"), ratio = Limit(false, "1.5"),
            inactiveTime = Limit(true, "90")) }
        vm.save(); advanceUntilIdle()
        assertEquals(buildJsonObject {
            put("max_inactive_seeding_time", 90); put("max_inactive_seeding_time_enabled", true)
            put("max_ratio", -1); put("max_ratio_enabled", false)
            // setPreferences applies a scheduler time only when hour and minute are both present.
            put("schedule_from_hour", 7); put("schedule_from_min", 45)
        }, repo.writes.single())
    }

    @Test fun missingOrUnknownValuesHideControlsAndAreNeverSent() = runTest(dispatcher) {
        // The source-derived fixture predates share_limits_mode; encryption 7 is outside SessionImpl's 0..2.
        val repo = FixtureSettings(JsonObject(prefs("preferences") + ("encryption" to JsonPrimitive(7)) - "schedule_to_min"))
        val vm = opened(repo)
        val form = checkNotNull(vm.state.value.form)
        assertNull(form.shareMode); assertNull(form.encryption); assertNull(form.scheduleTo)
        assertTrue(vm.state.value.changes.isEmpty())
        vm.edit { it.copy(dht = false) }
        vm.save(); advanceUntilIdle()
        assertEquals(buildJsonObject { put("dht", false) }, repo.writes.single())
        assertEquals(JsonPrimitive(7), repo.store["encryption"])
    }

    @Test fun invalidValuesBlockSaving() = runTest(dispatcher) {
        val repo = FixtureSettings(prefs("preferences-settings"))
        val vm = opened(repo)
        vm.edit { it.copy(dlLimit = "-5", scheduleTo = ClockTime("24", "00"), maxDownloads = "-2",
            ratio = Limit(true, "abc"), upLimit = (MAX_LIMIT_KIB + 1).toString()) }
        assertEquals(setOf(SettingField.DL_LIMIT, SettingField.UP_LIMIT, SettingField.SCHEDULE_TO,
            SettingField.MAX_DOWNLOADS, SettingField.MAX_RATIO), vm.state.value.invalid)
        assertFalse(vm.state.value.canSave)
        vm.save(); advanceUntilIdle()
        assertTrue(repo.writes.isEmpty())
        vm.discard()
        assertTrue(vm.state.value.invalid.isEmpty())
        assertEquals("500", vm.state.value.form!!.dlLimit)
    }

    @Test fun loadErrorIsShownAndRetried() = runTest(dispatcher) {
        val repo = FixtureSettings(prefs("preferences-settings")).apply { failRead = ApiError.Forbidden }
        val vm = opened(repo)
        assertEquals(ApiError.Forbidden, vm.state.value.loadError)
        assertNull(vm.state.value.form)
        repo.failRead = null
        vm.reload(); advanceUntilIdle()
        assertNull(vm.state.value.loadError)
        assertNotNull(vm.state.value.form)
    }

    @Test fun writeErrorKeepsEditsAndDoesNotReRead() = runTest(dispatcher) {
        val repo = FixtureSettings(prefs("preferences-settings")).apply { failWrite = ApiError.BadRequest }
        val vm = opened(repo)
        vm.edit { it.copy(lsd = true) }
        vm.save(); advanceUntilIdle()
        assertEquals(ApiError.BadRequest, vm.state.value.saveError)
        assertEquals(true, vm.state.value.form!!.lsd)
        assertEquals(1, repo.reads)
        repo.failWrite = null
        vm.save(); advanceUntilIdle()
        assertEquals(buildJsonObject { put("lsd", true) }, repo.writes.single())
        assertNull(vm.state.value.saveError)
    }

    @Test fun reReadFailureAfterWriteBlocksFurtherSavesUntilReloaded() = runTest(dispatcher) {
        val repo = FixtureSettings(prefs("preferences-settings"))
        val vm = opened(repo)
        vm.edit { it.copy(anonymous = false) }
        repo.failRead = ApiError.EngineDown
        vm.save(); advanceUntilIdle()
        assertTrue(vm.state.value.saved)
        assertEquals(ApiError.EngineDown, vm.state.value.loadError)
        assertFalse(vm.state.value.canSave)
        repo.failRead = null
        vm.reload(); advanceUntilIdle()
        assertEquals(false, vm.state.value.form!!.anonymous)
        assertTrue(vm.state.value.changes.isEmpty())
    }

    @Test fun readFromAnEarlierSessionIsDiscarded() = runTest(dispatcher) {
        val old = FixtureSettings(prefs("preferences-settings"))
        val gate = CompletableDeferred<Unit>().also { old.holdRead = it }
        val vm = SettingsViewModel()
        vm.bind("8080-1", old); runCurrent()
        assertTrue(vm.state.value.loading)
        // Engine restarted on the same port: a new session even with the same client.
        val fresh = FixtureSettings(captured("preferences"))
        vm.bind("8080-2", fresh); advanceUntilIdle()
        gate.complete(Unit); advanceUntilIdle()
        assertEquals(false, vm.state.value.form!!.dht)
        assertEquals(1, fresh.reads)
    }

    @Test fun writeCompletingAfterSessionChangeDoesNotReReadOrReport() = runTest(dispatcher) {
        val old = FixtureSettings(prefs("preferences-settings"))
        val vm = opened(old)
        vm.edit { it.copy(dht = false) }
        val gate = CompletableDeferred<Unit>().also { old.holdWrite = it }
        old.failWrite = ApiError.Io
        vm.save(); runCurrent()
        val fresh = FixtureSettings(prefs("preferences-settings"))
        vm.bind("8080-2", fresh); advanceUntilIdle()
        gate.complete(Unit); advanceUntilIdle()
        val state = vm.state.value
        assertNull(state.saveError); assertFalse(state.saving); assertFalse(state.saved)
        assertEquals(true, state.form!!.dht)
        assertEquals(1, old.reads)
    }

    @Test fun sameSessionDoesNotReloadAndSameRepositoryOnRestartDoes() = runTest(dispatcher) {
        val repo = FixtureSettings(prefs("preferences-settings"))
        val vm = opened(repo)
        vm.bind("8080-1", repo); advanceUntilIdle()
        assertEquals(1, repo.reads)
        vm.bind("8080-2", repo); advanceUntilIdle()
        assertEquals(2, repo.reads)
        vm.bind(null, null)
        assertFalse(vm.state.value.bound); assertNull(vm.state.value.form)
    }

    // Synthetic: 1536 B/s is reachable through the API but not a whole KiB, so the form shows "1".
    private fun lossy() = FixtureSettings(JsonObject(prefs("preferences-settings") + ("dl_limit" to JsonPrimitive(1536))))

    @Test fun lossyIncomingLimitIsNotAChangeOnOpenOrDiscard() = runTest(dispatcher) {
        val vm = opened(lossy())
        assertEquals("1", vm.state.value.form!!.dlLimit)
        assertTrue(vm.state.value.changes.isEmpty()); assertFalse(vm.state.value.canSave)
        vm.edit { it.copy(dlLimit = "2") }
        assertTrue(vm.state.value.canSave)
        vm.discard()
        assertTrue(vm.state.value.changes.isEmpty()); assertFalse(vm.state.value.canSave)
        vm.edit { it.copy(dlLimit = "2") }; vm.edit { it.copy(dlLimit = "1") }
        assertFalse(vm.state.value.canSave)
    }

    @Test fun recordsSavedKeyNamesAndFailuresButNoValues() = runTest(dispatcher) {
        val events = mutableListOf<Triple<AppEventCategory, LogSeverity, String>>()
        val repo = lossy().apply { failWrite = ApiError.Forbidden }
        val vm = SettingsViewModel { c, s, m -> events += Triple(c, s, m) }.also { it.bind("8080-1", repo); advanceUntilIdle() }
        vm.edit { it.copy(dht = false, upLimit = "7") }
        vm.save(); advanceUntilIdle()
        repo.failWrite = null
        vm.save(); advanceUntilIdle()
        assertEquals(listOf(
            Triple(AppEventCategory.SETTINGS, LogSeverity.WARNING, "Settings save failed: Engine access denied; reconnect required"),
            Triple(AppEventCategory.SETTINGS, LogSeverity.INFO, "Settings saved: dht, up_limit")), events)
    }

    @Test fun changingOnlyDhtPostsOnlyDht() = runTest(dispatcher) {
        val repo = lossy()
        val vm = opened(repo)
        vm.edit { it.copy(dht = false) }
        assertEquals(buildJsonObject { put("dht", false) }, vm.state.value.changes)
        vm.save(); advanceUntilIdle()
        assertEquals(buildJsonObject { put("dht", false) }, repo.writes.single())
        assertEquals(JsonPrimitive(1536), repo.store["dl_limit"])
    }

    @Test fun editingOneMemberOfAGroupSendsTheWholeGroup() = runTest(dispatcher) {
        val repo = lossy()
        val vm = opened(repo)
        vm.edit { it.copy(scheduleTo = it.scheduleTo!!.copy(hour = "22"), ratio = it.ratio!!.copy(value = "3"),
            inactiveTime = it.inactiveTime!!.copy(enabled = true)) }
        vm.save(); advanceUntilIdle()
        assertEquals(buildJsonObject {
            put("max_inactive_seeding_time", 1440); put("max_inactive_seeding_time_enabled", true)
            put("max_ratio", 3.0); put("max_ratio_enabled", true)
            put("schedule_to_hour", 22); put("schedule_to_min", 30)
        }, repo.writes.single())
    }

    @Test fun unsupportedIncomingValuesDoNotBlockUnrelatedEdits() = runTest(dispatcher) {
        // Synthetic values outside the ranges the controls accept; the engine keeps them unless edited.
        val odd = mapOf("max_active_downloads" to JsonPrimitive(-5), "schedule_from_hour" to JsonPrimitive(25),
            "scheduler_days" to JsonPrimitive(12), "max_ratio" to JsonPrimitive("abc"), "up_limit" to JsonPrimitive(-2048))
        val repo = FixtureSettings(JsonObject(prefs("preferences-settings") + odd))
        val vm = opened(repo)
        assertTrue(vm.state.value.invalid.isEmpty()); assertFalse(vm.state.value.canSave)
        vm.edit { it.copy(dht = false) }
        assertTrue(vm.state.value.invalid.isEmpty()); assertTrue(vm.state.value.canSave)
        vm.save(); advanceUntilIdle()
        assertEquals(buildJsonObject { put("dht", false) }, repo.writes.single())
        odd.forEach { (key, value) -> assertEquals(value, repo.store[key]) }
        // Editing the unsupported control itself is still validated.
        vm.edit { it.copy(maxDownloads = "-4") }
        assertEquals(setOf(SettingField.MAX_DOWNLOADS), vm.state.value.invalid)
    }

    @Test fun stopDiscardsAnInFlightWriteAndTheNextSessionReadsFresh() = runTest(dispatcher) {
        val old = FixtureSettings(prefs("preferences-settings"))
        val vm = opened(old)
        vm.edit { it.copy(dht = false) }
        val gate = CompletableDeferred<Unit>().also { old.holdWrite = it }
        vm.save(); runCurrent()
        assertTrue(vm.state.value.saving)
        vm.bind(null, null); runCurrent()
        assertFalse(vm.state.value.bound); assertFalse(vm.state.value.saving)
        // The late write lands on the old engine but must not trigger a re-read through the old session.
        gate.complete(Unit); advanceUntilIdle()
        assertEquals(1, old.reads); assertNull(vm.state.value.form)
        val fresh = FixtureSettings(captured("preferences"))
        vm.bind("8080-3", fresh); advanceUntilIdle()
        assertEquals(1, fresh.reads); assertEquals(1, old.reads)
        assertEquals(false, vm.state.value.form!!.dht); assertFalse(vm.state.value.saved)
    }

    @Test fun liveVisitBindsOnlyARunningSessionAndNeverTheFixture() {
        val live = FixtureSettings(JsonObject(emptyMap())); val fake = FixtureSettings(JsonObject(emptyMap()))
        assertEquals(SettingsBinding("8080-1", live), settingsBinding(true, "8080-1", live, fake))
        assertNull(settingsBinding(true, null, null, fake))
        assertEquals(SettingsBinding("fixture", fake), settingsBinding(false, null, null, fake))
    }

    @Test fun apiRepositoryDropsSecretsAndPostsOnlyTheJsonField() = runTest(dispatcher) {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            server.enqueue(MockResponse().setBody(fixture("preferences-settings")))
            server.enqueue(MockResponse())
            val repo = ApiSettingsRepository(AppApi(QbtApiClient(server.port) { "synthetic-test-token" }))
            val read = withContext(Dispatchers.IO) { repo.read() }
            assertEquals(SETTINGS_KEYS, read.keys)
            withContext(Dispatchers.IO) { repo.write(buildJsonObject { put("share_limits_mode", "MatchAny"); put("dl_limit", 0) }) }
            assertEquals("/api/v2/app/preferences", server.takeRequest(2, TimeUnit.SECONDS)!!.requestUrl!!.encodedPath)
            val post = server.takeRequest(2, TimeUnit.SECONDS)!!
            assertEquals("/api/v2/app/setPreferences", post.requestUrl!!.encodedPath)
            val body = post.body.readUtf8()
            assertTrue(body.startsWith("json="))
            assertEquals(buildJsonObject { put("share_limits_mode", "MatchAny"); put("dl_limit", 0) },
                Json.parseToJsonElement(URLDecoder.decode(body.removePrefix("json="), "UTF-8")))
        } finally { server.shutdown() }
    }

    @Test fun everyNativeKeyIsWritable() {
        assertTrue(AppApi.WRITABLE_PREFERENCES.containsAll(SETTINGS_KEYS))
    }
}
