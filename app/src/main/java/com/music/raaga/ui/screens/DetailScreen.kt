package com.music.raaga.ui.screens

import com.music.raaga.R
import com.music.raaga.ui.components.copyOnLongPress

import android.widget.Toast
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.AnimatedContent
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Pause
import com.music.raaga.data.settings.PlaylistCustomOrderStore
import androidx.compose.material.icons.rounded.Star
import androidx.compose.runtime.snapshotFlow
import com.music.raaga.data.DetailFilter
import com.music.raaga.data.YtMusicRepository
import com.music.raaga.data.spotify.SPOTIFY_PAGE_PREFIX
import com.music.raaga.ui.screens.library.RaagaAccentRed
import com.music.raaga.data.sources.TrackMatcher
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.Constraints
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.allowHardware
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.transformations
import com.music.raaga.data.canvas.ArtistSignature
import com.music.raaga.data.canvas.ArtistSignatureRepository
import com.music.raaga.data.canvas.SignatureInkTransformation
import com.music.raaga.data.innertube.InnertubeParser
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import com.music.raaga.data.NetworkMonitor
import com.music.raaga.data.canvas.CanvasArtwork
import com.music.raaga.data.canvas.CanvasRepository
import com.music.raaga.data.canvas.CanvasSource
import com.music.raaga.download.Downloads
import com.music.raaga.playback.isLocallyPlayable
import com.music.raaga.ui.components.OfflineStatusBadge
import com.music.raaga.ui.components.SongSwipeAction
import androidx.compose.ui.draw.alpha
import com.music.raaga.data.model.BrowseType
import com.music.raaga.data.model.DetailPage
import com.music.raaga.data.model.CARD_ART_PX
import com.music.raaga.data.model.HEADER_ART_PX
import com.music.raaga.data.model.ROW_ART_PX
import com.music.raaga.data.model.HomeShelf
import com.music.raaga.data.model.ShelfItem
import com.music.raaga.data.settings.SongSort
import com.music.raaga.data.model.Song
import com.music.raaga.data.model.SubscriptionState
import com.music.raaga.data.model.UiState
import com.music.raaga.data.model.artworkAt
import com.music.raaga.data.model.isSameTrackAs
import com.music.raaga.data.settings.AppSettings
import com.music.raaga.ui.components.ArtworkWash
import com.music.raaga.ui.components.DownloadedBadge
import com.music.raaga.ui.components.ExplicitSongTitle
import com.music.raaga.ui.components.LIBRARY_GRID_SPACING
import com.music.raaga.ui.components.MessageState
import com.music.raaga.ui.components.PAGE_GUTTER
import com.music.raaga.ui.components.ROW_DIVIDER_INSET
import com.music.raaga.ui.components.SHELF_CARD_WIDTH
import com.music.raaga.ui.components.SongRow
import com.music.raaga.ui.components.libraryGrid
import com.music.raaga.ui.components.lightweightLiquidGlass
import com.music.raaga.ui.components.thumbnailBorder
import com.music.raaga.ui.components.detailSkeleton
import com.music.raaga.ui.components.topBarContentPadding
import com.music.raaga.ui.components.trackColumnWidth
import com.music.raaga.ui.haptics.Haptic
import com.music.raaga.ui.haptics.rememberHaptics
import com.music.raaga.ui.icons.RaagaIcons
import com.music.raaga.ui.player.CanvasArtworkPlayer
import com.music.raaga.ui.theme.ArtworkPalette
import com.music.raaga.ui.components.optimizedHazeEffect
import com.music.raaga.ui.theme.rememberArtworkPalette
import kotlin.math.roundToInt
import java.util.Locale

private const val MAX_ARTIST_SONGS = 20
private const val SONGS_PER_COLUMN = 4
private const val ARTIST_ROW_MAX_ITEMS = 5

/** The artist photo, very slightly taller than it is wide. */
/** The artist photo, very slightly taller than it is wide. */
private const val ARTIST_PHOTO_RATIO = 0.95f

/** 3:4 portrait ratio for Apple Music cover presentation. */
private const val RELEASE_PHOTO_RATIO = 0.75f

/** The framed sleeve on a release page, as a fraction of the page width. */
private const val SLEEVE_FRACTION = 0.76f

/** ...and of its height, so a landscape window still shows the title under it. */
private const val SLEEVE_MAX_HEIGHT = 0.5f

private val SLEEVE_SHAPE = RoundedCornerShape(12.dp)
private val SLEEVE_SHADOW = 18.dp

/** Shuffle and Add to Library either side of the release page's Play pill (Apple Music scale). */
private val RELEASE_SIDE_BUTTON = 44.dp
private val RELEASE_ACTION_GAP = 12.dp

/** Past this the Play pill stops growing, so a tablet doesn't get a bar. */
private val RELEASE_ACTIONS_MAX_WIDTH = 420.dp
private val PILL_SHAPE = CircleShape

private const val LIGHT_FILL_ALPHA = 0.16f
private const val TOP_RELEASE_EDGE_ALPHA = 0.20f

/** The artist action row: a large Play flanked by two smaller glass circles. */
private val ARTIST_PLAY_BUTTON = 70.dp

/** A larger share of a smaller circle than the release headers' 0.44. */
private const val ARTIST_PLAY_ICON_SCALE = 0.56f
private val ARTIST_SIDE_BUTTON = 52.dp
private val ARTIST_ACTION_GAP = 24.dp

/** The title logo/signature's widest share of the page, and tallest share of the photo. */
private const val ARTIST_LOGO_WIDTH = 0.82f
private const val ARTIST_LOGO_MAX_HEIGHT = 0.30f
private const val SIGNATURE_SCALE = 0.7f
private const val SVG_DECODE_WIDTH = 1600
private val CREDIT_SEPARATOR = Regex(""",\s|\s&\s|\s(?:x|and|feat\.?|ft\.?|with)\s""", RegexOption.IGNORE_CASE)
private fun String.looksLikeCredit() = CREDIT_SEPARATOR.containsMatchIn(this)

/**
 * Where the search field sits once it is open — directly under the header,
 * which is item zero. The one place that has to know, so that opening the
 * search can carry the page up to it.
 */
private const val SEARCH_ITEM_INDEX = 1

/** The inset the header text and the action pills share. */
private val HEADER_GUTTER = PAGE_GUTTER + 14.dp

/** Editorial copy gutter matching the page alignment. */
private val ABOUT_GUTTER = PAGE_GUTTER

/**
 * How far past the foot of the artwork the title block is allowed to hang.
 *
 * Sat flush to the bottom of the picture it lands wherever the picture happens
 * to be busy, and on a sleeve with anything going on down there the title reads
 * as part of the artwork rather than as a caption to it. Dropped clear, it sits
 * on the blurred colour instead, which has nothing in it to compete.
 */
private val HEADER_DROP = 44.dp

/**
 * Album / artist / playlist page. Rendered inside the main content area
 * rather than as a sheet, so the tab bar and mini player stay visible.
 *
 * The page paints itself in the artwork's own colours — a tint behind
 * everything, the artwork itself across the top of it, and an accent taken off
 * the sleeve for the credit line and the Play/Shuffle pair. See
 * [rememberArtworkPalette] for how those are derived and kept legible.
 *
 * It is built in three layers rather than the obvious one, and the order is the
 * whole trick:
 *
 *  1. [PageBackground] — the wash and the artwork, and nothing you can read.
 *  2. [MergeBand] — one pane of glass laid across the join, blurring layer 1.
 *  3. The list — titles, buttons and rows, drawn over the glass and so sharp.
 *
 * Blurring only the artwork leaves the artwork and the page as two surfaces
 * that have been made to *resemble* each other, and the eye finds that edge
 * every time. A single blur that samples across the join has no edge to find:
 * the picture, the colour under it and the colour under the song rows are all
 * one smear of the same glass. It is the same thing [TopFadeBlur] does to the
 * head of the screen, pointed at the middle of this one.
 */
/**
 * Identifies YouTube Music's Liked / Favorite Music collection so it renders
 * the pinned star artwork and localized title, without hijacking Spotify
 * playlists that happen to be named "Favorite Songs".
 */
internal fun DetailPage.isFavoriteMusicPage(): Boolean =
    !browseId.startsWith(SPOTIFY_PAGE_PREFIX) && (
        browseId == YtMusicRepository.LIKED_MUSIC ||
            browseId == "VLLM" ||
            browseId == "LM" ||
            title.equals("Favorite Music", ignoreCase = true) ||
            title.equals("Liked Music", ignoreCase = true) ||
            title.equals("Favorite Songs", ignoreCase = true)
        )

