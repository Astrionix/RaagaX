package com.music.raaga.data

import java.net.InetAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class YouTubeAddressFamilyAndVisitorTest {

    @AfterTest
    fun tearDown() {
        YouTubeAddressFamily.reset()
    }

    @Test
    fun trialPromotesNetworkToIpv4AndFiltersYoutubeAddresses() {
        var persisted: String? = null
        YouTubeAddressFamily.install(object : YouTubeAddressFamily.Store {
            override fun read(): String? = persisted
            override fun write(value: String) {
                persisted = value
            }
        })
        YouTubeAddressFamily.networkKey = { "wlan0:192.168.1.50/24" }

        assertFalse(YouTubeAddressFamily.ipv4Only())
        val key = YouTubeAddressFamily.beginTrial()
        assertNotNull(key)
        assertTrue(YouTubeAddressFamily.ipv4Only())

        val v6 = InetAddress.getByName("2607:f8b0:4005:80b::200e")
        val v4 = InetAddress.getByName("142.250.190.46")
        assertEquals(listOf(v4), YouTubeAddressFamily.addressesFor("rr1---sn.googlevideo.com", listOf(v6, v4)))
        assertEquals(listOf(v6, v4), YouTubeAddressFamily.addressesFor("api.spotify.com", listOf(v6, v4)))

        YouTubeAddressFamily.endTrial(key, played = true)
        assertTrue(YouTubeAddressFamily.ipv4Only())
        assertTrue(persisted.orEmpty().contains("wlan0:192.168.1.50/24"))
    }

    @Test
    fun failedTrialRevertsAndCoolsDown() {
        YouTubeAddressFamily.install(object : YouTubeAddressFamily.Store {
            override fun read(): String? = null
            override fun write(value: String) = Unit
        })
        YouTubeAddressFamily.networkKey = { "eth0:10.0.0.2/24" }

        val key = YouTubeAddressFamily.beginTrial()
        assertNotNull(key)
        YouTubeAddressFamily.endTrial(key, played = false)
        assertFalse(YouTubeAddressFamily.ipv4Only())
        assertNull(YouTubeAddressFamily.beginTrial())
    }
}
