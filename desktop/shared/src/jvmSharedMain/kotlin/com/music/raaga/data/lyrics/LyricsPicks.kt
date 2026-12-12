package com.music.raaga.data.lyrics

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

/**
 * The provider picked by hand in the player's lyrics drawer, per track, for as long as the app runs.
 */
object LyricsPicks {
    private val picks = ConcurrentHashMap<String, LyricsSource>()

    val version = MutableStateFlow(0)

    operator fun get(videoId: String): LyricsSource? = picks[videoId]

    operator fun set(videoId: String, source: LyricsSource) {
        picks[videoId] = source
        version.update { it + 1 }
    }
}
