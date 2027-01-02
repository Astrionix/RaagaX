package com.music.raaga.connect

import com.music.raaga.data.connect.ConnectProtocol
import com.music.raaga.data.connect.ConnectTrack
import com.music.raaga.data.connect.State
import com.music.raaga.data.connect.computeRemotePositionMs
import com.music.raaga.data.connect.formatCloudPairQr
import com.music.raaga.data.connect.isPortAvailable
import com.music.raaga.data.connect.isStaleSeekState
import com.music.raaga.data.connect.parseCloudPairCodeInput
import com.music.raaga.data.connect.resolveCloudServerUrls
import com.music.raaga.data.connect.selectPreferredLanIpv4
import com.music.raaga.data.connect.shouldClearSpeakerLoading
import com.music.raaga.data.connect.shouldYieldToController
import com.music.raaga.data.connect.startConnectServer
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList

class LanConnectPortTest {
    @Test
    fun `isPortAvailable detects occupied port and ephemeral zero`() {
        assertTrue(isPortAvailable(0, "127.0.0.1"))
        ServerSocket().use { holder ->
            holder.bind(InetSocketAddress("127.0.0.1", 0))
            val occupied = holder.localPort
            assertFalse(isPortAvailable(occupied, "127.0.0.1"))
        }
    }

    @Test
    fun `startConnectServer skips occupied port via probe and resolves fallback port`() = runBlocking {
        ServerSocket().use { holder ->
            holder.bind(InetSocketAddress("127.0.0.1", 0))
            val occupied = holder.localPort
            val errors = CopyOnWriteArrayList<String>()
            val started = startConnectServer(
                candidates = listOf(occupied, 0),
                host = "127.0.0.1",
                probe = true,
                onError = { msg, _ -> errors += msg },
            ) {}
            assertNotNull(started)
            val (server, job) = started!!
            try {
                val bound = server.engine.resolvedConnectors().first().port
                assertTrue("Expected non-zero fallback port, got $bound", bound > 0)
                assertNotEquals(occupied, bound)
                assertTrue(errors.any { it.contains(occupied.toString()) })
            } finally {
                server.stop(0, 500)
                job.cancel()
            }
        }
    }

