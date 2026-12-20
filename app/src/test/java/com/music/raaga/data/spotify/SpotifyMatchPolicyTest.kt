package com.music.raaga.data.spotify

import com.music.raaga.data.DetailFilter
import com.music.raaga.data.YtMusicRepository
import com.music.raaga.data.model.BrowseType
import com.music.raaga.data.model.DetailPage
import com.music.raaga.data.model.SearchFilter
import com.music.raaga.data.model.Song
import com.music.raaga.data.model.UiState
import com.music.raaga.data.settings.SongSort
import com.music.raaga.data.sources.TrackMatcher
import com.music.raaga.data.visibleOrder
import com.music.raaga.ui.screens.isFavoriteMusicPage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun `matches dotted initials and conservative Indic consonant spelling`() = runBlocking {
        assertTrue(TrackMatcher.sharesArtist("M.L.R. Karthikeyan, Devi Sri Prasad", "Mlr Kartikeyan"))
        assertTrue(TrackMatcher.sharesArtist("G. V. Prakash Kumar", "G V Prakash"))
        assertEquals(false, TrackMatcher.sharesArtist("Sam", "Sham"))

        val hit = SpotifyImporter.resolveByMetadata(
            title = "Thandaane Thandaane",
            artist = "M.L.R. Karthikeyan, Devi Sri Prasad, Sreemani",
            album = "Vinaya Vidheya Rama",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(
                    song("AniN-3_k144", "Thandaane Thandaane", "Mlr Kartikeyan", album = "Vinaya Vidheya Rama"),
                )
            } else {
                emptyList()
            }
        }
        assertEquals("AniN-3_k144", hit?.videoId)
    }

    @Test
    fun `allows compilation anthologies and transliterated release spellings while rejecting remixes`() = runBlocking {
        val vaaluHit = SpotifyImporter.resolveByMetadata(
            title = "Vaalu Kanuladaanaa",
            artist = "Unni Menon, A. M. Ratnam, Sivaganesh",
            album = "Premikula Roju (Original Motion Picture Soundtrack)",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(
                    song("lofi1234567", "Vaalu Kanuladaanaa - Lofi", "Unni Menon, S VIII", album = "Rahmans Love Lofis - Vol.2 (Telugu)"),
                    song("mix12345678", "Vaalu Kanuladaanaa - Retro Mix", "Unni Menon, A.R. Rahman", album = "Vaalu Kanuladaanaa - Retro Mix"),
                    song("E_Pvg2MFf3A", "Vaalu Kanuladaanaa", "Unni Menon", album = "Musical Years Of Tollywood"),
                )
            } else {
                emptyList()
            }
        }
        assertEquals("E_Pvg2MFf3A", vaaluHit?.videoId)

        val aryaHit = SpotifyImporter.resolveByMetadata(
            title = "Uppenantha",
            artist = "KK, Devi Sri Prasad",
            album = "Arya 2",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(song("uppenantha1", "Uppenantha", "KK", album = "Aarya - 2"))
            } else {
                emptyList()
            }
        }
        assertEquals("uppenantha1", aryaHit?.videoId)
    }

    @Test
    fun `strips edition tags from album query and falls back to unalbumed video query with spaceless artist`() = runBlocking {
        val queries = TrackMatcher.spotifyQueries(
            TrackMatcher.Target(
                title = "Running Up That Hill (A Deal With God) - 2018 Remaster",
                artist = "Kate Bush",
                album = "Hounds of Love (2018 Remaster)",
            ),
        )
        assertEquals("running up that hill kate bush Hounds of Love", queries.first())

        val kateHit = SpotifyImporter.resolveByMetadata(
            title = "Running Up That Hill (A Deal With God) - 2018 Remaster",
            artist = "Kate Bush",
            album = "Hounds of Love (2018 Remaster)",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(
                    song("st123456789", "Running Up That Hill (A Deal With God)", "Kate Bush", album = "Stranger Things: Soundtrack from the Netflix Series, Season 4"),
                    song("D1Fw6CbGAX4", "Running Up That Hill (A Deal With God)", "Kate Bush", album = "Hounds Of Love"),
                )
            } else {
                emptyList()
            }
        }
        assertEquals("D1Fw6CbGAX4", kateHit?.videoId)

        val videoQueries = mutableListOf<String>()
        val unalbumedVideoHit = SpotifyImporter.resolveByMetadata(
            title = "Vaalu Kanuladaanaa",
            artist = "Unni Menon, A. M. Ratnam",
            album = "Premikula Roju",
        ) { query, filter ->
            if (filter == SearchFilter.VIDEOS) {
                videoQueries += query
                if ("Premikula Roju" !in query) {
                    listOf(song("SkTzT9HgpBg", "Vaalu Kanuladaanaa", "Unnimenon", duration = "5:10", isVideo = true))
                } else {
                    emptyList()
                }
            } else {
                emptyList()
            }
        }
        assertEquals("SkTzT9HgpBg", unalbumedVideoHit?.videoId)
        assertEquals(2, videoQueries.size)
    }

    @Test
    fun `matches favorite songs metadata fixtures including MONTAGEM XONADA and Telugu OST tracks`() = runBlocking {
        val mastaaru = SpotifyImporter.resolveByMetadata(
            title = "Mastaaru Mastaaru (From \"Sir\")(Telugu)",
            artist = "G. V. Prakash, Shweta Mohan",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(
                    song("E8RyxQjSOlE", "Vaa Vaathi", "G. V. Prakash Kumar, Shweta Mohan", album = "Vaathi"),
                    song("jauh7ao2jPU", "Mastaaru Mastaaru (feat. Dhanush & Samyuktha Menon)", "G. V. Prakash Kumar, Shweta Mohan", album = "Sir"),
                )
            } else {
                emptyList()
            }
        }
        assertEquals("jauh7ao2jPU", mastaaru?.videoId)

        val ohMyBaby = SpotifyImporter.resolveByMetadata(
            title = "Oh My Baby (From \"Guntur Kaaram\")(Telugu)",
            artist = "Thaman S, Shilpa Rao",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(song("HIybUl1PdD0", "Oh My Baby", "Thaman S, Shilpa Rao", album = "Guntur Kaaram"))
            } else {
                emptyList()
            }
        }
        assertEquals("HIybUl1PdD0", ohMyBaby?.videoId)

        val xonada = SpotifyImporter.resolveByMetadata(
            title = "MONTAGEM XONADA",
            artist = "MXZI, Dj Samir, DJ Javi26",
            album = "MONTAGEM XONADA",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(song("7QPlmURTu8o", "MONTAGEM XONADA", "MXZI, Dj Samir, DJ Javi26", album = "MONTAGEM XONADA"))
            } else {
                emptyList()
            }
        }
        assertEquals("7QPlmURTu8o", xonada?.videoId)
    }

    @Test
    fun `matches pre-release single movies, label compilations, composer credits, and doubled-vowel artist spelling`() = runBlocking {
        val dimaak = SpotifyImporter.resolveByMetadata(
            title = "Dimaak Kharaab - From \"Ismart Shankar\"",
            artist = "Saketh Komanduri, Keerthana Sharma",
            album = "Ismart Shankar",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(
                    song(
                        "Sjtd4qzCQBc",
                        "Dimaak Kharaab (feat. Nabha Natesh, Nidhhi Agerwal & Ram Pothineni)",
                        "Keerthana Sharma & Saketh",
                        album = "Dimaak Kharaab (From \"Ismart Shankar\")",
                    ),
                )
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

        val seeta = SpotifyImporter.resolveByMetadata(
            title = "Aa Seetadevi Navvula",
            artist = "Arijit Singh",
            album = "Rowdy Fellow",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(song("5ComdAuu5wQ", "Aa Seetadevi Navvula", "Arijit Singh", album = "Close To Heart Romantic Songs"))
            } else {
                emptyList()
            }
        }
        assertEquals("5ComdAuu5wQ", seeta?.videoId)

        val mantramo = SpotifyImporter.resolveByMetadata(
            title = "Ye Mantramo",
            artist = "Bobo Shashi",
            album = "Andala Rakshasi",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(
                    song("cov12345678", "Ye Mantramo (Cover)", "Other Singer", album = "Andala Rakshasi"),
                    song("jeRAribjMqU", "Ye Mantramo", "Radhan", album = "Andala Rakshasi"),
                )
            } else {
                emptyList()
            }
        }
        assertEquals("jeRAribjMqU", mantramo?.videoId)

        val genericThemeConflict = SpotifyImporter.resolveByMetadata(
            title = "Theme",
            artist = "Singer Name",
            album = "Leo",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(song("badtheme123", "Theme", "Composer Name", album = "Leo"))
            } else {
                emptyList()
            }
        }
        assertNull(genericThemeConflict)

        val ayudha = SpotifyImporter.resolveByMetadata(
            title = "Ayudha Pooja [TELUGU]",
            artist = "Kala Bhairava, Anirudh Ravichander, Ramajogayya Sastry",
            album = "Devara Part 1",
        ) { _, filter ->
            if (filter == SearchFilter.SONGS) {
                listOf(song("7czpp7TDJWg", "Ayudha Pooja", "Kaala Bhairava", album = "Devara Part 1 - Telugu"))
            } else {
                emptyList()
            }
        }
        assertEquals("7czpp7TDJWg", ayudha?.videoId)

        val track = SpotifyTrack(
            title = "Ayudha Pooja [TELUGU]",
            artist = "Kala Bhairava",
            durationMs = 175_000L,
            album = "Devara Part 1",
            id = "cache-test-id-1",
            imageUrl = null,
        )
        val pendingRow = SpotifyImporter.resolveRow(track)
        assertTrue(pendingRow.videoId.startsWith("sp:"))
        SpotifyImporter.storeMatch(track, song("7czpp7TDJWg", "Ayudha Pooja", "Kaala Bhairava", album = "Devara Part 1 - Telugu"))
        val cachedRow = SpotifyImporter.resolveRow(track)
        assertEquals("7czpp7TDJWg", cachedRow.videoId)
        assertEquals("spotify:track:cache-test-id-1", cachedRow.setVideoId)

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
    fun `visibleOrder prioritizes scrolled viewport rows without losing items`() {
        val songs = (0 until 40).map { i -> song("id$i", "Song $i", "Artist $i") }
        val topDown = songs.visibleOrder(SongSort.DEFAULT, query = null, anchorIndex = 0)
        assertEquals((0 until 40).toList(), topDown)

        val scrolled = songs.visibleOrder(SongSort.DEFAULT, query = null, anchorIndex = 30)
        assertEquals(40, scrolled.size)
        assertEquals((0 until 40).toSet(), scrolled.toSet())
        assertEquals(30, scrolled.first())
        assertTrue(scrolled.indexOf(35) < scrolled.indexOf(0))
        assertTrue(scrolled.indexOf(27) < scrolled.indexOf(5))

        val pageId = "spotify:playlist:scroll-test"
        DetailFilter.set(pageId, "Song")
        DetailFilter.setScrollPosition(pageId, 18)
        assertEquals("Song", DetailFilter.queries.value[pageId])
        assertEquals(18, DetailFilter.scrollPositions.value[pageId])
        DetailFilter.clear(pageId)
        assertNull(DetailFilter.queries.value[pageId])
        assertNull(DetailFilter.scrollPositions.value[pageId])
    }

    @Test
    fun `matchSpotifyRowsStreaming resolves page 1 before remaining pages complete`() = runBlocking {
        val page1 = (0..2).map { i ->
            SpotifyTrack(id = "t$i", title = "Track $i", artist = "Artist $i", durationMs = 180_000L, album = null, imageUrl = null)
        }
        val page2 = (3..4).map { i ->
            SpotifyTrack(id = "t$i", title = "Track $i", artist = "Artist $i", durationMs = 180_000L, album = null, imageUrl = null)
        }
        val tracksFlow = MutableStateFlow(page1)
        val fetchDone = MutableStateFlow(false)
        val matchedIndices = mutableSetOf<Int>()
        val page1Done = CompletableDeferred<Unit>()

        val job = launch {
            matchSpotifyRowsStreaming(
                tracksFlow = tracksFlow,
                fetchDone = fetchDone,
                parallelism = 2,
                order = { snapshot -> snapshot.indices.toList() },
                resolveTrack = { track -> song("yt-${track.id}", track.title, track.artist) },
            ) { index, _, _ ->
                synchronized(matchedIndices) {
                    matchedIndices += index
                    if (page1.indices.all { it in matchedIndices }) page1Done.complete(Unit)
                }
                true
            }
        }

        page1Done.await()
        assertFalse(fetchDone.value)
        assertEquals(setOf(0, 1, 2), synchronized(matchedIndices) { matchedIndices.toSet() })

        tracksFlow.value = page1 + page2
        fetchDone.value = true
        job.join()

        assertEquals(setOf(0, 1, 2, 3, 4), matchedIndices.toSet())
    }

    @Test
    fun `isFavoriteMusicPage does not hijack Spotify Favorite Songs playlists`() {
        val spotifyFavorite = DetailPage(
            browseId = "spotify:playlist:12345",
            title = "Favorite Songs",
            subtitle = "Hyperion",
            thumbnailUrl = "https://img.example/cover.jpg",
            songs = UiState.Loading,
            type = BrowseType.PLAYLIST,
        )
        assertFalse(spotifyFavorite.isFavoriteMusicPage())

        val spotifyLiked = DetailPage(
            browseId = "spotify:playlist:liked",
            title = "Liked Songs",
            subtitle = "You",
            thumbnailUrl = "https://img.example/liked.jpg",
            songs = UiState.Loading,
            type = BrowseType.PLAYLIST,
        )
        assertFalse(spotifyLiked.isFavoriteMusicPage())

        val ytLiked = DetailPage(
            browseId = YtMusicRepository.LIKED_MUSIC,
            title = "Favorite Songs",
            subtitle = "Auto playlist",
            thumbnailUrl = null,
            songs = UiState.Loading,
            type = BrowseType.PLAYLIST,
        )
        assertTrue(ytLiked.isFavoriteMusicPage())

        val vllm = DetailPage(
            browseId = "VLLM",
            title = "Liked Music",
            subtitle = "",
            thumbnailUrl = null,
            songs = UiState.Loading,
            type = BrowseType.PLAYLIST,
        )
        assertTrue(vllm.isFavoriteMusicPage())
    }
}
