package com.music.raaga.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopSettingsEnhancementsTest {

    @Test
    fun `pane history supports open back forward and branch truncation`() {
        val history = SettingsPaneHistory("ACCOUNT")
        assertFalse(history.canBack)
        assertFalse(history.canForward)

        history.open("APPEARANCE")
        history.open("PLAYBACK")
        assertEquals("PLAYBACK", history.current)
        assertTrue(history.canBack)

        assertEquals("APPEARANCE", history.back())
        assertTrue(history.canForward)
        assertEquals("PLAYBACK", history.forward())
        assertFalse(history.canForward)

        history.back()
        history.open("LYRICS")
        assertEquals("LYRICS", history.current)
        assertFalse(history.canForward)
        assertEquals("APPEARANCE", history.back())
    }

    @Test
    fun `section key maps all desktop settings group titles cleanly`() {
        assertEquals("PLAYBACK", sectionKeyForGroupTitle("Playback"))
        assertEquals("LYRICS", sectionKeyForGroupTitle("Lyrics"))
        assertEquals("AUDIO_QUALITY", sectionKeyForGroupTitle("Audio quality"))
        assertEquals("AUDIO_OUTPUT", sectionKeyForGroupTitle("Audio output"))
        assertEquals("SOURCES", sectionKeyForGroupTitle("Sources · tried in this order"))
        assertEquals("ACCOUNT", sectionKeyForGroupTitle("Discord Rich Presence"))
        assertEquals("MISCELLANEOUS", sectionKeyForGroupTitle("Community & Links"))
        assertNull(sectionKeyForGroupTitle("Unmapped Custom Panel"))
    }

    @Test
    fun `row target triggers jump and clears matching highlight`() {
        val target = SettingsRowTarget()
        var jumped: Pair<String, String>? = null
        target.onJump = { sec, row -> jumped = sec to row }

        target.triggerJump("PLAYBACK", "Crossfade")
        assertEquals("Crossfade", target.title)
        assertEquals("PLAYBACK" to "Crossfade", jumped)

        target.clearIfMatches("Autoplay")
        assertEquals("Crossfade", target.title)

        target.clearIfMatches("Crossfade")
        assertNull(target.title)
    }
}
