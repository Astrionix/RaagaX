package com.music.raaga.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.raaga.data.innertube.InnertubeParser
import com.music.raaga.data.model.BrowseItem
import com.music.raaga.data.model.BrowseType
import com.music.raaga.data.model.EntityType
import com.music.raaga.data.model.ROW_ART_PX
import com.music.raaga.data.model.SearchHistoryEntity
import com.music.raaga.data.model.SearchResult
import com.music.raaga.data.model.Song
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.delay

internal data class QuickCommandItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val keywords: String,
    val icon: ImageVector,
    val shortcut: DesktopCommand? = null,
    val onRun: () -> Unit,
)

private sealed interface QuickPaletteEntry {
    val stableKey: String

    data class Header(val title: String) : QuickPaletteEntry {
        override val stableKey: String = "hdr:$title"
    }

    data class Action(val action: QuickCommandItem) : QuickPaletteEntry {
        override val stableKey: String = "act:${action.id}"
    }

    data class Recent(val entity: SearchHistoryEntity) : QuickPaletteEntry {
        override val stableKey: String = "rec:${entity.id}"
    }

    data class Hit(val result: SearchResult) : QuickPaletteEntry {
        override val stableKey: String = when (result) {
            is SearchResult.TopTrack -> "top:${result.song.videoId}"
            is SearchResult.Track -> "trk:${result.song.videoId}"
            is SearchResult.Browse -> "brw:${result.item.browseId}"
        }
    }

    data class Suggestion(val query: String) : QuickPaletteEntry {
        override val stableKey: String = "sug:$query"
    }

    data class SubmitSearch(val query: String) : QuickPaletteEntry {
        override val stableKey: String = "go:$query"
    }
}

internal class QuickSearchCallbacks(
    val onNavigate: (DesktopDestination) -> Unit,
    val onOpenSettings: () -> Unit,
    val onOpenShortcuts: () -> Unit,
    val onOpenConnect: () -> Unit,
    val onOpenAudioOutput: () -> Unit,
    val onOpenJam: () -> Unit,
    val onToggleQueue: () -> Unit,
    val onTogglePlayPause: () -> Unit,
    val onExpandPlayer: () -> Unit,
    val onOpenImmersiveStage: () -> Unit,
    val onToggleSidebar: () -> Unit,
    val onOpenWrapped: () -> Unit = {},
    val onOpenWrappedStory: () -> Unit = {},
    val onSubmitSearch: (String) -> Unit,
    val onPlaySong: (Song) -> Unit,
    val onOpenArtist: (String, String) -> Unit,
    val onOpenCollection: (BrowseItem) -> Unit,
)

