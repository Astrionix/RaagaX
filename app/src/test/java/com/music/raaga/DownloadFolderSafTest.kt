package com.music.raaga

import com.music.raaga.data.LocalMediaRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadFolderSafTest {

    @Test
    fun blankTreeUriMatchesAllFoldersAndHasNoCustomLabel() {
        assertNull(LocalMediaRepository.selectedFolderLabel(""))
        assertNull(LocalMediaRepository.selectedFolderDiskPath(""))
        assertTrue(LocalMediaRepository.isInSelectedFolder("/storage/emulated/0/Music/Any.flac", ""))
    }

    @Test
    fun primaryTreeUriFormatsLabelDiskPathAndPrefixMatch() {
        val treeUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic%2FRaaga"
        assertEquals("Music/Raaga", LocalMediaRepository.selectedFolderLabel(treeUri))
        assertEquals("/storage/emulated/0/Music/Raaga", LocalMediaRepository.selectedFolderDiskPath(treeUri))
        assertTrue(
            LocalMediaRepository.isInSelectedFolder(
                "/storage/emulated/0/Music/Raaga/Track.m4a",
                treeUri,
            ),
        )
        assertFalse(
            LocalMediaRepository.isInSelectedFolder(
                "/storage/emulated/0/Music/RaagaOther/Track.m4a",
                treeUri,
            ),
        )
    }

    @Test
    fun sdCardAndRawTreeUrisResolveProperly() {
        val sdUri = "content://com.android.externalstorage.documents/tree/1A2B-3C4D%3AAudio%2FLossless"
        assertEquals("Audio/Lossless", LocalMediaRepository.selectedFolderLabel(sdUri))
        assertEquals("/storage/1A2B-3C4D/Audio/Lossless", LocalMediaRepository.selectedFolderDiskPath(sdUri))
        assertTrue(LocalMediaRepository.isInSelectedFolder("/storage/1a2b-3c4d/audio/lossless/album/01.dsf", sdUri))

        val rawUri = "content://com.android.providers.downloads.documents/tree/raw%3A%2Fstorage%2Femulated%2F0%2FDownload"
        assertEquals("Download", LocalMediaRepository.selectedFolderLabel(rawUri))
        assertEquals("/storage/emulated/0/Download", LocalMediaRepository.selectedFolderDiskPath(rawUri))
    }
}
