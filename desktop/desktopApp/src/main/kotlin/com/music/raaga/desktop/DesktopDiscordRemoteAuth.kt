package com.music.raaga.desktop

import com.my.kizzy.rpc.UserInfo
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.spec.MGF1ParameterSpec
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource

/**
 * State of Discord's Remote Authentication (QR code login) flow.
 */
internal sealed interface DiscordRemoteAuthState {
    data object Idle : DiscordRemoteAuthState
    data object Connecting : DiscordRemoteAuthState
    data class Ready(val qrUrl: String, val fingerprint: String) : DiscordRemoteAuthState
    data class Scanned(val username: String, val avatarUrl: String?) : DiscordRemoteAuthState
    data class Exchanging(val username: String) : DiscordRemoteAuthState
    data class Success(val user: UserInfo) : DiscordRemoteAuthState
    data class Error(val message: String) : DiscordRemoteAuthState
}

/**
 * Client for Discord's official Remote Authentication Gateway protocol.
 *
 * Connects to `wss://remote-auth-gateway.discord.gg/?v=2`, performs an ephemeral
 * RSA 2048-bit key exchange and cryptographic nonce proof, and yields a scannable
 * QR code URL (`https://discord.com/ra/<fingerprint>`).
 *
 * When scanned by the Discord mobile app and approved by the user, exchanges the
 * authorization ticket for the user token and signs in without manual token copying.
 */
internal class DesktopDiscordRemoteAuth {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connectionJob: Job? = null
    private var heartbeatJob: Job? = null
    private var activeSocket: WebSocket? = null
    @Volatile private var activeFingerprint: String? = null

    private val _state = MutableStateFlow<DiscordRemoteAuthState>(DiscordRemoteAuthState.Idle)
    val state: StateFlow<DiscordRemoteAuthState> = _state.asStateFlow()

    private val json = Json { ignoreUnknownKeys = true }

    fun start() {
        cancel()
        _state.value = DiscordRemoteAuthState.Connecting

        connectionJob = scope.launch {
            runCatching {
                connectAndAuthenticate()
            }.onFailure { e ->
                if (isActive) {
                    _state.value = DiscordRemoteAuthState.Error(e.message ?: "Connection failed")
                }
            }
        }
    }

    fun cancel() {
        connectionJob?.cancel()
        connectionJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        runCatching { activeSocket?.close(1000, "Closed") }
        activeSocket = null
        if (_state.value !is DiscordRemoteAuthState.Success) {
            _state.value = DiscordRemoteAuthState.Idle
        }
    }

    private suspend fun connectAndAuthenticate() {
        val keyPair = generateRsaKeyPair()
        val encodedPublicKey = Base64.getEncoder().encodeToString(keyPair.public.encoded)

        val httpClient = com.music.raaga.data.Http.transportClient.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        val opened = CompletableFuture<Unit>()
        val socketListener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                activeSocket = webSocket
                opened.complete(Unit)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleGatewayMessage(text, webSocket, keyPair, encodedPublicKey, httpClient)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                opened.completeExceptionally(t)
                if (scope.isActive && _state.value !is DiscordRemoteAuthState.Success) {
                    _state.value = DiscordRemoteAuthState.Error("WebSocket error: ${t.message ?: "Disconnected"}")
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (scope.isActive && _state.value !is DiscordRemoteAuthState.Success && _state.value !is DiscordRemoteAuthState.Error) {
                    if (code == 4003) {
                        _state.value = DiscordRemoteAuthState.Error("QR code expired. Click retry to generate a new one.")
                    }
                }
            }
        }

