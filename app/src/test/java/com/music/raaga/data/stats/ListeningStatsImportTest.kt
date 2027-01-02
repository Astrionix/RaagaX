package com.music.raaga.data.stats

import com.music.raaga.data.model.Song
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.YearMonth

/** A month of listening must survive an import, and a file that can't be read. */
@OptIn(ExperimentalCoroutinesApi::class)
class ListeningStatsImportTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var directory: File
    private val month = YearMonth.now().toString()

    @Before
    fun setUp() {
        directory = folder.newFolder("listening")
        ListeningStats.init(directory)
    }

    private fun track(id: String, ms: Long) =
        TrackEntry(id = id, title = id, artist = "Artist", album = "Album", ms = ms, plays = 1)

    private fun bucket(ms: Long, key: String = month) = StoredBucket(
        month = key,
        tracks = listOf(track("imported", ms)),
        days = mapOf(1 to ms),
    )

    private fun play(ms: Long) = ListeningStats.record(
        Song(videoId = "local", title = "Local", artist = "Artist", thumbnailUrl = null),
        ms,
        countsAsPlay = false,
    )

    private fun total() = runBlocking { ListeningStats.exportAll() }.sumOf { it.days.values.sum() }

    @Test
    fun aSaveFromBeforeAnImportNeverOverwritesIt() {
        val saves = StandardTestDispatcher()
        ListeningStats.init(directory, saves)
        play(1_000)
        ListeningStats.flush()

        // The save is still queued when the import runs, and only then goes.
        runBlocking { ListeningStats.importAll(listOf(bucket(9_000_000))) }
        saves.scheduler.advanceUntilIdle()

        assertEquals(bucket(9_000_000), BucketStore(directory).read(month))
    }

    @Test
    fun anUnreadableMonthIsKeptAsideAndNotSavedOver() {
        File(directory, "$month.json").writeText("{ truncated")

        play(1_000)

        assertEquals(1_000L, total())
        val aside = directory.listFiles()!!.single { "unreadable" in it.name }
        assertEquals("{ truncated", aside.readText())
        assertEquals(setOf(month), ListeningStats.unreadableMonths(listOf(month)))
        assertEquals(listOf(YearMonth.parse(month)), ListeningStats.months())
    }

    @Test
    fun aMonthSetAsideIsAddedBackOnceItReads() {
        File(directory, "$month.json.unreadable-1").writeBytes(BucketMath.canonicalBytes(bucket(5_000)))

        play(1_000)

        assertEquals(6_000L, total())
        assertTrue(ListeningStats.unreadableMonths(listOf(month)).isEmpty())
    }

    @Test
    fun aFailedImportLeavesWhatWasHeld() {
        val store = BucketStore(directory)
        store.write("2026-01", bucket(5_000, "2026-01"))
        // A folder where the second month would be staged makes its write fail.
        File(directory, "2026-02.json.import").mkdirs()

        assertThrows(java.io.IOException::class.java) {
            store.replaceAll(listOf(bucket(1, "2026-01"), bucket(1, "2026-02")))
        }

        assertEquals(bucket(5_000, "2026-01"), store.read("2026-01"))
    }

    @Test
    fun anImportReplacesEveryMonth() = runBlocking {
        BucketStore(directory).write("2026-01", bucket(5_000, "2026-01"))
        ListeningStats.importAll(listOf(bucket(7_000, "2026-02")))
        assertEquals(listOf(YearMonth.of(2026, 2)), ListeningStats.months())
        assertEquals(7_000L, total())
    }

    @Test
    fun theTotalCountsListeningWhoseTracksWereTrimmed() = runBlocking {
        ListeningStats.importAll(listOf(bucket(5_000).copy(days = mapOf(1 to 8_000L))))
        assertEquals(8_000L, ListeningStats.summary(ReplayPeriod.ALL_TIME).totalMs)
    }
}