@Composable
fun DetailScreen(
    page: DetailPage,
    currentSong: Song?,
    isPlaying: Boolean,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    onSongSwipe: (Song, SongSwipeAction) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    onPlayPause: (() -> Unit)? = null,
    onPlayAll: ((List<Song>) -> Unit)? = null,
    onStartRadio: () -> Unit = {},
    onSectionItemClick: (ShelfItem) -> Unit,
    onArtistClick: (String, String) -> Unit,
    onAddSuggested: (Song) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    activeShelf: HomeShelf? = null,
    onActiveShelfChange: (HomeShelf?) -> Unit = {},
    /**
     * Holding one of the album cards on an artist page — the same menu the
     * shelves on every other tab open, so a release can be queued from
     * wherever it is seen rather than only from its own page.
     */
    onSectionItemLongPress: ((ShelfItem) -> Unit)? = null,
    searching: Boolean = false,
    onSearchingChange: (Boolean) -> Unit = {},
    /**
     * The header's overflow: everything this page can do to its whole track
     * list that isn't already one of the buttons beside it — downloading it
     * among them, see [com.music.raaga.ui.components.BrowseActionsSheet].
     * Null on the pages with no list to act on.
     */
    onMore: ((List<Song>) -> Unit)? = null,
    /**
     * Saves this release to the account's library, or takes it out —
     * [DetailPage.library] says which way round. Null hides the control
     * entirely, which is the answer for a guest and for the pages YouTube never
     * offers to save; there is nothing to show a signed-out user here that
     * wouldn't just be refused.
     */
    onToggleLibrary: (() -> Unit)? = null,
    /**
     * Subscribes to this artist's channel, or unsubscribes —
     * [DetailPage.subscription] says which way round. The artist page's answer
     * to [onToggleLibrary], and null in the same circumstances: a guest, or a
     * page whose header never offered the button.
     */
    onToggleSubscription: (() -> Unit)? = null,
    /**
     * How the track list is ordered — the release's own running order by
     * default, or alphabetical. Owned by the caller rather than this page
     * because the control for it lives in the top bar, alongside the account
     * photo, not in this header.
     */
    songSort: SongSort = SongSort.DEFAULT,
    /**
     * Drops a track from an editable playlist on swipe. Null on pages that are not
     * owned/editable playlists.
     */
    onRemoveSongFromPlaylist: ((Song) -> Unit)? = null,
    onEditPlaylist: (() -> Unit)? = null,
    onAddSongs: (() -> Unit)? = null,
) {
    val rawSongs = (page.songs as? UiState.Success)?.data.orEmpty()
    val customOrders by PlaylistCustomOrderStore.customOrders.collectAsStateWithLifecycle()
    val songs = remember(rawSongs, songSort, customOrders) { rawSongs.sortedForDetail(songSort, page.browseId) }
    // What a numbered row shows regardless of [songSort] — an album's track
    // numbers are the sleeve's own and must not relabel themselves to match
    // wherever a sort put the row.
    val originalTrackNumbers = remember(rawSongs) {
        rawSongs.withIndex().associate { (i, s) -> s.videoId to i + 1 }
    }
    val isArtist = page.type == BrowseType.ARTIST
    val isPlaylist = page.type == BrowseType.PLAYLIST

    val signatureApiEnabled by AppSettings.signatureApiEnabled.collectAsStateWithLifecycle()
    val signatureApiUrl by AppSettings.signatureApiUrl.collectAsStateWithLifecycle()
    val signatureUpdates by ArtistSignatureRepository.updates.collectAsStateWithLifecycle()
    var signature by remember(page.browseId) { mutableStateOf<ArtistSignature?>(null) }
    val nameSettled = !page.title.looksLikeCredit() || page.songs !is UiState.Loading
    LaunchedEffect(page.browseId, page.title, nameSettled, signatureApiEnabled, signatureApiUrl, signatureUpdates) {
        if (!isArtist || !nameSettled || !signatureApiEnabled) {
            signature = null
            return@LaunchedEffect
        }
        val backoff = listOf(0L, 3_000L, 10_000L)
        for ((index, wait) in backoff.withIndex()) {
            if (wait > 0) delay(wait)
            val fetched = ArtistSignatureRepository.get(page.title.trim(), forceRefresh = index > 0)
            if (fetched != null) {
                signature = fetched
                return@LaunchedEffect
            }
        }
    }

    // For playlists: if the user set a local gallery image as cover, use it
    // for both the artwork display AND the palette extraction, so the whole
    // page gradient is derived from their chosen photo.
    val localCovers by AppSettings.playlistLocalCovers.collectAsStateWithLifecycle()
    val localCoverUri = if (isPlaylist) localCovers[page.browseId] else null
    val effectiveThumbnailUrl = localCoverUri ?: page.thumbnailUrl

    val palette = rememberArtworkPalette(effectiveThumbnailUrl, dark = true)

    // Narrowing the running order in place — the release equivalent of the
    // filter box on the Local Music tab, and the one thing a long track list
    // needs that scrolling can't give it. Off by default and reset with the
    // page: a filter left on an album that was closed and reopened would be a
    // page that appears to have lost most of its tracks.
    var query by rememberSaveable(page.browseId) { mutableStateOf("") }
    LaunchedEffect(page.browseId, query) { DetailFilter.set(page.browseId, query) }
    LaunchedEffect(page.browseId, listState) {
        snapshotFlow { (listState.firstVisibleItemIndex - 2).coerceAtLeast(0) }
            .collect { DetailFilter.setScrollPosition(page.browseId, it) }
    }
    DisposableEffect(page.browseId) { onDispose { DetailFilter.clear(page.browseId) } }
    // Whether the field still owes the keyboard an appearance. Held here rather
    // than in the field, which is a row in a lazy list: scrolled out of sight it
    // is disposed, and a field that asks for focus every time it is composed
    // would throw the keyboard back up each time it scrolled into view.
    var focusSearch by remember(page.browseId) { mutableStateOf(false) }
    val closeSearch = { onSearchingChange(false) }
    // Back closes the search first — this handler is registered after the one
    // that pops the page, so it is the one that answers while it's enabled.
    BackHandler(enabled = searching) { closeSearch() }

    // Each surviving row still knows where it sat in the full running order, so
    // an album's track numbers stay the album's rather than becoming positions
    // in the filtered list.
    val matches = remember(songs, query) { songs.matching(query) }
    // What a tap plays: the filtered set of tracks currently standing in the
    // list. When no filter is active, matches contains the full running order
    // and plays the complete release/playlist from the tapped position.
    val queue = remember(matches) { matches.map { it.value } }
    // Never a track the playlist already holds: one added from elsewhere
    // while the page is open leaves the suggestions it was in.
    val suggested = remember(page.suggestedSongs, songs, query) {
        val inPlaylist = songs.mapTo(HashSet()) { it.videoId }
        page.suggestedSongs.filterNot { it.videoId in inPlaylist }.matching(query).map { it.value }
    }
    val cleanedDescription = remember(page.description) {
        InnertubeParser.cleanDescription(page.description)
    }

    // What marks a row as already downloaded, tinted from the sleeve like the
    // rest of the page. Null on pages that only list device-owned files.
    val downloadedTint = palette.accent.takeUnless {
        page.browseId == "local:downloads" ||
            page.browseId == "local:all" ||
            Downloads.recordIdOf(page.browseId) != null
    }
    val isOffline by NetworkMonitor.isOffline.collectAsStateWithLifecycle()
    val savedDownloads by Downloads.saved.collectAsStateWithLifecycle()

    // Animated cover art on the header, the same feature the player has.
    // Albums only: a playlist's artwork is a collage and an artist page's is a
    // photograph, and neither is something a label publishes a canvas for.
    val canvasEnabled by AppSettings.animatedCanvas.collectAsStateWithLifecycle()
    val prioritizeSpotifyCanvas by AppSettings.prioritizeSpotifyCanvas.collectAsStateWithLifecycle()
    val spotifyCanvasEnabled by AppSettings.spotifyCanvasEnabled.collectAsStateWithLifecycle()
    // The credit line the header shows is the artist as far as the catalogue
    // services are concerned. A browse card's subtitle sometimes omits it, in
    // which case the tracks themselves know who it is.
    val credit = page.headerLines(songs.size).first.ifBlank { songs.firstOrNull()?.artist.orEmpty() }
    var canvas by remember(page.browseId) { mutableStateOf<CanvasArtwork?>(null) }
    LaunchedEffect(page.browseId, page.title, credit, canvasEnabled, prioritizeSpotifyCanvas, spotifyCanvasEnabled) {
        if (!canvasEnabled || page.type != BrowseType.ALBUM || (!spotifyCanvasEnabled && canvas?.source == CanvasSource.SPOTIFY)) {
            canvas = null
            if (!canvasEnabled || page.type != BrowseType.ALBUM) return@LaunchedEffect
        }
        // As on the player: the credit fills in once the tracks load, so this
        // can run twice. Keep a clip that is already playing if the second
        // pass comes back empty.
        canvas = CanvasRepository.canvasForAlbum(page.title, credit) ?: canvas
    }

    val pageHaze = remember { HazeState() }

    // Opening the search carries the page up to it, so the field lands just
    // clear of the frosted bar with the tracks under it rather than at the foot
    // of a screen still filled with artwork. Done as an effect rather than in
    // the tap, so the row it scrolls to is already in the list by the time it
    // runs.
    val searchStop = with(LocalDensity.current) { topBarContentPadding().roundToPx() }
    LaunchedEffect(searching) {
        if (searching) listState.animateScrollToItem(SEARCH_ITEM_INDEX, -searchStop)
    }

    AnimatedContent(
        targetState = activeShelf,
        transitionSpec = {
            fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(180))
        },
        label = "artist_shelf_transition",
        modifier = modifier.fillMaxSize(),
    ) { targetShelf ->
        if (targetShelf == null) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                // The artwork is drawn behind the list rather than in it, so both need
                // to agree on its height without being able to ask each other. The
                // width is the page's, so the ratio decides it and both can work it out
                // alone.
                //
                // Measured rather than read off the window. The player runs
                // full-screen at every window size, so this page's own width in
                // landscape is the *whole* window. Straight off that width, the ratio hands back
                // a hero taller than the window itself — the artwork and track list
                // end up scrolled out of sight beneath what reads as a blank page.
                // Capping against the window's own height is what keeps the ratio's
                // math honest once the width it's fed is no longer guaranteed to be
                // the narrow one it was written for.
                val artHeight = (maxWidth / ARTIST_PHOTO_RATIO).coerceAtMost(maxHeight * 0.6f)
                val sleeveSize = (maxWidth * SLEEVE_FRACTION).coerceAtMost(maxHeight * SLEEVE_MAX_HEIGHT)

                val fullBleedArt by AppSettings.fullBleedArtwork.collectAsStateWithLifecycle()
                val releaseArtHeight = (maxWidth / RELEASE_PHOTO_RATIO).coerceAtMost(maxHeight * 0.60f)
                val effectiveArtHeight = if (isArtist) artHeight else releaseArtHeight
                val hasFullBleed = isArtist || fullBleedArt

                PageBackground(
                    page = page,
                    palette = palette,
                    canvas = canvas,
                    artHeight = effectiveArtHeight,
                    listState = listState,
                    hazeState = pageHaze,
                    effectiveThumbnailUrl = effectiveThumbnailUrl,
                    isPlaylist = isPlaylist,
                    fullBleed = hasFullBleed,
                    modifier = Modifier.matchParentSize(),
                )

                if (hasFullBleed) {
                    MergeBand(
                        palette = palette,
                        artHeight = effectiveArtHeight,
                        listState = listState,
                        hazeState = pageHaze,
                    )
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    // Both artist photos and release artwork run edge-to-edge up under
                    // the glass bar — the image is the top of the page, not a card on it.
                    contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
                ) {
            item(key = "header") {
                if (isArtist) {
                    ArtistHeader(page = page, palette = palette, artHeight = artHeight, signature = signature)
                } else {
                    ReleaseHeader(
                        page = page,
                        effectiveThumbnailUrl = effectiveThumbnailUrl,
                        palette = palette,
                        sleeveSize = sleeveSize,
                        canvas = canvas,
                        songs = songs,
                        currentSong = currentSong,
                        isPlaying = isPlaying,
                        onPlay = { onPlayAll?.invoke(songs) ?: onSongClick(songs, 0) },
                        onPlayPause = onPlayPause,
                        onShuffle = { onShuffle(songs) },
                        onArtistClick = onArtistClick,
                        onToggleLibrary = onToggleLibrary,
                        onEditPlaylist = onEditPlaylist,
                        onAddSongs = onAddSongs,
                        fullBleed = hasFullBleed,
                        artHeight = effectiveArtHeight,
                    )
                }
            }

            if (isArtist && (page.subscriberCountText != null || page.monthlyListenerCount != null)) {
                item(key = "artist-stats") {
                    ArtistStatsRow(
                        subscriberCountText = page.subscriberCountText,
                        monthlyListenerCount = page.monthlyListenerCount,
                        palette = palette,
                    )
                }
            }

            if (searching) {
                item(key = "search") {
                    DetailSearchField(
                        query = query,
                        onQueryChange = { query = it },
                        onClose = closeSearch,
                        autoFocus = focusSearch,
                        onFocused = { focusSearch = false },
                        palette = palette,
                        type = page.type,
                    )
                }
            }

            if (songs.isNotEmpty() && isArtist) {
                item(key = "actions") {
                    val blockedArtists by com.music.raaga.data.settings.AppSettings.blockedArtists.collectAsStateWithLifecycle()
                    val isBlocked = remember(blockedArtists, page.title, page.browseId) {
                        com.music.raaga.data.settings.AppSettings.isArtistBlocked(page.title, page.browseId)
                    }
                    val context = LocalPlatformContext.current
                    val offlinePlayDisabled = isOffline && songs.none { it.isLocallyPlayable(savedDownloads) }
                    ActionRow(
                        onPlay = { onPlayAll?.invoke(songs) ?: onSongClick(songs, 0) },
                        onStartRadio = onStartRadio,
                        playEnabled = !offlinePlayDisabled,
                        offlineMessage = if (offlinePlayDisabled) {
                            stringResource(R.string.offline_playlist_no_downloads)
                        } else {
                            null
                        },
                        subscription = page.subscription?.takeIf { onToggleSubscription != null },
                        onToggleSubscription = onToggleSubscription,
                        isBlocked = isBlocked,
                        onToggleBlock = {
                            if (isBlocked) {
                                com.music.raaga.data.settings.AppSettings.unblockArtist(page.title, page.browseId)
                                Toast.makeText(context, context.getString(R.string.unblocked_artist_toast, page.title), Toast.LENGTH_SHORT).show()
                            } else {
                                com.music.raaga.data.settings.AppSettings.blockArtist(page.title, page.browseId)
                                Toast.makeText(context, context.getString(R.string.blocked_artist_toast, page.title), Toast.LENGTH_SHORT).show()
                            }
                        },
                        bottomSpace = 22.dp,
                    )
                }
            }

            // YouTube's own editorial blurb — an album only, per [DetailPage.description].
            // A playlist never carries one, and "About the artist" is removed as requested.
            if (!cleanedDescription.isNullOrBlank() && page.type == BrowseType.ALBUM) {
                item(key = "about") {
                    AboutSection(
                        title = stringResource(R.string.about_album),
                        text = cleanedDescription,
                        palette = palette,
                    )
                }
            }

            when (val state = page.songs) {
                is UiState.Loading -> detailSkeleton(isArtist)
                is UiState.Error -> item { MessageState(state.message) }
                is UiState.Success -> if (isArtist) {
                    // An artist's full song list would bury the album shelves, so
                    // it pages sideways four at a time and stops at twenty.
                    item {
                        val top = state.data.take(MAX_ARTIST_SONGS)
                        SectionHeading(stringResource(R.string.top_songs), palette)
                        BoxWithConstraints {
                            val columnWidth = trackColumnWidth(maxWidth)
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(top.chunked(SONGS_PER_COLUMN)) { column ->
                                    Column(Modifier.width(columnWidth)) {
                                        column.forEach { song ->
                                            val downloaded = song.isLocallyPlayable(savedDownloads)
                                            CompactSongRow(
                                                song = song,
                                                palette = palette,
                                                onClick = { onSongClick(top, top.indexOf(song)) },
                                                onLongPress = { onSongLongPress(song) },
                                                downloadedTint = downloadedTint,
                                                isOffline = isOffline,
                                                isDownloaded = downloaded,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Every row on an album carries the same sleeve, which is
                    // already the largest thing on the page — Apple Music
                    // numbers those rows instead, and so does this.
                    val numbered = page.type == BrowseType.ALBUM
                    if (matches.isEmpty() && state.data.isNotEmpty()) {
                        item(key = "no-matches") {
                            MessageState(stringResource(R.string.nothing_matches, query))
                        }
                    }
                    itemsIndexed(
                        items = matches,
                        key = { _, entry -> "${entry.index}_${entry.value.videoId}" },
                    ) { position, entry ->
                        val song = entry.value
                        val isCurrent = song.isSameTrackAs(currentSong)
                        val removeAction = onRemoveSongFromPlaylist?.takeIf { song.setVideoId != null }
                        SongRow(
                            song = if (numbered) {
                                song
                            } else {
                                song.copy(thumbnailUrl = song.thumbnailUrl ?: page.thumbnailUrl)
                            },
                            onClick = {
                                onSongClick(queue, position)
                            },
                            onLongPress = { onSongLongPress(song) },
                            onSwipeToQueue = { action -> onSongSwipe(song, action) },
                            onSwipeDelete = removeAction?.let { remove -> { remove(song) } },
                            swipeDeleteLabel = stringResource(R.string.remove),
                            rowBackground = Color.Transparent,
                            // The track's place on the release, not its place in
                            // what the filter — or a sort — left standing.
                            trackNumber = originalTrackNumbers[song.videoId].takeIf { numbered },
                            subtitleColor = palette.onBackgroundVariant,
                            downloadedTint = downloadedTint,
                            isCurrent = isCurrent,
                            isPlaying = isCurrent && isPlaying,
                            activeTint = palette.accent,
                            showDuration = false,
                        )
                        if (position < matches.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = ROW_DIVIDER_INSET),
                                thickness = 0.5.dp,
                                color = palette.divider,
                            )
                        }
                    }
                }
            }

            // Tracks YouTube offers to round the playlist out, never folded
            // into the list above — see [DetailPage.suggestedSongs].
            if (suggested.isNotEmpty()) {
                item(key = "suggested-heading") {
                    SectionHeading(stringResource(R.string.suggested), palette)
                }
                itemsIndexed(
                    suggested,
                    key = { _, song -> "suggested-${song.videoId}" },
                ) { index, song ->
                    val downloaded = song.isLocallyPlayable(savedDownloads)
                    SuggestedSongRow(
                        song = song,
                        palette = palette,
                        onClick = { onSongClick(suggested, index) },
                        onLongPress = { onSongLongPress(song) },
                        onAdd = { onAddSuggested(song) },
                        downloadedTint = downloadedTint,
                        isOffline = isOffline,
                        isDownloaded = downloaded,
                    )
                    if (index < suggested.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = ROW_DIVIDER_INSET),
                            thickness = 0.5.dp,
                            color = palette.divider,
                        )
                    }
                }
            }

            // Albums / Singles & EPs carousels (artist pages).
            items(page.sections) { shelf ->
                val canShowAll = shelf.items.size > ARTIST_ROW_MAX_ITEMS
                val displayItems = remember(shelf.items) {
                    if (canShowAll) shelf.items.take(ARTIST_ROW_MAX_ITEMS) else shelf.items
                }
                Column(Modifier.padding(top = 22.dp)) {
                    SectionHeading(
                        title = shelf.title,
                        palette = palette,
                        onShowAll = if (canShowAll) { { onActiveShelfChange(shelf) } } else null,
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(displayItems) { item ->
                            SectionCard(
                                item = item,
                                palette = palette,
                                onClick = { onSectionItemClick(item) },
                                onLongPress = onSectionItemLongPress?.let { { it(item) } },
                            )
                        }
                    }
                }
            }
        }

    }
} else {
    ArtistShelfGridPage(
        shelf = targetShelf,
        palette = palette,
        onItemClick = onSectionItemClick,
        onItemLongPress = onSectionItemLongPress,
        contentPadding = contentPadding,
    )
}
}
}

