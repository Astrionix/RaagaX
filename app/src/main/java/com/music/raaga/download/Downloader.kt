package com.music.raaga.download

import com.music.raaga.data.DebugLog as Log
import com.music.raaga.data.Http
import com.music.raaga.data.innertube.PlayerClient
import com.music.raaga.data.innertube.StreamResolver
import com.music.raaga.data.sources.StreamFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import kotlin.coroutines.coroutineContext
import android.os.SystemClock

/**
 * Pulls a resolved stream onto disk.
 *
 * Two things here are not obvious and both are load-bearing:
 *
 *  - **Bounded ranges, not one long GET.** googlevideo paces a continuous
 *    response down to roughly playback speed — about 15kB/s, against 5.7MB/s
 *    for the same bytes asked for as ranges. That is the difference between a
 *    four-minute track saving in a second and saving in four minutes, and it is
 *    the same finding [ChunkedDataSource][com.music.raaga.playback.ChunkedDataSource]
 *    exists for.
 *  - **The client's own headers.** googlevideo bakes the identity that minted a
 *    URL into it as `c=`/`cver=` and compares that against the headers of the
 *    request that comes back for the bytes. Fetching with anything else is a
 *    403 — so the fetch is dressed as whatever the URL says made it, which
 *    [PlayerClient.forStreamUrl] can recover from the URL alone.
 *
 * Sequential rather than parallel. Ranges are served at line rate, and a
 * typical AAC track is four megabytes: splitting that across connections buys
 * nothing a user could perceive and costs the temp files and reassembly that a
 * cancelled download would then have to clean up.
 *
 * None of the above is true of a stream from a configured source rather than
 * from YouTube, which is what [fetchDirect] is for.
 */
object Downloader {

    private const val TAG = "Raaga"

    /** Matches the range size read-ahead settled on; large enough to amortise, small enough to cancel promptly. */
    private const val CHUNK_BYTES = 2L * 1024 * 1024

    private const val BUFFER_BYTES = 64 * 1024

    /**
     * Minimum wall-clock gap between consecutive onProgress calls, in milliseconds.
     *
     * Previously onProgress fired on every 64 KB buffer read — on a 30 MB/s
     * connection that is ~500 calls/second per worker, and with four workers
     * running concurrently the Compose snapshot system was receiving over 1,000
     * StateFlow mutations per second. Gating on both a time floor (250 ms) and a
     * fractional-change floor (1%) caps emissions at ~4/second per download,
     * which is more than enough resolution for a progress bar.
     */
    private const val PROGRESS_THROTTLE_MS = 250L
    private const val PROGRESS_THROTTLE_FRACTION = 0.01f

    /**
     * Fetch all of [stream] into [sink].
     *
     * @param maxKbps the ceiling [stream] was resolved under, needed again for
     *   the re-resolve below. Resolving at a different one would pick a
     *   different rung of the selected audio ladder, and the length check that guards the
     *   resume would then fail a retry that had nothing wrong with it.
     * @param requireM4a whether a re-resolve must remain AAC-in-MP4 for an
     *   exported Music-folder destination.
     * @param onProgress called as bytes land, with the running total and the
     *   full size. Never called with a total of zero.
     * @return how many bytes were written.
     */
    internal class DownloadHttpException(val code: Int, message: String) : IOException(message)

    /** Resumable wrapper over [fetch]: appends into [partFile] from the last committed offset. */
    internal suspend fun fetchToFile(
        videoId: String,
        stream: StreamResolver.Stream,
        maxKbps: Int,
        requireM4a: Boolean,
        partFile: File,
        metaFile: File,
        onProgress: (written: Long, total: Long) -> Unit,
    ): Long = withContext(Dispatchers.IO) {
        val total = contentLength(stream.url) ?: error("Track unavailable: no length to fetch")
        val key = "yt:$videoId:$maxKbps:$requireM4a"
        val existingMeta = DownloadStore.readPartMeta(metaFile)
        val canResume = existingMeta != null &&
            existingMeta.key == key &&
            existingMeta.totalBytes == total &&
            partFile.isFile
        val existingLen = if (canResume) partFile.length() else 0L
        if (canResume && existingLen == total) {
            onProgress(total, total)
            return@withContext total
        }
        val startOffset = if (canResume && existingLen in 1 until total) {
            existingLen
        } else {
            partFile.parentFile?.mkdirs()
            partFile.delete()
            DownloadStore.writePartMeta(metaFile, key, total)
            0L
        }
        FileOutputStream(partFile, startOffset > 0L).use { sink ->
            if (startOffset > 0L) onProgress(startOffset, total)
            fetchFromOffset(
                videoId = videoId,
                stream = stream,
                maxKbps = maxKbps,
                requireM4a = requireM4a,
                initialTotal = total,
                initialPosition = startOffset,
                sink = sink,
                onProgress = onProgress,
            )
        }
    }

