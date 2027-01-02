package com.music.raaga.desktop

import com.music.raaga.data.connect.ConnectAddon
import com.music.raaga.data.connect.ConnectProtocol
import com.music.raaga.data.connect.ConnectRepeat
import com.music.raaga.data.connect.ConnectSecretProtector
import com.music.raaga.data.connect.ConnectStore
import com.music.raaga.data.connect.ConnectTrack
import com.music.raaga.data.connect.DesktopConnectManager
import com.music.raaga.data.connect.PlainSecretProtector
import com.music.raaga.data.connect.Queue
import com.music.raaga.data.connect.SealedBlob
import com.music.raaga.data.connect.State
import com.music.raaga.data.connect.formatConnectDuration
import com.music.raaga.data.connect.parseConnectDurationMs
import com.music.raaga.data.model.Song
import com.sun.jna.platform.win32.Crypt32Util
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.util.Base64

/**
 * Windows DPAPI protector for Desktop Connect pairing keys (falls back to plaintext
 * only on non-Windows hosts or if DPAPI is unavailable, with 0600 file perms on POSIX).
 */
private object PlatformSecretProtector : ConnectSecretProtector {
    private val isWindows = System.getProperty("os.name", "").contains("Windows", ignoreCase = true)

    override fun seal(plain: String): SealedBlob {
        if (!isWindows) return PlainSecretProtector.seal(plain)
        return runCatching {
            val encrypted = Crypt32Util.cryptProtectData(plain.toByteArray(Charsets.UTF_8))
            SealedBlob(sealed = true, data = Base64.getEncoder().encodeToString(encrypted))
        }.getOrElse {
            PlainSecretProtector.seal(plain)
        }
    }

    override fun unseal(blob: SealedBlob): String? {
        if (!blob.sealed) return blob.data
        if (!isWindows) return null
        return runCatching {
            val bytes = Base64.getDecoder().decode(blob.data)
            Crypt32Util.cryptUnprotectData(bytes).toString(Charsets.UTF_8)
        }.getOrNull()
    }
}

/**
 * Desktop lifecycle entry point for Raaga Connect (LAN-only encrypted WebSocket).
 */
object DesktopConnect {
    private val scope = CoroutineScope(Dispatchers.Main)

    var playbackEngine: DesktopPlaybackEngine? = null
    var onPlaySong: ((Song, Long, Boolean) -> Unit)? = null
    var onPlaySongsWithQueue: ((List<Song>, Int, Long, Boolean) -> Unit)? = null
    var liveQueueProvider: (() -> List<Song>)? = null
    var onNext: (() -> Unit)? = null
    var onPrevious: (() -> Unit)? = null
    var repeatProvider: (() -> String)? = null
    var shuffleProvider: (() -> Boolean)? = null
    var onRepeatMode: ((Int) -> Unit)? = null
    var onShuffle: ((Boolean) -> Unit)? = null
    var onAutoplay: ((Boolean) -> Unit)? = null
    var onFavorite: ((String, Boolean) -> Unit)? = null

    val controlledByDeviceName = MutableStateFlow<String?>(null)

    private val store = ConnectStore(protector = PlatformSecretProtector)