    @Test
    fun `startConnectServer contains CIO bind failure without uncaught thread exception`() = runBlocking {
        val uncaught = CopyOnWriteArrayList<Throwable>()
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, err -> uncaught += err }
        try {
            ServerSocket().use { holder ->
                holder.bind(InetSocketAddress("127.0.0.1", 0))
                val occupied = holder.localPort
                val errors = CopyOnWriteArrayList<String>()
                val started = startConnectServer(
                    candidates = listOf(occupied, 0),
                    host = "127.0.0.1",
                    probe = false,
                    onError = { msg, _ -> errors += msg },
                ) {}
                assertNotNull(started)
                val (server, job) = started!!
                try {
                    delay(200)
                    val bound = server.engine.resolvedConnectors().first().port
                    assertTrue("Expected non-zero fallback port, got $bound", bound > 0)
                    assertNotEquals(occupied, bound)
                    assertTrue(errors.any { it.contains(occupied.toString()) })
                    assertEquals(emptyList<Throwable>(), uncaught)
                } finally {
                    server.stop(0, 500)
                    job.cancel()
                }
            }
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previousHandler)
        }
    }

    @Test
    fun `selectPreferredLanIpv4 prefers Wi-Fi and hotspot interfaces over cellular or VPN`() {
        val mixed = listOf(
            "rmnet_data0" to "10.128.44.12",
            "tun0" to "10.8.0.2",
            "wlan0" to "192.168.29.29",
        )
        assertEquals("192.168.29.29", selectPreferredLanIpv4(mixed))

        val hotspotVsCellular = listOf(
            "ccmni1" to "100.64.10.2",
            "ap0" to "192.168.43.1",
        )
        assertEquals("192.168.43.1", selectPreferredLanIpv4(hotspotVsCellular))

        val loopbackAndLinkLocal = listOf(
            "lo" to "127.0.0.1",
            "wlan0" to "169.254.12.34",
            "rndis0" to "192.168.42.129",
        )
        assertEquals("192.168.42.129", selectPreferredLanIpv4(loopbackAndLinkLocal))
    }

    @Test
    fun `computeRemotePositionMs extrapolates smoothly during playing ticks and stops when paused or buffering`() {
        val track = ConnectTrack(id = "dQw4w9WgXcQ", title = "Song", artist = "Artist")
        val playingState = State(
            active = true,
            playing = true,
            buffering = false,
            track = track,
            positionMs = 10_000L,
            durationMs = 20_000L,
            rate = 1f,
        )
        assertEquals(
            13_400L,
            computeRemotePositionMs(
                state = playingState,
                statusAtMs = 1_000L,
                nowMs = 4_400L,
                speakerLoading = false,
                requestedPositionMs = 0L,
                requestedAtMs = 0L,
            ),
        )
        assertEquals(
            20_000L,
            computeRemotePositionMs(
                state = playingState,
                statusAtMs = 1_000L,
                nowMs = 15_000L,
                speakerLoading = false,
                requestedPositionMs = 0L,
                requestedAtMs = 0L,
            ),
        )
        assertEquals(
            10_000L,
            computeRemotePositionMs(
                state = playingState.copy(playing = false),
                statusAtMs = 1_000L,
                nowMs = 8_000L,
                speakerLoading = false,
                requestedPositionMs = 0L,
                requestedAtMs = 0L,
            ),
        )
        assertEquals(
            10_000L,
            computeRemotePositionMs(
                state = playingState.copy(buffering = true),
                statusAtMs = 1_000L,
                nowMs = 8_000L,
                speakerLoading = false,
                requestedPositionMs = 0L,
                requestedAtMs = 0L,
            ),
        )
    }

    @Test
    fun `stale pre-seek State packets are ignored inside grace window and stuck speakerLoading clears`() {
        val track = ConnectTrack(id = "track-a", title = "Song", artist = "Artist")
        assertTrue(
            isStaleSeekState(
                incoming = State(active = true, playing = true, track = track, positionMs = 12_000L),
                pendingTargetMs = 95_000L,
                pendingTrackId = "track-a",
                requestedAtMs = 1_000L,
                nowMs = 1_200L,
            ),
        )
        assertFalse(
            isStaleSeekState(
                incoming = State(active = true, playing = true, track = track, positionMs = 95_120L),
                pendingTargetMs = 95_000L,
                pendingTrackId = "track-a",
                requestedAtMs = 1_000L,
                nowMs = 1_200L,
            ),
        )
        assertTrue(
            shouldClearSpeakerLoading(
                incomingTrackId = "other-track",
                sentList = listOf("expected-track"),
                sentIdx = 0,
                nowMs = 1_500L,
                requestedAtMs = 1_000L,
                state = State(active = true, playing = true, track = track.copy(id = "other-track"), positionMs = 1_200L),
            ),
        )
    }

    @Test
    fun `cloud helpers handle controller handoff, QR code parsing, and failover server resolution`() {
        assertFalse(shouldYieldToController(null, "self-id"))
        assertFalse(shouldYieldToController("", "self-id"))
        assertFalse(shouldYieldToController("self-id", "self-id"))
        assertTrue(shouldYieldToController("mobile-b", "mobile-a"))

        assertEquals("raaga://connect?code=123456", formatCloudPairQr("123-456"))
        assertEquals("123456", parseCloudPairCodeInput("raaga://connect?code=123456"))
        assertEquals("654321", parseCloudPairCodeInput("654 - 321"))
        assertEquals(null, parseCloudPairCodeInput("12345"))

        assertEquals(
            listOf("https://custom.example.com"),
            resolveCloudServerUrls("custom.example.com/"),
        )
        assertEquals(
            listOf("https://custom.example.com", "https://backup.example.com", ConnectProtocol.CLOUD_DEFAULT_SERVER),
            resolveCloudServerUrls(
                primaryRaw = "custom.example.com/",
                backupRawCsv = "https://backup.example.com/, custom.example.com",
                includeDefaultFallback = true,
            ),
        )
    }
}
