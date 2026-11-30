package com.music.raaga

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.music.raaga.data.model.QueueTier
import com.music.raaga.data.model.Song
import com.music.raaga.playback.QueueCoordinator
import com.music.raaga.playback.toMediaItem
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy

class QueueHandoffPruneTest {

    private fun player(items: MutableList<MediaItem>, index: Int): Player = Proxy.newProxyInstance(
        Player::class.java.classLoader,
        arrayOf(Player::class.java),
    ) { _, method, args ->
        when (method.name) {
            "getCurrentMediaItemIndex" -> index
            "getMediaItemCount" -> items.size
            "getMediaItemAt" -> items[args[0] as Int]
            "getCurrentMediaItem" -> items.getOrNull(index)
            "removeMediaItem" -> {
                items.removeAt(args[0] as Int)
                null
            }
            "removeMediaItems" -> {
                val from = args[0] as Int
                val to = args[1] as Int
                for (i in (to - 1) downTo from) items.removeAt(i)
                null
            }
            else -> null
        }
    } as Player

    private fun tierAt(songs: List<Song>, items: List<MediaItem>): (Int) -> QueueTier = { index ->
        val id = items[index].mediaId
        songs.first { it.videoId == id }.queueTier
    }

    @Test
    fun `blended handoff into context prunes consumed user queue rows`() {
        val songs = listOf(
            Song(videoId = "context-a", title = "A", artist = "x", thumbnailUrl = null, queueTier = QueueTier.CONTEXT),
            Song(videoId = "user-b", title = "B", artist = "x", thumbnailUrl = null, queueTier = QueueTier.USER_QUEUE),
            Song(videoId = "context-c", title = "C", artist = "x", thumbnailUrl = null, queueTier = QueueTier.CONTEXT),
        )
        val items = songs.map { it.toMediaItem() }.toMutableList()
        QueueCoordinator.consumePlayedUserQueue(player(items, index = 2), tierAt(songs, items))
        assertEquals(listOf("context-a", "context-c"), items.map { it.mediaId })
    }

    @Test
    fun `handoff into a user queue row keeps later user rows`() {
        val songs = listOf(
            Song(videoId = "context-a", title = "A", artist = "x", thumbnailUrl = null, queueTier = QueueTier.CONTEXT),
            Song(videoId = "user-b", title = "B", artist = "x", thumbnailUrl = null, queueTier = QueueTier.USER_QUEUE),
            Song(videoId = "user-c", title = "C", artist = "x", thumbnailUrl = null, queueTier = QueueTier.USER_QUEUE),
        )
        val items = songs.map { it.toMediaItem() }.toMutableList()
        QueueCoordinator.consumePlayedUserQueue(player(items, index = 1), tierAt(songs, items))
        assertEquals(listOf("context-a", "user-b", "user-c"), items.map { it.mediaId })
    }
}
