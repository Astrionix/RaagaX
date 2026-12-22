package com.music.raaga.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.music.raaga.data.model.Song
import com.music.raaga.data.model.artworkAt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private class DesktopSlideClock(
    val elapsedMs: () -> Float,
    val reduceMotion: Boolean,
)

private val LocalSlideClock = compositionLocalOf { DesktopSlideClock({ 0f }, false) }

/**
 * Full-screen Obsidian Matte Wrapped Story Theater for Desktop.
 *
 * Presents slides inside a crisp 9:16 portrait stage centered in a haloed dark canvas (matching
 * mobile's exact composition without distorting typography across widescreen monitors), with
 * isolated hook-synced preview audio, keyboard navigation (`Left`/`Right`/`Space`/`M`/`S`/`Esc`),
 * interactive artist trading cards, Top 20 sheet, and 9:16 PNG export/clipboard copy.
 */
@Composable
internal fun DesktopWrappedStoriesOverlay(
    deck: DesktopWrappedDeck,
    initialSlide: DesktopWrappedSlide? = null,
    initialVolume: Float,
    onPauseMainPlayback: () -> Unit,
    onSaveTopPlaylist: (title: String, songs: List<Song>) -> Unit,
    savedPlaylistTitles: Set<String>,
    onClose: () -> Unit,
) {
    val slides = deck.slides
    val startIndex = remember(deck, initialSlide) {
        initialSlide?.let { slides.indexOf(it).takeIf { i -> i >= 0 } } ?: 0
    }
    var index by remember(deck) { mutableIntStateOf(startIndex) }
    var held by remember { mutableStateOf(false) }
    var userPaused by remember { mutableStateOf(false) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var top20Slide by remember { mutableStateOf<DesktopWrappedSlide?>(null) }
    var exportSlide by remember { mutableStateOf<DesktopWrappedSlide?>(null) }
    var activeGenre by remember(deck) { mutableStateOf(deck.summary.genres.firstOrNull()?.title) }

    val reduceMotion by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    val audio = remember { DesktopWrappedAudioPlayer(initialVolume) }
    val muted by audio.muted.collectAsState()
    val previewSong by audio.playingSong.collectAsState()
    val elapsedMs = remember { mutableFloatStateOf(0f) }
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        onPauseMainPlayback()
    }
    DisposableEffect(audio) {
        onDispose { audio.release() }
    }

    val slide = slides.getOrElse(index) { DesktopWrappedSlide.SUMMARY }
    val heroArtUrl = deck.summary.songs.firstOrNull()?.song?.thumbnailUrl
    val artPalette = rememberDesktopArtworkPalette(heroArtUrl)
    val stagePalette = remember(artPalette) {
        listOf(artPalette.primary, artPalette.secondary) + WRAPPED_DEFAULT_PALETTE
    }

    val effectivePaused = held || userPaused || top20Slide != null || exportSlide != null

    LaunchedEffect(effectivePaused) {
        audio.setHeld(effectivePaused)
    }

    LaunchedEffect(index, slides) {
        val currentSlide = slides.getOrNull(index) ?: return@LaunchedEffect
        audio.show(deck.clips[currentSlide], currentSlide.revealAtMs)
    }

    LaunchedEffect(index, slides) {
        elapsedMs.floatValue = 0f
        progress.snapTo(0f)
    }

    LaunchedEffect(index, effectivePaused, slides) {
        if (effectivePaused || slides.isEmpty()) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            val frame = withFrameNanos { it }
            if (lastNanos != 0L) {
                val delta = ((frame - lastNanos) / 1_000_000f).coerceIn(0f, 100f)
                val next = (elapsedMs.floatValue + delta).coerceAtMost(PAGE_MS)
                elapsedMs.floatValue = next
                progress.snapTo(next / PAGE_MS)
                if (next >= PAGE_MS) {
                    if (index < slides.lastIndex) {
                        index++
                        break
                    } else {
                        break
                    }
                }
            }
            lastNanos = frame
        }
    }

    fun step(forward: Boolean) {
        if (slides.isEmpty()) return
        index = if (forward) {
            if (index >= slides.lastIndex) 0 else index + 1
        } else {
            if (index <= 0) slides.lastIndex else index - 1
        }
    }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val playlistName = "Your Top Songs ${deck.title}"
    val playlistSaved = playlistName in savedPlaylistTitles

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050507))
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> {
                        when {
                            exportSlide != null -> exportSlide = null
                            top20Slide != null -> top20Slide = null
                            else -> onClose()
                        }
                        true
                    }
                    Key.DirectionRight, Key.DirectionDown -> {
                        if (exportSlide == null && top20Slide == null) step(true)
                        true
                    }
                    Key.DirectionLeft, Key.DirectionUp -> {
                        if (exportSlide == null && top20Slide == null) step(false)
                        true
                    }
                    Key.Spacebar -> {
                        if (exportSlide == null && top20Slide == null) userPaused = !userPaused
                        true
                    }
                    Key.M -> {
                        audio.toggleMute()
                        true
                    }
                    Key.S -> {
                        exportSlide = slide
                        true
                    }
                    else -> false
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { onClose() }
            },
        contentAlignment = Alignment.Center,
    ) {
        // Subtle ambient aura behind the desktop stage
        WrappedBackdrop(
            style = backdropStyleFor(slide),
            accent = slideAccent(slide),
            animated = !reduceMotion && !effectivePaused,
            modifier = Modifier.fillMaxSize().alpha(0.55f),
        )

        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            val areaWidth = maxWidth
            val areaHeight = maxHeight
            val maxStageHeight = areaHeight.coerceAtMost(840.dp)
            val stageWidth = (maxStageHeight * 9f / 16f).coerceIn(minOf(360.dp, areaWidth), minOf(460.dp, areaWidth))
            val stageHeight = stageWidth * 16f / 9f
            val stageShape = RoundedCornerShape(28.dp)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                // Flanking Left Arrow on widescreen windows
                if (areaWidth > stageWidth + 130.dp) {
                    DesktopStageArrowButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Previous slide",
                        enabled = true,
                        onClick = { step(false) },
                    )
                }

                // Centered 9:16 Wrapped Story Stage
                Box(
                    modifier = Modifier
                        .width(stageWidth)
                        .height(stageHeight.coerceAtMost(areaHeight))
                        .clip(stageShape)
                        .background(WrappedCharcoal)
                        .border(1.dp, Color.White.copy(alpha = 0.16f), stageShape)
                        .clickable(enabled = false) {}
                        .pointerInput(index, slides.size) {
                            detectVerticalDragGestures(
                                onDragStart = { dragY = 0f },
                                onVerticalDrag = { change, amount ->
                                    dragY += amount
                                    change.consume()
                                },
                                onDragEnd = {
                                    if (abs(dragY) > SWIPE_PX) step(dragY < 0f)
                                },
                            )
                        }
                        .pointerInput(index, slides.size) {
                            detectTapGestures(
                                onPress = {
                                    held = true
                                    tryAwaitRelease()
                                    held = false
                                },
                                onTap = { offset ->
                                    step(offset.x >= size.width * BACK_ZONE)
                                },
                            )
                        },
                ) {
                    WrappedBackdrop(
                        style = backdropStyleFor(slide),
                        accent = slideAccent(slide),
                        animated = !reduceMotion && !effectivePaused,
                        modifier = Modifier.fillMaxSize(),
                    )

                    CompositionLocalProvider(
                        LocalSlideClock provides DesktopSlideClock(
                            elapsedMs = { if (reduceMotion) PAGE_MS else elapsedMs.floatValue },
                            reduceMotion = reduceMotion,
                        ),
                    ) {
                        AnimatedContent(
                            targetState = slide,
                            transitionSpec = { transitionFor(targetState, reduceMotion) },
                            label = "desktop-wrapped-slide",
                            modifier = Modifier.fillMaxSize(),
                        ) { target ->
                            DesktopWrappedSlideContent(
                                slide = target,
                                deck = deck,
                                palette = stagePalette,
                                staticMode = false,
                                activeGenre = activeGenre,
                                onSelectGenre = { row ->
                                    activeGenre = row.title
                                    deck.summary.topSongForGenre(row.title)?.let {
                                        audio.show(it, revealAtMs = 400L)
                                    }
                                },
                                onFocusArtistSong = { song ->
                                    if (song != null) audio.show(song, revealAtMs = 400L)
                                },
                                playlistSaved = playlistSaved,
                                onSaveTopPlaylist = {
                                    onSaveTopPlaylist(
                                        playlistName,
                                        deck.summary.songs.take(50).map { it.song },
                                    )
                                },
                                onRestart = { index = 0 },
                            )
                        }
                    }

                    val playingLabel = previewSong?.let { song ->
                        listOfNotNull(
                            song.title.takeIf(String::isNotBlank),
                            song.artist.takeIf(String::isNotBlank),
                        ).joinToString(" · ")
                    }

                    WrappedTopChrome(
                        playingLabel = playingLabel,
                        fallbackLabel = if (deck.isAnnual) "WRAPPED'${(deck.year % 100).toString().padStart(2, '0')}" else deck.title,
                        count = slides.size,
                        current = index,
                        progress = { progress.value },
                        muted = muted,
                        onMute = { audio.toggleMute() },
                        onClose = onClose,
                        still = false,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                    val showTop20Badge = (slide == DesktopWrappedSlide.TOP_SONGS && deck.summary.songs.size > 5) ||
                        (slide == DesktopWrappedSlide.TOP_ARTISTS && deck.summary.artists.size > 5)

                    WrappedBottomChrome(
                        ctaLabel = "Save Card PNG",
                        ctaIcon = Icons.Rounded.Download,
                        onCtaClick = { exportSlide = slide },
                        badgeLabel = if (showTop20Badge) "TOP\n20" else null,
                        onBadgeClick = { top20Slide = slide }.takeIf { showTop20Badge },
                        onPrevClick = { step(false) },
                        onNextClick = { step(true) },
                        showPrev = index > 0,
                        showNext = index < slides.lastIndex,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )

                    // Pause/Controls micro hint
                    if (userPaused) {
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 66.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color.Black.copy(alpha = 0.65f))
                                .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                                .clickable { userPaused = false }
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Icon(Icons.Rounded.Pause, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                                Text("Paused · Press Space to resume", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                // Flanking Right Arrow on widescreen windows
                if (areaWidth > stageWidth + 130.dp) {
                    DesktopStageArrowButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = if (index < slides.lastIndex) "Next slide" else "Start over",
                        enabled = true,
                        onClick = { step(true) },
                    )
                }
            }
        }

        // Top 20 Sheet Modal
        val activeTop20 = top20Slide
        if (activeTop20 != null) {
            val isSongs = activeTop20 == DesktopWrappedSlide.TOP_SONGS
            val rows = if (isSongs) deck.summary.songRows(20) else deck.summary.artistRows(20)
            WrappedTop20Dialog(
                title = if (isSongs) "Your Top ${rows.size} Songs" else "Your Top ${rows.size} Artists",
                rows = rows,
                onRowClick = { rowIndex ->
                    if (isSongs) {
                        deck.summary.songs.getOrNull(rowIndex)?.let { audio.show(it.song, 300L) }
                    }
                },
                onDismiss = { top20Slide = null },
            )
        }

        // 9:16 PNG Card Capture & Save Modal
        val exporting = exportSlide
        if (exporting != null) {
            DesktopWrappedShareModal(
                deck = deck,
                slide = exporting,
                palette = stagePalette,
                onDismiss = { exportSlide = null },
            )
        }
    }
}

