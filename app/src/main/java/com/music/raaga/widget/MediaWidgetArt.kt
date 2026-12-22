package com.music.raaga.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.LruCache
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.music.raaga.data.model.CARD_ART_PX
import com.music.raaga.data.model.HEADER_ART_PX
import com.music.raaga.data.model.NOTIFICATION_ART_PX
import com.music.raaga.data.model.PLAYER_ART_MEMORY_CACHE_KEY_EXTRA
import com.music.raaga.data.model.PLAYER_ART_PX
import com.music.raaga.data.model.ROW_ART_PX
import com.music.raaga.data.model.artworkAt
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The single image a widget draws: the album cover, filling it edge to edge,
 * with its bottom dissolving into a blur for the transport to sit on.
 *
 * All of it is baked into one bitmap because a widget cannot blur anything at
 * runtime — [android.widget.RemoteViews] has no RenderEffect, no Haze, no
 * shaders, and no way to reach a view's render node. So the effect the app gets
 * live from
 * [BottomFadeBlur][com.music.raaga.ui.components.BottomFadeBlur] has to be
 * drawn here instead, once per track, on the CPU.
 *
 * That component is also where the shape of it comes from, and it is worth
 * repeating its two findings because they are the whole difference between a
 * blur that reads as artwork dissolving and one that reads as a panel stuck over
 * a picture:
 *
 *  - The blur has to **ramp in over a region far taller than the bar it serves**
 *    (180dp of fade for a bar a fraction of that), and spend most of that run
 *    too faint to notice. The long invisible lead-in is what hides the line
 *    where the effect begins. Here that is [BLUR_REGION_SCALE].
 *  - It has to **stop short of full**, because a blur has nothing to sample past
 *    the edge of its own layer, so the harder it is pushed at that edge the more
 *    of what is left is flat colour rather than blurred content — and flat
 *    colour at the bottom of the artwork is exactly the band being avoided.
 *    Here that is the cap on [BLUR_SIGMAS].
 *
 * The ramp is four progressively blurrier copies of the bottom of the cover,
 * drawn back over it softest-first, each masked by a vertical alpha gradient
 * starting lower than the last — which adds up to a blur that accelerates
 * downwards. Each copy is a separable box blur ([blurInPlace]) run on a
 * quarter-ish-scale working image and sampled back up.
 *
 * The strengths cannot come from the downscale itself — from a mip pyramid, the
 * obvious cheap trick. Halving does average each 2×2 block, so a mip really is
 * blurred, but it holds one *sample* per block, and reconstructing a full-size
 * image from samples that far apart is bilinear interpolation between them: at
 * the strengths a band this size needs, the last mip is a handful of pixels
 * across and what lands on screen is its grid, as big soft rectangles. Blurring
 * *after* the downscale instead is what avoids that — it leaves the working
 * image with no detail finer than its own pixels, which is precisely the
 * condition under which sampling back up adds nothing visible.
 */
internal object MediaWidgetArt {

    /**
     * Draws the widget's artwork at exactly [widthPx] × [heightPx].
     *
     * [bandPx] is the height of the transport strip the layout will lay over the
     * result — the blur is sized from it, so the two stay locked together. See
     * `@dimen/widget_band_compact`.
     *
     * [key] identifies the track this is for, and is what the composite is
     * remembered under. Pass null only when there is nothing to remember (no
     * track at all), so the placeholder isn't cached under a shared name.
     */
    suspend fun render(
        context: Context,
        artworkUrl: String?,
        widthPx: Int,
        heightPx: Int,
        bandPx: Int,
        key: String?,
        cornerRadiusPx: Float,
    ): Bitmap {
        peek(key, widthPx, heightPx, bandPx)?.let { return it }
        val cacheKey = key?.let { cacheKey(it, widthPx, heightPx, bandPx) }

        val cover = if (isCoolingOff(key)) null else loadArtwork(context, artworkUrl, maxOf(widthPx, heightPx))
        // A cover that was asked for and didn't arrive is a failure, not an
        // answer. The composite is still drawn — the caller has a widget to
        // fill either way — but it must not be remembered, or one dropped
        // connection would pin the placeholder to this track for as long as the
        // process lives and no amount of reconnecting would shift it. See the
        // `put` at the end.
        val failed = cover == null && !artworkUrl.isNullOrBlank()
        if (failed && key != null) failures[key] = SystemClock.elapsedRealtime()
        val composed = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(composed)
        if (cover != null) canvas.fillCentreCropped(cover) else canvas.fillPlaceholder()

        // Taller than the band, so the ramp has room to start invisibly above
        // it — but never taller than the widget. On two cells the band is more
        // than half the height and this clamp binds, which is fine: the ramp's
        // first stop is a quarter of the way down and the artwork above it is
        // untouched.
        val blurRegion = (bandPx * BLUR_REGION_SCALE).coerceIn(1, heightPx)
        canvas.blurBottom(composed, blurRegion, bandPx)
        canvas.scrimBottom(bandPx)

        val rounded = composed.withRoundedCorners(cornerRadiusPx)
        composed.recycle()
        if (!failed) cacheKey?.let { composites.put(it, rounded) }
        return rounded
    }

