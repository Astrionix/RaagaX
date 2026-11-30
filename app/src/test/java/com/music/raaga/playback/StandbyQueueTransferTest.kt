package com.music.raaga.playback

import androidx.core.os.bundleOf
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class StandbyQueueTransferTest {

    private fun player(items: List<MediaItem>): Player =
        Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getMediaItemCount" -> items.size
                "getMediaItemAt" -> items[args[0] as Int]
                else -> null
            }
        } as Player

    private fun item(id: String, entry: String? = null, uri: String? = null): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .apply {
                if (uri != null) setUri(uri)
                if (entry != null) {
                    setMediaMetadata(
                        MediaMetadata.Builder()
                            .setExtras(bundleOf(EXTRA_QUEUE_ENTRY_ID to entry))
                            .build(),
                    )
                }
            }
            .build()

    @Test
    fun identicalQueuesCanBeReused() {
        val items = listOf(item("a", "e1"), item("b", "e2"), item("c", "e3"))
        assertTrue(StandbyQueueTransfer.canReuse(player(items), player(items)))
    }

    @Test
    fun emptyQueueIsNotReused() {
        assertFalse(StandbyQueueTransfer.canReuse(player(emptyList()), player(emptyList())))
    }

    @Test
    fun reorderedQueueIsNotReused() {
        val a = listOf(item("a", "e1"), item("b", "e2"))
        val b = listOf(item("b", "e2"), item("a", "e1"))
        assertFalse(StandbyQueueTransfer.canReuse(player(a), player(b)))
    }

    @Test
    fun removedItemIsNotReused() {
        val a = listOf(item("a", "e1"), item("b", "e2"))
        val b = listOf(item("a", "e1"))
        assertFalse(StandbyQueueTransfer.canReuse(player(a), player(b)))
    }

    @Test
    fun duplicateMediaWithDifferentEntryIdentityIsNotReused() {
        val a = listOf(item("same", "e1"), item("same", "e2"))
        val b = listOf(item("same", "e2"), item("same", "e1"))
        assertFalse(StandbyQueueTransfer.canReuse(player(a), player(b)))
    }

    @Test
    fun itemReplacedInPlaceWithSameIdsIsNotReused() {
        val active = listOf(item("a", "e1", "https://example.test/new"), item("b", "e2"))
        val standby = listOf(item("a", "e1", "https://example.test/old"), item("b", "e2"))
        assertFalse(StandbyQueueTransfer.canReuse(player(active), player(standby)))
    }
}
