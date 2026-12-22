package com.music.raaga.desktop

import com.music.raaga.data.lyrics.LyricLine
import com.music.raaga.data.model.Song
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopWrappedTest {

    private fun song(id: String, title: String, artist: String, album: String? = null) =
        Song(videoId = id, title = title, artist = artist, thumbnailUrl = "", albumName = album)

    private fun bucket(
        month: String,
        tracks: List<Triple<Song, Long, Int>>,
        hours: Map<Int, Long> = emptyMap(),
        days: Map<String, Long> = emptyMap(),
        trackDays: Map<String, Map<String, Long>> = emptyMap(),
    ) = DesktopListeningStats.Bucket(month).apply {
        tracks.forEach { (s, ms, plays) -> this.tracks[s.videoId] = DesktopReplayEntry(s, ms, plays) }
        hours.forEach { (h, ms) -> this.hours[h] = ms }
        days.forEach { (d, ms) -> this.days[d] = ms }
        trackDays.forEach { (id, m) -> this.trackDays[id] = LinkedHashMap(m) }
    }

    @Test
    fun `annual wrapped badge shows only in December`() {
        assertEquals(2026, DesktopWrappedDeck.yearShown(LocalDate.of(2026, Month.DECEMBER, 22)))
        assertNull(DesktopWrappedDeck.yearShown(LocalDate.of(2026, Month.NOVEMBER, 30)))
        assertNull(DesktopWrappedDeck.yearShown(LocalDate.of(2026, Month.JANUARY, 1)))
    }

    @Test
    fun `listening personality classifies night owls and early birds`() {
        val nightHours = List(24) { h -> if (h == 23 || h == 0) 500_000L else 10_000L }
        val morningHours = List(24) { h -> if (h in 7..8) 600_000L else 10_000L }
        val evenHours = List(24) { 100_000L }

        assertEquals(DesktopListeningPersonality.NIGHT_OWL, DesktopWrappedDeck.personalityOf(nightHours))
        assertEquals(DesktopListeningPersonality.EARLY_BIRD, DesktopWrappedDeck.personalityOf(morningHours))
        assertEquals(DesktopListeningPersonality.ALL_DAY, DesktopWrappedDeck.personalityOf(evenHours))
        assertNull(DesktopWrappedDeck.personalityOf(List(24) { 0L }))
    }

    @Test
    fun `streak counts consecutive active days up to today or yesterday`() {
        val today = LocalDate.of(2026, 12, 22)
        val buckets = listOf(
            bucket(
                "2026-12",
                tracks = listOf(Triple(song("1", "Track", "Artist"), 60_000L, 1)),
                days = mapOf(
                    "2026-12-21" to 30_000L,
                    "2026-12-20" to 40_000L,
                    "2026-12-19" to 50_000L,
                    "2026-12-17" to 20_000L,
                ),
            ),
        )
        assertEquals(3, DesktopListeningStats.streakFromBuckets(buckets, today))
    }

    @Test
    fun `year data builds month tops and busiest day song`() {
        val today = LocalDate.of(2026, 12, 22)
        val s1 = song("s1", "Midnight", "Artist A", "Album 1")
        val s2 = song("s2", "Sunrise", "Artist B", "Album 2")
        val s3 = song("s3", "Noon", "Artist C", "Album 3")
        val buckets = listOf(
            bucket(
                "2026-06",
                tracks = listOf(Triple(s1, 900_000L, 5), Triple(s2, 300_000L, 2)),
                hours = mapOf(22 to 1_200_000L),
                days = mapOf("2026-06-15" to 800_000L),
                trackDays = mapOf("s2" to mapOf("2026-06-15" to 500_000L), "s1" to mapOf("2026-06-15" to 300_000L)),
            ),
            bucket(
                "2026-12",
                tracks = listOf(Triple(s3, 600_000L, 4)),
                days = mapOf("2026-12-01" to 200_000L),
            ),
        )

        val yearData = DesktopListeningStats.buildYearData(
            buckets = buckets,
            year = 2026,
            today = today,
            genresFor = { artist -> if (artist == "Artist A") listOf("Indie Pop") else listOf("Electronic") },
        )

        assertEquals(2026, yearData.year)
        assertEquals(2, yearData.monthTops.size)
        assertEquals(YearMonth.of(2026, 6), yearData.monthTops[0].month)
        assertEquals("s1", yearData.monthTops[0].entry.song.videoId)
        assertEquals("s2", yearData.busiestDaySong?.videoId)
        assertEquals("Electronic", yearData.summary.genres.first().title)

        val deck = DesktopWrappedDeck.fromYearData(yearData, streak = 2) {
            if (it == "Artist A") listOf("Indie Pop") else listOf("Electronic")
        }
        assertTrue(DesktopWrappedSlide.MONTHS in deck.slides)
        assertTrue(DesktopWrappedSlide.BUSIEST_DAY in deck.slides)
        assertEquals("s1", deck.clips[DesktopWrappedSlide.SONG_REVEAL]?.videoId)
        assertNotEquals("s1", deck.clips[DesktopWrappedSlide.TOP_SONGS]?.videoId)
    }

    @Test
    fun `artist facts canonicalizes genres and aliases`() {
        val json = """
            {"artists":[
              {"name":"Weeknd","sort-name":"Weeknd","aliases":[{"name":"The Weeknd"}],"tags":[
                {"count":12,"name":"seen live"},
                {"count":10,"name":"synth-pop"},
                {"count":8,"name":"rnb"},
                {"count":4,"name":"canadian"}
              ]}
            ]}
        """.trimIndent()
        val parsed = DesktopArtistFacts.genresFromMusicBrainz(json, "The Weeknd")
        assertEquals(listOf("Synthpop", "R&B"), parsed)
    }

    @Test
    fun `best part picks repeated chorus block or fallback`() {
        val lines = listOf(
            LyricLine(5_000L, "Verse line one"),
            LyricLine(35_000L, "Chorus hook shines bright"),
            LyricLine(40_000L, "Dancing through the night"),
            LyricLine(90_000L, "Chorus hook shines bright"),
            LyricLine(95_000L, "Dancing through the night"),
        )
        val picked = DesktopBestPart.pickStartMs(lines, 180_000L)
        assertEquals(34_750L, picked)

        val fallback = DesktopBestPart.fallbackMs(200_000L)
        assertEquals(60_000L, fallback)
        assertNotNull(DesktopBestPart.parseDurationTextMs("3:20"))
        assertEquals(200_000L, DesktopBestPart.parseDurationTextMs("3:20"))
    }
}
