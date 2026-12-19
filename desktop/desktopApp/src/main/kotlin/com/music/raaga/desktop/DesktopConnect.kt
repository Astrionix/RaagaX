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

    val controlledByDeviceName = MutableStateFlow<String?>(null)

    private val store = ConnectStore(protector = PlatformSecretProtector)

    val manager: DesktopConnectManager = DesktopConnectManager(
        store = store,
        appVersion = System.getProperty("raaga.version") ?: "2.1.4",
        getLocalState = {
            val engine = playbackEngine
            val s = engine?.state?.value
            val song = s?.song
            val dur = s?.durationMs?.takeIf { it > 0L } ?: parseConnectDurationMs(song?.durationText) ?: 0L
            State(
                active = song != null,
                playing = s?.isPlaying == true,
                buffering = s?.isLoading == true,
                ended = false,
                track = song?.toConnect(),
                positionMs = s?.positionMs ?: 0L,
                durationMs = dur,
                volume = s?.volume ?: 1f,
                repeat = "off",
                shuffle = false,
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
                    "repeat" -> {
                        // Hook kept lightweight; DesktopApp owns repeat UI state.
                        ConnectRepeat.toMode(cmd.repeat)
                    }
                    "NEXT" -> onNext?.invoke()
                    "PREV" -> onPrevious?.invoke()
                    "SEEK" -> cmd.positionMs?.let { engine.seekTo(it) }
                    "VOLUME" -> cmd.volume?.let { engine.setVolume(it) }
                }
            }
        },
        onTransferBackRequested = { track, positionMs, isPlaying ->
            if (track != null) {
                scope.launch {
                    val song = Song(
                        videoId = track.videoId,
                        title = track.title,
                        artist = track.artist,
                        thumbnailUrl = track.thumbnailUrl,
                        durationText = track.durationText,
                        albumName = track.albumName,
                    )
                    onPlaySong?.invoke(song, positionMs, isPlaying)
                }
            }
        },
        onLocalPlaybackHandoffCompleted = {
            scope.launch {
                controlledByDeviceName.value = null
                playbackEngine?.pause()
            }
        },
        accountIdProvider = {
            DesktopAccounts.active()?.accountId ?: DesktopAccounts.activeAccountId()
        },
    )

    fun disconnectController() {
        controlledByDeviceName.value = null
    }

    fun start() {
        manager.start()
    }

    private fun getHostDeviceName(): String {
        RaagaPairingStore.getCustomDeviceName()?.let { return it }
        val osName = System.getProperty("os.name", "")
        val isMac = osName.contains("Mac", ignoreCase = true)
        val isWindows = osName.contains("Windows", ignoreCase = true)
        val defaultFallback = when {
            isMac -> "MacBook"
            isWindows -> "Windows PC"
            else -> "PC"
        }
        return try {
            if (isMac) {
                val proc = ProcessBuilder("scutil", "--get", "ComputerName").start()
                val name = proc.inputStream.bufferedReader().readLine()?.trim()
                if (!name.isNullOrBlank()) return name
            }
            val hostname = java.net.InetAddress.getLocalHost().hostName
                .substringBefore(".local")
                .substringBefore(".")
                .replace("-", " ")
                .trim()
            if (hostname.isNotBlank() && !hostname.equals("localhost", ignoreCase = true)) {
                hostname
            } else {
                defaultFallback
            }
        } catch (_: Exception) {
            defaultFallback
        }
    }
}
