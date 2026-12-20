package com.music.raaga.desktop

import com.music.raaga.data.model.SearchFilter
import com.music.raaga.data.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopSpotifyMatchTest {
    private fun song(
        id: String,
        title: String,
        artist: String,
        duration: String = "3:30",
        album: String? = null,
        isVideo: Boolean = false,
    ) = Song(
        videoId = id,
        title = title,
        artist = artist,
        thumbnailUrl = null,
        durationText = duration,
        albumName = album,
        isVideo = isVideo,
    )

    @Test
    fun `matches video fallback regardless of duration gap`() = runBlocking {
        val result = DesktopSpotifySyncManager.resolveByMetadata(
            title = "Naatu Naatu",
            artist = "Rahul Sipligunj",
            album = "RRR",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                emptyList()
            } else {
                listOf(song("vid87654321", "Naatu Naatu (Official Video)", "Rahul Sipligunj, Kaala Bhairava", duration = "6:10", isVideo = true))
            }
        }
        assertEquals("vid87654321", result?.videoId)
    }

    @Test
    fun `rejects substring title and different movie with same song name`() = runBlocking {
        val substringHit = DesktopSpotifySyncManager.resolveByMetadata(
            title = "Hero",
            artist = "Anirudh Ravichander",
        ) { _, _ ->
            listOf(song("sub11111111", "Hero Theme", "Anirudh Ravichander"))
        }
        assertNull(substringHit)

        val wrongMovie = DesktopSpotifySyncManager.resolveByMetadata(
            title = "Theme",
            artist = "Anirudh Ravichander",
            album = "Leo",
        ) { _, _ ->
            listOf(song("jlr11111111", "Theme", "Anirudh Ravichander", album = "Jailer"))
        }
        assertNull(wrongMovie)
    }

    @Test
    fun `returns null instead of unrelated first result`() = runBlocking {
        val queriesSeen = mutableListOf<String>()
        val result = DesktopSpotifySyncManager.resolveByMetadata(
            title = "Stay",
            artist = "The Kid LAROI",
        ) { query, _ ->
            queriesSeen += query
            listOf(
                song("bad11111111", "Stay", "Someone Else"),
                song("bad22222222", "Stay (Live)", "The Kid LAROI"),
            )
        }
        assertNull(result)
        assertTrue(queriesSeen.isNotEmpty())
    }
}
