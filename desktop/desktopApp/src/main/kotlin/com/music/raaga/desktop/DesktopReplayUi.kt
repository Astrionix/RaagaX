package com.music.raaga.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.raaga.data.model.Song
import com.music.raaga.data.model.artworkAt
import com.music.raaga.ui.replay.ReplayCreditCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

// ── Wrapped Hub Page ────────────────────────────────────────────────────────

@Composable
internal fun DesktopReplayPage(
    summary: DesktopReplaySummary,
    scope: DesktopReplayScope,
    availableMonths: List<YearMonth>,
    streak: Int,
    annualYearData: DesktopReplayYearData?,
    holder: String,
    onScopeChange: (DesktopReplayScope) -> Unit,
    onOpenStory: (DesktopWrappedSlide?) -> Unit,
    onOpenAnnualStory: () -> Unit,
    onSaveTopPlaylist: (title: String, songs: List<Song>) -> Unit,
    savedPlaylistTitles: Set<String>,
    onPlaySong: (Song) -> Unit,
    onOpenArtist: (String, String?) -> Unit,
    onOpenAlbum: (String, String, String?) -> Unit,
    contentPadding: PaddingValues,
) {
    val today = remember { LocalDate.now() }
    var activeGenre by remember(summary) { mutableStateOf(summary.genres.firstOrNull()?.title) }
    var top20Target by remember { mutableStateOf<String?>(null) }
    var sharingSummary by remember { mutableStateOf(false) }

    val personality = remember(summary.hourOfDay) { DesktopWrappedDeck.personalityOf(summary.hourOfDay) }
    val heroArt = summary.songs.firstOrNull()?.song?.thumbnailUrl
        ?: summary.artists.firstOrNull()?.artworkUrl

    val playlistName = "Your Top Songs ${summary.label.ifBlank { scope.label(today) }}"
    val playlistSaved = playlistName in savedPlaylistTitles

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
            item("heading") {
                Spacer(Modifier.height(8.dp))
                Column(Modifier.padding(horizontal = GUTTER)) {
                    Spacer(Modifier.height(20.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                DesktopStrings["replay", "Wrapped"],
                                style = MaterialTheme.typography.displayMedium,
                                fontWeight = FontWeight.W800,
                                color = Color.White,
                            )
                            Text(
                                summary.label.ifBlank { scope.label(today) },
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White.copy(alpha = 0.6f),
                            )
                        }
                        if (annualYearData != null && !annualYearData.summary.isEmpty) {
                            DesktopReplayYearButton(
                                year = annualYearData.year,
                                height = 28.dp,
                                onOpen = onOpenAnnualStory,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    WrappedPeriodPicker(
                        selected = scope,
                        availableMonths = availableMonths,
                        today = today,
                        onSelect = onScopeChange,
                    )
                    Spacer(Modifier.height(18.dp))
                }
            }

            if (summary.isEmpty) {
                item("empty") { EmptyReplay(scope) }
                return@LazyColumn
            }

            item("hero-banner") {
                Column(Modifier.padding(horizontal = GUTTER)) {
                    WrappedHeroBanner(
                        title = "Your ${summary.label.ifBlank { scope.label(today) }} Wrapped",
                        subtitle = "Dive into your listening story — interactive cards, clock & downloadable PNG.",
                        primaryLabel = "Play Wrapped Story",
                        onPrimaryClick = { onOpenStory(null) },
                        secondaryLabel = "Save Poster",
                        onSecondaryClick = { sharingSummary = true },
                        artworkUrl = heroArt,
                    )
                    Spacer(Modifier.height(18.dp))
                }
            }

            item("cards") {
                val cards = remember(summary) { summary.heroCards() }
                DesktopScrollableRow(gutter = GUTTER, spacing = 12.dp) {
                    items(cards, key = { it.label }) { card ->
                        val targetSlide = when (card.kind) {
                            HeroCardKind.MINUTES -> DesktopWrappedSlide.MINUTES
                            HeroCardKind.ARTIST -> DesktopWrappedSlide.ARTIST_REVEAL
                            HeroCardKind.SONG -> DesktopWrappedSlide.SONG_REVEAL
                            HeroCardKind.ALBUM -> DesktopWrappedSlide.ALBUMS
                        }
                        ReplayCreditCard(
                            label = card.label,
                            value = card.value,
                            detail = card.detail,
                            artworkUrl = card.artworkUrl,
                            holder = holder,
                            memberSince = summary.memberSince(),
                            onClick = { onOpenStory(targetSlide) },
                            modifier = Modifier.width(300.dp),
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
            }

            item("bento-rail") {
                Column(Modifier.padding(horizontal = GUTTER)) {
                    WrappedBentoRail(
                        streak = streak,
                        personality = personality,
                        peakHourText = summary.peakHour?.let { "Peak around ${formatHour(it)}" },
                        busiestDayText = summary.busiestDay?.let { formatDay(it) },
                        topGenre = summary.genres.firstOrNull()?.title,
                        onJumpSlide = { slide -> onOpenStory(slide) },
                    )
                    Spacer(Modifier.height(22.dp))
                }
            }

            chart(
                key = "songs",
                title = DesktopStrings["top_songs", "Top Songs"],
                rows = summary.songRows(CHART_LENGTH),
                totalCount = summary.songs.size,
                onTop20Click = { top20Target = "songs" },
                onClick = { index -> summary.songs.getOrNull(index)?.let { onPlaySong(it.song) } },
            )

            if (summary.songs.isNotEmpty()) {
                item("save-top-songs") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = GUTTER)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                            .clickable(enabled = !playlistSaved) {
                                onSaveTopPlaylist(playlistName, summary.songs.take(50).map { it.song })
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (playlistSaved) "Saved \"$playlistName\"" else "Save Top Songs Playlist",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.W800,
                                color = Color.White,
                            )
                            Text(
                                text = "Top ${minOf(50, summary.songs.size)} tracks from ${summary.label.ifBlank { scope.label(today) }} into Your Library",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.6f),
                            )
                        }
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (playlistSaved) WrappedAcidLime else Color.White)
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Icon(
                                    imageVector = if (playlistSaved) Icons.Rounded.Check else Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = WrappedCharcoal,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = if (playlistSaved) "Added" else "Add to Library",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.W800,
                                    color = WrappedCharcoal,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }

            chart(
                key = "artists",
                title = DesktopStrings["top_artists", "Top Artists"],
                rows = summary.artistRows(CHART_LENGTH),
                totalCount = summary.artists.size,
                circular = true,
                onTop20Click = { top20Target = "artists" },
                onClick = { index ->
                    summary.artists.getOrNull(index)?.let { onOpenArtist(it.title, it.browseId) }
                },
            )

            chart(
                key = "albums",
                title = DesktopStrings["top_albums", "Top Albums"],
                rows = summary.albumRows(CHART_LENGTH),
                totalCount = summary.albums.size,
                onClick = { index ->
                    summary.albums.getOrNull(index)?.let { album ->
                        val id = album.browseId ?: return@let
                        onOpenAlbum(id, album.title, album.artworkUrl)
                    }
                },
            )

            item("genres") {
                val genreRows = remember(summary) { summary.genreRows(CHART_LENGTH) }
                Column(Modifier.padding(horizontal = GUTTER)) {
                    Text(
                        text = DesktopStrings["top_genres", "Top Genres"],
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.W800,
                        color = Color.White,
                        modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
                    )
                    if (genreRows.isNotEmpty()) {
                        WrappedTopGenresTable(
                            rows = genreRows,
                            activeGenre = activeGenre,
                            onSelectGenre = { row ->
                                activeGenre = row.title
                                summary.topSongForGenre(row.title)?.let(onPlaySong)
                            },
                        )
                    } else {
                        Text(
                            text = "Discovering artist genres in the background — they will appear as MusicBrainz lookups finish.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.52f),
                        )
                    }
                    Spacer(Modifier.height(22.dp))
                }
            }

            item("habits") { Habits(summary, streak) }
            item("tail") { Spacer(Modifier.height(32.dp)) }
        }

        if (top20Target != null) {
            val isSongs = top20Target == "songs"
            val rows = if (isSongs) summary.songRows(20) else summary.artistRows(20)
            WrappedTop20Dialog(
                title = if (isSongs) "Top ${rows.size} Songs" else "Top ${rows.size} Artists",
                rows = rows,
                onRowClick = { rowIndex ->
                    if (isSongs) {
                        summary.songs.getOrNull(rowIndex)?.let { onPlaySong(it.song) }
                    } else {
                        summary.artists.getOrNull(rowIndex)?.let { onOpenArtist(it.title, it.browseId) }
                    }
                },
                onDismiss = { top20Target = null },
            )
        }

        if (sharingSummary) {
            val deck = remember(summary, scope, streak, annualYearData) {
                if (scope is DesktopReplayScope.Year && annualYearData != null && !annualYearData.summary.isEmpty) {
                    DesktopWrappedDeck.fromYearData(annualYearData, streak)
                } else {
                    DesktopWrappedDeck.fromSummary(summary, annualYearData, streak, today.year)
                }
            }
            DesktopWrappedShareModal(
                deck = deck,
                slide = DesktopWrappedSlide.SUMMARY,
                palette = WRAPPED_HUB_PALETTE,
                onDismiss = { sharingSummary = false },
            )
        }
    }
}

