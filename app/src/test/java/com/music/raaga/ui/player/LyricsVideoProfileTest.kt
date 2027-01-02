package com.music.raaga.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [LyricsVideoProfileSelector]. */
class LyricsVideoProfileTest {

    @Test
    fun `high end encoder gets 60fps then 30fps then 720p fallback`() {
        val caps = AvcEncoderCaps(
            maxWidth = 3840,
            maxHeight = 2160,
            maxFrameRate = 60,
            maxBitrate = 20_000_000,
        )
        val ladder = LyricsVideoProfileSelector.buildFallbackLadder(1080, 1920, caps)
        assertEquals(
            listOf(
                LyricsVideoExportProfile(1080, 1920, 60, 10_000_000),
                LyricsVideoExportProfile(1080, 1920, 30, 6_000_000),
                LyricsVideoExportProfile(720, 1280, 30, 3_500_000),
            ),
            ladder,
        )
    }

    @Test
    fun `android 10 encoder capped at 30fps and 6mbps never requests 60fps or 10mbps`() {
        val caps = AvcEncoderCaps(
            maxWidth = 1920,
            maxHeight = 1920,
            maxFrameRate = 30,
            maxBitrate = 6_000_000,
        )
        val ladder = LyricsVideoProfileSelector.buildFallbackLadder(1080, 1920, caps)
        assertTrue(ladder.all { it.frameRate <= 30 })
        assertTrue(ladder.all { it.bitrate <= 6_000_000 })
        assertEquals(
            listOf(
                LyricsVideoExportProfile(1080, 1920, 30, 6_000_000),
                LyricsVideoExportProfile(720, 1280, 30, 3_500_000),
            ),
            ladder,
        )
    }

    @Test
    fun `encoder with 720p limit downscales portrait card preserving aspect ratio`() {
        val caps = AvcEncoderCaps(
            maxWidth = 720,
            maxHeight = 1280,
            maxFrameRate = 30,
            maxBitrate = 4_000_000,
        )
        val ladder = LyricsVideoProfileSelector.buildFallbackLadder(1080, 1920, caps)
        assertEquals(
            listOf(
                LyricsVideoExportProfile(720, 1280, 30, 4_000_000),
                LyricsVideoExportProfile(720, 1280, 30, 3_500_000),
            ),
            ladder,
        )
    }

    @Test
    fun `odd and degenerate dimensions are rounded to safe even sizes`() {
        val ladder = LyricsVideoProfileSelector.buildFallbackLadder(1081, 1337, caps = null)
        assertTrue(ladder.isNotEmpty())
        assertTrue(ladder.all { it.width % 2 == 0 && it.height % 2 == 0 })
        assertEquals(1080, ladder.first().width)
        assertEquals(1336, ladder.first().height)

        val tiny = LyricsVideoProfileSelector.buildFallbackLadder(0, -50, caps = null)
        assertTrue(tiny.all { it.width >= 16 && it.height >= 16 })
        assertTrue(tiny.all { it.width % 2 == 0 && it.height % 2 == 0 })
    }

    @Test
    fun `null encoder caps still produce full descending fallback ladder`() {
        val ladder = LyricsVideoProfileSelector.buildFallbackLadder(1080, 1920, caps = null)
        assertEquals(3, ladder.size)
        assertEquals(60, ladder[0].frameRate)
        assertEquals(30, ladder[1].frameRate)
        assertEquals(720, ladder[2].width)
        assertEquals(1280, ladder[2].height)
    }

    @Test
    fun `landscape card uses landscape fallback bounds`() {
        val ladder = LyricsVideoProfileSelector.buildFallbackLadder(1920, 1080, caps = null)
        assertEquals(1280, ladder.last().width)
        assertEquals(720, ladder.last().height)
    }

    @Test
    fun `fitWithin never upscales smaller frames`() {
        assertEquals(540 to 960, LyricsVideoProfileSelector.fitWithin(540, 960, 720, 1280))
    }

    @Test
    fun `duplicate profiles are eliminated when dimensions and caps already match`() {
        val caps = AvcEncoderCaps(
            maxWidth = 720,
            maxHeight = 1280,
            maxFrameRate = 30,
            maxBitrate = 2_000_000,
        )
        val ladder = LyricsVideoProfileSelector.buildFallbackLadder(720, 1280, caps)
        assertEquals(listOf(LyricsVideoExportProfile(720, 1280, 30, 2_000_000)), ladder)
    }

    @Test
    fun `landscape ordered encoder bounds do not shrink rotated portrait card`() {
        val caps = AvcEncoderCaps(
            maxWidth = 1920,
            maxHeight = 1080,
            maxFrameRate = 30,
            maxBitrate = 8_000_000,
        )
        val ladder = LyricsVideoProfileSelector.buildFallbackLadder(1080, 1920, caps)
        assertEquals(1080, ladder.first().width)
        assertEquals(1920, ladder.first().height)
        assertEquals(30, ladder.first().frameRate)
        assertEquals(8_000_000, ladder.first().bitrate)
    }

    @Test
    fun `evenAtLeast rounds odd and below minimum values without recursion`() {
        assertEquals(16, LyricsVideoProfileSelector.evenAtLeast(0, 16))
        assertEquals(16, LyricsVideoProfileSelector.evenAtLeast(16, 16))
        assertEquals(16, LyricsVideoProfileSelector.evenAtLeast(17, 16))
        assertEquals(18, LyricsVideoProfileSelector.evenAtLeast(15, 17))
        assertEquals(18, LyricsVideoProfileSelector.evenAtLeast(18, 17))
        assertEquals(1080, LyricsVideoProfileSelector.evenAtLeast(1081, 16))
    }
}
