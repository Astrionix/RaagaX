package com.music.raaga.data.sources

import com.music.raaga.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackMatcherBracketTitleTest {

    @Test
    fun parenthesisedTitleProducesQueriesAndCore() {
        val target = TrackMatcher.Target(title = "(Nice Dream)", artist = "Radiohead")
        val parts = TrackMatcher.parseTitle(target.title, target.artist)
        assertEquals(listOf("nice", "dream"), parts.words)
        assertEquals("nicedream", parts.core)
        assertTrue(TrackMatcher.queries(target).isNotEmpty())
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
            assertEquals("", TrackMatcher.parseTitle(raw, "Artist").core)
            assertTrue(TrackMatcher.queries(target).isEmpty())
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

    @Test
    fun refusesUncreditedCandidateForKnownArtistVideoTarget() {
        val uncredited = Song(videoId = "fake", title = "Kings & Queens", artist = "", thumbnailUrl = null, durationText = "2:40", albumName = "KIZZT")
        val credited = Song(videoId = "real", title = "Kings & Queens", artist = "Ava Max", thumbnailUrl = null, durationText = "2:43", albumName = "Heaven & Hell")
        val target = TrackMatcher.Target(title = "Kings & Queens", artist = "Ava Max", durationSec = 162, isVideo = true)

        assertNull(TrackMatcher.best(listOf(uncredited), target))
        assertNull(TrackMatcher.bestOfficialAudioForVideo(listOf(uncredited), target))
        assertEquals(credited, TrackMatcher.best(listOf(uncredited, credited), target))
        assertEquals(credited, TrackMatcher.bestOfficialAudioForVideo(listOf(uncredited, credited), target))
        assertTrue(TrackMatcher.matches(Song("x", "Clair de Lune", "Debussy", null), "Clair de Lune", ""))
        assertFalse(TrackMatcher.matches(Song("x", "Reverie", "Debussy", null), "Clair de Lune", ""))
    }
}
