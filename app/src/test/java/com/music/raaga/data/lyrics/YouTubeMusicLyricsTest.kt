package com.music.raaga.data.lyrics

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeMusicLyricsTest {

    private fun page(body: String): JsonObject = Json.parseToJsonElement(body) as JsonObject

    @Test
    fun `a line of just a music note is an instrumental break`() {
        val lines = timedLyrics(
            page(
                """
                {"timedLyricsData":[
                  {"lyricLine":"♪","cueRange":{"startTimeMilliseconds":"0","endTimeMilliseconds":"9000"}},
                  {"lyricLine":"sung","cueRange":{"startTimeMilliseconds":"9000","endTimeMilliseconds":"12000"}},
                  {"lyricLine":" ♪ ♫ ","cueRange":{"startTimeMilliseconds":"12000","endTimeMilliseconds":"20000"}},
                  {"lyricLine":"🎶","cueRange":{"startTimeMilliseconds":"14000","endTimeMilliseconds":"20000"}},
                  {"lyricLine":"♪ la la ♪","cueRange":{"startTimeMilliseconds":"20000","endTimeMilliseconds":"24000"}}
                ]}
                """.trimIndent(),
            ),
        )!!
        assertEquals(listOf("", "sung", "", "♪ la la ♪"), lines.map { it.text })
        assertEquals(listOf(true, false, true, false), lines.map { it.isGap })
        assertEquals(12000L, lines[2].timeMs)
    }

    @Test
    fun `a song of only notes has no lyrics`() {
        val lines = timedLyrics(
            page(
                """
                {"timedLyricsData":[
                  {"lyricLine":"♪","cueRange":{"startTimeMilliseconds":"0","endTimeMilliseconds":"9000"}}
                ]}
                """.trimIndent(),
            ),
        )
        assertNull(lines)
    }
}
