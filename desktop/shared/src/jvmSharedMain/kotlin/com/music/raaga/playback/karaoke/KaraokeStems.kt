package com.music.raaga.playback.karaoke

import com.music.raaga.playback.Karaoke
import com.music.raaga.playback.VocalStems
import com.music.raaga.playback.smart.AnalysisLog
import com.music.raaga.playback.smart.MelSpectrogram
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicIntegerArray
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

interface PcmStream : Closeable {
    val sampleRate: Int
    val durationFrames: Long
    fun next(): Array<FloatArray>?
    fun seek(frame: Long): Long = -1L
}

object KaraokeStems {

    private val live = ConcurrentHashMap<String, TrackStems>()
    private val retired = ArrayDeque<TrackStems>()
    private val guard = Any()

    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
    private val wakeLock = Object()
    private var started = false
    private var separator: MdxSeparator? = null
    private var idleSince = 0L
    private var separatorFailedAt = 0L

    @Volatile
    internal var directory: File? = null
        private set

    @Volatile
    private var running: Pair<TrackStems, Int>? = null

    @Volatile
    private var runningFlag = false
    private var loopThread: Thread? = null
    private var alignThread: Thread? = null

    var inferenceThreads: Int = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)

    fun install(directory: File) {
        directory.mkdirs()
        directory.listFiles()?.forEach { runCatching { it.delete() } }
        this.directory = directory
    }

    fun forTrack(key: String, track: String, open: () -> PcmStream?): TrackStems {
        val stems = synchronized(guard) {
            retireOtherKeysLocked(track, key)
            live.getOrPut(key) { TrackStems(key, track, open) }
        }
        stems.lastSeen = System.nanoTime()
        start()
        return stems
    }

    private fun retireOtherKeysLocked(track: String, keepKey: String) {
        val iterator = live.values.iterator()
        while (iterator.hasNext()) {
            val stems = iterator.next()
            if (stems.track == track && stems.key != keepKey) {
                iterator.remove()
                stems.retire()
                retired.addLast(stems)
            }
        }
    }

    fun retainOnly(track: String?) {
        synchronized(guard) {
            val iterator = live.values.iterator()
            while (iterator.hasNext()) {
                val stems = iterator.next()
                if (track != null && stems.track == track) continue
                iterator.remove()
                stems.retire()
                retired.addLast(stems)
            }
        }
        wake()
    }

    fun wake() {
        synchronized(wakeLock) { wakeLock.notifyAll() }
    }

    private fun start() {
        synchronized(guard) {
            if (started) return
            started = true
            runningFlag = true
            loopThread = Thread(::loop, "RaagaKaraoke").apply {
                isDaemon = true
                priority = Thread.NORM_PRIORITY - 1
                start()
            }
            alignThread = Thread(::alignLoop, "RaagaKaraokeAlign").apply {
                isDaemon = true
                start()
            }
        }
    }

    fun shutdown(timeoutMs: Long = 2_000L) {
        val lt: Thread?
        val at: Thread?
        synchronized(guard) {
            runningFlag = false
            started = false
            val iterator = live.values.iterator()
            while (iterator.hasNext()) {
                val stems = iterator.next()
                iterator.remove()
                stems.retire()
                retired.addLast(stems)
            }
            lt = loopThread
            at = alignThread
            loopThread = null
            alignThread = null
        }
        separator?.abort()
        wake()
        lt?.let { runCatching { it.join(timeoutMs) } }
        at?.let { runCatching { it.join(timeoutMs) } }
        synchronized(guard) {
            while (true) (retired.removeFirstOrNull() ?: break).close()
            separator?.close()
            separator = null
        }
    }

    private fun loop() {
        while (runningFlag) {
            while (true) (synchronized(guard) { retired.removeFirstOrNull() } ?: break).close()
            val job = runCatching { nextJob() }
                .onFailure { AnalysisLog.warn("Karaoke scheduling failed", it) }
                .getOrNull()
            if (job == null) {
                idle()
                synchronized(wakeLock) {
                    if (runningFlag) wakeLock.wait(IDLE_WAIT_MS)
                }
                continue
            }
            idleSince = 0L
            runCatching { job() }.onFailure { AnalysisLog.warn("Karaoke separation failed", it) }
            running = null
        }
    }

    private fun alignLoop() {
        while (runningFlag) {
            val shouldPark = live.isEmpty() || (!Karaoke.enabled.value && !Karaoke.warm.value)
            if (shouldPark) {
                synchronized(wakeLock) {
                    if (runningFlag) wakeLock.wait(IDLE_WAIT_MS)
                }
                continue
            }
            runCatching {
                for (stems in live.values) if (stems.captured) stems.align()
                val (stems, index) = running ?: return@runCatching
                if (!stems.wants(index)) separator?.abort()
            }.onFailure { AnalysisLog.warn("Karaoke alignment failed", it) }
            Thread.sleep(ALIGN_POLL_MS)
        }
    }

    private fun idle() {
        val now = System.nanoTime()
        if (idleSince == 0L) idleSince = now
        if (now - idleSince > RELEASE_AFTER_NANOS && separator != null) {
            separator?.close()
            separator = null
        }
    }

    private fun nextJob(): (() -> Unit)? {
        val enabled = Karaoke.enabled.value
        if (!enabled && !Karaoke.warm.value) return null
        if (!KaraokeModel.installed) return null
        val now = System.nanoTime()
        if (separatorFailedAt != 0L && now - separatorFailedAt < RELEASE_AFTER_NANOS) return null
        var best: (() -> Unit)? = null
        var bestRank = Long.MAX_VALUE
        for (stems in live.values) {
            if (now - stems.lastSeen > ACTIVE_NANOS) continue
            if (stems.sampleRate == 0) {
                if (stems.openFailedAt != 0L && now - stems.openFailedAt < RETRY_NANOS) continue
                return { stems.open() }
            }
            val (index, rank) = stems.nextSegment(now, wholeSong = enabled) ?: continue
            if (rank < bestRank) {
                bestRank = rank
                best = {
                    val separator = separator()
                    running = stems to index
                    stems.separate(index, separator)
                }
            }
        }
        return best
    }

    private fun separator(): MdxSeparator {
        separator?.let { return it }
        return runCatching { MdxSeparator(KaraokeModel.path(), inferenceThreads, KaraokeModel.model) }
            .onFailure { separatorFailedAt = System.nanoTime() }
            .getOrThrow()
            .also { separator = it }
    }

    internal const val AHEAD_SECONDS = 30
    internal const val SEEK_PREROLL_SECONDS = 10
    internal const val CROSSFADE_FRAMES = 1_024
    private const val IDLE_WAIT_MS = 250L
    private const val ALIGN_POLL_MS = 20L
    private const val ACTIVE_NANOS = 15_000_000_000L
    internal const val RETRY_NANOS = 3_000_000_000L
    private const val RELEASE_AFTER_NANOS = 60_000_000_000L
}

