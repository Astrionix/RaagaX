package com.music.raaga.ui.player
import com.music.raaga.ui.components.copyOnLongPress
import com.music.raaga.ui.components.titleBadges
import androidx.compose.ui.res.stringResource
import com.music.raaga.R
import dev.chrisbanes.haze.HazeState

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.music.raaga.ui.haptics.Haptic
import com.music.raaga.ui.icons.RaagaIcons
import com.music.raaga.data.canvas.CanvasArtwork
import com.music.raaga.data.canvas.CanvasSource
import com.music.raaga.data.model.LikeStatus
import com.music.raaga.data.model.Song
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.raaga.data.settings.AppSettings

/**
 * The widest the two columns are allowed to get between them, centred in
 * whatever is left over.
 *
 * Without a cap the lyric column simply takes every pixel past the artwork,
 * and on a wide window that is a column of text with a hand's width of empty
 * backdrop trailing off the right of every line. Lyrics are read down, not
 * across: past a certain measure the extra width is further for the eye to
 * travel back rather than more room for the words.
 */
private val LANDSCAPE_PLAYER_MAX_WIDTH = 1100.dp

/**
 * Below this height the landscape player tightens its right column — smaller
 * transport, shorter gaps — so a phone on its side fits the credits, the
 * scrubber, the transport and the volume bar between its status and
 * navigation bars without any of them falling off the bottom.
 */
private val LANDSCAPE_COMPACT_HEIGHT = 440.dp

/**
 * Side margin of the landscape player's sleeve column and credits on a
 * phone-height window, in place of [PLAYER_GUTTER].
 */
private val LANDSCAPE_GUTTER_COMPACT = 20.dp

/**
 * How the right column hands over between the player, the lyrics and the
 * queue. The left column never moves, so a crossfade is the whole transition —
 * the same page being turned, not a panel being opened.
 */
private const val LANDSCAPE_PANE_FADE_IN_MS = 220
private const val LANDSCAPE_PANE_FADE_IN_DELAY_MS = 90
private const val LANDSCAPE_PANE_FADE_OUT_MS = 140

/** Which of its three things the player's content column is showing. */
internal enum class PlayerPane { Main, Lyrics, Queue }

/** Room above the landscape columns for the sheet's drag handle. */
private val LANDSCAPE_HANDLE_STRIP = 24.dp

/**
 * The player in a landscape window — a tablet, or a phone on its side. See
 * [landscapePlayerAvailable].
 *
 * Two columns of equal width. The left one is the same in every state: the
 * sleeve, and under it the lyrics / output / queue row with the output name —
 * the controls for *which* of the three the right column shows. The right one
 * is that one thing: the credits and transport, the lyric sheet or the queue.
 * Nothing else is drawn twice and nothing moves between columns, so opening
 * the lyrics or the queue is only ever the right column's page being turned.
 *
 * Purely the arrangement. Every slot is built by [NowPlayingScreen], which is
 * where the state behind all of them lives — the same state the portrait
 * player reads, so rotating mid-song carries the open panel, the scrub and the
 * translation mode straight across.
 *
 * Held to [LANDSCAPE_PLAYER_MAX_WIDTH] and centred, inside the safe-drawing
 * insets: a phone on its side has its status bar, navigation bar and camera
 * cutout down the short edges, and the player's content keeps clear of all
 * three while its backdrop still runs underneath them.
 */
