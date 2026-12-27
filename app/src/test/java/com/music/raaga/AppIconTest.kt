package com.music.raaga

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppIconTest {

    @Test
    fun `christmas and christmas frost entries exist with distinct metadata`() {
        val icons = AppIcon.entries
        assertEquals(15, icons.size)

        assertTrue(icons.contains(AppIcon.Christmas))
        assertTrue(icons.contains(AppIcon.ChristmasFrost))

        assertEquals("LauncherChristmas", AppIcon.Christmas.alias)
        assertEquals("LauncherChristmasFrost", AppIcon.ChristmasFrost.alias)
        assertNotNull(AppIcon.Christmas.previewRes)
        assertNotNull(AppIcon.ChristmasFrost.previewRes)
    }

    @Test
    fun `all launcher aliases and resources are unique`() {
        val icons = AppIcon.entries
        assertEquals(icons.size, icons.map { it.alias }.distinct().size)
        assertEquals(icons.size, icons.map { it.iconRes }.distinct().size)
        assertEquals(icons.size, icons.map { it.labelRes }.distinct().size)

        val previews = icons.mapNotNull { it.previewRes }
        assertEquals(previews.size, previews.distinct().size)
    }
}