    /**
     * The composite for these arguments if it has already been drawn, without
     * drawing it if it hasn't.
     *
     * Lets a provider find out, on the thread it was called on, whether it can
     * push a finished widget in one go. Without it every update would have to
     * push the controls first and the artwork second, and the gap between the
     * two shows: a play/pause tap — which changes one glyph and nothing else —
     * would blink the cover away and back again.
     */
    fun peek(key: String?, widthPx: Int, heightPx: Int, bandPx: Int): Bitmap? =
        key?.let { composites[cacheKey(it, widthPx, heightPx, bandPx)] }?.takeIf { !it.isRecycled }

    /**
     * The cover cut to a [sizePx] circle, for the 4×1 widget.
     *
     * Cut here rather than by the host, because clipping a RemoteViews image to
     * its outline only exists from API 31. Null when there is no picture to
     * draw, so the layout's own placeholder disc shows instead. Shares the
     * failure cool-off and the cache with [render], under a key of its own.
     */
    suspend fun circle(context: Context, artworkUrl: String?, sizePx: Int, key: String): Bitmap? {
        peekCircle(key, sizePx)?.let { return it }
        if (isCoolingOff(key)) return null
        val cover = loadArtwork(context, artworkUrl, sizePx)
        if (cover == null) {
            if (!artworkUrl.isNullOrBlank()) failures[key] = SystemClock.elapsedRealtime()
            return null
        }
        val square = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        Canvas(square).fillCentreCropped(cover)
        val round = square.withRoundedCorners(sizePx / 2f)
        square.recycle()
        composites.put(circleKey(key, sizePx), round)
        return round
    }

    /** [circle]'s result if it has already been drawn. @see peek */
    fun peekCircle(key: String, sizePx: Int): Bitmap? =
        composites[circleKey(key, sizePx)]?.takeIf { !it.isRecycled }

    private fun circleKey(key: String, sizePx: Int) = "circle|$key|$sizePx"

    /**
     * The 4×1 widget's body: the cover filling a [widthPx] × [heightPx] capsule,
     * blurred until only its colours are left and darkened just enough for white
     * text — the backdrop the player's lyrics and queue stand on
     * ([ArtworkMeshBackdrop][com.music.raaga.ui.player.ArtworkMeshBackdrop]),
     * cut to the widget's shape.
     *
     * The blur runs on a working image a few dozen pixels across and is drawn
     * back up. That is the soft-rectangle trap [blurBottom] warns about only
     * when the working image still has detail finer than its pixels; blurred
     * this hard it has none, so sampling it up is invisible. Null key or a
     * failed cover gives the placeholder gradient, uncached.
     */
    suspend fun pill(context: Context, artworkUrl: String?, widthPx: Int, heightPx: Int, key: String?): Bitmap {
        key?.let { peekPill(it, widthPx, heightPx) }?.let { return it }
        val cover = if (key == null || isCoolingOff(key)) null else loadArtwork(context, artworkUrl, ROW_ART_PX)
        val failed = cover == null && !artworkUrl.isNullOrBlank()
        if (failed && key != null) failures[key] = SystemClock.elapsedRealtime()

        val composed = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(composed)
        if (cover == null) {
            canvas.fillPlaceholder()
        } else {
            val workW = PILL_WORKING_WIDTH_PX
            val workH = (workW * heightPx / widthPx.coerceAtLeast(1)).coerceAtLeast(4)
            // Cropped at 4× the working size and halved down, so the reduction
            // averages the whole cover rather than sampling a sparse grid of it.
            val crop = Bitmap.createBitmap(workW * 4, workH * 4, Bitmap.Config.ARGB_8888)
            Canvas(crop).fillCentreCropped(cover)
            val small = crop.halvedTo(workH.toFloat())
            if (small !== crop) crop.recycle()
            val w = small.width
            val h = small.height
            val pixels = IntArray(w * h)
            small.getPixels(pixels, 0, w, 0, 0, w, h)
            blurInPlace(pixels, IntArray(pixels.size), w, h, (w * PILL_BLUR_FRACTION).roundToInt().coerceAtLeast(1))
            small.setPixels(pixels, 0, w, 0, 0, w, h)
            canvas.drawBitmap(
                small,
                Rect(0, 0, w, h),
                Rect(0, 0, widthPx, heightPx),
                Paint().apply { isFilterBitmap = true },
            )
            small.recycle()
        }
        // Heavier than the player's 6–30%: that backdrop carries large type,
        // this one a 16sp title and thin glyphs, over sleeves that can be white.
        canvas.drawRect(
            0f,
            0f,
            widthPx.toFloat(),
            heightPx.toFloat(),
            Paint().apply {
                shader = LinearGradient(
                    0f, 0f, 0f, heightPx.toFloat(),
                    0x40000000, 0x70000000, Shader.TileMode.CLAMP,
                )
            },
        )

        // A little of the wallpaper through it too, so the capsule sits on
        // the home screen rather than being pasted over it.
        val rounded = composed.withRoundedCorners(heightPx / 2f, PILL_ALPHA)
        composed.recycle()
        if (!failed && key != null) composites.put(pillKey(key, widthPx, heightPx), rounded)
        return rounded
    }

    /** [pill]'s result if it has already been drawn. @see peek */
    fun peekPill(key: String, widthPx: Int, heightPx: Int): Bitmap? =
        composites[pillKey(key, widthPx, heightPx)]?.takeIf { !it.isRecycled }

    private fun pillKey(key: String, widthPx: Int, heightPx: Int) = "pill|$key|$widthPx|$heightPx"

    internal data class DashboardSurface(
        val bitmap: Bitmap,
        val backgroundColor: Int,
        val inkColor: Int,
    )