/**
 * An album or playlist: the title, credit, meta and action buttons that sit
 * over the foot of the artwork.
 *
 * The artwork itself is not here — [PageBackground] draws it, so that
 * [MergeBand] can blur it without blurring any of this. What this item holds in
 * its place is a spacer of exactly the picture's height, which is what keeps
 * the two in step: the list reserves the room, the background fills it.
 */
/**
 * An album or playlist: its sleeve framed, rounded and shadowed below the top
 * bar.
 *
 * Centred and standing clear of the bar rather than running up under it: a
 * sleeve is a square object to be looked at, not a backdrop to title typography.
 * Painted directly on the page, with no artwork layer behind the list.
 */
@Composable
private fun ReleaseHeader(
    page: DetailPage,
    effectiveThumbnailUrl: String?,
    palette: ArtworkPalette,
    sleeveSize: Dp,
    canvas: CanvasArtwork?,
    songs: List<Song>,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    onPlay: () -> Unit,
    onPlayPause: (() -> Unit)? = null,
    onShuffle: () -> Unit,
    onArtistClick: (String, String) -> Unit,
    onToggleLibrary: (() -> Unit)?,
    onEditPlaylist: (() -> Unit)? = null,
    onAddSongs: (() -> Unit)? = null,
    fullBleed: Boolean = false,
    artHeight: Dp = 0.dp,
) {
    val (credit, meta) = page.headerLines(songs.size, songs.playtime())
    val artist = songs.firstOrNull()
    val isOffline by NetworkMonitor.isOffline.collectAsStateWithLifecycle()
    val savedDownloads by Downloads.saved.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (fullBleed) 0.dp else topBarContentPadding(), bottom = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val isFavoriteMusic = page.isFavoriteMusicPage()

        if (fullBleed) {
            Spacer(Modifier.fillMaxWidth().height(artHeight * 0.72f))
        } else {
            Box(
                Modifier
                    .size(sleeveSize)
                    .shadow(SLEEVE_SHADOW, SLEEVE_SHAPE)
                    .background(if (isFavoriteMusic) Color.White else palette.elevated)
                    .thumbnailBorder(SLEEVE_SHAPE),
                contentAlignment = Alignment.Center,
            ) {
                if (isFavoriteMusic) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = RaagaAccentRed,
                        modifier = Modifier.size(sleeveSize * 0.45f),
                    )
                } else {
                    AsyncImage(
                        model = effectiveThumbnailUrl?.artworkAt(HEADER_ART_PX),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                    canvas?.let { clip ->
                        CanvasArtworkPlayer(
                            canvas = clip,
                            isPlaying = true,
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        val displayTitle = if (isFavoriteMusic) stringResource(R.string.favorite_music) else page.title
        Text(
            text = displayTitle,
            style = MaterialTheme.typography.headlineMedium,
            color = palette.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(horizontal = HEADER_GUTTER)
                .copyOnLongPress(
                    textToCopy = displayTitle,
                    toastMessage = stringResource(R.string.copied_album_format, displayTitle)
                ),
        )
        if (credit.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = credit,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Normal,
                    fontSize = 19.sp,
                ),
                color = palette.onBackgroundVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = HEADER_GUTTER)
                    .let { m ->
                        val id = artist?.artistId
                        if (id == null) {
                            m
                        } else {
                            m.clip(RoundedCornerShape(6.dp))
                                .clickable { onArtistClick(id, artist.artist) }
                        }
                    },
            )
        }
        if (meta.isNotBlank() || isOffline) {
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.padding(horizontal = HEADER_GUTTER),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.onBackgroundVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (isOffline) {
                    OfflineStatusBadge(
                        containerColor = Color.White.copy(alpha = 0.12f),
                        contentColor = palette.onBackgroundVariant,
                    )
                }
            }
        }

        if (songs.isNotEmpty()) {
            val library = page.library?.takeIf { onToggleLibrary != null }
            val isCurrentSongInRelease = currentSong != null && songs.any { it.videoId == currentSong.videoId }
            val isReleasePlaying = isCurrentSongInRelease && isPlaying
            val offlinePlayBlocked = isOffline && songs.none { it.isLocallyPlayable(savedDownloads) }
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier
                    .widthIn(max = RELEASE_ACTIONS_MAX_WIDTH)
                    .fillMaxWidth()
                    .padding(horizontal = HEADER_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(RELEASE_ACTION_GAP),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleIconButton(
                    icon = RaagaIcons.Shuffle,
                    contentDescription = stringResource(R.string.shuffle),
                    onClick = onShuffle,
                    enabled = !offlinePlayBlocked,
                    haptic = Haptic.Resume,
                    size = RELEASE_SIDE_BUTTON,
                )
                PlayPill(
                    isPlaying = isReleasePlaying,
                    enabled = !offlinePlayBlocked,
                    onClick = {
                        if (isReleasePlaying || isCurrentSongInRelease) {
                            onPlayPause?.invoke() ?: onPlay()
                        } else {
                            onPlay()
                        }
                    },
                    size = RELEASE_SIDE_BUTTON,
                    modifier = Modifier.weight(1f),
                )
                if (onEditPlaylist != null) {
                    CircleIconButton(
                        icon = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.edit_playlist),
                        onClick = onEditPlaylist,
                        haptic = Haptic.ToggleOn,
                        size = RELEASE_SIDE_BUTTON,
                    )
                } else if (library != null) {
                    CircleIconButton(
                        icon = if (library.saved) RaagaIcons.Check else RaagaIcons.Plus,
                        contentDescription = if (library.saved) {
                            stringResource(R.string.remove_from_library)
                        } else {
                            stringResource(R.string.add_to_library)
                        },
                        onClick = { onToggleLibrary?.invoke() },
                        haptic = if (library.saved) Haptic.ToggleOff else Haptic.ToggleOn,
                        size = RELEASE_SIDE_BUTTON,
                    )
                } else {
                    Spacer(Modifier.size(RELEASE_SIDE_BUTTON))
                }
            }
            if (offlinePlayBlocked) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.offline_playlist_no_downloads),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onBackgroundVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = HEADER_GUTTER),
                )
            }
        } else if (onAddSongs != null) {
            Spacer(Modifier.height(18.dp))
            androidx.compose.material3.Button(
                onClick = onAddSongs,
                shape = CircleShape,
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = palette.onBackground,
                    contentColor = palette.background,
                ),
            ) {
                Text(stringResource(R.string.add_songs))
            }
        }
    }
}

