package com.music.raaga.ui.replay.year

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.raaga.R
import com.music.raaga.data.model.Song
import com.music.raaga.data.settings.AppSettings
import com.music.raaga.ui.haptics.Haptic
import com.music.raaga.ui.haptics.rememberHaptics
import com.music.raaga.ui.player.MeshPalette
import com.music.raaga.ui.player.rememberArtworkColors
import com.music.raaga.ui.replay.BACK_ZONE
import com.music.raaga.ui.replay.StoryFrame
import com.music.raaga.ui.replay.WrappedAcidLime
import com.music.raaga.ui.replay.WrappedAquaCyan
import com.music.raaga.ui.replay.WrappedBackdrop
import com.music.raaga.ui.replay.WrappedBackdropStyle
import com.music.raaga.ui.replay.WrappedBottomChrome
import com.music.raaga.ui.replay.WrappedCardDark
import com.music.raaga.ui.replay.WrappedCharcoal
import com.music.raaga.ui.replay.WrappedCoral
import com.music.raaga.ui.replay.WrappedLavender
import com.music.raaga.ui.replay.WrappedTop20SheetContent
import com.music.raaga.ui.replay.WrappedTopChrome
import com.music.raaga.ui.replay.artistRows
import com.music.raaga.ui.replay.rotated
import com.music.raaga.ui.replay.songRows
import com.music.raaga.ui.replay.topSongForGenre
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

private enum class YearTop20Kind { SONGS, ARTISTS }

