package com.music.raaga.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.SamplingMode

internal enum class CoverMeltMode {
    SNAP,
    WARP,
    MIX,
}

internal data class CoverMeltSpec(
    val mode: CoverMeltMode,
    val durationMs: Int,
) {
    val mixUniform: Float get() = if (mode == CoverMeltMode.MIX) 1f else 0f
}

internal fun resolveCoverMeltSpec(
    mixing: Boolean,
    crossfadeSeconds: Int,
    reducedMotion: Boolean,
): CoverMeltSpec {
    if (reducedMotion) return CoverMeltSpec(CoverMeltMode.SNAP, durationMs = 0)
    return if (mixing) {
        val ms = (crossfadeSeconds.coerceAtLeast(2) * 1000).coerceIn(1_500, 8_000)
        CoverMeltSpec(CoverMeltMode.MIX, durationMs = ms)
    } else {
        CoverMeltSpec(CoverMeltMode.WARP, durationMs = 450)
    }
}

private const val CoverMeltSksl = """
uniform shader fromTex;
uniform shader toTex;
uniform float2 size;
uniform float2 fromSize;
uniform float2 toSize;
uniform float progress;
uniform float mixing;

float2 cropCoord(float2 p, float2 texSize) {
    float scale = max(size.x / max(texSize.x, 1.0), size.y / max(texSize.y, 1.0));
    float2 scaled = texSize * scale;
    float2 offset = (scaled - size) * 0.5;
    return (p + offset) / scale;
}

float hash(float2 p) {
    return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453);
}

float vnoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash(i);
    float b = hash(i + float2(1.0, 0.0));
    float c = hash(i + float2(0.0, 1.0));
    float d = hash(i + float2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

half4 main(float2 p) {
    float2 uv = p / max(size, float2(1.0));
    float2 d = uv - float2(0.5);
    float r = length(d);
    float swell = sin(progress * 3.14159265);
    float field = vnoise(uv * 3.6 + float2(progress * 1.15, -progress * 0.85)) * 0.65
                + vnoise(uv * 7.2 - float2(progress * 0.7, progress * 1.1)) * 0.35;

    float2 swirlDir = float2(-d.y, d.x) + d * 0.75;
    float warpStrength = mixing > 0.5 ? 0.045 : 0.095;
    float2 flow = (swirlDir + float2(field - 0.5, 0.5 - field) * 0.65) * swell * warpStrength * size;

    float front = mixing > 0.5
        ? ((uv.x * 0.45 + (1.0 - uv.y) * 0.55) * 0.72 + field * 0.28)
        : (r * 0.58 + field * 0.42);
    float edgeWidth = mixing > 0.5 ? 0.24 : 0.16;
    float sweep = progress * (1.0 + edgeWidth * 2.0) - edgeWidth;
    float blend = smoothstep(front - edgeWidth, front + edgeWidth, sweep);

    float2 fromP = clamp(p - flow * (1.0 - blend), float2(0.0), size);
    float2 toP = clamp(p + flow * blend * 0.7, float2(0.0), size);

    half4 ca = fromTex.eval(cropCoord(fromP, fromSize));
    half4 cb = toTex.eval(cropCoord(toP, toSize));
    float crest = clamp(1.0 - abs(blend - 0.5) * 3.4, 0.0, 1.0) * swell;
    half4 mixed = mix(ca, cb, half(blend));
    mixed.rgb += mixed.rgb * half(crest * (mixing > 0.5 ? 0.14 : 0.22));
    return half4(clamp(mixed.rgb, half3(0.0), half3(1.0)), half(max(ca.a, cb.a)));
}
"""

private val coverMeltEffect: RuntimeEffect? by lazy {
    runCatching { RuntimeEffect.makeForShader(CoverMeltSksl) }.getOrNull()
}

private class ActiveCoverMelt(
    val from: Image,
    val to: Image,
    val mixing: Boolean,
) {
    val progress = Animatable(0f)

    fun close() {
        runCatching { from.close() }
        runCatching { to.close() }
    }
}

