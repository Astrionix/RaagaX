package com.music.raaga.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.music.raaga.data.settings.LibrarySort
import com.music.raaga.data.settings.LibraryViewType
import com.music.raaga.data.settings.SongSort
import kotlinx.coroutines.flow.StateFlow

/**
 * What the shared pages — Home, Explore, Library, Search and the rows they are
 * built from — need from the app around them: a handful of the user's settings
 * and which tracks are on disk.
 */
interface AppUiHost {
    /**
     * When true, swiping Start→End on a track row plays it next and End→Start adds it to the queue
     * (swapping the default directions).
     */
    val swipeToPlayNext: StateFlow<Boolean>

    val homeRecentsViewType: StateFlow<LibraryViewType>

    fun setHomeRecentsViewType(value: LibraryViewType)

    /** Playlist browse ids pinned to the front of the Library's Playlists shelf, in pin order. */
    val pinnedPlaylists: StateFlow<List<String>>

    /** How a Library "Show all" grid is ordered. */
    val librarySort: StateFlow<LibrarySort>

    /** Customize Home's saved order and hidden section keys. */
    val homeSectionOrder: StateFlow<List<String>>

    val homeHiddenSections: StateFlow<Set<String>>

    fun setHomeSections(order: List<String>, hidden: Set<String>)

    /** Per-page song sort (Default, A-Z, Date added). */
    val detailSongSorts: StateFlow<Map<String, SongSort>>

    fun setDetailSongSort(browseId: String, sort: SongSort)

    /** Video ids of the tracks already downloaded, for the mark on their rows. */
    @Composable
    fun downloadedIds(): Set<String>
}

object AppUi {
    @Volatile
    private var installed: AppUiHost? = null

    fun install(host: AppUiHost) {
        installed = host
    }

    val host: AppUiHost
        get() = checkNotNull(installed) { "AppUi.install was not called" }
}

val LocalPullToRefreshEnabled = staticCompositionLocalOf { true }
