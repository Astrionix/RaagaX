package com.music.raaga.data.lyrics

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GeniusMatchTest {

    private fun hit(title: String, artist: String) =
        JsonObject(mapOf("title" to JsonPrimitive(title), "artist_names" to JsonPrimitive(artist)))

    private fun match(title: String, artist: String, vararg hits: JsonObject) =
        Genius.bestMatch(hits.toList(), title, artist)

    @Test
    fun `the same title by another artist is rejected`() {
        assertNull(match("Rainfall", "Robbins Island Music Group", hit("Rainfall", "Stormzy (Ft. Tiana Major9)")))
    }

    @Test
    fun `another song by the same artist is rejected`() {
        assertNull(match("Hello", "Adele", hit("Skyfall", "Adele")))
    }

    @Test
    fun `a blank title or artist on the hit matches nothing`() {
        assertNull(match("Hello", "Adele", hit("", "Adele")))
        assertNull(match("Hello", "Adele", hit("Hello", "")))
        assertNull(match("Hello", "", hit("", "Adele")))
    }

    @Test
    fun `the right artist written differently is accepted`() {
        assertNotNull(match("Umbrella", "Rihanna", hit("Umbrella", "Rihanna (Ft. JAY-Z)")))
        assertNotNull(match("Perfect Duet", "Ed Sheeran, Beyoncé", hit("Perfect Duet", "Ed Sheeran & Beyonce")))
        assertNotNull(match("The Boxer", "Simon and Garfunkel", hit("The Boxer", "Simon & Garfunkel")))
        assertNotNull(match("99 Problems", "Jay Z", hit("99 Problems", "JAY-Z")))
    }

    @Test
    fun `the right title written differently is accepted`() {
        assertNotNull(match("Don't Stop Me Now", "Queen", hit("Don’t Stop Me Now", "Queen")))
        assertNotNull(match("Don t Stop Me Now", "Queen", hit("Don’t Stop Me Now", "Queen")))
        assertNotNull(match("Hoppipolla", "Sigur Rós", hit("Hoppípolla", "Sigur Rós")))
    }

    @Test
    fun `an unknown artist still matches on the title`() {
        val right = hit("Hello", "Adele")
        assertEquals(right, match("Hello", "", hit("Skyfall", "Adele"), right))
    }
}
