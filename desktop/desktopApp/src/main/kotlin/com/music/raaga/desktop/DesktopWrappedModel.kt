package com.music.raaga.desktop

import com.music.raaga.data.lyrics.LyricLine
import com.music.raaga.data.model.Song
import java.time.LocalDate
import java.time.Month
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Slides for Desktop Wrapped Stories, matching Android's annual (`YearSlide`) and period
 * (`ReplayStoryPage`) storytelling decks.
 */
internal enum class DesktopWrappedSlide {
    OPENER,
    MINUTES,
    BUSIEST_DAY,
    CLOCK,
    GENRES,
    ARTIST_REVEAL,
    TOP_ARTISTS,
    SONG_REVEAL,
    TOP_SONGS,
    ALBUMS,
    MONTHS,
    DISCOVERY,
    SUMMARY,
    ;

    /** Delay into the card (ms) when its headline reveal lands. */
    val revealAtMs: Long
        get() = when (this) {
            ARTIST_REVEAL -> 3_400L
            SONG_REVEAL -> 3_000L
            OPENER -> 1_200L
            else -> 1_600L
        }

    val hue: Float
        get() = HUES[ordinal]

    private companion object {
        val HUES = floatArrayOf(0f, 40f, 75f, 120f, 160f, 205f, 235f, 270f, 300f, 330f, 20f, 100f, 180f)
    }
}

/** What the 24-hour distribution says about a listener's daily rhythm. */
internal enum class DesktopListeningPersonality(
    val title: String,
    val detail: String,
) {
    NIGHT_OWL("Night Owl", "So much of your listening happened after 10 pm."),
    EARLY_BIRD("Early Riser", "Your days started with music before 10 am."),
    GOLDEN_HOUR("Golden Hour", "Evenings were when the music came out."),
    DAYTIME("Daytime Drifter", "Your daytime hours carried the soundtrack."),
    ALL_DAY("Around the Clock", "No single hour owned your listening."),
}

