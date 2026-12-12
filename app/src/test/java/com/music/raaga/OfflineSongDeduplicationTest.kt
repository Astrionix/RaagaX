package com.music.raaga

import com.music.raaga.data.canonicalSongKey
import com.music.raaga.data.deduplicateOfflineSongs
import com.music.raaga.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineSongDeduplicationTest {

    @Test
    fun deduplicatesSafDownloadUriAndMediaStoreRowSharingDiskPath() {
        val safDownload = Song(
            videoId = "yt_track_1",
            title = "Track One",
            artist = "Artist A",
            thumbnailUrl = "https://img/1.jpg",
            localUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic%2FRaaga/document/primary%3AMusic%2FRaaga%2FTrack%20One.m4a",
            localPath = "/storage/emulated/0/Music/Raaga/Track One.m4a",
            downloadFormat = "AAC 256",
        )
        val mediaStoreScan = Song(
            videoId = "content://media/external/audio/media/901",
            title = "Track One",
            artist = "Artist A",
            thumbnailUrl = "content://media/external/audio/media/901/albumart",
            localUri = "content://media/external/audio/media/901",
            localPath = "/storage/emulated/0/Music/Raaga/Track One.m4a",
        )

        val merged = deduplicateOfflineSongs(listOf(safDownload, mediaStoreScan))
        assertEquals(1, merged.size)
        assertEquals("yt_track_1", merged[0].videoId)
        assertEquals("AAC 256", merged[0].downloadFormat)
    }

    @Test
    fun deduplicatesFileUriDownloadAndMediaStoreContentUriForSameFile() {
        val fileDownload = Song(
            videoId = "yt_track_2",
            title = "Track Two",
            artist = "Artist B",
            thumbnailUrl = null,
            localUri = "file:///storage/emulated/0/Music/Raaga/Artist%20B%20-%20Track%20Two.m4a",
            downloadFormat = "FLAC",
        )
        val mediaStoreRow = Song(
            videoId = "content://media/external/audio/media/902",
            title = "Track Two",
            artist = "Artist B",
            thumbnailUrl = null,
            localUri = "content://media/external/audio/media/902",
            localPath = "/storage/emulated/0/Music/Raaga/Artist B - Track Two.m4a",
        )

        val merged = deduplicateOfflineSongs(listOf(fileDownload, mediaStoreRow))
        assertEquals(1, merged.size)
        assertEquals("yt_track_2", merged[0].videoId)
    }

    @Test
    fun deduplicatesPrimaryAndExternalMediaStoreVariantsAndRealVideoIds() {
        val downloadEntry = Song(
            videoId = "yt_track_3",
            title = "Track Three",
            artist = "Artist C",
            thumbnailUrl = null,
            localUri = "content://media/external_primary/audio/media/903",
        )
        val duplicateMediaStore = Song(
            videoId = "yt_track_3",
            title = "Track Three",
            artist = "Artist C",
            thumbnailUrl = null,
            localUri = "content://media/external/audio/media/903",
        )

        val merged = deduplicateOfflineSongs(listOf(downloadEntry, duplicateMediaStore))
        assertEquals(1, merged.size)
        assertEquals(canonicalSongKey(downloadEntry), canonicalSongKey(duplicateMediaStore))
    }

    @Test
    fun preservesDistinctLocalTracksWithUniquePathsAndIds() {
        val first = Song(
            videoId = "yt_a",
            title = "Sahiba",
            artist = "Aditya Rikhari",
            thumbnailUrl = null,
            localUri = "content://media/external/audio/media/10161",
            localPath = "/storage/emulated/0/Music/Raaga/Aditya Rikhari - Sahiba.m4a",
        )
        val second = Song(
            videoId = "yt_b",
            title = "Sahiba (Acoustic)",
            artist = "Aditya Rikhari",
            thumbnailUrl = null,
            localUri = "content://media/external/audio/media/10169",
            localPath = "/storage/emulated/0/Music/Raaga/Aditya Rikhari - Sahiba (2).m4a",
        )

        val merged = deduplicateOfflineSongs(listOf(first, second))
        assertEquals(2, merged.size)
    }
}
