package com.music.raaga.ui.components

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.animateColorAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.draw.alpha
import com.music.raaga.data.model.isMatchMissing
import com.music.raaga.data.model.isMatchPending
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.raaga.data.LibrarySongAggregator
import com.music.raaga.data.LocalMediaRepository
import com.music.raaga.data.NetworkMonitor
import com.music.raaga.data.aifilter.AiSongs
import com.music.raaga.data.settings.AppSettings
import com.music.raaga.ui.player.ExplicitBadge
import com.music.raaga.data.podcast.PodcastEpisodeStore
import com.music.raaga.download.Downloads
import com.music.raaga.playback.isLocallyPlayable
import com.music.raaga.ui.haptics.Haptic
import com.music.raaga.ui.haptics.rememberHaptics
import kotlin.math.abs
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import coil3.compose.AsyncImage
import com.music.raaga.R
import com.music.raaga.data.model.ROW_ART_PX
import com.music.raaga.data.model.Song
import com.music.raaga.data.model.artworkAt
import com.music.raaga.ui.graphics.fadingEdges
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.border

@Composable
fun Modifier.thumbnailBorder(shape: Shape): Modifier = this.border(
    width = 1.dp,
    color = if (isSystemInDarkTheme()) Color.White.copy(alpha = 0.15f) else Color.Black.copy(alpha = 0.15f),
    shape = shape,
)

/**
 * The left and right inset every page's content sits at.
 *
 * It is the same inset the mini player and the tab bar float at, so the edge of
 * a track row, a card or a heading lines up with the edge of the bars stacked
 * below them rather than stepping in from them. One constant, shared by the
 * bars and the pages, is what keeps that true.
 */
val PAGE_GUTTER = 10.dp

/** Horizontal outer padding shared by floating bars and pages. */
val BAR_GUTTER = PAGE_GUTTER

/** Where a divider under a track row starts: clear of the 52dp of artwork. */
val ROW_DIVIDER_INSET = PAGE_GUTTER + 68.dp

/**
 * How wide the floating bars at the foot of the page — the tab bar and the mini
 * player above it — are ever allowed to get.
 *
 * Both are fixed rows of controls with a fixed amount to say, not content that
 * benefits from room, and a phone is the width they were spaced for. Run right
 * across a tablet the four tabs end up a hand apart with their labels marooned
 * in the middle of nothing, and the mini player puts its artwork and its buttons
 * at opposite ends of the screen with a lake of frosted glass between. Past this
 * they stop growing and centre themselves over the page instead.
 *
 * Set clear of the widest phone (448dp less the two [PAGE_GUTTER]s is 428dp), so
 * on a phone it does nothing and the bars still line up with the page's content.
 */
val FLOATING_BAR_MAX_WIDTH = 440.dp

/**
 * Width of a card in the compact carousels — home shelves, library shelves and
 * the artist page's releases alike.
 *
 * Sized so a phone-width row shows two cards whole with the edge of a third
 * showing: enough to say the row scrolls without a card being half a card.
 */
val SHELF_CARD_WIDTH = 150.dp

/** A song title with the catalogue-standard outlined E for explicit audio. */
@Composable
fun ExplicitSongTitle(
    song: Song,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    badgeColor: Color = color,
    fadeOverflow: Boolean = false,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (song.isExplicit == true) {
            // Apple-style explicit badge
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(3.dp))
                    .background(badgeColor.copy(alpha = 0.18f))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text(
                    text = "E",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 12.sp,
                    ),
                    color = badgeColor.copy(alpha = 0.88f),
                )
            }
            Spacer(Modifier.width(6.dp))
        }
        if (fadeOverflow) {
            FadingLine(
                text = song.title,
                style = style,
                color = color,
                modifier = Modifier.weight(1f, fill = false),
            )
        } else {
            Text(
                text = song.title,
                style = style,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        val aiFlagged by AiSongs.flagged.collectAsStateWithLifecycle()
        if (song.videoId in aiFlagged) {
            Spacer(Modifier.width(6.dp))
            AiBadge(badgeColor)
        }
    }
}

/**
 * The AI-generated mark: "AI" in a hairline pill, after the title. Only says what
 * [AiSongs] already knows; the queue and the player menu ask it to look songs up.
 */
@Composable
fun AiBadge(color: Color, modifier: Modifier = Modifier) {
    Text(
        text = "AI",
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = color,
        maxLines = 1,
        modifier = modifier
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp),
    )
}

