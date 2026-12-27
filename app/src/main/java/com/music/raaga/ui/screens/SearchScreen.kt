package com.music.raaga.ui.screens

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer


import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import coil3.compose.AsyncImage
import com.music.raaga.data.model.EntityType
import com.music.raaga.data.model.BrowseItem
import com.music.raaga.data.model.BrowseType
import com.music.raaga.data.model.ROW_ART_PX
import com.music.raaga.data.model.SearchFilter
import com.music.raaga.data.model.artworkAt
import com.music.raaga.data.model.SearchResult
import com.music.raaga.data.model.Song
import com.music.raaga.data.model.UiState
import com.music.raaga.R
import com.music.raaga.data.model.SearchHistoryEntity
import com.music.raaga.ui.components.MessageState
import com.music.raaga.ui.components.PAGE_GUTTER
import com.music.raaga.ui.components.ROW_DIVIDER_INSET
import com.music.raaga.ui.components.SearchField
import com.music.raaga.ui.components.SongRow
import com.music.raaga.ui.components.SongSwipeAction
import com.music.raaga.ui.components.SwipeToQueueBox
import com.music.raaga.ui.components.thumbnailBorder
import com.music.raaga.ui.components.songListSkeleton
import com.music.raaga.ui.haptics.Haptic
import com.music.raaga.ui.haptics.rememberHaptics
import java.util.Locale


/**
 * Where Search's promoted "Top result" card sits, in window coordinates. A
 * recognized song flies its cover and title into these rectangles, so the
 * handoff lands on the result it becomes instead of the search field.
 */
data class TopResultBounds(
    val videoId: String,
    val songTitle: String,
    val songArtist: String,
    val artwork: Rect,
    val title: Rect,
    val artist: Rect,
)

