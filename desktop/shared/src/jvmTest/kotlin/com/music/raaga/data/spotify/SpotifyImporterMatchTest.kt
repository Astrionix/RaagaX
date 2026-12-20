package com.music.raaga.data.spotify

import com.music.raaga.data.model.SearchFilter
import com.music.raaga.data.model.Song
import com.music.raaga.data.settings.SongSort
import com.music.raaga.data.visibleOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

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

        val thandaaneHit = SpotifyImporter.resolveByMetadata(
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
        assertEquals("AniN-3_k144", thandaaneHit?.videoId)

        val vaaluHit = SpotifyImporter.resolveByMetadata(
            title = "Vaalu Kanuladaanaa",
            artist = "Unni Menon, A. M. Ratnam",
            album = "Premikula Roju (Original Motion Picture Soundtrack)",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(
                    song("mix12345678", "Vaalu Kanuladaanaa - Retro Mix", "Unni Menon", album = "Retro Mix"),
                    song("E_Pvg2MFf3A", "Vaalu Kanuladaanaa", "Unni Menon", album = "Musical Years Of Tollywood"),
                )
            } else {
                emptyList()
            }
        }
        assertEquals("E_Pvg2MFf3A", vaaluHit?.videoId)

        val unalbumedVideo = SpotifyImporter.resolveByMetadata(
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
        assertEquals("SkTzT9HgpBg", unalbumedVideo?.videoId)

        val kateQueries = com.music.raaga.data.sources.TrackMatcher.spotifyQueries(
            com.music.raaga.data.sources.TrackMatcher.Target(
                title = "Running Up That Hill (A Deal With God) - 2018 Remaster",
                artist = "Kate Bush",
                album = "Hounds of Love (2018 Remaster)",
            ),
        )
        assertEquals("running up that hill kate bush Hounds of Love", kateQueries.first())

        val dimaak = SpotifyImporter.resolveByMetadata(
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

        val eeMaya = SpotifyImporter.resolveByMetadata(
            title = "Ee Maya Peremito",
            artist = "Sid Sriram",
            album = "Super Overs By Sid Sriram - Telugu",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(song("YJ116tTCWCY", "Ee Maya Peremito", "Sid Sriram", album = "Orey Bujjiga"))
            } else {
                emptyList()
            }
        }
        assertEquals("YJ116tTCWCY", eeMaya?.videoId)

        val mantramo = SpotifyImporter.resolveByMetadata(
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

        val ayudha = SpotifyImporter.resolveByMetadata(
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

        val spTrack = SpotifyTrack(
            id = "cache-test-id-desktop",
            title = "Ayudha Pooja [TELUGU]",
            artist = "Kala Bhairava",
            album = "Devara Part 1",
            durationMs = 175_000,
            imageUrl = null,
        )
        assertTrue(SpotifyImporter.resolveRow(spTrack).videoId.startsWith("sp:"))
        SpotifyImporter.storeMatch(spTrack, song("7czpp7TDJWg", "Ayudha Pooja", "Kaala Bhairava"))
        assertEquals("7czpp7TDJWg", SpotifyImporter.resolveRow(spTrack).videoId)

        val notionSingle = SpotifyImporter.resolveByMetadata(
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
        assertEquals("3vEiqil5d3Q", notionSingle?.videoId)

        val nenu = SpotifyImporter.resolveByMetadata(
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

    @Test
    fun visibleOrderPrioritizesScrollAnchorWhileKeepingAllRows() {
        val rows = (0 until 40).map { i -> song("id$i", "Track $i", "Artist $i") }
        assertEquals((0 until 40).toList(), rows.visibleOrder(SongSort.DEFAULT, query = null, anchorIndex = 0))

        val scrolled = rows.visibleOrder(SongSort.DEFAULT, query = null, anchorIndex = 28)
        assertEquals(40, scrolled.size)
        assertEquals((0 until 40).toSet(), scrolled.toSet())
        assertEquals(28, scrolled.first())
        assertTrue(scrolled.indexOf(32) < scrolled.indexOf(0))
        assertTrue(scrolled.indexOf(25) < scrolled.indexOf(10))
    }

    @Test
    fun streamingMatcherResolvesPage1BeforeLaterPagesComplete() = runBlocking {
        val page1 = (0..2).map { i ->
            SpotifyTrack(id = "d$i", title = "Song $i", artist = "Artist $i", durationMs = 180_000, album = null, imageUrl = null)
        }
        val page2 = (3..4).map { i ->
            SpotifyTrack(id = "d$i", title = "Song $i", artist = "Artist $i", durationMs = 180_000, album = null, imageUrl = null)
        }
        val tracksFlow = MutableStateFlow(page1)
        val fetchDone = MutableStateFlow(false)
        val matched = mutableSetOf<Int>()
        val page1Done = CompletableDeferred<Unit>()

        val job = launch {
            matchSpotifyRowsStreaming(
                tracksFlow = tracksFlow,
                fetchDone = fetchDone,
                parallelism = 2,
                order = { snapshot -> snapshot.indices.toList() },
                resolveTrack = { track -> song("yt-${track.id}", track.title, track.artist) },
            ) { index, _, _ ->
                synchronized(matched) {
                    matched += index
                    if (page1.indices.all { it in matched }) page1Done.complete(Unit)
                }
                true
            }
        }

        page1Done.await()
        assertEquals(setOf(0, 1, 2), synchronized(matched) { matched.toSet() })

        tracksFlow.value = page1 + page2
        fetchDone.value = true
        job.join()

        assertEquals(setOf(0, 1, 2, 3, 4), matched.toSet())
    }
}
