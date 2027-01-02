package com.music.raaga.data.lyrics

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class GeniusMatchTest {

    private fun hit(title: String, artist: String) =
        JsonObject(mapOf("title" to JsonPrimitive(title), "artist_names" to JsonPrimitive(artist)))

    private fun match(title: String, artist: String, vararg hits: JsonObject) =
        Genius.bestMatch(hits.toList(), title, artist)

    @Test
    fun theSameTitleByAnotherArtistIsRejected() {
        assertNull(match("Rainfall", "Robbins Island Music Group", hit("Rainfall", "Stormzy (Ft. Tiana Major9)")))
    }

    @Test
    fun anotherSongByTheSameArtistIsRejected() {
        assertNull(match("Hello", "Adele", hit("Skyfall", "Adele")))
    }

    @Test
    fun aBlankTitleOrArtistOnTheHitMatchesNothing() {
        assertNull(match("Hello", "Adele", hit("", "Adele")))
        assertNull(match("Hello", "Adele", hit("Hello", "")))
        assertNull(match("Hello", "", hit("", "Adele")))
    }

    @Test
    fun theRightArtistWrittenDifferentlyIsAccepted() {
        assertNotNull(match("Umbrella", "Rihanna", hit("Umbrella", "Rihanna (Ft. JAY-Z)")))
        assertNotNull(match("Perfect Duet", "Ed Sheeran, Beyoncé", hit("Perfect Duet", "Ed Sheeran & Beyonce")))
        assertNotNull(match("The Boxer", "Simon and Garfunkel", hit("The Boxer", "Simon & Garfunkel")))
        assertNotNull(match("99 Problems", "Jay Z", hit("99 Problems", "JAY-Z")))
    }

    @Test
    fun theRightTitleWrittenDifferentlyIsAccepted() {
        assertNotNull(match("Don't Stop Me Now", "Queen", hit("Don’t Stop Me Now", "Queen")))
        assertNotNull(match("Don t Stop Me Now", "Queen", hit("Don’t Stop Me Now", "Queen")))
        assertNotNull(match("Hoppipolla", "Sigur Rós", hit("Hoppípolla", "Sigur Rós")))
    }

    @Test
    fun anUnknownArtistStillMatchesOnTheTitle() {
        val right = hit("Hello", "Adele")
        assertEquals(right, match("Hello", "", hit("Skyfall", "Adele"), right))
    }
}