@Composable
fun SearchScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    filter: SearchFilter,
    onFilterChange: (SearchFilter) -> Unit,
    results: UiState<List<SearchResult>>?,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
    listState: LazyListState,
    scrollResetTrigger: Int,
    onScrollResetHandled: () -> Unit = {},
    focusRequested: Boolean,
    onFocusHandled: () -> Unit,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    onSongSwipe: (Song, SongSwipeAction) -> Unit,
    onTopResultPlay: (Song) -> Unit,
    onTopResultPlaylist: (Song) -> Unit,
    onBrowseClick: (BrowseItem) -> Unit,
    /**
     * Holding an album or playlist hit rather than tapping it — the same menu
     * the shelves open, so a release found by searching can go on the queue
     * without a trip through its page.
     */
    onBrowseLongPress: ((BrowseItem) -> Unit)? = null,
    history: List<SearchHistoryEntity>,
    suggestions: List<String>,
    typeaheadResults: List<SearchResult>,
    onSubmit: () -> Unit,
    onSuggestionClick: (String) -> Unit,
    onHistoryClick: (SearchHistoryEntity) -> Unit,
    onHistoryRemove: (String) -> Unit,
    onHistoryClear: () -> Unit,
    /** Long-press handler for typeahead rows — opens the song actions sheet. */
    onTypeaheadLongPress: ((Song) -> Unit)? = null,
    onVoiceSearch: (() -> Unit)? = null,
    onTopResultBounds: ((TopResultBounds) -> Unit)? = null,
    onSearchFieldBounds: ((Rect) -> Unit)? = null,
    topResultPulseTrigger: Int = 0,
    searchFieldPulseTrigger: Int = 0,
    forceTopResult: Boolean = false,
    searchingAddons: Boolean = false,
    addonResults: UiState<List<Song>>? = null,
    addonHistory: List<String> = emptyList(),
    onAddonHistoryClick: (String) -> Unit = {},
    onAddonHistoryRemove: (String) -> Unit = {},
    onAddonHistoryClear: () -> Unit = {},
    onAddonSongClick: (List<Song>, Int) -> Unit = onSongClick,
    sourceSwitcher: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissKeyboard: () -> Unit = {
        focusManager.clearFocus()
        keyboardController?.hide() ?: Unit
    }
    LaunchedEffect(focusRequested) {
        if (focusRequested) {
            focusRequester.requestFocus()
            keyboardController?.show()
            onFocusHandled()
        }
    }
    // Search keeps one list state while its contents change. Reset it for each
    // new request so choosing a recent search cannot inherit the history's
    // previous scroll position (or a previous result page's position), and mark
    // the trigger handled so navigating back from a detail page does not snap
    // back to index 0.
    LaunchedEffect(scrollResetTrigger) {
        if (scrollResetTrigger > 0) {
            listState.scrollToItem(0)
            onScrollResetHandled()
        }
    }
    // A non-empty suggestion list means the field is mid-edit — see
    // MainViewModel.suggestions. Nothing below it is worth showing while it is
    // up: the results are for whatever was searched before this edit began,
    // and so are the filter tabs above them.
    val suggesting = suggestions.isNotEmpty() && !searchingAddons
    // Live media results arrive from the parallel typeahead pipeline; show
    // them only while the user is still typing (suggestions visible), so they
    // appear as a dropdown beneath the text completions rather than floating
    // after the search has committed.
    val showTypeahead = typeaheadResults.isNotEmpty() && suggesting
    LaunchedEffect(listState, results, loadingMore, searchingAddons) {
        if (results !is UiState.Success || searchingAddons) return@LaunchedEffect
        snapshotFlow {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            shouldTriggerSearchLoadMore(
                loadingMore = loadingMore,
                lastVisibleIndex = lastVisible,
                totalItemsCount = layout.totalItemsCount,
            )
        }
            .distinctUntilChanged()
            .collect { shouldLoad ->
                if (shouldLoad) onLoadMore()
            }
    }
    // Dismiss the keyboard once the listener starts dragging the list so
    // suggestions and results get the full viewport without an extra Back tap.
    val scrollToDismissConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && abs(available.y) > 2f) {
                    dismissKeyboard()
                }
                return Offset.Zero
            }
        }
    }
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val effectiveBottomPadding = resolveSearchBottomPadding(
        contentBottomPadding = contentPadding.calculateBottomPadding(),
        imeBottomPadding = imeBottom,
    )

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .nestedScroll(scrollToDismissConnection),
        // The FrostedTopBar sits above index 0, while the search field and
        // filter chips scroll inside the list beneath it like every other tab's
        // top content so results can use the full vertical height.
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding(),
            bottom = effectiveBottomPadding,
        ),
    ) {
        item(key = "search:field") {
            Column(modifier = Modifier.fillMaxWidth()) {
                SearchField(
                    query = query,
                    onQueryChange = onQueryChange,
                    onSubmit = onSubmit,
                    focusRequester = focusRequester,
                    placeholder = if (searchingAddons) {
                        stringResource(R.string.search_addons_hint)
                    } else {
                        stringResource(R.string.search_hint)
                    },
                    onVoiceSearch = onVoiceSearch,
                    pulseTrigger = searchFieldPulseTrigger,
                    modifier = Modifier
                        .onGloballyPositioned { onSearchFieldBounds?.invoke(it.boundsInWindow()) }
                        .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, bottom = 4.dp),
                )
                if (sourceSwitcher != null) {
                    AnimatedVisibility(
                        visible = query.isEmpty(),
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        Box(Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, bottom = 4.dp)) {
                            sourceSwitcher()
                        }
                    }
                }
                // The filters only mean something once there is a result set to narrow;
                // they stay up for an empty or failed search too, or picking a filter
                // that finds nothing would take away the control needed to leave it.
                if (results != null && !suggesting && !searchingAddons) {
                    SearchFilterTabs(
                        filter = filter,
                        onFilterChange = {
                            dismissKeyboard()
                            onFilterChange(it)
                        },
                    )
                }
            }
        }
        when {
            searchingAddons -> addonSearchResults(
                query = query.trim(),
                results = addonResults,
                addonHistory = addonHistory,
                onAddonHistoryClick = { term ->
                    dismissKeyboard()
                    onAddonHistoryClick(term)
                },
                onAddonHistoryRemove = onAddonHistoryRemove,
                onAddonHistoryClear = onAddonHistoryClear,
                onSongClick = { songs, index ->
                    dismissKeyboard()
                    onAddonSongClick(songs, index)
                },
                onSongLongPress = onSongLongPress,
                onSongSwipe = onSongSwipe,
            )
            suggesting -> {
                searchSuggestions(
                    suggestions = suggestions,
                    typedQuery = query,
                    showTypeahead = showTypeahead,
                    // Picking one is done typing, so the keyboard comes down
                    // with it and the results get the whole screen.
                    onClick = { term ->
                        dismissKeyboard()
                        onSuggestionClick(term)
                    },
                    onFill = onQueryChange,
                )
                if (showTypeahead) {
                    searchTypeaheadDropdown(
                        typeaheadResults = typeaheadResults,
                        onSongClick = { song ->
                            dismissKeyboard()
                            onTopResultPlay(song)
                        },
                        onSongLongPress = onTypeaheadLongPress,
                        onSongSwipe = onSongSwipe,
                        onBrowseClick = { item ->
                            dismissKeyboard()
                            onBrowseClick(item)
                        },
                    )
                }
            }
            results == null -> if (history.isEmpty()) {
                item {
                    if (filter == SearchFilter.LYRICS) {
                        MessageState("Search by song lyrics.\nType any phrase or line you remember.")
                    } else {
                        MessageState(stringResource(R.string.search_empty))
                    }
                }
            } else {
                recentSearches(
                    history = history,
                    onClick = { entity ->
                        dismissKeyboard()
                        onHistoryClick(entity)
                    },
                    onRemove = onHistoryRemove,
                    onClear = onHistoryClear,
                    onSongSwipe = onSongSwipe,
                    onSongLongPress = onSongLongPress,
                )
            }
            results is UiState.Loading -> songListSkeleton(circular = filter == SearchFilter.ARTISTS)
            results is UiState.Error -> item { MessageState(results.message) }
            results is UiState.Success -> {
                if (results.data.isEmpty()) {
                    item {
                        if (filter == SearchFilter.LYRICS) {
                            MessageState("No songs found matching these lyrics.\nTry searching with different words or a shorter line.")
                        } else {
                            MessageState("No results found.\nTry a different search term.")
                        }
                    }
                } else {
                val tracks = results.data
                    .mapNotNull { row -> when (row) {
                        is SearchResult.TopTrack -> row.song
                        is SearchResult.Track -> row.song
                        is SearchResult.Browse -> null
                        else -> null
                    } }
                val topResult = results.data.filterIsInstance<SearchResult.TopTrack>().firstOrNull()
                    ?: if (forceTopResult) results.data.filterIsInstance<SearchResult.Track>().firstOrNull()?.let { SearchResult.TopTrack(it.song) } else null
                if (filter == SearchFilter.ALL && topResult != null) {
                    item(key = "search:top-result:${topResult.song.videoId}") {
                        SwipeToQueueBox(
                            onSwipeToQueue = { action -> onSongSwipe(topResult.song, action) },
                        ) {
                            TopResultCard(
                                song = topResult.song,
                                onPlay = {
                                    dismissKeyboard()
                                    onTopResultPlay(topResult.song)
                                },
                                onPlaylist = { onTopResultPlaylist(topResult.song) },
                                onLongPress = { onSongLongPress(topResult.song) },
                                pulseTrigger = topResultPulseTrigger,
                                onBounds = { artwork, title, artist ->
                                    onTopResultBounds?.invoke(
                                        TopResultBounds(
                                            videoId = topResult.song.videoId,
                                            songTitle = topResult.song.title,
                                            songArtist = topResult.song.artist,
                                            artwork = artwork,
                                            title = title,
                                            artist = artist,
                                        ),
                                    )
                                },
                            )
                        }
                    }
                }
                searchSections(results.data, filter).forEach { section ->
                    section.title?.let { title ->
                        item(key = "search-section:$title") {
                            Text(
                                text = title,
                                modifier = Modifier.padding(
                                    start = PAGE_GUTTER,
                                    end = PAGE_GUTTER,
                                    top = 16.dp,
                                    bottom = 6.dp,
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    itemsIndexed(
                        items = section.rows,
                        key = { index, row ->
                            when (row) {
                                is SearchResult.TopTrack -> "top_${row.song.videoId}_$index"
                                is SearchResult.Track -> "track_${row.song.videoId}_$index"
                                is SearchResult.Browse -> "browse_${row.item.browseId}_$index"
                            }
                        },
                    ) { index, row ->
                        when (row) {
                            is SearchResult.TopTrack -> Unit
                            is SearchResult.Track -> SongRow(
                                song = row.song,
                                onClick = {
                                    dismissKeyboard()
                                    onSongClick(tracks, tracks.indexOf(row.song).coerceAtLeast(0))
                                },
                                onLongPress = { onSongLongPress(row.song) },
                                onSwipeToQueue = { action -> onSongSwipe(row.song, action) },
                            )
                            is SearchResult.Browse -> BrowseRow(
                                item = row.item,
                                onClick = {
                                    dismissKeyboard()
                                    onBrowseClick(row.item)
                                },
                                onLongPress = onBrowseLongPress?.let { { it(row.item) } },
                            )
                        }
                        if (index < section.rows.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = ROW_DIVIDER_INSET),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                }
                if (loadingMore) {
                    songListSkeleton(
                        count = 3,
                        keyPrefix = "skeleton:search:more",
                        circular = filter == SearchFilter.ARTISTS,
                    )
                }
                }
            }
        }
    }
}

/**
 * Returns the bottom content padding for the Search list once the IME inset is
 * subtracted so items scroll cleanly above an open keyboard while still
 * clearing the floating bottom bars when the keyboard is closed.
 */
internal fun resolveSearchBottomPadding(
    contentBottomPadding: Dp,
    imeBottomPadding: Dp,
    fallbackBottomPadding: Dp = 16.dp,
): Dp = (contentBottomPadding - imeBottomPadding).coerceAtLeast(fallbackBottomPadding)

/** Returns true when the search results list has scrolled near its tail and can load another page. */
internal fun shouldTriggerSearchLoadMore(
    loadingMore: Boolean,
    lastVisibleIndex: Int,
    totalItemsCount: Int,
    prefetchDistance: Int = 4,
): Boolean = !loadingMore && totalItemsCount > 0 && lastVisibleIndex >= totalItemsCount - prefetchDistance

private data class SearchSection(val title: String?, val rows: List<SearchResult>)

/** The unfiltered page is useful only when its mixed result types are readable at a glance. */
private fun searchSections(rows: List<SearchResult>, filter: SearchFilter): List<SearchSection> {
    if (filter != SearchFilter.ALL) return listOf(SearchSection(null, rows))
    return listOf(
        SearchSection("Songs", rows.filterIsInstance<SearchResult.Track>()),
        SearchSection("Artists", rows.filterIsInstance<SearchResult.Browse>().filter { it.item.type == BrowseType.ARTIST }),
        SearchSection("Albums", rows.filterIsInstance<SearchResult.Browse>().filter { it.item.type == BrowseType.ALBUM }),
        SearchSection("Playlists", rows.filterIsInstance<SearchResult.Browse>().filter { it.item.type == BrowseType.PLAYLIST }),
        SearchSection("More", rows.filterIsInstance<SearchResult.Browse>().filter { it.item.type == BrowseType.OTHER }),
    ).filter { it.rows.isNotEmpty() }
}

/** The All response carries its highest-confidence music hit as a promoted card. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopResultCard(
    song: Song,
    onPlay: () -> Unit,
    onPlaylist: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
    pulseTrigger: Int = 0,
    reportKey: Int = 0,
    onBounds: ((artwork: Rect, title: Rect, artist: Rect) -> Unit)? = null,
) {
    var artworkBounds by remember { mutableStateOf<Rect?>(null) }
    var titleBounds by remember { mutableStateOf<Rect?>(null) }
    var artistBounds by remember { mutableStateOf<Rect?>(null) }
    val pulseScale = remember { Animatable(1f) }
    LaunchedEffect(pulseTrigger) {
        if (pulseTrigger == 0) return@LaunchedEffect
        pulseScale.animateTo(1.03f, animationSpec = tween(120, easing = FastOutSlowInEasing))
        pulseScale.animateTo(1f, animationSpec = tween(130, easing = FastOutSlowInEasing))
    }
    val _ab = artworkBounds
    val _tb = titleBounds
    val _arb = artistBounds
    val _rk = reportKey
    SideEffect {
        val artwork = artworkBounds ?: return@SideEffect
        val title = titleBounds ?: return@SideEffect
        val artist = artistBounds ?: return@SideEffect
        onBounds?.invoke(artwork, title, artist)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pulseScale.value
                scaleY = pulseScale.value
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            }
            .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 18.dp, bottom = 8.dp)
            .combinedClickable(onClick = onPlay, onLongClick = onLongPress),
    ) {
        Text(
            text = "Top result",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = song.thumbnailUrl?.artworkAt(ROW_ART_PX),
                contentDescription = null,
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .onGloballyPositioned { artworkBounds = it.boundsInWindow() },
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.onGloballyPositioned { titleBounds = it.boundsInWindow() },
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.onGloballyPositioned { artistBounds = it.boundsInWindow() },
                )
            }
            IconButton(onClick = onLongPress, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.more),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onPlay,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.play))
            }
            OutlinedButton(
                onClick = onPlaylist,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
            ) {
                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.playlist_action))
            }
        }
    }
}

/**
 * What YouTube would complete the half-typed query to, in place of the results
 * while it is being typed.
 *
 * The first row is the text as typed, put there by the view model rather than
 * taken from YouTube's answer, so running exactly what was asked for is always
 * the nearest row to the keyboard rather than something the thumb has to aim
 * past.
 */
private fun LazyListScope.searchSuggestions(
    suggestions: List<String>,
    typedQuery: String = "",
    showTypeahead: Boolean = false,
    onClick: (String) -> Unit,
    onFill: (String) -> Unit,
) {
    // This is a list-level inset rather than padding hidden inside the first
    // row. It keeps the gap under the field stable even when that row changes
    // its text or icon treatment.
    item(key = "suggestions:top-inset") { Spacer(Modifier.height(8.dp)) }
    // YouTube Music shows 7-8 completions when space permits, or 4-5 when media typeahead cards sit below.
    val maxSuggestions = if (showTypeahead) 5 else 8
    itemsIndexed(suggestions.drop(1).take(maxSuggestions), key = { _, term -> "suggest:$term" }) { _, term ->
        SuggestionRow(
            term = term,
            typedQuery = typedQuery,
            isQueryAction = false,
            onFill = { onFill(term) },
            onClick = { onClick(term) },
        )
    }
}

/**
 * One typeahead row: tap the text to search it, or the arrow to put it in the
 * field and carry on typing — the pair YouTube, Google and every mobile
 * keyboard's own suggestion strip use, and the reason a longer completion
 * isn't a dead end when it's only nearly right.
 */
@Composable
private fun SuggestionRow(
    term: String,
    typedQuery: String = "",
    isQueryAction: Boolean,
    onFill: (() -> Unit)?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(
                start = PAGE_GUTTER,
                end = 8.dp,
                top = 6.dp,
                bottom = 6.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(16.dp))
        val cleanTyped = typedQuery.trim()
        val displayText: AnnotatedString = if (isQueryAction) {
            AnnotatedString("""${stringResource(R.string.search)} "$term"""")
        } else if (cleanTyped.isNotEmpty() && term.startsWith(cleanTyped, ignoreCase = true)) {
            val prefixLen = cleanTyped.length.coerceAtMost(term.length)
            buildAnnotatedString {
                append(term.substring(0, prefixLen))
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(term.substring(prefixLen))
                }
            }
        } else {
            AnnotatedString(term)
        }
        Text(
            // The first row is the deliberate action to search the exact text
            // in the field, not a server-provided completion. Naming it makes
            // the otherwise duplicated wording read as intentional.
            text = displayText,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onFill != null) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onFill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.NorthWest,
                    contentDescription = stringResource(R.string.recent_search_edit, term),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            // Match the arrow button's full touch target, not only its width.
            // A width-only spacer made the first row shorter than the ones
            // below, so its vertical rhythm looked visibly uneven.
            Spacer(Modifier.size(40.dp))
        }
    }
}

/**
 * Hybrid dropdown shown beneath text suggestions while typing: a horizontal
 * divider, then live media rows (cover art + title + subtitle) that play on
 * tap and open the song menu on long-press.
 */
private fun LazyListScope.searchTypeaheadDropdown(
    typeaheadResults: List<SearchResult>,
    onSongClick: (Song) -> Unit,
    onSongLongPress: ((Song) -> Unit)?,
    onSongSwipe: ((Song, SongSwipeAction) -> Unit)? = null,
    onBrowseClick: (BrowseItem) -> Unit,
) {
    item(key = "typeahead:divider") {
        HorizontalDivider(
            modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
        )
    }
    items(typeaheadResults, key = { result ->
        when (result) {
            is SearchResult.Track -> "ta:track:${result.song.videoId}"
            is SearchResult.Browse -> "ta:browse:${result.item.browseId}"
            is SearchResult.TopTrack -> "ta:top:${result.song.videoId}"
        }
    }) { result ->
        when (result) {
            is SearchResult.Track -> SongRow(
                song = result.song,
                onClick = { onSongClick(result.song) },
                onLongPress = onSongLongPress?.let { { it(result.song) } },
                onSwipeToQueue = onSongSwipe?.let { cb -> { action -> cb(result.song, action) } },
            )
            is SearchResult.Browse -> BrowseRow(
                item = result.item,
                onClick = { onBrowseClick(result.item) },
                onLongPress = onSongLongPress?.let { { /* browse long-press not applicable */ } },
            )
            is SearchResult.TopTrack -> SongRow(
                song = result.song,
                onClick = { onSongClick(result.song) },
                onLongPress = onSongLongPress?.let { { it(result.song) } },
                onSwipeToQueue = onSongSwipe?.let { cb -> { action -> cb(result.song, action) } },
            )
        }
    }
}


/**
 * What was searched for before, shown in place of the results while the field
 * is empty — the same spot Spotify and Apple Music put it, and the reason the
 * blank search page isn't just a sentence any more.
 */
private fun LazyListScope.recentSearches(
    history: List<SearchHistoryEntity>,
    onClick: (SearchHistoryEntity) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    onSongSwipe: ((Song, SongSwipeAction) -> Unit)? = null,
    onSongLongPress: ((Song) -> Unit)? = null,
) {
    item(key = "recent:header") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PAGE_GUTTER, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.recent_searches),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.clear),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(percent = 50))
                    .clickable(onClick = onClear)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
    items(history, key = { "recent:${it.id}" }) { entity ->
        val song = if (entity.entityType == EntityType.TRACK) {
            Song(
                videoId = entity.id,
                title = entity.title,
                artist = entity.subtitle,
                thumbnailUrl = entity.artworkUrl,
            )
        } else null

        val rowContent = @Composable {
            RecentSearchEntityRow(
                entity = entity,
                onClick = { onClick(entity) },
                onRemove = { onRemove(entity.id) },
                onLongClick = song?.let { s -> onSongLongPress?.let { { it(s) } } },
            )
        }

        if (song != null && onSongSwipe != null) {
            SwipeToQueueBox(onSwipeToQueue = { action -> onSongSwipe(song, action) }) {
                rowContent()
            }
        } else {
            rowContent()
        }
    }
}

