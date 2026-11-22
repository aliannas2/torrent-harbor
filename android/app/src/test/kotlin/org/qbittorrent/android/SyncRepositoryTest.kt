// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.api.model.MainData
import org.qbittorrent.android.data.MainDataSource
import org.qbittorrent.android.data.SyncRepository

internal fun mainData(json: String): MainData = QbtApiClient(8080) { null }.decode(json.toByteArray())

/** Replays responses in order and records every requested rid. */
internal class ScriptedSource(vararg responses: Any) : MainDataSource {
    private val queue = ArrayDeque(responses.toList())
    val requestedRids = mutableListOf<Int>()
    override suspend fun maindata(rid: Int): MainData {
        requestedRids += rid
        return when (val next = queue.removeFirstOrNull() ?: MainData(rid = rid)) {
            is ApiError -> throw next
            is String -> mainData(next)
            else -> next as MainData
        }
    }
}

internal fun row(name: String, state: String = "downloading", progress: Double = 0.5, dlspeed: Long = 0,
                 addedOn: Long = 1, category: String = "", tags: String = "", forceStart: Boolean = false) = """
    {"name":"$name","size":1024,"progress":$progress,"state":"$state","dlspeed":$dlspeed,"upspeed":0,"eta":8640000,
     "num_seeds":0,"num_leechs":0,"num_complete":0,"num_incomplete":0,"category":"$category","tags":"$tags",
     "added_on":$addedOn,"completion_on":-1,"save_path":"/fixture","magnet_uri":"magnet:?xt=urn:btih:$name",
     "has_metadata":true,"private":false,"ratio":0,"seq_dl":false,"f_l_piece_prio":false,"force_start":$forceStart}"""

class SyncRepositoryTest {
    private val a = "a".repeat(40)
    private val b = "b".repeat(40)

    @Test fun fullSnapshotThenPartialUpdateThenRemoval() = runTest {
        val source = ScriptedSource(
            """{"rid":1,"full_update":true,"torrents":{"$a":${row("Alpha", progress = 0.25, category = "Linux")},
                "$b":${row("Bravo", state = "uploading", progress = 1.0)}},
                "categories":{"Linux":{"name":"Linux","savePath":"/x"}},"tags":["one","two"],
                "server_state":{"dl_info_speed":10,"up_info_speed":20,"use_alt_speed_limits":false,"connection_status":"connected"}}""",
            """{"rid":2,"torrents":{"$a":{"progress":0.75,"dlspeed":4096}},"server_state":{"dl_info_speed":30}}""",
            """{"rid":3,"torrents_removed":["$b"],"tags_removed":["two"],"categories_removed":["Linux"]}""")
        val repository = SyncRepository(source)

        assertTrue(repository.refresh())
        val full = repository.snapshot.value
        assertEquals(setOf(a, b), full.torrents.keys)
        assertEquals(setOf("Linux"), full.categories)
        assertEquals(10L, full.serverState.downloadSpeed)

        assertTrue(repository.refresh())
        val partial = repository.snapshot.value
        val alpha = partial.torrents.getValue(a)
        assertEquals(0.75, alpha.progress, 0.0)
        assertEquals(4096L, alpha.dlspeed)
        // Unchanged fields survive the partial merge.
        assertEquals("Alpha", alpha.name)
        assertEquals("Linux", alpha.category)
        assertEquals(1024L, alpha.size)
        assertEquals(full.torrents.getValue(b), partial.torrents.getValue(b))
        assertEquals(30L, partial.serverState.downloadSpeed)
        assertEquals(20L, partial.serverState.uploadSpeed)
        assertEquals("connected", partial.serverState.connectionStatus)

        assertTrue(repository.refresh())
        val removed = repository.snapshot.value
        assertEquals(setOf(a), removed.torrents.keys)
        assertEquals(setOf("one"), removed.tags)
        assertTrue(removed.categories.isEmpty())
        assertEquals(listOf(0, 1, 2), source.requestedRids)
    }

    @Test fun sourceDerivedFixturesMergeWithoutLosingFields() = runTest {
        val repository = SyncRepository(ScriptedSource(fixture("maindata-full"), fixture("maindata-delta")))
        repository.refresh()
        repository.refresh()
        val row = repository.snapshot.value.torrents.values.single()
        assertEquals(0.5, row.progress, 0.0)
        assertNull(row.isPrivate)
        assertEquals("Synthetic fixture", row.name)
        assertEquals(1024L, repository.snapshot.value.serverState.downloadSpeed)
        assertEquals(8589934592L, repository.snapshot.value.serverState.freeSpace)
    }