class TrackStems internal constructor(
    val key: String,
    val track: String,
    open: () -> PcmStream?,
    private val model: MdxModel = KaraokeModel.model,
    private val directory: File? = KaraokeStems.directory,
) : VocalStems, Closeable {

    private val audio = TrackAudio(open)

    @Volatile
    override var sampleRate = 0
        private set

    @Volatile
    internal var lastSeen = System.nanoTime()

    @Volatile
    internal var openFailedAt = 0L

    @Volatile
    private var segmentFrames = 0
    private var context = 0
    private var context44 = 0
    private var segmentCount = 0
    private var span = 0

    @Volatile
    private var store: SegmentStore? = null

    @Volatile
    private var done = AtomicIntegerArray(0)
    private var nextIsland = 0
    private val failedAt = HashMap<Int, Long>()
    private var peak = 0f

    private var session = -1
    private var sessionIsland = -1
    private var sessionShift = 0L

    @Volatile
    private var playhead = -1L

    @Volatile
    private var offset = 0L

    @Volatile
    private var aligned = false

    @Volatile
    private var alignedIsland = -1

    @Volatile
    private var lastOffset = Long.MIN_VALUE

    private val captureBuffer = FloatArray(CAPTURE_FRAMES)
    private var captureFrame = -1L
    private var captureFill = 0

    @Volatile
    private var captureWanted = CAPTURE_FRAMES

    @Volatile
    internal var captured = false
        private set

    @Volatile
    private var captureEpoch = 0

    @Volatile
    private var restartCapture = false

    @Volatile
    private var closed = false

    private var readBuffer = ByteArray(0)

    override fun observe(frame: Long) {
        playhead = frame
        lastSeen = System.nanoTime()
    }

    override fun realign() {
        if (aligned) lastOffset = offset
        captureWanted = if (lastOffset != Long.MIN_VALUE) FAST_CAPTURE_FRAMES else CAPTURE_FRAMES
        aligned = false
        restartCapture = true
        captureEpoch++
    }

    override fun capture(frame: Long, samples: FloatArray, sampleCount: Int, channels: Int) {
        if (aligned) return
        if (restartCapture) {
            restartCapture = false
            captured = false
            captureFill = 0
        }
        if (captured) return
        val wanted = captureWanted
        if (captureFill > 0 && frame != captureFrame + captureFill) captureFill = 0
        if (captureFill == 0) captureFrame = frame
        var index = 0
        while (index + channels <= sampleCount && captureFill < wanted) {
            val right = if (channels > 1) samples[index + 1] else samples[index]
            captureBuffer[captureFill++] = 0.5f * (samples[index] + right)
            index += channels
        }
        if (captureFill >= wanted) captured = true
    }

    override fun read(frame: Long, frames: Int, into: FloatArray): Boolean {
        val g = segmentFrames.toLong()
        val store = store
        if (!aligned || g == 0L || store == null || closed || into.size < frames * 2) return false
        val island = alignedIsland + 1
        val start = frame + offset
        val end = start + frames
        val fade = KaraokeStems.CROSSFADE_FRAMES
        val first = (start - fade).floorDiv(g).coerceAtLeast(0L)
        val last = (end - 1 + fade).floorDiv(g).coerceAtMost(segmentCount - 1L)
        if (first > last) return false
        for (k in first..last) if (done.get(k.toInt()) != island) return false
        into.fill(0f, 0, frames * 2)
        for (k in first..last) {
            val slotStart = k * g - fade
            val from = max(start, slotStart)
            val to = min(end, slotStart + span)
            if (to <= from) continue
            val count = (to - from).toInt()
            val bytes = count * BYTES_PER_FRAME
            if (readBuffer.size < bytes) readBuffer = ByteArray(bytes * 2)
            if (!store.read(k.toInt(), (from - slotStart).toInt(), count, readBuffer)) return false
            val target = ((from - start) * 2).toInt()
            for (i in 0 until count) {
                into[target + 2 * i] += shortAt(readBuffer, 6 * i) / SCALE
                into[target + 2 * i + 1] += shortAt(readBuffer, 6 * i + 2) / SCALE
            }
        }
        return true
    }

    internal fun open(): Boolean {
        val directory = directory
        if (directory == null || !audio.open()) {
            openFailedAt = System.nanoTime()
            return false
        }
        val rate = audio.sampleRate
        val kept44 = MdxSeparator.CHUNK - 2 * model.trim
        val common = gcd(rate, MdxSeparator.SAMPLE_RATE)
        val native = rate / common
        val resampled = MdxSeparator.SAMPLE_RATE / common
        val multiple = (model.trim + RESAMPLER_MARGIN + resampled - 1) / resampled
        context = multiple * native
        context44 = multiple * resampled
        val g = (kept44 * rate.toLong() / MdxSeparator.SAMPLE_RATE).toInt()
        val frames = audio.durationFrames.takeIf { it > 0 } ?: (UNKNOWN_DURATION_SECONDS * rate.toLong())
        segmentCount = ((frames + g - 1) / g).toInt()
        span = g + 2 * KaraokeStems.CROSSFADE_FRAMES
        val opened = runCatching {
            SegmentStore(File(directory, "${key.hashCode().toUInt()}-${System.nanoTime()}.stems"), span)
        }.onFailure { AnalysisLog.warn("Karaoke cache unavailable", it) }.getOrNull()
        if (opened == null || closed) {
            opened?.close()
            audio.close()
            openFailedAt = System.nanoTime()
            return false
        }
        store = opened
        done = AtomicIntegerArray(segmentCount)
        segmentFrames = g
        sampleRate = rate
        openFailedAt = 0L
        return true
    }

    private fun position(): Long = max(0L, playhead) + when {
        aligned -> offset
        lastOffset != Long.MIN_VALUE -> lastOffset
        else -> 0L
    }

    private fun window(): IntRange {
        val g = segmentFrames.toLong()
        val position = position()
        val first = (position - KaraokeStems.CROSSFADE_FRAMES).floorDiv(g)
            .coerceIn(0L, segmentCount - 1L).toInt()
        val last = (position + KaraokeStems.AHEAD_SECONDS * sampleRate.toLong()) / g
        return first..max(first.toLong(), min(segmentCount - 1L, last)).toInt()
    }

    internal fun wants(index: Int): Boolean {
        if (playhead < 0 || segmentFrames == 0) return true
        val window = window()
        return index in window || window.all { done.get(it) != 0 }
    }

    internal fun nextSegment(now: Long, wholeSong: Boolean): Pair<Int, Long>? {
        if (playhead < 0 || closed) return null
        val g = segmentFrames.toLong()
        val position = position()
        fun usable(index: Int): Boolean {
            if (done.get(index) != 0) return false
            val failed = failedAt[index] ?: return true
            return now - failed >= KaraokeStems.RETRY_NANOS
        }
        val window = window()
        for (index in window) if (usable(index)) return index to (index * g - position)
        if (!wholeSong) return null
        for (index in window.last + 1 until segmentCount) if (usable(index)) return index to WHOLE_SONG_RANK + index
        for (index in 0 until window.first) if (usable(index)) return index to 2 * WHOLE_SONG_RANK + index
        return null
    }

    internal fun separate(index: Int, separator: ChunkSeparator) {
        val store = store ?: return
        val started = System.nanoTime()
        val rate = sampleRate
        val g = segmentFrames
        val lag = ISLAND_LAG
        val regionStart = index.toLong() * g - context
        val regionFrames = g + 2 * context
        val wideLeft = FloatArray(regionFrames + 2 * lag)
        val wideRight = FloatArray(regionFrames + 2 * lag)
        val preroll = KaraokeStems.SEEK_PREROLL_SECONDS * rate
        val sessionBefore = audio.session
        if (!audio.read(regionStart - lag + sessionShift, wideLeft, wideRight, preroll)) {
            failedAt[index] = System.nanoTime()
            return
        }
        if (audio.session != sessionBefore || audio.session != session) {
            session = audio.session
            sessionIsland = -1
            sessionShift = 0L
            if (!audio.read(regionStart - lag, wideLeft, wideRight, preroll)) {
                failedAt[index] = System.nanoTime()
                return
            }
            session = audio.session
        }
        var slide = 0
        if (sessionIsland < 0) {
            val neighbour = listOf(index - 1, index + 1).firstOrNull { it in 0 until segmentCount && done.get(it) != 0 }
            if (neighbour == null) {
                sessionIsland = nextIsland++
            } else {
                slide = matchNeighbour(index, neighbour, wideLeft, wideRight, 0) ?: run {
                    failedAt[index] = System.nanoTime()
                    return
                }
                sessionShift += slide
                sessionIsland = done.get(neighbour) - 1
            }
        }
        for (neighbour in listOf(index - 1, index + 1)) {
            if (neighbour !in 0 until segmentCount) continue
            val island = done.get(neighbour) - 1
            if (island < 0 || island == sessionIsland) continue
            val drift = matchNeighbour(index, neighbour, wideLeft, wideRight, slide)
            when {
                drift == 0 -> relabel(island, sessionIsland)
                drift != null && island == alignedIsland && aligned -> {
                    drop(sessionIsland)
                    slide += drift
                    sessionShift += drift
                    sessionIsland = island
                }
                else -> drop(island)
            }
        }

        val left = wideLeft.copyOfRange(lag + slide, lag + slide + regionFrames)
        val right = wideRight.copyOfRange(lag + slide, lag + slide + regionFrames)
        val decoded = System.nanoTime()
        val left44 = resample(left, rate, MdxSeparator.SAMPLE_RATE) ?: return
        val right44 = resample(right, rate, MdxSeparator.SAMPLE_RATE) ?: return

        val chunk = MdxSeparator.CHUNK
        val chunkStart = context44 - model.trim
        val inLeft = FloatArray(chunk)
        val inRight = FloatArray(chunk)
        val available = min(chunk, left44.size - chunkStart)
        left44.copyInto(inLeft, 0, chunkStart, chunkStart + available)
        right44.copyInto(inRight, 0, chunkStart, chunkStart + available)
        var chunkPeak = 0f
        for (i in 0 until chunk) chunkPeak = max(chunkPeak, max(abs(inLeft[i]), abs(inRight[i])))
        peak = max(peak, chunkPeak)
        val scale = max(peak, MIN_PEAK)
        for (i in 0 until chunk) {
            inLeft[i] /= scale
            inRight[i] /= scale
        }
        val vocalLeft = FloatArray(chunk)
        val vocalRight = FloatArray(chunk)
        try {
            separator.separate(inLeft, inRight, vocalLeft, vocalRight)
        } catch (_: MdxSeparator.Aborted) {
            AnalysisLog.warn("karaoke $key segment $index called off after ${(System.nanoTime() - started) / 1_000_000} ms")
            return
        }
        val inferred = System.nanoTime()

        val gain = scale * model.compensate
        val placedLeft = FloatArray(left44.size)
        val placedRight = FloatArray(left44.size)
        for (i in 0 until available) {
            placedLeft[chunkStart + i] = vocalLeft[i] * gain
            placedRight[chunkStart + i] = vocalRight[i] * gain
        }
        val backLeft = resample(placedLeft, MdxSeparator.SAMPLE_RATE, rate) ?: return
        val backRight = resample(placedRight, MdxSeparator.SAMPLE_RATE, rate) ?: return

        val fade = KaraokeStems.CROSSFADE_FRAMES
        val slot = ByteArray(span * BYTES_PER_FRAME)
        for (n in 0 until span) {
            val source = context - fade + n
            val weight = when {
                n < 2 * fade && index > 0 -> rampIn(n, fade)
                n >= g -> 1f - rampIn(n - g, fade)
                else -> 1f
            }
            putShort(slot, n * BYTES_PER_FRAME, quantise(backLeft.getOrElse(source) { 0f } * weight))
            putShort(slot, n * BYTES_PER_FRAME + 2, quantise(backRight.getOrElse(source) { 0f } * weight))
            putShort(slot, n * BYTES_PER_FRAME + 4, quantise(0.5f * (left[source] + right[source])))
        }
        if (closed || !store.write(index, slot)) return
        done.set(index, sessionIsland + 1)
        failedAt.remove(index)
        AnalysisLog.warn(
            "karaoke $key segment $index: decode ${(decoded - started) / 1_000_000} ms, " +
                "model ${(inferred - decoded) / 1_000_000} ms, total ${(System.nanoTime() - started) / 1_000_000} ms " +
                "for ${g * 1000L / rate} ms of audio",
        )
    }

    private fun matchNeighbour(index: Int, neighbour: Int, left: FloatArray, right: FloatArray, slide: Int): Int? {
        val store = store ?: return null
        val g = segmentFrames.toLong()
        val fade = KaraokeStems.CROSSFADE_FRAMES
        val regionStart = index * g - context
        val from = max(neighbour * g, regionStart)
        val to = min((neighbour + 1) * g, regionStart + g + 2 * context)
        val length = (to - from).toInt()
        if (length < MIN_OVERLAP) return null
        val buffer = ByteArray(length * BYTES_PER_FRAME)
        if (!store.read(neighbour, (from - (neighbour * g - fade)).toInt(), length, buffer)) return null
        val reference = FloatArray(length) { shortAt(buffer, 6 * it + 4) / SCALE }
        val mono = FloatArray(left.size) { 0.5f * (left[it] + right[it]) }
        val base = (from - regionStart).toInt() + ISLAND_LAG + slide
        val (shift, score) = slideOnto(reference, mono, base, ISLAND_LAG)
        AnalysisLog.warn("karaoke $key segment $index meets $neighbour at $shift frames, correlation $score")
        return if (score < MIN_CORRELATION) null else shift
    }

    private fun relabel(from: Int, to: Int) {
        for (k in 0 until segmentCount) if (done.get(k) == from + 1) done.set(k, to + 1)
        if (alignedIsland == from) alignedIsland = to
    }

    private fun drop(island: Int) {
        AnalysisLog.warn("karaoke $key: island $island dropped to be separated again")
        for (k in 0 until segmentCount) if (done.get(k) == island + 1) done.set(k, 0)
        if (alignedIsland == island) realign()
    }

    internal fun align() {
        if (aligned) {
            captured = false
            return
        }
        val store = store ?: return
        val g = segmentFrames.toLong()
        if (g == 0L) return
        val epoch = captureEpoch
        val frame = captureFrame
        val length = captureWanted
        val near = if (lastOffset != Long.MIN_VALUE && length == FAST_CAPTURE_FRAMES) lastOffset else 0L
        val lag = if (length == FAST_CAPTURE_FRAMES) FAST_LAG else MAX_LAG
        val start = frame + near - lag
        val end = frame + near + length + lag
        val firstK = (max(0L, start) / g).toInt()
        val lastK = (end / g).toInt().coerceAtMost(segmentCount - 1)
        if (firstK > lastK) return
        val island = done.get(firstK)
        if (island == 0) return
        for (k in firstK..lastK) if (done.get(k) != island) return

        val reference = FloatArray((end - start).toInt())
        val fade = KaraokeStems.CROSSFADE_FRAMES
        val buffer = ByteArray(span * BYTES_PER_FRAME)
        for (k in firstK..lastK) {
            val from = max(start, k * g)
            val to = min(end, (k + 1) * g)
            if (to <= from) continue
            val count = (to - from).toInt()
            if (!store.read(k, (from - (k * g - fade)).toInt(), count, buffer)) return
            for (i in 0 until count) reference[(from - start).toInt() + i] = shortAt(buffer, 6 * i + 4) / SCALE
        }
        val snapshot = captureBuffer.copyOf(length)
        captured = false
        var energy = 0.0
        for (value in snapshot) energy += value * value
        if (energy / snapshot.size < SILENT_ENERGY) {
            restartCapture = true
            return
        }
        val (shift, score) = slideOnto(snapshot, reference, lag, lag)
        if (epoch != captureEpoch) return
        AnalysisLog.warn(
            "karaoke $key aligned at ${near + shift} frames, correlation $score" +
                if (length == FAST_CAPTURE_FRAMES) " (fast)" else "",
        )
        if (score < MIN_CORRELATION) {
            lastOffset = Long.MIN_VALUE
            captureWanted = CAPTURE_FRAMES
            restartCapture = true
            return
        }
        offset = near + shift
        alignedIsland = island - 1
        aligned = true
    }

    private fun slideOnto(fixed: FloatArray, moving: FloatArray, base: Int, lag: Int): Pair<Int, Double> {
        fun correlation(shift: Int, length: Int): Double {
            var dot = 0.0
            var power = 0.0
            var own = 0.0
            for (i in 0 until length) {
                val r = moving.getOrElse(base + shift + i) { 0f }
                dot += fixed[i] * r
                power += r * r
                own += fixed[i] * fixed[i]
            }
            return if (power <= 0.0 || own <= 0.0) 0.0 else dot / sqrt(power * own)
        }
        var bestShift = 0
        var bestScore = -1.0
        val coarse = min(fixed.size, max(fixed.size / 4, 2_048))
        for (shift in -lag..lag) {
            val score = correlation(shift, coarse)
            if (score > bestScore) {
                bestScore = score
                bestShift = shift
            }
        }
        return bestShift to correlation(bestShift, fixed.size)
    }

    private fun resample(samples: FloatArray, from: Int, to: Int): FloatArray? =
        if (from == to) samples else MelSpectrogram.resample(samples, from.toDouble(), to.toDouble())

    internal fun retire() {
        closed = true
        aligned = false
    }

    override fun close() {
        retire()
        audio.close()
        store?.close()
        store = null
    }

    private companion object {
        const val RESAMPLER_MARGIN = 64
        const val CAPTURE_FRAMES = 16_384
        const val FAST_CAPTURE_FRAMES = 4_096
        const val MAX_LAG = 4_800
        const val FAST_LAG = 256
        const val ISLAND_LAG = 2_400
        const val MIN_OVERLAP = 2_048
        const val MIN_CORRELATION = 0.9
        const val SILENT_ENERGY = 1e-6
        const val MIN_PEAK = 1e-3f
        const val BYTES_PER_FRAME = 6
        const val SCALE = 32_767f
        const val UNKNOWN_DURATION_SECONDS = 900L
        const val WHOLE_SONG_RANK = 1L shl 40

        fun shortAt(bytes: ByteArray, at: Int): Short =
            ((bytes[at + 1].toInt() shl 8) or (bytes[at].toInt() and 0xFF)).toShort()

        fun putShort(bytes: ByteArray, at: Int, value: Short) {
            bytes[at] = value.toByte()
            bytes[at + 1] = (value.toInt() shr 8).toByte()
        }

        fun quantise(value: Float): Short = (value * SCALE).roundToInt().coerceIn(-32_768, 32_767).toShort()

        fun rampIn(n: Int, fade: Int): Float {
            val s = sin(PI / 2 * (n + 0.5) / (2 * fade))
            return (s * s).toFloat()
        }

        tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
    }
}