    /**
     * Spotify-style 4×2 dashboard card backdrop: extracts a muted dominant hue
     * from the album artwork (clamped to WCAG-safe luminance so white text and
     * the cream play/logo discs stay crisp on every cover), with an almost
     * imperceptible vertical tone shift and clean rounded corners.
     */
    suspend fun dashboardSurface(
        context: Context,
        artworkUrl: String?,
        widthPx: Int,
        heightPx: Int,
        key: String?,
        cornerRadiusPx: Float,
    ): DashboardSurface {
        key?.let { peekDashboardSurface(it, widthPx, heightPx) }?.let { return it }
        val cover = if (key == null || isCoolingOff(key)) null else loadArtwork(context, artworkUrl, ROW_ART_PX)
        val failed = cover == null && !artworkUrl.isNullOrBlank()
        if (failed && key != null) failures[key] = SystemClock.elapsedRealtime()

        val (bgColor, inkColor) = if (cover != null) {
            val sampleW = 24
            val sampleH = 24
            val tiny = Bitmap.createScaledBitmap(cover, sampleW, sampleH, true)
            val pixels = IntArray(sampleW * sampleH)
            tiny.getPixels(pixels, 0, sampleW, 0, 0, sampleW, sampleH)
            if (tiny !== cover) tiny.recycle()
            extractSpotifyPalette(pixels)
        } else {
            DEFAULT_DASH_BG to DEFAULT_DASH_INK
        }

        val composed = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(composed)
        val topTint = blendTowardsWhite(bgColor, 0.045f)
        val bottomTint = blendTowardsBlack(bgColor, 0.05f)
        canvas.drawRect(
            0f,
            0f,
            widthPx.toFloat(),
            heightPx.toFloat(),
            Paint().apply {
                shader = LinearGradient(
                    0f, 0f, 0f, heightPx.toFloat(),
                    topTint,
                    bottomTint,
                    Shader.TileMode.CLAMP,
                )
            },
        )

        val rounded = composed.withRoundedCorners(cornerRadiusPx)
        composed.recycle()
        if (!failed && key != null) {
            val cacheKey = dashBgKey(key, widthPx, heightPx)
            composites.put(cacheKey, rounded)
            dashboardColors[cacheKey] = bgColor to inkColor
        }
        return DashboardSurface(rounded, bgColor, inkColor)
    }

    fun peekDashboardSurface(key: String, widthPx: Int, heightPx: Int): DashboardSurface? {
        val cacheKey = dashBgKey(key, widthPx, heightPx)
        val bitmap = composites[cacheKey]?.takeIf { !it.isRecycled } ?: return null
        val colors = dashboardColors[cacheKey] ?: (DEFAULT_DASH_BG to DEFAULT_DASH_INK)
        return DashboardSurface(bitmap, colors.first, colors.second)
    }

    private fun dashBgKey(key: String, widthPx: Int, heightPx: Int) = "dashbg3|$key|$widthPx|$heightPx"

    /**
     * Centre-cropped rounded square bitmap for the dashboard cover and its five
     * shortcut tiles, with optional hairline lift rim and active-playlist cream ring.
     */
    suspend fun roundedSquare(
        context: Context,
        artworkUrl: String?,
        sizePx: Int,
        cornerRadiusPx: Float,
        key: String,
        densityPx: Float = 0f,
        isActive: Boolean = false,
        drawLiftStroke: Boolean = false,
    ): Bitmap? = roundedRect(
        context = context,
        artworkUrl = artworkUrl,
        widthPx = sizePx,
        heightPx = sizePx,
        cornerRadiusPx = cornerRadiusPx,
        key = key,
        densityPx = densityPx,
        isActive = isActive,
        drawLiftStroke = drawLiftStroke,
    )

    fun peekRoundedSquare(
        key: String,
        sizePx: Int,
        cornerRadiusPx: Float,
        isActive: Boolean = false,
        drawLiftStroke: Boolean = false,
    ): Bitmap? = peekRoundedRect(key, sizePx, sizePx, cornerRadiusPx, isActive, drawLiftStroke)

    /**
     * Centre-cropped rounded rectangle bitmap with crisp uniform corner radii,
     * subtle lift border so dark artwork stands off the card, and an optional
     * cream ring highlighting the currently playing playlist shortcut.
     */
    suspend fun roundedRect(
        context: Context,
        artworkUrl: String?,
        widthPx: Int,
        heightPx: Int,
        cornerRadiusPx: Float,
        key: String,
        densityPx: Float = 0f,
        isActive: Boolean = false,
        drawLiftStroke: Boolean = false,
    ): Bitmap? {
        peekRoundedRect(key, widthPx, heightPx, cornerRadiusPx, isActive, drawLiftStroke)?.let { return it }
        if (artworkUrl.isNullOrBlank() || isCoolingOff(key)) return null
        val cover = loadArtwork(context, artworkUrl, maxOf(widthPx, heightPx))
        if (cover == null) {
            failures[key] = SystemClock.elapsedRealtime()
            return null
        }
        val w = widthPx.coerceAtLeast(1)
        val h = heightPx.coerceAtLeast(1)
        val rect = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(rect).fillCentreCropped(cover)
        val rounded = rect.withRoundedCorners(cornerRadiusPx)
        rect.recycle()

        if (isActive || drawLiftStroke) {
            val canvas = Canvas(rounded)
            val d = if (densityPx > 0f) densityPx else context.resources.displayMetrics.density
            if (isActive) {
                val stroke = (d * 2.4f).coerceAtLeast(3f)
                val inset = stroke / 2f
                canvas.drawRoundRect(
                    RectF(inset, inset, w - inset, h - inset),
                    (cornerRadiusPx - inset).coerceAtLeast(0f),
                    (cornerRadiusPx - inset).coerceAtLeast(0f),
                    Paint().apply {
                        isAntiAlias = true
                        style = Paint.Style.STROKE
                        strokeWidth = stroke
                        color = 0xFFF2F0E6.toInt()
                    },
                )
            } else {
                val stroke = (d * 0.8f).coerceAtLeast(1f)
                val inset = stroke / 2f
                canvas.drawRoundRect(
                    RectF(inset, inset, w - inset, h - inset),
                    (cornerRadiusPx - inset).coerceAtLeast(0f),
                    (cornerRadiusPx - inset).coerceAtLeast(0f),
                    Paint().apply {
                        isAntiAlias = true
                        style = Paint.Style.STROKE
                        strokeWidth = stroke
                        color = 0x33FFFFFF
                    },
                )
            }
        }
        composites.put(roundedRectKey(key, widthPx, heightPx, cornerRadiusPx, isActive, drawLiftStroke), rounded)
        return rounded
    }

