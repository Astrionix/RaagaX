package com.music.raaga.ui.replay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.raaga.R
import com.music.raaga.data.model.ROW_ART_PX
import com.music.raaga.data.model.Song
import com.music.raaga.data.model.artworkAt
import com.music.raaga.data.spotify.LocalPlaylistStore
import com.music.raaga.data.stats.ArtistFacts
import com.music.raaga.data.stats.ListeningStats
import com.music.raaga.data.stats.ReplayPeriod
import com.music.raaga.data.stats.ReplaySummary
import com.music.raaga.ui.components.PAGE_GUTTER
import com.music.raaga.ui.icons.RaagaIcons
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

private enum class Top20Category { SONGS, ARTISTS }

/**
 * The Wrapped Hub: Spotify Wrapped 2026 dark matte grain + iridescent aurora
 * aesthetic with hero story card, bento jump rail, top playlist save card,
 * Top 5 / Top 20 charts, and share poster sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReplayScreen(
    state: ReplayState,
    /** The signed-in account name embossed on the Wrapped cards. */
    holder: String,
    onPeriodChange: (ReplayPeriod) -> Unit,
    onOpenStory: (ReplayStoryPage) -> Unit,
    onPlaySong: (Song) -> Unit,
    onOpenArtist: (String?, String) -> Unit,
    onOpenAlbum: (String?, String, String?, String?) -> Unit,
    onShare: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() },
    landingPage: ReplayStoryPage = ReplayStoryPage.INTRO,
) {
    val context = LocalContext.current
    val summary = state.summary
    val topSongs = stringResource(R.string.top_songs)
    val topArtists = stringResource(R.string.top_artists)
    val topAlbums = stringResource(R.string.top_albums)
    val topGenres = stringResource(R.string.top_genres)

    var top20Modal by remember { mutableStateOf<Top20Category?>(null) }

    var landed by rememberSaveable(landingPage, state.period) { mutableStateOf(false) }
    LaunchedEffect(landingPage, state.period, summary == null) {
        if (landed) return@LaunchedEffect
        val target = when {
            landingPage == ReplayStoryPage.INTRO || landingPage == ReplayStoryPage.MINUTES -> 0
            summary == null || summary.isEmpty -> 0
            else -> replayChartIndex(summary, landingPage)
        }
        listState.scrollToItem(target)
        if (summary != null) landed = true
    }

    Box(modifier.fillMaxSize().background(WrappedCharcoal)) {
        WrappedBackdrop(
            style = WrappedBackdropStyle.SOFT_SPOTLIGHT,
            accent = WrappedLavender,
            animated = false,
        )

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            item("heading") { Heading(state, onPeriodChange) }

            when {
                state.loading && summary == null -> item("loading") {
                    Box(Modifier.fillMaxWidth().padding(64.dp), Alignment.Center) {
                        CircularProgressIndicator(color = WrappedLavender)
                    }
                }
                summary == null || summary.isEmpty -> item("empty") { EmptyWrapped(state.period) }
                else -> {
                    item("hero") {
                        WrappedHeroBanner(
                            summary = summary,
                            onStart = { onOpenStory(ReplayStoryPage.INTRO) },
                        )
                    }
                    item("bento") {
                        WrappedBentoRail(
                            summary = summary,
                            onJump = onOpenStory,
                            onReplayAll = { onOpenStory(ReplayStoryPage.INTRO) },
                        )
                    }
                    item("cards") {
                        ReplayCardRow(
                            cards = summary.cards(context),
                            holder = holder,
                            memberSince = state.memberSince,
                            onCardClick = onOpenStory,
                            modifier = Modifier.padding(top = 14.dp),
                        )
                    }
                    item("playlist") {
                        WrappedTopSongsSaveTile(summary = summary)
                    }

                    chart(
                        key = "songs",
                        title = topSongs,
                        rows = summary.songRows(CHART_LENGTH),
                        totalAvailable = summary.songs.size,
                        accent = WrappedCoral,
                        onSeeAll = if (summary.songs.size > CHART_LENGTH) {
                            { top20Modal = Top20Category.SONGS }
                        } else null,
                        onClick = { index ->
                            summary.songs.getOrNull(index)?.let { onPlaySong(it.song) }
                        },
                    )
                    chart(
                        key = "artists",
                        title = topArtists,
                        rows = summary.artistRows(CHART_LENGTH),
                        totalAvailable = summary.artists.size,
                        accent = WrappedLavender,
                        circular = true,
                        onSeeAll = if (summary.artists.size > CHART_LENGTH) {
                            { top20Modal = Top20Category.ARTISTS }
                        } else null,
                        onClick = { index ->
                            val artist = summary.artists.getOrNull(index) ?: return@chart
                            onOpenArtist(artist.browseId, artist.title)
                        },
                    )
                    chart(
                        key = "albums",
                        title = topAlbums,
                        rows = summary.albumRows(CHART_LENGTH),
                        totalAvailable = summary.albums.size,
                        accent = WrappedAquaCyan,
                        onClick = { index ->
                            val album = summary.albums.getOrNull(index) ?: return@chart
                            onOpenAlbum(album.browseId, album.title, album.subtitle, album.artworkUrl)
                        },
                    )
                    if (summary.genres.isNotEmpty()) {
                        chart(
                            key = "genres",
                            title = topGenres,
                            rows = summary.genreRows(CHART_LENGTH),
                            totalAvailable = summary.genres.size,
                            accent = WrappedAcidLime,
                            onClick = { index ->
                                val genre = summary.genres.getOrNull(index)?.title ?: return@chart
                                summary.topSongForGenre(genre)?.let(onPlaySong)
                            },
                        )
                    } else if (ArtistFacts.genresAvailable) {
                        item("genres-pending") {
                            Note(
                                text = stringResource(R.string.genres_pending),
                                modifier = Modifier.padding(horizontal = PAGE_GUTTER + 10.dp),
                            )
                        }
                    }

                    item("habits") { Habits(summary) }
                    item("share") {
                        WrappedPrimaryPillAction(
                            icon = Icons.Rounded.IosShare,
                            label = stringResource(R.string.share_my_replay),
                            onClick = onShare,
                        )
                    }
                }
            }
        }
    }

    val currentSummary = summary
    if (top20Modal != null && currentSummary != null && !currentSummary.isEmpty) {
        ModalBottomSheet(
            onDismissRequest = { top20Modal = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = WrappedCardDark,
        ) {
            when (top20Modal) {
                Top20Category.SONGS -> WrappedTop20SheetContent(
                    title = topSongs + " (${currentSummary.songs.size.coerceAtMost(20)})",
                    rows = currentSummary.songRows(20),
                    circular = false,
                    accent = WrappedCoral,
                    onRowClick = { idx ->
                        currentSummary.songs.getOrNull(idx)?.let { onPlaySong(it.song) }
                        top20Modal = null
                    },
                )
                Top20Category.ARTISTS -> WrappedTop20SheetContent(
                    title = topArtists + " (${currentSummary.artists.size.coerceAtMost(20)})",
                    rows = currentSummary.artistRows(20),
                    circular = true,
                    accent = WrappedLavender,
                    onRowClick = { idx ->
                        val artist = currentSummary.artists.getOrNull(idx) ?: return@WrappedTop20SheetContent
                        onOpenArtist(artist.browseId, artist.title)
                        top20Modal = null
                    },
                )
                null -> {}
            }
        }
    }
}

