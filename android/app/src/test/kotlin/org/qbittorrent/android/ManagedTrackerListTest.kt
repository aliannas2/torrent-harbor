// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.qbittorrent.android.engine.parseTrackers
import org.qbittorrent.android.engine.publicAddress

class ManagedTrackerListTest {
    @Test fun preservesOrderAndCaseWhileRemovingDuplicates() {
        val first = "udp://tracker.example.net:1337/Announce?key=ABC"
        val second = "https://tracker.example.net/notify"
        assertEquals(listOf(first, second), parseTrackers("$first\n\n$second\n$first"))
    }

    @Test fun rejectsInvalidSnapshotsWithoutReturningPartialResults() {
        listOf("", "<html>upstream error</html>", "https://name:pass@example.net/announce",
            "udp://tracker.example.net/announce", "ftp://tracker.example.net/announce",
            "https://tracker.local/announce", "http://127.0.0.1/announce", "https://[fc00::1]/announce",
            "https://example.net/announce#fragment", "https://example.net/" + "z".repeat(262144),
            List(257) { "https://example.net/announce" }.joinToString("\n")).forEach { source ->
            assertThrows(IllegalArgumentException::class.java) { parseTrackers(source) }
        }
    }

    @Test fun checksPrivateAndReservedDnsAnswers() {
        listOf("0.0.0.0", "127.0.0.1", "192.168.1.10", "10.0.0.1", "100.64.0.1",
            "169.254.1.1", "224.0.0.1", "198.18.0.1", "192.0.2.1", "203.0.113.1",
            "::1", "fd00::1", "fe80::1", "2001:db8::1", "::ffff:192.168.0.1").forEach {
            assertFalse(it, publicAddress(InetAddress.getByName(it)))
        }
        assertTrue(publicAddress(InetAddress.getByName("93.158.213.92")))
        assertTrue(publicAddress(InetAddress.getByName("2606:4700::1111")))
    }
}
