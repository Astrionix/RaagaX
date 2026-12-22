package com.music.raaga.data.connect

import com.music.raaga.data.Http
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readBytes
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.security.interfaces.ECPublicKey
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * One encrypted WebSocket connection from Desktop to a listening phone.
 */
class ConnectLink private constructor(
    private val ws: DefaultClientWebSocketSession,
    private val channel: ConnectCrypto.Channel,
    val peer: Hello,
    private val scope: CoroutineScope,
    onMessage: (ConnectMessage) -> Unit,
    onClosed: (String) -> Unit,
) {
    private val outbox = Channel<ConnectMessage>(Channel.UNLIMITED)
    private var writerJob: Job? = null
    private var readerJob: Job? = null

    init {
        writerJob = scope.launch {
            for (message in outbox) {
                val plain = ConnectProtocol.json.encodeToString(ConnectMessage.serializer(), message).toByteArray(Charsets.UTF_8)
                runCatching { ws.send(Frame.Binary(true, channel.seal(plain))) }
                    .onFailure { break }
            }
        }
        readerJob = scope.launch {
            var reason = "closed"
            try {
                for (frame in ws.incoming) {
                    if (frame !is Frame.Binary) continue
                    val plain = channel.open(frame.readBytes()) ?: continue
                    val msg = decodeMessage(plain.decodeToString()) ?: continue
                    onMessage(msg)
                }
            } catch (t: Throwable) {
                reason = t.message ?: "error"
            } finally {
                writerJob?.cancel()
                outbox.close()
                onClosed(reason)
            }
        }
    }

    fun send(message: ConnectMessage): Boolean = outbox.trySend(message).isSuccess

    fun close(reason: String = "bye") {
        scope.launch {
            runCatching { ws.close(CloseReason(CloseReason.Codes.NORMAL, reason)) }
        }
    }

    data class Own(
        val id: String,
        val name: String,
        val platform: String,
        val form: String,
        val app: String,
    )

    class HandshakeException(val code: String, override val message: String) : Exception(message)

    class Greeting(
        val ws: DefaultClientWebSocketSession,
        val hello: Hello,
        val clientNonce: ByteArray,
        val serverNonce: ByteArray,
    ) {
        fun close(reason: String = "bye") {
            scope.launch {
                runCatching { ws.close(CloseReason(CloseReason.Codes.NORMAL, reason)) }
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private val client = HttpClient(OkHttp) {
            engine {
                preconfigured = Http.transportClient
                config {
                    connectTimeout(3, TimeUnit.SECONDS)
                    readTimeout(0, TimeUnit.MILLISECONDS)
                    pingInterval(10, TimeUnit.SECONDS)
                }
            }
            // OkHttp WebSockets engine throws if maxFrameSize is overridden.
            install(WebSockets)
        }

        private fun decodeMessage(text: String): ConnectMessage? =
            runCatching { ConnectProtocol.json.decodeFromString(ConnectMessage.serializer(), text) }.getOrNull()

        private suspend fun DefaultClientWebSocketSession.sendText(msg: ConnectMessage) {
            send(Frame.Text(ConnectProtocol.json.encodeToString(ConnectMessage.serializer(), msg)))
        }

        suspend fun greet(host: String, port: Int, own: Own, timeoutMs: Long = 3_000L): Greeting {
            val formattedHost = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
            val url = "ws://$formattedHost:$port${ConnectProtocol.PATH}"
            val ws = try {
                withTimeout(timeoutMs) { client.webSocketSession(url) }
            } catch (t: Throwable) {
                throw HandshakeException("unreachable", t.message ?: "unreachable")
            }
            return try {
                val clientNonce = ConnectCrypto.nonce()
                val hello = Hello(
                    id = own.id,
                    name = own.name,
                    platform = own.platform,
                    form = own.form,
                    app = own.app,
                    nonce = Base64.getEncoder().encodeToString(clientNonce),
                )
                ws.sendText(hello)
                val frame = withTimeout(timeoutMs) { ws.incoming.receive() }
                val text = (frame as? Frame.Text)?.readText()
                    ?: throw HandshakeException("protocol", "expected hello text frame")
                val back = decodeMessage(text)
                if (back is ConnectError) throw HandshakeException(back.code, back.message ?: back.code)
                if (back !is Hello) throw HandshakeException("protocol", "unexpected greeting")
                if (back.v != ConnectProtocol.VERSION) {
                    throw HandshakeException("version", "Phone speaks Connect v${back.v}")
                }
                Greeting(
                    ws = ws,
                    hello = back,
                    clientNonce = clientNonce,
                    serverNonce = Base64.getDecoder().decode(back.nonce),
                )
            } catch (t: Throwable) {
                runCatching { ws.close() }
                if (t is HandshakeException) throw t
                throw HandshakeException("protocol", t.message ?: "handshake failed")
            }
        }

        suspend fun resume(
            greeting: Greeting,
            key: ByteArray,
            own: Own,
            onMessage: (ConnectMessage) -> Unit,
            onClosed: (String) -> Unit,
        ): ConnectLink {
            if (greeting.hello.known != true) {
                greeting.close("unpaired")
                throw HandshakeException("unpaired", "Phone no longer recognizes this computer")
            }
            val (c2s, s2c) = ConnectCrypto.sessionKeys(key, greeting.clientNonce, greeting.serverNonce)
            val channel = ConnectCrypto.Channel(sendKey = c2s, receiveKey = s2c)
            val readyBytes = ConnectProtocol.json.encodeToString(ConnectMessage.serializer(), Ready(own.name))
                .toByteArray(Charsets.UTF_8)
            greeting.ws.send(Frame.Binary(true, channel.seal(readyBytes)))
            val frame = try {
                withTimeout(5_000L) { greeting.ws.incoming.receive() }
            } catch (t: Throwable) {
                greeting.close("timeout")
                throw HandshakeException("timeout", t.message ?: "timeout")
            }
            if (frame is Frame.Text) {
                val err = decodeMessage(frame.readText()) as? ConnectError
                greeting.close("error")
                throw HandshakeException(err?.code ?: "protocol", err?.message ?: "rejected")
            }
            val plain = (frame as? Frame.Binary)?.let { channel.open(it.readBytes()) }
            val reply = plain?.let { decodeMessage(it.decodeToString()) }
            if (reply !is Ready) {
                greeting.close("unpaired")
                throw HandshakeException("unpaired", "Pairing key rejected")
            }
            return ConnectLink(greeting.ws, channel, greeting.hello, scope, onMessage, onClosed)
        }

        suspend fun pair(
            greeting: Greeting,
            own: Own,
            onCode: (String) -> Unit,
            onPaired: (ByteArray) -> Unit,
            onMessage: (ConnectMessage) -> Unit,
            onClosed: (String) -> Unit,
        ): ConnectLink {
            val ws = greeting.ws
            try {
                val mine = ConnectCrypto.generateKeyPair()
                val myPub = ConnectCrypto.encodePublic(mine.public as ECPublicKey)
                ws.sendText(PairOffer(Base64.getEncoder().encodeToString(myPub)))

                val offeredFrame = withTimeout(5_000L) { ws.incoming.receive() }
                val offeredText = (offeredFrame as? Frame.Text)?.readText()
                    ?: throw HandshakeException("protocol", "expected pair offer")
                val theirs = decodeMessage(offeredText)
                if (theirs is ConnectError) throw HandshakeException(theirs.code, theirs.message ?: theirs.code)
                if (theirs !is PairOffer) throw HandshakeException("protocol", "unexpected pair response")

                val serverPubBytes = Base64.getDecoder().decode(theirs.pub)
                val serverPub = ConnectCrypto.decodePublic(serverPubBytes, mine.public as ECPublicKey)
                val shared = ConnectCrypto.agree(mine, serverPub)
                val transcript = ConnectCrypto.transcript(
                    clientId = own.id,
                    serverId = greeting.hello.id,
                    clientNonce = greeting.clientNonce,
                    serverNonce = greeting.serverNonce,
                    clientPub = myPub,
                    serverPub = serverPubBytes,
                )
                onCode(ConnectCrypto.pairingCode(shared, transcript))

                val decided = withTimeout(95_000L) { ws.incoming.receive() }
                if (decided is Frame.Text) {
                    val err = decodeMessage(decided.readText()) as? ConnectError
                    throw HandshakeException(err?.code ?: "declined", err?.message ?: "Pairing declined")
                }
                val key = ConnectCrypto.pairingKey(shared, transcript)
                val (c2s, s2c) = ConnectCrypto.sessionKeys(key, greeting.clientNonce, greeting.serverNonce)
                val channel = ConnectCrypto.Channel(sendKey = c2s, receiveKey = s2c)
                val readyPlain = (decided as? Frame.Binary)?.let { channel.open(it.readBytes()) }
                val ready = readyPlain?.let { decodeMessage(it.decodeToString()) }
                if (ready !is Ready) throw HandshakeException("protocol", "Invalid confirmation frame")

                onPaired(key)
                val myReady = ConnectProtocol.json.encodeToString(ConnectMessage.serializer(), Ready(own.name))
                    .toByteArray(Charsets.UTF_8)
                ws.send(Frame.Binary(true, channel.seal(myReady)))
                return ConnectLink(ws, channel, greeting.hello, scope, onMessage, onClosed)
            } catch (t: Throwable) {
                runCatching { ws.close() }
                if (t is HandshakeException) throw t
                throw HandshakeException("failed", t.message ?: "pairing failed")
            }
        }
    }
}
