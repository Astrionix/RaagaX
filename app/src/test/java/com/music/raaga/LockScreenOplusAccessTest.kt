package com.music.raaga

import com.music.raaga.ui.lockscreen.LockScreenAccess
import com.music.raaga.ui.lockscreen.LockScreenController
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockScreenOplusAccessTest {

    @Test
    fun `ColorOS OxygenOS and Realme UI manufacturers trigger popup hint and unlock signal`() {
        listOf("realme", "Realme", "OPPO", "oppo", "OnePlus", "oneplus").forEach { maker ->
            assertTrue(maker, LockScreenAccess.isOplusMaker(maker))
            assertTrue(maker, LockScreenController.isOplusMaker(maker))
        }
    }

    @Test
    fun `non-Oplus manufacturers stay on standard overlay and unlock broadcast path`() {
        listOf("Google", "samsung", "Xiaomi", "Redmi", "POCO", "", null).forEach { maker ->
            assertFalse("$maker", LockScreenAccess.isOplusMaker(maker))
            assertFalse("$maker", LockScreenController.isOplusMaker(maker))
        }
    }
}
