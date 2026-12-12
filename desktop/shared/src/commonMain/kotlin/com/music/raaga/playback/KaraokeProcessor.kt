package com.music.raaga.playback

import kotlin.concurrent.Volatile
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Karaoke: takes the lead vocal out of a stereo mix, over interleaved Float32
 * samples, in place. One instance per sink, like [ReverbProcessor].
 *
 * See [KaraokeProcessor] documentation in the app module for signal-flow details.
 */
class KaraokeProcessor(
    /** Called on the audio thread when the input turns out (not) to be processable. */
    private val onUnavailableChanged: (Boolean) -> Unit = {},
    /** Called on the audio thread when the neural vocal takes over or lets go; see [isUsingStems]. */
    private val onNeuralChanged: (Boolean) -> Unit = {},
    /** How long bound-but-unready stems keep the vocal whole before the spectral estimate steps in. */
    private val holdSeconds: Int = HOLD_SECONDS,
) {

    @Volatile
    private var targetEnabled = false

    /** Switches it on or off. From any thread; read on the next block. */
    fun setEnabled(enabled: Boolean) {
        targetEnabled = enabled
    }

    /** Whether the listener has it switched on. */
    val isEnabled: Boolean
        get() = targetEnabled

    @Volatile
    private var targetLevel = 1f

    /** The share of the vocal taken out, 0..1. From any thread; glides there, so a drag doesn't zipper. */
    fun setLevel(level: Float) {
        targetLevel = level.coerceIn(0f, 1f)
    }

    private var level = 1f

    /** Whether samples are being altered right now: on, or off with a crossfade still running. */
    @Volatile
    var isActive: Boolean = false
        private set

    /** Delay the transform adds while it is on, in frames; 0 before [configure]. */
    var latencyFrames = 0
        private set

    private var sampleRate = 0
    private var channelCount = 0

    private var size = 0
    private var hop = 0
    private var window = FloatArray(0)
    private var cosTable = FloatArray(0)
    private var sinTable = FloatArray(0)
    private var bitReverse = IntArray(0)

    private var historyLeft = FloatArray(0)
    private var historyRight = FloatArray(0)
    private var pending = 0

    private var real = FloatArray(0)
    private var imag = FloatArray(0)

    private var band = FloatArray(0)
    private var firstBin = 0
    private var lastBin = 0

    private var powerLeft = FloatArray(0)
    private var powerRight = FloatArray(0)
    private var cross = FloatArray(0)
    private var smoothing = 0f

    private var overlap = FloatArray(0)
    private var centre = FloatArray(hop)

    private var delay = FloatArray(0)
    private var delayAt = 0
    private var warm = 0

    private var glide = 0f
    private var wet = 0f
    private var depth = 0f

    private var sideEnergy = 0f
    private var midEnergy = 0f
    private var energySmoothing = 0f
    private var heardFrames = 0
    private var mono = false
    private var reportedUnavailable = false

    @Volatile
    private var boundStems: VocalStems? = null

    @Volatile
    private var bindCount = 0

    private var staleBind = -1
    private var lastStems: VocalStems? = null

    private var nextFrame = -1L
    private var contiguous = 0L

    private var stemShare = 0f
    private var waiting = 0L
    private val stemBuffer = FloatArray(STEM_BLOCK_FRAMES * 2)

    /** Whether the vocal coming out is the neural model's rather than the spectral estimate. */
    @Volatile
    var isUsingStems: Boolean = false
        private set

    fun bind(stems: VocalStems?) {
        boundStems = stems
        bindCount++
    }

    /** Sizes the transform for [sampleRate]. Allocates; never call it from inside [process]. */
    fun configure(sampleRate: Int, channelCount: Int) {
        this.channelCount = channelCount
        if (sampleRate <= 0 || channelCount < 1) {
            this.sampleRate = 0
            latencyFrames = 0
            return
        }
        if (sampleRate != this.sampleRate) {
            this.sampleRate = sampleRate
            var n = MIN_SIZE
            while (n.toDouble() / sampleRate < WINDOW_SECONDS) n *= 2
            size = n
            hop = n / OVERLAP
            latencyFrames = n
            window = FloatArray(n) { (0.5 - 0.5 * cos(2.0 * PI * it / n)).toFloat() }
            cosTable = FloatArray(n / 2) { cos(-2.0 * PI * it / n).toFloat() }
            sinTable = FloatArray(n / 2) { sin(-2.0 * PI * it / n).toFloat() }
            val bits = n.countTrailingZeroBits()
            bitReverse = IntArray(n) { index ->
                var reversed = 0
                for (bit in 0 until bits) if (index and (1 shl bit) != 0) reversed = reversed or (1 shl (bits - 1 - bit))
                reversed
            }
            historyLeft = FloatArray(n)
            historyRight = FloatArray(n)
            real = FloatArray(n)
            imag = FloatArray(n)
            overlap = FloatArray(n)
            centre = FloatArray(hop)
            val bins = n / 2 + 1
            band = FloatArray(bins) { bandWeight(it.toDouble() * sampleRate / n) }
            firstBin = band.indexOfFirst { it > 0f }.coerceAtLeast(1)
            lastBin = band.indexOfLast { it > 0f }.coerceAtMost(n / 2 - 1)
            powerLeft = FloatArray(bins)
            powerRight = FloatArray(bins)
            cross = FloatArray(bins)
            smoothing = exp(-hop.toDouble() / sampleRate / COHERENCE_SECONDS).toFloat()
            energySmoothing = exp(-hop.toDouble() / sampleRate / MONO_SECONDS).toFloat()
            glide = (1.0 - exp(-1.0 / (GLIDE_SECONDS * sampleRate))).toFloat()
        } else {
            latencyFrames = size
        }
        delay = FloatArray(size * channelCount)
        reset()
    }

    fun reset() {
        clearTransform()
        nextFrame = -1L
    }

    private fun clearTransform() {
        historyLeft.fill(0f)
        historyRight.fill(0f)
        overlap.fill(0f)
        centre.fill(0f)
        powerLeft.fill(0f)
        powerRight.fill(0f)
        cross.fill(0f)
        delay.fill(0f)
        delayAt = 0
        pending = 0
        warm = 0
        wet = 0f
        forgetChannels()
    }

    fun onStreamBoundary() {
        staleBind = bindCount
        nextFrame = -1L
        forgetChannels()
    }

    private fun forgetChannels() {
        sideEnergy = 0f
        midEnergy = 0f
        heardFrames = 0
        mono = false
        report(false)
    }

    fun process(samples: FloatArray, sampleCount: Int, mediaTimeUs: Long = TIME_UNKNOWN) {
        val channels = channelCount
        if (sampleRate <= 0 || channels < 1 || sampleCount < channels) return

        val enabled = targetEnabled
        if (channels < 2) {
            report(enabled)
            return
        }
        if (!isActive) {
            if (!enabled) {
                readStems(samples, sampleCount, mediaTimeUs, watchOnly = true)
                return
            }
            isActive = true
            clearTransform()
            waiting = 0L
            depth = if (boundStems != null) 0f else 1f
        }

        val stemsReady = enabled && readStems(samples, sampleCount, mediaTimeUs)
        if (!stemsReady && stemShare > 0f) stemBuffer.fill(0f)
        val stemTarget = if (stemsReady) 1f else 0f
        val bound = boundStems != null && bindCount != staleBind
        waiting = if (stemsReady || !bound) 0L else waiting + sampleCount / channels
        val holding = bound && waiting < holdSeconds.toLong() * sampleRate
        val levelTarget = targetLevel

        val delaySize = delay.size
        var index = 0
        var frame = 0
        val end = sampleCount - channels + 1
        while (index < end) {
            val left = samples[index]
            val right = samples[index + 1]
            historyLeft[size - hop + pending] = left
            historyRight[size - hop + pending] = right

            val wetTarget = if (enabled && warm >= latencyFrames) 1f else 0f
            wet = if (abs(wetTarget - wet) < SETTLED) wetTarget else wet + glide * (wetTarget - wet)
            depth += glide * ((if (mono || holding) 0f else 1f) - depth)
            stemShare = if (abs(stemTarget - stemShare) < SETTLED) stemTarget else stemShare + glide * (stemTarget - stemShare)
            level += glide * (levelTarget - level)
            val spectral = centre[pending] * depth * (1f - stemShare)
            val removedLeft = (spectral + stemBuffer[2 * frame] * stemShare) * level
            val removedRight = (spectral + stemBuffer[2 * frame + 1] * stemShare) * level
            val dryShare = 1f - wet
            for (channel in 0 until channels) {
                val now = samples[index + channel]
                val delayed = delay[delayAt + channel]
                delay[delayAt + channel] = now
                val processed = when (channel) {
                    0 -> delayed - removedLeft
                    1 -> delayed - removedRight
                    else -> delayed
                }
                samples[index + channel] = now * dryShare + processed * wet
            }
            frame++
            delayAt += channels
            if (delayAt == delaySize) delayAt = 0
            if (warm < latencyFrames) warm++

            if (++pending == hop) {
                pending = 0
                frame()
            }
            index += channels
        }

        val neural = stemShare > 0.5f
        if (!enabled && wet == 0f) {
            isActive = false
            stemShare = 0f
            report(false)
            setNeural(false)
        } else {
            setNeural(neural)
        }
    }

    private fun readStems(samples: FloatArray, sampleCount: Int, mediaTimeUs: Long, watchOnly: Boolean = false): Boolean {
        val stems = boundStems
        val stemsRate = stems?.sampleRate ?: 0
        if (stems == null || bindCount == staleBind || mediaTimeUs == TIME_UNKNOWN ||
            stemsRate != 0 && stemsRate != sampleRate
        ) {
            nextFrame = -1L
            return false
        }
        val frames = sampleCount / channelCount
        val anchor = mediaTimeUs * sampleRate / 1_000_000
        if (stems !== lastStems || nextFrame < 0 || abs(anchor - nextFrame) > sampleRate / DISCONTINUITY_FRACTION) {
            lastStems = stems
            nextFrame = anchor
            contiguous = 0L
            stems.realign()
        }
        val blockFrame = nextFrame
        stems.observe(blockFrame)
        stems.capture(blockFrame, samples, sampleCount, channelCount)
        val ready = !watchOnly && stemsRate == sampleRate && contiguous >= latencyFrames &&
            frames <= STEM_BLOCK_FRAMES && stems.read(blockFrame - latencyFrames, frames, stemBuffer)
        nextFrame += frames
        contiguous += frames
        return ready
    }

    private fun frame() {
        watchForMono()

        val n = size
        for (i in 0 until n) {
            real[i] = historyLeft[i] * window[i]
            imag[i] = historyRight[i] * window[i]
        }
        fft(real, imag)

        val keep = smoothing
        val fresh = 1f - keep
        for (k in 0..n / 2) {
            val mirror = (n - k) and (n - 1)
            if (k < firstBin || k > lastBin) {
                real[k] = 0f; imag[k] = 0f
                real[mirror] = 0f; imag[mirror] = 0f
                continue
            }
            val zr = real[k]
            val zi = imag[k]
            val mr = real[mirror]
            val mi = imag[mirror]
            val leftRe = 0.5f * (zr + mr)
            val leftIm = 0.5f * (zi - mi)
            val rightRe = 0.5f * (zi + mi)
            val rightIm = -0.5f * (zr - mr)

            val pl = keep * powerLeft[k] + fresh * (leftRe * leftRe + leftIm * leftIm)
            val pr = keep * powerRight[k] + fresh * (rightRe * rightRe + rightIm * rightIm)
            val lr = keep * cross[k] + fresh * (leftRe * rightRe + leftIm * rightIm)
            powerLeft[k] = pl
            powerRight[k] = pr
            cross[k] = lr

            val similarity = if (pl + pr > POWER_FLOOR) 2f * lr / (pl + pr) else 0f
            val gain = mask(similarity) * band[k] * 0.5f
            val cr = gain * (leftRe + rightRe)
            val ci = gain * (leftIm + rightIm)
            real[k] = cr
            imag[k] = ci
            real[mirror] = cr
            imag[mirror] = -ci
        }

        for (i in 0 until n) imag[i] = -imag[i]
        fft(real, imag)

        val scale = SYNTHESIS_SCALE / n
        for (i in 0 until n) overlap[i] += real[i] * window[i] * scale
        overlap.copyInto(centre, 0, 0, hop)
        overlap.copyInto(overlap, 0, hop, n)
        overlap.fill(0f, n - hop, n)
        historyLeft.copyInto(historyLeft, 0, hop, n)
        historyRight.copyInto(historyRight, 0, hop, n)
    }

    private fun watchForMono() {
        var side = 0f
        var mid = 0f
        for (i in size - hop until size) {
            val l = historyLeft[i]
            val r = historyRight[i]
            side += (l - r) * (l - r)
            mid += (l + r) * (l + r)
        }
        sideEnergy = energySmoothing * sideEnergy + (1f - energySmoothing) * side / hop
        midEnergy = energySmoothing * midEnergy + (1f - energySmoothing) * mid / hop
        if (heardFrames < sampleRate * MONO_SECONDS) {
            if (mid / hop > SILENCE) heardFrames += hop
            return
        }
        mono = if (mono) sideEnergy < midEnergy * STEREO_RATIO else sideEnergy < midEnergy * MONO_RATIO
        report(mono && targetEnabled && boundStems == null)
    }

    private fun setNeural(neural: Boolean) {
        if (neural == isUsingStems) return
        isUsingStems = neural
        onNeuralChanged(neural)
    }

    private fun report(unavailable: Boolean) {
        if (unavailable == reportedUnavailable) return
        reportedUnavailable = unavailable
        onUnavailableChanged(unavailable)
    }

    private fun fft(re: FloatArray, im: FloatArray) {
        val n = size
        for (i in 0 until n) {
            val j = bitReverse[i]
            if (j > i) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var length = 2
        while (length <= n) {
            val half = length / 2
            val stride = n / length
            var start = 0
            while (start < n) {
                for (k in 0 until half) {
                    val wr = cosTable[k * stride]
                    val wi = sinTable[k * stride]
                    val a = start + k
                    val b = a + half
                    val xr = re[b] * wr - im[b] * wi
                    val xi = re[b] * wi + im[b] * wr
                    re[b] = re[a] - xr
                    im[b] = im[a] - xi
                    re[a] += xr
                    im[a] += xi
                }
                start += length
            }
            length *= 2
        }
    }

    companion object {
        const val TIME_UNKNOWN = Long.MIN_VALUE
        private const val STEM_BLOCK_FRAMES = 16_384
        private const val HOLD_SECONDS = 8
        private const val DISCONTINUITY_FRACTION = 20
        private const val WINDOW_SECONDS = 0.04
        private const val MIN_SIZE = 256
        private const val OVERLAP = 4
        private const val SYNTHESIS_SCALE = 2f / 3f
        private const val COHERENCE_SECONDS = 0.03
        private const val MASK_FLOOR = 0.75f
        private const val MASK_FULL = 0.96f
        private const val LOW_EDGE_HZ = 90.0
        private const val LOW_FULL_HZ = 160.0
        private const val HIGH_FULL_HZ = 8_000.0
        private const val HIGH_EDGE_HZ = 14_000.0
        private const val MONO_RATIO = 1e-3f
        private const val STEREO_RATIO = 3e-3f
        private const val MONO_SECONDS = 1.0
        private const val SILENCE = 1e-7f
        private const val POWER_FLOOR = 1e-12f
        private const val GLIDE_SECONDS = 0.02
        private const val SETTLED = 1e-4f

        private fun mask(similarity: Float): Float {
            val x = ((similarity - MASK_FLOOR) / (MASK_FULL - MASK_FLOOR)).coerceIn(0f, 1f)
            return x * x * (3f - 2f * x)
        }

        private fun bandWeight(hz: Double): Float = when {
            hz <= LOW_EDGE_HZ || hz >= HIGH_EDGE_HZ -> 0f
            hz < LOW_FULL_HZ -> (0.5 - 0.5 * cos(PI * (hz - LOW_EDGE_HZ) / (LOW_FULL_HZ - LOW_EDGE_HZ))).toFloat()
            hz > HIGH_FULL_HZ -> (0.5 + 0.5 * cos(PI * (hz - HIGH_FULL_HZ) / (HIGH_EDGE_HZ - HIGH_FULL_HZ))).toFloat()
            else -> 1f
        }
    }
}
