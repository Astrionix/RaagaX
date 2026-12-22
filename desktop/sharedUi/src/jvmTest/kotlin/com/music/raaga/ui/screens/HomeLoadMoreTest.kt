package com.music.raaga.ui.screens

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLoadMoreTest {

    @Test
    fun readLoadMoreStateWorksInsideReadOnlySnapshotForIdleAndScrolledLazyListStates() {
        val idle = LazyListState(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 0)
        val byOffset = LazyListState(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 24)
        val byIndex = LazyListState(firstVisibleItemIndex = 2, firstVisibleItemScrollOffset = 0)

        val readOnly = Snapshot.takeSnapshot()
        try {
            readOnly.enter {
                assertFalse(idle.readLoadMoreState().scrolledNow)
                assertTrue(byOffset.readLoadMoreState().scrolledNow)
                assertTrue(byIndex.readLoadMoreState().scrolledNow)
            }
        } finally {
            readOnly.dispose()
        }
    }

    @Test
    fun scrollingStateTransitionsDoNotThrowInReadOnlySnapshotAndRespectLatchAcrossRestarts() = runBlocking {
        var scrolledNow by mutableStateOf(false)
        var lastVisible by mutableStateOf(5)
        var total by mutableStateOf(6)
        val latch = HomeScrollLatch()
        var loadMoreCalls = 0
        var uncaught: Throwable? = null

        val job = launch(Dispatchers.Unconfined) {
            try {
                observeHomeLoadMoreState(
                    readState = { HomeLoadMoreState(scrolledNow = scrolledNow, lastVisible = lastVisible, total = total) },
                    loadingMore = false,
                    scrollLatch = latch,
                    onLoadMore = { loadMoreCalls++ },
                )
            } catch (t: Throwable) {
                if (t !is CancellationException) uncaught = t
            }
        }

        try {
            yield()
            assertNull("Initial snapshotFlow collection must not throw", uncaught)
            assertFalse("Idle Home at top must not latch hasScrolled", latch.hasScrolled)
            assertEquals("Idle Home near end must not paginate before scroll", 0, loadMoreCalls)

            // Transition snapshot state as if user began scrolling Home.
            Snapshot.withMutableSnapshot {
                scrolledNow = true
                lastVisible = 5
                total = 6
            }
            Snapshot.sendApplyNotifications()
            yield()

            assertNull("Scrolling must not throw read-only snapshot exception", uncaught)
            assertTrue("Scrolling must latch hasScrolled", latch.hasScrolled)
            assertEquals("Scrolling near tail must trigger pagination once", 1, loadMoreCalls)
        } finally {
            job.cancel()
        }

        // Simulate LaunchedEffect restarting after loadingMore finishes (true -> false),
        // even if scrolledNow briefly reports false while scrollLatch stays latched.
        Snapshot.withMutableSnapshot {
            scrolledNow = false
            lastVisible = 9
            total = 10
        }
        Snapshot.sendApplyNotifications()

        val restarted = launch(Dispatchers.Unconfined) {
            try {
                observeHomeLoadMoreState(
                    readState = { HomeLoadMoreState(scrolledNow = scrolledNow, lastVisible = lastVisible, total = total) },
                    loadingMore = false,
                    scrollLatch = latch,
                    onLoadMore = { loadMoreCalls++ },
                )
            } catch (t: Throwable) {
                if (t !is CancellationException) uncaught = t
            }
        }
        try {
            yield()
            assertNull(uncaught)
            assertEquals("Latched scroll state should paginate after loadingMore settles", 2, loadMoreCalls)
        } finally {
            restarted.cancel()
        }
    }
}
