package com.music.raaga.ui.components

import org.junit.Test
import kotlin.test.assertEquals

class SongSwipeActionTest {

    @Test
    fun defaultDirectionAddsToQueueOnStartToEndAndPlaysNextOnEndToStart() {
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
    fun swappedDirectionPlaysNextOnStartToEndAndAddsToQueueOnEndToStart() {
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
