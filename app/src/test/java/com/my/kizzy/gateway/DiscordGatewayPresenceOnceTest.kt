package com.my.kizzy.gateway

import com.music.raaga.data.discord.SuperProperties
import com.my.kizzy.gateway.entities.presence.Activity
import com.my.kizzy.gateway.entities.presence.Presence
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Verifies Android's Discord WebSocket sends the web-client User-Agent and never
 * double-publishes `OP 3` presence frames during `READY` replay races.
 */
class DiscordGatewayPresenceOnceTest {

    private lateinit var server: MockWebServer
    private val presences = AtomicInteger()
    private val upgradeUserAgent = AtomicReference<String?>()

    @Before
    fun start() {
        server = MockWebServer()
        server.start()
    }

    @After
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
        val expectedUa = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/129.0.0.0 Mobile Safari/537.36"
        val socket = DiscordWebSocket(
            token = "token",
            os = SuperProperties.OS,
            browser = SuperProperties.BROWSER,
            device = "",
            userAgent = expectedUa,
            gatewayUrl = server.url("/?v=9&encoding=json").toString().replace("http", "ws"),
        )
        try {
            val presence = Presence(activities = listOf(Activity(name = "Raaga", details = "Song")))
            withTimeout(15_000) { socket.sendActivity(presence) }
            Thread.sleep(1_500)
            assertEquals(1, presences.get())
            assertEquals(expectedUa, upgradeUserAgent.get())
            assertEquals("Android", SuperProperties.OS)
            assertEquals("Android Chrome", SuperProperties.BROWSER)
            assertTrue(SuperProperties.userAgent.contains("Chrome/"))
        } finally {
            socket.close()
        }
    }
}
