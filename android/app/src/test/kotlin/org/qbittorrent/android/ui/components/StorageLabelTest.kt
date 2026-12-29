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
        val public = DownloadRoot(true, "/storage/emulated/0/Download/Torrent Harbor", publicDownloads = true)
        assertEquals(R.string.storage_public_downloads, storageLabel(public.path, roots + public))
    }

    @Test fun unknownPathFallsBackToItsLocation() {
        assertEquals(R.string.storage_external, storageLabel("/storage/emulated/0/Android/data/org.example/files/downloads", emptyList()))
        assertEquals(R.string.storage_internal, storageLabel("/data/user/0/org.example/files/downloads", emptyList()))
        assertEquals(R.string.storage_other, storageLabel("/storage/emulated/0/Download", roots))
    }

    @Test fun locationSplitsAtTheLongestMatchingRoot() {
        assertEquals(StorageLocation(R.string.storage_external, "Music/Live"), storageLocation("/srv/shared/Music/Live/", roots))
        assertEquals(StorageLocation(R.string.storage_internal, null), storageLocation("/srv/private", roots))
        // "/srv/shared2" is a sibling, not a child, of the "/srv/shared" root.
        assertEquals(StorageLocation(R.string.storage_other, "/srv/shared2/x"), storageLocation("/srv/shared2/x", roots))
    }

    @Test fun unlistedAppRootIsRecognisedByItsLayout() {
        assertEquals(StorageLocation(R.string.storage_external, "Music"),
            storageLocation("/storage/emulated/0/Android/data/org.example/files/downloads/Music", emptyList()))
    }
}
