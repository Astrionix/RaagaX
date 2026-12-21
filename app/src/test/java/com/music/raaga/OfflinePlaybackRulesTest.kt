package com.music.raaga

import com.music.raaga.data.NetworkMonitor
import com.music.raaga.data.hasValidatedInternet
import com.music.raaga.data.model.SPOTIFY_PENDING_PREFIX
import com.music.raaga.data.model.Song
import com.music.raaga.download.Downloads
import com.music.raaga.playback.OfflineAvailability
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class OfflinePlaybackRulesTest {

    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("offline_playback_rules_test").toFile()
        NetworkMonitor.setOfflineForTest(null)
    }

    @After
    fun tearDown() {
        NetworkMonitor.setOfflineForTest(null)
        tempDir.deleteRecursively()
    }

    private fun createValidAudioFile(name: String): File {
        val file = File(tempDir, name)
        file.writeBytes("fLaC".toByteArray() + ByteArray(64) { 1 })
        return file
    }

    private fun fileUriOf(file: File): String = "file:///${file.absolutePath.replace('\\', '/').trimStart('/')}"

    private fun song(id: String, localUri: String? = null) = Song(
        videoId = id,
        title = "Title $id",
        artist = "Artist $id",
        thumbnailUrl = null,
        localUri = localUri,
    )

    @Test
    fun `connected without internet validation or suspended counts as offline`() {
        assertFalse(hasValidatedInternet(hasActiveNetwork = false, hasInternetCapability = false, isValidated = false))
        assertFalse(hasValidatedInternet(hasActiveNetwork = true, hasInternetCapability = true, isValidated = false))
        assertFalse(
            hasValidatedInternet(
                hasActiveNetwork = true,
                hasInternetCapability = true,
                isValidated = true,
                isSuspended = true,
            ),
        )
        assertTrue(
            hasValidatedInternet(
                hasActiveNetwork = true,
                hasInternetCapability = true,
                isValidated = true,
                isSuspended = false,
            ),
        )
    }

    @Test
    fun `connectivity drop and reconnect flip NetworkMonitor flows immediately`() {
        NetworkMonitor.setOfflineForTest(true)
        assertTrue(NetworkMonitor.isCurrentlyOffline())
        assertTrue(NetworkMonitor.isOffline.value)
        assertFalse(NetworkMonitor.isOnline.value)

        NetworkMonitor.setOfflineForTest(false)
        assertFalse(NetworkMonitor.isCurrentlyOffline())
        assertFalse(NetworkMonitor.isOffline.value)
        assertTrue(NetworkMonitor.isOnline.value)
    }

    @Test
    fun `partly downloaded playlist distinguishes downloaded vs unavailable songs and disables empty offline play`() {
        val f0 = createValidAudioFile("track0.flac")
        val f2 = createValidAudioFile("track2.flac")
        val savedMap = mapOf(
            "id0" to fileUriOf(f0),
            "id2" to fileUriOf(f2),
        )
        val playlist = listOf(
            song("id0"),
            song("id1"),
            song("id2"),
            song(SPOTIFY_PENDING_PREFIX + "unmatched"),
        )

        assertTrue(OfflineAvailability.isPlayable(playlist[0], isOffline = true, savedDownloads = savedMap))
        assertFalse(OfflineAvailability.isPlayable(playlist[1], isOffline = true, savedDownloads = savedMap))
        assertTrue(OfflineAvailability.isPlayable(playlist[2], isOffline = true, savedDownloads = savedMap))
        assertFalse(OfflineAvailability.isPlayable(playlist[3], isOffline = true, savedDownloads = savedMap))
        // Unresolved spotify row is still unplayable even online; ordinary cloud row is playable online.
        assertTrue(OfflineAvailability.isPlayable(playlist[1], isOffline = false, savedDownloads = savedMap))
        assertFalse(OfflineAvailability.isPlayable(playlist[3], isOffline = false, savedDownloads = savedMap))

        assertEquals(0, OfflineAvailability.firstPlayableIndex(playlist, isOffline = true, savedDownloads = savedMap))

        val noFirstPlaylist = listOf(song("id1"), song("id2"))
        assertEquals(1, OfflineAvailability.firstPlayableIndex(noFirstPlaylist, isOffline = true, savedDownloads = savedMap))

        val zeroDownloaded = listOf(song("cloud1"), song("cloud2"))
        assertNull(OfflineAvailability.firstPlayableIndex(zeroDownloaded, isOffline = true, savedDownloads = savedMap))
    }

    @Test
    fun `next previous repeat and shuffle timelines skip unavailable songs cleanly`() {
        // Indices: 0 (dl), 1 (unavail), 2 (unavail), 3 (dl), 4 (unavail)
        val playable = listOf(true, false, false, true, false)

        // Forward linear navigation skips 1 & 2, lands on 3, then ends when repeatAll=false.
        assertEquals(3, OfflineAvailability.findNextPlayableIndex(playable, currentIndex = 0, repeatAll = false))
        assertNull(OfflineAvailability.findNextPlayableIndex(playable, currentIndex = 3, repeatAll = false))

        // Repeat All wraps across unavailable index 4 back to 0.
        assertEquals(0, OfflineAvailability.findNextPlayableIndex(playable, currentIndex = 3, repeatAll = true))

        // Previous navigation from 3 skips 2 & 1, lands on 0; wraps back to 3 under repeatAll.
        assertEquals(0, OfflineAvailability.findPreviousPlayableIndex(playable, currentIndex = 3, repeatAll = false))
        assertNull(OfflineAvailability.findPreviousPlayableIndex(playable, currentIndex = 0, repeatAll = false))
        assertEquals(3, OfflineAvailability.findPreviousPlayableIndex(playable, currentIndex = 0, repeatAll = true))

        // Single downloaded song under repeatAll wraps back to itself without looping infinitely.
        val singleDl = listOf(false, false, true, false)
        assertEquals(2, OfflineAvailability.findNextPlayableIndex(singleDl, currentIndex = 2, repeatAll = true))

        // Shuffled order: 0 -> 4 -> 1 -> 3 -> 2 -> 0 (next from 0 skips 4 & 1 and lands on 3).
        val shuffleNext = mapOf(0 to 4, 4 to 1, 1 to 3, 3 to 2, 2 to 0)
        val shuffledTarget = OfflineAvailability.findPlayableInTimeline(
            count = playable.size,
            startIndex = 0,
            timelineStep = { cursor -> shuffleNext[cursor] ?: -1 },
            isPlayable = { playable[it] },
        )
        assertEquals(3, shuffledTarget)
    }

    @Test
    fun `mid-song connection drop advances to next downloaded track and never loops back to failing item`() {
        // Queue: 0 (streaming, failing), 1 (unavailable), 2 (downloaded), 3 (unavailable)
        val playable = listOf(false, false, true, false)
        val nextLinear = mapOf(0 to 1, 1 to 2, 2 to 3, 3 to 0)

        val fallbackIndex = OfflineAvailability.findPlayableInTimeline(
            count = playable.size,
            startIndex = 0,
            excludeStart = true,
            timelineStep = { cursor -> nextLinear[cursor] ?: -1 },
            isPlayable = { playable[it] },
        )
        assertEquals(2, fallbackIndex)

        // When no track in the queue is downloaded at all, returns null instead of looping.
        val nonePlayable = listOf(false, false, false, false)
        val stopped = OfflineAvailability.findPlayableInTimeline(
            count = nonePlayable.size,
            startIndex = 0,
            excludeStart = true,
            timelineStep = { cursor -> nextLinear[cursor] ?: -1 },
            isPlayable = { nonePlayable[it] },
        )
        assertNull(stopped)
    }

    @Test
    fun `deleted download file is detected immediately and treated as not downloaded`() {
        val audioFile = createValidAudioFile("deleted_later.flac")
        val uri = fileUriOf(audioFile)
        val savedMap = mapOf("vid_del" to uri)
        val track = song("vid_del", localUri = uri)

        assertFalse(Downloads.isMissingLocalFile(uri))
        assertTrue(OfflineAvailability.isLocallyPlayable(track, savedMap))

        // User deletes file externally (file manager / storage clean).
        assertTrue(audioFile.delete())

        assertTrue(Downloads.isMissingLocalFile(uri))
        assertFalse(OfflineAvailability.isLocallyPlayable(track, savedMap))
    }
}