/**
 * The filter box, shown under the header while the search circle is lit.
 *
 * Live rather than submit-on-enter, and for the same reason the Local Music
 * one is (see `LocalSearchField`): the list it narrows is already in memory, so
 * there is nothing for a submit action to wait for.
 *
 * Glass rather than a filled field — it is one of the header's controls that
 * happens to be typed into, and it sits close enough to the circles that a
 * Material text field beside them would read as a different app's furniture.
 */
@Composable
private fun DetailSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    autoFocus: Boolean,
    onFocused: () -> Unit,
    palette: ArtworkPalette,
    type: BrowseType,
) {
    // Opened by a tap on a button, which is as clear a statement of intent as
    // the keyboard is going to get — so it comes up with the field rather than
    // making the tap land twice. Once only: see [autoFocus]'s owner.
    val focus = remember { FocusRequester() }
    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            focus.requestFocus()
            onFocused()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HEADER_GUTTER)
            .padding(bottom = 10.dp)
            .height(46.dp)
            .clip(PILL_SHAPE)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), PILL_SHAPE)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = RaagaIcons.Search,
            contentDescription = null,
            tint = palette.onBackgroundVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = stringResource(R.string.search_this_list),
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.onBackgroundVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.onBackground),
                cursorBrush = SolidColor(palette.accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus),
            )
        }
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                // Clearing and closing are the same gesture: an empty filter
                // showing an unfiltered list is a row of furniture with nothing
                // left to do.
                .clickable { if (query.isEmpty()) onClose() else onQueryChange("") },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(
                    if (query.isEmpty()) R.string.close_search else R.string.clear_search,
                ),
                tint = palette.onBackgroundVariant,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

