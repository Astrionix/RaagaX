package com.music.raaga.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Subject
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.music.raaga.data.lyrics.LyricLine
import com.music.raaga.data.model.ROW_ART_PX
import com.music.raaga.data.model.Song
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.skia.BlendMode as SkBlendMode
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import java.awt.Cursor
import java.awt.Point
import java.awt.Toolkit
import java.awt.image.BufferedImage
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

internal const val STAGE_QUIET_MS = 2_000L

internal fun hasStageSyncedTimings(lines: List<LyricLine>): Boolean =
    lines.size > 1 && lines.any { it.timeMs > 0L }

internal fun activeStageLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
    if (lines.isEmpty()) return -1
    var low = 0
    var high = lines.lastIndex
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (lines[mid].timeMs - 140L <= positionMs) low = mid + 1 else high = mid - 1
    }
    return high.coerceAtLeast(-1)
}

internal fun activeStageWordIndex(line: LyricLine, positionMs: Long): Int {
    if (line.words.isEmpty()) return -1
    var idx = -1
    for (i in line.words.indices) {
        if (positionMs + 80L >= line.words[i].startMs) idx = i else break
    }
    return idx
}

private val BlankStageCursor: Cursor by lazy {
    val img = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
    Toolkit.getDefaultToolkit().createCustomCursor(img, Point(0, 0), "raaga-stage-blank")
}

@Stable
private class StageQuietState {
    var awake by mutableStateOf(true)
    val moved = Channel<Unit>(Channel.CONFLATED)
    var lastPointerPos = Offset.Unspecified
}

@Composable
private fun rememberStageQuiet(held: Boolean): StageQuietState {
    val state = remember { StageQuietState() }
    LaunchedEffect(held) {
        while (true) {
            state.awake = true
            if (held) awaitCancellation()
            while (withTimeoutOrNull(STAGE_QUIET_MS) { state.moved.receive() } != null) {
                // Drain continuous movement events until idle timeout expires
            }
            state.awake = false
            state.moved.receive()
        }
    }
    return state
}

private class StageSpeck(random: Random) {
    val angle = random.nextFloat() * 6.283185f
    val phase = random.nextFloat()
    val speed = 0.5f + random.nextFloat() * 0.9f
    val widthFactor = 0.5f + random.nextFloat() * 0.9f
}

private const val StageEdgeLightSksl = """
uniform float2 size;
uniform float time;
uniform float beams;
uniform float unit;

float around(float2 q) {
    float m = max(max(abs(q.x), abs(q.y)), 0.0001);
    float2 e = q / m * size * 0.5;
    float w = size.x;
    float h = size.y;
    float s;
    if (abs(q.y) >= abs(q.x)) {
        s = q.y < 0.0 ? e.x + w * 0.5 : w + h + (w * 0.5 - e.x);
    } else {
        s = q.x > 0.0 ? w + e.y + h * 0.5 : 2.0 * w + h + (h * 0.5 - e.y);
    }
    return s / (2.0 * (w + h));
}

float band(float s, float head, float span) {
    float d = fract(s - head) / span;
    if (d >= 1.0) return 0.0;
    return smoothstep(0.0, 0.42, d) * (1.0 - smoothstep(0.58, 1.0, d));
}

half4 main(float2 p) {
    if (beams <= 0.001) return half4(0.0);
    float2 c = size * 0.5;
    float2 q = (p - c) / max(c, float2(1.0));
    float d = min(min(p.x, size.x - p.x), min(p.y, size.y - p.y));
    float s = around(q);
    float turn = time * 0.062 + 0.02 * sin(time * 0.37);
    float b = max(band(s, turn, 0.40), band(s, turn + 0.5, 0.37));
    float thick = unit * (1.0 + 7.5 * b * b);
    float core = (1.0 - smoothstep(thick * 0.55, thick + unit, d)) * min(1.0, b * 2.2);
    float glow = exp(-d / (unit * 12.0)) * 0.55 + exp(-d / (unit * 42.0)) * 0.25;
    float v = clamp(core + glow * b, 0.0, 1.0) * beams;
    return half4(half3(0.92, 0.96, 1.0) * v, v);
}
"""

