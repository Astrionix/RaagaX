package com.music.raaga.desktop

import com.music.raaga.data.model.Song
import com.music.raaga.data.model.durationMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.prefs.Preferences

/**
 * Isolated transient preview audio player for Desktop Wrapped Stories.
 *
 * Lives strictly for the lifetime of an open Story deck so idle startup RAM stays untouched,
 * bypasses [DesktopListeningStats] / [DesktopPlaybackTracker] / Discord RPC, starts tracks near
 * their chorus or 30% hook aligned with [revealAtMs], and releases its decoder/audio thread
 * immediately when Story Mode closes.
 */
internal class DesktopWrappedAudioPlayer(
    initialVolume: Float,
) {
    private val preferences = Preferences.userRoot().node("com.music.raaga.desktop.wrapped")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val hookCache = ConcurrentHashMap<String, Long>()
    private val engine = DesktopPlaybackEngine(
        onEnded = {},
        onCrossfaded = {},
    ).apply {
        setCrossfadeSeconds(0)
        setAutomixEnabled(false)
        setSkipSilence(false)
        setVolume(initialVolume.coerceIn(0f, 1f))
    }

    private val _muted = MutableStateFlow(preferences.getBoolean(KEY_MUTED, false))
    val muted: StateFlow<Boolean> = _muted.asStateFlow()

    private val _playingSong = MutableStateFlow<Song?>(null)
    val playingSong: StateFlow<Song?> = _playingSong.asStateFlow()

    @Volatile
    private var baseVolume = initialVolume.coerceIn(0.15f, 1f)

    @Volatile
    private var held = false

    @Volatile
    private var currentTrackId: String? = null

    private var switchJob: Job? = null
    private var fadeJob: Job? = null

    fun setMuted(muted: Boolean) {
        _muted.value = muted
        preferences.putBoolean(KEY_MUTED, muted)
        if (muted) {
            engine.setVolume(0f)
        } else if (!held) {
            fadeTo(baseVolume, 220L)
        }
    }

    fun toggleMute(): Boolean {
        val next = !_muted.value
        setMuted(next)
        return next
    }

    fun setHeld(paused: Boolean) {
        held = paused
        if (paused) {
            engine.pause()
        } else if (currentTrackId != null && !_muted.value) {
            engine.play()
        }
    }

    fun show(song: Song?, revealAtMs: Long) {
        switchJob?.cancel()
        if (song == null || song.videoId.isBlank()) {
            currentTrackId = null
            _playingSong.value = null
            engine.pause()
            return
        }
        if (song.videoId == currentTrackId && engine.state.value.song?.videoId == song.videoId) {
            _playingSong.value = song
            if (!held && !_muted.value) engine.play()
            return
        }
        currentTrackId = song.videoId
        _playingSong.value = song

        switchJob = scope.launch {
            try {
                val startMs = resolveHookStartMs(song, revealAtMs)
                if (currentTrackId != song.videoId) return@launch
                engine.setVolume(0f)
                engine.load(song, playWhenReady = !held, startAtMs = startMs)
                if (!held && !_muted.value) {
                    fadeTo(baseVolume, FADE_IN_MS)
                }
            } catch (_: CancellationException) {
                // Superseded by next slide selection
            } catch (_: Throwable) {
                // Keep Wrapped story silent rather than crashing if a single preview stream fails
            }
        }
    }

    private suspend fun resolveHookStartMs(song: Song, revealAtMs: Long): Long {
        val baseHook = hookCache[song.videoId] ?: run {
            val durationMs = song.durationMillis()
                .takeIf { it > 0L }
                ?: DesktopBestPart.parseDurationTextMs(song.durationText)
            val lyrics = withTimeoutOrNull(LYRICS_TIMEOUT_MS) {
                DesktopLyricsClient.lookup(song, durationMs = durationMs).getOrNull()?.lines
            }.orEmpty()
            val picked = DesktopBestPart.pickStartMs(lyrics, durationMs)
            hookCache[song.videoId] = picked
            picked
        }
        return (baseHook + SNAP_LEAD_MS - revealAtMs).coerceAtLeast(0L)
    }

    private fun fadeTo(target: Float, durationMs: Long) {
        fadeJob?.cancel()
        fadeJob = scope.launch {
            val steps = 8
            val stepDelay = (durationMs / steps).coerceAtLeast(16L)
            for (i in 1..steps) {
                if (_muted.value || held) {
                    engine.setVolume(0f)
                    return@launch
                }
                val t = i.toFloat() / steps.toFloat()
                engine.setVolume(target * t)
                delay(stepDelay)
            }
        }
    }

    fun release() {
        switchJob?.cancel()
        fadeJob?.cancel()
        currentTrackId = null
        engine.setVolume(0f)
        engine.pause()
        scope.launch {
            runCatching { engine.shutdown(timeoutMs = 800L) }
            scope.cancel()
        }
    }

    private companion object {
        const val KEY_MUTED = "wrapped_muted"
        const val LYRICS_TIMEOUT_MS = 2_400L
        const val SNAP_LEAD_MS = 250L
        const val FADE_IN_MS = 450L
    }
}
