package com.music.raaga.data

import com.music.raaga.data.model.Song
import com.music.raaga.data.settings.SongSort
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Whether this track is a hit for a query typed into a page's filter box. */
fun Song.matchesSearch(query: String): Boolean =
    title.contains(query, ignoreCase = true) ||
        artist.contains(query, ignoreCase = true) ||
        albumName?.contains(query, ignoreCase = true) == true

/** The indices of these rows in the order [sortedForDetail] shows them — what a loader resolves first. */
fun List<Song>.detailOrder(sort: SongSort): List<Int> =
    mapIndexed { i, song -> song.copy(videoId = i.toString()) }.sortedForDetail(sort).map { it.videoId.toInt() }

fun List<Song>.sortedForDetail(sort: SongSort): List<Song> = when (sort) {
    SongSort.DEFAULT -> this
    SongSort.TITLE_ASC -> sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
    SongSort.TITLE_DESC -> sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.title })
    SongSort.DATE_ADDED_ASC -> withIndex()
        .sortedWith(
            compareBy<IndexedValue<Song>> { (_, song) ->
                song.localDateAddedSeconds ?: Long.MAX_VALUE
            }.thenBy { (position, _) -> position },
        )
        .map { it.value }
    SongSort.DATE_ADDED_DESC -> withIndex()
        .sortedWith(
            compareByDescending<IndexedValue<Song>> { (_, song) ->
                song.localDateAddedSeconds ?: Long.MIN_VALUE
            }.thenByDescending { (position, _) -> position },
        )
        .map { it.value }
}

/**
 * What each open page's filter box holds, by page id. Written by the page as it is typed into, read by the Spotify
 * matcher so a searched playlist resolves only the rows the search shows.
 */
object DetailFilter {
    private val _queries = MutableStateFlow<Map<String, String>>(emptyMap())
    val queries: StateFlow<Map<String, String>> = _queries.asStateFlow()

    private val _scrollPositions = MutableStateFlow<Map<String, Int>>(emptyMap())
    val scrollPositions: StateFlow<Map<String, Int>> = _scrollPositions.asStateFlow()

    fun set(browseId: String, query: String) = _queries.update {
        if (query.isBlank()) it - browseId else it + (browseId to query.trim())
    }

    fun setScrollPosition(browseId: String, index: Int) = _scrollPositions.update {
        if (index <= 0) it - browseId else it + (browseId to index)
    }

    fun clear(browseId: String) {
        _queries.update { it - browseId }
        _scrollPositions.update { it - browseId }
    }
}

private const val MATCH_AHEAD_WINDOW = 24
private const val MATCH_BEHIND_WINDOW = 4

/**
 * Reorders [order] so rows at and just ahead of [anchorIndex] come first, followed by
 * a small buffer above the viewport, then the rest of the list.
 */
internal fun prioritizeAroundAnchor(
    order: List<Int>,
    anchorIndex: Int,
    aheadWindow: Int = MATCH_AHEAD_WINDOW,
    behindWindow: Int = MATCH_BEHIND_WINDOW,
): List<Int> {
    if (anchorIndex <= 0 || order.size <= 1) return order
    val clamped = anchorIndex.coerceIn(0, order.lastIndex)
    val aheadEnd = minOf(order.size, clamped + aheadWindow)
    val nearStart = maxOf(0, clamped - behindWindow)
    return ArrayList<Int>(order.size).apply {
        for (i in clamped until aheadEnd) add(order[i])
        for (i in nearStart until clamped) add(order[i])
        for (i in aheadEnd until order.size) add(order[i])
        for (i in 0 until nearStart) add(order[i])
    }
}

/**
 * [detailOrder] narrowed to the rows [query] matches, optionally prioritized around [anchorIndex]
 * so rows currently on or near screen resolve before far-off tracks.
 */
fun List<Song>.visibleOrder(sort: SongSort, query: String?, anchorIndex: Int = 0): List<Int> =
    detailOrder(sort).let { order ->
        val filtered = if (query.isNullOrBlank()) order else order.filter { this[it].matchesSearch(query) }
        prioritizeAroundAnchor(filtered, anchorIndex)
    }
