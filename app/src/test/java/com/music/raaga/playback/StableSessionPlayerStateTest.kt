package com.music.raaga.playback

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Test

class StableSessionPlayerStateTest {

    @Test
    fun `empty timeline clamps non-idle buffering state and clears isLoading`() {
        assertEquals(
            Player.STATE_IDLE to false,
            normalizeSessionState(
                timelineEmpty = true,
                rawPlaybackState = Player.STATE_BUFFERING,
                rawIsLoading = true,
            ),
        )
        assertEquals(
            Player.STATE_IDLE to false,
            normalizeSessionState(
                timelineEmpty = true,
                rawPlaybackState = Player.STATE_READY,
                rawIsLoading = true,
            ),
        )
    }

    @Test
    fun `idle and ended states always clear isLoading even with non-empty timeline`() {
        assertEquals(
            Player.STATE_IDLE to false,
            normalizeSessionState(
                timelineEmpty = false,
                rawPlaybackState = Player.STATE_IDLE,
                rawIsLoading = true,
            ),
        )
        assertEquals(
            Player.STATE_ENDED to false,
            normalizeSessionState(
                timelineEmpty = false,
                rawPlaybackState = Player.STATE_ENDED,
                rawIsLoading = true,
            ),
        )
        assertEquals(
            Player.STATE_ENDED to false,
            normalizeSessionState(
                timelineEmpty = true,
                rawPlaybackState = Player.STATE_ENDED,
                rawIsLoading = true,
            ),
        )
    }

    @Test
    fun `active non-empty playback preserves state and isLoading`() {
        assertEquals(
            Player.STATE_BUFFERING to true,
            normalizeSessionState(
                timelineEmpty = false,
                rawPlaybackState = Player.STATE_BUFFERING,
                rawIsLoading = true,
            ),
        )
        assertEquals(
            Player.STATE_READY to true,
            normalizeSessionState(
                timelineEmpty = false,
                rawPlaybackState = Player.STATE_READY,
                rawIsLoading = true,
            ),
        )
        assertEquals(
            Player.STATE_READY to false,
            normalizeSessionState(
                timelineEmpty = false,
                rawPlaybackState = Player.STATE_READY,
                rawIsLoading = false,
            ),
        )
    }
}