/** Complete data and planned audio clips for one Desktop Wrapped story deck. */
internal class DesktopWrappedDeck(
    val year: Int,
    val title: String,
    val isAnnual: Boolean,
    val summary: DesktopReplaySummary,
    val dayMs: Map<String, Long>,
    val monthTops: List<DesktopReplayMonthTop>,
    val busiestDaySong: Song?,
    val streak: Int,
    genresOf: (String) -> List<String> = DesktopArtistFacts::genresFor,
) {
    val personality: DesktopListeningPersonality? = personalityOf(summary.hourOfDay)
    val slides: List<DesktopWrappedSlide> = DesktopWrappedSlide.entries.filter(::eligible)
    val clips: Map<DesktopWrappedSlide, Song?> = planClips(genresOf)

    private fun eligible(slide: DesktopWrappedSlide): Boolean = when (slide) {
        DesktopWrappedSlide.BUSIEST_DAY -> summary.busiestDay != null && summary.busiestDayMs > 0L
        DesktopWrappedSlide.CLOCK -> personality != null
        DesktopWrappedSlide.GENRES -> summary.genres.isNotEmpty()
        DesktopWrappedSlide.ARTIST_REVEAL -> summary.artists.isNotEmpty()
        DesktopWrappedSlide.TOP_ARTISTS -> summary.artists.size >= 3
        DesktopWrappedSlide.TOP_SONGS -> summary.songs.size >= 2
        DesktopWrappedSlide.ALBUMS -> summary.albums.isNotEmpty()
        DesktopWrappedSlide.MONTHS -> monthTops.size >= 2
        DesktopWrappedSlide.DISCOVERY -> summary.distinctSongs > 0 || summary.distinctArtists > 0
        else -> true
    }

    private fun planClips(genresOf: (String) -> List<String>): Map<DesktopWrappedSlide, Song?> {
        val songs = summary.songs
        val first = songs.firstOrNull()?.song
        val top = songs.take(TOP_RESERVED).map { it.song.videoId }.toSet()
        val used = mutableSetOf<String>().apply { first?.let { add(it.videoId) } }

        fun claim(song: Song?): Song? = song?.also { used += it.videoId }
        fun by(artist: String?): Song? = artist?.let {
            topSongBy(songs, it, used) ?: topSongBy(songs, it, emptySet())
        }

        val artistReveal = claim(by(summary.artists.firstOrNull()?.title))
        val topArtists = claim(by(summary.artists.getOrNull(1)?.title))
        val topSongs = claim(songs.drop(1).take(TOP_RESERVED - 1).firstOrNull { it.song.videoId !in used }?.song)

        val rest = songs.drop(TOP_RESERVED).map { it.song } +
            songs.drop(1).take(TOP_RESERVED - 1).reversed().map { it.song }

        fun free(song: Song?): Song? = song?.takeIf { it.videoId !in used && it.videoId !in top }
        fun next(): Song? = claim(rest.firstOrNull { it.videoId !in used } ?: songs.drop(1).firstOrNull { it.song.videoId !in used }?.song)
        fun prefer(song: Song?): Song? = claim(free(song)) ?: next()

        val genreArtist = summary.genres.firstOrNull()?.title?.let { genre ->
            summary.artists.firstOrNull { genre in genresOf(it.title) }?.title
        }
        val topAlbum = summary.albums.firstOrNull()?.title
        fun byOutsideTop(artist: String?): Song? = artist?.let { topSongBy(songs, it, used + top) }

        val planned = HashMap<DesktopWrappedSlide, Song?>()
        planned[DesktopWrappedSlide.SONG_REVEAL] = first
        planned[DesktopWrappedSlide.SUMMARY] = first
        planned[DesktopWrappedSlide.ARTIST_REVEAL] = artistReveal
        planned[DesktopWrappedSlide.TOP_ARTISTS] = topArtists
        planned[DesktopWrappedSlide.TOP_SONGS] = topSongs
        if (DesktopWrappedSlide.BUSIEST_DAY in slides) planned[DesktopWrappedSlide.BUSIEST_DAY] = prefer(busiestDaySong)
        if (DesktopWrappedSlide.GENRES in slides) planned[DesktopWrappedSlide.GENRES] = prefer(byOutsideTop(genreArtist))
        if (DesktopWrappedSlide.ALBUMS in slides) {
            planned[DesktopWrappedSlide.ALBUMS] = prefer(songs.firstOrNull { it.song.albumName == topAlbum && free(it.song) != null }?.song)
        }
        if (DesktopWrappedSlide.MONTHS in slides) {
            planned[DesktopWrappedSlide.MONTHS] = prefer(monthTops.asReversed().firstOrNull { free(it.entry.song) != null }?.entry?.song)
        }
        slides.filter { it !in planned }.forEach { planned[it] = next() }

        return LinkedHashMap<DesktopWrappedSlide, Song?>().apply {
            slides.forEach { put(it, planned[it] ?: first) }
        }
    }

    companion object {
        private const val TOP_RESERVED = 5

        fun fromYearData(
            data: DesktopReplayYearData,
            streak: Int = 0,
            genresOf: (String) -> List<String> = DesktopArtistFacts::genresFor,
        ): DesktopWrappedDeck = DesktopWrappedDeck(
            year = data.year,
            title = data.year.toString(),
            isAnnual = true,
            summary = data.summary,
            dayMs = data.dayMs,
            monthTops = data.monthTops,
            busiestDaySong = data.busiestDaySong,
            streak = streak,
            genresOf = genresOf,
        )

        fun fromSummary(
            summary: DesktopReplaySummary,
            yearData: DesktopReplayYearData?,
            streak: Int = 0,
            fallbackYear: Int = LocalDate.now().year,
            genresOf: (String) -> List<String> = DesktopArtistFacts::genresFor,
        ): DesktopWrappedDeck = DesktopWrappedDeck(
            year = fallbackYear,
            title = summary.label.ifBlank { summary.period.chip },
            isAnnual = false,
            summary = summary,
            dayMs = yearData?.dayMs.orEmpty(),
            monthTops = yearData?.monthTops.orEmpty(),
            busiestDaySong = yearData?.busiestDaySong ?: summary.songs.firstOrNull()?.song,
            streak = streak,
            genresOf = genresOf,
        )

        /** Matches Android's rule: active in December for the ending year. */
        fun yearShown(today: LocalDate): Int? =
            if (today.month == Month.DECEMBER) today.year else null

        fun topSongBy(songs: List<DesktopReplayEntry>, artist: String, avoid: Set<String>): Song? {
            val want = artist.trim().lowercase(Locale.ROOT)
            return songs.firstOrNull { entry ->
                entry.song.videoId !in avoid &&
                    DesktopListeningStats.primaryArtist(entry.song.artist)
                        .trim().lowercase(Locale.ROOT) == want
            }?.song
        }

        fun personalityOf(hours: List<Long>): DesktopListeningPersonality? {
            val total = hours.sum().toDouble()
            if (total <= 0) return null
            fun share(range: IntRange) = range.sumOf { hours.getOrElse(it) { 0L } } / total
            val night = share(22..23) + share(0..3)
            val morning = share(5..9)
            val evening = share(17..21)
            val daytime = share(10..16)
            return when {
                night >= 0.30 -> DesktopListeningPersonality.NIGHT_OWL
                morning >= 0.30 -> DesktopListeningPersonality.EARLY_BIRD
                evening >= 0.40 -> DesktopListeningPersonality.GOLDEN_HOUR
                daytime >= 0.50 -> DesktopListeningPersonality.DAYTIME
                else -> DesktopListeningPersonality.ALL_DAY
            }
        }
    }
}

