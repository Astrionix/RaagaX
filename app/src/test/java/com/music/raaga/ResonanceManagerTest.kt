package com.music.raaga.data.scrobbling

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResonanceManagerTest {

    @Test
    fun normalizesServerUrlsSafely() {
        assertEquals("https://music.example.com", ResonanceManager.normalizeServer("music.example.com/"))
        assertEquals("http://192.168.1.5:8080", ResonanceManager.normalizeServer("http://192.168.1.5:8080/"))
        assertEquals("", ResonanceManager.normalizeServer("ftp://bad.host"))
        assertEquals("", ResonanceManager.normalizeServer("https://bad.host/path"))
        assertEquals("", ResonanceManager.normalizeServer("  "))
    }

    @Test
    fun buildsEncodedEndpointsAndThreshold() {
        assertEquals(
            "https://music.example.com/api/v1/users/alice+smith/listens",
            ResonanceManager.listensUrl("https://music.example.com", "alice smith"),
        )
        assertEquals(120_000L, ResonanceManager.thresholdMs(240_000L, 50))
        assertEquals(-1L, ResonanceManager.thresholdMs(0L, 50))
        assertTrue(ResonanceManager.isConfigured("music.example.com", "alice", "key"))
        assertFalse(ResonanceManager.isConfigured("music.example.com", "alice", ""))
    }
}
