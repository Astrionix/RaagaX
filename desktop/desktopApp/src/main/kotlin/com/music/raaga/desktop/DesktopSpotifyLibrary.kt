package com.music.raaga.desktop

import com.music.raaga.data.DetailFilter
import com.music.raaga.data.model.SPOTIFY_PENDING_PREFIX
import com.music.raaga.data.model.isMatchPending
import com.music.raaga.data.settings.SongSort
import com.music.raaga.data.spotify.SPOTIFY_PAGE_PREFIX
import com.music.raaga.data.spotify.SpotifyImporter
import com.music.raaga.data.spotify.SpotifyLibrary
import com.music.raaga.data.spotify.asPendingSong
import com.music.raaga.data.spotify.matchSpotifyRows
import com.music.raaga.data.visibleOrder
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** The Library row that opens the Spotify account's playlists; the phone's browse id. */
internal const val SPOTIFY_LIBRARY_ID = "app:spotify"
internal const val SPOTIFY_SHELF = "Spotify"
private const val MATCH_PARALLELISM = 8

/**
 * Fills a Spotify playlist page the way the phone's `MainViewModel` does: Spotify's tracks as each
 * page of them arrives, then every row swapped in place for its YouTube Music match, or marked missing.
 */
internal suspend fun loadSpotifyPlaylist(
    playlistId: String,
    update: ((DesktopCollection) -> DesktopCollection) -> Unit,
) = coroutineScope {
    launch {
        runCatching { SpotifyLibrary.cover(playlistId) }.getOrNull()
            ?.let { cover -> update { it.copy(thumbnailUrl = cover) } }
    }
    val tracks = SpotifyLibrary.tracks(playlistId) { soFar ->
        update { it.copy(songs = soFar.map { t -> SpotifyImporter.resolveRow(t) }, loading = false) }
    }
    if (tracks.isEmpty()) {
        update { it.copy(songs = emptyList(), loading = false) }
        return@coroutineScope
    }
    val rows = tracks.map { SpotifyImporter.resolveRow(it) }
    update { it.copy(songs = rows, loading = false) }
    if (rows.none { it.isMatchPending }) return@coroutineScope
    val pageId = SPOTIFY_PAGE_PREFIX + playlistId
    var orderKey: Pair<SongSort, String?>? = null
    var order = emptyList<Int>()
    matchSpotifyRows(
        tracks,
        MATCH_PARALLELISM,
        order = {
            val key = (DesktopAppUiHost.detailSongSorts.value[pageId] ?: SongSort.DEFAULT) to DetailFilter.queries.value[pageId]
            if (key != orderKey) { orderKey = key; order = rows.visibleOrder(key.first, key.second) }
            order
        },
        alreadyMatched = { !rows[it].isMatchPending },
    ) { track, row ->
        update { page ->
            val at = page.songs.indexOfFirst { it.videoId == SPOTIFY_PENDING_PREFIX + track.id }
            if (at >= 0) page.copy(songs = page.songs.toMutableList().also { it[at] = row }) else page
        }
        true
    }
}
