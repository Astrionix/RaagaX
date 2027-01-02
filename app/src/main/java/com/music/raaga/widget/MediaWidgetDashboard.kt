package com.music.raaga.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.music.raaga.MainActivity
import com.music.raaga.R
import com.music.raaga.playback.MusicLink
import com.music.raaga.playback.PlayerDeepLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Spotify-style 4×2 interactive home-screen dashboard widget for Raaga.
 *
 * Displays:
 * - Dynamic blurred liquid-glass backdrop derived from the playing artwork.
 * - Rounded album cover, song title, artist name, and top-right Raaga mark.
 * - Previous, Play/Pause, and Next controls wired directly to [MediaWidgetActions]
 *   (binds [PlaybackService][com.music.raaga.playback.PlaybackService] via MediaController
 *   without launching the app UI).
 * - Five quick playlist shortcuts along the bottom sourced from pinned,
 *   recently played, and cached library/local/Spotify playlists.
 */
class MediaWidgetDashboard : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            -> {
                val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return
                val ids = runCatching {
                    manager.getAppWidgetIds(ComponentName(context, MediaWidgetDashboard::class.java))
                }.getOrNull() ?: return
                if (ids.isNotEmpty()) renderAsync(context, ids)
            }
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        renderAsync(context, ids)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        id: Int,
        newOptions: Bundle?,
    ) {
        renderAsync(context, intArrayOf(id))
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        for (id in ids) {
            lastSurface.remove(id)
            lastCover.remove(id)
        }
    }

    override fun onDisabled(context: Context) {
        lastSurface.clear()
        lastCover.clear()
    }

    private fun renderAsync(context: Context, ids: IntArray) {
        val pending = goAsync()
        val app = context.applicationContext
        scope.launch {
            try {
                render(app, ids, SystemClock.elapsedRealtime() + BROADCAST_BUDGET_MS)
            } finally {
                runCatching { pending.finish() }
            }
        }
    }

    companion object {

        /** Redraws every placed 4×2 dashboard widget. Called from [MediaWidget.refresh]. */
        internal fun refresh(context: Context) {
            val app = context.applicationContext
            scope.launch {
                val manager = runCatching { AppWidgetManager.getInstance(app) }.getOrNull() ?: return@launch
                val ids = runCatching {
                    manager.getAppWidgetIds(ComponentName(app, MediaWidgetDashboard::class.java))
                }.getOrNull()
                if (ids == null || ids.isEmpty()) return@launch
                render(app, ids, deadline = null)
            }
        }

        private suspend fun render(
            context: Context,
            ids: IntArray,
            deadline: Long?,
        ) {
            val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return
            val snapshot = MediaWidgetSnapshot.load(context)
            val shortcuts = WidgetShortcuts.load(context)
            val resources = context.resources
            val coverRadiusPx = resources.getDimension(R.dimen.widget_dashboard_art_radius)
            val tileSizeHintDp = resources.getDimension(R.dimen.widget_dashboard_tile_size) / resources.displayMetrics.density
            val tileRadiusPx = resources.getDimension(R.dimen.widget_dashboard_tile_radius)
            val tileGapDp = resources.getDimension(R.dimen.widget_dashboard_tile_gap) / resources.displayMetrics.density
            val padHDp = resources.getDimension(R.dimen.widget_dashboard_padding_h) / resources.displayMetrics.density
            val maxCoverDp = resources.getDimension(R.dimen.widget_dashboard_art_size) / resources.displayMetrics.density
            val density = resources.displayMetrics.density
            val fontScale = resources.configuration.fontScale.coerceIn(0.85f, 1.4f)
            val artKey = snapshot.artworkUrl
            val activeCanonical = snapshot.sourceBrowseId?.let(::canonicalBrowseKey)

            for (id in ids) {
                val budget = when (deadline) {
                    null -> RENDER_TIMEOUT_MS
                    else -> minOf(RENDER_TIMEOUT_MS, deadline - SystemClock.elapsedRealtime())
                }
                if (budget <= 0L) return
                withTimeoutOrNull(budget) {
                    val size = measure(context, manager, id)
                    val metrics = DashboardWidgetLayout.compute(
                        widthDp = size.widthDp,
                        heightDp = size.heightDp,
                        padHDp = padHDp,
                        tileGapDp = tileGapDp,
                        fontScale = fontScale,
                        maxCoverDp = maxCoverDp,
                        maxTileDp = maxOf(tileSizeHintDp, 84f),
                    )
                    val coverSizePx = (metrics.coverDp * density).roundToInt().coerceAtLeast(1)
                    val tileSizePx = (metrics.tileDp * density).roundToInt().coerceAtLeast(1)
                    val cachedSurface = artKey?.let { MediaWidgetArt.peekDashboardSurface(it, size.widthPx, size.heightPx) }
                    val cachedCover = artKey?.let { MediaWidgetArt.peekRoundedSquare(it, coverSizePx, coverRadiusPx) }
                    val activeFlags = shortcuts.map { item ->
                        activeCanonical != null && canonicalBrowseKey(item.browseId) == activeCanonical
                    }
                    val cachedTiles = shortcuts.mapIndexed { idx, item ->
                        item.thumbnailUrl?.let {
                            MediaWidgetArt.peekRoundedSquare(
                                key = it,
                                sizePx = tileSizePx,
                                cornerRadiusPx = tileRadiusPx,
                                isActive = activeFlags[idx],
                                drawLiftStroke = true,
                            )
                        }
                    }

                    val previewCover = cachedCover ?: cachedCoverFor(id, artKey)
                    val previewSurface = if (artKey == null) {
                        lastSurface.remove(id)
                        lastCover.remove(id)
                        null
                    } else {
                        cachedSurface ?: lastSurface[id]
                    }
                    if (cachedSurface == null || cachedCover == null || cachedTiles.any { it == null }) {
                        manager.push(
                            id,
                            buildViews(
                                context = context,
                                snapshot = snapshot,
                                shortcuts = shortcuts,
                                surface = previewSurface,
                                cover = previewCover,
                                tiles = cachedTiles,
                                metrics = metrics,
                            ),
                        )
                    }

                    val surface = cachedSurface ?: MediaWidgetArt.dashboardSurface(
                        context = context,
                        artworkUrl = snapshot.artworkUrl,
                        widthPx = size.widthPx,
                        heightPx = size.heightPx,
                        key = artKey,
                        cornerRadiusPx = size.cornerRadiusPx,
                    )
                    val cover = cachedCover ?: artKey?.let {
                        MediaWidgetArt.roundedSquare(
                            context = context,
                            artworkUrl = it,
                            sizePx = coverSizePx,
                            cornerRadiusPx = coverRadiusPx,
                            key = it,
                        )
                    }
                    val tiles = shortcuts.mapIndexed { idx, item ->
                        cachedTiles.getOrNull(idx) ?: item.thumbnailUrl?.let { url ->
                            MediaWidgetArt.roundedSquare(
                                context = context,
                                artworkUrl = url,
                                sizePx = tileSizePx,
                                cornerRadiusPx = tileRadiusPx,
                                key = url,
                                densityPx = density,
                                isActive = activeFlags[idx],
                                drawLiftStroke = true,
                            )
                        }
                    }

                    lastSurface[id] = surface
                    if (artKey != null && cover != null) {
                        lastCover[id] = CachedCover(artKey, cover)
                    } else {
                        lastCover.remove(id)
                    }
                    manager.push(
                        id,
                        buildViews(
                            context = context,
                            snapshot = snapshot,
                            shortcuts = shortcuts,
                            surface = surface,
                            cover = cover,
                            tiles = tiles,
                            metrics = metrics,
                        ),
                    )
                }
            }
        }

        private fun buildViews(
            context: Context,
            snapshot: MediaWidgetSnapshot,
            shortcuts: List<WidgetShortcutItem>,
            surface: MediaWidgetArt.DashboardSurface?,
            cover: Bitmap?,
            tiles: List<Bitmap?>,
            metrics: DashboardWidgetLayout.Metrics,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_media_dashboard)
            val density = context.resources.displayMetrics.density
            val padHPx = context.resources.getDimensionPixelSize(R.dimen.widget_dashboard_padding_h)
            val padVPx = (metrics.padVDp * density).roundToInt().coerceAtLeast(0)
            val tileSizePx = (metrics.tileDp * density).roundToInt().coerceAtLeast(1)
            val playPadPx = (metrics.playDp * 0.18f * density).roundToInt().coerceAtLeast(1)

            views.setViewPadding(R.id.widget_content, padHPx, padVPx, padHPx, padVPx)
            views.setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_SP, metrics.titleSp)
            views.setTextViewTextSize(R.id.widget_artist, TypedValue.COMPLEX_UNIT_SP, metrics.artistSp)
            views.setViewPadding(R.id.widget_toggle, playPadPx, playPadPx, playPadPx, playPadPx)
            val coverSizePx = (metrics.coverDp * density).roundToInt().coerceAtLeast(1)
            views.setInt(R.id.widget_dash_cover, "setMaxWidth", coverSizePx)
            views.setInt(R.id.widget_dash_cover, "setMaxHeight", coverSizePx)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setViewLayoutWidth(R.id.widget_dash_cover, metrics.coverDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutHeight(R.id.widget_dash_cover, metrics.coverDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutWidth(R.id.widget_toggle, metrics.playDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutHeight(R.id.widget_toggle, metrics.playDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutWidth(R.id.widget_previous, metrics.skipDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutHeight(R.id.widget_previous, metrics.skipDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutWidth(R.id.widget_next, metrics.skipDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutHeight(R.id.widget_next, metrics.skipDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutWidth(R.id.widget_controls_gap_left, metrics.controlsGapDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutWidth(R.id.widget_controls_gap_right, metrics.controlsGapDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutMargin(R.id.widget_controls_row, RemoteViews.MARGIN_TOP, metrics.controlsMarginTopDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutMargin(R.id.widget_shortcut_row, RemoteViews.MARGIN_TOP, metrics.rowGapDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutWidth(R.id.widget_like, metrics.logoDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutHeight(R.id.widget_like, metrics.logoDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutWidth(R.id.widget_dash_logo, metrics.logoDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutHeight(R.id.widget_dash_logo, metrics.logoDp, TypedValue.COMPLEX_UNIT_DIP)
            } else {
                val topRowGapPx = (metrics.controlsMarginTopDp * density).roundToInt().coerceAtLeast(0)
                val rowGapPx = (metrics.rowGapDp * density).roundToInt().coerceAtLeast(0)
                val logoSizePx = (metrics.logoDp * density).roundToInt().coerceAtLeast(1)
                views.setViewPadding(R.id.widget_controls_row, 0, topRowGapPx, 0, 0)
                views.setViewPadding(R.id.widget_shortcut_row, 0, rowGapPx, 0, 0)
                views.setInt(R.id.widget_like, "setMaxWidth", logoSizePx)
                views.setInt(R.id.widget_like, "setMaxHeight", logoSizePx)
                views.setInt(R.id.widget_dash_logo, "setMaxWidth", logoSizePx)
                views.setInt(R.id.widget_dash_logo, "setMaxHeight", logoSizePx)
            }

            if (surface != null) {
                views.setImageViewBitmap(R.id.widget_dash_bg, surface.bitmap)
                views.setInt(R.id.widget_root, "setBackgroundResource", 0)
            } else {
                views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.widget_dashboard_background)
            }
            val inkColor = surface?.inkColor ?: DEFAULT_INK_COLOR
            views.setInt(R.id.widget_dash_logo, "setColorFilter", inkColor)
            views.setInt(R.id.widget_toggle, "setColorFilter", inkColor)
            if (snapshot.hasTrack && snapshot.canLike) {
                views.setViewVisibility(R.id.widget_like, View.VISIBLE)
                views.setImageViewResource(
                    R.id.widget_like,
                    if (snapshot.isLiked) R.drawable.ic_widget_heart_filled else R.drawable.ic_widget_heart,
                )
                views.setImageAlpha(
                    R.id.widget_like,
                    if (snapshot.isLiked) ALPHA_ENABLED else ALPHA_HEART_UNLIKED,
                )
                views.setContentDescription(
                    R.id.widget_like,
                    context.getString(if (snapshot.isLiked) R.string.remove_from_liked else R.string.like),
                )
                views.setOnClickPendingIntent(
                    R.id.widget_like,
                    MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_LIKE),
                )
            } else {
                views.setViewVisibility(R.id.widget_like, View.GONE)
            }
            if (cover != null) {
                views.setImageViewBitmap(R.id.widget_dash_cover, cover)
                views.setInt(R.id.widget_dash_cover, "setBackgroundResource", 0)
                views.setViewPadding(R.id.widget_dash_cover, 0, 0, 0, 0)
            } else {
                val pad = (metrics.coverDp * 0.24f * density).roundToInt().coerceAtLeast(1)
                views.setImageViewResource(R.id.widget_dash_cover, R.drawable.ic_notification_logo)
                views.setInt(R.id.widget_dash_cover, "setBackgroundResource", R.drawable.widget_dashboard_art_placeholder)
                views.setViewPadding(R.id.widget_dash_cover, pad, pad, pad, pad)
            }

            views.setTextViewText(
                R.id.widget_title,
                if (snapshot.hasTrack) snapshot.title else context.getString(R.string.widget_nothing_played),
            )
            val subtitle = if (snapshot.hasTrack) {
                snapshot.artist
            } else {
                context.getString(R.string.widget_dashboard_empty_subtitle)
            }
            views.setTextViewText(R.id.widget_artist, subtitle)
            views.setViewVisibility(R.id.widget_artist, if (subtitle.isBlank()) View.GONE else View.VISIBLE)

            views.setImageViewResource(
                R.id.widget_toggle,
                if (snapshot.isPlaying) R.drawable.ic_widget_dash_pause else R.drawable.ic_widget_dash_play,
            )
            views.setContentDescription(
                R.id.widget_toggle,
                context.getString(if (snapshot.isPlaying) R.string.widget_pause else R.string.widget_play),
            )

            val openPlayerIntent = openPlayer(context)
            views.setOnClickPendingIntent(R.id.widget_root, openPlayerIntent)
            views.setOnClickPendingIntent(R.id.widget_dash_cover, openPlayerIntent)
            views.setOnClickPendingIntent(R.id.widget_dash_logo, openHome(context))

            if (snapshot.hasTrack) {
                views.setImageAlpha(R.id.widget_toggle, ALPHA_ENABLED)
                views.setImageAlpha(R.id.widget_previous, if (snapshot.hasPrevious) ALPHA_ENABLED else ALPHA_DISABLED)
                views.setImageAlpha(R.id.widget_next, if (snapshot.hasNext) ALPHA_ENABLED else ALPHA_DISABLED)
                views.setOnClickPendingIntent(
                    R.id.widget_toggle,
                    MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_TOGGLE),
                )
                views.setOnClickPendingIntent(
                    R.id.widget_previous,
                    MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_PREVIOUS),
                )
                views.setOnClickPendingIntent(
                    R.id.widget_next,
                    MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_NEXT),
                )
            } else {
                for (button in TRANSPORT) {
                    views.setImageAlpha(button, ALPHA_DISABLED)
                    views.setOnClickPendingIntent(button, openPlayerIntent)
                }
            }

            SHORTCUT_IDS.forEachIndexed { index, viewId ->
                views.setInt(viewId, "setMaxHeight", tileSizePx)
                val item = shortcuts.getOrNull(index)
                val tile = tiles.getOrNull(index)
                if (item != null) {
                    if (tile != null) {
                        views.setImageViewBitmap(viewId, tile)
                    } else {
                        views.setImageViewResource(viewId, R.drawable.widget_dashboard_tile_placeholder)
                    }
                    views.setImageAlpha(viewId, ALPHA_ENABLED)
                    views.setContentDescription(
                        viewId,
                        item.title.ifBlank { context.getString(R.string.widget_shortcut_playlist) },
                    )
                    views.setOnClickPendingIntent(viewId, openPlaylist(context, index, item.browseId))
                } else {
                    views.setImageViewResource(viewId, R.drawable.widget_dashboard_tile_placeholder)
                    views.setImageAlpha(viewId, ALPHA_PLACEHOLDER)
                    views.setContentDescription(viewId, context.getString(R.string.widget_open_raaga))
                    views.setOnClickPendingIntent(viewId, openPlayerIntent)
                }
            }
            return views
        }

        private fun openPlayer(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(PlayerDeepLink.EXTRA_OPEN_PLAYER, true)
            return PendingIntent.getActivity(
                context,
                REQUEST_OPEN_PLAYER,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun openHome(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MusicLink.EXTRA_OPEN_HOME, true)
            return PendingIntent.getActivity(
                context,
                REQUEST_OPEN_HOME,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun canonicalBrowseKey(browseId: String): String =
            browseId.trim().removePrefix("VL").lowercase()

        private fun openPlaylist(context: Context, slot: Int, browseId: String): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MusicLink.EXTRA_OPEN_BROWSE_ID, browseId)
                .putExtra(MusicLink.EXTRA_AUTOPLAY, true)
            return PendingIntent.getActivity(
                context,
                REQUEST_SHORTCUT_BASE + slot,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun RemoteViews.setImageAlpha(viewId: Int, alpha: Int) =
            setInt(viewId, "setImageAlpha", alpha)

        private fun dpToPx(context: Context, dp: Int): Int =
            (dp * context.resources.displayMetrics.density).roundToInt()

        private fun AppWidgetManager.push(id: Int, views: RemoteViews) {
            runCatching { updateAppWidget(id, views) }
        }

        private data class DashSize(
            val widthDp: Float,
            val heightDp: Float,
            val widthPx: Int,
            val heightPx: Int,
            val cornerRadiusPx: Float,
        )

        @Suppress("DEPRECATION")
        private fun measure(context: Context, manager: AppWidgetManager, id: Int): DashSize {
            val options = runCatching { manager.getAppWidgetOptions(id) }.getOrNull()
            val landscape =
                context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val reportedSizes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && options != null) {
                runCatching {
                    val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
                    } else {
                        options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                    }
                    list?.filter { it.width >= 180f && it.height >= 100f }
                }.getOrNull().orEmpty()
            } else {
                emptyList()
            }
            val exactSize = if (reportedSizes.isNotEmpty()) {
                if (landscape) reportedSizes.maxByOrNull { it.width } else reportedSizes.minByOrNull { it.width }
            } else {
                null
            }
            val widthDp = exactSize?.width
                ?: options?.getInt(
                    if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,
                )?.takeIf { it > 0 }?.toFloat()
                ?: FALLBACK_WIDTH_DP.toFloat()
            val heightDp = exactSize?.height
                ?: options?.getInt(
                    if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,
                )?.takeIf { it > 0 }?.toFloat()
                ?: FALLBACK_HEIGHT_DP.toFloat()
            val density = context.resources.displayMetrics.density
            val rawW = widthDp * density
            val rawH = heightDp * density
            val longest = maxOf(rawW, rawH)
            val scale = if (longest > MAX_BITMAP_PX) MAX_BITMAP_PX / longest else 1f
            return DashSize(
                widthDp = widthDp,
                heightDp = heightDp,
                widthPx = (rawW * scale).roundToInt().coerceAtLeast(1),
                heightPx = (rawH * scale).roundToInt().coerceAtLeast(1),
                cornerRadiusPx = context.resources.getDimension(R.dimen.widget_dashboard_corner_radius) * scale,
            )
        }

        private val SHORTCUT_IDS = intArrayOf(
            R.id.widget_shortcut_0,
            R.id.widget_shortcut_1,
            R.id.widget_shortcut_2,
            R.id.widget_shortcut_3,
            R.id.widget_shortcut_4,
        )

        internal fun shouldReuseCachedCover(cachedKey: String?, activeKey: String?): Boolean =
            !activeKey.isNullOrBlank() && cachedKey == activeKey

        private fun cachedCoverFor(id: Int, activeKey: String?): Bitmap? {
            val cached = lastCover[id] ?: return null
            if (!shouldReuseCachedCover(cached.key, activeKey) || cached.bitmap.isRecycled) {
                lastCover.remove(id)
                return null
            }
            return cached.bitmap
        }

        private data class CachedCover(val key: String?, val bitmap: Bitmap)

        private val TRANSPORT = intArrayOf(R.id.widget_previous, R.id.widget_toggle, R.id.widget_next)
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val lastSurface = ConcurrentHashMap<Int, MediaWidgetArt.DashboardSurface>()
        private val lastCover = ConcurrentHashMap<Int, CachedCover>()

        private const val FALLBACK_WIDTH_DP = 320
        private const val FALLBACK_HEIGHT_DP = 152
        private const val MAX_BITMAP_PX = 1_200f
        private const val RENDER_TIMEOUT_MS = 8_000L
        private const val BROADCAST_BUDGET_MS = 8_000L
        private const val ALPHA_ENABLED = 255
        private const val ALPHA_HEART_UNLIKED = 215
        private const val ALPHA_DISABLED = 115
        private const val ALPHA_PLACEHOLDER = 120
        private const val DEFAULT_INK_COLOR = 0xFF1F1F1D.toInt()
        private const val REQUEST_OPEN_PLAYER = 300
        private const val REQUEST_OPEN_HOME = 301
        private const val REQUEST_SHORTCUT_BASE = 310
    }
}

/**
 * Pure sizing calculator for [MediaWidgetDashboard], independent of Android APIs so unit tests
 * can verify that tall launchers (Samsung One UI, Poco HyperOS) keep full proportions while
 * shorter launchers (OnePlus OxygenOS/ColorOS) never clip the cover or Play/Pause circle.
 */
internal object DashboardWidgetLayout {

    internal data class Metrics(
        val padVDp: Float,
        val rowGapDp: Float,
        val tileDp: Float,
        val topRowDp: Float,
        val coverDp: Float,
        val titleSp: Float,
        val artistSp: Float,
        val controlsMarginTopDp: Float,
        val playDp: Float,
        val skipDp: Float,
        val controlsGapDp: Float,
        val logoDp: Float,
    )

    fun compute(
        widthDp: Float,
        heightDp: Float,
        padHDp: Float = 14f,
        tileGapDp: Float = 8f,
        fontScale: Float = 1f,
        maxCoverDp: Float = 90f,
        maxTileDp: Float = 84f,
    ): Metrics {
        val compact = heightDp < 168f
        val padVDp = if (compact) 8f else 11f
        val rowGapDp = if (compact) 5f else 8f
        // Reserve a small cushion for OEM launcher padding/rounding differences (e.g. OxygenOS).
        val effectiveH = (heightDp - 4f).coerceAtLeast(100f)
        val interiorH = (effectiveH - 2f * padVDp - rowGapDp).coerceAtLeast(60f)

        val titleSp = when {
            interiorH < 126f -> 14.5f
            compact -> 15.5f
            else -> 17.5f
        }
        val artistSp = when {
            interiorH < 126f -> 11.5f
            compact -> 12f
            else -> 13.5f
        }
        val controlsMarginTopDp = if (compact) 3f else 6f
        val textHeightDp = (titleSp + artistSp) * 1.24f * fontScale.coerceIn(0.85f, 1.4f) + 2f

        val widthTileDp = ((widthDp - 2f * padHDp - 4f * tileGapDp) / 5f).coerceIn(40f, maxTileDp)
        val minTopRowDp = maxOf(interiorH * 0.54f, textHeightDp + controlsMarginTopDp + 36f)
            .coerceAtMost(interiorH * 0.62f)
        val tileDp = minOf(widthTileDp, (interiorH - minTopRowDp).coerceAtLeast(38f)).coerceAtLeast(38f)
        val topRowDp = (interiorH - tileDp).coerceAtLeast(56f)

        val coverDp = minOf(topRowDp, maxCoverDp).coerceIn(48f, maxCoverDp)
        val controlsAvailDp = (topRowDp - textHeightDp - controlsMarginTopDp).coerceAtLeast(28f)
        val playDp = controlsAvailDp.coerceIn(28f, 46f)
        val skipDp = (playDp - 2f).coerceIn(26f, 44f)
        val controlsGapDp = if (compact || widthDp < 330f) 12f else 16f
        val logoDp = if (topRowDp < 74f) 21f else 24f

        return Metrics(
            padVDp = padVDp,
            rowGapDp = rowGapDp,
            tileDp = tileDp,
            topRowDp = topRowDp,
            coverDp = coverDp,
            titleSp = titleSp,
            artistSp = artistSp,
            controlsMarginTopDp = controlsMarginTopDp,
            playDp = playDp,
            skipDp = skipDp,
            controlsGapDp = controlsGapDp,
            logoDp = logoDp,
        )
    }
}
