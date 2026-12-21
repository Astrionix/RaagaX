package com.music.raaga

import com.music.raaga.data.NetworkMonitor
import com.music.raaga.data.PlaylistCache
import com.music.raaga.data.model.ArtistRef
import com.music.raaga.data.model.BrowseType
import com.music.raaga.data.model.LibraryPage
import com.music.raaga.data.model.LibraryState
import com.music.raaga.data.model.Song
import com.music.raaga.data.model.UserPlaylist
import com.music.raaga.data.spotify.SpotifyPlaylist
import com.music.raaga.data.spotify.SpotifyProfile
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class OfflinePlaylistCacheTest {

    private lateinit var cacheDir: File

    @Before
    fun setUp() {
        cacheDir = Files.createTempDirectory("playlist_cache_test").toFile()
        PlaylistCache.initForTest(cacheDir)
        NetworkMonitor.setOfflineForTest(null)
    }

    @After
    fun tearDown() {
        NetworkMonitor.setOfflineForTest(null)
        cacheDir.deleteRecursively()
    }

    private fun sampleSongs(): List<Song> = listOf(
        Song(
            videoId = "trk_01",
            title = "Downloaded Song",
            artist = "Artist One",
            thumbnailUrl = "https://img.example/1.jpg",
            durationText = "3:45",
            artistId = "art_1",
            artists = listOf(ArtistRef("Artist One", "art_1")),
            albumId = "alb_1",
            albumName = "Album One",
            setVideoId = "set_1",
            trackNumber = 1,
            isExplicit = false,
        ),
        Song(
            videoId = "trk_02",
            title = "Cloud Only Song",
            artist = "Artist Two",
            thumbnailUrl = "https://img.example/2.jpg",
            durationText = "4:12",
            artistId = "art_2",
            artists = listOf(ArtistRef("Artist Two", "art_2")),
            albumId = "alb_2",
            albumName = "Album Two",
            setVideoId = "set_2",
            trackNumber = 2,
            isExplicit = true,
        ),
    )

    @Test
    fun `cold start in airplane mode restores playlists and ordered track metadata`() = runBlocking {
        val scope = "acc_1"
        val playlists = listOf(
            UserPlaylist("PL_100", "Road Trip", "2 songs", "https://img.example/pl100.jpg"),
            UserPlaylist("PL_200", "Late Night", "1 song", null),
        )
        PlaylistCache.savePlaylists(scope, playlists)
        PlaylistCache.saveOwnedFlag(scope, "VLPL_100", owned = true)
        PlaylistCache.saveLibraryPage(
            listenerKey = scope,
            page = LibraryPage(
                likedSongs = sampleSongs().take(1),
                librarySongs = emptyList(),
                shelves = emptyList(),
            ),
            ownedMap = mapOf("VLPL_100" to true),
        )
        PlaylistCache.savePlaylistDetail(
            listenerKey = scope,
            browseId = "VLPL_100",
            title = "Road Trip",
            subtitle = "You • 2 songs",
            thumbnailUrl = "https://img.example/pl100.jpg",
            type = BrowseType.PLAYLIST,
            songs = sampleSongs(),
            description = "Weekend mix",
            owned = true,
            library = LibraryState("PL_100", saved = true),
        )

        // Simulate process restart in airplane mode by re-binding a fresh init over disk state.
        PlaylistCache.initForTest(cacheDir)
        NetworkMonitor.setOfflineForTest(true)

        val snapshot = PlaylistCache.getLibrarySnapshotBlocking(scope)
        assertNotNull(snapshot)
        assertEquals(listOf("PL_100", "PL_200"), snapshot!!.playlists.map { it.playlistId })
        assertEquals(true, snapshot.ownedMap["VLPL_100"])
        assertEquals(listOf("trk_01"), snapshot.likedSongs.map { it.videoId })

        val detail = PlaylistCache.getPlaylistDetailBlocking(scope, "VLPL_100")
        assertNotNull(detail)
        assertEquals("Road Trip", detail!!.title)
        assertEquals("Weekend mix", detail.description)
        assertEquals(true, detail.owned)
        assertEquals(true, detail.library?.saved)
        val restored = detail.toSongs()
        assertEquals(listOf("trk_01", "trk_02"), restored.map { it.videoId })
        assertEquals("Album One", restored[0].albumName)
        assertEquals("3:45", restored[0].durationText)
        assertEquals("https://img.example/2.jpg", restored[1].thumbnailUrl)
        assertEquals(2, restored[1].trackNumber)
        assertEquals(true, restored[1].isExplicit)
    }

    @Test
    fun `empty or failed network responses never wipe cached playlists or songs`() = runBlocking {
        val scope = "acc_2"
        PlaylistCache.savePlaylists(
            scope,
            listOf(UserPlaylist("PL_1", "Saved Mix", "2 tracks", null)),
        )
        PlaylistCache.savePlaylistDetail(
            listenerKey = scope,
            browseId = "VLPL_1",
            title = "Saved Mix",
            subtitle = "Curated",
            thumbnailUrl = "https://img.example/pl1.jpg",
            type = BrowseType.PLAYLIST,
            songs = sampleSongs(),
        )

        // Simulate empty/failed refreshes with allowEmpty = false.
        PlaylistCache.savePlaylists(scope, emptyList(), allowEmpty = false)
        PlaylistCache.saveLibraryPage(
            scope,
            LibraryPage(
                likedSongs = emptyList(),
                librarySongs = emptyList(),
                shelves = emptyList(),
            ),
        )
        PlaylistCache.savePlaylistDetail(
            listenerKey = scope,
            browseId = "VLPL_1",
            title = "Saved Mix",
            subtitle = "",
            thumbnailUrl = null,
            type = BrowseType.PLAYLIST,
            songs = emptyList(),
            allowEmptyReplace = false,
        )

        val snapshot = PlaylistCache.getLibrarySnapshot(scope)
        val detail = PlaylistCache.getPlaylistDetail(scope, "VLPL_1")
        assertEquals(1, snapshot?.playlists?.size)
        assertEquals(2, detail?.songs?.size)
        assertEquals(listOf("trk_01", "trk_02"), detail?.toSongs()?.map { it.videoId })
    }

    @Test
    fun `empty cache under airplane mode returns null safely without error`() = runBlocking {
        val emptyDir = Files.createTempDirectory("empty_playlist_cache").toFile()
        try {
            PlaylistCache.initForTest(emptyDir)
            NetworkMonitor.setOfflineForTest(true)

            assertNull(PlaylistCache.getLibrarySnapshotBlocking("guest"))
            assertNull(PlaylistCache.getPlaylistDetail("guest", "VLPL_MISSING"))
            assertNull(PlaylistCache.getSpotifyStateBlocking())
        } finally {
            emptyDir.deleteRecursively()
        }
    }

    @Test
    fun `partial refresh enriches missing track metadata and rename updates both caches`() = runBlocking {
        val scope = "acc_3"
        PlaylistCache.savePlaylists(scope, listOf(UserPlaylist("PL_9", "Old Name", "2 tracks", null)))
        PlaylistCache.savePlaylistDetail(
            listenerKey = scope,
            browseId = "VLPL_9",
            title = "Old Name",
            subtitle = "Owner",
            thumbnailUrl = "https://img.example/cover.jpg",
            type = BrowseType.PLAYLIST,
            songs = sampleSongs(),
        )

        // Refresh returns sparser track payload (no durationText/albumName on first track).
        PlaylistCache.savePlaylistDetail(
            listenerKey = scope,
            browseId = "VLPL_9",
            title = "Old Name",
            subtitle = "Owner",
            thumbnailUrl = null,
            type = BrowseType.PLAYLIST,
            songs = listOf(
                Song(
                    videoId = "trk_01",
                    title = "Downloaded Song",
                    artist = "Artist One",
                    thumbnailUrl = null,
                ),
            ),
        )
        PlaylistCache.renameCachedPlaylist(scope, "VLPL_9", "New Name")

        val renamedSummary = PlaylistCache.getLibrarySnapshot(scope)?.playlists?.single()
        val detail = PlaylistCache.getPlaylistDetail(scope, "VLPL_9")!!
        assertEquals("New Name", renamedSummary?.title)
        assertEquals("New Name", detail.title)
        assertEquals("3:45", detail.toSongs().single().durationText)
        assertEquals("Album One", detail.toSongs().single().albumName)
        assertEquals("https://img.example/cover.jpg", detail.thumbnailUrl)
    }

    @Test
    fun `spotify playlists persist across restart and reject empty overwrite`() = runBlocking {
        val profile = SpotifyProfile("sp_1", "Listener", "https://img.example/u.jpg", "US")
        val spotifyPlaylists = listOf(SpotifyPlaylist("sp_pl_1", "Spotify Favorites", "Listener", null, "sp_1"))
        PlaylistCache.saveSpotifyState(profile, spotifyPlaylists)
        PlaylistCache.saveSpotifyState(profile, emptyList(), allowEmptyPlaylists = false)

        PlaylistCache.initForTest(cacheDir)
        NetworkMonitor.setOfflineForTest(true)

        val restored = PlaylistCache.getSpotifyStateBlocking()
        assertNotNull(restored)
        assertEquals("sp_1", restored!!.profileId)
        assertEquals(listOf("sp_pl_1"), restored.playlists.map { it.id })
    }
}
