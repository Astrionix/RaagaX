package com.music.raaga.data

import android.content.ContentResolver
import android.content.Context
import android.graphics.Point
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.size.Dimension
import coil3.size.Size
import com.music.raaga.data.remote.EmbeddedArt
import okio.buffer
import okio.source
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Full-resolution cover art loader for MediaStore track artwork URIs
 * (`content://media/<volume>/audio/media/<id>/albumart`).
 *
 * Coil's built-in `ContentUriFetcher` only passes `ContentResolver.EXTRA_SIZE`
 * for `audio/albums/<id>` URIs, so track-level `/albumart` URIs fall back to
 * `openAssetFileDescriptor(uri, "r")` with no size hint — which on Android 10+
 * causes `MediaProvider` to serve a downscaled, recompressed thumbnail even
 * when the audio file carries a high-resolution embedded cover.
 *
 * Resolution order:
 *  1. Header-only embedded artwork extraction via [EmbeddedArt] over the track
 *     file descriptor's [FileChannel] (MP3/ID3v2, FLAC, MP4/M4A, Ogg/Opus) —
 *     returns the original embedded bytes without reading audio frames.
 *  2. [MediaMetadataRetriever.getEmbeddedPicture] for containers [EmbeddedArt]
 *     does not parse (e.g. Matroska/WebM, WMA, or large trailing-`moov` MP4s).
 *  3. MediaStore's `/albumart` endpoint with `ContentResolver.EXTRA_SIZE` on
 *     API 29+ (preserving folder-cover fallback such as `cover.jpg` /
 *     `folder.jpg` for untagged tracks at the requested pixel size).
 */
class LocalTrackArtworkFetcher private constructor(
    private val albumArtUri: String,
    private val audioUri: String,
    private val options: Options,
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        val context = options.context
        val audioAndroidUri = Uri.parse(audioUri)

        extractViaEmbeddedArt(context, audioAndroidUri)?.let { picture ->
            return SourceFetchResult(
                source = ImageSource(picture.bytes.inputStream().source().buffer(), options.fileSystem),
                mimeType = picture.mime,
                dataSource = DataSource.DISK,
            )
        }

        extractViaRetriever(context, audioAndroidUri)?.let { bytes ->
            return SourceFetchResult(
                source = ImageSource(bytes.inputStream().source().buffer(), options.fileSystem),
                mimeType = null,
                dataSource = DataSource.DISK,
            )
        }

        return openMediaStoreFallback(context, Uri.parse(albumArtUri))
    }

    private fun extractViaEmbeddedArt(context: Context, audioUri: Uri): EmbeddedArt.Picture? =
        runCatching {
            context.contentResolver.openFileDescriptor(audioUri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { fis ->
                    val channel = fis.channel
                    if (channel.size() <= 0L) return@use null
                    EmbeddedArt.extract(ChannelReader(channel))
                }
            }
        }.getOrNull()

    private fun extractViaRetriever(context: Context, audioUri: Uri): ByteArray? =
        runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, audioUri)
                retriever.embeddedPicture?.takeIf { it.isNotEmpty() }
            } finally {
                runCatching { retriever.release() }
            }
        }.getOrNull()

    private fun openMediaStoreFallback(context: Context, albumArtAndroidUri: Uri): SourceFetchResult {
        val resolver = context.contentResolver
        val afd = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val bundle = thumbnailSizePoint(options.size)?.let { (width, height) ->
                Bundle(1).apply { putParcelable(ContentResolver.EXTRA_SIZE, Point(width, height)) }
            }
            runCatching {
                resolver.openTypedAssetFile(albumArtAndroidUri, "image/*", bundle, null)
            }.getOrNull() ?: resolver.openAssetFileDescriptor(albumArtAndroidUri, "r")
        } else {
            resolver.openAssetFileDescriptor(albumArtAndroidUri, "r")
        } ?: throw IllegalStateException("Unable to open '$albumArtAndroidUri'.")

        val stream = try {
            afd.createInputStream()
        } catch (e: Throwable) {
            runCatching { afd.close() }
            throw e
        }
        return SourceFetchResult(
            source = ImageSource(stream.source().buffer(), options.fileSystem),
            mimeType = resolver.getType(albumArtAndroidUri),
            dataSource = DataSource.DISK,
        )
    }

    /** Positional `FileChannel` reader for [EmbeddedArt] without mutating stream position. */
    internal class ChannelReader(private val channel: FileChannel) : EmbeddedArt.Reader {
        override val size: Long = channel.size()

        override fun read(offset: Long, length: Int): ByteArray {
            if (offset < 0L || offset >= size || length <= 0) return ByteArray(0)
            val count = minOf(length.toLong(), size - offset).toInt()
            val buffer = ByteBuffer.allocate(count)
            var pos = offset
            while (buffer.hasRemaining()) {
                val read = channel.read(buffer, pos)
                if (read <= 0) break
                pos += read
            }
            val total = buffer.position()
            return if (total == count) buffer.array() else buffer.array().copyOf(total)
        }
    }

    class Factory : Fetcher.Factory<coil3.Uri> {
        override fun create(data: coil3.Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            val raw = data.toString()
            val audioUri = audioTrackUriFor(raw) ?: return null
            return LocalTrackArtworkFetcher(raw, audioUri, options)
        }
    }

    companion object {
        /**
         * Strips `/albumart` from a MediaStore track artwork URI
         * (`content://media/<volume>/audio/media/<id>/albumart`), or returns
         * null for any other URI so Coil's standard fetchers handle it.
         */
        internal fun audioTrackUriFor(uri: String): String? {
            if (!uri.startsWith("content://media/")) return null
            val withoutQuery = uri.substringBefore('?').substringBefore('#')
            val path = withoutQuery.removePrefix("content://media/")
            val segments = path.split('/').filter { it.isNotEmpty() }
            if (segments.size < 5) return null
            val last = segments.size - 1
            if (segments[last] != "albumart") return null
            if (segments[last - 1].isEmpty() || !segments[last - 1].all(Char::isDigit)) return null
            if (segments[last - 2] != "media" || segments[last - 3] != "audio") return null
            return withoutQuery.removeSuffix("/albumart")
        }

        /** Concrete pixel dimensions for MediaStore's `ContentResolver.EXTRA_SIZE`, or null if unbounded. */
        internal fun thumbnailSizePoint(size: Size): Pair<Int, Int>? {
            val width = (size.width as? Dimension.Pixels)?.px ?: return null
            val height = (size.height as? Dimension.Pixels)?.px ?: return null
            return width to height
        }
    }
}