@Composable
internal fun DesktopQuickSearchDialog(
    initialQuery: String = "",
    hasActiveSong: Boolean,
    callbacks: QuickSearchCallbacks,
    onDismiss: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    var text by remember { mutableStateOf(initialQuery) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var entities by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    val recent by DesktopSearchHistory.recent.collectAsState()
    val keyRev by DesktopKeyMap.revision.collectAsState()

    val actions = remember(hasActiveSong) {
        buildList {
            add(QuickCommandItem("home", "Home", "Navigate to Home feed", "home listen now start", Icons.Rounded.Home, DesktopCommand.OPEN_HOME) {
                callbacks.onNavigate(DesktopDestination.LISTEN_NOW)
            })
            add(QuickCommandItem("explore", "Explore", "Moods, genres and charts", "explore moods genres discover", Icons.Rounded.Explore) {
                callbacks.onNavigate(DesktopDestination.EXPLORE)
            })
            add(QuickCommandItem("library", "Your Library", "Saved artists, albums and playlists", "library collections", Icons.Rounded.LibraryMusic) {
                callbacks.onNavigate(DesktopDestination.LIBRARY)
            })
            add(QuickCommandItem("liked", "Liked Songs", "All your liked tracks", "liked favorites heart", Icons.Rounded.Favorite) {
                callbacks.onNavigate(DesktopDestination.LIKED_SONGS)
            })
            add(QuickCommandItem("downloads", "Downloads", "Offline downloaded tracks", "downloads offline cache", Icons.Rounded.Download) {
                callbacks.onNavigate(DesktopDestination.DOWNLOADS)
            })
            add(QuickCommandItem("local", "Local Music", "Tracks from your music folder", "local music files folder", Icons.Rounded.Folder) {
                callbacks.onNavigate(DesktopDestination.LOCAL_MUSIC)
            })
            add(QuickCommandItem("history", "Listening History", "Recently played tracks", "history recent played", Icons.Rounded.History) {
                callbacks.onNavigate(DesktopDestination.HISTORY)
            })
            add(QuickCommandItem("wrapped", "Wrapped Hub", "Your listening stats, charts & cards", "wrapped replay stats top songs artists", Icons.Rounded.AutoAwesome) {
                callbacks.onOpenWrapped()
            })
            add(QuickCommandItem("wrapped_story", "Play Wrapped Story", "Launch full-screen animated Wrapped story", "wrapped story annual replay cards", Icons.Rounded.PlayArrow) {
                callbacks.onOpenWrappedStory()
            })
            if (hasActiveSong) {
                add(QuickCommandItem("play_pause", "Play / Pause", "Toggle current playback", "play pause toggle music", Icons.Rounded.PlayArrow, DesktopCommand.PLAY_PAUSE) {
                    callbacks.onTogglePlayPause()
                })
                add(QuickCommandItem("stage", "Immersive Lyrics Stage", "Full-bleed ambient lyrics & timepiece", "immersive stage lyrics ambient timepiece", Icons.Rounded.AutoAwesome, DesktopCommand.IMMERSIVE_STAGE) {
                    callbacks.onOpenImmersiveStage()
                })
                add(QuickCommandItem("expand", "Expanded Player", "Open fullscreen player view", "expand now playing player", Icons.Rounded.OpenInFull, DesktopCommand.EXPAND_PLAYER) {
                    callbacks.onExpandPlayer()
                })
            }
            add(QuickCommandItem("output", "Audio Output", "Switch speaker or DAC device", "audio output speaker headphones dac", Icons.Rounded.Headphones) {
                callbacks.onOpenAudioOutput()
            })
            add(QuickCommandItem("connect", "Connect to Phone", "Hand off playback on LAN", "connect phone transfer remote lan", Icons.Rounded.Devices) {
                callbacks.onOpenConnect()
            })
            add(QuickCommandItem("jam", "Raaga Jam", "Listen together with friends", "jam listen together party", Icons.Rounded.Groups) {
                callbacks.onOpenJam()
            })
            add(QuickCommandItem("queue", "Queue Panel", "Show or hide the Up Next panel", "queue up next", Icons.AutoMirrored.Rounded.QueueMusic, DesktopCommand.TOGGLE_QUEUE) {
                callbacks.onToggleQueue()
            })
            add(QuickCommandItem("sidebar", "Toggle Library Sidebar", "Collapse or expand sidebar", "sidebar collapse expand panel", Icons.Rounded.LibraryMusic, DesktopCommand.TOGGLE_SIDEBAR) {
                callbacks.onToggleSidebar()
            })
            add(QuickCommandItem("shortcuts", "Keyboard Shortcuts", "View or rebind hotkeys", "shortcuts keymap hotkeys bindings", Icons.Rounded.Keyboard, DesktopCommand.OPEN_SHORTCUTS) {
                callbacks.onOpenShortcuts()
            })
            add(QuickCommandItem("settings", "Settings", "Preferences, audio, appearance & storage", "settings preferences options config", Icons.Rounded.Settings, DesktopCommand.OPEN_SETTINGS) {
                callbacks.onOpenSettings()
            })
        }
    }

    LaunchedEffect(text) {
        val q = text.trim()
        if (q.length < 2) {
            suggestions = emptyList()
            entities = emptyList()
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(160L)
        val payload: InnertubeParser.SearchSuggestionsPayload? =
            DesktopSearchClient.searchSuggestionsPayload(q).getOrNull()
        suggestions = payload?.queries.orEmpty().take(5)
        entities = payload?.entities.orEmpty().take(6)
        searching = false
    }

    val trimmed = text.trim()
    val entries = remember(trimmed, actions, recent, entities, suggestions) {
        buildList {
            if (trimmed.isEmpty()) {
                add(QuickPaletteEntry.Header("Quick actions"))
                actions.take(7).forEach { add(QuickPaletteEntry.Action(it)) }
                if (recent.isNotEmpty()) {
                    add(QuickPaletteEntry.Header("Recent"))
                    recent.take(6).forEach { add(QuickPaletteEntry.Recent(it)) }
                }
            } else {
                val words = trimmed.lowercase().split(' ').filter { it.isNotBlank() }
                val matchedActions = actions.filter { cmd ->
                    val hay = "${cmd.title} ${cmd.subtitle} ${cmd.keywords}".lowercase()
                    words.all { it in hay }
                }.take(5)
                if (matchedActions.isNotEmpty()) {
                    add(QuickPaletteEntry.Header("Commands"))
                    matchedActions.forEach { add(QuickPaletteEntry.Action(it)) }
                }
                if (entities.isNotEmpty()) {
                    add(QuickPaletteEntry.Header("Music"))
                    entities.forEach { add(QuickPaletteEntry.Hit(it)) }
                }
                if (suggestions.isNotEmpty()) {
                    add(QuickPaletteEntry.Header("Suggestions"))
                    suggestions.forEach { add(QuickPaletteEntry.Suggestion(it)) }
                }
                add(QuickPaletteEntry.SubmitSearch(trimmed))
            }
        }
    }

    val selectableIndices = remember(entries) {
        entries.mapIndexedNotNull { index, item ->
            if (item is QuickPaletteEntry.Header) null else index
        }
    }
    var selectedSlot by remember(entries) { mutableIntStateOf(0) }
    val selectedEntryIndex = selectableIndices.getOrElse(selectedSlot.coerceIn(0, (selectableIndices.size - 1).coerceAtLeast(0))) { -1 }
    val listState = rememberLazyListState()

    fun execute(entry: QuickPaletteEntry) {
        when (entry) {
            is QuickPaletteEntry.Header -> Unit
            is QuickPaletteEntry.Action -> {
                onDismiss()
                entry.action.onRun()
            }
            is QuickPaletteEntry.Recent -> {
                onDismiss()
                when (entry.entity.entityType) {
                    EntityType.ARTIST -> callbacks.onOpenArtist(entry.entity.id, entry.entity.title)
                    EntityType.ALBUM, EntityType.PLAYLIST -> callbacks.onOpenCollection(
                        BrowseItem(
                            browseId = entry.entity.id,
                            title = entry.entity.title,
                            subtitle = entry.entity.subtitle,
                            thumbnailUrl = entry.entity.artworkUrl,
                            type = if (entry.entity.entityType == EntityType.ALBUM) BrowseType.ALBUM else BrowseType.PLAYLIST,
                        ),
                    )
                    else -> callbacks.onSubmitSearch(entry.entity.title)
                }
            }
            is QuickPaletteEntry.Hit -> {
                onDismiss()
                when (val r = entry.result) {
                    is SearchResult.TopTrack -> callbacks.onPlaySong(r.song)
                    is SearchResult.Track -> callbacks.onPlaySong(r.song)
                    is SearchResult.Browse -> when (r.item.type) {
                        BrowseType.ARTIST -> callbacks.onOpenArtist(r.item.browseId, r.item.title)
                        else -> callbacks.onOpenCollection(r.item)
                    }
                }
            }
            is QuickPaletteEntry.Suggestion -> {
                onDismiss()
                callbacks.onSubmitSearch(entry.query)
            }
            is QuickPaletteEntry.SubmitSearch -> {
                onDismiss()
                callbacks.onSubmitSearch(entry.query)
            }
        }
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    DisposableEffect(Unit) {
        DesktopTypingFocus.modalInputOpen = true
        onDispose { DesktopTypingFocus.modalInputOpen = false }
    }

    LaunchedEffect(selectedEntryIndex) {
        if (selectedEntryIndex >= 0) {
            runCatching { listState.animateScrollToItem(selectedEntryIndex) }
        }
    }

    val shape = RoundedCornerShape(20.dp)
    val haze = LocalDesktopHaze.current
    val glassEnabled = !DesktopAppearanceSettings.reduceDynamicBlur.collectAsState().value

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(onClick = onDismiss)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> {
                        onDismiss()
                        true
                    }
                    Key.DirectionDown -> {
                        if (selectableIndices.isNotEmpty()) {
                            selectedSlot = (selectedSlot + 1) % selectableIndices.size
                        }
                        true
                    }
                    Key.DirectionUp -> {
                        if (selectableIndices.isNotEmpty()) {
                            selectedSlot = if (selectedSlot <= 0) selectableIndices.lastIndex else selectedSlot - 1
                        }
                        true
                    }
                    Key.Tab -> {
                        if (selectableIndices.isNotEmpty()) {
                            selectedSlot = if (event.isShiftPressed) {
                                if (selectedSlot <= 0) selectableIndices.lastIndex else selectedSlot - 1
                            } else {
                                (selectedSlot + 1) % selectableIndices.size
                            }
                        }
                        true
                    }
                    Key.Enter -> {
                        if (event.isShiftPressed && trimmed.isNotBlank()) {
                            onDismiss()
                            callbacks.onSubmitSearch(trimmed)
                        } else {
                            entries.getOrNull(selectedEntryIndex)?.let(::execute)
                                ?: if (trimmed.isNotBlank()) {
                                    onDismiss()
                                    callbacks.onSubmitSearch(trimmed)
                                } else Unit
                        }
                        true
                    }
                    else -> false
                }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .padding(top = 78.dp, start = 20.dp, end = 20.dp)
                .widthIn(max = 620.dp)
                .fillMaxWidth()
                .clip(shape)
                .then(
                    if (glassEnabled && haze != null) {
                        Modifier.hazeEffect(
                            state = haze,
                            style = HazeStyle(
                                backgroundColor = Color(0xFF16161B),
                                tint = HazeTint(Color(0xFF16161B).copy(alpha = 0.80f)),
                                blurRadius = 28.dp,
                            ),
                        )
                    } else {
                        Modifier.background(Color(0xFF18181D))
                    },
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.08f)),
                    ),
                    shape = shape,
                )
                .specularRim(shape, strength = 0.55f)
                .pointerGlow(shape, radius = 260.dp, strength = 0.14f)
                .clickable(enabled = false) {},
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f)) {
                    if (text.isEmpty()) {
                        Text(
                            text = "Jump to a track, artist, command or setting…",
                            color = Color.White.copy(alpha = 0.42f),
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White, fontSize = 15.sp),
                        cursorBrush = SolidColor(Color.White),
                    )
                }
                if (searching) {
                    Text("Searching…", color = Color.White.copy(alpha = 0.45f), fontSize = 11.5.sp)
                    Spacer(Modifier.width(8.dp))
                }
                if (text.isNotEmpty()) {
                    IconButton(onClick = { text = "" }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(16.dp))
                    }
                } else {
                    DesktopKeycap("Esc")
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                itemsIndexed(entries, key = { _, e -> e.stableKey }) { index, entry ->
                    val selected = index == selectedEntryIndex
                    when (entry) {
                        is QuickPaletteEntry.Header -> {
                            Text(
                                text = entry.title.uppercase(),
                                color = Color.White.copy(alpha = 0.45f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                        is QuickPaletteEntry.Action -> {
                            val shortcutCaps = remember(keyRev, entry.action.shortcut) {
                                entry.action.shortcut?.let { DesktopKeyMap.keys(it).firstOrNull()?.caps }.orEmpty()
                            }
                            QuickPaletteRow(
                                selected = selected,
                                leading = {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color.White.copy(alpha = 0.08f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(entry.action.icon, contentDescription = null, tint = Color.White.copy(alpha = 0.86f), modifier = Modifier.size(18.dp))
                                    }
                                },
                                title = entry.action.title,
                                subtitle = entry.action.subtitle,
                                trailing = {
                                    if (shortcutCaps.isNotEmpty()) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            shortcutCaps.forEach { DesktopKeycap(it) }
                                        }
                                    }
                                },
                                onClick = { execute(entry) },
                            )
                        }
                        is QuickPaletteEntry.Recent -> {
                            QuickPaletteRow(
                                selected = selected,
                                leading = {
                                    DesktopArtwork(
                                        url = entry.entity.artworkUrl,
                                        modifier = Modifier.size(36.dp).clip(
                                            if (entry.entity.entityType == EntityType.ARTIST) CircleShape else RoundedCornerShape(6.dp),
                                        ),
                                        px = ROW_ART_PX,
                                    )
                                },
                                title = entry.entity.title,
                                subtitle = entry.entity.subtitle.ifBlank { entry.entity.entityType.name.lowercase() },
                                trailing = {
                                    IconButton(
                                        onClick = { DesktopSearchHistory.remove(entry.entity.id) },
                                        modifier = Modifier.size(26.dp),
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = Color.White.copy(alpha = 0.45f), modifier = Modifier.size(14.dp))
                                    }
                                },
                                onClick = { execute(entry) },
                            )
                        }
                        is QuickPaletteEntry.Hit -> {
                            val title: String
                            val subtitle: String
                            val art: String?
                            val round: Boolean
                            when (val r = entry.result) {
                                is SearchResult.TopTrack -> {
                                    title = r.song.title; subtitle = "Top hit • ${r.song.artist}"; art = r.song.thumbnailUrl; round = false
                                }
                                is SearchResult.Track -> {
                                    title = r.song.title; subtitle = "Song • ${r.song.artist}"; art = r.song.thumbnailUrl; round = false
                                }
                                is SearchResult.Browse -> {
                                    title = r.item.title; subtitle = r.item.subtitle; art = r.item.thumbnailUrl; round = r.item.type == BrowseType.ARTIST
                                }
                            }
                            QuickPaletteRow(
                                selected = selected,
                                leading = {
                                    DesktopArtwork(
                                        url = art,
                                        modifier = Modifier.size(36.dp).clip(if (round) CircleShape else RoundedCornerShape(6.dp)),
                                        px = ROW_ART_PX,
                                    )
                                },
                                title = title,
                                subtitle = subtitle,
                                onClick = { execute(entry) },
                            )
                        }
                        is QuickPaletteEntry.Suggestion -> {
                            QuickPaletteRow(
                                selected = selected,
                                leading = {
                                    Icon(Icons.Rounded.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(18.dp))
                                },
                                title = entry.query,
                                subtitle = "Search YouTube Music",
                                onClick = { execute(entry) },
                            )
                        }
                        is QuickPaletteEntry.SubmitSearch -> {
                            QuickPaletteRow(
                                selected = selected,
                                leading = {
                                    Icon(Icons.Rounded.Search, contentDescription = null, tint = Color(0xFF1DB954), modifier = Modifier.size(18.dp))
                                },
                                title = "Search for \"${entry.query}\"",
                                subtitle = "Open full search results page",
                                trailing = { DesktopKeycap("Enter") },
                                onClick = { execute(entry) },
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QuickHint("↑ ↓", "Navigate")
                QuickHint("Enter", "Open / Play")
                QuickHint("Shift+Enter", "Full search")
            }
        }
    }
}

@Composable
private fun QuickPaletteRow(
    selected: Boolean,
    leading: @Composable () -> Unit,
    title: String,
    subtitle: String,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val rowShape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(if (selected) Color.White.copy(alpha = 0.13f) else Color.Transparent)
            .then(if (selected) Modifier.border(0.75.dp, Color.White.copy(alpha = 0.16f), rowShape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { leading() }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) {
                Text(subtitle, color = Color.White.copy(alpha = 0.52f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
private fun QuickHint(keys: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        DesktopKeycap(keys)
        Text(text, color = Color.White.copy(alpha = 0.45f), fontSize = 11.5.sp)
    }
}
