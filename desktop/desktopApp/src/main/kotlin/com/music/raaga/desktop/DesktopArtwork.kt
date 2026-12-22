package com.music.raaga.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import com.music.raaga.data.Http
import com.music.raaga.data.model.CARD_ART_PX
import com.music.raaga.data.model.HEADER_ART_PX
import com.music.raaga.data.model.ROW_ART_PX
import com.music.raaga.data.model.artworkAt
import com.music.raaga.ui.graphics.forPixelAccess
import com.music.raaga.ui.graphics.toImageBitmap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Installs a single bounded Coil 3 [ImageLoader] shared by both `sharedUi`'s `AsyncImage` calls
 * and desktop-only [DesktopArtwork] / palette / backdrop consumers.
 */
internal object DesktopImageLoader {

    private val installed = AtomicBoolean(false)

    fun install() {
        if (!installed.compareAndSet(false, true)) return
        SingletonImageLoader.setSafe { context ->
            ImageLoader.Builder(context)
                .components {
                    add(OkHttpNetworkFetcherFactory(callFactory = { Http.transportClient }))
                    add(SvgDecoder.Factory())
                }
                .memoryCache {
                    MemoryCache.Builder()
                        .maxSizeBytes(DesktopArtworkCache.budgetBytes)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(DesktopMediaCache.directory.resolve("image_cache").toFile())
                        .maxSizeBytes(64L * 1024 * 1024)
                        .build()
                }
                .crossfade(160)
                .build()
        }
    }
}

/**
 * Shared artwork helper backed by Coil 3's bounded [MemoryCache] and active-track pinning.
 */
internal object DesktopArtworkCache {

    /**
     * A sixth of the heap, kept bounded between 32 MiB and 48 MiB so Coil's shared artwork cache
     * stays compact regardless of launcher `-Xmx`.
     */
    internal val budgetBytes: Long =
        (Runtime.getRuntime().maxMemory() / 6).coerceIn(32L * 1024 * 1024, 48L * 1024 * 1024)

    private const val HIDDEN_RETAIN_BYTES = 8L * 1024 * 1024

    private val lock = Any()
    private var pinnedUrls: Set<String> = emptySet()
    private val pinnedBitmaps = object : LinkedHashMap<String, ImageBitmap>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>) = size > 4
    }

    /** Marks the active playback artwork variants so cache trimming/clearing can keep them warm. */
    fun pinActive(rawUrl: String?) {
        val next: Set<String> = if (rawUrl.isNullOrBlank()) {
            emptySet()
        } else {
            listOfNotNull(
                rawUrl,
                rawUrl.artworkAt(ROW_ART_PX),
                rawUrl.artworkAt(CARD_ART_PX),
                rawUrl.artworkAt(HEADER_ART_PX),
            ).toSet()
        }
        synchronized(lock) {
            pinnedUrls = next
            pinnedBitmaps.keys.retainAll(next)
        }
    }

    /** Drops non-pinned memory cache entries when the window has been hidden/minimized. */
    fun trimWhenHidden() {
        DesktopCoverPlates.releaseAll()
        val loader = SingletonImageLoader.get(PlatformContext.INSTANCE)
        val memory = loader.memoryCache ?: return
        val keep = synchronized(lock) { pinnedUrls }
        if (keep.isEmpty()) {
            memory.clear()
            return
        }
        memory.keys.toList().forEach { key ->
            if (key.key !in keep) memory.remove(key)
        }
        memory.trimToSize(HIDDEN_RETAIN_BYTES)
    }

    /** Clears artwork caches. Called from Storage "Clear cache". */
    fun clear(preservePinned: Boolean = false) {
        DesktopCoverPlates.releaseAll()
        val loader = SingletonImageLoader.get(PlatformContext.INSTANCE)
        val memory = loader.memoryCache
        loader.diskCache?.clear()
        if (!preservePinned) {
            memory?.clear()
            synchronized(lock) {
                pinnedBitmaps.clear()
            }
            return
        }
        val keep = synchronized(lock) { pinnedUrls }
        memory?.keys?.toList()?.forEach { key ->
            if (key.key !in keep) memory.remove(key)
        }
    }

    suspend fun load(url: String?, maxPx: Int? = null): ImageBitmap? {
        if (url.isNullOrBlank()) return null
        synchronized(lock) {
            pinnedBitmaps[url]?.let { return it }
        }
        DesktopImageLoader.install()
        val context = PlatformContext.INSTANCE
        val request = ImageRequest.Builder(context)
            .data(url)
            .apply { if (maxPx != null) size(maxPx) }
            .forPixelAccess()
            .build()
        val result = SingletonImageLoader.get(context).execute(request)
        val bitmap = (result as? SuccessResult)?.image?.toImageBitmap() ?: return null
        synchronized(lock) {
            if (url in pinnedUrls) pinnedBitmaps[url] = bitmap
        }
        return bitmap
    }
}

private val PlaceholderColor = Color(0xFF2B2B35)

/** Artwork, fetched through Coil 3 at the pixel size the surface drawing it actually needs. */
@Composable
fun DesktopArtwork(
    url: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    contentDescription: String? = null,
    px: Int? = null,
) {
    val sized = if (px != null) url.artworkAt(px) else url
    if (sized.isNullOrBlank()) {
        Box(modifier.background(PlaceholderColor))
        return
    }
    DesktopImageLoader.install()
    val context = LocalPlatformContext.current
    val request = ImageRequest.Builder(context)
        .data(sized)
        .apply { if (px != null) size(px) }
        .crossfade(false)
        .build()
    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        placeholder = ColorPainter(PlaceholderColor),
        error = ColorPainter(PlaceholderColor),
        contentScale = contentScale,
        filterQuality = FilterQuality.High,
        modifier = modifier,
    )
}
