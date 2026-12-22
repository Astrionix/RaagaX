package com.music.raaga.playback

import com.music.raaga.playback.karaoke.KaraokeStems
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * The karaoke switch, shared by the lyrics page that flips it and the engine
 * whose [KaraokeProcessor]s act on it. Not saved: coming back to an app that
 * plays every song without its singer, a session after asking for one, would
 * read as broken rather than remembered.
 */
object Karaoke {
    private val _enabled = MutableStateFlow(false)
    private val _unavailable = MutableStateFlow(false)
    private val _level = MutableStateFlow(1f)
    private val _neural = MutableStateFlow(false)
    private val _warm = MutableStateFlow(false)
    private val showing = AtomicInteger(0)

    @Volatile
    private var track: String? = null

    /** Controls whether opening lyrics automatically starts background stem warming. */
    @Volatile
    var autoWarmEnabled: Boolean = true

    val enabled: StateFlow<Boolean> = _enabled
    val level: StateFlow<Float> = _level
    val unavailable: StateFlow<Boolean> = _unavailable
    val neural: StateFlow<Boolean> = _neural
    val warm: StateFlow<Boolean> = _warm

    fun setEnabled(value: Boolean) {
        _enabled.value = value
        if (!value) {
            _unavailable.value = false
            _neural.value = false
        }
        KaraokeStems.wake()
    }

    fun setLevel(value: Float) {
        _level.value = value.coerceIn(0f, 1f)
    }

    fun reportUnavailable(value: Boolean) {
        _unavailable.value = value && _enabled.value
    }

    fun reportNeural(value: Boolean) {
        _neural.value = value && _enabled.value
    }

    fun trackChanged(id: String?) {
        if (id == track) return
        track = id
        if (_enabled.value) setEnabled(false)
        KaraokeStems.retainOnly(id)
    }

    fun lyricsShown(): () -> Unit {
        if (!autoWarmEnabled) return {}
        if (showing.incrementAndGet() == 1) {
            _warm.value = true
            KaraokeStems.wake()
        }
        val released = AtomicBoolean(false)
        return {
            if (released.compareAndSet(false, true) && showing.decrementAndGet() == 0) {
                _warm.value = false
            }
        }
    }
}