@Composable
private fun WrappedPeriodPicker(
    selected: DesktopReplayScope,
    availableMonths: List<YearMonth>,
    today: LocalDate,
    onSelect: (DesktopReplayScope) -> Unit,
) {
    val currentYm = remember(today) { YearMonth.from(today) }
    val monthList = remember(availableMonths, currentYm) {
        val pastRecorded = availableMonths.filter { it.year < currentYm.year }
        val maxMonthInYear = maxOf(
            currentYm.monthValue,
            availableMonths.filter { it.year == currentYm.year }.maxOfOrNull { it.monthValue } ?: 0,
        )
        val currentYearMonths = (1..maxMonthInYear).map { YearMonth.of(currentYm.year, it) }
        (pastRecorded + currentYearMonths).distinct().sorted()
    }
    val recordedSet = remember(availableMonths) { availableMonths.toSet() }
    val isMonthly = selected is DesktopReplayScope.Month

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val tabs = listOf(
            PeriodTab("This week", selected is DesktopReplayScope.ThisWeek) { onSelect(DesktopReplayScope.ThisWeek) },
            PeriodTab(today.year.toString(), selected is DesktopReplayScope.Year) { onSelect(DesktopReplayScope.Year(today.year)) },
            PeriodTab("Monthly", isMonthly) {
                val target = availableMonths.lastOrNull() ?: currentYm
                onSelect(DesktopReplayScope.Month(target))
            },
            PeriodTab("All time", selected is DesktopReplayScope.AllTime) { onSelect(DesktopReplayScope.AllTime) },
        )
        Row(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.10f))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            tabs.forEach { tab ->
                val background by animateColorAsState(
                    if (tab.active) Color.White.copy(alpha = 0.92f) else Color.Transparent,
                    tween(160),
                    label = "periodChip",
                )
                Text(
                    tab.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.W700,
                    color = if (tab.active) Color.Black else Color.White.copy(alpha = 0.75f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(background)
                        .clickable(onClick = tab.onClick)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }

        AnimatedVisibility(visible = isMonthly) {
            val activeMonth = (selected as? DesktopReplayScope.Month)?.month ?: currentYm
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                monthList.forEach { ym ->
                    val chosen = ym == activeMonth
                    val hasData = ym in recordedSet
                    val monthName = ym.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
                    val text = if (ym.year == currentYm.year) monthName else "$monthName ${ym.year % 100}"
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (chosen) Color.White else Color.White.copy(alpha = 0.08f))
                            .clickable { onSelect(DesktopReplayScope.Month(ym)) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.W700,
                            color = if (chosen) WrappedCharcoal else Color.White.copy(alpha = if (hasData) 0.9f else 0.45f),
                        )
                        if (hasData) {
                            Box(
                                Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(if (chosen) WrappedCoral else WrappedCoral.copy(alpha = 0.85f)),
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class PeriodTab(
    val label: String,
    val active: Boolean,
    val onClick: () -> Unit,
)

// ── Charts ──────────────────────────────────────────────────────────────────

private fun LazyListScope.chart(
    key: String,
    title: String,
    rows: List<DesktopReplayRow>,
    totalCount: Int,
    onTop20Click: (() -> Unit)? = null,
    onClick: (Int) -> Unit,
    circular: Boolean = false,
) {
    if (rows.isEmpty()) return
    item("$key-title") {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = GUTTER, end = GUTTER, top = 8.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.W800,
                color = Color.White,
            )
            if (totalCount > CHART_LENGTH && onTop20Click != null) {
                Text(
                    text = "Top ${minOf(totalCount, 20)}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.W700,
                    color = WrappedAquaCyan,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable(onClick = onTop20Click)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
    }
    items(rows, key = { "$key-${it.key}" }) { row ->
        ChartRow(row, circular) { onClick(row.rank - 1) }
    }
    item("$key-gap") { Spacer(Modifier.height(20.dp)) }
}

@Composable
private fun ChartRow(row: DesktopReplayRow, circular: Boolean, onClick: () -> Unit) {
    val shape = if (circular) CircleShape else RoundedCornerShape(6.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = GUTTER - 8.dp)
            .clip(RoundedCornerShape(10.dp))
            .desktopHoverWash()
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RankBadge(row.rank)
        if (row.artworkUrl != null) {
            DesktopArtwork(row.artworkUrl, Modifier.size(48.dp).clip(shape), px = ROW_ART_PX)
        } else {
            InitialTile(row.title, 48.dp, shape)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                row.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.W600,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(row.subtitle, formatListening(row.ms)).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.55f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (row.plays > 0) {
            Text(
                row.plays.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.45f),
            )
        }
    }
}

@Composable
private fun RankBadge(rank: Int) {
    Text(
        rank.toString(),
        style = if (rank == 1) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.W800,
        color = if (rank == 1) DesktopAccent else Color.White.copy(alpha = 0.45f),
        modifier = Modifier.width(28.dp),
    )
}

@Composable
private fun InitialTile(text: String, size: Dp, shape: Shape) {
    val hue = (text.hashCode().toFloat() % 360f + 360f) % 360f
    val color = Color.hsl(hue, 0.55f, 0.45f)
    Box(
        Modifier.size(size).clip(shape)
            .background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.55f)))),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text.take(1).uppercase(Locale.ROOT),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.W800,
            color = Color.White,
        )
    }
}

