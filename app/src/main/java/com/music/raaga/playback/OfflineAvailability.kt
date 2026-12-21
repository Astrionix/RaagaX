package com.music.raaga.playback

import com.music.raaga.data.model.Song
import com.music.raaga.data.model.isUnresolvedSpotify
import com.music.raaga.download.Downloads

/**
 * Single source of truth for offline playability and queue navigation across UI,
 * [PlaybackService], [CrossfadeController], and media controls.
 */
object OfflineAvailability {

    /**
     * True when [song] is backed by an existing downloaded or device-local audio file.
     * Uses fast in-memory + `File.exists` (`file://`) checks safe for UI composition.
     */
    fun isLocallyPlayable(song: Song, savedDownloads: Map<String, String> = Downloads.saved.value): Boolean {
        if (song.isUnresolvedSpotify) return false
        song.localUri?.let { uri ->
            if ((uri.startsWith("file://") || uri.startsWith("content://")) &&
                !Downloads.isMissingLocalFile(uri)
            ) {
                return true
            }
        }
        val id = song.videoId
        if (id.startsWith("file://") || id.startsWith("content://")) {
            return !Downloads.isMissingLocalFile(id)
        }
        val savedUri = savedDownloads[id] ?: return false
        return !Downloads.isMissingLocalFile(savedUri)
    }

    /** True when [song] can be played under the current connectivity state. */
    fun isPlayable(
        song: Song,
        isOffline: Boolean,
        savedDownloads: Map<String, String> = Downloads.saved.value,
    ): Boolean {
        if (song.isUnresolvedSpotify) return false
        if (!isOffline) return true
        return isLocallyPlayable(song, savedDownloads)
    }

    /** First index in [songs] that can be played right now, or null if none. */
    fun firstPlayableIndex(
        songs: List<Song>,
        isOffline: Boolean,
        savedDownloads: Map<String, String> = Downloads.saved.value,
    ): Int? = songs.indices.firstOrNull { isPlayable(songs[it], isOffline, savedDownloads) }

    /**
     * Next index after [currentIndex] where `playable[index]` is true.
     * When [repeatAll] is true, wraps through `0..currentIndex` (returning other playable
     * items before self-looping on [currentIndex]).
     */
    fun findNextPlayableIndex(
        playable: List<Boolean>,
        currentIndex: Int,
        repeatAll: Boolean,
    ): Int? {
        if (playable.isEmpty()) return null
        val start = (currentIndex + 1).coerceAtLeast(0)
        for (i in start until playable.size) {
            if (playable[i]) return i
        }
        if (repeatAll) {
            val end = currentIndex.coerceIn(0, playable.lastIndex)
            for (i in 0 until end) {
                if (playable[i]) return i
            }
            if (currentIndex in playable.indices && playable[currentIndex]) {
                return currentIndex
            }
        }
        return null
    }

    /**
     * Previous index before [currentIndex] where `playable[index]` is true.
     * When [repeatAll] is true, wraps backwards from the end down to [currentIndex].
     */
    fun findPreviousPlayableIndex(
        playable: List<Boolean>,
        currentIndex: Int,
        repeatAll: Boolean,
    ): Int? {
        if (playable.isEmpty()) return null
        val start = (currentIndex - 1).coerceAtMost(playable.lastIndex)
        for (i in start downTo 0) {
            if (playable[i]) return i
        }
        if (repeatAll) {
            val stopAt = (currentIndex + 1).coerceAtMost(playable.size)
            for (i in playable.lastIndex downTo stopAt) {
                if (playable[i]) return i
            }
            if (currentIndex in playable.indices && playable[currentIndex]) {
                return currentIndex
            }
        }
        return null
    }

    /**
     * Walks a player timeline using [timelineStep] (linear or shuffled order) to locate
     * the next/previous index satisfying [isPlayable], bounded to [count] steps so sparse
     * or empty offline queues never loop indefinitely.
     */
    internal fun findPlayableInTimeline(
        count: Int,
        startIndex: Int,
        excludeStart: Boolean = false,
        timelineStep: (cursor: Int) -> Int,
        isPlayable: (Int) -> Boolean,
    ): Int? {
        if (count <= 0 || startIndex !in 0 until count) return null
        var cursor = startIndex
        var steps = 0
        while (steps < count) {
            val candidate = timelineStep(cursor)
            if (candidate !in 0 until count) break
            if ((!excludeStart || candidate != startIndex) && isPlayable(candidate)) {
                return candidate
            }
            if (candidate == startIndex) break
            cursor = candidate
            steps++
        }
        return null
    }
}

fun Song.isLocallyPlayable(savedDownloads: Map<String, String> = Downloads.saved.value): Boolean =
    OfflineAvailability.isLocallyPlayable(this, savedDownloads)