internal fun List<Song>.sortedForDetail(sort: SongSort, browseId: String? = null): List<Song> = when (sort) {
    SongSort.CUSTOM_ORDER -> {
        if (browseId != null) PlaylistCustomOrderStore.applyCustomOrder(browseId, this) else this
    }
    SongSort.DEFAULT -> {
        if (browseId != null && (browseId.startsWith("VL") || browseId.startsWith("PL") || browseId.startsWith("local:playlist:"))) {
            PlaylistCustomOrderStore.applyCustomOrder(browseId, this)
        } else {
            this
        }
    }
    // Untagged rows go after the tagged ones, in the order they already had,
    // rather than interleaving at the head; a page with no tags at all is
    // left exactly as it came.
    SongSort.TRACK_NUMBER -> if (none { it.trackNumber != null }) {
        this
    } else {
        withIndex()
            .sortedWith(
                compareBy<IndexedValue<Song>> { (_, song) -> song.trackNumber ?: Int.MAX_VALUE }
                    .thenBy { (position, _) -> position },
            )
            .map { it.value }
    }
    SongSort.TITLE_ASC -> sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
    SongSort.TITLE_DESC -> sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.title })
    SongSort.ARTIST_ASC -> sortedWith(
        compareBy<Song, String>(String.CASE_INSENSITIVE_ORDER) { it.artist }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
    )
    SongSort.ARTIST_DESC -> sortedWith(
        compareBy<Song, String>(java.util.Collections.reverseOrder(String.CASE_INSENSITIVE_ORDER)) { it.artist }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
    )
    SongSort.DURATION_ASC -> sortedWith(
        compareBy<Song> { TrackMatcher.secondsOf(it.durationText) ?: 0 }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
    )
    SongSort.DURATION_DESC -> sortedWith(
        compareByDescending<Song> { TrackMatcher.secondsOf(it.durationText) ?: 0 }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
    )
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
 * The rows a typed query leaves standing, each still carrying its place in the
 * full list — see the track numbers on an album, which are the release's own
 * and not positions in whatever the filter left.
 */
internal fun List<Song>.matching(query: String): List<IndexedValue<Song>> {
    val all = withIndex().toList()
    if (query.isBlank()) return all
    return all.filter { (_, song) ->
        song.title.contains(query, ignoreCase = true) ||
            song.artist.contains(query, ignoreCase = true) ||
            song.albumName?.contains(query, ignoreCase = true) == true
    }
}

/**
 * An artist: their name across the foot of the photo [PageBackground] is
 * drawing behind this. See [ReleaseHeader] for why the picture isn't here.
 */
@Composable
private fun ArtistHeader(
    page: DetailPage,
    palette: ArtworkPalette,
    artHeight: Dp,
    signature: ArtistSignature? = null,
) {
    Box(Modifier.fillMaxWidth()) {
        Spacer(Modifier.fillMaxWidth().height(artHeight + HEADER_DROP))
        var logoShown by remember(signature?.imageUrl) { mutableStateOf(false) }
        val imageUrl = signature?.imageUrl
        val context = LocalPlatformContext.current
        val isSvg = signature?.format == "svg"
        val aspect = (signature?.aspect ?: 2.5f).coerceIn(0.4f, 6f)
        val request = remember(imageUrl) {
            imageUrl?.let {
                ImageRequest.Builder(context).data(it).apply {
                    allowHardware(false)
                    httpHeaders(
                        NetworkHeaders.Builder()
                            .set("User-Agent", "Mozilla/5.0 (Android; Mobile; rv:130.0) Gecko/130.0 Firefox/130.0")
                            .build()
                    )
                    if (isSvg) {
                        size(SVG_DECODE_WIDTH, (SVG_DECODE_WIDTH / aspect).roundToInt())
                    } else {
                        size(coil3.size.Size.ORIGINAL)
                        transformations(SignatureInkTransformation)
                    }
                }.build()
            }
        }
        val maxLogoHeight = artHeight * ARTIST_LOGO_MAX_HEIGHT * SIGNATURE_SCALE

        LaunchedEffect(request) {
            if (request == null) {
                logoShown = false
                return@LaunchedEffect
            }
            try {
                val result = SingletonImageLoader.get(context).execute(request)
                if (result is coil3.request.SuccessResult) {
                    logoShown = true
                }
            } catch (_: Exception) {}
        }

        AnimatedContent(
            targetState = logoShown && imageUrl != null,
            transitionSpec = { fadeIn(tween(380)) togetherWith fadeOut(tween(220)) },
            label = "artistTitleOrSignature",
            modifier = Modifier.align(Alignment.BottomCenter),
        ) { isLogo ->
            if (isLogo && request != null) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AsyncImage(
                        model = request,
                        contentDescription = page.title,
                        contentScale = ContentScale.Fit,
                        colorFilter = if (isSvg) ColorFilter.tint(Color.White) else null,
                        modifier = Modifier
                            .padding(top = 14.dp, bottom = 6.dp)
                            .layout { measurable, constraints ->
                                val widest = constraints.maxWidth * ARTIST_LOGO_WIDTH * SIGNATURE_SCALE
                                val height = minOf(widest / aspect, maxLogoHeight.toPx()).roundToInt()
                                val width = (height * aspect).roundToInt()
                                val placeable = measurable.measure(Constraints.fixed(width, height))
                                layout(width, height) { placeable.place(0, 0) }
                            },
                    )
                    SignedByCaption(
                        name = page.title,
                        palette = palette,
                        modifier = Modifier.padding(horizontal = HEADER_GUTTER).padding(bottom = 20.dp),
                    )
                }
            } else {
                val isFavoriteMusic = page.isFavoriteMusicPage()
                val displayTitle = if (isFavoriteMusic) stringResource(R.string.favorite_music) else page.title
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.displayLarge,
                    color = palette.onBackground,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = HEADER_GUTTER, end = HEADER_GUTTER, top = 14.dp, bottom = 7.dp)
                        .copyOnLongPress(
                            textToCopy = displayTitle,
                            toastMessage = stringResource(R.string.copied_album_format, displayTitle)
                        ),
                )
            }
        }
    }
}

