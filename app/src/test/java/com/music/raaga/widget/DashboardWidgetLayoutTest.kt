package com.music.raaga.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardWidgetLayoutTest {

    @Test
    fun tallSamsungAndPocoPreserveFullProportions() {
        val m = DashboardWidgetLayout.compute(widthDp = 360f, heightDp = 188f)
        assertEquals(90f, m.coverDp, 0.01f)
        assertEquals(46f, m.playDp, 0.01f)
        assertEquals(44f, m.skipDp, 0.01f)
        assertEquals(17.5f, m.titleSp, 0.01f)
        assertEquals(13.5f, m.artistSp, 0.01f)
        assertTrue(2f * m.padVDp + m.topRowDp + m.rowGapDp + m.tileDp <= 188f)
    }

    @Test
    fun compactOnePlus15FitsCoverAndControlsWithoutClipping() {
        val m = DashboardWidgetLayout.compute(widthDp = 360f, heightDp = 163f)
        val totalHeight = 2f * m.padVDp + m.topRowDp + m.rowGapDp + m.tileDp
        assertTrue("Expected total height <= 163dp, got $totalHeight", totalHeight <= 163f)
        assertTrue("Cover (${m.coverDp}) must fit inside topRow (${m.topRowDp})", m.coverDp <= m.topRowDp)
        val rightColumn = (m.titleSp + m.artistSp) * 1.24f + 2f + m.controlsMarginTopDp + m.playDp
        assertTrue("Right column ($rightColumn) must fit inside topRow (${m.topRowDp})", rightColumn <= m.topRowDp + 0.01f)
        assertTrue("Expected circular play button >= 36dp, got ${m.playDp}", m.playDp >= 36f)
    }

    @Test
    fun shortCardWithLargeFontScaleStillFitsCleanly() {
        val m = DashboardWidgetLayout.compute(widthDp = 320f, heightDp = 145f, fontScale = 1.1f)
        val totalHeight = 2f * m.padVDp + m.topRowDp + m.rowGapDp + m.tileDp
        assertTrue("Expected total height <= 145dp, got $totalHeight", totalHeight <= 145f)
        assertTrue("Cover (${m.coverDp}) must fit inside topRow (${m.topRowDp})", m.coverDp <= m.topRowDp)
        assertTrue("Tile (${m.tileDp}) should remain visible", m.tileDp >= 38f)
    }

    @Test
    fun wideCardDoesNotStarveTopRow() {
        val m = DashboardWidgetLayout.compute(widthDp = 440f, heightDp = 160f)
        assertTrue("Cover (${m.coverDp}) must fit inside topRow (${m.topRowDp})", m.coverDp <= m.topRowDp)
        assertTrue("Play button (${m.playDp}) should stay >= 34dp", m.playDp >= 34f)
    }

    @Test
    fun resizedTallCardCapsCoverAndButtonsGracefully() {
        val m = DashboardWidgetLayout.compute(widthDp = 360f, heightDp = 260f)
        assertEquals(90f, m.coverDp, 0.01f)
        assertEquals(46f, m.playDp, 0.01f)
        assertEquals(44f, m.skipDp, 0.01f)
        assertTrue(m.tileDp <= 84f)
    }

    @Test
    fun cachedCoverIsNeverReusedAcrossDifferentTracks() {
        assertTrue(MediaWidgetDashboard.shouldReuseCachedCover("https://art/1", "https://art/1"))
        assertFalse(MediaWidgetDashboard.shouldReuseCachedCover("https://art/1", "https://art/2"))
        assertFalse(MediaWidgetDashboard.shouldReuseCachedCover("https://art/1", null))
        assertFalse(MediaWidgetDashboard.shouldReuseCachedCover(null, "https://art/1"))
    }
}
