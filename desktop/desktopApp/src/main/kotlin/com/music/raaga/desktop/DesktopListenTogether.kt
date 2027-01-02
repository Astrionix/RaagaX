package com.music.raaga.desktop

import com.music.raaga.data.listentogether.ApiError
import com.music.raaga.data.listentogether.JoinRequest
import com.music.raaga.data.listentogether.JamInvite
import com.music.raaga.data.listentogether.PartyActivity
import com.music.raaga.data.listentogether.PartyMember
import com.music.raaga.data.listentogether.PartyMembership
import com.music.raaga.data.listentogether.PartyPlayback
import com.music.raaga.data.listentogether.PartyPreview
import com.music.raaga.data.listentogether.PartyQueue
import com.music.raaga.data.listentogether.PartySnapshot
import com.music.raaga.data.listentogether.PartyTrack
import com.music.raaga.data.listentogether.ServerClock
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.header
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.security.MessageDigest
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.PortUnreachableException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.util.UUID

/**
 * Listening together: this device's half of a party, ported from Android's `ListenTogether`.
 *
 * The protocol is the server's, documented in `backend/README.md`, and the wire types are the same
 * ones Android uses — both compile `:shared`'s `PartyModels`. What differs here is only the
 * plumbing: CIO rather than OkHttp, [DesktopPersistence] rather than `SharedPreferences`, and a
 * monotonic clock from `System.nanoTime`.
 */
internal object DesktopListenTogether {

    enum class Connection { OFFLINE, CONNECTING, LIVE }
    enum class Health { CHECKING, ONLINE, OFFLINE }

    data class ServerStatus(
        val health: Health = Health.CHECKING,
        val latencyMs: Long = 0,
        val isFallback: Boolean = false,
    )

    data class State(
        val code: String? = null,
        val you: PartyMember? = null,
        val members: List<PartyMember> = emptyList(),
        val maxMembers: Int = 5,
        val hostOnlyControl: Boolean = false,
        val playback: PartyPlayback = PartyPlayback(),
        /** Held apart from [playback]: the state frame carries only a sequence number for it. */
        val queue: PartyQueue = PartyQueue(),
        val connection: Connection = Connection.OFFLINE,
        /** False until the first round trip; the playhead is a guess until then. */
        val clockSynced: Boolean = false,
        val roundTripMs: Long = 0,
        val error: String? = null,
        val isLocalNetwork: Boolean = false,
    ) {
        val inParty: Boolean get() = code != null
        val isFull: Boolean get() = members.size >= maxMembers
        val controlsLocked: Boolean get() = inParty && hostOnlyControl && you?.isHost != true
    }

    /** A refusal from the server, carrying the machine-readable half. */
    class PartyException(
        val code: String,
        message: String,
        val statusCode: Int? = null,
    ) : Exception(message)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    internal val MANAGED_DEFAULT_SERVERS: List<String> = listOf(
        "https://raagax.onrender.com",
        "https://raaga.astrionix.online",
    )

    private val DEPRECATED_CUSTOM_SERVERS: Set<String> = setOf(
        "https://raagax-qdfh.onrender.com",
        "https://raagax-y8jx.onrender.com",
        "https://raaga-jam.padalalmrreddy.workers.dev",
        "https://raagax.onrender.com",
    )

    internal fun buildDefaultServerPool(
        configuredPrimary: String,
        configuredBackups: String,
    ): List<String> = buildList {
        normalizeServerUrl(configuredPrimary).getOrNull()?.takeIf { it.isNotBlank() }?.let(::add)
        for (candidate in configuredBackups.split(",")) {
            val normalized = normalizeServerUrl(candidate).getOrNull().orEmpty()
            if (normalized.isNotBlank() && !contains(normalized)) {
                add(normalized)
            }
        }
    }.ifEmpty { MANAGED_DEFAULT_SERVERS }

    /** Built-in party server pool (primary + automatic backups). */
    internal val defaultServers: List<String> by lazy {
        buildDefaultServerPool(
            configuredPrimary = System.getProperty("raaga.listentogether.server").orEmpty(),
            configuredBackups = System.getProperty("raaga.listentogether.backups").orEmpty(),
        )
    }

    /** Primary party server for this build, injected at build time or first in [defaultServers]. */
    internal val DEFAULT_SERVER: String by lazy { defaultServers.first() }