@Composable
internal fun LandscapePlayerLayout(
    pane: PlayerPane,
    background: @Composable (Modifier) -> Unit,
    /**
     * The sleeve. Handed a modifier that fixes its size and padding that keeps
     * overlays inside the left column and clear of the action row below.
     */
    artwork: @Composable (Modifier, PaddingValues) -> Unit,
    /** The row under the sleeve, emitted into its column. */
    actions: @Composable () -> Unit,
    /** Credits and transport. [compact] is a phone-height window. */
    mainPane: @Composable (compact: Boolean) -> Unit,
    lyricsPane: @Composable () -> Unit,
    queuePane: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    fullBleedArtwork: Boolean = false,
) {
    Box(modifier = modifier.fillMaxSize()) {
        background(Modifier.fillMaxSize())

        var actionsHeight by remember { mutableStateOf(0.dp) }
        if (fullBleedArtwork) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val direction = LocalLayoutDirection.current
                val density = LocalDensity.current
                val insets = WindowInsets.safeDrawing.union(WindowInsets.statusBars).asPaddingValues(density)
                val insetStart = insets.calculateStartPadding(direction)
                val insetEnd = insets.calculateEndPadding(direction)
                val insetTop = insets.calculateTopPadding()
                val insetBottom = insets.calculateBottomPadding()
                val available = (maxWidth - insetStart - insetEnd).coerceAtLeast(0.dp)
                val row = minOf(available, LANDSCAPE_PLAYER_MAX_WIDTH)
                val columnStart = insetStart + (available - row) / 2
                val columnEnd = columnStart + row / 2
                val compact = maxHeight - insetTop - insetBottom < LANDSCAPE_COMPACT_HEIGHT
                val gutter = if (compact) LANDSCAPE_GUTTER_COMPACT else PLAYER_GUTTER
                val bottomPad = if (compact) 8.dp else 20.dp
                val actionsGap = if (compact) 12.dp else 20.dp
                artwork(
                    Modifier
                        .align(Alignment.TopStart)
                        .width(columnEnd + gutter)
                        .fillMaxHeight(),
                    PaddingValues(
                        start = columnStart + gutter,
                        top = insetTop + LANDSCAPE_HANDLE_STRIP,
                        end = gutter * 2,
                        bottom = insetBottom + bottomPad + actionsHeight + actionsGap,
                    ),
                )
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.statusBars)),
            contentAlignment = Alignment.TopCenter,
        ) {
            val compact = maxHeight < LANDSCAPE_COMPACT_HEIGHT
            val gutter = if (compact) LANDSCAPE_GUTTER_COMPACT else PLAYER_GUTTER

            Row(
                modifier = Modifier
                    .widthIn(max = LANDSCAPE_PLAYER_MAX_WIDTH)
                    .fillMaxSize()
                    .padding(
                        top = LANDSCAPE_HANDLE_STRIP,
                        bottom = if (compact) 8.dp else 20.dp,
                    ),
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = gutter),
                    contentAlignment = Alignment.Center,
                ) {
                    val gap = if (compact) 12.dp else 20.dp
                    val actionRowHeight = 44.dp
                    val maxArtHeight = (maxHeight - gap - actionRowHeight).coerceAtLeast(100.dp)
                    val sleeveSize = minOf(maxWidth, maxArtHeight)
                    val actionWidth = maxOf(sleeveSize, 260.dp).coerceAtMost(maxWidth)

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        if (fullBleedArtwork) {
                            Spacer(Modifier.weight(1f))
                            Spacer(Modifier.height(gap))
                            val density = LocalDensity.current
                            Box(
                                modifier = Modifier
                                    .width(actionWidth)
                                    .onSizeChanged {
                                        val measured = with(density) { it.height.toDp() }
                                        if (measured != actionsHeight) actionsHeight = measured
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                actions()
                            }
                        } else {
                            artwork(Modifier.size(sleeveSize), PaddingValues(0.dp))
                            Spacer(Modifier.height(gap))
                            Box(
                                modifier = Modifier.width(actionWidth),
                                contentAlignment = Alignment.Center,
                            ) {
                                actions()
                            }
                        }
                    }
                }

                AnimatedContent(
                    targetState = pane,
                    transitionSpec = {
                        fadeIn(
                            tween(
                                LANDSCAPE_PANE_FADE_IN_MS,
                                delayMillis = LANDSCAPE_PANE_FADE_IN_DELAY_MS,
                            ),
                        ) togetherWith fadeOut(tween(LANDSCAPE_PANE_FADE_OUT_MS))
                    },
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    label = "landscapePane",
                ) { shown ->
                    when (shown) {
                        PlayerPane.Main -> Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = gutter),
                            contentAlignment = Alignment.Center,
                        ) {
                            mainPane(compact)
                        }
                        // The lyric sheet and the queue both reach back across
                        // [PLAYER_GUTTER] on their own (see
                        // [bleedHorizontally]), so that is the padding they
                        // get: their scroll areas then run exactly to the
                        // column's edges.
                        PlayerPane.Lyrics -> Box(
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = PLAYER_GUTTER),
                        ) {
                            lyricsPane()
                        }
                        PlayerPane.Queue -> Box(
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = PLAYER_GUTTER),
                        ) {
                            queuePane()
                        }
                    }
                }
            }

            // The sheet closes from a downward drag anywhere nothing else
            // claims, as it does in portrait; this is only the promise.
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = 8.dp)
                    .width(38.dp)
                    .height(5.dp)
                    .shadow(2.dp, RoundedCornerShape(3.dp), clip = false)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.70f)),
            )
        }
    }
}

