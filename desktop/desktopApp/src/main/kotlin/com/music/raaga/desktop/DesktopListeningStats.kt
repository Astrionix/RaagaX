package com.music.raaga.desktop

import com.music.raaga.data.model.Song
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Base64
import java.util.Locale
import java.util.prefs.Preferences

/** One track's listening inside a month. */
data class DesktopReplayEntry(
    val song: Song,
    val listenedMs: Long,
    val plays: Int,
)

/** A charted artist, album or genre — counted by name, with whatever the credit carried. */
data class DesktopRankedEntry(
    val title: String,
    val subtitle: String?,
    val artworkUrl: String?,
    val browseId: String?,
    val ms: Long,
    val plays: Int,
)

/** The stretches a Replay can cover. Months and years, because that is how the listening is kept. */
enum class DesktopReplayPeriod(val chip: String) {
    THIS_MONTH("This month"),
    THIS_YEAR("This year"),
    ALL_TIME("All time"),
    ;

    fun covers(month: String, today: LocalDate): Boolean = when (this) {
        // Anything migrated from the store that predates monthly buckets.
        THIS_MONTH -> month == YearMonth.from(today).toString()
        THIS_YEAR -> month.startsWith("${today.year}-")
        ALL_TIME -> true
    }
}

data class DesktopReplaySummary(
    val period: DesktopReplayPeriod = DesktopReplayPeriod.ALL_TIME,
    val label: String = "",
    val totalMs: Long = 0L,
    val totalPlays: Int = 0,
    val songs: List<DesktopReplayEntry> = emptyList(),
    val artists: List<DesktopRankedEntry> = emptyList(),
    val albums: List<DesktopRankedEntry> = emptyList(),
    val genres: List<DesktopRankedEntry> = emptyList(),
    val hourOfDay: List<Long> = List(24) { 0L },
    /** `YYYY-MM-DD` of the day with the most listening. */
    val busiestDay: String? = null,
    val busiestDayMs: Long = 0L,
    val distinctSongs: Int = 0,
    val distinctArtists: Int = 0,
    val distinctAlbums: Int = 0,
    /** The earliest month with anything in it, `YYYY-MM`. */
    val since: String? = null,
) {
    /** One track is enough: a small Replay is a small Replay, and it grows. */
    val isEmpty: Boolean get() = songs.isEmpty()

    val minutes: Long get() = totalMs / 60_000L
    val hours: Long get() = totalMs / 3_600_000L

    val peakHour: Int?
        get() = hourOfDay.withIndex().filter { it.value > 0 }.maxByOrNull { it.value }?.index

    fun topSongForGenre(
        genre: String,
        genresOf: (String) -> List<String> = DesktopArtistFacts::genresFor,
    ): Song? {
        val matchingArtists = artists
            .asSequence()
            .filter { genre in genresOf(it.title) }
            .map { it.title.trim().lowercase(Locale.ROOT) }
            .toSet()
        if (matchingArtists.isEmpty()) return null
        return songs.firstOrNull { entry ->
            DesktopListeningStats.primaryArtist(entry.song.artist)
                .trim().lowercase(Locale.ROOT) in matchingArtists
        }?.song
    }
}

/** One month's top track inside an annual summary. */
data class DesktopReplayMonthTop(
    val month: YearMonth,
    val entry: DesktopReplayEntry,
)

/** Everything an annual Wrapped deck draws for one calendar year. */
data class DesktopReplayYearData(
    val year: Int,
    val summary: DesktopReplaySummary,
    val dayMs: Map<String, Long>,
    val monthTops: List<DesktopReplayMonthTop>,
    val busiestDaySong: Song?,
)

/** Fine-grained period selector for the Wrapped hub and story mode. */
sealed interface DesktopReplayScope {
    data object ThisWeek : DesktopReplayScope
    data class Month(val month: YearMonth) : DesktopReplayScope
    data class Year(val year: Int) : DesktopReplayScope
    data object AllTime : DesktopReplayScope

    fun covers(monthKey: String, today: LocalDate): Boolean = when (this) {
        ThisWeek -> monthKey == YearMonth.from(today).toString()
        is Month -> monthKey == month.toString()
        is Year -> monthKey.startsWith("$year-")
        AllTime -> true
    }

    fun toLegacyPeriod(): DesktopReplayPeriod = when (this) {
        ThisWeek, is Month -> DesktopReplayPeriod.THIS_MONTH
        is Year -> DesktopReplayPeriod.THIS_YEAR
        AllTime -> DesktopReplayPeriod.ALL_TIME
    }