/**
 * What goes before a title in the player: the explicit mark, then the "AI" one; null when the
 * song carries neither. Has the playing song looked up, so its badge appears without the queue open.
 */
@Composable
fun titleBadges(song: Song, color: Color): (@Composable () -> Unit)? {
    LaunchedEffect(song.videoId) { AiSongs.request(listOf(song.videoId)) }
    val aiFlagged by AiSongs.flagged.collectAsStateWithLifecycle()
    val ai = song.videoId in aiFlagged
    val explicit = song.isExplicit == true
    if (!ai && !explicit) return null
    return {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (explicit) ExplicitBadge(color)
            if (explicit && ai) Spacer(Modifier.width(6.dp))
            if (ai) AiBadge(color)
        }
    }
}

/**
 * One line of text that, where it is too long for its width, fades out at its
 * end rather than ending in an ellipsis — see [fadingEdges].
 */
@Composable
fun FadingLine(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    var overflowing by remember { mutableStateOf(false) }
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        onTextLayout = { overflowing = it.didOverflowWidth },
        // Only where it overflows: the fade is a layer of its own, and a line
        // that fits has nothing to fade.
        modifier = modifier.then(if (overflowing) Modifier.fadingEdges(LINE_FADE, end = FullFade) else Modifier),
    )
}

/**
 * How far a line too long for its space takes to fade out: measured off Apple
 * Music's mini player, about 37pt, ending at the edge of the line's space.
 */
val LINE_FADE = 36.dp

private val FullFade = { 1f }
private const val HERO_CARD_FRACTION = 0.70f

/**
 * How wide a lead-shelf card is ever allowed to get.
 *
 * The fraction alone is a phone measurement wearing a percent sign: 70% of a
 * tablet is a card the better part of a foot across, and a hero card is a
 * caption over some artwork rather than a canvas — blown up that far it stops
 * being the top of a feed and becomes a poster with a shelf hiding under it.
 *
 * Set just clear of what the widest phone asks for (0.70 of 448dp is 314dp), so
 * every phone keeps the width the fraction gives it and only a screen wider than
 * any phone is held back to it.
 */
private val HERO_CARD_MAX_WIDTH = 320.dp

/** A lead-shelf card's proportions: a touch taller than it is wide. */
const val HERO_CARD_RATIO = 0.92f

/**
 * How wide a lead-shelf card should be in a row [available] wide — the shared
 * answer for the real shelf and for the skeleton that stands in for it, which
 * have to agree to the pixel or the feed jumps when the data lands.
 *
 * Given the row's own width rather than the window's, so it is still right in
 * the narrower column a tablet leaves once the player has taken its pane.
 * Height follows from [HERO_CARD_RATIO], so the card keeps its shape at any
 * width.
 */
fun heroCardWidth(available: Dp): Dp = minOf(available * HERO_CARD_FRACTION, HERO_CARD_MAX_WIDTH)

/** Share of the row a page of tracks takes, so the next page peeks in past it. */
private const val TRACK_COLUMN_FRACTION = 0.88f

/**
 * How wide a sideways-paging column of track rows is ever allowed to get.
 *
 * Same trap [HERO_CARD_MAX_WIDTH] answers, and worse for a list: a track row is
 * artwork, a title and a subtitle, none of which have any use for more room. At
 * 88% of a tablet the row's contents stay their own size and the space all lands
 * between the title and the overflow button, so four songs eat the width of the
 * screen and read as a page half-filled rather than a shelf.
 *
 * 400dp clears what the widest phone asks for (0.88 of 448dp is 394dp), so every
 * phone keeps the width the fraction gives it and only a tablet is held back —
 * to a column near a phone's own width, which is the size these rows were drawn
 * at, with the next page showing beside it.
 */
private val TRACK_COLUMN_MAX_WIDTH = 400.dp

/**
 * How wide a column of track rows should be in a row [available] wide — shared
 * by Home's Recents, an artist's Top songs, and the skeletons that stand in for
 * them, which have to agree to the pixel or the page jumps when the data lands.
 */
fun trackColumnWidth(available: Dp): Dp =
    minOf(available * TRACK_COLUMN_FRACTION, TRACK_COLUMN_MAX_WIDTH)

/** How many cards sit across a library grid row, and how wide each lands. */
data class LibraryGridSpec(val columns: Int, val cardWidth: Dp)