/**
 * The landscape player's sleeve: the still cover, and over it the looping
 * clip when there is one.
 *
 * Draws from the screen's own [request][PlayerArtwork.request] rather than a
 * request of its own, so it shares the portrait sleeve's bitmap, its retries
 * and its [loaded][PlayerArtwork.loaded] — rotating never reloads the cover.
 *
 * The clip keeps playing whichever pane is up. The portrait player stops it
 * because its sleeve shrinks to a thumbnail behind a panel; this one never
 * shrinks.
 */
@Composable
internal fun LandscapeArtwork(
    art: PlayerArtwork,
    autoMixFrames: AutoMixCoverFrames?,
    artLoaded: Boolean,
    canvas: CanvasArtwork?,
    canvasPair: AutoMixCanvasTracks?,
    canvasRendered: Boolean,
    isPlaying: Boolean,
    onCanvasRenderedChange: (Boolean) -> Unit,
    hideCanvas: Boolean,
    /** A hidden clip's opacity: zero, or an outgoing Spotify Canvas fading out before an AutoMix reveal. */
    hiddenCanvasAlpha: () -> Float = { 0f },
    /** Hold the outgoing clip on its frame for the AutoMix reveal. */
    freezeCanvas: Boolean = false,
    transitionAlpha: () -> Float = { 1f },
    transitionStill: () -> ImageBitmap? = { null },
    transitionStillVisible: () -> Boolean = { false },
    captureStill: Boolean = false,
    onStillCaptured: (ImageBitmap?, Long) -> Unit = { _, _ -> },
    onClipResumed: () -> Unit = {},
    pausedForTransition: Boolean = false,
    /**
     * The sleeve's shape, asked for each frame: its corner rounds off into the
     * mini player's cover's as the player docks into it.
     */
    sleeveShape: () -> Shape = { LandscapeArtShape },
    /** How much of the sleeve's shadow is cast, 1 at rest. */
    shadowFraction: () -> Float = { 1f },
    clipEndFade: Float = 0f,
    frameCapturePx: Int = 0,
    refreshFrameEveryMs: Long? = null,
    onFrameCaptured: (android.graphics.Bitmap) -> Unit = {},
    modifier: Modifier = Modifier,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val casts = artLoaded || canvasRendered
    val clipCover = remember(canvas?.url) { mutableFloatStateOf(0f) }
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // Only cast once there is a picture: on the flat placeholder
                // tile a shadow reads as a second, darker square.
                .graphicsLayer {
                    shadowElevation = if (casts) 14.dp.toPx() * shadowFraction() else 0f
                    shape = sleeveShape()
                    clip = casts
                }
                .graphicsLayer {
                    shape = sleeveShape()
                    clip = true
                }
                .background(Color.Black.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            if (!artLoaded && !canvasRendered) {
                Icon(
                    imageVector = RaagaIcons.MusicNote,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxSize(0.36f),
                )
            }
            AutoMixPlayerCover(
                art = art,
                frames = autoMixFrames.baseUnderCanvas(canvasPair),
                // Not drawn under a clip that got there first — see the
                // portrait sleeve's note on TextureView stacking order.
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val underFeatheredClip = clipEndFade > 0f && !hideCanvas && clipCover.floatValue >= 1f
                        if ((artLoaded || !canvasRendered) && !underFeatheredClip) drawContent()
                        if (!hideCanvas && canvas?.source == CanvasSource.APPLE && transitionStillVisible()) {
                            transitionStill()?.let { drawCropped(it, if (artLoaded) transitionAlpha() else 1f) }
                        }
                    },
            )
            CanvasPresentationHost(canvas, canvasPair?.incomingClip) { clip, standby ->
                CanvasArtworkPlayer(
                    canvas = clip,
                    isPlaying = isPlaying,
                    pausedForTransition = pausedForTransition || (standby && canvasPair?.started != true) ||
                        (!standby && freezeCanvas),
                    presentationAlpha = {
                        if (standby) 1f
                        else if (hideCanvas) hiddenCanvasAlpha()
                        else if (clip.source != CanvasSource.APPLE) 1f
                        else if (transitionStillVisible()) 0f
                        else if (artLoaded) transitionAlpha() else 1f
                    },
                    captureStill = !standby && !hideCanvas && clip.source == CanvasSource.APPLE && captureStill,
                    onStillCaptured = { image, position ->
                        if (!standby && clip.source == CanvasSource.APPLE) onStillCaptured(image, position)
                    },
                    onResumed = { if (!standby && clip.source == CanvasSource.APPLE) onClipResumed() },
                    onRenderedChanged = {
                        if (standby) canvasPair?.reportIncoming(it) else {
                            onCanvasRenderedChange(it)
                            canvasPair?.reportOutgoing(it)
                        }
                    },
                    revealInstantly = standby,
                    nowPlaying = true,
                    organicReveal = if (standby) canvasPair?.standbyReveal(!pausedForTransition) else null,
                    endFade = clipEndFade,
                    onCoverChanged = { if (!standby) clipCover.floatValue = it },
                    frameCapturePx = if (standby || hideCanvas) 0 else frameCapturePx,
                    refreshFrameEveryMs = refreshFrameEveryMs.takeUnless { standby || hideCanvas || pausedForTransition },
                    onFrameCaptured = { if (!standby && !hideCanvas) onFrameCaptured(it) },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            val incoming = autoMixFrames?.incoming
            if (incoming != null && canvasPair?.liveOutgoing == true && !canvasPair.liveIncoming) {
                AutoMixIncomingStill(incoming, canvasPair::reveal, canvasPair.generation)
            }
        }
        overlay()
    }
}