    suspend fun fetch(
        videoId: String,
        stream: StreamResolver.Stream,
        maxKbps: Int,
        requireM4a: Boolean,
        sink: OutputStream,
        onProgress: (written: Long, total: Long) -> Unit,
    ): Long = withContext(Dispatchers.IO) {
        val total = contentLength(stream.url) ?: error("Track unavailable: no length to fetch")
        fetchFromOffset(
            videoId = videoId,
            stream = stream,
            maxKbps = maxKbps,
            requireM4a = requireM4a,
            initialTotal = total,
            initialPosition = 0L,
            sink = sink,
            onProgress = onProgress,
        )
    }

    private suspend fun fetchFromOffset(
        videoId: String,
        stream: StreamResolver.Stream,
        maxKbps: Int,
        requireM4a: Boolean,
        initialTotal: Long,
        initialPosition: Long,
        sink: OutputStream,
        onProgress: (written: Long, total: Long) -> Unit,
    ): Long = withContext(Dispatchers.IO) {
        var url = stream.url
        val total = initialTotal
        var position = initialPosition
        var reresolved = false
        val buffer = ByteArray(BUFFER_BYTES)
        // Throttle tracking: wall-clock timestamp and fraction of the last emission.
        var lastProgressMs = 0L
        var lastProgressFraction = 0f

        while (position < total) {
            coroutineContext.ensureActive()
            val length = minOf(CHUNK_BYTES, PlayerClient.rangeBytesFor(url), total - position)

            val response = try {
                open(url, position, length)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "range at $position failed for $videoId: ${e.message}")
                throw e
            }

            // A URL that served its opening and then refuses is the one failure
            // worth a second attempt: it means the identity behind it has been
            // stood down mid-download, not that the track is gone. Telling the
            // resolver is what stops the next track failing the same way.
            if (response.code in REFUSAL_CODES) {
                response.close()
                StreamResolver.onPlaybackRefused(url, response.code)
                if (reresolved) {
                    throw DownloadHttpException(
                        response.code,
                        "Download refused after ${position}B (HTTP ${response.code})",
                    )
                }
                reresolved = true
                Log.w(TAG, "re-resolving $videoId after HTTP ${response.code} at $position")
                url = StreamResolver.resolveForDownload(videoId, maxKbps, requireM4a).url
                // Resolving again re-runs the whole client walk, and a
                // different client can answer with a different format. Resuming
                // one stream into the middle of another produces a file that is
                // the right length and unplayable, so a length that has moved
                // is a failure rather than something to work around.
                if (contentLength(url) != total) error("The stream changed mid-download — try again")
                continue
            }

            response.use {
                if (it.code !in 200..299) {
                    throw DownloadHttpException(it.code, "Download failed (HTTP ${it.code})")
                }
                val body = it.body ?: throw EOFException("Download failed: empty response")
                val source = body.byteStream()
                var readForChunk = 0L
                while (readForChunk < length) {
                    coroutineContext.ensureActive()
                    val wanted = minOf(buffer.size.toLong(), length - readForChunk).toInt()
                    val read = source.read(buffer, 0, wanted)
                    if (read == -1) break
                    sink.write(buffer, 0, read)
                    readForChunk += read
                    position += read
                    // Throttled: emit only when enough time has passed OR enough
                    // progress has accumulated, to prevent StateFlow storm at high
                    // bandwidth (was ≥500 emissions/sec per worker at 30 MB/s).
                    val now = SystemClock.elapsedRealtime()
                    val fraction = position.toFloat() / total
                    if (now - lastProgressMs >= PROGRESS_THROTTLE_MS ||
                        fraction - lastProgressFraction >= PROGRESS_THROTTLE_FRACTION ||
                        position >= total
                    ) {
                        onProgress(position, total)
                        lastProgressMs = now
                        lastProgressFraction = fraction
                    }
                }
                sink.flush()
                // A range that stops short is not fatal on its own — the next
                // pass simply asks for what is left — but one that yields
                // nothing at all would loop here forever.
                if (readForChunk == 0L) throw EOFException("Download stalled at ${position}B")
            }
        }

