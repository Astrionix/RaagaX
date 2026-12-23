package com.music.raaga.desktop

import androidx.compose.runtime.CompositionLocalProvider
import com.music.raaga.ui.player.PlayerPlatform
import com.music.raaga.data.DebugLog
import com.music.raaga.data.MonotonicClock
import com.music.raaga.data.TrackLog
import com.music.raaga.data.YouTubeAddressFamily
import com.music.raaga.data.aifilter.AiSongs
import com.music.raaga.data.innertube.InnerTubeXResolver
import com.music.raaga.data.innertube.StreamResolver
import com.music.raaga.data.lyrics.LyricsTranslation
import com.music.raaga.playback.Karaoke
import com.music.raaga.ui.player.trimArtworkBlurCacheWhenHidden
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import raaga.desktopapp.generated.resources.Res
import raaga.desktopapp.generated.resources.logo
import java.awt.Dimension
import java.awt.Rectangle
import java.awt.Toolkit
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.painterResource

fun main(args: Array<String>) {
    if ("--potoken-helper" in args) {
        DesktopPoTokenHelperMain.run()
        return
    }
    if ("--spotify-helper" in args) {
        DesktopSpotifyHelperMain.run()
        return
    }
    DesktopWindowVisibility.install()
    Karaoke.autoWarmEnabled = false
    DesktopImageLoader.install()
    DesktopLossless.install()
    com.music.raaga.data.spotify.SpotifyLibrary.auth = com.music.raaga.data.spotify.SpotifyLibrary.Auth {
        val bearer = DesktopSpotifyToken.accessToken() ?: return@Auth null
        com.music.raaga.data.spotify.SpotifyLibrary.Tokens(bearer, DesktopSpotifyToken.clientToken())
    }
    com.music.raaga.data.spotify.SpotifyAccount.isLikeSyncEnabled = { DesktopAppUiHost.spotifyLikeSync.value }
    com.music.raaga.data.spotify.SpotifyAccount.onClearSpotifySections = {
        val hidden = DesktopAppUiHost.homeHiddenSections.value
        if (!hidden.containsAll(com.music.raaga.data.SPOTIFY_SECTIONS)) {
            DesktopAppUiHost.setHomeSections(
                DesktopAppUiHost.homeSectionOrder.value,
                hidden + com.music.raaga.data.SPOTIFY_SECTIONS,
            )
        }
    }
    // The player is the phone's, from the shared UI module; this is what it reads underneath.
    PlayerPlatform.install(DesktopPlayerHost)
    com.music.raaga.ui.AppUi.install(DesktopAppUiHost)
    // The data layer both apps share logs through here, and keeps translated
    // lyrics beside the rest of the desktop's cache.
    DebugLog.sink = DebugLog.Sink { level, tag, message, error ->
        DesktopTrackLog.log("$tag/$level: $message" + (error?.let { " (${it.message})" } ?: ""))
    }
    LyricsTranslation.cacheDir = DesktopMediaCache.directory.toFile()
    AiSongs.cacheDir = DesktopMediaCache.directory.toFile()
    com.music.raaga.data.spotify.SpotifyImporter.initCache(
        java.io.File(DesktopMediaCache.directory.toFile(), "spotify_match_cache_v1.json"),
    )
    AiSongs.warmUp()
    // On unless the listener turned it off; see AiSongs.
    AiSongs.hide.value = DesktopPersistence().boolean(KEY_HIDE_AI_SONGS, true)
    // YouTube playback is the phone's StreamResolver over InnerTubeX, with BotGuard PoTokens
    // minted in JavaFX's WebView where the phone uses Android's.
    TrackLog.echo = { level, tag, message, error ->
        DesktopTrackLog.log("$tag/$level: $message" + (error?.let { " (${it.message})" } ?: ""))
    }
    StreamResolver.maxKbps = {
        DesktopStreamClient.ceiling.get() ?: DesktopSourceRegistry.ceiling(null).maxKbps
    }
    val networkPrefs = DesktopPersistence()
    YouTubeAddressFamily.install(
        object : YouTubeAddressFamily.Store {
            override fun read(): String? = networkPrefs.stringOrNull("youtube_ipv4_networks")
            override fun write(value: String) = networkPrefs.saveString("youtube_ipv4_networks", value)
        },
    )
    YouTubeAddressFamily.networkKey = desktopNetworkKeyProvider()
    InnerTubeXResolver.init(
        filesDir = DesktopMediaCache.directory.toFile(),
        store = DesktopInnerTubeXStore,
        poTokenProvider = DesktopPoTokenProcessClient.asTokenProvider(),
        warmOnInit = false,
    )
    // The public "apps open right now" count; see Presence.
    DesktopPresence.install()
    desktopMain()
}

