package com.music.raaga.data.sources

import com.music.raaga.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression tests for titles written entirely inside brackets. */
class TrackMatcherBracketTitleTest {

    @Test
    fun parenthesisedTitleProducesQueriesAndCore() {
        val target = TrackMatcher.Target(title = "(Nice Dream)", artist = "Radiohead")
        val parts = TrackMatcher.parseTitle(target.title, target.artist)
        assertEquals(listOf("nice", "dream"), parts.words)
        assertEquals("nicedream", parts.core)
        assertTrue("Expected at least one search query for (Nice Dream)", TrackMatcher.queries(target).isNotEmpty())
    }

    @Test
    fun bracketedTitleSkipsPackagingAside() {
        val parts = TrackMatcher.parseTitle("(Nice Dream) (Official Video)", "Radiohead")
        assertEquals(listOf("nice", "dream"), parts.words)
        assertEquals("nicedream", parts.core)
    }

    @Test
    fun leadingRemasterAsideDoesNotHideBracketedTitle() {
        val parts = TrackMatcher.parseTitle("(Remastered 2009) (Nice Dream)", "Radiohead")
        assertEquals(listOf("nice", "dream"), parts.words)
        assertEquals("nicedream", parts.core)
    }

    @Test
    fun leadingFeaturingBracketDoesNotHideBracketedTitle() {
        val parts = TrackMatcher.parseTitle("(Feat. Drake) (Nice Dream)", "Radiohead")
        assertEquals(listOf("nice", "dream"), parts.words)
        assertEquals("nicedream", parts.core)
    }

    @Test
    fun nestedBracketsRestoreTitleOnce() {
        val parts = TrackMatcher.parseTitle("((Nice Dream))", "Radiohead")
        assertEquals(listOf("nice", "dream"), parts.words)
        assertEquals("nicedream", parts.core)
    }

    @Test
    fun unbalancedLeadingBracketStillRestoresTitle() {
        val parts = TrackMatcher.parseTitle("(Nice Dream", "Radiohead")
        assertEquals(listOf("nice", "dream"), parts.words)
        assertEquals("nicedream", parts.core)
    }

    @Test
    fun bracketedTitlePreservesSeparateVersionMarker() {
        val target = TrackMatcher.Target(title = "(Nice Dream) (Remix)", artist = "Radiohead")
        val parts = TrackMatcher.parseTitle(target.title, target.artist)
        assertEquals(listOf("nice", "dream"), parts.words)
        assertTrue("remix" in parts.versions)
        assertEquals("nice dream remix", TrackMatcher.searchableTitle(target.title, target.artist))

        val studio = Song(videoId = "s1", title = "Nice Dream", artist = "Radiohead", thumbnailUrl = null)
        assertNull(TrackMatcher.best(listOf(studio), target))
    }

    @Test
    fun artistDashPrefixWithBracketedTitleRestoresTitle() {
        val parts = TrackMatcher.parseTitle("Radiohead - (Nice Dream)", "Radiohead")
        assertEquals(listOf("nice", "dream"), parts.words)
        assertEquals("nicedream", parts.core)
    }

    @Test
    fun bracketedTitleFollowedByDashTakeKeepsTake() {
        val parts = TrackMatcher.parseTitle("(Nice Dream) - Live at Reading", "Radiohead")
        assertEquals(listOf("nice", "dream"), parts.words)
        assertTrue("live" in parts.versions)
    }

    @Test
    fun versionWordAloneInBracketsIsNotDuplicated() {
        val parts = TrackMatcher.parseTitle("(Live)", "Artist")
        assertEquals(listOf("live"), parts.words)
        assertEquals("live", parts.core)
        assertTrue("live" !in parts.versions)
        assertEquals("live", TrackMatcher.searchableTitle("(Live)", "Artist"))
    }

    @Test
    fun cjkBracketedTitleRestoresCjkCore() {
        val parts = TrackMatcher.parseTitle("「夜に駆ける」", "YOASOBI")
        assertEquals("夜に駆ける", parts.core)
        assertTrue(TrackMatcher.queries(TrackMatcher.Target("「夜に駆ける」", "YOASOBI")).isNotEmpty())
    }

    @Test
    fun purePackagingBracketsRemainEmpty() {
        val pureNoise = listOf(
            "(Official Video)",
            "[Official Audio]",
            "(Lyrics)",
            "[Explicit]",
            "(Remastered 2009)",
            "()",
            "[   ]",
        )
        for (raw in pureNoise) {
            val target = TrackMatcher.Target(title = raw, artist = "Artist")
            assertEquals("Expected empty core for $raw", "", TrackMatcher.parseTitle(raw, "Artist").core)
            assertTrue("Expected no queries for $raw", TrackMatcher.queries(target).isEmpty())
        }
    }

    @Test
    fun bestMatchesBracketedTargetAgainstPlainAndBracketedCandidates() {
        val target = TrackMatcher.Target(title = "(Nice Dream)", artist = "Radiohead", durationSec = 233)
        val plain = Song(videoId = "p1", title = "Nice Dream", artist = "Radiohead", thumbnailUrl = null, durationText = "3:53")
        val wrong = Song(videoId = "w1", title = "High and Dry", artist = "Radiohead", thumbnailUrl = null, durationText = "4:17")
        val picked = TrackMatcher.best(listOf(wrong, plain), target)
        assertEquals("p1", picked?.videoId)

        val plainTarget = TrackMatcher.Target(title = "Nice Dream", artist = "Radiohead", durationSec = 233)
        val bracketed = Song(videoId = "b1", title = "(Nice Dream)", artist = "Radiohead", thumbnailUrl = null, durationText = "3:53")
        assertEquals("b1", TrackMatcher.best(listOf(wrong, bracketed), plainTarget)?.videoId)
    }
}