private class SegmentStore(private val file: File, span: Int) : Closeable {
    private val raf = RandomAccessFile(file, "rw")
    private val channel: FileChannel = raf.channel
    private val slotBytes = span.toLong() * 6

    fun write(index: Int, data: ByteArray): Boolean = runCatching {
        val buf = ByteBuffer.wrap(data)
        var at = index * slotBytes
        while (buf.hasRemaining()) at += channel.write(buf, at)
        true
    }.getOrDefault(false)

    fun read(index: Int, from: Int, count: Int, into: ByteArray): Boolean = runCatching {
        val length = count * 6
        val buf = ByteBuffer.wrap(into, 0, length)
        var at = index * slotBytes + from.toLong() * 6
        while (buf.hasRemaining()) {
            val read = channel.read(buf, at)
            if (read < 0) return@runCatching false
            at += read
        }
        true
    }.getOrDefault(false)

    override fun close() {
        runCatching { channel.close() }
        runCatching { raf.close() }
        file.delete()
    }
}

internal class TrackAudio(private val factory: () -> PcmStream?) : Closeable {

    private var stream: PcmStream? = null
    var sampleRate = 0
        private set
    var durationFrames = -1L
        private set
    var session = 0
        private set

    private var left = FloatArray(0)
    private var right = FloatArray(0)
    private var bufferStart = 0L
    private var bufferFrames = 0
    private var ended = false