    fun label(today: LocalDate): String = when (this) {
        ThisWeek -> "This week"
        is Month -> {
            val base = month.month.name.lowercase(Locale.ROOT).replaceFirstChar(Char::uppercase)
            if (month.year == today.year) base else "$base ${month.year}"
        }
        is Year -> year.toString()
        AllTime -> "All time"
    }
}

/**
 * What has been listened to, kept in monthly buckets so a Replay can be asked for a period.
 *
 * Mirrors Android's `ListeningStats`: per month, the tracks heard with their time and play count,
 * the hour-of-day spread, and the per-day totals that name the busiest day.
 */
object DesktopListeningStats {

    private val preferences: Preferences = Preferences.userRoot().node("com.music.raaga.desktop.stats")
    private val lock = Any()

    /** A month's listening. */
    internal data class Bucket(
        val month: String,
        val tracks: MutableMap<String, DesktopReplayEntry> = LinkedHashMap(),
        val hours: LongArray = LongArray(24),
        val days: MutableMap<String, Long> = LinkedHashMap(),
        val trackDays: MutableMap<String, MutableMap<String, Long>> = LinkedHashMap(),
    )

    fun record(song: Song, playedMs: Long, countsAsPlay: Boolean) {
        if (song.videoId.isBlank() || (playedMs <= 0L && !countsAsPlay)) return
        val at = Instant.now().atZone(ZoneId.systemDefault())
        synchronized(lock) {
            val buckets = read().associateByTo(LinkedHashMap(), Bucket::month)
            val key = YearMonth.from(at).toString()
            val bucket = buckets.getOrPut(key) { Bucket(key) }
            val previous = bucket.tracks[song.videoId]
            bucket.tracks[song.videoId] = DesktopReplayEntry(
                song = mergeSong(previous?.song, song),
                listenedMs = (previous?.listenedMs ?: 0L) + playedMs.coerceAtLeast(0L),
                plays = (previous?.plays ?: 0) + if (countsAsPlay) 1 else 0,
            )
            val added = playedMs.coerceAtLeast(0L)
            bucket.hours[at.hour] += added
            val day = at.toLocalDate().toString()
            bucket.days[day] = (bucket.days[day] ?: 0L) + added
            if (added > 0L) {
                val perDay = bucket.trackDays.getOrPut(song.videoId) { LinkedHashMap() }
                perDay[day] = (perDay[day] ?: 0L) + added
            }
            write(buckets.values.toList())
        }
    }

    fun summary(period: DesktopReplayPeriod = DesktopReplayPeriod.ALL_TIME): DesktopReplaySummary =
        synchronized(lock) {
            summarise(
                buckets = read(),
                period = period,
                today = LocalDate.now(),
                artistImageFor = DesktopArtistFacts::imageFor,
                artistBrowseIdFor = DesktopArtistFacts::browseIdFor,
                genresFor = DesktopArtistFacts::genresFor,
            )
        }

    fun summaryFor(scope: DesktopReplayScope, today: LocalDate = LocalDate.now()): DesktopReplaySummary =
        synchronized(lock) {
            summariseScope(
                buckets = read(),
                scope = scope,
                today = today,
                artistImageFor = DesktopArtistFacts::imageFor,
                artistBrowseIdFor = DesktopArtistFacts::browseIdFor,
                genresFor = DesktopArtistFacts::genresFor,
            )
        }

    fun year(year: Int, today: LocalDate = LocalDate.now()): DesktopReplayYearData =
        synchronized(lock) {
            buildYearData(
                buckets = read(),
                year = year,
                today = today,
                artistImageFor = DesktopArtistFacts::imageFor,
                artistBrowseIdFor = DesktopArtistFacts::browseIdFor,
                genresFor = DesktopArtistFacts::genresFor,
            )
        }

    fun availableMonths(): List<YearMonth> = synchronized(lock) {
        read()
            .asSequence()
            .filter { it.month != LEGACY_MONTH && it.tracks.isNotEmpty() }
            .mapNotNull { runCatching { YearMonth.parse(it.month) }.getOrNull() }
            .sorted()
            .toList()
    }

    fun availableYears(): List<Int> = availableMonths().map(YearMonth::getYear).distinct().sorted()

    fun currentStreak(today: LocalDate = LocalDate.now()): Int = synchronized(lock) {
        streakFromBuckets(read(), today)
    }

