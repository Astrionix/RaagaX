package com.music.raaga

import com.music.raaga.data.model.Song
import com.music.raaga.playback.QueueBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueBuilderTest {

    private fun song(id: String, title: String, artist: String = "Arijit Singh") =
        Song(videoId = id, title = title, artist = artist, thumbnailUrl = null)

    private fun video(id: String, title: String, artist: String = "Arijit Singh") =
        song(id, title, artist).copy(isVideo = true)

    @Test
    fun `the music video cut of a mix is left out`() {
        val extra = QueueBuilder.extend(
            existing = emptyList(),
            candidates = listOf(
                song("aaa", "Dildaara (Stand By Me)", "Vishal-Shekhar"),
                video("bbb", "Lyrical Video: Dildara Song", "Shafqat Amanat Ali"),
                song("ccc", "Sajni"),
            ),
            limit = 10,
        )
        assertEquals(listOf("aaa", "ccc"), extra.map { it.videoId })
    }

    @Test
    fun `a mix of nothing but videos still plays`() {
        val extra = QueueBuilder.extend(
            existing = emptyList(),
            candidates = listOf(video("aaa", "One", "A"), video("bbb", "Two", "B")),
            limit = 10,
        )
        assertEquals(listOf("aaa", "bbb"), extra.map { it.videoId })
    }

    @Test
    fun `the video cut of a track is the same recording as its audio`() {
        assertTrue(
            QueueBuilder.isSameRecording(
                song("aaa", "Kesariya"),
                song("bbb", "Kesariya (Official Video)"),
            ),
        )
    }

    @Test
    fun `matches across a longer billing of the same credit`() {
        assertTrue(
            QueueBuilder.isSameRecording(
                song("aaa", "Kesariya", "Arijit Singh"),
                song("bbb", "Kesariya | Official Video", "Arijit Singh, Pritam"),
            ),
        )
    }

    @Test
    fun `a remix is not the original`() {
        assertFalse(
            QueueBuilder.isSameRecording(
                song("aaa", "Kesariya"),
                song("bbb", "Kesariya (Remix)"),
            ),
        )
    }

    @Test
    fun `same title from a different artist is a different song`() {
        assertFalse(
            QueueBuilder.isSameRecording(
                song("aaa", "Perfect", "Ed Sheeran"),
                song("bbb", "Perfect", "One Direction"),
            ),
        )
    }

    @Test
    fun `a reordered credit is the same recording`() {
        assertTrue(
            QueueBuilder.isSameRecording(
                song("aaa", "Kalank (Duet)", "Pritam, Arijit Singh & Shilpa Rao"),
                song("bbb", "Kalank (Duet)", "Shilpa Rao, Arijit Singh, & Pritam"),
            ),
        )
    }

    @Test
    fun `topic channels and casing do not affect the credit`() {
        assertEquals(setOf("arijit singh"), QueueBuilder.artistSet("Arijit Singh - Topic"))
        assertEquals(
            setOf("pritam", "arijit singh"),
            QueueBuilder.artistSet("Pritam feat. Arijit Singh"),
        )
    }

    @Test
    fun `extend drops the seed and anything already queued`() {
        val seed = song("aaa", "Kesariya")
        val extra = QueueBuilder.extend(
            existing = listOf(seed),
            candidates = listOf(seed, song("bbb", "Tum Hi Ho"), song("aaa", "Kesariya")),
            limit = 10,
        )
        assertEquals(listOf("bbb"), extra.map { it.videoId })
    }

    @Test
    fun `extend drops a duplicate that only differs by video cut`() {
        val extra = QueueBuilder.extend(
            existing = emptyList(),
            candidates = listOf(
                song("aaa", "Channa Mereya"),
                song("bbb", "Channa Mereya (Official Video)"),
                song("ccc", "Ae Dil Hai Mushkil"),
            ),
            limit = 10,
        )
        assertEquals(listOf("aaa", "ccc"), extra.map { it.videoId })
    }

    @Test
    fun `extend honours the limit`() {
        val candidates = (1..10).map { song("v$it", "Song $it", "Artist $it") }
        assertEquals(3, QueueBuilder.extend(emptyList(), candidates, limit = 3).size)
    }

    @Test
    fun `one artist cannot take over the station`() {
        val candidates = (1..6).map { song("v$it", "Song $it", "Badshah") }
        val extra = QueueBuilder.extend(
            existing = listOf(song("seed", "Seed", "Diljit Dosanjh")),
            candidates = candidates,
            limit = 10,
        )
        assertEquals(2, extra.size)
    }

    @Test
    fun `the seed's own artist gets more room than the rest`() {
        val seed = song("seed", "Seed", "Diljit Dosanjh")
        val candidates = (1..8).map { song("v$it", "Song $it", "Diljit Dosanjh") }
        val extra = QueueBuilder.extend(listOf(seed), candidates, limit = 10)
        assertEquals(4, extra.size)
    }

    @Test
    fun `the cap counts a reordered credit as one artist`() {
        val seed = song("seed", "Seed", "Nucleya")
        val candidates = listOf(
            song("v1", "One", "Pritam, Arijit Singh"),
            song("v2", "Two", "Arijit Singh, Pritam"),
            song("v3", "Three", "Pritam & Arijit Singh"),
        )
        val extra = QueueBuilder.extend(listOf(seed), candidates, limit = 10)
        assertEquals(listOf("v1", "v2"), extra.map { it.videoId })
    }

    @Test
    fun `music video and localized official video variants match the album cut`() {
        val album = song("a1", "PASIEMPRE", "Tainy")
        val variants = listOf(
            song("v1", "PASIEMPRE (Music Video)", "Tainy"),
            song("v2", "PASIEMPRE (Video Oficial)", "Tainy"),
            song("v3", "PASIEMPRE (Official M/V)", "Tainy"),
            song("v4", "PASIEMPRE (Explicit)", "Tainy"),
            song("v5", "PASIEMPRE - Official Music Video", "Tainy"),
            song("v6", "PASIEMPRE - Video Oficial", "Tainy"),
        )
        for (variant in variants) {
            assertTrue(
                "Expected same recording for '${variant.title}'",
                QueueBuilder.isSameRecording(album, variant),
            )
        }
    }

    @Test
    fun `extend does not queue album audio and music video back to back`() {
        val seed = song("seed", "Seed", "Feid")
        val extra = QueueBuilder.extend(
            existing = listOf(seed),
            candidates = listOf(
                song("a1", "PASIEMPRE", "Tainy"),
                song("v1", "PASIEMPRE (Music Video)", "Tainy"),
                song("v2", "PASIEMPRE (Video Oficial)", "Tainy"),
                song("a2", "LUNA", "Feid"),
            ),
            limit = 10,
        )
        assertEquals(listOf("a1", "a2"), extra.map { it.videoId })
    }

    @Test
    fun `trailing dash video label does not erase a remix marker`() {
        assertFalse(
            QueueBuilder.isSameRecording(
                song("a1", "PASIEMPRE", "Tainy"),
                song("v1", "PASIEMPRE - Official Music Video (Remix)", "Tainy"),
            ),
        )
        assertFalse(
            QueueBuilder.isSameRecording(
                song("a2", "Legends", "Artist"),
                song("a3", "Legends (MVPs)", "Artist"),
            ),
        )
    }

    @Test
    fun `explicit and clean tags do not swallow remix or acoustic markers`() {
        val original = song("a1", "Kesariya", "Arijit Singh")
        assertFalse(QueueBuilder.isSameRecording(original, song("r1", "Kesariya (Explicit Remix)", "Arijit Singh")))
        assertFalse(QueueBuilder.isSameRecording(original, song("r2", "Kesariya (Clean Acoustic)", "Arijit Singh")))
        assertTrue(QueueBuilder.isSameRecording(original, song("e1", "Kesariya (Explicit Version)", "Arijit Singh")))
        assertTrue(QueueBuilder.isSameRecording(original, song("c1", "Kesariya (Clean)", "Arijit Singh")))
    }
}
