package com.music.raaga

import com.music.raaga.data.LocalMediaRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LocalTrackArtworkTest {

    @Test
    fun artwork_isReadOffTheTrackItself() {
        assertEquals(
            "content://media/external/audio/media/2787/albumart",
            LocalMediaRepository.trackArtworkUrl("content://media/external/audio/media/2787"),
        )
    }

    @Test
    fun tracksOfOneUntaggedFolder_keepTheirOwnCovers() {
        assertNotEquals(
            LocalMediaRepository.trackArtworkUrl("content://media/external/audio/media/2787"),
            LocalMediaRepository.trackArtworkUrl("content://media/external/audio/media/2799"),
        )
    }
}
