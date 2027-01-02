package com.music.raaga.data.connect

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.media.AudioManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import android.widget.Toast
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.music.raaga.BuildConfig
import com.music.raaga.R
import com.music.raaga.data.LikeState
import com.music.raaga.data.NetworkMonitor
import com.music.raaga.data.lyrics.LyricAlignment
import com.music.raaga.data.lyrics.LyricLine
import com.music.raaga.data.lyrics.LyricsRepository
import com.music.raaga.data.lyrics.LyricsSource
import com.music.raaga.data.model.LikeStatus
import com.music.raaga.data.model.Song
import com.music.raaga.data.settings.AppSettings
import com.music.raaga.data.sources.SourceKind
import com.music.raaga.data.sources.SourceRegistry
import com.music.raaga.playback.QueueShuffle
import com.music.raaga.playback.cast.CastController
import com.music.raaga.playback.playSongs
import com.music.raaga.playback.toMediaItem
import com.music.raaga.playback.toSong
import com.music.raaga.playback.toggleAutoplay
import com.music.raaga.playback.toggleShuffle
import com.music.raaga.wear.WearBridge
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.application.serverConfig
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.applicationEnvironment
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readBytes
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CompletableJob
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.URI
import java.security.interfaces.ECPublicKey
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.time.Duration.Companion.seconds

/**
 * Raaga Connect on Android (LAN-only encrypted WebSocket, BitChord Connect architecture).
 *
 * The phone listens on [ConnectProtocol.DEFAULT_PORT] (`47232`, falling back to ephemeral)
 * at [ConnectProtocol.PATH] (`/connect`) and advertises `_raaga._tcp` over NSD/mDNS.
 * Desktop and Web clients dial in so desktop firewalls never block inbound traffic on
 * hotspots or USB tethering.
 */
object LanConnect {
    private const val TAG = "RaagaConnect"
    private const val PUBLISH_TICK_MS = 250L
    private const val DRIFT_MS = 250L
    private const val SEEK_GRACE_MS = 1_500L
    private const val LOAD_GRACE_MS = 8_000L
    private const val SETTINGS_GRACE_MS = 3_000L
    private const val FOLLOW_DELAY_MS = 400L

    private val _peers = MutableStateFlow<List<ConnectPeer>>(emptyList())
    val peers: StateFlow<List<ConnectPeer>> = _peers.asStateFlow()

    private val _paired = MutableStateFlow<List<PairedDevice>>(emptyList())
    val paired: StateFlow<List<PairedDevice>> = _paired.asStateFlow()

    private val _pairing = MutableStateFlow<PairingRequest?>(null)
    val pairing: StateFlow<PairingRequest?> = _pairing.asStateFlow()

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _name = MutableStateFlow("")
    val name: StateFlow<String> = _name.asStateFlow()

    private val _boundPort = MutableStateFlow(0)
    val boundPort: StateFlow<Int> = _boundPort.asStateFlow()

    private val _outgoingPairing = MutableStateFlow<OutgoingPairing?>(null)
    val outgoingPairing: StateFlow<OutgoingPairing?> = _outgoingPairing.asStateFlow()

    private val _cloudEnabled = MutableStateFlow(true)
    val cloudEnabled: StateFlow<Boolean> = _cloudEnabled.asStateFlow()

    private val _cloudServerUrl = MutableStateFlow(ConnectProtocol.CLOUD_DEFAULT_SERVER)
    val cloudServerUrl: StateFlow<String> = _cloudServerUrl.asStateFlow()

    private val cloudRelay by lazy {
        CloudConnectRelay(
            scope = scope,
            ownProvider = {
                val s = store
                CloudConnectRelay.OwnInfo(
                    id = s?.deviceId.orEmpty(),
                    name = _name.value.ifBlank { "Raaga" },
                    platform = "android",
                    form = form(),
                    app = BuildConfig.VERSION_NAME,
                )
            },
            secretProvider = { store?.cloudSecret.orEmpty() },
            watchProvider = { store?.paired()?.map { it.id }.orEmpty() },
            keyLookup = { id -> store?.keyOf(id) },
            onSavePaired = { device ->
                store?.remember(device)
                _paired.value = store?.paired().orEmpty()
            },
            onPeerForgotUs = { peerId ->
                store?.forget(peerId)
                _paired.value = store?.paired().orEmpty()
            },
            onIncomingPairConfirm = { req, cancelled ->
                awaitUserPairDecision(req, cancelled)
            },
            onOutgoingPairingChange = { state ->
                _outgoingPairing.value = state
            },
            onPeerReady = { hello ->
                onMain { addPeer(hello) }
            },
            onPeerClosed = { peerId ->
                onMain {
                    if (!sessions.containsKey(peerId)) {
                        removePeer(peerId)
                    } else {
                        updatePeer(peerId) { it.copy(viaCloud = false) }
                    }
                }
            },
            onPeerMessage = { fromId, msg ->
                onMain { dispatch(fromId, msg) }
            },
        )
    }

    val cloudConnected: StateFlow<Boolean> get() = cloudRelay.cloudConnected
    val cloudPairCode: StateFlow<String?> get() = cloudRelay.pairCode

    /** Best-effort LAN address hint (`ip:port`) for manual Desktop / Web connections. */
    fun localAddressHint(): String? {
        val p = _boundPort.value
        if (p <= 0) return null
        val candidates = runCatching {
            java.net.NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { iface ->
                    iface.inetAddresses.toList()
                        .filterIsInstance<java.net.Inet4Address>()
                        .mapNotNull { addr -> addr.hostAddress?.let { iface.name.orEmpty() to it } }
                }
        }.getOrDefault(emptyList())
        val ip = selectPreferredLanIpv4(candidates) ?: return null
        return "$ip:$p"
    }

    private val _speakerPeer = MutableStateFlow<String?>(null)
    val speakerPeer: StateFlow<String?> = _speakerPeer.asStateFlow()

    private val _speakerVolume = MutableStateFlow<Float?>(null)
    val speakerVolume: StateFlow<Float?> = _speakerVolume.asStateFlow()

    /** The PC currently acting as the active speaker while this phone is its remote. */
    private val _activeRemoteDevice = MutableStateFlow<ConnectPeer?>(null)
    val activeRemoteDevice: StateFlow<ConnectPeer?> = _activeRemoteDevice.asStateFlow()

    /** Latest [State] reported by [activeRemoteDevice]. */
    private val _remoteStatus = MutableStateFlow<State?>(null)
    val remoteStatus: StateFlow<State?> = _remoteStatus.asStateFlow()

    /** Latest [Queue] reported by [activeRemoteDevice]. */
    private val _remoteQueue = MutableStateFlow<Queue?>(null)
    val remoteQueue: StateFlow<Queue?> = _remoteQueue.asStateFlow()

    /** Monotonic counter bumped whenever the active speaker state anchor refreshes. */
    private val _remoteStatusSeq = MutableStateFlow(0L)
    val remoteStatusSeq: StateFlow<Long> = _remoteStatusSeq.asStateFlow()

    @Volatile
    var remoteStatusAtMs: Long = 0L
        private set