/**
 * The narrowest a library grid card is let get before another column gives way.
 *
 * Deliberately the same 140.dp minimum the Local Music and Downloads grids pass
 * to `GridCells.Adaptive`, so a cover on a "Show all" page is the same size as
 * the same cover on those pages rather than noticeably smaller.
 */
private val LIBRARY_GRID_MIN_CARD_WIDTH = 140.dp

/** Gap between cards in a library grid, in both directions. */
val LIBRARY_GRID_SPACING = 12.dp

private const val LIBRARY_GRID_MIN_COLUMNS = 2

/** Library shelves never grow past this many across, however wide the screen. */
private const val LIBRARY_GRID_MAX_COLUMNS = 5

/**
 * How a Library shelf's full "Show all" page lays out as a grid, in
 * [available] dp of row — see `LibraryGridPage`.
 *
 * Columns follow from [LIBRARY_GRID_MIN_CARD_WIDTH] — as many as fit — rather
 * than from a fixed count, so a phone settles on 2 and a tablet fills out
 * towards the 5-column ceiling. This is the same arithmetic `GridCells.Adaptive`
 * runs, at the same minimum, gutter and spacing the Local Music and Downloads
 * grids use, which is what keeps a card here the size of a card there. Every
 * width is already in dp, which is what
 * makes this "based on device width and dpi" rather than a raw pixel count: a
 * dp reads the same physical size on a 420ppi phone as on a 160ppi tablet, so
 * the column count tracks how much room there actually is rather than how
 * many pixels the panel happens to report.
 *
 * The shelf's own preview row on the Library page itself is unrelated — it
 * keeps the fixed [SHELF_CARD_WIDTH] every other shelf uses and a flat
 * five-card cap rather than a width-derived one, so a card is the same size
 * whether the row it's in scrolls or not. See `LibraryGridShelf`.
 */
fun libraryGrid(available: Dp): LibraryGridSpec {
    val raw = ((available + LIBRARY_GRID_SPACING) / (LIBRARY_GRID_MIN_CARD_WIDTH + LIBRARY_GRID_SPACING))
        .toInt()
    val columns = raw.coerceIn(LIBRARY_GRID_MIN_COLUMNS, LIBRARY_GRID_MAX_COLUMNS)
    val cardWidth = (available - LIBRARY_GRID_SPACING * (columns - 1)) / columns
    return LibraryGridSpec(columns, cardWidth)
}