/**
 * Renders a transient fluid SkSL cover transition when [url] changes from the previously
 * settled artwork, then releases both Skia [Image]s immediately so idle playback keeps 0 MB.
 */
@Composable
internal fun DesktopCoverMeltOverlay(
    url: String?,
    maxPx: Int = 512,
    mixing: Boolean = false,
    crossfadeSeconds: Int = 4,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var settledUrl by remember { mutableStateOf(url) }
    var activeMelt by remember { mutableStateOf<ActiveCoverMelt?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            activeMelt?.close()
            activeMelt = null
        }
    }

    LaunchedEffect(url) {
        val nextUrl = url?.takeIf(String::isNotBlank)
        val prevUrl = settledUrl?.takeIf(String::isNotBlank)
        if (nextUrl == prevUrl) {
            settledUrl = url
            return@LaunchedEffect
        }
        settledUrl = url
        if (prevUrl == null || nextUrl == null) {
            activeMelt?.close()
            activeMelt = null
            return@LaunchedEffect
        }
        val spec = resolveCoverMeltSpec(
            mixing = mixing,
            crossfadeSeconds = crossfadeSeconds,
            reducedMotion = reducedMotion,
        )
        if (spec.mode == CoverMeltMode.SNAP || spec.durationMs <= 0) {
            activeMelt?.close()
            activeMelt = null
            return@LaunchedEffect
        }
        val effect = coverMeltEffect ?: return@LaunchedEffect
        var fromImg: Image? = null
        var toImg: Image? = null
        var state: ActiveCoverMelt? = null
        try {
            val clampedPx = maxPx.coerceIn(64, 512)
            val fromBmp = DesktopArtworkCache.load(prevUrl, clampedPx) ?: return@LaunchedEffect
            val toBmp = DesktopArtworkCache.load(nextUrl, clampedPx) ?: return@LaunchedEffect
            fromImg = Image.makeFromBitmap(fromBmp.asSkiaBitmap())
            toImg = Image.makeFromBitmap(toBmp.asSkiaBitmap())
            activeMelt?.close()
            val next = ActiveCoverMelt(fromImg, toImg, mixing = spec.mode == CoverMeltMode.MIX)
            fromImg = null
            toImg = null
            state = next
            activeMelt = next
            next.progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = spec.durationMs,
                    easing = if (next.mixing) LinearOutSlowInEasing else FastOutSlowInEasing,
                ),
            )
        } finally {
            if (activeMelt === state) activeMelt = null
            state?.close()
            runCatching { fromImg?.close() }
            runCatching { toImg?.close() }
        }
    }

    val current = activeMelt ?: return
    val effect = coverMeltEffect ?: return
    val p = current.progress.value
    Canvas(modifier) {
        if (size.width < 1f || size.height < 1f) return@Canvas
        val fromShader = current.from.makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR)
        val toShader = current.to.makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR)
        val shader = runCatching {
            RuntimeShaderBuilder(effect).apply {
                child("fromTex", fromShader)
                child("toTex", toShader)
                uniform("size", size.width, size.height)
                uniform("fromSize", current.from.width.toFloat(), current.from.height.toFloat())
                uniform("toSize", current.to.width.toFloat(), current.to.height.toFloat())
                uniform("progress", p.coerceIn(0f, 1f))
                uniform("mixing", if (current.mixing) 1f else 0f)
            }.makeShader()
        }.getOrNull()
        try {
            if (shader != null) {
                drawIntoCanvas { canvas ->
                    Paint().use { paint ->
                        paint.shader = shader
                        canvas.nativeCanvas.drawRect(Rect.makeWH(size.width, size.height), paint)
                    }
                }
            }
        } finally {
            runCatching { shader?.close() }
            runCatching { fromShader.close() }
            runCatching { toShader.close() }
        }
    }
}
