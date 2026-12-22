package com.music.raaga.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.event.KeyEvent as Awt

class DesktopKeyMapTest {
    private class MemoryStore(var raw: String = "") : DesktopKeyMapStore {
        override fun read(): String = raw
        override fun write(raw: String) {
            this.raw = raw
        }
    }

    @Test
    fun chordRoundTripAndTypingRule() {
        val chord = DesktopChord(Awt.VK_K, ctrl = true, shift = true)
        val parsed = DesktopChord.parse(chord.saved)
        assertEquals(chord, parsed)
        assertTrue(chord.whileTyping)

        val plain = DesktopChord(Awt.VK_M)
        assertEquals(plain, DesktopChord.parse(plain.saved))
        assertEquals(false, plain.whileTyping)
    }

    @Test
    fun assignResolvesSameScopeConflictAndPersists() {
        val store = MemoryStore()
        val map = DesktopKeyMapRegistry(store)

        val displaced = map.assign(DesktopCommand.TOGGLE_SHUFFLE, DesktopChord(Awt.VK_M))
        assertEquals(DesktopCommand.MUTE, displaced)
        assertEquals(listOf(DesktopChord(Awt.VK_M)), map.keys(DesktopCommand.TOGGLE_SHUFFLE))
        assertEquals(emptyList<DesktopChord>(), map.keys(DesktopCommand.MUTE))

        val reloaded = DesktopKeyMapRegistry(store)
        assertEquals(listOf(DesktopChord(Awt.VK_M)), reloaded.keys(DesktopCommand.TOGGLE_SHUFFLE))
        assertEquals(emptyList<DesktopChord>(), reloaded.keys(DesktopCommand.MUTE))
    }

    @Test
    fun resetRestoresDefaultsAndEvictsConflictFromOtherCommand() {
        val store = MemoryStore()
        val map = DesktopKeyMapRegistry(store)
        map.assign(DesktopCommand.TOGGLE_SHUFFLE, DesktopChord(Awt.VK_M))

        map.reset(DesktopCommand.MUTE)
        assertEquals(DesktopCommand.MUTE.defaultKeys, map.keys(DesktopCommand.MUTE))
        assertEquals(emptyList<DesktopChord>(), map.keys(DesktopCommand.TOGGLE_SHUFFLE))

        map.resetAll()
        assertEquals("", store.raw)
        assertNull(map.find(DesktopChord(Awt.VK_Z), listOf(DesktopKeyScope.ANYWHERE)))
    }
}
