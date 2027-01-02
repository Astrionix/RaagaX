package com.music.raaga.desktop

import com.music.raaga.ui.components.onMouseWheelVolume
import androidx.compose.ui.graphics.painter.BitmapPainter
import com.music.raaga.ui.components.optimizedHazeEffect
import com.music.raaga.ui.player.clearArtworkMeshCaches
import com.music.raaga.ui.player.rememberFullArtworkBlurImage
import com.music.raaga.ui.theme.clearArtworkPaletteCache
import com.music.raaga.ui.theme.rememberCoverInk

import com.music.raaga.data.canvas.ArtistSignature
import com.music.raaga.data.canvas.ArtistSignatureRepository
import coil3.compose.AsyncImage
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.foundation.layout.aspectRatio

import androidx.compose.foundation.lazy.LazyListState
import com.music.raaga.ui.components.LiquidGlassSegmentedControl
import com.music.raaga.ui.components.LiquidGlassVerticalSegmentedNavigation
import com.music.raaga.ui.components.LiquidGlassNavItem
import com.music.raaga.ui.components.LocalShelfRowChrome
import com.music.raaga.ui.components.ShelfRowChrome
import com.music.raaga.ui.components.ShelfRow
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableStateListOf
import com.music.raaga.ui.components.PAGE_GUTTER
import com.music.raaga.ui.components.trackColumnWidth
import com.music.raaga.ui.replay.ReplayCreditCard
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import com.music.raaga.data.YtMusicRepository
import com.music.raaga.data.aifilter.AiSongs
import com.music.raaga.data.model.EntityType
import com.music.raaga.data.model.SearchHistoryEntity
import com.music.raaga.ui.LocalPullToRefreshEnabled
import com.music.raaga.ui.addsongs.AddSongsDialog
import com.music.raaga.ui.components.SourceBadge
import com.music.raaga.ui.screens.ExploreScreen
import com.music.raaga.ui.screens.HomeScreen
import com.music.raaga.ui.screens.CompactTrackRow
import com.music.raaga.ui.screens.LibraryGridPage
import com.music.raaga.ui.screens.LibraryLink
import com.music.raaga.ui.screens.LibraryScreen
import com.music.raaga.ui.screens.MoodGenrePlaylistsScreen
import com.music.raaga.ui.screens.SearchScreen
import com.music.raaga.ui.screens.liveLibraryShelf
import com.music.raaga.ui.screens.spotifyShelfItems
import com.music.raaga.data.NerdStats
import com.music.raaga.playback.PlaybackPosition
import com.music.raaga.playback.QueueSource
import com.music.raaga.playback.QueueTimeline
import com.music.raaga.playback.QueueTimeline.asQueueEntry
import com.music.raaga.data.listentogether.partyQueueIndexOf
import com.music.raaga.data.listentogether.partyUpcomingAfter
import com.music.raaga.ui.LyricsProviderState
import com.music.raaga.ui.player.LyricsSidePanel
import com.music.raaga.ui.player.NowPlayingScreen
import com.music.raaga.ui.player.QueueSidePanel
import com.music.raaga.ui.player.PlayerBack
import com.music.raaga.ui.player.RepeatModes
import com.music.raaga.ui.player.rememberMixPulse
import androidx.compose.runtime.SideEffect
import com.music.raaga.data.model.QueueTier
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.blur
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.defaultScrollbarStyle
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import raaga.desktopapp.generated.resources.Res
import raaga.desktopapp.generated.resources.logo
import raaga.desktopapp.generated.resources.logo_mark
import raaga.desktopapp.generated.resources.ic_logo
import raaga.desktopapp.generated.resources.header_icon
import com.music.raaga.sharedui.resources.Res as SharedRes
import com.music.raaga.sharedui.resources.ic_youtube_music
import com.music.raaga.sharedui.resources.spotify_logo
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import raaga.desktopapp.generated.resources.sf_pro_display_bold
import raaga.desktopapp.generated.resources.sf_pro_display_heavy
import raaga.desktopapp.generated.resources.sf_pro_display_medium
import raaga.desktopapp.generated.resources.sf_pro_display_regular
import raaga.desktopapp.generated.resources.sf_pro_display_semibold
import com.music.raaga.data.model.ArtistPage
import com.music.raaga.data.model.BrowseItem
import com.music.raaga.data.model.BrowseType
import com.music.raaga.data.model.CARD_ART_PX
import com.music.raaga.data.model.HEADER_ART_PX
import com.music.raaga.data.model.HomeShelf
import com.music.raaga.data.model.LibraryPage
import com.music.raaga.data.model.LikeStatus
import com.music.raaga.data.model.MoodGenre
import com.music.raaga.data.model.MoodGenreSection
import com.music.raaga.data.model.PLAYER_ART_PX
import com.music.raaga.data.model.PlaylistPrivacy
import com.music.raaga.data.model.ROW_ART_PX
import com.music.raaga.data.model.SearchFilter
import com.music.raaga.data.model.SearchResult
import com.music.raaga.data.model.ShelfItem
import com.music.raaga.data.model.PlaybackSourceType
import com.music.raaga.data.model.Song
import com.music.raaga.data.model.SubscriptionState
import com.music.raaga.data.model.UiState
import com.music.raaga.data.model.UserPlaylist
import com.music.raaga.data.model.artworkAt
import com.music.raaga.data.model.durationMillis
import com.music.raaga.data.model.isSameTrackAs
import com.music.raaga.data.DetailFilter
import com.music.raaga.data.detailOrder
import com.music.raaga.data.model.isMatchMissing
import com.music.raaga.data.model.isMatchPending
import com.music.raaga.data.model.isUnresolvedSpotify
import com.music.raaga.data.model.withoutRepeatsOf
import com.music.raaga.data.settings.AutomixPerformanceMode
import com.music.raaga.data.settings.LastPlayerScreen
import com.music.raaga.data.settings.PlayerTheme
import com.music.raaga.data.settings.SmartAnalysis
import com.music.raaga.data.settings.SongSort
import com.music.raaga.data.settings.TrackAnalysisState
import com.music.raaga.data.settings.TransitionWindow
import com.music.raaga.data.spotify.SPOTIFY_PAGE_PREFIX
import com.music.raaga.data.spotify.SpotifyAccount
import com.music.raaga.data.spotify.SpotifyLibrary
import com.music.raaga.data.spotify.SpotifyPlaylist
import com.music.raaga.data.spotify.libraryPlaylists
import com.music.raaga.data.spotify.releaseShareUrl
import com.music.raaga.ui.icons.RaagaIcons
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.HazeMaterials
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.system.exitProcess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.jetbrains.compose.resources.Font as composeFont
import org.jetbrains.compose.resources.painterResource

/**
 * The margin every page keeps from the window's edge.
 *
 * Desktop-only pages share Library's edge inset so switching destinations does not move the page
 * content sideways.
 */
internal val DesktopPageGutter = PAGE_GUTTER

internal val DesktopBackground = Color(0xFF000000)
internal val DesktopSurface = Color(0xFF0D0D0F)
private val DesktopSurfaceRaised = Color(0xFF1C1C1E)
internal val DesktopGlass = Color(0x661C1C1E)
internal val DesktopGlassStrong = Color(0xCC0D0D0F)

/** The floating bars in the narrow layout. */
internal val DesktopBarGlass = Color(0xB324242A)

/** The backdrop the floating bars blur. */
internal val LocalDesktopHaze = staticCompositionLocalOf<HazeState?> { null }

/** How much a page's scrollable should keep clear of the floating bars. */
internal val LocalDesktopBottomInset = staticCompositionLocalOf { 0.dp }

/** Android's own edge on these bars: `Color.White.copy(alpha = 0.10f)`. */
internal val DesktopBarEdge = Color(0x1AFFFFFF)
internal val DesktopAccent = Color.White

/** Deleting, signing out, and anything that failed — the one place a colour survives, as on Android. */
internal val DesktopDestructive = Color(0xFFFF453A)

/** A chip the way Android draws a chosen segment: solid white with black on it, or nothing at all. */
@Composable
internal fun desktopChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = Color.Transparent,
    labelColor = DesktopSecondary,
    selectedContainerColor = Color.White,
    selectedLabelColor = Color.Black,
)

/** Apple/Web style toggle switch: green track with solid white thumb on, faint wash with white thumb off. */
@Composable
internal fun desktopSwitchColors() = SwitchDefaults.colors(
    checkedTrackColor = Color(0xFF34C759),
    checkedThumbColor = Color.White,
    checkedBorderColor = Color.Transparent,
    uncheckedTrackColor = Color.White.copy(alpha = 0.16f),
    uncheckedThumbColor = Color.White,
    uncheckedBorderColor = Color.Transparent,
)
internal val DesktopSecondary = Color(0xFF8E8E93)
internal val DesktopDivider = Color(0xFF2C2C2E)
private const val STATS_SAMPLE_MS = 5_000L

/** How often the playhead is offered to the history tracker. */
private const val HISTORY_SAMPLE_MS = 5_000L

/** How long the search field is left alone before its typeahead is asked for. */
private const val SUGGESTION_DEBOUNCE_MS = 220L

/** How many tracks a station is built with when one is started explicitly. */
/** A search costs more than a completion, so the live rows wait for a longer pause. */
private const val TYPEAHEAD_MEDIA_DEBOUNCE_MS = 400L

/** How many playable rows the dropdown shows, matching Android's own limit. */
private const val TYPEAHEAD_MEDIA_LIMIT = 8

private const val INITIAL_RADIO_TRACKS = 24

/** An artist's top songs, capped so the release shelves are not buried. */
private const val MAX_ARTIST_SONGS = 20
private const val ARTIST_SONGS_PER_COLUMN = 4

/** The artist photograph's height. */
private val ARTIST_BANNER_HEIGHT = 340.dp

/** The library shelf the account's own playlists arrive on, and the one edits are spliced into. */
private const val PLAYLISTS_SHELF = "Playlists"
private const val STATS_MAX_DELTA_MS = 15_000L
private const val SCROBBLE_THRESHOLD_MS = 180_000L

/** Used for tracking restart of the current song when previous button is pressed. */
private const val BACK_RESTARTS_AFTER_MS = 10_000L

/** How long the supplier waits for the server to echo an AutoPlay queue addition. */
private const val PARTY_AUTOPLAY_ECHO_TIMEOUT_MS = 5_000L

/** The phone gives one empty station response a delayed second chance. */
private const val AUTOPLAY_EMPTY_REFRESH_DELAY_MS = 2_000L

/** The phone's dark scheme, which the shared pages are drawn against. */
internal fun desktopColorScheme() = darkColorScheme(
    primary = DesktopAccent,
    // Black on the accent, now that the accent is white.
    onPrimary = Color.Black,
    primaryContainer = Color.White.copy(alpha = 0.16f),
    onPrimaryContainer = Color.White,
    background = DesktopBackground,
    onBackground = Color.White,
    surface = DesktopSurface,
    onSurface = Color.White,
    surfaceVariant = DesktopSurfaceRaised,
    onSurfaceVariant = DesktopSecondary,
    outline = Color(0xFF2C2C2E),
    outlineVariant = DesktopDivider,
    surfaceTint = DesktopAccent,
)

@Composable
internal fun desktopTypography(): Typography {
    val sfProDisplay = FontFamily(
        composeFont(Res.font.sf_pro_display_regular, FontWeight.W400),
        composeFont(Res.font.sf_pro_display_medium, FontWeight.W500),
        composeFont(Res.font.sf_pro_display_semibold, FontWeight.W600),
        composeFont(Res.font.sf_pro_display_bold, FontWeight.W700),
        composeFont(Res.font.sf_pro_display_heavy, FontWeight.W800),
    )
    val defaults = Typography()
    return defaults.copy(
        displayLarge = defaults.displayLarge.copy(fontFamily = sfProDisplay, fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.8).sp),
        displayMedium = defaults.displayMedium.copy(fontFamily = sfProDisplay),
        displaySmall = defaults.displaySmall.copy(fontFamily = sfProDisplay),
        headlineLarge = defaults.headlineLarge.copy(fontFamily = sfProDisplay, fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.7).sp),
        headlineMedium = defaults.headlineMedium.copy(fontFamily = sfProDisplay, fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.4).sp),
        headlineSmall = defaults.headlineSmall.copy(fontFamily = sfProDisplay),
        titleLarge = defaults.titleLarge.copy(fontFamily = sfProDisplay, fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.3).sp),
        titleMedium = defaults.titleMedium.copy(fontFamily = sfProDisplay, fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = (-0.2).sp),
        titleSmall = defaults.titleSmall.copy(fontFamily = sfProDisplay),
        bodyLarge = defaults.bodyLarge.copy(fontFamily = sfProDisplay, fontWeight = FontWeight.W400, fontSize = 16.sp),
        bodyMedium = defaults.bodyMedium.copy(fontFamily = sfProDisplay, fontWeight = FontWeight.W400, fontSize = 14.sp),
        bodySmall = defaults.bodySmall.copy(fontFamily = sfProDisplay),
        labelLarge = defaults.labelLarge.copy(fontFamily = sfProDisplay),
        labelMedium = defaults.labelMedium.copy(fontFamily = sfProDisplay, fontWeight = FontWeight.W600, fontSize = 12.sp),
        labelSmall = defaults.labelSmall.copy(fontFamily = sfProDisplay, fontWeight = FontWeight.W600, fontSize = 11.sp),
    )
}

internal enum class DesktopDestination(val id: String, val label: String) {
    LISTEN_NOW("listen-now", "Home"),
    EXPLORE("explore", "Explore"),
    LIBRARY("library", "Library"),
    LIKED_SONGS("liked-songs", "Liked Songs"),
    SEARCH("search", "Search"),
    HISTORY("history", "History"),
    DOWNLOADS("downloads", "Downloads"),
    LOCAL_MUSIC("local-music", "Local Music"),
    SETTINGS("settings", "Settings"),
}

private enum class DesktopRepeatMode {
    OFF,
    ALL,
    ONE,
    ;

    fun next(): DesktopRepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }

    fun label(): String = when (this) {
        OFF -> "Off"
        ALL -> "All"
        ONE -> "One"
    }
}

@Composable
fun RaagaDesktopApp() {
    val scope = rememberCoroutineScope()
    // Filled once the audio engine exists. Local playback helpers use this single hook so every
    // transport and queue gesture reaches Listen Together without duplicating protocol logic.
    val partySyncHolder = remember { arrayOfNulls<DesktopPartySync>(1) }
    val partyState by DesktopListenTogether.state.collectAsState()
    var personalQueueStash by remember { mutableStateOf<DesktopQueue?>(null) }
    var personalPositionStash by remember { mutableStateOf(0L) }
    var personalPlayingStash by remember { mutableStateOf(false) }
    val persistence = remember { DesktopPersistence() }
    var availableUpdate by remember { mutableStateOf<DesktopUpdateChecker.UpdateInfo?>(null) }
    var latestUpdateInfo by remember { mutableStateOf<DesktopUpdateChecker.UpdateInfo?>(null) }
    var manualCheckMessage by remember { mutableStateOf<String?>(null) }
    val updateDownloadState by DesktopUpdateChecker.downloadState.collectAsState()
    LaunchedEffect(Unit) {
        delay(12_000L)
        DesktopUpdateChecker.check()?.let { info ->
            latestUpdateInfo = info
            availableUpdate = info
        }
    }
    availableUpdate?.let { update ->
        AlertDialog(
            onDismissRequest = {
                if (updateDownloadState !is DesktopUpdateChecker.DownloadState.Downloading) {
                    availableUpdate = null
                }
            },
            shape = RoundedCornerShape(22.dp),
            containerColor = Color(0xFF181A1F),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFD6D8DC),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = DesktopSettingsGreen,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Raaga Update Available: v${update.version}", fontWeight = FontWeight.SemiBold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (val state = updateDownloadState) {
                        is DesktopUpdateChecker.DownloadState.Idle -> {
                            Text(
                                "Raaga ${update.version} is out — you have ${DesktopUpdateChecker.currentVersion}.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Medium,
                            )
                            val notesText = update.notes?.takeIf { it.isNotBlank() }?.let {
                                DesktopUpdateChecker.formatReleaseNotes(it)
                            }
                            if (!notesText.isNullOrBlank()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 240.dp)
                                        .verticalScroll(rememberScrollState()),
                                ) {
                                    Text(
                                        notesText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFBFC3CC),
                                        lineHeight = 19.sp,
                                    )
                                }
                            }
                        }
                        is DesktopUpdateChecker.DownloadState.Downloading -> {
                            Text(
                                "Downloading update in background...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                            )
                            LinearProgressIndicator(
                                progress = { state.progress },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = DesktopSettingsGreen,
                                trackColor = Color.White.copy(alpha = 0.15f),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                val dl = String.format(java.util.Locale.US, "%.1f MB", state.downloadedBytes.toDouble() / (1024.0 * 1024.0))
                                val tot = if (state.totalBytes > 0) String.format(java.util.Locale.US, "%.1f MB", state.totalBytes.toDouble() / (1024.0 * 1024.0)) else "--"
                                Text(
                                    "$dl / $tot",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DesktopSecondary,
                                )
                                Text(
                                    "${(state.progress * 100).toInt()}%",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = DesktopSettingsGreen,
                                )
                            }
                        }
                        is DesktopUpdateChecker.DownloadState.Ready -> {
                            Text(
                                "Update downloaded successfully! Restart Raaga now to apply the new version.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White,
                            )
                        }
                        is DesktopUpdateChecker.DownloadState.Failed -> {
                            Text(
                                "Download failed: ${state.message}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                when (val state = updateDownloadState) {
                    is DesktopUpdateChecker.DownloadState.Idle -> {
                        Button(
                            onClick = {
                                if (update.downloadUrl != null) {
                                    DesktopUpdateChecker.startDownload(update)
                                } else {
                                    DesktopExternalLinks.open(update.releaseUrl)
                                    availableUpdate = null
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = DesktopSettingsGreen),
                        ) {
                            Text("Download & Install OTA", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                    is DesktopUpdateChecker.DownloadState.Downloading -> {
                        TextButton(
                            onClick = { DesktopUpdateChecker.cancelDownload() },
                        ) {
                            Text("Cancel", color = Color.White)
                        }
                    }
                    is DesktopUpdateChecker.DownloadState.Ready -> {
                        Button(
                            onClick = { DesktopUpdateChecker.installUpdate(state.file) },
                            colors = ButtonDefaults.buttonColors(containerColor = DesktopSettingsGreen),
                        ) {
                            Text("Restart & Install", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                    is DesktopUpdateChecker.DownloadState.Failed -> {
                        Button(
                            onClick = { DesktopUpdateChecker.startDownload(update) },
                            colors = ButtonDefaults.buttonColors(containerColor = DesktopSettingsGreen),
                        ) {
                            Text("Retry", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            dismissButton = {
                when (updateDownloadState) {
                    is DesktopUpdateChecker.DownloadState.Idle -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = {
                                DesktopExternalLinks.open(update.downloadUrl ?: update.releaseUrl)
                                availableUpdate = null
                            }) {
                                Text("Browser", color = DesktopSecondary)
                            }
                            TextButton(onClick = { availableUpdate = null }) {
                                Text(DesktopStrings["d_later", "Later"], color = DesktopSecondary)
                            }
                        }
                    }
                    is DesktopUpdateChecker.DownloadState.Failed -> {
                        TextButton(onClick = {
                            DesktopExternalLinks.open(update.downloadUrl ?: update.releaseUrl)
                            availableUpdate = null
                        }) {
                            Text("Browser", color = DesktopSecondary)
                        }
                    }
                    else -> {}
                }
            },
        )
    }
    manualCheckMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { manualCheckMessage = null },
            shape = RoundedCornerShape(22.dp),
            containerColor = Color(0xFF181A1F),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFD6D8DC),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = DesktopSettingsGreen,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Updates", fontWeight = FontWeight.SemiBold)
                }
            },
            text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = { manualCheckMessage = null }) {
                    Text("OK", color = DesktopSettingsGreen, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }
    var destination by remember { mutableStateOf(DesktopDestination.LISTEN_NOW) }
    var query by remember { mutableStateOf("") }
    var searchFilter by remember { mutableStateOf(SearchFilter.ALL) }
    var searchRows by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    // What has been searched before, and what YouTube thinks is being typed.
    val searchHistory by DesktopSearchHistory.recent.collectAsState()
    // Whether anything has been searched for since the field was last emptied: until then the
    // page shows recent searches rather than a result set.
    var searchCommitted by remember { mutableStateOf(false) }
    var searchScrollReset by remember { mutableStateOf(0) }
    var searchFocusRequested by remember { mutableStateOf(false) }
    var searchSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    // Playable rows for the half-typed query, shown under the text completions.
    var searchTypeahead by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    // False while the query is being set *by* the app.
    var searchTyping by remember { mutableStateOf(false) }
    var searchLoading by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    // The Addons tab: every enabled addon's and verified Tidal/Qobuz catalogue's rows instead of YouTube's.
    var searchAddons by remember { mutableStateOf(false) }
    var addonResults by remember { mutableStateOf<UiState<List<Song>>?>(null) }
    var addonSearchJob by remember { mutableStateOf<Job?>(null) }
    val addonSearchHistory by DesktopAddonSearchHistory.recent.collectAsState()
    var homeState by remember { mutableStateOf<UiState<List<HomeShelf>>>(UiState.Loading) }
    // The home feed is paged: `FEmusic_home` answers with a couple of shelves and a token, and
    // everything else arrives by following it.
    var homeContinuation by remember { mutableStateOf<String?>(null) }
    var homeLoadingMore by remember { mutableStateOf(false) }
    // Recently Played has its own request and its own skeleton at the head of the page, as on the
    // phone; it is only asked for with an account to have played on.
    var homeRecentsLoading by remember { mutableStateOf(false) }
    // Held out here so a page keeps its place when another is visited and it is come back to.
    val homeListState = rememberLazyListState()
    val exploreListState = rememberLazyListState()
    val moodGenreListState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    val libraryListState = rememberLazyListState()
    val libraryGridState = rememberLazyGridState()
    /** A Library shelf's "Show all", open as a grid in place of the page. */
    var libraryShowAll by remember { mutableStateOf<HomeShelf?>(null) }
    var addingSongs by remember { mutableStateOf(false) }
    var spotifyLibraryStatus by remember { mutableStateOf<String?>(null) }
    /** Where the one back button in the top bar goes: every place visited, oldest first. */
    val navHistory = remember { mutableStateListOf<DesktopNavEntry>() }
    /** Set while [goBack] puts a place back, so that move is not itself recorded as a visit. */
    val navRestoring = remember { booleanArrayOf(false) }
    /** Opens a song's menu at the pointer; set by the pages' menu host once it is in place. */
    var pageMenu by remember { mutableStateOf<(Song) -> Unit>({}) }
    val homeSeenTitles = remember { HashSet<String>() }
    var homeGeneration by remember { mutableStateOf(0) }
    var homeIdentity by remember { mutableStateOf<String?>(null) }
    var exploreState by remember { mutableStateOf<UiState<List<MoodGenreSection>>>(UiState.Loading) }
    var selectedMoodGenre by remember { mutableStateOf<MoodGenre?>(null) }
    // Bumped by a retry so the loaders below re-run without the state they are keyed on having to
    // change to something and back again.
    var exploreReloads by remember { mutableStateOf(0) }
    var moodGenreReloads by remember { mutableStateOf(0) }
    var moodGenreShelves by remember { mutableStateOf<UiState<List<HomeShelf>>>(UiState.Loading) }
    var selectedSong by remember { mutableStateOf<Song?>(null) }
    // The live queue: what is playing, what played before it, what is next.
    var liveQueue by remember {
        mutableStateOf(
            DesktopQueue.restored(
                persistence.queue(),
                persistence.string("queue_index", "0").toIntOrNull() ?: 0,
            ),
        )
    }
    // The order the queue was in before shuffle rearranged it, so the toggle can be undone.
    var preShuffleOrder by remember { mutableStateOf<List<String>>(emptyList()) }
    // One party AutoPlay top-up at a time; see topUpPartyAutoplay.
    val partyAutoplayLock = remember { Mutex() }
    val queue = liveQueue.songs
    // What was played on this computer. The account's own history replaces it
    // while signed in — see [remoteHistory] — because that is what Android's
    // History screen is and what makes a phone and a desktop agree.
    var history by remember { mutableStateOf(persistence.history()) }
    var remoteHistory by remember { mutableStateOf<List<Song>>(emptyList()) }
    var likedIds by remember { mutableStateOf(persistence.likedIds()) }
    // In-flight tail of the Liked Music chain; replaced whenever the library is fetched again.
    var likedSyncJob by remember { mutableStateOf<Job?>(null) }
    var dislikedIds by remember { mutableStateOf(persistence.dislikedIds()) }
    val overlays = remember { DesktopOverlays() }
    var downloads by remember { mutableStateOf(persistence.downloads()) }
    var localSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    val downloadQueue by DesktopDownloadQueue.active.collectAsState()
    val downloadInProgress = downloadQueue.keys
    var playlists by remember { mutableStateOf(persistence.playlists()) }
    var statsRevision by remember { mutableStateOf(0L) }
    var replayScope by remember { mutableStateOf<DesktopReplayScope>(DesktopReplayScope.AllTime) }
    val replayHolder = remember { DesktopAccounts.active()?.name.orEmpty() }
    var replaySummary by remember { mutableStateOf(DesktopListeningStats.summaryFor(replayScope)) }
    var replayAvailableMonths by remember { mutableStateOf(DesktopListeningStats.availableMonths()) }
    var replayStreak by remember { mutableStateOf(DesktopListeningStats.currentStreak()) }
    val artistFactsRev by DesktopArtistFacts.revision.collectAsState()
    var statsCountedSongs by remember { mutableStateOf<Set<String>>(emptySet()) }
    var playlistTarget by remember { mutableStateOf<Song?>(null) }
    // One busy flag and one message for every playlist edit: only one of them can be in flight,
    // because each is driven by a dialog that is modal.
    var playlistBusy by remember { mutableStateOf(false) }
    var playlistError by remember { mutableStateOf<String?>(null) }
    // The album and artist pages the playing track belongs to, looked up while
    // the player is open. Whatever started a track knew its title and artwork
    // but rarely its ids — a home-feed tile carries neither — so without this
    // the credit under the title is not a link at all. Android does the same
    // thing, and for the same reason; see its `links` in MainActivity.
    var trackLinks by remember { mutableStateOf<Song?>(null) }
    // Settings is a modal over whatever page is open, the way Music puts its own preferences in a
    // sheet rather than a navigation destination.
    var autoplay by remember { mutableStateOf(persistence.boolean("autoplay", true)) }
    var dontRepeatSuggestions by remember {
        mutableStateOf(persistence.boolean(KEY_DONT_REPEAT_SUGGESTIONS, false))
    }
    /** Everything AutoPlay has played or offered this run — see [KEY_DONT_REPEAT_SUGGESTIONS]. */
    val sessionSongHistory = remember { mutableListOf<Song>() }
    var filterNonMusicAudio by remember {
        mutableStateOf(persistence.boolean(DesktopLocalMusic.KEY_FILTER_NON_MUSIC_AUDIO, false))
    }
    var localMusicRevision by remember { mutableStateOf(0) }
    // The track the queued station was built around, so a top-up is asked for once per song rather
    // than once per recomposition.
    var autoplaySeed by remember { mutableStateOf<String?>(null) }
    var autoplayJob by remember { mutableStateOf<Job?>(null) }
    var automix by remember { mutableStateOf(persistence.boolean("automix", false)) }
    var automixPerformance by remember {
        mutableStateOf(
            runCatching { AutomixPerformanceMode.valueOf(persistence.string("automix_performance", "BALANCED")) }
                .getOrDefault(AutomixPerformanceMode.BALANCED),
        )
    }
    var shuffle by remember { mutableStateOf(persistence.boolean("shuffle", false)) }
    var repeatMode by remember {
        mutableStateOf(
            runCatching { DesktopRepeatMode.valueOf(persistence.string("repeat_mode", "OFF")) }
                .getOrDefault(DesktopRepeatMode.OFF),
        )
    }
    var playbackSpeed by remember { mutableStateOf(persistence.string("playback_speed", "1.0").toFloatOrNull() ?: 1.0f) }
    var volume by remember { mutableStateOf(persistence.string("volume", "1.0").toFloatOrNull()?.coerceIn(0.0f, 1.0f) ?: 1.0f) }
    var crossfadeSeconds by remember { mutableStateOf(persistence.string("crossfade_seconds", "0").toIntOrNull()?.coerceIn(0, 12) ?: 0) }
    var downloadQuality by remember { mutableStateOf(persistence.string("download_quality", "LOSSLESS")) }
    var trayIconEnabled by remember { mutableStateOf(persistence.boolean("tray_icon", true)) }
    var closeToTray by remember { mutableStateOf(persistence.boolean("close_to_tray", false)) }
    LaunchedEffect(Unit) {
        if (!persistence.boolean("close_to_tray_default_false_v1", false)) {
            persistence.saveBoolean("close_to_tray", false)
            persistence.saveBoolean("close_to_tray_default_false_v1", true)
            closeToTray = false
        }
    }
    // The three the FFmpeg engine unlocked: none of them could exist while JavaFX owned the decode,
    // because none of them can be done without the samples themselves.
    var spatialAudio by remember { mutableStateOf(persistence.boolean("spatial_audio", false)) }
    var dolbyAtmos by remember { mutableStateOf(persistence.boolean("dolby_atmos", true)) }
    var skipSilence by remember { mutableStateOf(persistence.boolean("skip_silence", false)) }
    var outputPrecision by remember { mutableStateOf(persistence.string("output_precision", "PCM_16")) }
    // The blob backdrop the mesh replaced, kept as an opt-out.
    var legacyMeshGradient by remember { mutableStateOf(persistence.boolean("legacy_mesh_gradient", false)) }
    var animatedCanvas by remember { mutableStateOf(persistence.boolean("animated_canvas", true)) }
    var spotifyCanvasCookie by remember { mutableStateOf(DesktopSpotifyToken.cookie()) }
    val spotifyTokenCookie by DesktopSpotifyToken.cookieFlow.collectAsState()
    LaunchedEffect(spotifyTokenCookie) { spotifyCanvasCookie = spotifyTokenCookie }
    val spotifyProfile by SpotifyAccount.profile.collectAsState()
    val spotifySignedIn by SpotifyAccount.connected.collectAsState()
    val spotifyPlaylists by SpotifyAccount.playlists.collectAsState()
    LaunchedEffect(spotifyCanvasCookie) { SpotifyAccount.refresh(spotifyCanvasCookie.isNotBlank()) }
    val spotifyLikes = spotifyCanvasCookie.isNotBlank() && spotifyProfile != null &&
        DesktopAppUiHost.spotifyLikeSync.collectAsState().value
    LaunchedEffect(liveQueue.current?.videoId, spotifyLikes) {
        if (spotifyLikes) liveQueue.current?.takeIf { it.localPath == null }?.let { SpotifyAccount.checkLiked(it) }
    }
    val likedOnSpotify by SpotifyAccount.likedOnSpotify.collectAsState()
    LaunchedEffect(likedOnSpotify) { (likedOnSpotify - likedIds).takeIf { it.isNotEmpty() }?.let { likedIds = likedIds + it } }
    var showNerdStats by remember { mutableStateOf(persistence.boolean("show_nerd_stats", false)) }
    var syncedLyrics by remember {
        mutableStateOf(persistence.boolean(DesktopLyricsClient.KEY_SYNCED_LYRICS, true))
    }
    var lyricsBlur by remember {
        mutableStateOf(persistence.boolean(DesktopLyricsClient.KEY_LYRICS_BLUR, true))
    }
    var prioritizeSyllables by remember {
        mutableStateOf(persistence.boolean(DesktopLyricsClient.KEY_PRIORITIZE_SYLLABLES, false))
    }
    var lyricsOrder by remember { mutableStateOf(persistence.lyricsSourceOrder()) }
    var lyricsOn by remember { mutableStateOf(persistence.lyricsEnabledSources()) }
    var fullBleedArtwork by remember { mutableStateOf(persistence.boolean("full_bleed_artwork", false)) }
    var accounts by remember { mutableStateOf(DesktopAccounts.accounts()) }
    var activeAccountId by remember { mutableStateOf(DesktopAccounts.activeAccountId()) }
    var activeProfileId by remember { mutableStateOf(DesktopAccounts.activeProfileId()) }
    var signInBusy by remember { mutableStateOf<String?>(null) }
    var signInError by remember { mutableStateOf<String?>(null) }
    var browserSignInJob by remember { mutableStateOf<Job?>(null) }
    val interactiveSignInBrowser = remember { DesktopBrowserSignIn.preferred() }
    val activeAccount = accounts.firstOrNull { it.accountId == activeAccountId } ?: accounts.firstOrNull()
    // The account's own library, fetched once a session is in force.
    var libraryState by remember { mutableStateOf<UiState<LibraryPage>>(UiState.Loading) }
    // Whether YouTube is actually accepting the session, which is not the same as having an account
    // saved.
    var youtubeSignedIn by remember { mutableStateOf(false) }
    // Set by an edit that the library feed has not caught up with yet.
    var libraryStale by remember { mutableStateOf(false) }
    // Bumped when the session changes underneath, so the loader below re-runs without anything it
    // is keyed on having to change to something and back.
    var sessionRevision by remember { mutableStateOf(0) }
    // Read off the library rather than fetched again: the Playlists shelf is the same feed the
    // picker wants, minus the entries no edit can be aimed at.
    val accountPlaylists = remember(libraryState) {
        (libraryState as? UiState.Success)?.data?.shelves
            ?.firstOrNull { it.title == PLAYLISTS_SHELF }
            ?.items
            ?.let(DesktopSearchClient::userPlaylists)
            .orEmpty()
    }
    // The add-to-playlist dialog intentionally keeps only playlists owned by the account. The
    // sidebar is a library browser instead, so it shows the complete paged shelf: owned, saved,
    // and YouTube's built-in playlists such as Liked Music.
    val sidebarAccountPlaylists = remember(libraryState, spotifyPlaylists) {
        (libraryState as? UiState.Success)?.data?.shelves
            ?.firstOrNull { it.title == PLAYLISTS_SHELF }
            ?.items
            ?.filter { it.browseId != null }
            .orEmpty() + spotifyShelfItems(spotifyPlaylists)
    }

    fun reloadLibrary() {
        libraryState = UiState.Loading
        sessionRevision++
        scope.launch { SpotifyAccount.refresh(spotifyCanvasCookie.isNotBlank()) }
    }

    /** Edits the Playlists shelf in place, without re-fetching it. */
    fun editPlaylistShelf(edit: (List<ShelfItem>) -> List<ShelfItem>) {
        val page = (libraryState as? UiState.Success)?.data ?: return
        val index = page.shelves.indexOfFirst { it.title == PLAYLISTS_SHELF }
        val shelves = if (index >= 0) {
            page.shelves.toMutableList().apply {
                this[index] = this[index].copy(items = edit(this[index].items))
            }
        } else {
            // A fresh account has no Playlists shelf at all, and it is exactly the account most
            // likely to be making its first one.
            val items = edit(emptyList())
            if (items.isEmpty()) return
            listOf(HomeShelf(PLAYLISTS_SHELF, items)) + page.shelves
        }
        libraryState = UiState.Success(page.copy(shelves = shelves.toList()))
    }

    // Whoever was signed in last is signed in again, before anything asks YouTube for something
    // that depends on it.
    var accountsReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try {
            withContext(Dispatchers.IO) { DesktopAccounts.activate() }
            sessionRevision++
        } finally {
            accountsReady = true
        }
    }
    var audioQuality by remember { mutableStateOf(persistence.audioQuality()) }
    var sourceConfigs by remember { mutableStateOf(persistence.sourceConfigs()) }
    // A lost Tidal/Qobuz session switches its source off at once; the notice waits for Lossless quality.
    LaunchedEffect(Unit) {
        DesktopLossless.watchExpiry(
            scope = this,
            inUse = snapshotFlow { audioQuality == DesktopAudioQuality.LOSSLESS },
            switchOff = { provider ->
                val kind = if (provider == DesktopLossless.provider(DesktopSourceKind.QOBUZ)) DesktopSourceKind.QOBUZ else DesktopSourceKind.TIDAL
                val current = persistence.sourceConfigs()
                current.any { it.kind == kind && it.enabled }.also { wasOn ->
                    if (wasOn) {
                        persistence.saveSourceConfigs(current.map { if (it.kind == kind) it.copy(enabled = false) else it })
                        sourceConfigs = persistence.sourceConfigs()
                        DesktopModuleSource.reload()
                    }
                }
            },
        ) { provider ->
            DesktopPlayerHost.showMessage(
                DesktopStrings.format(
                    "lossless_verify_expired_notice",
                    provider.label,
                    fallback = "${provider.label} verification expired. Turn it on again in Sources to keep lossless.",
                ),
            )
        }
        DesktopLosslessReminders.install(this)
    }
    var sourceStatus by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val youtubeSourceEnabled = sourceConfigs.any {
        it.kind == DesktopSourceKind.YOUTUBE && it.enabled
    }
    val sleepTimerMinutes by DesktopSleepTimer.minutes.collectAsState()
    val sleepAfterTrack by DesktopSleepTimer.afterTrack.collectAsState()
    var sleepTimerTick by remember { mutableStateOf(0L) }
    LaunchedEffect(sleepTimerMinutes) {
        while (sleepTimerMinutes != null && currentCoroutineContext().isActive) {
            delay(1_000L)
            sleepTimerTick++
        }
    }
    val sleepRemainingMs = remember(sleepTimerMinutes, sleepTimerTick) {
        DesktopSleepTimer.remainingMs()
    }
    var openedCollection by remember { mutableStateOf<DesktopCollection?>(null) }
    var collectionLoadingMore by remember { mutableStateOf(false) }
    var collectionError by remember { mutableStateOf<String?>(null) }
    var collectionReloads by remember { mutableStateOf(0) }
    // The artist page is its own destination rather than a collection with a different header.
    var openedArtist by remember { mutableStateOf<DesktopArtistTarget?>(null) }
    var artistState by remember { mutableStateOf<UiState<ArtistPage>>(UiState.Loading) }
    var artistReloads by remember { mutableStateOf(0) }

    fun canonicalSong(song: Song): Song {
        val homeSong = (homeState as? UiState.Success)?.data.orEmpty()
            .asSequence()
            .flatMap { it.items.asSequence() }
            .filter { it.videoId == song.videoId }
            .map(ShelfItem::toSong)
            .firstOrNull()
        return if (homeSong != null && song.artist.isUnknownArtist()) {
            song.copy(
                artist = homeSong.artist,
                durationText = song.durationText ?: homeSong.durationText,
                thumbnailUrl = song.thumbnailUrl ?: homeSong.thumbnailUrl,
            )
        } else {
            song
        }
    }

    lateinit var startSong: (Song, Boolean) -> Unit
    lateinit var playbackEngine: DesktopPlaybackEngine

    fun saveQueue() {
        // A party queue is temporary. The phone keeps the listener's own queue aside and so does
        // desktop; never let a shared running order overwrite the queue restored after leaving or
        // after a process restart.
        if (DesktopListenTogether.state.value.inParty) return
        persistence.saveQueue(liveQueue.songs)
        persistence.saveString("queue_index", liveQueue.index.toString())
    }

    fun playCurrent(startPlaying: Boolean = true) {
        val song = liveQueue.current ?: return
        selectedSong = song
        history = (listOf(song) + history.filterNot { it.videoId == song.videoId }).take(50)
        saveQueue()
        persistence.saveHistory(history)
        val remote = DesktopConnect.manager.activeRemoteDevice.value
        if (remote != null) {
            val queueTracks = liveQueue.songs.map { it.toConnect() }
            val startIdx = queueTracks.indexOfFirst { it.id == song.videoId }.takeIf { it >= 0 } ?: 0
            playbackEngine.pause()
            DesktopConnect.manager.loadExplicitQueueToRemote(
                tracks = queueTracks,
                startIndex = startIdx,
                positionMs = 0L,
                playing = startPlaying,
            )
            return
        }
        playbackEngine.load(song, startPlaying)
        partySyncHolder[0]?.onLocalIntent(song.videoId)
        scope.launch { DesktopScrobbling.updateNowPlaying(song) }
    }

    fun partyTrackChangeBlocked(): Boolean {
        if (!DesktopListenTogether.state.value.controlsLocked) return false
        DesktopPlayerHost.showMessage("Only the party host can change playback")
        return true
    }

    /**
     * The phone's party queue for a track picked here: that track, then what the party's members
     * queued by hand. Never the album around it, and never the last track's AutoPlay — the party
     * shares one running order, and the phone builds it exactly this way.
     */
    fun partyPlaybackQueue(tapped: Song): List<Song> {
        val party = DesktopListenTogether.state.value
        val upcoming = partyUpcomingAfter(party.queue, party.playback, party.playback.track?.videoId)
        return QueueTimeline.buildPartyPlaybackQueue(
            tapped,
            tapped.queueSource(),
            DesktopQueue.adopt(liveQueue.upcoming, upcoming.map { it.toDesktopSong() }),
        )
    }

    /** A song played on its own — from a search row, a shelf card, history. */
    fun playSong(song: Song, startPlaying: Boolean = true, source: DesktopQueueSource? = null) {
        if (song.isUnresolvedSpotify) return
        if (partyTrackChangeBlocked()) return
        DesktopConnect.disconnectController()
        val tapped = canonicalSong(song).withSource(source)
        val songs = if (DesktopListenTogether.state.value.inParty) {
            partyPlaybackQueue(tapped)
        } else {
            // The phone's one-off queue: the song, then whatever the listener had queued by hand.
            QueueTimeline.buildOneOffQueue(liveQueue.songs, liveQueue.index, tapped, tapped.queueSource())
        }
        liveQueue = DesktopQueue(songs, index = 0)
        preShuffleOrder = emptyList()
        playCurrent(startPlaying)
    }

    /** Takes a captured cookie all the way to a saved account. */
    suspend fun signIn(cookie: String, label: String, sourceProfile: String? = null) {
        signInError = null
        signInBusy = label
        try {
            val scope = withContext(Dispatchers.IO) { DesktopYouTubeSession.adoptSessionScope(cookie) }
            if (scope == null) {
                signInError = "$label is not signed in to YouTube Music."
                return
            }
            DesktopYouTubeAuth.adopt(scope)
            // Asked with the session in force, so they describe the account that was just captured
            // rather than nobody in particular.
            val details = DesktopSearchClient.accountMenu().getOrNull()?.let(DesktopAccountParser::account)
            val channels = DesktopSearchClient.accountsList().getOrNull()
                ?.let(DesktopAccountParser::channels)
                .orEmpty()
            // Off the UI thread: saving reaches the platform keyring over D-Bus, and a blocking
            // call to another process is not something to do on the thread that is drawing.
            withContext(Dispatchers.IO) { DesktopAccounts.save(cookie, scope, details, channels, sourceProfile) }
            accounts = withContext(Dispatchers.IO) { DesktopAccounts.accounts() }
            activeAccountId = DesktopAccounts.activeAccountId()
            activeProfileId = DesktopAccounts.activeProfileId()
            overlays.signIn = false
            overlays.accounts = false
        } finally {
            signInBusy = null
        }
    }

    fun playSongs(songs: List<Song>, startIndex: Int = 0, source: DesktopQueueSource? = null) {
        val resolved = songs.filterNot { it.isUnresolvedSpotify }
        if (resolved.isEmpty()) return
        if (partyTrackChangeBlocked()) return
        DesktopConnect.disconnectController()
        val playable = resolved.map(::canonicalSong).map { it.withSource(source) }
        val at = startIndex.coerceIn(playable.indices)
        if (DesktopListenTogether.state.value.inParty) {
            liveQueue = DesktopQueue(partyPlaybackQueue(playable[at]), index = 0)
            preShuffleOrder = emptyList()
            playCurrent()
            return
        }
        // The phone's context queue: the album up to the pick, the pick, what the listener had
        // queued by hand, then the rest of the album.
        val built = QueueTimeline.buildContextQueue(
            currentTimeline = liveQueue.songs,
            currentIndex = liveQueue.index,
            newContextSongs = playable,
            selectedIndex = at,
            contextSource = playable[at].queueSource(),
        )
        liveQueue = if (shuffle) {
            DesktopQueue.shuffledStartingAt(built.timeline, built.startIndex)
        } else {
            // Keep the complete queue so Previous can navigate to the tracks before the selected one.
            DesktopQueue.startingAt(built.timeline, built.startIndex)
        }
        preShuffleOrder = if (shuffle) built.timeline.map(DesktopQueue::orderKey) else emptyList()
        playCurrent()
    }

    /** Moves within the queue, dropping whatever a forward jump passed over. */
    fun playQueueIndex(target: Int) {
        if (target !in liveQueue.songs.indices) return
        if (partyTrackChangeBlocked()) return
        DesktopConnect.disconnectController()
        liveQueue = liveQueue.jumpTo(target)
        playCurrent()
    }

    fun cycleSleepTimer() {
        when {
            sleepAfterTrack -> DesktopSleepTimer.cancel()
            sleepTimerMinutes == null -> DesktopSleepTimer.start(DesktopSleepTimer.presets.first())
            sleepTimerMinutes == DesktopSleepTimer.presets.last() -> DesktopSleepTimer.startAfterTrack()
            else -> {
                val current = DesktopSleepTimer.presets.indexOf(sleepTimerMinutes)
                DesktopSleepTimer.start(DesktopSleepTimer.presets.getOrElse(current + 1) { DesktopSleepTimer.presets.last() })
            }
        }
    }
    startSong = ::playSong

    /** Applies a rating locally and carries it to the account. */
    fun rate(song: Song, status: LikeStatus) {
        val wasLiked = song.videoId in likedIds
        if (status == LikeStatus.LIKE || (status == LikeStatus.INDIFFERENT && wasLiked)) {
            scope.launch {
                when (SpotifyAccount.syncLike(song.videoId, status == LikeStatus.LIKE, song)) {
                    SpotifyAccount.LikeSync.NO_MATCH -> DesktopPlayerHost.showMessage(
                        DesktopStrings["spotify_like_no_match", "Liked on YouTube Music only: no Spotify match"],
                    )
                    SpotifyAccount.LikeSync.FAILED -> DesktopPlayerHost.showMessage(
                        DesktopStrings["spotify_like_failed", "Could not update Spotify Liked Songs"],
                    )
                    else -> Unit
                }
            }
        }
        likedIds = if (status == LikeStatus.LIKE) likedIds + song.videoId else likedIds - song.videoId
        dislikedIds = if (status == LikeStatus.DISLIKE) {
            dislikedIds + song.videoId
        } else {
            dislikedIds - song.videoId
        }
        persistence.saveLikedIds(likedIds)
        persistence.saveDislikedIds(dislikedIds)
        if (status == LikeStatus.LIKE || (status == LikeStatus.INDIFFERENT && wasLiked)) {
            DesktopConnect.manager.announceLike(song.videoId, status == LikeStatus.LIKE)
        }
        scope.launch {
            DesktopSearchClient.rate(song.videoId, status)
                .onFailure { DesktopTrackLog.log("youtube: rating ${song.videoId} failed: ${it.message}") }
        }
    }

    fun toggleLike(song: Song) =
        rate(song, if (song.videoId in likedIds) LikeStatus.INDIFFERENT else LikeStatus.LIKE)

    fun toggleDislike(song: Song) =
        rate(song, if (song.videoId in dislikedIds) LikeStatus.INDIFFERENT else LikeStatus.DISLIKE)

    /** The origin the live queue is carrying, for anything appended to it. */
    fun currentQueueSource(): DesktopQueueSource? = liveQueue.current?.playbackSource?.let {
        DesktopQueueSource(
            it,
            liveQueue.current?.playbackSourceType ?: PlaybackSourceType.QUEUE,
            liveQueue.current?.playbackSourceId,
        )
    }

    /**
     * Queues a track by hand, into the listener's own section — "Play next" at its head, "Add to
     * queue" at its end, above the album and AutoPlay either way. In a party, held to the same
     * twenty-five upcoming songs the phone and the server allow.
     */
    fun enqueue(song: Song, next: Boolean) {
        val party = DesktopListenTogether.state.value
        if (party.controlsLocked) return
        if (party.inParty && liveQueue.upcoming.size >= DesktopPartySync.MAX_PARTY_UPCOMING_QUEUE) {
            DesktopPlayerHost.showMessage(
                "Queue is full (maximum ${DesktopPartySync.MAX_PARTY_UPCOMING_QUEUE} songs in party)",
            )
            return
        }
        val queued = canonicalSong(song).copy(radioName = liveQueue.current?.radioName)
            .withSource(currentQueueSource())
        liveQueue = liveQueue.enqueue(queued, playNext = next)
        saveQueue()
        partySyncHolder[0]?.onLocalIntent()
    }

    /** Slots a track in right after the one playing. */
    fun playNext(song: Song) = enqueue(song, next = true)

    /** Puts a track at the end of what the listener queued — not the end of the queue. */
    fun addToQueue(song: Song) = enqueue(song, next = false)

    /** Starts the station YouTube Music builds around one track. */
    fun startRadio(song: Song) {
        if (partyTrackChangeBlocked()) return
        val seed = canonicalSong(song).copy(radioName = song.title)
        scope.launch {
            // AutoPlay's section behind the seed, as the phone queues a station — which is also
            // what lets a party share it: a context tail is never published.
            val related = DesktopAutoplay.tracksFor(listOf(seed), seed, INITIAL_RADIO_TRACKS)
                .getOrNull()
                .orEmpty()
            if (related.isEmpty()) {
                DesktopTrackLog.log("radio: nothing to build a station on for '${song.title}'")
                return@launch
            }
            if (partyTrackChangeBlocked()) return@launch
            if (liveQueue.current?.videoId == seed.videoId) {
                liveQueue = DesktopQueue(listOf(liveQueue.current!!) + related, index = 0)
                saveQueue()
                partySyncHolder[0]?.onLocalIntent()
            } else {
                val station = listOf(seed.asQueueEntry(QueueTier.CONTEXT)) + related
                liveQueue = if (shuffle) DesktopQueue.shuffledStartingAt(station, 0) else DesktopQueue(station, 0)
                preShuffleOrder = if (shuffle) station.map(DesktopQueue::orderKey) else emptyList()
                playCurrent()
            }
            DesktopTrackLog.log("radio: started a station on '${song.title}' with ${related.size} tracks")
        }
    }

    /**
     * Opens an album or playlist in place of whatever page was open. The page it replaces is kept
     * in the history, not underneath: an artist page left standing under an album would be drawn
     * over it, which is how an album opened from an artist once went nowhere.
     */
    fun showCollection(collection: DesktopCollection) {
        addingSongs = false
        openedArtist = null
        overlays.replay = false
        overlays.settingsPage = null
        collectionError = null
        openedCollection = collection
    }

    /**
     * Opens an album or playlist by id straight away, with a loader where the tracks go, the way an
     * artist's page opens — rather than leaving the click with nothing to show until YouTube answers.
     * [fallback] is what the card that was clicked already knew.
     */
    fun openCollection(browseId: String, fallback: BrowseItem? = null) {
        val current = openedCollection
        if (current?.browseId == browseId && !current.loading) {
            showCollection(current)
            return
        }
        showCollection(
            DesktopCollection(
                browseId = browseId,
                title = fallback?.title.orEmpty(),
                subtitle = fallback?.subtitle.orEmpty(),
                thumbnailUrl = fallback?.thumbnailUrl,
                type = fallback?.type?.takeIf { it != BrowseType.OTHER } ?: browseTypeOf(browseId),
                songs = emptyList(),
                loading = true,
            ),
        )
        collectionReloads++
    }

    // Keyed on the id, so a second page opened before the first answered cancels the first rather
    // than racing it; and a loading page restored by Back fetches again.
    LaunchedEffect(openedCollection?.browseId, openedCollection?.loading, collectionReloads) {
        val pending = openedCollection
            ?.takeIf { it.loading && !it.browseId.startsWith(SPOTIFY_PAGE_PREFIX) }
            ?: return@LaunchedEffect
        collectionError = null
        DesktopSearchClient.browse(
            browseId = pending.browseId,
            fallback = BrowseItem(
                browseId = pending.browseId,
                title = pending.title,
                subtitle = pending.subtitle,
                thumbnailUrl = pending.thumbnailUrl,
                type = pending.type,
            ),
        ).fold(
            onSuccess = { loaded ->
                if (openedCollection?.browseId == pending.browseId) openedCollection = loaded
            },
            onFailure = { collectionError = it.message ?: "Could not open ${pending.title.ifBlank { "this page" }}" },
        )
    }

    // A Spotify playlist: its tracks, then each one's YouTube Music match.
    LaunchedEffect(openedCollection?.browseId, collectionReloads) {
        val page = openedCollection?.takeIf { it.browseId.startsWith(SPOTIFY_PAGE_PREFIX) }
            ?: return@LaunchedEffect
        if (!page.loading && page.songs.none { it.isMatchPending }) return@LaunchedEffect
        collectionError = null
        fun update(change: (DesktopCollection) -> DesktopCollection) {
            openedCollection?.takeIf { it.browseId == page.browseId }?.let { openedCollection = change(it) }
        }
        runCatching { loadSpotifyPlaylist(page.browseId.removePrefix(SPOTIFY_PAGE_PREFIX), ::update) }
            .onFailure { failure ->
                if (failure is CancellationException) throw failure
                DesktopTrackLog.log("spotify: playlist ${page.title} failed: ${failure.message}")
                collectionError = failure.message ?: "Could not open ${page.title}"
                update { if (it.songs.isEmpty()) it.copy(loading = true) else it }
            }
    }

    fun openAlbum(browseId: String) = openCollection(browseId)

    /** Copies the track's YouTube Music link. */
    fun shareSong(song: Song) {
        DesktopExternalLinks.copy("https://music.youtube.com/watch?v=${song.videoId}")
        DesktopTrackLog.log("copied a link to '${song.title}'")
    }

    /**
     * The link YouTube Music's own overflow shares for a release, built from the browse id rather
     * than fetched — nothing about it depends on the tracks or the account. Albums and playlists
     * only: an artist's is a channel link, not a release.
     */
    fun isLocalPlaylist(collection: DesktopCollection) = playlists.any { it.id == collection.browseId }

    fun shareCollection(collection: DesktopCollection) {
        if (isLocalPlaylist(collection)) return
        val id = collection.browseId
        if (collection.type != BrowseType.PLAYLIST && collection.type != BrowseType.ALBUM) return
        val url = releaseShareUrl(id, collection.type == BrowseType.PLAYLIST) ?: return
        DesktopExternalLinks.copy(url)
        DesktopTrackLog.log("copied a link to '${collection.title}'")
    }

    fun downloadSong(song: Song) {
        // A second tap on something already queued or running calls it off.
        if (song.videoId in downloadInProgress) {
            DesktopDownloadQueue.cancel(song.videoId)
            return
        }
        if (song.videoId in downloads.map(Song::videoId) || song.localPath != null) return
        DesktopDownloadQueue.enqueue(song)
    }

    /** Deletes the file a download saved and forgets the record. */
    fun removeDownload(song: Song) {
        scope.launch {
            withContext(Dispatchers.IO) { DesktopDownloadManager.delete(song) }
            downloads = downloads.filterNot { it.videoId == song.videoId }
            persistence.saveDownloads(downloads)
        }
    }

    /** Everything on a page, in the order it is listed. */
    fun downloadAll(songs: List<Song>) {
        val have = downloads.map(Song::videoId).toSet()
        DesktopDownloadQueue.enqueueAll(
            songs.filterNot { it.videoId in have || it.localPath != null },
        )
    }

    /** Keeps a station queued ahead of whatever is playing. */

    /**
     * How many AutoPlay tracks the party already has waiting after [videoId], or null outside a
     * party or while its queue does not hold that track yet.
     */
    fun partyAutoplayWaiting(party: DesktopListenTogether.State, videoId: String): Int? {
        if (!party.inParty) return null
        if (partyQueueIndexOf(party.queue, party.playback, videoId) < 0) return null
        return partyUpcomingAfter(party.queue, party.playback, videoId).count { it.fromAutoplay }
    }

    /**
     * Sends [suggestions] to the party and waits for them to come back; the phone's
     * `topUpPartyAutoplay`.
     *
     * Serialised, and the send-and-wait not cancellable, because a track change cancels the load in
     * flight and starts another: the second used to read the party before the first batch had
     * echoed, find nothing waiting, and send the same station again — every suggestion twice, on
     * every device. Holding the lock until the echo means the next top-up reads a queue that
     * already has these in it, and filters against it.
     */
    suspend fun topUpPartyAutoplay(currentId: String, suggestions: List<Song>): Boolean =
        partyAutoplayLock.withLock {
            withContext(NonCancellable) {
                val party = DesktopListenTogether.state.value
                val waiting = partyUpcomingAfter(party.queue, party.playback, currentId)
                val waitingIds = waiting.mapTo(HashSet()) { it.videoId }
                val room = MAX_QUEUED_AUTOPLAY - waiting.count { it.fromAutoplay }
                val fresh = suggestions.filterNot { it.videoId in waitingIds }.take(room.coerceAtLeast(0))
                if (fresh.isEmpty()) return@withContext true
                DesktopListenTogether.queueAdd(fresh.map { it.toPartyTrack(0L) })
                val added = fresh.first().videoId
                withTimeoutOrNull(PARTY_AUTOPLAY_ECHO_TIMEOUT_MS) {
                    DesktopListenTogether.state.first { state -> state.queue.items.any { it.videoId == added } }
                } != null
            }
        }

    fun loadAutoplaySongs(playFirst: Boolean = false) {
        val current = selectedSong ?: return
        val party = DesktopListenTogether.state.value
        if (!DesktopAutoplay.enabled(party, autoplay) ||
            repeatMode == DesktopRepeatMode.ALL ||
            (party.inParty && DesktopAutoplay.supplierId(party) != party.you?.memberId)
        ) return

        if (dontRepeatSuggestions) sessionSongHistory += current

        // In a party the server's queue is the one being topped up, and this computer's copy of it
        // lags by however long reconcile is held off. Counted from the copy, a batch that had
        // already landed read as missing and the same station went out again.
        val queued = partyAutoplayWaiting(party, current.videoId)
            ?: liveQueue.songs.drop(liveQueue.index + 1).count { it.fromAutoplay }
        val needed = MAX_QUEUED_AUTOPLAY - queued
        if (needed <= 0 && !playFirst) return
        // One request per seed.
        if (!playFirst && autoplaySeed == current.videoId) return
        autoplaySeed = current.videoId

        autoplayJob?.cancel()
        autoplayJob = scope.launch {
            var remaining = needed.coerceAtLeast(1)
            var emptyRefreshesRemaining = 1
            while (isActive) {
                DesktopTrackLog.log("autoplay: building a station from '${current.title}'")
                val at = liveQueue.songs.size
                // What the queue holds — the party's too — plus everything this session has
                // already offered.
                val partyQueue = DesktopListenTogether.state.value
                    .takeIf { it.inParty }?.queue?.items.orEmpty().map { it.toDesktopSong() }
                val suggestions = DesktopAutoplay.tracksFor(
                    existing = if (dontRepeatSuggestions) {
                        liveQueue.songs + partyQueue + sessionSongHistory
                    } else {
                        liveQueue.songs + partyQueue
                    },
                    seedSong = current,
                    limit = remaining,
                ).getOrElse { failure ->
                    DesktopTrackLog.log("autoplay: could not build a station: ${failure.message}")
                    emptyList()
                }
                // The listener may have moved on while the station was being fetched; appending
                // then would attach it to the wrong seed.
                val latestParty = DesktopListenTogether.state.value
                if (selectedSong?.videoId != current.videoId ||
                    !DesktopAutoplay.enabled(latestParty, autoplay) ||
                    (latestParty.inParty && DesktopAutoplay.supplierId(latestParty) != latestParty.you?.memberId)
                ) return@launch
                if (suggestions.isEmpty()) {
                    DesktopTrackLog.log("autoplay: no station came back for '${current.title}'")
                    // Match the phone's bounded recovery: retry once after a short delay, but only
                    // while the current track genuinely has no tail to play next.
                    if (liveQueue.index < 0 || liveQueue.index != liveQueue.songs.lastIndex) return@launch
                    if (emptyRefreshesRemaining-- <= 0) return@launch
                    delay(AUTOPLAY_EMPTY_REFRESH_DELAY_MS)
                    remaining = MAX_QUEUED_AUTOPLAY
                    continue
                }
                // The station carries on from what was playing, so it keeps that queue's origin —
                // Android holds the source on every queue item, not just the ones picked by hand.
                val inherited = current.playbackSource?.let {
                    DesktopQueueSource(it, current.playbackSourceType ?: PlaybackSourceType.QUEUE, current.playbackSourceId)
                }
                val queuedSuggestions = suggestions.map { it.withSource(inherited) }
                if (latestParty.inParty) {
                    // Match the phone: the server owns the party queue. Do not mutate this one
                    // device first; queueAdd is echoed back and all members apply it atomically.
                    val landed = topUpPartyAutoplay(current.videoId, queuedSuggestions)
                    if (!landed) {
                        autoplaySeed = null
                        DesktopTrackLog.log("autoplay: party refused the queue top-up; retry is armed")
                        return@launch
                    }
                    if (playFirst) DesktopListenTogether.next()
                } else {
                    liveQueue = liveQueue.append(queuedSuggestions)
                    saveQueue()
                    // The mix continues from where it was added rather than starting a queue of
                    // its own.
                    if (playFirst) playQueueIndex(at)
                }
                if (dontRepeatSuggestions) sessionSongHistory += suggestions
                DesktopTrackLog.log(
                    "autoplay: queued ${suggestions.size} after '${current.title}'",
                )
                return@launch
            }
        }
    }

    /**
     * Turning AutoPlay on or off, and what that does to the queue.
     *
     * Android runs one path for this — `toggleAutoplayFromNotification` — whether the switch was
     * thrown in the player or anywhere else, and it does more than set a flag. Off drops the
     * suggestions it had already queued, because switching it off is the listener saying they do
     * not want them. On clears the seed first, so the station is fetched again for the track
     * already playing rather than being refused as one this seed has been loaded for.
     */
    fun setAutoplay(enabled: Boolean) {
        if (DesktopListenTogether.state.value.controlsLocked) return
        autoplay = enabled
        persistence.saveBoolean("autoplay", enabled)
        autoplayJob?.cancel()
        autoplayJob = null
        autoplaySeed = null
        if (DesktopListenTogether.state.value.inParty) {
            // As on the phone, the server owns the effective setting and queue while connected.
            // Keep the personal preference for after leaving, but do not trim or top up this one
            // device ahead of the server's state broadcast.
            DesktopListenTogether.setAutoplay(enabled)
            return
        }
        if (enabled) {
            loadAutoplaySongs()
        } else {
            val trimmed = liveQueue.withoutAutoplay()
            if (trimmed !== liveQueue) {
                liveQueue = trimmed
                saveQueue()
            }
        }
    }

    fun playNext() {
        val remote = DesktopConnect.manager.activeRemoteDevice.value
        if (remote != null) {
            DesktopConnect.manager.sendNext()
            return
        }
        if (DesktopListenTogether.state.value.controlsLocked) return
        when {
            liveQueue.hasNext -> {
                liveQueue = liveQueue.next()
                playCurrent()
            }
            repeatMode == DesktopRepeatMode.ALL && liveQueue.songs.isNotEmpty() -> {
                liveQueue = liveQueue.copy(index = 0)
                playCurrent()
            }
            DesktopAutoplay.enabled(DesktopListenTogether.state.value, autoplay) ->
                loadAutoplaySongs(playFirst = true)
        }
    }

    fun playPrevious() {
        val remote = DesktopConnect.manager.activeRemoteDevice.value
        if (remote != null) {
            DesktopConnect.manager.sendPrevious()
            return
        }
        if (DesktopListenTogether.state.value.controlsLocked) return
        val positionMs = playbackEngine.state.value.positionMs

        // After 10 seconds, Previous restarts the current song.
        if (positionMs > BACK_RESTARTS_AFTER_MS) {
            playbackEngine.seekTo(0L)
            partySyncHolder[0]?.onLocalIntent()
            return
        }

        // Within 10 seconds, Previous goes to the previous song in queue.
        if (!liveQueue.hasPrevious) return
        liveQueue = liveQueue.previous()
        playCurrent()
    }

    /**
     * Shuffle rearranges the queue rather than switching playback to a hidden random order, so what
     * the queue shows stays what plays.
     */
    fun setShuffle(enabled: Boolean) {
        if (DesktopListenTogether.state.value.controlsLocked) return
        shuffle = enabled
        persistence.saveBoolean("shuffle", enabled)
        liveQueue = if (enabled) {
            preShuffleOrder = liveQueue.orderKeys()
            liveQueue.shuffledAhead()
        } else {
            liveQueue.inOrderOf(preShuffleOrder).also { preShuffleOrder = emptyList() }
        }
        saveQueue()
        partySyncHolder[0]?.onLocalIntent()
    }

    fun closePlaylistDialogs() {
        overlays.playlistDialog = false
        playlistTarget = null
        addingSongs = false
        overlays.rename = false
        overlays.delete = false
        playlistError = null
        playlistBusy = false
    }

    /** Creates a playlist — on the account when there is one, otherwise here. */
    fun createPlaylist(title: String, privacy: PlaylistPrivacy) {
        val name = title.trim()
        if (name.isBlank()) return
        val seed = playlistTarget
        // A track from another source cannot go in an account playlist, so the playlist made to
        // hold it is one kept here.
        if (!DesktopYouTubeAuth.isSignedIn || (seed != null && !DesktopSearchClient.isVideoId(seed.videoId))) {
            playlists = playlists + DesktopPlaylist(title = name, songs = listOfNotNull(seed))
            persistence.savePlaylists(playlists)
            closePlaylistDialogs()
            return
        }
        playlistBusy = true
        playlistError = null
        scope.launch {
            DesktopSearchClient.createPlaylist(name, privacy, listOfNotNull(seed?.videoId))
                .onSuccess { playlistId ->
                    closePlaylistDialogs()
                    editPlaylistShelf { items ->
                        val card = ShelfItem(
                            title = name,
                            // Only what this request itself establishes: an unseeded playlist gets
                            // a card of just its name rather than a guess at what the feed will
                            // call it.
                            subtitle = if (seed != null) "1 song" else "",
                            thumbnailUrl = seed?.thumbnailUrl,
                            videoId = null,
                            browseId = "VL$playlistId",
                        )
                        // Leads the shelf because it is the newest, which is the order the feed
                        // itself comes in.
                        listOf(card) + items.filterNot { it.browseId == card.browseId }
                    }
                    libraryStale = true
                }
                .onFailure {
                    playlistBusy = false
                    playlistError = it.message ?: "Could not create the playlist"
                }
        }
    }

    fun openPlaylist(playlist: DesktopPlaylist) {
        showCollection(
            DesktopCollection(
                browseId = playlist.id,
                title = playlist.title,
                subtitle = "Playlist • ${playlist.songs.size} songs",
                thumbnailUrl = playlist.songs.firstOrNull()?.thumbnailUrl,
                type = BrowseType.PLAYLIST,
                songs = playlist.songs,
            ),
        )
    }

    fun addToPlaylist(playlist: DesktopPlaylist) {
        val song = playlistTarget ?: return
        playlists = playlists.map { current ->
            if (current.id == playlist.id) current.copy(songs = (current.songs + song).distinctBy(Song::videoId)) else current
        }
        persistence.savePlaylists(playlists)
        playlistTarget = null
    }

    fun addToAccountPlaylist(playlist: UserPlaylist) {
        val song = playlistTarget ?: return
        playlistBusy = true
        playlistError = null
        scope.launch {
            DesktopSearchClient.addToPlaylist(playlist.playlistId, listOf(song.videoId))
                .onSuccess { closePlaylistDialogs() }
                .onFailure {
                    DesktopTrackLog.log("playlist: could not add ${song.videoId}: ${it.message}")
                    playlistBusy = false
                    playlistError = it.message ?: "Could not add to ${playlist.title}"
                }
        }
    }

    /** A playlist on the Spotify account, seeded with what's being added and given [cover] as its photo. */
    fun createSpotifyPlaylist(title: String, public: Boolean, cover: ByteArray?) {
        val name = title.trim()
        if (name.isBlank()) return
        val seeds = listOfNotNull(playlistTarget)
        playlistBusy = true
        playlistError = null
        scope.launch {
            val made = runCatching { SpotifyAccount.create(name, public, seeds) }.getOrElse {
                DesktopTrackLog.log("spotify: could not create '$name': ${it.message}")
                playlistBusy = false
                playlistError = DesktopStrings["spotify_playlist_failed", "Couldn't create the Spotify playlist"]
                return@launch
            }
            val coverFailure = cover?.let { jpeg -> runCatching { SpotifyAccount.setCover(made.id, jpeg) }.exceptionOrNull() }
            openCollection(SPOTIFY_PAGE_PREFIX + made.id, BrowseItem(SPOTIFY_PAGE_PREFIX + made.id, made.name, made.owner.orEmpty(), null, BrowseType.PLAYLIST))
            if (coverFailure != null) {
                DesktopTrackLog.log("spotify: '$name' made, but its cover was refused: ${coverFailure.message}")
                playlistBusy = false
                playlistError = DesktopStrings["spotify_cover_failed", "Playlist created, but Spotify didn't take the photo"]
                return@launch
            }
            closePlaylistDialogs()
        }
    }

    fun addToSpotifyPlaylist(playlist: SpotifyPlaylist) {
        val added = listOfNotNull(playlistTarget)
        if (added.isEmpty()) return
        playlistBusy = true
        playlistError = null
        scope.launch {
            runCatching { SpotifyAccount.add(playlist.id, added) }
                .onSuccess { result ->
                    if (result.unmatched.isEmpty()) {
                        closePlaylistDialogs()
                    } else {
                        playlistBusy = false
                        playlistError = DesktopStrings.format(
                            "spotify_no_match",
                            result.unmatched.size,
                            fallback = "${result.unmatched.size} songs had no Spotify match",
                        )
                    }
                }
                .onFailure {
                    DesktopTrackLog.log("spotify: could not add ${added.size} track(s): ${it.message}")
                    playlistBusy = false
                    playlistError = it.message ?: "Could not add to ${playlist.name}"
                }
        }
    }

    playbackEngine = remember {
        DesktopPlaybackEngine(
            onEnded = {
                selectedSong?.let(DesktopScrobbling::onPlaybackEnded)
                if (DesktopSleepTimer.afterTrack.value) {
                    DesktopSleepTimer.cancel()
                } else if (repeatMode == DesktopRepeatMode.ONE) {
                    // Replayed in place. [startSong] makes the track a queue of one, which threw
                    // the rest of the queue away the first time it repeated.
                    val song = selectedSong
                    if (song != null && liveQueue.current?.videoId == song.videoId) {
                        playCurrent()
                    } else {
                        song?.let { startSong(it, true) }
                    }
                } else {
                    playNext()
                }
            },
            onCrossfaded = { song ->
                scope.launch {
                    // The queue moves with the audio. Only the selection used to, which left the
                    // queue on the track that had just finished — so Next "advanced" onto the song
                    // already playing, and every later skip landed one behind.
                    liveQueue = liveQueue.afterHandoffTo(song.videoId)
                    saveQueue()
                    selectedSong = song
                    history = (listOf(song) + history.filterNot { it.videoId == song.videoId }).take(50)
                    persistence.saveHistory(history)
                    DesktopScrobbling.updateNowPlaying(song)
                    partySyncHolder[0]?.onLocalIntent()
                }
            },
        )
    }
    LaunchedEffect(playbackEngine) {
        DesktopConnect.playbackEngine = playbackEngine
        DesktopConnect.liveQueueProvider = { liveQueue.songs }
        DesktopConnect.onPlaySong = { song, positionMs, isPlaying ->
            selectedSong = song
            liveQueue = DesktopQueue(listOf(song), 0)
            playbackEngine.load(song, playWhenReady = isPlaying, startAtMs = positionMs)
        }
        DesktopConnect.onPlaySongsWithQueue = { songs, index, positionMs, isPlaying ->
            val cur = songs.getOrElse(index) { songs.first() }
            selectedSong = cur
            liveQueue = DesktopQueue(songs, index)
            playbackEngine.load(cur, playWhenReady = isPlaying, startAtMs = positionMs)
        }
        DesktopConnect.onNext = { playNext() }
        DesktopConnect.onPrevious = { playPrevious() }
        DesktopConnect.repeatProvider = {
            when (repeatMode) {
                DesktopRepeatMode.ONE -> "one"
                DesktopRepeatMode.ALL -> "all"
                DesktopRepeatMode.OFF -> "off"
            }
        }
        DesktopConnect.shuffleProvider = { shuffle }
        DesktopConnect.onRepeatMode = { mode ->
            val next = when (mode) {
                1 -> DesktopRepeatMode.ONE
                2 -> DesktopRepeatMode.ALL
                else -> DesktopRepeatMode.OFF
            }
            repeatMode = next
            persistence.saveString("repeat_mode", next.name)
        }
        DesktopConnect.onShuffle = { enabled ->
            setShuffle(enabled)
        }
        DesktopConnect.onAutoplay = { enabled ->
            autoplay = enabled
            persistence.saveBoolean("autoplay", enabled)
        }
        DesktopConnect.onFavorite = { id, liked ->
            likedIds = if (liked) likedIds + id else likedIds - id
            if (liked) dislikedIds = dislikedIds - id
            persistence.saveLikedIds(likedIds)
            persistence.saveDislikedIds(dislikedIds)
        }
        DesktopConnect.start()
    }
    val windowVisible by DesktopWindowVisibility.visible.collectAsState()
    LaunchedEffect(windowVisible) {
        DesktopConnect.manager.setAppVisible(windowVisible)
    }
    val partySync = remember(playbackEngine) {
        DesktopPartySync(
            scope = scope,
            engine = playbackEngine,
            playTrack = { shared, at ->
                // The phone's PartySync.load: the party's running order, standing on its track —
                // so the queue on screen moves with the song rather than keeping the old one as
                // "now playing" and the new one as the first thing still to come.
                val songs = DesktopQueue.adopt(liveQueue.songs, shared.map { it.toDesktopSong() })
                liveQueue = DesktopQueue(songs, at.coerceIn(songs.indices)).trimmed()
                liveQueue.current?.let { song ->
                    selectedSong = song
                    playbackEngine.load(song, playWhenReady = false)
                }
            },
            localQueue = { liveQueue.songs to liveQueue.index },
            applyPartyUpcoming = { upcoming ->
                val aligned = liveQueue.withPartyUpcoming(upcoming.map { it.toDesktopSong() })
                if (aligned !== liveQueue) liveQueue = aligned
            },
            applyPartyAutoplay = { _ ->
                // The party setting overrides the personal preference only while connected. The
                // phone deliberately does not persist it or delete queue rows on this device.
                autoplayJob?.cancel()
                autoplayJob = null
                autoplaySeed = null
            },
            onEnteredParty = {
                if (personalQueueStash == null) {
                    personalQueueStash = liveQueue
                    personalPositionStash = playbackEngine.state.value.positionMs
                    personalPlayingStash = playbackEngine.state.value.isPlaying
                }
            },
            onLeftParty = {
                personalQueueStash?.let { stashed ->
                    liveQueue = stashed
                    selectedSong = stashed.current
                    stashed.current?.let {
                        playbackEngine.load(it, personalPlayingStash, personalPositionStash)
                    }
                    saveQueue()
                }
                personalQueueStash = null
            },
        )
    }
    DisposableEffect(partySync) {
        partySyncHolder[0] = partySync
        partySync.start()
        onDispose {
            partySync.stop()
            if (partySyncHolder[0] === partySync) partySyncHolder[0] = null
        }
    }
    fun togglePlayPauseFromUser() {
        val remote = DesktopConnect.manager.activeRemoteDevice.value
        if (remote != null) {
            DesktopConnect.manager.sendToggle()
            return
        }
        if (partySync.handleLockedPlayPause()) return
        playbackEngine.togglePlayPause()
        partySync.onLocalIntent()
    }
    fun playFromUser() {
        val remote = DesktopConnect.manager.activeRemoteDevice.value
        if (remote != null) {
            DesktopConnect.manager.sendPlay()
            return
        }
        if (DesktopListenTogether.state.value.controlsLocked) {
            if (!playbackEngine.state.value.isPlaying) partySync.handleLockedPlayPause()
            return
        }
        playbackEngine.play()
        partySync.onLocalIntent()
    }
    fun pauseFromUser() {
        val remote = DesktopConnect.manager.activeRemoteDevice.value
        if (remote != null) {
            DesktopConnect.manager.sendPause()
            return
        }
        if (DesktopListenTogether.state.value.controlsLocked) {
            if (playbackEngine.state.value.isPlaying) partySync.handleLockedPlayPause()
            return
        }
        playbackEngine.pause()
        partySync.onLocalIntent()
    }
    val mprisController = remember(playbackEngine) {
        DesktopMprisController(
            onPlay = ::playFromUser,
            onPause = ::pauseFromUser,
            onPlayPause = ::togglePlayPauseFromUser,
            onNext = ::playNext,
            onPrevious = ::playPrevious,
            onShuffleChanged = { enabled ->
                shuffle = enabled
                persistence.saveBoolean("shuffle", enabled)
            },
            onLoopStatusChanged = { status ->
                repeatMode = when (status) {
                    "Track" -> DesktopRepeatMode.ONE
                    "Playlist" -> DesktopRepeatMode.ALL
                    else -> DesktopRepeatMode.OFF
                }
                persistence.saveString("repeat_mode", repeatMode.name)
            },
            onRateChanged = { value ->
                playbackSpeed = value.toFloat().coerceIn(0.25f, 3.0f)
                persistence.saveString("playback_speed", playbackSpeed.toString())
            },
            onVolumeChanged = { value ->
                volume = value.toFloat().coerceIn(0.0f, 1.0f)
                persistence.saveString("volume", volume.toString())
            },
            onSeek = { positionMs ->
                if (!DesktopListenTogether.state.value.controlsLocked) {
                    playbackEngine.seekTo(positionMs)
                    partySync.onLocalIntent()
                }
            },
        )
    }
    DisposableEffect(mprisController) {
        mprisController.start()
        onDispose { mprisController.stop() }
    }
    // The Windows half of the same idea. Linux has MPRIS above; on Windows this
    // is what the media keys and the volume flyout's card talk to.
    DisposableEffect(playbackEngine) {
        DesktopWindowsMedia.start(
            DesktopWindowsMedia.Controller(
                onPlay = ::playFromUser,
                onPause = ::pauseFromUser,
                onNext = ::playNext,
                onPrevious = ::playPrevious,
                onStop = ::pauseFromUser,
            ),
        )
        onDispose { DesktopWindowsMedia.stop() }
    }

    LaunchedEffect(playbackSpeed) { playbackEngine.setPlaybackSpeed(playbackSpeed) }
    LaunchedEffect(volume) { playbackEngine.setVolume(volume) }
    LaunchedEffect(audioQuality) { playbackEngine.setAudioQuality(audioQuality.name) }
    LaunchedEffect(automixPerformance) {
        playbackEngine.setAutomixPerformance(automixPerformance)
    }
    // Every one of the seven settings renders the same curve, so they are collected together
    // rather than destructured — seven sources of one tuning is seven chances to read them in the
    // wrong order.
    val eqEnabled by DesktopEqualizerSettings.enabled.collectAsState()
    val eqMode by DesktopEqualizerSettings.mode.collectAsState()
    val eqToneX by DesktopEqualizerSettings.toneX.collectAsState()
    val eqToneY by DesktopEqualizerSettings.toneY.collectAsState()
    val eqFocused by DesktopEqualizerSettings.focused.collectAsState()
    val eqBalance by DesktopEqualizerSettings.balance.collectAsState()
    val eqBands by DesktopEqualizerSettings.bands.collectAsState()
    LaunchedEffect(eqEnabled, eqMode, eqToneX, eqToneY, eqFocused, eqBalance, eqBands) {
        playbackEngine.setEqualizer(eqEnabled, DesktopEqualizerSettings.curve(), eqBalance)
    }
    val reverbEnabled by DesktopReverbSettings.enabled.collectAsState()
    val reverbSettings by DesktopReverbSettings.settings.collectAsState()
    LaunchedEffect(reverbEnabled, reverbSettings) {
        playbackEngine.setReverb(reverbEnabled, reverbSettings)
    }
    val karaokeEnabled by com.music.raaga.playback.Karaoke.enabled.collectAsState()
    LaunchedEffect(karaokeEnabled) {
        playbackEngine.setKaraoke(karaokeEnabled)
    }
    LaunchedEffect(spatialAudio, skipSilence, outputPrecision) {
        playbackEngine.setSpatialAudio(spatialAudio)
        playbackEngine.setSkipSilence(skipSilence)
        playbackEngine.setOutputPrecision(outputPrecision)
    }
    // Not while listening together, exactly as on the phone: a blend starts the next track early,
    // by a length this computer decides from its own copy of the audio, so every member would begin
    // the next song at a different moment and be dragged back by a correcting seek. The transition a
    // party shares is the plain one. The settings themselves are left alone and come back after.
    val inParty = partyState.inParty
    LaunchedEffect(automix, crossfadeSeconds, inParty, audioQuality, selectedSong?.videoId, queue, liveQueue.index, shuffle, repeatMode) {
        playbackEngine.setAutomixEnabled(automix && !inParty)
        playbackEngine.setCrossfadeSeconds(if (inParty) 0 else crossfadeSeconds)
        // Exactly what Next would play, so a crossfade can never blend into anything else. Shuffle
        // is already the queue's order; picking "the first track that is not this one" under it
        // blended into a song from history whenever the current one was not at the top.
        // Repeat-one prepares nothing: the track ends and [onEnded] starts it again, rather than
        // blending into the next one.
        val next = selectedSong
            ?.takeIf { repeatMode != DesktopRepeatMode.ONE }
            ?.let { liveQueue.followingFor(it.videoId, repeatAll = repeatMode == DesktopRepeatMode.ALL) }
        playbackEngine.prepareNext(next)
    }
    // Topped up on every track change, the way Android does it, rather than only once the queue has
    // run dry.
    LaunchedEffect(selectedSong?.videoId, autoplay, repeatMode) {
        loadAutoplaySongs()
    }
    val partyAutoplaySupplier = DesktopAutoplay.supplierId(partyState)
    LaunchedEffect(
        partyState.code,
        partyState.playback.autoplayEnabled,
        partyAutoplaySupplier,
    ) {
        if (partyState.inParty &&
            partyState.playback.autoplayEnabled &&
            partyAutoplaySupplier == partyState.you?.memberId
        ) {
            autoplayJob?.cancel()
            autoplayJob = null
            autoplaySeed = null
            loadAutoplaySongs()
        }
    }
    LaunchedEffect(liveQueue.songs.size, liveQueue.index, partyState.queue.seq) {
        val currentId = selectedSong?.videoId
        val shouldRefresh = DesktopAutoplay.queueNeedsRefresh(
            enabled = DesktopAutoplay.enabled(partyState, autoplay),
            repeatAll = repeatMode == DesktopRepeatMode.ALL,
            currentIndex = liveQueue.index,
            itemCount = liveQueue.songs.size,
            loadInProgress = autoplayJob?.isActive == true,
        )
        // Only re-arm a seed that has already been attempted. The track-change effect above owns
        // the initial load; this effect owns later local or server queue edits that expose a tail.
        if (shouldRefresh && currentId != null && autoplaySeed == currentId) {
            autoplayJob = null
            autoplaySeed = null
            loadAutoplaySongs()
        }
    }
    LaunchedEffect(Unit) {
        while (currentCoroutineContext().isActive) {
            delay(1_000L)
            if (DesktopSleepTimer.isExpired()) {
                DesktopSleepTimer.cancel()
                playbackEngine.pause()
            }
        }
    }
    val playback by playbackEngine.state.collectAsState()
    val activeRemoteDeviceState by DesktopConnect.manager.activeRemoteDevice.collectAsState()
    val remoteStatusState by DesktopConnect.manager.remoteStatus.collectAsState()
    val remoteStatusSeq by DesktopConnect.manager.remoteStatusSeq.collectAsState()

    val effectiveSong = remember(selectedSong, activeRemoteDeviceState, remoteStatusState?.track) {
        if (activeRemoteDeviceState != null && remoteStatusState?.track != null) {
            remoteStatusState!!.track!!.toSong()
        } else {
            selectedSong
        }
    }
    LaunchedEffect(effectiveSong?.videoId, effectiveSong?.thumbnailUrl) {
        DesktopArtworkCache.pinActive(effectiveSong?.thumbnailUrl)
    }

    val effectivePlayback = remember(playback, activeRemoteDeviceState, remoteStatusState, effectiveSong) {
        if (activeRemoteDeviceState != null && remoteStatusState != null) {
            playback.copy(
                song = effectiveSong,
                isPlaying = remoteStatusState!!.playing,
                positionMs = remoteStatusState!!.positionMs,
                durationMs = remoteStatusState!!.durationMs,
                volume = remoteStatusState!!.volume,
            )
        } else {
            playback
        }
    }

    // The shared player reads the playhead off this one object, and only where it
    // draws it — see PlaybackPosition — so a tick never recomposes the player.
    val playerPosition = remember { PlaybackPosition() }
    LaunchedEffect(playbackEngine, activeRemoteDeviceState) {
        if (activeRemoteDeviceState == null) {
            playbackEngine.state.collect {
                // The audio thread's own timestamp, not this collector's: it runs on the UI thread and
                // gets to a reading as late as the UI is busy.
                playerPosition.report(it.positionMs, it.positionSampledAtNanos)
                playerPosition.seeks = it.seeks
                playerPosition.advancing = !it.awaitingAudio
            }
        }
    }
    LaunchedEffect(
        activeRemoteDeviceState?.id,
        remoteStatusSeq,
        remoteStatusState?.playing,
        remoteStatusState?.buffering,
        remoteStatusState?.positionMs,
        remoteStatusState?.durationMs,
        remoteStatusState?.rate,
        remoteStatusState?.track?.id,
    ) {
        if (activeRemoteDeviceState != null && remoteStatusState != null) {
            val status = remoteStatusState!!
            val basePos = status.positionMs
            val baseTime = System.currentTimeMillis()
            val isAdvancing = status.playing && !status.buffering
            val rate = status.rate.takeIf { it > 0f } ?: 1f
            val duration = status.durationMs.takeIf { it > 0L } ?: (status.track?.durationMs ?: 0L)
            val prevPos = playerPosition.positionMs
            playerPosition.report(basePos, System.nanoTime())
            if (kotlin.math.abs(basePos - prevPos) > 1_250L) {
                playerPosition.seeks += 1
            }
            playerPosition.advancing = isAdvancing
            if (isAdvancing) {
                while (isActive) {
                    delay(200L)
                    val elapsed = ((System.currentTimeMillis() - baseTime) * rate).toLong()
                    val estimatedPos = if (duration > 0L) {
                        (basePos + elapsed).coerceAtMost(duration)
                    } else {
                        basePos + elapsed
                    }
                    playerPosition.report(estimatedPos, System.nanoTime())
                }
            }
        }
    }

    // Lyrics and motion artwork follow whatever is *playing*, not whatever page happens to be open.
    // This is where Android keeps it — `MainActivity`, keyed on the player's own track — so the
    // lookup starts the moment a track does and the panel is already populated by the time anyone
    // opens the player. Run from the player page instead, nothing was fetched until it was opened,
    // and a track half a minute in then showed a skeleton and arrived mid-song.
    var lyrics by remember { mutableStateOf<DesktopLyrics?>(null) }
    // The provider picked for this track in the player's lyrics drawer, if any.
    var lyricsOnly by remember(effectiveSong?.videoId) { mutableStateOf<String?>(null) }
    var lyricsLoading by remember { mutableStateOf(false) }
    var lyricsError by remember { mutableStateOf<String?>(null) }
    var canvas by remember { mutableStateOf<DesktopCanvasArtwork?>(null) }

    // The length the lyrics are matched on, taken once per track. A better rendition swapped in
    // mid-song reports its own, slightly different length — or none, for a manifest — and keyed
    // on the live duration, every such upgrade threw away the lyrics on screen and fetched them
    // all over again. Only the playing track's own report counts: right after a skip, [playback]
    // still describes the track before.
    var lyricsLengthMs by remember(effectiveSong?.videoId) { mutableStateOf(0L) }
    val playingLengthMs = if (activeRemoteDeviceState != null && remoteStatusState != null) {
        remoteStatusState!!.durationMs
    } else {
        playback.durationMs.takeIf { playback.song?.videoId == effectiveSong?.videoId } ?: 0L
    }
    LaunchedEffect(effectiveSong?.videoId, playingLengthMs > 0L) {
        if (lyricsLengthMs <= 0L && playingLengthMs > 0L) lyricsLengthMs = playingLengthMs
    }

    // Keyed on the duration too: it lands a beat after the track, and a database match needs it,
    // so looking up against a length of zero would settle on the wrong recording.
    LaunchedEffect(
        effectiveSong?.videoId,
        lyricsLengthMs,
        syncedLyrics,
        prioritizeSyllables,
        lyricsOn,
        lyricsOrder,
        lyricsOnly,
    ) {
        val current = effectiveSong
        lyrics = null
        lyricsError = null
        if (current == null) {
            lyricsLoading = false
            return@LaunchedEffect
        }
        if (!syncedLyrics) {
            lyricsError = "Synced lyrics are switched off"
            lyricsLoading = false
            return@LaunchedEffect
        }
        // A length is what a database match is made on, and it lands a beat after the track. Looking
        // up without one would settle on whichever recording shares the name — so this waits, the
        // same way Android's `loadLyrics` turns the call away until a duration exists.
        val length = lyricsLengthMs.takeIf { it > 0L } ?: current.durationMillis()
        if (length <= 0L) {
            lyricsLoading = true
            return@LaunchedEffect
        }
        lyricsLoading = true
        DesktopLyricsClient.lookup(current, length, only = lyricsOnly).fold(
            onSuccess = { lyrics = it },
            onFailure = { lyricsError = it.message ?: "Lyrics unavailable" },
        )
        lyricsLoading = false
    }

    LaunchedEffect(effectiveSong?.videoId, animatedCanvas) {
        val current = effectiveSong
        if (current == null || !animatedCanvas) {
            canvas = null
            return@LaunchedEffect
        }
        // Paint what is already known before waiting on anything: re-opening the player on a track
        // resolved a minute ago should not go dark on its way back to the same clip.
        canvas = DesktopCanvasClient.cached(current)
        canvas = withContext(Dispatchers.IO) { DesktopCanvasClient.lookup(current) }
    }

    LaunchedEffect(
        effectivePlayback.song?.videoId,
        effectivePlayback.isPlaying,
        effectivePlayback.durationMs,
        effectivePlayback.volume,
        effectivePlayback.error,
        shuffle,
        repeatMode,
        playbackSpeed,
    ) {
        mprisController.update(
            playback = effectivePlayback,
            shuffle = shuffle,
            loopStatus = when (repeatMode) {
                DesktopRepeatMode.OFF -> "None"
                DesktopRepeatMode.ALL -> "Playlist"
                DesktopRepeatMode.ONE -> "Track"
            },
            rate = playbackSpeed.toDouble(),
        )
    }
    LaunchedEffect(effectivePlayback.song?.videoId, effectivePlayback.isPlaying, effectivePlayback.durationMs) {
        DesktopScrobbling.onPlaybackStateChanged(effectivePlayback)
        DesktopWindowsMedia.publish(effectivePlayback)
    }
    // Refetched on opening the page rather than cached for the session: the
    // point of it is that something played elsewhere shows up here.
    LaunchedEffect(destination, youtubeSignedIn, sessionRevision) {
        if (destination != DesktopDestination.HISTORY || !youtubeSignedIn) return@LaunchedEffect
        DesktopSearchClient.history().onSuccess { remoteHistory = it }
    }
    LaunchedEffect(effectiveSong?.videoId, overlays.nowPlaying) {
        trackLinks = null
        val current = effectiveSong ?: return@LaunchedEffect
        // Only while the player is up, so playing from the mini player costs
        // nothing, and only when something is actually missing.
        if (!overlays.nowPlaying) return@LaunchedEffect
        if (current.artistId != null && current.albumId != null) return@LaunchedEffect
        trackLinks = DesktopSearchClient.trackLinks(current.videoId).getOrNull()
    }
    // Keyed on the same things, plus the rate: Discord counts the bar down on
    // its own clock, so only a change to what it was told is worth another push.
    val discordEnabledState by DesktopDiscordRpc.enabled.collectAsState()
    val discordTokenState by DesktopDiscordRpc.token.collectAsState()
    LaunchedEffect(
        effectivePlayback.song?.videoId,
        effectivePlayback.isPlaying,
        effectivePlayback.durationMs,
        playbackSpeed,
        discordEnabledState,
        discordTokenState,
    ) {
        DesktopDiscordRpc.onPlaybackStateChanged(effectivePlayback, playbackSpeed)
    }
    // The account's own history on YouTube Music, which is what the home feed is built out of.
    DisposableEffect(playback.song?.videoId) {
        val previous = playbackEngine.state.value.positionMs / 1_000
        onDispose { DesktopPlaybackTracker.onTrackChanged(previous) }
    }
    LaunchedEffect(playback.song?.videoId, playback.isPlaying, playback.isLoading) {
        val songId = playback.song?.videoId ?: return@LaunchedEffect
        if (!playback.isPlaying || playback.isLoading) return@LaunchedEffect
        DesktopPlaybackTracker.onPlaying(songId)
        while (currentCoroutineContext().isActive) {
            delay(HISTORY_SAMPLE_MS)
            val snapshot = playbackEngine.state.value
            if (snapshot.song?.videoId != songId) break
            DesktopPlaybackTracker.onProgress(songId, snapshot.positionMs / 1_000)
        }
    }
    LaunchedEffect(playback.song?.videoId, playback.isPlaying) {
        val songId = playback.song?.videoId ?: return@LaunchedEffect
        if (!playback.isPlaying) return@LaunchedEffect
        var previousPosition = playback.positionMs
        var countedAsPlay = songId in statsCountedSongs
        while (currentCoroutineContext().isActive) {
            delay(STATS_SAMPLE_MS)
            val snapshot = playbackEngine.state.value
            if (!snapshot.isPlaying || snapshot.song?.videoId != songId) break
            val position = snapshot.positionMs
            val delta = (position - previousPosition).takeIf { it in 1L..STATS_MAX_DELTA_MS } ?: 0L
            if (delta > 0L) {
                val threshold = snapshot.durationMs.takeIf { it > 0L }?.let { minOf(it / 2L, SCROBBLE_THRESHOLD_MS) }
                    ?: SCROBBLE_THRESHOLD_MS
                val reachedThreshold = !countedAsPlay && position >= threshold
                DesktopListeningStats.record(snapshot.song, delta, reachedThreshold)
                if (reachedThreshold) {
                    countedAsPlay = true
                    statsCountedSongs = statsCountedSongs + songId
                }
                statsRevision++
            }
            previousPosition = position
        }
    }
    val wrappedStoryOpen = overlays.wrappedDeck != null
    val wrappedYearData = rememberDesktopWrappedYear(
        active = destination == DesktopDestination.LISTEN_NOW || destination == DesktopDestination.LIBRARY || overlays.replay || wrappedStoryOpen,
        statsRevision = statsRevision + artistFactsRev.toLong(),
    )
    LaunchedEffect(replayScope, statsRevision, artistFactsRev) {
        val loadedSummary = withContext(Dispatchers.IO) { DesktopListeningStats.summaryFor(replayScope) }
        val loadedMonths = withContext(Dispatchers.IO) { DesktopListeningStats.availableMonths() }
        val loadedStreak = withContext(Dispatchers.IO) { DesktopListeningStats.currentStreak() }
        replaySummary = loadedSummary
        replayAvailableMonths = loadedMonths
        replayStreak = loadedStreak
    }
    LaunchedEffect(overlays.replay, wrappedStoryOpen, replaySummary.artists) {
        if (overlays.replay || wrappedStoryOpen) {
            val topArtists = replaySummary.artists.take(15).map { it.title }
            if (topArtists.isNotEmpty()) DesktopArtistFacts.noticed(topArtists)
        }
    }
    DisposableEffect(playbackEngine) {
        onDispose { playbackEngine.release() }
    }

    /** Opens an artist's page, from a card, a search row or the player's credit. */
    fun openArtist(browseId: String, name: String) {
        val target = DesktopArtistTarget(browseId, name)
        if (openedArtist == target && artistState is UiState.Success) return
        openedCollection = null
        overlays.replay = false
        overlays.settingsPage = null
        openedArtist = target
        artistState = UiState.Loading
        artistReloads++
    }

    /**
     * The "…" menu for one row, wherever it is drawn.
     *
     * Built once so a row on Downloads or Local Music offers what the player's own "…" offers —
     * Android opens the same `SongActionsSheet` from every one of them.
     */
    fun songActionsFor(song: Song) = DesktopSongActions(
        signedIn = youtubeSignedIn,
        disliked = song.videoId in dislikedIds,
        downloaded = downloads.any { it.videoId == song.videoId },
        downloadInProgress = song.videoId in downloadInProgress,
        sleepTimerMinutes = sleepTimerMinutes,
        sleepAfterTrack = sleepAfterTrack,
        onToggleDislike = ::toggleDislike,
        onAddToPlaylist = { playlistTarget = it },
        onDownload = ::downloadSong,
        onRemoveDownload = ::removeDownload,
        onStartRadio = ::startRadio,
        onPlayNext = ::playNext,
        onAddToQueue = ::addToQueue,
        onOpenAlbum = ::openAlbum,
        onOpenArtist = { id -> openArtist(id, song.artist) },
        onSleepTimer = { minutes ->
            if (minutes == null) DesktopSleepTimer.cancel() else DesktopSleepTimer.start(minutes)
        },
        onSleepAfterTrack = { DesktopSleepTimer.startAfterTrack() },
        onShare = ::shareSong,
    )

    /** The "…" a song row hangs off, built the same way on every page that offers one. */
    @Composable
    fun songMenu(song: Song) = DesktopSongMenuAnchor(
        song = song,
        liked = song.videoId in likedIds,
        actions = songActionsFor(song),
        onToggleLike = { toggleLike(song) },
        onRevertToOriginal = null,
        onUpgradeQuality = null,
    )

    /** Replay counts artists by name, so the page has to be found from the name alone when id is absent. */
    fun openArtistByName(name: String, knownBrowseId: String? = null) {
        if (!knownBrowseId.isNullOrBlank()) {
            openArtist(knownBrowseId, name)
            return
        }
        scope.launch {
            val match = DesktopSearchClient.search(name, SearchFilter.ARTISTS)
                .getOrDefault(emptyList())
                .filterIsInstance<SearchResult.Browse>()
                .map { it.item }
                .firstOrNull { it.browseId.isNotBlank() }
                ?: return@launch
            openArtist(match.browseId, match.title)
        }
    }

    fun openAlbumById(browseId: String, title: String, thumbnailUrl: String?) {
        openCollection(
            browseId = browseId,
            fallback = BrowseItem(
                browseId = browseId,
                title = title,
                subtitle = "",
                thumbnailUrl = thumbnailUrl,
                type = BrowseType.ALBUM,
            ),
        )
    }

    fun saveWrappedTopPlaylist(title: String, songs: List<Song>) {
        if (songs.isEmpty()) return
        val existing = playlists.firstOrNull { it.title == title }
        val updated = if (existing != null) {
            playlists.map { if (it.id == existing.id) it.copy(songs = songs) else it }
        } else {
            playlists + DesktopPlaylist(title = title, songs = songs)
        }
        playlists = updated
        persistence.savePlaylists(updated)
    }

    fun openAnnualWrappedStory(startSlide: DesktopWrappedSlide? = null) {
        scope.launch {
            val targetYear = wrappedYearData?.year ?: java.time.LocalDate.now().year
            val data = wrappedYearData ?: withContext(Dispatchers.IO) { DesktopListeningStats.year(targetYear) }
            val fallbackSummary = if (data.summary.isEmpty) {
                withContext(Dispatchers.IO) { DesktopListeningStats.summaryFor(DesktopReplayScope.AllTime) }
            } else {
                data.summary
            }
            if (fallbackSummary.isEmpty) {
                overlays.replay = true
                return@launch
            }
            val deck = if (!data.summary.isEmpty) {
                DesktopWrappedDeck.fromYearData(data, replayStreak)
            } else {
                DesktopWrappedDeck.fromSummary(fallbackSummary, null, replayStreak, targetYear)
            }
            overlays.wrappedStartSlide = startSlide
            overlays.wrappedDeck = deck
        }
    }

    fun openPeriodWrappedStory(startSlide: DesktopWrappedSlide? = null) {
        if (replaySummary.isEmpty) {
            overlays.replay = true
            return
        }
        val deck = if (replayScope is DesktopReplayScope.Year && wrappedYearData != null && !wrappedYearData.summary.isEmpty) {
            DesktopWrappedDeck.fromYearData(wrappedYearData, replayStreak)
        } else {
            DesktopWrappedDeck.fromSummary(replaySummary, wrappedYearData, replayStreak)
        }
        overlays.wrappedStartSlide = startSlide
        overlays.wrappedDeck = deck
    }

    LaunchedEffect(openedArtist, artistReloads) {
        val target = openedArtist ?: return@LaunchedEffect
        if (artistState !is UiState.Loading) return@LaunchedEffect
        DesktopSearchClient.artistPage(target.browseId).fold(
            onSuccess = { artistState = UiState.Success(it) },
            onFailure = { artistState = UiState.Error(it.message ?: "Could not open ${target.name}") },
        )
    }

    fun toggleSubscription(subscription: SubscriptionState) {
        val target = openedArtist ?: return
        val next = !subscription.subscribed
        // Painted before the network answers and put back if it refuses.
        artistState = (artistState as? UiState.Success)?.let { current ->
            UiState.Success(current.data.copy(subscription = subscription.copy(subscribed = next)))
        } ?: artistState
        scope.launch {
            DesktopSearchClient.setSubscribed(subscription.channelId, next).onFailure { failure ->
                DesktopTrackLog.log("subscription: ${target.name} failed: ${failure.message}")
                artistState = (artistState as? UiState.Success)?.let { current ->
                    UiState.Success(current.data.copy(subscription = subscription))
                } ?: artistState
            }
        }
    }

    /** A search hit or a recent search that is a page: an artist's own, or a collection's. */
    fun openBrowseItem(item: BrowseItem) {
        if (item.type == BrowseType.ARTIST) {
            openArtist(item.browseId, item.title)
        } else {
            openCollection(item.browseId, item)
        }
    }

    fun openShelfItem(item: ShelfItem, shelfTitle: String? = null) {
        val videoId = item.videoId
        val browseId = item.browseId
        when {
            videoId != null -> {
                val source = shelfTitle?.let { DesktopQueueSource(it, PlaybackSourceType.HOME) }
                playSong(item.toSong(), source = source)
            }
            // An artist is a page of its own, not a list of tracks with a photograph on top.
            browseTypeOf(browseId.orEmpty()) == BrowseType.ARTIST ->
                openArtist(browseId!!, item.title)
            browseId != null -> openCollection(
                browseId = browseId,
                fallback = BrowseItem(
                    browseId = browseId,
                    title = item.title,
                    subtitle = item.subtitle,
                    thumbnailUrl = item.thumbnailUrl,
                    type = BrowseType.OTHER,
                ),
            )
        }
    }

    fun openMenu(song: Song) = pageMenu(song)

    /** What the phone records for a search hit: the thing picked, not the words typed to find it. */
    fun recordSongSearch(song: Song) = DesktopSearchHistory.record(
        SearchHistoryEntity(
            id = song.videoId,
            title = song.title,
            subtitle = song.artist,
            artworkUrl = song.thumbnailUrl,
            entityType = EntityType.TRACK,
        ),
    )

    fun recordBrowseSearch(item: BrowseItem) = DesktopSearchHistory.record(
        SearchHistoryEntity(
            id = item.browseId,
            title = item.title,
            subtitle = item.subtitle,
            artworkUrl = item.thumbnailUrl,
            entityType = when (item.type) {
                BrowseType.ALBUM -> EntityType.ALBUM
                BrowseType.ARTIST -> EntityType.ARTIST
                BrowseType.PLAYLIST -> EntityType.PLAYLIST
                else -> EntityType.TRACK
            },
        ),
    )

    /** Typing, from the page's field or the sidebar's: the typeahead follows, and an empty field goes back to recents. */
    fun editQuery(text: String) {
        query = text
        searchTyping = true
        if (text.isBlank()) {
            searchCommitted = false
            searchRows = emptyList()
            searchError = null
            addonSearchJob?.cancel()
            addonResults = null
        }
    }

    /** Asks every enabled addon and verified lossless catalogue at once. */
    fun searchAddonSources() {
        val q = query.trim()
        if (q.isEmpty()) return
        overlays.settingsPage = null
        if (destination != DesktopDestination.SEARCH) destination = DesktopDestination.SEARCH
        searchTyping = false
        searchSuggestions = emptyList()
        searchScrollReset++
        addonSearchJob?.cancel()
        if (!DesktopMusicSources.hasAddonSearch()) {
            addonResults = UiState.Error(
                DesktopStrings["search_addons_none", "No addons are enabled. Add one in Settings → Sources."],
            )
            return
        }
        DesktopAddonSearchHistory.record(q)
        addonResults = UiState.Loading
        addonSearchJob = scope.launch {
            addonResults = runCatching { DesktopMusicSources.searchAddons(q) }
                .fold({ UiState.Success(it) }, { UiState.Error(it.message ?: "Search failed") })
        }
    }

    fun search() {
        if (searchAddons) return searchAddonSources()
        if (query.isBlank() || searchLoading) return
        overlays.settingsPage = null
        destination = DesktopDestination.SEARCH
        searchTyping = false
        searchSuggestions = emptyList()
        // Submitting is picking the first track the typeahead offered, as on the phone — or, with
        // none, the first the results bring back.
        val typedHit = searchTypeahead.firstNotNullOfOrNull { row ->
            when (row) {
                is SearchResult.TopTrack -> row.song
                is SearchResult.Track -> row.song
                else -> null
            }
        }
        typedHit?.let(::recordSongSearch)
        searchCommitted = true
        searchScrollReset++
        searchLoading = true
        searchError = null
        scope.launch {
            try {
                DesktopMusicSources.search(query, searchFilter).fold(
                    onSuccess = { rows ->
                        searchRows = rows
                        if (typedHit == null) {
                            rows.firstNotNullOfOrNull { row ->
                                when (row) {
                                    is SearchResult.TopTrack -> row.song
                                    is SearchResult.Track -> row.song
                                    else -> null
                                }
                            }?.let(::recordSongSearch)
                        }
                    },
                    onFailure = { searchError = it.message ?: "Search failed" },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                searchError = failure.message ?: "Search failed"
            } finally {
                // OBS and other desktop capture tools can briefly interrupt focus/coroutines.
                searchLoading = false
            }
        }
    }

    /** The typeahead, one request behind the keystrokes rather than one per. */
    LaunchedEffect(query, searchTyping) {
        if (!searchTyping || query.isBlank()) {
            searchSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(SUGGESTION_DEBOUNCE_MS)
        DesktopSearchClient.searchSuggestionsPayload(query)
            .onSuccess { payload ->
                if (searchTyping) {
                    searchSuggestions = payload.queries
                    if (payload.entities.isNotEmpty()) {
                        searchTypeahead = payload.entities.take(TYPEAHEAD_MEDIA_LIMIT)
                    }
                }
            }
            .onFailure { searchSuggestions = emptyList() }
    }

    // Its own pass, on its own delay: a search costs far more than a completion, so it waits for a
    // longer pause in the typing rather than riding the same one.
    LaunchedEffect(query, searchTyping) {
        if (!searchTyping || query.isBlank()) {
            searchTypeahead = emptyList()
            return@LaunchedEffect
        }
        delay(TYPEAHEAD_MEDIA_DEBOUNCE_MS)
        if (searchTypeahead.isNotEmpty()) return@LaunchedEffect
        DesktopSearchClient.searchTypeahead(query)
            .onSuccess { if (searchTyping && searchTypeahead.isEmpty()) searchTypeahead = it.take(TYPEAHEAD_MEDIA_LIMIT) }
            .onFailure { if (searchTypeahead.isEmpty()) searchTypeahead = emptyList() }
    }

    fun runSearch(term: String) {
        query = term
        searchTyping = false
        searchSuggestions = emptyList()
        searchTypeahead = emptyList()
        search()
    }

    fun selectDestination(next: DesktopDestination) {
        if (next == DesktopDestination.LIBRARY && libraryStale) {
            libraryStale = false
            reloadLibrary()
        }
        openedArtist = null
        openedCollection = null
        overlays.replay = false
        overlays.settingsPage = null
        selectedMoodGenre = null
        libraryShowAll = null
        if (next == DesktopDestination.SEARCH) searchFocusRequested = true
        destination = next
    }

    // Settings' search and scroll outlive a visit to one of its pages, and start over each time
    // Settings itself is opened.
    var settingsSession by remember { mutableStateOf(0) }
    var settingsQuery by remember(settingsSession) { mutableStateOf("") }
    val settingsListState = remember(settingsSession) { LazyListState() }

    /** Settings in place of the page — from the sidebar, the account switcher or the tray. */
    fun openSettings() {
        overlays.nowPlaying = false
        if (overlays.settingsPage == null) settingsSession++
        overlays.settingsPage = DesktopSettingsPage.MAIN
    }

    /** The Library's folder rows: the two folders this computer has, plus Spotify when signed in. */
    val libraryLinks = remember(spotifyCanvasCookie.isNotBlank()) {
        listOfNotNull(
            LibraryLink(
                item = ShelfItem(
                    title = DesktopStrings["downloads", "Downloads"],
                    subtitle = DesktopStrings["downloaded_songs", "Downloaded songs"],
                    thumbnailUrl = null,
                    videoId = null,
                    browseId = LOCAL_DOWNLOADS_ID,
                ),
                icon = Icons.Rounded.Download,
            ),
            LibraryLink(
                item = ShelfItem(
                    title = DesktopStrings["local_music", "Local Music"],
                    subtitle = DesktopStrings["d_audio_files_on_this_computer", "Audio files on this computer"],
                    thumbnailUrl = null,
                    videoId = null,
                    browseId = LOCAL_MUSIC_ID,
                ),
                icon = Icons.Rounded.Folder,
            ),
            LibraryLink(
                item = ShelfItem(
                    title = SPOTIFY_SHELF,
                    subtitle = DesktopStrings["spotify_library_subtitle", "Your playlists and Liked Songs"],
                    thumbnailUrl = null,
                    videoId = null,
                    browseId = SPOTIFY_LIBRARY_ID,
                ),
                icon = Icons.Rounded.Cloud,
                logo = SharedRes.drawable.spotify_logo,
            ).takeIf { spotifyCanvasCookie.isNotBlank() },
        )
    }

    /** The Spotify account's playlists, as a Library grid; Liked Songs first, as on the phone. */
    fun openSpotifyLibrary() {
        libraryShowAll = HomeShelf(SPOTIFY_SHELF, emptyList())
        spotifyLibraryStatus = "Loading your Spotify playlists…"
        scope.launch {
            runCatching { SpotifyLibrary.playlists() }
                .onSuccess { found ->
                    spotifyLibraryStatus = null
                    if (libraryShowAll?.title == SPOTIFY_SHELF) {
                        libraryShowAll = HomeShelf(SPOTIFY_SHELF, spotifyShelfItems(found))
                    }
                }
                .onFailure {
                    DesktopTrackLog.log("spotify: playlists failed: ${it.message}")
                    spotifyLibraryStatus = "Could not load your Spotify playlists: ${it.message}"
                }
        }
    }

    val ownsSpotifyPage = spotifyPlaylists.isNotEmpty() &&
        openedCollection?.browseId?.let(SpotifyAccount::ownsPage) == true
    val ownsSpotifyPlaylist = ownsSpotifyPage &&
        openedCollection?.browseId != SPOTIFY_PAGE_PREFIX + SpotifyLibrary.LIKED_ID

    /**
     * The Library's "On device" shelf: the playlists kept on this computer rather than on the
     * account — the desktop's counterpart of the phone's downloaded releases, and like them
     * reachable from nowhere else.
     */
    val libraryDeviceItems = remember(playlists) {
        playlists.map { playlist ->
            ShelfItem(
                title = playlist.title,
                subtitle = "Playlist • ${playlist.songs.size} songs",
                thumbnailUrl = playlist.songs.firstOrNull()?.thumbnailUrl,
                videoId = null,
                browseId = LOCAL_PLAYLIST_PREFIX + playlist.id,
            )
        }
    }

    /** A Library card: a folder is a page of this app's, a local playlist is opened from here. */
    fun openLibraryItem(item: ShelfItem) {
        val browseId = item.browseId.orEmpty()
        when {
            browseId == LOCAL_DOWNLOADS_ID -> selectDestination(DesktopDestination.DOWNLOADS)
            browseId == LOCAL_MUSIC_ID -> selectDestination(DesktopDestination.LOCAL_MUSIC)
            browseId == SPOTIFY_LIBRARY_ID -> openSpotifyLibrary()
            browseId.startsWith(SPOTIFY_PAGE_PREFIX) -> openCollection(
                browseId = browseId,
                fallback = BrowseItem(
                    browseId = browseId,
                    title = item.title,
                    subtitle = item.subtitle,
                    thumbnailUrl = item.thumbnailUrl,
                    type = BrowseType.PLAYLIST,
                ),
            )
            browseId.startsWith(LOCAL_PLAYLIST_PREFIX) ->
                playlists.firstOrNull { it.id == browseId.removePrefix(LOCAL_PLAYLIST_PREFIX) }?.let(::openPlaylist)
            else -> openShelfItem(item)
        }
    }

    /**
     * Adds shelves to the page as they arrive, skipping any heading already on it and any shelf
     * that repeats one's releases — the phone's `publishHomeShelves`. Recently Played is
     * [prepend]ed and replaces any stale copy the core feed carried.
     */
    fun publishHomeShelves(shelves: List<HomeShelf>, prepend: Boolean = false) {
        val existing = (homeState as? UiState.Success)?.data.orEmpty()
        if (prepend) {
            val replacing = shelves.map { it.title.lowercase() }.toSet()
            homeSeenTitles.addAll(replacing)
            homeState = UiState.Success(shelves + existing.filterNot { it.title.lowercase() in replacing })
            return
        }
        val added = shelves.withoutRepeatsOf(existing)
            .filter { it.items.isNotEmpty() && homeSeenTitles.add(it.title.lowercase()) }
        if (added.isNotEmpty()) homeState = UiState.Success(existing + added)
    }

    /**
     * The phone's Home: the core feed, the account's own Recently Played at its head, and the
     * supplementary browse feeds, all asked for at once and laid down as each lands. Signed out
     * there is no Recently Played to ask for, which is also how the phone has it.
     */
    fun loadHome() {
        if (!youtubeSourceEnabled) {
            homeState = UiState.Error("YouTube Music is disabled")
            return
        }
        val generation = ++homeGeneration
        val signedIn = DesktopYouTubeAuth.isSignedIn
        homeIdentity = "$signedIn/${DesktopAccounts.activeAccountId()}"
        homeState = UiState.Loading
        homeContinuation = null
        homeSeenTitles.clear()
        homeLoadingMore = false
        homeRecentsLoading = signedIn
        scope.launch {
            launch {
                DesktopSearchClient.home().fold(
                    onSuccess = { feed ->
                        if (generation != homeGeneration) return@fold
                        homeContinuation = feed.continuation
                        publishHomeShelves(feed.shelves)
                    },
                    onFailure = {
                        if (generation == homeGeneration && homeState !is UiState.Success) {
                            homeState = UiState.Error(it.message ?: "Could not load Home")
                        }
                    },
                )
            }
            if (signedIn) {
                launch {
                    YtMusicRepository.homeRecentlyPlayed()
                        .onSuccess { shelf ->
                            if (generation != homeGeneration) return@onSuccess
                            homeRecentsLoading = false
                            shelf?.let { publishHomeShelves(listOf(it), prepend = true) }
                        }
                        .onFailure { if (generation == homeGeneration) homeRecentsLoading = false }
                }
            }
            DesktopSearchClient.HOME_SUPPLEMENT_BROWSE_IDS.forEach { browseId ->
                launch {
                    DesktopSearchClient.homeSupplement(browseId).onSuccess { shelves ->
                        if (generation == homeGeneration) publishHomeShelves(shelves)
                    }
                }
            }
        }
    }

    /** The next page of the core feed, as the list nears its end; a no-op once it has run dry. */
    fun loadMoreHome() {
        val token = homeContinuation ?: return
        if (homeLoadingMore || homeState !is UiState.Success) return
        val generation = homeGeneration
        homeLoadingMore = true
        scope.launch {
            DesktopSearchClient.moreHome(token).fold(
                onSuccess = { feed ->
                    if (generation != homeGeneration) return@fold
                    val before = homeSeenTitles.size
                    publishHomeShelves(feed.shelves)
                    // A page with nothing new is the feed looping back on itself, not running dry.
                    homeContinuation = feed.continuation.takeIf { homeSeenTitles.size > before }
                },
                onFailure = { homeContinuation = null },
            )
            homeLoadingMore = false
        }
    }

    // The tray icon speaks StatusNotifierItem rather than going through AWT, which only implements
    // the XEmbed tray a Wayland session does not have.
    val tray = remember {
        DesktopStatusNotifierController(
            // Clicking the icon is how the window comes back once it has been closed to the tray,
            // so it has to raise the window before it does anything inside it.
            onActivate = {
                DesktopWindowVisibility.show()
                overlays.nowPlaying = true
            },
            onPlayPause = { if (effectiveSong != null) togglePlayPauseFromUser() },
        )
    }
    DisposableEffect(tray, trayIconEnabled) {
        if (trayIconEnabled) tray.start()
        onDispose { tray.stop() }
    }
    DisposableEffect(playbackEngine, tray) {
        DesktopWindowVisibility.onShutdown = {
            runCatching {
                if (playbackEngine.state.value.isPlaying) {
                    playbackEngine.pause()
                }
                playbackEngine.shutdown()
            }
            runCatching { com.music.raaga.playback.karaoke.KaraokeStems.shutdown() }
            runCatching { DesktopPoTokenProcessClient.closeBlocking() }
            runCatching { DesktopConnect.manager.stop() }
            runCatching { LocalJamDiscovery.stopAll() }
            runCatching { DesktopWindowsMedia.stop() }
            runCatching { tray.stop() }
            runCatching { DesktopDiscordRpc.disconnect() }
        }
        onDispose {
            DesktopWindowVisibility.onShutdown = null
        }
    }
    // Deliberately not a key on the effect above.
    DisposableEffect(trayIconEnabled, closeToTray) {
        // The listener's choice, with the tray as its precondition: hiding with no tray to come
        // back from leaves an audible process and no window.
        DesktopWindowVisibility.keepRunningWhenClosed = trayIconEnabled && closeToTray
        onDispose { DesktopWindowVisibility.keepRunningWhenClosed = false }
    }
    LaunchedEffect(tray, trayIconEnabled) {
        if (!trayIconEnabled) return@LaunchedEffect
        // The logo travels to the tray as pixels: a themed icon name would be whatever the user's
        // theme draws for a generic music player.
        runCatching { Res.readBytes("drawable/logo.png") }.onSuccess(tray::setIcon)
    }
    val discordRpcEnabled by DesktopDiscordRpc.enabled.collectAsState()
    LaunchedEffect(discordRpcEnabled) {
        if (discordRpcEnabled) DesktopDiscordRpc.refreshLocalClient()
    }
    LaunchedEffect(tray) {
        DesktopTrayMenu.bind(
            onPlayPause = { if (effectiveSong != null) togglePlayPauseFromUser() },
            onNext = ::playNext,
            onPrevious = ::playPrevious,
            onOpenPlayer = {
                DesktopWindowVisibility.show()
                overlays.nowPlaying = true
            },
            onOpenSettings = {
                DesktopWindowVisibility.show()
                openSettings()
            },
            onQuit = {
                DesktopWindowVisibility.performShutdown()
                exitProcess(0)
            },
        )
    }
    LaunchedEffect(effectiveSong, effectivePlayback.isPlaying) {
        val title = effectiveSong?.let { "${it.title} — ${it.artist}" }
        tray.update(title = title, isPlaying = effectivePlayback.isPlaying)
        DesktopTrayMenu.publish(title = title, playing = effectivePlayback.isPlaying)
    }

    LaunchedEffect(Unit) {
        DesktopHorizontalScroll.install()
        localSongs = withContext(Dispatchers.IO) { DesktopLocalMusic.scan() }
        // A download record is a claim about a folder this app does not own, so it can outlive the
        // file it names. Checked once at startup rather than trusted: a stale entry showed the
        // track as downloaded, refused to fetch it again, and then would not play.
        val onDisk = withContext(Dispatchers.IO) { DesktopDownloadManager.verified(downloads) }
        if (onDisk.size != downloads.size) {
            DesktopTrackLog.log(
                "downloads: ${downloads.size - onDisk.size} recorded file(s) are gone; forgetting them",
            )
            downloads = onDisk
            persistence.saveDownloads(onDisk)
        }
        snapshotFlow { accountsReady }.first { it }
        loadHome()
    }

    // The feed is the account's: signing in, out or across to another channel is a different Home,
    // and Recently Played only exists with an account behind it.
    LaunchedEffect(youtubeSignedIn, activeAccountId) {
        val identity = "${DesktopYouTubeAuth.isSignedIn}/${DesktopAccounts.activeAccountId()}"
        if (homeIdentity != null && identity != homeIdentity) loadHome()
    }

    // The mark on a downloaded row, for the shared pages.
    LaunchedEffect(downloads) {
        DesktopAppUiHost.downloaded.value = downloads.mapTo(HashSet(), Song::videoId)
    }

    // What reached disk goes into the library's own record, which is what the Downloads page and
    // every row's tick read from.
    LaunchedEffect(Unit) {
        DesktopDownloadQueue.finished.collect { saved ->
            downloads = (listOf(saved) + downloads.filterNot { it.videoId == saved.videoId }).take(200)
            persistence.saveDownloads(downloads)
        }
    }

    // Re-scanned when the filter or the folder changes, never on first composition.
    LaunchedEffect(localMusicRevision) {
        if (localMusicRevision == 0) return@LaunchedEffect
        localSongs = withContext(Dispatchers.IO) { DesktopLocalMusic.scan() }
        DesktopLocalMusicWatcher.restart()
    }

    // A track dropped into the folder appears without a relaunch.
    LaunchedEffect(Unit) {
        DesktopLocalMusicWatcher.restart()
        DesktopLocalMusicWatcher.changes.collect {
            localSongs = withContext(Dispatchers.IO) { DesktopLocalMusic.scan() }
        }
    }

    suspend fun loadExplore() {
        if (!youtubeSourceEnabled) {
            exploreState = UiState.Error("YouTube Music is disabled")
            return
        }
        exploreState = UiState.Loading
        DesktopSearchClient.moodAndGenres().fold(
            onSuccess = { sections ->
                exploreState = if (sections.isEmpty()) {
                    UiState.Error("Nothing to explore right now")
                } else {
                    UiState.Success(sections)
                }
            },
            onFailure = { exploreState = UiState.Error(it.message ?: "Could not load Explore") },
        )
    }

    LaunchedEffect(destination, exploreReloads) {
        if (destination == DesktopDestination.EXPLORE &&
            (exploreState is UiState.Loading || exploreReloads > 0)
        ) {
            loadExplore()
        }
    }

    // Category buttons carry no artwork of their own, so a few are resolved at a time from the
    // shelves they open.
    LaunchedEffect(exploreState) {
        val sections = (exploreState as? UiState.Success)?.data ?: return@LaunchedEffect
        if (sections.all { section -> section.items.all { it.thumbnailUrl != null } }) return@LaunchedEffect
        val limiter = Semaphore(4)
        coroutineScope {
            sections.flatMap(MoodGenreSection::items)
                .filter { it.thumbnailUrl == null }
                .forEach { item ->
                    launch {
                        val artwork = limiter.withPermit {
                            DesktopSearchClient.moodGenreArtwork(item.browseId, item.params).getOrNull()
                        } ?: return@launch
                        val current = (exploreState as? UiState.Success)?.data ?: return@launch
                        exploreState = UiState.Success(
                            current.map { section ->
                                section.copy(
                                    items = section.items.map { entry ->
                                        if (entry.browseId == item.browseId && entry.params == item.params) {
                                            entry.copy(thumbnailUrl = artwork)
                                        } else {
                                            entry
                                        }
                                    },
                                )
                            },
                        )
                    }
                }
        }
    }

    /** The next page of the open collection, appended in place. */
    fun loadMoreCollectionSongs() {
        val collection = openedCollection ?: return
        val token = collection.continuation ?: return
        if (collectionLoadingMore) return
        collectionLoadingMore = true
        scope.launch {
            DesktopSearchClient.moreCollectionSongs(token, collection.songs.firstOrNull()?.artist)
                .onSuccess { (songs, next) ->
                    val current = openedCollection
                    if (current != null && current.browseId == collection.browseId) {
                        openedCollection = current.copy(
                            songs = (current.songs + songs).distinctBy(Song::videoId),
                            continuation = next,
                        )
                    }
                }
                .onFailure {
                    DesktopTrackLog.log("collection: no more rows for ${collection.browseId}: ${it.message}")
                    val current = openedCollection
                    if (current != null && current.browseId == collection.browseId) {
                        // Dropped rather than retried on scroll for ever: the trailing row is what
                        // asks, and leaving the token in place would have it ask again on every
                        // frame.
                        openedCollection = current.copy(continuation = null)
                    }
                }
            collectionLoadingMore = false
        }
    }

    fun renameOpenPlaylist(title: String) {
        val collection = openedCollection ?: return
        playlistBusy = true
        playlistError = null
        scope.launch {
            val spotifyId = collection.browseId.takeIf { it.startsWith(SPOTIFY_PAGE_PREFIX) }?.removePrefix(SPOTIFY_PAGE_PREFIX)
            (spotifyId?.let { runCatching { SpotifyAccount.rename(it, title) } }
                ?: DesktopSearchClient.renamePlaylist(collection.playlistId, title))
                .onSuccess {
                    openedCollection = openedCollection
                        ?.takeIf { it.browseId == collection.browseId }
                        ?.copy(title = title)
                        ?: openedCollection
                    editPlaylistShelf { items ->
                        items.map { if (it.browseId == collection.browseId) it.copy(title = title) else it }
                    }
                    closePlaylistDialogs()
                    if (spotifyId == null) libraryStale = true
                }
                .onFailure {
                    playlistBusy = false
                    playlistError = it.message ?: "Could not rename the playlist"
                }
        }
    }

    fun deleteOpenPlaylist() {
        val collection = openedCollection ?: return
        playlistBusy = true
        playlistError = null
        scope.launch {
            val spotifyId = collection.browseId.takeIf { it.startsWith(SPOTIFY_PAGE_PREFIX) }?.removePrefix(SPOTIFY_PAGE_PREFIX)
            (spotifyId?.let { runCatching { SpotifyAccount.delete(it) } }
                ?: DesktopSearchClient.deletePlaylist(collection.playlistId))
                .onSuccess {
                    closePlaylistDialogs()
                    if (openedCollection?.browseId == collection.browseId) openedCollection = null
                    editPlaylistShelf { items -> items.filterNot { it.browseId == collection.browseId } }
                    if (spotifyId == null) libraryStale = true
                }
                .onFailure {
                    playlistBusy = false
                    playlistError = it.message ?: "Could not delete the playlist"
                }
        }
    }

    /** Takes one row back out of the playlist it is being read in. */
    fun removeFromOpenPlaylist(song: Song) {
        val collection = openedCollection ?: return
        val setVideoId = song.setVideoId ?: return
        scope.launch {
            val spotifyId = collection.browseId.takeIf { it.startsWith(SPOTIFY_PAGE_PREFIX) }?.removePrefix(SPOTIFY_PAGE_PREFIX)
            (spotifyId?.let { runCatching { SpotifyAccount.remove(it, listOf(setVideoId)) } }
                ?: DesktopSearchClient.removeFromPlaylist(
                    collection.playlistId,
                    listOf(setVideoId to song.videoId),
                )).onSuccess {
                val current = openedCollection
                if (current != null && current.browseId == collection.browseId) {
                    openedCollection = current.copy(
                        songs = current.songs.filterNot { it.setVideoId == setVideoId },
                    )
                }
            }.onFailure {
                DesktopTrackLog.log("playlist: could not remove ${song.videoId}: ${it.message}")
            }
        }
    }

    /**
     * The account's library, re-read whenever the session behind it changes — signing in, switching
     * channel, signing out.
     */
    LaunchedEffect(activeAccountId, activeProfileId, sessionRevision) {
        youtubeSignedIn = DesktopYouTubeAuth.isSignedIn
        if (!DesktopYouTubeAuth.isSignedIn) {
            libraryState = UiState.Success(LibraryPage(emptyList(), emptyList(), emptyList()))
            return@LaunchedEffect
        }
        libraryState = UiState.Loading
        DesktopSearchClient.library().fold(
            onSuccess = { page ->
                // The continuation is a job to run, not page state — it is consumed below.
                libraryState = UiState.Success(page.copy(likedContinuation = null))
                DesktopTrackLog.log(
                    "library: ${page.likedSongs.size} liked, ${page.librarySongs.size} added, " +
                        "shelves ${page.shelves.joinToString { "${it.title}=${it.items.size}" }}",
                )
                val fromAccount = page.likedSongs.mapTo(HashSet(), Song::videoId)
                if (!likedIds.containsAll(fromAccount)) {
                    likedIds = likedIds + fromAccount
                    // Off the drawing thread: an account with a long Liked Music writes a few tens
                    // of kilobytes through the preference store, and that is a disk flush.
                    withContext(Dispatchers.IO) { persistence.saveLikedIds(likedIds) }
                }
                // Liked Music is published to the tab a page budget deep; the rest is followed here
                // for its ids alone, so a liked track past the budget still reads as liked.
                // Tied to the account it was fetched for: the liked set is one shared map, and a
                // sync still running after a switch would seed it with a stranger's likes.
                val syncingFor = activeAccountId
                page.likedContinuation?.let { token ->
                    likedSyncJob?.cancel()
                    likedSyncJob = scope.launch {
                        val extra = HashSet<String>()
                        DesktopSearchClient.syncLikedIds(token, onIds = { ids -> extra += ids })
                        if (syncingFor != DesktopAccounts.activeAccountId()) return@launch
                        if (!likedIds.containsAll(extra)) {
                            likedIds = likedIds + extra
                            withContext(Dispatchers.IO) { persistence.saveLikedIds(likedIds) }
                            DesktopTrackLog.log("library: liked sync added ${extra.size} ids past the first pages")
                        }
                    }
                }
            },
            onFailure = { libraryState = UiState.Error(it.message ?: "Could not load your library") },
        )
        // A session refused mid-flight is dropped by the request itself, so the answer to "are we
        // signed in" is only settled once the call is over.
        youtubeSignedIn = DesktopYouTubeAuth.isSignedIn
    }

    fun here() = DesktopNavEntry(
        destination = destination,
        artist = openedArtist,
        collection = openedCollection,
        mood = selectedMoodGenre,
        showAll = libraryShowAll,
        replay = overlays.replay,
        settings = overlays.settingsPage,
    )

    // Every move between places is a visit, however it was made — the sidebar, a card, a search
    // hit, the player's credits. The place left is what back returns to.
    LaunchedEffect(Unit) {
        var last: DesktopNavEntry? = null
        snapshotFlow { here() }.collect { now ->
            val before = last
            if (before != null && before.key != now.key) {
                if (navRestoring[0]) {
                    navRestoring[0] = false
                } else {
                    navHistory.add(before)
                    if (navHistory.size > NAV_HISTORY_LIMIT) navHistory.removeAt(0)
                }
            }
            // The newest copy of the same place, so an album that has paged in more tracks comes
            // back with them.
            last = now
        }
    }

    /** Back to the place before this one — the top bar's arrow, the mouse's back button, Alt+Left. */
    fun goBack() {
        val entry = navHistory.removeLastOrNull() ?: return
        if (entry.key == here().key) return
        navRestoring[0] = true
        destination = entry.destination
        overlays.replay = entry.replay
        overlays.settingsPage = entry.settings
        collectionError = null
        openedCollection = entry.collection
        libraryShowAll = entry.showAll
        if (entry.mood != selectedMoodGenre) {
            selectedMoodGenre = entry.mood
            moodGenreShelves = UiState.Loading
        }
        if (entry.artist != openedArtist) {
            openedArtist = entry.artist
            if (entry.artist != null) {
                artistState = UiState.Loading
                artistReloads++
            }
        }
    }

    fun openMoodGenre(item: MoodGenre) {
        selectedMoodGenre = item
        moodGenreShelves = UiState.Loading
    }

    LaunchedEffect(selectedMoodGenre, moodGenreReloads) {
        val item = selectedMoodGenre ?: return@LaunchedEffect
        if (moodGenreShelves !is UiState.Loading) return@LaunchedEffect
        DesktopSearchClient.moodGenreShelves(item.browseId, item.params).fold(
            onSuccess = { shelves ->
                moodGenreShelves = if (shelves.isEmpty()) {
                    UiState.Error("Nothing to explore here yet")
                } else {
                    UiState.Success(shelves)
                }
            },
            onFailure = { moodGenreShelves = UiState.Error(it.message ?: "Could not load this category") },
        )
    }

    // AI songs radio/AutoPlay queued before their lookup landed leave the queue once flagged
    // (YtMusicRepository.radio filters what it can up front). The listener's own picks stay.
    val aiFlagged by AiSongs.flagged.collectAsState()
    val hideAi by AiSongs.hide.collectAsState()
    LaunchedEffect(liveQueue.songs, liveQueue.index) {
        AiSongs.request(liveQueue.songs.drop(liveQueue.index + 1).filter { it.fromAutoplay }.map { it.videoId })
    }
    LaunchedEffect(aiFlagged, hideAi, liveQueue.songs) {
        if (!hideAi || aiFlagged.isEmpty() || DesktopListenTogether.state.value.controlsLocked) return@LaunchedEffect
        val q = liveQueue
        val kept = q.songs.filterIndexed { i, song -> i <= q.index || !(song.fromAutoplay && song.videoId in aiFlagged) }
        if (kept.size != q.songs.size) {
            liveQueue = q.copy(songs = kept)
            saveQueue()
        }
    }

    // The menu the shared player's "…" opens.
    var playerMenuOpen by remember(effectiveSong?.videoId) { mutableStateOf(false) }
    var lyricsOffsetOpen by remember(effectiveSong?.videoId) { mutableStateOf(false) }

    /** The song menu's verbs for [song], as the player sheet offers them. */
    fun playerSongActions(song: Song) = DesktopSongActions(
        signedIn = youtubeSignedIn,
        disliked = song.videoId in dislikedIds,
        downloaded = downloads.any { it.videoId == song.videoId },
        downloadInProgress = song.videoId in downloadInProgress,
        sleepTimerMinutes = sleepTimerMinutes,
        sleepAfterTrack = sleepAfterTrack,
        onToggleDislike = ::toggleDislike,
        onAddToPlaylist = { playlistTarget = it },
        onDownload = ::downloadSong,
        onRemoveDownload = ::removeDownload,
        onStartRadio = ::startRadio,
        onPlayNext = ::playNext,
        onAddToQueue = ::addToQueue,
        // Both leave the player, the way opening a page from Android's sheet collapses it.
        onOpenAlbum = { id ->
            overlays.nowPlaying = false
            openAlbum(id)
        },
        onOpenArtist = { id ->
            overlays.nowPlaying = false
            openArtist(id, song.artist)
        },
        onSleepTimer = { minutes ->
            if (minutes == null) DesktopSleepTimer.cancel() else DesktopSleepTimer.start(minutes)
        },
        onSleepAfterTrack = { DesktopSleepTimer.startAfterTrack() },
        onShare = ::shareSong,
    )

    // What the shared player reads as settings, kept in step with the window's own.
    SideEffect {
        DesktopPlayerSettings.animatedCanvas.value = animatedCanvas
        DesktopPlayerSettings.fullBleedArtwork.value = fullBleedArtwork
        DesktopPlayerSettings.legacyMeshGradient.value = legacyMeshGradient
        DesktopPlayerSettings.lyricsBlur.value = lyricsBlur
        DesktopPlayerSettings.syncedLyrics.value = syncedLyrics
        DesktopPlayerSettings.showNerdStats.value = showNerdStats
        DesktopPlayerSettings.smartFadeEnabled.value = automix
        DesktopPlayerSettings.smartAnalysis.value = playback.smartAnalysis
        DesktopPlayerSettings.smartMixInProgress.value = playback.mixing
        DesktopPlayerSettings.crossfadeSeconds = crossfadeSeconds
        DesktopPlayerSettings.smartTransitionWindow.value = playback.transitionWindow
        DesktopPlayerSettings.lyricsSourceOrder.value =
            DesktopLyricsClient.enabledSources(lyricsOrder, lyricsOn).mapNotNull(::lyricsSourceNamed)
        DesktopPlayerHost.volumeLevel.value = if (activeRemoteDeviceState != null && remoteStatusState != null) {
            remoteStatusState!!.volume
        } else {
            volume
        }
        DesktopPlayerHost.onVolumeChange = {
            volume = it
            persistence.saveString("volume", it.toString())
            val remote = DesktopConnect.manager.activeRemoteDevice.value
            if (remote != null) {
                DesktopConnect.manager.sendVolume(it)
            }
        }
    }
    LaunchedEffect(activeRemoteDeviceState, remoteStatusState?.volume) {
        if (activeRemoteDeviceState != null && remoteStatusState != null) {
            DesktopPlayerHost.volumeLevel.value = remoteStatusState!!.volume
        }
    }

    // The engine's measured stream, as the player's quality badge and stats line read it.
    LaunchedEffect(playback.streamFormat, playback.streamSourceId) {
        NerdStats.current.value = playback.streamFormat?.let { format ->
            val codec = format.codec?.substringAfterLast('/')?.substringBefore(';')?.trim()?.lowercase()
            NerdStats.Snapshot(
                mimeType = codec?.let { "audio/$it" },
                bitrateKbps = format.kbps,
                sampleRateHz = format.sampleRateHz,
                channels = format.channels,
                bitDepth = format.bitDepth,
                sourceName = playback.streamSourceId,
            )
        }
    }
    LaunchedEffect(playback.searchingBetter, effectiveSong?.videoId) {
        NerdStats.racingLossless.value = effectiveSong?.videoId
            ?.takeIf { playback.searchingBetter }
            ?.let(::setOf)
            .orEmpty()
    }
    LaunchedEffect(playback.streamFormat, playback.isPlaying) {
        DesktopPlayerHost.pipeline.value = playbackEngine.pipeline()
    }
    DesktopPlayerHost.pipelineDialog = { onDismiss ->
        DesktopAudioPipelineDialog(
            format = playback.streamFormat,
            sourceName = playback.streamSourceId?.let { id ->
                sourceConfigs.firstOrNull { it.id == id }?.displayName
            },
            pipeline = playbackEngine.pipeline(),
            onDismiss = onDismiss,
        )
    }

    // What the player and the lyrics column beside the page both read, worked out once for the two.
    val sharedLyrics = lyrics?.lines
    val sharedLyricsSource = remember(lyrics) { lyrics?.source?.let(::lyricsSourceNamed) }
    val sharedLyricsUnavailable = !lyricsLoading && sharedLyrics.isNullOrEmpty()
    val providerStates = remember(lyricsOrder, lyricsOn, sharedLyricsSource, lyricsLoading) {
        DesktopLyricsClient.enabledSources(lyricsOrder, lyricsOn)
            .mapNotNull(::lyricsSourceNamed)
            .associateWith { source ->
                when {
                    source == sharedLyricsSource -> LyricsProviderState.FOUND
                    lyricsLoading -> LyricsProviderState.FETCHING
                    else -> LyricsProviderState.NOT_FETCHED
                }
            }
    }

    // The queue's edits, for the player's queue and the queue column alike.
    fun removeFromQueue(at: Int) {
        if (DesktopListenTogether.state.value.controlsLocked) return
        val edited = liveQueue.removeAt(at)
        if (edited !== liveQueue) {
            liveQueue = edited
            saveQueue()
            partySyncHolder[0]?.onLocalIntent()
        }
    }

    fun moveInQueue(from: Int, to: Int) {
        if (DesktopListenTogether.state.value.controlsLocked) return
        val edited = liveQueue.move(from, to)
        if (edited !== liveQueue) {
            liveQueue = edited
            saveQueue()
            partySyncHolder[0]?.onLocalIntent()
        }
    }

    // Clears what the listener queued by hand, as the phone's Clear does; the album and AutoPlay
    // stay where they are.
    fun clearQueue() {
        if (DesktopListenTogether.state.value.controlsLocked) return
        val edited = liveQueue.withoutUserQueue()
        if (edited === liveQueue) return
        liveQueue = edited
        saveQueue()
        partySyncHolder[0]?.onLocalIntent()
    }

    fun seekPlayer(target: Long) {
        val remote = DesktopConnect.manager.activeRemoteDevice.value
        if (remote != null) {
            val clamped = target.coerceAtLeast(0L)
            playerPosition.report(clamped, System.nanoTime())
            playerPosition.seeks += 1
            DesktopConnect.manager.sendSeek(clamped)
            return
        }
        if (DesktopListenTogether.state.value.controlsLocked) return
        val duration = playback.durationMs
        val clamped = if (duration > 0) target.coerceIn(0L, duration) else target.coerceAtLeast(0L)
        playerPosition.report(clamped, System.nanoTime())
        playbackEngine.seekTo(clamped)
        partySyncHolder[0]?.onLocalIntent()
    }

    LaunchedEffect(overlays.nowPlaying, overlays.immersiveLyrics, fullBleedArtwork) {
        if (!overlays.nowPlaying && !overlays.immersiveLyrics) {
            DesktopCoverPlates.releaseAll()
        } else if (!fullBleedArtwork && !overlays.immersiveLyrics) {
            DesktopCoverPlates.releaseAll()
        }
    }

    MaterialTheme(
        colorScheme = desktopColorScheme(),
        typography = desktopTypography(),
    ) {
        val ambientBackdrop by DesktopAppearanceSettings.ambientBackdrop.collectAsState()
        val windowActions = LocalDesktopWindowActions.current
        var sidebarCollapsed by remember { mutableStateOf(persistence.boolean("sidebar_collapsed", false)) }
        var hotkeyRestoreVolume by remember { mutableFloatStateOf(0.7f) }
        val typingBlockedByDialog = overlays.rename || overlays.signIn || overlays.lastfmLogin ||
            overlays.listenBrainzToken || overlays.discordToken || overlays.playlistDialog || addingSongs
        LaunchedEffect(typingBlockedByDialog) {
            overlays.addingTextModal = typingBlockedByDialog
        }
        fun applyHotkeyVolume(next: Float) {
            val clamped = next.coerceIn(0f, 1f)
            if (clamped > 0.01f) hotkeyRestoreVolume = clamped
            volume = clamped
            persistence.saveString("volume", clamped.toString())
            val remote = DesktopConnect.manager.activeRemoteDevice.value
            if (remote != null) DesktopConnect.manager.sendVolume(clamped)
        }
        fun cycleRepeatHotkey() {
            val next = when (repeatMode) {
                DesktopRepeatMode.OFF -> DesktopRepeatMode.ALL
                DesktopRepeatMode.ALL -> DesktopRepeatMode.ONE
                DesktopRepeatMode.ONE -> DesktopRepeatMode.OFF
            }
            val remote = DesktopConnect.manager.activeRemoteDevice.value
            if (remote != null) {
                val modeInt = when (next) {
                    DesktopRepeatMode.ONE -> 1
                    DesktopRepeatMode.ALL -> 2
                    DesktopRepeatMode.OFF -> 0
                }
                DesktopConnect.manager.sendRepeat(modeInt)
            } else {
                repeatMode = next
                persistence.saveString("repeat_mode", next.name)
            }
        }
        fun toggleShuffleHotkey() {
            val enabled = !shuffle
            val remote = DesktopConnect.manager.activeRemoteDevice.value
            if (remote != null) DesktopConnect.manager.sendShuffle(enabled) else setShuffle(enabled)
        }
        fun toggleSidebarCollapsed() {
            sidebarCollapsed = !sidebarCollapsed
            persistence.saveBoolean("sidebar_collapsed", sidebarCollapsed)
        }
        CompositionLocalProvider(
            LocalContentColor provides Color.White,
            LocalNowPlaying provides effectiveSong,
        ) {
            DesktopFrame(
                blurRadius = 0.dp,
                // The phone's page is black, not the near-black of its cards.
                containerColor = DesktopBackground,
                // Only Replay dresses itself unless ambient backdrop is on; everywhere else the chrome sits on the plain surface.
                backdrop = { transparentBase ->
                    val ambientArtworkUrl = replaySummary.songs.firstOrNull()?.song?.thumbnailUrl
                        .takeIf { overlays.replay }
                        ?: effectiveSong?.thumbnailUrl.takeIf { ambientBackdrop }
                    DesktopPageBackdrop(
                        artworkUrl = ambientArtworkUrl,
                        transparentBase = transparentBase,
                    )
                },
                modifier = Modifier.onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyUp) {
                        return@onPreviewKeyEvent when (event.key) {
                            Key.MediaPlayPause -> {
                                if (effectiveSong != null) togglePlayPauseFromUser()
                                true
                            }
                            Key.MediaNext -> {
                                playNext()
                                true
                            }
                            Key.MediaPrevious -> {
                                playPrevious()
                                true
                            }
                            else -> false
                        }
                    }
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    if (event.key == Key.Escape) {
                        return@onPreviewKeyEvent when {
                            overlays.wrappedDeck != null -> {
                                overlays.wrappedDeck = null
                                overlays.wrappedStartSlide = null
                                true
                            }
                            overlays.shortcuts -> {
                                overlays.shortcuts = false
                                true
                            }
                            overlays.quickSearch -> {
                                overlays.quickSearch = false
                                true
                            }
                            overlays.immersiveLyrics -> {
                                overlays.immersiveLyrics = false
                                true
                            }
                            overlays.nowPlaying && PlayerBack.dispatch() -> true
                            overlays.nowPlaying -> {
                                if (DesktopPlatform.isWindows && DesktopWindowsFrame.hasNativeFrame) {
                                    DesktopWindowsFrame.exitFullScreen()
                                }
                                DesktopWindowMode.exit()
                                overlays.nowPlaying = false
                                true
                            }
                            DesktopWindowMode.fullScreen.value || (DesktopPlatform.isWindows && DesktopWindowsFrame.isFullScreen()) -> {
                                if (DesktopPlatform.isWindows && DesktopWindowsFrame.hasNativeFrame) {
                                    DesktopWindowsFrame.exitFullScreen()
                                }
                                DesktopWindowMode.exit()
                                true
                            }
                            overlays.connectDevice -> {
                                overlays.connectDevice = false
                                true
                            }
                            overlays.spotifySync -> {
                                overlays.spotifySync = false
                                true
                            }
                            overlays.sidePanel != null -> {
                                overlays.sidePanel = null
                                true
                            }
                            overlays.settingsPage != null &&
                                !overlays.lastfmLogin && !overlays.listenBrainzToken && !overlays.discordToken -> {
                                goBack()
                                true
                            }
                            else -> false
                        }
                    }
                    if (DesktopPlatform.isMac && event.isMetaPressed && event.key == Key.W) {
                        windowActions?.close?.invoke()
                        return@onPreviewKeyEvent true
                    }
                    if (DesktopPlatform.isMac && event.isMetaPressed && event.key == Key.M) {
                        windowActions?.minimize?.invoke()
                        return@onPreviewKeyEvent true
                    }
                    if (overlays.quickSearch || overlays.shortcuts || overlays.hasActiveModal) {
                        return@onPreviewKeyEvent false
                    }
                    val chord = DesktopChord.of(event)
                    if (DesktopTypingFocus.active && !chord.whileTyping) {
                        return@onPreviewKeyEvent false
                    }
                    val scopes = buildList {
                        if (overlays.immersiveLyrics) add(DesktopKeyScope.STAGE)
                        if (overlays.nowPlaying || overlays.immersiveLyrics || effectiveSong != null) add(DesktopKeyScope.PLAYER)
                        add(DesktopKeyScope.ANYWHERE)
                    }
                    when (DesktopKeyMap.find(chord, scopes)) {
                        DesktopCommand.QUICK_SEARCH -> {
                            overlays.quickSearch = true
                            true
                        }
                        DesktopCommand.FIND_IN_PAGE -> {
                            if (overlays.settingsPage != null) {
                                openSettings()
                            } else {
                                searchFocusRequested = true
                            }
                            true
                        }
                        DesktopCommand.PLAY_PAUSE -> {
                            if (effectiveSong != null) togglePlayPauseFromUser()
                            effectiveSong != null
                        }
                        DesktopCommand.NEXT_TRACK -> {
                            playNext()
                            true
                        }
                        DesktopCommand.PREV_TRACK -> {
                            playPrevious()
                            true
                        }
                        DesktopCommand.SEEK_FORWARD -> {
                            if (effectiveSong != null) seekPlayer((playerPosition.positionMs + 10_000L).coerceAtLeast(0L))
                            effectiveSong != null
                        }
                        DesktopCommand.SEEK_BACK -> {
                            if (effectiveSong != null) seekPlayer((playerPosition.positionMs - 10_000L).coerceAtLeast(0L))
                            effectiveSong != null
                        }
                        DesktopCommand.VOL_UP -> {
                            applyHotkeyVolume(playback.volume + 0.05f)
                            true
                        }
                        DesktopCommand.VOL_DOWN -> {
                            applyHotkeyVolume(playback.volume - 0.05f)
                            true
                        }
                        DesktopCommand.MUTE -> {
                            val currentVol = playback.volume
                            if (currentVol > 0.01f) {
                                hotkeyRestoreVolume = currentVol
                                applyHotkeyVolume(0f)
                            } else {
                                applyHotkeyVolume(hotkeyRestoreVolume.takeIf { it > 0.05f } ?: 0.7f)
                            }
                            true
                        }
                        DesktopCommand.TOGGLE_SHUFFLE -> {
                            toggleShuffleHotkey()
                            true
                        }
                        DesktopCommand.CYCLE_REPEAT -> {
                            cycleRepeatHotkey()
                            true
                        }
                        DesktopCommand.TOGGLE_LIKE -> {
                            effectiveSong?.let(::toggleLike)
                            effectiveSong != null
                        }
                        DesktopCommand.TOGGLE_SIDEBAR -> {
                            toggleSidebarCollapsed()
                            true
                        }
                        DesktopCommand.TOGGLE_QUEUE -> {
                            overlays.toggleSidePanel(DesktopSidePanel.QUEUE)
                            true
                        }
                        DesktopCommand.TOGGLE_LYRICS -> {
                            overlays.toggleSidePanel(DesktopSidePanel.LYRICS)
                            true
                        }
                        DesktopCommand.OPEN_HOME -> {
                            selectDestination(DesktopDestination.LISTEN_NOW)
                            true
                        }
                        DesktopCommand.OPEN_SETTINGS -> {
                            openSettings()
                            true
                        }
                        DesktopCommand.OPEN_SHORTCUTS -> {
                            overlays.shortcuts = !overlays.shortcuts
                            true
                        }
                        DesktopCommand.NAV_BACK -> {
                            if (!overlays.nowPlaying && !overlays.immersiveLyrics) goBack()
                            true
                        }
                        DesktopCommand.EXPAND_PLAYER -> {
                            if (effectiveSong != null) {
                                overlays.immersiveLyrics = false
                                overlays.nowPlaying = !overlays.nowPlaying
                            }
                            effectiveSong != null
                        }
                        DesktopCommand.IMMERSIVE_STAGE -> {
                            if (effectiveSong != null) {
                                overlays.immersiveLyrics = !overlays.immersiveLyrics
                            }
                            effectiveSong != null
                        }
                        DesktopCommand.TOGGLE_FULLSCREEN -> {
                            if (DesktopPlatform.isWindows && DesktopWindowsFrame.hasNativeFrame) {
                                DesktopWindowsFrame.toggleFullScreen()
                            } else {
                                windowActions?.toggleMaximize?.invoke()
                            }
                            true
                        }
                        DesktopCommand.STAGE_BEAMS -> {
                            DesktopAppearanceSettings.toggleStageBeams()
                            true
                        }
                        DesktopCommand.STAGE_CLOCK -> {
                            DesktopAppearanceSettings.toggleStageClock()
                            true
                        }
                        DesktopCommand.STAGE_CALM -> {
                            DesktopAppearanceSettings.toggleStageCalm()
                            true
                        }
                        null -> false
                    }
                },
                topBar = { compact ->
                    DesktopTopBar(
                        compact = compact,
                        query = query,
                        onQueryChange = { text ->
                            editQuery(text)
                            if (destination != DesktopDestination.SEARCH || overlays.settingsPage != null) {
                                selectDestination(DesktopDestination.SEARCH)
                            }
                        },
                        onSearch = ::search,
                        wrappedYear = wrappedYearData?.year?.takeIf {
                            destination == DesktopDestination.LISTEN_NOW &&
                                openedArtist == null &&
                                openedCollection == null &&
                                !overlays.replay &&
                                overlays.settingsPage == null
                        },
                        onOpenWrappedYear = { openAnnualWrappedStory() },
                        onNavigateHome = { selectDestination(DesktopDestination.LISTEN_NOW) },
                        onNavigateExplore = { selectDestination(DesktopDestination.EXPLORE) },
                        onOpenQuickSearch = { overlays.quickSearch = true },
                        canGoBack = navHistory.isNotEmpty(),
                        onBack = ::goBack,
                        accountAvatar = activeAccount?.avatar
                            ?: activeAccount?.profiles?.firstOrNull()?.avatar
                            ?: spotifyProfile?.imageUrl,
                        onOpenAccounts = { DesktopTrackLog.log("accounts: opening the switcher"); overlays.accounts = true },
                        onOpenSettings = ::openSettings,
                        onNavigateHistory = { selectDestination(DesktopDestination.HISTORY) },
                        availableUpdate = latestUpdateInfo,
                        onOpenUpdate = { availableUpdate = latestUpdateInfo },
                        focusSearch = searchFocusRequested,
                        onSearchFocused = { searchFocusRequested = false },
                    )
                },
                sidebar = {
                    DesktopSidebar(
                        destination = destination,
                        settingsOpen = overlays.settingsPage != null,
                        collapsed = sidebarCollapsed,
                        onToggleCollapsed = ::toggleSidebarCollapsed,
                        accountPlaylists = sidebarAccountPlaylists,
                        localPlaylists = playlists,
                        openedCollectionId = openedCollection?.browseId,
                        likedCount = likedIds.size,
                        wrappedOpen = overlays.replay,
                        wrappedMinutes = replaySummary.minutes,
                        onOpenWrapped = {
                            openedArtist = null
                            openedCollection = null
                            overlays.settingsPage = null
                            overlays.replay = true
                        },
                        onDestinationSelected = ::selectDestination,
                        onOpenAccountPlaylist = { openShelfItem(it, PLAYLISTS_SHELF) },
                        onOpenLocalPlaylist = ::openPlaylist,
                        onCreatePlaylist = { overlays.playlistDialog = true },
                        onOpenSettings = ::openSettings,
                    )
                },
                bottomBar = { compact ->
                    val current = effectiveSong
                    val effectiveDur = if (activeRemoteDeviceState != null && remoteStatusState != null) {
                        if (remoteStatusState!!.durationMs > 0L) remoteStatusState!!.durationMs
                        else (remoteStatusState!!.track?.durationMs ?: 0L)
                    } else {
                        playback.durationMs
                    }
                    val effectiveProgress = if (effectiveDur > 0L) {
                        (playerPosition.positionMs.toFloat() / effectiveDur.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    DesktopPlayerBar(
                        song = current,
                        isPlaying = effectivePlayback.isPlaying,
                        isLoading = if (activeRemoteDeviceState != null) false else playback.isLoading,
                        previousEnabled = if (activeRemoteDeviceState != null) true else (liveQueue.hasPrevious ||
                            playback.positionMs > BACK_RESTARTS_AFTER_MS),
                        progress = effectiveProgress,
                        durationMs = effectiveDur,
                        positionMs = playerPosition.positionMs,
                        volume = if (activeRemoteDeviceState != null && remoteStatusState != null) remoteStatusState!!.volume else playback.volume,
                        shuffle = shuffle,
                        repeatMode = repeatMode,
                        isLiked = current != null && current.videoId in likedIds,
                        onToggleLike = { if (current != null) toggleLike(current) },
                        onPlayPause = { if (effectiveSong != null) togglePlayPauseFromUser() },
                        onPrevious = ::playPrevious,
                        onNext = ::playNext,
                        onShuffleChange = { enabled ->
                            val remote = DesktopConnect.manager.activeRemoteDevice.value
                            if (remote != null) {
                                DesktopConnect.manager.sendShuffle(enabled)
                            } else {
                                setShuffle(enabled)
                            }
                        },
                        onRepeatModeChange = {
                            val remote = DesktopConnect.manager.activeRemoteDevice.value
                            if (remote != null) {
                                val modeInt = when (it) {
                                    DesktopRepeatMode.ONE -> 1
                                    DesktopRepeatMode.ALL -> 2
                                    DesktopRepeatMode.OFF -> 0
                                }
                                DesktopConnect.manager.sendRepeat(modeInt)
                            } else {
                                repeatMode = it
                                persistence.saveString("repeat_mode", it.name)
                            }
                        },
                        onSeek = { fraction ->
                            val targetMs = (fraction * effectiveDur.toFloat()).toLong()
                            seekPlayer(targetMs)
                        },
                        onVolumeChange = {
                            volume = it
                            persistence.saveString("volume", it.toString())
                            val remote = DesktopConnect.manager.activeRemoteDevice.value
                            if (remote != null) {
                                DesktopConnect.manager.sendVolume(it)
                            }
                        },
                        sidePanel = overlays.sidePanel,
                        onToggleSidePanel = { panel ->
                            overlays.toggleSidePanel(panel)
                        },
                        onOpenAudioOutput = { overlays.toggleSidePanel(DesktopSidePanel.AUDIO_OUTPUT) },
                        soundOutputOpen = false,
                        immersiveLyricsOpen = overlays.immersiveLyrics,
                        onToggleImmersiveLyrics = {
                            if (effectiveSong != null) overlays.immersiveLyrics = !overlays.immersiveLyrics
                        },
                        activeRemoteDevice = activeRemoteDeviceState?.name,
                        onOpenNowPlayingSheet = { overlays.toggleSidePanel(DesktopSidePanel.NOW_PLAYING) },
                        isExpanded = overlays.nowPlaying,
                        onToggleExpand = {
                            if (effectiveSong != null) {
                                overlays.immersiveLyrics = false
                                overlays.nowPlaying = !overlays.nowPlaying
                            }
                        },
                    )
                },
                trailing = {
                    val current = effectiveSong
                    DesktopSidePanelColumn(
                        panel = overlays.sidePanel.takeIf { it == DesktopSidePanel.AUDIO_OUTPUT || it == DesktopSidePanel.CONNECT || it == DesktopSidePanel.JAM || current != null },
                        onClose = { overlays.sidePanel = null },
                    ) { which ->
                        when (which) {
                            DesktopSidePanel.NOW_PLAYING -> {
                                if (current != null) {
                                    NowPlayingSidePanel(
                                        song = current,
                                        isPlaying = effectivePlayback.isPlaying,
                                        isLiked = current.videoId in likedIds,
                                        onToggleLike = { toggleLike(current) },
                                        lyrics = sharedLyrics,
                                        position = playerPosition,
                                        onOpenLyrics = { overlays.sidePanel = DesktopSidePanel.LYRICS },
                                        onOpenArtist = ::openArtist,
                                        artistPage = (artistState as? UiState.Success)?.data?.takeIf { it.name == current.artist },
                                        onExpandPlayer = {
                                            overlays.immersiveLyrics = false
                                            overlays.nowPlaying = true
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            DesktopSidePanel.LYRICS -> {
                                if (current != null) {
                                    LyricsSidePanel(
                                        song = current,
                                        isPlaying = effectivePlayback.isPlaying,
                                        position = playerPosition,
                                        lyrics = sharedLyrics,
                                        lyricsSource = sharedLyricsSource,
                                        lyricsProviderStates = providerStates,
                                        onSelectLyricsProvider = { source -> lyricsOnly = source.label },
                                        lyricsUnavailable = sharedLyricsUnavailable,
                                        onSeek = ::seekPlayer,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            DesktopSidePanel.QUEUE -> QueueSidePanel(
                                queue = liveQueue.songs,
                                queueIndex = liveQueue.index,
                                autoplayEnabled = DesktopAutoplay.enabled(partyState, autoplay),
                                onJumpTo = ::playQueueIndex,
                                onRemove = ::removeFromQueue,
                                onMove = ::moveInQueue,
                                onClear = ::clearQueue,
                                modifier = Modifier.fillMaxSize(),
                            )
                            DesktopSidePanel.AUDIO_OUTPUT -> DesktopAudioOutputSidePanel(
                                onOpenPipeline = {
                                    overlays.pipeline = true
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                            DesktopSidePanel.CONNECT -> ConnectSidePanel(
                                modifier = Modifier.fillMaxSize(),
                            )
                            DesktopSidePanel.JAM -> DesktopJamSidePanel(
                                autoplayEnabled = DesktopAutoplay.enabled(partyState, autoplay),
                                onClose = { overlays.sidePanel = null },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                },
                overlay = {
                    DesktopPlayerSheet(
                        visible = overlays.nowPlaying && effectiveSong != null,
                        onDismiss = {
                            DesktopWindowMode.exit()
                            overlays.nowPlaying = false
                        },
                    ) { windowWidth, windowHeight ->
                        val current = effectiveSong ?: return@DesktopPlayerSheet
                        val playerSong = trackLinks?.takeIf { it.videoId == current.videoId }
                            ?.let { extra ->
                                current.copy(
                                    artistId = current.artistId ?: extra.artistId,
                                    // Same as on the phone: the watch-queue lookup
                                    // is what carries a channel per credited
                                    // artist, so it is what makes every name in
                                    // the credit line openable.
                                    artists = current.artists.ifEmpty { extra.artists },
                                    albumId = current.albumId ?: extra.albumId,
                                    albumName = current.albumName ?: extra.albumName,
                                )
                            }
                            ?: current
                        NowPlayingScreen(
                            song = playerSong,
                            isPlaying = effectivePlayback.isPlaying,
                            isLoading = if (activeRemoteDeviceState != null) false else playback.isLoading,
                            position = playerPosition,
                            durationMs = effectivePlayback.durationMs,
                            audioVersionSwitching = false,
                            qualityUpgraded = false,
                            queue = liveQueue.songs,
                            queueIndex = liveQueue.index,
                            hasPrevious = if (activeRemoteDeviceState != null) true else liveQueue.hasPrevious,
                            hasNext = if (activeRemoteDeviceState != null) true else liveQueue.hasNext,
                            repeatMode = when (repeatMode) {
                                DesktopRepeatMode.OFF -> RepeatModes.OFF
                                DesktopRepeatMode.ONE -> RepeatModes.ONE
                                DesktopRepeatMode.ALL -> RepeatModes.ALL
                            },
                            shuffleEnabled = shuffle,
                            autoplayEnabled = DesktopAutoplay.enabled(partyState, autoplay),
                            signedIn = youtubeSignedIn,
                            accountName = activeAccount?.name?.takeIf(String::isNotBlank),
                            likeStatus = when (current.videoId) {
                                in likedIds -> LikeStatus.LIKE
                                in dislikedIds -> LikeStatus.DISLIKE
                                else -> LikeStatus.INDIFFERENT
                            },
                            onToggleLike = { toggleLike(current) },
                            onPlayPause = ::togglePlayPauseFromUser,
                            onNext = ::playNext,
                            onPrevious = ::playPrevious,
                            onBlockedControl = {
                                DesktopPlayerHost.showMessage("Only the party host can change playback")
                            },
                            onSeek = ::seekPlayer,
                            onSeekFraction = { fraction ->
                                val duration = if (activeRemoteDeviceState != null && remoteStatusState != null) {
                                    remoteStatusState!!.durationMs
                                } else {
                                    playbackEngine.state.value.durationMs
                                }
                                if (duration > 0) seekPlayer((fraction * duration).toLong())
                            },
                            onToggleShuffle = { setShuffle(!shuffle) },
                            // The phone's order: off, all, one.
                            onCycleRepeat = {
                                repeatMode = when (repeatMode) {
                                    DesktopRepeatMode.OFF -> DesktopRepeatMode.ALL
                                    DesktopRepeatMode.ALL -> DesktopRepeatMode.ONE
                                    DesktopRepeatMode.ONE -> DesktopRepeatMode.OFF
                                }
                                persistence.saveString("repeat_mode", repeatMode.name)
                            },
                            onToggleAutoplay = {
                                setAutoplay(!DesktopAutoplay.enabled(DesktopListenTogether.state.value, autoplay))
                            },
                            onJumpTo = ::playQueueIndex,
                            onRemoveFromQueue = ::removeFromQueue,
                            onMoveInQueue = ::moveInQueue,
                            onClearQueue = ::clearQueue,
                            onOpenMenu = { playerMenuOpen = true },
                            onOpenAlbum = { id ->
                                overlays.nowPlaying = false
                                openAlbum(id)
                            },
                            // The lead credit carries the track's own channel
                            // id and opens straight away; anyone else on the
                            // line has no id, so the page is found from the
                            // name — and only when the answer is that name
                            // exactly, so a fragment like "2115" opens nothing
                            // rather than White 2115.
                            onOpenArtist = { id, name ->
                                overlays.nowPlaying = false
                                if (id != null) {
                                    openArtist(id, name)
                                } else {
                                    scope.launch {
                                        YtMusicRepository.findArtistPageId(name).getOrNull()
                                            ?.let { found -> openArtist(found, name) }
                                    }
                                }
                            },
                            onOpenPlaybackSource = {
                                val id = playerSong.playbackSourceId
                                overlays.nowPlaying = false
                                if (playerSong.playbackSourceType == PlaybackSourceType.BROWSE && id != null) {
                                    openAlbum(id)
                                }
                            },
                            onListenTogether = {
                                overlays.listenTogether = true
                            },
                            lyrics = sharedLyrics,
                            lyricsSource = sharedLyricsSource,
                            lyricsProviderStates = providerStates,
                            onSelectLyricsProvider = { source -> lyricsOnly = source.label },
                            lyricsUnavailable = sharedLyricsUnavailable,
                            lyricsOffsetOpen = lyricsOffsetOpen,
                            onDismissLyricsOffset = { lyricsOffsetOpen = false },
                            onOpenAudioOutput = { overlays.toggleSidePanel(DesktopSidePanel.AUDIO_OUTPUT) },
                            windowWidth = windowWidth,
                            windowHeight = windowHeight,
                        )
                        if (playerMenuOpen) {
                            // Where the player's "…" sits: the right column's credits row, at
                            // the right edge of the centred two-column layout.
                            val columnEdge = minOf(windowWidth, 1100.dp) / 2 - 47.dp
                            Box(
                                Modifier
                                    .align(Alignment.Center)
                                    .offset(x = columnEdge)
                                    .size(34.dp),
                            ) {
                                DesktopSongMenuFor(
                                    song = playerSong,
                                    liked = current.videoId in likedIds,
                                    actions = playerSongActions(current),
                                    onToggleLike = { toggleLike(current) },
                                    onRevertToOriginal = {
                                        DesktopOriginalVersion.pin(current.videoId)
                                        playbackEngine.reloadCurrent()
                                    }.takeIf {
                                        activeRemoteDeviceState == null &&
                                            playback.streamSourceId != null &&
                                            playback.streamSourceId != "youtube" &&
                                            DesktopMusicSources.hasYouTubeOriginal(current) &&
                                            !DesktopOriginalVersion.isPinned(current.videoId)
                                    },
                                    onUpgradeQuality = {
                                        DesktopOriginalVersion.clear(current.videoId)
                                        playbackEngine.reloadCurrent(forceSourceRefresh = true)
                                    }.takeIf {
                                        activeRemoteDeviceState == null &&
                                            DesktopOriginalVersion.isPinned(current.videoId)
                                    },
                                    onLyricsOffset = { lyricsOffsetOpen = true },
                                    onDismiss = { playerMenuOpen = false },
                                )
                            }
                        }
                        val message by DesktopPlayerHost.messages.collectAsState()
                        LaunchedEffect(message) {
                            if (message != null) {
                                delay(2_500)
                                DesktopPlayerHost.messages.value = null
                            }
                        }
                        message?.let { text ->
                            Text(
                                text = text,
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 36.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.Black.copy(alpha = 0.72f))
                                    .padding(horizontal = 18.dp, vertical = 10.dp),
                            )
                        }
                    }
                    if (overlays.accounts) {
                        DesktopAccountSelector(
                            accounts = accounts,
                            activeAccountId = activeAccountId,
                            activeProfileId = activeProfileId,
                            busy = signInBusy != null,
                            onSelect = { account, profile ->
                                DesktopAccounts.select(account.accountId, profile.profileId)
                                activeAccountId = account.accountId
                                activeProfileId = profile.profileId
                            },
                            onAddAccount = { overlays.accounts = false; overlays.signIn = true },
                            onRemoveAccount = { account ->
                                scope.launch {
                                    accounts = withContext(Dispatchers.IO) {
                                        DesktopAccounts.remove(account.accountId)
                                        DesktopAccounts.accounts()
                                    }
                                    activeAccountId = DesktopAccounts.activeAccountId()
                                    activeProfileId = DesktopAccounts.activeProfileId()
                                }
                            },
                            onOpenSettings = { overlays.accounts = false; openSettings() },
                            spotify = spotifyProfile,
                            spotifyConnected = spotifySignedIn,
                            onOpenSpotify = { overlays.accounts = false; overlays.spotifySync = true },
                            onDismiss = { overlays.accounts = false },
                        )
                    }

                    if (overlays.signIn) {
                        DesktopSignInDialog(
                            busy = signInBusy,
                            error = signInError,
                            interactiveBrowser = interactiveSignInBrowser,
                            onBrowserSignIn = { browser ->
                                browserSignInJob?.cancel()
                                browserSignInJob = scope.launch {
                                    signInError = null
                                    signInBusy = browser.label
                                    try {
                                        val cookie = DesktopBrowserSignIn.capture(browser)
                                        signIn(cookie, browser.label)
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        signInError = failure.message ?: "Could not complete browser sign-in."
                                    } finally {
                                        signInBusy = null
                                        browserSignInJob = null
                                    }
                                }
                            },
                            onImport = { profile ->
                                scope.launch {
                                    when (val found = withContext(Dispatchers.IO) { DesktopBrowserCookies.read(profile) }) {
                                        is DesktopBrowserCookies.Result.Session ->
                            signIn(found.cookie, profile.label, profile.database.toString())
                                        DesktopBrowserCookies.Result.SignedOut ->
                                            signInError = "${profile.label} is not signed in."
                                        is DesktopBrowserCookies.Result.Unavailable ->
                                            signInError = "${profile.label}: ${found.reason}."
                                    }
                                }
                            },
                            onPaste = { pasted ->
                                scope.launch {
                                    if (!DesktopBrowserCookies.hasSigningSecret(pasted)) {
                                        signInError = "That cookie has no signing secret in it — copy the whole header."
                                    } else {
                                        signIn(pasted, "the cookie you pasted")
                                    }
                                }
                            },
                            onDismiss = {
                                browserSignInJob?.cancel()
                                overlays.signIn = false
                                signInError = null
                            },
                        )
                    }
                    if (overlays.playlistDialog || playlistTarget != null) {
                        val targets = listOfNotNull(playlistTarget)
                        DesktopPlaylistDialog(
                            songs = targets,
                            accountPlaylists = accountPlaylists,
                            localPlaylists = playlists,
                            signedIn = youtubeSignedIn,
                            canUseAccount = targets.all { DesktopSearchClient.isVideoId(it.videoId) },
                            busy = playlistBusy,
                            error = playlistError,
                            onPickAccount = ::addToAccountPlaylist,
                            onPickLocal = ::addToPlaylist,
                            spotifyPlaylists = spotifyPlaylists.filter(SpotifyAccount::owns),
                            onPickSpotify = ::addToSpotifyPlaylist,
                            onCreate = ::createPlaylist,
                            onCreateSpotify = if (spotifySignedIn) ::createSpotifyPlaylist else null,
                            onDismiss = ::closePlaylistDialogs,
                        )
                    }
                    openedCollection?.takeIf { addingSongs }?.let { page ->
                        AddSongsDialog(
                            browseId = page.browseId,
                            alreadyIn = page.songs.mapTo(HashSet()) { it.videoId },
                            title = DesktopStrings["add_songs", "Add songs"],
                            placeholder = DesktopStrings["search_for_songs", "Search for songs"],
                            doneLabel = DesktopStrings["done", "Done"],
                            onAdded = { song, rowId ->
                                openedCollection = openedCollection
                                    ?.takeIf { it.browseId == page.browseId }
                                    ?.let { it.copy(songs = it.songs + song.copy(setVideoId = rowId)) }
                                    ?: openedCollection
                                libraryStale = true
                            },
                            onDismiss = { addingSongs = false },
                            artwork = { url, modifier -> DesktopArtwork(url, modifier, px = ROW_ART_PX) },
                        )
                    }
                    if (overlays.rename) {
                        DesktopRenamePlaylistDialog(
                            current = openedCollection?.title.orEmpty(),
                            busy = playlistBusy,
                            error = playlistError,
                            onRename = ::renameOpenPlaylist,
                            onDismiss = ::closePlaylistDialogs,
                        )
                    }
                    if (overlays.delete) {
                        DesktopDeletePlaylistDialog(
                            title = openedCollection?.title.orEmpty(),
                            spotify = openedCollection?.browseId?.startsWith(SPOTIFY_PAGE_PREFIX) == true,
                            busy = playlistBusy,
                            error = playlistError,
                            onDelete = ::deleteOpenPlaylist,
                            onDismiss = ::closePlaylistDialogs,
                        )
                    }
                    if (overlays.downloadManager) {
                        DesktopDownloadManagerDialog(onDismiss = { overlays.downloadManager = false })
                    }
                    if (overlays.lastfmLogin) {
                        DesktopLastfmLoginDialog(onDismiss = { overlays.lastfmLogin = false })
                    }
                    if (overlays.listenBrainzToken) {
                        DesktopListenBrainzTokenDialog(onDismiss = { overlays.listenBrainzToken = false })
                    }
                    if (overlays.discordToken) {
                        DesktopDiscordTokenDialog(onDismiss = { overlays.discordToken = false })
                    }
                    if (overlays.listenTogether) {
                        DesktopListenTogetherDialog(
                            autoplayEnabled = autoplay,
                            onDismiss = { overlays.listenTogether = false },
                        )
                    }
                    if (overlays.audioOutput) {
                        DesktopAudioOutputDialog(
                            onDismiss = { overlays.audioOutput = false },
                            onOpenPipeline = {
                                overlays.audioOutput = false
                                overlays.pipeline = true
                            },
                        )
                    }

                    if (overlays.connectDevice) {
                        DesktopConnectDialog(onDismiss = { overlays.connectDevice = false })
                    }

                    val pendingDesktopPair by DesktopConnect.manager.incomingPairing.collectAsState()
                    pendingDesktopPair?.let { req ->
                        val formatted = if (req.code.length == 6) "${req.code.substring(0, 3)} ${req.code.substring(3)}" else req.code
                        AlertDialog(
                            onDismissRequest = { DesktopConnect.manager.declinePairing() },
                            containerColor = Color(0xFF181A1F),
                            titleContentColor = Color.White,
                            textContentColor = Color.White,
                            title = { Text("Pair with ${req.name}?", fontWeight = FontWeight.Bold) },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        "Confirm that this 6-digit code appears on ${req.name} (${req.platform}):",
                                        color = Color(0xFFBFC3CC),
                                    )
                                    Text(
                                        text = formatted,
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color(0xFF1DB954),
                                        letterSpacing = 4.sp,
                                    )
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = { DesktopConnect.manager.acceptPairing() }) {
                                    Text("Pair", color = Color(0xFF1DB954), fontWeight = FontWeight.Bold)
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { DesktopConnect.manager.declinePairing() }) {
                                    Text("Decline", color = DesktopSecondary)
                                }
                            },
                        )
                    }

                    if (overlays.spotifySync) {
                        DesktopSpotifySyncDialog(
                            onDismiss = { overlays.spotifySync = false },
                            onLikedIdsChanged = { likedIds = it },
                            onPlaylistsChanged = { playlists = it },
                        )
                    }
                    if (overlays.pipeline) {
                        DesktopAudioPipelineDialog(
                            format = playback.streamFormat,
                            sourceName = playback.streamSourceId?.let { id ->
                                sourceConfigs.firstOrNull { it.id == id }?.displayName
                            },
                            pipeline = playbackEngine.pipeline(),
                            onDismiss = { overlays.pipeline = false },
                        )
                    }
                    if (overlays.quickSearch) {
                        DesktopQuickSearchDialog(
                            hasActiveSong = effectiveSong != null,
                            callbacks = QuickSearchCallbacks(
                                onNavigate = { dest -> selectDestination(dest) },
                                onOpenSettings = ::openSettings,
                                onOpenShortcuts = { overlays.shortcuts = true },
                                onOpenConnect = { overlays.connectDevice = true },
                                onOpenAudioOutput = { overlays.toggleSidePanel(DesktopSidePanel.AUDIO_OUTPUT) },
                                onOpenJam = { overlays.toggleSidePanel(DesktopSidePanel.JAM) },
                                onToggleQueue = { overlays.toggleSidePanel(DesktopSidePanel.QUEUE) },
                                onTogglePlayPause = { if (effectiveSong != null) togglePlayPauseFromUser() },
                                onExpandPlayer = {
                                    if (effectiveSong != null) {
                                        overlays.immersiveLyrics = false
                                        overlays.nowPlaying = true
                                    }
                                },
                                onOpenImmersiveStage = {
                                    if (effectiveSong != null) overlays.immersiveLyrics = true
                                },
                                onToggleSidebar = ::toggleSidebarCollapsed,
                                onOpenWrapped = {
                                    openedArtist = null
                                    openedCollection = null
                                    overlays.settingsPage = null
                                    overlays.replay = true
                                },
                                onOpenWrappedStory = { openAnnualWrappedStory() },
                                onSubmitSearch = { text ->
                                    editQuery(text)
                                    search()
                                },
                                onPlaySong = { song ->
                                    recordSongSearch(song)
                                    playSong(song, source = DesktopQueueSource("Quick Search", PlaybackSourceType.SEARCH))
                                },
                                onOpenArtist = { id, name -> openArtist(id, name) },
                                onOpenCollection = { item ->
                                    recordBrowseSearch(item)
                                    openCollection(item.browseId, item)
                                },
                            ),
                            onDismiss = { overlays.quickSearch = false },
                        )
                    }
                    if (overlays.shortcuts) {
                        DesktopShortcutsDialog(onDismiss = { overlays.shortcuts = false })
                    }
                    if (overlays.immersiveLyrics && effectiveSong != null) {
                        val stageSong = effectiveSong!!
                        val posProvider = {
                            if (activeRemoteDeviceState != null && remoteStatusState != null) {
                                playerPosition.positionMs
                            } else if (playback.isPlaying && playerPosition.advancing && playerPosition.sampledAtNanos > 0L) {
                                playerPosition.positionMs +
                                    ((System.nanoTime() - playerPosition.sampledAtNanos) / 1_000_000L).coerceIn(0L, 1_500L)
                            } else {
                                playerPosition.positionMs
                            }
                        }
                        DesktopImmersiveLyrics(
                            song = stageSong,
                            isPlaying = effectivePlayback.isPlaying,
                            positionMsProvider = posProvider,
                            lyrics = sharedLyrics,
                            lyricsLoading = lyricsLoading,
                            isLiked = stageSong.videoId in likedIds,
                            onToggleLike = { toggleLike(stageSong) },
                            onPlayPause = { togglePlayPauseFromUser() },
                            onPrevious = ::playPrevious,
                            onNext = ::playNext,
                            onSeek = { targetMs -> seekPlayer(targetMs) },
                            onSwitchToPlainLyrics = {
                                overlays.immersiveLyrics = false
                                overlays.sidePanel = DesktopSidePanel.LYRICS
                            },
                            onExit = { overlays.immersiveLyrics = false },
                        )
                    }
                    val activeWrappedDeck = overlays.wrappedDeck
                    if (activeWrappedDeck != null) {
                        DesktopWrappedStoriesOverlay(
                            deck = activeWrappedDeck,
                            initialSlide = overlays.wrappedStartSlide,
                            initialVolume = volume,
                            onPauseMainPlayback = { playbackEngine.pause() },
                            onSaveTopPlaylist = ::saveWrappedTopPlaylist,
                            savedPlaylistTitles = playlists.map(DesktopPlaylist::title).toSet(),
                            onClose = {
                                overlays.wrappedDeck = null
                                overlays.wrappedStartSlide = null
                            },
                        )
                    }
                },
            ) { rawContentPadding ->
                val sidePanelActive = overlays.sidePanel != null && (effectiveSong != null || (overlays.sidePanel == DesktopSidePanel.AUDIO_OUTPUT || overlays.sidePanel == DesktopSidePanel.CONNECT || overlays.sidePanel == DesktopSidePanel.JAM))
                val panelEndMargin = if (sidePanelActive) 18.dp else 0.dp
                val contentPadding = PaddingValues(
                    start = rawContentPadding.calculateStartPadding(androidx.compose.ui.unit.LayoutDirection.Ltr),
                    top = rawContentPadding.calculateTopPadding(),
                    end = panelEndMargin,
                    bottom = rawContentPadding.calculateBottomPadding(),
                )
                // Desktop pages start at the same top edge as Library. Only preserve space for the
                // floating player/navigation bar at the bottom in compact windows, and add breathing room when side panel is open.
                val sharedPagePadding = PaddingValues(
                    end = panelEndMargin,
                    bottom = rawContentPadding.calculateBottomPadding(),
                )
                CompositionLocalProvider(
                    LocalPullToRefreshEnabled provides false,
                    LocalShelfRowChrome provides DesktopShelfRowChrome,
                ) {
                DesktopPointerMenuHost<Song>(
                    menu = { song, onDismiss ->
                        DesktopSongMenuFor(
                            song = song,
                            liked = song.videoId in likedIds,
                            actions = songActionsFor(song),
                            onToggleLike = { toggleLike(song) },
                            onRevertToOriginal = null,
                            onUpgradeQuality = null,
                            onDismiss = onDismiss,
                        )
                    },
                ) { openMenu ->
                pageMenu = openMenu
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.type == PointerEventType.Press && event.buttons.isBackPressed) goBack()
                                }
                            }
                        },
                ) {
                    when {
                        // Settings and its pages stand in for the page, held to the width the
                        // Settings card had. Its prompts are still cards, over the page.
                        overlays.settingsPage != null -> Column(
                            Modifier.fillMaxSize().padding(bottom = contentPadding.calculateBottomPadding()),
                        ) {
                            val activeSettingsPage = overlays.settingsPage!!
                            if (activeSettingsPage != DesktopSettingsPage.MAIN) {
                                DesktopSettingsBreadcrumb(
                                    page = activeSettingsPage,
                                    onBackToSettings = ::goBack,
                                )
                            }
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                            CompositionLocalProvider(LocalDesktopPanelIsPage provides true) {
                            when (activeSettingsPage) {
                                DesktopSettingsPage.MAIN -> DesktopSettingsScreen(
                                    query = settingsQuery,
                                    onQueryChange = { settingsQuery = it },
                                    listState = settingsListState,
                                    onClose = { overlays.settingsPage = null },
                                    autoplay = autoplay,
                                    onAutoplayChange = ::setAutoplay,
                                    automix = automix,
                                    onAutomixChange = {
                                        automix = it
                                        persistence.saveBoolean("automix", it)
                                    },
                                    automixPerformance = automixPerformance,
                                    onAutomixPerformanceChange = {
                                        automixPerformance = it
                                        persistence.saveString("automix_performance", it.name)
                                    },
                                    shuffle = shuffle,
                                    onShuffleChange = ::setShuffle,
                                    repeatMode = repeatMode,
                                    onRepeatModeChange = {
                                        repeatMode = it
                                        persistence.saveString("repeat_mode", it.name)
                                    },
                                    playbackSpeed = playbackSpeed,
                                    onPlaybackSpeedChange = {
                                        playbackSpeed = it
                                        persistence.saveString("playback_speed", it.toString())
                                    },
                                    crossfadeSeconds = crossfadeSeconds,
                                    onCrossfadeSecondsChange = {
                                        crossfadeSeconds = it
                                        persistence.saveString("crossfade_seconds", it.toString())
                                    },
                                    animatedCanvas = animatedCanvas,
                                    showNerdStats = showNerdStats,
                                    fullBleedArtwork = fullBleedArtwork,
                                    onAnimatedCanvasChange = {
                                        animatedCanvas = it
                                        persistence.saveBoolean("animated_canvas", it)
                                    },
                                    spotifyCanvasReady = spotifyCanvasCookie.isNotBlank(),
                                    onOpenSpotifyCanvasSetup = { overlays.settingsPage = DesktopSettingsPage.SPOTIFY_CANVAS },
                                    dontRepeatSuggestions = dontRepeatSuggestions,
                                    onDontRepeatSuggestionsChange = {
                                        dontRepeatSuggestions = it
                                        persistence.saveBoolean(KEY_DONT_REPEAT_SUGGESTIONS, it)
                                    },
                                    onChooseLocalMusicFolder = { onChosen ->
                                        DesktopLocalMusic.chooseFolder()?.let { chosen ->
                                            DesktopLocalMusic.setFolder(chosen)
                                            onChosen()
                                            localMusicRevision++
                                        }
                                    },
                                    onLocalMusicFolderChanged = { localMusicRevision++ },
                                    filterNonMusicAudio = filterNonMusicAudio,
                                    onFilterNonMusicAudioChange = {
                                        filterNonMusicAudio = it
                                        persistence.saveBoolean(DesktopLocalMusic.KEY_FILTER_NON_MUSIC_AUDIO, it)
                                        // The scan's result changes with it, so it has to be taken again.
                                        localMusicRevision++
                                    },
                                    syncedLyrics = syncedLyrics,
                                    onSyncedLyricsChange = {
                                        syncedLyrics = it
                                        persistence.saveBoolean(DesktopLyricsClient.KEY_SYNCED_LYRICS, it)
                                    },
                                    lyricsBlur = lyricsBlur,
                                    onLyricsBlurChange = {
                                        lyricsBlur = it
                                        persistence.saveBoolean(DesktopLyricsClient.KEY_LYRICS_BLUR, it)
                                    },
                                    enabledLyricsSources = DesktopLyricsClient.enabledSources(lyricsOrder, lyricsOn),
                                    onOpenLyricsSources = { overlays.settingsPage = DesktopSettingsPage.LYRICS_SOURCES },
                                    onOpenTranslationLanguage = { overlays.settingsPage = DesktopSettingsPage.TRANSLATION_LANGUAGE },
                                    onOpenEqualizer = { overlays.settingsPage = DesktopSettingsPage.EQUALIZER },
                                    onOpenReverb = { overlays.settingsPage = DesktopSettingsPage.REVERB },
                                    onOpenAudioOutput = { overlays.settingsPage = DesktopSettingsPage.AUDIO_OUTPUT },
                                    onOpenListenTogether = { overlays.settingsPage = DesktopSettingsPage.LISTEN_TOGETHER },
                                    onShowNerdStatsChange = {
                                        showNerdStats = it
                                        persistence.saveBoolean("show_nerd_stats", it)
                                    },
                                    onFullBleedArtworkChange = {
                                        fullBleedArtwork = it
                                        persistence.saveBoolean("full_bleed_artwork", it)
                                    },
                                    legacyMeshGradient = legacyMeshGradient,
                                    onLegacyMeshGradientChange = {
                                        legacyMeshGradient = it
                                        persistence.saveBoolean("legacy_mesh_gradient", it)
                                    },
                                    spatialAudio = spatialAudio,
                                    onSpatialAudioChange = {
                                        spatialAudio = it
                                        persistence.saveBoolean("spatial_audio", it)
                                    },
                                    dolbyAtmos = dolbyAtmos,
                                    onDolbyAtmosChange = {
                                        dolbyAtmos = it
                                        DesktopAddonSettings.dolbyAtmosEnabled = it
                                        persistence.saveBoolean("dolby_atmos", it)
                                        DesktopAddonSource.clearCompletedTrackCalls()
                                    },
                                    skipSilence = skipSilence,
                                    onSkipSilenceChange = {
                                        skipSilence = it
                                        persistence.saveBoolean("skip_silence", it)
                                    },
                                    outputPrecision = outputPrecision,
                                    onOutputPrecisionChange = {
                                        outputPrecision = it
                                        persistence.saveString("output_precision", it)
                                    },
                                    outputSummary = playbackEngine.outputSummary(),
                                    trayIconEnabled = trayIconEnabled,
                                    closeToTray = closeToTray,
                                    onCloseToTrayChange = {
                                        closeToTray = it
                                        persistence.saveBoolean("close_to_tray", it)
                                    },
                                    onTrayIconChange = {
                                        trayIconEnabled = it
                                        persistence.saveBoolean("tray_icon", it)
                                    },
                                    downloadQuality = downloadQuality,
                                    onDownloadQualityChange = {
                                        downloadQuality = it
                                        persistence.saveString("download_quality", it)
                                    },
                                    audioQuality = audioQuality,
                                    onAudioQualityChange = {
                                        audioQuality = it
                                        persistence.saveAudioQuality(it)
                                    },
                                    sleepTimerMinutes = sleepTimerMinutes,
                                    sleepAfterTrack = sleepAfterTrack,
                                    sleepRemainingMs = sleepRemainingMs,
                                    onSleepTimerCycle = ::cycleSleepTimer,
                                    sourceConfigs = sourceConfigs,
                                    sourceStatus = sourceStatus,
                                    onSourceEnabledChange = { config, enabled ->
                                        val next = sourceConfigs.map {
                                            if (it.id == config.id && it.kind != DesktopSourceKind.YOUTUBE) {
                                                it.copy(enabled = enabled)
                                            } else {
                                                it
                                            }
                                        }
                                        persistence.saveSourceConfigs(next)
                                        sourceConfigs = persistence.sourceConfigs()
                                        DesktopModuleSource.reload()
                                    },
                                    onSaveSource = { saved ->
                                        // Replaced by id, so any number of addons can be configured.
                                        val without = sourceConfigs.filterNot {
                                            it.id == saved.id ||
                                                (saved.kind == DesktopSourceKind.CUSTOM_MODULE &&
                                                    it.kind == DesktopSourceKind.CUSTOM_MODULE)
                                        }
                                        persistence.saveSourceConfigs((without + saved).inSourceOrder())
                                        sourceConfigs = persistence.sourceConfigs()
                                        // Whatever was held for this entry describes a server that may no
                                        // longer be the one selected.
                                        DesktopAddonSource.forget(saved.id)
                                        DesktopModuleSource.reload()
                                    },
                                    onRemoveSource = { config ->
                                        if (config.isUserAdded) {
                                            persistence.saveSourceConfigs(sourceConfigs.filterNot { it.id == config.id })
                                            sourceConfigs = persistence.sourceConfigs()
                                            DesktopAddonSource.forget(config.id)
                                            DesktopModuleSource.reload()
                                        }
                                    },
                                    onMoveSource = { config, delta ->
                                        val next = moveUserSource(sourceConfigs, config.id, delta)
                                        persistence.saveSourceConfigs(next)
                                        sourceConfigs = persistence.sourceConfigs()
                                    },
                                    onTestSource = { candidate ->
                                        sourceStatus = sourceStatus + (candidate.id to "Checking source…")
                                        scope.launch {
                                            val health = if (candidate.kind == DesktopSourceKind.ADDON) {
                                                DesktopAddonSource.health(candidate)
                                            } else {
                                                DesktopModuleSource.health(candidate)
                                            }
                                            health.fold(
                                                onSuccess = { sourceStatus = sourceStatus + (candidate.id to it) },
                                                onFailure = {
                                                    sourceStatus = sourceStatus +
                                                        (candidate.id to (it.message ?: "Source unavailable"))
                                                },
                                            )
                                        }
                                    },
                                    onOpenIntegrations = { overlays.settingsPage = DesktopSettingsPage.INTEGRATIONS },
                                    onOpenSpotify = { overlays.spotifySync = true },
                                    onOpenDiscordToken = { overlays.discordToken = true },
                                    onOpenLicenses = { overlays.settingsPage = DesktopSettingsPage.LICENSES },
                                    onCheckForUpdates = {
                                        scope.launch {
                                            val u = DesktopUpdateChecker.check()
                                            if (u != null) {
                                                availableUpdate = u
                                            } else {
                                                manualCheckMessage = "You are using the latest version of Raaga (v${DesktopUpdateChecker.currentVersion})."
                                            }
                                        }
                                    },
                                )
                                DesktopSettingsPage.EQUALIZER -> DesktopEqualizerDialog(onDismiss = ::goBack)
                                DesktopSettingsPage.REVERB -> DesktopReverbDialog(onDismiss = ::goBack)
                                DesktopSettingsPage.AUDIO_OUTPUT -> DesktopAudioOutputDialog(onDismiss = ::goBack)
                                DesktopSettingsPage.LISTEN_TOGETHER -> DesktopListenTogetherDialog(
                                    autoplayEnabled = autoplay,
                                    onDismiss = ::goBack,
                                )
                                DesktopSettingsPage.LYRICS_SOURCES -> DesktopLyricsSourcesDialog(
                                    order = lyricsOrder,
                                    enabled = lyricsOn,
                                    prioritizeSyllables = prioritizeSyllables,
                                    onReorder = {
                                        lyricsOrder = it
                                        persistence.saveLyricsSourceOrder(it)
                                    },
                                    onToggle = { name ->
                                        lyricsOn = if (name in lyricsOn) lyricsOn - name else lyricsOn + name
                                        persistence.saveLyricsEnabledSources(lyricsOn)
                                    },
                                    onPrioritizeSyllables = {
                                        prioritizeSyllables = it
                                        persistence.saveBoolean(DesktopLyricsClient.KEY_PRIORITIZE_SYLLABLES, it)
                                    },
                                    onReset = {
                                        lyricsOrder = DesktopLyricsClient.sources.map { it.name }
                                        lyricsOn = lyricsOrder.toSet()
                                        prioritizeSyllables = false
                                        persistence.saveLyricsSourceOrder(lyricsOrder)
                                        persistence.saveLyricsEnabledSources(lyricsOn)
                                        persistence.saveBoolean(DesktopLyricsClient.KEY_PRIORITIZE_SYLLABLES, false)
                                    },
                                    onDismiss = ::goBack,
                                )
                                DesktopSettingsPage.TRANSLATION_LANGUAGE -> DesktopTranslationLanguageDialog(onDismiss = ::goBack)
                                DesktopSettingsPage.SPOTIFY_CANVAS -> DesktopSpotifyCanvasDialog(
                                    onDismiss = ::goBack,
                                    onSaved = { spotifyCanvasCookie = it },
                                )
                                DesktopSettingsPage.INTEGRATIONS -> DesktopIntegrationsDialog(
                                    song = playback.song,
                                    onOpenLastfm = { overlays.lastfmLogin = true },
                                    onOpenListenBrainz = { overlays.listenBrainzToken = true },
                                    onOpenDiscordToken = { overlays.discordToken = true },
                                    onOpenSpotify = { overlays.spotifySync = true },
                                    spotifyConnected = spotifySignedIn,
                                    onOpenSpotifyPlaylists = {
                                        selectDestination(DesktopDestination.LIBRARY)
                                        openSpotifyLibrary()
                                    },
                                    onDisconnectSpotify = {
                                        DesktopSpotifyAuthManager.disconnect()
                                        spotifyCanvasCookie = ""
                                    },
                                    onDismiss = ::goBack,
                                )
                                DesktopSettingsPage.LICENSES -> DesktopLicensesPage(onDismiss = ::goBack)
                            }
                            }
                            }
                        }
                        overlays.replay -> DesktopReplayPage(
                            summary = replaySummary,
                            scope = replayScope,
                            availableMonths = replayAvailableMonths,
                            streak = replayStreak,
                            annualYearData = wrappedYearData,
                            holder = replayHolder,
                            onScopeChange = { replayScope = it },
                            onOpenStory = { startSlide -> openPeriodWrappedStory(startSlide) },
                            onOpenAnnualStory = { openAnnualWrappedStory() },
                            onSaveTopPlaylist = ::saveWrappedTopPlaylist,
                            savedPlaylistTitles = playlists.map(DesktopPlaylist::title).toSet(),
                            onPlaySong = { playSong(it) },
                            onOpenArtist = ::openArtistByName,
                            onOpenAlbum = ::openAlbumById,
                            contentPadding = contentPadding,
                        )
                        openedArtist != null -> DesktopArtistPage(
                            state = artistState,
                            fallbackName = openedArtist!!.name,
                            onRetry = {
                                artistState = UiState.Loading
                                artistReloads++
                            },
                            onPlaySongs = { songs, index ->
                                playSongs(songs, index, openedArtist?.let { artistSource(it) })
                            },
                            onShuffle = { songs ->
                                playSongs(songs, 0, openedArtist?.let { artistSource(it) })
                            },
                            onOpenMenu = { song -> openMenu(song) },
                            onShelfItemClick = ::openShelfItem,
                            // A channel subscription is the account's, so a guest is never shown
                            // the button.
                            onToggleSubscription = if (youtubeSignedIn) ::toggleSubscription else null,
                            contentPadding = contentPadding,
                        )
                        openedCollection?.loading == true -> DesktopPageScaffold(contentPadding) {
                            Box(Modifier.fillMaxSize()) {
                                val error = collectionError
                                if (error != null) {
                                    DesktopErrorPage(error) { collectionReloads++ }
                                } else {
                                    val title = openedCollection?.title.orEmpty()
                                    DesktopLoadingPage(if (title.isBlank()) "Loading…" else "Loading $title…")
                                }
                            }
                        }
                        openedCollection != null -> DesktopCollectionPage(
                            collection = openedCollection!!,
                            loadingMore = collectionLoadingMore,
                            onLoadMore = ::loadMoreCollectionSongs,
                            onRename = { overlays.rename = true }.takeIf { openedCollection?.owned == true || ownsSpotifyPlaylist },
                            onAddSongs = { addingSongs = true }.takeIf {
                                openedCollection?.type == BrowseType.PLAYLIST && (openedCollection?.owned == true || ownsSpotifyPlaylist)
                            },
                            onShare = openedCollection
                                ?.takeIf { it.type == BrowseType.ALBUM || it.type == BrowseType.PLAYLIST }
                                ?.takeUnless(::isLocalPlaylist)
                                ?.let { collection -> { shareCollection(collection) } },
                            pinId = openedCollection
                                ?.takeIf { it.type == BrowseType.PLAYLIST }
                                ?.let { if (isLocalPlaylist(it)) LOCAL_PLAYLIST_PREFIX + it.browseId else it.browseId }
                                ?.takeIf { id ->
                                    id.startsWith(LOCAL_PLAYLIST_PREFIX) || id in DesktopAppUiHost.pinnedPlaylists.value ||
                                        (libraryState as? UiState.Success)?.data?.shelves.orEmpty().any { shelf -> shelf.items.any { it.browseId == id } } ||
                                        spotifyPlaylists.any { "$SPOTIFY_PAGE_PREFIX${it.id}" == id }
                                },
                            onDelete = { overlays.delete = true }.takeIf { openedCollection?.owned == true || ownsSpotifyPlaylist },
                            onRemoveFromPlaylist = ::removeFromOpenPlaylist
                                .takeIf { openedCollection?.owned == true || ownsSpotifyPage },
                            likedIds = likedIds,
                            onPlaySongs = { songs, index ->
                                playSongs(songs, index, openedCollection?.let { collectionSource(it) })
                            },
                            onShuffle = { songs ->
                                playSongs(songs.shuffled(), 0, openedCollection?.let { collectionSource(it) })
                            },
                            onDownloadAll = ::downloadAll,
                            animatedCanvas = animatedCanvas,
                            onToggleLike = { song ->
                                toggleLike(song)
                            },
                            onAddToPlaylist = { playlistTarget = it },
                            onDownload = ::downloadSong,
                            downloadedIds = downloads.map(Song::videoId).toSet(),
                            downloadInProgress = downloadInProgress,
                            contentPadding = contentPadding,
                        )
                        destination == DesktopDestination.LISTEN_NOW -> HomeScreen(
                            state = homeState,
                            customizable = true,
                            onSpotifySignIn = { overlays.spotifySync = true },
                            libraryPlaylists = libraryDeviceItems + (libraryState as? UiState.Success)?.data?.shelves.orEmpty().libraryPlaylists(),
                            listState = homeListState,
                            onItemClick = { item, shelfTitle ->
                                if (item.browseId?.startsWith(LOCAL_PLAYLIST_PREFIX) == true) openLibraryItem(item) else openShelfItem(item, shelfTitle)
                            },
                            onRetry = ::loadHome,
                            refreshing = false,
                            onRefresh = ::loadHome,
                            pullState = rememberPullToRefreshState(),
                            contentPadding = sharedPagePadding,
                            title = null,
                            signedIn = youtubeSignedIn,
                            onSignIn = { overlays.accounts = true },
                            onItemLongPress = { item -> if (item.videoId != null) openMenu(item.toSong()) },
                            onLoadMore = ::loadMoreHome,
                            loadingMore = homeLoadingMore,
                            recentlyPlayedLoading = homeRecentsLoading,
                            leadHero = false,
                        )
                        destination == DesktopDestination.EXPLORE && selectedMoodGenre != null -> Column(Modifier.fillMaxSize()) {
                            MoodGenrePlaylistsScreen(
                                title = selectedMoodGenre!!.title,
                                state = moodGenreShelves,
                                listState = moodGenreListState,
                                onItemClick = { item -> openShelfItem(item, selectedMoodGenre?.title) },
                                onRetry = {
                                    moodGenreShelves = UiState.Loading
                                    moodGenreReloads++
                                },
                                contentPadding = PaddingValues(bottom = sharedPagePadding.calculateBottomPadding()),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        destination == DesktopDestination.EXPLORE -> ExploreScreen(
                            state = exploreState,
                            listState = exploreListState,
                            onCategoryClick = ::openMoodGenre,
                            onRetry = { exploreReloads++ },
                            refreshing = false,
                            onRefresh = { exploreReloads++ },
                            pullState = rememberPullToRefreshState(),
                            contentPadding = sharedPagePadding,
                            showTitle = false,
                        )
                        destination == DesktopDestination.SEARCH -> SearchScreen(
                            query = query,
                            onQueryChange = ::editQuery,
                            filter = searchFilter,
                            // The playing row's indicator, as the phone passes it: the engine's
                            // live state, not the selection a track change publishes behind it.
                            currentSong = playback.song,
                            isPlaying = playback.isPlaying,
                            onFilterChange = {
                                searchFilter = it
                                if (query.isNotBlank()) search()
                            },
                            results = when {
                                searchLoading -> UiState.Loading
                                searchError != null -> UiState.Error(searchError!!)
                                searchCommitted -> UiState.Success(searchRows)
                                else -> null
                            },
                            loadingMore = false,
                            onLoadMore = {},
                            listState = searchListState,
                            scrollResetTrigger = searchScrollReset,
                            focusRequested = searchFocusRequested,
                            onFocusHandled = { searchFocusRequested = false },
                            onSongClick = { songs, index ->
                                songs.getOrNull(index)?.let { song ->
                                    recordSongSearch(song)
                                    playSong(song, source = DesktopQueueSource(DesktopStrings["search", "Search"], PlaybackSourceType.SEARCH))
                                }
                            },
                            onSongLongPress = ::openMenu,
                            onSongSwipe = { song, action ->
                                when (action) {
                                    com.music.raaga.ui.components.SongSwipeAction.PLAY_NEXT -> playNext(song)
                                    com.music.raaga.ui.components.SongSwipeAction.ADD_TO_QUEUE -> addToQueue(song)
                                }
                            },
                            onTopResultPlay = { song ->
                                recordSongSearch(song)
                                playSong(song, source = DesktopQueueSource(DesktopStrings["search", "Search"], PlaybackSourceType.SEARCH))
                            },
                            onTopResultPlaylist = { song ->
                                recordSongSearch(song)
                                playlistTarget = song
                            },
                            onBrowseClick = { item ->
                                recordBrowseSearch(item)
                                openBrowseItem(item)
                            },
                            history = searchHistory,
                            // The typed text leads the list, put there by the keystroke rather than
                            // taken from the response — the page drops it, as the phone's does.
                            suggestions = if (searchTyping && query.isNotBlank()) {
                                listOf(query) +
                                    searchSuggestions.filterNot { it.equals(query, ignoreCase = true) }
                            } else {
                                emptyList()
                            },
                            typeaheadResults = if (searchTyping && query.isNotBlank()) searchTypeahead else emptyList(),
                            onSubmit = ::search,
                            onSuggestionClick = ::runSearch,
                            onHistoryClick = { entity ->
                                // Going back to a recent does not record it again, as on the phone.
                                when (entity.entityType) {
                                    EntityType.TRACK -> playSong(
                                        Song(
                                            videoId = entity.id,
                                            title = entity.title,
                                            artist = entity.subtitle,
                                            thumbnailUrl = entity.artworkUrl,
                                        ),
                                        source = DesktopQueueSource(entity.title, PlaybackSourceType.SEARCH),
                                    )
                                    EntityType.ARTIST -> openArtist(entity.id, entity.title)
                                    EntityType.ALBUM, EntityType.PLAYLIST, EntityType.OTHER -> openBrowseItem(
                                        BrowseItem(
                                            browseId = entity.id,
                                            title = entity.title,
                                            subtitle = entity.subtitle,
                                            thumbnailUrl = entity.artworkUrl,
                                            type = if (entity.entityType == EntityType.ALBUM) BrowseType.ALBUM else BrowseType.PLAYLIST,
                                        ),
                                    )
                                }
                            },
                            onHistoryRemove = DesktopSearchHistory::remove,
                            onHistoryClear = DesktopSearchHistory::clear,
                            onTypeaheadLongPress = ::openMenu,
                            contentPadding = sharedPagePadding,
                            topPadding = 0.dp,
                            showField = false,
                            searchingAddons = searchAddons,
                            addonResults = addonResults,
                            addonHistory = addonSearchHistory,
                            onAddonHistoryClick = { term ->
                                editQuery(term)
                                search()
                            },
                            onAddonHistoryRemove = DesktopAddonSearchHistory::remove,
                            onAddonHistoryClear = DesktopAddonSearchHistory::clear,
                            onLibrarySongClick = { songs, index ->
                                if (searchAddons) {
                                    playSongs(
                                        songs,
                                        index,
                                        source = DesktopQueueSource(
                                            DesktopStrings["search_source_addons", "Addons"],
                                            PlaybackSourceType.BROWSE,
                                            "addons:search",
                                        ),
                                    )
                                } else {
                                    songs.getOrNull(index)?.let { song ->
                                        recordSongSearch(song)
                                        playSong(song, source = DesktopQueueSource(DesktopStrings["search", "Search"], PlaybackSourceType.SEARCH))
                                    }
                                }
                            },
                            sourceSwitcher = {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(
                                        DesktopStrings["search_source_youtube", "YouTube"] to false,
                                        DesktopStrings["search_source_addons", "Addons"] to true,
                                    ).forEach { (label, addons) ->
                                        androidx.compose.material3.FilterChip(
                                            selected = searchAddons == addons,
                                            onClick = {
                                                searchAddons = addons
                                                if (query.isNotBlank()) search()
                                            },
                                            label = { Text(label) },
                                        )
                                    }
                                }
                            },
                        )
                        destination == DesktopDestination.LIBRARY && libraryShowAll != null -> {
                            val shown = libraryShowAll!!
                            val shelf = if (shown.title == SPOTIFY_SHELF) {
                                if (spotifyPlaylists.isEmpty()) shown else HomeShelf(SPOTIFY_SHELF, spotifyShelfItems(spotifyPlaylists))
                            } else {
                                liveLibraryShelf(shown, libraryState, spotifyShelfItems(spotifyPlaylists))
                            }
                            val isPlaylists = shelf.title == PLAYLISTS_SHELF
                            var gridSearchQuery by remember(shelf.title) { mutableStateOf("") }
                            val filteredShelf = remember(shelf, gridSearchQuery) {
                                val q = gridSearchQuery.trim().lowercase()
                                if (q.isBlank()) shelf else {
                                    shelf.copy(items = shelf.items.filter {
                                        it.title.lowercase().contains(q) || it.subtitle.lowercase().contains(q)
                                    })
                                }
                            }
                            Column(Modifier.fillMaxSize()) {
                                spotifyLibraryStatus?.takeIf { libraryShowAll?.title == SPOTIFY_SHELF }?.let { status ->
                                    Text(
                                        status,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DesktopSecondary,
                                        modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 6.dp),
                                    )
                                }
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    DesktopPlaylistSearchBar(
                                        query = gridSearchQuery,
                                        onQueryChange = { gridSearchQuery = it },
                                        totalCount = shelf.items.size,
                                        filteredCount = filteredShelf.items.size,
                                        placeholder = if (isPlaylists) "Search in playlists…" else "Search in ${shelf.title.lowercase()}…",
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    DesktopLibrarySortMenu()
                                }
                                LibraryGridPage(
                                    shelf = filteredShelf,
                                    gridState = libraryGridState,
                                    onItemClick = ::openLibraryItem,
                                    onItemLongPress = { item -> if (item.videoId != null) openMenu(item.toSong()) },
                                    contentPadding = PaddingValues(bottom = sharedPagePadding.calculateBottomPadding()),
                                    modifier = Modifier.weight(1f),
                                    onNewPlaylist = { overlays.playlistDialog = true }
                                        .takeIf { isPlaylists },
                                )
                            }
                        }
                        destination == DesktopDestination.LIKED_SONGS -> {
                            val accountLiked = (libraryState as? UiState.Success)?.data?.likedSongs.orEmpty()
                            val allLikedSongs = remember(accountLiked, history, localSongs, likedIds) {
                                if (accountLiked.isNotEmpty()) {
                                    accountLiked
                                } else {
                                    (history + localSongs).filter { it.videoId in likedIds }.distinctBy { it.videoId }
                                }
                            }
                            DesktopSpotifyTableView(
                                title = "Liked Songs",
                                subtitle = "${activeAccount?.name ?: "Raaga User"} • ${allLikedSongs.size} songs",
                                category = "Playlist",
                                isLikedSongs = true,
                                songs = allLikedSongs,
                                likedIds = likedIds,
                                currentSongId = effectiveSong?.videoId,
                                onPlaySongs = { songs, index ->
                                    playSongs(songs, index, DesktopQueueSource("Liked Songs", PlaybackSourceType.BROWSE))
                                },
                                onShuffle = { songs ->
                                    playSongs(songs.shuffled(), 0, DesktopQueueSource("Liked Songs", PlaybackSourceType.BROWSE))
                                },
                                onToggleLike = ::toggleLike,
                                onAddToPlaylist = { playlistTarget = it },
                                onDownload = ::downloadSong,
                                contentPadding = contentPadding,
                            )
                        }
                        destination == DesktopDestination.LIBRARY -> LibraryScreen(
                            signedIn = youtubeSignedIn,
                            state = libraryState,
                            listState = libraryListState,
                            onShelfItemClick = ::openLibraryItem,
                            onShelfItemLongPress = { item -> if (item.videoId != null) openMenu(item.toSong()) },
                            onNewPlaylist = { overlays.playlistDialog = true },
                            onImportSpotifyPlaylist = { overlays.spotifySync = true },
                            onShowAll = { shelf -> libraryShowAll = shelf },
                            replay = {
                                val cards = remember(replaySummary) { replaySummary.heroCards() }
                                if (!replaySummary.isEmpty && cards.isNotEmpty()) {
                                    Column {
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = PAGE_GUTTER, vertical = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = DesktopStrings["replay", "Wrapped"],
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.W800,
                                                color = Color.White,
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                                if (wrappedYearData != null && !wrappedYearData.summary.isEmpty) {
                                                    DesktopReplayYearButton(
                                                        year = wrappedYearData.year,
                                                        height = 26.dp,
                                                        onOpen = { openAnnualWrappedStory() },
                                                    )
                                                }
                                                Text(
                                                    text = "Open Hub →",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.W700,
                                                    color = WrappedAquaCyan,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(50))
                                                        .clickable { overlays.replay = true }
                                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                                )
                                            }
                                        }
                                        ShelfRow(
                                            modifier = Modifier.padding(vertical = 6.dp),
                                            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            items(cards, key = { it.label }) { card ->
                                                ReplayCreditCard(
                                                    label = card.label,
                                                    value = card.value,
                                                    detail = card.detail,
                                                    artworkUrl = card.artworkUrl,
                                                    holder = replayHolder,
                                                    memberSince = replaySummary.memberSince(),
                                                    onClick = { overlays.replay = true },
                                                    modifier = Modifier.width(300.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                            onSignIn = { overlays.accounts = true },
                            onRetry = ::reloadLibrary,
                            refreshing = false,
                            onRefresh = ::reloadLibrary,
                            pullState = rememberPullToRefreshState(),
                            contentPadding = sharedPagePadding,
                            links = libraryLinks,
                            deviceItems = libraryDeviceItems,
                            showTitle = false,
                            spotifyPlaylists = remember(spotifyPlaylists) { spotifyShelfItems(spotifyPlaylists) },
                        )
                        destination == DesktopDestination.HISTORY -> DesktopHistoryPage(
                            // The account's history when there is one, and what
                            // this computer played when there is not.
                            history = remoteHistory.ifEmpty { history },
                            onSongClick = { playSong(it, source = DesktopQueueSource(DesktopStrings["history", "History"], PlaybackSourceType.HISTORY)) },
                            onPlayAll = { songs, index -> playSongs(songs, index, DesktopQueueSource(DesktopStrings["history", "History"], PlaybackSourceType.HISTORY)) },
                            onShuffle = { songs -> playSongs(songs.shuffled(), 0, DesktopQueueSource(DesktopStrings["history", "History"], PlaybackSourceType.HISTORY)) },
                            onDownload = ::downloadSong,
                            onAddToPlaylist = { playlistTarget = it },
                            downloadedIds = downloads.map(Song::videoId).toSet(),
                            downloadInProgress = downloadInProgress,
                            contentPadding = contentPadding,
                            menu = { song -> songMenu(song) },
                        )
                        destination == DesktopDestination.DOWNLOADS -> Box(Modifier.fillMaxSize()) {
                            DesktopDownloadsPage(
                                downloads = downloads,
                                onSongClick = { playSong(it, source = DesktopQueueSource(DesktopStrings["downloads", "Downloads"], PlaybackSourceType.BROWSE)) },
                                contentPadding = contentPadding,
                                menu = { song -> songMenu(song) },
                            )
                            // Only while there is a queue to look at.
                            if (downloadInProgress.isNotEmpty()) {
                                DesktopActionButton(
                                    "Queue · ${downloadInProgress.size}",
                                    RaagaIcons.Download,
                                    onClick = { overlays.downloadManager = true },
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 28.dp, bottom = 28.dp + contentPadding.calculateBottomPadding()),
                                )
                            }
                        }
                        destination == DesktopDestination.LOCAL_MUSIC -> DesktopLocalMusicPage(
                            songs = localSongs,
                            onSongClick = { playSong(it, source = DesktopQueueSource(DesktopStrings["local_music", "Local Music"], PlaybackSourceType.BROWSE)) },
                            contentPadding = contentPadding,
                            menu = { song -> songMenu(song) },
                        )
                    }
                }
                }

            }
        }
        }
    }

}

@Composable
private fun DesktopMiniEqualizer(
    color: Color = Color.White.copy(alpha = 0.80f),
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "equalizer")
    val bar1 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(420, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "b1",
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.80f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(
            animation = tween(560, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "b2",
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(380, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "b3",
    )

    Row(
        modifier = modifier.size(width = 15.dp, height = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        listOf(bar1, bar2, bar3).forEach { heightFraction ->
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight(heightFraction.coerceIn(0.2f, 1f))
                    .clip(RoundedCornerShape(1.dp))
                    .background(color),
            )
        }
    }
}

@Composable
private fun DesktopTopBar(
    compact: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    wrappedYear: Int? = null,
    onOpenWrappedYear: () -> Unit = {},
    onNavigateHome: () -> Unit,
    onNavigateExplore: () -> Unit,
    onOpenQuickSearch: () -> Unit = {},
    canGoBack: Boolean,
    onBack: () -> Unit,
    accountAvatar: String?,
    onOpenAccounts: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onNavigateHistory: () -> Unit = {},
    availableUpdate: DesktopUpdateChecker.UpdateInfo? = null,
    onOpenUpdate: () -> Unit = {},
    focusSearch: Boolean,
    onSearchFocused: () -> Unit,
) {
    val searchFocusRequester = remember { FocusRequester() }
    LaunchedEffect(focusSearch) {
        if (focusSearch) {
            runCatching { searchFocusRequester.requestFocus() }
            onSearchFocused()
        }
    }

    val titleBarEnabled by DesktopTitleBarSetting.enabled.collectAsState()
    val inlineCaption = DesktopPlatform.drawsOwnWindowFrame && !titleBarEnabled

    DesktopTitleBarDragArea(
        Modifier
            .fillMaxWidth()
            .height(60.dp)
            .background(Color.Black),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(
                    start = if (compact && inlineCaption && DesktopPlatform.isMac) 0.dp else 16.dp,
                    end = if (DesktopPlatform.drawsOwnWindowFrame && !DesktopPlatform.isMac) 8.dp else 16.dp,
                ),
        ) {
            if (compact && inlineCaption && DesktopPlatform.isMac) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .padding(start = 16.dp, end = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    DesktopWindowButtons()
                }
            }

            // 1. LEFT: Raaga Logo & Back Navigation
            Row(
                modifier = Modifier.align(Alignment.CenterStart),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Image(
                    painter = painterResource(Res.drawable.header_icon),
                    contentDescription = "Raaga",
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onNavigateHome,
                        ),
                    contentScale = ContentScale.Fit,
                )
                if (wrappedYear != null) {
                    DesktopReplayYearButton(
                        year = wrappedYear,
                        height = 26.dp,
                        onOpen = onOpenWrappedYear,
                    )
                }
                DesktopToolbarButton(
                    onClick = onBack,
                    enabled = canGoBack,
                    size = 32.dp,
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        DesktopStrings["back", "Back"],
                        tint = if (canGoBack) Color.White else Color.White.copy(alpha = 0.35f),
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            // 2. CENTER: Home Circular Button & Pill Search Input
            Row(
                modifier = Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Circular Home button (Spotify style)
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1F1F1F))
                        .specularRim(CircleShape, strength = 0.38f)
                        .pointerGlow(CircleShape, radius = 56.dp, strength = 0.08f)
                        .clickable(onClick = onNavigateHome),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        RaagaIcons.Home,
                        contentDescription = DesktopStrings["home", "Home"],
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }

                Spacer(Modifier.width(10.dp))

                // Centered Pill Search Input "What do you want to play?"
                val searchPillShape = RoundedCornerShape(percent = 50)
                var searchFocused by remember { mutableStateOf(false) }

                Box(
                    modifier = Modifier
                        .widthIn(min = 280.dp, max = 500.dp)
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(searchPillShape)
                        .background(Color(0xFF1F1F1F))
                        .specularRim(searchPillShape, strength = if (searchFocused) 0.55f else 0.32f)
                        .pointerGlow(searchPillShape, radius = 140.dp, strength = 0.06f)
                        .border(
                            width = 1.dp,
                            color = if (searchFocused) Color.White else Color.Transparent,
                            shape = searchPillShape,
                        )
                        .clickable { searchFocusRequester.requestFocus() }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = RaagaIcons.Search,
                            contentDescription = "Search",
                            tint = Color.White.copy(alpha = if (searchFocused) 0.95f else 0.65f),
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text(
                                    text = "What do you want to play?",
                                    color = Color.White.copy(alpha = 0.45f),
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = onQueryChange,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocusRequester)
                                    .trackTypingFocus()
                                    .onFocusChanged { searchFocused = it.isFocused }
                                    .onPreviewKeyEvent { event ->
                                        if (event.type == KeyEventType.KeyDown && event.key == Key.Enter) {
                                            onSearch()
                                            true
                                        } else {
                                            false
                                        }
                                    },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = Color.White,
                                    fontSize = 14.sp,
                                ),
                                cursorBrush = SolidColor(Color.White),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        val quickHint = remember { if (DesktopPlatform.isMac) "Cmd+K" else "Ctrl+K" }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenQuickSearch)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = quickHint,
                                color = Color.White.copy(alpha = 0.65f),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .desktopHoverWash()
                                .clickable(onClick = onNavigateExplore),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = RaagaIcons.Explore,
                                contentDescription = "Explore",
                                tint = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            // 3. RIGHT: Notification, User Avatar & Window Controls
            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                var profileMenuOpen by remember { mutableStateOf(false) }
                var updatesFlyoutOpen by remember { mutableStateOf(false) }

                // Notifications Bell & "Your Updates" Flyout
                Box {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1F1F1F))
                            .clickable { updatesFlyoutOpen = !updatesFlyoutOpen },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = RaagaIcons.Clock,
                            contentDescription = "Notifications",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(18.dp),
                        )
                        if (availableUpdate != null) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(DesktopSettingsGreen),
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = updatesFlyoutOpen,
                        onDismissRequest = { updatesFlyoutOpen = false },
                        modifier = Modifier
                            .width(260.dp)
                            .background(Color(0xFF282828)),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Your Updates",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(4.dp))
                            if (availableUpdate != null) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(DesktopSettingsGreen.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = null,
                                        tint = DesktopSettingsGreen,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                Text(
                                    text = "Raaga v${availableUpdate.version} is out",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Tap below to review release notes and install the update.",
                                    color = Color.White.copy(alpha = 0.65f),
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                )
                                Button(
                                    onClick = {
                                        updatesFlyoutOpen = false
                                        onOpenUpdate()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = DesktopSettingsGreen),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("View Update", color = Color.Black, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF333333)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                                Text(
                                    text = "You're all caught up",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "No new desktop updates right now. Running v${DesktopUpdateChecker.currentVersion}.",
                                    color = Color.White.copy(alpha = 0.65f),
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                )
                            }
                        }
                    }
                }

                // User Avatar Button & Profile Dropdown Menu
                Box {
                    DesktopAccountButton(
                        avatar = accountAvatar,
                        onClick = { profileMenuOpen = !profileMenuOpen },
                    )

                    DropdownMenu(
                        expanded = profileMenuOpen,
                        onDismissRequest = { profileMenuOpen = false },
                        modifier = Modifier
                            .width(200.dp)
                            .background(Color(0xFF282828)),
                    ) {
                        DropdownMenuItem(
                            text = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Account", color = Color.White, fontSize = 13.5.sp)
                                    Icon(
                                        Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.70f),
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            },
                            onClick = {
                                profileMenuOpen = false
                                onOpenAccounts()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Profile", color = Color.White, fontSize = 13.5.sp) },
                            onClick = {
                                profileMenuOpen = false
                                onOpenAccounts()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Recents", color = Color.White, fontSize = 13.5.sp) },
                            onClick = {
                                profileMenuOpen = false
                                onNavigateHistory()
                            },
                        )
                        DropdownMenuItem(
                            text = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Support", color = Color.White, fontSize = 13.5.sp)
                                    Icon(
                                        Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.70f),
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            },
                            onClick = {
                                profileMenuOpen = false
                                DesktopExternalLinks.open("https://github.com/Astrionix/RaagaX/issues")
                            },
                        )
                        DropdownMenuItem(
                            text = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Download", color = Color.White, fontSize = 13.5.sp)
                                    Icon(
                                        Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.70f),
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            },
                            onClick = {
                                profileMenuOpen = false
                                DesktopExternalLinks.open("https://raaga.me")
                            },
                        )
                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.12f),
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                        DropdownMenuItem(
                            text = { Text("Settings", color = Color.White, fontSize = 13.5.sp) },
                            onClick = {
                                profileMenuOpen = false
                                onOpenSettings()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Log out", color = Color.White, fontSize = 13.5.sp) },
                            onClick = {
                                profileMenuOpen = false
                                onOpenAccounts()
                            },
                        )
                    }
                }

                if (DesktopPlatform.drawsOwnWindowFrame && !DesktopPlatform.isMac) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier
                            .width(1.dp)
                            .height(18.dp)
                            .background(Color.White.copy(alpha = 0.12f)),
                    )
                    Spacer(Modifier.width(4.dp))
                    DesktopWindowButtons()
                }
            }
        }
    }
}

@Composable
internal fun DesktopToolbarButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    size: Dp = 36.dp,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .desktopHoverWash()
            .clickable(
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DesktopSidebar(
    destination: DesktopDestination,
    settingsOpen: Boolean,
    collapsed: Boolean = false,
    onToggleCollapsed: () -> Unit = {},
    accountPlaylists: List<ShelfItem>,
    localPlaylists: List<DesktopPlaylist>,
    openedCollectionId: String?,
    likedCount: Int,
    wrappedOpen: Boolean = false,
    wrappedMinutes: Long = 0L,
    onOpenWrapped: () -> Unit = {},
    onDestinationSelected: (DesktopDestination) -> Unit,
    onOpenAccountPlaylist: (ShelfItem) -> Unit,
    onOpenLocalPlaylist: (DesktopPlaylist) -> Unit,
    onCreatePlaylist: () -> Unit = {},
    onOpenSettings: () -> Unit,
) {
    var selectedFilter by remember { mutableStateOf<String?>(null) }
    var sidebarSearchOpen by remember { mutableStateOf(false) }
    var sidebarSearchQuery by remember { mutableStateOf("") }
    var sortAlphabetical by remember { mutableStateOf(false) }

    val filteredAccountPlaylists = remember(accountPlaylists, sidebarSearchQuery, sortAlphabetical) {
        val q = sidebarSearchQuery.trim().lowercase()
        val base = if (q.isBlank()) accountPlaylists else {
            accountPlaylists.filter { it.title.lowercase().contains(q) }
        }
        if (sortAlphabetical) base.sortedBy { it.title.lowercase() } else base
    }
    val filteredLocalPlaylists = remember(localPlaylists, sidebarSearchQuery, sortAlphabetical) {
        val q = sidebarSearchQuery.trim().lowercase()
        val base = if (q.isBlank()) localPlaylists else {
            localPlaylists.filter { it.title.lowercase().contains(q) }
        }
        if (sortAlphabetical) base.sortedBy { it.title.lowercase() } else base
    }
    val showLikedInSidebar = remember(sidebarSearchQuery) {
        val q = sidebarSearchQuery.trim().lowercase()
        q.isBlank() || "liked songs".contains(q)
    }
    val showWrappedInSidebar = remember(sidebarSearchQuery) {
        val q = sidebarSearchQuery.trim().lowercase()
        q.isBlank() || "wrapped".contains(q) || "replay".contains(q)
    }
    val showLocalMusicInSidebar = remember(sidebarSearchQuery) {
        val q = sidebarSearchQuery.trim().lowercase()
        q.isBlank() || "local music".contains(q)
    }

    val sidebarShape = RoundedCornerShape(16.dp)
    val sidebarWidth by animateDpAsState(
        targetValue = if (collapsed) 74.dp else 276.dp,
        animationSpec = spring(stiffness = 420f, dampingRatio = 0.86f),
        label = "sidebarWidth",
    )
    val haze = LocalDesktopHaze.current
    val ambientBackdropOn by DesktopAppearanceSettings.ambientBackdrop.collectAsState()
    val glassEnabled = !DesktopAppearanceSettings.reduceDynamicBlur.collectAsState().value && ambientBackdropOn

    Box(
        modifier = Modifier
            .width(sidebarWidth)
            .fillMaxHeight(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(sidebarShape)
                .then(
                    if (glassEnabled && haze != null) {
                        Modifier.hazeEffect(
                            state = haze,
                            style = HazeStyle(
                                backgroundColor = Color(0xFF121216),
                                tint = HazeTint(Color(0xFF121216).copy(alpha = 0.78f)),
                                blurRadius = 24.dp,
                            ),
                        )
                    } else {
                        Modifier.background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF17171D), Color(0xFF121216)),
                            ),
                        )
                    },
                )
                .border(
                    width = 0.9.dp,
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.05f)),
                    ),
                    shape = sidebarShape,
                )
                .specularRim(sidebarShape, strength = 0.42f)
                .pointerGlow(sidebarShape, radius = 240.dp, strength = 0.10f),
        ) {
            if (collapsed) {
                // Collapsed Rail
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 12.dp, horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .desktopHoverWash()
                            .clickable(onClick = onToggleCollapsed),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = RaagaIcons.Library,
                            contentDescription = "Expand Your Library",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .desktopHoverWash()
                            .clickable(onClick = onCreatePlaylist),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = RaagaIcons.Plus,
                            contentDescription = "Create playlist",
                            tint = Color.White.copy(alpha = 0.70f),
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    val collapsedScrollState = rememberLazyListState()
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        LazyColumn(
                            state = collapsedScrollState,
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            item(key = "col:liked_songs") {
                                val isLikedSelected = destination == DesktopDestination.LIKED_SONGS
                                TooltipArea(
                                    tooltip = {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = Color(0xFF282828),
                                            shadowElevation = 4.dp,
                                        ) {
                                            Text(
                                                text = "Liked Songs • $likedCount songs",
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    },
                                    delayMillis = 300,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(Color(0xFF450AF5), Color(0xFF8E8EE5)),
                                                )
                                            )
                                            .then(
                                                if (isLikedSelected) Modifier.border(1.5.dp, Color.White, RoundedCornerShape(4.dp))
                                                else Modifier
                                            )
                                            .clickable { onDestinationSelected(DesktopDestination.LIKED_SONGS) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = RaagaIcons.HeartFilled,
                                            contentDescription = "Liked Songs",
                                            tint = Color.White,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                            }

                            item(key = "col:wrapped") {
                                TooltipArea(
                                    tooltip = {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = Color(0xFF282828),
                                            shadowElevation = 4.dp,
                                        ) {
                                            Text(
                                                text = if (wrappedMinutes > 0L) "Wrapped • ${grouped(wrappedMinutes)} min" else "Wrapped",
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    },
                                    delayMillis = 300,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(
                                                        Color(0xFFC6F5B3),
                                                        Color(0xFF9DF0F6),
                                                        Color(0xFFC4A7FF),
                                                        Color(0xFFFBA299),
                                                    ),
                                                ),
                                            )
                                            .then(
                                                if (wrappedOpen) Modifier.border(1.5.dp, Color.White, RoundedCornerShape(4.dp))
                                                else Modifier
                                            )
                                            .clickable(onClick = onOpenWrapped),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoAwesome,
                                            contentDescription = "Wrapped",
                                            tint = Color(0xFF141416),
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                            }

                            items(accountPlaylists, key = { "col-acc:${it.browseId}" }) { item ->
                                val isSelected = openedCollectionId == item.browseId
                                TooltipArea(
                                    tooltip = {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = Color(0xFF282828),
                                            shadowElevation = 4.dp,
                                        ) {
                                            Text(
                                                text = item.title,
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    },
                                    delayMillis = 300,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .then(
                                                if (isSelected) Modifier.border(1.5.dp, Color(0xFF1DB954), RoundedCornerShape(4.dp))
                                                else Modifier
                                            )
                                            .clickable { onOpenAccountPlaylist(item) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        DesktopArtwork(
                                            url = item.thumbnailUrl,
                                            modifier = Modifier.fillMaxSize(),
                                            px = 96,
                                        )
                                    }
                                }
                            }

                            items(localPlaylists, key = { "col-loc:${it.id}" }) { playlist ->
                                val isSelected = openedCollectionId == playlist.id
                                TooltipArea(
                                    tooltip = {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = Color(0xFF282828),
                                            shadowElevation = 4.dp,
                                        ) {
                                            Text(
                                                text = playlist.title,
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    },
                                    delayMillis = 300,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFF282828))
                                            .then(
                                                if (isSelected) Modifier.border(1.5.dp, Color(0xFF1DB954), RoundedCornerShape(4.dp))
                                                else Modifier
                                            )
                                            .clickable { onOpenLocalPlaylist(playlist) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.PlaylistPlay,
                                            contentDescription = playlist.title,
                                            tint = if (isSelected) Color(0xFF1DB954) else Color.White.copy(alpha = 0.7f),
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                            }

                            item(key = "col:local_music") {
                                val isLocalSelected = destination == DesktopDestination.LOCAL_MUSIC
                                TooltipArea(
                                    tooltip = {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = Color(0xFF282828),
                                            shadowElevation = 4.dp,
                                        ) {
                                            Text(
                                                text = "Local Music",
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    },
                                    delayMillis = 300,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFF282828))
                                            .then(
                                                if (isLocalSelected) Modifier.border(1.5.dp, Color(0xFF1DB954), RoundedCornerShape(4.dp))
                                                else Modifier
                                            )
                                            .clickable { onDestinationSelected(DesktopDestination.LOCAL_MUSIC) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.Folder,
                                            contentDescription = "Local Music",
                                            tint = if (isLocalSelected) Color(0xFF1DB954) else Color.White.copy(alpha = 0.7f),
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                            }

                            item(key = "col:downloads") {
                                val isDownSelected = destination == DesktopDestination.DOWNLOADS
                                TooltipArea(
                                    tooltip = {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = Color(0xFF282828),
                                            shadowElevation = 4.dp,
                                        ) {
                                            Text(
                                                text = "Downloads",
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    },
                                    delayMillis = 300,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFF282828))
                                            .then(
                                                if (isDownSelected) Modifier.border(1.5.dp, Color(0xFF1DB954), RoundedCornerShape(4.dp))
                                                else Modifier
                                            )
                                            .clickable { onDestinationSelected(DesktopDestination.DOWNLOADS) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.Download,
                                            contentDescription = "Downloads",
                                            tint = if (isDownSelected) Color(0xFF1DB954) else Color.White.copy(alpha = 0.7f),
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                            }
                        }

                        VerticalScrollbar(
                            adapter = rememberScrollbarAdapter(collapsedScrollState),
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                            style = defaultScrollbarStyle().copy(
                                unhoverColor = Color.White.copy(alpha = 0.12f),
                                hoverColor = Color.White.copy(alpha = 0.35f),
                                thickness = 3.dp,
                            ),
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    TooltipArea(
                        tooltip = {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = Color(0xFF282828),
                                shadowElevation = 4.dp,
                            ) {
                                Text(
                                    text = "Settings",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        },
                        delayMillis = 300,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .desktopHoverWash()
                                .clickable(onClick = onOpenSettings),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Settings",
                                tint = if (settingsOpen) Color(0xFF1DB954) else Color.White.copy(alpha = 0.70f),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    TooltipArea(
                        tooltip = {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = Color(0xFF282828),
                                shadowElevation = 4.dp,
                            ) {
                                Text(
                                    text = "Discord Community",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        },
                        delayMillis = 300,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .desktopHoverWash()
                                .clickable { DesktopExternalLinks.open("https://discord.gg/yGV2HqhSk") },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = RaagaIcons.Discord,
                                contentDescription = "Discord Community",
                                tint = Color(0xFF5865F2),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            } else {
                // Expanded "Your Library" Panel
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 10.dp, bottom = 10.dp, start = 6.dp, end = 6.dp),
                ) {
                    // 1. Header Row (Library title at start, action buttons at end)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .desktopHoverWash()
                                .clickable(onClick = onToggleCollapsed)
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = RaagaIcons.Library,
                                contentDescription = "Collapse Your Library",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Your Library",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .desktopHoverWash()
                                .clickable(onClick = onCreatePlaylist),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = RaagaIcons.Plus,
                                contentDescription = "Create playlist",
                                tint = Color.White.copy(alpha = 0.70f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .desktopHoverWash()
                                .clickable(onClick = onToggleCollapsed),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Collapse",
                                tint = Color.White.copy(alpha = 0.70f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // 2. Filter Chips Row (aligned to start at 8dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val playlistsActive = selectedFilter == "Playlists"
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(percent = 50))
                                .background(if (playlistsActive) Color.White else Color(0xFF282828))
                                .clickable { selectedFilter = if (playlistsActive) null else "Playlists" }
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Playlists",
                                color = if (playlistsActive) Color.Black else Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }

                        val artistsActive = selectedFilter == "Artists"
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(percent = 50))
                                .background(if (artistsActive) Color.White else Color(0xFF282828))
                                .clickable { selectedFilter = if (artistsActive) null else "Artists" }
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Artists",
                                color = if (artistsActive) Color.Black else Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // 3. Search & Recents Sort Row
                    if (sidebarSearchOpen) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp)
                                .height(34.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF282828))
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = RaagaIcons.Search,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.60f),
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            BasicTextField(
                                value = sidebarSearchQuery,
                                onValueChange = { sidebarSearchQuery = it },
                                modifier = Modifier.weight(1f).trackTypingFocus(),
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    color = Color.White,
                                    fontSize = 12.sp,
                                ),
                                cursorBrush = SolidColor(Color.White),
                                decorationBox = { inner ->
                                    if (sidebarSearchQuery.isEmpty()) {
                                        Text(
                                            text = "Search in playlists…",
                                            color = Color.White.copy(alpha = 0.40f),
                                            fontSize = 12.sp,
                                        )
                                    }
                                    inner()
                                },
                            )
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .desktopHoverWash()
                                    .clickable {
                                        if (sidebarSearchQuery.isNotEmpty()) {
                                            sidebarSearchQuery = ""
                                        } else {
                                            sidebarSearchOpen = false
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close",
                                    tint = Color.White.copy(alpha = 0.70f),
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .desktopHoverWash()
                                    .clickable { sidebarSearchOpen = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = RaagaIcons.Search,
                                    contentDescription = "Search in playlists",
                                    tint = Color.White.copy(alpha = 0.70f),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .desktopHoverWash()
                                    .clickable { sortAlphabetical = !sortAlphabetical }
                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (sortAlphabetical) "A–Z" else "Recents",
                                    color = Color.White.copy(alpha = 0.70f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Rounded.Sort,
                                    contentDescription = "Sort",
                                    tint = Color.White.copy(alpha = 0.70f),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    // 4. Scrollable Library List with spring-animated floating SidebarPlate
                    val expandedScrollState = rememberLazyListState()
                    val activeSidebarKey = when {
                        wrappedOpen -> "wrapped"
                        destination == DesktopDestination.LIKED_SONGS -> "liked"
                        openedCollectionId != null -> "col:$openedCollectionId"
                        destination == DesktopDestination.LOCAL_MUSIC -> "local_music"
                        destination == DesktopDestination.DOWNLOADS -> "downloads"
                        else -> null
                    }
                    val sidebarPlate = rememberDesktopSidebarPlate(activeSidebarKey)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        LazyColumn(
                            state = expandedScrollState,
                            modifier = Modifier
                                .fillMaxSize()
                                .drawSidebarPlate(sidebarPlate, cornerRadius = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            // Pinned Liked Songs item
                            if (selectedFilter != "Artists" && showLikedInSidebar) {
                                item(key = "pinned:liked_songs") {
                                    val isLikedSelected = destination == DesktopDestination.LIKED_SONGS
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .markSidebarPlate(sidebarPlate, "liked")
                                            .clip(RoundedCornerShape(10.dp))
                                            .desktopHoverWash()
                                            .clickable { onDestinationSelected(DesktopDestination.LIKED_SONGS) }
                                            .padding(horizontal = 2.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .padding(start = 6.dp)
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(
                                                    Brush.linearGradient(
                                                        listOf(Color(0xFF450AF5), Color(0xFF8E8EE5)),
                                                    )
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = RaagaIcons.HeartFilled,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 6.dp),
                                            verticalArrangement = Arrangement.Center,
                                        ) {
                                            Text(
                                                text = "Liked Songs",
                                                color = if (isLikedSelected) Color(0xFF1DB954) else Color.White,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Spacer(Modifier.height(3.dp))
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = RaagaIcons.Pin,
                                                    contentDescription = "Pinned",
                                                    tint = Color(0xFF1DB954),
                                                    modifier = Modifier.size(11.dp),
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    text = "Playlist • $likedCount songs",
                                                    color = Color.White.copy(alpha = 0.60f),
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Wrapped Hub item
                            if (showWrappedInSidebar) {
                                item(key = "pinned:wrapped") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .markSidebarPlate(sidebarPlate, "wrapped")
                                            .clip(RoundedCornerShape(10.dp))
                                            .desktopHoverWash()
                                            .clickable(onClick = onOpenWrapped)
                                            .padding(horizontal = 2.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .padding(start = 6.dp)
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(
                                                    Brush.linearGradient(
                                                        listOf(
                                                            Color(0xFFC6F5B3),
                                                            Color(0xFF9DF0F6),
                                                            Color(0xFFC4A7FF),
                                                            Color(0xFFFBA299),
                                                        ),
                                                    ),
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.AutoAwesome,
                                                contentDescription = null,
                                                tint = Color(0xFF141416),
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 6.dp),
                                            verticalArrangement = Arrangement.Center,
                                        ) {
                                            Text(
                                                text = DesktopStrings["replay", "Wrapped"],
                                                color = if (wrappedOpen) Color(0xFF1DB954) else Color.White,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Spacer(Modifier.height(3.dp))
                                            Text(
                                                text = if (wrappedMinutes > 0L) {
                                                    "${grouped(wrappedMinutes)} min listened"
                                                } else {
                                                    "Your listening story"
                                                },
                                                color = Color.White.copy(alpha = 0.60f),
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }

                            // Playlists
                            if (selectedFilter != "Artists") {
                                items(filteredAccountPlaylists, key = { "account:${it.browseId}" }) { playlist ->
                                    val isSelected = openedCollectionId == playlist.browseId
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .markSidebarPlate(sidebarPlate, "col:${playlist.browseId}")
                                            .clip(RoundedCornerShape(10.dp))
                                            .desktopHoverWash()
                                            .clickable { onOpenAccountPlaylist(playlist) }
                                            .padding(horizontal = 2.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .padding(start = 6.dp)
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(Color(0xFF282828)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (playlist.thumbnailUrl != null) {
                                                DesktopArtwork(playlist.thumbnailUrl, Modifier.fillMaxSize(), px = 96)
                                            } else {
                                                Icon(
                                                    Icons.AutoMirrored.Rounded.PlaylistPlay,
                                                    null,
                                                    tint = Color.White.copy(alpha = 0.7f),
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 6.dp),
                                            verticalArrangement = Arrangement.Center,
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = playlist.title,
                                                    color = if (isSelected) Color(0xFF1DB954) else Color.White,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 13.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false),
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                SourceBadge(
                                                    if (playlist.browseId?.startsWith(SPOTIFY_PAGE_PREFIX) == true) {
                                                        SharedRes.drawable.spotify_logo
                                                    } else {
                                                        SharedRes.drawable.ic_youtube_music
                                                    },
                                                    size = 13.dp,
                                                )
                                            }
                                            Spacer(Modifier.height(3.dp))
                                            Text(
                                                text = if (playlist.browseId?.startsWith(SPOTIFY_PAGE_PREFIX) == true) {
                                                    "Playlist • Spotify"
                                                } else {
                                                    "Playlist • Raaga"
                                                },
                                                color = Color.White.copy(alpha = 0.60f),
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                                items(filteredLocalPlaylists, key = { "local:${it.id}" }) { playlist ->
                                    val isSelected = openedCollectionId == playlist.id
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .markSidebarPlate(sidebarPlate, "col:${playlist.id}")
                                            .clip(RoundedCornerShape(10.dp))
                                            .desktopHoverWash()
                                            .clickable { onOpenLocalPlaylist(playlist) }
                                            .padding(horizontal = 2.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .padding(start = 6.dp)
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(Color(0xFF282828)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.PlaylistPlay,
                                                null,
                                                tint = if (isSelected) Color(0xFF1DB954) else Color.White.copy(alpha = 0.7f),
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 6.dp),
                                            verticalArrangement = Arrangement.Center,
                                        ) {
                                            Text(
                                                text = playlist.title,
                                                color = if (isSelected) Color(0xFF1DB954) else Color.White,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Spacer(Modifier.height(3.dp))
                                            Text(
                                                text = "Playlist • Custom",
                                                color = Color.White.copy(alpha = 0.60f),
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }

                            // Local music item
                            if (showLocalMusicInSidebar) {
                                item(key = "local_music") {
                                    val isSelected = destination == DesktopDestination.LOCAL_MUSIC
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .markSidebarPlate(sidebarPlate, "local_music")
                                            .clip(RoundedCornerShape(10.dp))
                                            .desktopHoverWash()
                                            .clickable { onDestinationSelected(DesktopDestination.LOCAL_MUSIC) }
                                            .padding(horizontal = 2.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .padding(start = 6.dp)
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(Color(0xFF282828)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                Icons.Rounded.Folder,
                                                null,
                                                tint = if (isSelected) Color(0xFF1DB954) else Color.White.copy(alpha = 0.7f),
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 6.dp),
                                            verticalArrangement = Arrangement.Center,
                                        ) {
                                            Text(
                                                text = "Local Music",
                                                color = if (isSelected) Color(0xFF1DB954) else Color.White,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Spacer(Modifier.height(3.dp))
                                            Text(
                                                text = "Folder • Files",
                                                color = Color.White.copy(alpha = 0.60f),
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }

                            // Downloads item
                            if (sidebarSearchQuery.isBlank() || "downloads".contains(sidebarSearchQuery.trim().lowercase()) || "offline music".contains(sidebarSearchQuery.trim().lowercase())) {
                                item(key = "downloads") {
                                    val isSelected = destination == DesktopDestination.DOWNLOADS
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .markSidebarPlate(sidebarPlate, "downloads")
                                            .clip(RoundedCornerShape(10.dp))
                                            .desktopHoverWash()
                                            .clickable { onDestinationSelected(DesktopDestination.DOWNLOADS) }
                                            .padding(horizontal = 2.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .padding(start = 6.dp)
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(Color(0xFF282828)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                Icons.Rounded.Download,
                                                null,
                                                tint = if (isSelected) Color(0xFF1DB954) else Color.White.copy(alpha = 0.7f),
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 6.dp),
                                            verticalArrangement = Arrangement.Center,
                                        ) {
                                            Text(
                                                text = "Downloads",
                                                color = if (isSelected) Color(0xFF1DB954) else Color.White,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Spacer(Modifier.height(3.dp))
                                            Text(
                                                text = "Offline Music",
                                                color = Color.White.copy(alpha = 0.60f),
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }

                            // Empty search state
                            if (sidebarSearchQuery.isNotBlank() &&
                                filteredAccountPlaylists.isEmpty() &&
                                filteredLocalPlaylists.isEmpty() &&
                                !showLikedInSidebar &&
                                !showWrappedInSidebar &&
                                !showLocalMusicInSidebar &&
                                !"downloads".contains(sidebarSearchQuery.trim().lowercase())
                            ) {
                                item(key = "sidebar:empty_search") {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "No playlists found",
                                            color = Color.White.copy(alpha = 0.50f),
                                            fontSize = 12.5.sp,
                                        )
                                    }
                                }
                            }
                        }

                        VerticalScrollbar(
                            adapter = rememberScrollbarAdapter(expandedScrollState),
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                            style = defaultScrollbarStyle().copy(
                                unhoverColor = Color.White.copy(alpha = 0.12f),
                                hoverColor = Color.White.copy(alpha = 0.35f),
                                thickness = 3.dp,
                            ),
                        )
                    }

                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 6.dp),
                        color = Color.White.copy(alpha = 0.08f),
                        thickness = 0.5.dp,
                    )
                    Spacer(Modifier.height(6.dp))

                    // 5. Bottom Row: Settings & Discord (aligned to 8dp start and 2dp end)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .desktopHoverWash()
                                .clickable { onOpenSettings() }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Rounded.Settings,
                                contentDescription = "Settings",
                                tint = if (settingsOpen) Color(0xFF1DB954) else Color.White.copy(alpha = 0.70f),
                                modifier = Modifier.size(19.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Settings",
                                color = if (settingsOpen) Color(0xFF1DB954) else Color.White.copy(alpha = 0.75f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .desktopHoverWash()
                                .clickable { DesktopExternalLinks.open("https://discord.gg/yGV2HqhSk") },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                RaagaIcons.Discord,
                                contentDescription = "Discord Community",
                                tint = Color(0xFF5865F2),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopSidebarItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val itemShape = RoundedCornerShape(8.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clip(itemShape)
            .background(if (selected) Color.White.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) Color(0xFF1DB954) else Color.White.copy(alpha = 0.65f),
            modifier = Modifier.size(19.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            color = if (selected) Color(0xFF1DB954) else Color.White.copy(alpha = 0.78f),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DesktopPlayerBar(
    song: Song?,
    isPlaying: Boolean,
    isLoading: Boolean,
    previousEnabled: Boolean,
    progress: Float,
    durationMs: Long,
    positionMs: Long,
    volume: Float,
    shuffle: Boolean,
    repeatMode: DesktopRepeatMode,
    isLiked: Boolean,
    onToggleLike: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onShuffleChange: (Boolean) -> Unit,
    onRepeatModeChange: (DesktopRepeatMode) -> Unit,
    onSeek: (Float) -> Unit,
    onVolumeChange: (Float) -> Unit,
    sidePanel: DesktopSidePanel?,
    onToggleSidePanel: (DesktopSidePanel) -> Unit,
    onOpenAudioOutput: () -> Unit,
    soundOutputOpen: Boolean = false,
    onOutputButtonPositioned: (Offset) -> Unit = {},
    immersiveLyricsOpen: Boolean = false,
    onToggleImmersiveLyrics: () -> Unit = {},
    activeRemoteDevice: String?,
    onOpenNowPlayingSheet: () -> Unit,
    isExpanded: Boolean = false,
    onToggleExpand: () -> Unit = {},
) {
    val currentProgress by rememberUpdatedState(progress)
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    var pendingSeekFraction by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(pendingSeekFraction, positionMs, durationMs) {
        val target = pendingSeekFraction ?: return@LaunchedEffect
        if (durationMs <= 0L) {
            pendingSeekFraction = null
            return@LaunchedEffect
        }
        val targetMs = (target * durationMs.toFloat()).toLong()
        if (kotlin.math.abs(positionMs - targetMs) < 1200L) {
            pendingSeekFraction = null
        }
    }

    LaunchedEffect(pendingSeekFraction) {
        if (pendingSeekFraction != null) {
            delay(2000L)
            pendingSeekFraction = null
        }
    }

    LaunchedEffect(song?.videoId) {
        scrubFraction = null
        pendingSeekFraction = null
    }

    val displayFraction = scrubFraction ?: pendingSeekFraction ?: currentProgress
    val displayPositionMs = scrubFraction?.let { (it * durationMs.toFloat()).toLong() }
        ?: pendingSeekFraction?.let { (it * durationMs.toFloat()).toLong() }
        ?: positionMs

    val pillShape = RoundedCornerShape(20.dp)
    val haze = LocalDesktopHaze.current
    val ambientBackdropOn by DesktopAppearanceSettings.ambientBackdrop.collectAsState()
    val glassEnabled = !DesktopAppearanceSettings.reduceDynamicBlur.collectAsState().value && ambientBackdropOn
    val hideVolumeBar by DesktopAppearanceSettings.hideVolumeBar.collectAsState()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        val barWidth = maxWidth
        val showInlineVolume = !hideVolumeBar && barWidth >= 900.dp
        val compactBar = barWidth < 680.dp
        val controlGap = if (compactBar) 6.dp else 14.dp

        Box(
            modifier = Modifier
                .widthIn(max = 940.dp)
                .fillMaxWidth()
                .height(70.dp)
                .clip(pillShape)
                .then(
                    if (glassEnabled && haze != null) {
                        Modifier.hazeEffect(
                            state = haze,
                            style = HazeStyle(
                                backgroundColor = Color(0xFF151519),
                                tint = HazeTint(Color(0xFF151519).copy(alpha = 0.78f)),
                                blurRadius = 26.dp,
                            ),
                        )
                    } else {
                        Modifier.background(
                            Brush.verticalGradient(
                                listOf(Color(0xF21B1B22), Color(0xEC121217)),
                            ),
                        )
                    },
                )
                .border(
                    width = 0.9.dp,
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.06f)),
                    ),
                    shape = pillShape,
                )
                .specularRim(pillShape, strength = 0.52f)
                .pointerGlow(pillShape, radius = 220.dp, strength = 0.14f),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (compactBar) 12.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
            // 1. LEFT SECTION: Track Info & Heart Button
            Row(
                modifier = Modifier
                    .weight(0.95f)
                    .heightIn(max = 52.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (song != null) {
                    val isMixingBar by DesktopPlayerSettings.smartMixInProgress.collectAsState()
                    val reduceMotionBar by DesktopPlayerSettings.reduceAnimation.collectAsState()
                    val coverHover = remember { MutableInteractionSource() }
                    val coverHovered by coverHover.collectIsHoveredAsState()
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .hoverable(coverHover)
                            .clickable(onClick = onToggleExpand),
                    ) {
                        DesktopArtwork(
                            url = song.thumbnailUrl,
                            modifier = Modifier.fillMaxSize(),
                            px = ROW_ART_PX,
                        )
                        DesktopCoverMeltOverlay(
                            url = song.thumbnailUrl.artworkAt(ROW_ART_PX),
                            maxPx = ROW_ART_PX,
                            mixing = isMixingBar,
                            crossfadeSeconds = DesktopPlayerSettings.crossfadeSeconds,
                            reducedMotion = reduceMotionBar,
                            modifier = Modifier.fillMaxSize(),
                        )
                        androidx.compose.animation.AnimatedVisibility(
                            visible = coverHovered,
                            enter = fadeIn(tween(140)),
                            exit = fadeOut(tween(140)),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.48f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (isExpanded) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                    contentDescription = if (isExpanded) "Collapse player" else "Expand player",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 4.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = song.title,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable(onClick = onOpenNowPlayingSheet),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = song.artist,
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!compactBar) {
                        IconButton(
                            onClick = onToggleLike,
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(
                                imageVector = if (isLiked) RaagaIcons.HeartFilled else RaagaIcons.Heart,
                                contentDescription = if (isLiked) "Liked" else "Like",
                                tint = if (isLiked) Color(0xFF1DB954) else Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.06f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(Res.drawable.ic_logo),
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.62f),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Pick something to play",
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 2. CENTER SECTION: Transport Controls & Scrubber
            Column(
                modifier = Modifier
                    .weight(if (compactBar) 1.0f else 1.15f)
                    .widthIn(min = if (compactBar) 190.dp else 240.dp, max = 440.dp)
                    .padding(horizontal = if (compactBar) 6.dp else 10.dp)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                // Controls Row
                Row(
                    horizontalArrangement = Arrangement.spacedBy(controlGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!compactBar) {
                        // Shuffle Button
                        IconButton(
                            onClick = { onShuffleChange(!shuffle) },
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(
                                imageVector = RaagaIcons.Shuffle,
                                contentDescription = "Shuffle",
                                tint = if (shuffle) Color(0xFF1DB954) else Color.White.copy(alpha = 0.60f),
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }

                    // Previous Button
                    IconButton(
                        onClick = onPrevious,
                        enabled = previousEnabled,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FastRewind,
                            contentDescription = "Previous",
                            tint = if (previousEnabled) Color.White else Color.White.copy(alpha = 0.30f),
                            modifier = Modifier.size(19.dp),
                        )
                    }

                    // Hero Circular Play/Pause Button (Spotify Solid White Circle)
                    val playInteraction = remember { MutableInteractionSource() }
                    val isPlayPressed by playInteraction.collectIsPressedAsState()
                    val playScale by animateFloatAsState(
                        targetValue = if (isPlayPressed) 0.92f else 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                        label = "playScale",
                    )

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .graphicsLayer {
                                scaleX = playScale
                                scaleY = playScale
                            }
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable(
                                interactionSource = playInteraction,
                                indication = null,
                                onClick = onPlayPause,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = Color.Black,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.Black,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    // Next Button
                    IconButton(
                        onClick = onNext,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FastForward,
                            contentDescription = "Next",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp),
                        )
                    }

                    if (!compactBar) {
                        // Repeat Button
                        IconButton(
                            onClick = { onRepeatModeChange(repeatMode.next()) },
                            modifier = Modifier.size(30.dp),
                        ) {
                            val isRepeatActive = repeatMode != DesktopRepeatMode.OFF
                            val tint = if (isRepeatActive) Color(0xFF1DB954) else Color.White.copy(alpha = 0.60f)
                            if (repeatMode == DesktopRepeatMode.ONE) {
                                Text(
                                    "1",
                                    color = tint,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            } else {
                                Icon(
                                    imageVector = RaagaIcons.Repeat,
                                    contentDescription = "Repeat",
                                    tint = tint,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))

                // Scrubber Row with cover-colored gradient (or fallback accent) and total duration
                val gradientProgress by DesktopAppearanceSettings.gradientProgress.collectAsState()
                val disableBlendEffects by DesktopAppearanceSettings.disableBlendEffects.collectAsState()
                val coverInk = rememberCoverInk(
                    imageUrl = song?.thumbnailUrl,
                    plain = Color(0xFF1DB954),
                    enabled = gradientProgress && !disableBlendEffects && song != null,
                    onDark = true,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = formatTime(displayPositionMs),
                        color = Color.White.copy(alpha = 0.60f),
                        fontSize = 11.sp,
                    )

                    DesktopThinSlider(
                        value = displayFraction,
                        onValueChange = { frac ->
                            scrubFraction = frac
                        },
                        onValueChangeFinished = {
                            val target = scrubFraction ?: displayFraction
                            pendingSeekFraction = target
                            scrubFraction = null
                            onSeek(target)
                        },
                        activeColor = Color(0xFF1DB954),
                        activeBrush = coverInk?.let { ink -> { width -> ink.brush(width) } },
                        inactiveColor = Color(0xFF4D4D4D),
                        idleHeight = 4.dp,
                        activeHeight = 6.dp,
                        drawThumb = true,
                        thumbRadius = 6.dp,
                        modifier = Modifier.weight(1f),
                    )

                    Text(
                        text = formatTime(durationMs),
                        color = Color.White.copy(alpha = 0.60f),
                        fontSize = 11.sp,
                    )
                }
            }

            // 3. RIGHT SECTION: Utility Buttons & Volume Slider (wrapContentWidth keeps Fullscreen visible at all sizes)
            Row(
                modifier = Modifier.wrapContentWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (compactBar) 2.dp else 1.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!compactBar) {
                    // Immersive Stage Toggle (sparkles)
                    IconButton(
                        onClick = onToggleImmersiveLyrics,
                        enabled = song != null,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "Immersive lyrics stage",
                            tint = when {
                                immersiveLyricsOpen -> Color(0xFF1DB954)
                                song != null -> Color.White.copy(alpha = 0.72f)
                                else -> Color.White.copy(alpha = 0.28f)
                            },
                            modifier = Modifier.size(17.dp),
                        )
                    }

                    // Now Playing View Toggle
                    val isNowPlayingOpen = sidePanel == DesktopSidePanel.NOW_PLAYING
                    IconButton(
                        onClick = { onToggleSidePanel(DesktopSidePanel.NOW_PLAYING) },
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = RaagaIcons.MusicNote,
                            contentDescription = "Now playing view",
                            tint = if (isNowPlayingOpen) Color(0xFF1DB954) else Color.White.copy(alpha = 0.65f),
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }

                // Lyrics Toggle
                val isLyricsOpen = sidePanel == DesktopSidePanel.LYRICS
                IconButton(
                    onClick = { onToggleSidePanel(DesktopSidePanel.LYRICS) },
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        imageVector = RaagaIcons.LyricsQuote,
                        contentDescription = "Lyrics",
                        tint = if (isLyricsOpen) Color(0xFF1DB954) else Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.size(17.dp),
                    )
                }

                // Queue Toggle
                val isQueueOpen = sidePanel == DesktopSidePanel.QUEUE
                IconButton(
                    onClick = { onToggleSidePanel(DesktopSidePanel.QUEUE) },
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        imageVector = RaagaIcons.Queue,
                        contentDescription = "Queue",
                        tint = if (isQueueOpen) Color(0xFF1DB954) else Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.size(17.dp),
                    )
                }

                // Audio Output Button (Headphones — toggles right-hand Audio Output side panel)
                val isAudioOutputOpen = soundOutputOpen || sidePanel == DesktopSidePanel.AUDIO_OUTPUT
                IconButton(
                    onClick = onOpenAudioOutput,
                    modifier = Modifier
                        .size(30.dp)
                        .onGloballyPositioned { coords ->
                            onOutputButtonPositioned(
                                coords.positionInRoot() + Offset(coords.size.width / 2f, 0f),
                            )
                        },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = "Audio output",
                        tint = if (isAudioOutputOpen) Color(0xFF1DB954) else Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.size(17.dp),
                    )
                }

                if (!compactBar) {
                    // Connect to a device Toggle
                    val isConnectOpen = sidePanel == DesktopSidePanel.CONNECT
                    IconButton(
                        onClick = { onToggleSidePanel(DesktopSidePanel.CONNECT) },
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Devices,
                            contentDescription = DesktopStrings["connect_to_device", "Connect to a device"],
                            tint = if (isConnectOpen || activeRemoteDevice != null) Color(0xFF1DB954) else Color.White.copy(alpha = 0.65f),
                            modifier = Modifier.size(17.dp),
                        )
                    }

                    // Jam (Listen Together) Toggle
                    val isJamOpen = sidePanel == DesktopSidePanel.JAM
                    IconButton(
                        onClick = { onToggleSidePanel(DesktopSidePanel.JAM) },
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Groups,
                            contentDescription = "Raaga Jam",
                            tint = if (isJamOpen) Color(0xFF1DB954) else Color.White.copy(alpha = 0.65f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                // Volume Slider (hidden automatically when panel width is tight; output popup retains full slider)
                if (showInlineVolume) {
                    Spacer(Modifier.width(4.dp))

                    var lastNonZeroVolume by remember { mutableFloatStateOf(0.7f) }
                    if (volume > 0f) lastNonZeroVolume = volume

                    val volIcon = when {
                        volume <= 0.001f -> Icons.AutoMirrored.Rounded.VolumeOff
                        volume < 0.5f -> Icons.AutoMirrored.Rounded.VolumeDown
                        else -> Icons.AutoMirrored.Rounded.VolumeUp
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.onMouseWheelVolume { delta ->
                            onVolumeChange((volume + delta).coerceIn(0f, 1f))
                        },
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .clickable {
                                    if (volume > 0f) {
                                        lastNonZeroVolume = volume
                                        onVolumeChange(0f)
                                    } else {
                                        onVolumeChange(if (lastNonZeroVolume > 0f) lastNonZeroVolume else 0.7f)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = volIcon,
                                contentDescription = "Volume",
                                tint = Color.White.copy(alpha = 0.70f),
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        Spacer(Modifier.width(6.dp))

                        DesktopThinSlider(
                            value = volume,
                            onValueChange = onVolumeChange,
                            activeColor = Color.White,
                            inactiveColor = Color(0xFF4D4D4D),
                            idleHeight = 4.dp,
                            activeHeight = 6.dp,
                            drawThumb = true,
                            thumbRadius = 5.dp,
                            modifier = Modifier.width(68.dp),
                        )
                    }
                }

                Spacer(Modifier.width(6.dp))

                // Expand / Collapse Fullscreen Player Button
                IconButton(
                    onClick = onToggleExpand,
                    enabled = song != null,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        contentDescription = if (isExpanded) "Collapse player" else "Expand player",
                        tint = if (song != null) Color.White.copy(alpha = if (isExpanded) 1f else 0.70f) else Color.White.copy(alpha = 0.30f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun DesktopBottomChrome(
    compact: Boolean,
    destination: DesktopDestination,
    song: Song?,
    isPlaying: Boolean,
    onDestinationSelected: (DesktopDestination) -> Unit,
    onExpand: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onOpenConnectDevice: () -> Unit = {},
) {
    // Retained for compatibility
}

@Composable
internal fun DesktopSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester = remember { FocusRequester() },
    onFocusChanged: (Boolean) -> Unit = {},
    placeholder: String = "Search",
) {
    val searchShape = RoundedCornerShape(12.dp)
    val searchFill = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = 0.10f),
            Color.White.copy(alpha = 0.03f),
        ),
    )
    val searchBorder = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = 0.45f),
            Color.White.copy(alpha = 0.12f),
            Color.White.copy(alpha = 0.05f),
            Color.White.copy(alpha = 0.18f),
        ),
    )
    Box(
        modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(searchShape)
            .background(searchFill)
            .border(0.75.dp, searchBorder, searchShape)
            .clickable { focusRequester.requestFocus() }
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onFocusChanged { onFocusChanged(it.isFocused) }
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Enter) {
                        onSearch()
                        true
                    } else {
                        false
                    }
                },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
            cursorBrush = SolidColor(Color.White),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            decorationBox = { innerTextField ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        RaagaIcons.Search,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(9.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isBlank()) {
                            Text(placeholder, color = Color.White.copy(alpha = 0.40f), maxLines = 1)
                        }
                        innerTextField()
                    }
                }
            },
        )
    }
}

@Composable
private fun DesktopFrame(
    containerColor: Color,
    modifier: Modifier = Modifier,
    blurRadius: Dp = 0.dp,
    backdrop: @Composable (transparentBase: Boolean) -> Unit,
    topBar: @Composable (Boolean) -> Unit,
    sidebar: @Composable () -> Unit,
    bottomBar: @Composable (Boolean) -> Unit,
    trailing: @Composable () -> Unit = {},
    overlay: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val haze = remember { HazeState() }
    val material by DesktopWindowBackdrop.active.collectAsState()
    val appBackground by DesktopWindowBackdrop.appBackground.collectAsState()
    val glass = material != DesktopBackdrop.OFF
    val materialBehindApp = glass && appBackground
    val maximized by DesktopWindowMode.maximized.collectAsState()
    val roundCorners = DesktopPlatform.isMac && !maximized
    CompositionLocalProvider(LocalDesktopHaze provides haze) {
        Box(
            modifier
                .fillMaxSize()
                .then(if (roundCorners) Modifier.clip(RoundedCornerShape(10.dp)) else Modifier)
                .background(Color.Black),
        ) {
            Box(Modifier.fillMaxSize().hazeSource(haze)) { backdrop(if (glass) materialBehindApp else false) }
            Column(Modifier.fillMaxSize()) {
                if (DesktopPlatform.isMac) {
                    DesktopTitleBar()
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val compact = maxWidth < 980.dp
                    topBar(compact)
                }
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val compact = maxWidth < 980.dp
                        Row(
                            Modifier
                                .fillMaxSize()
                                .padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (!compact) sidebar()
                            Box(
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color(0xFF121212)),
                            ) {
                                content(
                                    PaddingValues(
                                        start = 0.dp,
                                        end = 0.dp,
                                        bottom = 92.dp,
                                    ),
                                )
                                BoxWithConstraints(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth(),
                                ) {
                                    val barCompact = maxWidth < 680.dp
                                    bottomBar(barCompact)
                                }
                            }
                            trailing()
                        }
                    }
                }
            }
            overlay()
            DesktopLaunchSplash()
        }
    }
}
@Composable
private fun DesktopPageBackdrop(artworkUrl: String?, transparentBase: Boolean) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black),
    )
}

/** What the mesh is averaged from — coarse by design. */
/** Whether AutoPlay may offer a song this session has already played or suggested. */
internal const val KEY_DONT_REPEAT_SUGGESTIONS = "dont_repeat_suggestions"

internal const val KEY_LIBRARY_SORT = "library_sort"

private const val MESH_SOURCE_PX = 120



/** Enough to scroll through, short of turning the shelf into the history page. */
/** The Library's "On device" cards — the phone's ids for the two folders, so their cards draw alike. */
private const val LOCAL_DOWNLOADS_ID = "local:downloads"
private const val LOCAL_MUSIC_ID = "local:all"
private const val LOCAL_PLAYLIST_PREFIX = "desktop-playlist:"



/**
 * An artist: their picture, the numbers under it, their top songs, and the carousels of what they
 * have released.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DesktopArtistPage(
    state: UiState<ArtistPage>,
    fallbackName: String,
    onRetry: () -> Unit,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    /** The ⋮ on a top song, or a right-click on it. */
    onOpenMenu: (Song) -> Unit,
    onShelfItemClick: (ShelfItem, String?) -> Unit,
    /** Null for a guest: a channel subscription is the account's. */
    onToggleSubscription: ((SubscriptionState) -> Unit)?,
    contentPadding: PaddingValues,
) {
    DesktopPageScaffold(contentPadding) {
        when (state) {
            UiState.Loading -> Box(Modifier.fillMaxSize()) {
                DesktopLoadingPage("Loading $fallbackName…")
            }
            is UiState.Error -> Box(Modifier.fillMaxSize()) {
                DesktopErrorPage(state.message, onRetry)
            }
            is UiState.Success -> {
                val artist = state.data
                val name = artist.name?.takeIf(String::isNotBlank) ?: fallbackName
                val palette = rememberDesktopArtworkPalette(artist.thumbnailUrl)
                var signature by remember(name) { mutableStateOf<ArtistSignature?>(null) }
                LaunchedEffect(name) {
                    val backoff = listOf(0L, 2_000L, 6_000L)
                    for ((index, wait) in backoff.withIndex()) {
                        if (wait > 0) delay(wait)
                        val fetched = ArtistSignatureRepository.get(name, forceRefresh = index > 0)
                        if (fetched != null) {
                            signature = fetched
                            break
                        }
                    }
                }
                // Android caps the top-songs block and pages it sideways so the release shelves are
                // not buried under a hundred rows.
                val top = artist.songs.take(MAX_ARTIST_SONGS)
                val artistListState = rememberLazyListState()
                val pastArtistBanner by remember {
                    derivedStateOf {
                        artistListState.firstVisibleItemIndex > 0 ||
                            artistListState.firstVisibleItemScrollOffset > 230
                    }
                }
                val haze = LocalDesktopHaze.current
                val glassEnabled = !DesktopAppearanceSettings.reduceDynamicBlur.collectAsState().value
                Box(Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = artistListState,
                        contentPadding = pagePadding(bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        item(key = "artist-header") {
                            DesktopArtistBanner(artist.thumbnailUrl, name, palette, signature)
                        }
                        if (artist.subscriberCountText != null || artist.monthlyListenerCount != null) {
                            item(key = "artist-stats") {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = DesktopPageGutter, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    // YouTube's own text already reads "1.2M subscribers" in full,
                                    // so only the number is kept and the label re-said in the app's
                                    // words.
                                    artist.subscriberCountText?.let {
                                        DesktopStatChip(Icons.Rounded.Person, "${it.substringBefore(' ')} subscribers")
                                    }
                                    artist.monthlyListenerCount?.let {
                                        DesktopStatChip(Icons.Rounded.GraphicEq, "${it.substringBefore(' ')} monthly listeners")
                                    }
                                }
                            }
                        }
                        item(key = "artist-actions") {
                            // The phone's artist controls: subscribing first, where saving sits on a
                            // release, then the labelled Play pill and Shuffle.
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = DesktopPageGutter, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val subscription = artist.subscription
                                if (subscription != null && onToggleSubscription != null) {
                                    DesktopCircleButton(
                                        if (subscription.subscribed) RaagaIcons.Check else RaagaIcons.Plus,
                                        if (subscription.subscribed) {
                                            DesktopStrings["unsubscribe", "Unsubscribe"]
                                        } else {
                                            DesktopStrings["subscribe", "Subscribe"]
                                        },
                                        onClick = { onToggleSubscription(subscription) },
                                    )
                                }
                                DesktopPlayPill(
                                    label = DesktopStrings["play", "Play"],
                                    onClick = { if (top.isNotEmpty()) onPlaySongs(top, 0) },
                                )
                                DesktopCircleButton(RaagaIcons.Shuffle, DesktopStrings["shuffle", "Shuffle"], onClick = { onShuffle(top) })
                            }
                        }
                        artist.description?.takeIf(String::isNotBlank)?.let { blurb ->
                            item(key = "artist-about") {
                                Column(Modifier.padding(top = 16.dp)) {
                                    SectionTitle(DesktopStrings["d_about_artist", "About artist"])
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        blurb,
                                        color = DesktopSecondary,
                                        style = MaterialTheme.typography.bodyMedium,
                                        textAlign = TextAlign.Justify,
                                        modifier = Modifier.padding(horizontal = DesktopPageGutter),
                                    )
                                }
                            }
                        }
                        if (top.isNotEmpty()) {
                            // Paged sideways four to a column, the way Home lists Recents.
                            item(key = "artist-top-songs") {
                                Column(Modifier.padding(top = 20.dp, bottom = 6.dp)) {
                                    SectionTitle(DesktopStrings["top_songs", "Top songs"])
                                    Spacer(Modifier.height(8.dp))
                                    BoxWithConstraints {
                                        val columnWidth = trackColumnWidth(maxWidth)
                                        ShelfRow(
                                            contentPadding = PaddingValues(horizontal = DesktopPageGutter),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            items(top.withIndex().chunked(ARTIST_SONGS_PER_COLUMN)) { column ->
                                                Column(Modifier.width(columnWidth)) {
                                                    column.forEach { (index, song) ->
                                                        CompactTrackRow(
                                                            title = song.title,
                                                            subtitle = song.artist,
                                                            thumbnailUrl = song.thumbnailUrl,
                                                            onClick = { onPlaySongs(top, index) },
                                                            onLongPress = { onOpenMenu(song) },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        artist.sections.forEach { shelf ->
                            item(key = "artist-shelf-${shelf.title}") {
                                Box(Modifier.padding(top = 18.dp)) {
                                    DesktopShelf(shelf, onItemClick = onShelfItemClick)
                                }
                            }
                        }
                        if (top.isEmpty() && artist.sections.isEmpty()) {
                            item {
                                DesktopEmptyPage(
                                    Icons.Rounded.Person,
                                    "Nothing to show for $name",
                                    "YouTube Music has no songs or releases on this page.",
                                )
                            }
                        }
                    }
                    AnimatedVisibility(
                        visible = pastArtistBanner,
                        enter = fadeIn(tween(180)) + slideInVertically { -it / 2 },
                        exit = fadeOut(tween(140)) + slideOutVertically { -it / 2 },
                        modifier = Modifier.align(Alignment.TopCenter),
                    ) {
                        StickyArtistBar(
                            name = name,
                            artworkUrl = artist.thumbnailUrl,
                            accent = palette.primary,
                            canPlay = top.isNotEmpty(),
                            haze = haze,
                            glassEnabled = glassEnabled,
                            onPlay = { if (top.isNotEmpty()) onPlaySongs(top, 0) },
                            onShuffle = { onShuffle(top) },
                        )
                    }
                }
            }
        }
    }
}

/** Sticky glass bar that drops in when scrolling past an artist's hero banner. */
@Composable
private fun StickyArtistBar(
    name: String,
    artworkUrl: String?,
    accent: Color,
    canPlay: Boolean,
    haze: dev.chrisbanes.haze.HazeState?,
    glassEnabled: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
) {
    val barShape = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(62.dp)
            .clip(barShape)
            .then(
                if (glassEnabled && haze != null) {
                    Modifier.hazeEffect(
                        state = haze,
                        style = HazeStyle(
                            backgroundColor = Color(0xFF141418),
                            tint = HazeTint(Color(0xFF141418).copy(alpha = 0.80f)),
                            blurRadius = 22.dp,
                        ),
                    )
                } else {
                    Modifier.background(Color(0xEE141418))
                },
            )
            .border(0.75.dp, Color.White.copy(alpha = 0.12f), barShape)
            .specularRim(barShape, strength = 0.35f)
            .padding(horizontal = DesktopPageGutter),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).padding(end = 12.dp),
            ) {
                DesktopArtwork(
                    url = artworkUrl,
                    modifier = Modifier.size(34.dp).clip(CircleShape),
                    px = ROW_ART_PX,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = name,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (canPlay) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (accent != Color.Transparent) Color(0xFF1DB954) else Color.White)
                            .clickable(onClick = onPlay)
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = Color.Black, modifier = Modifier.size(18.dp))
                        Text("Play", color = Color.Black, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
                DesktopCircleButton(RaagaIcons.Shuffle, DesktopStrings["shuffle", "Shuffle"], onClick = onShuffle)
            }
        }
    }
}

/** The photograph, and the name across the foot of it. */
@Composable
private fun DesktopArtistBanner(
    url: String?,
    name: String,
    palette: DesktopArtworkPalette,
    signature: ArtistSignature? = null,
) {
    Box(Modifier.fillMaxWidth().height(ARTIST_BANNER_HEIGHT)) {
        DesktopArtwork(url, Modifier.matchParentSize(), px = HEADER_ART_PX)
        // Two washes rather than one.
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.55f to palette.primary.copy(alpha = 0.18f),
                    1f to DesktopSurface,
                ),
            ),
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.35f),
                    0.4f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.45f),
                ),
            ),
        )
        if (signature != null) {
            val aspect = signature.aspect.coerceIn(0.5f, 5f)
            val maxSigHeight = (ARTIST_BANNER_HEIGHT * 0.42f).coerceAtMost(90.dp)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = DesktopPageGutter, end = DesktopPageGutter, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                AsyncImage(
                    model = signature.imageUrl,
                    contentDescription = name,
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.tint(Color.White),
                    modifier = Modifier
                        .height(maxSigHeight)
                        .aspectRatio(aspect, matchHeightConstraintsFirst = true)
                        .padding(bottom = 2.dp),
                )
                Text(
                    text = "Signed by $name",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Text(
                name,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = DesktopPageGutter, end = DesktopPageGutter, bottom = 18.dp),
            )
        }
    }
}

@Composable
private fun DesktopStatChip(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(DesktopGlass.copy(alpha = 0.55f))
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = DesktopSecondary, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(7.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = Color.White)
    }
}

/** The artist page that is open, and the name to bill it under until it loads. */
/** The page an artist's tracks were started from. */
private fun artistSource(target: DesktopArtistTarget) =
    DesktopQueueSource(target.name, PlaybackSourceType.BROWSE, target.browseId)

/** The album or playlist a queue was started from. */
private fun collectionSource(collection: DesktopCollection) =
    DesktopQueueSource(collection.title, PlaybackSourceType.BROWSE, collection.browseId)

/** Where a queue was started from, for the player's "Playing from" caption. */
internal data class DesktopQueueSource(
    val title: String,
    val type: PlaybackSourceType,
    val id: String? = null,
)

/**
 * Where this row says it was played from, as the shared queue rules take it — the phone's
 * `play()` makes the same one from the first row of what it was handed.
 */
private fun Song.queueSource(): QueueSource = QueueSource(
    title = playbackSource ?: albumName ?: "Queue",
    type = playbackSourceType ?: PlaybackSourceType.QUEUE,
    id = playbackSourceId,
)

/** Stamps [source] onto a row, leaving one that already names its origin alone. */
private fun Song.withSource(source: DesktopQueueSource?): Song = when {
    source == null || playbackSource != null -> this
    else -> copy(
        playbackSource = source.title,
        playbackSourceType = source.type,
        playbackSourceId = source.id,
    )
}

private data class DesktopArtistTarget(val browseId: String, val name: String)

/** One place the window has been: which page, and whatever was open on it. */
private data class DesktopNavEntry(
    val destination: DesktopDestination,
    val artist: DesktopArtistTarget?,
    val collection: DesktopCollection?,
    val mood: MoodGenre?,
    val showAll: HomeShelf?,
    val replay: Boolean,
    val settings: DesktopSettingsPage?,
) {
    /** What makes two entries the same place: an album that paged in more tracks has not moved. */
    val key: List<Any?>
        get() = listOf(destination, artist?.browseId, collection?.browseId, mood?.browseId, mood?.params, showAll?.title, replay, settings)
}

/** Deep enough for any way back anyone takes; the oldest fall off. */
private const val NAV_HISTORY_LIMIT = 50

/** The strip at the head of the sidebar that holds the window's buttons and can be dragged by. */
private val SIDEBAR_CAPTION_HEIGHT = 34.dp


@Composable
private fun DesktopHistoryPage(
    history: List<Song>,
    onSongClick: (Song) -> Unit,
    onDownload: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    downloadedIds: Set<String>,
    downloadInProgress: Set<String>,
    contentPadding: PaddingValues,
    onPlayAll: ((List<Song>, Int) -> Unit)? = null,
    onShuffle: ((List<Song>) -> Unit)? = null,
    menu: (@Composable (Song) -> Unit)? = null,
) {
    DesktopPageScaffold(contentPadding) {
        LazyColumn(
            contentPadding = pagePadding(start = DesktopPageGutter, end = DesktopPageGutter, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (history.isEmpty()) {
                item { DesktopEmptyPage(RaagaIcons.Clock, "Nothing played yet", "Songs you play will show up here.") }
            } else {
                item("history-header") {
                    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp)) {
                        Text(
                            text = DesktopStrings["history", "Recently Played"],
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "${history.size} ${if (history.size == 1) "song" else "songs"} played",
                            style = MaterialTheme.typography.bodyMedium,
                            color = DesktopSecondary,
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DesktopCircleButton(
                                icon = RaagaIcons.Shuffle,
                                contentDescription = DesktopStrings["shuffle", "Shuffle"],
                                onClick = { onShuffle?.invoke(history) ?: history.shuffled().firstOrNull()?.let(onSongClick) },
                            )
                            DesktopPlayPill(
                                label = DesktopStrings["play", "Play"],
                                onClick = { onPlayAll?.invoke(history, 0) ?: history.firstOrNull()?.let(onSongClick) },
                            )
                        }
                    }
                }
                items(history, key = Song::videoId) {
                    DesktopSongRow(
                        song = it,
                        liked = false,
                        onClick = onSongClick,
                        onToggleLike = null,
                        onDownload = onDownload,
                        onAddToPlaylist = onAddToPlaylist,
                        downloaded = it.videoId in downloadedIds,
                        downloadInProgress = it.videoId in downloadInProgress,
                        menu = menu,
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopDownloadsPage(
    downloads: List<Song>,
    onSongClick: (Song) -> Unit,
    contentPadding: PaddingValues,
    menu: (@Composable (Song) -> Unit)? = null,
) {
    DesktopLocalMusicPage(
        songs = downloads,
        onSongClick = onSongClick,
        contentPadding = contentPadding,
        menu = menu,
        title = DesktopStrings["downloads", "Downloads"],
        subtitle = DesktopStrings["d_available_offline", "Available offline"],
        emptyIcon = RaagaIcons.Download,
        emptyTitle = DesktopStrings["d_no_downloads", "No downloads"],
        emptyDescription = DesktopStrings["d_downloaded_songs_will_appear_here", "Downloaded songs will appear here."],
        persistenceKey = "downloaded",
    )
}

@Composable
private fun DesktopLocalMusicPage(
    songs: List<Song>,
    onSongClick: (Song) -> Unit,
    contentPadding: PaddingValues,
    title: String = "Local Music",
    subtitle: String = "Audio files found in Music and Downloads",
    emptyIcon: androidx.compose.ui.graphics.vector.ImageVector = RaagaIcons.MusicNote,
    emptyTitle: String = "No local music",
    emptyDescription: String = "Put audio files in your Music folder and reopen this page.",
    persistenceKey: String = "local",
    menu: (@Composable (Song) -> Unit)? = null,
) {
    val persistence = remember { DesktopPersistence() }
    var selectedTab by remember(persistenceKey) { mutableStateOf(0) }
    var searchQuery by remember(persistenceKey) { mutableStateOf("") }
    var view by remember(persistenceKey) {
        mutableStateOf(
            if (persistence.string("${persistenceKey}_view", "LIST") == "GRID") {
                DesktopLibraryView.GRID
            } else {
                DesktopLibraryView.LIST
            },
        )
    }
    var sort by remember(persistenceKey) {
        mutableStateOf(
            runCatching {
                DesktopLibrarySort.valueOf(persistence.string("${persistenceKey}_sort", "TITLE_ASC"))
            }.getOrDefault(DesktopLibrarySort.TITLE_ASC),
        )
    }
    var drillDown by remember(persistenceKey) { mutableStateOf<Pair<String, List<Song>>?>(null) }
    val filteredSongs = remember(songs, sort, searchQuery) {
        songs.sortedForDesktopLibrary(sort).filter { song ->
            searchQuery.isBlank() || song.title.contains(searchQuery, true) || song.artist.contains(searchQuery, true) ||
                song.albumName.orEmpty().contains(searchQuery, true)
        }
    }
    val artists = remember(filteredSongs) {
        filteredSongs.groupBy { it.artist.ifBlank { "On This Computer" } }
            .entries.sortedBy { it.key.lowercase() }
    }
    val albums = remember(filteredSongs) {
        filteredSongs.groupBy { it.albumName?.takeIf(String::isNotBlank) ?: "Unknown Album" }
            .entries.sortedBy { it.key.lowercase() }
    }
    DesktopPageScaffold(contentPadding) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = DesktopPageGutter),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DesktopSearchField(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    onSearch = {},
                    modifier = Modifier.weight(1f),
                    placeholder = DesktopStrings["d_search_your_music", "Search your music"],
                )
                Spacer(Modifier.width(10.dp))
                var sortMenuOpen by remember { mutableStateOf(false) }
                Box {
                    TextButton(onClick = { sortMenuOpen = true }) {
                        Icon(Icons.Rounded.Sort, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(sort.label())
                    }
                    DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    DesktopStrings["sort_by", "Sort by"],
                                    color = DesktopSecondary,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            },
                            onClick = {},
                            enabled = false,
                        )
                        DesktopLibrarySort.entries.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(option.label())
                                        if (sort == option) {
                                            Icon(
                                                Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = DesktopAccent,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    sort = option
                                    persistence.saveString("${persistenceKey}_sort", option.name)
                                    sortMenuOpen = false
                                },
                            )
                        }
                    }
                }
                IconButton(onClick = {
                    view = if (view == DesktopLibraryView.LIST) DesktopLibraryView.GRID else DesktopLibraryView.LIST
                    persistence.saveString("${persistenceKey}_view", view.name)
                }) {
                    Icon(if (view == DesktopLibraryView.LIST) RaagaIcons.GridView else RaagaIcons.ListView, "Change view")
                }
            }
            Spacer(Modifier.height(10.dp))
            TabRow(selectedTabIndex = selectedTab, containerColor = Color.Transparent) {
                listOf("Songs", "Artists", "Albums").forEachIndexed { index, label ->
                    Tab(selected = selectedTab == index, onClick = { selectedTab = index }, text = { Text(label) })
                }
            }
            Spacer(Modifier.height(8.dp))
            if (songs.isEmpty()) {
                DesktopEmptyPage(emptyIcon, emptyTitle, emptyDescription)
            } else if (drillDown != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { drillDown = null }) { Icon(Icons.Rounded.ArrowBack, DesktopStrings["back", "Back"]) }
                    Text(drillDown!!.first, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(6.dp))
                DesktopLibrarySongContent(drillDown!!.second, view, onSongClick, menu)
            } else when (selectedTab) {
                0 -> DesktopLibrarySongContent(filteredSongs, view, onSongClick, menu)
                1 -> DesktopLibraryGroupingContent(artists, view, onGroupClick = { drillDown = it })
                else -> DesktopLibraryGroupingContent(albums, view, onGroupClick = { drillDown = it })
            }
        }
    }
}

private fun DesktopLibrarySort.label(): String = when (this) {
    DesktopLibrarySort.TITLE_ASC -> "A–Z"
    DesktopLibrarySort.TITLE_DESC -> "Z–A"
    DesktopLibrarySort.DATE_ADDED -> "Added"
    DesktopLibrarySort.DATE_MODIFIED -> "Modified"
}

@Composable
private fun DesktopLibrarySongContent(
    songs: List<Song>,
    view: DesktopLibraryView,
    onSongClick: (Song) -> Unit,
    menu: (@Composable (Song) -> Unit)? = null,
) {
    if (songs.isEmpty()) {
        DesktopEmptyPage(RaagaIcons.Search, "No matching music", "Try a different search.")
    } else if (view == DesktopLibraryView.GRID) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = pagePadding(bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            gridItems(songs, key = Song::videoId) { song ->
                Column(Modifier.fillMaxWidth().clickable { onSongClick(song) }) {
                    DesktopArtwork(song.thumbnailUrl, Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(12.dp)), px = CARD_ART_PX)
                    Spacer(Modifier.height(7.dp))
                    Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    Text(song.artist, color = DesktopSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = pagePadding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(songs, key = Song::videoId) { song ->
                DesktopSongRow(
                    song,
                    liked = false,
                    onClick = onSongClick,
                    onToggleLike = null,
                    downloaded = song.localPath != null,
                    menu = menu,
                )
            }
        }
    }
}

@Composable
private fun DesktopLibraryGroupingContent(
    groups: List<Map.Entry<String, List<Song>>>,
    view: DesktopLibraryView,
    onGroupClick: (Pair<String, List<Song>>) -> Unit,
) {
    if (groups.isEmpty()) {
        DesktopEmptyPage(RaagaIcons.Search, "Nothing here yet", "Music will be grouped as it is added.")
    } else if (view == DesktopLibraryView.GRID) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = pagePadding(bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            gridItems(groups, key = { it.key }) { group ->
                Column(Modifier.fillMaxWidth().clickable { onGroupClick(group.key to group.value) }) {
                    DesktopArtwork(group.value.firstOrNull()?.thumbnailUrl, Modifier.fillMaxWidth().height(150.dp).clip(CircleShape), px = CARD_ART_PX)
                    Spacer(Modifier.height(7.dp))
                    Text(group.key, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    Text("${group.value.size} songs", color = DesktopSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = pagePadding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(groups, key = { it.key }) { group ->
                Row(
                    Modifier.fillMaxWidth().clickable { onGroupClick(group.key to group.value) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DesktopArtwork(group.value.firstOrNull()?.thumbnailUrl, Modifier.size(54.dp).clip(CircleShape), px = ROW_ART_PX)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(group.key, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        Text("${group.value.size} songs", color = DesktopSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(RaagaIcons.Play, DesktopStrings["open", "Open"], tint = DesktopSecondary)
                }
            }
        }
    }
}

/** Mobile's section order, with desktop-only groups placed beside their closest mobile counterpart. */
private enum class DesktopSettingsSection {
    ACCOUNT,
    LISTEN_TOGETHER,
    SOURCES,
    AUDIO_QUALITY,
    DOWNLOADS,
    AUDIO_OUTPUT,
    PLAYBACK,
    APPEARANCE,
    LYRICS,
    LOCAL_MUSIC,
    SHORTCUTS,
    STORAGE,
    LANGUAGE,
    MISCELLANEOUS,
}

private data class SettingsCategoryMeta(
    val title: String,
    val subtitle: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val badgeColor: Color,
)

private fun DesktopSettingsSection.meta(): SettingsCategoryMeta = when (this) {
    DesktopSettingsSection.ACCOUNT -> SettingsCategoryMeta("Account", "YouTube Music, Spotify & integrations", Icons.Rounded.Person, Color(0xFF34C759))
    DesktopSettingsSection.LISTEN_TOGETHER -> SettingsCategoryMeta("Listen Together", "Jam rooms & remote sync", Icons.Rounded.Groups, Color(0xFF0A84FF))
    DesktopSettingsSection.SOURCES -> SettingsCategoryMeta("Music Sources", "Addons, Tidal, Qobuz & priority", Icons.Rounded.Cloud, Color(0xFF30B0C7))
    DesktopSettingsSection.AUDIO_QUALITY -> SettingsCategoryMeta("Audio Quality", "Bitrate, stream ceiling & codecs", Icons.Rounded.GraphicEq, Color(0xFFFF9F0A))
    DesktopSettingsSection.DOWNLOADS -> SettingsCategoryMeta("Downloads", "Offline tracks & download quality", Icons.Rounded.Download, Color(0xFF32D74B))
    DesktopSettingsSection.AUDIO_OUTPUT -> SettingsCategoryMeta("Audio Output", "WASAPI device, EQ, reverb & spatial", Icons.Rounded.Headphones, Color(0xFF5E5CE6))
    DesktopSettingsSection.PLAYBACK -> SettingsCategoryMeta("Playback", "Autoplay, Automix & crossfade", Icons.Rounded.PlayArrow, Color(0xFF1DB954))
    DesktopSettingsSection.APPEARANCE -> SettingsCategoryMeta("Appearance", "Glass, player theme, stage & cover art", Icons.Rounded.Palette, Color(0xFFFF375F))
    DesktopSettingsSection.LYRICS -> SettingsCategoryMeta("Lyrics", "Providers, sync & translation", Icons.Rounded.Translate, Color(0xFFBF5AF2))
    DesktopSettingsSection.LOCAL_MUSIC -> SettingsCategoryMeta("Local Music", "Library folders & scanner filters", Icons.Rounded.Folder, Color(0xFFFFCC00))
    DesktopSettingsSection.SHORTCUTS -> SettingsCategoryMeta("Shortcuts", "Rebind hotkeys & QuickSearch keys", Icons.Rounded.Keyboard, Color(0xFF64D2FF))
    DesktopSettingsSection.STORAGE -> SettingsCategoryMeta("Storage", "Caches, downloads & disk usage", Icons.Rounded.Storage, Color(0xFFAC8E68))
    DesktopSettingsSection.LANGUAGE -> SettingsCategoryMeta("Language", "App & catalogue region", Icons.Rounded.Language, Color(0xFF64D2FF))
    DesktopSettingsSection.MISCELLANEOUS -> SettingsCategoryMeta("About & System", "Tray behavior, community & updates", Icons.Rounded.Info, Color(0xFF8E8E93))
}

@Composable
private fun DesktopSettingsBreadcrumb(
    page: DesktopSettingsPage,
    onBackToSettings: () -> Unit,
) {
    val label = when (page) {
        DesktopSettingsPage.MAIN -> "Settings"
        DesktopSettingsPage.EQUALIZER -> DesktopStrings["equalizer", "Equalizer"]
        DesktopSettingsPage.REVERB -> DesktopStrings["reverb", "Reverb"]
        DesktopSettingsPage.AUDIO_OUTPUT -> DesktopStrings["d_audio_output", "Audio output"]
        DesktopSettingsPage.LISTEN_TOGETHER -> DesktopStrings["listen_together", "Listen together"]
        DesktopSettingsPage.LYRICS_SOURCES -> DesktopStrings["lyrics_sources", "Lyrics sources"]
        DesktopSettingsPage.TRANSLATION_LANGUAGE -> DesktopStrings["translation_language", "Translation language"]
        DesktopSettingsPage.SPOTIFY_CANVAS -> "Spotify Canvas"
        DesktopSettingsPage.INTEGRATIONS -> "Integrations"
        DesktopSettingsPage.LICENSES -> DesktopStrings["d_third_party_licenses", "Third-party licenses"]
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .desktopHoverWash()
                .clickable(onClick = onBackToSettings)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to Settings", tint = Color.White.copy(alpha = 0.80f), modifier = Modifier.size(16.dp))
            Text("Settings", color = Color.White.copy(alpha = 0.72f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
        Text("›", color = Color.White.copy(alpha = 0.40f), fontSize = 14.sp)
        Text(label, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * Settings as a page of inset groups, the way Android presents it, held to the width the old card
 * had so the rows do not stretch across a wide window. Its query and scroll belong to the caller,
 * so they are where they were when back returns from one of the pages it opens.
 */
@Composable
private fun DesktopSettingsScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    listState: LazyListState,
    onClose: () -> Unit = {},
    autoplay: Boolean,
    onAutoplayChange: (Boolean) -> Unit,
    automix: Boolean,
    onAutomixChange: (Boolean) -> Unit,
    automixPerformance: AutomixPerformanceMode,
    onAutomixPerformanceChange: (AutomixPerformanceMode) -> Unit,
    shuffle: Boolean,
    onShuffleChange: (Boolean) -> Unit,
    repeatMode: DesktopRepeatMode,
    onRepeatModeChange: (DesktopRepeatMode) -> Unit,
    playbackSpeed: Float,
    onPlaybackSpeedChange: (Float) -> Unit,
    crossfadeSeconds: Int,
    onCrossfadeSecondsChange: (Int) -> Unit,
    animatedCanvas: Boolean,
    onAnimatedCanvasChange: (Boolean) -> Unit,
    spotifyCanvasReady: Boolean,
    onOpenSpotifyCanvasSetup: () -> Unit,
    dontRepeatSuggestions: Boolean,
    onDontRepeatSuggestionsChange: (Boolean) -> Unit,
    filterNonMusicAudio: Boolean,
    onFilterNonMusicAudioChange: (Boolean) -> Unit,
    onChooseLocalMusicFolder: (onChosen: () -> Unit) -> Unit,
    onLocalMusicFolderChanged: () -> Unit,
    syncedLyrics: Boolean,
    onSyncedLyricsChange: (Boolean) -> Unit,
    lyricsBlur: Boolean,
    onLyricsBlurChange: (Boolean) -> Unit,
    /** The sources that will actually be asked, in the order they are asked. */
    enabledLyricsSources: List<String>,
    onOpenLyricsSources: () -> Unit,
    onOpenTranslationLanguage: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenReverb: () -> Unit,
    /** Opens the output-device picker. */
    onOpenAudioOutput: () -> Unit,
    /** Opens the listening-together party. */
    onOpenListenTogether: () -> Unit,
    showNerdStats: Boolean,
    onShowNerdStatsChange: (Boolean) -> Unit,
    fullBleedArtwork: Boolean,
    onFullBleedArtworkChange: (Boolean) -> Unit,
    legacyMeshGradient: Boolean,
    onLegacyMeshGradientChange: (Boolean) -> Unit,
    trayIconEnabled: Boolean,
    closeToTray: Boolean,
    onCloseToTrayChange: (Boolean) -> Unit,
    onTrayIconChange: (Boolean) -> Unit,
    spatialAudio: Boolean,
    onSpatialAudioChange: (Boolean) -> Unit,
    dolbyAtmos: Boolean,
    onDolbyAtmosChange: (Boolean) -> Unit,
    skipSilence: Boolean,
    onSkipSilenceChange: (Boolean) -> Unit,
    outputPrecision: String,
    onOutputPrecisionChange: (String) -> Unit,
    outputSummary: String,
    downloadQuality: String,
    onDownloadQualityChange: (String) -> Unit,
    audioQuality: DesktopAudioQuality,
    onAudioQualityChange: (DesktopAudioQuality) -> Unit,
    sleepTimerMinutes: Int?,
    sleepAfterTrack: Boolean,
    sleepRemainingMs: Long?,
    onSleepTimerCycle: () -> Unit,
    sourceConfigs: List<DesktopSourceConfig>,
    sourceStatus: Map<String, String>,
    onSourceEnabledChange: (DesktopSourceConfig, Boolean) -> Unit,
    onSaveSource: (DesktopSourceConfig) -> Unit,
    onRemoveSource: (DesktopSourceConfig) -> Unit,
    onMoveSource: (DesktopSourceConfig, Int) -> Unit,
    onTestSource: (DesktopSourceConfig) -> Unit,
    onOpenIntegrations: () -> Unit,
    onOpenSpotify: () -> Unit = {},
    onOpenDiscordToken: () -> Unit = {},
    onOpenLicenses: () -> Unit,
    onCheckForUpdates: (() -> Unit)? = null,
) {
    var editingSource by remember { mutableStateOf<DesktopSourceConfig?>(null) }
    val tidalVerified by DesktopLossless.provider(DesktopSourceKind.TIDAL).session.verified.collectAsState()
    val qobuzVerified by DesktopLossless.provider(DesktopSourceKind.QOBUZ).session.verified.collectAsState()
    val losslessVerified = mapOf(DesktopSourceKind.TIDAL to tidalVerified, DesktopSourceKind.QOBUZ to qobuzVerified)
    val tidalExpired by DesktopLossless.provider(DesktopSourceKind.TIDAL).session.expired.collectAsState()
    val qobuzExpired by DesktopLossless.provider(DesktopSourceKind.QOBUZ).session.expired.collectAsState()
    val losslessExpired = mapOf(DesktopSourceKind.TIDAL to tidalExpired, DesktopSourceKind.QOBUZ to qobuzExpired)
    val tidalUntil by DesktopLossless.provider(DesktopSourceKind.TIDAL).session.expiresAtMs.collectAsState()
    val qobuzUntil by DesktopLossless.provider(DesktopSourceKind.QOBUZ).session.expiresAtMs.collectAsState()
    val losslessUntil = mapOf(DesktopSourceKind.TIDAL to tidalUntil, DesktopSourceKind.QOBUZ to qobuzUntil)
    val directSourceStream by DesktopSourceRegistry.directSourceStream.collectAsState()
    val partyState by DesktopListenTogether.state.collectAsState()
    val verifyScope = rememberCoroutineScope()
    var verifying by remember { mutableStateOf<Pair<DesktopSourceConfig, Job>?>(null) }
    var verifyError by remember { mutableStateOf<String?>(null) }
    fun Throwable.losslessFailureMessage(): String {
        val msg = message
        val looksLikeClassName = this is NoClassDefFoundError ||
            this is ClassNotFoundException ||
            this is UnsatisfiedLinkError ||
            msg.isNullOrBlank() ||
            (msg.contains('/') && msg.none { it == ' ' })
        return if (looksLikeClassName) DesktopStrings["lossless_verify_failed", "Verification failed"] else msg!!
    }
    fun verifyLossless(config: DesktopSourceConfig) {
        val kind = config.kind
        verifying?.second?.cancel()
        verifyError = null
        DesktopLossless.provider(kind).session.forget()
        val job = verifyScope.launch {
            runCatching { DesktopLossless.verify(kind) }
                .onSuccess { verifying = null }
                .onFailure {
                    if (it !is CancellationException) {
                        DesktopTrackLog.log("${kind.label}: verification failed: ${it.message}")
                        verifyError = it.losslessFailureMessage()
                    }
                }
        }
        verifying = config to job
    }
    verifying?.let { (config, job) ->
        val kind = config.kind
        AlertDialog(
            onDismissRequest = {},
            title = { Text(DesktopStrings.format("lossless_verify_title", kind.label, fallback = "Verify ${kind.label}")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        DesktopStrings["lossless_verify_browser_hint", "Complete the Cloudflare check in your browser. Raaga finishes by itself."],
                        color = DesktopSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    verifyError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                if (verifyError != null) {
                    TextButton(onClick = { verifyLossless(config) }) {
                        Text(DesktopStrings["try_again", "Try again"])
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    job.cancel()
                    verifying = null
                    verifyError = null
                    onSourceEnabledChange(config, false)
                }) {
                    Text(DesktopStrings["cancel", "Cancel"])
                }
            },
        )
    }
    val sourceProbeKey = sourceConfigs
        .filter { it.kind.needsServer && it.isComplete }
        .joinToString { "${it.id}@${it.baseUrl}" }
    LaunchedEffect(sourceProbeKey) {
        sourceConfigs
            .filter { it.kind.needsServer && it.isComplete }
            .forEach(onTestSource)
    }
    val paneHistory = remember { SettingsPaneHistory(DesktopSettingsSection.ACCOUNT) }
    val selectedSection = paneHistory.current
    val rowTarget = remember { SettingsRowTarget() }
    val splitScope = rememberCoroutineScope()
    val haze = LocalDesktopHaze.current
    val ambientBackdropOn by DesktopAppearanceSettings.ambientBackdrop.collectAsState()
    val glassEnabled = !DesktopAppearanceSettings.reduceDynamicBlur.collectAsState().value && ambientBackdropOn
    val settingsQuery = query
    val railShape = RoundedCornerShape(16.dp)
    val railAccountName = remember { DesktopAccounts.active()?.name?.takeIf(String::isNotBlank) ?: "Raaga Account" }
    val railAccountSubtitle = remember {
        if (DesktopYouTubeAuth.isSignedIn) "YouTube Music signed in" else "Sign in & manage integrations"
    }
    fun navigateSection(section: DesktopSettingsSection) {
        paneHistory.open(section)
        if (settingsQuery.isNotBlank()) onQueryChange("")
        splitScope.launch { listState.scrollToItem(0) }
    }
    rowTarget.onJump = { sectionKey, _ ->
        DesktopSettingsSection.entries.firstOrNull { it.name == sectionKey }?.let(::navigateSection)
    }
    val railGroups = remember {
        listOf(
            listOf(DesktopSettingsSection.APPEARANCE, DesktopSettingsSection.LYRICS, DesktopSettingsSection.SHORTCUTS),
            listOf(DesktopSettingsSection.AUDIO_OUTPUT, DesktopSettingsSection.AUDIO_QUALITY, DesktopSettingsSection.PLAYBACK),
            listOf(DesktopSettingsSection.SOURCES, DesktopSettingsSection.DOWNLOADS, DesktopSettingsSection.LOCAL_MUSIC),
            listOf(DesktopSettingsSection.LISTEN_TOGETHER, DesktopSettingsSection.STORAGE, DesktopSettingsSection.LANGUAGE),
        )
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.isAltPressed) {
                    when (event.key) {
                        Key.DirectionLeft -> {
                            if (paneHistory.canBack) {
                                paneHistory.back()
                                splitScope.launch { listState.scrollToItem(0) }
                                true
                            } else false
                        }
                        Key.DirectionRight -> {
                            if (paneHistory.canForward) {
                                paneHistory.forward()
                                splitScope.launch { listState.scrollToItem(0) }
                                true
                            } else false
                        }
                        else -> false
                    }
                } else false
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Left Grouped Glass Category Rail (Exhale-inspired inset cards)
        Column(
            modifier = Modifier
                .width(268.dp)
                .fillMaxHeight()
                .clip(railShape)
                .then(
                    if (glassEnabled && haze != null) {
                        Modifier.hazeEffect(
                            state = haze,
                            style = HazeStyle(
                                backgroundColor = Color(0xFF131318),
                                tint = HazeTint(Color(0xFF131318).copy(alpha = 0.80f)),
                                blurRadius = 24.dp,
                            ),
                        )
                    } else {
                        Modifier.background(Color(0xFF141419))
                    },
                )
                .border(0.85.dp, Color.White.copy(alpha = 0.10f), railShape)
                .specularRim(railShape, strength = 0.36f)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    DesktopStrings["settings", "Settings"],
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }

            DesktopSearchField(
                query = settingsQuery,
                onQueryChange = onQueryChange,
                onSearch = {},
                placeholder = DesktopStrings["settings_search_hint", "Search settings"],
                modifier = Modifier.fillMaxWidth().trackTypingFocus(),
            )

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "rail-account") {
                    SettingsRailAccountCard(
                        accountName = railAccountName,
                        subtitle = railAccountSubtitle,
                        selected = settingsQuery.isBlank() && selectedSection == DesktopSettingsSection.ACCOUNT,
                        onClick = { navigateSection(DesktopSettingsSection.ACCOUNT) },
                    )
                }
                railGroups.forEachIndexed { groupIdx, groupSections ->
                    item(key = "rail-group-$groupIdx") {
                        SettingsRailCard {
                            groupSections.forEachIndexed { rowIdx, section ->
                                val meta = remember(section) { section.meta() }
                                val isSelected = settingsQuery.isBlank() && selectedSection == section
                                if (rowIdx > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 42.dp, end = 10.dp),
                                        color = Color.White.copy(alpha = 0.06f),
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isSelected) Color.White.copy(alpha = 0.11f) else Color.Transparent)
                                        .desktopHoverWash()
                                        .clickable { navigateSection(section) }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(meta.badgeColor.copy(alpha = if (isSelected) 0.96f else 0.78f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = meta.icon,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                    Text(
                                        text = meta.title,
                                        color = if (isSelected) Color.White else Color.White.copy(alpha = 0.80f),
                                        fontSize = 13.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
                item(key = "rail-about") {
                    val aboutMeta = remember { DesktopSettingsSection.MISCELLANEOUS.meta() }
                    val isAboutSelected = settingsQuery.isBlank() && selectedSection == DesktopSettingsSection.MISCELLANEOUS
                    SettingsRailCard(highlighted = isAboutSelected) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .desktopHoverWash()
                                .clickable { navigateSection(DesktopSettingsSection.MISCELLANEOUS) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (isAboutSelected) DesktopAccent else aboutMeta.badgeColor),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = aboutMeta.icon,
                                    contentDescription = null,
                                    tint = if (isAboutSelected) Color.Black else Color.White,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                            Text(
                                text = "About & Updates",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = if (isAboutSelected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        // Right Detail Pane
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .fillMaxHeight(),
            ) {
                val activeMeta = remember(selectedSection) { selectedSection.meta() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (settingsQuery.isNotBlank()) {
                        Column {
                            Text(
                                text = "Search results",
                                color = Color.White,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Showing matches for \"$settingsQuery\" across all categories",
                                color = DesktopSecondary,
                                fontSize = 12.5.sp,
                            )
                        }
                        TextButton(onClick = { onQueryChange("") }) {
                            Text("Clear filter", color = DesktopAccent)
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (paneHistory.canBack || paneHistory.canForward) {
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Box(
                                        Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .desktopHoverWash()
                                            .clickable(enabled = paneHistory.canBack) {
                                                paneHistory.back()
                                                splitScope.launch { listState.scrollToItem(0) }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.ArrowBack,
                                            contentDescription = "Previous section",
                                            tint = Color.White.copy(alpha = if (paneHistory.canBack) 0.9f else 0.28f),
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    Box(
                                        Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .desktopHoverWash()
                                            .clickable(enabled = paneHistory.canForward) {
                                                paneHistory.forward()
                                                splitScope.launch { listState.scrollToItem(0) }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.ArrowForward,
                                            contentDescription = "Next section",
                                            tint = Color.White.copy(alpha = if (paneHistory.canForward) 0.9f else 0.28f),
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(activeMeta.badgeColor),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = activeMeta.icon,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                            Column {
                                Text(
                                    text = activeMeta.title,
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = activeMeta.subtitle,
                                    color = DesktopSecondary,
                                    fontSize = 12.5.sp,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                CompositionLocalProvider(
                    LocalSettingsQuery provides settingsQuery.trim(),
                    LocalSettingsRowTarget provides rowTarget,
                ) {
                val displayedSections = if (settingsQuery.isNotBlank()) {
                    DesktopSettingsSection.entries
                } else {
                    listOf(selectedSection)
                }
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    state = listState,
                    contentPadding = PaddingValues(top = 14.dp, bottom = 32.dp),
                ) {
            displayedSections.forEach { section ->
            if (section == DesktopSettingsSection.PLAYBACK) item {
                CompositionLocalProvider(LocalSettingsSectionKey provides section.name) {
                SettingsGroup(DesktopStrings["playback", "Playback"]) {
                    SettingsToggle(
                        glyphIcon = RaagaIcons.Infinity,
                        glyphColor = Color(0xFF34C759),
                        title = DesktopStrings["autoplay", "Autoplay"],
                        subtitle = DesktopStrings["d_keep_the_music_going_with_similar_songs", "Keep the music going with similar songs"],
                        checked = autoplay,
                        defaultValue = true,
                        onCheckedChange = onAutoplayChange,
                    )
                    if (!automix) {
                        if (settingsRowVisible(DesktopStrings["crossfade", "Crossfade"])) {
                            SettingsDivider()
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .settingsRowGlow(DesktopStrings["crossfade", "Crossfade"])
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        DesktopGlyph(icon = Icons.Rounded.GraphicEq, color = Color(0xFF007AFF))
                                        Spacer(Modifier.width(12.dp))
                                        Column {
                                            Text(DesktopStrings["crossfade", "Crossfade"], style = MaterialTheme.typography.bodyMedium, color = Color.White)
                                            Text(
                                                if (crossfadeSeconds == 0) "Off" else "${crossfadeSeconds}s",
                                                color = DesktopSecondary,
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                        }
                                    }
                                    if (crossfadeSeconds != 0) {
                                        SettingsResetChip(onReset = { onCrossfadeSecondsChange(0) })
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                DesktopBareSlider(
                                    value = crossfadeSeconds.toFloat(),
                                    onValueChange = { onCrossfadeSecondsChange(it.toInt()) },
                                    valueRange = 0f..12f,
                                    steps = 11,
                                    modifier = Modifier.padding(start = 40.dp),
                                )
                            }
                        }
                    }
                    SettingsDivider()
                    SettingsToggle(
                        glyphIcon = RaagaIcons.AutoMix,
                        glyphColor = Color(0xFF5856D6),
                        title = DesktopStrings["automix", "Automix [BETA]"],
                        subtitle = if (automix) {
                            "Calculates timing and blends transitions from the tracks"
                        } else {
                            "Automatically calculates transition timing without a slider"
                        },
                        checked = automix,
                        defaultValue = false,
                        onCheckedChange = onAutomixChange,
                    )
                    if (automix && settingsRowVisible(DesktopStrings["automix_performance", "Automix performance"], DesktopStrings["automix_performance_subtitle", "Sets how much CPU background analysis may use"])) {
                        SettingsDivider()
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                DesktopGlyph(icon = RaagaIcons.Performance, color = Color(0xFF5856D6))
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(DesktopStrings["automix_performance", "Automix performance"], style = MaterialTheme.typography.bodyMedium, color = Color.White)
                                    Text(
                                        DesktopStrings["automix_performance_subtitle", "Sets how much CPU background analysis may use"],
                                        color = DesktopSecondary,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(modifier = Modifier.padding(start = 40.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AutomixPerformanceMode.entries.forEach { mode ->
                                    FilterChip(
                                        colors = desktopChipColors(),
                                        selected = automixPerformance == mode,
                                        onClick = { onAutomixPerformanceChange(mode) },
                                        label = { Text(mode.label()) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                automixPerformance.detail(),
                                color = DesktopSecondary,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(start = 40.dp),
                            )
                        }
                    }
                    SettingsDivider()
                    val eqOn by DesktopEqualizerSettings.enabled.collectAsState()
                    SettingsToggle(
                        glyphIcon = Icons.AutoMirrored.Rounded.VolumeOff,
                        glyphColor = Color(0xFFFF9500),
                        title = DesktopStrings["skip_silence", "Skip silence"],
                        subtitle = DesktopStrings["d_shorten_long_gaps_rather_than_playing_them_out", "Shorten long gaps rather than playing them out"],
                        checked = skipSilence,
                        onCheckedChange = onSkipSilenceChange,
                    )
                    SettingsDivider()
                    SettingsNavigationRow(
                        glyphIcon = Icons.Rounded.GraphicEq,
                        glyphColor = Color(0xFFFF2D55),
                        title = DesktopStrings["equalizer", "Equalizer"],
                        subtitle = if (eqOn) {
                            DesktopStrings["equalizer_subtitle", "Tone, seven bands and balance"]
                        } else {
                            DesktopStrings["d_off", "Off"]
                        },
                        onClick = onOpenEqualizer,
                    )
                    SettingsDivider()
                    val reverbOn by DesktopReverbSettings.enabled.collectAsState()
                    SettingsNavigationRow(
                        glyphIcon = Icons.Rounded.GraphicEq,
                        glyphColor = Color(0xFF5856D6),
                        title = DesktopStrings["reverb", "Reverb"],
                        subtitle = if (reverbOn) {
                            DesktopStrings["reverb_subtitle", "Place the music in a room, hall or plate"]
                        } else {
                            DesktopStrings["d_off", "Off"]
                        },
                        onClick = onOpenReverb,
                    )
                }
                }
            }
            if (section == DesktopSettingsSection.LYRICS) item {
                SettingsGroup(DesktopStrings["open_lyrics", "Lyrics"]) {
                    SettingsToggle(
                        glyphIcon = RaagaIcons.Lyrics,
                        glyphColor = Color(0xFFAF52DE),
                        title = DesktopStrings["synced_lyrics", "Synced lyrics"],
                        subtitle = DesktopStrings["synced_lyrics_subtitle", "Lights up the words on the player as they're sung"],
                        checked = syncedLyrics,
                        onCheckedChange = onSyncedLyricsChange,
                    )
                    if (syncedLyrics) {
                        SettingsDivider()
                        SettingsToggle(
                            glyphIcon = Icons.Rounded.Tune,
                            glyphColor = Color(0xFFAF52DE),
                            title = DesktopStrings["d_blur_unfocused_lyrics", "Blur unfocused lyrics"],
                            subtitle = DesktopStrings["d_keeps_the_spotlight_on_the_current_line", "Keeps the spotlight on the current line"],
                            checked = lyricsBlur,
                            onCheckedChange = onLyricsBlurChange,
                        )
                        SettingsDivider()
                        SettingsNavigationRow(
                            glyphIcon = RaagaIcons.LyricsQuote,
                            glyphColor = Color(0xFFAF52DE),
                            title = DesktopStrings["lyrics_sources", "Lyrics sources"],
                            subtitle = enabledLyricsSources
                                .joinToString(", ")
                                .ifEmpty { "None. Lyrics will not be fetched." },
                            onClick = onOpenLyricsSources,
                        )
                        SettingsDivider()
                        val translationLanguage by DesktopTranslationSetting.language.collectAsState()
                        SettingsNavigationRow(
                            glyphIcon = Icons.Rounded.Translate,
                            glyphColor = Color(0xFF5856D6),
                            title = DesktopStrings["translation_language", "Translation language"],
                            subtitle = DesktopTranslationSetting.describe(translationLanguage),
                            onClick = onOpenTranslationLanguage,
                        )
                    }
                }
            }
            if (section == DesktopSettingsSection.LANGUAGE) item {
                SettingsGroup(DesktopStrings["language", "Language"]) {
                    var languageMenuOpen by remember { mutableStateOf(false) }
                    val chosen by DesktopStrings.language.collectAsState()
                    Box {
                        SettingsRow(
                            glyphIcon = Icons.Rounded.Language,
                            glyphColor = Color(0xFF007AFF),
                            title = DesktopStrings["app_language", "App language"],
                            value = DesktopStrings.languageLabel(),
                            onClick = { languageMenuOpen = true },
                        )
                        DropdownMenu(languageMenuOpen, onDismissRequest = { languageMenuOpen = false }) {
                            DesktopStrings.available.forEach { language ->
                                DropdownMenuItem(
                                    text = { Text(language.label) },
                                    trailingIcon = if (language.tag == chosen) {
                                        { Icon(RaagaIcons.Check, contentDescription = null) }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        DesktopStrings.setLanguage(language.tag)
                                        languageMenuOpen = false
                                    },
                                )
                            }
                        }
                    }
                }
            }
            if (section == DesktopSettingsSection.STORAGE) item {
                SettingsGroup(DesktopStrings["storage", "Storage"]) {
                    var limitMb by remember { mutableStateOf(DesktopMediaCache.limitMb()) }
                    var cleared by remember { mutableStateOf(false) }
                    if (settingsRowVisible(DesktopStrings["song_cache_limit", "Song cache limit"])) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                DesktopGlyph(icon = Icons.Rounded.Folder, color = Color(0xFF007AFF))
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(DesktopStrings["song_cache_limit", "Song cache limit"], style = MaterialTheme.typography.bodyMedium, color = Color.White)
                                    Text(
                                        if (limitMb > DesktopMediaCache.WARNING_MB) {
                                            "Keeps up to ${formatCacheSize(limitMb)} of downloaded audio on disk."
                                        } else {
                                            "Keeps downloaded audio on disk for instant seeking and replays"
                                        },
                                        color = DesktopSecondary,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            DesktopBareSlider(
                                value = limitMb.toFloat(),
                                onValueChange = { limitMb = it.roundToInt() },
                                onValueChangeFinished = { DesktopMediaCache.setLimitMb(limitMb) },
                                valueRange = DesktopMediaCache.MIN_LIMIT_MB.toFloat()..DesktopMediaCache.MAX_LIMIT_MB.toFloat(),
                                steps = 18,
                                modifier = Modifier.fillMaxWidth().padding(start = 40.dp),
                            )
                            Text(formatCacheSize(limitMb), color = DesktopSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 40.dp))
                        }
                    }
                    SettingsDivider()
                    SettingsRow(
                        glyphIcon = Icons.Rounded.DeleteSweep,
                        glyphColor = Color(0xFFFF3B30),
                        title = "Clear cache",
                        subtitle = if (cleared) "All cached songs and artwork cleared" else "Frees disk space used by cached songs and album artwork",
                        onClick = {
                            DesktopMediaCache.clear()
                            DesktopArtworkCache.clear(preservePinned = true)
                            clearArtworkMeshCaches()
                            clearArtworkPaletteCache()
                            DesktopCanvasClient.clearCache()
                            cleared = true
                        },
                    )
                }
            }
            if (section == DesktopSettingsSection.LOCAL_MUSIC) item {
                SettingsGroup(DesktopStrings["local_music", "Local Music"]) {
                    var folderLabel by remember { mutableStateOf(DesktopLocalMusic.folderLabel()) }
                    SettingsRow(
                        glyphIcon = Icons.Rounded.Folder,
                        glyphColor = Color(0xFFFF9500),
                        title = "Local music folder",
                        subtitle = folderLabel,
                        onClick = {
                            onChooseLocalMusicFolder { folderLabel = DesktopLocalMusic.folderLabel() }
                        },
                    )
                    if (DesktopLocalMusic.folder() != null) {
                        SettingsDivider()
                        SettingsRow(
                            glyphIcon = RaagaIcons.Library,
                            glyphColor = Color(0xFFFF9500),
                            title = DesktopStrings["use_all_audio_folders", "Use all audio folders"],
                            subtitle = DesktopStrings["use_all_audio_folders_subtitle", "Remove the folder limit and scan music across the device"],
                            onClick = {
                                DesktopLocalMusic.setFolder(null)
                                folderLabel = DesktopLocalMusic.folderLabel()
                                onLocalMusicFolderChanged()
                            },
                        )
                    }
                    SettingsDivider()
                    SettingsToggle(
                        glyphIcon = Icons.Rounded.Tune,
                        glyphColor = Color(0xFF8E8E93),
                        title = DesktopStrings["filter_non_music_audio", "Filter non-music audio"],
                        subtitle = DesktopStrings[
                            "filter_non_music_audio_subtitle",
                            "Hides clips under 30 seconds, WAV files, voice notes, recordings and system sounds",
                        ],
                        checked = filterNonMusicAudio,
                        onCheckedChange = onFilterNonMusicAudioChange,
                    )
                }
            }
            if (section == DesktopSettingsSection.APPEARANCE) item {
                SettingsGroup(DesktopStrings["appearance", "Appearance"]) {
                    val reduceDynamicBlur by DesktopAppearanceSettings.reduceDynamicBlur.collectAsState()
                    SettingsToggle(
                        glyphIcon = Icons.Rounded.Tune,
                        glyphColor = Color(0xFF8E8E93),
                        title = DesktopStrings["reduce_dynamic_blur", "Reduce dynamic blur"],
                        subtitle = DesktopStrings["reduce_dynamic_blur_subtitle", "Swaps frosted glass for solid fills across the app"],
                        checked = reduceDynamicBlur,
                        onCheckedChange = DesktopAppearanceSettings::setReduceDynamicBlur,
                    )
                    SettingsDivider()
                    val disableBlendEffects by DesktopAppearanceSettings.disableBlendEffects.collectAsState()
                    SettingsToggle(
                        glyphIcon = Icons.Rounded.Tune,
                        glyphColor = Color(0xFF5856D6),
                        title = DesktopStrings["disable_blend_effects", "Disable blend effects"],
                        subtitle = DesktopStrings[
                            "disable_blend_effects_subtitle",
                            "Shows player icons, text and dark menus in plain white instead of tinting them with the artwork",
                        ],
                        checked = disableBlendEffects,
                        onCheckedChange = DesktopAppearanceSettings::setDisableBlendEffects,
                    )
                    SettingsDivider()
                    val playerTheme by DesktopAppearanceSettings.playerTheme.collectAsState()
                    val playerThemeTitle = DesktopStrings["player_theme", "Player theme"]
                    val playerThemeSubtitle = when (playerTheme) {
                        PlayerTheme.DEFAULT -> DesktopStrings["player_theme_default_subtitle", "The cover's own colours carry on below it"]
                        PlayerTheme.LEGACY -> DesktopStrings["player_theme_legacy_subtitle", "Brings back the drifting colour blobs behind the player from v1.5"]
                        PlayerTheme.SIMPLE -> DesktopStrings["player_theme_simple_subtitle", "A soft blur of the cover behind the whole player"]
                    }
                    if (settingsRowVisible(playerThemeTitle, playerThemeSubtitle)) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                DesktopGlyph(icon = Icons.Rounded.Album, color = Color(0xFFFF2D55))
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(playerThemeTitle, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                                    Text(playerThemeSubtitle, color = DesktopSecondary, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(modifier = Modifier.padding(start = 40.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PlayerTheme.entries.forEach { option ->
                                    val label = when (option) {
                                        PlayerTheme.DEFAULT -> DesktopStrings["player_theme_default", "Default"]
                                        PlayerTheme.LEGACY -> DesktopStrings["player_theme_legacy", "Legacy"]
                                        PlayerTheme.SIMPLE -> DesktopStrings["player_theme_simple", "Simple"]
                                    }
                                    FilterChip(
                                        colors = desktopChipColors(),
                                        selected = playerTheme == option,
                                        onClick = { DesktopAppearanceSettings.setPlayerTheme(option) },
                                        label = { Text(label) },
                                    )
                                }
                            }
                        }
                    }
                    if (DesktopWindowBackdrop.available) {
                        SettingsDivider()
                        val backdropChoice by DesktopWindowBackdrop.selected.collectAsState()
                        val backdropActive by DesktopWindowBackdrop.active.collectAsState()
                        val materialTitle = DesktopStrings["d_window_material", "Window material"]
                        val materialSubtitle = DesktopStrings[
                            "d_window_material_subtitle",
                            "Sets the material for the sidebar and top bar",
                        ]
                        if (settingsRowVisible(materialTitle, materialSubtitle)) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    DesktopGlyph(icon = Icons.Rounded.Devices, color = Color(0xFF007AFF))
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(materialTitle, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                                        Text(materialSubtitle, color = DesktopSecondary, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(modifier = Modifier.padding(start = 40.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    DesktopBackdrop.entries.forEach { option ->
                                        FilterChip(
                                            colors = desktopChipColors(),
                                            selected = backdropChoice == option,
                                            onClick = { DesktopWindowBackdrop.set(option) },
                                            label = { Text(option.label) },
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    when {
                                        backdropChoice != DesktopBackdrop.OFF && backdropActive == DesktopBackdrop.OFF ->
                                            if (DesktopPlatform.isMac) "Native vibrancy could not be attached"
                                            else "Needs Windows 11 version 22H2 or later"
                                        backdropChoice == DesktopBackdrop.MICA ->
                                            if (DesktopPlatform.isMac) "A subtle blur of your desktop wallpaper"
                                            else "A soft tint taken from your wallpaper"
                                        backdropChoice == DesktopBackdrop.ACRYLIC ->
                                            "A frosted blur of whatever is behind the window"
                                        else -> "Solid, as the rest of the app"
                                    },
                                    color = DesktopSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(start = 40.dp),
                                )
                            }
                        }
                        SettingsDivider()
                        val ambientBackdrop by DesktopAppearanceSettings.ambientBackdrop.collectAsState()
                        SettingsToggle(
                            glyphIcon = RaagaIcons.MusicNote,
                            glyphColor = Color(0xFFFF9500),
                            title = DesktopStrings["d_ambient_backdrop", "Ambient artwork glow"],
                            subtitle = DesktopStrings[
                                "d_ambient_backdrop_subtitle",
                                "Diffuse current song artwork colors under the window glass",
                            ],
                            checked = ambientBackdrop,
                            onCheckedChange = DesktopAppearanceSettings::setAmbientBackdrop,
                        )
                    }
                    SettingsDivider()
                    val gradientProgress by DesktopAppearanceSettings.gradientProgress.collectAsState()
                    SettingsToggle(
                        glyphIcon = RaagaIcons.MusicNote,
                        glyphColor = Color(0xFF22D36B),
                        title = DesktopStrings["d_gradient_progress", "Gradient progress bars"],
                        subtitle = DesktopStrings[
                            "d_gradient_progress_subtitle",
                            "Fills playback bars with colors from the active cover",
                        ],
                        checked = gradientProgress,
                        onCheckedChange = DesktopAppearanceSettings::setGradientProgress,
                    )
                    SettingsDivider()
                    SettingsToggle(
                        glyphIcon = Icons.Rounded.Fullscreen,
                        glyphColor = Color(0xFFFF375F),
                        title = DesktopStrings["full_screen_cover_art", "Full-screen cover art"],
                        subtitle = DesktopStrings["full_screen_cover_art_subtitle", "Runs the cover to the edges of the player instead of a square sleeve"],
                        checked = fullBleedArtwork,
                        onCheckedChange = onFullBleedArtworkChange,
                    )
                    SettingsDivider()
                    val stageBeamsSetting by DesktopAppearanceSettings.stageBeams.collectAsState()
                    SettingsToggle(
                        glyphIcon = Icons.Rounded.AutoAwesome,
                        glyphColor = Color(0xFF64D2FF),
                        title = "Immersive stage edge beams",
                        subtitle = "Soft perimeter light and drifting specks around the Immersive Lyrics stage",
                        checked = stageBeamsSetting,
                        onCheckedChange = DesktopAppearanceSettings::setStageBeams,
                    )
                    SettingsDivider()
                    val stageClockSetting by DesktopAppearanceSettings.stageClock.collectAsState()
                    SettingsToggle(
                        glyphIcon = Icons.Rounded.Tune,
                        glyphColor = Color(0xFFFF9F0A),
                        title = "Immersive stage timepiece",
                        subtitle = "Cut-glass serif clock above the stage lyrics",
                        checked = stageClockSetting,
                        onCheckedChange = DesktopAppearanceSettings::setStageClock,
                    )
                    SettingsDivider()
                    SettingsToggle(
                        glyphIcon = RaagaIcons.Spotify,
                        glyphColor = Color(0xFF1ED760),
                        title = DesktopStrings["d_animated_canvas", "Animated canvas"],
                        subtitle = DesktopStrings["d_show_motion_artwork_when_it_is_available", "Show motion artwork when it is available"],
                        checked = animatedCanvas,
                        onCheckedChange = onAnimatedCanvasChange,
                    )
                    if (animatedCanvas) {
                        SettingsDivider()
                        SettingsNavigationRow(
                            glyphIcon = RaagaIcons.Spotify,
                            glyphColor = Color(0xFF1ED760),
                            title = DesktopStrings["spotify_canvas_setup", "Spotify Canvas setup"],
                            subtitle = if (spotifyCanvasReady) {
                                "Connected"
                            } else {
                                "To use Spotify Canvas, provide your Spotify sp_dc cookie."
                            },
                            onClick = onOpenSpotifyCanvasSetup,
                        )
                    }
                }
            }
            if (section == DesktopSettingsSection.MISCELLANEOUS) item {
                SettingsGroup(DesktopStrings["miscellaneous", "Miscellaneous"]) {
                    val hideAiSongs by AiSongs.hide.collectAsState()
                    SettingsToggle(
                        glyphIcon = Icons.Rounded.SmartToy,
                        glyphColor = Color(0xFF0A84FF),
                        title = DesktopStrings["hide_ai_songs", "Hide AI-generated songs"],
                        subtitle = DesktopStrings[
                            "hide_ai_songs_subtitle",
                            "Keeps songs from channels on the AiSList blocklist (AiSList, aisloplist.com, CC BY-NC 4.0) out of Home, search and radio",
                        ],
                        checked = hideAiSongs,
                        onCheckedChange = {
                            AiSongs.hide.value = it
                            DesktopPersistence().saveBoolean(KEY_HIDE_AI_SONGS, it)
                        },
                    )
                    SettingsDivider()
                    SettingsToggle(
                        glyphIcon = RaagaIcons.Shuffle,
                        glyphColor = Color(0xFF34C759),
                        title = DesktopStrings["d_dont_repeat_songs_in_current_session", "Don\u2019t repeat songs in current session"],
                        subtitle = DesktopStrings["d_autoplay_wont_suggest_a_song_already_played_or_suggested", "AutoPlay won\u2019t suggest a song already played or suggested this session"],
                        checked = dontRepeatSuggestions,
                        onCheckedChange = onDontRepeatSuggestionsChange,
                    )
                    SettingsDivider()
                    SettingsToggle(
                        glyphIcon = Icons.Rounded.Devices,
                        glyphColor = Color(0xFF5856D6),
                        title = DesktopStrings["d_tray_icon", "Tray icon"],
                        subtitle = DesktopStrings[
                            "d_show_raaga_in_the_system_tray_with_playback_controls",
                            "Show Raaga in the system tray, with playback controls",
                        ],
                        checked = trayIconEnabled,
                        onCheckedChange = onTrayIconChange,
                    )
                    if (trayIconEnabled) {
                        SettingsDivider()
                        SettingsToggle(
                            glyphIcon = Icons.Rounded.Headphones,
                            glyphColor = Color(0xFF8E8E93),
                            title = DesktopStrings["d_keep_playing_when_closed", "Keep playing when closed"],
                            subtitle = DesktopStrings[
                                "d_closing_the_window_leaves_raaga_in_the_tray_instead_o",
                                "Closing the window leaves Raaga in the tray instead of quitting",
                            ],
                            checked = closeToTray,
                            onCheckedChange = onCloseToTrayChange,
                        )
                    }
                    SettingsDivider()
                    val hideVolumeBar by DesktopAppearanceSettings.hideVolumeBar.collectAsState()
                    SettingsToggle(
                        glyphIcon = Icons.AutoMirrored.Rounded.VolumeDown,
                        glyphColor = Color(0xFFFF9500),
                        title = DesktopStrings["hide_volume_bar", "Hide volume bar"],
                        subtitle = DesktopStrings["hide_volume_bar_subtitle", "Removes the volume slider from the main player"],
                        checked = hideVolumeBar,
                        onCheckedChange = DesktopAppearanceSettings::setHideVolumeBar,
                    )
                }
            }
            if (section == DesktopSettingsSection.AUDIO_QUALITY) item {
                SettingsGroup(DesktopStrings["audio_quality", "Audio quality"]) {
                    if (settingsRowVisible(DesktopStrings["audio_quality", "Audio quality"])) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                DesktopGlyph(icon = RaagaIcons.Performance, color = Color(0xFF5AC8FA))
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(DesktopStrings["audio_quality", "Audio quality"], style = MaterialTheme.typography.bodyMedium, color = Color.White)
                                    Text(
                                        audioQuality.detail,
                                        color = DesktopSecondary,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(modifier = Modifier.padding(start = 40.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DesktopAudioQuality.entries.forEach { rung ->
                                    FilterChip(
                                        colors = desktopChipColors(),
                                        selected = audioQuality == rung,
                                        onClick = { onAudioQualityChange(rung) },
                                        label = { Text(rung.label) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (section == DesktopSettingsSection.LISTEN_TOGETHER) item {
                SettingsGroup(DesktopStrings["listen_together", "Listen together"]) {
                    SettingsNavigationRow(
                        glyphIcon = Icons.Rounded.Groups,
                        glyphColor = Color(0xFFFA2D48),
                        title = DesktopStrings["listen_together", "Listen together"],
                        subtitle = DesktopStrings["listen_together_create_subtitle", "Start a party and share the code."],
                        onClick = onOpenListenTogether,
                    )
                }
            }
            if (section == DesktopSettingsSection.AUDIO_OUTPUT) item {
                SettingsGroup(DesktopStrings["audio_output", "Audio output"]) {
                    SettingsNavigationRow(
                        glyphIcon = Icons.Rounded.Headphones,
                        glyphColor = Color(0xFFFF9500),
                        title = DesktopStrings["pipeline_output_device", "Output device"],
                        subtitle = DesktopAudioDevices.label(),
                        onClick = onOpenAudioOutput,
                    )
                }
            }
            if (section == DesktopSettingsSection.DOWNLOADS) item {
                SettingsGroup(DesktopStrings["download_channel_name", "Downloads"]) {
                    if (settingsRowVisible(DesktopStrings["download_channel_name", "Downloads"])) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                DesktopGlyph(icon = RaagaIcons.Download, color = Color(0xFF32ADE6))
                                Spacer(Modifier.width(12.dp))
                                Text(DesktopStrings["download_channel_name", "Downloads"], style = MaterialTheme.typography.bodyMedium, color = Color.White)
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(modifier = Modifier.padding(start = 40.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("STANDARD" to "Standard", "HIGH" to "High", "LOSSLESS" to "Lossless").forEach { (value, label) ->
                                    FilterChip(
                                        colors = desktopChipColors(),
                                        selected = downloadQuality == value,
                                        onClick = { onDownloadQualityChange(value) },
                                        label = { Text(label) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (section == DesktopSettingsSection.SOURCES) item {
                SettingsGroup(DesktopStrings["sources_order_header", "Sources · tried in this order"]) {
                    val sourcesHeading = DesktopStrings["sources_order_header", "Sources · tried in this order"]
                    val userAddedIds = sourceConfigs.inSourceOrder()
                        .filter(DesktopSourceConfig::isUserAdded)
                        .map(DesktopSourceConfig::id)
                    sourceConfigs.inSourceOrder().forEachIndexed { index, config ->
                        if (!settingsRowVisible(sourcesHeading, config.displayName)) return@forEachIndexed
                        if (index > 0) SettingsDivider()
                        DesktopSourceSettingsRow(
                            position = index + 1,
                            config = config,
                            status = if (config.kind == DesktopSourceKind.TIDAL || config.kind == DesktopSourceKind.QOBUZ) {
                                when {
                                    config.enabled && losslessVerified[config.kind] == true ->
                                        (losslessUntil[config.kind]?.let { until ->
                                            val at = com.music.raaga.data.sources.lossless.localDateTime(until)
                                            DesktopStrings.format("lossless_verified_until", at, fallback = "Verified · until $at")
                                        } ?: DesktopStrings["lossless_verified", "Verified"]) + " · ${config.kind.detail}"
                                    losslessExpired[config.kind] == true -> DesktopStrings["lossless_verify_expired", "Verification expired · turn on again"]
                                    else -> DesktopStrings["lossless_verify_on_enable", "Verifies when turned on"]
                                }
                            } else {
                                sourceStatus[config.id]
                            },
                            skippedByQuality = config.enabled && !audioQuality.permits(config.kind),
                            onEdit = if (config.kind.needsServer) {
                                { editingSource = config }
                            } else null,
                            onToggle = if (config.kind == DesktopSourceKind.YOUTUBE) {
                                null
                            } else {
                                {
                                    onSourceEnabledChange(config, it)
                                    if (config.kind == DesktopSourceKind.TIDAL || config.kind == DesktopSourceKind.QOBUZ) {
                                        if (it) verifyLossless(config) else DesktopLossless.provider(config.kind).session.forget()
                                    }
                                }
                            },
                            onMoveUp = if (userAddedIds.indexOf(config.id) > 0) {
                                { onMoveSource(config, -1) }
                            } else null,
                            onMoveDown = if (userAddedIds.indexOf(config.id) in 0 until userAddedIds.lastIndex) {
                                { onMoveSource(config, 1) }
                            } else null,
                        )
                    }
                    SettingsDivider()
                    SettingsRow(
                        glyphIcon = RaagaIcons.Plus,
                        glyphColor = Color(0xFF2C2C2E),
                        glyphTint = DesktopAccent,
                        title = "Add a source",
                        subtitle = DesktopSourceKind.ADDON.detail,
                        onClick = {
                            editingSource = DesktopSourceConfig(
                                id = UUID.randomUUID().toString(),
                                kind = DesktopSourceKind.ADDON,
                            )
                        },
                    )
                    SettingsDivider()
                    SettingsToggle(
                        title = DesktopStrings["direct_source_stream", "Direct Source Stream"],
                        subtitle = DesktopStrings[
                            if (partyState.inParty) "direct_source_stream_in_party" else "direct_source_stream_subtitle",
                            if (partyState.inParty) "Off while you're in a Listen Together party" else "Play from sources above YouTube from the first note, no mid-song swap",
                        ],
                        checked = directSourceStream && !partyState.inParty,
                        onCheckedChange = { DesktopPersistence().saveDirectSourceStream(it) },
                        enabled = !partyState.inParty,
                    )
                }
            }
            if (section == DesktopSettingsSection.ACCOUNT) item {
                SettingsGroup("Discord Rich Presence") {
                    val discordEnabled by DesktopDiscordRpc.enabled.collectAsState()
                    val localDiscord by DesktopDiscordRpc.localClient.collectAsState()
                    val discordUsername by DesktopDiscordRpc.username.collectAsState()
                    val discordToken by DesktopDiscordRpc.token.collectAsState()
                    val ipcUser by DesktopDiscordRpc.ipcUser.collectAsState()
                    val discordSubtitle = when {
                        !discordEnabled -> "Disabled"
                        discordToken.isNotBlank() -> "Connected as @$discordUsername"
                        localDiscord -> "Connected as @${ipcUser?.username ?: "Discord Desktop"}"
                        else -> "Enabled — will display activity when Discord is open"
                    }
                    SettingsToggle(
                        glyphIcon = RaagaIcons.Discord,
                        glyphColor = Color(0xFF5865F2),
                        title = "Show what I am playing",
                        subtitle = discordSubtitle,
                        checked = discordEnabled,
                        onCheckedChange = DesktopDiscordRpc::setEnabled,
                    )
                    SettingsDivider()
                    SettingsRow(
                        glyphIcon = RaagaIcons.Discord,
                        glyphColor = Color(0xFF5865F2),
                        title = when {
                            discordToken.isNotBlank() -> "Discord Account: @$discordUsername"
                            localDiscord -> "Discord Desktop: @${ipcUser?.username ?: "Connected"}"
                            else -> "Connect Discord Account"
                        },
                        subtitle = when {
                            discordToken.isNotBlank() -> "Connected to Discord • Tap to switch account or disconnect"
                            localDiscord -> "Local Discord app connected with zero login required"
                            else -> "Open Discord on PC or connect via browser session"
                        },
                        onClick = onOpenDiscordToken,
                    )
                    SettingsDivider()
                    SettingsRow(
                        glyphIcon = Icons.Rounded.Tune,
                        glyphColor = Color(0xFF7289DA),
                        title = "Configure Discord Rich Presence",
                        subtitle = "Customize status, activity verb, song title formatting, buttons & preview",
                        onClick = onOpenIntegrations,
                    )
                }
                SettingsGroup(DesktopStrings["d_account", "Account"]) {
                    val spotifyAuth by DesktopSpotifyAuthManager.authState.collectAsState()
                    val spotifySubtitle = when (val state = spotifyAuth) {
                        is DesktopSpotifyAuthState.LoggedIn -> "Connected as ${state.displayName} • Liked Songs & Playlists"
                        is DesktopSpotifyAuthState.LoggingIn -> "Connecting to Spotify in browser…"
                        else -> "Connect account to sync Liked Songs & import playlists"
                    }
                    val spotifyValue = when (val state = spotifyAuth) {
                        is DesktopSpotifyAuthState.LoggedIn -> state.displayName
                        is DesktopSpotifyAuthState.LoggingIn -> "Connecting…"
                        else -> "Connect"
                    }
                    SettingsRow(
                        glyphIcon = RaagaIcons.Spotify,
                        glyphColor = Color(0xFF1ED760),
                        title = "Spotify",
                        subtitle = spotifySubtitle,
                        value = spotifyValue,
                        onClick = onOpenSpotify,
                    )
                    SettingsDivider()
                    SettingsRow(
                        glyphIcon = Icons.Rounded.Share,
                        glyphColor = Color(0xFF636366),
                        title = DesktopStrings["account_integrations", "Account & integrations"],
                        subtitle = "Discord, Last.fm and ListenBrainz scrobbling",
                        onClick = onOpenIntegrations,
                    )
                }
            }
            if (section == DesktopSettingsSection.SHORTCUTS) item {
                DesktopShortcutsEditor(filterQuery = settingsQuery)
            }
            if (section == DesktopSettingsSection.MISCELLANEOUS) item {
                if (settingsQuery.isBlank() && onCheckForUpdates != null) {
                    DesktopSettingsUpdatesHero(onCheckNow = onCheckForUpdates)
                }
                SettingsGroup("Community & Links") {
                    SettingsRow(
                        glyphIcon = RaagaIcons.Discord,
                        glyphColor = Color(0xFF5865F2),
                        title = "Discord Community",
                        subtitle = "Join the official Raaga Discord server for announcements & support",
                        onClick = { DesktopExternalLinks.open("https://discord.gg/yGV2HqhSk") },
                    )
                    SettingsDivider()
                    SettingsRow(
                        glyphIcon = Icons.Rounded.PhoneAndroid,
                        glyphColor = Color(0xFF3DDC84),
                        title = "Mobile App",
                        subtitle = "Download Raaga for Android on raaga.me",
                        onClick = { DesktopExternalLinks.open("https://raaga.me") },
                    )
                }
            }
            }
            item {
                DesktopSettingsFooter(
                    onLicenses = onOpenLicenses,
                    onCheckForUpdates = onCheckForUpdates,
                )
            }
        }
        }
        }
        }
    }

    editingSource?.let { config ->
        DesktopSourceEditorDialog(
            config = config,
            configuredSources = sourceConfigs,
            isNew = sourceConfigs.none { it.id == config.id },
            status = sourceStatus[config.id],
            onDismiss = { editingSource = null },
            onSave = {
                onSaveSource(it)
                editingSource = null
            },
            onRemove = {
                onRemoveSource(config)
                editingSource = null
            },
            onTest = onTestSource,
        )
    }
}

/** The line at the foot of the settings sheet, as Android has it. */
@Composable
private fun DesktopSettingsFooter(
    onLicenses: () -> Unit,
    onCheckForUpdates: (() -> Unit)? = null,
) {
    val version = remember {
        System.getProperty("raaga.version")
            ?: "2.1.7"
    }
    val linkStyles = TextLinkStyles(
        style = SpanStyle(color = DesktopAccent, textDecoration = TextDecoration.Underline),
    )
    Text(
        text = buildAnnotatedString {
            append("Raaga $version  •  ")
            if (onCheckForUpdates != null) {
                withLink(LinkAnnotation.Clickable("updates", linkStyles) { onCheckForUpdates() }) {
                    append("Check for updates")
                }
                append("  •  ")
            }
            withLink(LinkAnnotation.Clickable("licenses", linkStyles) { onLicenses() }) {
                append("Licenses")
            }
        },
        style = MaterialTheme.typography.labelSmall,
        color = DesktopSecondary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp),
    )
}

/** Everything this build is assembled from, and the terms each part came under. A page of Settings. */