    private val http = HttpClient(CIO) {
        install(ContentNegotiation) { json(json) }
        install(WebSockets)
        install(HttpTimeout) {
            requestTimeoutMillis = 32_000
            connectTimeoutMillis = 15_000
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = ServerClock()
    private val persistence by lazy { DesktopPersistence() }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val _activity = MutableStateFlow<List<PartyActivity>>(emptyList())
    val activity: StateFlow<List<PartyActivity>> = _activity.asStateFlow()

    private val _customServer = MutableStateFlow(DesktopPersistence().string(KEY_SERVER))
    val customServerUrl: StateFlow<String> = _customServer.asStateFlow()

    private val _serverStatus = MutableStateFlow(ServerStatus())
    val serverStatus: StateFlow<ServerStatus> = _serverStatus.asStateFlow()

    /** Whether there is an address to talk to at all. */
    val hasServer: Boolean get() = true

    private var socketJob: Job? = null
    private var healthJob: Job? = null
    private var session: DefaultClientWebSocketSession? = null
    private var token: String? = null
    @Volatile private var effectiveIdleServerBase: String = DEFAULT_SERVER
    @Volatile private var activePartyServerBase: String? = null

    private var localHostServer: LocalJamHostServer? = null
    fun localHostPort(): Int = localHostServer?.takeIf { it.isRunning }?.port ?: -1
    fun localHostCode(): String? = localHostServer?.takeIf { it.isRunning }?.code
    fun isHostingLocal(): Boolean = localHostServer?.takeIf { it.isRunning } != null
    fun isLocalNetworkParty(): Boolean = _state.value.isLocalNetwork
    fun isServerLocal(serverUrl: String?): Boolean {
        val s = serverUrl.orEmpty()
        return s.contains("127.0.0.1") || s.contains("localhost") ||
                s.contains("192.168.") || s.contains("10.") || s.contains("172.")
    }

    init {
        // Clear any stale custom server pointing at a suspended or deprecated managed Render URL
        // so desktop clients automatically move onto the healthy multi-server pool.
        val savedCustom = normalizeServerUrl(_customServer.value).getOrNull().orEmpty()
        if (savedCustom in DEPRECATED_CUSTOM_SERVERS) {
            persistence.saveString(KEY_SERVER, "")
            _customServer.value = ""
        }

        // A process cannot resume the old socket safely, and leaving its token around occupies a
        // party slot until the server's grace period expires. Android hands that stale slot back
        // during init; desktop does the same before offering a new room.
        val staleCode = persistence.string(KEY_CODE)
        val staleToken = persistence.string(KEY_TOKEN)
        val staleServer = persistence.string(KEY_ACTIVE_SERVER).ifBlank { defaultHttpBase() }
        persistence.saveString(KEY_CODE, "")
        persistence.saveString(KEY_TOKEN, "")
        persistence.saveString(KEY_ACTIVE_SERVER, "")
        if (staleCode.isNotBlank() && staleToken.isNotBlank()) {
            scope.launch {
                runCatching {
                    http.post("$staleServer/api/parties/$staleCode/leave") {
                        header("Authorization", "Bearer $staleToken")
                    }
                }
            }
        }
    }

    fun setCustomServerUrl(value: String): Result<Unit> = runCatching {
        check(!_state.value.inParty) { "Leave the current party before changing servers." }
        val normalized = normalizeServerUrl(value).getOrThrow()
        persistence.saveString(KEY_SERVER, normalized)
        _customServer.value = normalized
        refreshServerHealth()
    }

    /** Canonicalises a user-entered server without ever exposing the build's default address. */
    fun normalizeServerUrl(value: String): Result<String> = runCatching {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return@runCatching ""
        if (trimmed.any(Char::isWhitespace)) throw PartyException("bad_server", "Remove spaces from the server address.")
        val candidate = if ("://" in trimmed) trimmed else "https://$trimmed"
        val uri = runCatching { URI(candidate) }.getOrElse {
            throw PartyException("bad_server", "Enter a valid party server address.")
        }
        val rawHost = uri.host
        if (uri.scheme?.lowercase() !in setOf("http", "https") || rawHost.isNullOrBlank()) {
            throw PartyException("bad_server", "Use an http or https party server address.")
        }
        if (candidate.contains('?') || candidate.contains('#') || uri.userInfo != null) {
            throw PartyException("bad_server", "The server address can't include credentials, a query, or a fragment.")
        }
        if (uri.port != -1 && uri.port !in 1..65535) {
            throw PartyException("bad_server", "The server address has an invalid port.")
        }
        val path = uri.rawPath.orEmpty().trimEnd('/')
        if (path.split('/').any { it == "." || it == ".." }) {
            throw PartyException("bad_server", "The server address has an invalid path.")
        }
        val host = rawHost.lowercase()
        if (host != "localhost" && ':' !in host && '.' !in host) {
            throw PartyException("bad_server", "Enter a complete party server hostname.")
        }
        if (':' !in host && host != "localhost") {
            val validLabel = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?$")
            if (host.split('.').any { it.isEmpty() || it.length > 63 || !validLabel.matches(it) }) {
                throw PartyException("bad_server", "Enter a valid party server hostname.")
            }
        }
        URI(uri.scheme.lowercase(), null, host, uri.port, path.ifBlank { null }, null, null)
            .toASCIIString()
            .trimEnd('/')
    }

    @Volatile
    private var healthCheckedOnce = false

    fun ensureServerHealthChecked() {
        if (!healthCheckedOnce) {
            healthCheckedOnce = true
            refreshServerHealth()
        }
    }

    fun refreshServerHealth() {
        healthCheckedOnce = true
        healthJob?.cancel()
        _serverStatus.value = ServerStatus(Health.CHECKING)
        healthJob = scope.launch { resolveIdleServer(forceProbe = true) }
    }

    fun nickname(): String = persistence.string(KEY_NICKNAME)

    fun setNickname(value: String) = persistence.saveString(KEY_NICKNAME, value.trim().take(80))

    fun myAvatarUrl(): String? = identity().avatar

    /** Public invite for the server that actually owns the current membership. */
    fun inviteUrl(code: String): String {
        val server = activePartyServerBase
        return if (server != null && isServerLocal(server)) {
            "raaga://party/${code.uppercase()}"
        } else if (server.isNullOrBlank() || server == DEFAULT_SERVER) {
            JamInvite.url(code)
        } else {
            "$server/invite/${code.uppercase()}"
        }
    }

    /** Whether this device can join at all — available to all signed-in and guest desktop users. */
    fun canJoin(): Boolean = true

    suspend fun createParty(
        nickname: String = nickname(),
        maxMembers: Int = 5,
        autoplayEnabled: Boolean = false,
        preferLocal: Boolean = true,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (preferLocal) {
            var localServerInstance: LocalJamHostServer? = null
            val localAttempt = runCatching {
                val server = LocalJamHostServer()
                val boundPort = server.start()
                localServerInstance = server
                val localBase = "http://127.0.0.1:$boundPort"
                val roomCode = doCreateOnServer(localBase, nickname, maxMembers, autoplayEnabled)
                localHostServer = server
                LocalJamDiscovery.startAdvertising(roomCode, boundPort)
                DesktopTrackLog.log("Local Wi-Fi Jam started! Room $roomCode on port $boundPort")
                roomCode
            }
            if (localAttempt.isSuccess) {
                return@withContext Result.success(localAttempt.getOrThrow())
            }
            localServerInstance?.stop()
            DesktopTrackLog.log("Local Jam create failed: ${localAttempt.exceptionOrNull()?.message}, falling back to cloud...")
        }

        // Cloud party creation across active server + backup pool
        val primary = resolveIdleServer()
        val attempt = if (primary.isNotBlank()) {
            runCatching { doCreateOnServer(primary, nickname, maxMembers, autoplayEnabled) }
        } else {
            Result.failure(PartyException("no_server", "No party server configured."))
        }

        if (attempt.isSuccess) {
            return@withContext Result.success(attempt.getOrThrow())
        }

        var lastFailure = attempt.exceptionOrNull() ?: IllegalStateException("Could not create party")
        val hasCustom = hasDistinctCustomServer()
        val fallbackCandidates = defaultServers.filter { !it.equals(primary, ignoreCase = true) }
        if (fallbackCandidates.isNotEmpty() && isEligibleForFallback(lastFailure)) {
            for (fallbackServer in fallbackCandidates) {
                val fallbackAttempt = runCatching {
                    doCreateOnServer(fallbackServer, nickname, maxMembers, autoplayEnabled)
                }
                if (fallbackAttempt.isSuccess) {
                    effectiveIdleServerBase = fallbackServer
                    _serverStatus.value = ServerStatus(Health.ONLINE, isFallback = hasCustom)
                    return@withContext Result.success(fallbackAttempt.getOrThrow())
                }
                fallbackAttempt.exceptionOrNull()?.let { lastFailure = it }
            }
        }

        DesktopTrackLog.log("listen together: create party failed: ${redact(lastFailure.message)}")
        _state.update { it.copy(error = lastFailure.displayMessage()) }
        Result.failure(lastFailure)
    }

    suspend fun joinParty(
        code: String,
        nickname: String = nickname(),
        explicitServerUrl: String? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        val trimmed = cleanCode(code)
        if (trimmed.length != CODE_LENGTH) {
            return@withContext Result.failure(PartyException("bad_code", "A party code is six letters or digits."))
        }
        runCatching { refuseIfRecentlyKicked(trimmed) }.onFailure { return@withContext Result.failure(it) }

        // 0. Explicit server URL if provided
        if (!explicitServerUrl.isNullOrBlank()) {
            val explicitAttempt = runCatching {
                doJoinOnServer(explicitServerUrl, trimmed, nickname)
            }
            if (explicitAttempt.isSuccess) {
                return@withContext Result.success(explicitAttempt.getOrThrow())
            }
        }

        // 1. Check if the party code is available on the local Wi-Fi / LAN
        val localEndpoint = LocalJamDiscovery.findLocalJam(trimmed, waitTimeoutMs = 1200L)
        if (localEndpoint != null) {
            DesktopTrackLog.log("Found party $trimmed on local Wi-Fi at ${localEndpoint.httpBase}")
            val localAttempt = runCatching {
                doJoinOnServer(localEndpoint.httpBase, trimmed, nickname)
            }
            if (localAttempt.isSuccess) {
                return@withContext Result.success(localAttempt.getOrThrow())
            }
            DesktopTrackLog.log("Local Wi-Fi join failed: ${localAttempt.exceptionOrNull()?.message}, falling back to cloud...")
        }

        // 2. Cloud server join across active server + backup pool
        val primary = resolveIdleServer()
        val hasCustom = hasDistinctCustomServer()
        val serverCandidates = buildList {
            if (primary.isNotBlank()) add(primary)
            for (srv in defaultServers) {
                if (srv.isNotBlank() && none { it.equals(srv, ignoreCase = true) }) add(srv)
            }
        }

        var lastFailure: Throwable? = null
        for (candidate in serverCandidates) {
            val attempt = runCatching { doJoinOnServer(candidate, trimmed, nickname) }
            if (attempt.isSuccess) {
                if (!candidate.equals(primary, ignoreCase = true)) {
                    effectiveIdleServerBase = candidate
                    _serverStatus.value = ServerStatus(Health.ONLINE, isFallback = hasCustom)
                }
                return@withContext Result.success(attempt.getOrThrow())
            }
            lastFailure = attempt.exceptionOrNull()
        }

        val err = when {
            lastFailure is PartyException && lastFailure.statusCode != 404 -> lastFailure
            lastFailure != null && lastFailure !is PartyException -> lastFailure
            else -> PartyException("not_found", "Could not find party room $trimmed on local Wi-Fi or cloud server.")
        }
        DesktopTrackLog.log("listen together: join failed: ${redact(err.message)}")
        _state.update { it.copy(error = err.displayMessage()) }
        Result.failure(err)
    }

    private suspend fun doCreateOnServer(
        serverBase: String,
        nickname: String,
        maxMembers: Int,
        autoplayEnabled: Boolean,
    ): String {
        val who = identity(nickname)
        if (serverBase.isBlank()) throw PartyException("no_server", "Set the party server address first.")
        val membership = post(
            "$serverBase/api/parties",
            JoinRequest(
                who.userId,
                who.deviceId,
                who.name,
                who.avatar,
                maxMembers.coerceIn(2, 10),
                autoplayEnabled,
            ),
        )
        commitMembership(membership, serverBase)
        return membership.code
    }

    private suspend fun doJoinOnServer(
        serverBase: String,
        code: String,
        nickname: String,
    ): String {
        val who = identity(nickname)
        if (serverBase.isBlank()) throw PartyException("no_server", "Set the party server address first.")
        val trimmed = cleanCode(code)
        refuseIfRecentlyKicked(trimmed)
        val membership = post(
            "$serverBase/api/parties/$trimmed/join",
            JoinRequest(who.userId, who.deviceId, who.name, who.avatar),
        )
        commitMembership(membership, serverBase)
        return membership.code
    }

    private fun commitMembership(membership: PartyMembership, serverBase: String) {
        activePartyServerBase = serverBase
        token = membership.token
        persistence.saveString(KEY_CODE, membership.code)
        persistence.saveString(KEY_TOKEN, membership.token)
        persistence.saveString(KEY_ACTIVE_SERVER, serverBase)
        clock.reset()
        _state.value = State(
            code = membership.code,
            you = membership.you,
            members = membership.party.members,
            maxMembers = membership.party.maxMembers,
            hostOnlyControl = membership.party.hostOnlyControl,
            playback = membership.party.playback,
            queue = membership.party.queue,
            connection = Connection.CONNECTING,
            isLocalNetwork = isServerLocal(serverBase),
        )
        connect()
    }

    suspend fun leaveParty() = withContext(Dispatchers.IO) {
        val code = _state.value.code
        val held = token
        val server = activePartyServerBase ?: effectiveIdleServerBase
        socketJob?.cancel()
        socketJob = null
        session = null
        clock.reset()
        token = null
        activePartyServerBase = null
        persistence.saveString(KEY_CODE, "")
        persistence.saveString(KEY_TOKEN, "")
        persistence.saveString(KEY_ACTIVE_SERVER, "")
        _activity.value = emptyList()
        _state.value = State()

        // Stop local host server & LAN discovery advertising
        localHostServer?.stop()
        localHostServer = null
        LocalJamDiscovery.stopAdvertising()

        if (code != null && held != null && server.isNotBlank()) {
            runCatching {
                http.post("$server/api/parties/$code/leave") {
                    header("Authorization", "Bearer $held")
                }
            }
        }
        Unit
    }

    fun play(positionMs: Long? = null) = control("play") { positionMs?.let { put("positionMs", it) } }

    fun pause(positionMs: Long? = null) = control("pause") { positionMs?.let { put("positionMs", it) } }

    fun seek(positionMs: Long) = control("seek") { put("positionMs", positionMs) }

    fun next() = control("next") {}

    fun previous() = control("previous") {}

    fun setTrack(track: PartyTrack, positionMs: Long = 0, isPlaying: Boolean = true) =
        control("setTrack") {
            put("track", json.encodeToJsonElement(PartyTrack.serializer(), track))
            put("positionMs", positionMs)
            put("isPlaying", isPlaying)
        }

    fun setQueue(queue: List<PartyTrack>, index: Int) = control("setQueue") {
        put("queue", json.encodeToJsonElement(ListSerializer(PartyTrack.serializer()), queue))
        put("queueIndex", index)
    }

    fun queueAdd(tracks: List<PartyTrack>, playNext: Boolean = false) = control("queueAdd") {
        put("tracks", json.encodeToJsonElement(ListSerializer(PartyTrack.serializer()), tracks))
        put("playNext", playNext)
    }

    fun queueRemove(videoId: String) = control("queueRemove") { put("videoId", videoId) }

    fun queueClear() = control("queueClear") {}

    fun queueMove(fromIndex: Int, toIndex: Int, videoId: String? = null) = control("queueMove") {
        put("fromIndex", fromIndex)
        put("toIndex", toIndex)
        videoId?.let { put("videoId", it) }
    }

    fun setMaxMembers(value: Int) = control("setMaxMembers") { put("maxMembers", value.coerceIn(2, 10)) }

    fun kick(memberId: String) = control("kick") { put("memberId", memberId) }

    fun setAutoplay(enabled: Boolean) = control("setAutoplay") { put("enabled", enabled) }

    fun setHostOnlyControl(enabled: Boolean) =
        control("setHostOnlyControl") { put("enabled", enabled) }

    private fun control(action: String, body: JsonObjectBuilder.() -> Unit) {
        if (_state.value.controlsLocked) return
        send(buildJsonObject {
            put("type", "control")
            put("action", action)
            body()
        })
    }

    private fun send(frame: JsonObject) {
        val live = session ?: return
        scope.launch { runCatching { live.send(Frame.Text(frame.toString())) } }
    }

    /**
     * Where the party's playhead is right now, on this device's reading of the server's clock.
     *
     * Null when nothing is playing. Before the clock has synced this falls back to the anchor the
     * server stated, which is a guess but a stable one.
     */
    fun partyPositionMs(): Long? {
        val playback = _state.value.playback
        playback.track ?: return null
        if (!playback.isPlaying) return playback.positionMs
        val serverNow = clock.serverNowMs() ?: return playback.effectivePositionMs
        val elapsed = (serverNow - playback.anchorMs).coerceAtLeast(0)
        val position = playback.positionMs + elapsed
        val duration = playback.track?.durationMs
        return if (duration != null) minOf(position, duration) else position
    }

    /** How long until the party's start instant, for a device that arrived early. */
    fun msUntilStart(): Long {
        val playback = _state.value.playback
        if (!playback.isPlaying) return 0
        val serverNow = clock.serverNowMs() ?: return 0
        return (playback.anchorMs - serverNow).coerceAtLeast(0)
    }

    // ------------------------------------------------------------- socket --

    private fun connect() {
        socketJob?.cancel()
        socketJob = scope.launch { runSocketLoop() }
    }

    private suspend fun runSocketLoop() {
        var backoffMs = 1_000L
        while (currentCoroutineContext().isActive) {
            val code = _state.value.code ?: return
            val held = token ?: return
            try {
                _state.update { it.copy(connection = Connection.CONNECTING) }
                val server = activePartyServerBase ?: return
                http.webSocket(
                    urlString = "${wsBase(server)}/ws/parties/$code",
                    request = { header("Authorization", "Bearer $held") },
                ) {
                    session = this
                    backoffMs = 1_000L
                    _state.update { it.copy(connection = Connection.LIVE, error = null) }
                    launch { pingLoop() }
                    launch { reportLoop() }
                    for (frame in incoming) {
                        if (frame is Frame.Text) onFrame(frame.readText())
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DesktopTrackLog.log("listen together: socket dropped: ${redact(failure.message)}")
            } finally {
                session = null
            }
            if (!currentCoroutineContext().isActive) return
            _state.update { it.copy(connection = Connection.CONNECTING) }
            clock.reset()
            _state.update { it.copy(clockSynced = false) }
            delay(backoffMs)
            backoffMs = (backoffMs * 2).coerceAtMost(20_000L)
        }
    }

    /** A burst on connect converges the offset faster than a long series would. */
    private suspend fun DefaultClientWebSocketSession.pingLoop() {
        repeat(4) {
            ping()
            delay(300)
        }
        while (true) {
            delay(PING_INTERVAL_MS)
            ping()
        }
    }

    private suspend fun DefaultClientWebSocketSession.ping() {
        val sentAt = clock.nowMs()
        val frame = buildJsonObject {
            put("type", "ping")
            put("clientMs", sentAt)
        }
        runCatching { send(Frame.Text(frame.toString())) }
    }

    private suspend fun DefaultClientWebSocketSession.reportLoop() {
        while (true) {
            delay(REPORT_INTERVAL_MS)
            val position = partyPositionMs() ?: continue
            val frame = buildJsonObject {
                put("type", "report")
                put("positionMs", position)
                put("isPlaying", _state.value.playback.isPlaying)
            }
            runCatching { send(Frame.Text(frame.toString())) }
        }
    }

    private fun onFrame(text: String) {
        val received = clock.nowMs()
        val frame = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
        when (frame["type"]?.jsonPrimitive?.content) {
            "welcome" -> {
                val party = frame["party"]?.let {
                    runCatching { json.decodeFromJsonElement(PartySnapshot.serializer(), it) }.getOrNull()
                } ?: return
                val you = frame["you"]?.let {
                    runCatching { json.decodeFromJsonElement(PartyMember.serializer(), it) }.getOrNull()
                }
                _state.update {
                    it.copy(
                        code = party.code,
                        you = you ?: it.you,
                        members = party.members,
                        maxMembers = party.maxMembers,
                        hostOnlyControl = party.hostOnlyControl,
                        playback = party.playback,
                        queue = party.queue,
                        connection = Connection.LIVE,
                        error = null,
                    )
                }
            }

            "pong" -> {
                val sentAt = frame["clientMs"]?.jsonPrimitive?.content?.toLongOrNull() ?: return
                val serverMs = frame["serverMs"]?.jsonPrimitive?.content?.toLongOrNull() ?: return
                clock.record(sentAt, serverMs, received)
                _state.update { it.copy(clockSynced = clock.synced, roundTripMs = clock.roundTripMs) }
            }

            "state" -> {
                val playback = frame["playback"]?.let {
                    runCatching { json.decodeFromJsonElement(PartyPlayback.serializer(), it) }.getOrNull()
                } ?: return
                // An out-of-order frame is older news than what is already held.
                if (playback.seq < _state.value.playback.seq) return
                _state.update { it.copy(playback = playback) }
                if (playback.queueSeq != _state.value.queue.seq) {
                    send(buildJsonObject { put("type", "syncQueue") })
                }
            }

            "queue" -> {
                val queue = frame["queue"]?.let {
                    runCatching { json.decodeFromJsonElement(PartyQueue.serializer(), it) }.getOrNull()
                } ?: return
                if (queue.seq < _state.value.queue.seq) return
                _state.update { it.copy(queue = queue) }
            }

            "members" -> {
                val members = frame["members"]?.let {
                    runCatching {
                        json.decodeFromJsonElement(ListSerializer(PartyMember.serializer()), it)
                    }.getOrNull()
                } ?: return
                val maxMembers = frame["maxMembers"]?.jsonPrimitive?.content?.toIntOrNull()
                    ?: _state.value.maxMembers
                val hostOnly = frame["hostOnlyControl"]?.jsonPrimitive?.content?.toBooleanStrictOrNull()
                    ?: _state.value.hostOnlyControl
                _state.update { current ->
                    current.copy(
                        members = members,
                        maxMembers = maxMembers,
                        hostOnlyControl = hostOnly,
                        you = current.you
                            ?.let { mine -> members.firstOrNull { it.memberId == mine.memberId } }
                            ?: current.you,
                    )
                }
            }

            "activity" -> {
                val action = frame["action"]?.jsonPrimitive?.content ?: return
                val by = frame["by"]?.jsonPrimitive?.content?.takeIf(String::isNotBlank) ?: return
                val atMs = frame["atMs"]?.jsonPrimitive?.content?.toLongOrNull() ?: received
                val detail = frame["detail"]?.jsonPrimitive?.content.orEmpty()
                _activity.update { (listOf(PartyActivity(action, by, atMs, detail)) + it).take(100) }
            }

            "error" -> {
                val reason = frame["error"]?.jsonPrimitive?.content
                val message = frame["message"]?.jsonPrimitive?.content
                _state.update { it.copy(error = message) }
                if (reason == "bad_token" || reason == "no_such_party") scope.launch { leaveParty() }
            }

            "bye" -> {
                if (frame["reason"]?.jsonPrimitive?.content == "kicked") {
                    _state.value.code?.let(::recordKick)
                }
                scope.launch { leaveParty() }
            }
        }
    }

    // ----------------------------------------------------------- identity --

    private data class Identity(
        val userId: String,
        val deviceId: String,
        val name: String,
        val avatar: String?,
    )

    /**
     * Who this device jams as, or null when it cannot.
     *
     * A party is joined as an account: the id is derived from the signed-in account and profile so
     * the server never sees either, and a device with no session has nothing to identify itself by.
     */
    private fun identity(nickname: String = nickname()): Identity {
        val accountId = DesktopAccounts.activeAccountId()
        val account = accountId?.let { id -> DesktopAccounts.accounts().firstOrNull { it.accountId == id } }
        val active = account?.activeProfileId
        val profile = account?.profiles?.firstOrNull { it.profileId == active }
            ?: account?.profiles?.firstOrNull()
        val devId = deviceId()
        val name = nickname.trim().takeIf { it.isNotBlank() }
            ?: profile?.name?.takeIf { it.isNotBlank() }
            ?: account?.name?.takeIf { it.isNotBlank() }
            ?: account?.email?.substringBefore('@')?.takeIf { it.isNotBlank() }
            ?: "Desktop ${devId.takeLast(4).uppercase()}"
        return Identity(
            userId = if (account != null) sha256("$accountId:${profile?.profileId.orEmpty()}").take(32) else "usr_${devId.takeLast(6).lowercase()}",
            deviceId = devId,
            name = name,
            avatar = profile?.avatar?.takeIf { it.startsWith("http") },
        )
    }

    /** This installation, remembered so a rejoin is recognised as the same device. */
    private fun deviceId(): String {
        persistence.string(KEY_DEVICE).takeIf { it.isNotBlank() }?.let { return it }
        return UUID.randomUUID().toString().also { persistence.saveString(KEY_DEVICE, it) }
    }

    private suspend fun post(url: String, body: JoinRequest): PartyMembership {
        val response = http.post(url) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        if (!response.status.isSuccess()) throw response.toPartyException()
        return response.body()
    }

    suspend fun previewParty(code: String): Result<PartyPreview> = withContext(Dispatchers.IO) {
        val cleaned = cleanCode(code)
        if (cleaned.length != CODE_LENGTH) {
            return@withContext Result.failure(
                PartyException("bad_code", "A party code is six letters or digits."),
            )
        }
        runCatching {
            refuseIfRecentlyKicked(cleaned)

            // 1. Check local Wi-Fi / LAN first
            val localEp = LocalJamDiscovery.findLocalJam(cleaned, 800L)
            val candidates = if (localEp != null && localEp.httpBase.isNotBlank()) {
                listOf(localEp.httpBase)
            } else {
                buildList {
                    val primary = resolveIdleServer()
                    if (primary.isNotBlank()) add(primary)
                    for (srv in defaultServers) {
                        if (srv.isNotBlank() && none { it.equals(srv, ignoreCase = true) }) add(srv)
                    }
                }
            }
            if (candidates.isEmpty()) throw PartyException("no_server", "Set the party server address first.")

            var lastFailure: Throwable? = null
            for (base in candidates) {
                try {
                    val response = http.get("$base/api/parties/$cleaned/preview")
                    if (response.status.isSuccess()) {
                        return@runCatching response.body<PartyPreview>()
                    }
                    val problem = response.toPartyException()
                    if (problem.statusCode == 404 || problem.code in listOf("http_404", "no_such_party")) {
                        lastFailure = problem
                        continue
                    }
                    // Older self-hosted servers did not expose previews. The confirmation step still
                    // works there; it simply cannot show members until the join completes.
                    if (candidates.size == 1 && problem.statusCode in listOf(404, 426)) {
                        return@runCatching PartyPreview(code = cleaned)
                    }
                    lastFailure = problem
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastFailure = e
                }
            }
            throw (lastFailure ?: PartyException("no_such_party", "Party not found"))
        }.onFailure { failure ->
            DesktopTrackLog.log("listen together: preview failed: ${redact(failure.message)}")
        }
    }

    private fun cleanCode(code: String): String =
        code.filter(Char::isLetterOrDigit).uppercase().take(CODE_LENGTH)

    private suspend fun HttpResponse.toPartyException(): PartyException {
        val body = runCatching { bodyAsText() }.getOrDefault("")
        val parsed = runCatching { json.decodeFromString(ApiError.serializer(), body) }.getOrNull()
        return PartyException(
            code = parsed?.code.orEmpty().ifBlank { "http_${status.value}" },
            message = parsed?.message?.takeIf { it.isNotBlank() }
                ?: if (status.value == 422) "This account can't be used to jam."
                else "The party server said ${status.value}.",
            statusCode = status.value,
        )
    }

    internal data class PoolResolution(
        val resolvedServer: String,
        val health: Health,
        val latencyMs: Long = 0L,
        val isFallback: Boolean = false,
    )

    internal suspend fun resolveServerPoolConnection(
        customServer: String,
        pool: List<String>,
        probe: suspend (server: String, isCustom: Boolean) -> Pair<Boolean, Long>,
    ): PoolResolution {
        val normCustom = normalizeServerUrl(customServer).getOrNull().orEmpty()
        val normalizedPool = pool.mapNotNull { normalizeServerUrl(it).getOrNull()?.takeIf(String::isNotBlank) }.distinct()
        val primaryPool = normalizedPool.firstOrNull().orEmpty()
        val hasCustom = normCustom.isNotBlank() && normalizedPool.none { it.equals(normCustom, ignoreCase = true) }

        if (hasCustom) {
            val customResult = probe(normCustom, true)
            if (customResult.first) {
                return PoolResolution(normCustom, Health.ONLINE, customResult.second, isFallback = false)
            }
            for (candidate in normalizedPool) {
                val poolResult = probe(candidate, false)
                if (poolResult.first) {
                    return PoolResolution(candidate, Health.ONLINE, poolResult.second, isFallback = true)
                }
            }
            return PoolResolution(
                resolvedServer = primaryPool.ifBlank { normCustom },
                health = Health.OFFLINE,
                latencyMs = 0L,
                isFallback = false,
            )
        }

        val ordered = if (normCustom.isNotBlank()) {
            listOf(normCustom) + normalizedPool.filterNot { it.equals(normCustom, ignoreCase = true) }
        } else {
            normalizedPool
        }
        for (candidate in ordered) {
            val poolResult = probe(candidate, false)
            if (poolResult.first) {
                return PoolResolution(candidate, Health.ONLINE, poolResult.second, isFallback = false)
            }
        }
        return PoolResolution(primaryPool, Health.OFFLINE)
    }

    private fun hasDistinctCustomServer(): Boolean {
        val custom = normalizeServerUrl(_customServer.value).getOrNull().orEmpty()
        return custom.isNotBlank() && defaultServers.none { it.equals(custom, ignoreCase = true) }
    }

    private suspend fun resolveIdleServer(forceProbe: Boolean = false): String {
        if (!forceProbe && _serverStatus.value.health == Health.ONLINE) return effectiveIdleServerBase
        val resolution = resolveServerPoolConnection(
            customServer = _customServer.value,
            pool = defaultServers,
        ) { server, isCustom ->
            probeHealth(server, if (isCustom) CUSTOM_SERVER_TIMEOUT_MS else DEFAULT_SERVER_TIMEOUT_MS)
        }
        effectiveIdleServerBase = resolution.resolvedServer
        _serverStatus.value = ServerStatus(resolution.health, resolution.latencyMs, resolution.isFallback)
        return resolution.resolvedServer
    }

    private suspend fun probeHealth(server: String, timeoutMs: Long): Pair<Boolean, Long> {
        val started = clock.nowMs()
        val online = runCatching {
            val response = http.get("$server/healthz") {
                timeout { requestTimeoutMillis = timeoutMs }
            }
            response.status.isSuccess() && response.bodyAsText().contains(HEALTH_OK)
        }.getOrElse { failure ->
            DesktopTrackLog.log("listen together: health check failed: ${redact(failure.message)}")
            false
        }
        return online to if (online) (clock.nowMs() - started).coerceAtLeast(0L) else 0L
    }

    internal fun isEligibleForFallback(error: Throwable): Boolean = when (error) {
        is UnknownHostException,
        is ConnectException,
        is NoRouteToHostException,
        is PortUnreachableException,
        is SocketTimeoutException,
        is HttpRequestTimeoutException -> true
        is PartyException -> (error.statusCode ?: 0) in 500..599
        else -> error.cause?.takeIf { it !== error }?.let(::isEligibleForFallback) == true
    }

    private fun defaultHttpBase(): String = normalizeServerUrl(DEFAULT_SERVER).getOrNull().orEmpty()

    private fun wsBase(server: String): String = server.replaceFirst("https://", "wss://")
        .replaceFirst("http://", "ws://")

    private fun recentKicks(): Map<String, Long> {
        val encoded = persistence.string(KEY_KICKED)
        if (encoded.isBlank()) return emptyMap()
        val stored = runCatching {
            json.decodeFromString(MapSerializer(String.serializer(), Long.serializer()), encoded)
        }.getOrDefault(emptyMap())
        val live = stored.filterValues { it > System.currentTimeMillis() }
        if (live.size != stored.size) writeKicks(live)
        return live
    }

    private fun writeKicks(entries: Map<String, Long>) {
        persistence.saveString(
            KEY_KICKED,
            if (entries.isEmpty()) "" else json.encodeToString(
                MapSerializer(String.serializer(), Long.serializer()),
                entries,
            ),
        )
    }

    private fun recordKick(code: String) {
        val normalized = cleanCode(code)
        if (normalized.isBlank()) return
        writeKicks(recentKicks() + (normalized to System.currentTimeMillis() + KICK_BLOCK_MS))
    }

    private fun refuseIfRecentlyKicked(code: String) {
        if (cleanCode(code) in recentKicks()) {
            throw PartyException(
                "recently_kicked",
                "Couldn't let you in — you've recently been removed from this party.",
            )
        }
    }

    /**
     * Keeps the server's address out of the log.
     *
     * The same rule the addon client follows: a failing request's URL is not diagnostic enough to
     * be worth printing when it identifies where someone's party lives.
     */
    private fun redact(text: String?): String {
        var out = text.orEmpty()
        if (out.isEmpty()) return out
        (defaultServers + listOfNotNull(_customServer.value, activePartyServerBase))
            .filter { it.isNotBlank() }
            .forEach { out = out.replace(it, SERVER_PLACEHOLDER) }
        return out.replace(ABSOLUTE_URL, SERVER_PLACEHOLDER)
    }

    private fun Throwable.displayMessage(): String = when (this) {
        is PartyException -> message.orEmpty().ifBlank { UNREACHABLE }
        else -> UNREACHABLE
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray())
        .joinToString("") { "%02x".format(it) }

    private const val KEY_SERVER = "listen_together_server"
    private const val KEY_CODE = "listen_together_code"
    private const val KEY_TOKEN = "listen_together_token"
    private const val KEY_DEVICE = "listen_together_device"
    private const val KEY_NICKNAME = "listen_together_nickname"
    private const val KEY_ACTIVE_SERVER = "listen_together_active_server"
    private const val KEY_KICKED = "listen_together_kicked_until"
    private const val SERVER_PLACEHOLDER = "<party server>"
    private const val UNREACHABLE = "Couldn't reach the party server."
    private const val PING_INTERVAL_MS = 15_000L
    private const val REPORT_INTERVAL_MS = 10_000L
    private const val CUSTOM_SERVER_TIMEOUT_MS = 6_000L
    private const val DEFAULT_SERVER_TIMEOUT_MS = 30_000L
    private const val KICK_BLOCK_MS = 24L * 60 * 60 * 1000
    private const val HEALTH_OK = "\"ok\":true"
    const val CODE_LENGTH = 6

    private val ABSOLUTE_URL = Regex("""(?:https?|wss?)://[^\s,;)\]}'"]+""", RegexOption.IGNORE_CASE)
}
