package com.music.raaga.playback.karaoke

import com.music.raaga.playback.Karaoke
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KaraokeWarmTest {

    @AfterTest
    fun reset() {
        Karaoke.autoWarmEnabled = true
        Karaoke.setEnabled(false)
    }

    @Test
    fun `lyricsShown does not flip warm when autoWarmEnabled is false`() {
        Karaoke.autoWarmEnabled = false
        val release = Karaoke.lyricsShown()
        assertFalse(Karaoke.warm.value)
        release()
        assertFalse(Karaoke.warm.value)
    }

    @Test
    fun `lyricsShown retains warm default when autoWarmEnabled is true`() {
        Karaoke.autoWarmEnabled = true
        val release = Karaoke.lyricsShown()
        assertTrue(Karaoke.warm.value)
        release()
        assertFalse(Karaoke.warm.value)
    }
}
