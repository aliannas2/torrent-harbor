// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.qbittorrent.android.api.model.MetadataFile
import org.qbittorrent.android.data.*
import org.qbittorrent.android.ui.add.buildFileTree

private fun labelledInputs(): List<JsonObject> {
    val text = checkNotNull(object {}.javaClass.getResource("/add/inputs.json")).readText()
    val root = Json.parseToJsonElement(text).jsonObject
    check(root.getValue("_provenance").jsonObject.getValue("status").jsonPrimitive.content == "derived from source, not captured")
    return root.getValue("cases").jsonArray.map { it.jsonObject }
}

class AddInputTest {
    @Test fun labelledTextInputsClassify() {
        val cases = labelledInputs()
        assertTrue(cases.size >= 20)
        cases.forEach { case ->
            val label = case.getValue("label").jsonPrimitive.content
            val result = parseTextInput(case.getValue("input").jsonPrimitive.content)
            when (val kind = case["kind"]?.jsonPrimitive?.contentOrNull) {
                "magnet" -> assertTrue(label, (result as? InputResult.Accepted)?.source is AddSource.Magnet)
                "url" -> assertTrue(label, (result as? InputResult.Accepted)?.source is AddSource.Url)
                null -> assertEquals(label, InputRejection.valueOf(case.getValue("rejection").jsonPrimitive.content),
                    (result as? InputResult.Rejected)?.reason)
                else -> fail("$label: unknown kind $kind")
            }
        }
    }

    @Test fun bareHashBecomesLowercaseMagnetAndDisplayNameIsDecoded() {
        val hash = (parseTextInput("C".repeat(40)) as InputResult.Accepted).source as AddSource.Magnet
        assertEquals("magnet:?xt=urn:btih:" + "c".repeat(40), hash.uri)
        val named = (parseTextInput("magnet:?xt=urn:btih:${"c".repeat(40)}&dn=FIXTURE%20name") as InputResult.Accepted).source
        assertEquals("FIXTURE name", (named as AddSource.Magnet).displayName)
    }

    @Test fun oversizedTextIsRejectedBeforeParsing() {
        assertEquals(InputResult.Rejected(InputRejection.TOO_LONG), parseTextInput("a".repeat(MAX_TEXT_INPUT_CHARS + 1)))
    }

    @Test fun magnetKeysMatchPinnedParserAndOnlyTheSchemeIsNormalized() {
        val valid = labelledInputs().first { it.getValue("label").jsonPrimitive.content == "magnet v1 hex with dn" }
            .getValue("input").jsonPrimitive.content
        val query = valid.substringAfter('?').replaceFirst("xt=", "XT.1=")
        val mixed = "magnet:?$query&xt=urn:example:fixture"
        val accepted = parseTextInput(mixed.replaceFirst("magnet:", "MAGNET:")) as InputResult.Accepted
        assertEquals(mixed, (accepted.source as AddSource.Magnet).uri)
        assertEquals(InputResult.Rejected(InputRejection.MALFORMED_MAGNET),
            parseTextInput(valid.replaceFirst("xt=", "xt.label=")))
    }

    @Test fun urlLabelOmitsQueryPasskey() {
        val url = (parseTextInput("https://example.invalid/files/FIXTURE%20a.torrent?passkey=secret") as InputResult.Accepted).source
        assertEquals("example.invalid/FIXTURE a.torrent", (url as AddSource.Url).label)
        assertFalse(url.label.contains("secret"))
    }

    @Test fun intentsMapToIncomingOnlyForManifestFilters() {
        val view = "android.intent.action.VIEW"
        val send = "android.intent.action.SEND"
        assertNull(incomingFromIntent("android.intent.action.MAIN", null, null, null))
        assertNull(incomingFromIntent(view, null, null, null))
        assertEquals(Incoming.Text("magnet:?xt=x"), incomingFromIntent(view, "magnet:?xt=x", null, null))
        assertEquals(Incoming.Content("content://p/1"), incomingFromIntent(view, "content://p/1", null, null))
        assertEquals(Incoming.Unsupported, incomingFromIntent(view, "file:///sdcard/a.torrent", null, null))
        assertEquals(Incoming.Unsupported, incomingFromIntent(view, "https://example.invalid/a.torrent", null, null))
        assertEquals(Incoming.Content("content://p/2"), incomingFromIntent(send, null, "ignored", "content://p/2"))
        assertEquals(Incoming.Unsupported, incomingFromIntent(send, null, null, "file:///sdcard/a.torrent"))
        assertEquals(Incoming.Text("https://example.invalid/a"), incomingFromIntent(send, null, "https://example.invalid/a", null))
        assertEquals(Incoming.Unsupported, incomingFromIntent(send, null, null, null))
    }