/** "Signed by **Name**" — the artist's name in bold, whatever order the language puts it in. */
@Composable
private fun SignedByCaption(
    name: String,
    palette: ArtworkPalette,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Center,
) {
    val signed = stringResource(R.string.signed_by, name)
    val nameAt = signed.indexOf(name)
    Text(
        text = buildAnnotatedString {
            append(signed)
            if (nameAt >= 0) {
                addStyle(SpanStyle(fontWeight = FontWeight.Bold), nameAt, nameAt + name.length)
            }
        },
        style = MaterialTheme.typography.bodyMedium,
        color = palette.onBackground.copy(alpha = 0.8f),
        textAlign = textAlign,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * Everything on a detail page that is colour rather than words: the page wash,
 * and the artwork sitting on top of it.
 *
 * This is the whole of what [MergeBand] blurs, and the reason it is a layer of
 * its own. The artwork used to live in the list's first item, which put it in
 * the same layer as the title and the buttons and the song rows — glass laid
 * over that would have smeared the text along with the picture. Split out, the
 * blur has the join to itself.
 *
 * It carries the artwork's scroll instead of being scrolled: the list owns the
 * gesture and reserves the room, and the picture is offset to follow whatever
 * the list did with item zero. Read in a layer block, so a scroll moves it
 * without recomposing anything.
 */
@Composable
private fun PageBackground(
    page: DetailPage,
    palette: ArtworkPalette,
    canvas: CanvasArtwork?,
    artHeight: Dp,
    listState: LazyListState,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    /** Override URL (e.g. a local gallery URI) that replaces [page.thumbnailUrl] for display. */
    effectiveThumbnailUrl: String? = null,
    /** True when the page is a playlist — triggers centered-card art layout instead of full-bleed crop. */
    isPlaylist: Boolean = false,
    fullBleed: Boolean = true,
) {
    Box(
        modifier
            .clipToBounds()
            .hazeSource(hazeState),
    ) {
        ArtworkWash(palette = palette, modifier = Modifier.matchParentSize())

        if (fullBleed) {
            val displayUrl = effectiveThumbnailUrl ?: page.thumbnailUrl

            val isFavoriteMusic = page.isFavoriteMusicPage()

            Box(
                Modifier
                    .fillMaxWidth()
                    .height(artHeight)
                    .offset { IntOffset(0, listState.headerTop(artHeight.toPx()).roundToInt()) },
            ) {
                if (isFavoriteMusic) {
                    val horizontalPad = 32.dp
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.25f),
                                        Color.Transparent,
                                    ),
                                ),
                            ),
                    )
                    Box(
                        modifier = Modifier
                            .padding(horizontal = horizontalPad, vertical = 16.dp)
                            .aspectRatio(1f)
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White)
                            .border(
                                width = 0.5.dp,
                                color = Color.White.copy(alpha = 0.3f),
                                shape = RoundedCornerShape(18.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = RaagaAccentRed,
                            modifier = Modifier.size(80.dp),
                        )
                    }
                } else if (isPlaylist && !fullBleed) {
                // Playlist: centered artwork card with rounded corners + shadow,
                // matching the expanded player's sleeve feel.
                // The gradient backdrop (ArtworkWash above) provides the full-bleed
                // colour, and the art sits centered on top of it.
                val horizontalPad = 32.dp
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    palette.wash.copy(alpha = 0.55f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
                AsyncImage(
                    model = displayUrl.artworkAt(HEADER_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .padding(horizontal = horizontalPad, vertical = 16.dp)
                        .aspectRatio(1f)
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(18.dp))
                        .border(
                            width = 0.5.dp,
                            color = palette.onBackground.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(18.dp),
                        )
                        .background(palette.elevated),
                )
            } else {
                AsyncImage(
                    model = displayUrl.artworkAt(HEADER_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .background(palette.elevated),
                )

                // Above the still art but below both gradients.
                canvas?.let { clip ->
                    CanvasArtworkPlayer(
                        canvas = clip,
                        isPlaying = true,
                        modifier = Modifier.matchParentSize(),
                    )
                }

                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0.00f to Color.Transparent,
                                0.45f to Color.Transparent,
                                0.70f to palette.wash.copy(alpha = 0.50f),
                                0.88f to palette.wash.copy(alpha = 0.85f),
                                1.00f to palette.wash,
                            ),
                        ),
                )
            }
        }
        }
    }
}

/**
 * One pane of glass laid across the join, blurring [PageBackground] through it.
 *
 * Centred on the bottom edge of the artwork, so half of it is over the picture
 * and half over the page below — which is what makes it a merge rather than a
 * fade. A blur samples across its own footprint, so colour from the sleeve is
 * carried down past where the sleeve ends and the page's colour is carried up
 * into it, and the line that used to be there has nothing left to be a line
 * between.
 *
 * Its own two edges are the only ones left to hide, and the mask does that: the
 * band arrives from nothing and leaves to nothing over [MERGE_BAND]'s full
 * height, which is long enough that there is no moment where it starts.
 *
 * Sits between the background and the list, so the title, the buttons and the
 * song rows are drawn on top of it and stay sharp.
 */
@Composable
private fun MergeBand(
    palette: ArtworkPalette,
    artHeight: Dp,
    listState: LazyListState,
    hazeState: HazeState,
) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    // Asked for no dynamic blur, the page falls back to what the background
    // does on its own: the sleeve settling onto the wash it is drawn over.
    if (reduceDynamicBlur) return

    Box(
        Modifier
            .fillMaxWidth()
            .height(MERGE_BAND)
            // Placed rather than translated, which for this one matters a great
            // deal: haze records where it is when it is *placed*, and a
            // graphicsLayer moves content at draw time, long after. Translated,
            // the band went on believing it was at the top of the screen — so
            // it blurred the top of the screen and painted that down here,
            // which is a blur of the wrong thing and leaves the join intact.
            .offset {
                IntOffset(
                    x = 0,
                    y = (
                        listState.headerTop(artHeight.toPx()) +
                            artHeight.toPx() - MERGE_BAND.toPx() / 2f
                        ).roundToInt(),
                )
            }
            .optimizedHazeEffect(hazeState) {
                // Without this the band draws nothing at all.
                //
                // Haze defaults to only blurring sources *below* it, which it
                // decides with `area.zIndex < hazeZIndex` — where hazeZIndex
                // comes from the nearest enclosing source. This page sits
                // inside the app's own full-window source, so that value is
                // 0f; our source is nested inside the same one, so its zIndex
                // is 0f as well; and `0 < 0` is false. The page's own
                // background was being filtered out of its own effect, leaving
                // it with no areas to blur. The bottom fade behind the tab bar
                // escapes this only because it is drawn outside that source
                // and so has no zIndex to be compared against.
                //
                // [hazeState] is private to this page and holds exactly one
                // area, so there is nothing here to filter.
                canDrawArea = { true }
                blurRadius = MERGE_BLUR
                // Haze's film grain is uniform across the layer, so it would
                // show up at the ends as texture over content the mask has
                // otherwise left alone — exactly the edges it is hiding.
                noiseFactor = 0f
                // An empty list falls through to whatever style is in scope, so
                // "no tint" has to be said as a transparent one. The band is
                // here to move colour around, not to add any.
                tints = listOf(HazeTint(Color.Transparent))
                backgroundColor = palette.wash
                mask = Brush.verticalGradient(
                    0.00f to Color.Transparent,
                    0.50f to Color.Black,
                    1.00f to Color.Transparent,
                )
            },
    )
}

