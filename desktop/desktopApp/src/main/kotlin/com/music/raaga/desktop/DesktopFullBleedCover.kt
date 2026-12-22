package com.music.raaga.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Canvas as SkCanvas
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import kotlin.math.roundToInt

/**
 * Strictly bounded 720p full-bleed cover plates (Sharp + Soft blur) built off the UI thread ONLY
 * while the fullscreen player or Immersive Lyrics stage is visible. Keeping at most 1 entry
 * caps active GPU/native image memory at ~2.5 MB and leaves 0 MB allocated on Home/idle.
 */
internal object DesktopCoverPlates {
    const val PLATE_SIDE = 720
    const val SOFT_SIDE = 360
    const val PLATES_KEPT = 1

    internal data class PlatePair(
        val sharp: Image,
        val soft: Image,
    ) : AutoCloseable {
        override fun close() {
            runCatching { sharp.close() }
            runCatching { soft.close() }
        }
    }

    internal class PlateCache<T : AutoCloseable>(
        private val maxKept: Int = PLATES_KEPT,
    ) {
        private val entries = LinkedHashMap<String, T>(maxKept + 1, 0.75f, true)

        @Synchronized
        fun get(key: String): T? = entries[key]

        @Synchronized
        fun put(key: String, value: T) {
            entries.put(key, value)?.let { previous ->
                if (previous !== value) runCatching { previous.close() }
            }
            while (entries.size > maxKept) {
                val eldest = entries.entries.iterator().next()
                entries.remove(eldest.key)
                runCatching { eldest.value.close() }
            }
        }

        @Synchronized
        fun size(): Int = entries.size

        @Synchronized
        fun clear() {
            entries.values.forEach { runCatching { it.close() } }
            entries.clear()
        }
    }

    private val cache = PlateCache<PlatePair>(PLATES_KEPT)

    fun cached(url: String?): PlatePair? {
        val key = url?.takeIf(String::isNotBlank) ?: return null
        return cache.get(key)
    }

    suspend fun getOrBuild(url: String?): PlatePair? {
        val key = url?.takeIf(String::isNotBlank) ?: return null
        cache.get(key)?.let { return it }
        val bitmap = DesktopArtworkCache.load(key, PLATE_SIDE) ?: return null
        val pair = withContext(Dispatchers.Default) {
            buildPlatePair(bitmap.asSkiaBitmap())
        } ?: return null
        cache.put(key, pair)
        return pair
    }

    fun releaseAll() {
        cache.clear()
    }

    private fun buildPlatePair(source: org.jetbrains.skia.Bitmap): PlatePair? = runCatching {
        val srcImage = Image.makeFromBitmap(source)
        try {
            val sharp = scaleSquare(srcImage, PLATE_SIDE, blurSigma = 0f)
            val soft = scaleSquare(sharp, SOFT_SIDE, blurSigma = 26f)
            PlatePair(sharp = sharp, soft = soft)
        } finally {
            runCatching { srcImage.close() }
        }
    }.getOrNull()

    private fun scaleSquare(source: Image, side: Int, blurSigma: Float): Image {
        val surface = org.jetbrains.skia.Surface.makeRasterN32Premul(side, side)
        return try {
            val c: SkCanvas = surface.canvas
            val srcW = source.width.toFloat().coerceAtLeast(1f)
            val srcH = source.height.toFloat().coerceAtLeast(1f)
            val cropSide = minOf(srcW, srcH)
            val srcRect = Rect.makeXYWH((srcW - cropSide) / 2f, (srcH - cropSide) / 2f, cropSide, cropSide)
            val dstRect = Rect.makeWH(side.toFloat(), side.toFloat())
            Paint().use { paint ->
                if (blurSigma > 0f) {
                    paint.imageFilter = ImageFilter.makeBlur(blurSigma, blurSigma, FilterTileMode.CLAMP)
                }
                c.drawImageRect(
                    source,
                    srcRect,
                    dstRect,
                    FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR),
                    paint,
                    true,
                )
            }
            surface.makeImageSnapshot()
        } finally {
            surface.close()
        }
    }
}

private val StageSampling: SamplingMode = FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR)

@Composable
internal fun DesktopFullBleedStageBackdrop(
    artworkUrl: String?,
    modifier: Modifier = Modifier,
) {
    var pair by remember(artworkUrl) { mutableStateOf(DesktopCoverPlates.cached(artworkUrl)) }
    LaunchedEffect(artworkUrl) {
        pair = DesktopCoverPlates.getOrBuild(artworkUrl)
    }

    Box(modifier.background(Color(0xFF090A0D))) {
        val active = pair
        if (active != null) {
            Canvas(Modifier.fillMaxSize()) {
                drawIntoCanvas { canvas ->
                    val dst = Rect.makeWH(size.width, size.height)
                    // Center-crop fill while preserving aspect ratio
                    val srcW = active.sharp.width.toFloat()
                    val srcH = active.sharp.height.toFloat()
                    val scale = maxOf(size.width / srcW, size.height / srcH)
                    val cropW = size.width / scale
                    val cropH = size.height / scale
                    val src = Rect.makeXYWH((srcW - cropW) / 2f, (srcH - cropH) / 2f, cropW, cropH)

                    Paint().use { softPaint ->
                        softPaint.alpha = 210
                        canvas.nativeCanvas.drawImageRect(active.soft, src, dst, StageSampling, softPaint, true)
                    }
                    Paint().use { sharpPaint ->
                        sharpPaint.alpha = 185
                        canvas.nativeCanvas.drawImageRect(active.sharp, src, dst, StageSampling, sharpPaint, true)
                    }
                }
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.28f),
                        0.45f to Color.Black.copy(alpha = 0.20f),
                        1f to Color(0xFF07080B).copy(alpha = 0.78f),
                    ),
                )
            }
        }
    }
}

internal fun drawPlateImageCropped(
    canvas: org.jetbrains.skia.Canvas,
    image: Image,
    width: Float,
    height: Float,
    zoom: Float = 1f,
    shiftX: Float = 0f,
    shiftY: Float = 0f,
    alpha: Float = 1f,
) {
    if (width <= 1f || height <= 1f || alpha <= 0.005f) return
    val imgW = image.width.toFloat().coerceAtLeast(1f)
    val imgH = image.height.toFloat().coerceAtLeast(1f)
    val scale = maxOf(width / imgW, height / imgH) * zoom
    val drawW = imgW * scale
    val drawH = imgH * scale
    val left = (width - drawW) / 2f + shiftX
    val top = (height - drawH) / 2f + shiftY
    Paint().use { paint ->
        paint.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
        canvas.drawImageRect(
            image,
            Rect.makeWH(imgW, imgH),
            Rect.makeXYWH(left, top, drawW, drawH),
            StageSampling,
            paint,
            true,
        )
    }
}
