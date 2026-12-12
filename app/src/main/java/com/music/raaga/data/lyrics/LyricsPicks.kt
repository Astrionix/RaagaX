package com.music.raaga.data.lyrics

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

/**
 * The provider picked by hand in the player's lyrics drawer, per track, for as long as the app runs.
 *
 * Leaving a song (for its music video, or for another track) and coming back keeps the user's
 * manual provider selection intact across player and lock screen lookups.
 */
object LyricsPicks {
    private val picks = ConcurrentHashMap<String, LyricsSource>()

    /** Bumped on every pick, so a lookup running outside the player can redo its own. */
    val version = MutableStateFlow(0)

    operator fun get(videoId: String): LyricsSource? = picks[videoId]

    operator fun set(videoId: String, source: LyricsSource) {
        picks[videoId] = source
        version.update { it + 1 }
    }
}