/**
 * Where the top of the artwork currently is.
 *
 * The list is the one being scrolled; the background only has to agree with it.
 * While the header is item zero and on screen, how far it has been scrolled off
 * the top is exactly the offset the picture behind it needs. Once it isn't,
 * there is nothing to agree with, and everything hanging off this parks two
 * artwork-heights up — far enough that no part of anything comes back down.
 */
private fun LazyListState.headerTop(artHeightPx: Float): Float =
    if (firstVisibleItemIndex == 0) -firstVisibleItemScrollOffset.toFloat() else -artHeightPx * 2f

/**
 * How tall the glass is — generous, because half of its run is spent arriving
 * and half leaving, and a band that reaches full strength quickly has an edge
 * again.
 */
private val MERGE_BAND = 320.dp

/**
 * Wide enough that nothing of the picture survives where the band is at full
 * strength — not softened detail, none. A blur that leaves shapes behind reads
 * as a blurred photograph, and a blurred photograph next to a flat colour is
 * still two surfaces.
 */
private val MERGE_BLUR = 100.dp

/** The artist action row: Radio, Play circle, and Star / Follow. */
@Composable
private fun ActionRow(
    onPlay: () -> Unit,
    onStartRadio: () -> Unit,
    playEnabled: Boolean = true,
    offlineMessage: String? = null,
    bottomSpace: Dp = 22.dp,
    subscription: SubscriptionState? = null,
    onToggleSubscription: (() -> Unit)? = null,
    playColor: Color? = null,
    isBlocked: Boolean = false,
    onToggleBlock: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HEADER_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(ARTIST_ACTION_GAP, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconButton(
            icon = RaagaIcons.Radio,
            contentDescription = stringResource(R.string.start_radio),
            onClick = onStartRadio,
            enabled = playEnabled,
            haptic = Haptic.Resume,
            size = ARTIST_SIDE_BUTTON,
        )

        PlayCircle(
            onClick = onPlay,
            enabled = playEnabled,
            size = ARTIST_PLAY_BUTTON,
            iconScale = ARTIST_PLAY_ICON_SCALE,
            containerColor = playColor ?: Color.White,
        )

        if (subscription != null) {
            CircleIconButton(
                icon = if (subscription.subscribed) RaagaIcons.Check else RaagaIcons.Plus,
                contentDescription = stringResource(
                    if (subscription.subscribed) R.string.unsubscribe else R.string.subscribe,
                ),
                onClick = { onToggleSubscription?.invoke() },
                haptic = if (subscription.subscribed) Haptic.ToggleOff else Haptic.ToggleOn,
                size = ARTIST_SIDE_BUTTON,
            )
        }

        if (onToggleBlock != null) {
            CircleIconButton(
                icon = if (isBlocked) Icons.Rounded.CheckCircle else Icons.Rounded.Block,
                contentDescription = if (isBlocked) "Unblock Artist" else "Don't Play This Artist",
                onClick = onToggleBlock,
                haptic = if (isBlocked) Haptic.ToggleOff else Haptic.ToggleOn,
                size = ARTIST_SIDE_BUTTON,
                tint = if (isBlocked) Color(0xFFFF453A) else Color.White,
            )
        }
    }
    if (!offlineMessage.isNullOrBlank()) {
        Spacer(Modifier.height(10.dp))
        Text(
            text = offlineMessage,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.72f),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HEADER_GUTTER),
        )
    }
    Spacer(Modifier.height(bottomSpace))
}

/**
 * The prominent Play pill on release pages: a white capsule with black Play
 * icon and text.
 */
@Composable
private fun PlayPill(
    isPlaying: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    size: Dp = RELEASE_SIDE_BUTTON,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Row(
        modifier = modifier
            .height(size)
            .alpha(if (enabled) 1f else 0.38f)
            .clip(PILL_SHAPE)
            .background(Color.White, PILL_SHAPE)
            .clickable(enabled = enabled) {
                haptics.play(if (isPlaying) Haptic.Pause else Haptic.Resume)
                onClick()
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = if (isPlaying) Icons.Rounded.Pause else RaagaIcons.Play,
            contentDescription = null,
            tint = Color.Black,
            modifier = Modifier.size(17.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(if (isPlaying) R.string.pause else R.string.play),
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = Color.Black,
            maxLines = 1,
        )
    }
}

/**
 * The artist page's Play: a filled circle with the triangle punched out of it,
 * so the page shows through, as Apple Music does.
 */
@Composable
private fun PlayCircle(
    onClick: () -> Unit,
    enabled: Boolean = true,
    size: Dp,
    iconScale: Float,
    containerColor: Color,
) {
    val haptics = rememberHaptics()
    val description = stringResource(R.string.play)
    Box(
        modifier = Modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.38f)
            .clip(CircleShape)
            .clickable(enabled = enabled) {
                haptics.play(Haptic.Resume)
                onClick()
            }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawCircle(containerColor)
                val box = this.size.minDimension * iconScale
                val unit = box / 24f
                val origin = Offset((this.size.width - box) / 2f, (this.size.height - box) / 2f)
                val triangle = androidx.compose.ui.graphics.Path().apply {
                    moveTo(origin.x + 6.8f * unit, origin.y + 4.8f * unit)
                    lineTo(origin.x + 19.2f * unit, origin.y + 12f * unit)
                    lineTo(origin.x + 6.8f * unit, origin.y + 19.2f * unit)
                    close()
                }
                drawPath(triangle, Color.Black, blendMode = BlendMode.Clear)
                drawPath(
                    triangle,
                    Color.Black,
                    style = Stroke(
                        width = 2f * unit,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                    blendMode = BlendMode.Clear,
                )
            }
            .semantics { contentDescription = description },
    )
}

/**
 * Small circular icon-only button — Shuffle and its partner either side of
 * Play, on both the release and the artist page. A light veil with a hairline
 * edge.
 */
@Composable
private fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    haptic: Haptic = Haptic.Tap,
    size: Dp = RELEASE_SIDE_BUTTON,
    tint: Color = Color.White,
) {
    val haptics = rememberHaptics()
    Box(
        modifier = Modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.38f)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = LIGHT_FILL_ALPHA), CircleShape)
            .border(1.dp, Color.White.copy(alpha = TOP_RELEASE_EDGE_ALPHA), CircleShape)
            .clickable(enabled = enabled) {
                haptics.play(haptic)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(if (size <= RELEASE_SIDE_BUTTON) 18.dp else size * 0.44f),
        )
    }
}

/** Track count and running time, the way a release page signs off. */
@Composable
private fun ReleaseFooter(songs: List<Song>, palette: ArtworkPalette) {
    Text(
        text = songs.playtimeSummary(),
        style = MaterialTheme.typography.labelMedium,
        color = palette.onBackgroundVariant,
        modifier = Modifier.padding(start = HEADER_GUTTER, end = HEADER_GUTTER, top = 18.dp),
    )
}

/** "1.2M subscribers" and "3.4M monthly listeners", off the artist header. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArtistStatsRow(
    subscriberCountText: String?,
    monthlyListenerCount: String?,
    palette: ArtworkPalette,
) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            // Top padding is left to the header's own bottom inset (7.dp).
            .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // YouTube's own count text already reads "1.2M subscribers" in full,
        // so only the number is kept and the label re-said in the app's own
        // words — the one way to fit both stats on one line on a narrow
        // screen without either wrapping into two.
        subscriberCountText?.let {
            StatChip(
                icon = Icons.Rounded.Person,
                text = stringResource(R.string.subscribers, it.substringBefore(' ')),
                palette = palette,
            )
        }
        monthlyListenerCount?.let {
            StatChip(
                icon = Icons.Rounded.GraphicEq,
                text = stringResource(R.string.monthly_listeners, it.substringBefore(' ')),
                palette = palette,
            )
        }
    }
}

@Composable
private fun StatChip(icon: ImageVector, text: String, palette: ArtworkPalette) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .lightweightLiquidGlass(
                shape = CircleShape,
                fallbackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.onBackgroundVariant,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = palette.onBackgroundVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * YouTube's own editorial note for a release or an artist, collapsed to a
 * few lines with a tap to read the rest — the same "About" block Apple
 * Music and YouTube Music itself show under the header.
 *
 * Whether there's anything to expand is only knowable once the text has
 * been laid out at the collapsed line count, so the "More" toggle is held
 * back until that measurement says the clipped text actually lost
 * something — otherwise a two-line bio would show a toggle with nothing
 * behind it to reveal.
 */