private fun LazyListScope.addonSearchResults(
    query: String,
    results: UiState<List<Song>>?,
    addonHistory: List<String>,
    onAddonHistoryClick: (String) -> Unit,
    onAddonHistoryRemove: (String) -> Unit,
    onAddonHistoryClear: () -> Unit,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    onSongSwipe: (Song, SongSwipeAction) -> Unit,
) {
    when (results) {
        null -> if (query.isEmpty() && addonHistory.isNotEmpty()) {
            recentAddonSearches(addonHistory, onAddonHistoryClick, onAddonHistoryRemove, onAddonHistoryClear)
        } else {
            item(key = "addons:empty") {
                MessageState(stringResource(R.string.search_addons_empty))
            }
        }
        UiState.Loading -> songListSkeleton()
        is UiState.Error -> item(key = "addons:error") { MessageState(results.message) }
        is UiState.Success -> if (results.data.isEmpty()) {
            item(key = "addons:no-match") {
                MessageState(stringResource(R.string.search_addons_no_results, query))
            }
        } else {
            val tracks = results.data
            itemsIndexed(tracks, key = { index, song -> "addon_${song.videoId}_$index" }) { index, song ->
                SongRow(
                    song = song,
                    onClick = { onSongClick(tracks, index) },
                    onLongPress = { onSongLongPress(song) },
                    onSwipeToQueue = { action -> onSongSwipe(song, action) },
                    showSourceQuality = true,
                )
                if (index < tracks.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = ROW_DIVIDER_INSET),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
        }
    }
}

private fun LazyListScope.recentAddonSearches(
    history: List<String>,
    onClick: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
) {
    item(key = "addon-recent:header") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PAGE_GUTTER, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.recent_searches),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.clear),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(percent = 50))
                    .clickable(onClick = onClear)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
    items(history, key = { "addon-recent:$it" }) { term ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onClick(term) }
                .padding(start = PAGE_GUTTER, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(16.dp))
            Text(
                text = term,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable { onRemove(term) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.recent_search_remove, term),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/**
 * Spotify-style entity row: square thumbnail, bold title, subtitle with type,
 * and a removal button. Tapping navigates to the entity or plays it directly.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentSearchEntityRow(
    entity: SearchHistoryEntity,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = PAGE_GUTTER, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = entity.artworkUrl,
            contentDescription = null,
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(8.dp))
                .thumbnailBorder(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entity.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = entity.subtitle.ifBlank { entity.entityType.name.lowercase(Locale.ROOT).replaceFirstChar { it.uppercase(Locale.ROOT) } },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = stringResource(R.string.recent_search_remove, entity.title),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BrowseRow(item: BrowseItem, onClick: () -> Unit, onLongPress: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongPress)
            .padding(horizontal = PAGE_GUTTER, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = item.thumbnailUrl.artworkAt(ROW_ART_PX),
            contentDescription = null,
            modifier = Modifier
                .size(52.dp)
                .clip(
                    if (item.type == BrowseType.ARTIST) CircleShape
                    else RoundedCornerShape(8.dp),
                )
                .thumbnailBorder(
                    if (item.type == BrowseType.ARTIST) CircleShape
                    else RoundedCornerShape(8.dp),
                )
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.subtitle.ifBlank { item.type.name.lowercase(Locale.ROOT).replaceFirstChar { it.uppercase(Locale.ROOT) } },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Filter pills rather than a tab row: squarish rounded rectangles, the selected
 * one inverted. They scroll horizontally so a long label set never squeezes the
 * text, and the gutter padding sits inside the scroll so it scrolls with them.
 */
@Composable
private fun SearchFilterTabs(filter: SearchFilter, onFilterChange: (SearchFilter) -> Unit) {
    val haptics = rememberHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = PAGE_GUTTER, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SearchFilter.entries.forEach { entry ->
            val selected = entry == filter
            Box(
                modifier = Modifier
                    .clip(FILTER_PILL_SHAPE)
                    .background(
                        if (selected) MaterialTheme.colorScheme.onBackground
                        else MaterialTheme.colorScheme.surfaceVariant,
                    )
                    // Only the pill that isn't already selected has anything to
                    // report — re-tapping the current filter changes nothing, so
                    // buzzing for it would be feedback for a no-op.
                    .clickable {
                        if (!selected) haptics.play(Haptic.Select)
                        onFilterChange(entry)
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = entry.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) MaterialTheme.colorScheme.background
                    else MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Rounded, but well short of a capsule — the corner reads as a cut, not a curve. */
private val FILTER_PILL_SHAPE = RoundedCornerShape(12.dp)
