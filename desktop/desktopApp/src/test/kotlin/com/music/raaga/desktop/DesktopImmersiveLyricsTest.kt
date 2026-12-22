package com.music.raaga.desktop

import com.music.raaga.data.lyrics.LyricLine
import com.music.raaga.data.lyrics.LyricWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopImmersiveLyricsTest {
    @Test
    fun hasStageSyncedTimingsDetectsSyncedVersusPlain() {
        val plain = listOf(LyricLine(0L, "First"), LyricLine(0L, "Second"))
        assertFalse(hasStageSyncedTimings(plain))

        val synced = listOf(LyricLine(1200L, "First"), LyricLine(4500L, "Second"))
        assertTrue(hasStageSyncedTimings(synced))
    }

    @Test
    fun activeStageLineAndWordTrackPlayheadWithLead() {
        val lines = listOf(
            LyricLine(
                timeMs = 1000L,
                text = "Hello world",
                words = listOf(
                    LyricWord(1000L, 1400L, "Hello "),
                    LyricWord(1400L, 2000L, "world"),
                ),
            ),
            LyricLine(timeMs = 3000L, text = "Next line"),
        )
        assertEquals(-1, activeStageLineIndex(lines, 500L))
        assertEquals(0, activeStageLineIndex(lines, 1200L))
        assertEquals(0, activeStageWordIndex(lines[0], 1100L))
        assertEquals(1, activeStageWordIndex(lines[0], 1450L))
        assertEquals(1, activeStageLineIndex(lines, 2900L))
    }
}