/**
 * One track row, used by search, library and detail pages.
 *
 * Swiping it either way queues the track or plays it next, per
 * [AppSettings.swipeToPlayNext] — the row springs back rather than
 * dismissing, since nothing is being removed. Long-press opens the actions
 * menu.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SongRow(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: (() -> Unit)? = null,
    /**
     * What the trailing ⋮ does, when it should differ from [onLongPress].
     *
     * Defaults to the long-press, since on most pages the two are the same
     * menu. Downloads is the exception: holding a row there starts a
     * multi-selection, and the ⋮ has to stay the actions sheet rather than
     * silently tick a checkbox.
     */
    onMore: (() -> Unit)? = null,
    onSwipeToQueue: ((SongSwipeAction) -> Unit)? = null,
    /**
     * What the row paints over the swipe reveal as it slides back.
     *
     * It has to be the colour of the page the row is *on*, not the theme's
     * background — an album page tinted from its sleeve would otherwise drag a
     * black band across itself on every swipe.
     */
    rowBackground: Color = MaterialTheme.colorScheme.background,
    /**
     * Drawn in place of the artwork, for lists where every row would otherwise
     * repeat the same cover — an album's own track listing.
     */
    trackNumber: Int? = null,
    /**
     * The artist line, and the track number when there is one.
     *
     * A page tinted from its artwork wants this brighter than the flat feeds
     * do: the usual dim grey is pitched against black, and against a mid-toned
     * wash it stops being legible as a second line and starts disappearing.
     */
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    /**
     * What the badge on an already-downloaded row is tinted, or null to leave
     * those rows unmarked.
     *
     * Null is for the Downloads page itself, where every row qualifies and the
     * badge would say nothing. The colour is a parameter for the same reason
     * [subtitleColor] is: a page tinted from its artwork draws its accent from
     * the sleeve, and the theme's primary against that wash is exactly the
     * kind of thing that reads as pasted on.
     */
    downloadedTint: Color? = MaterialTheme.colorScheme.primary,
    /** Whether this row is the current item in the player's queue. */
    isCurrent: Boolean = false,
    /** Distinguishes active playback from the same current item while paused. */
    isPlaying: Boolean = false,
    /** Accent supplied by artwork-tinted pages. */
    activeTint: Color = MaterialTheme.colorScheme.primary,
    /** True while a Downloads row belongs to the current multi-selection. */
    selected: Boolean = false,
    /** Action when swiping Left-to-Right (e.g. remove from playlist or delete download). */
    onSwipeDelete: (() -> Unit)? = null,
    /** Label to show on Left-to-Right swipe (defaults to Delete). */
    swipeDeleteLabel: String? = null,
    /** Whether to render track duration beside the actions button. */
    showDuration: Boolean = true,
    /** When true (addons search), leads the subtitle with any source quality badge. */
    showSourceQuality: Boolean = false,
) {
    val haptics = rememberHaptics()
    val swipeStateHolder = remember { mutableStateOf<SwipeToDismissBoxState?>(null) }
    var boxWidth by remember { mutableFloatStateOf(0f) }

    val currentOnSwipeToQueue by rememberUpdatedState(onSwipeToQueue)
    val currentOnSwipeDelete by rememberUpdatedState(onSwipeDelete)
    val swipeToPlayNext by AppSettings.swipeToPlayNext.collectAsStateWithLifecycle()
    val currentSwipeToPlayNext by rememberUpdatedState(swipeToPlayNext)

    val swipeState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            val offset = try { swipeStateHolder.value?.requireOffset() ?: 0f } catch (e: Exception) { 0f }
            val armAt = boxWidth * 0.45f
            if (abs(offset) >= armAt) {
                val isStartToEnd = value == SwipeToDismissBoxValue.StartToEnd || offset > 0f
                if (isStartToEnd && currentOnSwipeDelete != null) {
                    haptics.play(Haptic.Select)
                    currentOnSwipeDelete?.invoke()
                } else if (currentOnSwipeToQueue != null) {
                    val action = resolveSongSwipeAction(
                        startToEnd = isStartToEnd,
                        swipeToPlayNext = currentSwipeToPlayNext,
                    )
                    haptics.play(Haptic.Select)
                    currentOnSwipeToQueue?.invoke(action)
                }
            }
            false // never actually dismiss; snap back
        },
        positionalThreshold = { distance -> distance * 0.5f },
    )
    swipeStateHolder.value = swipeState

    if (onSwipeToQueue == null && onSwipeDelete == null) {
        SongRowContent(
            song = song,
            onClick = onClick,
            onLongPress = onLongPress,
            onMore = onMore ?: onLongPress,
            modifier = modifier,
            trackNumber = trackNumber,
            subtitleColor = subtitleColor,
            downloadedTint = downloadedTint,
            isCurrent = isCurrent,
            isPlaying = isPlaying,
            activeTint = activeTint,
            selected = selected,
            showDuration = showDuration,
            showSourceQuality = showSourceQuality,
        )
        return
    }

    // The row reveals its action from the first pixel of the drag, but it only
    // *commits* past 45% of the width — so without this the label is a promise
    // the finger can't check. One light tick at the crossing is the whole point:
    // let go now and it triggers.
    LaunchedEffect(swipeState, boxWidth) {
        if (boxWidth <= 0f) return@LaunchedEffect
        val armAt = boxWidth * 0.45f
        var armed = false
        snapshotFlow { try { swipeState.requireOffset() } catch (e: Exception) { 0f } }
            .collect { offset ->
                val canAct = (offset > 0f && (currentOnSwipeDelete != null || currentOnSwipeToQueue != null)) || (offset < 0f && currentOnSwipeToQueue != null)
                val travelled = abs(offset)
                when {
                    canAct && !armed && travelled >= armAt -> {
                        armed = true
                        haptics.play(Haptic.Tick)
                    }
                    // Silent, and with hysteresis: dragging back under the line
                    // re-arms, but so does the spring-back after a successful
                    // trigger, and that must not buzz the same gesture twice.
                    armed && travelled < armAt * 0.8f -> armed = false
                }
            }
    }

    SwipeToDismissBox(
        state = swipeState,
        modifier = modifier.onSizeChanged { boxWidth = it.width.toFloat() },
        enableDismissFromStartToEnd = (currentOnSwipeDelete != null || currentOnSwipeToQueue != null),
        enableDismissFromEndToStart = (currentOnSwipeToQueue != null),
        backgroundContent = {
            SongSwipeBackground(
                swipeState = swipeState,
                canDelete = currentOnSwipeDelete != null,
                deleteLabel = swipeDeleteLabel,
                canQueue = currentOnSwipeToQueue != null,
            )
        },
    ) {
        SongRowContent(
            song = song,
            onClick = onClick,
            onLongPress = onLongPress,
            onMore = onMore ?: onLongPress,
            modifier = Modifier.background(rowBackground),
            trackNumber = trackNumber,
            subtitleColor = subtitleColor,
            downloadedTint = downloadedTint,
            isCurrent = isCurrent,
            isPlaying = isPlaying,
            activeTint = activeTint,
            selected = selected,
            showDuration = showDuration,
            showSourceQuality = showSourceQuality,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SongSwipeBackground(
    swipeState: SwipeToDismissBoxState,
    canDelete: Boolean,
    deleteLabel: String?,
    canQueue: Boolean,
) {
    val playNext by AppSettings.swipeToPlayNext.collectAsStateWithLifecycle()
    val startAction = resolveSongSwipeAction(startToEnd = true, swipeToPlayNext = playNext)
    val endAction = resolveSongSwipeAction(startToEnd = false, swipeToPlayNext = playNext)
    val defaultDeleteText = stringResource(R.string.delete)
    val resolvedDeleteLabel = deleteLabel ?: defaultDeleteText

    val offset = try { swipeState.requireOffset() } catch (e: Exception) { 0f }
    val isLeftToRight = offset > 0f
    val bgColor = if (isLeftToRight) {
        if (canDelete) Color(0xFFEF4444).copy(alpha = 0.22f)
        else if (canQueue) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
        else Color.Transparent
    } else {
        if (canQueue) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .drawWithContent {
                val currentOffset = try { swipeState.requireOffset() } catch (e: Exception) { 0f }
                if (currentOffset > 0f && (canDelete || canQueue)) {
                    clipRect(left = 0f, top = 0f, right = currentOffset, bottom = size.height) {
                        this@drawWithContent.drawContent()
                    }
                } else if (currentOffset < 0f && canQueue) {
                    clipRect(left = size.width + currentOffset, top = 0f, right = size.width, bottom = size.height) {
                        this@drawWithContent.drawContent()
                    }
                }
            }
            .background(bgColor)
            .padding(horizontal = PAGE_GUTTER + 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        if (canDelete) {
            DeleteSwipeLabel(resolvedDeleteLabel)
        } else if (canQueue) {
            QueueSwipeLabel(playNext = startAction == SongSwipeAction.PLAY_NEXT)
        } else {
            Spacer(Modifier.width(1.dp))
        }

        if (canQueue) {
            QueueSwipeLabel(playNext = endAction == SongSwipeAction.PLAY_NEXT)
        } else {
            Spacer(Modifier.width(1.dp))
        }
    }
}

@Composable
private fun DeleteSwipeLabel(label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Rounded.Delete,
            contentDescription = null,
            tint = Color(0xFFEF4444),
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = Color(0xFFEF4444),
        )
    }
}

@Composable
private fun QueueSwipeLabel(playNext: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (playNext) Icons.Rounded.PlaylistPlay else Icons.Rounded.PlaylistAdd,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(if (playNext) R.string.play_next else R.string.queue),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** Queue action triggered by swiping a track row horizontally. */
enum class SongSwipeAction {
    ADD_TO_QUEUE,
    PLAY_NEXT,
}

/**
 * Maps a directional swipe ([startToEnd] = right swipe in LTR, left swipe in RTL)
 * to its queue action. By default, Start->End adds to queue and End->Start plays next;
 * enabling [swipeToPlayNext] swaps the two directions.
 */
fun resolveSongSwipeAction(
    startToEnd: Boolean,
    swipeToPlayNext: Boolean,
): SongSwipeAction = when {
    startToEnd -> if (swipeToPlayNext) SongSwipeAction.PLAY_NEXT else SongSwipeAction.ADD_TO_QUEUE
    else -> if (swipeToPlayNext) SongSwipeAction.ADD_TO_QUEUE else SongSwipeAction.PLAY_NEXT
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSwipeBackground(swipeState: SwipeToDismissBoxState) {
    val playNext by AppSettings.swipeToPlayNext.collectAsStateWithLifecycle()
    val startAction = resolveSongSwipeAction(startToEnd = true, swipeToPlayNext = playNext)
    val endAction = resolveSongSwipeAction(startToEnd = false, swipeToPlayNext = playNext)
    Row(
        modifier = Modifier
            .fillMaxSize()
            .drawWithContent {
                val offset = try { swipeState.requireOffset() } catch (e: Exception) { 0f }
                if (offset > 0f) {
                    clipRect(left = 0f, top = 0f, right = offset, bottom = size.height) {
                        this@drawWithContent.drawContent()
                    }
                } else if (offset < 0f) {
                    clipRect(left = size.width + offset, top = 0f, right = size.width, bottom = size.height) {
                        this@drawWithContent.drawContent()
                    }
                }
            }
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
            .padding(horizontal = PAGE_GUTTER),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        QueueSwipeLabel(playNext = startAction == SongSwipeAction.PLAY_NEXT)
        QueueSwipeLabel(playNext = endAction == SongSwipeAction.PLAY_NEXT)
    }
}

/**
 * Wraps any composable with swipe-to-queue behavior (haptic feedback, peek reveal, and auto-snap back).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeToQueueBox(
    onSwipeToQueue: ((SongSwipeAction) -> Unit)?,
    modifier: Modifier = Modifier,
    rowBackground: Color = MaterialTheme.colorScheme.background,
    content: @Composable () -> Unit,
) {
    if (onSwipeToQueue == null) {
        content()
        return
    }
    val haptics = rememberHaptics()
    val swipeStateHolder = remember { mutableStateOf<SwipeToDismissBoxState?>(null) }
    var boxWidth by remember { mutableFloatStateOf(0f) }
    val currentOnSwipeToQueue by rememberUpdatedState(onSwipeToQueue)
    val swipeToPlayNext by AppSettings.swipeToPlayNext.collectAsStateWithLifecycle()
    val currentSwipeToPlayNext by rememberUpdatedState(swipeToPlayNext)

    val swipeState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value != SwipeToDismissBoxValue.Settled && currentOnSwipeToQueue != null) {
                val offset = try { swipeStateHolder.value?.requireOffset() ?: 0f } catch (e: Exception) { 0f }
                if (abs(offset) >= boxWidth * 0.45f) {
                    val action = resolveSongSwipeAction(
                        startToEnd = value == SwipeToDismissBoxValue.StartToEnd || offset > 0f,
                        swipeToPlayNext = currentSwipeToPlayNext,
                    )
                    haptics.play(Haptic.Select)
                    currentOnSwipeToQueue?.invoke(action)
                }
            }
            false // never actually dismiss; snap back
        },
        positionalThreshold = { distance -> distance * 0.5f },
    )
    swipeStateHolder.value = swipeState

    LaunchedEffect(swipeState, boxWidth) {
        if (boxWidth <= 0f) return@LaunchedEffect
        val armAt = boxWidth * 0.45f
        var armed = false
        snapshotFlow { try { swipeState.requireOffset() } catch (e: Exception) { 0f } }
            .collect { offset ->
                val travelled = abs(offset)
                when {
                    !armed && travelled >= armAt -> {
                        armed = true
                        haptics.play(Haptic.Tick)
                    }
                    armed && travelled < armAt * 0.8f -> armed = false
                }
            }
    }

    SwipeToDismissBox(
        state = swipeState,
        modifier = modifier.onSizeChanged { boxWidth = it.width.toFloat() },
        backgroundContent = { QueueSwipeBackground(swipeState) },
    ) {
        Box(Modifier.background(rowBackground)) {
            content()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongRowContent(
    song: Song,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    onMore: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trackNumber: Int? = null,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    downloadedTint: Color? = MaterialTheme.colorScheme.primary,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    activeTint: Color = MaterialTheme.colorScheme.primary,
    selected: Boolean = false,
    showDuration: Boolean = true,
    showSourceQuality: Boolean = false,
) {
    val titleColor by animateColorAsState(
        targetValue = if (isCurrent) activeTint else MaterialTheme.colorScheme.onBackground,
        label = "song row title",
    )
    val activeBackground by animateColorAsState(
        targetValue = if (isCurrent || selected) activeTint.copy(alpha = 0.14f) else Color.Transparent,
        label = "song row background",
    )
    val isOffline by NetworkMonitor.isOffline.collectAsStateWithLifecycle()
    val savedDownloads by Downloads.saved.collectAsStateWithLifecycle()
    val downloaded = song.isLocallyPlayable(savedDownloads)
    val offlineUnavailable = isOffline && !downloaded
    val matching = song.isMatchPending
    val unavailable = song.isMatchMissing || offlineUnavailable
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (unavailable) 0.45f else 1f)
            .background(activeBackground)
            .combinedClickable(onClick = onClick, onLongClick = onLongPress)
            .padding(horizontal = PAGE_GUTTER, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (trackNumber != null) {
            // Same 52dp the artwork would take, so a numbered list and an
            // illustrated one share a left edge and a divider inset.
            Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                if (isCurrent) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.now_playing),
                        tint = activeTint,
                        modifier = Modifier.size(22.dp),
                    )
                } else {
                    Text(
                        text = "$trackNumber",
                        style = MaterialTheme.typography.bodyLarge,
                        color = subtitleColor,
                    )
                }
            }
        } else {
            AsyncImage(
                model = rememberRemoteArtworkUrl(song)?.artworkAt(ROW_ART_PX),
                contentDescription = null,
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .thumbnailBorder(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            ExplicitSongTitle(
                song = song,
                style = MaterialTheme.typography.titleMedium,
                color = titleColor,
            )
            Spacer(Modifier.height(2.dp))
            val subtitle = listOfNotNull(
                song.artist.takeIf { it.isNotBlank() },
                song.downloadFormat,
            ).joinToString(" · ")
            val quality = if (showSourceQuality) song.sourceQualityBadge() else null
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (quality != null) {
                    SourceQualityBadge(
                        quality = quality,
                        color = subtitleColor,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text(
                    text = if (quality != null && subtitle.isNotEmpty()) " · $subtitle" else subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!song.lyricsSnippet.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "♫ \"${song.lyricsSnippet}\"",
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (downloadedTint != null) {
            DownloadedBadge(song.videoId, downloadedTint, isDownloaded = downloaded)
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = stringResource(R.string.selected),
                tint = activeTint,
                modifier = Modifier.size(20.dp),
            )
        }
        if (isCurrent && trackNumber == null) {
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                contentDescription = stringResource(R.string.now_playing),
                tint = activeTint,
                modifier = Modifier.size(20.dp),
            )
        }
        val savedPodcastPos = remember(song.videoId) { PodcastEpisodeStore.getPosition(song.videoId) }
        val isPodcastCompleted = remember(song.videoId) { PodcastEpisodeStore.isCompleted(song.videoId) }
        if (savedPodcastPos > 0L) {
            val mins = (savedPodcastPos / 1000) / 60
            val secs = (savedPodcastPos / 1000) % 60
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        if (isPodcastCompleted) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                        else MaterialTheme.colorScheme.secondaryContainer,
                    )
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                Text(
                    text = if (isPodcastCompleted) "Played" else "%d:%02d".format(mins, secs),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = if (isPodcastCompleted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
        if (matching) {
            Spacer(Modifier.width(8.dp))
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = subtitleColor,
            )
        } else if (showDuration) {
            song.durationText?.let {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelMedium,
                    color = subtitleColor,
                )
            }
        }
        // Same sheet the long-press opens, for anyone who doesn't think to hold.
        if (onMore != null && !matching && !song.isMatchMissing) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onMore),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.more),
                    tint = subtitleColor,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/**
 * The mark on a row whose track is already on disk.
 *
 * Sized under the row's "more" glyph on purpose: this is a statement about the
 * track, not something to press, and a status mark that matches an affordance
 * in weight invites a tap that does nothing.
 *
 * Reads [Downloads.saved] rather than touching the filesystem — a list cannot
 * afford a file check per row, and the map is kept honest by the disk check
 * every real read of a download goes through. The cost of that trade is a row
 * that can claim a file a file manager has since deleted, until something asks
 * for it and the record is pruned.
 */
@Composable
fun DownloadedBadge(
    videoId: String,
    tint: Color,
    modifier: Modifier = Modifier,
    isDownloaded: Boolean? = null,
) {
    val saved by Downloads.saved.collectAsStateWithLifecycle()
    val shown = isDownloaded ?: (videoId in saved)
    if (!shown) return
    Spacer(Modifier.width(8.dp))
    Icon(
        Icons.Rounded.DownloadDone,
        contentDescription = stringResource(R.string.downloaded),
        tint = tint,
        modifier = modifier.size(16.dp),
    )
}

/** Small indicator shown when the device has no validated internet connection. */
@Composable
fun OfflineStatusBadge(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.82f),
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(containerColor)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.CloudOff,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(12.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = stringResource(R.string.offline_badge),
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
        )
    }
}

/**
 * Pull-to-refresh for the tab feeds, with the usual circular puck suppressed.
 *
 * The feeds sit under a frosted bar that already occupies the top 96dp, so a
 * puck drawn here would be blurred out by the glass it lands behind. The bar
 * draws its own puck instead, sliding out from under its bottom edge — which
 * is why [state] is hoisted: the bar lives beside this content, not inside it,
 * and has to follow the same drag.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PullToRefresh(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    state: PullToRefreshState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        state = state,
        modifier = modifier.fillMaxSize(),
        indicator = {},
    ) {
        content()
    }
}

/** Slim dismissible-looking prompt shown atop Home while signed out. */
@Composable
fun SignInBanner(onSignIn: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER, vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onSignIn)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.sign_in_youtube_music),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.personalized_recommendations),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Button(onClick = onSignIn) { Text(stringResource(R.string.sign_in)) }
    }
}

