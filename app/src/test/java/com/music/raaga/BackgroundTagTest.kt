package com.music.raaga.data.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackgroundTagTest {

    private val praise = """
        [00:17.50]<00:17.50><00:17.50>Praise <00:18.10><00:18.10>the <00:18.40><00:18.40>Lord<00:19.00><00:19.00>
        [bg:<00:19.29><00:19.29>(Let <00:19.584><00:19.584>eve<00:19.822><00:19.822>ry<00:20.034><00:20.034>thing)<00:20.317><00:20.317>]
        [00:21.00]<00:21.00><00:21.00>Next <00:21.50><00:21.50>line<00:22.00><00:22.00>
    """.trimIndent()

    private fun sung(lines: List<LyricLine>) = lines.filterNot { it.isGap }

    @Test
    fun aBgRowBecomesTheBackingVocalOfTheLineAboveIt() {
        for (lines in listOf(EnhancedLrc.parse(praise), LrcLib.parseLrc(praise))) {
            val sung = sung(lines)
            assertEquals(listOf("Praise the Lord", "Next line"), sung.map { it.text })
            val backing = requireNotNull(sung[0].background)
            assertEquals("(Let everything)", backing.text)
            assertEquals(listOf("(Let", "everything)"), backing.words.map { it.text })
            assertEquals(19_290L, backing.timeMs)
            assertEquals(20_317L, backing.endMs)
            assertNull(sung[1].background)
        }
    }

    @Test
    fun syllablesStampedAtBothEndsStayOneWord() {
        val everything = sung(EnhancedLrc.parse(praise))[0].background!!.words[1]
        assertEquals(19_584L, everything.startMs)
        assertEquals(20_317L, everything.endMs)
    }

    @Test
    fun anUntimedBgRowSharesTheLeadsStamp() {
        val line = sung(LrcLib.parseLrc("[00:05.00]Hold on\n[bg: (hold on) ]")).single()
        assertEquals("Hold on", line.text)
        assertEquals(LyricLine(5_000L, "(hold on)"), line.background)
    }

    @Test
    fun twoBgRowsUnderOneLineAreOneBackingLine() {
        val line = sung(LrcLib.parseLrc("[00:05.00]Lead\n[bg:(ooh)]\n[bg:(aah)]")).single()
        assertEquals("(ooh) (aah)", line.background?.text)
    }

    @Test
    fun aTimedBgRowGoesUnderTheSingingItFollows() {
        val lines = sung(LrcLib.parseLrc("[00:05.00][00:45.00]Chorus\n[bg:<00:46.00>(echo)<00:47.00>]"))
        assertNull(lines[0].background)
        assertEquals("(echo)", lines[1].background?.text)
    }

    @Test
    fun aBgRowBeforeAnyLineIsDropped() {
        assertEquals(listOf("Lead"), sung(LrcLib.parseLrc("[bg:(ooh)]\n[00:05.00]Lead")).map { it.text })
    }

    @Test
    fun decodedPunctuationInLrcLib() {
        val lines = sung(LrcLib.parseLrc("[00:05.00]Don&#x27;t &amp; won&apos;t"))
        assertEquals(listOf("Don't & won't"), lines.map { it.text })
    }
}
