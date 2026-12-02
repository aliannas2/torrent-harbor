package org.qbittorrent.android.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test
import org.qbittorrent.android.R
import org.qbittorrent.android.data.DownloadRoot

class StorageLabelTest {
    private val roots = listOf(DownloadRoot(external = false, path = "/srv/private"), DownloadRoot(external = true, path = "/srv/shared"))

    @Test fun knownRootUsesItsKind() {
        assertEquals(R.string.storage_internal, storageLabel("/srv/private", roots))
        assertEquals(R.string.storage_external, storageLabel("/srv/shared", roots))
    }

    @Test fun unknownPathFallsBackToItsLocation() {
        assertEquals(R.string.storage_external, storageLabel("/storage/emulated/0/Android/data/org.example/files/downloads", emptyList()))
        assertEquals(R.string.storage_internal, storageLabel("/data/user/0/org.example/files/downloads", emptyList()))
        assertEquals(R.string.storage_other, storageLabel("/storage/emulated/0/Download", roots))
    }
}
