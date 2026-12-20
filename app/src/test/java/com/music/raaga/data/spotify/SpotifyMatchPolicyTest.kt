package com.music.raaga.data.spotify

import com.music.raaga.data.model.SearchFilter
import com.music.raaga.data.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyMatchPolicyTest {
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
    fun `matches longer video track without vetoing on duration`() = runBlocking {
        val seenFilters = mutableListOf<SearchFilter>()
        val result = SpotifyImporter.resolveByMetadata(
            title = "Kesariya",
            artist = "Arijit Singh",
            album = "Brahmastra",
        ) { _, filter ->
            seenFilters += filter
            if (filter == SearchFilter.SONGS) {
                emptyList()
            } else {
                listOf(song("vid12345678", "Kesariya (Official Video)", "Arijit Singh", duration = "5:45", isVideo = true))
            }
        }
        assertEquals("vid12345678", result?.videoId)
        assertTrue(seenFilters.contains(SearchFilter.SONGS))
        assertTrue(seenFilters.contains(SearchFilter.VIDEOS))
    }

    @Test
    fun `rejects remix cover and karaoke instead of falling back to first hit`() = runBlocking {
        val wrongCandidates = listOf(
            song("rem12345678", "Kesariya (Lofi Remix)", "Arijit Singh"),
            song("cov12345678", "Kesariya", "Random Cover Band"),
            song("kar12345678", "Kesariya (Karaoke Version)", "Arijit Singh"),
        )
        val result = SpotifyImporter.resolveByMetadata(
            title = "Kesariya",
            artist = "Arijit Singh",
        ) { _, _ -> wrongCandidates }
        assertNull(result)
    }

    @Test
    fun `rejects substring title and different movie with same song name and artist`() = runBlocking {
        val substringHit = SpotifyImporter.resolveByMetadata(
            title = "Love Story",
            artist = "Taylor Swift",
        ) { _, _ ->
            listOf(song("sub12345678", "Love Story Part 2", "Taylor Swift"))
        }
        assertNull(substringHit)

        val wrongMovie = SpotifyImporter.resolveByMetadata(
            title = "Theme",
            artist = "Anirudh Ravichander",
            album = "Leo",
        ) { _, _ ->
            listOf(song("mov12345678", "Theme", "Anirudh Ravichander", album = "Jailer"))
        }
        assertNull(wrongMovie)

        val rightMovie = SpotifyImporter.resolveByMetadata(
            title = "Theme",
            artist = "Anirudh Ravichander",
            album = "Leo",
        ) { _, _ ->
            listOf(
                song("mov12345678", "Theme", "Anirudh Ravichander", album = "Jailer"),
                song("leo12345678", "Theme", "Anirudh Ravichander", album = "Leo (Original Motion Picture Soundtrack)"),
            )
        }
        assertEquals("leo12345678", rightMovie?.videoId)
    }

    @Test
    fun `allows compilation album on Spotify to match original soundtrack`() = runBlocking {
        val hit = SpotifyImporter.resolveByMetadata(
            title = "Kesariya",
            artist = "Arijit Singh",
            album = "Best of Arijit Singh",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(song("bra12345678", "Kesariya", "Arijit Singh", album = "Brahmastra"))
            } else {
                emptyList()
            }
        }
        assertEquals("bra12345678", hit?.videoId)
    }

    @Test
    fun `cleans soundtrack packaging and picks credited original`() = runBlocking {
        val queriesSeen = mutableListOf<String>()
        val result = SpotifyImporter.resolveByMetadata(
            title = "Paniyon Sa (From \"Satyamev Jayate\")",
            artist = "Atif Aslam",
        ) { query, filter ->
            queriesSeen += query
            if (filter == SearchFilter.SONGS) {
                listOf(
                    song("bad12345678", "Paniyon Sa (Slowed & Reverb)", "Atif Aslam"),
                    song("ok123456789", "Paniyon Sa", "Atif Aslam, Tulsi Kumar", duration = "4:07"),
                )
            } else {
                emptyList()
            }
        }
        assertEquals("ok123456789", result?.videoId)
        assertTrue(queriesSeen.any { it.lowercase().contains("paniyon sa") })
    }

    @Test
    fun `language hint rejects conflicting language versions with same title and composer`() = runBlocking {
        val result = SpotifyImporter.resolveByMetadata(
            title = "Srivalli",
            artist = "Devi Sri Prasad",
            album = "Pushpa",
            language = "Telugu",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(
                    song("hin12345678", "Srivalli (Hindi)", "Devi Sri Prasad", album = "Pushpa"),
                    song("tam12345678", "Srivalli (Tamil Version)", "Devi Sri Prasad", album = "Pushpa"),
                    song("tel12345678", "Srivalli (Telugu)", "Devi Sri Prasad", album = "Pushpa"),
                )
            } else {
                emptyList()
            }
        }
        assertEquals("tel12345678", result?.videoId)
    }
}
