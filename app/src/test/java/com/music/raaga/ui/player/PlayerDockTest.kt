package com.music.raaga.ui.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerDockTest {

    @Test
    fun openFractionHandlesUnmeasuredNaNAndClamping() {
        val dock = PlayerDock()
        assertEquals(0f, dock.openFraction(), 1e-4f)

        dock.sheetTravel = 1000f
        dock.sheetOffset = { Float.NaN }
        assertEquals(0f, dock.openFraction(), 1e-4f)

        dock.sheetOffset = { 250f }
        assertEquals(0.75f, dock.openFraction(), 1e-4f)

        dock.sheetOffset = { -50f }
        assertEquals(1f, dock.openFraction(), 1e-4f)

        dock.sheetOffset = { 1200f }
        assertEquals(0f, dock.openFraction(), 1e-4f)
    }

    @Test
    fun coversMiniArtRequiresAttachedAndOpenProgress() {
        val dock = PlayerDock().apply {
            sheetTravel = 1000f
            sheetOffset = { 500f }
        }
        assertFalse(dock.coversMiniArt)

        dock.attached = true
        assertTrue(dock.coversMiniArt)

        dock.sheetOffset = { 1000f }
        assertFalse(dock.coversMiniArt)
    }

    @Test
    fun sheetMotionDragPullAndResetWorkDeterministically() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val dock = PlayerDock().apply { sheetTravel = 800f }
            var shown = false
            val motion = PlayerSheetMotion(
                scope = scope,
                dock = dock,
                shown = { shown },
                setShown = { shown = it },
            )

            // Downward drag while closed is ignored.
            motion.drag(20f)
            assertFalse(shown)
            assertFalse(motion.holding)

            // Upward drag opens and holds at clamped offset.
            motion.drag(-120f)
            assertTrue(shown)
            assertTrue(motion.holding)
            assertEquals(680f, motion.position(), 1e-4f)
            assertEquals(680, motion.contentOffsetPx())

            // Reset clears held state and attachment flags cleanly.
            motion.onSheetGone()
            assertFalse(motion.holding)
            assertTrue(motion.position().isNaN())
            assertFalse(motion.laidOut)
        } finally {
            scope.cancel()
        }
    }
}
