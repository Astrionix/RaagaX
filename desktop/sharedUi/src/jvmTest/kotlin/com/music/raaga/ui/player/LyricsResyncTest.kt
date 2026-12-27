package com.music.raaga.ui.player

import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LyricsResyncTest {

    @Test
    fun showsResyncOnlyWhenSyncedScrolledAwayActiveLineOffscreenAndNotPicking() {
        assertTrue(
            shouldShowLyricsResync(
                isSynced = true,
                browsingByDrag = true,
                activeOnScreen = false,
                picking = false,
            ),
        )
    }

    @Test
    fun hidesResyncWhenUnsyncedActiveLineVisibleOrPicking() {
        assertFalse(shouldShowLyricsResync(isSynced = false, browsingByDrag = true, activeOnScreen = false, picking = false))
        assertFalse(shouldShowLyricsResync(isSynced = true, browsingByDrag = false, activeOnScreen = false, picking = false))
        assertFalse(shouldShowLyricsResync(isSynced = true, browsingByDrag = true, activeOnScreen = true, picking = false))
        assertFalse(shouldShowLyricsResync(isSynced = true, browsingByDrag = true, activeOnScreen = false, picking = true))
    }
}
