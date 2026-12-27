package com.music.raaga.desktop

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopListenTogetherTest {

    @Test
    fun `server address is canonicalized before it is persisted`() {
        assertEquals(
            "https://party.example.com/base",
            DesktopListenTogether.normalizeServerUrl(" PARTY.Example.com/base/ ").getOrThrow(),
        )
        assertEquals("", DesktopListenTogether.normalizeServerUrl("  ").getOrThrow())
    }

    @Test
    fun `unsafe or ambiguous server addresses are rejected`() {
        listOf(
            "ftp://party.example.com",
            "https://user:pass@party.example.com",
            "https://party.example.com?secret=yes",
            "https://party.example.com/#fragment",
            "https://party.example.com/a/../b",
            "party example.com",
            "https://party.example.com:99999",
        ).forEach { address ->
            assertTrue(
                DesktopListenTogether.normalizeServerUrl(address).isFailure,
                "$address should not be accepted",
            )
        }
    }

    @Test
    fun `default server pool uses Cloudflare Worker primary and live Render backups`() {
        assertFalse(
            DesktopListenTogether.defaultServers.any { it.contains("raagax-qdfh.onrender.com", ignoreCase = true) },
            "Suspended raagax-qdfh.onrender.com must not be in defaultServers",
        )
        assertEquals(
            "https://raaga-jam.padalalmrreddy.workers.dev",
            DesktopListenTogether.DEFAULT_SERVER,
        )
        assertTrue(DesktopListenTogether.defaultServers.contains("https://raagax-y8jx.onrender.com"))
        assertTrue(DesktopListenTogether.defaultServers.contains("https://raagax.onrender.com"))

        val customPool = DesktopListenTogether.buildDefaultServerPool(
            configuredPrimary = " https://primary.example.com/ ",
            configuredBackups = "https://backup1.example.com, https://primary.example.com, https://backup2.example.com",
        )
        assertEquals(
            listOf("https://primary.example.com", "https://backup1.example.com", "https://backup2.example.com"),
            customPool,
        )
    }

    @Test
    fun `pool resolution fails over cleanly across primary and backup servers`() = runBlocking {
        val pool = listOf("https://primary.example.com", "https://backup.example.com")

        // 1. Primary down (e.g. 503 suspended), backup healthy -> promotes backup without isFallback banner
        val backupWin = DesktopListenTogether.resolveServerPoolConnection(
            customServer = "",
            pool = pool,
        ) { server, _ ->
            (server == "https://backup.example.com") to 85L
        }
        assertEquals("https://backup.example.com", backupWin.resolvedServer)
        assertEquals(DesktopListenTogether.Health.ONLINE, backupWin.health)
        assertFalse(backupWin.isFallback)
        assertEquals(85L, backupWin.latencyMs)

        // 2. Custom offline AND primary down, backup healthy -> falls back to backup with isFallback = true
        val customFallback = DesktopListenTogether.resolveServerPoolConnection(
            customServer = "https://custom.example.com",
            pool = pool,
        ) { server, _ ->
            (server == "https://backup.example.com") to 110L
        }
        assertEquals("https://backup.example.com", customFallback.resolvedServer)
        assertEquals(DesktopListenTogether.Health.ONLINE, customFallback.health)
        assertTrue(customFallback.isFallback)

        // 3. 503 service unavailable triggers party create fallback
        assertTrue(
            DesktopListenTogether.isEligibleForFallback(
                DesktopListenTogether.PartyException("http_503", "Server unavailable", 503),
            ),
        )
    }
}