private fun desktopNetworkKeyProvider(): () -> String {
    val lock = Any()
    var cachedKey = YouTubeAddressFamily.UNKNOWN_NETWORK
    var cachedAtMs = 0L
    return {
        val now = MonotonicClock.nowMs()
        synchronized(lock) {
            if (now - cachedAtMs < 5_000L && cachedKey != YouTubeAddressFamily.UNKNOWN_NETWORK) {
                cachedKey
            } else {
                val computed = runCatching {
                    java.net.NetworkInterface.getNetworkInterfaces()
                        ?.asSequence()
                        ?.filter { runCatching { it.isUp && !it.isLoopback && !it.isVirtual }.getOrDefault(false) }
                        ?.flatMap { iface ->
                            iface.interfaceAddresses.asSequence().mapNotNull { addr ->
                                val host = addr.address?.hostAddress?.substringBefore('%') ?: return@mapNotNull null
                                "${iface.name}:$host/${addr.networkPrefixLength}"
                            }
                        }
                        ?.sorted()
                        ?.joinToString("|")
                        ?.takeIf { it.isNotBlank() }
                }.getOrNull() ?: YouTubeAddressFamily.UNKNOWN_NETWORK
                cachedKey = computed
                cachedAtMs = now
                computed
            }
        }
    }
}

