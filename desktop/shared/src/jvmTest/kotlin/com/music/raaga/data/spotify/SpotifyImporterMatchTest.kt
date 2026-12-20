package com.music.raaga.data.spotify

import com.music.raaga.data.model.SearchFilter
import com.music.raaga.data.model.Song
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SpotifyImporterMatchTest {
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
    fun matchesVideoWithoutDurationVetoAndRejectsCollisions() = runBlocking {
        val videoHit = SpotifyImporter.resolveByMetadata(
            title = "Kesariya",
            artist = "Arijit Singh",
            album = "Brahmastra",
        ) { _, filter ->
            if (filter == SearchFilter.VIDEOS) {
                listOf(song("vid12345678", "Kesariya (Official Video)", "Arijit Singh", duration = "5:45", isVideo = true))
            } else {
                emptyList()
            }
        }
        assertEquals("vid12345678", videoHit?.videoId)

        val wrongMovie = SpotifyImporter.resolveByMetadata(
            title = "Theme",
            artist = "Anirudh Ravichander",
            album = "Leo",
        ) { _, _ ->
            listOf(song("jlr12345678", "Theme", "Anirudh Ravichander", album = "Jailer"))
        }
        assertNull(wrongMovie)

        val substringHit = SpotifyImporter.resolveByMetadata(
            title = "Hero",
            artist = "Anirudh Ravichander",
        ) { _, _ ->
            listOf(song("sub12345678", "Hero Theme", "Anirudh Ravichander"))
        }
        assertNull(substringHit)

        val langHit = SpotifyImporter.resolveByMetadata(
            title = "Srivalli",
            artist = "Devi Sri Prasad",
            album = "Pushpa",
            language = "Telugu",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(
                    song("hin12345678", "Srivalli (Hindi)", "Devi Sri Prasad", album = "Pushpa"),
                    song("tel12345678", "Srivalli (Telugu)", "Devi Sri Prasad", album = "Pushpa"),
                )
            } else {
                emptyList()
            }
        }
        assertEquals("tel12345678", langHit?.videoId)
    }
}