@Composable
fun MessageState(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER + 12.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/**
 * The narrow, pill-shaped text field this app uses instead of Material's
 * `OutlinedTextField` — the same box the alerts and the search bar are built
 * from.
 *
 * Flat `surfaceVariant`, an 11dp radius, no outline and no floating label. A
 * stock `OutlinedTextField` dropped onto one of these pages reads as a widget
 * borrowed from another app: it is the only thing on the screen wearing a
 * border, and its label reserves a band of empty space above every row it sits
 * in whether or not there is a label to put there.
 */
@Composable
fun PillTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isPassword: Boolean = false,
    /**
     * What the box is filled with.
     *
     * The default is the fill the alerts want, since their frosted card is
     * `surface` and this sits on top of it. A field dropped into a settings
     * card has to be told otherwise: those cards are *already* `surfaceVariant`
     * (see `SettingsGroup`), and a field the colour of the card it is in is a
     * field nobody can see.
     */
    container: Color = MaterialTheme.colorScheme.surfaceVariant,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(container, RoundedCornerShape(11.dp))
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onBackground,
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Listens for mouse wheel scroll events to adjust volume.
 *
 * Scrolling up (negative delta.y) increases volume by [step].
 * Scrolling down (positive delta.y) decreases volume by [step].
 */
fun Modifier.onMouseWheelVolume(
    step: Float = 0.05f,
    onAdjustVolume: (delta: Float) -> Unit,
): Modifier = pointerInput(step, onAdjustVolume) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            if (event.type == PointerEventType.Scroll) {
                val deltaY = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                if (deltaY != 0f) {
                    val delta = -deltaY * step
                    onAdjustVolume(delta)
                    event.changes.forEach { it.consume() }
                }
            }
        }
    }
}