/** Pure chorus/hook estimator for Desktop Wrapped clip alignment. */
internal object DesktopBestPart {
    private const val SKIP_HEAD_MS = 5_000L
    private const val SKIP_TAIL_MS = 30_000L
    private const val MIN_SONG_MS = 60_000L
    private const val FALLBACK_SHARE = 0.30
    private const val FALLBACK_MIN_MS = 20_000L
    private const val FALLBACK_UNKNOWN_MS = 45_000L

    fun chorusMs(lines: List<LyricLine>, durationMs: Long): Long? {
        if (durationMs in 1 until MIN_SONG_MS) return null
        val timed = lines.filter { it.timeMs >= 0 && !it.isGap && it.text.isNotBlank() }
        if (timed.size < 4) return null
        val keys = timed.map { normalize(it.text) }
        val counts = keys.filter { it.length >= 4 }.groupingBy { it }.eachCount()
        val most = counts.values.maxOrNull() ?: return null
        if (most < 2) return null
        val limit = if (durationMs > 0) durationMs - SKIP_TAIL_MS else Long.MAX_VALUE
        val first = keys.indices.firstOrNull { i ->
            counts[keys[i]] == most && timed[i].timeMs >= SKIP_HEAD_MS && timed[i].timeMs <= limit
        } ?: return null
        var start = first
        while (start - 1 >= 0) {
            val count = counts[keys[start - 1]] ?: 0
            if (count < 2 || count < most - 1) break
            if (timed[start - 1].timeMs < SKIP_HEAD_MS || first - start >= 4) break
            start--
        }
        return timed[start].timeMs
    }

    fun snap(targetMs: Long, lineStarts: List<Long>): Long {
        lineStarts
            .filter { it in (targetMs - 4_000)..(targetMs + 1_500) }
            .minByOrNull { abs(it - targetMs) + if (it > targetMs) 1_500 else 0 }
            ?.let { return (it - 250).coerceAtLeast(0) }
        return (targetMs - 1_000).coerceAtLeast(0)
    }

    fun fallbackMs(durationMs: Long): Long = when {
        durationMs <= 0 -> FALLBACK_UNKNOWN_MS
        durationMs < MIN_SONG_MS -> 0L
        else -> maxOf(FALLBACK_MIN_MS, (durationMs * FALLBACK_SHARE).toLong())
            .coerceAtMost(durationMs - SKIP_TAIL_MS)
    }

    fun pickStartMs(lines: List<LyricLine>, durationMs: Long): Long {
        val starts = lines.filter { it.timeMs >= 0 && !it.isGap }.map { it.timeMs }
        chorusMs(lines, durationMs)?.let { return snap(it, starts) }
        return fallbackMs(durationMs)
    }

    fun parseDurationTextMs(durationText: String?): Long {
        if (durationText.isNullOrBlank()) return 0L
        val parts = durationText.trim().split(':').mapNotNull { it.toLongOrNull() }
        val seconds = when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> return 0L
        }
        return seconds * 1_000L
    }

    private fun normalize(text: String) = text.lowercase().filter { it.isLetterOrDigit() }
}
