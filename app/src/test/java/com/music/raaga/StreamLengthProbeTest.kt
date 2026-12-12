package com.music.raaga

import com.music.raaga.data.sources.StreamLengthProbe
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamLengthProbeTest {
    @Test
    fun `preview under full row is too short`() {
        val preview = 30L * 128_000 / 8
        assertTrue(StreamLengthProbe.tooShort(preview, lossless = false, kbps = 320, expectedSec = 210))
        assertTrue(StreamLengthProbe.tooShort(preview, lossless = true, kbps = null, expectedSec = 210))
    }

    @Test
    fun `full file is kept`() {
        assertFalse(StreamLengthProbe.tooShort(210L * 96_000 / 8, lossless = false, kbps = 320, expectedSec = 210))
        assertFalse(StreamLengthProbe.tooShort(210L * 800_000 / 8, lossless = true, kbps = null, expectedSec = 210))
    }

    @Test
    fun `unmeasured is not short`() {
        assertFalse(StreamLengthProbe.tooShort(0, lossless = false, kbps = null, expectedSec = 210))
        assertFalse(StreamLengthProbe.tooShort(1_000_000, lossless = false, kbps = null, expectedSec = 0))
    }
}