// ── Habits & Streak ─────────────────────────────────────────────────────────

@Composable
private fun Habits(summary: DesktopReplaySummary, streak: Int) {
    Column(Modifier.padding(horizontal = GUTTER)) {
        Text(
            DesktopStrings["d_listening_shape", "Listening shape"],
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.W800,
            color = Color.White,
            modifier = Modifier.padding(top = 8.dp, bottom = 10.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("SONGS", summary.distinctSongs.toString(), Modifier.weight(1f))
            StatTile("ARTISTS", summary.distinctArtists.toString(), Modifier.weight(1f))
            StatTile("ALBUMS", summary.distinctAlbums.toString(), Modifier.weight(1f))
        }
        if (streak > 0) {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, WrappedCoral.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = WrappedCoral, modifier = Modifier.size(22.dp))
                Column {
                    Text(
                        text = "$streak day listening streak",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.W800,
                        color = Color.White,
                    )
                    Text(
                        text = "Keep listening daily to grow your streak.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.6f),
                    )
                }
            }
        }
        summary.peakHour?.let {
            Spacer(Modifier.height(10.dp))
            Note("You listen most around ${formatHour(it)}.")
        }
        summary.busiestDay?.let {
            Spacer(Modifier.height(6.dp))
            Note("Your biggest day was ${formatDay(it)} — ${formatListening(summary.busiestDayMs)}.")
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.09f))
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            value,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.W800,
            color = Color.White,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.55f),
            letterSpacing = 1.sp,
        )
    }
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = Color.White.copy(alpha = 0.6f),
        modifier = modifier,
    )
}

