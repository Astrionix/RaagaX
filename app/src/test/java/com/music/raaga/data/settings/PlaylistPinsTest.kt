package com.music.raaga.data.settings

import com.music.raaga.data.settings.PlaylistPins.Result
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistPinsTest {
    private val prefs = mutableMapOf<String, String>()

    private fun open(listener: String = "account:a") =
        PlaylistPins(prefs::get, prefs::set).apply { select(listener) }

    @Test
    fun oneVisiblePinAndFourStalePinsLeaveRoomForAnother() {
        prefs["pinned_playlists"] = "deleted,VL_a,unsaved,local:playlist:old,missing"
        val pins = open()

        assertEquals(Result.PINNED, pins.toggle("VL_b", setOf("VL_a", "VL_b"), complete = true))
        assertEquals(listOf("VL_a", "VL_b"), pins.ids.value)
        assertEquals(pins.ids.value, open().ids.value)
    }

    @Test
    fun fiveLivePinsRejectASixthButUnpinningFreesASlot() {
        val pins = open()
        val shelf = setOf("VL_a", "VL_b", "VL_c", "VL_d", "VL_e", "VL_f")
        val order = listOf("VL_b", "VL_a", "VL_d", "VL_e", "VL_c")
        for (id in order) assertEquals(Result.PINNED, pins.toggle(id, shelf, complete = true))
        assertEquals(Result.FULL, pins.toggle("VL_f", shelf, complete = true))
        assertEquals(order, open().ids.value)
        assertEquals(Result.UNPINNED, pins.toggle("VL_a", shelf, complete = true))
        assertEquals(Result.PINNED, pins.toggle("VL_f", shelf, complete = true))
        assertEquals(listOf("VL_b", "VL_d", "VL_e", "VL_c", "VL_f"), open().ids.value)
    }

    @Test
    fun incompleteShelfNeverDropsPinsFromLaterPages() {
        prefs["pinned_playlists"] = "VL_a,VL_b,VL_c,VL_d,VL_e"
        val pins = open()
        val firstPage = setOf("VL_a", "VL_f")
        assertEquals(Result.INCOMPLETE, pins.toggle("VL_f", firstPage, complete = false))
        assertEquals(Result.FULL, pins.toggle("VL_f", setOf("VL_a", "VL_b", "VL_c", "VL_d", "VL_e", "VL_f"), complete = false))
        assertEquals(listOf("VL_a", "VL_b", "VL_c", "VL_d", "VL_e"), pins.ids.value)
        assertEquals(Result.UNPINNED, pins.toggle("VL_a", firstPage, complete = false))
        assertEquals(Result.PINNED, pins.toggle("VL_f", firstPage, complete = false))
        assertEquals(listOf("VL_b", "VL_c", "VL_d", "VL_e", "VL_f"), open().ids.value)
    }

    @Test
    fun cannotCreateInvisiblePinsAndCanRemoveTheLastLegacyPin() {
        prefs["pinned_playlists"] = "VL_a,VL_a,, "
        val pins = open()
        assertEquals(listOf("VL_a"), pins.ids.value)
        assertEquals(Result.NOT_IN_LIBRARY, pins.toggle("VL_x", emptySet(), complete = false))
        assertEquals(Result.UNPINNED, pins.toggle("VL_a", emptySet(), complete = false))
        assertTrue(open().ids.value.isEmpty())
    }

    @Test
    fun profilesInheritLegacyPinsIndependently() {
        prefs["pinned_playlists"] = "VL_a,VL_b"
        val pins = open()
        pins.toggle("VL_c", setOf("VL_a", "VL_c"), complete = true)
        pins.select("account:b")
        pins.toggle("VL_d", setOf("VL_b", "VL_d"), complete = true)
        assertEquals(listOf("VL_b", "VL_d"), pins.ids.value)
        pins.select("account:a")
        assertEquals(listOf("VL_a", "VL_c"), pins.ids.value)
    }

    @Test
    fun confirmedRemovalOnlyAffectsTheProfileThatRequestedIt() {
        prefs["pinned_playlists"] = "VL_a,VL_b,VL_c,VL_d,VL_e"
        val pins = open()
        pins.remove("account:a", "VL_b")
        pins.remove("account:a", "VL_b")
        assertEquals(listOf("VL_a", "VL_c", "VL_d", "VL_e"), pins.ids.value)
        pins.select("account:b")
        pins.remove("account:a", "VL_a")
        assertEquals(listOf("VL_a", "VL_b", "VL_c", "VL_d", "VL_e"), pins.ids.value)
        assertEquals(listOf("VL_c", "VL_d", "VL_e"), open().ids.value)
    }
}
