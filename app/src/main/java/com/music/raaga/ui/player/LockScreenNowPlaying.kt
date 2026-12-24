package com.music.raaga.ui.player

import android.content.Context
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.request.ImageRequest
import com.music.raaga.R
import com.music.raaga.data.canvas.CanvasArtwork
import com.music.raaga.data.lyrics.LyricLine
import com.music.raaga.data.model.PLAYER_ART_PX
import com.music.raaga.data.model.Song
import com.music.raaga.data.model.artworkAt
import com.music.raaga.data.settings.AppSettings
import com.music.raaga.playback.PlaybackPosition
import com.music.raaga.ui.haptics.Haptic
import com.music.raaga.ui.haptics.rememberHaptics
import com.music.raaga.ui.icons.RaagaIcons
import java.util.Locale

/**
 * The lock screen card's contents, drawn with the main player's own parts so
 * the two read as one design: its title and artist marquee, favorite toggle,
 * transport glyphs, scrubber, and colour-dodged chrome.
 */
@Composable
fun LockScreenNowPlaying(
    song: Song,
    isPlaying: Boolean,
    isLoading: Boolean,
    positionMs: () -> Long,
    durationMs: Long,
    liked: Boolean,
    canLike: Boolean,
    hasNext: Boolean,
    onToggleLike: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    /** The lyrics are up over the blurred screen above the card. */
    lyricsOpen: Boolean,
    onToggleLyrics: () -> Unit,
    /** The sideways skip, whose slide the credits follow; see [lockScreenTrackSwipe]. */
    swipe: LockScreenTrackSwipe,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalPlayerChrome provides true) {
        Column(modifier.fillMaxWidth()) {
            SlidingSongInfo(
                song = song,
                transition = swipe.transition,
                modifier = Modifier.fillMaxWidth().additiveChrome(true),
            ) { infoSong -> LockCredits(infoSong) }
            Spacer(Modifier.height(10.dp))
            LockScrubber(positionMs = positionMs, durationMs = durationMs, onSeek = onSeek)
            Spacer(Modifier.height(4.dp))
            LockTransport(
                isPlaying = isPlaying,
                isLoading = isLoading,
                liked = liked,
                canLike = canLike,
                hasNext = hasNext,
                onToggleLike = onToggleLike,
                onPrevious = onPrevious,
                onPlayPause = onPlayPause,
                onNext = onNext,
                lyricsOpen = lyricsOpen,
                onToggleLyrics = onToggleLyrics,
            )
        }
    }
}

@Composable
private fun LockCredits(song: Song) {
    var titleOverflowing by remember(song.videoId) { mutableStateOf(false) }
    val artistColor = chromeWhite(0.55f)
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MarqueeText(
            text = song.title,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = LOCK_CREDIT_SIZE),
            color = Color.White,
            leading = if (song.isExplicit == true) {
                { ExplicitBadge(color = artistColor) }
            } else {
                null
            },
            onOverflowChange = { titleOverflowing = it },
        )
        MarqueeText(
            text = song.artist,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.W500, fontSize = LOCK_CREDIT_SIZE),
            color = artistColor,
            startDelayMillis = if (titleOverflowing) LOCK_MARQUEE_STAGGER_MS else 0L,
        )
    }
}

private val LOCK_CREDIT_SIZE = 18.sp
private const val LOCK_MARQUEE_STAGGER_MS = 2_000L