    val manager: DesktopConnectManager = DesktopConnectManager(
        store = store,
        appVersion = System.getProperty("raaga.version") ?: "2.1.7",
        getLocalState = {
            val engine = playbackEngine
            val s = engine?.state?.value
            val song = s?.song
            val dur = s?.durationMs?.takeIf { it > 0L } ?: parseConnectDurationMs(song?.durationText) ?: 0L
            State(
                active = song != null,
                playing = s?.isPlaying == true,
                buffering = s?.isLoading == true || s?.awaitingAudio == true,
                ended = false,
                track = song?.toConnect(),
                positionMs = s?.positionMs ?: 0L,
                durationMs = dur,
                volume = s?.volume ?: 1f,
                repeat = repeatProvider?.invoke() ?: "off",
                shuffle = shuffleProvider?.invoke() ?: false,
                rate = 1f,
            )
        },
        getLocalQueue = {
            val songs = liveQueueProvider?.invoke().orEmpty()
            if (songs.isEmpty()) return@DesktopConnectManager null
            val currentId = playbackEngine?.state?.value?.song?.videoId
            val currentIdx = songs.indexOfFirst { it.videoId == currentId }.takeIf { it >= 0 } ?: 0
            val start = (currentIdx - ConnectProtocol.QUEUE_BEHIND).coerceAtLeast(0)
            val end = (currentIdx + ConnectProtocol.QUEUE_AHEAD).coerceAtMost(songs.lastIndex)
            Queue(
                tracks = songs.subList(start, end + 1).map { it.toConnect() },
                index = currentIdx - start,
            )
        },
        onLoadReceived = { fromName, load ->
            scope.launch {
                controlledByDeviceName.value = fromName
                val songs = load.tracks.map { it.toSong() }
                if (songs.isEmpty()) return@launch
                val idx = load.index.coerceIn(songs.indices)
                val queueCb = onPlaySongsWithQueue
                if (queueCb != null) {
                    queueCb(songs, idx, load.positionMs, load.playing)
                } else {
                    onPlaySong?.invoke(songs[idx], load.positionMs, load.playing)
                }
            }
        },
        onControlReceived = { cmd ->
            scope.launch {
                val engine = playbackEngine ?: return@launch
                when (cmd.action) {
                    "play" -> engine.play()
                    "pause", "stop" -> engine.pause()
                    "seek" -> cmd.positionMs?.let { engine.seekTo(it) }
                    "next" -> onNext?.invoke()
                    "previous" -> onPrevious?.invoke()
                    "volume" -> cmd.volume?.let { engine.setVolume(it) }
                    "repeat" -> onRepeatMode?.invoke(ConnectRepeat.toMode(cmd.repeat))
                    "shuffle" -> cmd.shuffle?.let { onShuffle?.invoke(it) }
                    "autoplay" -> cmd.autoplay?.let { onAutoplay?.invoke(it) }
                    "jump" -> {
                        val songs = liveQueueProvider?.invoke().orEmpty()
                        val idx = songs.indexOfFirst { it.videoId == cmd.id }
                        if (idx >= 0) {
                            onPlaySongsWithQueue?.invoke(songs, idx, 0L, true)
                                ?: onPlaySong?.invoke(songs[idx], 0L, true)
                        }
                    }
                }
            }
        },
        onReleaseReceived = {
            scope.launch {
                controlledByDeviceName.value = null
                playbackEngine?.pause()
            }
        },
        onLocalPauseRequested = {
            scope.launch {
                controlledByDeviceName.value = null
                playbackEngine?.pause()
            }
        },
        onResumeLocalRequested = { track, positionMs, playing ->
            if (track != null) {
                scope.launch {
                    onPlaySong?.invoke(track.toSong(), positionMs, playing)
                }
            }
        },
        onResumeLocalQueue = { tracks, index, positionMs, playing ->
            if (tracks.isNotEmpty()) {
                scope.launch {
                    val songs = tracks.map { it.toSong() }
                    val safeIdx = index.coerceIn(songs.indices)
                    val queueCb = onPlaySongsWithQueue
                    if (queueCb != null) {
                        queueCb(songs, safeIdx, positionMs, playing)
                    } else {
                        onPlaySong?.invoke(songs[safeIdx], positionMs, playing)
                    }
                }
            }
        },
        onFavoriteReceived = { id, liked ->
            scope.launch { onFavorite?.invoke(id, liked) }
        },
        onToast = { msg -> DesktopPlayerHost.showMessage(msg) },
        onInstallAddon = { addon: ConnectAddon ->
            when {
                addon.kind == "module" ->
                    DesktopPlayerHost.showMessage("${addon.name} only runs on Android")
                addon.url.isNotBlank() -> {
                    val normalized = DesktopAddonClient.normalizeBase(addon.url)
                    val persistence = DesktopPersistence()
                    val existing = persistence.sourceConfigs()
                    val duplicate = existing.any {
                        it.kind == DesktopSourceKind.ADDON &&
                            DesktopAddonClient.normalizeBase(it.baseUrl) == normalized
                    }
                    if (duplicate) {
                        DesktopPlayerHost.showMessage("${addon.name} is already added")
                    } else {
                        val added = DesktopSourceConfig(
                            id = "addon_${java.util.UUID.randomUUID()}",
                            kind = DesktopSourceKind.ADDON,
                            label = addon.name,
                            baseUrl = normalized,
                            enabled = true,
                        )
                        persistence.saveSourceConfigs((existing + added).inSourceOrder())
                        DesktopPlayerHost.showMessage("Added ${addon.name} — restart Settings or play a track to use it")
                    }
                }
                else -> DesktopPlayerHost.showMessage("Addon URL missing: ${addon.name}")
            }
        },
    )

    fun disconnectController() {
        controlledByDeviceName.value = null
        manager.clearControllerOwnership()
    }

    fun start() {
        manager.start()
    }
}

internal fun Song.toConnect(): ConnectTrack = ConnectTrack(
    id = videoId,
    title = title,
    artist = artist,
    artistId = artistId,
    album = albumName,
    albumId = albumId,
    durationMs = parseConnectDurationMs(durationText),
    thumbnail = thumbnailUrl,
    explicit = isExplicit == true,
    video = isVideo,
)

internal fun ConnectTrack.toSong(): Song = Song(
    videoId = id,
    title = title,
    artist = artist,
    thumbnailUrl = thumbnail,
    durationText = durationMs?.let(::formatConnectDuration),
    artistId = artistId,
    albumId = albumId,
    albumName = album,
    isVideo = video,
    isExplicit = explicit,
)
