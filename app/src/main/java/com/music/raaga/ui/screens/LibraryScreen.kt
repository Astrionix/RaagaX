package com.music.raaga.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.raaga.R
import com.music.raaga.data.LibrarySongAggregator
import com.music.raaga.data.YtMusicRepository
import com.music.raaga.data.model.HomeShelf
import com.music.raaga.data.model.LibraryPage
import com.music.raaga.data.model.ShelfItem
import com.music.raaga.data.model.Song
import com.music.raaga.data.model.UiState
import com.music.raaga.data.model.UserPlaylist
import com.music.raaga.ui.asUserPlaylist
import com.music.raaga.data.settings.AppSettings
import com.music.raaga.data.settings.LibrarySort
import com.music.raaga.data.spotify.LocalPlaylistStore
import com.music.raaga.data.spotify.SPOTIFY_PAGE_PREFIX
import com.music.raaga.data.spotify.SpotifyAccount
import com.music.raaga.download.DownloadStore
import com.music.raaga.download.Downloads
import com.music.raaga.download.SavedCollection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.music.raaga.ui.components.LIBRARY_GRID_SPACING
import com.music.raaga.ui.components.MessageState
import com.music.raaga.ui.components.PAGE_GUTTER
import com.music.raaga.ui.components.libraryGrid
import com.music.raaga.ui.icons.RaagaIcons
import com.music.raaga.ui.player.MeshGradientBackground
import com.music.raaga.ui.player.rememberArtworkColors
import com.music.raaga.ui.replay.ReplayCardRow
import com.music.raaga.ui.replay.ReplayHeroCard
import com.music.raaga.ui.replay.ReplayStoryPage
import com.music.raaga.ui.screens.library.AlbumsSubScreen
import com.music.raaga.ui.screens.library.ArtistsSubScreen
import com.music.raaga.ui.screens.library.DownloadedSubScreen
import com.music.raaga.ui.screens.library.ImportAndSourcesSubScreen
import com.music.raaga.ui.screens.library.LibraryCategory
import com.music.raaga.ui.screens.library.LibraryHub
import com.music.raaga.ui.screens.library.NewPlaylistSheet
import com.music.raaga.ui.screens.library.PlaylistsSubScreen
import com.music.raaga.ui.screens.library.RecentlyAddedSubScreen
import com.music.raaga.ui.screens.library.SongsSubScreen
import java.util.Locale

private data class ExtractedLibraryData(
    val playlists: List<ShelfItem>,
    val albums: List<ShelfItem>,
    val artists: List<ShelfItem>,
    val songs: List<Song>,
    val recentlyAdded: List<ShelfItem>,
)

