package com.music.raaga.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress

class YouTubeAddressFamilyTest {
    private var now = 1_000_000L
    private var saved: String? = null
    private var network = "home"
    private val clock = MonotonicClock.nowMs

    private val store = object : YouTubeAddressFamily.Store {
        override fun read(): String? = saved
        override fun write(value: String) { saved = value }
    }

    private val v4 = InetAddress.getByName("142.250.0.1")
    private val v6 = InetAddress.getByName("2607:f8b0::1")

    @Before
    fun setUp() {
        YouTubeAddressFamily.reset()
        MonotonicClock.nowMs = { now }
        YouTubeAddressFamily.install(store)
        YouTubeAddressFamily.networkKey = { network }
    }

    @After
    fun tearDown() {
        YouTubeAddressFamily.reset()
        MonotonicClock.nowMs = clock
    }

    @Test
    fun trialPinsNetworkAndPlayedLinkPersists() {
        assertFalse(YouTubeAddressFamily.ipv4Only())
        val trial = requireNotNull(YouTubeAddressFamily.beginTrial())
        assertTrue(YouTubeAddressFamily.ipv4Only())
        assertNull(saved)

        YouTubeAddressFamily.endTrial(trial, played = true)
        assertEquals("home", saved)

        YouTubeAddressFamily.reset()
        YouTubeAddressFamily.install(store)
        YouTubeAddressFamily.networkKey = { network }
        assertTrue(YouTubeAddressFamily.ipv4Only())
        assertNull(YouTubeAddressFamily.beginTrial())
    }

    @Test
    fun refusedOverIpv4UnpinsAndWaitsForCooldown() {
        val trial = requireNotNull(YouTubeAddressFamily.beginTrial())
        YouTubeAddressFamily.endTrial(trial, played = false)
        assertFalse(YouTubeAddressFamily.ipv4Only())
        assertNull(saved)

        now += 60_000
        assertNull(YouTubeAddressFamily.beginTrial())
        now += 30 * 60 * 1000L
        assertNotNull(YouTubeAddressFamily.beginTrial())
    }

    @Test
    fun onlyYouTubeHostsDropIpv6WhenIpv4Present() {
        val both = listOf(v6, v4)
        assertEquals(both, YouTubeAddressFamily.addressesFor("rr3---sn-abc.googlevideo.com", both))

        YouTubeAddressFamily.endTrial(requireNotNull(YouTubeAddressFamily.beginTrial()), played = true)
        assertEquals(listOf(v4), YouTubeAddressFamily.addressesFor("rr3---sn-abc.googlevideo.com", both))
        assertEquals(listOf(v4), YouTubeAddressFamily.addressesFor("youtubei.googleapis.com", both))
        assertEquals(listOf(v4), YouTubeAddressFamily.addressesFor("music.youtube.com", both))
        assertEquals(both, YouTubeAddressFamily.addressesFor("lrclib.net", both))
        assertEquals(both, YouTubeAddressFamily.addressesFor("notyoutube.com", both))
        assertEquals(listOf(v6), YouTubeAddressFamily.addressesFor("music.youtube.com", listOf(v6)))
    }
}