private fun desktopMain() = application {
    // Closing puts the window away rather than ending the process, while there is a tray icon to
    // bring it back from — see [DesktopWindowVisibility].
    val visible by DesktopWindowVisibility.visible.collectAsState()
    val renderActive by DesktopWindowVisibility.renderActive.collectAsState()
    val state = rememberWindowState(width = 1_220.dp, height = 780.dp)
    LaunchedEffect(visible) {
        if (visible && state.isMinimized) {
            state.isMinimized = false
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.isMinimized }.collect(DesktopWindowVisibility::setMinimized)
    }
    LaunchedEffect(renderActive) {
        if (!renderActive) {
            kotlinx.coroutines.delay(5_000L)
            DesktopArtworkCache.trimWhenHidden()
            trimArtworkBlurCacheWhenHidden()
        }
    }
    // Hoisted so the player can fill the screen and the caption buttons can maximize — see
    // [DesktopWindowMode].
    val placement by DesktopWindowMode.placement.collectAsState()
    LaunchedEffect(placement) { state.placement = placement }
    // ...and back, for the times the window is moved between placements by something that is not
    // us; see [DesktopWindowMode.adopt].
    LaunchedEffect(state) {
        snapshotFlow { state.placement }.collect(DesktopWindowMode::adopt)
    }
    val maximized by DesktopWindowMode.maximized.collectAsState()
    LaunchedEffect(maximized) {
        if (DesktopPlatform.isMac) {
            DesktopMacFrame.updateCornerRadius(maximized)
        }
    }
    val quitApp: () -> Unit = {
        DesktopWindowVisibility.performShutdown()
        exitApplication()
        kotlin.system.exitProcess(0)
    }
    Window(
        onCloseRequest = { if (DesktopWindowVisibility.onCloseRequest()) quitApp() },
        visible = visible,
        title = "Raaga",
        icon = painterResource(Res.drawable.logo),
        state = state,
        // No system title bar on Windows, where the application draws its own instead — see
        // [DesktopWindowChrome].
        undecorated = DesktopPlatform.drawsOwnWindowFrame,
        // Spotify-style solid opaque window: pure pitch-black canvas, no transparent edge or desktop show-through
        transparent = false,
        resizable = true,
    ) {
        val composeWindow = window
        val openingSize = remember { state.size }
        LaunchedEffect(composeWindow) {
            DesktopWindowVisibility.attachWindow(composeWindow)
            composeWindow.background = java.awt.Color.BLACK
            composeWindow.contentPane.background = java.awt.Color.BLACK
            (composeWindow.contentPane as? javax.swing.JComponent)?.isOpaque = true
            composeWindow.rootPane.isOpaque = true
            // AWT measures this in device pixels while Compose's window state is in dp. Keeping
            // the scale in the conversion makes the usable minimum consistent on every display.
            val transform = composeWindow.graphicsConfiguration.defaultTransform
            composeWindow.minimumSize = Dimension(
                (MIN_WINDOW_WIDTH_DP * transform.scaleX).roundToInt(),
                (MIN_WINDOW_HEIGHT_DP * transform.scaleY).roundToInt(),
            )
            // Setting AWT's minimum during the first composition can resize the native peer to
            // that minimum without updating Compose's state. Compose would then keep laying out a
            // 1220dp surface inside a 900dp window, cropping the right edge and putting its resize
            // boundary off-screen until a maximize/restore cycle synchronised the two. Re-assert
            // the requested opening size on the native peer so both layers start in agreement,
            // while strictly respecting the display work area so the taskbar is never obscured.
            val gc = composeWindow.graphicsConfiguration
            val screen = gc.bounds
            val insets = Toolkit.getDefaultToolkit().getScreenInsets(gc)
            val workWidth = screen.width - insets.left - insets.right
            val workHeight = screen.height - insets.top - insets.bottom

            val targetWidth = (openingSize.width.value * transform.scaleX).roundToInt().coerceAtMost(workWidth)
            val targetHeight = (openingSize.height.value * transform.scaleY).roundToInt().coerceAtMost(workHeight)
            composeWindow.size = Dimension(targetWidth, targetHeight)

            if (DesktopPlatform.drawsOwnWindowFrame) {
                val currentLoc = composeWindow.location
                val maxX = (screen.x + insets.left + workWidth - targetWidth).coerceAtLeast(screen.x + insets.left)
                val maxY = (screen.y + insets.top + workHeight - targetHeight).coerceAtLeast(screen.y + insets.top)
                val clampedX = currentLoc.x.coerceIn(screen.x + insets.left, maxX)
                val clampedY = currentLoc.y.coerceIn(screen.y + insets.top, maxY)
                composeWindow.setLocation(clampedX, clampedY)

                if (!DesktopWindowsFrame.hasNativeFrame) {
                    composeWindow.maximizedBounds = Rectangle(
                        screen.x + insets.left,
                        screen.y + insets.top,
                        workWidth,
                        workHeight,
                    )
                }
            }

            val updateMaximizedBounds = {
                if (DesktopPlatform.drawsOwnWindowFrame && !DesktopWindowsFrame.hasNativeFrame) {
                    val currentGc = composeWindow.graphicsConfiguration
                    val s = currentGc.bounds
                    val ins = Toolkit.getDefaultToolkit().getScreenInsets(currentGc)
                    composeWindow.maximizedBounds = Rectangle(
                        s.x + ins.left,
                        s.y + ins.top,
                        s.width - ins.left - ins.right,
                        s.height - ins.top - ins.bottom,
                    )
                } else if (DesktopWindowsFrame.hasNativeFrame) {
                    composeWindow.maximizedBounds = null
                }
            }
            val checkMaximizedState = {
                if (DesktopPlatform.isWindows) {
                    val isZoomed = DesktopWindowsFrame.isZoomed()
                    if (isZoomed && DesktopWindowMode.placement.value != WindowPlacement.Maximized) {
                        DesktopWindowMode.adopt(WindowPlacement.Maximized)
                    } else if (!isZoomed && DesktopWindowMode.placement.value == WindowPlacement.Maximized) {
                        DesktopWindowMode.adopt(WindowPlacement.Floating)
                    }
                }
            }
            composeWindow.addComponentListener(object : java.awt.event.ComponentAdapter() {
                override fun componentMoved(e: java.awt.event.ComponentEvent?) {
                    updateMaximizedBounds()
                    checkMaximizedState()
                }
                override fun componentResized(e: java.awt.event.ComponentEvent?) {
                    updateMaximizedBounds()
                    checkMaximizedState()
                }
            })
            composeWindow.addWindowStateListener { event ->
                checkMaximizedState()
                val rawState = event?.newState ?: composeWindow.extendedState
                DesktopWindowVisibility.setMinimized((rawState and java.awt.Frame.ICONIFIED) != 0)
            }
            if (DesktopPlatform.isWindows && DesktopWindowsFrame.install(composeWindow)) {
                composeWindow.background = java.awt.Color(0x06, 0x06, 0x08)
                composeWindow.contentPane?.background = java.awt.Color(0x06, 0x06, 0x08)
                if (DesktopWindowsFrame.hasNativeFrame) {
                    composeWindow.maximizedBounds = null
                }
                DesktopWindowBackdrop.apply()
            } else if (DesktopPlatform.isMac && DesktopMacFrame.install(composeWindow)) {
                DesktopWindowBackdrop.apply()
            }
        }
        val actions = remember {
            DesktopWindowActions(
                minimize = {
                    if (!DesktopWindowsFrame.minimize() && !DesktopMacFrame.minimize()) {
                        state.isMinimized = true
                    }
                },
                toggleMaximize = {
                    if (DesktopPlatform.drawsOwnWindowFrame && !DesktopWindowsFrame.hasNativeFrame) {
                        val currentGc = composeWindow.graphicsConfiguration
                        val screen = currentGc.bounds
                        val insets = Toolkit.getDefaultToolkit().getScreenInsets(currentGc)
                        composeWindow.maximizedBounds = Rectangle(
                            screen.x + insets.left,
                            screen.y + insets.top,
                            screen.width - insets.left - insets.right,
                            screen.height - insets.top - insets.bottom,
                        )
                    }
                    if (DesktopPlatform.isWindows && DesktopWindowsFrame.toggleMaximize()) {
                        DesktopWindowMode.toggleMaximized()
                        return@DesktopWindowActions
                    }
                    DesktopWindowMode.toggleMaximized()
                },
                // The same door the system's close button went through, so the tray keeps the
                // process alive exactly as it did before.
                close = { if (DesktopWindowVisibility.onCloseRequest()) quitApp() },
            )
        }
        CompositionLocalProvider(
            LocalDesktopWindowActions provides actions,
            LocalDesktopWindowScope provides this,
        ) {
            RaagaDesktopApp()
        }
    }
}

private const val MIN_WINDOW_WIDTH_DP = 900.0
private const val MIN_WINDOW_HEIGHT_DP = 600.0

/** Desktop's own key for [AiSongs.hide], which the phone keeps in AppSettings. */
internal const val KEY_HIDE_AI_SONGS = "hide_ai_songs"