        sink.flush()
        position
    }

    /**
     * Fetch all of [url] into [sink], for a stream that isn't googlevideo's.
     *
     * Deliberately not a parameterised [fetch], on two counts that both matter:
     *
     *  - **One GET, not ranges.** The chunk loop above exists to defeat
     *    googlevideo's pacing, and nothing else paces bytes that way. Worse, a
     *    server that ignores `Range` answers 200 with the whole file rather
     *    than 206 with the slice asked for — and that loop would then write the
     *    opening of the file into the middle of the output and commit something
     *    the right length and unplayable.
     *  - **The source's own headers.** A source hands them over alongside the
     *    URL — see [SourceStream.headers][com.music.raaga.data.sources.SourceStream.headers]
     *    — and they are whatever that server binds its links to. The
     *    [PlayerClient] identity [fetch] recovers from a googlevideo URL means
     *    nothing here.
     *
     * There is no re-resolve on a refusal either. [fetch] has one because a
     * googlevideo URL is minted against a session that can be stood down
     * mid-download; a source's URL that stops working has a server behind it
     * with its own reasons, and the caller falling back to YouTube is a better
     * answer than asking again.
     *
     * @param onProgress called as bytes land, and only when the response stated
     *   a length to measure against — an unstated one leaves the progress
     *   indeterminate rather than dividing by zero.
     * @return how many bytes were written.
     */
    /** Resumable wrapper over [fetchDirect]: uses HTTP `Range` when server honours `206`. */
    internal suspend fun fetchDirectToFile(
        url: String,
        headers: Map<String, String>,
        partFile: File,
        metaFile: File,
        resumeKey: String,
        onProgress: (written: Long, total: Long) -> Unit,
    ): Long = withContext(Dispatchers.IO) {
        val existingMeta = DownloadStore.readPartMeta(metaFile)
        val hasReusablePart = existingMeta != null && existingMeta.key == resumeKey && partFile.isFile
        val resumeOffset = if (hasReusablePart) partFile.length().coerceAtLeast(0L) else 0L
        if (hasReusablePart && existingMeta != null && existingMeta.totalBytes > 0L && resumeOffset == existingMeta.totalBytes) {
            onProgress(resumeOffset, resumeOffset)
            return@withContext resumeOffset
        }
        val request = Request.Builder().url(url)
            .apply {
                headers.forEach { (name, value) -> header(name, value) }
                if (resumeOffset > 0L) header("Range", "bytes=$resumeOffset-")
            }
            .build()

        Http.client.newCall(request).execute().use { response ->
            if (response.code == 416) {
                val rangeTotal = parseContentRangeTotal(response.header("Content-Range"))
                if (rangeTotal != null && rangeTotal == resumeOffset && resumeOffset > 0L) {
                    onProgress(resumeOffset, rangeTotal)
                    return@withContext resumeOffset
                }
                partFile.delete()
                metaFile.delete()
                return@withContext fetchDirectToFile(url, headers, partFile, metaFile, resumeKey, onProgress)
            }
            if (response.code !in 200..299) {
                throw DownloadHttpException(response.code, "Download failed (HTTP ${response.code})")
            }
            val body = response.body ?: throw EOFException("Download failed: empty response")
            val isPartial = resumeOffset > 0L && response.code == 206
            val contentRangeHeader = response.header("Content-Range")
            val rangeStart = parseContentRangeStart(contentRangeHeader)
            val append = isPartial && rangeStart == resumeOffset
            val total = if (append) {
                parseContentRangeTotal(contentRangeHeader)
                    ?: response.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0 }?.let { resumeOffset + it }
                    ?: existingMeta?.totalBytes?.takeIf { it > 0 }
            } else {
                partFile.parentFile?.mkdirs()
                response.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0 }
            }
            DownloadStore.writePartMeta(metaFile, resumeKey, total ?: -1L)
            FileOutputStream(partFile, append).use { sink ->
                var written = if (append) resumeOffset else 0L
                if (append && total != null) onProgress(written, total)
                val source = body.byteStream()
                val buffer = ByteArray(BUFFER_BYTES)
                var lastProgressMs = 0L
                var lastProgressFraction = 0f

                while (true) {
                    coroutineContext.ensureActive()
                    val read = source.read(buffer)
                    if (read == -1) break
                    sink.write(buffer, 0, read)
                    written += read
                    if (total != null) {
                        val now = SystemClock.elapsedRealtime()
                        val fraction = written.toFloat() / total
                        if (now - lastProgressMs >= PROGRESS_THROTTLE_MS ||
                            fraction - lastProgressFraction >= PROGRESS_THROTTLE_FRACTION ||
                            written >= total
                        ) {
                            onProgress(written, total)
                            lastProgressMs = now
                            lastProgressFraction = fraction
                        }
                    }
                }
                sink.flush()

                if (total != null && written < total) {
                    throw EOFException("Download stopped at ${written}B of $total — try again")
                }
                if (written == 0L) throw EOFException("Download failed: nothing was sent")
                DownloadStore.writePartMeta(metaFile, resumeKey, written)
                Log.d(TAG, "fetched ${written}B directly${if (append) " (resumed from ${resumeOffset}B)" else ""}")
                written
            }
        }
    }

    suspend fun fetchDirect(
        url: String,
        headers: Map<String, String>,
        sink: OutputStream,
        onProgress: (written: Long, total: Long) -> Unit,
    ): Long = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url)
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .build()

        Http.client.newCall(request).execute().use { response ->
            if (response.code !in 200..299) {
                throw DownloadHttpException(response.code, "Download failed (HTTP ${response.code})")
            }
            val body = response.body ?: throw EOFException("Download failed: empty response")
            val total = response.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0 }
            val source = body.byteStream()
            val buffer = ByteArray(BUFFER_BYTES)
            var written = 0L
            var lastProgressMs = 0L
            var lastProgressFraction = 0f

            while (true) {
                coroutineContext.ensureActive()
                val read = source.read(buffer)
                if (read == -1) break
                sink.write(buffer, 0, read)
                written += read
                if (total != null) {
                    val now = SystemClock.elapsedRealtime()
                    val fraction = written.toFloat() / total
                    if (now - lastProgressMs >= PROGRESS_THROTTLE_MS ||
                        fraction - lastProgressFraction >= PROGRESS_THROTTLE_FRACTION ||
                        written >= total
                    ) {
                        onProgress(written, total)
                        lastProgressMs = now
                        lastProgressFraction = fraction
                    }
                }
            }
            sink.flush()

            // A stated length that didn't all arrive is the one failure the
            // pending-row dance cannot catch on its own: nothing threw, so
            // committing would publish a file that looks whole and stops
            // halfway through the song.
            if (total != null && written < total) {
                throw EOFException("Download stopped at ${written}B of $total — try again")
            }
            if (written == 0L) throw EOFException("Download failed: nothing was sent")
            Log.d(TAG, "fetched ${written}B directly")
            written
        }
    }

    private fun parseContentRangeStart(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        return Regex("""bytes\s+(\d+)-""").find(header)?.groupValues?.get(1)?.toLongOrNull()
    }

    private fun parseContentRangeTotal(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        return header.substringAfter('/', "").trim().toLongOrNull()?.takeIf { it > 0L }
    }

    /**
     * Verify that a source URL is a file in the container it advertised before
     * it is allowed to become a download route.
     *
     * Some module backends label an HLS master playlist as FLAC. Downloading
     * that text faithfully produces a tiny `.flac` which no player can open;
     * rejecting it here lets the ordinary YouTube fallback take over instead.
     */
    suspend fun isDirectAudioFile(
        url: String,
        headers: Map<String, String>,
        format: StreamFormat,
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(url)
                .header("Range", "bytes=0-31")
                .apply { headers.forEach { (name, value) -> header(name, value) } }
                .build()
            Http.client.newCall(request).execute().use { response ->
                if (response.code !in 200..299) return@use false
                val type = response.header("Content-Type").orEmpty().lowercase()
                if ("mpegurl" in type || "vnd.apple.mpegurl" in type) return@use false
                val head = response.body?.byteStream()?.let { DownloadStore.readAtMost(it, 32) }
                    ?: return@use false
                DownloadStore.hasValidAudioHeader(head, format.codec)
            }
        }.onFailure { Log.w(TAG, "could not probe source file: ${it.message}") }.getOrDefault(false)
    }

    private fun open(url: String, position: Long, length: Long) = Http.client
        .newCall(
            Request.Builder()
                .url(url)
                .header("Range", "bytes=$position-${position + length - 1}")
                .apply {
                    StreamResolver.mediaHeadersFor(url)
                        .forEach { (name, value) -> header(name, value) }
                }
                .build(),
        )
        .execute()

    /**
     * How many bytes the whole track is.
     *
     * Every progressive googlevideo URL carries it as `clen`, which costs no
     * request at all. The `bytes=0-0` probe behind it is for the URLs that
     * don't — the extraction failsafe can produce one — and reads the total out
     * of the `Content-Range` header of a one-byte response.
     */
    private fun contentLength(url: String): Long? {
        url.toHttpUrlOrNull()?.queryParameter("clen")?.toLongOrNull()
            ?.takeIf { it > 0 }
            ?.let { return it }

        return runCatching {
            open(url, 0, 1).use { response ->
                response.header("Content-Range")
                    ?.substringAfter('/', "")
                    ?.toLongOrNull()
                    ?.takeIf { it > 0 }
            }
        }.onFailure { Log.w(TAG, "could not measure the track: ${it.message}") }.getOrNull()
    }

    private val REFUSAL_CODES = setOf(403, 404, 410)
}
