package com.music.raaga.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSessionAuthorizationTest {

    @Test
    fun `own app and system media controllers are allowed`() {
        assertTrue(isControllerAllowed("com.music.raaga", "com.music.raaga", false, false, false))
        assertTrue(isControllerAllowed("com.android.systemui", "com.music.raaga", false, false, false))
        assertTrue(isControllerAllowed("com.google.android.projection.gearhead", "com.music.raaga", false, false, false))
        assertTrue(isControllerAllowed("com.google.android.wearable.app", "com.music.raaga", false, false, false))
    }

    @Test
    fun `automotive and trusted controllers keep working`() {
        assertTrue(isControllerAllowed("vendor.car", "com.music.raaga", false, true, false))
        assertTrue(isControllerAllowed("vendor.companion", "com.music.raaga", false, false, true))
        assertTrue(isControllerAllowed("vendor.trusted", "com.music.raaga", true, false, false))
    }

    @Test
    fun `arbitrary third-party apps are rejected`() {
        assertFalse(isControllerAllowed("com.evil.playerhijack", "com.music.raaga", false, false, false))
    }
}