        val wsRequest = Request.Builder()
            .url("wss://remote-auth-gateway.discord.gg/?v=2")
            .header("Origin", "https://discord.com")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
            .build()
        httpClient.newWebSocket(wsRequest, socketListener)
        opened.join()
    }

    private fun handleGatewayMessage(
        raw: String,
        webSocket: WebSocket,
        keyPair: KeyPair,
        encodedPublicKey: String,
        httpClient: okhttp3.OkHttpClient,
    ) {
        val payload = runCatching { json.decodeFromString<JsonObject>(raw) }.getOrNull() ?: return
        val op = payload["op"]?.jsonPrimitive?.content ?: return

        when (op) {
            "hello" -> {
                val heartbeatInterval = payload["heartbeat_interval"]?.jsonPrimitive?.intOrNull ?: 41250
                startHeartbeat(webSocket, heartbeatInterval.toLong())

                // Send init payload with our ephemeral public key
                val initMessage = """{"op":"init","encoded_public_key":"$encodedPublicKey"}"""
                webSocket.send(initMessage)
            }

            "nonce_proof" -> {
                val encryptedNonce = payload["encrypted_nonce"]?.jsonPrimitive?.content ?: return
                val encBytes = Base64.getDecoder().decode(encryptedNonce)
                val decryptedNonce = decryptOaep(keyPair.private, encBytes)
                val proofDigest = MessageDigest.getInstance("SHA-256").digest(decryptedNonce)
                val proof = Base64.getUrlEncoder().withoutPadding().encodeToString(proofDigest)

                val proofMessage = """{"op":"nonce_proof","proof":"$proof"}"""
                webSocket.send(proofMessage)
            }

            "pending_remote_init" -> {
                val fingerprint = payload["fingerprint"]?.jsonPrimitive?.content ?: return
                activeFingerprint = fingerprint
                val qrUrl = "https://discord.com/ra/$fingerprint"
                _state.value = DiscordRemoteAuthState.Ready(qrUrl = qrUrl, fingerprint = fingerprint)
            }

            "pending_ticket" -> {
                val encPayload = payload["encrypted_user_payload"]?.jsonPrimitive?.content
                var username = "Discord User"
                var avatarUrl: String? = null

                if (encPayload != null) {
                    runCatching {
                        val encBytes = Base64.getDecoder().decode(encPayload)
                        val decrypted = decryptOaep(keyPair.private, encBytes)
                        val userString = String(decrypted, Charsets.UTF_8)
                        val parts = userString.split(":")
                        if (parts.size >= 4) {
                            val userId = parts[0]
                            val avatarHash = parts[2]
                            username = parts[3]
                            if (avatarHash.isNotBlank()) {
                                avatarUrl = "https://cdn.discordapp.com/avatars/$userId/$avatarHash.png?size=128"
                            }
                        }
                    }
                } else {
                    val userObj = payload["user"]?.jsonObject
                    if (userObj != null) {
                        username = userObj["username"]?.jsonPrimitive?.content ?: "Discord User"
                        val userId = userObj["id"]?.jsonPrimitive?.content
                        val avatarHash = userObj["avatar"]?.jsonPrimitive?.content
                        if (userId != null && avatarHash != null) {
                            avatarUrl = "https://cdn.discordapp.com/avatars/$userId/$avatarHash.png?size=128"
                        }
                    }
                }

                _state.value = DiscordRemoteAuthState.Scanned(username = username, avatarUrl = avatarUrl)
            }

            "pending_login" -> {
                val ticket = payload["ticket"]?.jsonPrimitive?.content ?: return
                val current = _state.value
                val username = if (current is DiscordRemoteAuthState.Scanned) current.username else "Discord User"
                _state.value = DiscordRemoteAuthState.Exchanging(username)

                scope.launch {
                    exchangeTicketAndSignIn(ticket, keyPair, httpClient, username)
                }
            }

            "cancel" -> {
                _state.value = DiscordRemoteAuthState.Error("Login was cancelled from your phone.")
            }
        }
    }

    private suspend fun exchangeTicketAndSignIn(
        ticket: String,
        keyPair: KeyPair,
        httpClient: okhttp3.OkHttpClient,
        username: String,
    ) {
        runCatching {
            val fp = activeFingerprint
            val superPropsJson = """{"os":"Windows","browser":"Chrome","device":"","browser_user_agent":"Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36","browser_version":"131.0.0.0","os_version":"10.0.22631","release_channel":"stable","client_build_number":350000,"client_event_source":null}"""
            val superPropsEncoded = Base64.getEncoder().encodeToString(superPropsJson.toByteArray(Charsets.UTF_8))

            val requestBuilder = Request.Builder()
                .url("https://discord.com/api/v9/users/@me/remote-auth/login")
                .header("Accept", "*/*")
                .header("Accept-Language", "en-US,en;q=0.9")
                .header("Origin", "https://discord.com")
                .header("Referer", if (!fp.isNullOrBlank()) "https://discord.com/ra/$fp" else "https://discord.com/login")
                .header("Sec-Ch-Ua", """"Google Chrome";v="131", "Chromium";v="131", "Not_A Brand";v="24"""")
                .header("Sec-Ch-Ua-Mobile", "?0")
                .header("Sec-Ch-Ua-Platform", "\"Windows\"")
                .header("Sec-Fetch-Dest", "empty")
                .header("Sec-Fetch-Mode", "cors")
                .header("Sec-Fetch-Site", "same-origin")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
                .header("X-Super-Properties", superPropsEncoded)
                .post("""{"ticket":"$ticket"}""".toRequestBody("application/json".toMediaType()))

            if (!fp.isNullOrBlank()) {
                requestBuilder.header("X-Fingerprint", fp)
            }

            val (statusCode, bodyStr) = httpClient.newCall(requestBuilder.build()).execute().use { resp ->
                resp.code to resp.body.string()
            }
            DesktopTrackLog.log("Discord remote-auth/login response: $statusCode $bodyStr")

            if (statusCode !in 200..299) {
                val parsedMsg = runCatching {
                    val root = json.decodeFromString<JsonObject>(bodyStr)
                    val msg = root["message"]?.jsonPrimitive?.content
                    val captcha = root["captcha_key"] != null || root["captcha_sitekey"] != null
                    when {
                        captcha -> "Discord requires a CAPTCHA verification challenge on this network. Please open the Discord desktop app or enter token manually."
                        !msg.isNullOrBlank() -> msg
                        else -> null
                    }
                }.getOrNull()
                error(parsedMsg ?: "Discord refused the login ticket (HTTP $statusCode)")
            }

            val bodyJson = json.decodeFromString<JsonObject>(bodyStr)
            val encryptedToken = bodyJson["encrypted_token"]?.jsonPrimitive?.content
                ?: error("No encrypted token returned by Discord")

            val encBytes = Base64.getDecoder().decode(encryptedToken)
            val decryptedBytes = decryptOaep(keyPair.private, encBytes)
            val token = String(decryptedBytes, Charsets.UTF_8).trim()

            DesktopDiscordRpc.signIn(token).getOrThrow()
        }.onSuccess { userInfo ->
            _state.value = DiscordRemoteAuthState.Success(userInfo)
            cancel()
        }.onFailure { err ->
            _state.value = DiscordRemoteAuthState.Error("Sign in failed: ${err.message ?: "Unknown error"}")
        }
    }

    private fun startHeartbeat(webSocket: WebSocket, intervalMs: Long) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(intervalMs)
                runCatching {
                    webSocket.send("""{"op":"heartbeat"}""")
                }
            }
        }
    }

    private fun generateRsaKeyPair(): KeyPair {
        val generator = KeyPairGenerator.getInstance("RSA")
        generator.initialize(2048)
        return generator.generateKeyPair()
    }

    private fun decryptOaep(privateKey: PrivateKey, encryptedBytes: ByteArray): ByteArray {
        // Try SHA-256 with MGF1 SHA-256 first
        return runCatching {
            val oaepSpec = OAEPParameterSpec(
                "SHA-256",
                "MGF1",
                MGF1ParameterSpec.SHA256,
                PSource.PSpecified.DEFAULT,
            )
            val cipher = Cipher.getInstance("RSA/ECB/OAEPPadding")
            cipher.init(Cipher.DECRYPT_MODE, privateKey, oaepSpec)
            cipher.doFinal(encryptedBytes)
        }.getOrElse {
            // Fallback for SunJCE default MGF1 SHA-1
            val cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
            cipher.init(Cipher.DECRYPT_MODE, privateKey)
            cipher.doFinal(encryptedBytes)
        }
    }
}