/**
 * The Library tab, Apple Music style.
 *
 * Signed in, the page is a [LibraryHub]: a list of categories (Playlists,
 * Artists, Albums, Songs, Downloaded, Made for You, Genres), a Recently Added
 * grid and the Replay entry. Tapping a category crossfades into its own
 * sub-screen; Back returns to the hub.
 *
 * Signed out, there is no account library to categorise, so the page is the
 * on-device shelf (downloads, local files, WebDAV/SMB) plus a sign-in prompt.
 *
 * The liked list is still fetched — the rest of the app reads a track's rating
 * off it (see MainViewModel's `likeStatuses`) — and it feeds the Songs
 * sub-screen alongside the library songs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    signedIn: Boolean,
    state: UiState<LibraryPage>,
    listState: LazyListState,
    onShelfItemClick: (ShelfItem) -> Unit,
    onShelfItemLongPress: (ShelfItem) -> Unit,
    onNewPlaylist: () -> Unit,
    onImportSpotifyPlaylist: () -> Unit = {},
    /** A shelf's "Show all" — every row stops at five cards, this reaches the rest. */
    onShowAll: (HomeShelf) -> Unit,
    /** Replay's headline cards. Each opens the detailed page at its own chart. */
    replayCards: List<ReplayHeroCard>,
    replayHolder: String,
    replayMemberSince: String?,
    onOpenReplay: (ReplayStoryPage) -> Unit,
    onOpenLocalMusic: () -> Unit = {},
    onOpenSources: (() -> Unit)? = null,
    onOpenImportedPlaylist: ((String, String) -> Unit)? = null,
    onSignIn: () -> Unit,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues,
    /**
     * Playlists downloaded whole, as cards beside the device folders. Albums are
     * deliberately not here: the Downloads folder's Albums tab already groups
     * them from their tags.
     */
    downloadedPlaylists: List<SavedCollection> = emptyList(),
    activeCategory: LibraryCategory? = null,
    onNavigateCategory: ((LibraryCategory) -> Unit)? = null,
    onBackCategory: (() -> Unit)? = null,
    onSongClick: ((List<Song>, Int) -> Unit)? = null,
    onSongLongPress: ((Song) -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    onOpenAccount: (() -> Unit)? = null,
    onEditWebDav: (() -> Unit)? = null,
    onEditSmb: (() -> Unit)? = null,
    historySongs: List<Song> = emptyList(),
    onPlayQueue: ((List<Song>, String) -> Unit)? = null,
    onStartRadio: ((Song) -> Unit)? = null,
    onAddToQueue: ((List<Song>) -> Unit)? = null,
    onPlayNext: ((List<Song>) -> Unit)? = null,
    onAddToPlaylist: ((List<Song>) -> Unit)? = null,
    cachedUserPlaylists: List<UserPlaylist> = emptyList(),
) {
    val onDevice = stringResource(R.string.on_device)
    val scope = rememberCoroutineScope()
    var internalCategory by rememberSaveable { mutableStateOf<LibraryCategory?>(null) }
    val currentCategory = if (onNavigateCategory != null) activeCategory else internalCategory
    val navigateTo: (LibraryCategory) -> Unit = { cat ->
        when {
            cat == LibraryCategory.REPLAY -> onOpenReplay(ReplayStoryPage.INTRO)
            cat == LibraryCategory.LOCAL_MUSIC -> onOpenLocalMusic()
            onNavigateCategory != null -> onNavigateCategory(cat)
            else -> internalCategory = cat
        }
    }
    val goBack: () -> Unit = {
        if (onBackCategory != null) onBackCategory()
        else internalCategory = null
    }

    // Back leaves a sub-screen before it leaves the tab.
    if (onBackCategory == null) {
        BackHandler(enabled = currentCategory != null) {
            goBack()
        }
    }

    var showNewPlaylistSheet by remember { mutableStateOf(false) }

    val extracted = remember(state) {
        val page = (state as? UiState.Success)?.data
        val shelves = page?.shelves.orEmpty()
        val plList = shelves.firstOrNull { it.title.equals(PLAYLISTS, ignoreCase = true) }?.items.orEmpty()
        val alList = shelves.firstOrNull { it.title.equals("Albums", ignoreCase = true) }?.items.orEmpty()
        val arList = shelves.firstOrNull { it.title.equals("Artists", ignoreCase = true) }?.items.orEmpty() +
            shelves.firstOrNull { it.title.equals("Subscriptions", ignoreCase = true) }?.items.orEmpty()
        val sgList = (page?.librarySongs.orEmpty() + page?.likedSongs.orEmpty()).distinctBy { it.videoId }
        ExtractedLibraryData(
            playlists = plList,
            albums = alList,
            artists = arList.distinctBy { it.browseId ?: it.title },
            songs = sgList,
            recentlyAdded = (alList + plList).distinctBy { it.browseId ?: it.title },
        )
    }

    val context = LocalContext.current
    val localPlaylists by LocalPlaylistStore.playlists.collectAsStateWithLifecycle()
    val spotifyPlaylists by SpotifyAccount.playlists.collectAsStateWithLifecycle()
    val mergedPlaylists = remember(extracted.playlists, cachedUserPlaylists, localPlaylists, spotifyPlaylists) {
        val localItems = localPlaylists.map { lp ->
            ShelfItem(
                title = lp.title,
                subtitle = context.resources.getQuantityString(R.plurals.song_count_plural, lp.songs.size, lp.songs.size),
                thumbnailUrl = lp.songs.firstNotNullOfOrNull { it.thumbnailUrl },
                videoId = null,
                browseId = lp.browseId,
            )
        }
        val cachedItems = cachedUserPlaylists.map { up ->
            ShelfItem(
                title = up.title,
                subtitle = up.subtitle,
                thumbnailUrl = up.thumbnailUrl,
                videoId = null,
                browseId = up.browseId,
            )
        }
        val spotifyItems = spotifyPlaylists.map { sp ->
            ShelfItem(
                title = sp.name,
                subtitle = sp.owner.orEmpty(),
                thumbnailUrl = sp.imageUrl,
                videoId = null,
                browseId = SPOTIFY_PAGE_PREFIX + sp.id,
            )
        }
        (localItems + extracted.playlists + cachedItems + spotifyItems).distinctBy { it.browseId ?: it.title }
    }
    LaunchedEffect(extracted.songs, extracted.playlists, extracted.albums) {
        if (extracted.songs.isNotEmpty() || extracted.playlists.isNotEmpty() || extracted.albums.isNotEmpty()) {
            LibrarySongAggregator.syncAggregatedSongs(extracted.songs, extracted.playlists, extracted.albums)
        }
    }
    LaunchedEffect(Unit) {
        LibrarySongAggregator.syncOfflineSongs(context)
    }

    AnimatedContent(
        targetState = currentCategory,
        label = "LibraryNavigation",
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        modifier = modifier,
    ) { category ->
        when (category) {
            null -> LibraryHub(
                playlists = mergedPlaylists,
                recentlyAddedItems = extracted.recentlyAdded,
                downloadedPlaylists = downloadedPlaylists,
                onNavigateCategory = navigateTo,
                onShelfItemClick = onShelfItemClick,
                onNewPlaylist = { showNewPlaylistSheet = true },
                onShowAllRecentlyAdded = {
                    navigateTo(LibraryCategory.RECENTLY_ADDED)
                },
                onSongClick = { list, idx -> onSongClick?.invoke(list, idx) },
                replayCards = replayCards,
                onOpenReplay = onOpenReplay,
                onOpenSettings = { onOpenSettings?.invoke() },
                onOpenAccount = { onOpenAccount?.invoke() },
                refreshing = refreshing,
                onRefresh = {
                    LibrarySongAggregator.syncAggregatedSongs(extracted.songs, extracted.playlists, extracted.albums, forceRefresh = true)
                    LibrarySongAggregator.syncOfflineSongs(context, forceRefresh = true)
                    onRefresh()
                },
                pullState = pullState,
                listState = listState,
                contentPadding = contentPadding,
                signedIn = signedIn,
                onSignIn = onSignIn,
            )

            LibraryCategory.PLAYLISTS -> PlaylistsSubScreen(
                playlists = mergedPlaylists,
                onBack = goBack,
                onPlaylistClick = onShelfItemClick,
                onNewPlaylist = { showNewPlaylistSheet = true },
                bottomPadding = contentPadding.calculateBottomPadding(),
                modifier = Modifier.padding(top = contentPadding.calculateTopPadding()),
            )

            LibraryCategory.ARTISTS -> ArtistsSubScreen(
                artists = extracted.artists,
                onBack = goBack,
                onArtistClick = onShelfItemClick,
                bottomPadding = contentPadding.calculateBottomPadding(),
                modifier = Modifier.padding(top = contentPadding.calculateTopPadding()),
            )

            LibraryCategory.ALBUMS -> AlbumsSubScreen(
                albums = extracted.albums,
                onBack = goBack,
                onAlbumClick = onShelfItemClick,
                bottomPadding = contentPadding.calculateBottomPadding(),
                modifier = Modifier.padding(top = contentPadding.calculateTopPadding()),
            )

            LibraryCategory.SONGS -> SongsSubScreen(
                songs = extracted.songs,
                playlists = extracted.playlists,
                onBack = goBack,
                onSongClick = { list, idx -> onSongClick?.invoke(list, idx) },
                onSongLongPress = { song -> onSongLongPress?.invoke(song) },
                onAddToQueue = { list ->
                    if (onSongClick != null) onSongClick(list, 0)
                },
                onAddToPlaylist = onAddToPlaylist,
                bottomPadding = contentPadding.calculateBottomPadding(),
                modifier = Modifier.padding(top = contentPadding.calculateTopPadding()),
            )

            LibraryCategory.DOWNLOADED -> DownloadedSubScreen(
                onBack = goBack,
                onSongClick = { list, idx -> onSongClick?.invoke(list, idx) },
                onSongLongPress = { song -> onSongLongPress?.invoke(song) },
                onAddToQueue = { list ->
                    onAddToQueue?.invoke(list) ?: onSongClick?.invoke(list, 0)
                },
                onDeleteSong = { song ->
                    scope.launch {
                        val saved = Downloads.saved.value
                        val resolvedId = saved.entries
                            .firstOrNull { it.key == song.videoId || (song.localUri != null && it.value == song.localUri) }
                            ?.key
                        val deleted = if (resolvedId != null) {
                            Downloads.delete(context, resolvedId)
                        } else {
                            false
                        }
                        if (!deleted && song.localUri != null) {
                            withContext(Dispatchers.IO) {
                                DownloadStore.delete(context, Uri.parse(song.localUri))
                            }
                        }
                        LibrarySongAggregator.removeOfflineSong(song)
                        LibrarySongAggregator.syncOfflineSongs(context, forceRefresh = true)
                    }
                },
                onAddToPlaylist = onAddToPlaylist,
                bottomPadding = contentPadding.calculateBottomPadding(),
                modifier = Modifier.padding(top = contentPadding.calculateTopPadding()),
            )

            LibraryCategory.LOCAL_MUSIC -> {
                LaunchedEffect(Unit) {
                    onOpenLocalMusic()
                    goBack()
                }
                Box(Modifier.fillMaxSize())
            }



            LibraryCategory.IMPORT_AND_SOURCES -> ImportAndSourcesSubScreen(
                onBack = goBack,
                onEditWebDav = { onEditWebDav?.invoke() },
                onEditSmb = { onEditSmb?.invoke() },
                onImportSpotifyPlaylist = onImportSpotifyPlaylist,
                onOpenImportedPlaylist = { browseId, title ->
                    onOpenImportedPlaylist?.invoke(browseId, title)
                        ?: onShelfItemClick(
                            ShelfItem(
                                title = title,
                                subtitle = "",
                                thumbnailUrl = null,
                                videoId = null,
                                browseId = browseId,
                            ),
                        )
                },
                onOpenSources = { onOpenSources?.invoke() ?: onOpenSettings?.invoke() },
                onOpenSettings = { onOpenSettings?.invoke() },
                bottomPadding = contentPadding.calculateBottomPadding(),
                modifier = Modifier.padding(top = contentPadding.calculateTopPadding()),
            )

            LibraryCategory.RECENTLY_ADDED -> RecentlyAddedSubScreen(
                onBack = goBack,
                onSongClick = { list, idx -> onSongClick?.invoke(list, idx) },
                onSongLongPress = { song -> onSongLongPress?.invoke(song) },
                onShelfItemClick = onShelfItemClick,
                onAddToQueue = { list ->
                    onAddToQueue?.invoke(list) ?: if (onSongClick != null) onSongClick(list, 0) else Unit
                },
                onPlayNext = { list ->
                    onPlayNext?.invoke(list) ?: if (onSongClick != null) onSongClick(list, 0) else Unit
                },
                onAddToPlaylist = onAddToPlaylist,
                bottomPadding = contentPadding.calculateBottomPadding(),
                modifier = Modifier.padding(top = contentPadding.calculateTopPadding()),
            )

            LibraryCategory.REPLAY -> {
                androidx.compose.runtime.LaunchedEffect(Unit) {
                    onOpenReplay(ReplayStoryPage.INTRO)
                    goBack()
                }
                Box(Modifier.fillMaxSize())
            }
        }
    }

    if (showNewPlaylistSheet) {
        NewPlaylistSheet(
            onDismiss = { showNewPlaylistSheet = false },
            onCreate = { _, _, _ ->
                showNewPlaylistSheet = false
                onNewPlaylist()
            },
        )
    }
}

