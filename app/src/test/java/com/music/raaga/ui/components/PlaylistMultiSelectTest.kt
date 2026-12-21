package com.music.raaga.ui.components

import com.music.raaga.data.model.UserPlaylist
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistMultiSelectTest {

    private fun playlist(id: String, title: String) = UserPlaylist(
        playlistId = id,
        title = title,
        subtitle = "Playlist",
        thumbnailUrl = null,
    )

    @Test
    fun `togglePlaylistSelection adds and removes without disturbing others`() {
        var selected = setOf<String>()
        selected = togglePlaylistSelection(selected, "PL1")
        assertEquals(setOf("PL1"), selected)

        selected = togglePlaylistSelection(selected, "spotify:playlist:abc")
        assertEquals(setOf("PL1", "spotify:playlist:abc"), selected)

        selected = togglePlaylistSelection(selected, "PL1")
        assertEquals(setOf("spotify:playlist:abc"), selected)
    }

    @Test
    fun `resolveSelectedPlaylists preserves sorted order and skips missing ids`() {
        val sorted = listOf(
            playlist("pinned", "Workout"),
            playlist("PL2", "Drive"),
            playlist("spotify:playlist:s1", "Late Night"),
        )
        val resolved = resolveSelectedPlaylists(
            sortedPlaylists = sorted,
            selectedIds = setOf("spotify:playlist:s1", "pinned", "removed"),
        )
        assertEquals(listOf("pinned", "spotify:playlist:s1"), resolved.map { it.playlistId })
        assertEquals(emptyList<UserPlaylist>(), resolveSelectedPlaylists(sorted, emptySet()))
    }

    @Test
    fun `formatAddToPlaylistsButtonLabel formats zero singular and plural counts`() {
        assertEquals("Select playlists", formatAddToPlaylistsButtonLabel(0))
        assertEquals("Add to 1 playlist", formatAddToPlaylistsButtonLabel(1))
        assertEquals("Add to 4 playlists", formatAddToPlaylistsButtonLabel(4))
    }

    @Test
    fun `formatMultiPlaylistAddNotice handles single song single playlist cases`() {
        assertEquals(
            "Added to playlist",
            formatMultiPlaylistAddNotice(1, 1, "Focus", added = 1, alreadyThere = 0, failed = 0, unmatched = 0),
        )
        assertEquals(
            "Already in playlist",
            formatMultiPlaylistAddNotice(1, 1, "Focus", added = 0, alreadyThere = 1, failed = 0, unmatched = 0),
        )
        assertEquals(
            "Track wasn't found on Spotify",
            formatMultiPlaylistAddNotice(1, 1, "Spotify Mix", added = 0, alreadyThere = 0, failed = 0, unmatched = 1),
        )
        assertEquals(
            "Couldn't add to Focus",
            formatMultiPlaylistAddNotice(1, 1, "Focus", added = 0, alreadyThere = 0, failed = 1, unmatched = 0),
        )
    }

    @Test
    fun `formatMultiPlaylistAddNotice handles multiple songs single playlist cases`() {
        assertEquals(
            "Added 3 songs to Focus",
            formatMultiPlaylistAddNotice(3, 1, "Focus", added = 3, alreadyThere = 0, failed = 0, unmatched = 0),
        )
        assertEquals(
            "Added 2 songs to Focus (1 already in playlist)",
            formatMultiPlaylistAddNotice(3, 1, "Focus", added = 2, alreadyThere = 1, failed = 0, unmatched = 0),
        )
        assertEquals(
            "All selected songs are already in Focus",
            formatMultiPlaylistAddNotice(3, 1, "Focus", added = 0, alreadyThere = 3, failed = 0, unmatched = 0),
        )
    }

    @Test
    fun `formatMultiPlaylistAddNotice handles single song multiple playlists cases`() {
        assertEquals(
            "Added to 3 playlists",
            formatMultiPlaylistAddNotice(1, 3, null, added = 3, alreadyThere = 0, failed = 0, unmatched = 0),
        )
        assertEquals(
            "Added to 2 playlists (1 already had it, 1 failed)",
            formatMultiPlaylistAddNotice(1, 4, null, added = 2, alreadyThere = 1, failed = 1, unmatched = 0),
        )
        assertEquals(
            "Already in all 3 playlists",
            formatMultiPlaylistAddNotice(1, 3, null, added = 0, alreadyThere = 3, failed = 0, unmatched = 0),
        )
        assertEquals(
            "Track wasn't found on Spotify",
            formatMultiPlaylistAddNotice(1, 2, null, added = 0, alreadyThere = 0, failed = 0, unmatched = 2),
        )
    }

    @Test
    fun `formatMultiPlaylistAddNotice handles multiple songs multiple playlists cases`() {
        assertEquals(
            "Added 2 songs to 3 playlists",
            formatMultiPlaylistAddNotice(2, 3, null, added = 6, alreadyThere = 0, failed = 0, unmatched = 0),
        )
        assertEquals(
            "Added 4 tracks across 3 playlists (1 already there, 1 not on Spotify)",
            formatMultiPlaylistAddNotice(2, 3, null, added = 4, alreadyThere = 1, failed = 0, unmatched = 1),
        )
        assertEquals(
            "All selected songs are already in all 2 playlists",
            formatMultiPlaylistAddNotice(2, 2, null, added = 0, alreadyThere = 4, failed = 0, unmatched = 0),
        )
    }
}
