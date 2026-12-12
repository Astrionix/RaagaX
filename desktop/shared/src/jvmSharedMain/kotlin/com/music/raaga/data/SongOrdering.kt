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

    fun set(browseId: String, query: String) = _queries.update {
        if (query.isBlank()) it - browseId else it + (browseId to query.trim())
    }
}

/** [detailOrder] narrowed to the rows [query] matches — the indices a page shows, top first. */
fun List<Song>.visibleOrder(sort: SongSort, query: String?): List<Int> =
    detailOrder(sort).let { order -> if (query.isNullOrBlank()) order else order.filter { this[it].matchesSearch(query) } }
