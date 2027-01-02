package com.music.raaga.data.connect

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetAddress
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Coordinates Raaga Connect on Desktop (BitChord Connect architecture, LAN-only encrypted WebSocket).
 *
 * Keeps paired phones discovered and connected via one-shot unicast mDNS (`_raaga._tcp.local`),
 * remembered `(host, port)`, and default-gateway hotspot/USB-tether fallback.
 */
class DesktopConnectManager(
    private val store: ConnectStore,
    private val appVersion: String,
    private val getLocalState: () -> State,
    private val getLocalQueue: () -> Queue?,
    private val getLocalAddons: () -> List<ConnectAddon> = { emptyList() },
    private val onInstallAddon: (ConnectAddon) -> Unit = {},
    private val onLoadReceived: (fromName: String, load: Load) -> Unit = { _, _ -> },
    private val onControlReceived: (Control) -> Unit = {},
    private val onReleaseReceived: () -> Unit = {},
    private val onLocalPauseRequested: () -> Unit = {},
    private val onResumeLocalRequested: (track: ConnectTrack?, positionMs: Long, playing: Boolean) -> Unit = { _, _, _ -> },
    private val onResumeLocalQueue: ((tracks: List<ConnectTrack>, index: Int, positionMs: Long, playing: Boolean) -> Unit)? = null,
    private val onFavoriteReceived: (id: String, liked: Boolean) -> Unit = { _, _ -> },
    private val onQueueFromPeer: (fromId: String, queue: Queue) -> Unit = { _, _ -> },
    private val onToast: (String) -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private data class LiveEntry(
        var found: ConnectDiscovery.Found? = null,
        var link: ConnectLink? = null,
        var cloudReady: Boolean = false,
        var hello: Hello? = null,
        var state: State? = null,
        var stateAt: Long = 0L,
        var queue: Queue? = null,
        var addons: List<ConnectAddon>? = null,
    )

    private val live = ConcurrentHashMap<String, LiveEntry>()
    private val dialling = ConcurrentHashMap.newKeySet<String>()
    private val lyricsWaiting = ConcurrentHashMap<String, CompletableDeferred<LyricsAnswer>>()

    private val _enabled = MutableStateFlow(store.enabled)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _name = MutableStateFlow(store.customName ?: defaultHostName())
    val currentDeviceName: StateFlow<String> = _name.asStateFlow()

    private val _devices = MutableStateFlow<List<ConnectPeer>>(emptyList())
    val devices: StateFlow<List<ConnectPeer>> = _devices.asStateFlow()

    private val _paired = MutableStateFlow<List<PairedDevice>>(store.paired())
    val paired: StateFlow<List<PairedDevice>> = _paired.asStateFlow()

    private val _pairing = MutableStateFlow<OutgoingPairing?>(null)
    val pairing: StateFlow<OutgoingPairing?> = _pairing.asStateFlow()

    private val _incomingPairing = MutableStateFlow<PairingRequest?>(null)
    val incomingPairing: StateFlow<PairingRequest?> = _incomingPairing.asStateFlow()

    @Volatile
    private var incomingDecision: CompletableDeferred<Boolean>? = null

    private val _activeRemoteDevice = MutableStateFlow<ConnectPeer?>(null)
    val activeRemoteDevice: StateFlow<ConnectPeer?> = _activeRemoteDevice.asStateFlow()

    private val _remoteStatus = MutableStateFlow<State?>(null)
    val remoteStatus: StateFlow<State?> = _remoteStatus.asStateFlow()

    private val _remoteStatusSeq = MutableStateFlow(0L)
    val remoteStatusSeq: StateFlow<Long> = _remoteStatusSeq.asStateFlow()

    @Volatile
    private var lastSeekTargetMs = -1L
    @Volatile
    private var lastSeekTrackId: String? = null
    @Volatile
    private var lastSeekAtMs = 0L

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val cloudRelay by lazy {
        CloudConnectRelay(
            scope = scope,
            ownProvider = {
                val me = own()
                CloudConnectRelay.OwnInfo(me.id, me.name, me.platform, me.form, me.app)
            },
            secretProvider = { store.cloudSecret },
            watchProvider = { store.paired().map { it.id } },
            keyLookup = { id ->
                store.find(id)?.let { runCatching { Base64.getDecoder().decode(it.key) }.getOrNull() }
            },
            onSavePaired = { device ->
                store.remember(device)
                _paired.value = store.paired()
                publishSnapshot()
            },
            onPeerForgotUs = { peerId ->
                store.forget(peerId)
                _paired.value = store.paired()
                live.remove(peerId)
                publishSnapshot()
            },
            onIncomingPairConfirm = { req, cancelled ->
                awaitIncomingPairDecision(req, cancelled)
            },
            onOutgoingPairingChange = { state ->
                _pairing.value = state
            },
            onPeerReady = { hello ->
                val entry = live.computeIfAbsent(hello.id) { LiveEntry() }
                entry.cloudReady = true
                entry.hello = hello
                sendToEntry(hello.id, AddonsRequest)
                publishSnapshot()
                publishLocalState(force = true)
            },
            onPeerClosed = { peerId ->
                onCloudClosed(peerId)
            },
            onPeerMessage = { fromId, msg ->
                onMessage(fromId, msg)
            },
        )
    }

    val cloudConnected: StateFlow<Boolean> get() = cloudRelay.cloudConnected
    val cloudPairCode: StateFlow<String?> get() = cloudRelay.pairCode

    private val _cloudEnabled = MutableStateFlow(store.cloudEnabled)
    val cloudEnabled: StateFlow<Boolean> = _cloudEnabled.asStateFlow()

    private val _cloudServerUrl = MutableStateFlow(store.cloudServerUrl ?: ConnectProtocol.CLOUD_DEFAULT_SERVER)
    val cloudServerUrl: StateFlow<String> = _cloudServerUrl.asStateFlow()

    private val scanningFlag = AtomicBoolean(false)

    @Volatile
    private var servingFor: String? = null
    @Volatile
    private var pendingLoadIds: Set<String> = emptySet()
    @Volatile
    private var pendingLoadUntilMs: Long = 0L
    @Volatile
    private var pairingCancel: (() -> Unit)? = null
    @Volatile
    private var lastNetwork = ""
    @Volatile
    private var appVisible = true
    private val panelOpenCount = java.util.concurrent.atomic.AtomicInteger(0)
    private var scanJob: Job? = null
    private var netJob: Job? = null
    private var publishJob: Job? = null
    private var lastSentState: State? = null
    private var lastSentAt = 0L
    private var lastQueueKey = ""

    fun start() {
        cloudRelay.setServerUrls(resolveCloudServerUrls(store.cloudServerUrl))
        publishSnapshot()
        if (_enabled.value) {
            runLoops()
            if (_cloudEnabled.value) {
                cloudRelay.start()
            }
        }
    }

    fun setAppVisible(visible: Boolean) {
        appVisible = visible
    }

    fun setPanelOpen(open: Boolean) {
        val count = if (open) {
            panelOpenCount.incrementAndGet()
        } else {
            panelOpenCount.updateAndGet { cur -> if (cur > 0) cur - 1 else 0 }
        }
        if (open && count == 1 && _enabled.value) {
            scope.launch { scan() }
        }
    }

    fun stop() {
        haltLoops()
        cloudRelay.stop()
    }

    fun setEnabled(on: Boolean) {
        store.enabled = on
        _enabled.value = on
        if (on) {
            runLoops()
            if (_cloudEnabled.value) {
                cloudRelay.start()
            }
        } else {
            haltLoops()
            cloudRelay.stop()
        }
        publishSnapshot()
    }

    fun setCloudEnabled(on: Boolean) {
        store.cloudEnabled = on
        _cloudEnabled.value = on
        if (on && _enabled.value) {
            cloudRelay.start()
        } else {
            cloudRelay.stop()
        }
    }

    fun clearControllerOwnership() {
        servingFor = null
        pendingLoadIds = emptySet()
        pendingLoadUntilMs = 0L
    }

    fun updateDeviceName(newName: String) {
        val trimmed = newName.trim().take(60)
        if (trimmed.isEmpty()) return
        store.customName = trimmed
        _name.value = trimmed
        connectedPeerIds().forEach { sendToEntry(it, DeviceInfo(trimmed)) }
        cloudRelay.updateMeta(trimmed, appVersion)
        publishSnapshot()
    }

    fun acceptPairing() = incomingDecision?.complete(true)

    fun declinePairing() = incomingDecision?.complete(false)

    fun requestCloudPairCode() {
        if (!_enabled.value) setEnabled(true)
        if (!_cloudEnabled.value) setCloudEnabled(true)
        _lastError.value = null
        cloudRelay.requestPairCode()
    }

    fun dismissCloudPairCode() = cloudRelay.dismissPairCode()

    fun pairViaCloudCode(code: String) {
        if (!_enabled.value) setEnabled(true)
        if (!_cloudEnabled.value) setCloudEnabled(true)
        _lastError.value = null
        cloudRelay.claimPairCode(code)
    }

    fun setCloudServerUrl(url: String?) {
        val cleaned = url?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
        store.cloudServerUrl = cleaned
        val effective = cleaned ?: ConnectProtocol.CLOUD_DEFAULT_SERVER
        _cloudServerUrl.value = effective
        cloudRelay.setServerUrls(resolveCloudServerUrls(cleaned))
    }

    private suspend fun awaitIncomingPairDecision(
        req: PairingRequest,
        cancelled: CompletableDeferred<Unit>,
    ): Boolean {
        if (incomingDecision != null) return false
        val decision = CompletableDeferred<Boolean>()
        incomingDecision = decision
        _incomingPairing.value = req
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
            _incomingPairing.value = null
            incomingDecision = null
        }
    }

    fun refreshDiscovery() {
        if (!_enabled.value) return
        _lastError.value = null
        scope.launch { scan() }
    }

    fun clearError() {
        _lastError.value = null
    }

    fun connectManual(rawAddress: String) {
        val parsed = parseManualAddress(rawAddress)
        if (parsed == null) {
            _lastError.value = "Enter a valid IP or host:port (default ${ConnectProtocol.DEFAULT_PORT})"
            return
        }
        val (host, port) = parsed
        if (!_enabled.value) setEnabled(true)
        _lastError.value = null
        scope.launch {
            _isScanning.value = true
            try {
                val greeting = ConnectLink.greet(host, port, own(), 4_000L)
                val id = greeting.hello.id
                val found = ConnectDiscovery.Found(id, greeting.hello.name, host, port, "manual")
                val entry = live.computeIfAbsent(id) { LiveEntry() }
                entry.found = found
                entry.hello = greeting.hello
                val paired = store.find(id)
                if (paired != null && greeting.hello.known == true) {
                    val keyBytes = Base64.getDecoder().decode(paired.key)
                    val link = ConnectLink.resume(
                        greeting = greeting,
                        key = keyBytes,
                        own = own(),
                        onMessage = { msg -> onMessage(id, msg) },
                        onClosed = { onLinkClosed(id) },
                    )
                    attach(id, link, found)
                } else {
                    if (paired != null && greeting.hello.known != true) {
                        store.forget(id)
                        _paired.value = store.paired()
                    }
                    greeting.close("manual")
                    publishSnapshot()
                    pair(id)
                }
            } catch (e: ConnectLink.HandshakeException) {
                _lastError.value = "Couldn't reach $host:$port (${e.message})"
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun installAddon(addon: ConnectAddon) = onInstallAddon(addon)

    fun announceLike(videoId: String, liked: Boolean) {
        if (!isPortableTrackId(videoId)) return
        val msg = Favorite(videoId, liked)
        connectedPeerIds().forEach { sendToEntry(it, msg) }
    }

    fun announceAutoplay(on: Boolean) {
        val msg = Control("autoplay", autoplay = on)
        connectedPeerIds().forEach { sendToEntry(it, msg) }
    }

    suspend fun requestLyricsFromPhone(req: LyricsRequest, timeoutMs: Long = 12_000L): LyricsAnswer? {
        if (!isPortableTrackId(req.id)) return null
        val targetId = _activeRemoteDevice.value?.id?.takeIf { isPeerConnected(it) }
            ?: connectedPeerIds().firstOrNull()
            ?: return null
        val deferred = CompletableDeferred<LyricsAnswer>()
        lyricsWaiting[req.id] = deferred
        try {
            if (!sendToEntry(targetId, req)) return null
            return withTimeoutOrNull(timeoutMs) { deferred.await() }
        } finally {
            lyricsWaiting.remove(req.id, deferred)
        }
    }

    fun forget(id: String) {
        sendToEntry(id, ConnectError("unpaired"))
        val lanLink = live[id]?.link
        if (lanLink != null) {
            scope.launch {
                delay(120L)
                lanLink.close("forgotten")
            }
        }
        forgetLocally(id)
    }

    private fun forgetLocally(id: String) {
        store.forget(id)
        _paired.value = store.paired()
        live.remove(id)
        cloudRelay.disconnectPeer(id)
        if (_activeRemoteDevice.value?.id == id) {
            _activeRemoteDevice.value = null
            _remoteStatus.value = null
            _remoteStatusSeq.value += 1L
        }
        if (servingFor == id) {
            servingFor = null
        }
        publishSnapshot()
    }

    fun pair(id: String) {
        val entry = live[id]
        val found = entry?.found ?: return
        val cur = _pairing.value
        if (cur?.status == OutgoingPairingStatus.CONNECTING || cur?.status == OutgoingPairingStatus.WAITING) return
        val displayName = entry.hello?.name ?: found.name ?: "Phone"
        _pairing.value = OutgoingPairing(id, displayName, null, OutgoingPairingStatus.CONNECTING)

        scope.launch {
            var cancelled = false
            try {
                val greeting = ConnectLink.greet(found.host, found.port, own())
                pairingCancel = {
                    cancelled = true
                    greeting.close("cancelled")
                }
                val link = ConnectLink.pair(
                    greeting = greeting,
                    own = own(),
                    onCode = { code ->
                        _pairing.value = OutgoingPairing(id, displayName, code, OutgoingPairingStatus.WAITING)
                    },
                    onPaired = { key ->
                        store.remember(
                            PairedDevice(
                                id = greeting.hello.id,
                                name = greeting.hello.name,
                                platform = greeting.hello.platform,
                                form = greeting.hello.form,
                                key = Base64.getEncoder().encodeToString(key),
                                pairedAt = System.currentTimeMillis(),
                                host = found.host,
                                port = found.port,
                            ),
                        )
                        _paired.value = store.paired()
                        cloudRelay.updateWatch()
                    },
                    onMessage = { msg -> onMessage(greeting.hello.id, msg) },
                    onClosed = { onLinkClosed(greeting.hello.id) },
                )
                attach(greeting.hello.id, link, found)
                _pairing.value = OutgoingPairing(id, displayName, _pairing.value?.code, OutgoingPairingStatus.PAIRED)
            } catch (e: ConnectLink.HandshakeException) {
                if (!cancelled) {
                    val status = if (e.code == "declined") OutgoingPairingStatus.DECLINED else OutgoingPairingStatus.FAILED
                    _pairing.value = OutgoingPairing(id, displayName, null, status, e.message)
                }
            } finally {
                pairingCancel = null
                publishSnapshot()
            }
        }
    }

    fun cancelPairing() {
        pairingCancel?.invoke()
        pairingCancel = null
        cloudRelay.cancelOutgoingPairing()
        _pairing.value = null
    }

    // ---- Playback ownership (Desktop -> Any Peer) --------------------------------

    fun transferTo(id: String) {
        val peer = _devices.value.firstOrNull { it.id == id && it.connected } ?: return
        if (!isPeerConnected(id)) return
        val queue = getLocalQueue()
        val state = getLocalState()
        if (queue == null || queue.tracks.isEmpty() || queue.index !in queue.tracks.indices) {
            _activeRemoteDevice.value = peer
            _remoteStatus.value = peer.state
            return
        }
        val portableTracks = ArrayList<ConnectTrack>()
        var mappedIdx = -1
        queue.tracks.forEachIndexed { idx, t ->
            if (!isPortableTrackId(t.id)) return@forEachIndexed
            if (idx == queue.index) mappedIdx = portableTracks.size
            portableTracks += t
        }
        if (mappedIdx < 0) {
            onToast("Current track can't play on ${peer.name}")
            return
        }
        val load = Load(
            tracks = portableTracks,
            index = mappedIdx,
            positionMs = state.positionMs.coerceAtLeast(0L),
            playing = state.playing,
            repeat = state.repeat,
        )
        if (!sendToEntry(id, load)) {
            onToast("Couldn't reach ${peer.name}")
            return
        }
        onLocalPauseRequested()
        servingFor = null
        _activeRemoteDevice.value = peer
        _remoteStatus.value = peer.state
    }

    fun loadExplicitQueueToRemote(tracks: List<ConnectTrack>, startIndex: Int, positionMs: Long, playing: Boolean) {
        val remoteId = _activeRemoteDevice.value?.id ?: return
        if (!isPeerConnected(remoteId)) return
        val portable = ArrayList<ConnectTrack>()
        var mapped = -1
        tracks.forEachIndexed { i, t ->
            if (!isPortableTrackId(t.id)) return@forEachIndexed
            if (i == startIndex) mapped = portable.size
            portable += t
        }
        if (portable.isEmpty()) return
        val idx = if (mapped >= 0) mapped else 0
        sendToEntry(remoteId, Load(portable, idx, positionMs.coerceAtLeast(0L), playing, getLocalState().repeat))
    }

    fun takeBack() {
        val remote = _activeRemoteDevice.value ?: return
        val entry = live[remote.id]
        val status = entry?.state ?: _remoteStatus.value
        val queue = entry?.queue ?: remote.queue
        val pos = remote.positionNow(System.currentTimeMillis())
        sendToEntry(remote.id, Release(stop = true))
        _activeRemoteDevice.value = null
        _remoteStatus.value = null
        val queueCb = onResumeLocalQueue
        if (queue != null && queue.tracks.isNotEmpty() && queueCb != null) {
            queueCb(queue.tracks, queue.index.coerceIn(queue.tracks.indices), pos, status?.playing == true)
        } else {
            onResumeLocalRequested(status?.track, pos, status?.playing == true)
        }
    }

    fun sendPlay() = sendControl(Control("play")) { it.copy(playing = true) }
    fun sendPause() = sendControl(Control("pause")) { it.copy(playing = false) }
    fun sendToggle() {
        val playing = _remoteStatus.value?.playing ?: false
        if (playing) sendPause() else sendPlay()
    }
    fun sendNext() = sendControl(Control("next"))
    fun sendPrevious() = sendControl(Control("previous"))
    fun sendSeek(positionMs: Long) {
        val target = positionMs.coerceAtLeast(0L)
        lastSeekTargetMs = target
        lastSeekTrackId = _remoteStatus.value?.track?.id
        lastSeekAtMs = System.currentTimeMillis()
        sendControl(Control("seek", positionMs = target)) {
            it.copy(positionMs = target)
        }
    }
    fun sendVolume(volume: Float) = sendControl(Control("volume", volume = volume.coerceIn(0f, 1f))) {
        it.copy(volume = volume.coerceIn(0f, 1f))
    }
    fun sendRepeat(mode: Int) = sendControl(Control("repeat", repeat = ConnectRepeat.fromMode(mode))) {
        it.copy(repeat = ConnectRepeat.fromMode(mode))
    }
    fun sendShuffle(on: Boolean) = sendControl(Control("shuffle", shuffle = on)) {
        it.copy(shuffle = on)
    }

    private fun sendControl(control: Control, optimistic: ((State) -> State)? = null) {
        val remoteId = _activeRemoteDevice.value?.id ?: return
        sendToEntry(remoteId, control)
        if (optimistic != null) {
            val cur = _remoteStatus.value ?: return
            _remoteStatus.value = optimistic(cur)
            _remoteStatusSeq.value += 1L
        }
    }

    private fun isPeerConnected(id: String): Boolean =
        live[id]?.link != null || cloudRelay.isPeerConnected(id)

    private fun connectedPeerIds(): Set<String> {
        val ids = LinkedHashSet<String>()
        for ((id, e) in live) {
            if (e.link != null || e.cloudReady) ids.add(id)
        }
        ids.addAll(cloudRelay.connectedPeerIds())
        return ids
    }

    private fun sendToEntry(id: String, msg: ConnectMessage): Boolean {
        val link = live[id]?.link
        if (link != null && link.send(msg)) return true
        return cloudRelay.send(id, msg)
    }

    // ---- Background loops -------------------------------------------------------

    private fun runLoops() {
        lastNetwork = ConnectDiscovery.networkSignature()
        if (panelOpenCount.get() > 0 || store.paired().isNotEmpty()) {
            scope.launch { scan() }
        }
        scanJob?.cancel()
        scanJob = scope.launch {
            while (isActive) {
                val isPanelOpen = panelOpenCount.get() > 0
                val delayMs = when {
                    isPanelOpen -> SCAN_MS
                    !appVisible -> HIDDEN_SCAN_MS
                    else -> BACKGROUND_SCAN_MS
                }
                delay(delayMs)
                val openNow = panelOpenCount.get() > 0
                val paired = store.paired()
                if (openNow || paired.any { live[it.id]?.link == null }) {
                    scan()
                }
            }
        }
        netJob?.cancel()
        netJob = scope.launch {
            while (isActive) {
                delay(if (appVisible || panelOpenCount.get() > 0) NETWORK_POLL_MS else HIDDEN_NETWORK_POLL_MS)
                val now = ConnectDiscovery.networkSignature()
                if (now != lastNetwork) {
                    lastNetwork = now
                    live.entries.removeIf { !isPeerConnected(it.key) }
                    if (panelOpenCount.get() > 0 || store.paired().isNotEmpty()) {
                        scan()
                    }
                }
            }
        }
        publishJob?.cancel()
        publishJob = scope.launch {
            while (isActive) {
                val hasActiveLink = connectedPeerIds().isNotEmpty()
                delay(if (hasActiveLink) PUBLISH_TICK_MS else IDLE_PUBLISH_TICK_MS)
                if (hasActiveLink) publishLocalState(force = false)
            }
        }
    }

    private fun haltLoops() {
        scanJob?.cancel(); scanJob = null
        netJob?.cancel(); netJob = null
        publishJob?.cancel(); publishJob = null
        pairingCancel?.invoke(); pairingCancel = null
        live.values.forEach { it.link?.close("off") }
        live.clear()
        _activeRemoteDevice.value = null
        _remoteStatus.value = null
    }

    private suspend fun scan() {
        if (!scanningFlag.compareAndSet(false, true)) return
        _isScanning.value = true
        try {
            val mdns = ConnectDiscovery.browse()
            val gws = ConnectDiscovery.gateways()
            val candidates = ArrayList<ConnectDiscovery.Found>(mdns)
            for (p in store.paired()) {
                val host = p.host
                if (!host.isNullOrBlank() && candidates.none { it.id == p.id }) {
                    candidates += ConnectDiscovery.Found(p.id, p.name, host, p.port ?: ConnectProtocol.DEFAULT_PORT, "remembered")
                }
            }
            for (gw in gws) {
                if (candidates.none { it.host == gw }) {
                    candidates += ConnectDiscovery.Found(null, null, gw, ConnectProtocol.DEFAULT_PORT, "gateway")
                }
            }
            candidates.forEach { candidate ->
                scope.launch { consider(candidate) }
            }
        } finally {
            scanningFlag.set(false)
            _isScanning.value = false
        }
    }

    private suspend fun consider(candidate: ConnectDiscovery.Found) {
        if (candidate.id != null && live[candidate.id]?.link != null) return
        val key = "${candidate.host}:${candidate.port}"
        if (!dialling.add(key)) return
        try {
            val timeout = if (candidate.via == "mdns") 3_000L else 1_500L
            val greeting = ConnectLink.greet(candidate.host, candidate.port, own(), timeout)
            val id = greeting.hello.id
            val found = candidate.copy(id = id, name = greeting.hello.name)
            val entry = live.computeIfAbsent(id) { LiveEntry() }
            entry.found = found
            entry.hello = greeting.hello
            if (entry.link != null) {
                greeting.close("duplicate")
                return
            }
            val paired = store.find(id)
            if (paired == null) {
                greeting.close("later")
                publishSnapshot()
                return
            }
            if (greeting.hello.known != true) {
                greeting.close("unpaired")
                store.forget(id)
                _paired.value = store.paired()
                publishSnapshot()
                return
            }
            val keyBytes = Base64.getDecoder().decode(paired.key)
            val link = ConnectLink.resume(
                greeting = greeting,
                key = keyBytes,
                own = own(),
                onMessage = { msg -> onMessage(id, msg) },
                onClosed = { onLinkClosed(id) },
            )
            attach(id, link, found)
        } catch (e: ConnectLink.HandshakeException) {
            if (e.code == "unpaired" && candidate.id != null) {
                store.forget(candidate.id)
                _paired.value = store.paired()
            } else if (candidate.via == "mdns") {
                System.err.println("RaagaConnect: greet ${candidate.host}:${candidate.port} failed (${e.code}): ${e.message}")
            }
        } finally {
            dialling.remove(key)
        }
    }

    private fun attach(id: String, link: ConnectLink, found: ConnectDiscovery.Found) {
        val entry = live.computeIfAbsent(id) { LiveEntry() }
        entry.link?.close("replaced")
        entry.link = link
        entry.found = found
        store.updateLocation(id, found.host, found.port, link.peer.name)
        _paired.value = store.paired()
        link.send(AddonsRequest)
        publishSnapshot()
        publishLocalState(force = true)
    }

    private fun onLinkClosed(id: String) {
        val entry = live[id] ?: return
        entry.link = null
        if (!cloudRelay.isPeerConnected(id)) {
            entry.state = null
            entry.queue = null
            if (_activeRemoteDevice.value?.id == id) {
                _activeRemoteDevice.value = null
                _remoteStatus.value = null
            }
            if (servingFor == id) servingFor = null
        }
        publishSnapshot()
        if (_enabled.value) {
            scope.launch {
                delay(2_000L)
                scan()
            }
        }
    }

    private fun onCloudClosed(id: String) {
        val entry = live[id] ?: return
        entry.cloudReady = false
        if (entry.link == null) {
            entry.state = null
            entry.queue = null
            if (_activeRemoteDevice.value?.id == id) {
                _activeRemoteDevice.value = null
                _remoteStatus.value = null
            }
            if (servingFor == id) servingFor = null
        }
        publishSnapshot()
    }

    private fun onMessage(fromId: String, message: ConnectMessage) {
        val entry = live.computeIfAbsent(fromId) { LiveEntry() }
        when (message) {
            is State -> {
                val now = System.currentTimeMillis()
                entry.state = message
                entry.stateAt = now
                if (_activeRemoteDevice.value?.id == fromId) {
                    if (shouldYieldToController(message.controlledBy, store.deviceId)) {
                        val peerName = _activeRemoteDevice.value?.name ?: "Device"
                        _activeRemoteDevice.value = null
                        _remoteStatus.value = null
                        _remoteStatusSeq.value += 1L
                        onToast("$peerName switched to another controller")
                    } else {
                        val staleSeek = lastSeekTargetMs >= 0L &&
                            now - lastSeekAtMs in 0L..1_500L &&
                            (lastSeekTrackId == null || message.track?.id == lastSeekTrackId) &&
                            abs(message.positionMs - lastSeekTargetMs) > 2_500L
                        if (!staleSeek) {
                            lastSeekTargetMs = -1L
                            lastSeekTrackId = null
                            lastSeekAtMs = 0L
                            _remoteStatus.value = message
                            _remoteStatusSeq.value += 1L
                        }
                    }
                }
            }
            is Queue -> {
                entry.queue = message
                if (servingFor == fromId) onQueueFromPeer(fromId, message)
            }
            is Addons -> {
                entry.addons = message.addons
                publishSnapshot()
            }
            AddonsRequest -> sendToEntry(fromId, Addons(getLocalAddons()))
            is DeviceInfo -> {
                store.rename(fromId, message.name)
                _paired.value = store.paired()
                entry.hello = entry.hello?.copy(name = message.name)
                publishSnapshot()
            }
            is Load -> {
                val portable = ArrayList<ConnectTrack>()
                var mapped = -1
                message.tracks.forEachIndexed { idx, t ->
                    if (!isPortableTrackId(t.id)) return@forEachIndexed
                    if (idx == message.index) mapped = portable.size
                    portable += t
                }
                if (mapped < 0) {
                    sendToEntry(fromId, ConnectError("unplayable"))
                    return
                }
                val prevController = servingFor
                _activeRemoteDevice.value = null
                _remoteStatus.value = null
                servingFor = fromId
                pendingLoadIds = portable.map { it.id }.toSet()
                pendingLoadUntilMs = System.currentTimeMillis() + 2_000L
                if (prevController != null && prevController != fromId) {
                    sendToEntry(prevController, Release(stop = false))
                }
                val fromName = store.find(fromId)?.name ?: entry.hello?.name ?: "Device"
                onLoadReceived(fromName, message.copy(tracks = portable, index = mapped))
                scope.launch {
                    delay(120L)
                    publishLocalState(force = true)
                }
            }
            is Control -> {
                onControlReceived(message)
                scope.launch {
                    delay(80L)
                    publishLocalState(force = true)
                }
            }
            is Release -> {
                if (_activeRemoteDevice.value?.id == fromId) {
                    _activeRemoteDevice.value = null
                    _remoteStatus.value = null
                    _remoteStatusSeq.value += 1L
                } else if (servingFor == fromId) {
                    servingFor = null
                    onLocalPauseRequested()
                }
            }
            is Ping -> sendToEntry(fromId, Pong(message.at))
            is LyricsAnswer -> lyricsWaiting[message.id]?.complete(message)
            is Favorite -> if (isPortableTrackId(message.id)) onFavoriteReceived(message.id, message.liked)
            is ConnectError -> if (message.code == "unpaired") {
                forgetLocally(fromId)
                return
            } else if (message.code == "unplayable" && _activeRemoteDevice.value?.id == fromId) {
                val targetName = _activeRemoteDevice.value?.name ?: "remote device"
                _activeRemoteDevice.value = null
                _remoteStatus.value = null
                onToast("That track can't play on $targetName")
            }
            else -> Unit
        }
        if (message !is State && message !is Queue) return
        publishSnapshot()
    }

    private fun publishLocalState(force: Boolean) {
        val activeIds = connectedPeerIds()
        if (activeIds.isEmpty()) return
        val remoteActive = _activeRemoteDevice.value != null
        val raw = getLocalState()
        val now = System.currentTimeMillis()
        val waitingLoad = pendingLoadIds
        if (!remoteActive && waitingLoad.isNotEmpty()) {
            if (raw.track?.id in waitingLoad) {
                pendingLoadIds = emptySet()
                pendingLoadUntilMs = 0L
            } else if (now < pendingLoadUntilMs) {
                return
            } else {
                pendingLoadIds = emptySet()
                pendingLoadUntilMs = 0L
            }
        }
        val state = if (remoteActive) {
            raw.copy(active = false, playing = false, controlledBy = null)
        } else {
            raw.copy(controlledBy = servingFor)
        }
        val prev = lastSentState
        val expected = prev?.let {
            if (it.playing && !it.buffering) it.positionMs + ((now - lastSentAt) * it.rate).toLong() else it.positionMs
        }
        val changed = prev == null ||
            prev.copy(positionMs = 0, durationMs = 0) != state.copy(positionMs = 0, durationMs = 0) ||
            prev.durationMs != state.durationMs ||
            abs((expected ?: 0L) - state.positionMs) > DRIFT_MS ||
            now - lastSentAt > 15_000L
        if (force || changed) {
            lastSentState = state
            lastSentAt = now
            activeIds.forEach { sendToEntry(it, state) }
        }
        if (remoteActive) return
        val q = getLocalQueue() ?: return
        val key = q.tracks.joinToString(",") { it.id } + "@${q.index}"
        if (force || key != lastQueueKey) {
            lastQueueKey = key
            activeIds.forEach { sendToEntry(it, q) }
        }
    }

    private fun publishSnapshot() {
        val pairedList = store.paired()
        val pairedMap = pairedList.associateBy { it.id }
        val ids = LinkedHashSet<String>()
        ids.addAll(pairedList.map { it.id })
        ids.addAll(live.keys)
        val snapshot = ids.map { id ->
            val p = pairedMap[id]
            val e = live[id]
            val hasLan = e?.link != null
            val hasCloud = cloudRelay.isPeerConnected(id)
            ConnectPeer(
                id = id,
                name = p?.name ?: e?.hello?.name ?: e?.found?.name ?: "Device",
                platform = p?.platform ?: e?.hello?.platform ?: "android",
                form = p?.form ?: e?.hello?.form ?: "phone",
                paired = p != null,
                connected = hasLan || hasCloud,
                viaCloud = !hasLan && hasCloud,
                state = e?.state,
                stateAt = e?.stateAt ?: 0L,
                queue = e?.queue,
                addons = e?.addons,
                host = e?.found?.host ?: p?.host,
                port = e?.found?.port ?: p?.port,
            )
        }
        _devices.value = snapshot
        _activeRemoteDevice.value?.id?.let { rid ->
            _activeRemoteDevice.value = snapshot.firstOrNull { it.id == rid && it.connected }
        }
    }

    private fun own(): ConnectLink.Own {
        val os = System.getProperty("os.name", "").lowercase()
        val platform = when {
            os.contains("win") -> "windows"
            os.contains("mac") -> "macos"
            else -> "linux"
        }
        return ConnectLink.Own(
            id = store.deviceId,
            name = _name.value,
            platform = platform,
            form = store.form,
            app = appVersion,
        )
    }

    companion object {
        private const val SCAN_MS = 12_000L
        private const val BACKGROUND_SCAN_MS = 30_000L
        private const val HIDDEN_SCAN_MS = 60_000L
        private const val NETWORK_POLL_MS = 10_000L
        private const val HIDDEN_NETWORK_POLL_MS = 30_000L
        private const val PUBLISH_TICK_MS = 250L
        private const val IDLE_PUBLISH_TICK_MS = 1_000L
        private const val DRIFT_MS = 250L

        fun parseManualAddress(
            raw: String,
            defaultPort: Int = ConnectProtocol.DEFAULT_PORT,
        ): Pair<String, Int>? {
            val trimmed = raw.trim()
                .removePrefix("ws://")
                .removePrefix("wss://")
                .removePrefix("http://")
                .removePrefix("https://")
                .substringBefore('/')
                .trim()
            if (trimmed.isEmpty()) return null
            if (trimmed.startsWith("[")) {
                val close = trimmed.indexOf(']')
                if (close <= 1) return null
                val host = trimmed.substring(1, close).trim()
                if (host.isEmpty()) return null
                val rest = trimmed.substring(close + 1)
                if (rest.isEmpty()) return host to defaultPort
                if (!rest.startsWith(":")) return null
                val port = rest.substring(1).toIntOrNull() ?: return null
                return if (port in 1..65535) host to port else null
            }
            val colon = trimmed.lastIndexOf(':')
            return if (colon > 0 && trimmed.indexOf(':') == colon) {
                val host = trimmed.substring(0, colon).trim()
                val port = trimmed.substring(colon + 1).toIntOrNull() ?: return null
                if (host.isNotEmpty() && port in 1..65535) host to port else null
            } else if (trimmed.indexOf(':') == -1) {
                trimmed to defaultPort
            } else {
                null
            }
        }

        fun defaultHostName(): String {
            val host = runCatching { InetAddress.getLocalHost().hostName }.getOrDefault("PC")
            val stripped = host.removeSuffix(".local").removeSuffix(".LOCAL")
            return if (System.getProperty("os.name", "").contains("Mac", ignoreCase = true)) {
                stripped.replace('-', ' ')
            } else {
                stripped
            }
        }
    }
}
