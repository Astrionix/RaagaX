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
            val state = engine?.state?.value
            val song = state?.song
            val dur = state?.durationMs?.takeIf { it > 0L }
                ?: com.music.raaga.data.connect.parseDurationTextToMs(song?.durationText)
            ConnectDeviceStatus(
                deviceId = "",
                deviceName = "",
                deviceType = ConnectDeviceType.DESKTOP,
                isPlaying = state?.isPlaying ?: false,
                track = song?.let {
                    ConnectTrack(
                        videoId = it.videoId,
                        title = it.title,
                        artist = it.artist,
                        thumbnailUrl = it.thumbnailUrl,
                        durationText = it.durationText,
                        albumName = it.albumName,
                    )
                },
                positionMs = state?.positionMs ?: 0L,
                durationMs = dur,
                volume = state?.volume ?: 1.0f,
                playbackSpeed = 1.0f,
                anchorMonotonicMs = MonotonicClock.nowMs(),
            )
        },
        getLocalPlaybackQueue = {
            liveQueueProvider?.invoke()?.map { s ->
                ConnectTrack(
                    videoId = s.videoId,
                    title = s.title,
                    artist = s.artist,
                    thumbnailUrl = s.thumbnailUrl,
                    durationText = s.durationText,
                    albumName = s.albumName,
                )
            } ?: emptyList()
        },
        onPlaybackTransferredToMe = { transfer ->
            scope.launch {
                controlledByDeviceName.value = transfer.sourceDeviceName.ifBlank { "Mobile Phone" }
                transfer.volume?.let { playbackEngine?.setVolume(it) }
                val song = Song(
                    videoId = transfer.track.videoId,
                    title = transfer.track.title,
                    artist = transfer.track.artist,
                    thumbnailUrl = transfer.track.thumbnailUrl,
                    durationText = transfer.track.durationText,
                    albumName = transfer.track.albumName,
                )
                val songs = if (transfer.queue.isNotEmpty()) {
                    transfer.queue.map { t ->
                        Song(
                            videoId = t.videoId,
                            title = t.title,
                            artist = t.artist,
                            thumbnailUrl = t.thumbnailUrl,
                            durationText = t.durationText,
                            albumName = t.albumName,
                        )
                    }
                } else {
                    listOf(song)
                }
                val startIdx = if (transfer.queue.isNotEmpty()) {
                    val foundIdx = transfer.queue.indexOfFirst { it.videoId == transfer.track.videoId }
                    if (foundIdx >= 0) foundIdx else transfer.queueIndex.coerceIn(songs.indices)
                } else 0

                if (onPlaySongsWithQueue != null) {
                    onPlaySongsWithQueue?.invoke(songs, startIdx, transfer.positionMs, transfer.isPlaying)
                } else {
                    onPlaySong?.invoke(song, transfer.positionMs, transfer.isPlaying)
                }
            }
        },
        onHandoffPrepareRequested = { packet ->
            val song = packet.track?.let { t ->
                Song(
                    videoId = t.videoId,
                    title = t.title,
                    artist = t.artist,
                    thumbnailUrl = t.thumbnailUrl,
                    durationText = t.durationText,
                    albumName = t.albumName,
                )
            } ?: return@RaagaConnectManager packet.copy(phase = HandoffPhase.ABORT, errorMessage = "No track in packet")

            val songs = if (packet.queue.isNotEmpty()) {
                packet.queue.map { t ->
                    Song(
                        videoId = t.videoId,
                        title = t.title,
                        artist = t.artist,
                        thumbnailUrl = t.thumbnailUrl,
                        durationText = t.durationText,
                        albumName = t.albumName,
                    )
                }
            } else listOf(song)

            val startIdx = if (packet.queue.isNotEmpty()) {
                val foundIdx = packet.queue.indexOfFirst { it.videoId == song.videoId }
                if (foundIdx >= 0) foundIdx else packet.queueIndex.coerceIn(songs.indices)
            } else 0

            withContext(Dispatchers.Main) {
                controlledByDeviceName.value = packet.sourceDeviceName.ifBlank { "Mobile Phone" }
                packet.volume?.let { playbackEngine?.setVolume(it) }

                // Pre-load track without starting audio
                if (onPlaySongsWithQueue != null) {
                    onPlaySongsWithQueue?.invoke(songs, startIdx, packet.positionMs, false)
                } else {
                    onPlaySong?.invoke(song, packet.positionMs, false)
                }
            }
            delay(400)
            packet.copy(phase = HandoffPhase.READY, bufferReadyDurationMs = 1500L)
        },
        onHandoffCommitRequested = { packet ->
            val scheduledAt = packet.scheduledStartEpochMs
            if (scheduledAt != null) {
                val waitMs = (scheduledAt - MonotonicClock.nowMs()).coerceAtLeast(0L)
                if (waitMs > 0L) {
                    delay(waitMs)
                }
            }
            withContext(Dispatchers.Main) {
                if (packet.isPlaying) {
                    playbackEngine?.play()
                } else {
                    playbackEngine?.pause()
                }
            }
            packet.copy(phase = HandoffPhase.CONFIRMED)
        },
        onHandoffAbortRequested = {
            scope.launch {
                playbackEngine?.pause()
                controlledByDeviceName.value = null
            }
        },
        onRemoteControlCommand = { cmd ->
            scope.launch {
                val engine = playbackEngine ?: return@launch
                when (cmd.action) {
                    "PLAY" -> engine.play()
                    "PAUSE" -> engine.pause()
                    "TOGGLE" -> {
                        if (engine.state.value.isPlaying) engine.pause() else engine.play()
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
