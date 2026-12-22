package com.music.raaga.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.music.raaga.ui.graphics.ColorUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverInkTest {

    @Test
    fun emptyCoverReturnsNull() {
        assertNull(coverInkStops(emptyList(), onDark = true))
        assertNull(coverInkStops(emptyList(), onDark = false))
    }

    @Test
    fun darkCoverLiftsWithoutWashingOutHue() {
        val deepEmerald = Color(0xFF062915)
        val lifted = readableCoverColor(deepEmerald, onDark = true)
        val lum = ColorUtils.calculateLuminance(lifted.toArgb())
        assertTrue("Expected luminance >= 0.27 on dark background, got $lum", lum >= 0.27)
        assertTrue(
            "Expected green channel to remain dominant over red and blue in $lifted",
            lifted.green > lifted.red && lifted.green > lifted.blue,
        )
    }

    @Test
    fun lightBackgroundDarkensBrightCovers() {
        val pastel = Color(0xFFFAF3C0)
        val darkened = readableCoverColor(pastel, onDark = false)
        val lum = ColorUtils.calculateLuminance(darkened.toArgb())
        assertTrue("Expected luminance <= 0.26 on light background, got $lum", lum <= 0.26)
    }

    @Test
    fun expandsSingleDualAndTriadSeedsIntoThreeStops() {
        val single = coverInkStops(listOf(Color(0xFF22D36B)), onDark = true)
        assertNotNull(single)
        assertEquals(3, single!!.size)

        val dual = coverInkStops(listOf(Color(0xFF1DB954), Color(0xFF64D2FF)), onDark = true)
        assertNotNull(dual)
        assertEquals(3, dual!!.size)

        val triad = coverInkStops(
            listOf(Color(0xFFFF375F), Color(0xFFBF5AF2), Color(0xFF64D2FF)),
            onDark = true,
        )
        assertNotNull(triad)
        assertEquals(3, triad!!.size)
    }
}
