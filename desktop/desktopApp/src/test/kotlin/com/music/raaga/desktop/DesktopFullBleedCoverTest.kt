package com.music.raaga.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopFullBleedCoverTest {
    private class TrackableResource : AutoCloseable {
        var closed = false
        override fun close() {
            closed = true
        }
    }

    @Test
    fun coverPlateConstantsStayStrictlyBounded() {
        assertEquals(720, DesktopCoverPlates.PLATE_SIDE)
        assertEquals(1, DesktopCoverPlates.PLATES_KEPT)
    }

    @Test
    fun plateCacheEvictsAndClosesOlderPlatesImmediately() {
        val cache = DesktopCoverPlates.PlateCache<TrackableResource>(maxKept = DesktopCoverPlates.PLATES_KEPT)
        val first = TrackableResource()
        val second = TrackableResource()

        cache.put("track-1", first)
        assertEquals(1, cache.size())
        assertEquals(false, first.closed)

        cache.put("track-2", second)
        assertEquals(1, cache.size())
        assertTrue(first.closed)
        assertNull(cache.get("track-1"))
        assertNotNull(cache.get("track-2"))
        assertEquals(false, second.closed)

        cache.clear()
        assertEquals(0, cache.size())
        assertTrue(second.closed)
    }
}