    fun peekRoundedRect(
        key: String,
        widthPx: Int,
        heightPx: Int,
        cornerRadiusPx: Float,
        isActive: Boolean = false,
        drawLiftStroke: Boolean = false,
    ): Bitmap? = composites[roundedRectKey(key, widthPx, heightPx, cornerRadiusPx, isActive, drawLiftStroke)]
        ?.takeIf { !it.isRecycled }

    private fun roundedRectKey(
        key: String,
        widthPx: Int,
        heightPx: Int,
        cornerRadiusPx: Float,
        isActive: Boolean,
        drawLiftStroke: Boolean,
    ) = "rr|$key|$widthPx|$heightPx|${cornerRadiusPx.roundToInt()}|${if (isActive) 2 else if (drawLiftStroke) 1 else 0}"

    /** Drops every remembered composite — the last widget has just been removed. */
    fun clear() {
        composites.evictAll()
        dashboardColors.clear()
        failures.clear()
    }

    /**
     * Whether this cover failed recently enough that it isn't worth asking for
     * again yet.
     *
     * The counterweight to not caching failures. A widget redraws on every play
     * and every pause as well as on every track change, so a cover that is not
     * merely slow but genuinely gone — a dead URL, a source that has moved its
     * images — would otherwise be re-fetched, twice over with the fallback, on
     * every tap of the play button. Long enough that a jammed play/pause finger
     * costs one attempt; short enough that walking back into Wi-Fi fixes the
     * widget on the next thing that happens rather than on the next restart.
     */
    private fun isCoolingOff(key: String?): Boolean {
        val failedAt = key?.let { failures[it] } ?: return false
        val since = SystemClock.elapsedRealtime() - failedAt
        // Also the way back out: a clock that has gone backwards (elapsedRealtime
        // does not, but a stale entry from before a process restart would read
        // that way) must not read as "failed in the future" and cool off forever.
        if (since in 0 until FAILURE_COOLDOWN_MS) return true
        failures.remove(key)
        return false
    }

    private fun cacheKey(key: String, widthPx: Int, heightPx: Int, bandPx: Int) =
        "$key|$widthPx|$heightPx|$bandPx"

    // ---- artwork ----

    private suspend fun loadArtwork(context: Context, url: String?, longestSidePx: Int): Bitmap? {
        if (url.isNullOrBlank()) return null
        val px = artPxFor(longestSidePx)
        // Second choice, and only when the first misses: the size the media
        // session itself asked for. A widget wider than [NOTIFICATION_ART_PX]
        // lands on a rung above it, which is the right size to *draw* but not
        // one this track is guaranteed to already have on disk — so with no
        // network the correct size fails and the widget falls back to the
        // gradient while the notification, the player and the lock screen are
        // all showing the cover from cache. Asked for second rather than
        // first because on a phone it is an upscale, and one worth avoiding
        // whenever the better copy can actually be had.
        val fallbackPx = NOTIFICATION_ART_PX.takeIf { it != px }
        return load(context, url, px) ?: fallbackPx?.let { load(context, url, it) }
    }

    private suspend fun load(context: Context, url: String, px: Int): Bitmap? {
        val request = ImageRequest.Builder(context)
            // Through the app's own size ladder, so this shares a disk-cache
            // entry with the rows, cards, headers and player already drawing the
            // same cover instead of pulling a widget-sized copy of its own over
            // the wire. Local artwork (content://…/albumart/…) carries no size
            // hint and passes through untouched.
            .data(url.artworkAt(px) ?: url)
            .size(px)
            .apply {
                if (px == PLAYER_ART_PX) {
                    memoryCacheKeyExtra(PLAYER_ART_MEMORY_CACHE_KEY_EXTRA, px.toString())
                }
            }
            .allowHardware(false) // the blur below reads pixels
            .build()
        val result = runCatching { SingletonImageLoader.get(context).execute(request) }.getOrNull()
        return (result as? SuccessResult)?.image?.toBitmap()
    }

