package com.music.raaga.widget

import com.music.raaga.data.model.HomeShelf
import com.music.raaga.data.model.ShelfItem
import com.music.raaga.data.model.Song
import com.music.raaga.data.model.UserPlaylist
import com.music.raaga.data.spotify.LocalPlaylist
import com.music.raaga.data.spotify.SpotifyPlaylist
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetShortcutResolverTest {

    @Test
    fun `pinned playlists come first followed by recent home shelves then library and local`() {
        val result = WidgetShortcutResolver.resolve(
            pinnedIds = listOf("VLpin1", "local:playlist:mix1"),
            homeShelves = listOf(
                HomeShelf(
                    title = "Recently played",
                    items = listOf(
                        ShelfItem("Artist Skip", "", "https://a/img", videoId = null, browseId = "UCartist123"),
                        ShelfItem("Recent Mix", "", "https://r/1", videoId = null, browseId = "VLrecent1"),
                    ),
                ),
            ),
            libraryShelves = emptyList(),
            userPlaylists = listOf(
                UserPlaylist("pin1", "Pinned One", subtitle = "", thumbnailUrl = "https://p/1"),
                UserPlaylist("lib1", "Library One", subtitle = "", thumbnailUrl = "https://l/1"),
                UserPlaylist("lib2", "Library Two", subtitle = "", thumbnailUrl = "https://l/2"),
                UserPlaylist("lib3", "Library Three", subtitle = "", thumbnailUrl = "https://l/3"),
            ),
            localPlaylists = listOf(
                LocalPlaylist(
                    id = "mix1",
                    title = "Local Mix",
                    songs = listOf(Song("v1", "S1", "A1", thumbnailUrl = "https://loc/1")),
                ),
            ),
            spotifyPlaylists = listOf(
                SpotifyPlaylist("sp1", "Spotify Favs", owner = null, imageUrl = "https://sp/1"),
            ),
        )

        assertEquals(5, result.size)
        assertEquals(
            listOf("VLpin1", "local:playlist:mix1", "VLrecent1", "VLlib1", "VLlib2"),
            result.map { it.browseId },
        )
        assertEquals("https://loc/1", result[1].thumbnailUrl)
    }

    @Test
    fun `deduplicates VL prefix variants and falls back to detail artwork lookup`() {
        val result = WidgetShortcutResolver.resolve(
            pinnedIds = listOf("pinA", "VLpinA"),
            homeShelves = emptyList(),
            libraryShelves = emptyList(),
            userPlaylists = listOf(UserPlaylist("pinA", "Pin A", subtitle = "", thumbnailUrl = null)),
            localPlaylists = emptyList(),
            spotifyPlaylists = emptyList(),
            detailArtworkLookup = { id -> if (id.contains("pinA")) "https://detail/pinA" else null },
        )

        assertEquals(1, result.size)
        assertEquals("https://detail/pinA", result[0].thumbnailUrl)
    }

    @Test
    fun `fills remaining slots with Liked Songs and resolves pinned titles from detail cache`() {
        val result = WidgetShortcutResolver.resolve(
            pinnedIds = listOf("VLcustomPin"),
            homeShelves = emptyList(),
            libraryShelves = emptyList(),
            userPlaylists = emptyList(),
            localPlaylists = emptyList(),
            spotifyPlaylists = emptyList(),
            detailArtworkLookup = { if (it == "VLcustomPin") "https://detail/art" else null },
            detailTitleLookup = { if (it == "VLcustomPin") "Late Night Mix" else null },
            likedArtworkUrl = "https://liked/art",
        )

        assertEquals(2, result.size)
        assertEquals("Late Night Mix", result[0].title)
        assertEquals("VLLM", result[1].browseId)
        assertEquals("Liked Songs", result[1].title)
        assertEquals("https://liked/art", result[1].thumbnailUrl)
    }
}
