package com.music.raaga.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.raaga.data.model.CARD_ART_PX
import com.music.raaga.ui.graphics.ColorUtils
import com.music.raaga.ui.player.PlayerPlatform

/**
 * The cover's own colours prepared for a progress track.
 *
 * The gradient is anchored across the entire bar width rather than stretched inside the
 * played segment, so playback progressively uncovers the album artwork's palette.
 */
class CoverInk internal constructor(
    private val stops: List<State<Color>>,
) {
    /** Anchored horizontal brush across [width], modulated by [alpha]. */
    fun brush(width: Float, alpha: Float = 1f): Brush {
        val colors = stops.map { state ->
            val color = state.value
            if (alpha >= 0.999f) color else color.copy(alpha = (color.alpha * alpha).coerceIn(0f, 1f))
        }
        return Brush.horizontalGradient(
            colors = colors,
            startX = 0f,
            endX = width.coerceAtLeast(1f),
        )
    }

    /** Trailing colour of the gradient (useful for the thumb indicator). */
    val trailingColor: Color get() = stops.last().value
}

/**
 * Derives a smooth 3-stop gradient from the current track's cached artwork seed, or null
 * when disabled.
 */
@Composable
fun rememberCoverInk(
    imageUrl: String?,
    plain: Color,
    enabled: Boolean = true,
    onDark: Boolean = true,
    artPx: Int = CARD_ART_PX,
): CoverInk? {
    if (!enabled) return null
    val reduceAnimation by PlayerPlatform.host.settings.reduceAnimation.collectAsStateWithLifecycle()
    val seedColors = rememberArtworkSeedColors(imageUrl = imageUrl, artPx = artPx)
    val wanted = remember(seedColors, plain, onDark) {
        coverInkStops(seedColors, onDark) ?: List(3) { plain }
    }
    val spec: AnimationSpec<Color> = if (reduceAnimation) snap() else tween(COVER_INK_FADE_MS)
    val animatedStops = wanted.mapIndexed { index, target ->
        animateColorAsState(targetValue = target, animationSpec = spec, label = "coverInk_$index")
    }
    return remember { CoverInk(animatedStops) }
}

/** Three readable gradient stops expanded from however many seed swatches the cover supplied. */
internal fun coverInkStops(cover: List<Color>, onDark: Boolean): List<Color>? {
    if (cover.isEmpty()) return null
    val edge = if (onDark) Color.White else Color.Black
    val distinct = ArrayList<Color>(3)
    for (candidate in cover) {
        if (distinct.none { colorDistance(it, candidate) < MIN_DISTINCT_DISTANCE }) {
            distinct.add(candidate)
        }
    }
    val raw = when (distinct.size) {
        0 -> return null
        1 -> listOf(
            distinct[0],
            lerp(distinct[0], edge, 0.25f),
            lerp(distinct[0], edge, 0.50f),
        )
        2 -> listOf(
            distinct[0],
            lerp(distinct[0], distinct[1], 0.50f),
            distinct[1],
        )
        else -> distinct.take(3)
    }
    return raw.map { readableCoverColor(it, onDark) }
}

/**
 * Adjusts brightness in HSB space before blending toward neutral so dark covers lift along
 * their own hue instead of desaturating into mud.
 */
internal fun readableCoverColor(color: Color, onDark: Boolean): Color {
    val hsb = rgbToHsb(color.red, color.green, color.blue)
    val hue = hsb[0]
    var saturation = hsb[1]
    var brightness = if (onDark) maxOf(hsb[2], MIN_DARK_GROUND_BRIGHTNESS) else hsb[2]
    var current = hsbToColor(hue, saturation, brightness)
    repeat(READABLE_STEPS) {
        val lum = ColorUtils.calculateLuminance(current.toArgb())
        if (if (onDark) lum >= MIN_LUMINANCE_ON_DARK else lum <= MAX_LUMINANCE_ON_LIGHT) {
            return current
        }
        if (onDark) saturation *= STEP_DECAY else brightness *= STEP_DECAY
        current = hsbToColor(hue, saturation, brightness)
    }
    return current
}

private fun colorDistance(a: Color, b: Color): Float {
    val dr = a.red - b.red
    val dg = a.green - b.green
    val db = a.blue - b.blue
    return dr * dr + dg * dg + db * db
}

private fun rgbToHsb(r: Float, g: Float, b: Float): FloatArray {
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    val brightness = max
    val saturation = if (max <= 0f) 0f else delta / max
    var hue = 0f
    if (delta > 0f) {
        hue = when (max) {
            r -> (g - b) / delta
            g -> 2f + (b - r) / delta
            else -> 4f + (r - g) / delta
        } / 6f
        if (hue < 0f) hue += 1f
    }
    return floatArrayOf(hue, saturation.coerceIn(0f, 1f), brightness.coerceIn(0f, 1f))
}

private fun hsbToColor(hue: Float, saturation: Float, brightness: Float): Color {
    if (saturation <= 0f) return Color(brightness, brightness, brightness, 1f)
    val h = (hue - kotlin.math.floor(hue.toDouble()).toFloat()) * 6f
    val f = h - kotlin.math.floor(h.toDouble()).toFloat()
    val p = brightness * (1f - saturation)
    val q = brightness * (1f - saturation * f)
    val t = brightness * (1f - saturation * (1f - f))
    return when (h.toInt()) {
        0 -> Color(brightness, t, p, 1f)
        1 -> Color(q, brightness, p, 1f)
        2 -> Color(p, brightness, t, 1f)
        3 -> Color(p, q, brightness, 1f)
        4 -> Color(t, p, brightness, 1f)
        else -> Color(brightness, p, q, 1f)
    }
}

private const val COVER_INK_FADE_MS = 700
private const val MIN_DISTINCT_DISTANCE = 0.025f
private const val MIN_DARK_GROUND_BRIGHTNESS = 0.94f
private const val MIN_LUMINANCE_ON_DARK = 0.27
private const val MAX_LUMINANCE_ON_LIGHT = 0.26
private const val STEP_DECAY = 0.95f
private const val READABLE_STEPS = 40
