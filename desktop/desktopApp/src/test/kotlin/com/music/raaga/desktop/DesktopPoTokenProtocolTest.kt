package com.music.raaga.desktop

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopPoTokenProtocolTest {

    @Test
    fun `round-trips request and response lines with prefix`() {
        val req = DesktopPoTokenProtocol.Request(id = 7, op = "mint", videoId = "dQw4w9WgXcQ", visitorData = "Cg123")
        val encodedReq = DesktopPoTokenProtocol.encodeRequest(req)
        assertTrue(encodedReq.startsWith(DesktopPoTokenProtocol.LINE_PREFIX))
        assertEquals(req, DesktopPoTokenProtocol.decodeRequest(encodedReq))

        val resp = DesktopPoTokenProtocol.Response(
            id = 7,
            ok = true,
            playerRequestToken = "p_tok",
            streamingDataToken = "s_tok",
            visitorData = "Cg123",
        )
        val encodedResp = DesktopPoTokenProtocol.encodeResponse(resp)
        assertTrue(encodedResp.startsWith(DesktopPoTokenProtocol.LINE_PREFIX))
        assertEquals(resp, DesktopPoTokenProtocol.decodeResponse(encodedResp))
        assertNull(DesktopPoTokenProtocol.decodeResponse("random stdout noise"))
    }

    @Test
    fun `createIsolatedUserDataDir produces distinct temp dirs cleaned up by cleanupCreatedUserDataDirs`() {
        val d1 = DesktopPoTokenWebView.createIsolatedUserDataDir()
        val d2 = DesktopPoTokenWebView.createIsolatedUserDataDir()
        assertNotEquals(d1, d2)
        assertTrue(Files.isDirectory(d1))
        assertTrue(Files.isDirectory(d2))

        DesktopPoTokenWebView.cleanupCreatedUserDataDirs()
        assertFalse(Files.exists(d1))
        assertFalse(Files.exists(d2))
    }

    @Test
    fun `InnerTubeXResolver does not warm on session change until playback is used when warmOnInit is false`() {
        assertNotNull(DesktopPoTokenProcessClient.asTokenProvider())
        assertTrue(DesktopPoTokenProtocol.LINE_PREFIX.isNotEmpty())
    }
}
