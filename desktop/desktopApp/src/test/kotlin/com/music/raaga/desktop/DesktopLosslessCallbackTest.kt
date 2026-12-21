package com.music.raaga.desktop

import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopLosslessCallbackTest {

    @Test
    fun `rejects missing or mismatched loopback token`() {
        var received: String? = null
        val (status, _) = DesktopLossless.handleCallbackRequest(
            origin = "http://127.0.0.1:12345",
            rawPath = "/grant",
            rawQuery = "t=wrong&grant=gr_secret",
            token = "expected",
            label = "Tidal",
            challenge = "https://api.zarz.moe/v2/challenge?id=1",
            onGrant = { received = it },
        )
        assertEquals(404, status)
        assertNull(received)
    }

    @Test
    fun `accepts postMessage grant relay and serves verify page`() {
        var received: String? = null
        val (pageStatus, pageBody) = DesktopLossless.handleCallbackRequest(
            origin = "http://127.0.0.1:12345",
            rawPath = "/",
            rawQuery = "t=tok123",
            token = "tok123",
            label = "Tidal",
            challenge = "https://api.zarz.moe/v2/challenge?id=abc",
            onGrant = { received = it },
        )
        assertEquals(200, pageStatus)
        assertTrue(pageBody.contains("https://api.zarz.moe/v2/challenge?id=abc"))
        assertNull(received)

        val (grantStatus, grantBody) = DesktopLossless.handleCallbackRequest(
            origin = "http://127.0.0.1:12345",
            rawPath = "/grant",
            rawQuery = "t=tok123&grant=gr_postmsg_42",
            token = "tok123",
            label = "Tidal",
            challenge = "https://api.zarz.moe/v2/challenge?id=abc",
            onGrant = { received = it },
        )
        assertEquals(200, grantStatus)
        assertEquals("ok", grantBody)
        assertEquals("gr_postmsg_42", received)
    }

    @Test
    fun `accepts direct session-grant redirect callback and rejects invalid grants`() {
        var received: String? = null
        val (badStatus, _) = DesktopLossless.handleCallbackRequest(
            origin = "http://127.0.0.1:12345",
            rawPath = "/session-grant/tok123",
            rawQuery = "grant=invalid",
            token = "tok123",
            label = "Qobuz",
            challenge = "https://api.zarz.moe/v2/challenge?id=abc",
            onGrant = { received = it },
        )
        assertEquals(400, badStatus)
        assertNull(received)

        val (okStatus, okBody) = DesktopLossless.handleCallbackRequest(
            origin = "http://127.0.0.1:12345",
            rawPath = "/session-grant/tok123",
            rawQuery = "grant=gr_redirect_99",
            token = "tok123",
            label = "Qobuz",
            challenge = "https://api.zarz.moe/v2/challenge?id=abc",
            onGrant = { received = it },
        )
        assertEquals(200, okStatus)
        assertTrue(okBody.contains("Qobuz is verified"))
        assertEquals("gr_redirect_99", received)
    }

    @Test
    fun `jdk httpserver loopback binding is available`() {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        try {
            assertTrue(server.address.port > 0)
        } finally {
            server.stop(0)
        }
    }
}