/**
 * Observes storage/audio permission across permission dialogs and lifecycle resumes,
 * syncing [LibrarySongAggregator] automatically when granted.
 */
@Composable
fun rememberAudioPermissionState(
    showGrantedToast: Boolean = false,
    onPermissionChanged: (Boolean) -> Unit = {},
): Pair<Boolean, () -> Unit> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnChanged by rememberUpdatedState(onPermissionChanged)
    var hasPermission by remember {
        mutableStateOf(LocalMediaRepository.hasStoragePermission(context))
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val current = LocalMediaRepository.hasStoragePermission(context)
        hasPermission = current
        if (granted) {
            LibrarySongAggregator.syncOfflineSongs(context, forceRefresh = true)
            if (showGrantedToast) {
                Toast.makeText(
                    context,
                    context.getString(R.string.audio_access_granted),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        } else {
            Toast.makeText(
                context,
                context.getString(R.string.storage_required_read),
                Toast.LENGTH_SHORT,
            ).show()
        }
        latestOnChanged(current)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val nowGranted = LocalMediaRepository.hasStoragePermission(context)
                if (nowGranted != hasPermission) {
                    hasPermission = nowGranted
                    if (nowGranted) {
                        LibrarySongAggregator.syncOfflineSongs(context, forceRefresh = true)
                    }
                    latestOnChanged(nowGranted)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val requestPermission = remember(launcher) {
        {
            val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Manifest.permission.READ_MEDIA_AUDIO
            } else {
                Manifest.permission.READ_EXTERNAL_STORAGE
            }
            launcher.launch(perm)
        }
    }
    return hasPermission to requestPermission
}