    @Test fun displayNamesAreSanitized() {
        assertEquals("..etcpasswd", sanitizeDisplayName("../etc/passwd"))
        assertEquals("ab", sanitizeDisplayName("a\u0000\nb"))
        assertEquals("torrent", sanitizeDisplayName(null))
        assertEquals(120, sanitizeDisplayName("x".repeat(500)).length)
    }

    @Test fun fileTreeGroupsFoldersAndCarriesIndices() {
        val tree = buildFileTree(listOf(MetadataFile("root/video/part1.bin", 4), MetadataFile("root/video/part2.bin", 2),
            MetadataFile("root/readme.txt", 1)))
        assertEquals(listOf("root/", "root/video/", "0", "1", "2"), tree.map { it.key })
        assertEquals(listOf(0, 1, 2), tree[0].files)
        assertEquals(7L, tree[0].size)
        assertEquals(listOf(0, 1), tree[1].files)
        assertEquals(listOf(0, 1, 2, 2, 1), tree.map { it.depth })
    }
}

class TorrentStagingTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun staging(limit: Long = 16) = TorrentStaging(File(tmp.root, "import"), limit)
    private fun bytes(n: Int) = ByteArray(n) { 7 }
    private fun stream(n: Int): () -> InputStream = { ByteArrayInputStream(bytes(n)) }

    @Test fun stagesWithinLimitAndReadsBack() {
        val s = staging()
        val staged = s.stage(16, stream(16)) as TorrentStaging.Result.Staged
        assertEquals(16L, staged.size)
        assertArrayEquals(bytes(16), s.read(staged.id))
        assertEquals(listOf("${staged.id}.torrent"), File(tmp.root, "import").list()!!.toList())
        s.delete(staged.id)
        assertFalse(s.exists(staged.id))
    }

    @Test fun rejectsByDeclaredSizeWithoutOpening() {
        var opened = false
        assertEquals(TorrentStaging.Result.Rejected(InputRejection.FILE_TOO_LARGE), staging().stage(17) { opened = true; null })
        assertFalse(opened)
    }

    @Test fun boundsCopyWhenProviderUnderstatesSize() {
        val s = staging()
        assertEquals(TorrentStaging.Result.Rejected(InputRejection.FILE_TOO_LARGE), s.stage(1, stream(17)))
        assertEquals(TorrentStaging.Result.Rejected(InputRejection.FILE_TOO_LARGE), s.stage(null, stream(1_000_000)))
        assertTrue(File(tmp.root, "import").list()!!.isEmpty())
    }

    @Test fun emptyUnreadableAndRevokedAreRejectedWithoutLeftovers() {
        val s = staging()
        assertEquals(TorrentStaging.Result.Rejected(InputRejection.FILE_EMPTY), s.stage(0, stream(0)))
        assertEquals(TorrentStaging.Result.Rejected(InputRejection.FILE_UNREADABLE), s.stage(null) { null })
        assertEquals(TorrentStaging.Result.Rejected(InputRejection.FILE_UNREADABLE), s.stage(null) { throw IOException("gone") })
        assertEquals(TorrentStaging.Result.Rejected(InputRejection.FILE_UNREADABLE), s.stage(null) { throw SecurityException("revoked") })
        assertTrue(File(tmp.root, "import").list()!!.isEmpty())
    }

    @Test fun pruneKeepsReferencedCopyAndIdsAreValidated() {
        val s = staging()
        val keep = (s.stage(null, stream(4)) as TorrentStaging.Result.Staged).id
        val drop = (s.stage(null, stream(4)) as TorrentStaging.Result.Staged).id
        s.prune(olderThanMillis = 0, now = System.currentTimeMillis() + 1_000, keep = keep)
        assertTrue(s.exists(keep))
        assertFalse(s.exists(drop))
        assertFalse(TorrentStaging.isValidId("../escape"))
        assertThrows(IllegalArgumentException::class.java) { s.read("../escape") }
    }
}