@Composable
private fun LockScrubber(positionMs: () -> Long, durationMs: Long, onSeek: (Long) -> Unit) {
    var scrub by remember { mutableStateOf<Float?>(null) }
    val duration = durationMs.coerceAtLeast(0L)
    val played = scrub?.let { (it * duration).toLong() } ?: positionMs().coerceIn(0L, duration)
    val fraction = scrub ?: if (duration > 0) played.toFloat() / duration else 0f
    val timeStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp)
    val timeColor = brightRowInk()
    val ink = sliderInk()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = lockTime(played),
            style = timeStyle,
            color = timeColor,
            modifier = Modifier.widthIn(min = 36.dp).brightRowChrome(true),
        )
        ThinSlider(
            value = fraction.coerceIn(0f, 1f),
            onValueChange = { scrub = it },
            onValueChangeFinished = {
                scrub?.takeIf { duration > 0 }?.let { onSeek((it * duration).toLong()) }
                scrub = null
            },
            idleHeight = 6.dp,
            activeHeight = 11.dp,
            vibrant = ink != null,
            activeColor = ink?.active ?: Color.White.copy(alpha = 0.92f),
            inactiveColor = ink?.inactive ?: Color.White.copy(alpha = 0.26f),
            markerColor = ink?.marker ?: Color.White.copy(alpha = 0.5f),
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        Text(
            text = "-" + lockTime((duration - played).coerceAtLeast(0L)),
            style = timeStyle.copy(textAlign = TextAlign.End),
            color = timeColor,
            modifier = Modifier.widthIn(min = 40.dp).brightRowChrome(true),
        )
    }
}

private fun lockTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(Locale.ROOT, total / 60, total % 60)
}

@Composable
private fun LockTransport(
    isPlaying: Boolean,
    isLoading: Boolean,
    liked: Boolean,
    canLike: Boolean,
    hasNext: Boolean,
    onToggleLike: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    lyricsOpen: Boolean,
    onToggleLyrics: () -> Unit,
) {
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val useStarFavorite by AppSettings.useStarFavorite.collectAsStateWithLifecycle()
    val previousMotion = rememberPlayerSkipMotion(active = true, reduceMotion = reduceAnimation)
    val nextMotion = rememberPlayerSkipMotion(active = true, reduceMotion = reduceAnimation)
    val playPauseMotion = rememberExpandedPlayPauseMotion(
        isPlaying = isPlaying,
        active = !isLoading,
        reduceMotion = reduceAnimation,
    )
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (canLike) {
            val favoriteIcon = if (liked) {
                if (useStarFavorite) RaagaIcons.StarFilled else Icons.Rounded.Favorite
            } else {
                if (useStarFavorite) RaagaIcons.Star else Icons.Rounded.FavoriteBorder
            }
            BottomGlyph(
                icon = favoriteIcon,
                contentDescription = stringResource(if (liked) R.string.remove_from_liked else R.string.like),
                onClick = onToggleLike,
                haptic = if (liked) Haptic.ToggleOff else Haptic.ToggleOn,
                iconSize = 25.dp,
                vibrant = true,
            )
        } else {
            Spacer(Modifier.size(34.dp))
        }
        TransportGlyph(
            icon = R.drawable.ic_player_previous,
            contentDescription = stringResource(R.string.widget_previous),
            size = LOCK_SKIP_SIZE,
            touchSize = LOCK_TOUCH_SIZE,
            heightScale = PLAYER_SKIP_HEIGHT_SCALE,
            onClick = onPrevious,
            haptic = Haptic.SkipPrevious,
            skipMotion = previousMotion,
            skipPrevious = true,
        )
        if (isLoading && !isPlaying) {
            Box(Modifier.size(LOCK_TOUCH_SIZE), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(26.dp))
            }
        } else {
            TransportGlyph(
                icon = if (isPlaying) R.drawable.ic_player_pause else R.drawable.ic_player_play,
                contentDescription = stringResource(if (isPlaying) R.string.pause else R.string.play),
                size = LOCK_PLAY_SIZE,
                touchSize = LOCK_TOUCH_SIZE,
                onClick = onPlayPause,
                haptic = if (isPlaying) Haptic.Pause else Haptic.Resume,
                playPauseMotion = playPauseMotion,
            )
        }
        TransportGlyph(
            icon = R.drawable.ic_player_next,
            contentDescription = stringResource(R.string.widget_next),
            size = LOCK_SKIP_SIZE,
            touchSize = LOCK_TOUCH_SIZE,
            heightScale = PLAYER_SKIP_HEIGHT_SCALE,
            onClick = onNext,
            enabled = hasNext,
            haptic = Haptic.SkipNext,
            skipMotion = nextMotion,
        )
        BottomGlyph(
            icon = RaagaIcons.LyricsQuote,
            contentDescription = stringResource(if (lyricsOpen) R.string.close_lyrics else R.string.open_lyrics),
            onClick = onToggleLyrics,
            highlighted = lyricsOpen,
            vibrant = true,
        )
    }
}

