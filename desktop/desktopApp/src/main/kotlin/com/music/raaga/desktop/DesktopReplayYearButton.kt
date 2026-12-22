package com.music.raaga.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.min

/**
 * Computes the December annual Wrapped year data if listening exists for the ending calendar year,
 * mirroring mobile's `rememberReplayYear`.
 */
@Composable
internal fun rememberDesktopWrappedYear(
    active: Boolean,
    statsRevision: Long,
): DesktopReplayYearData? {
    var yearData by remember { mutableStateOf<DesktopReplayYearData?>(null) }
    LaunchedEffect(active, statsRevision) {
        if (!active) return@LaunchedEffect
        val shown = DesktopWrappedDeck.yearShown(LocalDate.now()) ?: run {
            yearData = null
            return@LaunchedEffect
        }
        delay(HOME_SETTLE_MS)
        val loaded = withContext(Dispatchers.IO) { DesktopListeningStats.year(shown) }
        yearData = if (loaded.summary.isEmpty) null else loaded
    }
    return yearData
}

/**
 * `WRAPPED'26 ▶` rainbow rolling pill beside the wordmark on desktop, matching mobile's
 * `ReplayYearButton`.
 */
@Composable
internal fun DesktopReplayYearButton(
    year: Int,
    height: Dp = 26.dp,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceMotion by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    val glyphs = remember(year) { "WRAPPED'" + (year % 100).toString().padStart(2, '0') }
    val fill = remember {
        Brush.horizontalGradient(
            listOf(
                Color(0xFFC6F5B3),
                Color(0xFF9DF0F6),
                Color(0xFFC4A7FF),
                Color(0xFFFBA299),
            ),
        )
    }

    val rollIn = remember { Animatable(0f) }
    val rollOut = remember { Animatable(0f) }
    val inEnd = glyphs.length * GLYPH_STAGGER + GLYPH_MS + PLAY_MS
    val outEnd = glyphs.length * OUT_STAGGER + OUT_MS
    LaunchedEffect(reduceMotion, glyphs) {
        rollOut.snapTo(0f)
        if (reduceMotion) {
            rollIn.snapTo(inEnd)
            return@LaunchedEffect
        }
        rollIn.snapTo(0f)
        rollIn.animateTo(inEnd, tween(inEnd.toInt(), easing = LinearEasing))
        while (true) {
            delay(LOOP_PAUSE_MS)
            rollOut.animateTo(outEnd, tween(outEnd.toInt(), easing = LinearEasing))
            rollIn.snapTo(0f)
            rollOut.snapTo(0f)
            rollIn.animateTo(inEnd, tween(inEnd.toInt(), easing = LinearEasing))
        }
    }

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.96f else 1f, tween(120), label = "wrapped-pill-press")
    val fontSize = with(LocalDensity.current) { (height * 0.46f).toSp() }
    val ink = Color(0xFF141416)
    val style = TextStyle(fontSize = fontSize, fontWeight = FontWeight.W900, color = ink, lineHeight = fontSize)

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = press
                scaleY = press
            }
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(fill)
            .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(height / 2))
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onOpen)
            .semantics { contentDescription = "Open your Wrapped $year" }
            .clipToBounds()
            .padding(start = height * 0.42f, end = height * 0.28f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        glyphs.forEachIndexed { index, char ->
            val from = if (index % 2 == 0) -1f else 1f
            Text(
                text = char.toString(),
                style = style,
                maxLines = 1,
                modifier = Modifier.graphicsLayer {
                    val span = size.height + 4.dp.toPx()
                    val p = window(rollIn.value, index * GLYPH_STAGGER, GLYPH_MS)
                    val q = window(rollOut.value, index * OUT_STAGGER, OUT_MS)
                    translationY = from * span * (1f - backOut(p)) - from * span * q * q
                },
            )
        }
        Spacer(Modifier.width(height * 0.16f))
        Box(
            Modifier.graphicsLayer {
                val p = window(rollIn.value, glyphs.length * GLYPH_STAGGER + GLYPH_MS / 2, PLAY_MS)
                val q = window(rollOut.value, 0f, OUT_MS)
                val s = (0.6f + 0.4f * backOut(p)) * (1f - q)
                scaleX = s
                scaleY = s
                alpha = min(1f, p * 2f) * (1f - q)
            },
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(height * 0.58f),
            )
        }
    }
}

private fun window(t: Float, start: Float, duration: Float): Float =
    ((t - start) / duration).coerceIn(0f, 1f)

private fun backOut(x: Float): Float {
    val c1 = 1.9f
    val c3 = c1 + 1f
    val y = x - 1f
    return 1f + c3 * y * y * y + c1 * y * y
}

private const val HOME_SETTLE_MS = 900L
private const val GLYPH_STAGGER = 45f
private const val GLYPH_MS = 380f
private const val PLAY_MS = 300f
private const val OUT_STAGGER = 30f
private const val OUT_MS = 240f
private const val LOOP_PAUSE_MS = 5_000L
