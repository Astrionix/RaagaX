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

    @Test
    fun `matches dotted initials Indic spelling compilation albums and unalbumed video fallback`() = runBlocking {
        val thandaane = DesktopSpotifySyncManager.resolveByMetadata(
            title = "Thandaane Thandaane",
            artist = "M.L.R. Karthikeyan, Devi Sri Prasad",
            album = "Vinaya Vidheya Rama",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(song("AniN-3_k144", "Thandaane Thandaane", "Mlr Kartikeyan", album = "Vinaya Vidheya Rama"))
            } else {
                emptyList()
            }
        }
        assertEquals("AniN-3_k144", thandaane?.videoId)

        val vaalu = DesktopSpotifySyncManager.resolveByMetadata(
            title = "Vaalu Kanuladaanaa",
            artist = "Unni Menon",
            album = "Premikula Roju",
        ) { query, filter ->
            if (filter == SearchFilter.VIDEOS && "Premikula Roju" !in query) {
                listOf(song("SkTzT9HgpBg", "Vaalu Kanuladaanaa", "Unnimenon", duration = "5:10", isVideo = true))
            } else {
                emptyList()
            }
        }
        assertEquals("SkTzT9HgpBg", vaalu?.videoId)

        val arya = DesktopSpotifySyncManager.resolveByMetadata(
            title = "Uppenantha",
            artist = "KK",
            album = "Arya 2",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(song("uppenantha1", "Uppenantha", "KK", album = "Aarya - 2"))
            } else {
                emptyList()
            }
        }
        assertEquals("uppenantha1", arya?.videoId)

        val dimaak = DesktopSpotifySyncManager.resolveByMetadata(
            title = "Dimaak Kharaab - From \"Ismart Shankar\"",
            artist = "Saketh Komanduri, Keerthana Sharma",
            album = "Ismart Shankar",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(song("Sjtd4qzCQBc", "Dimaak Kharaab (feat. Nabha Natesh)", "Keerthana Sharma & Saketh", album = "Dimaak Kharaab (From \"Ismart Shankar\")"))
            } else {
                emptyList()
            }
        }
        assertEquals("Sjtd4qzCQBc", dimaak?.videoId)

        val mantramo = DesktopSpotifySyncManager.resolveByMetadata(
            title = "Ye Mantramo",
            artist = "Bobo Shashi",
            album = "Andala Rakshasi",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(song("jeRAribjMqU", "Ye Mantramo", "Radhan", album = "Andala Rakshasi"))
            } else {
                emptyList()
            }
        }
        assertEquals("jeRAribjMqU", mantramo?.videoId)

        val ayudha = DesktopSpotifySyncManager.resolveByMetadata(
            title = "Ayudha Pooja [TELUGU]",
            artist = "Kala Bhairava",
            album = "Devara Part 1",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(song("7czpp7TDJWg", "Ayudha Pooja", "Kaala Bhairava", album = "Devara Part 1 - Telugu"))
            } else {
                emptyList()
            }
        }
        assertEquals("7czpp7TDJWg", ayudha?.videoId)

        val notion = DesktopSpotifySyncManager.resolveByMetadata(
            title = "Notion",
            artist = "The Rare Occasions",
            album = "Futureproof",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(song("3vEiqil5d3Q", "Notion", "The Rare Occasions", album = "Notion"))
            } else {
                emptyList()
            }
        }
        assertEquals("3vEiqil5d3Q", notion?.videoId)

        val nenu = DesktopSpotifySyncManager.resolveByMetadata(
            title = "Nenu Nuvvantu",
            artist = "Naresh Iyer, Nadeesh, U.V.Jackey",
            album = "Enchanting Genelia D'Souza",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(song("ANrTbPl6-Ew", "Nenu Nuvvantu", "Naresh Iyer, Nadeesh & U.V.Jackey", album = "Orange"))
            } else {
                emptyList()
            }
        }
        assertEquals("ANrTbPl6-Ew", nenu?.videoId)
    }
}