    /**
     * The smallest size in the app's existing artwork ladder that still covers a
     * widget this big.
     *
     * Deliberately not the widget's own pixel width. A size nothing else in the
     * app asks for is a cache entry nothing else in the app fills, so the widget
     * would fetch its own copy of every cover over the network; landing on one of
     * these means the artwork is usually already on disk — and for the playing
     * track, [NOTIFICATION_ART_PX] is the size the media session itself
     * requested, so it is certainly there. A 720px cover in an 860px-wide widget
     * is a 1.2× upscale that no one can see.
     *
     * [PLAYER_ART_PX] is on the ladder for exactly the same reason as the rest of
     * it, and it matters most at the top: a tablet-sized instance is wider than
     * every other rung, so without it the largest widgets were the ones certain
     * to fetch a size of their own. It is what the full player asks for, so a
     * widget that big now shares the player's copy instead.
     */
    private fun artPxFor(longestSidePx: Int): Int = when {
        longestSidePx <= ROW_ART_PX -> ROW_ART_PX
        longestSidePx <= CARD_ART_PX -> CARD_ART_PX
        longestSidePx <= NOTIFICATION_ART_PX -> NOTIFICATION_ART_PX
        longestSidePx <= HEADER_ART_PX -> HEADER_ART_PX
        else -> PLAYER_ART_PX
    }

    /** Fills the canvas with [src], cropped from its centre rather than squashed. */
    private fun Canvas.fillCentreCropped(src: Bitmap) {
        val scale = maxOf(width.toFloat() / src.width, height.toFloat() / src.height)
        val sampleW = (width / scale).coerceAtMost(src.width.toFloat())
        val sampleH = (height / scale).coerceAtMost(src.height.toFloat())
        val left = (src.width - sampleW) / 2f
        val top = (src.height - sampleH) / 2f
        drawBitmap(
            src,
            Rect(
                left.toInt(),
                top.toInt(),
                (left + sampleW).toInt(),
                (top + sampleH).toInt(),
            ),
            Rect(0, 0, width, height),
            Paint().apply { isFilterBitmap = true },
        )
    }

