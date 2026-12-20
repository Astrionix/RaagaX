package com.music.raaga.connect

import com.music.raaga.data.connect.isPortAvailable
import com.music.raaga.data.connect.selectPreferredLanIpv4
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
}
