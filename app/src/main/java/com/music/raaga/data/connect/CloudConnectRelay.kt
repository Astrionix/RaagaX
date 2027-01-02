package com.music.raaga.data.connect

import android.util.Log
import com.music.raaga.data.Http
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.KeyPair
import java.security.interfaces.ECPublicKey
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Cloud E2EE relay transport for Raaga Connect (/ws/connect).
 *
 * Bridges any two paired Raaga devices (Android, Desktop, TV, Web) across networks
 * over `wss://<server>/ws/connect` while keeping the exact P-256 ECDH + AES-256-GCM
 * `ConnectCrypto` security guarantees intact. The server only sees encrypted packets.
 */
internal class CloudConnectRelay(
    private val scope: CoroutineScope,
    private val ownProvider: () -> OwnInfo,
    private val secretProvider: () -> String,
    private val watchProvider: () -> List<String>,
    private val keyLookup: (peerId: String) -> ByteArray?,
    private val onSavePaired: (PairedDevice) -> Unit,
    private val onPeerForgotUs: (peerId: String) -> Unit,
    private val onIncomingPairConfirm: suspend (request: PairingRequest, cancelled: CompletableDeferred<Unit>) -> Boolean,
    private val onOutgoingPairingChange: (OutgoingPairing?) -> Unit,
    private val onPeerReady: (hello: Hello) -> Unit,
    private val onPeerClosed: (peerId: String) -> Unit,
    private val onPeerMessage: (fromId: String, message: ConnectMessage) -> Unit,
) {
    data class OwnInfo(
        val id: String,
        val name: String,
        val platform: String,
        val form: String,
        val app: String,
    )

    @Serializable
    data class WirePeerMeta(
        val id: String = "",
        val name: String = "",
        val platform: String = "",
        val form: String = "",
        val app: String = "",
    )

    @Serializable
    private data class WireEnvelope(
        val t: String = "",
        val deviceId: String? = null,
        val secret: String? = null,
        val name: String? = null,
        val platform: String? = null,
        val form: String? = null,
        val app: String? = null,
        val watch: List<String>? = null,
        val peers: List<String>? = null,
        val onlinePeers: List<WirePeerMeta>? = null,
        val peer: WirePeerMeta? = null,
        val id: String? = null,
        val code: String? = null,
        val expiresInSec: Int? = null,
        val message: String? = null,
        val pairId: String? = null,
        val to: String? = null,
        val from: String? = null,
        val kind: String? = null,
        val data: String? = null,
        val at: Long? = null,
        val serverMs: Long? = null,
    )

    private class CloudLink(
        val peer: Hello,
        val channel: ConnectCrypto.Channel,
    ) {
        val sendLock = Any()
    }

    private data class PendingResume(
        val peer: WirePeerMeta,
        val isInitiator: Boolean,
        val clientNonce: ByteArray,
        val serverNonce: ByteArray? = null,
        val startedAtMs: Long = System.currentTimeMillis(),
        val channel: ConnectCrypto.Channel? = null,
        val peerHello: Hello? = null,
    )

    private data class PendingPair(
        val pairId: String,
        val peer: WirePeerMeta,
        val isClaimant: Boolean,
        val keyPair: KeyPair,
        val ownNonce: ByteArray,
        var peerNonce: ByteArray? = null,
        var peerHello: Hello? = null,
        var clientPub: ByteArray? = null,
        var shared: ByteArray? = null,
        var transcript: ByteArray? = null,
        var channel: ConnectCrypto.Channel? = null,
        val cancelled: CompletableDeferred<Unit> = CompletableDeferred(),
        var job: Job? = null,
    )

    private val wireJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    private val client = HttpClient(OkHttp) {
        engine {
            preconfigured = Http.transportClient
            config {
                connectTimeout(8, TimeUnit.SECONDS)
                readTimeout(0, TimeUnit.MILLISECONDS)
                pingInterval(20, TimeUnit.SECONDS)
            }
        }
        install(WebSockets)
    }

    private val _cloudConnected = MutableStateFlow(false)
    val cloudConnected: StateFlow<Boolean> = _cloudConnected.asStateFlow()

    private val _pairCode = MutableStateFlow<String?>(null)
    val pairCode: StateFlow<String?> = _pairCode.asStateFlow()

    private val _activeServerUrl = MutableStateFlow(ConnectProtocol.CLOUD_DEFAULT_SERVER)
    val activeServerUrl: StateFlow<String> = _activeServerUrl.asStateFlow()

    @Volatile
    private var serverUrls: List<String> = listOf(ConnectProtocol.CLOUD_DEFAULT_SERVER)
    @Volatile
    private var serverIndex = 0
    @Volatile
    private var running = false
    private var connectionJob: Job? = null
    private var outbox: Channel<String>? = null
    private var codeExpiryJob: Job? = null

    private val onlineMeta = ConcurrentHashMap<String, WirePeerMeta>()
    private val links = ConcurrentHashMap<String, CloudLink>()
    private val pendingResumes = ConcurrentHashMap<String, PendingResume>()
    private val pendingPairs = ConcurrentHashMap<String, PendingPair>()

    @Volatile
    private var activeOutgoingPairId: String? = null
    @Volatile
    private var pendingCodeRequest = false

    fun setServerUrl(url: String) {
        val resolved = resolveCloudServerUrls(url)
        setServerUrls(resolved)
    }

    fun setServerUrls(urls: List<String>) {
        val normalized = urls.mapNotNull { it.trim().trimEnd('/').takeIf { s -> s.isNotEmpty() } }.distinct()
        val effective = normalized.ifEmpty { listOf(ConnectProtocol.CLOUD_DEFAULT_SERVER) }
        if (effective == serverUrls) return
        serverUrls = effective
        serverIndex = 0
        _activeServerUrl.value = effective.first()
        if (running) {
            reconnectNow()
        }
    }

    fun reconnectNow() {
        if (!running) return
        serverIndex = 0
        connectionJob?.cancel()
        cleanupConnectionState()
        connectionJob = scope.launch { runLoop() }
    }

    fun start() {
        if (running) return
        running = true
        connectionJob?.cancel()
        connectionJob = scope.launch { runLoop() }
    }

    fun stop() {
        running = false
        connectionJob?.cancel()
        connectionJob = null
        codeExpiryJob?.cancel()
        codeExpiryJob = null
        _pairCode.value = null
        activeOutgoingPairId = null
        pendingCodeRequest = false
        onOutgoingPairingChange(null)
        cleanupConnectionState()
    }

    fun isPeerConnected(peerId: String): Boolean = links.containsKey(peerId)

    fun hasAnyLink(): Boolean = links.isNotEmpty()

    fun connectedPeerIds(): Set<String> = links.keys.toSet()

    fun send(peerId: String, message: ConnectMessage): Boolean {
        val link = links[peerId] ?: return false
        val jsonText = ConnectProtocol.json.encodeToString(ConnectMessage.serializer(), message)
        val plain = jsonText.toByteArray(Charsets.UTF_8)
        synchronized(link.sendLock) {
            val sealed = link.channel.seal(plain)
            val b64 = Base64.getEncoder().encodeToString(sealed)
            return sendEnvelope(
                WireEnvelope(
                    t = "relay",
                    to = peerId,
                    kind = "bin",
                    data = b64,
                ),
            )
        }
    }

    fun updateWatch() {
        if (!_cloudConnected.value) return
        sendEnvelope(WireEnvelope(t = "watch", peers = watchProvider()))
    }

    fun updateMeta(name: String, app: String) {
        if (!_cloudConnected.value) return
        sendEnvelope(WireEnvelope(t = "meta", name = name, app = app))
    }

    fun disconnectPeer(peerId: String) {
        links.remove(peerId)?.let { onPeerClosed(peerId) }
        pendingResumes.remove(peerId)
        updateWatch()
    }

    fun unpairPeer(peerId: String) {
        send(peerId, ConnectError("unpaired"))
        disconnectPeer(peerId)
    }

    fun requestPairCode() {
        if (!_cloudConnected.value) {
            pendingCodeRequest = true
            onOutgoingPairingChange(
                OutgoingPairing("", "Cloud server", null, OutgoingPairingStatus.CONNECTING),
            )
            start()
            return
        }
        pendingCodeRequest = false
        onOutgoingPairingChange(
            OutgoingPairing("", "Cloud server", null, OutgoingPairingStatus.CONNECTING),
        )
        if (!sendEnvelope(WireEnvelope(t = "genCode"))) {
            onOutgoingPairingChange(
                OutgoingPairing("", "Cloud server", null, OutgoingPairingStatus.FAILED, "Cloud server offline"),
            )
        }
    }

    fun dismissPairCode() {
        codeExpiryJob?.cancel()
        codeExpiryJob = null
        _pairCode.value = null
    }

    fun claimPairCode(rawCode: String) {
        val digits = parseCloudPairCodeInput(rawCode)
        if (digits == null) {
            onOutgoingPairingChange(
                OutgoingPairing("", "Cloud Device", null, OutgoingPairingStatus.FAILED, "Enter a 6-digit code"),
            )
            return
        }
        if (!_cloudConnected.value) {
            onOutgoingPairingChange(
                OutgoingPairing("", "Cloud Device", null, OutgoingPairingStatus.FAILED, "Cloud server offline"),
            )
            return
        }
        cancelOutgoingPairing()
        onOutgoingPairingChange(
            OutgoingPairing("", "Connecting...", null, OutgoingPairingStatus.CONNECTING),
        )
        sendEnvelope(WireEnvelope(t = "claimCode", code = digits))
    }

    fun cancelOutgoingPairing() {
        pendingCodeRequest = false
        val pid = activeOutgoingPairId ?: run {
            onOutgoingPairingChange(null)
            return
        }
        activeOutgoingPairId = null
        pendingPairs.remove(pid)?.let { pp ->
            pp.cancelled.complete(Unit)
            pp.job?.cancel()
        }
        onOutgoingPairingChange(null)
    }

    private suspend fun runLoop() {
        var backoffMs = 1_500L
        while (running && scope.isActive) {
            var session: DefaultClientWebSocketSession? = null
            var pingJob: Job? = null
            var writerJob: Job? = null
            var registered = false
            val candidates = serverUrls
            val currentBase = candidates[serverIndex.coerceIn(candidates.indices)]
            _activeServerUrl.value = currentBase
            try {
                val wsUrl = toWsUrl(currentBase)
                session = client.webSocketSession(wsUrl)
                val queue = Channel<String>(Channel.UNLIMITED)
                outbox = queue

                writerJob = scope.launch {
                    for (txt in queue) {
                        runCatching { session.send(Frame.Text(txt)) }.onFailure { return@launch }
                    }
                }

                val own = ownProvider()
                val secret = secretProvider()
                sendEnvelope(
                    WireEnvelope(
                        t = "register",
                        deviceId = own.id,
                        secret = secret,
                        name = own.name,
                        platform = own.platform,
                        form = own.form,
                        app = own.app,
                        watch = watchProvider(),
                    ),
                )

                pingJob = scope.launch {
                    delay(25_000L)
                    while (isActive && running) {
                        sendEnvelope(WireEnvelope(t = "ping", at = System.currentTimeMillis()))
                        // Retry any mutual online peer where deterministic Hello hasn't attached yet.
                        if (registered) {
                            retryUnlinkedPeers()
                        }
                        delay(25_000L)
                    }
                }

                for (frame in session.incoming) {
                    if (frame !is Frame.Text) continue
                    val env = runCatching { wireJson.decodeFromString(WireEnvelope.serializer(), frame.readText()) }.getOrNull()
                        ?: continue
                    if (env.t == "registered") {
                        registered = true
                        backoffMs = 1_500L
                    }
                    handleEnvelope(env)
                }
            } catch (e: Throwable) {
                Log.d(TAG, "Cloud Connect loop disconnected ($currentBase): ${e.message}")
                if (pendingCodeRequest && candidates.size <= 1) {
                    pendingCodeRequest = false
                    onOutgoingPairingChange(
                        OutgoingPairing(
                            deviceId = "",
                            name = "Cloud server",
                            code = null,
                            status = OutgoingPairingStatus.FAILED,
                            message = "Cloud server offline or updating",
                        ),
                    )
                }
            } finally {
                pingJob?.cancel()
                writerJob?.cancel()
                runCatching { session?.close(CloseReason(CloseReason.Codes.NORMAL, "closing")) }
                cleanupConnectionState()
            }

            if (running) {
                if (!registered && candidates.size > 1) {
                    val nextIdx = (serverIndex + 1) % candidates.size
                    serverIndex = nextIdx
                    if (nextIdx != 0) {
                        delay(350L)
                        continue
                    }
                }
                if (pendingCodeRequest) {
                    pendingCodeRequest = false
                    onOutgoingPairingChange(
                        OutgoingPairing(
                            deviceId = "",
                            name = "Cloud server",
                            code = null,
                            status = OutgoingPairingStatus.FAILED,
                            message = "Cloud server offline or updating",
                        ),
                    )
                }
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
            }
        }
    }

    private fun cleanupConnectionState() {
        _cloudConnected.value = false
        outbox?.close()
        outbox = null
        onlineMeta.clear()
        pendingResumes.clear()
        pendingPairs.values.forEach {
            it.cancelled.complete(Unit)
            it.job?.cancel()
        }
        pendingPairs.clear()
        val dropped = links.keys.toList()
        links.clear()
        dropped.forEach { onPeerClosed(it) }
    }

    private fun sendEnvelope(env: WireEnvelope): Boolean {
        val text = wireJson.encodeToString(WireEnvelope.serializer(), env)
        return outbox?.trySend(text)?.isSuccess == true
    }

    private fun handleEnvelope(env: WireEnvelope) {
        when (env.t) {
            "registered" -> {
                _cloudConnected.value = true
                syncOnlinePeers(env.onlinePeers.orEmpty())
                if (pendingCodeRequest) {
                    pendingCodeRequest = false
                    sendEnvelope(WireEnvelope(t = "genCode"))
                }
            }
            "peers" -> syncOnlinePeers(env.onlinePeers.orEmpty())
            "peerOnline" -> env.peer?.let { onMetaOnline(it) }
            "peerOffline" -> env.id?.let { id ->
                onlineMeta.remove(id)
                pendingResumes.remove(id)
                links.remove(id)?.let { onPeerClosed(id) }
            }
            "pairCode" -> {
                pendingCodeRequest = false
                if (activeOutgoingPairId == null) onOutgoingPairingChange(null)
                val c = env.code ?: return
                _pairCode.value = c
                codeExpiryJob?.cancel()
                val ttlMs = ((env.expiresInSec ?: 180).toLong() * 1000L).coerceAtLeast(5_000L)
                codeExpiryJob = scope.launch {
                    delay(ttlMs)
                    if (_pairCode.value == c) _pairCode.value = null
                }
            }
            "pairCodeError" -> {
                pendingCodeRequest = false
                onOutgoingPairingChange(
                    OutgoingPairing(
                        deviceId = "",
                        name = "Cloud Pairing",
                        code = null,
                        status = OutgoingPairingStatus.FAILED,
                        message = env.message ?: env.code ?: "Pairing failed",
                    ),
                )
            }
            "pairPeer" -> {
                val pid = env.pairId ?: return
                val peer = env.peer ?: return
                dismissPairCode()
                val pp = PendingPair(
                    pairId = pid,
                    peer = peer,
                    isClaimant = false,
                    keyPair = ConnectCrypto.generateKeyPair(),
                    ownNonce = ConnectCrypto.nonce(),
                )
                pendingPairs[pid] = pp
            }
            "pairMatched" -> {
                val pid = env.pairId ?: return
                val peer = env.peer ?: return
                activeOutgoingPairId = pid
                val own = ownProvider()
                val clientNonce = ConnectCrypto.nonce()
                val pp = PendingPair(
                    pairId = pid,
                    peer = peer,
                    isClaimant = true,
                    keyPair = ConnectCrypto.generateKeyPair(),
                    ownNonce = clientNonce,
                )
                pendingPairs[pid] = pp
                onOutgoingPairingChange(
                    OutgoingPairing(peer.id, peer.name, null, OutgoingPairingStatus.CONNECTING),
                )
                val hello = Hello(
                    id = own.id,
                    name = own.name,
                    platform = own.platform,
                    form = own.form,
                    app = own.app,
                    nonce = Base64.getEncoder().encodeToString(clientNonce),
                )
                sendRelayText(peer.id, pid, hello)
            }
            "relay" -> handleRelay(env)
            "relayError" -> {
                val pid = env.pairId
                if (!pid.isNullOrEmpty()) {
                    pendingPairs.remove(pid)?.let { pp ->
                        pp.cancelled.complete(Unit)
                        pp.job?.cancel()
                        if (activeOutgoingPairId == pid) {
                            activeOutgoingPairId = null
                            onOutgoingPairingChange(
                                OutgoingPairing(
                                    pp.peer.id,
                                    pp.peer.name,
                                    null,
                                    OutgoingPairingStatus.FAILED,
                                    "Peer unreachable",
                                ),
                            )
                        }
                    }
                }
            }
            "error" -> Log.w(TAG, "Cloud relay error (${env.code}): ${env.message}")
        }
    }

    private fun syncOnlinePeers(list: List<WirePeerMeta>) {
        val onlineIds = list.map { it.id }.toSet()
        onlineMeta.keys.toList().forEach { id ->
            if (id !in onlineIds) {
                onlineMeta.remove(id)
                pendingResumes.remove(id)
                links.remove(id)?.let { onPeerClosed(id) }
            }
        }
        list.forEach { onMetaOnline(it) }
    }

    private fun onMetaOnline(meta: WirePeerMeta) {
        if (meta.id.isBlank()) return
        onlineMeta[meta.id] = meta
        val existing = links[meta.id]
        if (existing != null) return
        if (pendingPairs.values.any { it.peer.id == meta.id }) return
        if (ownProvider().id < meta.id) {
            initiateResume(meta)
        }
    }

    private fun retryUnlinkedPeers() {
        val ownId = ownProvider().id
        val now = System.currentTimeMillis()
        for ((peerId, meta) in onlineMeta) {
            if (ownId >= peerId) continue
            if (links.containsKey(peerId)) continue
            if (pendingPairs.values.any { it.peer.id == peerId }) continue
            val pending = pendingResumes[peerId]
            if (pending == null || now - pending.startedAtMs > 5_000L) {
                initiateResume(meta)
            }
        }
    }

    private fun initiateResume(meta: WirePeerMeta) {
        val own = ownProvider()
        val key = keyLookup(meta.id) ?: return
        val clientNonce = ConnectCrypto.nonce()
        pendingResumes[meta.id] = PendingResume(
            peer = meta,
            isInitiator = true,
            clientNonce = clientNonce,
        )
        val hello = Hello(
            id = own.id,
            name = own.name,
            platform = own.platform,
            form = own.form,
            app = own.app,
            nonce = Base64.getEncoder().encodeToString(clientNonce),
        )
        sendRelayText(meta.id, null, hello)
    }

    private fun handleRelay(env: WireEnvelope) {
        val fromId = env.from ?: return
        val kind = env.kind ?: return
        val data = env.data ?: return
        val pid = env.pairId

        if (!pid.isNullOrEmpty()) {
            val pp = pendingPairs[pid] ?: return
            if (pp.peer.id != fromId) return
            if (kind == "text") {
                val msg = decodeConnectMessage(data) ?: return
                handlePairingText(pp, msg)
            } else if (kind == "bin") {
                val bytes = runCatching { Base64.getDecoder().decode(data) }.getOrNull() ?: return
                val ch = pp.channel ?: return
                val plain = ch.open(bytes) ?: return
                val msg = decodeConnectMessage(plain.decodeToString()) ?: return
                handlePairingEncrypted(pp, msg)
            }
            return
        }

        if (kind == "text") {
            val msg = decodeConnectMessage(data) ?: return
            handleResumeText(fromId, msg)
        } else if (kind == "bin") {
            val bytes = runCatching { Base64.getDecoder().decode(data) }.getOrNull() ?: return
            val activeLink = links[fromId]
            if (activeLink != null) {
                val plain = activeLink.channel.open(bytes) ?: return
                val msg = decodeConnectMessage(plain.decodeToString()) ?: return
                onPeerMessage(fromId, msg)
                return
            }
            val pending = pendingResumes[fromId]
            val ch = pending?.channel ?: return
            val plain = ch.open(bytes) ?: return
            val msg = decodeConnectMessage(plain.decodeToString()) ?: return
            if (msg is Ready) {
                pendingResumes.remove(fromId)
                if (!pending.isInitiator) {
                    val own = ownProvider()
                    val readyJson = ConnectProtocol.json.encodeToString(ConnectMessage.serializer(), Ready(own.name))
                    val sealed = ch.seal(readyJson.toByteArray(Charsets.UTF_8))
                    sendEnvelope(
                        WireEnvelope(
                            t = "relay",
                            to = fromId,
                            kind = "bin",
                            data = Base64.getEncoder().encodeToString(sealed),
                        ),
                    )
                }
                val peerHello = pending.peerHello ?: Hello(
                    id = fromId,
                    name = msg.name ?: pending.peer.name,
                    platform = pending.peer.platform,
                    form = pending.peer.form,
                    app = pending.peer.app,
                    nonce = "",
                )
                val link = CloudLink(peerHello, ch)
                links[fromId] = link
                onPeerReady(peerHello)
            }
        }
    }

    private fun handleResumeText(fromId: String, msg: ConnectMessage) {
        when (msg) {
            is Hello -> {
                if (msg.v != ConnectProtocol.VERSION) return
                val incomingNonce = runCatching { Base64.getDecoder().decode(msg.nonce) }.getOrNull() ?: return
                val pending = pendingResumes[fromId]
                val key = keyLookup(fromId)

                if (pending != null && pending.isInitiator && msg.known != null) {
                    if (!msg.known || key == null) {
                        pendingResumes.remove(fromId)
                        onPeerForgotUs(fromId)
                        return
                    }
                    val (c2s, s2c) = ConnectCrypto.sessionKeys(key, pending.clientNonce, incomingNonce)
                    val ch = ConnectCrypto.Channel(sendKey = c2s, receiveKey = s2c)
                    pendingResumes[fromId] = pending.copy(
                        serverNonce = incomingNonce,
                        channel = ch,
                        peerHello = msg,
                    )
                    val own = ownProvider()
                    val readyJson = ConnectProtocol.json.encodeToString(ConnectMessage.serializer(), Ready(own.name))
                    val sealed = ch.seal(readyJson.toByteArray(Charsets.UTF_8))
                    sendEnvelope(
                        WireEnvelope(
                            t = "relay",
                            to = fromId,
                            kind = "bin",
                            data = Base64.getEncoder().encodeToString(sealed),
                        ),
                    )
                } else {
                    // Responder (or peer initiating asynchronously)
                    if (key == null) {
                        val own = ownProvider()
                        sendRelayText(
                            fromId,
                            null,
                            Hello(
                                id = own.id,
                                name = own.name,
                                platform = own.platform,
                                form = own.form,
                                app = own.app,
                                nonce = Base64.getEncoder().encodeToString(ConnectCrypto.nonce()),
                                known = false,
                            ),
                        )
                        return
                    }
                    val serverNonce = ConnectCrypto.nonce()
                    val (c2s, s2c) = ConnectCrypto.sessionKeys(key, incomingNonce, serverNonce)
                    val ch = ConnectCrypto.Channel(sendKey = s2c, receiveKey = c2s)
                    val meta = onlineMeta[fromId] ?: WirePeerMeta(msg.id, msg.name, msg.platform, msg.form, msg.app)
                    links.remove(fromId)
                    pendingResumes[fromId] = PendingResume(
                        peer = meta,
                        isInitiator = false,
                        clientNonce = incomingNonce,
                        serverNonce = serverNonce,
                        channel = ch,
                        peerHello = msg,
                    )
                    val own = ownProvider()
                    sendRelayText(
                        fromId,
                        null,
                        Hello(
                            id = own.id,
                            name = own.name,
                            platform = own.platform,
                            form = own.form,
                            app = own.app,
                            nonce = Base64.getEncoder().encodeToString(serverNonce),
                            known = true,
                        ),
                    )
                }
            }
            is ConnectError -> {
                if (msg.code == "unpaired") {
                    pendingResumes.remove(fromId)
                    links.remove(fromId)?.let { onPeerClosed(fromId) }
                    onPeerForgotUs(fromId)
                }
            }
            else -> Unit
        }
    }

    private fun handlePairingText(pp: PendingPair, msg: ConnectMessage) {
        val own = ownProvider()
        when (msg) {
            is Hello -> {
                if (msg.v != ConnectProtocol.VERSION) {
                    sendRelayText(pp.peer.id, pp.pairId, ConnectError("version", "Protocol mismatch"))
                    pendingPairs.remove(pp.pairId)
                    return
                }
                val peerNonce = runCatching { Base64.getDecoder().decode(msg.nonce) }.getOrNull() ?: return
                pp.peerNonce = peerNonce
                pp.peerHello = msg
                if (pp.isClaimant) {
                    val pub = ConnectCrypto.encodePublic(pp.keyPair.public as ECPublicKey)
                    sendRelayText(pp.peer.id, pp.pairId, PairOffer(Base64.getEncoder().encodeToString(pub)))
                } else {
                    sendRelayText(
                        pp.peer.id,
                        pp.pairId,
                        Hello(
                            id = own.id,
                            name = own.name,
                            platform = own.platform,
                            form = own.form,
                            app = own.app,
                            nonce = Base64.getEncoder().encodeToString(pp.ownNonce),
                            known = false,
                        ),
                    )
                }
            }
            is PairOffer -> {
                val peerPubBytes = runCatching { Base64.getDecoder().decode(msg.pub) }.getOrNull() ?: return
                val peerPub = runCatching {
                    ConnectCrypto.decodePublic(peerPubBytes, pp.keyPair.public as ECPublicKey)
                }.getOrNull() ?: return
                val clientNonce = if (pp.isClaimant) pp.ownNonce else (pp.peerNonce ?: return)
                val serverNonce = if (pp.isClaimant) (pp.peerNonce ?: return) else pp.ownNonce
                val clientId = if (pp.isClaimant) own.id else pp.peer.id
                val serverId = if (pp.isClaimant) pp.peer.id else own.id
                val ownPub = ConnectCrypto.encodePublic(pp.keyPair.public as ECPublicKey)
                val clientPub = if (pp.isClaimant) ownPub else peerPubBytes
                val serverPub = if (pp.isClaimant) peerPubBytes else ownPub

                val shared = ConnectCrypto.agree(pp.keyPair, peerPub)
                val transcript = ConnectCrypto.transcript(clientId, serverId, clientNonce, serverNonce, clientPub, serverPub)
                val sasCode = ConnectCrypto.pairingCode(shared, transcript)
                val key = ConnectCrypto.pairingKey(shared, transcript)
                val (c2s, s2c) = ConnectCrypto.sessionKeys(key, clientNonce, serverNonce)

                pp.shared = shared
                pp.transcript = transcript

                if (pp.isClaimant) {
                    pp.channel = ConnectCrypto.Channel(sendKey = c2s, receiveKey = s2c)
                    onOutgoingPairingChange(
                        OutgoingPairing(pp.peer.id, pp.peer.name, sasCode, OutgoingPairingStatus.WAITING),
                    )
                } else {
                    pp.channel = ConnectCrypto.Channel(sendKey = s2c, receiveKey = c2s)
                    sendRelayText(pp.peer.id, pp.pairId, PairOffer(Base64.getEncoder().encodeToString(ownPub)))
                    pp.job = scope.launch {
                        val req = PairingRequest(
                            name = pp.peerHello?.name ?: pp.peer.name,
                            platform = pp.peerHello?.platform ?: pp.peer.platform,
                            form = pp.peerHello?.form ?: pp.peer.form,
                            code = sasCode,
                        )
                        val accepted = withTimeoutOrNull(90_000L) {
                            onIncomingPairConfirm(req, pp.cancelled)
                        } == true
                        if (!accepted || pp.cancelled.isCompleted) {
                            sendRelayText(pp.peer.id, pp.pairId, ConnectError("declined"))
                            pendingPairs.remove(pp.pairId)
                            return@launch
                        }
                        val peerHello = pp.peerHello ?: Hello(
                            id = pp.peer.id,
                            name = pp.peer.name,
                            platform = pp.peer.platform,
                            form = pp.peer.form,
                            app = pp.peer.app,
                            nonce = "",
                        )
                        onSavePaired(
                            PairedDevice(
                                id = peerHello.id,
                                name = peerHello.name,
                                platform = peerHello.platform,
                                form = peerHello.form,
                                key = Base64.getEncoder().encodeToString(key),
                                pairedAt = System.currentTimeMillis(),
                            ),
                        )
                        val link = CloudLink(peerHello, pp.channel!!)
                        links[peerHello.id] = link
                        pendingPairs.remove(pp.pairId)
                        updateWatch()
                        val readyJson = ConnectProtocol.json.encodeToString(ConnectMessage.serializer(), Ready(own.name))
                        val sealed = link.channel.seal(readyJson.toByteArray(Charsets.UTF_8))
                        sendEnvelope(
                            WireEnvelope(
                                t = "relay",
                                to = pp.peer.id,
                                pairId = pp.pairId,
                                kind = "bin",
                                data = Base64.getEncoder().encodeToString(sealed),
                            ),
                        )
                        onPeerReady(peerHello)
                    }
                }
            }
            is ConnectError -> {
                pendingPairs.remove(pp.pairId)?.let { removed ->
                    removed.cancelled.complete(Unit)
                    removed.job?.cancel()
                }
                if (pp.isClaimant && activeOutgoingPairId == pp.pairId) {
                    activeOutgoingPairId = null
                    val st = if (msg.code == "declined") OutgoingPairingStatus.DECLINED else OutgoingPairingStatus.FAILED
                    onOutgoingPairingChange(
                        OutgoingPairing(pp.peer.id, pp.peer.name, null, st, msg.message),
                    )
                }
            }
            else -> Unit
        }
    }

    private fun handlePairingEncrypted(pp: PendingPair, msg: ConnectMessage) {
        if (msg !is Ready || !pp.isClaimant) return
        val shared = pp.shared ?: return
        val transcript = pp.transcript ?: return
        val ch = pp.channel ?: return
        val own = ownProvider()
        val key = ConnectCrypto.pairingKey(shared, transcript)
        val peerHello = pp.peerHello ?: Hello(
            id = pp.peer.id,
            name = msg.name ?: pp.peer.name,
            platform = pp.peer.platform,
            form = pp.peer.form,
            app = pp.peer.app,
            nonce = "",
        )
        onSavePaired(
            PairedDevice(
                id = peerHello.id,
                name = msg.name?.takeIf { it.isNotBlank() } ?: peerHello.name,
                platform = peerHello.platform,
                form = peerHello.form,
                key = Base64.getEncoder().encodeToString(key),
                pairedAt = System.currentTimeMillis(),
            ),
        )
        val link = CloudLink(peerHello, ch)
        links[peerHello.id] = link
        pendingPairs.remove(pp.pairId)
        if (activeOutgoingPairId == pp.pairId) activeOutgoingPairId = null
        onOutgoingPairingChange(
            OutgoingPairing(peerHello.id, peerHello.name, null, OutgoingPairingStatus.PAIRED),
        )
        updateWatch()
        val readyJson = ConnectProtocol.json.encodeToString(ConnectMessage.serializer(), Ready(own.name))
        val sealed = ch.seal(readyJson.toByteArray(Charsets.UTF_8))
        sendEnvelope(
            WireEnvelope(
                t = "relay",
                to = pp.peer.id,
                pairId = pp.pairId,
                kind = "bin",
                data = Base64.getEncoder().encodeToString(sealed),
            ),
        )
        onPeerReady(peerHello)
    }

    private fun sendRelayText(to: String, pairId: String?, msg: ConnectMessage): Boolean {
        val text = ConnectProtocol.json.encodeToString(ConnectMessage.serializer(), msg)
        return sendEnvelope(
            WireEnvelope(
                t = "relay",
                to = to,
                pairId = pairId,
                kind = "text",
                data = text,
            ),
        )
    }

    private fun decodeConnectMessage(text: String): ConnectMessage? =
        runCatching { ConnectProtocol.json.decodeFromString(ConnectMessage.serializer(), text) }.getOrNull()

    private fun toWsUrl(base: String): String {
        val clean = base.trim().trimEnd('/')
        val schemeFixed = when {
            clean.startsWith("https://", ignoreCase = true) -> "wss://" + clean.substring(8)
            clean.startsWith("http://", ignoreCase = true) -> "ws://" + clean.substring(7)
            clean.startsWith("wss://", ignoreCase = true) || clean.startsWith("ws://", ignoreCase = true) -> clean
            else -> "wss://$clean"
        }
        return if (schemeFixed.endsWith(ConnectProtocol.CLOUD_WS_PATH)) {
            schemeFixed
        } else {
            schemeFixed + ConnectProtocol.CLOUD_WS_PATH
        }
    }

    companion object {
        private const val TAG = "CloudConnectRelay"
    }
}
