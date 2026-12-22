package com.music.raaga.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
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
            val coverSizePx = resources.getDimensionPixelSize(R.dimen.widget_dashboard_art_size)
            val coverRadiusPx = resources.getDimension(R.dimen.widget_dashboard_art_radius)
            val tileSizeHintPx = resources.getDimensionPixelSize(R.dimen.widget_dashboard_tile_size)
            val tileRadiusPx = resources.getDimension(R.dimen.widget_dashboard_tile_radius)
            val tileGapPx = resources.getDimensionPixelSize(R.dimen.widget_dashboard_tile_gap)
            val padHPx = resources.getDimensionPixelSize(R.dimen.widget_dashboard_padding_h)
            val density = resources.displayMetrics.density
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
                    val tileSizePx = ((size.widthPx - 2 * padHPx - 4 * tileGapPx) / SHORTCUT_IDS.size)
                        .coerceIn(dpToPx(context, 48), maxOf(tileSizeHintPx, dpToPx(context, 84)))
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

                    if (cachedSurface == null || cachedCover == null || cachedTiles.any { it == null }) {
                        manager.push(
                            id,
                            buildViews(
                                context = context,
                                snapshot = snapshot,
                                shortcuts = shortcuts,
                                surface = cachedSurface ?: lastSurface[id],
                                cover = cachedCover ?: lastCover[id],
                                tiles = cachedTiles,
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
                    if (cover != null) lastCover[id] = cover
                    manager.push(
                        id,
                        buildViews(
                            context = context,
                            snapshot = snapshot,
                            shortcuts = shortcuts,
                            surface = surface,
                            cover = cover,
                            tiles = tiles,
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
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_media_dashboard)
            surface?.let { views.setImageViewBitmap(R.id.widget_dash_bg, it.bitmap) }
            val inkColor = surface?.inkColor ?: DEFAULT_INK_COLOR
            views.setInt(R.id.widget_dash_logo, "setColorFilter", inkColor)
            views.setInt(R.id.widget_toggle, "setColorFilter", inkColor)
            if (cover != null) {
                views.setImageViewBitmap(R.id.widget_dash_cover, cover)
                views.setViewPadding(R.id.widget_dash_cover, 0, 0, 0, 0)
            } else {
                val pad = dpToPx(context, 22)
                views.setImageViewResource(R.id.widget_dash_cover, R.drawable.ic_notification_logo)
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

        private data class DashSize(val widthPx: Int, val heightPx: Int, val cornerRadiusPx: Float)

        private fun measure(context: Context, manager: AppWidgetManager, id: Int): DashSize {
            val options = runCatching { manager.getAppWidgetOptions(id) }.getOrNull()
            val landscape =
                context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val widthDp = options?.getInt(
                if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,
            )?.takeIf { it > 0 } ?: FALLBACK_WIDTH_DP
            val heightDp = options?.getInt(
                if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,
            )?.takeIf { it > 0 } ?: FALLBACK_HEIGHT_DP
            val density = context.resources.displayMetrics.density
            val rawW = widthDp * density
            val rawH = heightDp * density
            val longest = maxOf(rawW, rawH)
            val scale = if (longest > MAX_BITMAP_PX) MAX_BITMAP_PX / longest else 1f
            return DashSize(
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

        private val TRANSPORT = intArrayOf(R.id.widget_previous, R.id.widget_toggle, R.id.widget_next)
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val lastSurface = ConcurrentHashMap<Int, MediaWidgetArt.DashboardSurface>()
        private val lastCover = ConcurrentHashMap<Int, Bitmap>()

        private const val FALLBACK_WIDTH_DP = 320
        private const val FALLBACK_HEIGHT_DP = 152
        private const val MAX_BITMAP_PX = 1_200f
        private const val RENDER_TIMEOUT_MS = 8_000L
        private const val BROADCAST_BUDGET_MS = 8_000L
        private const val ALPHA_ENABLED = 255
        private const val ALPHA_DISABLED = 115
        private const val ALPHA_PLACEHOLDER = 120
        private const val DEFAULT_INK_COLOR = 0xFF1F1F1D.toInt()
        private const val REQUEST_OPEN_PLAYER = 300
        private const val REQUEST_OPEN_HOME = 301
        private const val REQUEST_SHORTCUT_BASE = 310
    }
}
