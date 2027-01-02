package com.music.raaga.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncPlannerTest {

    @Test
    fun push_uploadsChangedOrMissingMonths_andDeletesRemovedOnes() {
        val plan = SyncPlanner.push(
            local = mapOf("2026-10" to "h10", "2026-11" to "h11-new", "2026-12" to "h12"),
            synced = mapOf("2026-10" to "h10", "2026-11" to "h11-old"),
            remote = setOf("2026-09", "2026-10", "2026-11"),
        )
        assertEquals(listOf("2026-11", "2026-12"), plan.upload)
        assertEquals(listOf("2026-09"), plan.delete)
    }

    @Test
    fun push_leavesDrivesCopyOfAnUnreadableMonthAlone() {
        val plan = SyncPlanner.push(
            local = mapOf("2026-12" to "rest-of-it", "2026-11" to "h11"),
            synced = mapOf("2026-12" to "whole"),
            remote = setOf("2026-10", "2026-12"),
            unreadable = setOf("2026-10", "2026-11", "2026-12"),
        )
        // 11 has no copy in Drive to protect, so what is left of it goes up.
        assertEquals(listOf("2026-11"), plan.upload)
        assertTrue(plan.delete.isEmpty())
    }

    @Test
    fun pull_fetchesOnlyListedChangedMonths_andDropsUnlistedOnes() {
        val plan = SyncPlanner.pull(
            listed = setOf("2026-10", "2026-11", "2026-12"),
            remoteMd5 = mapOf("2026-10" to "m10", "2026-11" to "m11-new"),
            held = mapOf("2026-09" to "m9", "2026-10" to "m10", "2026-11" to "m11-old"),
        )
        assertEquals(listOf("2026-11"), plan.download)
        assertEquals(listOf("2026-09"), plan.drop)
    }
}