    internal fun streakFromBuckets(buckets: List<Bucket>, today: LocalDate): Int {
        val dayMs = HashMap<String, Long>()
        buckets.forEach { b ->
            b.days.forEach { (day, ms) ->
                if (ms > 0L) dayMs[day] = (dayMs[day] ?: 0L) + ms
            }
        }
        var cursor = if ((dayMs[today.toString()] ?: 0L) > 0L) today else today.minusDays(1)
        var streak = 0
        while ((dayMs[cursor.toString()] ?: 0L) > 0L) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    /** Everything recorded, thrown away. */
    fun clear() = synchronized(lock) {
        DesktopPreferenceChunks.write(preferences, KEY_BUCKETS, "")
        DesktopPreferenceChunks.write(preferences, KEY_ENTRIES, "")
    }

    /**
     * The aggregation, apart from where the buckets came from.
     *
     * Split out so it can be checked without a store: the real one is the listener's own play
     * history, and a test that wrote to it would be rewriting what it is meant to be reporting.
     */
    internal fun summarise(
        buckets: List<Bucket>,
        period: DesktopReplayPeriod,
        today: LocalDate,
        artistImageFor: (String) -> String? = { null },
        artistBrowseIdFor: (String) -> String? = { null },
        genresFor: (String) -> List<String> = { emptyList() },
    ): DesktopReplaySummary {
        val scope = when (period) {
            DesktopReplayPeriod.THIS_MONTH -> DesktopReplayScope.Month(YearMonth.from(today))
            DesktopReplayPeriod.THIS_YEAR -> DesktopReplayScope.Year(today.year)
            DesktopReplayPeriod.ALL_TIME -> DesktopReplayScope.AllTime
        }
        return summariseScope(buckets, scope, today, artistImageFor, artistBrowseIdFor, genresFor)
            .copy(period = period, label = labelFor(period, today))
    }

    internal fun summariseScope(
        buckets: List<Bucket>,
        scope: DesktopReplayScope,
        today: LocalDate,
        artistImageFor: (String) -> String? = { null },
        artistBrowseIdFor: (String) -> String? = { null },
        genresFor: (String) -> List<String> = { emptyList() },
    ): DesktopReplaySummary {
        val inPeriod = buckets.filter { scope.covers(it.month, today) }
        val entries = inPeriod.flatMap { it.tracks.values }
            .groupBy { it.song.videoId }
            .map { (_, plays) ->
                DesktopReplayEntry(
                    song = plays.map(DesktopReplayEntry::song).reduce { a, b -> mergeSong(a, b) },
                    listenedMs = plays.sumOf(DesktopReplayEntry::listenedMs),
                    plays = plays.sumOf(DesktopReplayEntry::plays),
                )
            }
            .filter { it.listenedMs > 0L || it.plays > 0 }

        val hours = LongArray(24)
        inPeriod.forEach { bucket -> bucket.hours.forEachIndexed { hour, ms -> hours[hour] += ms } }
        val days = LinkedHashMap<String, Long>()
        inPeriod.forEach { bucket ->
            bucket.days.forEach { (day, ms) -> days[day] = (days[day] ?: 0L) + ms }
        }
        val busiest = days.maxByOrNull { it.value }

        val rankedArtists = rankArtists(entries, artistImageFor, artistBrowseIdFor)
        val rankedAlbums = rankAlbums(entries)
        val rankedGenres = rankGenres(rankedArtists, genresFor)

        return DesktopReplaySummary(
            period = scope.toLegacyPeriod(),
            label = scope.label(today),
            totalMs = entries.sumOf(DesktopReplayEntry::listenedMs),
            totalPlays = entries.sumOf(DesktopReplayEntry::plays),
            songs = entries.sortedByDescending(DesktopReplayEntry::listenedMs),
            artists = rankedArtists,
            albums = rankedAlbums,
            genres = rankedGenres,
            hourOfDay = hours.toList(),
            busiestDay = busiest?.key,
            busiestDayMs = busiest?.value ?: 0L,
            distinctSongs = entries.size,
            distinctArtists = rankedArtists.size,
            distinctAlbums = entries.mapNotNull { it.song.albumName?.takeIf(String::isNotBlank) }.distinct().size,
            since = buckets.map(Bucket::month).filter { it != LEGACY_MONTH }.minOrNull(),
        )
    }

    internal fun buildYearData(
        buckets: List<Bucket>,
        year: Int,
        today: LocalDate,
        artistImageFor: (String) -> String? = { null },
        artistBrowseIdFor: (String) -> String? = { null },
        genresFor: (String) -> List<String> = { emptyList() },
    ): DesktopReplayYearData {
        val yearBuckets = buckets.filter { it.month.startsWith("$year-") }
        val summary = summariseScope(
            buckets = yearBuckets,
            scope = DesktopReplayScope.Year(year),
            today = today,
            artistImageFor = artistImageFor,
            artistBrowseIdFor = artistBrowseIdFor,
            genresFor = genresFor,
        )
        val dayMs = LinkedHashMap<String, Long>()
        yearBuckets.forEach { b ->
            b.days.forEach { (day, ms) ->
                if (ms > 0L) dayMs[day] = (dayMs[day] ?: 0L) + ms
            }
        }
        val monthTops = yearBuckets
            .mapNotNull { b -> runCatching { YearMonth.parse(b.month) }.getOrNull()?.let { it to b } }
            .sortedBy { it.first }
            .mapNotNull { (ym, b) ->
                val monthSummary = summariseScope(
                    buckets = listOf(b),
                    scope = DesktopReplayScope.Month(ym),
                    today = today,
                    artistImageFor = artistImageFor,
                    artistBrowseIdFor = artistBrowseIdFor,
                    genresFor = genresFor,
                )
                monthSummary.songs.firstOrNull()?.let { DesktopReplayMonthTop(ym, it) }
            }
        val busiestDay = summary.busiestDay
        val busiestSong = if (busiestDay != null) {
            val busiestYm = busiestDay.take(7)
            val candidateBuckets = yearBuckets.filter { it.month == busiestYm }
            val byId = LinkedHashMap<String, Long>()
            candidateBuckets.forEach { b ->
                b.trackDays.forEach { (videoId, daysMap) ->
                    val ms = daysMap[busiestDay] ?: 0L
                    if (ms > 0L) byId[videoId] = (byId[videoId] ?: 0L) + ms
                }
            }
            val topId = byId.maxByOrNull { it.value }?.key
            if (topId != null) {
                summary.songs.firstOrNull { it.song.videoId == topId }?.song
            } else {
                monthTops.firstOrNull { it.month.toString() == busiestYm }?.entry?.song
                    ?: summary.songs.firstOrNull()?.song
            }
        } else {
            null
        }
        return DesktopReplayYearData(
            year = year,
            summary = summary,
            dayMs = dayMs,
            monthTops = monthTops,
            busiestDaySong = busiestSong,
        )
    }

    /** The credit as the lead artist, not the whole billing — a guest verse is not a chart entry. */
    internal fun primaryArtist(credit: String): String =
        credit.split(",", "&", " feat.", " ft.", " featuring ", " x ", " × ")
            .firstOrNull()?.trim()?.takeIf(String::isNotBlank) ?: credit.trim()

    private fun rankArtists(
        entries: List<DesktopReplayEntry>,
        artistImageFor: (String) -> String?,
        artistBrowseIdFor: (String) -> String?,
    ): List<DesktopRankedEntry> = entries
        .groupBy { primaryArtist(it.song.artist.ifBlank { "Unknown Artist" }) }
        .map { (name, plays) ->
            val lead = plays.maxByOrNull(DesktopReplayEntry::listenedMs)?.song
            DesktopRankedEntry(
                title = name,
                subtitle = null,
                artworkUrl = artistImageFor(name) ?: lead?.thumbnailUrl,
                browseId = lead?.artistId ?: artistBrowseIdFor(name),
                ms = plays.sumOf(DesktopReplayEntry::listenedMs),
                plays = plays.sumOf(DesktopReplayEntry::plays),
            )
        }
        .sortedByDescending(DesktopRankedEntry::ms)

    private fun rankAlbums(entries: List<DesktopReplayEntry>): List<DesktopRankedEntry> = entries
        .groupBy { it.song.albumName?.takeIf(String::isNotBlank) ?: "Unknown Album" }
        .map { (name, plays) ->
            val lead = plays.maxByOrNull(DesktopReplayEntry::listenedMs)?.song
            DesktopRankedEntry(
                title = name,
                subtitle = if (name == "Unknown Album") null else lead?.artist?.takeIf(String::isNotBlank),
                artworkUrl = lead?.thumbnailUrl,
                browseId = plays.firstNotNullOfOrNull { it.song.albumId },
                ms = plays.sumOf(DesktopReplayEntry::listenedMs),
                plays = plays.sumOf(DesktopReplayEntry::plays),
            )
        }
        .sortedByDescending(DesktopRankedEntry::ms)

    private fun rankGenres(
        artists: List<DesktopRankedEntry>,
        genresFor: (String) -> List<String>,
    ): List<DesktopRankedEntry> {
        if (artists.isEmpty()) return emptyList()
        data class Acc(var ms: Long = 0L, var plays: Int = 0, var art: String? = null)
        val map = LinkedHashMap<String, Acc>()
        artists.forEach { artist ->
            val genres = genresFor(artist.title)
            genres.forEach { genre ->
                val acc = map.getOrPut(genre) { Acc(art = artist.artworkUrl) }
                acc.ms += artist.ms
                acc.plays += artist.plays
                if (acc.art == null) acc.art = artist.artworkUrl
            }
        }
        return map.entries
            .map { (genre, acc) ->
                DesktopRankedEntry(
                    title = genre,
                    subtitle = null,
                    artworkUrl = acc.art,
                    browseId = null,
                    ms = acc.ms,
                    plays = acc.plays,
                )
            }
            .sortedWith(compareByDescending<DesktopRankedEntry> { it.plays }.thenByDescending { it.ms })
    }

    private fun labelFor(period: DesktopReplayPeriod, today: LocalDate): String = when (period) {
        DesktopReplayPeriod.THIS_MONTH ->
            today.month.name.lowercase(Locale.ROOT).replaceFirstChar(Char::uppercase)
        DesktopReplayPeriod.THIS_YEAR -> today.year.toString()
        DesktopReplayPeriod.ALL_TIME -> "All time"
    }

    internal fun mergeSong(old: Song?, current: Song): Song = old?.copy(
        title = current.title.ifBlank { old.title },
        artist = current.artist.ifBlank { old.artist },
        thumbnailUrl = current.thumbnailUrl ?: old.thumbnailUrl,
        albumId = current.albumId ?: old.albumId,
        albumName = current.albumName ?: old.albumName,
    ) ?: current

    // ── Storage ──────────────────────────────────────────────────────────

    private fun read(): List<Bucket> {
        val stored = DesktopPreferenceChunks.read(preferences, KEY_BUCKETS).orEmpty()
        val buckets = stored.lineSequence()
            .filter(String::isNotBlank)
            .mapNotNull(::decodeBucketLine)
            .fold(LinkedHashMap<String, Bucket>()) { acc, (month, line) ->
                acc.getOrPut(month) { Bucket(month) }.also { applyLine(it, line) }
                acc
            }
        if (buckets.isNotEmpty()) return buckets.values.toList()
        return migrateLegacy()
    }

    /**
     * The flat, undated store this replaced.
     *
     * There is no month to file those plays under, so they go to a bucket no dated period matches:
     * counting them as this month's listening would be a straight invention.
     */
    private fun migrateLegacy(): List<Bucket> {
        val legacy = DesktopPreferenceChunks.read(preferences, KEY_ENTRIES).orEmpty()
            .lineSequence()
            .filter(String::isNotBlank)
            .mapNotNull(::decodeLegacy)
            .toList()
        if (legacy.isEmpty()) return emptyList()
        val bucket = Bucket(LEGACY_MONTH)
        legacy.forEach { bucket.tracks[it.song.videoId] = it }
        return listOf(bucket)
    }

    private fun write(buckets: List<Bucket>) {
        val text = buildString {
            buckets.forEach { bucket ->
                bucket.tracks.values.forEach { entry ->
                    append(encodeTrack(bucket.month, entry)).append('\n')
                }
                bucket.hours.forEachIndexed { hour, ms ->
                    if (ms > 0L) append(encodeHour(bucket.month, hour, ms)).append('\n')
                }
                bucket.days.forEach { (day, ms) ->
                    if (ms > 0L) append(encodeDay(bucket.month, day, ms)).append('\n')
                }
                bucket.trackDays.forEach { (videoId, daysMap) ->
                    daysMap.forEach { (day, ms) ->
                        if (ms > 0L) append(encodeTrackDay(bucket.month, videoId, day, ms)).append('\n')
                    }
                }
            }
        }
        DesktopPreferenceChunks.write(preferences, KEY_BUCKETS, text)
    }

    private fun decodeBucketLine(value: String): Pair<String, List<String>>? {
        val fields = value.split('|').map(::decodeField)
        val month = fields.getOrNull(0)?.takeIf(String::isNotBlank) ?: return null
        return month to fields
    }

    private fun applyLine(bucket: Bucket, fields: List<String>) {
        when (fields.getOrNull(1)) {
            ROW_TRACK -> {
                val id = fields.getOrNull(2)?.takeIf(String::isNotBlank) ?: return
                bucket.tracks[id] = DesktopReplayEntry(
                    song = Song(
                        videoId = id,
                        title = fields.getOrElse(3) { "" },
                        artist = fields.getOrElse(4) { "" },
                        thumbnailUrl = fields.getOrElse(5) { "" }.ifBlank { null },
                        albumName = fields.getOrElse(6) { "" }.ifBlank { null },
                        albumId = fields.getOrElse(7) { "" }.ifBlank { null },
                        durationText = fields.getOrElse(8) { "" }.ifBlank { null },
                    ),
                    listenedMs = fields.getOrElse(9) { "" }.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
                    plays = fields.getOrElse(10) { "" }.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                )
            }
            ROW_HOUR -> {
                val hour = fields.getOrNull(2)?.toIntOrNull()?.takeIf { it in 0..23 } ?: return
                bucket.hours[hour] = fields.getOrNull(3)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            }
            ROW_DAY -> {
                val day = fields.getOrNull(2)?.takeIf(String::isNotBlank) ?: return
                bucket.days[day] = fields.getOrNull(3)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            }
            ROW_TRACK_DAY -> {
                val id = fields.getOrNull(2)?.takeIf(String::isNotBlank) ?: return
                val day = fields.getOrNull(3)?.takeIf(String::isNotBlank) ?: return
                val ms = fields.getOrNull(4)?.toLongOrNull()?.coerceAtLeast(0L) ?: return
                bucket.trackDays.getOrPut(id) { LinkedHashMap() }[day] = ms
            }
        }
    }

    private fun encodeTrack(month: String, entry: DesktopReplayEntry) = listOf(
        month,
        ROW_TRACK,
        entry.song.videoId,
        entry.song.title,
        entry.song.artist,
        entry.song.thumbnailUrl.orEmpty(),
        entry.song.albumName.orEmpty(),
        entry.song.albumId.orEmpty(),
        entry.song.durationText.orEmpty(),
        entry.listenedMs.toString(),
        entry.plays.toString(),
    ).joinToString("|", transform = ::encodeField)

    private fun encodeHour(month: String, hour: Int, ms: Long) =
        listOf(month, ROW_HOUR, hour.toString(), ms.toString()).joinToString("|", transform = ::encodeField)

    private fun encodeDay(month: String, day: String, ms: Long) =
        listOf(month, ROW_DAY, day, ms.toString()).joinToString("|", transform = ::encodeField)

    private fun encodeTrackDay(month: String, videoId: String, day: String, ms: Long) =
        listOf(month, ROW_TRACK_DAY, videoId, day, ms.toString()).joinToString("|", transform = ::encodeField)

    private fun decodeLegacy(value: String): DesktopReplayEntry? {
        val fields = value.split('|').map(::decodeField)
        if (fields.size < 9 || fields[0].isBlank()) return null
        return DesktopReplayEntry(
            song = Song(
                videoId = fields[0],
                title = fields[1],
                artist = fields[2],
                thumbnailUrl = fields[3].ifBlank { null },
                albumName = fields[4].ifBlank { null },
                albumId = fields[5].ifBlank { null },
                durationText = fields[6].ifBlank { null },
            ),
            listenedMs = fields[7].toLongOrNull()?.coerceAtLeast(0L) ?: return null,
            plays = fields[8].toIntOrNull()?.coerceAtLeast(0) ?: return null,
        )
    }

    private fun encodeField(value: String): String = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(value.toByteArray(StandardCharsets.UTF_8))

    private fun decodeField(value: String): String = runCatching {
        String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8)
    }.getOrDefault("")

    /** Plays carried over from the undated store; no dated period matches it. */
    internal const val LEGACY_MONTH = "0000-00"

    private const val ROW_TRACK = "t"
    private const val ROW_HOUR = "h"
    private const val ROW_DAY = "d"
    private const val ROW_TRACK_DAY = "td"
    private const val KEY_BUCKETS = "buckets"
    private const val KEY_ENTRIES = "entries"
}
