package com.music.raaga.playback

import android.os.SystemClock
import com.music.raaga.data.NerdStats
import com.music.raaga.data.TrackLog
import com.music.raaga.data.YtMusicRepository
import com.music.raaga.data.listentogether.ListenTogether
import com.music.raaga.data.settings.AppSettings
import com.music.raaga.data.sources.SourceResolver
import com.music.raaga.data.sources.SourceStream
import com.music.raaga.data.sources.StreamFormat
import com.music.raaga.data.sources.StreamLengthProbe
import com.music.raaga.data.sources.TrackMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * Direct Source Stream: a YouTube-queued track plays from a source ranked above YouTube from its
 * first note, and nothing is fetched for a track until it is about to play.
 */
object DirectSourceGate {

    private const val TAG = "Raaga"

    /** How far ahead of a transition the next track may be resolved and read ahead. */
    const val WINDOW_MS = 25_000L

    /**
     * How long playback waits for the sources before falling back to YouTube.
     * Shorter than [WINDOW_MS] so a window-opened lookup leaves time for the fallback to buffer.
     */
    const val LOOKUP_TIMEOUT_MS = 15_000L

    /**
     * Whether Direct Source Stream is on and has a source above YouTube to stream from.
     * Never active during a Listen Together party.
     */
    fun isActive(): Boolean =
        AppSettings.directSourceStream.value && !ListenTogether.state.value.inParty &&
            SourceResolver.directSources().isNotEmpty()

    private data class Open(val playing: Set<String>, val next: String?)

    private val open = MutableStateFlow(Open(emptySet(), null))

    /**
     * What is audible right now: the session's track and, mid-crossfade, the other player's.
     * A change closes the window on whatever was next.
     */
    fun onPlaying(mediaIds: Set<String>) {
        val now = open.value
        if (now.playing == mediaIds) return
        open.value = Open(mediaIds, now.next?.takeIf { it in mediaIds })
    }

    /** Opens the window on [mediaId]. Returns false when it was already open. */
    fun openNext(mediaId: String): Boolean {
        val now = open.value
        if (now.next == mediaId || mediaId in now.playing) return false
        open.value = now.copy(next = mediaId)
        return true
    }

    private fun Open.admits(mediaId: String) = mediaId in playing || mediaId == next

    /**
     * Suspends a resolve for [mediaId] until it is playing or next inside the window.
     */
    suspend fun awaitOpen(mediaId: String) {
        if (bypass.get() == true || !isActive() || open.value.admits(mediaId)) return
        TrackLog.d(TAG, "holding $mediaId until it is within ${WINDOW_MS / 1000}s of playing", about = mediaId)
        combine(open, AppSettings.directSourceStream, ListenTogether.state) { state, on, party ->
            !on || party.inParty || state.admits(mediaId)
        }.first { it }
        TrackLog.d(TAG, "released $mediaId", about = mediaId)
    }

    private val bypass = ThreadLocal<Boolean>()

    /** Runs [block] with the gate open, for external consumers such as Cast or Watch. */
    fun <T> ungated(block: () -> T): T {
        val was = bypass.get()
        bypass.set(true)
        try {
            return block()
        } finally {
            bypass.set(was)
        }
    }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private class Lookup(val work: Deferred<SourceStream?>, val startedAtMs: Long)

    private val lookups = ConcurrentHashMap<String, Lookup>()

    private val missed = object : LinkedHashMap<String, Long>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?) = size > KEPT
    }

    /**
     * The source stream for [videoId], shared between read-ahead and the player's resolve.
     */
    suspend fun lookup(videoId: String, target: TrackMatcher.Target): SourceStream? {
        synchronized(missed) {
            missed[videoId]?.let { at -> if (SystemClock.elapsedRealtime() - at < MISS_KEPT_MS) return null }
        }
        val fresh = Lookup(
            work = scope.async(TrackLog.about(videoId), start = CoroutineStart.LAZY) { find(videoId, target) },
            startedAtMs = SystemClock.elapsedRealtime(),
        )
        val running = lookups.putIfAbsent(videoId, fresh)
        if (running != null) {
            fresh.work.cancel()
        } else {
            fresh.work.invokeOnCompletion { lookups.remove(videoId, fresh) }
            fresh.work.start()
        }
        val lookup = running ?: fresh
        val waited = SystemClock.elapsedRealtime() - lookup.startedAtMs
        return withTimeoutOrNull(LOOKUP_TIMEOUT_MS - waited) { lookup.work.await() }
    }

    /** The lookup for [videoId] if it is still going past the wait deadline. */
    fun stillLooking(videoId: String): Deferred<SourceStream?>? = lookups[videoId]?.work

    private suspend fun find(videoId: String, target: TrackMatcher.Target): SourceStream? {
        val withLength = if (target.durationSec != null) target else target.copy(durationSec = youTubeLength(videoId))
        val answer = SourceResolver.directStream(withLength, rejects = { cutShort(it, withLength) })
        if (answer.stream == null && !answer.errored) {
            synchronized(missed) { missed[videoId] = SystemClock.elapsedRealtime() }
        }
        return answer.stream
    }

    private suspend fun youTubeLength(videoId: String): Int? = withTimeoutOrNull(LENGTH_TIMEOUT_MS) {
        YtMusicRepository.trackLinks(videoId).getOrNull()?.durationText?.let(TrackMatcher::secondsOf)
    }

    /** Refuses a short 30-second preview served under a full-length catalogue row. */
    private suspend fun cutShort(stream: SourceStream, target: TrackMatcher.Target): Boolean {
        val expectedSec = target.durationSec ?: return false
        if (StreamContainer.isManifest(stream.url)) return false
        val bytes = StreamLengthProbe.bytesOf(stream.url, stream.headers) ?: return false
        if (!StreamLengthProbe.tooShort(bytes, stream.format.isLossless == true, stream.format.kbps, expectedSec)) return false
        TrackLog.w(TAG, "'${target.title}': ${bytes / 1024}kB can't hold ${expectedSec}s — a preview; looking further")
        return true
    }

    /**
     * [videoId] started on YouTube because no source answered in time; hands over any in-flight
     * lookup to [QualityUpgrade] as usual.
     */
    fun startedOnYouTube(videoId: String, target: TrackMatcher.Target) {
        val pending = QualityUpgrade.settledForLess(
            mediaId = videoId,
            target = target,
            inFlight = stillLooking(videoId),
            playing = NerdStats.pickedBitrateKbps(videoId)?.let { StreamFormat(kbps = it) },
        )
        if (!pending) NerdStats.onLosslessRaceEnd(videoId)
    }

    private const val KEPT = 256
    private const val MISS_KEPT_MS = 30 * 60_000L
    private const val LENGTH_TIMEOUT_MS = 5_000L
}