/**
 * The Wrapped year story: Spotify Wrapped 2026 vertical interactive card deck
 * scored by the best chorus clip of each card's song, synchronized with haptics.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReplayYearStories(
    year: ReplayYear,
    onClose: () -> Unit,
    onShare: (YearSlide) -> Unit,
    paused: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val slides = year.slides
    val summary = year.data.summary
    val reduceMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()

    var index by remember { mutableIntStateOf(0) }
    var forward by remember { mutableStateOf(true) }
    var held by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(readMuted(context)) }
    var progress by remember { mutableFloatStateOf(0f) }
    var activeGenre by remember(year) { mutableStateOf(summary.genres.firstOrNull()?.title) }
    var overrideTrack by remember { mutableStateOf<Song?>(null) }
    var top20Sheet by remember { mutableStateOf<YearTop20Kind?>(null) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val onScreen by lifecycle.currentStateFlow.collectAsState()
    val hidden = !onScreen.isAtLeast(Lifecycle.State.STARTED)

    val player = remember { YearClipPlayer(context.applicationContext, scope) }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(muted) { player.muted = muted }
    val starts = remember { mutableStateMapOf<String, BestPartStart>() }

    LaunchedEffect(year) {
        val songs = (slides.mapNotNull { year.clips[it] } + summary.songs.take(10).map { it.song })
            .distinctBy { it.videoId }
        val gate = Semaphore(LOOKUPS_AT_ONCE)
        songs.forEach { song ->
            BestParts.known(song.videoId)?.let { starts[song.videoId] = it }
            launch {
                if (song.videoId in starts) return@launch
                gate.withPermit { starts[song.videoId] = BestParts.startFor(context.applicationContext, song) }
            }
        }
        val first = year.clips[slides.first()]
        val began = System.currentTimeMillis()
        withTimeoutOrNull(BUILD_MAX_MS) {
            while (first != null && first.videoId !in starts) delay(50)
        }
        clipOf(player, first, starts, slides.first())?.let(player::prime)
        delay((BUILD_MIN_MS - (System.currentTimeMillis() - began)).coerceAtLeast(0))
        ready = true
    }

    val slide = slides[index.coerceIn(0, slides.lastIndex)]
    val playingSong = overrideTrack ?: year.clips[slide]

    LaunchedEffect(index, ready) {
        overrideTrack = null
        if (!ready) return@LaunchedEffect
        player.play(clipOf(player, year.clips[slide], starts, slide))
        slides.getOrNull(index + 1)?.let { next ->
            delay(PRIME_AFTER_MS)
            player.prime(clipOf(player, year.clips[next], starts, next))
        }
    }
    LaunchedEffect(held, paused, hidden, top20Sheet) {
        player.hold(held || paused || hidden || top20Sheet != null)
    }

    val beats = remember(index) { HapticBeats() }
    val haptics = rememberHaptics()
    LaunchedEffect(index, ready, beats) {
        if (!ready) return@LaunchedEffect
        var last = -1f
        snapshotFlow { progress * PAGE_MS }.collect { now ->
            val hit = beats.strongestBetween(last, now)
            last = now
            if (hit != null && !(reduceMotion && hit == Haptic.Tick)) haptics.play(hit)
        }
    }

    fun goTo(target: Int) {
        if (target !in slides.indices) return
        forward = target > index
        progress = 0f
        index = target
    }

    fun step(ahead: Boolean) {
        if (ahead && index == slides.lastIndex) {
            goTo(0)
            return
        }
        goTo(index + if (ahead) 1 else -1)
    }

    LaunchedEffect(index, held, paused, hidden, ready, top20Sheet) {
        if (!ready || held || paused || hidden || top20Sheet != null) return@LaunchedEffect
        val remaining = ((1f - progress) * PAGE_MS).toInt().coerceAtLeast(0)
        animate(progress, 1f, animationSpec = tween(remaining, easing = LinearEasing)) { value, _ -> progress = value }
        if (index < slides.lastIndex) {
            goTo(index + 1)
        }
    }

    val palette = paletteFor(year, slide)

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
                            onTap = { offset -> if (ready) step(offset.x >= size.width * BACK_ZONE) },
                        )
                    }
                    .pointerInput(Unit) {
                        var draggedY = 0f
                        detectVerticalDragGestures(
                            onDragStart = { draggedY = 0f },
                            onVerticalDrag = { change, amount ->
                                draggedY += amount
                                change.consume()
                            },
                            onDragEnd = {
                                if (ready && abs(draggedY) > SWIPE_PX) step(ahead = draggedY < 0f)
                            },
                        )
                    },
            ) {
                YearBackdrop(slide, animated = ready)

                if (!ready) {
                    Building()
                } else {
                    AnimatedContent(
                        targetState = index,
                        transitionSpec = { transitionInto(slides[targetState], forward, reduceMotion) },
                        label = "year-slide",
                    ) { shown ->
                        val live = shown == index
                        val shownSlide = slides[shown]
                        val clock = remember(live, reduceMotion, beats) {
                            if (live) SlideClock({ progress * PAGE_MS }, reduceMotion, beats)
                            else SlideClock({ Float.MAX_VALUE / 4f }, reduceMotion)
                        }
                        CompositionLocalProvider(LocalSlideClock provides clock) {
                            YearSlideContent(
                                slide = shownSlide,
                                year = year,
                                palette = palette,
                                staticMode = false,
                                activeGenre = activeGenre,
                                onSelectGenre = { row ->
                                    activeGenre = row.title
                                    val genreSong = summary.topSongForGenre(row.title)
                                    if (genreSong != null) {
                                        overrideTrack = genreSong
                                        player.play(clipOf(player, genreSong, starts, shownSlide))
                                    }
                                },
                                onFocusArtistSong = { artistSong ->
                                    if (artistSong != null) {
                                        overrideTrack = artistSong
                                        player.play(clipOf(player, artistSong, starts, shownSlide))
                                    }
                                },
                            )
                        }
                    }
                }

                WrappedTopChrome(
                    playingLabel = playingSong?.let {
                        if (it.artist.isNotBlank()) "${it.title} · ${it.artist}" else it.title
                    },
                    fallbackLabel = "Wrapped'${(year.year % 100).toString().padStart(2, '0')}",
                    count = slides.size,
                    current = index,
                    progress = { progress },
                    muted = muted,
                    onMute = {
                        muted = !muted
                        writeMuted(context, muted)
                    },
                    onClose = onClose,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding(),
                )

                if (ready) {
                    val topBadge = when {
                        slide == YearSlide.TOP_SONGS && summary.songs.size > 5 ->
                            stringResource(R.string.wrapped_top_20)
                        slide == YearSlide.TOP_ARTISTS && summary.artists.size > 5 ->
                            stringResource(R.string.wrapped_top_20)
                        else -> null
                    }
                    Column(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (slide == YearSlide.SUMMARY) {
                            Row(
                                Modifier
                                    .padding(bottom = 10.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .clickable { goTo(0) }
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
                        WrappedBottomChrome(
                            ctaLabel = if (slide == YearSlide.SUMMARY) {
                                stringResource(R.string.share)
                            } else {
                                stringResource(R.string.wrapped_share_story)
                            },
                            onCtaClick = { onShare(slide) },
                            badgeLabel = topBadge,
                            onBadgeClick = {
                                top20Sheet = if (slide == YearSlide.TOP_SONGS) {
                                    YearTop20Kind.SONGS
                                } else {
                                    YearTop20Kind.ARTISTS
                                }
                            },
                            onNextClick = { step(ahead = true) },
                            showNext = index < slides.lastIndex,
                        )
                    }
                }
            }
        }
    }

    val openTop20 = top20Sheet
    if (openTop20 != null) {
        ModalBottomSheet(
            onDismissRequest = { top20Sheet = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = WrappedCardDark,
        ) {
            when (openTop20) {
                YearTop20Kind.SONGS -> WrappedTop20SheetContent(
                    title = stringResource(R.string.wrapped_top_20_title, summary.songs.size.coerceAtMost(20)) +
                        " · " + stringResource(R.string.top_songs),
                    rows = summary.songRows(20),
                    circular = false,
                    accent = WrappedCoral,
                )
                YearTop20Kind.ARTISTS -> WrappedTop20SheetContent(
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

private fun transitionInto(slide: YearSlide, forward: Boolean, reduceMotion: Boolean): ContentTransform {
    if (reduceMotion) return fadeIn(tween(220)) togetherWith fadeOut(tween(180))
    val enterMs = 380
    val exitMs = 280
    return when (slide.ordinal % 2) {
        0 -> (slideInVertically(tween(enterMs)) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(enterMs))) togetherWith
            (slideOutVertically(tween(exitMs)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(exitMs)))
        else -> (scaleIn(tween(enterMs), initialScale = if (forward) 0.90f else 1.08f) + fadeIn(tween(enterMs))) togetherWith
            (scaleOut(tween(exitMs), targetScale = if (forward) 1.08f else 0.92f) + fadeOut(tween(exitMs)))
    }
}

private fun clipOf(
    player: YearClipPlayer,
    song: Song?,
    starts: Map<String, BestPartStart>,
    slide: YearSlide,
): YearClipPlayer.Clip? {
    song ?: return null
    val best = starts[song.videoId] ?: BestParts.known(song.videoId)
        ?: BestPartStart(BestPart.fallbackMs(0), BestPartStart.Source.FALLBACK)
    val seek = (best.startMs + SNAP_LEAD_MS - slide.revealAtMs).coerceAtLeast(0)
    return player.clipFor(song, seek)
}

@Composable
private fun Building() {
    val clock = remember { Animatable(0f) }
    LaunchedEffect(Unit) { clock.animateTo(1f, tween(BUILD_MAX_MS.toInt(), easing = LinearEasing)) }
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CompositionLocalProvider(
            LocalSlideClock provides SlideClock({ clock.value * BUILD_MAX_MS }, reduceMotion = false),
        ) {
            OrbitRings(start = 0, color = WrappedAquaCyan, modifier = Modifier.size(160.dp))
            Spacer(Modifier.height(20.dp))
            Text(
                stringResource(R.string.replay_year_building),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.W800,
                color = Color.White,
                modifier = Modifier.breathe(LocalSlideClock.current, 0, amount = 0.04f, periodMs = 1_400f),
            )
        }
    }
}

@Composable
private fun YearBackdrop(slide: YearSlide, animated: Boolean) {
    val (style, accent) = when (slide) {
        YearSlide.OPENER, YearSlide.MINUTES, YearSlide.CLOCK ->
            WrappedBackdropStyle.AURORA_WAVES to WrappedAquaCyan
        YearSlide.MONTHS ->
            WrappedBackdropStyle.AURORA_WAVES to WrappedAcidLime
        YearSlide.BUSIEST_DAY, YearSlide.DISCOVERY ->
            WrappedBackdropStyle.RADIAL_BURST to WrappedLavender
        YearSlide.ARTIST_REVEAL, YearSlide.TOP_ARTISTS ->
            WrappedBackdropStyle.SOFT_SPOTLIGHT to WrappedLavender
        YearSlide.GENRES, YearSlide.SONG_REVEAL, YearSlide.TOP_SONGS, YearSlide.SUMMARY ->
            WrappedBackdropStyle.TOP_BOTTOM_RIBBON to WrappedCoral
        YearSlide.ALBUMS ->
            WrappedBackdropStyle.TOP_BOTTOM_RIBBON to WrappedAquaCyan
    }
    WrappedBackdrop(style = style, accent = accent, animated = animated)
}

@Composable
private fun paletteFor(year: ReplayYear, slide: YearSlide): MeshPalette {
    val artwork = year.clips[slide]?.thumbnailUrl ?: year.data.summary.songs.firstOrNull()?.song?.thumbnailUrl
    return rememberArtworkColors(artwork).rotated(slide.hue)
}

@Composable
internal fun YearCardStill(year: ReplayYear, slide: YearSlide, modifier: Modifier = Modifier) {
    val palette = paletteFor(year, slide)
    val clock = remember { SlideClock({ PAGE_MS }, reduceMotion = false) }
    Box(modifier.background(WrappedCharcoal)) {
        YearBackdrop(slide, animated = false)
        CompositionLocalProvider(LocalSlideClock provides clock) {
            YearSlideContent(slide, year, palette, staticMode = true)
        }
        WrappedTopChrome(
            playingLabel = null,
            fallbackLabel = "Wrapped'${(year.year % 100).toString().padStart(2, '0')}",
            count = year.slides.size,
            current = year.slides.indexOf(slide),
            progress = { 1f },
            muted = null,
            onMute = null,
            onClose = {},
            still = true,
        )
    }
}

private fun prefs(context: Context) = context.getSharedPreferences("replay_year", Context.MODE_PRIVATE)

private fun readMuted(context: Context): Boolean =
    runCatching { prefs(context).getBoolean("muted", false) }.getOrDefault(false)

private fun writeMuted(context: Context, muted: Boolean) {
    runCatching { prefs(context).edit().putBoolean("muted", muted).apply() }
}

private const val PAGE_MS = 15_000f
private const val BUILD_MIN_MS = 1_200L
private const val BUILD_MAX_MS = 2_500L
private const val LOOKUPS_AT_ONCE = 3
private const val PRIME_AFTER_MS = 1_200L
private const val SNAP_LEAD_MS = 250L
private const val SWIPE_PX = 90f