// ── Heading & Period Tabs ───────────────────────────────────────────────────

@Composable
private fun Heading(state: ReplayState, onPeriodChange: (ReplayPeriod) -> Unit) {
    val context = LocalContext.current
    Column(Modifier.padding(horizontal = PAGE_GUTTER + 10.dp)) {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.replay),
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.W900,
                color = Color.White,
            )
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(WrappedRainbowColors))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = state.summary?.localizedLabel(context) ?: state.period.localizedChip(context),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.W900,
                    color = WrappedCharcoal,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        PeriodPicker(state.period, state.availableMonths, onPeriodChange)
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun PeriodPicker(
    selected: ReplayPeriod,
    availableMonths: List<YearMonth>,
    onSelect: (ReplayPeriod) -> Unit,
) {
    val today = remember { LocalDate.now() }
    val currentYear = today.year

    val isWeek = selected == ReplayPeriod.THIS_WEEK
    val isMonthly = selected is ReplayPeriod.MONTH || selected == ReplayPeriod.THIS_MONTH
    val isYear = selected == ReplayPeriod.THIS_YEAR || (selected is ReplayPeriod.YEAR && selected.year == currentYear)
    val isAllTime = selected == ReplayPeriod.ALL_TIME

    val recordedSet = remember(availableMonths) { availableMonths.toSet() }
    val currentMonthValue = today.monthValue
    val monthsToDisplay = remember(availableMonths, currentYear) {
        val list = mutableListOf<YearMonth>()
        availableMonths.filter { it.year < currentYear }.forEach { list.add(it) }
        val maxMonth = maxOf(
            currentMonthValue,
            availableMonths.filter { it.year == currentYear }.maxOfOrNull { it.monthValue } ?: currentMonthValue,
        )
        for (m in 1..maxMonth) {
            list.add(YearMonth.of(currentYear, m))
        }
        list.distinct().sorted()
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.08f))
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PeriodTab(
                label = stringResource(R.string.replay_week_tab),
                active = isWeek,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(ReplayPeriod.THIS_WEEK) },
            )
            PeriodTab(
                label = currentYear.toString(),
                active = isYear,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(ReplayPeriod.THIS_YEAR) },
            )
            PeriodTab(
                label = stringResource(R.string.this_month),
                active = isMonthly,
                modifier = Modifier.weight(1f),
                onClick = {
                    val target = availableMonths.lastOrNull() ?: YearMonth.now()
                    onSelect(ReplayPeriod.MONTH(target))
                },
            )
            PeriodTab(
                label = stringResource(R.string.all_time),
                active = isAllTime,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(ReplayPeriod.ALL_TIME) },
            )
        }

        AnimatedVisibility(
            visible = isMonthly,
            enter = fadeIn(tween(180)) + expandVertically(tween(180)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(120)),
        ) {
            val listState = rememberLazyListState()
            LaunchedEffect(selected) {
                if (selected is ReplayPeriod.MONTH) {
                    val idx = monthsToDisplay.indexOf(selected.yearMonth)
                    if (idx >= 0) {
                        listState.animateScrollToItem(idx)
                    }
                }
            }

            LazyRow(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(monthsToDisplay, key = { it.toString() }) { ym ->
                    val isActive = (selected is ReplayPeriod.MONTH && selected.yearMonth == ym) ||
                        (selected == ReplayPeriod.THIS_MONTH && ym == YearMonth.from(today))
                    val hasData = recordedSet.contains(ym)

                    val monthName = ym.month.getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault())
                    val monthLabel = if (ym.year == currentYear) monthName else "$monthName '${ym.year % 100}"

                    val chipBg by animateColorAsState(
                        targetValue = when {
                            isActive -> Color.White
                            hasData -> Color.White.copy(alpha = 0.14f)
                            else -> Color.White.copy(alpha = 0.05f)
                        },
                        animationSpec = tween(160),
                        label = "monthChipBg",
                    )

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(chipBg)
                            .clickable { onSelect(ReplayPeriod.MONTH(ym)) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = monthLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isActive || hasData) FontWeight.W700 else FontWeight.W500,
                            color = when {
                                isActive -> WrappedCharcoal
                                hasData -> Color.White
                                else -> Color.White.copy(alpha = 0.40f)
                            },
                        )
                        if (hasData && !isActive) {
                            Box(
                                modifier = Modifier
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(WrappedCoral),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodTab(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val brush = remember { Brush.horizontalGradient(WrappedRainbowColors) }
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
        fontWeight = FontWeight.W800,
        color = if (active) WrappedCharcoal else Color.White.copy(alpha = 0.78f),
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .then(
                if (active) Modifier.background(brush) else Modifier.background(Color.Transparent),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 9.dp),
    )
}

// ── Spotify Wrapped Hero Banner ("Your 2026 Wrapped / Let's go") ───────────

@Composable
private fun WrappedHeroBanner(
    summary: ReplaySummary,
    onStart: () -> Unit,
) {
    val context = LocalContext.current
    val label = summary.localizedLabel(context)
    Box(
        Modifier
            .padding(horizontal = PAGE_GUTTER + 10.dp)
            .fillMaxWidth()
            .height(216.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(WrappedCardDark)
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
            .clickable(onClick = onStart),
    ) {
        WrappedBackdrop(
            style = WrappedBackdropStyle.AURORA_WAVES,
            accent = WrappedLavender,
            animated = true,
        )
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = stringResource(R.string.wrapped_hero_title, label),
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 30.sp,
                    lineHeight = 33.sp,
                    letterSpacing = (-0.8).sp,
                ),
                fontWeight = FontWeight.W900,
                color = WrappedLavender,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.wrapped_hero_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = WrappedLavender.copy(alpha = 0.9f),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(18.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
                    .clickable(onClick = onStart)
                    .padding(horizontal = 26.dp, vertical = 11.dp),
            ) {
                Text(
                    text = stringResource(R.string.wrapped_hero_cta),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.W800,
                    color = WrappedCharcoal,
                )
            }
        }
    }
}

// ── "Continue your Wrapped" Horizontal Bento Rail ───────────────────────────

private data class BentoStoryTile(
    val title: String,
    val detail: String?,
    val accent: Color,
    val page: ReplayStoryPage,
)

@Composable
private fun WrappedBentoRail(
    summary: ReplaySummary,
    onJump: (ReplayStoryPage) -> Unit,
    onReplayAll: () -> Unit,
) {
    val context = LocalContext.current
    val lead = BentoStoryTile(
        title = stringResource(R.string.minutes_listened),
        detail = "${formatMinutes(summary.totalMs)} min",
        accent = WrappedAcidLime,
        page = ReplayStoryPage.MINUTES,
    )
    val paired = buildList {
        summary.songs.firstOrNull()?.let {
            add(
                BentoStoryTile(
                    title = stringResource(R.string.top_songs),
                    detail = it.song.title,
                    accent = WrappedCoral,
                    page = ReplayStoryPage.SONGS,
                ),
            )
        }
        summary.artists.firstOrNull()?.let {
            add(
                BentoStoryTile(
                    title = stringResource(R.string.top_artists),
                    detail = it.title,
                    accent = WrappedLavender,
                    page = ReplayStoryPage.ARTISTS,
                ),
            )
        }
        summary.albums.firstOrNull()?.let {
            add(
                BentoStoryTile(
                    title = stringResource(R.string.top_albums),
                    detail = it.title,
                    accent = WrappedAquaCyan,
                    page = ReplayStoryPage.ALBUMS,
                ),
            )
        }
        summary.genres.firstOrNull()?.let {
            add(
                BentoStoryTile(
                    title = stringResource(R.string.top_genres),
                    detail = it.title.replaceFirstChar { c -> c.titlecase(Locale.getDefault()) },
                    accent = WrappedAcidLime,
                    page = ReplayStoryPage.GENRES,
                ),
            )
        }
        add(
            BentoStoryTile(
                title = stringResource(R.string.listening_shape),
                detail = summary.peakHour?.let { formatHour(context, it) },
                accent = WrappedAquaCyan,
                page = ReplayStoryPage.HABITS,
            ),
        )
        add(
            BentoStoryTile(
                title = stringResource(R.string.wrapped_year_in_music),
                detail = summary.localizedLabel(context),
                accent = WrappedCoral,
                page = ReplayStoryPage.SUMMARY,
            ),
        )
    }.chunked(2)

    Column(Modifier.fillMaxWidth().padding(top = 20.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = PAGE_GUTTER + 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.wrapped_continue_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.W800,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
                    .clickable(onClick = onReplayAll)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = WrappedCharcoal,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.wrapped_start_over),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.W800,
                    color = WrappedCharcoal,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER + 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item("lead-bento") {
                BentoCard(
                    tile = lead,
                    modifier = Modifier
                        .width(156.dp)
                        .height(228.dp),
                    onClick = { onJump(lead.page) },
                )
            }
            items(paired, key = { it.first().page.name }) { pair ->
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { tile ->
                        BentoCard(
                            tile = tile,
                            modifier = Modifier
                                .width(156.dp)
                                .height(109.dp),
                            onClick = { onJump(tile.page) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BentoCard(
    tile: BentoStoryTile,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(WrappedCardDark)
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    0f to tile.accent.copy(alpha = 0.36f),
                    0.5f to WrappedAcidLime.copy(alpha = 0.18f),
                    1f to Color.Transparent,
                    center = Offset(size.width * 0.85f, size.height * 0.15f),
                    radius = size.maxDimension * 0.72f,
                ),
                radius = size.maxDimension * 0.72f,
                center = Offset(size.width * 0.85f, size.height * 0.15f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    0f to WrappedAquaCyan.copy(alpha = 0.28f),
                    0.55f to tile.accent.copy(alpha = 0.14f),
                    1f to Color.Transparent,
                    center = Offset(size.width * 0.20f, size.height * 0.92f),
                    radius = size.maxDimension * 0.65f,
                ),
                radius = size.maxDimension * 0.65f,
                center = Offset(size.width * 0.20f, size.height * 0.92f),
            )
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = tile.title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.W900,
                    lineHeight = 20.sp,
                ),
                color = tile.accent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!tile.detail.isNullOrBlank()) {
                Text(
                    text = tile.detail,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.W700,
                    color = Color.White.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ── Top Songs Playlist Save Card ────────────────────────────────────────────

@Composable
private fun WrappedTopSongsSaveTile(summary: ReplaySummary) {
    val context = LocalContext.current
    val label = summary.localizedLabel(context)
    val playlistTitle = stringResource(R.string.wrapped_playlist_name, label)
    val stableId = remember(label) {
        "wrapped_" + label.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_')
    }
    var added by remember(stableId) {
        mutableStateOf(LocalPlaylistStore.getPlaylist(stableId) != null)
    }
    val topList = remember(summary) { summary.songs.take(50).map { it.song } }
    if (topList.isEmpty()) return

    Row(
        Modifier
            .padding(horizontal = PAGE_GUTTER + 10.dp, vertical = 14.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(WrappedCardDark)
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(60.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(WrappedCharcoal),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to WrappedAquaCyan.copy(alpha = 0.55f),
                        0.6f to WrappedCoral.copy(alpha = 0.35f),
                        1f to Color.Transparent,
                    ),
                    radius = size.maxDimension * 0.7f,
                    center = Offset(size.width * 0.5f, size.height * 0.8f),
                )
            }
            Text(
                text = if (label.length == 4 && label.all { it.isDigit() }) label else "TOP",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.W900,
                ),
                color = Color.White,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = playlistTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.W800,
                color = WrappedCoral,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pluralStringResource(R.plurals.replay_song_count, topList.size, topList.size),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.68f),
            )
        }
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(if (added) Color.White.copy(alpha = 0.16f) else Color.White)
                .clickable {
                    LocalPlaylistStore.savePlaylist(
                        title = playlistTitle,
                        songs = topList,
                        existingId = stableId,
                    )
                    added = true
                }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (added) Icons.Rounded.Check else Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = if (added) WrappedAcidLime else WrappedCharcoal,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (added) {
                    stringResource(R.string.saved)
                } else {
                    stringResource(R.string.save)
                },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.W800,
                color = if (added) WrappedAcidLime else WrappedCharcoal,
            )
        }
    }
}

