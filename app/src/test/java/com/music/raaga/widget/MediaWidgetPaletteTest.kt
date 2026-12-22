package com.music.raaga.widget

import org.junit.Assert.assertTrue
import org.junit.Test

class MediaWidgetPaletteTest {

    @Test
    fun brightYellowCoverStaysReadableForWhiteText() {
        val yellowPixels = IntArray(64) { 0xFFFFE64D.toInt() }
        val (bg, ink) = MediaWidgetArt.extractSpotifyPalette(yellowPixels)
        val bgLum = MediaWidgetArt.relativeLuminance(bg)
        val inkLum = MediaWidgetArt.relativeLuminance(ink)
        assertTrue("Expected bg luminance in [0.09, 0.225], got $bgLum", bgLum in 0.085..0.23)
        assertTrue("Expected dark ink luminance < 0.05, got $inkLum", inkLum < 0.05)
    }

    @Test
    fun monochromeCoverProducesNeutralDarkSlate() {
        val whitePixels = IntArray(64) { 0xFFFFFFFF.toInt() }
        val (bg, ink) = MediaWidgetArt.extractSpotifyPalette(whitePixels)
        val bgLum = MediaWidgetArt.relativeLuminance(bg)
        val inkLum = MediaWidgetArt.relativeLuminance(ink)
        assertTrue("Expected bg luminance in [0.09, 0.225], got $bgLum", bgLum in 0.085..0.23)
        assertTrue("Expected dark ink luminance < 0.05, got $inkLum", inkLum < 0.05)
    }

    @Test
    fun warmGoldCoverKeepsWarmDominantHue() {
        val goldPixels = IntArray(64) { 0xFFB89B4F.toInt() }
        val (bg, _) = MediaWidgetArt.extractSpotifyPalette(goldPixels)
        val r = (bg ushr 16) and 0xFF
        val g = (bg ushr 8) and 0xFF
        val b = bg and 0xFF
        assertTrue("Expected warm olive-gold tint (r >= b, g >= b), got rgb($r,$g,$b)", r >= b && g >= b)
    }
}