    /**
     * What stands in for a cover there isn't one of: a track with no artwork, a
     * fetch that failed, or nothing ever played.
     *
     * Run through the blur and scrim like real artwork rather than short-circuited
     * past them — one code path, and a gradient blurs to itself, so it costs
     * nothing to leave it in.
     */
    private fun Canvas.fillPlaceholder() {
        drawRect(
            0f,
            0f,
            width.toFloat(),
            height.toFloat(),
            Paint().apply {
                shader = LinearGradient(
                    0f, 0f, 0f, height.toFloat(),
                    intArrayOf(0xFF2E3446.toInt(), 0xFF1B2130.toInt(), 0xFF07090E.toInt()),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )
    }

    // ---- the blur ----

    /**
     * Blurs the bottom [regionPx] of [source], accelerating downwards.
     *
     * [source] must be the bitmap this canvas draws into: the working image is
     * built from what has already been drawn, and then drawn back over it.
     *
     * [bandPx] is what the strengths are measured against, rather than the region
     * they are spread over. The band is a fixed height in dp, so a blur sized
     * from it looks the same on every widget; sized from the region it would
     * weaken on exactly the small widget where the region had to be clamped and
     * the blur matters most.
     */
    private fun Canvas.blurBottom(source: Bitmap, regionPx: Int, bandPx: Int) {
        val top = source.height - regionPx
        val region = runCatching {
            Bitmap.createBitmap(source, 0, top, source.width, regionPx)
        }.getOrNull() ?: return

        // Blurring at full size would be several hundred thousand pixels per
        // pass for detail that is about to be thrown away regardless. Halved
        // first, every radius below is a quarter of the work per halving and
        // covers four times as much of the picture.
        //
        // How far down is set by the *weakest* level, not by a fixed size: what
        // makes sampling the result back up invisible is that it holds no detail
        // finer than its own pixels, and that is only true of a level whose blur
        // is at least a pixel or so wide. Halve past that and the mildest level
        // is a sharp thumbnail stretched over the widget — which is the blocky
        // bilinear grid this whole approach exists to avoid, showing up in the
        // one band where that level is the only one drawn.
        val floorPx = regionPx * MIN_WORKING_SIGMA / (BLUR_SIGMAS.first() * bandPx)
        val small = region.halvedTo(floorPx)
        val w = small.width
        val h = small.height
        val pixels = IntArray(w * h)
        if (w >= 2 && h >= 2) small.getPixels(pixels, 0, w, 0, 0, w, h)
        if (small !== region) small.recycle()
        // Not if it came back as [source] itself — which `createBitmap` is
        // allowed to do when the subset is the whole bitmap, and which on a
        // two-cell widget it is. Recycling that would destroy the very bitmap
        // this canvas draws into.
        if (region !== source) region.recycle()
        if (w < 2 || h < 2) return

        // Real pixels to working ones. The two axes are scaled alike, so one
        // factor does for both.
        val toWorking = h.toFloat() / regionPx

        val scratch = IntArray(pixels.size)
        // One working bitmap for all four levels, refilled before each. Safe
        // because a canvas over a bitmap rasterises on the calling thread: the
        // draw below has finished reading these pixels before the next level
        // overwrites them.
        val level = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply { isFilterBitmap = true }

        var applied = 0f
        for (index in BLUR_SIGMAS.indices) {
            // Each level carries on from the last rather than starting over.
            // Blurs compose, and their sigmas add in quadrature, so reaching the
            // next strength costs only the difference — which is why four levels
            // are barely dearer than the strongest one alone.
            val target = BLUR_SIGMAS[index] * bandPx * toWorking
            val radius = boxRadiusFor(sqrt((target * target - applied * applied).coerceAtLeast(0f)))
            if (radius >= 1) {
                blurInPlace(pixels, scratch, w, h, radius)
                val step = sigmaOf(radius)
                applied = sqrt(applied * applied + step * step)
            }
            level.setPixels(pixels, 0, w, 0, 0, w, h)

            // Sampled up by the shader rather than scaled into a region-sized
            // bitmap first: four of those would be four full-size allocations
            // for images that are only ever read once.
            val soft = BitmapShader(level, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(
                    Matrix().apply {
                        setScale(
                            source.width.toFloat() / w,
                            regionPx.toFloat() / h,
                        )
                        postTranslate(0f, top.toFloat())
                    },
                )
            }
            // Where this level fades in. Only the gradient's alpha matters —
            // DST_IN keeps the blurred copy in proportion to it.
            val start = top + STOPS[index] * regionPx
            val end = top + (STOPS[index] + STOP_FEATHER).coerceAtMost(1f) * regionPx
            val mask = LinearGradient(
                0f, start, 0f, maxOf(end, start + 1f),
                Color.TRANSPARENT, Color.WHITE, Shader.TileMode.CLAMP,
            )
            paint.shader = ComposeShader(soft, mask, PorterDuff.Mode.DST_IN)
            drawRect(0f, top.toFloat(), source.width.toFloat(), source.height.toFloat(), paint)
        }
        level.recycle()
    }

    /**
     * [this] halved until another halving would take it below [target] pixels
     * tall — or [this] itself, if it is already that small.
     *
     * Halving is both the cheap way down and a real low-pass on the way: a
     * bilinear downscale by exactly two averages each 2×2 block. Dropping
     * straight to the target size in one step would still sample only 2×2, so
     * most of the picture would never be looked at and the result would alias —
     * which on a moving queue of covers is visible as the band flickering
     * between tracks that ought to look alike.
     */
    private fun Bitmap.halvedTo(target: Float): Bitmap {
        var current = this
        while (current.height / 2 >= target && current.width / 2 >= 2) {
            val next = Bitmap.createScaledBitmap(
                current,
                current.width / 2,
                current.height / 2,
                true,
            )
            if (current !== this) current.recycle()
            current = next
        }
        return current
    }

    /**
     * Blurs [pixels] in place, using [scratch] as the intermediate.
     *
     * A separable box filter run [BLUR_PASSES] times, which is the standard
     * cheap stand-in for a Gaussian — three passes are within a percent of one,
     * and this costs a handful of integer adds per pixel with no kernel to walk,
     * because each output reuses the previous window's sum.
     *
     * The source is opaque (it was cut out of the fully painted cover), so only
     * the three colour channels are carried through and alpha is written back
     * solid.
     */
    private fun blurInPlace(pixels: IntArray, scratch: IntArray, w: Int, h: Int, radius: Int) {
        val r = radius.coerceAtMost(maxOf(1, minOf(w, h) - 1))
        repeat(BLUR_PASSES) {
            boxPass(pixels, scratch, lines = h, lineStride = w, span = w, step = 1, radius = r)
            boxPass(scratch, pixels, lines = w, lineStride = 1, span = h, step = w, radius = r)
        }
    }

    /**
     * One box-filter pass from [src] to [dst], along whichever axis the strides
     * describe: rows are `lineStride = w, step = 1`, columns the reverse.
     */
    private fun boxPass(
        src: IntArray,
        dst: IntArray,
        lines: Int,
        lineStride: Int,
        span: Int,
        step: Int,
        radius: Int,
    ) {
        val window = radius * 2 + 1
        for (line in 0 until lines) {
            val base = line * lineStride
            var r = 0
            var g = 0
            var b = 0
            for (i in -radius..radius) {
                val c = src[base + i.coerceIn(0, span - 1) * step]
                r += (c shr 16) and 0xFF
                g += (c shr 8) and 0xFF
                b += c and 0xFF
            }
            for (i in 0 until span) {
                dst[base + i * step] =
                    OPAQUE or ((r / window) shl 16) or ((g / window) shl 8) or (b / window)
                // Slide the window on by one: drop what leaves the near end,
                // take what enters the far one. Both ends clamp, so the edges
                // hold their own colour instead of averaging in nothing and
                // darkening — a blur that fades to black at the bottom of the
                // artwork would be the band this whole thing exists to avoid.
                val gone = src[base + (i - radius).coerceIn(0, span - 1) * step]
                val come = src[base + (i + radius + 1).coerceIn(0, span - 1) * step]
                r += ((come shr 16) and 0xFF) - ((gone shr 16) and 0xFF)
                g += ((come shr 8) and 0xFF) - ((gone shr 8) and 0xFF)
                b += (come and 0xFF) - (gone and 0xFF)
            }
        }
    }

    /** The Gaussian sigma that [BLUR_PASSES] box passes of this radius add up to. */
    private fun sigmaOf(radius: Int): Float =
        sqrt(BLUR_PASSES * (radius.toFloat() * radius + radius) / 3f)

    /** [sigmaOf] backwards: the radius to pass to reach this sigma. */
    private fun boxRadiusFor(sigma: Float): Int =
        ((-1f + sqrt(1f + 12f * sigma * sigma / BLUR_PASSES)) / 2f).roundToInt()

    // ---- scrim and corners ----

    /**
     * The darkening under the transport.
     *
     * The blur is what makes the band belong to the artwork; this is what makes
     * the glyphs legible on top of it. Both are needed: blur alone leaves white
     * icons invisible over a pale sleeve, and a scrim alone is the hard-edged
     * panel being avoided. Weighted towards the very bottom so the artwork keeps
     * as much of its own brightness as it can.
     */
    private fun Canvas.scrimBottom(bandPx: Int) {
        val top = (height - bandPx * SCRIM_SCALE).coerceAtLeast(0f)
        drawRect(
            0f,
            top,
            width.toFloat(),
            height.toFloat(),
            Paint().apply {
                shader = LinearGradient(
                    0f, top, 0f, height.toFloat(),
                    intArrayOf(Color.TRANSPARENT, 0x40000000, 0xB8000000.toInt()),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )
    }

    /**
     * The same bitmap with its corners rounded off.
     *
     * A second bitmap rather than a mask applied in place: clearing the corners
     * of the original means either an un-antialiased `clipPath` or a
     * difference-of-paths draw in CLEAR mode, and both leave a visibly ragged
     * arc. Drawn through a shader instead, the round rect's own antialiasing
     * does the work.
     */
    private fun Bitmap.withRoundedCorners(radiusPx: Float, alpha: Int = 255): Bitmap {
        if (radiusPx <= 0f && alpha == 255) return this
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawRoundRect(
            RectF(0f, 0f, width.toFloat(), height.toFloat()),
            radiusPx,
            radiusPx,
            Paint().apply {
                isAntiAlias = true
                this.alpha = alpha
                shader = BitmapShader(this@withRoundedCorners, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            },
        )
        return out
    }

    // ---- tuning ----

    /**
     * How much taller than the transport band the blur runs. The band's own
     * height would put the start of the ramp exactly on the band's top edge,
     * which is a line; at twice it, the blur is already well established by the
     * time it reaches the buttons and still imperceptible where it begins.
     *
     * On a two-cell widget the band is more than half the height, so the region
     * hits the top of the widget and the ramp is compressed. That is the right
     * trade at that size — the alternative is a shorter ramp with a visible start.
     */
    private const val BLUR_REGION_SCALE = 2

    /**
     * The four blur strengths, as Gaussian sigmas in fractions of the transport
     * band's height — so they hold at any widget size rather than being tied to a
     * pixel count, and hold across the two layouts, whose bands differ.
     *
     * The top of the range is about a sixth of the band, some 10dp, which is
     * where `BottomFadeBlur` puts its own `PEAK`. Past roughly there a strip this
     * shape has more average than picture left in it and the bottom edge starts
     * reading as flat colour rather than as blurred artwork — the cap the class
     * comment refers to.
     */
    private val BLUR_SIGMAS = floatArrayOf(0.035f, 0.070f, 0.110f, 0.155f)

    /**
     * The least sigma, in working-image pixels, the mildest level is allowed to
     * come out at — and so how far [halvedTo] may go.
     *
     * A blur narrower than about this leaves detail in the working image finer
     * than its own pixels, and stretching that back over the widget is bilinear
     * interpolation between distant samples: the soft-rectangle grid. Above it
     * the level has nothing left to alias. Set with a little margin over 1, since
     * [boxRadiusFor] rounds and a radius that rounds to zero is no blur at all.
     */
    private const val MIN_WORKING_SIGMA = 1.6f

    /**
     * Box-filter passes per level. Three is where a box stops being
     * distinguishable from a Gaussian; two leaves faint straight-edged
     * shoulders around anything bright, which on album art means around every
     * highlight.
     */
    private const val BLUR_PASSES = 3

    /** Alpha channel for the opaque pixels [boxPass] writes. */
    private const val OPAQUE = 0xFF shl 24

    /**
     * Where each level of [BLUR_SIGMAS] begins, as a fraction of the blur
     * region.
     *
     * Front-loaded rather than evenly spread: the gaps narrow going down, so the
     * blur accelerates. At the top of the region there is nothing at all; by the
     * band's top edge the mildest level is fully in and the next is arriving; by
     * the glyphs the middle two are both fully in. Only the last few pixels of
     * the widget see the strongest.
     */
    private val STOPS = floatArrayOf(0.28f, 0.50f, 0.70f, 0.86f)

    /** How far below its stop a level takes to arrive in full. */
    private const val STOP_FEATHER = 0.26f

    /** [pill]'s opacity: mostly the blurred cover, with some wallpaper through it. */
    private const val PILL_ALPHA = 210

    /** Width of the working image [pill] blurs on. Height follows the capsule. */
    private const val PILL_WORKING_WIDTH_PX = 64

    /**
     * [pill]'s box radius as a fraction of the working width. At a tenth, three
     * passes spread each colour across about a third of the capsule — the sleeve
     * reads as its colours, not as a picture, like the player's backdrop.
     */
    private const val PILL_BLUR_FRACTION = 0.1f

    /**
     * Pure-Kotlin Spotify-style palette extractor returning `(cardBackground, darkInk)`.
     *
     * Prefers chromatic pixels via circular hue mean so warm reds near 0°/360°
     * never cancel to green, clamps saturation to a tasteful muted tone, and
     * adjusts brightness so WCAG relative luminance stays in `[0.075, 0.175]`
     * (keeping crisp white title/artist text legible even on bright sleeves).
     */
    internal fun extractSpotifyPalette(pixels: IntArray): Pair<Int, Int> {
        var sinSum = 0.0
        var cosSum = 0.0
        var satSum = 0.0
        var chromWeight = 0.0
        var allR = 0.0
        var allG = 0.0
        var allB = 0.0
        var allCount = 0

        val hsv = FloatArray(3)
        for (px in pixels) {
            val a = (px ushr 24) and 0xFF
            if (a < 128) continue
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            allR += r
            allG += g
            allB += b
            allCount++

            rgbToHsvPure(r, g, b, hsv)
            val s = hsv[1]
            val v = hsv[2]
            if (s >= 0.14f && v in 0.14f..0.95f) {
                val rad = Math.toRadians(hsv[0].toDouble())
                // Weight richer mid-tone pixels highest so deep shadows/white margins don't dominate.
                val midTone = 1f - kotlin.math.abs(v - 0.55f)
                val w = (s * 0.72f + midTone * 0.28f).toDouble().coerceAtLeast(0.05)
                sinSum += kotlin.math.sin(rad) * w
                cosSum += kotlin.math.cos(rad) * w
                satSum += s * w
                chromWeight += w
            }
        }
        if (allCount == 0) return DEFAULT_DASH_BG to DEFAULT_DASH_INK

        val hue: Float
        val sat: Float
        if (chromWeight > 0.35) {
            val angle = Math.toDegrees(kotlin.math.atan2(sinSum, cosSum)).toFloat()
            hue = if (angle < 0f) angle + 360f else angle
            sat = (satSum / chromWeight).toFloat().coerceIn(0.22f, 0.52f)
        } else {
            rgbToHsvPure(
                (allR / allCount).roundToInt(),
                (allG / allCount).roundToInt(),
                (allB / allCount).roundToInt(),
                hsv,
            )
            hue = hsv[0]
            sat = hsv[1].coerceIn(0.04f, 0.12f)
        }

        // Aim for Spotify's warm vibrant mid-tone card color (e.g. olive-gold ~#9E8B55),
        // keeping WCAG relative luminance in [0.09, 0.225] with soft text shadows for contrast.
        var value = 0.54f
        var bg = hsvToRgbPure(hue, sat, value)
        while (relativeLuminance(bg) > 0.225 && value > 0.22f) {
            value -= 0.02f
            bg = hsvToRgbPure(hue, sat, value)
        }
        while (relativeLuminance(bg) < 0.09 && value < 0.64f) {
            value += 0.02f
            bg = hsvToRgbPure(hue, sat, value)
        }
        val ink = hsvToRgbPure(hue, (sat * 1.05f).coerceAtMost(0.50f), 0.15f)
        return bg to ink
    }

    internal fun relativeLuminance(argb: Int): Double {
        fun linearize(channel: Int): Double {
            val c = channel / 255.0
            return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        val r = linearize((argb ushr 16) and 0xFF)
        val g = linearize((argb ushr 8) and 0xFF)
        val b = linearize(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun rgbToHsvPure(r: Int, g: Int, b: Int, out: FloatArray) {
        val rf = r / 255f
        val gf = g / 255f
        val bf = b / 255f
        val max = maxOf(rf, gf, bf)
        val min = minOf(rf, gf, bf)
        val d = max - min
        val h = when {
            d <= 1e-6f -> 0f
            max == rf -> 60f * (((gf - bf) / d + 6f) % 6f)
            max == gf -> 60f * ((bf - rf) / d + 2f)
            else -> 60f * ((rf - gf) / d + 4f)
        }
        out[0] = h
        out[1] = if (max <= 1e-6f) 0f else d / max
        out[2] = max
    }

    private fun hsvToRgbPure(h: Float, s: Float, v: Float): Int {
        val c = v * s
        val x = c * (1f - kotlin.math.abs(((h / 60f) % 2f) - 1f))
        val m = v - c
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun blendTowardsWhite(argb: Int, fraction: Float): Int {
        val r = (((argb ushr 16) and 0xFF) * (1f - fraction) + 255f * fraction).roundToInt().coerceIn(0, 255)
        val g = (((argb ushr 8) and 0xFF) * (1f - fraction) + 255f * fraction).roundToInt().coerceIn(0, 255)
        val b = ((argb and 0xFF) * (1f - fraction) + 255f * fraction).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun blendTowardsBlack(argb: Int, fraction: Float): Int {
        val r = (((argb ushr 16) and 0xFF) * (1f - fraction)).roundToInt().coerceIn(0, 255)
        val g = (((argb ushr 8) and 0xFF) * (1f - fraction)).roundToInt().coerceIn(0, 255)
        val b = ((argb and 0xFF) * (1f - fraction)).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private const val DEFAULT_DASH_BG = 0xFF42423D.toInt()
    private const val DEFAULT_DASH_INK = 0xFF1F1F1D.toInt()
    private val dashboardColors = ConcurrentHashMap<String, Pair<Int, Int>>()

    /** How far above the band the scrim starts, in bands. */
    private const val SCRIM_SCALE = 1.2f

    /**
     * Finished composites, by track and size.
     *
     * Worth keeping because most widget updates do not change the picture at
     * all: a play/pause tap swaps one glyph, and re-deriving the artwork for it
     * would mean a cover decode and four scaling passes to draw the identical
     * bitmap again. Sized for a handful of widgets' worth at phone resolutions.
     */
    private val composites = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    /** When each cover last failed to load. @see isCoolingOff */
    private val failures = ConcurrentHashMap<String, Long>()

    /** @see isCoolingOff */
    private const val FAILURE_COOLDOWN_MS = 30_000L
}
