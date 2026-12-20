package com.music.raaga.connect

import com.music.raaga.data.connect.isPortAvailable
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
}