    private lateinit var app: Context
    private var store: ConnectStore? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())

    private val startLock = Any()
    private var starting = false
    private var startGeneration = 0L
    @Volatile
    private var server: EmbeddedServer<*, *>? = null
    private var serverParentJob: CompletableJob? = null
    @Volatile
    private var port = 0
    private var nsdListener: NsdManager.RegistrationListener? = null
    private val sessions = ConcurrentHashMap<String, Session>()
    private var pairingDecision: CompletableDeferred<Boolean>? = null

    @Volatile
    private var controllerRef: MediaController? = null
    private var publisher: Job? = null
    private var networkWatchJob: Job? = null
    private var autoplayWatch: Job? = null
    private var lastSent: State? = null
    private var lastSentAt = 0L
    private var lastQueueIds: List<String>? = null
    private var windowStart = 0
    private var publishQueued = false
    private var shuffleWatch: Job? = null

    @Volatile
    private var servingFor: String? = null
    @Volatile
    private var pendingLoadIds: Set<String> = emptySet()
    @Volatile
    private var pendingLoadUntilMs: Long = 0L

    // ---- Remote speaker (PcSpeaker) state ---------------------------------------
    private var speakerWantsPlay = false
    private var speakerLoading = false
    private var requestedPositionMs = 0L
    private var requestedAt = 0L
    private var pendingSeekTargetMs = -1L
    private var pendingSeekTrackId: String? = null
    private var sentWindowIds: List<String> = emptyList()
    private var localRepeatAt = 0L
    private var peerQueue: Queue? = null

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        store = ConnectStore.open(app)
        val s = store
        if (s == null) {
            Log.w(TAG, "No secure storage for pairing keys; Raaga Connect stays disabled")
            return
        }
        _name.value = s.customName ?: ConnectStore.systemName(app)
        _paired.value = s.paired()
        _cloudEnabled.value = s.cloudEnabled
        val configuredUrl = s.cloudServerUrl ?: ConnectProtocol.CLOUD_DEFAULT_SERVER
        _cloudServerUrl.value = configuredUrl
        cloudRelay.setServerUrls(resolveCloudServerUrls(s.cloudServerUrl))
        if (s.enabled) {
            start()
        }
    }

    fun attachController(controller: MediaController?) {
        val old = controllerRef
        if (old === controller) return
        old?.removeListener(playerEvents)
        controllerRef = controller
        controller?.addListener(playerEvents)
        if (controller != null && sessions.isNotEmpty()) {
            startPublishing()
            publishSoon()
        }
    }

    fun startIfEnabled() {
        val s = store ?: return
        if (s.enabled) {
            start()
        }
    }

    // ---- Settings ---------------------------------------------------------------

    fun setEnabled(on: Boolean) {
        val s = store ?: return
        s.enabled = on
        if (on) start() else stop()
    }

    fun setAutoDiscovery(on: Boolean) {
        AppSettings.setRaagaConnectAutoDiscovery(on)
        if (_enabled.value) {
            if (on) registerNsd() else unregisterNsd()
        }
    }

    fun rename(newName: String?) {
        val s = store ?: return
        s.customName = newName
        _name.value = s.customName ?: ConnectStore.systemName(app)
        broadcastToPeers(DeviceInfo(_name.value))
        cloudRelay.updateMeta(_name.value, BuildConfig.VERSION_NAME)
        if (_enabled.value) {
            unregisterNsd()
            registerNsd()
        }
    }

    fun forget(id: String) {
        sendToPeer(id, ConnectError("unpaired"))
        val lanSession = sessions[id]
        if (lanSession != null) {
            scope.launch {
                delay(120L)
                lanSession.close("forgotten")
            }
        }
        forgetLocally(id)
    }

    private fun forgetLocally(id: String) {
        val s = store ?: return
        s.forget(id)
        _paired.value = s.paired()
        sessions[id]?.close("forgotten")
        cloudRelay.disconnectPeer(id)
        if (_speakerPeer.value == id) {
            clearSpeakerState()
        }
        if (servingFor == id) {
            servingFor = null
        }
        _peers.update { list -> list.filterNot { it.id == id } }
    }

    fun clearControllerOwnership() {
        servingFor = null
        pendingLoadIds = emptySet()
        pendingLoadUntilMs = 0L
    }

    fun setCloudEnabled(on: Boolean) {
        val s = store ?: return
        s.cloudEnabled = on
        _cloudEnabled.value = on
        if (on && _enabled.value) {
            cloudRelay.start()
        } else {
            cloudRelay.stop()
        }
    }

    fun setCloudServerUrl(url: String?) {
        val s = store ?: return
        val cleaned = url?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
        s.cloudServerUrl = cleaned
        val effective = cleaned ?: ConnectProtocol.CLOUD_DEFAULT_SERVER
        _cloudServerUrl.value = effective
        cloudRelay.setServerUrls(resolveCloudServerUrls(cleaned))
    }

    fun reconnectCloudNow() = cloudRelay.reconnectNow()

    fun acceptPairing() = pairingDecision?.complete(true)

    fun declinePairing() = pairingDecision?.complete(false)

    fun requestCloudPairCode() {
        if (!_enabled.value) setEnabled(true)
        if (!_cloudEnabled.value) setCloudEnabled(true)
        cloudRelay.requestPairCode()
    }

    fun dismissCloudPairCode() = cloudRelay.dismissPairCode()

    fun pairViaCloudCode(code: String) {
        if (!_enabled.value) setEnabled(true)
        if (!_cloudEnabled.value) setCloudEnabled(true)
        cloudRelay.claimPairCode(code)
    }

    fun cancelOutgoingPairing() = cloudRelay.cancelOutgoingPairing()

    private suspend fun awaitUserPairDecision(
        req: PairingRequest,
        cancelled: CompletableDeferred<Unit>,
    ): Boolean {
        if (pairingDecision != null) return false
        val decision = CompletableDeferred<Boolean>()
        pairingDecision = decision
        _pairing.value = req
        return try {
            var accepted: Boolean? = null
            withTimeoutOrNull(90_000L) {
                while (accepted == null) {
                    select<Unit> {
                        decision.onAwait { res -> accepted = res }
                        cancelled.onAwait { accepted = false }
                    }
                }
            }
            accepted == true
        } finally {
            _pairing.value = null
            pairingDecision = null
        }
    }

    /**
     * Whether playback output must stay on this device during an active Listen Together party.
     */
    internal fun refusedInParty(): Boolean {
        if (!com.music.raaga.data.listentogether.ListenTogether.state.value.inParty) return false
        toast(app.getString(R.string.direct_source_stream_in_party))
        return true
    }

    // ---- Switching speaker ownership (Phone -> PC) ------------------------------

    fun selectPeer(id: String) {
        if (refusedInParty()) return
        main.post {
            val peer = _peers.value.firstOrNull { it.id == id } ?: return@post
            if (_speakerPeer.value == id) return@post
            val c = controllerRef
            val currentItem = c?.currentMediaItem
            val phoneActivelyPlaying = c != null && currentItem != null && (c.isPlaying || c.playWhenReady)
            val peerActive = peer.state?.active == true
            if (c == null || currentItem == null || (!phoneActivelyPlaying && peerActive)) {
                // Attach cleanly as remote viewer when phone is idle or paused behind active remote playback.
                if (_speakerPeer.value != null) leavePeer(resumeHere = false)
                attachAsRemoteViewer(id, peer)
                return@post
            }
            if (!isPortableTrackId(currentItem.mediaId)) {
                toast("Can't play this local or addon-only track on ${peer.name}")
                return@post
            }
            if (CastController.state.value.casting) CastController.disconnect(resumeHere = false)
            if (WearBridge.watchOutput.value.active) WearBridge.leaveWatchOutput()
            if (_speakerPeer.value != null) leavePeer(resumeHere = false)

            val wasPlaying = c.playWhenReady && c.playbackState != Player.STATE_ENDED
            val position = c.currentPosition.coerceAtLeast(0L)
            c.pause()
            c.stop()

            _speakerPeer.value = id
            _activeRemoteDevice.value = peer
            _remoteStatus.value = null
            peerQueue = peer.queue
            _remoteQueue.value = peer.queue
            remoteStatusAtMs = SystemClock.elapsedRealtime()
            sendLoadFromController(id, c, position, wasPlaying)
        }
    }

    private fun attachAsRemoteViewer(id: String, peer: ConnectPeer) {
        _speakerPeer.value = id
        _activeRemoteDevice.value = peer
        _remoteStatus.value = peer.state
        peerQueue = peer.queue
        _remoteQueue.value = peer.queue
        remoteStatusAtMs = peer.stateAt
        _speakerVolume.value = peer.state?.volume
        speakerWantsPlay = peer.state?.playing == true
        speakerLoading = false
        requestedAt = 0L
        pendingSeekTargetMs = -1L
        pendingSeekTrackId = null
        _remoteStatusSeq.value += 1L
    }

    /**
     * A desktop playing music of its own while this phone is idle: the phone
     * attaches silently as its remote slightly delayed so its queue report lands too.
     */
    private fun followPeerSoon(id: String) {
        main.postDelayed({ followPeer(id) }, FOLLOW_DELAY_MS)
    }

    private fun followPeer(id: String) {
        val peer = _peers.value.firstOrNull { it.id == id } ?: return
        val state = peer.state?.takeIf { it.active && it.playing } ?: return
        if (_speakerPeer.value != null) return
        if (CastController.state.value.casting || WearBridge.watchOutput.value.active) return
        if (com.music.raaga.data.listentogether.ListenTogether.state.value.inParty) return
        val c = controllerRef
        val phonePlaying = c != null && c.currentMediaItem != null &&
            c.playWhenReady && c.playbackState != Player.STATE_IDLE && c.playbackState != Player.STATE_ENDED
        if (phonePlaying) return
        if (shouldYieldToController(state.controlledBy, store?.deviceId.orEmpty())) return
        if (state.track?.let { isPortableTrackId(it.id) } != true) return
        c?.pause()
        c?.stop()
        attachAsRemoteViewer(id, peer)
    }

    fun leavePeer(resumeHere: Boolean = true) {
        main.post {
            val peerId = _speakerPeer.value ?: return@post
            val lastState = _remoteStatus.value
            val lastQueue = peerQueue ?: _remoteQueue.value
            val wasPlaying = speakerWantsPlay
            val position = remotePositionNow()
            // Pause first: the desktop stops on a Release only for music this
            // phone sent it, not for its own that this phone took up.
            sendToPeer(peerId, Control("pause"))
            sendToPeer(peerId, Release(stop = true))
            clearSpeakerState()
            controllerRef?.let { c ->
                val targetTrack = lastState?.track
                val idx = targetTrack?.id?.let { indexOfMediaId(c, it) }
                if (idx != null) {
                    c.seekTo(idx, position)
                    if (c.playbackState == Player.STATE_IDLE && c.mediaItemCount > 0) c.prepare()
                    if (resumeHere && wasPlaying) c.play()
                } else {
                    val queueSongs = lastQueue?.tracks.orEmpty()
                        .filter { isPortableTrackId(it.id) }
                        .map { it.toSong() }
                    if (queueSongs.isNotEmpty()) {
                        val startIdx = targetTrack?.id?.let { id ->
                            queueSongs.indexOfFirst { it.videoId == id }
                        }?.takeIf { it >= 0 } ?: lastQueue?.index?.coerceIn(queueSongs.indices) ?: 0
                        scope.launch(Dispatchers.Main) {
                            c.playSongs(
                                queueSongs,
                                startIdx,
                                startPositionMs = position,
                                playWhenReady = resumeHere && wasPlaying,
                            )
                        }
                    } else if (targetTrack != null && isPortableTrackId(targetTrack.id)) {
                        scope.launch(Dispatchers.Main) {
                            c.playSongs(
                                listOf(targetTrack.toSong()),
                                0,
                                startPositionMs = position,
                                playWhenReady = resumeHere && wasPlaying,
                            )
                        }
                    } else if (c.mediaItemCount > 0) {
                        c.seekTo(position)
                        if (c.playbackState == Player.STATE_IDLE) c.prepare()
                        if (resumeHere && wasPlaying) c.play()
                    }
                }
            }
        }
    }

    fun remotePositionNow(): Long = computeRemotePositionMs(
        state = _remoteStatus.value,
        statusAtMs = remoteStatusAtMs,
        nowMs = SystemClock.elapsedRealtime(),
        speakerLoading = speakerLoading,
        requestedPositionMs = requestedPositionMs,
        requestedAtMs = requestedAt,
    )

    // ---- Remote controls (Phone driving PC) -------------------------------------

    fun sendPlay() {
        speakerWantsPlay = true
        sendControlToSpeaker(Control("play"))
        optimisticState { it.copy(playing = true) }
    }

    fun sendPause() {
        speakerWantsPlay = false
        sendControlToSpeaker(Control("pause"))
        optimisticState { it.copy(playing = false) }
    }

    fun sendToggle() {
        val playing = _remoteStatus.value?.playing ?: speakerWantsPlay
        if (playing) sendPause() else sendPlay()
    }

    fun sendNext() = sendControlToSpeaker(Control("next"))

    fun sendPrevious() = sendControlToSpeaker(Control("previous"))

    fun sendSeek(positionMs: Long) {
        val target = positionMs.coerceAtLeast(0L)
        requestedPositionMs = target
        requestedAt = SystemClock.elapsedRealtime()
        pendingSeekTargetMs = target
        pendingSeekTrackId = _remoteStatus.value?.track?.id
        sendControlToSpeaker(Control("seek", positionMs = target))
        optimisticState { it.copy(positionMs = target) }
    }

    fun sendVolume(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        _speakerVolume.value = clamped
        sendControlToSpeaker(Control("volume", volume = clamped))
        optimisticState { it.copy(volume = clamped) }
    }

    fun sendRepeat(repeatMode: Int) {
        localRepeatAt = SystemClock.elapsedRealtime()
        val wire = ConnectRepeat.fromMode(repeatMode)
        sendControlToSpeaker(Control("repeat", repeat = wire))
        optimisticState { it.copy(repeat = wire) }
    }

    fun sendShuffle(on: Boolean) {
        sendControlToSpeaker(Control("shuffle", shuffle = on))
        optimisticState { it.copy(shuffle = on) }
    }

    fun sendAutoplay(on: Boolean) {
        sendControlToSpeaker(Control("autoplay", autoplay = on))
    }

    fun sendJump(trackId: String, index: Int) {
        requestedPositionMs = 0L
        requestedAt = SystemClock.elapsedRealtime()
        sendControlToSpeaker(Control("jump", id = trackId, index = index))
    }

    /** Sends an explicit list of songs directly to the active remote PC. */
    fun loadSongsOnRemote(songs: List<Song>, startIndex: Int, positionMs: Long = 0L, playing: Boolean = true) {
        val peerId = _speakerPeer.value ?: return
        val portableTracks = ArrayList<ConnectTrack>()
        var mappedIndex = -1
        songs.forEachIndexed { idx, song ->
            if (!isPortableTrackId(song.videoId)) return@forEachIndexed
            if (idx == startIndex) mappedIndex = portableTracks.size
            portableTracks += song.toConnect()
        }
        if (portableTracks.isEmpty()) {
            toast("No YouTube tracks available to play on PC")
            return
        }
        if (mappedIndex < 0) mappedIndex = 0
        speakerWantsPlay = playing
        speakerLoading = true
        requestedPositionMs = positionMs.coerceAtLeast(0L)
        requestedAt = SystemClock.elapsedRealtime()
        sentWindowIds = portableTracks.map { it.id } + "@$mappedIndex"
        val repeat = controllerRef?.repeatMode ?: ConnectRepeat.OFF
        val sent = sendToPeer(
            peerId,
            Load(
                tracks = portableTracks,
                index = mappedIndex,
                positionMs = requestedPositionMs,
                playing = playing,
                repeat = ConnectRepeat.fromMode(repeat),
            ),
        )
        if (!sent) {
            clearSpeakerState()
        }
    }

    private fun sendControlToSpeaker(control: Control) {
        val peerId = _speakerPeer.value ?: return
        if (!sendToPeer(peerId, control)) {
            clearSpeakerState()
        }
    }

    private fun sendToPeer(peerId: String, message: ConnectMessage): Boolean {
        val lan = sessions[peerId]
        if (lan != null && lan.send(message)) {
            return true
        }
        return cloudRelay.send(peerId, message)
    }

    private fun hasAnyConnectedPeer(): Boolean = sessions.isNotEmpty() || cloudRelay.hasAnyLink()

    private fun broadcastToPeers(message: ConnectMessage) {
        val ids = LinkedHashSet<String>(sessions.keys.size + 8)
        ids.addAll(sessions.keys)
        ids.addAll(cloudRelay.connectedPeerIds())
        ids.forEach { id -> sendToPeer(id, message) }
    }

    private fun optimisticState(transform: (State) -> State) {
        val cur = _remoteStatus.value ?: return
        _remoteStatus.value = transform(cur)
        remoteStatusAtMs = SystemClock.elapsedRealtime()
        _remoteStatusSeq.value += 1L
    }

    private fun clearSpeakerState() {
        _speakerPeer.value = null
        _activeRemoteDevice.value = null
        _remoteStatus.value = null
        _remoteQueue.value = null
        _speakerVolume.value = null
        speakerWantsPlay = false
        speakerLoading = false
        requestedAt = 0L
        pendingSeekTargetMs = -1L
        pendingSeekTrackId = null
        sentWindowIds = emptyList()
        peerQueue = null
        _remoteStatusSeq.value += 1L
    }

    // ---- Addon sharing & favorites ----------------------------------------------

    fun announceLike(videoId: String, status: LikeStatus) {
        if (!isPortableTrackId(videoId)) return
        val message = Favorite(videoId, status == LikeStatus.LIKE)
        broadcastToPeers(message)
    }

    fun requestAddons(peerId: String) {
        sendToPeer(peerId, AddonsRequest)
    }

    fun hasAddon(url: String): Boolean = SourceRegistry.duplicateOf(url) != null

    fun installAddon(addon: ConnectAddon) {
        if (addon.kind == "module") {
            toast("${addon.name} only runs on Android")
            return
        }
        scope.launch {
            if (SourceRegistry.duplicateOf(addon.url) != null) {
                toast("${addon.name} is already added")
                return@launch
            }
            SourceRegistry.identify(addon.url)
                .onSuccess { config ->
                    withContext(Dispatchers.Main) { SourceRegistry.add(config) }
                    toast("Added ${addon.name}")
                }
                .onFailure {
                    toast("Couldn't add ${addon.name}")
                }
        }
    }

    private fun localAddons(): List<ConnectAddon> =
        SourceRegistry.configs.value
            .filter { it.baseUrl.isNotBlank() }
            .mapNotNull { config ->
                val kind = when (config.kind) {
                    SourceKind.ADDON -> "addon"
                    SourceKind.CUSTOM_MODULE, SourceKind.MODULE -> "module"
                    else -> return@mapNotNull null
                }
                val host = runCatching { URI(config.baseUrl).host }.getOrNull().orEmpty()
                val label = config.label.ifBlank { host }.ifBlank { config.kind.label }
                ConnectAddon(url = config.baseUrl, name = label, kind = kind)
            }

    // ---- Lyrics offload (Phone -> PC) -------------------------------------------

    private suspend fun answerLyrics(from: String, request: LyricsRequest) {
        if (!isPortableTrackId(request.id)) return
        if (com.music.raaga.data.NetworkMonitor.isCurrentlyOffline()) {
            sendToPeer(from, LyricsAnswer(request.id, found = false))
            return
        }
        val result = runCatching {
            LyricsRepository.lyrics(
                videoId = request.id,
                title = request.title,
                artist = request.artist,
                durationMs = request.durationMs,
                album = request.album,
                sources = AppSettings.lyricsSources.value,
                order = AppSettings.lyricsSourceOrder.value,
                prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
            )
        }.getOrNull()
        val answer = if (result == null || result.lines.isEmpty()) {
            LyricsAnswer(request.id, found = false)
        } else {
            LyricsAnswer(
                id = request.id,
                found = true,
                source = DESKTOP_SOURCE_IDS[result.source],
                label = result.source.label,
                lines = result.lines.map { it.toWire() },
            )
        }
        sendToPeer(from, answer)
    }

    private val DESKTOP_SOURCE_IDS = mapOf(
        LyricsSource.LRC_RED to "lrc-red",
        LyricsSource.BINI_LYRICS to "bini",
        LyricsSource.BETTER_LYRICS to "better-lyrics",
        LyricsSource.BETTER_LYRICS_PORTATO to "better-lyrics-portato",
        LyricsSource.LYRICS_PLUS to "lyrics-plus",
        LyricsSource.UNISON to "unison",
        LyricsSource.YOUTUBE_TRANSCRIPT to "youtube-captions",
        LyricsSource.YOUTUBE_MUSIC to "youtube-music",
        LyricsSource.KUGOU to "kugou",
        LyricsSource.LRCLIB to "lrclib",
        LyricsSource.GENIUS to "genius",
    )

    private fun LyricLine.toWire(): WireLyricLine = WireLyricLine(
        timeMs = timeMs,
        text = text,
        words = words.map { w -> WireLyricWord(w.startMs, w.endMs, w.text) },
        sungUntilMs = sungUntilMs,
        background = background?.toWire(),
        alignment = if (alignment == LyricAlignment.End) "end" else "start",
    )

    // ---- Embedded Ktor CIO WebSocket Server -------------------------------------

    private fun start() {
        if (!::app.isInitialized) return
        if (_cloudEnabled.value) {
            cloudRelay.start()
        }
        if (networkWatchJob?.isActive != true) {
            networkWatchJob = scope.launch {
                var first = true
                NetworkMonitor.networkEpoch.collect {
                    if (first) {
                        first = false
                    } else if (_enabled.value && _cloudEnabled.value) {
                        cloudRelay.reconnectNow()
                    }
                }
            }
        }
        val generation = synchronized(startLock) {
            if (server != null || starting) return
            starting = true
            ++startGeneration
        }
        _enabled.value = true
        scope.launch {
            var startedPair: Pair<EmbeddedServer<*, *>, CompletableJob>? = null
            try {
                startedPair = startConnectServer(
                    candidates = listOf(ConnectProtocol.DEFAULT_PORT, 0),
                    onError = { msg, _ -> Log.w(TAG, msg) },
                ) {
                    install(WebSockets) {
                        pingPeriod = 10.seconds
                        timeout = 25.seconds
                        maxFrameSize = 2L * 1024 * 1024
                    }
                    routing {
                        webSocket(ConnectProtocol.PATH) {
                            runCatching { handleConnection(this) }
                                .onFailure { err ->
                                    if (err is CancellationException) throw err
                                    Log.d(TAG, "Connect session ended: ${err.message}")
                                }
                        }
                    }
                }
                if (startedPair == null) {
                    synchronized(startLock) {
                        if (startGeneration == generation) {
                            starting = false
                            _enabled.value = false
                        }
                    }
                    return@launch
                }
                val (started, parentJob) = startedPair
                val boundPort = runCatching {
                    started.engine.resolvedConnectors().firstOrNull()?.port
                }.getOrNull() ?: 0
                if (boundPort == 0) {
                    Log.w(TAG, "Raaga Connect started without a resolved port")
                    runCatching { started.stop(500, 1500) }
                    parentJob.cancel()
                    synchronized(startLock) {
                        if (startGeneration == generation) {
                            starting = false
                            _enabled.value = false
                        }
                    }
                    return@launch
                }
                val stoppedMeanwhile = synchronized(startLock) {
                    if (startGeneration != generation) {
                        true
                    } else {
                        server = started
                        serverParentJob = parentJob
                        port = boundPort
                        _boundPort.value = boundPort
                        starting = false
                        false
                    }
                }
                if (stoppedMeanwhile) {
                    runCatching { started.stop(500, 1500) }
                    parentJob.cancel()
                    return@launch
                }
                Log.i(TAG, "Raaga Connect listening on port $boundPort")
                withContext(Dispatchers.Main) {
                    if (_enabled.value && server === started && AppSettings.raagaConnectAutoDiscovery.value) {
                        registerNsd()
                    }
                }
            } catch (err: CancellationException) {
                startedPair?.let { (srv, parentJob) ->
                    runCatching { srv.stop(500, 1500) }
                    parentJob.cancel()
                }
                synchronized(startLock) {
                    if (startGeneration == generation) {
                        starting = false
                        _enabled.value = false
                    }
                }
                throw err
            } catch (err: Throwable) {
                startedPair?.let { (srv, parentJob) ->
                    runCatching { srv.stop(500, 1500) }
                    parentJob.cancel()
                }
                Log.w(TAG, "Raaga Connect failed to start: ${err.message}")
                synchronized(startLock) {
                    if (startGeneration == generation) {
                        starting = false
                        _enabled.value = false
                    }
                }
            }
        }
    }

    private fun stop() {
        networkWatchJob?.cancel()
        networkWatchJob = null
        cloudRelay.stop()
        val toStop = synchronized(startLock) {
            startGeneration++
            starting = false
            _enabled.value = false
            val old = server
            val oldJob = serverParentJob
            server = null
            serverParentJob = null
            port = 0
            _boundPort.value = 0
            old to oldJob
        }
        unregisterNsd()
        sessions.values.forEach { it.close("off") }
        scope.launch {
            runCatching { toStop.first?.stop(500, 1500) }
            toStop.second?.cancel()
        }
        main.post { leavePeer(resumeHere = false) }
    }

    private fun registerNsd() {
        if (!::app.isInitialized || nsdListener != null || port == 0) return
        val nsd = app.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        val info = NsdServiceInfo().apply {
            serviceName = _name.value.ifBlank { "Raaga" }
            serviceType = ConnectProtocol.SERVICE_TYPE
            setPort(this@LanConnect.port)
            setAttribute("id", store?.deviceId)
            setAttribute("v", ConnectProtocol.VERSION.toString())
            setAttribute("platform", "android")
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                Log.i(TAG, "mDNS registered: ${serviceInfo.serviceName}")
            }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "mDNS registration failed: $errorCode")
                if (nsdListener === this) nsdListener = null
            }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        nsdListener = listener
        runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onFailure {
                nsdListener = null
                Log.w(TAG, "mDNS error: ${it.message}")
            }
    }

    private fun unregisterNsd() {
        if (!::app.isInitialized) return
        val listener = nsdListener ?: return
        nsdListener = null
        val nsd = app.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        runCatching { nsd.unregisterService(listener) }
    }

    // ---- Handshake & session loop -----------------------------------------------

    private suspend fun handleConnection(ws: DefaultWebSocketServerSession) {
        val s = store ?: return ws.close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "off"))
        val helloFrame = ws.incoming.receive() as? Frame.Text
            ?: return ws.close(CloseReason(CloseReason.Codes.PROTOCOL_ERROR, "hello"))
        val hello = decode(helloFrame.readText()) as? Hello
            ?: return ws.close(CloseReason(CloseReason.Codes.PROTOCOL_ERROR, "hello"))
        if (hello.v != ConnectProtocol.VERSION) {
            ws.sendText(ConnectError("version", "Raaga ${BuildConfig.VERSION_NAME} speaks Connect v${ConnectProtocol.VERSION}"))
            return ws.close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "version"))
        }

        val clientNonce = runCatching { Base64.decode(hello.nonce, Base64.NO_WRAP) }.getOrNull()
            ?: return ws.close(CloseReason(CloseReason.Codes.PROTOCOL_ERROR, "nonce"))
        val serverNonce = ConnectCrypto.nonce()
        val knownKey = s.keyOf(hello.id)

        ws.sendText(
            Hello(
                id = s.deviceId,
                name = _name.value,
                platform = "android",
                form = form(),
                app = BuildConfig.VERSION_NAME,
                nonce = Base64.encodeToString(serverNonce, Base64.NO_WRAP),
                known = knownKey != null,
            ),
        )

        when (val next = ws.incoming.receive()) {
            is Frame.Binary -> {
                val key = knownKey ?: run {
                    ws.sendText(ConnectError("unpaired"))
                    return ws.close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "unpaired"))
                }
                val channel = serverChannel(key, clientNonce, serverNonce)
                val ready = channel.open(next.readBytes())?.let { decode(it.decodeToString()) } as? Ready
                if (ready == null) {
                    ws.sendText(ConnectError("unpaired"))
                    return ws.close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "unpaired"))
                }
                val session = Session(hello, ws, channel)
                session.send(Ready(_name.value))
                session.run(alreadyVerified = true)
            }

            is Frame.Text -> {
                val offer = decode(next.readText()) as? PairOffer
                    ?: return ws.close(CloseReason(CloseReason.Codes.PROTOCOL_ERROR, "pair"))
                val key = runPairing(ws, s, hello, clientNonce, serverNonce, offer) ?: return
                val session = Session(hello, ws, serverChannel(key, clientNonce, serverNonce))
                session.send(Ready(_name.value))
                session.run(alreadyVerified = false)
            }

            else -> Unit
        }
    }

    private fun serverChannel(
        key: ByteArray,
        clientNonce: ByteArray,
        serverNonce: ByteArray,
    ): ConnectCrypto.Channel {
        val (c2s, s2c) = ConnectCrypto.sessionKeys(key, clientNonce, serverNonce)
        return ConnectCrypto.Channel(sendKey = s2c, receiveKey = c2s)
    }

    private suspend fun runPairing(
        ws: DefaultWebSocketServerSession,
        s: ConnectStore,
        hello: Hello,
        clientNonce: ByteArray,
        serverNonce: ByteArray,
        offer: PairOffer,
    ): ByteArray? {
        if (pairingDecision != null) {
            ws.sendText(ConnectError("busy"))
            ws.close(CloseReason(CloseReason.Codes.TRY_AGAIN_LATER, "busy"))
            return null
        }
        val decision = CompletableDeferred<Boolean>()
        pairingDecision = decision
        try {
            val own = ConnectCrypto.generateKeyPair()
            val ownPub = ConnectCrypto.encodePublic(own.public as ECPublicKey)
            val clientPub = runCatching { Base64.decode(offer.pub, Base64.NO_WRAP) }.getOrNull()
                ?: run { ws.close(CloseReason(CloseReason.Codes.PROTOCOL_ERROR, "key")); return null }
            val peerPub = runCatching { ConnectCrypto.decodePublic(clientPub, own.public as ECPublicKey) }.getOrNull()
                ?: run { ws.close(CloseReason(CloseReason.Codes.PROTOCOL_ERROR, "key")); return null }

            ws.sendText(PairOffer(Base64.encodeToString(ownPub, Base64.NO_WRAP)))
            val shared = ConnectCrypto.agree(own, peerPub)
            val transcript = ConnectCrypto.transcript(hello.id, s.deviceId, clientNonce, serverNonce, clientPub, ownPub)
            _pairing.value = PairingRequest(
                name = hello.name,
                platform = hello.platform,
                form = hello.form,
                code = ConnectCrypto.pairingCode(shared, transcript),
            )
            var accepted: Boolean? = null
            withTimeoutOrNull(90_000L) {
                while (accepted == null) {
                    select<Unit> {
                        decision.onAwait { res -> accepted = res }
                        ws.incoming.onReceiveCatching { frameResult ->
                            if (frameResult.isClosed || frameResult.getOrNull() is Frame.Close) {
                                accepted = false
                            }
                        }
                    }
                }
            }
            if (accepted != true) {
                runCatching { ws.sendText(ConnectError("declined")) }
                runCatching { ws.close(CloseReason(CloseReason.Codes.NORMAL, "declined")) }
                return null
            }
            val key = ConnectCrypto.pairingKey(shared, transcript)
            s.remember(
                PairedDevice(
                    id = hello.id,
                    name = hello.name,
                    platform = hello.platform,
                    form = hello.form,
                    key = Base64.encodeToString(key, Base64.NO_WRAP),
                    pairedAt = System.currentTimeMillis(),
                ),
            )
            _paired.value = s.paired()
            cloudRelay.updateWatch()
            return key
        } finally {
            _pairing.value = null
            pairingDecision = null
        }
    }

    private class Session(
        val hello: Hello,
        val ws: DefaultWebSocketServerSession,
        private val channel: ConnectCrypto.Channel,
    ) {
        val id: String get() = hello.id
        private val outbox = Channel<ConnectMessage>(Channel.UNLIMITED)
        private var writer: Job? = null

        fun send(message: ConnectMessage): Boolean {
            return outbox.trySend(message).isSuccess
        }

        fun close(reason: String) {
            scope.launch { runCatching { ws.close(CloseReason(CloseReason.Codes.NORMAL, reason)) } }
        }

        suspend fun run(alreadyVerified: Boolean) {
            writer = scope.launch {
                for (message in outbox) {
                    val plain = ConnectProtocol.json.encodeToString(ConnectMessage.serializer(), message).toByteArray(Charsets.UTF_8)
                    runCatching { ws.send(Frame.Binary(true, channel.seal(plain))) }
                        .onFailure { return@launch }
                }
            }
            var registered = false
            if (alreadyVerified) {
                registered = true
                sessions.put(id, this)?.takeIf { it !== this }?.close("replaced")
                onMain { addPeer(hello) }
            }
            try {
                for (frame in ws.incoming) {
                    if (frame !is Frame.Binary) continue
                    val plain = channel.open(frame.readBytes()) ?: run {
                        if (!registered) ws.sendText(ConnectError("unpaired"))
                        return
                    }
                    val message = decode(plain.decodeToString()) ?: continue
                    if (!registered) {
                        if (message !is Ready) continue
                        registered = true
                        sessions.put(id, this)?.takeIf { it !== this }?.close("replaced")
                        onMain { addPeer(hello) }
                        continue
                    }
                    onMain { dispatch(id, message) }
                }
            } finally {
                writer?.cancel()
                outbox.close()
                if (registered && sessions.remove(id, this)) {
                    onMain {
                        if (cloudRelay.isPeerConnected(id)) {
                            updatePeer(id) { it.copy(viaCloud = true) }
                        } else {
                            removePeer(id)
                        }
                    }
                }
            }
        }
    }

    // ---- Incoming dispatch ------------------------------------------------------

    private fun addPeer(hello: Hello) {
        val displayName = store?.find(hello.id)?.name ?: hello.name
        val viaCloud = !sessions.containsKey(hello.id) && cloudRelay.isPeerConnected(hello.id)
        val prev = _peers.value.firstOrNull { it.id == hello.id }
        val peer = ConnectPeer(
            id = hello.id,
            name = displayName,
            platform = hello.platform,
            form = hello.form,
            paired = true,
            connected = true,
            viaCloud = viaCloud,
            state = prev?.state,
            stateAt = prev?.stateAt ?: 0L,
            queue = prev?.queue,
            addons = prev?.addons,
        )
        _peers.update { list -> list.filterNot { it.id == hello.id } + peer }
        if (_activeRemoteDevice.value?.id == hello.id) {
            _activeRemoteDevice.value = peer
        }
        sendToPeer(hello.id, AddonsRequest)
        // Ask the peer to report State + Queue right away so we can follow active playback.
        sendToPeer(hello.id, Control("sync"))
        startPublishing()
    }

    private fun removePeer(id: String) {
        _peers.update { list -> list.filterNot { it.id == id } }
        if (_speakerPeer.value == id) {
            clearSpeakerState()
        }
        if (_peers.value.isEmpty()) stopPublishing()
    }

    private fun updatePeer(id: String, change: (ConnectPeer) -> ConnectPeer) {
        _peers.update { list -> list.map { if (it.id == id) change(it) else it } }
        if (_activeRemoteDevice.value?.id == id) {
            _activeRemoteDevice.value = _peers.value.firstOrNull { it.id == id }
        }
    }

    private fun dispatch(from: String, message: ConnectMessage) {
        when (message) {
            is State -> {
                val now = SystemClock.elapsedRealtime()
                val before = _peers.value.firstOrNull { it.id == from }?.state
                updatePeer(from) { it.copy(state = message, stateAt = now) }
                if (_speakerPeer.value == from) {
                    if (shouldYieldToController(message.controlledBy, store?.deviceId.orEmpty())) {
                        val peerName = _peers.value.firstOrNull { it.id == from }?.name ?: "Another device"
                        clearSpeakerState()
                        toast("$peerName switched to another controller")
                        return
                    }
                    onSpeakerState(message, now)
                }
                val wasPlaying = before?.active == true && before.playing
                if (message.active && message.playing && !wasPlaying &&
                    !shouldYieldToController(message.controlledBy, store?.deviceId.orEmpty())
                ) {
                    followPeerSoon(from)
                }
            }

            is Queue -> {
                updatePeer(from) { it.copy(queue = message) }
                if (_speakerPeer.value == from) onSpeakerQueue(message)
            }

            is Load -> receiveLoad(from, message)
            is Control -> receiveControl(message)
            is Release -> {
                if (_speakerPeer.value == from) {
                    clearSpeakerState()
                } else if (servingFor == from) {
                    servingFor = null
                    controllerRef?.pause()
                    publish(force = true)
                } else if (_speakerPeer.value != from) {
                    controllerRef?.pause()
                }
            }

            is DeviceInfo -> {
                store?.rename(from, message.name)
                _paired.value = store?.paired().orEmpty()
                updatePeer(from) { it.copy(name = message.name) }
            }

            AddonsRequest -> sendToPeer(from, Addons(localAddons()))
            is Addons -> updatePeer(from) { it.copy(addons = message.addons) }
            is ConnectError -> {
                if (message.code == "unpaired") {
                    forgetLocally(from)
                } else if (_speakerPeer.value == from && message.code == "unplayable") {
                    toast("That track can't play on remote device")
                    leavePeer(resumeHere = true)
                }
            }

            is Ping -> sendToPeer(from, Pong(message.at))
            is LyricsRequest -> scope.launch { answerLyrics(from, message) }
            is Favorite -> if (isPortableTrackId(message.id)) {
                LikeState.set(message.id, if (message.liked) LikeStatus.LIKE else LikeStatus.INDIFFERENT)
            }

            else -> Unit
        }
    }

    private fun onSpeakerState(state: State, now: Long) {
        val id = state.track?.id
        val sentIdx = sentWindowIds.lastOrNull()?.removePrefix("@")?.toIntOrNull() ?: -1
        val sentList = sentWindowIds.dropLast(1)
        if (speakerLoading && shouldClearSpeakerLoading(id, sentList, sentIdx, now, requestedAt, state)) {
            speakerLoading = false
        }
        val stalePreSeek = isStaleSeekState(
            incoming = state,
            pendingTargetMs = pendingSeekTargetMs,
            pendingTrackId = pendingSeekTrackId,
            requestedAtMs = requestedAt,
            nowMs = now,
        )
        if (stalePreSeek) {
            // Preserve the optimistic seek position while an in-flight pre-seek frame lands.
            _speakerVolume.value = state.volume
            return
        }
        _remoteStatus.value = state
        remoteStatusAtMs = now
        _speakerVolume.value = state.volume
        requestedAt = 0L
        pendingSeekTargetMs = -1L
        pendingSeekTrackId = null
        _remoteStatusSeq.value += 1L

        if (!speakerLoading) speakerWantsPlay = state.playing
        if (!state.active && !speakerLoading) speakerWantsPlay = false
    }

    private fun onSpeakerQueue(queue: Queue) {
        peerQueue = queue
        _remoteQueue.value = queue
    }

    private fun receiveLoad(from: String, load: Load) {
        if (_speakerPeer.value != null) leavePeer(resumeHere = false)
        if (CastController.state.value.casting) CastController.disconnect(resumeHere = false)
        if (WearBridge.watchOutput.value.active) WearBridge.leaveWatchOutput()
        val songs = load.tracks.map { it.toSong() }
        if (songs.isEmpty()) return
        val prevController = servingFor
        servingFor = from
        pendingLoadIds = load.tracks.map { it.id }.toSet()
        pendingLoadUntilMs = SystemClock.elapsedRealtime() + 2_000L
        if (prevController != null && prevController != from) {
            sendToPeer(prevController, Release(stop = false))
        }
        val peerName = _peers.value.firstOrNull { it.id == from }?.name
        val c = controllerRef ?: return
        scope.launch(Dispatchers.Main) {
            c.repeatMode = ConnectRepeat.toMode(load.repeat)
            load.shuffle.let { wantedShuffle ->
                if (QueueShuffle.enabled.value != wantedShuffle) c.toggleShuffle()
            }
            c.playSongs(
                songs,
                load.index.coerceIn(songs.indices),
                startPositionMs = load.positionMs.coerceAtLeast(0L),
                playWhenReady = load.playing,
            )
            delay(80L)
            publish(force = true)
            if (!peerName.isNullOrBlank()) toast("Now playing here from $peerName")
        }
    }

    private fun receiveControl(control: Control) {
        if (control.action == "volume") {
            control.volume?.let(::setLocalVolume)
            publish(force = true)
            return
        }
        if (control.action == "autoplay") {
            val on = control.autoplay ?: return
            if (AppSettings.autoplay.value != on) controllerRef?.toggleAutoplay()
            return
        }
        val c = controllerRef ?: return
        when (control.action) {
            "play" -> {
                if (c.playbackState == Player.STATE_IDLE) c.prepare()
                if (c.playbackState == Player.STATE_ENDED) c.seekTo(0L)
                c.play()
            }
            "pause", "stop" -> c.pause()
            "seek" -> control.positionMs?.let { c.seekTo(it.coerceAtLeast(0L)) }
            "next" -> c.seekToNextMediaItem()
            "previous" -> c.seekToPrevious()
            "repeat" -> c.repeatMode = ConnectRepeat.toMode(control.repeat)
            "shuffle" -> control.shuffle?.let { on ->
                if (QueueShuffle.enabled.value != on) c.toggleShuffle()
            }
            "jump" -> {
                val wanted = control.index?.let { windowStart + it }
                val at = when {
                    wanted != null && wanted in 0 until c.mediaItemCount &&
                        c.getMediaItemAt(wanted).mediaId == control.id -> wanted
                    else -> (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == control.id }
                }
                if (at != null) {
                    c.seekTo(at, 0L)
                    c.play()
                }
            }
        }
        main.postDelayed({ publish(force = true) }, 150L)
    }

    // ---- Publishing local playback ----------------------------------------------

    private val playerEvents = object : Player.Listener {
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) = publishSoon()

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = publishSoon()
        override fun onIsPlayingChanged(isPlaying: Boolean) = publishSoon()
        override fun onPlaybackStateChanged(playbackState: Int) = publishSoon()
    }

    private fun publishSoon() {
        if (publishQueued || !hasAnyConnectedPeer()) return
        publishQueued = true
        main.postDelayed({
            publishQueued = false
            publish(force = true)
        }, 40L)
    }

    private fun startPublishing() {
        if (publisher?.isActive == true) return
        lastSent = null
        lastQueueIds = null
        publisher = scope.launch(Dispatchers.Main) {
            var tick = 0
            while (isActive) {
                publish(force = false, includeQueue = tick++ % 4 == 0)
                delay(PUBLISH_TICK_MS)
            }
        }
        autoplayWatch?.cancel()
        autoplayWatch = scope.launch(Dispatchers.Main) {
            var first = true
            AppSettings.autoplay.collect { on ->
                if (first) {
                    first = false
                } else {
                    broadcastToPeers(Control("autoplay", autoplay = on))
                }
            }
        }
        shuffleWatch?.cancel()
        shuffleWatch = scope.launch(Dispatchers.Main) {
            var first = true
            QueueShuffle.enabled.collect {
                if (first) first = false else publishSoon()
            }
        }
    }

    private fun stopPublishing() {
        publisher?.cancel()
        publisher = null
        autoplayWatch?.cancel()
        autoplayWatch = null
        shuffleWatch?.cancel()
        shuffleWatch = null
    }

    private fun publish(force: Boolean, includeQueue: Boolean = true) {
        val c = controllerRef?.takeIf { it.isConnected } ?: return
        if (!hasAnyConnectedPeer()) return
        val remote = _speakerPeer.value != null || CastController.state.value.casting || WearBridge.watchOutput.value.active
        val item = c.currentMediaItem
        val now = SystemClock.elapsedRealtime()
        val waitingLoad = pendingLoadIds
        if (waitingLoad.isNotEmpty()) {
            if (item?.mediaId in waitingLoad) {
                pendingLoadIds = emptySet()
                pendingLoadUntilMs = 0L
            } else if (now < pendingLoadUntilMs) {
                return
            } else {
                pendingLoadIds = emptySet()
                pendingLoadUntilMs = 0L
            }
        }
        val state = State(
            active = !remote && item != null,
            playing = !remote && c.playWhenReady && c.playbackState != Player.STATE_ENDED,
            buffering = c.playbackState == Player.STATE_BUFFERING,
            ended = c.playbackState == Player.STATE_ENDED,
            track = item?.toSong()?.toConnect(),
            positionMs = c.currentPosition.coerceAtLeast(0L),
            durationMs = c.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0L) ?: 0L,
            volume = localVolume(),
            repeat = ConnectRepeat.fromMode(c.repeatMode),
            shuffle = QueueShuffle.enabled.value,
            rate = c.playbackParameters.speed,
            controlledBy = if (remote) null else servingFor,
        )
        val prev = lastSent
        val expected = prev?.let {
            if (it.playing && !it.buffering) it.positionMs + ((now - lastSentAt) * it.rate).toLong() else it.positionMs
        }
        val changed = prev == null ||
            prev.copy(positionMs = 0, durationMs = 0) != state.copy(positionMs = 0, durationMs = 0) ||
            abs((expected ?: 0L) - state.positionMs) > DRIFT_MS ||
            prev.durationMs != state.durationMs ||
            now - lastSentAt > 15_000L
        if (force || changed) {
            lastSent = state
            lastSentAt = now
            broadcastToPeers(state)
        }
        if (!includeQueue && !force) return
        val count = c.mediaItemCount
        val current = c.currentMediaItemIndex
        if (count == 0 || current < 0 || remote) {
            if (lastQueueIds != emptyList<String>() && !remote) {
                lastQueueIds = emptyList()
                broadcastToPeers(Queue(emptyList(), 0))
            }
            return
        }
        val start = (current - ConnectProtocol.QUEUE_BEHIND).coerceAtLeast(0)
        val end = (current + ConnectProtocol.QUEUE_AHEAD).coerceAtMost(count - 1)
        val items = (start..end).map { c.getMediaItemAt(it) }
        val ids = items.map { it.mediaId } + "@${current - start}"
        if (ids != lastQueueIds || force) {
            lastQueueIds = ids
            windowStart = start
            val q = Queue(items.map { it.toSong().toConnect() }, current - start)
            broadcastToPeers(q)
        }
    }

    private fun sendLoadFromController(peerId: String, c: MediaController, positionMs: Long, playing: Boolean) {
        val (tracks, idx) = queueWindow(c)
        if (tracks.isEmpty() || idx < 0) return
        speakerWantsPlay = playing
        speakerLoading = true
        requestedPositionMs = positionMs
        requestedAt = SystemClock.elapsedRealtime()
        sentWindowIds = tracks.map { it.id } + "@$idx"
        val sent = sendToPeer(
            peerId,
            Load(
                tracks = tracks,
                index = idx,
                positionMs = positionMs,
                playing = playing,
                repeat = ConnectRepeat.fromMode(c.repeatMode),
            ),
        )
        if (!sent) clearSpeakerState()
    }

    private fun queueWindow(player: Player): Pair<List<ConnectTrack>, Int> {
        val count = player.mediaItemCount
        val current = player.currentMediaItemIndex
        if (count == 0 || current !in 0 until count) return emptyList<ConnectTrack>() to -1
        val start = (current - ConnectProtocol.QUEUE_BEHIND).coerceAtLeast(0)
        val end = (current + ConnectProtocol.QUEUE_AHEAD).coerceAtMost(count - 1)
        val tracks = ArrayList<ConnectTrack>()
        var idx = -1
        for (i in start..end) {
            val item = player.getMediaItemAt(i)
            if (!isPortableTrackId(item.mediaId)) continue
            if (i == current) idx = tracks.size
            tracks += item.toSong().toConnect()
        }
        return tracks to idx
    }

    private fun indexOfMediaId(player: Player, mediaId: String): Int? {
        val from = player.currentMediaItemIndex.coerceAtLeast(0)
        return (from until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId == mediaId }
            ?: (0 until from).firstOrNull { player.getMediaItemAt(it).mediaId == mediaId }
    }

    private fun localVolume(): Float {
        if (!::app.isInitialized) return 1f
        val am = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return 1f
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max.toFloat()
    }

    private fun setLocalVolume(fraction: Float) {
        if (!::app.isInitialized) return
        val am = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(fraction.coerceIn(0f, 1f) * max), 0)
    }

    private fun form(): String {
        if (!::app.isInitialized) return "phone"
        val uiMode = (app.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)?.currentModeType
        if (uiMode == Configuration.UI_MODE_TYPE_TELEVISION) return "tv"
        return if (app.resources.configuration.smallestScreenWidthDp >= 600) "tablet" else "phone"
    }

    private fun decode(text: String): ConnectMessage? =
        runCatching { ConnectProtocol.json.decodeFromString(ConnectMessage.serializer(), text) }
            .onFailure { Log.d(TAG, "Unreadable connect frame: ${it.message}") }
            .getOrNull()

    private suspend fun DefaultWebSocketServerSession.sendText(message: ConnectMessage) {
        send(Frame.Text(ConnectProtocol.json.encodeToString(ConnectMessage.serializer(), message)))
    }

    private fun onMain(block: () -> Unit) {
        main.post(block)
    }

    internal fun toast(message: String) {
        if (::app.isInitialized) {
            main.post { Toast.makeText(app, message, Toast.LENGTH_SHORT).show() }
        }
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

internal suspend fun startConnectServer(
    candidates: List<Int>,
    host: String = "0.0.0.0",
    probe: Boolean = true,
    onError: (String, Throwable?) -> Unit = { _, _ -> },
    module: Application.() -> Unit,
): Pair<EmbeddedServer<*, *>, CompletableJob>? {
    val ordered = if (!probe) {
        candidates
    } else {
        buildList {
            candidates.forEach { candidate ->
                if (candidate == 0 || isPortAvailable(candidate, host)) {
                    add(candidate)
                } else {
                    onError("Connect port $candidate is already in use; trying fallback", null)
                }
            }
        }
    }
    for (candidate in ordered) {
        val parentJob = SupervisorJob()
        val errorHandler = CoroutineExceptionHandler { _, err ->
            onError("Connect server error on port $candidate: ${err.message}", err)
        }
        var instance: EmbeddedServer<*, *>? = null
        val result = runCatching {
            val cfg = serverConfig(applicationEnvironment()) {
                parentCoroutineContext = parentJob + Dispatchers.IO + errorHandler
                module(module)
            }
            embeddedServer(CIO, cfg) {
                connector {
                    this.host = host
                    this.port = candidate
                }
            }.also {
                instance = it
                it.startSuspend(wait = false)
            }
        }
        val started = result.getOrNull()
        if (started != null) return started to parentJob
        val err = result.exceptionOrNull()
        if (err is CancellationException && !currentCoroutineContext().isActive) {
            runCatching { instance?.stop(0, 0) }
            parentJob.cancel()
            throw err
        }
        onError("Connect port $candidate unavailable: ${err?.message}", err)
        runCatching { instance?.stop(0, 0) }
        parentJob.cancel()
    }
    return null
}

internal fun selectPreferredLanIpv4(candidates: List<Pair<String, String>>): String? {
    fun priority(entry: Pair<String, String>): Int? {
        val (ifaceRaw, ip) = entry
        if (ip.isBlank() || ip.startsWith("127.") || ip.startsWith("169.254.") || ip.startsWith("0.")) return null
        val iface = ifaceRaw.lowercase()
        val ifaceScore = when {
            iface.startsWith("wlan") || iface.startsWith("ap") || iface.startsWith("swlan") -> 0
            iface.startsWith("rndis") || iface.startsWith("usb") || iface.startsWith("eth") || iface.startsWith("en") -> 1
            iface.startsWith("tun") || iface.startsWith("ppp") || iface.startsWith("wg") -> 4
            iface.startsWith("rmnet") || iface.startsWith("ccmni") || iface.startsWith("v4-rmnet") -> 5
            else -> 2
        }
        val ipScore = when {
            ip.startsWith("192.168.") -> 0
            ip.startsWith("172.") && ip.substringAfter("172.").substringBefore('.').toIntOrNull()?.let { it in 16..31 } == true -> 1
            ip.startsWith("10.") -> 2
            else -> 3
        }
        return ifaceScore * 10 + ipScore
    }
    return candidates
        .mapNotNull { candidate -> priority(candidate)?.let { candidate.second to it } }
        .minByOrNull { it.second }
        ?.first
}

internal fun isPortAvailable(port: Int, host: String = "0.0.0.0"): Boolean {
    if (port == 0) return true
    return runCatching {
        ServerSocket().use { socket ->
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(host, port))
        }
    }.isSuccess
}