private val stageEdgeEffect: RuntimeEffect? by lazy {
    runCatching { RuntimeEffect.makeForShader(StageEdgeLightSksl) }.getOrNull()
}

@OptIn(ExperimentalTextApi::class)
private val StageClockFont: FontFamily by lazy {
    val names = listOf("Sitka Display", "Constantia", "Georgia")
    names.firstOrNull { FontMgr.default.matchFamily(it).count() > 0 }?.let { FontFamily(SystemFont(it)) }
        ?: FontFamily.Serif
}

private val ClockTimeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
private val ClockDateFmt = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault())

/**
 * Ambient full-screen stage mode for synced/plain lyrics, featuring soft drifting cover glow,
 * an optional cut-glass clock, edge beams, spotlight word/line emphasis, and an auto-hiding HUD.
 */
@Composable
internal fun DesktopImmersiveLyrics(
    song: Song,
    isPlaying: Boolean,
    positionMsProvider: () -> Long,
    lyrics: List<LyricLine>?,
    lyricsLoading: Boolean,
    isLiked: Boolean,
    onToggleLike: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onSwitchToPlainLyrics: () -> Unit,
    onExit: () -> Unit,
) {
    val stageBeams by DesktopAppearanceSettings.stageBeams.collectAsState()
    val stageClock by DesktopAppearanceSettings.stageClock.collectAsState()
    val stageCalm by DesktopAppearanceSettings.stageCalm.collectAsState()
    val stageFullscreen by DesktopAppearanceSettings.stageFullscreen.collectAsState()
    val reduceAnim by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    val keepFullBleed by DesktopPlayerSettings.fullBleedArtwork.collectAsState()
    val calm = stageCalm || reduceAnim

    var plates by remember(song.thumbnailUrl) { mutableStateOf(DesktopCoverPlates.cached(song.thumbnailUrl)) }
    LaunchedEffect(song.thumbnailUrl) {
        plates = DesktopCoverPlates.getOrBuild(song.thumbnailUrl)
    }

    DisposableEffect(Unit) {
        val hadFullscreenBefore = if (DesktopPlatform.isWindows && DesktopWindowsFrame.hasNativeFrame) {
            DesktopWindowsFrame.isFullScreen()
        } else {
            DesktopWindowMode.fullScreen.value
        }
        if (stageFullscreen && !hadFullscreenBefore) {
            if (DesktopPlatform.isWindows && DesktopWindowsFrame.hasNativeFrame) {
                DesktopWindowsFrame.toggleFullScreen()
            }
        }
        onDispose {
            if (stageFullscreen && !hadFullscreenBefore) {
                if (DesktopPlatform.isWindows && DesktopWindowsFrame.hasNativeFrame) {
                    DesktopWindowsFrame.exitFullScreen()
                }
            }
            if (!keepFullBleed) {
                DesktopCoverPlates.releaseAll()
            }
        }
    }

    LaunchedEffect(stageFullscreen) {
        if (DesktopPlatform.isWindows && DesktopWindowsFrame.hasNativeFrame) {
            val isFs = DesktopWindowsFrame.isFullScreen()
            if (stageFullscreen && !isFs) DesktopWindowsFrame.toggleFullScreen()
            else if (!stageFullscreen && isFs) DesktopWindowsFrame.exitFullScreen()
        }
    }

    val hudHover = remember { MutableInteractionSource() }
    val overHud by hudHover.collectIsHoveredAsState()
    val quiet = rememberStageQuiet(held = overHud)
    val specks = remember { List(48) { StageSpeck(Random(it * 6151 + 17)) } }

    var pulseSeconds by remember { mutableFloatStateOf(0f) }
    var livePosMs by remember { mutableLongStateOf(positionMsProvider()) }

    LaunchedEffect(isPlaying, calm) {
        var lastNanos = -1L
        while (true) {
            if (!isPlaying || calm) delay(48L)
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos < 0L) 0f else ((frameNanos - lastNanos) / 1e9f).coerceAtMost(0.05f)
                lastNanos = frameNanos
                if (!calm) {
                    pulseSeconds += dt * (if (isPlaying) 1f else 0.35f)
                }
                livePosMs = positionMsProvider()
            }
        }
    }

    val lines = remember(lyrics) { lyrics.orEmpty().filterNot { it.isGap } }
    val synced = remember(lines) { hasStageSyncedTimings(lines) }
    val activeLineIndex = if (synced) activeStageLineIndex(lines, livePosMs) else -1
    val listState = rememberLazyListState()

    LaunchedEffect(activeLineIndex, synced) {
        if (synced && activeLineIndex >= 0) {
            runCatching {
                listState.animateScrollToItem(
                    index = activeLineIndex,
                    scrollOffset = -180,
                )
            }
        }
    }

    val beamsAlpha by animateFloatAsState(if (stageBeams) 1f else 0f, tween(380), label = "beams")
    val stageShape = RoundedCornerShape(0.dp)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF07080B))
            .pointerInput(quiet) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val at = ev.changes.firstOrNull()?.position ?: continue
                        if (ev.type != PointerEventType.Exit && (ev.type == PointerEventType.Press || at != quiet.lastPointerPos)) {
                            quiet.lastPointerPos = at
                            quiet.moved.trySend(Unit)
                        }
                    }
                }
            }
            .then(
                if (quiet.awake) Modifier
                else Modifier.pointerHoverIcon(PointerIcon(BlankStageCursor), overrideDescendants = true),
            ),
    ) {
        val stageW = maxWidth
        val stageH = maxHeight
        val activePlates = plates

        // Ambient artwork glow backdrop
        Canvas(Modifier.fillMaxSize()) {
            if (activePlates != null) {
                drawIntoCanvas { canvas ->
                    val driftX = if (calm) 0f else sin(pulseSeconds * 0.14f) * size.width * 0.03f
                    val driftY = if (calm) 0f else cos(pulseSeconds * 0.11f) * size.height * 0.02f
                    drawPlateImageCropped(
                        canvas = canvas.nativeCanvas,
                        image = activePlates.soft,
                        width = size.width,
                        height = size.height,
                        zoom = 1.24f,
                        shiftX = driftX,
                        shiftY = driftY,
                        alpha = 0.88f,
                    )
                    val focus = if (calm) 0.35f else (0.35f + 0.45f * (0.5f + 0.5f * sin(pulseSeconds * 0.28f)))
                    drawPlateImageCropped(
                        canvas = canvas.nativeCanvas,
                        image = activePlates.sharp,
                        width = size.width,
                        height = size.height,
                        zoom = 1.12f,
                        shiftX = driftX * 0.6f,
                        shiftY = driftY * 0.6f,
                        alpha = 0.24f * focus,
                    )
                }
            }
            drawRect(Color.Black.copy(alpha = 0.34f))
            val radius = hypot(size.width, size.height) * 0.52f
            drawRect(
                brush = Brush.radialGradient(
                    0.35f to Color.Transparent,
                    1f to Color(0xFF07080B).copy(alpha = 0.82f),
                    center = Offset(size.width * 0.5f, size.height * 0.46f),
                    radius = radius,
                ),
            )
        }

        // Edge light beams + dust specks
        if (beamsAlpha > 0.005f) {
            val effect = stageEdgeEffect
            if (effect != null) {
                Canvas(Modifier.fillMaxSize()) {
                    val shader = runCatching {
                        RuntimeShaderBuilder(effect).apply {
                            uniform("size", size.width, size.height)
                            uniform("time", pulseSeconds)
                            uniform("beams", beamsAlpha)
                            uniform("unit", density.dp.toPx() * 2.2f)
                        }.makeShader()
                    }.getOrNull()
                    if (shader != null) {
                        try {
                            drawIntoCanvas { canvas ->
                                Paint().use { paint ->
                                    paint.shader = shader
                                    paint.blendMode = SkBlendMode.SCREEN
                                    canvas.nativeCanvas.drawRect(Rect.makeWH(size.width, size.height), paint)
                                }
                            }
                        } finally {
                            runCatching { shader.close() }
                        }
                    }
                }
            }
        }
        if (!calm && stageBeams) {
            Canvas(Modifier.fillMaxSize()) {
                val flight = pulseSeconds * (if (isPlaying) 0.22f else 0.08f)
                val reach = hypot(size.width, size.height) * 0.58f
                specks.forEach { speck ->
                    val life = (speck.phase + flight * speck.speed) % 1f
                    val dist = life.pow(2.1f) * reach
                    if (dist < size.height * 0.12f) return@forEach
                    val dir = Offset(cos(speck.angle), sin(speck.angle))
                    val origin = Offset(size.width * 0.5f, size.height * 0.32f)
                    val start = origin + dir * dist
                    val end = start + dir * (dist * 0.045f)
                    val alpha = (life * 2.2f).coerceAtMost(1f) * (1f - life).pow(0.65f) * 0.48f
                    drawLine(
                        brush = Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = alpha)), start, end),
                        start = start,
                        end = end,
                        strokeWidth = speck.widthFactor * 1.4.dp.toPx() * (0.5f + life),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }

        // Top cut-glass timepiece
        AnimatedVisibility(
            visible = stageClock,
            enter = fadeIn(tween(240)),
            exit = fadeOut(tween(200)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 28.dp),
        ) {
            StageTimepieceHeader(heightDp = stageH.value)
        }

        // Center lyrics spotlight viewport
        val topClearance = if (stageClock) 168.dp else 64.dp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = topClearance, bottom = 104.dp, start = 48.dp, end = 48.dp),
            contentAlignment = Alignment.Center,
        ) {
            when {
                lyricsLoading && lines.isEmpty() -> {
                    Text(
                        text = "Loading lyrics…",
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                lines.isEmpty() -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = "No lyrics available for this track",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 26.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "${song.title} • ${song.artist}",
                            color = Color.White.copy(alpha = 0.50f),
                            fontSize = 15.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                !synced -> {
                    LazyColumn(
                        modifier = Modifier.widthIn(max = 820.dp).fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        itemsIndexed(lines, key = { i, line -> "$i:${line.text.take(24)}" }) { _, line ->
                            Text(
                                text = line.text,
                                color = Color.White.copy(alpha = 0.88f),
                                fontSize = 24.sp,
                                lineHeight = 32.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.widthIn(max = 920.dp).fillMaxSize(),
                        contentPadding = PaddingValues(vertical = (stageH * 0.24f).coerceAtLeast(120.dp)),
                        verticalArrangement = Arrangement.spacedBy(22.dp),
                    ) {
                        itemsIndexed(lines, key = { i, l -> "$i:${l.timeMs}" }) { index, line ->
                            val isActive = index == activeLineIndex
                            val isPast = activeLineIndex >= 0 && index < activeLineIndex
                            val targetAlpha = when {
                                isActive -> 1f
                                kotlin.math.abs(index - activeLineIndex) == 1 -> 0.52f
                                isPast -> 0.28f
                                else -> 0.38f
                            }
                            val alpha by animateFloatAsState(targetAlpha, tween(260), label = "lyric_alpha")
                            val fontSizeSp = if (isActive) (stageW.value * 0.028f).coerceIn(28f, 44f).sp else 24.sp
                            val lineHeightSp = if (isActive) (fontSizeSp.value * 1.24f).sp else 32.sp
                            val activeWord = if (isActive) activeStageWordIndex(line, livePosMs) else -1

                            val annotated: AnnotatedString = remember(line, activeWord, isActive, alpha) {
                                buildAnnotatedString {
                                    if (!isActive || line.words.isEmpty()) {
                                        append(line.text)
                                    } else {
                                        line.words.forEachIndexed { wIdx, w ->
                                            val wAlpha = when {
                                                wIdx < activeWord -> 0.96f
                                                wIdx == activeWord -> 1f
                                                else -> 0.52f
                                            }
                                            pushStyle(SpanStyle(color = Color.White.copy(alpha = wAlpha)))
                                            append(w.text)
                                            pop()
                                        }
                                    }
                                }
                            }

                            Text(
                                text = annotated,
                                color = Color.White.copy(alpha = alpha),
                                fontSize = fontSizeSp,
                                lineHeight = lineHeightSp,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSeek(line.timeMs) }
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }

        // Bottom-left mini track anchor pill (always soft or fades cleanly)
        AnimatedVisibility(
            visible = quiet.awake,
            enter = fadeIn(tween(180)) + slideInVertically { it / 3 },
            exit = fadeOut(tween(300)) + slideOutVertically { it / 4 },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 28.dp, bottom = 26.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                    .clickable(onClick = onExit)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                DesktopArtwork(
                    url = song.thumbnailUrl,
                    modifier = Modifier.size(40.dp).shadow(8.dp, RoundedCornerShape(8.dp)).clip(RoundedCornerShape(8.dp)),
                    px = ROW_ART_PX,
                )
                Column(Modifier.widthIn(max = 220.dp)) {
                    Text(song.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.artist, color = Color.White.copy(alpha = 0.65f), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        // Subtle quiet-mode "Aa" hint badge
        AnimatedVisibility(
            visible = !quiet.awake,
            enter = fadeIn(tween(380, delayMillis = 120)),
            exit = fadeOut(tween(120)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 30.dp, bottom = 28.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Text("Aa", color = Color.White.copy(alpha = 0.86f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Bottom-right floating frosted StageHud
        val haze = LocalDesktopHaze.current
        AnimatedVisibility(
            visible = quiet.awake,
            enter = fadeIn(tween(180)) + slideInVertically(spring(0.86f, 460f)) { it / 3 },
            exit = fadeOut(tween(300)) + slideOutVertically(tween(300)) { it / 4 },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 28.dp, bottom = 26.dp),
        ) {
            Row(
                modifier = Modifier
                    .hoverable(hudHover)
                    .height(50.dp)
                    .clip(CircleShape)
                    .then(
                        if (haze != null) {
                            Modifier.hazeEffect(
                                state = haze,
                                style = HazeStyle(
                                    backgroundColor = Color(0xFF141418),
                                    tint = HazeTint(Color(0xFF141418).copy(alpha = 0.72f)),
                                    blurRadius = 24.dp,
                                ),
                            )
                        } else {
                            Modifier.background(Color(0xCC141418))
                        },
                    )
                    .border(0.8.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                    .specularRim(CircleShape, strength = 0.5f)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                StageHudButton("Previous", onPrevious) {
                    Icon(Icons.Rounded.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
                StageHudButton(if (isPlaying) "Pause" else "Play", onPlayPause) {
                    Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(22.dp))
                }
                StageHudButton("Next", onNext) {
                    Icon(Icons.Rounded.SkipNext, null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
                StageHudGap()
                StageHudButton(if (isLiked) "Liked" else "Like", onToggleLike) {
                    Icon(
                        if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        null,
                        tint = if (isLiked) Color(0xFF1DB954) else Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.size(18.dp),
                    )
                }
                StageHudToggle(Icons.Rounded.AutoAwesome, "Edge beams", stageBeams) {
                    DesktopAppearanceSettings.toggleStageBeams()
                }
                StageHudToggle(Icons.Rounded.Schedule, "Clock", stageClock) {
                    DesktopAppearanceSettings.toggleStageClock()
                }
                StageHudToggle(Icons.Rounded.SlowMotionVideo, "Calm motion", stageCalm) {
                    DesktopAppearanceSettings.toggleStageCalm()
                }
                StageHudGap()
                StageHudButton("Lyrics panel beside player", onSwitchToPlainLyrics) {
                    Icon(Icons.AutoMirrored.Rounded.Subject, null, tint = Color.White.copy(alpha = 0.88f), modifier = Modifier.size(18.dp))
                }
                StageHudButton(if (stageFullscreen) "Leave full screen" else "Full screen", {
                    DesktopAppearanceSettings.toggleStageFullscreen()
                }) {
                    Icon(
                        if (stageFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        null,
                        tint = Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.size(19.dp),
                    )
                }
                StageHudButton("Exit stage (Esc)", onExit) {
                    Icon(Icons.Rounded.Close, null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun StageTimepieceHeader(heightDp: Float) {
    var minuteKey by remember { mutableIntStateOf(0) }
    var nowText by remember { mutableStateOf(LocalTime.now().format(ClockTimeFmt)) }
    var dayText by remember { mutableStateOf(LocalDate.now().format(ClockDateFmt)) }

    LaunchedEffect(Unit) {
        while (true) {
            val t = LocalTime.now()
            nowText = t.format(ClockTimeFmt)
            dayText = LocalDate.now().format(ClockDateFmt)
            minuteKey += 1
            val waitMs = ((60 - t.second) * 1000L - t.nano / 1_000_000L).coerceIn(250L, 60_500L)
            delay(waitMs)
        }
    }

    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val tall = with(density) { (heightDp * 0.125f).coerceIn(58f, 118f).dp.toSp() }
    val small = with(density) { (heightDp * 0.024f).coerceIn(12f, 18f).dp.toSp() }

    val timeLayout = remember(minuteKey, nowText, tall) {
        measurer.measure(
            text = nowText,
            style = TextStyle(
                fontFamily = StageClockFont,
                fontFeatureSettings = "lnum",
                fontSize = tall,
                letterSpacing = (-0.03).em,
            ),
        )
    }
    val dayLayout = remember(minuteKey, dayText, small) {
        measurer.measure(
            text = dayText,
            style = TextStyle(
                fontFamily = StageClockFont,
                fontFeatureSettings = "lnum",
                fontWeight = FontWeight.SemiBold,
                fontSize = small,
            ),
        )
    }

    Canvas(Modifier.fillMaxWidth().height(with(density) { (dayLayout.size.height + timeLayout.size.height + 16).toDp() })) {
        val dayX = (size.width - dayLayout.size.width) / 2f
        val timeX = (size.width - timeLayout.size.width) / 2f
        val timeY = dayLayout.size.height.toFloat() + 4f
        drawText(dayLayout, Color.White.copy(alpha = 0.80f), Offset(dayX, 0f))
        drawText(timeLayout, Color.White.copy(alpha = 0.22f), Offset(timeX, timeY))
        drawText(timeLayout, Color.White.copy(alpha = 0.58f), Offset(timeX, timeY), drawStyle = Stroke(1.1.dp.toPx()))
    }
}

@Composable
private fun StageHudGap() {
    Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(18.dp).background(Color.White.copy(alpha = 0.16f)))
}

@Composable
private fun StageHudToggle(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    val alpha by animateFloatAsState(if (active) 1f else 0.36f, tween(160), label = "hud_$label")
    StageHudButton("$label (${if (active) "On" else "Off"})", onClick) {
        Icon(icon, contentDescription = label, tint = Color.White.copy(alpha = alpha), modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun StageHudButton(description: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .desktopHoverWash()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