    fun open(): Boolean {
        restart()
        return stream != null
    }

    private fun restart() {
        runCatching { stream?.close() }
        stream = runCatching { factory() }.getOrNull()
        sampleRate = stream?.sampleRate ?: 0
        durationFrames = stream?.durationFrames ?: -1L
        bufferStart = 0L
        bufferFrames = 0
        ended = false
        session++
    }

    private fun seekNear(from: Long, preroll: Int) {
        val target = max(0L, from - preroll)
        val source = stream
        val landed = if (target == 0L || source == null) -1L else runCatching { source.seek(target) }.getOrDefault(-1L)
        if (landed < 0 || landed > from) {
            restart()
            return
        }
        bufferStart = landed
        bufferFrames = 0
        ended = false
        session++
    }

    fun read(start: Long, outLeft: FloatArray, outRight: FloatArray, preroll: Int = 0): Boolean {
        val count = outLeft.size
        val end = start + count
        val from = max(start, 0L)
        if (stream == null) restart()
        if (from < bufferStart || from > bufferStart + bufferFrames + max(preroll, MIN_JUMP_FRAMES)) {
            seekNear(from, preroll)
        }
        val source = stream ?: return false
        while (!ended && bufferStart + bufferFrames < end) {
            val chunk = try {
                source.next()
            } catch (_: Exception) {
                runCatching { source.close() }
                stream = null
                return false
            }
            if (chunk == null) {
                val decoded = bufferStart + bufferFrames
                if (durationFrames > 0 && decoded < durationFrames * 98 / 100) {
                    runCatching { source.close() }
                    stream = null
                    return false
                }
                ended = true
                break
            }
            append(chunk[0], chunk[1], keepFrom = from)
        }
        for (i in 0 until count) {
            val at = start + i - bufferStart
            if (at in 0 until bufferFrames) {
                outLeft[i] = left[at.toInt()]
                outRight[i] = right[at.toInt()]
            } else {
                outLeft[i] = 0f
                outRight[i] = 0f
            }
        }
        return true
    }

    private fun append(chunkLeft: FloatArray, chunkRight: FloatArray, keepFrom: Long) {
        val drop = (keepFrom - bufferStart).coerceIn(0L, bufferFrames.toLong()).toInt()
        if (drop > 0) {
            left.copyInto(left, 0, drop, bufferFrames)
            right.copyInto(right, 0, drop, bufferFrames)
            bufferFrames -= drop
            bufferStart += drop
        }
        val needed = bufferFrames + chunkLeft.size
        if (needed > left.size) {
            val capacity = max(needed, left.size * 3 / 2 + 4_096)
            left = left.copyOf(capacity)
            right = right.copyOf(capacity)
        }
        chunkLeft.copyInto(left, bufferFrames)
        chunkRight.copyInto(right, bufferFrames)
        bufferFrames = needed
    }

    override fun close() {
        runCatching { stream?.close() }
        stream = null
    }

    private companion object {
        const val MIN_JUMP_FRAMES = 480_000
    }
}