internal fun computeRemotePositionMs(
    state: State?,
    statusAtMs: Long,
    nowMs: Long,
    speakerLoading: Boolean,
    requestedPositionMs: Long,
    requestedAtMs: Long,
    seekGraceMs: Long = 1_500L,
    loadGraceMs: Long = 8_000L,
): Long {
    val s = state ?: return requestedPositionMs
    val sinceRequest = (nowMs - requestedAtMs).coerceAtLeast(0L)
    if ((speakerLoading && sinceRequest < loadGraceMs) || (requestedAtMs > 0L && sinceRequest < seekGraceMs)) {
        return requestedPositionMs
    }
    if (!s.playing || s.buffering) return s.positionMs
    val rate = s.rate.takeIf { it > 0f } ?: 1f
    val ran = ((nowMs - statusAtMs).coerceAtLeast(0L) * rate).toLong()
    val pos = s.positionMs + ran
    return if (s.durationMs > 0L) pos.coerceAtMost(s.durationMs) else pos
}

internal fun isStaleSeekState(
    incoming: State,
    pendingTargetMs: Long,
    pendingTrackId: String?,
    requestedAtMs: Long,
    nowMs: Long,
    seekGraceMs: Long = 1_500L,
): Boolean {
    if (pendingTargetMs < 0L || requestedAtMs <= 0L) return false
    if ((nowMs - requestedAtMs).coerceAtLeast(0L) >= seekGraceMs) return false
    if (pendingTrackId != null && incoming.track?.id != pendingTrackId) return false
    return abs(incoming.positionMs - pendingTargetMs) > 2_500L
}

internal fun shouldClearSpeakerLoading(
    incomingTrackId: String?,
    sentList: List<String>,
    sentIdx: Int,
    nowMs: Long,
    requestedAtMs: Long,
    state: State,
    fallbackGraceMs: Long = 2_500L,
): Boolean {
    if (requestedAtMs > 0L && (nowMs - requestedAtMs).coerceAtLeast(0L) >= fallbackGraceMs) return true
    if (incomingTrackId == null) return false
    if (incomingTrackId == sentList.getOrNull(sentIdx) || incomingTrackId in sentList) return true
    return state.active && !state.buffering && state.positionMs > 0L
}
