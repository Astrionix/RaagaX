package com.music.raaga

import com.music.raaga.data.model.Song
import com.music.raaga.download.DownloadedCollection
import com.music.raaga.ui.screens.localAlbumEntries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAlbumEntriesTest {

    private fun song(id: String, title: String, artist: String = "Artist", album: String? = null, track: Int? = null) =
        Song(
            videoId = id,
            title = title,
            artist = artist,
            thumbnailUrl = null,
            albumName = album,
            trackNumber = track,
        )

    private fun namedRecord(songs: List<Song>, playlist: Boolean = false) = DownloadedCollection(
        id = if (playlist) "VLrecord" else "MPREb_1",
        title = "record",
        subtitle = "",
        thumbnailUrl = null,
        playlist = playlist,
        songs = songs,
    )

    @Test
    fun sameTitlePlaylistDoesNotReplaceAlbum() {
        val track = song("a", "A", album = "Record")
        val playlist = namedRecord(listOf(track), playlist = true)

        val entries = localAlbumEntries(listOf(track), listOf(playlist))

        assertEquals(listOf(true, false), entries.map { it.playlist })
        assertEquals(listOf(true, false), entries.map { it.asked })
        assertEquals(listOf(track), entries.last().songs)
    }

    @Test
    fun sameTitleUnrelatedAlbumDoesNotReplaceTaggedAlbum() {
        val track = song("a", "A", artist = "First Artist", album = "Record")
        val downloadedTrack = song("b", "B", artist = "Second Artist", album = "record")
        val downloaded = namedRecord(listOf(downloadedTrack))

        val entries = localAlbumEntries(listOf(track, downloadedTrack), listOf(downloaded))

        assertEquals(listOf("Second Artist", "First Artist"), entries.map { it.artist })
        assertEquals(listOf(track), entries.last().songs)
    }

    @Test
    fun partialDownloadKeepsEveryTaggedTrackReachable() {
        val first = song("a", "A", album = "Record", track = 1)
        val second = song("b", "B", album = "Record", track = 2)
        val folder = listOf(first, second)

        val entries = localAlbumEntries(folder, listOf(namedRecord(listOf(first))))

        assertEquals(2, entries.size)
        val tagged = entries.last()
        assertFalse(tagged.asked)
        assertEquals(folder, tagged.songs)
    }

    @Test
    fun namedAlbumRecognizesTwoIdsForSameDeviceFile() {
        val track = song("a", "A", album = "Record").copy(localUri = "content://audio/1")
        val downloaded = namedRecord(listOf(track.copy(videoId = "alias")))

        val entries = localAlbumEntries(listOf(track), listOf(downloaded))

        assertEquals(1, entries.size)
        assertTrue(entries.single().asked)
    }
}