// ── Wallet of Cards (kept compatible with LibraryScreen) ────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ReplayCardRow(
    cards: List<ReplayHeroCard>,
    holder: String,
    memberSince: String?,
    onCardClick: (ReplayStoryPage) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = PAGE_GUTTER + 10.dp),
) {
    val rowState = rememberLazyListState()
    LazyRow(
        modifier = modifier,
        state = rowState,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        flingBehavior = rememberSnapFlingBehavior(lazyListState = rowState),
    ) {
        items(cards, key = { it.label }) { card ->
            ReplayCreditCard(
                label = card.label,
                value = card.value,
                detail = card.detail,
                artworkUrl = card.artworkUrl,
                holder = holder,
                memberSince = memberSince,
                onClick = { onCardClick(card.page) },
                modifier = Modifier.width(300.dp),
            )
        }
    }
}

private fun replayChartIndex(summary: ReplaySummary, page: ReplayStoryPage): Int {
    val songs = summary.songRows(CHART_LENGTH)
    val artists = summary.artistRows(CHART_LENGTH)
    fun span(rows: List<ReplayRow>): Int = if (rows.isEmpty()) 0 else rows.size + 2

    val base = 5
    return when (page) {
        ReplayStoryPage.SONGS -> base
        ReplayStoryPage.ARTISTS -> base + span(songs)
        ReplayStoryPage.ALBUMS -> base + span(songs) + span(artists)
        else -> 0
    }
}

