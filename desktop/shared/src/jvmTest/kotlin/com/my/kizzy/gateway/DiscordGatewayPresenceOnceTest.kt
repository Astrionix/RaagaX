package com.my.kizzy.gateway

import com.my.kizzy.gateway.entities.presence.Activity
import com.my.kizzy.gateway.entities.presence.Presence
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Verifies two guarantees on the shared Kizzy Discord gateway:
 * 1. A push waiting for a session and the replay triggered by `READY` only publish
 *    a single `OP 3` presence frame.
 * 2. The configured `User-Agent` header is sent on the WebSocket upgrade request.
 */
class DiscordGatewayPresenceOnceTest {

    private lateinit var server: MockWebServer
    private val presences = AtomicInteger()
    private val upgradeUserAgent = AtomicReference<String?>()

    @BeforeTest
    fun start() {
        server = MockWebServer()
        server.start()
    }

    @AfterTest
    fun stop() = server.shutdown()

    private fun gateway() = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            upgradeUserAgent.set(response.request.header("User-Agent"))
            webSocket.send("""{"op":10,"d":{"heartbeat_interval":41250}}""")
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            when {
                text.contains("\"op\":1,") -> webSocket.send("""{"op":11}""")
                text.contains("\"op\":2,") -> webSocket.send(
                    """{"op":0,"t":"READY","s":1,"d":{"session_id":"s","resume_gateway_url":"ws://${server.hostName}:${server.port}"}}""",
                )
                text.contains("\"op\":3,") -> presences.incrementAndGet()
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(code, null)
        }
    }

    @Test
    fun presenceWaitingForSessionIsPublishedOnceAndCarriesCustomUserAgent(): Unit = runBlocking {
        server.enqueue(MockResponse().withWebSocketUpgrade(gateway()))
        val expectedUa = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) discord/0.0.83 Chrome/120.0.0.0 Safari/537.36"
        val socket = DiscordWebSocket(
            token = "token",
            os = "Windows",
            browser = "Discord Client",
            device = "desktop",
            userAgent = expectedUa,
            gatewayUrl = server.url("/?v=9&encoding=json").toString().replace("http", "ws"),
        )
        try {
            val presence = Presence(activities = listOf(Activity(name = "Raaga", details = "Song")))
            withTimeout(15_000) { socket.sendActivity(presence) }
            Thread.sleep(1_500)
            assertEquals(1, presences.get())
            assertEquals(expectedUa, upgradeUserAgent.get())
        } finally {
            socket.close()
        }
    }
}