/**
 * The landscape player's right column in its main state: where the session
 * came from, the credits, the current line, the scrubber, the transport and
 * the volume bar — the portrait half-player, less the row the left column
 * already has.
 *
 * Centred in the column rather than pinned to its foot: there is no artwork
 * above it here to hand the spare height to.
 */
@Composable
internal fun LandscapeMainPane(
    compact: Boolean,
    /** "Playing from …", or null where Settings hides it. */
    caption: String?,
    onOpenCaption: () -> Unit,
    credits: @Composable () -> Unit,
    /** The one-line lyric over the scrubber; null where synced lyrics are off. */
    lyricStrip: (@Composable () -> Unit)?,
    scrubber: @Composable () -> Unit,
    transport: @Composable () -> Unit,
    /** Null where Settings hides the volume bar. */
    volume: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .widthIn(max = PLAYER_MAX_WIDTH)
            .fillMaxWidth(),
    ) {
        if (caption != null) {
            PlaybackOriginCaption(
                text = caption,
                onClick = onOpenCaption,
                textAlign = TextAlign.Start,
                contentPadding = PaddingValues(vertical = 2.dp),
            )
            Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
        }
        credits()
        Spacer(Modifier.height(if (compact) 2.dp else 10.dp))
        lyricStrip?.invoke()
        scrubber()
        Spacer(Modifier.height(if (compact) 0.dp else 8.dp))
        transport()
        if (volume != null) {
            Spacer(Modifier.height(if (compact) 0.dp else 12.dp))
            volume()
        }
    }
}

/**
 * Title, artist, like and the three-dot menu, for the landscape player.
 *
 * Marquee rather than a plain ellipsis, matching the portrait player: a tablet
 * is wider, not infinitely wide, and a long title truncated on the one surface
 * with room to scroll it would be the odd one out.
 */