    @Test fun capturedEngineDeltaMergesTags() = runTest {
        fun captured(name: String) = Json.parseToJsonElement(checkNotNull(javaClass.getResource("/api/captured/$name.json"))
            .readText()).jsonObject.getValue("response").toString()
        val repository = SyncRepository(ScriptedSource(captured("maindata-full"), captured("maindata-delta")))
        repository.refresh()
        val before = repository.snapshot.value.torrents.values.single()
        repository.refresh()
        val after = repository.snapshot.value.torrents.values.single()
        assertEquals("captured", after.tags)
        assertEquals(before.copy(tags = "captured"), after)
        assertEquals(setOf("captured"), repository.snapshot.value.tags)
    }

    @Test fun laterFullUpdateReplacesState() = runTest {
        val repository = SyncRepository(ScriptedSource(
            """{"rid":1,"full_update":true,"torrents":{"$a":${row("Alpha")},"$b":${row("Bravo")}},"tags":["old"]}""",
            """{"rid":9,"full_update":true,"torrents":{"$b":${row("Bravo 2")}}}"""))
        repository.refresh(); repository.refresh()
        assertEquals(mapOf(b to "Bravo 2"), repository.snapshot.value.torrents.mapValues { it.value.name })
        assertTrue(repository.snapshot.value.tags.isEmpty())
    }

    @Test fun returningHashGetsNewIncarnationWhilePresentHashesKeepTheirs() = runTest {
        val repository = SyncRepository(ScriptedSource(
            """{"rid":1,"full_update":true,"torrents":{"$a":${row("Alpha")},"$b":${row("Bravo")}}}""",
            """{"rid":2,"torrents":{"$a":{"progress":0.9}}}""",
            """{"rid":3,"torrents_removed":["$a"]}""",
            """{"rid":4,"torrents":{"$a":${row("Alpha")}}}""",
            """{"rid":5,"full_update":true,"torrents":{"$a":${row("Alpha")}}}""",
            """{"rid":6,"full_update":true,"torrents":{"$a":${row("Alpha")},"$b":${row("Bravo")}}}"""))
        val seen = (1..6).map { repository.refresh(); repository.snapshot.value.incarnations }
        assertEquals(seen[0], seen[1])  // Partial update: same instances.
        assertEquals(setOf(b), seen[2].keys)
        assertEquals(seen[0][b], seen[2][b])
        assertNotEquals(seen[0][a], seen[3][a])  // Removed then re-added.
        assertEquals(seen[3][a], seen[4][a])  // Full update re-listing a present torrent.
        assertNotEquals(seen[0][b], seen[5][b])  // Absent from a full update, then back.
        assertEquals(seen[3][a], seen[5][a])
    }

    @Test fun partialRowForUnknownHashIsHiddenNotGuessed() = runTest {
        val repository = SyncRepository(ScriptedSource(
            """{"rid":1,"full_update":true,"torrents":{"$a":${row("Alpha")}}}""",
            """{"rid":2,"torrents":{"$b":{"progress":0.1}}}"""))
        repository.refresh(); repository.refresh()
        assertEquals(setOf(a), repository.snapshot.value.torrents.keys)
        assertEquals(setOf(b), repository.snapshot.value.incompleteRows)
    }

    @Test fun failuresKeepSnapshotAndRidThenBackOff() = runTest {
        val source = ScriptedSource("""{"rid":4,"full_update":true,"torrents":{"$a":${row("Alpha")}}}""",
            ApiError.EngineDown, ApiError.Io, ApiError.Parse,
            """{"rid":5,"torrents":{"$a":{"progress":0.9}}}""")
        val repository = SyncRepository(source)
        repository.refresh()
        assertEquals(1_500L, repository.nextDelayMillis())
        repeat(2) { assertFalse(repository.refresh()) }
        assertEquals(1_500L, repository.nextDelayMillis())
        assertFalse(repository.refresh())
        assertEquals(5_000L, repository.nextDelayMillis())
        assertEquals(ApiError.Parse, repository.snapshot.value.error)
        assertEquals("Alpha", repository.snapshot.value.torrents.getValue(a).name)
        assertTrue(repository.refresh())
        assertNull(repository.snapshot.value.error)
        assertEquals(0.9, repository.snapshot.value.torrents.getValue(a).progress, 0.0)
        assertEquals(1_500L, repository.nextDelayMillis())
        assertEquals(listOf(0, 4, 4, 4, 4), source.requestedRids)
    }
}
