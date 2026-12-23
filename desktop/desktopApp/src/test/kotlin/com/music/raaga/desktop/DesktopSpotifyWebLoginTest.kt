package com.music.raaga.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopSpotifyWebLoginTest {

    @Test
    fun parseTokenPayloadRejectsAnonymousByDefault() {
        val payload = """
            {"accessToken":"anon-tok","accessTokenExpirationTimestampMs":9999999999999,"isAnonymous":true,"clientId":"cid"}
        """.trimIndent()
        assertNull(DesktopSpotifyWebLogin.parseTokenPayload(payload, allowAnonymous = false, nowMs = 1000L))
        assertNotNull(DesktopSpotifyWebLogin.parseTokenPayload(payload, allowAnonymous = true, nowMs = 1000L))
    }

    @Test
    fun parseTokenPayloadExtractsLoggedInTokenAndClientId() {
        val payload = """
            {"accessToken":"real-tok","accessTokenExpirationTimestampMs":9999999999999,"isAnonymous":false,"clientId":"abc123"}
        """.trimIndent()
        val parsed = DesktopSpotifyWebLogin.parseTokenPayload(payload, nowMs = 1000L)
        assertNotNull(parsed)
        assertEquals("real-tok", parsed?.accessToken)
        assertEquals(9999999999999L, parsed?.expiresAtMs)
        assertEquals("abc123", parsed?.clientId)
    }

    @Test
    fun extractSpDcReadsCookieHeader() {
        val headers = mapOf("Cookie" to listOf("sp_t=foo; sp_dc=sample-cookie-value; sp_landing=bar"))
        assertEquals("sample-cookie-value", DesktopSpotifyWebLogin.extractSpDcFromCookieHeaders(headers))
    }

    @Test
    fun hostAllowlistPermitsSpotifyAndBlocksOthers() {
        assertTrue(DesktopSpotifyWebLogin.isAllowedLoginUrl("https://accounts.spotify.com/login"))
        assertTrue(DesktopSpotifyWebLogin.isAllowedLoginUrl("https://open.spotify.com/"))
        assertTrue(DesktopSpotifyWebLogin.isAllowedLoginUrl("https://accounts.google.com/o/oauth2/auth"))
        assertTrue(DesktopSpotifyWebLogin.isAllowedLoginUrl("https://accounts.spotifycdn.com/login"))
        assertTrue(DesktopSpotifyWebLogin.isAllowedLoginUrl("https://www.recaptcha.net/recaptcha/api2/anchor"))
        assertFalse(DesktopSpotifyWebLogin.isAllowedLoginUrl("http://open.spotify.com/"))
        assertFalse(DesktopSpotifyWebLogin.isAllowedLoginUrl("https://evil.example.com/spotify.com"))
    }

    @Test
    fun helperProtocolRoundTripsRequestsAndResponses() {
        val loginLine = DesktopSpotifyHelperProtocol.encodeRequest(
            DesktopSpotifyHelperProtocol.Request(op = "login"),
        )
        val decodedLogin = DesktopSpotifyHelperProtocol.decodeRequest(loginLine)
        assertEquals("login", decodedLogin?.op)

        val harvestLine = DesktopSpotifyHelperProtocol.encodeRequest(
            DesktopSpotifyHelperProtocol.Request(op = "harvest", spDc = "sample-cookie", timeoutMs = 15_000L),
        )
        val decodedHarvest = DesktopSpotifyHelperProtocol.decodeRequest(harvestLine)
        assertEquals("harvest", decodedHarvest?.op)
        assertEquals("sample-cookie", decodedHarvest?.spDc)
        assertEquals(15_000L, decodedHarvest?.timeoutMs)

        val respLine = DesktopSpotifyHelperProtocol.encodeResponse(
            DesktopSpotifyHelperProtocol.Response(
                ok = true,
                spDc = "sample-cookie",
                accessToken = "sample-token",
                expiresAtMs = 99999L,
                clientId = "cid",
                clientToken = "ct",
            ),
        )
        val decodedResp = DesktopSpotifyHelperProtocol.decodeResponse(respLine)
        assertEquals(true, decodedResp?.ok)
        assertEquals("sample-cookie", decodedResp?.spDc)
        assertEquals("sample-token", decodedResp?.accessToken)
        assertEquals(99999L, decodedResp?.expiresAtMs)
        assertEquals("cid", decodedResp?.clientId)
        assertEquals("ct", decodedResp?.clientToken)

        assertNull(DesktopSpotifyHelperProtocol.decodeResponse("WARNING: stray stdout noise"))
        assertNull(DesktopSpotifyHelperProtocol.decodeRequest("not-a-protocol-line"))
    }

    @Test
    fun tokenBridgeCapturesValidBearerAndClientTokenOnSpotifyOriginOnly() {
        val fakeBearer = "BQ" + "a".repeat(120)
        val fakeCt = "AA" + "b".repeat(100)
        var captured: Pair<String, String?>? = null
        var url = "https://open.spotify.com/"
        val bridge = DesktopSpotifyWebLogin.TokenBridge(
            allowAnonymous = false,
            pageUrl = { url },
            onHeaderToken = { b, ct -> captured = b to ct },
            onToken = {},
        )
        bridge.onRequestAuth("Bearer short", fakeCt)
        assertNull(captured)

        url = "https://evil.example.com/"
        bridge.onRequestAuth("Bearer $fakeBearer", fakeCt)
        assertNull(captured)

        url = "https://open.spotify.com/"
        bridge.onRequestAuth("Bearer $fakeBearer", fakeCt)
        assertEquals(fakeBearer, captured?.first)
        assertEquals(fakeCt, captured?.second)
    }
}