@Composable
private fun EmptyReplay(scope: DesktopReplayScope) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Rounded.Schedule,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.4f),
            modifier = Modifier.size(44.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            DesktopStrings["not_enough_listening", "Not enough listening yet"],
            style = MaterialTheme.typography.titleLarge,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            when (scope) {
                is DesktopReplayScope.Month, DesktopReplayScope.ThisWeek ->
                    "Play some music during this period and your Wrapped will fill up."
                else -> "Play some music and your Wrapped will build itself."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.6f),
            textAlign = TextAlign.Center,
        )
    }
}

// ── The mesh behind all of it ───────────────────────────────────────────────

@Composable
internal fun DesktopMesh(url: String?) {
    val mesh by produceState<ImageBitmap?>(initialValue = null, key1 = url) {
        value = withContext(Dispatchers.IO) {
            DesktopArtworkCache.load(url.artworkAt(MESH_SOURCE_PX) ?: url, maxPx = MESH_SOURCE_PX)
                ?.let { DesktopArtworkMesh.of(it, seed = url.hashCode()) }
        }
    }
    val texture = mesh
    if (texture == null) {
        Box(Modifier.fillMaxSize().background(DesktopBackground))
        return
    }
    Canvas(Modifier.fillMaxSize()) {
        drawImage(
            image = texture,
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            filterQuality = FilterQuality.Low,
        )
    }
}

// ── Rows and cards, derived from a summary ──────────────────────────────────

data class DesktopReplayRow(
    val key: String,
    val rank: Int,
    val title: String,
    val subtitle: String?,
    val artworkUrl: String?,
    val ms: Long,
    val plays: Int,
)

