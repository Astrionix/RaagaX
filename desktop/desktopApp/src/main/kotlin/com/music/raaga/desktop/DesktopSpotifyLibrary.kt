package com.music.raaga.desktop

import com.music.raaga.data.DetailFilter
import com.music.raaga.data.model.SPOTIFY_PENDING_PREFIX
import com.music.raaga.data.model.Song
import com.music.raaga.data.model.isMatchPending
import com.music.raaga.data.settings.SongSort
import com.music.raaga.data.spotify.SPOTIFY_PAGE_PREFIX
import com.music.raaga.data.spotify.SpotifyImporter
import com.music.raaga.data.spotify.SpotifyLibrary
import com.music.raaga.data.spotify.SpotifyTrack
import com.music.raaga.data.spotify.matchSpotifyRowsStreaming
import com.music.raaga.data.visibleOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** The Library row that opens the Spotify account's playlists; the phone's browse id. */
internal const val SPOTIFY_LIBRARY_ID = "app:spotify"
internal const val SPOTIFY_SHELF = "Spotify"
private const val MATCH_PARALLELISM = 8

/**
 * Fills a Spotify playlist page the way the phone's `MainViewModel` does: Spotify's tracks stream
 * in page-by-page while matching starts immediately on page 1, prioritizing visible/nearby rows.
 */
internal suspend fun loadSpotifyPlaylist(
    playlistId: String,
    update: ((DesktopCollection) -> DesktopCollection) -> Unit,
) = coroutineScope {
    launch {
        runCatching { SpotifyLibrary.cover(playlistId) }.getOrNull()
            ?.let { cover -> update { it.copy(thumbnailUrl = cover) } }
    }
    val pageId = SPOTIFY_PAGE_PREFIX + playlistId
    val pages = Channel<List<SpotifyTrack>>(Channel.UNLIMITED)
    val tracksFlow = MutableStateFlow<List<SpotifyTrack>>(emptyList())
    val fetchDone = MutableStateFlow(false)
    var seededCount = 0
    val seededRows = MutableStateFlow<List<Song>>(emptyList())
    var fetchError: Throwable? = null

    val fetchJob = launch(Dispatchers.IO) {
        try {
            SpotifyLibrary.tracks(playlistId) { soFar ->
                pages.trySend(soFar)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            fetchError = t
        } finally {
            pages.close()
        }
    }

    val seedJob = launch {
        try {
            for (soFar in pages) {
                if (soFar.size > seededCount) {
                    val added = soFar.subList(seededCount, soFar.size).map { SpotifyImporter.resolveRow(it) }
                    seededCount = soFar.size
                    seededRows.value = seededRows.value + added
                    update { page -> page.copy(songs = page.songs + added, loading = false) }
                    tracksFlow.value = soFar
                }
            }
        } finally {
            fetchDone.value = true
        }
    }

    var lastKey: List<Any?>? = null
    var cachedOrder = emptyList<Int>()
    matchSpotifyRowsStreaming(
        tracksFlow = tracksFlow,
        fetchDone = fetchDone,
        parallelism = MATCH_PARALLELISM,
        order = { snapshot ->
            val sort = DesktopAppUiHost.detailSongSorts.value[pageId] ?: SongSort.DEFAULT
            val query = DetailFilter.queries.value[pageId]
            val anchor = DetailFilter.scrollPositions.value[pageId] ?: 0
            val key = listOf<Any?>(sort, query, anchor, snapshot.size)
            if (key != lastKey) {
                lastKey = key
                val rowsForSnapshot = seededRows.value.let {
                    when {
                        it.size == snapshot.size -> it
                        it.size > snapshot.size -> it.subList(0, snapshot.size)
                        else -> snapshot.map { t -> SpotifyImporter.resolveRow(t) }
                    }
                }
                cachedOrder = rowsForSnapshot.visibleOrder(sort, query, anchor)
            }
            cachedOrder
        },
        isAlreadyMatched = { _, track -> !SpotifyImporter.resolveRow(track).isMatchPending },
    ) { rowIndex, track, row ->
        update { page ->
            val at = if (rowIndex in page.songs.indices && page.songs[rowIndex].videoId == SPOTIFY_PENDING_PREFIX + track.id) {
                rowIndex
            } else {
                page.songs.indexOfFirst { it.videoId == SPOTIFY_PENDING_PREFIX + track.id }
            }
            if (at >= 0) page.copy(songs = page.songs.toMutableList().also { it[at] = row }) else page
        }
        true
    }

    fetchJob.join()
    seedJob.join()
    if (tracksFlow.value.isEmpty()) {
        fetchError?.let { throw it }
        update { it.copy(songs = emptyList(), loading = false) }
    }
}
