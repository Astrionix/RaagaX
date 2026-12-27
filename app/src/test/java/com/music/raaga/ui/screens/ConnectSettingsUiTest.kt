package com.music.raaga.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectSettingsUiTest {

    @Test
    fun `resolveConnectVisibleName prefers trimmed configured name then fallback`() {
        assertEquals("Pixel 9 Pro", resolveConnectVisibleName("  Pixel 9 Pro  ", "Fallback"))
        assertEquals("OnePlus 15", resolveConnectVisibleName("   ", "OnePlus 15"))
        assertEquals("This phone", resolveConnectVisibleName("", ""))
    }

    @Test
    fun `formatConnectHeroSubtitle summarizes visibility and active connection`() {
        assertEquals(
            "Connected to Gaming PC",
            formatConnectHeroSubtitle(
                enabled = true,
                visibleName = "Galaxy A33",
                addressHint = "192.168.1.24:47232",
                activeRemoteName = "Gaming PC",
                connectedPeerCount = 1,
            ),
        )
        assertEquals(
            "Turned off",
            formatConnectHeroSubtitle(
                enabled = false,
                visibleName = "Galaxy A33",
                addressHint = null,
                activeRemoteName = null,
                connectedPeerCount = 0,
            ),
        )
        assertEquals(
            "2 devices connected · Visible as Galaxy A33",
            formatConnectHeroSubtitle(
                enabled = true,
                visibleName = "Galaxy A33",
                addressHint = "192.168.1.24:47232",
                activeRemoteName = null,
                connectedPeerCount = 2,
            ),
        )
        assertEquals(
            "Visible as Galaxy A33 · 192.168.1.24:47232",
            formatConnectHeroSubtitle(
                enabled = true,
                visibleName = "Galaxy A33",
                addressHint = "192.168.1.24:47232",
                activeRemoteName = null,
                connectedPeerCount = 0,
            ),
        )
        assertEquals(
            "Visible as Galaxy A33",
            formatConnectHeroSubtitle(
                enabled = true,
                visibleName = "Galaxy A33",
                addressHint = null,
                activeRemoteName = null,
                connectedPeerCount = 0,
            ),
        )
    }

    @Test
    fun `formatConnectToPcSubtitle covers active, disabled, connected, and listening states`() {
        assertEquals(
            "Connected to Gaming PC",
            formatConnectToPcSubtitle(
                enabled = true,
                addressHint = "192.168.1.24:47232",
                activeRemoteName = "Gaming PC",
                connectedPeerCount = 1,
            ),
        )
        assertEquals(
            "Turned off",
            formatConnectToPcSubtitle(
                enabled = false,
                addressHint = null,
                activeRemoteName = null,
                connectedPeerCount = 0,
            ),
        )
        assertEquals(
            "1 device connected · 192.168.1.24:47232",
            formatConnectToPcSubtitle(
                enabled = true,
                addressHint = "192.168.1.24:47232",
                activeRemoteName = null,
                connectedPeerCount = 1,
            ),
        )
        assertEquals(
            "2 devices connected",
            formatConnectToPcSubtitle(
                enabled = true,
                addressHint = null,
                activeRemoteName = null,
                connectedPeerCount = 2,
            ),
        )
        assertEquals(
            "Listening at 192.168.1.24:47232",
            formatConnectToPcSubtitle(
                enabled = true,
                addressHint = "192.168.1.24:47232",
                activeRemoteName = null,
                connectedPeerCount = 0,
            ),
        )
        assertEquals(
            "Listening on LAN",
            formatConnectToPcSubtitle(
                enabled = true,
                addressHint = null,
                activeRemoteName = null,
                connectedPeerCount = 0,
            ),
        )
    }

    @Test
    fun `formatPairedDeviceStatus reflects active, online playing, online idle, and offline`() {
        assertEquals(
            "Playing here · Remote active",
            formatPairedDeviceStatus(isActive = true, peerPlayingTitle = "Duvet", isOnline = true),
        )
        assertEquals(
            "Playing Duvet · Tap to control",
            formatPairedDeviceStatus(isActive = false, peerPlayingTitle = "Duvet", isOnline = true),
        )
        assertEquals(
            "Online on LAN · Tap to open",
            formatPairedDeviceStatus(isActive = false, peerPlayingTitle = null, isOnline = true),
        )
        assertEquals(
            "Not on this network",
            formatPairedDeviceStatus(isActive = false, peerPlayingTitle = "Duvet", isOnline = false),
        )
    }
}