enum class HeroCardKind { MINUTES, ARTIST, SONG, ALBUM }

data class DesktopReplayHeroCard(
    val label: String,
    val value: String,
    val detail: String?,
    val artworkUrl: String?,
    val kind: HeroCardKind = HeroCardKind.MINUTES,
)

internal fun DesktopReplaySummary.songRows(limit: Int): List<DesktopReplayRow> =
    songs.take(limit).mapIndexed { index, entry ->
        DesktopReplayRow(
            key = entry.song.videoId,
            rank = index + 1,
            title = entry.song.title,
            subtitle = entry.song.artist.ifBlank { null },
            artworkUrl = entry.song.thumbnailUrl,
            ms = entry.listenedMs,
            plays = entry.plays,
        )
    }

internal fun DesktopReplaySummary.artistRows(limit: Int): List<DesktopReplayRow> =
    artists.take(limit).mapIndexed { index, entry -> entry.toRow(index) }

internal fun DesktopReplaySummary.albumRows(limit: Int): List<DesktopReplayRow> =
    albums.take(limit).mapIndexed { index, entry -> entry.toRow(index) }

internal fun DesktopReplaySummary.genreRows(limit: Int): List<DesktopReplayRow> =
    genres.take(limit).mapIndexed { index, entry -> entry.toRow(index) }

private fun DesktopRankedEntry.toRow(index: Int) = DesktopReplayRow(
    key = title,
    rank = index + 1,
    title = title,
    subtitle = subtitle,
    artworkUrl = artworkUrl,
    ms = ms,
    plays = plays,
)

internal fun DesktopReplaySummary.heroCards(): List<DesktopReplayHeroCard> = buildList {
    add(
        DesktopReplayHeroCard(
            label = DesktopStrings["minutes_listened", "Minutes listened"],
            value = grouped(minutes),
            detail = "${plays(totalPlays)} · ${label.ifBlank { period.chip }}",
            artworkUrl = songs.firstOrNull()?.song?.thumbnailUrl,
            kind = HeroCardKind.MINUTES,
        ),
    )
    artists.firstOrNull()?.let {
        add(
            DesktopReplayHeroCard(
                label = DesktopStrings["top_artist", "Top artist"],
                value = it.title,
                detail = "${formatListening(it.ms)} · ${plays(it.plays)}",
                artworkUrl = it.artworkUrl,
                kind = HeroCardKind.ARTIST,
            ),
        )
    }
    songs.firstOrNull()?.let {
        add(
            DesktopReplayHeroCard(
                label = DesktopStrings["top_song", "Top song"],
                value = it.song.title,
                detail = "${it.song.artist} · ${plays(it.plays)}",
                artworkUrl = it.song.thumbnailUrl,
                kind = HeroCardKind.SONG,
            ),
        )
    }
    albums.firstOrNull()?.let {
        add(
            DesktopReplayHeroCard(
                label = DesktopStrings["top_album", "Top album"],
                value = it.title,
                detail = listOfNotNull(it.subtitle, formatListening(it.ms)).joinToString(" · "),
                artworkUrl = it.artworkUrl,
                kind = HeroCardKind.ALBUM,
            ),
        )
    }
}

internal fun DesktopReplaySummary.memberSince(): String? = since
    ?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
    ?.let { "%02d/%02d".format(it.monthValue, it.year % 100) }

internal fun grouped(value: Long): String = String.format(Locale.US, "%,d", value)

private fun plays(count: Int): String = if (count == 1) "1 play" else "${grouped(count.toLong())} plays"

internal fun formatListening(ms: Long): String {
    val minutes = ms / 60_000L
    if (minutes < 60) return if (minutes == 1L) "1 min" else "$minutes mins"
    val hours = minutes / 60
    val rest = minutes % 60
    return if (rest == 0L) "${grouped(hours)} hr" else "${grouped(hours)} hr $rest min"
}

private fun formatHour(hour: Int): String = when (hour) {
    0 -> "midnight"
    12 -> "midday"
    in 1..11 -> "$hour am"
    else -> "${hour - 12} pm"
}

private fun formatDay(iso: String): String = runCatching {
    LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault()))
}.getOrDefault(iso)

private val WRAPPED_HUB_PALETTE = listOf(WrappedAcidLime, WrappedAquaCyan, WrappedLavender, WrappedCoral)

private const val CHART_LENGTH = 5
private const val ROW_ART_PX = 120
private const val MESH_SOURCE_PX = 120
private val GUTTER = DesktopPageGutter