@Composable
internal fun LandscapeCredits(
    song: Song,
    infoTransition: SongInfoTransition,
    signedIn: Boolean,
    likeStatus: LikeStatus,
    /** The menu glyph is briefly the undo arrow after a quality upgrade. */
    showRevertCue: Boolean,
    onToggleLike: () -> Unit,
    onOpenMenu: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Blurred behind the star and ⋯ — see [GlassDiscPair]. */
    hazeState: HazeState? = null,
    overlayOpen: () -> Boolean = { false },
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        SlidingSongInfo(
            song = song,
            transition = infoTransition,
            modifier = Modifier.weight(1f).additiveChrome(LocalPlayerChrome.current),
        ) { infoSong ->
            val song = infoSong
            Column {
                var titleOverflowing by remember { mutableStateOf(false) }
                val artistColor = chromeWhite(0.55f)
                MarqueeText(
                    text = song.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    onOverflowChange = { titleOverflowing = it },
                    leading = titleBadges(song, artistColor),
                    modifier = Modifier.copyOnLongPress(
                        textToCopy = song.title,
                        toastMessage = stringResource(R.string.copied_title_format, song.title),
                        onClick = if (song.albumId != null) { { onOpenAlbum(song.albumId) } } else null
                    ),
                )
                Spacer(Modifier.height(2.dp))
                MarqueeText(
                    text = song.artist,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.W500),
                    color = artistColor,
                    // A title that's also scrolling gets to go first — starting
                    // together reads as clutter, so the artist waits a beat.
                    startDelayMillis = if (titleOverflowing) MARQUEE_ARTIST_STAGGER_MS else 0L,
                    modifier = Modifier.copyOnLongPress(
                        textToCopy = song.artist,
                        toastMessage = stringResource(R.string.copied_artist_format, song.artist),
                        onClick = if (song.artistId != null) { { onOpenArtist(song.artistId) } } else null
                    ),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        // Same gate as the portrait player's: no account to like against for a
        // guest, and no YouTube identity to rate a local file or a finished
        // download against either.
        GlassDiscPair(hazeState = hazeState, overlayOpen = overlayOpen) {
            if (signedIn && song.localUri == null) {
                val liked = likeStatus == LikeStatus.LIKE
                val useStarFavorite by AppSettings.useStarFavorite.collectAsStateWithLifecycle()
                val favoriteIcon = if (liked) {
                    if (useStarFavorite) RaagaIcons.StarFilled else RaagaIcons.HeartFilled
                } else {
                    if (useStarFavorite) RaagaIcons.Star else RaagaIcons.Heart
                }
                CircleGlyph(
                    icon = favoriteIcon,
                    contentDescription = stringResource(
                        if (liked) R.string.remove_from_liked else R.string.like,
                    ),
                    onClick = onToggleLike,
                    active = liked,
                    haptic = if (liked) Haptic.ToggleOff else Haptic.ToggleOn,
                )
                Spacer(Modifier.width(8.dp))
            }
            CircleGlyph(
                icon = if (showRevertCue) Icons.AutoMirrored.Rounded.Undo else Icons.Rounded.MoreHoriz,
                contentDescription = stringResource(R.string.more),
                onClick = onOpenMenu,
            )
        }
    }
}

internal val LANDSCAPE_ART_CORNER = 10.dp
internal val LandscapeArtShape = RoundedCornerShape(LANDSCAPE_ART_CORNER)

/**
 * The landscape player's right column with the lyrics open: the sheet, and
 * under it the romanize / source / translate bar.
 *
 * The bar is where the portrait player's status line and its two floating
 * toggles went. There the line sits over the scrubber and the toggles float
 * over the foot of the words; here there is no scrubber beside the lyrics, and
 * the bar gives all three a place of their own that costs the sheet no lines.
 */
@Composable
internal fun LandscapeLyricsPane(
    hasLyrics: Boolean,
    /** Shown in place of the sheet while there are no lines to draw. */
    placeholder: String,
    status: String,
    onChangeProvider: () -> Unit,
    romanizationToggle: @Composable () -> Unit,
    translationToggle: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    panel: @Composable (Modifier) -> Unit,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (hasLyrics) {
                panel(Modifier.fillMaxSize())
            } else {
                // Held at a fixed line rather than through
                // [LyricsUnavailableLine] or [LyricsLoadingLine]: those fade
                // out after a few seconds, which here would leave the whole
                // column blank for as long as the track keeps playing.
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Fixed slots either side whether or not the toggles are drawn, so
            // the status line stays centred as lyrics arrive.
            Box(Modifier.width(SIDE_SLOT_WIDTH).height(34.dp)) { if (hasLyrics) romanizationToggle() }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                LyricsStatusWithChange(status = status, onChange = onChangeProvider)
            }
            Row(
                modifier = Modifier.width(SIDE_SLOT_WIDTH),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                if (hasLyrics) {
                    translationToggle()
                    KaraokeToggleButton(enabled = true)
                }
            }
        }
    }
}

/** Both side slots of the lyrics bar: karaoke and translate on the right, matched on the left so the status stays centred. */
private val SIDE_SLOT_WIDTH = 76.dp
