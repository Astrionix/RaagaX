package com.music.raaga.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class SongSwipeActionTest {

    @Test
    fun `default direction adds to queue on start to end and plays next on end to start`() {
        assertEquals(
            SongSwipeAction.ADD_TO_QUEUE,
            resolveSongSwipeAction(startToEnd = true, swipeToPlayNext = false),
        )
        assertEquals(
            SongSwipeAction.PLAY_NEXT,
            resolveSongSwipeAction(startToEnd = false, swipeToPlayNext = false),
        )
    }

    @Test
    fun `swapped direction plays next on start to end and adds to queue on end to start`() {
        assertEquals(
            SongSwipeAction.PLAY_NEXT,
            resolveSongSwipeAction(startToEnd = true, swipeToPlayNext = true),
        )
        assertEquals(
            SongSwipeAction.ADD_TO_QUEUE,
            resolveSongSwipeAction(startToEnd = false, swipeToPlayNext = true),
        )
    }
}
