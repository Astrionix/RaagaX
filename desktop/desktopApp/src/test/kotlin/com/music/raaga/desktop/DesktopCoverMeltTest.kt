package com.music.raaga.desktop

import org.junit.Assert.assertEquals
import org.junit.Test

class DesktopCoverMeltTest {
    @Test
    fun resolveCoverMeltSpec_reducedMotionSnaps() {
        val spec = resolveCoverMeltSpec(mixing = true, crossfadeSeconds = 6, reducedMotion = true)
        assertEquals(CoverMeltMode.SNAP, spec.mode)
        assertEquals(0, spec.durationMs)
    }

    @Test
    fun resolveCoverMeltSpec_normalSkipUses450msWarp() {
        val spec = resolveCoverMeltSpec(mixing = false, crossfadeSeconds = 6, reducedMotion = false)
        assertEquals(CoverMeltMode.WARP, spec.mode)
        assertEquals(450, spec.durationMs)
        assertEquals(0f, spec.mixUniform, 0.0001f)
    }

    @Test
    fun resolveCoverMeltSpec_mixingClampsDurationBetween1500And8000Ms() {
        val low = resolveCoverMeltSpec(mixing = true, crossfadeSeconds = 0, reducedMotion = false)
        assertEquals(CoverMeltMode.MIX, low.mode)
        assertEquals(2000, low.durationMs)
        assertEquals(1f, low.mixUniform, 0.0001f)

        val high = resolveCoverMeltSpec(mixing = true, crossfadeSeconds = 12, reducedMotion = false)
        assertEquals(CoverMeltMode.MIX, high.mode)
        assertEquals(8000, high.durationMs)
    }
}
