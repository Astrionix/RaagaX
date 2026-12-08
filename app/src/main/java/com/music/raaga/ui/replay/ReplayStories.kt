package com.music.raaga.ui.replay

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import com.music.raaga.R
import com.music.raaga.data.model.CARD_ART_PX
import com.music.raaga.data.model.HEADER_ART_PX
import com.music.raaga.data.model.ROW_ART_PX
import com.music.raaga.data.model.Song
import com.music.raaga.data.model.artworkAt
import com.music.raaga.data.spotify.LocalPlaylistStore
import com.music.raaga.data.stats.ListeningStats
import com.music.raaga.data.stats.ReplaySummary
import com.music.raaga.ui.player.MeshPalette
import com.music.raaga.ui.replay.year.BestPart
import com.music.raaga.ui.replay.year.BestPartStart
import com.music.raaga.ui.replay.year.BestParts
import com.music.raaga.ui.replay.year.YearClipPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private enum class PeriodTop20Kind { SONGS, ARTISTS }

/**
 * Wrapped interactive story deck for any period (Week, Month, Year, All Time),
 * upgraded with Spotify Wrapped 2026's vertical card flow, live clip audio,
 * holographic Trading Cards, interactive Top Genres, Top 20 sheet, and Share poster.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReplayStories(
    summary: ReplaySummary,
    start: ReplayStoryPage,
    onClose: () -> Unit,
    onShare: (ReplayStoryPage) -> Unit,
    paused: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pages = remember(summary) {
        ReplayStoryPage.ordered.filter { page ->
            when (page) {
                ReplayStoryPage.ALBUMS -> summary.albums.isNotEmpty()
                ReplayStoryPage.GENRES -> summary.genres.isNotEmpty()
                else -> true
            }
        }
    }
    val pagerState = rememberPagerState(
        initialPage = pages.indexOf(start).coerceAtLeast(0),
        pageCount = { pages.size },
    )
    var held by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(readPeriodMuted(context)) }
    val progress = remember { Animatable(0f) }
    val current by remember { derivedStateOf { pagerState.settledPage } }

    var activeGenre by remember(summary) { mutableStateOf(summary.genres.firstOrNull()?.title) }
    var overrideTrack by remember { mutableStateOf<Song?>(null) }
    var top20Modal by remember { mutableStateOf<PeriodTop20Kind?>(null) }
    var showArtistSummary by remember { mutableStateOf(false) }
    var showSongsPlaylistCover by remember { mutableStateOf(false) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val onScreen by lifecycle.currentStateFlow.collectAsState()
    val hidden = !onScreen.isAtLeast(Lifecycle.State.STARTED)

    val player = remember { YearClipPlayer(context.applicationContext, scope) }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(muted) { player.muted = muted }
    val starts = remember { mutableStateMapOf<String, BestPartStart>() }

    LaunchedEffect(summary) {
        summary.songs.take(8).forEach { ranked ->
            val song = ranked.song
            BestParts.known(song.videoId)?.let { starts[song.videoId] = it }
            launch {
                if (song.videoId !in starts) {
                    starts[song.videoId] = BestParts.startFor(context.applicationContext, song)
                }
            }
        }
    }

    val page = pages.getOrElse(current) { ReplayStoryPage.INTRO }
    val defaultTrackForPage: Song? = remember(page, summary) {
        when (page) {
            ReplayStoryPage.GENRES -> summary.genres.firstOrNull()?.let { summary.topSongForGenre(it.title) }
            ReplayStoryPage.ARTISTS -> {
                val leadArtist = summary.artists.firstOrNull()?.title?.trim()?.lowercase(Locale.ROOT)
                summary.songs.firstOrNull {
                    (ListeningStats.primaryArtist(it.song.artist) ?: it.song.artist).trim().lowercase(Locale.ROOT) == leadArtist
                }?.song ?: summary.songs.firstOrNull()?.song
            }
            else -> summary.songs.getOrNull(page.ordinal % summary.songs.size.coerceAtLeast(1))?.song
        }
    }
    val playingSong = overrideTrack ?: defaultTrackForPage

    fun clipFor(song: Song?): YearClipPlayer.Clip? {
        song ?: return null
        val best = starts[song.videoId] ?: BestParts.known(song.videoId)
            ?: BestPartStart(BestPart.fallbackMs(0), BestPartStart.Source.FALLBACK)
        val seek = best.startMs.coerceAtLeast(0L)
        return player.clipFor(song, seek)
    }

    LaunchedEffect(current, defaultTrackForPage) {
        overrideTrack = null
        player.play(clipFor(defaultTrackForPage))
        val nextPage = pages.getOrNull(current + 1)
        if (nextPage != null) {
            val nextSong = summary.songs.getOrNull(nextPage.ordinal % summary.songs.size.coerceAtLeast(1))?.song
            delay(800L)
            player.prime(clipFor(nextSong))
        }
    }
    LaunchedEffect(held, paused, hidden, top20Modal) {
        player.hold(held || paused || hidden || top20Modal != null)
    }

    fun goTo(target: Int, animate: Boolean) {
        val next = target.coerceIn(0, pages.lastIndex)
        scope.launch {
            progress.snapTo(0f)
            if (animate) pagerState.animateScrollToPage(next) else pagerState.scrollToPage(next)
        }
    }

    fun step(forward: Boolean) {
        if (forward && pagerState.settledPage == pages.lastIndex) {
            goTo(0, animate = true)
            return
        }
        goTo(pagerState.settledPage + if (forward) 1 else -1, animate = true)
    }

    LaunchedEffect(current) { progress.snapTo(0f) }
    LaunchedEffect(current, held, paused, top20Modal, hidden) {
        if (held || paused || hidden || top20Modal != null) return@LaunchedEffect
        if (current == pages.lastIndex) {
            progress.animateTo(1f, tween(PAGE_MILLIS.toInt(), easing = LinearEasing))
            return@LaunchedEffect
        }
        val remaining = ((1f - progress.value) * PAGE_MILLIS).toInt().coerceAtLeast(0)
        progress.animateTo(1f, tween(remaining, easing = LinearEasing))
        goTo(current + 1, animate = true)
    }

    val label = summary.localizedLabel(context)
    val badgeLabel = if (label.length == 4 && label.all { it.isDigit() }) {
        "Wrapped'${label.takeLast(2)}"
    } else {
        "Wrapped · $label"
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(WrappedCharcoal)
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
        contentAlignment = Alignment.Center,
    ) {
        StoryFrame {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(WrappedCharcoal)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                held = true
                                tryAwaitRelease()
                                held = false
                            },
                            onLongPress = {},
                            onTap = { offset -> step(offset.x >= size.width * BACK_ZONE) },
                        )
                    },
            ) {
                PeriodWrappedBackdrop(page)

                VerticalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { idx ->
                    val shownPage = pages[idx]
                    PeriodStoryPage(
                        page = shownPage,
                        summary = summary,
                        showArtistSummary = showArtistSummary,
                        onToggleArtistView = { showArtistSummary = !showArtistSummary },
                        showSongsPlaylistCover = showSongsPlaylistCover,
                        onToggleSongsView = { showSongsPlaylistCover = !showSongsPlaylistCover },
                        activeGenre = activeGenre,
                        onSelectGenre = { row ->
                            activeGenre = row.title
                            val song = summary.topSongForGenre(row.title)
                            if (song != null) {
                                overrideTrack = song
                                player.play(clipFor(song))
                            }
                        },
                        onFocusArtistSong = { artistSong ->
                            if (artistSong != null) {
                                overrideTrack = artistSong
                                player.play(clipFor(artistSong))
                            }
                        },
                    )
                }

                WrappedTopChrome(
                    playingLabel = playingSong?.let {
                        if (it.artist.isNotBlank()) "${it.title} · ${it.artist}" else it.title
                    },
                    fallbackLabel = badgeLabel,
                    count = pages.size,
                    current = current,
                    progress = { progress.value },
                    muted = muted,
                    onMute = {
                        muted = !muted
                        writePeriodMuted(context, muted)
                    },
                    onClose = onClose,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding(),
                )

                val playlistLabel = label
                val playlistTitle = stringResource(R.string.wrapped_playlist_name, playlistLabel)
                val stablePlaylistId = remember(playlistLabel) {
                    "wrapped_" + playlistLabel.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_')
                }
                var addedPlaylist by remember(stablePlaylistId) {
                    mutableStateOf(LocalPlaylistStore.getPlaylist(stablePlaylistId) != null)
                }

                val bottomBadge = when {
                    page == ReplayStoryPage.SONGS && summary.songs.size > STORY_ROWS ->
                        stringResource(R.string.wrapped_top_20)
                    page == ReplayStoryPage.ARTISTS && summary.artists.size > STORY_ROWS ->
                        stringResource(R.string.wrapped_top_20)
                    else -> null
                }

                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (page == ReplayStoryPage.SUMMARY) {
                        Row(
                            Modifier
                                .padding(bottom = 10.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.14f))
                                .clickable { goTo(0, animate = true) }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.wrapped_start_over),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.W700,
                                color = Color.White,
                            )
                        }
                    }

                    val useAddLibraryCta = page == ReplayStoryPage.SONGS && showSongsPlaylistCover
                    WrappedBottomChrome(
                        ctaLabel = when {
                            useAddLibraryCta && addedPlaylist -> stringResource(R.string.wrapped_added_to_library)
                            useAddLibraryCta -> stringResource(R.string.wrapped_add_to_library)
                            page == ReplayStoryPage.SUMMARY -> stringResource(R.string.share)
                            else -> stringResource(R.string.wrapped_share_story)
                        },
                        ctaIcon = when {
                            useAddLibraryCta && addedPlaylist -> Icons.Rounded.Check
                            useAddLibraryCta -> Icons.Rounded.AutoAwesome
                            else -> null
                        },
                        onCtaClick = {
                            if (useAddLibraryCta) {
                                LocalPlaylistStore.savePlaylist(
                                    title = playlistTitle,
                                    songs = summary.songs.take(50).map { it.song },
                                    existingId = stablePlaylistId,
                                )
                                addedPlaylist = true
                            } else {
                                onShare(page)
                            }
                        },
                        badgeLabel = bottomBadge,
                        onBadgeClick = {
                            top20Modal = if (page == ReplayStoryPage.SONGS) {
                                PeriodTop20Kind.SONGS
                            } else {
                                PeriodTop20Kind.ARTISTS
                            }
                        },
                        onNextClick = { step(forward = true) },
                        showNext = current < pages.lastIndex,
                    )
                }
            }
        }
    }

    val openTop20 = top20Modal
    if (openTop20 != null) {
        ModalBottomSheet(
            onDismissRequest = { top20Modal = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = WrappedCardDark,
        ) {
            when (openTop20) {
                PeriodTop20Kind.SONGS -> WrappedTop20SheetContent(
                    title = stringResource(R.string.wrapped_top_20_title, summary.songs.size.coerceAtMost(20)) +
                        " · " + stringResource(R.string.top_songs),
                    rows = summary.songRows(20),
                    circular = false,
                    accent = WrappedCoral,
                )
                PeriodTop20Kind.ARTISTS -> WrappedTop20SheetContent(
                    title = stringResource(R.string.wrapped_top_20_title, summary.artists.size.coerceAtMost(20)) +
                        " · " + stringResource(R.string.top_artists),
                    rows = summary.artistRows(20),
                    circular = true,
                    accent = WrappedLavender,
                )
            }
        }
    }
}

@Composable
private fun PeriodWrappedBackdrop(page: ReplayStoryPage) {
    val (style, accent) = when (page) {
        ReplayStoryPage.INTRO, ReplayStoryPage.MINUTES ->
            WrappedBackdropStyle.AURORA_WAVES to WrappedAquaCyan
        ReplayStoryPage.ARTISTS ->
            WrappedBackdropStyle.SOFT_SPOTLIGHT to WrappedLavender
        ReplayStoryPage.SONGS, ReplayStoryPage.GENRES, ReplayStoryPage.SUMMARY ->
            WrappedBackdropStyle.TOP_BOTTOM_RIBBON to WrappedCoral
        ReplayStoryPage.ALBUMS ->
            WrappedBackdropStyle.TOP_BOTTOM_RIBBON to WrappedAcidLime
        ReplayStoryPage.HABITS ->
            WrappedBackdropStyle.RADIAL_BURST to WrappedLavender
    }
    WrappedBackdrop(style = style, accent = accent, animated = true)
}

@Composable
internal fun StoryFrame(content: @Composable () -> Unit) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(WrappedCharcoal),
        contentAlignment = Alignment.Center,
    ) {
        val wideTablet = maxWidth / maxHeight > 0.72f
        Box(
            if (wideTablet) {
                Modifier.fillMaxHeight().aspectRatio(STORY_ASPECT)
            } else {
                Modifier.fillMaxSize()
            },
        ) {
            content()
        }
    }
}

@Composable
internal fun Segment(fraction: Float, modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(2.5.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(Color.White.copy(alpha = 0.28f)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(2.5.dp)
                .background(Color.White),
        )
    }
}

// ── Individual Period Wrapped Pages ─────────────────────────────────────────

@Composable
private fun PeriodStoryPage(
    page: ReplayStoryPage,
    summary: ReplaySummary,
    showArtistSummary: Boolean,
    onToggleArtistView: () -> Unit,
    showSongsPlaylistCover: Boolean,
    onToggleSongsView: () -> Unit,
    activeGenre: String?,
    onSelectGenre: (ReplayRow) -> Unit,
    onFocusArtistSong: (Song?) -> Unit,
) {
    val context = LocalContext.current
    val headline = summary.storyHeadline(context, page)
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(
                top = 84.dp,
                bottom = if (page == ReplayStoryPage.SUMMARY) 120.dp else 82.dp,
            ),
    ) {
        when (page) {
            ReplayStoryPage.INTRO -> IntroPage(summary, headline)
            ReplayStoryPage.MINUTES -> MinutesPage(summary, headline)
            ReplayStoryPage.ARTISTS -> ArtistsPage(
                summary = summary,
                showSummaryGlass = showArtistSummary,
                onToggleView = onToggleArtistView,
                onFocusArtistSong = onFocusArtistSong,
            )
            ReplayStoryPage.SONGS -> SongsPage(
                summary = summary,
                showPlaylistCover = showSongsPlaylistCover,
                onToggleView = onToggleSongsView,
            )
            ReplayStoryPage.ALBUMS -> AlbumsPage(headline, summary.albumRows(STORY_ROWS))
            ReplayStoryPage.GENRES -> GenresPage(summary, activeGenre, onSelectGenre)
            ReplayStoryPage.HABITS -> HabitsPage(summary, headline)
            ReplayStoryPage.SUMMARY -> SummaryPage(summary)
        }
    }
}

@Composable
private fun Headline(parts: List<HeadlineRun>, accent: Color = Color.White) {
    Text(
        text = buildAnnotatedString {
            parts.forEach { run ->
                withStyle(
                    SpanStyle(
                        fontWeight = if (run.bold) FontWeight.W900 else FontWeight.W600,
                        color = if (run.bold) accent else Color.White.copy(alpha = 0.72f),
                    ),
                ) { append(run.text) }
            }
        },
        style = MaterialTheme.typography.displayLarge,
        fontSize = 28.sp,
        lineHeight = 35.sp,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ColumnScope.IntroPage(summary: ReplaySummary, headline: List<HeadlineRun>) {
    Headline(headline, accent = WrappedLavender)
    Spacer(Modifier.weight(1f))
    ArtworkCollage(summary)
    Spacer(Modifier.weight(1f))
    Text(
        text = stringResource(R.string.replay_private_counting),
        style = MaterialTheme.typography.bodySmall,
        color = Color.White.copy(alpha = 0.6f),
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = stringResource(R.string.wrapped_swipe_up),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.W800,
        color = WrappedAquaCyan,
    )
}

@Composable
private fun ColumnScope.MinutesPage(summary: ReplaySummary, headline: List<HeadlineRun>) {
    val context = LocalContext.current
    Headline(headline, accent = WrappedAquaCyan)
    Spacer(Modifier.weight(0.6f))
    Text(
        text = formatMinutes(summary.totalMs),
        style = TextStyle(
            fontSize = 68.sp,
            lineHeight = 68.sp,
            fontWeight = FontWeight.W900,
            letterSpacing = (-2.5).sp,
            color = WrappedAquaCyan,
        ),
        maxLines = 1,
    )
    Text(
        text = stringResource(R.string.minutes_listened),
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.W800,
        color = Color.White,
    )
    Spacer(Modifier.weight(1f))
    Text(
        text = buildString {
            if (summary.hours >= 1) {
                append(context.getString(R.string.replay_hours_across, grouped(summary.hours)))
            } else {
                append(context.getString(R.string.replay_across))
            }
            append(
                context.resources.getQuantityString(
                    R.plurals.replay_play_count,
                    summary.totalPlays,
                    grouped(summary.totalPlays.toLong()),
                ),
            )
            append(".")
            summary.peakHour?.let {
                append(" ")
                append(context.getString(R.string.replay_mostly_around, formatHour(context, it)))
            }
        },
        style = MaterialTheme.typography.bodyLarge,
        color = Color.White.copy(alpha = 0.78f),
    )
}

@Composable
private fun ColumnScope.ArtistsPage(
    summary: ReplaySummary,
    showSummaryGlass: Boolean,
    onToggleView: () -> Unit,
    onFocusArtistSong: (Song?) -> Unit,
) {
    val context = LocalContext.current
    val label = summary.localizedLabel(context)
    val shortBadge = if (label.length == 4 && label.all { it.isDigit() }) {
        label
    } else {
        java.time.LocalDate.now().year.toString()
    }
    val cards = remember(summary) { artistTradingCardsFor(summary) }

    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(R.string.top_artists),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.W900,
            color = WrappedLavender,
        )
        Box(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.14f))
                .border(1.dp, WrappedLavender.copy(alpha = 0.45f), RoundedCornerShape(50))
                .clickable(onClick = onToggleView)
                .padding(horizontal = 12.dp, vertical = 5.dp),
        ) {
            Text(
                text = if (showSummaryGlass) {
                    stringResource(R.string.wrapped_pack_label)
                } else {
                    stringResource(R.string.top_artists)
                },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.W800,
                color = Color.White,
            )
        }
    }
    Spacer(Modifier.weight(0.3f))
    if (showSummaryGlass) {
        WrappedTopArtistsGlassCard(
            rows = summary.artistRows(STORY_ROWS),
            accent = WrappedLavender,
        )
    } else {
        WrappedTradingCardExperience(
            cards = cards,
            yearBadge = shortBadge,
            accent = WrappedLavender,
            onCardFocused = { onFocusArtistSong(it.topSong) },
        )
    }
    Spacer(Modifier.weight(0.8f))
}

@Composable
private fun ColumnScope.SongsPage(
    summary: ReplaySummary,
    showPlaylistCover: Boolean,
    onToggleView: () -> Unit,
) {
    val context = LocalContext.current
    val label = summary.localizedLabel(context)
    val rows = summary.songRows(STORY_ROWS)
    val playlistTitle = stringResource(R.string.wrapped_playlist_name, label)
    val playlistId = remember(label) {
        "wrapped_" + label.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_')
    }
    var added by remember(playlistId) {
        mutableStateOf(LocalPlaylistStore.getPlaylist(playlistId) != null)
    }

    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(R.string.top_songs),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.W900,
            color = WrappedCoral,
        )
        if (summary.songs.isNotEmpty()) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.14f))
                    .border(1.dp, WrappedCoral.copy(alpha = 0.45f), RoundedCornerShape(50))
                    .clickable(onClick = onToggleView)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            ) {
                Text(
                    text = if (showPlaylistCover) {
                        stringResource(R.string.top_songs)
                    } else {
                        stringResource(R.string.playlists)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.W800,
                    color = Color.White,
                )
            }
        }
    }

    if (showPlaylistCover) {
        Spacer(Modifier.weight(0.6f))
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            WrappedTopSongsPlaylistCover(
                yearOrTag = if (label.length == 4 && label.all { it.isDigit() }) label else label.uppercase(Locale.ROOT),
                accent = WrappedCoral,
            )
            Spacer(Modifier.height(22.dp))
            Text(
                text = stringResource(R.string.wrapped_playlist_tagline),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.W900,
                color = WrappedCoral,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.weight(1f))
    } else {
        Spacer(Modifier.height(14.dp))
        rows.forEach { row ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${row.rank}",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.W900,
                    color = WrappedCoral,
                    modifier = Modifier.width(30.dp),
                )
                Cover(row.artworkUrl, row.title, 56.dp, RoundedCornerShape(6.dp), ROW_ART_PX, elevated = true)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = row.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.W800,
                        color = WrappedCoral,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    row.subtitle?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = WrappedCoral.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (summary.songs.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .clip(RoundedCornerShape(50))
                    .background(if (added) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.92f))
                    .clickable {
                        LocalPlaylistStore.savePlaylist(
                            title = playlistTitle,
                            songs = summary.songs.take(50).map { it.song },
                            existingId = playlistId,
                        )
                        added = true
                    }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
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
                        stringResource(R.string.wrapped_added_to_library)
                    } else {
                        stringResource(R.string.wrapped_add_to_library)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.W800,
                    color = if (added) WrappedAcidLime else WrappedCharcoal,
                )
            }
        }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun ColumnScope.AlbumsPage(
    headline: List<HeadlineRun>,
    rows: List<ReplayRow>,
) {
    val context = LocalContext.current
    val lead = rows.firstOrNull() ?: return
    val shape = RoundedCornerShape(10.dp)
    Headline(headline, accent = WrappedAcidLime)
    Spacer(Modifier.height(16.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Cover(lead.artworkUrl, lead.title, 108.dp, shape, HEADER_ART_PX, elevated = true)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = lead.title,
                style = MaterialTheme.typography.headlineMedium,
                fontSize = 24.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.W900,
                color = WrappedAcidLime,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            lead.subtitle?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = formatListening(context, lead.ms),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.6f),
            )
        }
    }
    Spacer(Modifier.weight(1f))
    rows.drop(1).forEach { row ->
        Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${row.rank}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.W900,
                color = WrappedAcidLime,
                modifier = Modifier.width(28.dp),
            )
            Cover(row.artworkUrl, row.title, 38.dp, shape, ROW_ART_PX)
            Spacer(Modifier.width(12.dp))
            Text(
                text = row.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.W700,
                color = Color.White.copy(alpha = 0.92f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ColumnScope.GenresPage(
    summary: ReplaySummary,
    activeGenre: String?,
    onSelectGenre: (ReplayRow) -> Unit,
) {
    val rows = summary.genreRows(STORY_ROWS)
    if (rows.isEmpty()) return
    Spacer(Modifier.weight(0.5f))
    WrappedTopGenresTable(
        title = stringResource(R.string.top_genres),
        rows = rows,
        activeTitle = activeGenre,
        accent = WrappedCoral,
        onSelectRow = onSelectGenre,
    )
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.HabitsPage(summary: ReplaySummary, headline: List<HeadlineRun>) {
    val context = LocalContext.current
    Headline(headline, accent = WrappedLavender)
    Spacer(Modifier.weight(1f))
    if (summary.distinctAlbums > 0) {
        BigStat(grouped(summary.distinctAlbums.toLong()), stringResource(R.string.different_albums))
    }
    summary.busiestDay?.let {
        BigStat(
            formatDay(context, it),
            stringResource(R.string.your_biggest_day, formatListening(context, summary.busiestDayMs)),
        )
    }
    summary.peakHour?.let {
        BigStat(formatHour(context, it), stringResource(R.string.when_you_listen_most))
    }
    Spacer(Modifier.weight(0.5f))
}

@Composable
private fun BigStat(value: String, label: String) {
    Column(Modifier.padding(bottom = 22.dp)) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.W900,
            color = WrappedLavender,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.72f),
        )
    }
}

@Composable
private fun ColumnScope.SummaryPage(summary: ReplaySummary) {
    val context = LocalContext.current
    val artist = summary.artists.firstOrNull()
    Spacer(Modifier.weight(0.3f))
    Text(
        text = stringResource(R.string.wrapped_year_in_music),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.W900,
        color = WrappedCoral,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(14.dp))
    WrappedSummaryPosterCard(
        yearLabel = summary.localizedLabel(context),
        heroArtworkUrl = artist?.artworkUrl ?: summary.songs.firstOrNull()?.song?.thumbnailUrl,
        heroFallback = artist?.title.orEmpty(),
        topArtists = summary.artists.take(5).map { it.title },
        topSongs = summary.songs.take(5).map { it.song.title },
        minutesText = formatMinutes(summary.totalMs),
        topGenre = summary.genres.firstOrNull()?.title,
        accent = WrappedCoral,
    )
    Spacer(Modifier.weight(1f))
}

// ── Shared Pieces ───────────────────────────────────────────────────────────

@Composable
internal fun Cover(
    url: String?,
    fallbackText: String,
    size: Dp,
    shape: Shape,
    px: Int,
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
) {
    val base = modifier
        .size(size)
        .let { if (elevated) it.shadow(18.dp, shape, clip = false) else it }
        .clip(shape)
    when {
        url != null -> AsyncImage(
            model = url.artworkAt(px),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = base,
        )
        fallbackText.isNotBlank() -> Box(base) { InitialTile(fallbackText, size, shape) }
        else -> Box(base.background(Color.White.copy(alpha = 0.10f)))
    }
}

@Composable
private fun ArtworkCollage(summary: ReplaySummary, modifier: Modifier = Modifier) {
    val covers = remember(summary) {
        summary.songs.mapNotNull { it.song.thumbnailUrl }.distinct().take(3)
    }
    val faces = remember(summary) {
        summary.artists.mapNotNull { it.artworkUrl }.distinct()
            .filterNot { it in covers }
            .take(3)
    }
    if (covers.isEmpty() && faces.isEmpty()) return

    BoxWithConstraints(modifier.fillMaxWidth().height(260.dp)) {
        val w = maxWidth
        val h = maxHeight
        val squares = listOf(
            Triple(0.26f to 0.30f, 152.dp, -3f),
            Triple(0.05f to 0.08f, 80.dp, -9f),
            Triple(0.62f to 0.04f, 68.dp, 7f),
        )
        val circles = listOf(
            Triple(0.02f to 0.62f, 58.dp, 0f),
            Triple(0.70f to 0.34f, 70.dp, 0f),
            Triple(0.44f to 0.76f, 60.dp, 0f),
        )
        covers.forEachIndexed { index, url ->
            val (position, size, angle) = squares[index]
            Cover(
                url = url,
                fallbackText = "",
                size = size,
                shape = RoundedCornerShape(6.dp),
                px = CARD_ART_PX,
                modifier = Modifier
                    .offset(x = w * position.first, y = h * position.second)
                    .rotate(angle),
                elevated = true,
            )
        }
        faces.forEachIndexed { index, url ->
            val (position, size, _) = circles[index]
            Cover(
                url = url,
                fallbackText = "",
                size = size,
                shape = CircleShape,
                px = CARD_ART_PX,
                modifier = Modifier.offset(x = w * position.first, y = h * position.second),
                elevated = true,
            )
        }
    }
}

internal fun MeshPalette.rotated(degrees: Float): MeshPalette {
    if (degrees == 0f) return this
    return MeshPalette(
        colors.map { color ->
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(color.toArgb(), hsl)
            hsl[0] = (hsl[0] + degrees) % 360f
            Color(ColorUtils.HSLToColor(hsl))
        },
    )
}

private fun periodPrefs(context: Context) = context.getSharedPreferences("replay_year", Context.MODE_PRIVATE)

private fun readPeriodMuted(context: Context): Boolean =
    runCatching { periodPrefs(context).getBoolean("muted", false) }.getOrDefault(false)

private fun writePeriodMuted(context: Context, muted: Boolean) {
    runCatching { periodPrefs(context).edit().putBoolean("muted", muted).apply() }
}

internal val CHROME_HEIGHT = 92.dp
private const val STORY_ROWS = 5
private const val STORY_ASPECT = 9f / 16f
private const val PAGE_MILLIS = 15_000f
internal const val BACK_ZONE = 0.32f