@Composable
private fun DesktopStageArrowButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
            .desktopHoverWash()
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

// ── Clean 9:16 PNG Capture Modal ───────────────────────────────────────────

@Composable
internal fun DesktopWrappedShareModal(
    deck: DesktopWrappedDeck,
    slide: DesktopWrappedSlide,
    palette: List<Color>,
    onDismiss: () -> Unit,
) {
    val graphicsLayer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    var captured by remember(deck, slide) { mutableStateOf<ImageBitmap?>(null) }
    var statusText by remember(deck, slide) { mutableStateOf<String?>(null) }

    LaunchedEffect(deck, slide) {
        captured = null
        statusText = null
        delay(850L)
        captured = runCatching { graphicsLayer.toImageBitmap() }.getOrNull()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(420.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(WrappedCardDark)
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
                .clickable(enabled = false) {}
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Save Wrapped Card",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.W900,
                    color = Color.White,
                )
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .desktopHoverWash()
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }

            // Still 9:16 card rendered into GraphicsLayer
            Box(
                Modifier
                    .width(240.dp)
                    .aspectRatio(9f / 16f)
                    .clip(RoundedCornerShape(20.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center,
            ) {
                CompositionLocalProvider(LocalSlideClock provides DesktopSlideClock({ PAGE_MS }, reduceMotion = false)) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                graphicsLayer.record { this@drawWithContent.drawContent() }
                                drawLayer(graphicsLayer)
                            },
                    ) {
                        WrappedBackdrop(
                            style = backdropStyleFor(slide),
                            accent = slideAccent(slide),
                            animated = false,
                            modifier = Modifier.fillMaxSize(),
                        )
                        DesktopWrappedSlideContent(
                            slide = slide,
                            deck = deck,
                            palette = palette,
                            staticMode = true,
                            activeGenre = deck.summary.genres.firstOrNull()?.title,
                            onSelectGenre = {},
                            onFocusArtistSong = {},
                            playlistSaved = false,
                            onSaveTopPlaylist = {},
                            onRestart = {},
                        )
                        WrappedTopChrome(
                            playingLabel = null,
                            fallbackLabel = if (deck.isAnnual) "WRAPPED'${(deck.year % 100).toString().padStart(2, '0')}" else deck.title,
                            count = deck.slides.size,
                            current = deck.slides.indexOf(slide).coerceAtLeast(0),
                            progress = { 1f },
                            muted = null,
                            onMute = null,
                            onClose = {},
                            still = true,
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                    }
                }
                if (captured == null) {
                    Box(
                        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val ready = captured != null
                Row(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(if (ready) Color.White else Color.White.copy(alpha = 0.25f))
                        .clickable(enabled = ready) {
                            val img = captured ?: return@clickable
                            scope.launch(Dispatchers.IO) {
                                val res = DesktopWrappedExport.savePng(img, "${deck.title}-${slide.name.lowercase(Locale.ROOT)}")
                                withContext(Dispatchers.Main) {
                                    statusText = res.fold(
                                        onSuccess = { "Saved to ${it.toAbsolutePath()}" },
                                        onFailure = { it.message ?: "Save failed" },
                                    )
                                }
                            }
                        }
                        .padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, tint = WrappedCharcoal, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save PNG", color = WrappedCharcoal, fontWeight = FontWeight.W800, fontSize = 13.5.sp)
                }

                Row(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                        .clickable(enabled = ready) {
                            val img = captured ?: return@clickable
                            scope.launch(Dispatchers.IO) {
                                val copied = DesktopWrappedExport.copyToClipboard(img)
                                withContext(Dispatchers.Main) {
                                    statusText = if (copied) "Copied image to clipboard" else "Clipboard copy unavailable"
                                }
                            }
                        }
                        .padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy Image", color = Color.White, fontWeight = FontWeight.W700, fontSize = 13.5.sp)
                }
            }

            if (!statusText.isNullOrBlank()) {
                Text(
                    text = statusText!!,
                    color = WrappedAcidLime,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ── All 13 Interactive Story Slides ─────────────────────────────────────────

@Composable
private fun DesktopWrappedSlideContent(
    slide: DesktopWrappedSlide,
    deck: DesktopWrappedDeck,
    palette: List<Color>,
    staticMode: Boolean,
    activeGenre: String?,
    onSelectGenre: (DesktopReplayRow) -> Unit,
    onFocusArtistSong: (Song?) -> Unit,
    playlistSaved: Boolean,
    onSaveTopPlaylist: () -> Unit,
    onRestart: () -> Unit,
) {
    val accent = remember(slide) { slideAccent(slide) }
    val confetti = remember(palette) { palette.ifEmpty { WRAPPED_DEFAULT_PALETTE } }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        when (slide) {
            DesktopWrappedSlide.OPENER -> OpenerSlide(deck, confetti, accent)
            DesktopWrappedSlide.MINUTES -> MinutesSlide(deck.summary, confetti, accent)
            DesktopWrappedSlide.BUSIEST_DAY -> BusiestDaySlide(deck, accent)
            DesktopWrappedSlide.CLOCK -> ClockSlide(deck.summary, deck.personality, accent)
            DesktopWrappedSlide.GENRES -> GenresSlide(deck.summary, activeGenre, onSelectGenre, accent)
            DesktopWrappedSlide.ARTIST_REVEAL -> ArtistRevealSlide(deck, staticMode, onFocusArtistSong, accent)
            DesktopWrappedSlide.TOP_ARTISTS -> TopArtistsSlide(deck.summary, accent)
            DesktopWrappedSlide.SONG_REVEAL -> SongRevealSlide(deck.summary, confetti, accent)
            DesktopWrappedSlide.TOP_SONGS -> TopSongsSlide(deck.summary, staticMode, playlistSaved, onSaveTopPlaylist, accent)
            DesktopWrappedSlide.ALBUMS -> AlbumsSlide(deck.summary, accent)
            DesktopWrappedSlide.MONTHS -> MonthsSlide(deck.monthTops, accent)
            DesktopWrappedSlide.DISCOVERY -> DiscoverySlide(deck.summary, deck.streak, accent)
            DesktopWrappedSlide.SUMMARY -> SummarySlide(deck, staticMode, onRestart, accent)
        }
    }
}

@Composable
private fun ColumnScope.OpenerSlide(deck: DesktopWrappedDeck, confetti: List<Color>, accent: Color) {
    val artwork = remember(deck) {
        (deck.summary.songs.mapNotNull { it.song.thumbnailUrl } +
            deck.summary.albums.mapNotNull { it.artworkUrl }).distinct()
    }
    Spacer(Modifier.weight(0.55f))
    SetupLine(if (deck.isAnnual) "Your" else deck.title, accent = accent)
    Spacer(Modifier.height(10.dp))
    Box(Modifier.fillMaxWidth().height(250.dp), contentAlignment = Alignment.Center) {
        if (artwork.isNotEmpty()) {
            CoverWall(artwork)
        }
        val t = LocalSlideClock.current.elapsedMs()
        val label = if (deck.isAnnual) deck.year.toString() else "Wrapped"
        val shaker = if (deck.isAnnual) shake((t - 950f) / 360f) else Offset.Zero
        Box(contentAlignment = Alignment.Center, modifier = Modifier.offset { IntOffset(shaker.x.roundToInt(), shaker.y.roundToInt()) }) {
            Burst(t, at = 1_200f, colors = confetti, modifier = Modifier.size(300.dp))
            Row {
                label.forEachIndexed { idx, ch ->
                    val delay = 360f + idx * 170f
                    val p = ((t - delay) / 320f).coerceIn(0f, 1f)
                    val s = lerp(1.75f, 1f, easeOutBack(p))
                    Text(
                        text = ch.toString(),
                        style = TextStyle(
                            fontSize = if (deck.isAnnual) 88.sp else 58.sp,
                            fontWeight = FontWeight.W900,
                            letterSpacing = (-3).sp,
                            color = Color.White,
                        ),
                        modifier = Modifier
                            .alpha(p.coerceIn(0f, 1f))
                            .graphicsLayer { scaleX = s; scaleY = s },
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    EnterText(
        text = if (deck.isAnnual) "in Raaga" else "your listening story",
        at = 1_100f,
        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.W800, color = accent),
    )
    Spacer(Modifier.weight(1f))
    EnterText(
        text = "Let's look back at what you played.",
        at = 1_450f,
        style = MaterialTheme.typography.bodyLarge.copy(color = Color.White.copy(alpha = 0.72f)),
    )
    Spacer(Modifier.height(68.dp))
}

@Composable
private fun ColumnScope.MinutesSlide(summary: DesktopReplaySummary, confetti: List<Color>, accent: Color) {
    val t = LocalSlideClock.current.elapsedMs()
    val countP = ((t - 200f) / 1_900f).coerceIn(0f, 1f)
    val easedCount = 1f - (1f - countP) * (1f - countP) * (1f - countP)
    val shown = (summary.minutes * easedCount).roundToInt().toLong()
    val slamP = ((t - 2_100f) / 360f).coerceIn(0f, 1f)
    val punch = 1f + sin(slamP * PI).toFloat() * 0.08f
    val digits = grouped(shown)

    Spacer(Modifier.weight(1f))
    SetupLine("This stretch you listened for", accent = accent)
    Spacer(Modifier.height(14.dp))
    Box(Modifier.fillMaxWidth().height(190.dp), contentAlignment = Alignment.Center) {
        OrbitRings(t, start = 200f, color = accent, modifier = Modifier.size(220.dp))
        Burst(t, at = 2_100f, colors = confetti, modifier = Modifier.size(260.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = digits,
                style = TextStyle(
                    fontSize = if (digits.length >= 6) 70.sp else 88.sp,
                    lineHeight = if (digits.length >= 6) 72.sp else 90.sp,
                    fontWeight = FontWeight.W900,
                    letterSpacing = (-3).sp,
                    color = Color.White,
                ),
                modifier = Modifier.graphicsLayer { scaleX = punch; scaleY = punch },
            )
            Text(
                text = if (summary.minutes == 1L) "minute" else "minutes",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.W700,
                color = accent,
            )
        }
    }
    Spacer(Modifier.height(22.dp))
    val eqText = if (summary.hours >= 24L) {
        val days = summary.hours / 24.0
        "That's ${"%.1f".format(Locale.US, days)} days of music."
    } else {
        "That's ${summary.hours.coerceAtLeast(1L)} hours of music."
    }
    EnterText(
        text = eqText,
        at = 2_300f,
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.W800, color = Color.White),
    )
    Spacer(Modifier.weight(1f))
    Spacer(Modifier.height(68.dp))
}

@Composable
private fun ColumnScope.BusiestDaySlide(deck: DesktopWrappedDeck, accent: Color) {
    val summary = deck.summary
    val dayIso = summary.busiestDay ?: return
    val busiestMinutes = (summary.busiestDayMs / 60_000L).coerceAtLeast(1L)
    val t = LocalSlideClock.current.elapsedMs()
    val dateP = ((t - 1_450f) / 360f).coerceIn(0f, 1f)

    Spacer(Modifier.height(74.dp))
    SetupLine("Your biggest day was", accent = accent)
    Spacer(Modifier.height(8.dp))
    Text(
        text = formatDay(dayIso),
        style = MaterialTheme.typography.displaySmall,
        fontWeight = FontWeight.W900,
        color = Color.White,
        modifier = Modifier
            .alpha(dateP)
            .graphicsLayer {
                val s = lerp(1.3f, 1f, easeOutBack(dateP))
                scaleX = s; scaleY = s
            },
    )
    Spacer(Modifier.height(14.dp))
    YearGridHeatmap(
        year = deck.year,
        dayMs = deck.dayMs,
        highlightDay = dayIso,
        t = t,
        accent = accent,
        modifier = Modifier.fillMaxWidth().height(155.dp),
    )
    Spacer(Modifier.height(14.dp))
    EnterText(
        text = "${grouped(busiestMinutes)} minutes of music in one day",
        at = 1_850f,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.W700, color = Color.White),
    )
    deck.busiestDaySong?.let { song ->
        Spacer(Modifier.height(12.dp))
        val songP = ((t - 2_150f) / 400f).coerceIn(0f, 1f)
        Row(
            Modifier
                .fillMaxWidth()
                .alpha(songP)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.08f))
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WrappedCover(song.thumbnailUrl, song.title, 44.dp, RoundedCornerShape(8.dp), 120)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Mostly ${song.title}",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.W800,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.ClockSlide(
    summary: DesktopReplaySummary,
    personality: DesktopListeningPersonality?,
    accent: Color,
) {
    val peak = summary.peakHour ?: 0
    val maxMs = summary.hourOfDay.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    val t = LocalSlideClock.current.elapsedMs()
    val revealP = ((t - 1_550f) / 380f).coerceIn(0f, 1f)

    Spacer(Modifier.height(74.dp))
    SetupLine("You came alive around", accent = accent)
    Spacer(Modifier.height(14.dp))
    Box(Modifier.fillMaxWidth().height(236.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(226.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val innerR = size.minDimension * 0.25f
            val spanR = size.minDimension * 0.22f
            for (h in 0 until 24) {
                val p = ((t - (140f + h * 42f)) / 320f).coerceIn(0f, 1f)
                val spokeRatio = (summary.hourOfDay[h].toFloat() / maxMs.toFloat()).coerceIn(0.08f, 1f) * easeOutBack(p)
                val angle = ((h / 24.0) * 2.0 * PI) - PI / 2.0
                val dx = cos(angle).toFloat()
                val dy = sin(angle).toFloat()
                val endR = innerR + spanR * spokeRatio
                val isPeak = h == peak
                drawLine(
                    color = if (isPeak) accent else Color.White.copy(alpha = 0.35f + 0.35f * spokeRatio),
                    start = Offset(center.x + dx * innerR, center.y + dy * innerR),
                    end = Offset(center.x + dx * endR, center.y + dy * endR),
                    strokeWidth = if (isPeak) 6.dp.toPx() else 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
        Text(
            text = formatHour(peak),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.W900,
            color = Color.White,
            modifier = Modifier.alpha(revealP),
        )
    }
    Spacer(Modifier.height(14.dp))
    personality?.let {
        EnterText(
            text = it.title,
            at = 1_900f,
            style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.W900, color = accent),
        )
        Spacer(Modifier.height(6.dp))
        EnterText(
            text = it.detail,
            at = 2_250f,
            style = MaterialTheme.typography.bodyLarge.copy(color = Color.White.copy(alpha = 0.78f)),
        )
    }
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.GenresSlide(
    summary: DesktopReplaySummary,
    activeGenre: String?,
    onSelectGenre: (DesktopReplayRow) -> Unit,
    accent: Color,
) {
    val rows = remember(summary) { summary.genreRows(5) }
    val t = LocalSlideClock.current.elapsedMs()
    val tableP = ((t - 220f) / 420f).coerceIn(0f, 1f)

    Spacer(Modifier.height(74.dp))
    SetupLine("Your top genres", accent = accent)
    Spacer(Modifier.height(18.dp))
    Box(Modifier.fillMaxWidth().alpha(tableP)) {
        WrappedTopGenresTable(
            rows = rows,
            activeGenre = activeGenre,
            onSelectGenre = onSelectGenre,
            accent = accent,
        )
    }
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.ArtistRevealSlide(
    deck: DesktopWrappedDeck,
    staticMode: Boolean,
    onFocusArtistSong: (Song?) -> Unit,
    accent: Color,
) {
    val cards = remember(deck.summary) { artistTradingCardsFor(deck.summary) }
    Spacer(Modifier.height(74.dp))
    SetupLine("Your sound makers", accent = accent)
    Spacer(Modifier.height(16.dp))
    WrappedTradingCardExperience(
        cards = cards,
        yearBadge = if (deck.isAnnual) "'${(deck.year % 100).toString().padStart(2, '0')}" else deck.title.take(8),
        initiallyOpened = staticMode,
        accent = accent,
        onCardFocused = { card -> onFocusArtistSong(card.topSong) },
    )
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.TopArtistsSlide(summary: DesktopReplaySummary, accent: Color) {
    val rows = remember(summary) { summary.artistRows(5) }
    val t = LocalSlideClock.current.elapsedMs()
    val cardP = ((t - 280f) / 450f).coerceIn(0f, 1f)

    Spacer(Modifier.height(74.dp))
    Text(
        text = "Your top artists",
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.W900,
        color = Color.White,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(16.dp))
    Box(
        Modifier
            .fillMaxWidth()
            .alpha(cardP)
            .graphicsLayer {
                val s = lerp(0.93f, 1f, cardP)
                scaleX = s; scaleY = s
            },
    ) {
        WrappedTopArtistsGlassCard(rows = rows, accent = accent)
    }
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.SongRevealSlide(summary: DesktopReplaySummary, confetti: List<Color>, accent: Color) {
    val top = summary.songs.firstOrNull() ?: return
    val t = LocalSlideClock.current.elapsedMs()
    val revealed = t >= 2_800f
    val flipP = ((t - 2_800f) / 450f).coerceIn(0f, 1f)

    Spacer(Modifier.height(74.dp))
    SetupLine("Your #1 song", accent = accent)
    Spacer(Modifier.weight(0.5f))
    Box(Modifier.fillMaxWidth().height(250.dp), contentAlignment = Alignment.Center) {
        OrbitRings(t, start = 2_800f, color = accent, modifier = Modifier.size(250.dp))
        Burst(t, at = 3_050f, colors = confetti, modifier = Modifier.size(290.dp))
        if (!revealed) {
            Box(
                Modifier
                    .size(204.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.White.copy(alpha = 0.09f))
                    .border(1.5.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(22.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text("?", fontSize = 84.sp, fontWeight = FontWeight.W900, color = accent)
            }
        } else {
            WrappedCover(
                url = top.song.thumbnailUrl,
                fallback = top.song.title,
                size = 204.dp,
                shape = RoundedCornerShape(22.dp),
                px = 360,
                modifier = Modifier
                    .graphicsLayer {
                        rotationY = lerp(90f, 0f, flipP)
                        cameraDistance = 12f * density
                    }
                    .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(22.dp)),
            )
        }
    }
    Spacer(Modifier.height(18.dp))
    val chars = ((t - 3_000f) / 36f).toInt().coerceIn(0, top.song.title.length)
    Text(
        text = top.song.title.take(chars),
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.W900,
        color = Color.White,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(4.dp))
    EnterText(
        text = top.song.artist,
        at = 3_350f,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.W700, color = accent),
        center = true,
    )
    Spacer(Modifier.height(4.dp))
    EnterText(
        text = if (top.plays > 0) "${grouped(top.plays.toLong())} plays · ${formatListening(top.listenedMs)}" else formatListening(top.listenedMs),
        at = 3_600f,
        style = MaterialTheme.typography.bodyMedium.copy(color = Color.White.copy(alpha = 0.65f)),
        center = true,
    )
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.TopSongsSlide(
    summary: DesktopReplaySummary,
    staticMode: Boolean,
    playlistSaved: Boolean,
    onSaveTopPlaylist: () -> Unit,
    accent: Color,
) {
    val rows = remember(summary) { summary.songRows(5) }
    val t = LocalSlideClock.current.elapsedMs()

    Spacer(Modifier.height(74.dp))
    Text(
        text = "Top songs",
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.W900,
        color = Color.White,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(14.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        rows.forEachIndexed { idx, row ->
            val p = ((t - (240f + idx * 120f)) / 360f).coerceIn(0f, 1f)
            Row(
                Modifier
                    .fillMaxWidth()
                    .alpha(p)
                    .offset(x = ((1f - p) * 60f).dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = if (idx == 0) 0.11f else 0.06f))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${row.rank}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.W900,
                    color = if (idx == 0) accent else Color.White.copy(alpha = 0.48f),
                    modifier = Modifier.width(26.dp),
                )
                WrappedCover(row.artworkUrl, row.title, 42.dp, RoundedCornerShape(7.dp), 120)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(row.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.W700, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    row.subtitle?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    if (!staticMode) {
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier
                .align(Alignment.CenterHorizontally)
                .clip(RoundedCornerShape(50))
                .background(if (playlistSaved) WrappedAcidLime else Color.White.copy(alpha = 0.14f))
                .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                .clickable(enabled = !playlistSaved, onClick = onSaveTopPlaylist)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (playlistSaved) Icons.Rounded.Check else Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = if (playlistSaved) WrappedCharcoal else Color.White,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = if (playlistSaved) "Added to Your Library" else "Add to Your Library",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.W800,
                color = if (playlistSaved) WrappedCharcoal else Color.White,
            )
        }
    }
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.AlbumsSlide(summary: DesktopReplaySummary, accent: Color) {
    val rows = remember(summary) { summary.albumRows(5) }
    val t = LocalSlideClock.current.elapsedMs()

    Spacer(Modifier.height(74.dp))
    SetupLine("Albums you lived in", accent = accent)
    Spacer(Modifier.height(14.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        rows.forEachIndexed { idx, row ->
            val p = ((t - (550f + idx * 160f)) / 380f).coerceIn(0f, 1f)
            val artSize = if (idx == 0) 74.dp else 50.dp
            Row(
                Modifier
                    .fillMaxWidth()
                    .alpha(p)
                    .offset(x = ((1f - p) * 90f).dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = if (idx == 0) 0.11f else 0.06f))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${row.rank}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.W900,
                    color = if (idx == 0) accent else Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.width(26.dp),
                )
                WrappedCover(row.artworkUrl, row.title, artSize, RoundedCornerShape(10.dp), 180)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        row.title,
                        style = if (idx == 0) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.W800,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        listOfNotNull(row.subtitle, formatListening(row.ms)).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.6f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.MonthsSlide(monthTops: List<DesktopReplayMonthTop>, accent: Color) {
    val t = LocalSlideClock.current.elapsedMs()
    val panP = ((t - 1_500f) / 9_000f).coerceIn(0f, 1f)
    val cardStride = 152.dp
    val totalTrackWidth = cardStride * monthTops.size

    Spacer(Modifier.height(74.dp))
    SetupLine("Your year, month by month", accent = accent)
    Spacer(Modifier.weight(0.45f))
    Box(
        Modifier
            .fillMaxWidth()
            .height(230.dp)
            .clipToBounds(),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier
                .wrapContentWidth(unbounded = true)
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(maxWidth = Int.MAX_VALUE))
                    val available = constraints.maxWidth
                    val travel = (placeable.width - available).coerceAtLeast(0)
                    val x = -(travel * easeInOutCubic(panP)).roundToInt()
                    layout(available, placeable.height) {
                        placeable.placeRelative(x, 0)
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            monthTops.forEachIndexed { idx, item ->
                val enterP = ((t - (450f + idx * 80f)) / 360f).coerceIn(0f, 1f)
                val tilt = if (idx % 2 == 0) -2f else 2f
                Column(
                    Modifier
                        .width(140.dp)
                        .alpha(enterP)
                        .graphicsLayer { rotationZ = tilt }
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                        .padding(10.dp),
                ) {
                    Text(
                        text = item.month.month.getDisplayName(DateTextStyle.SHORT, Locale.getDefault()).uppercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.W900,
                        letterSpacing = 1.sp,
                        color = accent,
                    )
                    Spacer(Modifier.height(6.dp))
                    WrappedCover(item.entry.song.thumbnailUrl, item.entry.song.title, 120.dp, RoundedCornerShape(10.dp), 200)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = item.entry.song.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.W700,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.DiscoverySlide(summary: DesktopReplaySummary, streak: Int, accent: Color) {
    val t = LocalSlideClock.current.elapsedMs()
    val metrics = listOfNotNull(
        summary.distinctSongs.takeIf { it > 0 }?.let { Triple(it, "songs", WrappedAquaCyan) },
        summary.distinctArtists.takeIf { it > 0 }?.let { Triple(it, "artists", WrappedCoral) },
        summary.distinctAlbums.takeIf { it > 0 }?.let { Triple(it, "albums", WrappedAcidLime) },
    )

    Spacer(Modifier.height(74.dp))
    SetupLine("You explored", accent = accent)
    Spacer(Modifier.weight(0.45f))
    Column(verticalArrangement = Arrangement.spacedBy(18.dp), modifier = Modifier.fillMaxWidth()) {
        metrics.forEachIndexed { idx, (value, unit, tint) ->
            val start = 900f + idx * 520f
            val slideP = ((t - start) / 420f).coerceIn(0f, 1f)
            val countP = ((t - start) / 1_200f).coerceIn(0f, 1f)
            Row(
                Modifier
                    .fillMaxWidth()
                    .alpha(slideP)
                    .offset(x = ((1f - slideP) * -80f).dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = grouped((value * countP).roundToInt().toLong()),
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.W900,
                    color = tint,
                )
                Text(
                    text = unit,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.W700,
                    color = Color.White,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
        }
        if (streak > 0) {
            val p = ((t - 2_400f) / 380f).coerceIn(0f, 1f)
            Row(
                Modifier
                    .alpha(p)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, WrappedCoral.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = WrappedCoral, modifier = Modifier.size(18.dp))
                Text(
                    text = "$streak-day active listening streak",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.W800,
                    color = Color.White,
                )
            }
        }
    }
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.SummarySlide(
    deck: DesktopWrappedDeck,
    staticMode: Boolean,
    onRestart: () -> Unit,
    accent: Color,
) {
    val summary = deck.summary
    val t = LocalSlideClock.current.elapsedMs()
    val cardP = ((t - 260f) / 420f).coerceIn(0f, 1f)

    Spacer(Modifier.height(72.dp))
    Text(
        text = if (deck.isAnnual) "Your Year in Music" else "Your Wrapped Summary",
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.W900,
        color = Color.White,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(14.dp))
    Box(
        Modifier
            .fillMaxWidth()
            .alpha(cardP)
            .graphicsLayer {
                val s = lerp(0.94f, 1f, cardP)
                scaleX = s; scaleY = s
            },
    ) {
        WrappedSummaryPosterCard(
            yearLabel = deck.title,
            heroArtworkUrl = summary.artists.firstOrNull()?.artworkUrl ?: summary.songs.firstOrNull()?.song?.thumbnailUrl,
            heroFallback = summary.artists.firstOrNull()?.title ?: summary.songs.firstOrNull()?.song?.title ?: "Raaga",
            topArtists = summary.artists.take(5).map { it.title },
            topSongs = summary.songs.take(5).map { it.song.title },
            minutesText = grouped(summary.minutes),
            topGenre = summary.genres.firstOrNull()?.title,
            accent = accent,
        )
    }
    if (!staticMode) {
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier
                .align(Alignment.CenterHorizontally)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.12f))
                .clickable(onClick = onRestart)
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
            Text("Start over", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.W700)
        }
    }
    Spacer(Modifier.weight(1f))
}

// ── Motion Primitives & Heatmap ─────────────────────────────────────────────

@Composable
private fun SetupLine(text: String, accent: Color) {
    val t = LocalSlideClock.current.elapsedMs()
    val p = (t / 340f).coerceIn(0f, 1f)
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.W800,
        color = accent,
        modifier = Modifier.alpha(p).offset(y = ((1f - p) * 10f).dp),
    )
}

@Composable
private fun EnterText(text: String, at: Float, style: TextStyle, center: Boolean = false) {
    val t = LocalSlideClock.current.elapsedMs()
    val p = ((t - at) / 360f).coerceIn(0f, 1f)
    Text(
        text = text,
        style = style,
        textAlign = if (center) TextAlign.Center else TextAlign.Start,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(p)
            .offset(y = ((1f - p) * 12f).dp),
    )
}

@Composable
private fun CoverWall(urls: List<String>) {
    val t = LocalSlideClock.current.elapsedMs()
    val rows = remember(urls) {
        List(3) { rowIdx ->
            List(5) { colIdx -> urls[(rowIdx * 3 + colIdx) % urls.size] }
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .graphicsLayer { rotationZ = -9f }
            .alpha(0.38f),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        rows.forEachIndexed { r, rowUrls ->
            val drift = (if (r % 2 == 0) 1f else -1f) * (t / 350f)
            Row(
                Modifier.fillMaxWidth().offset(x = (drift % 48f).dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowUrls.forEach { url ->
                    WrappedCover(url, "", 68.dp, RoundedCornerShape(8.dp), 120)
                }
            }
        }
    }
}

@Composable
private fun OrbitRings(t: Float, start: Float, color: Color, modifier: Modifier = Modifier) {
    val p = ((t - start) / 1_400f).coerceIn(0f, 1f)
    if (p <= 0f) return
    Canvas(modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        for (i in 0..2) {
            val radius = (size.minDimension * 0.25f) + (i * size.minDimension * 0.11f) * p
            drawCircle(
                color = color.copy(alpha = (0.38f - i * 0.1f) * (1f - p * 0.4f)),
                radius = radius,
                center = c,
                style = Stroke(width = 1.5.dp.toPx()),
            )
        }
    }
}

@Composable
private fun Burst(t: Float, at: Float, colors: List<Color>, modifier: Modifier = Modifier) {
    val p = ((t - at) / 1_050f).coerceIn(0f, 1f)
    if (p <= 0f || p >= 1f) return
    Canvas(modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val rng = Random(77)
        repeat(24) { idx ->
            val angle = rng.nextDouble(0.0, 2.0 * PI)
            val speed = rng.nextFloat() * 0.5f + 0.5f
            val r = size.minDimension * 0.5f * speed * easeOutCubic(p)
            val x = center.x + (cos(angle) * r).toFloat()
            val y = center.y + (sin(angle) * r).toFloat()
            drawCircle(
                color = colors[idx % colors.size].copy(alpha = (1f - p).coerceIn(0f, 1f)),
                radius = (4.dp.toPx()) * (1f - p * 0.5f),
                center = Offset(x, y),
            )
        }
    }
}

@Composable
private fun YearGridHeatmap(
    year: Int,
    dayMs: Map<String, Long>,
    highlightDay: String,
    t: Float,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val peakMs = (dayMs.values.maxOrNull() ?: 1L).coerceAtLeast(1L)
    val flashP = ((t - 1_550f) / 650f).coerceIn(0f, 1f)
    Canvas(modifier) {
        val cellW = (size.width / 31f)
        val cellH = (size.height / 12f)
        val boxSize = min(cellW, cellH) * 0.72f
        val xGap = (size.width - boxSize * 31f) / 30f
        val yGap = (size.height - boxSize * 12f) / 11f
        for (m in 1..12) {
            val rowP = ((t - (200f + (m - 1) * 65f)) / 240f).coerceIn(0f, 1f)
            if (rowP <= 0f) continue
            val daysInMonth = java.time.YearMonth.of(year, m).lengthOfMonth()
            for (d in 1..daysInMonth) {
                val iso = "%04d-%02d-%02d".format(year, m, d)
                val x = (d - 1) * (boxSize + xGap)
                val y = (m - 1) * (boxSize + yGap)
                val ms = dayMs[iso] ?: 0L
                val isHot = iso == highlightDay
                val intensity = if (ms <= 0L) 0f else sqrt(ms.toFloat() / peakMs.toFloat()).coerceIn(0.2f, 1f)
                val fill = when {
                    isHot && flashP > 0f -> Color.White
                    ms > 0L -> accent.copy(alpha = (0.28f + 0.65f * intensity) * rowP)
                    else -> Color.White.copy(alpha = 0.08f * rowP)
                }
                drawRoundRect(
                    color = fill,
                    topLeft = Offset(x, y),
                    size = Size(boxSize, boxSize),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                )
                if (isHot && flashP in 0.01f..0.99f) {
                    drawCircle(
                        color = Color.White.copy(alpha = 1f - flashP),
                        radius = boxSize * (0.7f + flashP * 1.8f),
                        center = Offset(x + boxSize / 2f, y + boxSize / 2f),
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                }
            }
        }
    }
}

private fun transitionFor(target: DesktopWrappedSlide, reduceMotion: Boolean) = when {
    reduceMotion -> fadeIn(tween(240)) togetherWith fadeOut(tween(200))
    target.ordinal % 2 == 0 -> (slideInVertically(tween(360)) { it / 5 } + fadeIn(tween(300))) togetherWith
        (slideOutVertically(tween(260)) { -it / 6 } + fadeOut(tween(220)))
    else -> (scaleIn(tween(360), initialScale = 0.94f) + fadeIn(tween(300))) togetherWith
        fadeOut(tween(220))
}

private fun backdropStyleFor(slide: DesktopWrappedSlide): WrappedBackdropStyle = when (slide) {
    DesktopWrappedSlide.OPENER,
    DesktopWrappedSlide.MINUTES,
    DesktopWrappedSlide.CLOCK,
    DesktopWrappedSlide.MONTHS -> WrappedBackdropStyle.AURORA_WAVES
    DesktopWrappedSlide.BUSIEST_DAY,
    DesktopWrappedSlide.DISCOVERY -> WrappedBackdropStyle.RADIAL_BURST
    DesktopWrappedSlide.ARTIST_REVEAL,
    DesktopWrappedSlide.TOP_ARTISTS -> WrappedBackdropStyle.SOFT_SPOTLIGHT
    else -> WrappedBackdropStyle.TOP_BOTTOM_RIBBON
}

private fun slideAccent(slide: DesktopWrappedSlide): Color = when (slide) {
    DesktopWrappedSlide.OPENER, DesktopWrappedSlide.MINUTES, DesktopWrappedSlide.ALBUMS -> WrappedAquaCyan
    DesktopWrappedSlide.MONTHS -> WrappedAcidLime
    DesktopWrappedSlide.BUSIEST_DAY, DesktopWrappedSlide.ARTIST_REVEAL, DesktopWrappedSlide.TOP_ARTISTS,
    DesktopWrappedSlide.DISCOVERY -> WrappedLavender
    else -> WrappedCoral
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

private fun easeOutBack(x: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val y = x - 1f
    return 1f + c3 * y * y * y + c1 * y * y
}

private fun easeOutCubic(x: Float): Float {
    val y = 1f - x
    return 1f - y * y * y
}

private fun easeInOutCubic(x: Float): Float =
    if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).let { it * it * it } / 2f

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private fun shake(t: Float): Offset {
    if (t !in 0f..1f) return Offset.Zero
    val decay = (1f - t) * (1f - t)
    return Offset(
        x = (sin(t * 42f) * 8f * decay),
        y = (cos(t * 36f) * 6f * decay),
    )
}

private val WRAPPED_DEFAULT_PALETTE = listOf(WrappedAcidLime, WrappedAquaCyan, WrappedLavender, WrappedCoral)

private const val PAGE_MS = 15_000f
private const val BACK_ZONE = 0.32f
private const val SWIPE_PX = 90f