@Composable
private fun WrappedPrimaryPillAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .padding(horizontal = PAGE_GUTTER + 10.dp, vertical = 18.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(Color.White)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = WrappedCharcoal,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.W800,
            color = WrappedCharcoal,
        )
    }
}

// ── Charts ──────────────────────────────────────────────────────────────────

private fun LazyListScope.chart(
    key: String,
    title: String,
    rows: List<ReplayRow>,
    totalAvailable: Int,
    accent: Color,
    onSeeAll: (() -> Unit)? = null,
    onClick: (Int) -> Unit,
    circular: Boolean = false,
) {
    if (rows.isEmpty()) return
    item("$key-title") { SectionTitle(title, accent, totalAvailable, onSeeAll) }
    items(rows, key = { "$key-${it.rank}-${it.key}" }) { row ->
        WrappedChartRow(row, circular, accent) { onClick(row.rank - 1) }
    }
    item("$key-gap") { Spacer(Modifier.height(20.dp)) }
}

@Composable
private fun SectionTitle(
    text: String,
    accent: Color,
    totalAvailable: Int,
    onSeeAll: (() -> Unit)?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(
                start = PAGE_GUTTER + 10.dp,
                end = PAGE_GUTTER + 10.dp,
                top = 8.dp,
                bottom = 10.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.W900,
            color = accent,
            modifier = Modifier.weight(1f),
        )
        if (onSeeAll != null) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.12f))
                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(50))
                    .clickable(onClick = onSeeAll)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = stringResource(R.string.wrapped_see_top_20, totalAvailable.coerceAtMost(20)),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.W800,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun WrappedChartRow(
    row: ReplayRow,
    circular: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    val shape = if (circular) CircleShape else RoundedCornerShape(8.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = PAGE_GUTTER + 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RankBadge(row.rank, accent)
        if (row.artworkUrl != null) {
            AsyncImage(
                model = row.artworkUrl.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(shape),
            )
        } else {
            InitialTile(row.title, 48.dp, shape)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = row.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.W700,
                color = if (row.rank == 1) Color.White else accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(row.subtitle, formatListening(LocalContext.current, row.ms))
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.60f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (row.plays > 0) {
            Text(
                text = LocalContext.current.resources.getQuantityString(
                    R.plurals.replay_play_count,
                    row.plays,
                    row.plays,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.58f),
            )
        }
    }
}

// ── Tail Habits & Empty State ───────────────────────────────────────────────

@Composable
private fun Habits(summary: ReplaySummary) {
    val context = LocalContext.current
    Column(Modifier.padding(horizontal = PAGE_GUTTER + 10.dp)) {
        SectionTitleInline(stringResource(R.string.listening_shape))
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(stringResource(R.string.songs), summary.distinctSongs.toString(), WrappedCoral, Modifier.weight(1f))
            StatTile(stringResource(R.string.artists), summary.distinctArtists.toString(), WrappedLavender, Modifier.weight(1f))
            StatTile(stringResource(R.string.albums), summary.distinctAlbums.toString(), WrappedAquaCyan, Modifier.weight(1f))
        }
        val streak = remember { ListeningStats.currentStreak() }
        if (streak > 0) {
            val streakAccent = WrappedAcidLime
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, streakAccent.copy(alpha = 0.30f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(streakAccent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocalFireDepartment,
                            contentDescription = null,
                            tint = streakAccent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.listening_streak),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.W700,
                            color = streakAccent,
                        )
                        Text(
                            text = stringResource(R.string.listening_streak_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.65f),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = pluralStringResource(R.plurals.listening_streak_days, streak, streak),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.W800,
                    color = streakAccent,
                )
            }
        }
        summary.peakHour?.let {
            Spacer(Modifier.height(10.dp))
            Note(stringResource(R.string.listen_most_around, formatHour(context, it)))
        }
        summary.busiestDay?.let {
            Spacer(Modifier.height(6.dp))
            Note(
                stringResource(
                    R.string.biggest_day_note,
                    formatDay(context, it),
                    formatListening(context, summary.busiestDayMs),
                ),
            )
        }
    }
}

@Composable
private fun SectionTitleInline(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.W900,
        color = Color.White,
        modifier = Modifier.padding(top = 8.dp, bottom = 10.dp),
    )
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.W900,
            color = accent,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.65f),
            letterSpacing = 1.sp,
        )
    }
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = Color.White.copy(alpha = 0.65f),
        modifier = modifier,
    )
}

@Composable
private fun EmptyWrapped(period: ReplayPeriod) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = RaagaIcons.Clock,
            contentDescription = null,
            tint = WrappedLavender.copy(alpha = 0.7f),
            modifier = Modifier.size(44.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.not_enough_listening),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.W800,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = when (period) {
                ReplayPeriod.THIS_WEEK -> stringResource(R.string.not_enough_this_week)
                ReplayPeriod.THIS_MONTH -> stringResource(R.string.not_enough_this_month)
                else -> stringResource(R.string.replay_empty_description)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.65f),
            textAlign = TextAlign.Center,
        )
    }
}

private const val CHART_LENGTH = 5