/**
 * The way in to Replay when there is not yet enough listening data to deal the
 * personalised cards. Painted with the same drifting mesh as the Replay cards
 * and the player backdrop, so it reads as lit by the user's own listening
 * rather than as a promo banner.
 */
@Composable
private fun ReplayBanner(card: ReplayHeroCard?, onClick: () -> Unit) {
    val palette = rememberArtworkColors(card?.artworkUrl)
    Box(
        Modifier
            .padding(horizontal = PAGE_GUTTER, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
    ) {
        Box(Modifier.matchParentSize()) {
            MeshGradientBackground(
                palette = palette,
                trackKey = card?.artworkUrl ?: "replay",
                // Not continuous: an endless phase animation under a 28dp blur
                // caused 32-58ms frame spikes while the Library feed scrolled.
                continuous = false,
                blurRadius = 28.dp,
            )
        }
        // Light horizontal scrim: just enough under the words on the left,
        // almost nothing over the colour on the right.
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.34f),
                            Color.Black.copy(alpha = 0.12f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.your_replay),
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                )
                Text(
                    text = card?.let { "${it.value} ${it.label.lowercase(Locale.ROOT)} · ${it.detail}" }
                        ?: stringResource(R.string.replay_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.82f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            Icon(
                imageVector = RaagaIcons.ChevronRight,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/**
 * The one shelf that can be written to: holding a card gets rename and delete
 * on top of the queue actions every other shelf's menu offers. Pinned
 * playlists lead, and the row ends with "+ New playlist" and "Import Spotify
 * playlist" action cards.
 */
@Composable
internal fun PlaylistShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: (ShelfItem) -> Unit,
    onNewPlaylist: () -> Unit,
    onImportSpotifyPlaylist: () -> Unit = {},
    onShowAll: () -> Unit,
    pinnedPlaylists: List<String> = emptyList(),
) {
    LibraryGridShelf(
        shelf = shelf,
        onItemClick = onItemClick,
        onItemLongPress = onItemLongPress,
        onShowAll = onShowAll,
        pinnedPlaylists = pinnedPlaylists,
        trailingCards = listOf(
            {
                NewShelfCard(
                    icon = RaagaIcons.Plus,
                    label = stringResource(R.string.new_playlist),
                    subtitle = stringResource(R.string.saved_to_youtube_music),
                    onClick = onNewPlaylist,
                )
            },
            {
                NewShelfCard(
                    icon = RaagaIcons.Download,
                    label = stringResource(R.string.import_spotify_playlist),
                    subtitle = stringResource(R.string.import_spotify_subtitle),
                    onClick = onImportSpotifyPlaylist,
                )
            },
        ),
    )
}

/** A Library shelf's preview row never swipes past this many cards. */
private const val LIBRARY_ROW_MAX_ITEMS = 5

/**
 * A Library shelf: a sideways-scrolling row of cards stopped at
 * [LIBRARY_ROW_MAX_ITEMS], with a "Show all" beside the title whenever there is
 * more, opening the rest as a vertical grid (see [LibraryGridPage]).
 *
 * [leadingCards] ride at the front of the row, [trailingCards] at the tail.
 */
@Composable
internal fun LibraryGridShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: (ShelfItem) -> Unit,
    onShowAll: () -> Unit,
    leadingCard: (@Composable () -> Unit)? = null,
    leadingCards: List<@Composable () -> Unit> = listOfNotNull(leadingCard),
    trailingCards: List<@Composable () -> Unit> = emptyList(),
    pinnedPlaylists: List<String> = emptyList(),
) {
    val leadingCount = leadingCards.size
    val visibleItems = shelf.items.take((LIBRARY_ROW_MAX_ITEMS - leadingCount).coerceAtLeast(0))
    val cardKeys = remember(visibleItems) { shelfCardKeys(visibleItems) }
    Column(Modifier.padding(bottom = 26.dp)) {
        SectionHeader(
            title = shelf.title,
            subtitle = shelf.subtitle,
            onShowAll = onShowAll.takeIf { shelf.items.size + leadingCount > LIBRARY_ROW_MAX_ITEMS },
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
        ) {
            leadingCards.forEachIndexed { index, card ->
                item(key = "leading_$index") { card() }
            }
            items(visibleItems.size, key = { cardKeys[it] }) { index ->
                val item = visibleItems[index]
                ShelfCard(
                    item = item,
                    onClick = { onItemClick(item) },
                    onLongPress = { onItemLongPress(item) },
                    isPinned = AppSettings.isPlaylistPinned(item.browseId) ||
                        AppSettings.isAlbumPinned(item.browseId) ||
                        (item.browseId != null && item.browseId in pinnedPlaylists),
                )
            }
            trailingCards.forEachIndexed { index, card ->
                item(key = "trailing_$index") { card() }
            }
        }
    }
}

/**
 * Everything a Library shelf's "Show all" opens onto — the same cards, at the
 * same [libraryGrid] width, run down the screen instead of stopping at one row.
 */
@Composable
fun LibraryGridPage(
    shelf: HomeShelf,
    gridState: LazyGridState,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: (ShelfItem) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onNewPlaylist: (() -> Unit)? = null,
    onImportSpotifyPlaylist: (() -> Unit)? = null,
) {
    // Re-read live: this page opens from a snapshot, and a pin toggled from its
    // own long-press menu must move the card immediately.
    val pinnedPlaylists by AppSettings.pinnedPlaylists.collectAsStateWithLifecycle()
    val pinnedAlbums by AppSettings.pinnedAlbums.collectAsStateWithLifecycle()
    val recentlyPlayed by AppSettings.recentlyPlayedReleases.collectAsStateWithLifecycle()
    val librarySort by AppSettings.librarySort.collectAsStateWithLifecycle()
    val isReleaseShelf = shelf.title == PLAYLISTS || shelf.title == YtMusicRepository.ALBUMS_SHELF
    val orderedShelf = if (isReleaseShelf) shelf.recentFirst(recentlyPlayed) else shelf
    val sortedShelf = orderedShelf.pinnedAndSorted(pinnedPlaylists + pinnedAlbums, librarySort)
    val cardKeys = remember(sortedShelf.items) { shelfCardKeys(sortedShelf.items) }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val grid = libraryGrid(maxWidth - PAGE_GUTTER * 2)
        LazyVerticalGrid(
            columns = GridCells.Fixed(grid.columns),
            state = gridState,
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.padding(horizontal = PAGE_GUTTER),
        ) {
            items(sortedShelf.items.size, key = { cardKeys[it] }) { index ->
                val item = sortedShelf.items[index]
                ShelfCard(
                    item = item,
                    onClick = { onItemClick(item) },
                    onLongPress = { onItemLongPress(item) },
                    modifier = Modifier.fillMaxWidth(),
                    isPinned = AppSettings.isPlaylistPinned(item.browseId) || AppSettings.isAlbumPinned(item.browseId),
                )
            }
            if (onNewPlaylist != null) {
                item(key = "trailing_new") {
                    NewShelfCard(
                        icon = RaagaIcons.Plus,
                        label = stringResource(R.string.new_playlist),
                        subtitle = stringResource(R.string.saved_to_youtube_music),
                        onClick = onNewPlaylist,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (onImportSpotifyPlaylist != null) {
                item(key = "trailing_import") {
                    NewShelfCard(
                        icon = RaagaIcons.Download,
                        label = stringResource(R.string.import_spotify_playlist),
                        subtitle = stringResource(R.string.import_spotify_subtitle),
                        onClick = onImportSpotifyPlaylist,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** Moves the cards listed in [pinned] to the front, in pin order. */
internal fun HomeShelf.pinnedFirst(pinned: List<String>): HomeShelf {
    if (pinned.isEmpty()) return this
    val (pinnedItems, seen) = collectPinned(pinned)
    if (pinnedItems.isEmpty()) return this
    return copy(items = pinnedItems + items.filter { it.browseId !in seen })
}

/**
 * Moves whichever of this shelf's cards are in [recent] to the front, latest
 * played first, leaving the ones never played in their existing order behind
 * them. Pins go on after this, so they stay ahead of it.
 */
internal fun HomeShelf.recentFirst(recent: List<String>): HomeShelf {
    if (recent.isEmpty()) return this
    val rank = HashMap<String, Int>(recent.size * 2)
    recent.forEachIndexed { index, id ->
        rank.putIfAbsent(id, index)
        val raw = id.removePrefix("VL")
        if (id.startsWith("VL") || id.startsWith("PL")) {
            rank.putIfAbsent(raw, index)
            rank.putIfAbsent("VL$raw", index)
        }
    }
    return copy(items = items.sortedBy { it.browseId?.let(rank::get) ?: Int.MAX_VALUE })
}

/**
 * Pinned releases always lead the grid; the unpinned remainder is sorted
 * according to [sort].
 */
private fun HomeShelf.pinnedAndSorted(pinned: List<String>, sort: LibrarySort): HomeShelf {
    if (title != PLAYLISTS && title != YtMusicRepository.ALBUMS_SHELF) return sortedForLibrary(sort)
    val (pinnedItems, seen) = collectPinned(pinned)
    val unpinned = items.filter { it.browseId !in seen }
    val sortedUnpinned = when (sort) {
        LibrarySort.DEFAULT -> unpinned
        LibrarySort.TITLE_ASC -> unpinned.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        LibrarySort.TITLE_DESC ->
            unpinned.sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.title })
    }
    return copy(items = pinnedItems + sortedUnpinned)
}

/** Matches pinned ids (with or without the "VL" prefix) to this shelf's cards. */
private fun HomeShelf.collectPinned(pinned: List<String>): Pair<List<ShelfItem>, Set<String>> {
    val pinnedItems = mutableListOf<ShelfItem>()
    val seen = mutableSetOf<String>()
    for (pinId in pinned) {
        val rawPin = pinId.removePrefix("VL")
        val match = items.firstOrNull { item ->
            val bId = item.browseId ?: return@firstOrNull false
            (bId == pinId || bId == rawPin || bId == "VL$rawPin") && bId !in seen
        }
        val id = match?.browseId
        if (match != null && id != null) {
            pinnedItems.add(match)
            seen.add(id)
        }
    }
    return pinnedItems to seen
}

/** A card's title is all a Library shelf carries, so everything but DEFAULT sorts on it. */
private fun HomeShelf.sortedForLibrary(sort: LibrarySort): HomeShelf = when (sort) {
    LibrarySort.DEFAULT -> this
    LibrarySort.TITLE_ASC -> copy(items = items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }))
    LibrarySort.TITLE_DESC -> copy(
        items = items.sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.title }),
    )
}

/** The library feed whose cards are the account's own — see [PlaylistShelf]. */
private const val PLAYLISTS = YtMusicRepository.PLAYLISTS_SHELF

/**
 * One key per card in a shelf row or grid, unique however the cards repeat. A lazy list or
 * grid throws on a key it has seen twice, and two cards can share a browse id (a shelf that
 * lists one twice) or, with none, a title. Prefixed so no card's key can collide with a
 * leading or trailing card's key.
 */
internal fun shelfCardKeys(items: List<ShelfItem>): List<String> {
    val seen = HashMap<String, Int>()
    return items.map { item ->
        val base = "card:" + (item.browseId ?: item.videoId ?: item.title)
        val count = (seen[base] ?: 0) + 1
        seen[base] = count
        if (count == 1) base else "$base#$count"
    }
}