private val LOCK_PLAY_SIZE = 44.dp
private val LOCK_SKIP_SIZE = 32.dp
private val LOCK_TOUCH_SIZE = 54.dp

@Stable
class LockScreenTrackSwipe internal constructor(internal val transition: SongInfoTransition)

@Composable
fun rememberLockScreenTrackSwipe(song: Song): LockScreenTrackSwipe {
    val scope = rememberCoroutineScope()
    val swipe = remember(scope) { LockScreenTrackSwipe(SongInfoTransition(scope)) }
    SideEffect { swipe.transition.observe(song) }
    DisposableEffect(swipe) { onDispose { swipe.transition.clear() } }
    return swipe
}

@Composable
fun Modifier.lockScreenTrackSwipe(
    swipe: LockScreenTrackSwipe,
    song: Song,
    queue: List<Song>,
    queueIndex: Int,
    hasPrevious: Boolean,
    hasNext: Boolean,
    currentSong: () -> Song?,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
): Modifier {
    val haptics = rememberHaptics()
    val threshold = with(LocalDensity.current) { 72.dp.toPx() }
    val begin by rememberUpdatedState {
        swipe.transition.beginDrag(
            song = song,
            next = songInfoNeighbour(queue, queueIndex, next = true, available = hasNext),
            previous = songInfoNeighbour(queue, queueIndex, next = false, available = hasPrevious),
        )
    }
    val release by rememberUpdatedState { total: Float ->
        when {
            total <= -threshold && hasNext -> {
                haptics.play(Haptic.SkipNext)
                swipe.transition.finishDrag(next = true, currentSong = currentSong, canSlide = { true }, action = onNext)
            }
            total >= threshold && hasPrevious -> {
                haptics.play(Haptic.SkipPrevious)
                swipe.transition.finishDrag(next = false, currentSong = currentSong, canSlide = { true }, action = onPrevious)
            }
            else -> swipe.transition.cancelDrag()
        }
    }
    return pointerInput(swipe) {
        var total = 0f
        var accepted = false
        detectHorizontalDragGestures(
            onDragStart = {
                total = 0f
                accepted = begin()
            },
            onDragCancel = { if (accepted) swipe.transition.cancelDrag() },
            onDragEnd = { if (accepted) release(total) },
            onHorizontalDrag = { change, delta ->
                if (!accepted) return@detectHorizontalDragGestures
                change.consume()
                total += delta
                swipe.transition.dragBy(total)
            },
        )
    }
}

fun CanvasArtwork.lockScreenRendition(windowWidth: Dp): CanvasArtwork =
    nowPlayingRendition(playerFillsWindow(windowWidth))

fun lockScreenCoverRequest(context: Context, artworkUrl: String?): ImageRequest.Builder =
    playerCoverRequest(context, artworkUrl.artworkAt(PLAYER_ART_PX))

@Composable
fun LockScreenLyrics(
    lines: List<LyricLine>?,
    trackKey: String,
    looking: Boolean,
    position: PlaybackPosition,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    focusTop: Dp,
    modifier: Modifier = Modifier,
) {
    val offsetMs by AppSettings.lyricsOffsetMs.collectAsStateWithLifecycle()
    PlaybackPositionScope({ adjustedLyricsPosition(position.positionMs, offsetMs) }) { lyricsPositionMs ->
        LyricsPanel(
            lines = lines.orEmpty(),
            trackKey = trackKey,
            positionMs = lyricsPositionMs,
            looking = looking,
            isPlaying = isPlaying && position.advancing,
            onSeekToLine = { onSeek(adjustedLyricsSeekTarget(it, offsetMs)) },
            controlsOpen = true,
            onRevealControls = {},
            onHideControls = {},
            focusTop = focusTop,
            modifier = modifier,
        )
    }
}
