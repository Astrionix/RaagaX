package com.music.raaga

import com.music.raaga.data.model.Song
import com.music.raaga.data.sources.MusicSource
import com.music.raaga.data.sources.SourceHealth
import com.music.raaga.data.sources.SourceKind
import com.music.raaga.data.sources.SourceResolver
import com.music.raaga.data.sources.SourceStream
import com.music.raaga.data.sources.StreamRequest
import com.music.raaga.data.sources.TrackMatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Direct Source Stream's two needs from [SourceResolver.bestAcross]: errors told apart from misses, and a rejected answer not ending the search. */
class DirectAnswerTest {
    private val target = TrackMatcher.Target(title = "Song", artist = "Artist", durationSec = 200)

    private class Fake(override val configId: String, val url: String?, val fails: Boolean = false) : MusicSource {
        override val kind = SourceKind.ADDON
        override val displayName = configId
        override suspend fun health(): SourceHealth = SourceHealth.Ok()
        override suspend fun search(query: String, limit: Int, waitForAll: Boolean, request: StreamRequest?): List<Song> {
            if (fails) error("server down")
            return if (url == null) emptyList() else listOf(Song("$configId-1", "Song", "Artist", null, durationText = "3:20"))
        }
        override suspend fun stream(trackId: String, request: StreamRequest) = url?.let { SourceStream(it) }
    }

    private fun run(vararg sources: MusicSource, accept: suspend (MusicSource, SourceStream) -> Boolean = { _, _ -> true }) = runBlocking {
        val failures = SourceResolver.SourceFailures()
        val found = withContext(failures) {
            SourceResolver.bestAcross(sources.toList(), target, StreamRequest.Best, strictLength = true, accept = accept)
        }
        found?.second to failures.any
    }

    @Test
    fun `clean miss is not an error`() {
        val (stream, errored) = run(Fake("a", url = null))
        assertNull(stream)
        assertFalse(errored)
    }

    @Test
    fun `throwing source is an error`() {
        val (stream, errored) = run(Fake("a", url = null, fails = true), Fake("b", url = null))
        assertNull(stream)
        assertTrue(errored)
    }

    @Test
    fun `rejected answer leaves the others`() {
        val (stream, _) = run(Fake("preview", "https://p/x"), Fake("full", "https://f/x")) { _, s -> s.url != "https://p/x" }
        assertEquals("https://f/x", stream?.url)
    }
}
