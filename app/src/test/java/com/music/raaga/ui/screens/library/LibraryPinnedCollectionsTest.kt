package com.music.raaga.ui.screens.library

import com.music.raaga.data.YtMusicRepository
import com.music.raaga.data.model.ShelfItem
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryPinnedCollectionsTest {

    private fun playlist(id: String, title: String) = ShelfItem(
        title = title,
        subtitle = "Playlist",
        thumbnailUrl = null,
        videoId = null,
        browseId = id,
    )

    @Test
    fun `liked music pinned id never produces duplicate VLLM LazyRow key`() {
        val playlists = listOf(
            playlist(YtMusicRepository.LIKED_MUSIC, "Liked Music"),
            playlist("VLPL111", "Chill"),
            playlist("PL222", "Focus"),
        )
        val result = buildPinnedCollections(
            pinnedPlaylistIds = listOf(
                YtMusicRepository.LIKED_MUSIC,
                "LM",
                "VLPL111",
                "PL111",
                "VLPL222",
            ),
            playlists = playlists,
        )

        val ids = result.map { it.id }
        assertEquals(ids.distinct(), ids)
        assertEquals(listOf(YtMusicRepository.LIKED_MUSIC, "VLPL111", "VLPL222"), ids)
    }
}
