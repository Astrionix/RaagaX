package com.music.raaga

import androidx.compose.ui.unit.dp
import com.music.raaga.ui.nextSearchContinuationToken
import com.music.raaga.ui.screens.resolveSearchBottomPadding
import com.music.raaga.ui.screens.shouldTriggerSearchLoadMore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchUiBehaviorTest {

    @Test
    fun `opening Search tab from another page never requests focus or keyboard`() {
        assertEquals(
            SearchTabTapAction.OPEN_FRESH,
            resolveSearchTabTapAction(
                wasAtSearchRoot = false,
                atTop = true,
                hasQuery = false,
            ),
        )
        assertEquals(
            SearchTabTapAction.OPEN_FRESH,
            resolveSearchTabTapAction(
                wasAtSearchRoot = false,
                atTop = false,
                hasQuery = true,
            ),
        )
    }

    @Test
    fun `re-tapping active Search tab while scrolled down scrolls back to top without clearing`() {
        assertEquals(
            SearchTabTapAction.SCROLL_TO_TOP,
            resolveSearchTabTapAction(
                wasAtSearchRoot = true,
                atTop = false,
                hasQuery = true,
            ),
        )
    }

    @Test
    fun `re-tapping active Search tab at top resets active query to recent searches`() {
        assertEquals(
            SearchTabTapAction.CLEAR_TO_RECENTS,
            resolveSearchTabTapAction(
                wasAtSearchRoot = true,
                atTop = true,
                hasQuery = true,
            ),
        )
        assertEquals(
            SearchTabTapAction.SCROLL_TO_TOP,
            resolveSearchTabTapAction(
                wasAtSearchRoot = true,
                atTop = true,
                hasQuery = false,
            ),
        )
    }

    @Test
    fun `scroll reset is consumed once and does not snap back after Detail navigation`() {
        assertFalse(shouldConsumeSearchScrollReset(pendingTrigger = 0, handledTrigger = 0))
        assertTrue(shouldConsumeSearchScrollReset(pendingTrigger = 1, handledTrigger = 0))
        assertFalse(shouldConsumeSearchScrollReset(pendingTrigger = 1, handledTrigger = 1))
        assertTrue(shouldConsumeSearchScrollReset(pendingTrigger = 2, handledTrigger = 1))
    }

    @Test
    fun `bottom padding clears floating bars when IME closed and hugs keyboard when open`() {
        assertEquals(
            210.dp,
            resolveSearchBottomPadding(contentBottomPadding = 210.dp, imeBottomPadding = 0.dp),
        )
        assertEquals(
            16.dp,
            resolveSearchBottomPadding(contentBottomPadding = 210.dp, imeBottomPadding = 340.dp),
        )
        assertEquals(
            130.dp,
            resolveSearchBottomPadding(contentBottomPadding = 210.dp, imeBottomPadding = 80.dp),
        )
    }

    @Test
    fun `search pagination only triggers when idle and near the tail of results`() {
        assertTrue(shouldTriggerSearchLoadMore(loadingMore = false, lastVisibleIndex = 12, totalItemsCount = 15))
        assertFalse(shouldTriggerSearchLoadMore(loadingMore = true, lastVisibleIndex = 14, totalItemsCount = 15))
        assertFalse(shouldTriggerSearchLoadMore(loadingMore = false, lastVisibleIndex = 0, totalItemsCount = 0))
        assertFalse(shouldTriggerSearchLoadMore(loadingMore = false, lastVisibleIndex = 5, totalItemsCount = 15))
    }

    @Test
    fun `continuation token stops cleanly on self-loop or empty page additions`() {
        assertEquals(
            "NEXT_2",
            nextSearchContinuationToken(
                currentToken = "NEXT_1",
                nextToken = "NEXT_2",
                previousCount = 20,
                mergedCount = 40,
            ),
        )
        assertNull(
            nextSearchContinuationToken(
                currentToken = "NEXT_1",
                nextToken = "NEXT_1",
                previousCount = 20,
                mergedCount = 25,
            ),
        )
        assertNull(
            nextSearchContinuationToken(
                currentToken = "NEXT_1",
                nextToken = "NEXT_2",
                previousCount = 20,
                mergedCount = 20,
            ),
        )
        assertNull(
            nextSearchContinuationToken(
                currentToken = "NEXT_1",
                nextToken = "   ",
                previousCount = 20,
                mergedCount = 25,
            ),
        )
    }
}
