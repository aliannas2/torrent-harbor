// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsPropertiesAndroid
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.lifecycle.SavedStateHandle
import java.io.File
import java.lang.reflect.Proxy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import org.qbittorrent.android.api.endpoints.AddOptions
import org.qbittorrent.android.api.model.MainData
import org.qbittorrent.android.data.AddTorrentRepository
import org.qbittorrent.android.data.DetailsRepository
import org.qbittorrent.android.data.EngineLogRepository
import org.qbittorrent.android.data.MainDataSource
import org.qbittorrent.android.data.SettingsRepository
import org.qbittorrent.android.data.SyncRepository
import org.qbittorrent.android.data.TorrentRepository
import org.qbittorrent.android.data.TorrentStaging
import org.qbittorrent.android.data.TransferBackend
import org.qbittorrent.android.engine.EngineState
import org.qbittorrent.android.engine.FailureReason
import org.qbittorrent.android.engine.NetworkBlock
import org.qbittorrent.android.engine.NetworkPolicyState
import org.qbittorrent.android.ui.add.AddTorrentViewModel
import org.qbittorrent.android.ui.battery.BatteryViewModel
import org.qbittorrent.android.ui.navigation.QbtNavHost
import org.qbittorrent.android.ui.theme.HarborTheme
import org.junit.Assert.assertTrue

/** Synthetic fixture rows shipped with the fakeEngine flavor; the unit-test working directory is the module. */
private val fixtureSnapshot: MainData by lazy {
    val json = Json { ignoreUnknownKeys = true }
    val root = json.parseToJsonElement(File("src/fakeEngine/assets/fixtures/transfer-list.json").readText()) as JsonObject
    json.decodeFromJsonElement(MainData.serializer(), root.getValue("responses").jsonArray.first())
}

private class Once(private val first: MainData?) : MainDataSource {
    private var sent = false
    override suspend fun maindata(rid: Int): MainData =
        if (!sent && first != null) first.also { sent = true } else MainData(rid = rid)
}

/** Screens under test never reach these repositories; a call fails the test loudly. */
internal inline fun <reified T> unused(): T = Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
    error("unexpected ${T::class.java.simpleName}.${method.name}")
} as T

/** Binding loads (empty) categories and tags; preview and submission are never reached in shell tests. */
private object NoPreviewAdd : AddTorrentRepository {
    override suspend fun parseFile(bytes: ByteArray) = error("unexpected parseFile")
    override suspend fun fetchMetadata(source: String) = error("unexpected fetchMetadata")
    override suspend fun addFile(bytes: ByteArray, options: AddOptions) = error("unexpected addFile")
    override suspend fun addUrl(source: String, options: AddOptions) = error("unexpected addUrl")
    override suspend fun categories() = emptyList<String>()
    override suspend fun tags() = emptyList<String>()
    override suspend fun freeSpace(path: String) = error("unexpected freeSpace")
}

internal class RecordingTorrents : TorrentRepository {
    val calls = mutableListOf<String>()
    override suspend fun start(hashes: List<String>) { calls += "start" }
    override suspend fun stop(hashes: List<String>) { calls += "stop" }
    override suspend fun recheck(hashes: List<String>) { calls += "recheck" }
    override suspend fun delete(hashes: List<String>, deleteFiles: Boolean) { calls += "delete" }
    override suspend fun setCategory(hashes: List<String>, category: String) { calls += "category" }
    override suspend fun setTags(hashes: List<String>, tags: List<String>) { calls += "tags" }
    override suspend fun setForceStart(hashes: List<String>, enabled: Boolean) { calls += "force" }
    override suspend fun toggleSequential(hashes: List<String>) { calls += "sequential" }
    override suspend fun startAll() { calls += "startAll" }
    override suspend fun stopAll() { calls += "stopAll" }
    override suspend fun toggleAltSpeedLimits() { calls += "altSpeed" }
}

/** Empty preferences: the Settings tab renders without an engine round trip. */
internal class EmptySettings(override val fixture: Boolean) : SettingsRepository {
    override suspend fun read() = JsonObject(emptyMap())
    override suspend fun write(changes: JsonObject) = Unit
}

internal fun backend(fixture: Boolean, torrents: TorrentRepository = RecordingTorrents(), rows: Boolean = fixture,
                     settings: SettingsRepository = EmptySettings(fixture)) =
    TransferBackend(SyncRepository(Once(if (rows) fixtureSnapshot else null), fixture = fixture), torrents,
        unused<DetailsRepository>(), settings, unused<EngineLogRepository>(), fixture)

internal val notPackaged = EngineState.Failed(FailureReason.ENGINE_NOT_PACKAGED)

internal fun running(policy: NetworkPolicyState = NetworkPolicyState.ALLOWED, blocks: Set<NetworkBlock> = emptySet()) =
    EngineState.Running("5.3.0", "2.16.2", 50_123, startedAtMillis = 1, networkPolicy = policy, networkBlocks = blocks,
        downloadPath = "/storage/emulated/0/Android/data/org.example.fixture/files/downloads")

/** The real app shell with the brand palette; wallpaper colour is never used in goldens. */
@Composable
internal fun Shell(state: EngineState, dark: Boolean = false, fixture: TransferBackend? = null,
                   live: TransferBackend? = null, add: AddTorrentViewModel? = null, selfCheck: (suspend () -> Boolean)? = null,
                   battery: BatteryViewModel? = null) {
    HarborTheme(darkTheme = dark, dynamicColor = false) {
        // Search is never opened here; a non-null source only enables the Search entry points.
        QbtNavHost(state, fixture = fixture, live = { checkNotNull(live) }, add = add, liveAdd = { NoPreviewAdd },
            selfCheck = selfCheck, battery = battery,
            liveSearch = { error("search is not opened in shell tests") })
    }
}

/** Add destination model; its input staging lives in a per-test temporary directory. */
internal fun addModel(dir: File) = AddTorrentViewModel(SavedStateHandle(), TorrentStaging(dir),
    { error("no content is staged in shell tests") }, emptyList())

/**
 * Menus, sheets and dialogs are their own windows and do not inherit MainActivity's testTagsAsResourceId:
 * without popupResourceIds() on their content, UI Automator sees no tags there.
 */
internal fun SemanticsNodeInteraction.assertIsResourceIdInItsWindow(tag: String) {
    var node: SemanticsNode? = fetchSemanticsNode()
    var flagged = false
    while (node != null && !flagged) {
        flagged = node.config.getOrElseNullable(SemanticsPropertiesAndroid.TestTagsAsResourceId) { null } == true
        node = node.parent
    }
    assertTrue("$tag must sit under testTagsAsResourceId inside its window", flagged)
}