@Composable
private fun AboutSection(title: String, text: String, palette: ArtworkPalette) {
    var expanded by remember(text) { mutableStateOf(false) }
    var clipped by remember(text) { mutableStateOf(false) }
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = palette.onBackground,
            modifier = Modifier.padding(
                start = ABOUT_GUTTER, end = ABOUT_GUTTER, top = 2.dp, bottom = 6.dp,
            ),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = palette.onBackgroundVariant,
            textAlign = TextAlign.Start,
            lineHeight = 22.sp,
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result -> if (!expanded) clipped = result.hasVisualOverflow },
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize()
                .padding(horizontal = ABOUT_GUTTER)
                .let { m -> if (clipped || expanded) m.clickable { expanded = !expanded } else m },
        )
        if (clipped || expanded) {
            Text(
                text = stringResource(if (expanded) R.string.less else R.string.more),
                style = MaterialTheme.typography.labelLarge,
                color = palette.accent,
                modifier = Modifier
                    .padding(horizontal = ABOUT_GUTTER, vertical = 4.dp)
                    .clickable { expanded = !expanded },
            )
        }
    }
}

@Composable
private fun SectionHeading(
    title: String,
    palette: ArtworkPalette,
    onShowAll: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 10.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = palette.onBackground,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (onShowAll != null) {
            Text(
                text = stringResource(R.string.show_all),
                style = MaterialTheme.typography.titleSmall,
                color = palette.accent,
                modifier = Modifier
                    .clickable(onClick = onShowAll)
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            )
        }
    }
}

/** Compact row used inside the artist song grid; no swipe, to keep the
 *  horizontal pager's gestures unambiguous. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactSongRow(
    song: Song,
    palette: ArtworkPalette,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    downloadedTint: Color? = null,
    isOffline: Boolean = false,
    isDownloaded: Boolean = false,
) {
    val dim = isOffline && !isDownloaded
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (dim) 0.45f else 1f)
            .combinedClickable(onClick = onClick, onLongClick = onLongPress)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = song.artworkAt(ROW_ART_PX),
            contentDescription = null,
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(7.dp))
                .thumbnailBorder(RoundedCornerShape(7.dp))
                .background(palette.elevated),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            ExplicitSongTitle(
                song = song,
                style = MaterialTheme.typography.titleMedium,
                color = palette.onBackground,
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (downloadedTint != null) {
            DownloadedBadge(song.videoId, downloadedTint, isDownloaded = isDownloaded)
        }
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(onClick = onLongPress),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.MoreVert,
                contentDescription = stringResource(R.string.more),
                tint = palette.onBackgroundVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * A row under "Suggested" — a track YouTube offers to round the playlist
 * out but that was never added. [onAdd] is the point of the row, so it gets
 * the trailing spot a track already on the playlist spends on "more"; the
 * long-press sheet is still one gesture away for anything else.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SuggestedSongRow(
    song: Song,
    palette: ArtworkPalette,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onAdd: () -> Unit,
    downloadedTint: Color? = null,
    isOffline: Boolean = false,
    isDownloaded: Boolean = false,
) {
    val dim = isOffline && !isDownloaded
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (dim) 0.45f else 1f)
            .combinedClickable(onClick = onClick, onLongClick = onLongPress)
            .padding(horizontal = PAGE_GUTTER, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = song.artworkAt(ROW_ART_PX),
            contentDescription = null,
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(8.dp))
                .thumbnailBorder(RoundedCornerShape(8.dp))
                .background(palette.elevated),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            ExplicitSongTitle(
                song = song,
                style = MaterialTheme.typography.titleMedium,
                color = palette.onBackground,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (downloadedTint != null) {
            DownloadedBadge(song.videoId, downloadedTint, isDownloaded = isDownloaded)
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(palette.accent.copy(alpha = 0.16f))
                .clickable(onClick = onAdd),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Add,
                contentDescription = stringResource(R.string.add_to_playlist),
                tint = palette.accent,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SectionCard(
    item: ShelfItem,
    palette: ArtworkPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(SHELF_CARD_WIDTH),
    onLongPress: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .combinedClickable(onClick = onClick, onLongClick = onLongPress),
    ) {
        AsyncImage(
            model = item.thumbnailUrl.artworkAt(CARD_ART_PX),
            contentDescription = null,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(10.dp))
                .thumbnailBorder(RoundedCornerShape(10.dp))
                .background(palette.elevated),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleMedium,
            color = palette.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = item.subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onBackgroundVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ArtistShelfGridPage(
    shelf: HomeShelf,
    palette: ArtworkPalette,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val gridState = rememberLazyGridState()
    val cardKeys = remember(shelf.items) { shelfCardKeys(shelf.items) }
    BoxWithConstraints(modifier.fillMaxSize().background(palette.background)) {
        val grid = libraryGrid(maxWidth - PAGE_GUTTER * 2)
        LazyVerticalGrid(
            columns = GridCells.Fixed(grid.columns),
            state = gridState,
            contentPadding = PaddingValues(
                top = topBarContentPadding(),
                bottom = contentPadding.calculateBottomPadding() + 16.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = PAGE_GUTTER),
        ) {
            items(shelf.items.size, key = { cardKeys[it] }) { index ->
                val item = shelf.items[index]
                SectionCard(
                    item = item,
                    palette = palette,
                    onClick = { onItemClick(item) },
                    onLongPress = onItemLongPress?.let { { it(item) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * Splits the one subtitle a browse row hands over into the credit line and the
 * metadata line.
 */
@Composable
private fun DetailPage.headerLines(trackCount: Int, playtime: String? = null): Pair<String, String> {
    val parts = subtitle.split("•", "·").map { it.trim() }.filter { it.isNotEmpty() }
    val year = parts.lastOrNull { it.length == 4 && it.all(Char::isDigit) }
    val kind = parts.firstOrNull { it.lowercase(Locale.ROOT) in KIND_WORDS }
    val credit = parts.filter { it != year && it != kind }.joinToString(", ")
    val meta = listOfNotNull(
        kind ?: type.localizedLabel(),
        year,
        trackCount.takeIf { it > 0 }?.let {
            pluralStringResource(R.plurals.track_count_plural, it, it)
        },
        playtime,
    ).joinToString(" · ")
    return credit to meta
}

@Composable
private fun List<Song>.playtime(): String? {
    val minutes = sumOf { it.durationText.toSeconds() } / 60
    return when {
        minutes <= 0 -> null
        minutes < 60 -> stringResource(R.string.minutes_short, minutes)
        else -> stringResource(R.string.hours_minutes_short, minutes / 60, minutes % 60)
    }
}

/** Subtitle words that name what a page *is* rather than who made it. */
private val KIND_WORDS = setOf(
    "album", "single", "ep", "playlist", "artist", "podcast", "episode", "song", "video",
)

@Composable
private fun BrowseType.localizedLabel(): String? = when (this) {
        BrowseType.ALBUM -> stringResource(R.string.album)
        BrowseType.PLAYLIST -> stringResource(R.string.playlist)
        BrowseType.ARTIST -> stringResource(R.string.artist)
        BrowseType.OTHER -> null
    }

/** "12 songs, 41 minutes" — omitting the time when the rows carry no durations. */
@Composable
private fun List<Song>.playtimeSummary(): String {
    val count = pluralStringResource(R.plurals.song_count_plural, size, size)
    val minutes = sumOf { it.durationText.toSeconds() } / 60
    return when {
        minutes <= 0 -> count
        minutes < 60 -> stringResource(R.string.song_count_with_minutes, count, minutes)
        else -> {
            val hours = minutes / 60
            val rest = minutes % 60
            val hourLabel = pluralStringResource(R.plurals.hour_count, hours.toInt(), hours)
            if (rest == 0) {
                stringResource(R.string.song_count_with_duration, count, hourLabel)
            } else {
                stringResource(R.string.song_count_with_hours_minutes, count, hourLabel, rest)
            }
        }
    }
}

/** "3:45" or "1:02:33" as seconds; 0 for anything that isn't a duration. */
private fun String?.toSeconds(): Int {
    val parts = this?.split(":")?.map { it.trim().toIntOrNull() ?: return 0 } ?: return 0
    return when (parts.size) {
        2 -> parts[0] * 60 + parts[1]
        3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
        else -> 0
    }
}
