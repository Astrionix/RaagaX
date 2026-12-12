package com.music.raaga.playback.audio

import android.util.Log
import com.music.raaga.BuildConfig
import com.music.raaga.playback.EqualizerProcessor
import com.music.raaga.playback.KaraokeProcessor
import com.music.raaga.playback.LoudnessProcessor
import com.music.raaga.playback.ReverbProcessor
import com.music.raaga.playback.SpatialAudioProcessor
import com.music.raaga.playback.TransitionFilterProcessor

/**
 * Composite DSP chain executing Raaga's custom audio processors in their canonical sequence:
 *
 * AudioBlock(Float32) -> KaraokeProcessor -> LoudnessProcessor -> SpatialAudioProcessor -> EqualizerProcessor
 *   -> ReverbProcessor -> TransitionFilterProcessor -> AudioBlock(Float32)
 *
 * Operates purely on in-place Float32 audio blocks without intermediate fixed-point quantization,
 * preserving full dynamic range and headroom.
 *
 * ## Why loudness goes first
 *
 * It is the only stage that corrects the *recording* rather than expressing a
 * preference about it, and the only one whose correct value depends on hearing
 * the track as it was mastered. Running it after the equaliser would have it
 * measure the listener's tone curve as though that were part of the
 * recording — a heavy bass boost would read as a loud track and be
 * attenuated, so the equaliser would end up quietly fighting itself. Putting
 * it in front means every stage after it sees tracks arriving at a consistent
 * level, which is also what makes the equaliser's make-up attenuation behave
 * the same way from one song to the next.
 *
 * ## Bit-perfect
 *
 * [bitPerfect] makes [process] return before any stage runs. Every processor
 * here already self-bypasses when its own setting is off, so with all four off
 * the samples come out unchanged anyway — but "unchanged because four separate
 * switches all happen to be off" is not a guarantee, it is a coincidence that
 * has held so far. A listener who left the equaliser on and then turned
 * bit-perfect on is asking for two contradictory things, and the mode has to
 * win without depending on anything else having tidied up first.
 */
class DspChain(
    val spatial: SpatialAudioProcessor = SpatialAudioProcessor(),
    val equalizer: EqualizerProcessor = EqualizerProcessor(),
    val transition: TransitionFilterProcessor = TransitionFilterProcessor(),
    val loudness: LoudnessProcessor = LoudnessProcessor(),
    private val bitPerfect: Boolean = false,
    val reverb: ReverbProcessor = ReverbProcessor(),
    val karaoke: KaraokeProcessor = KaraokeProcessor(),
) : FloatAudioProcessor {

    /**
     * The next block's position in its track, in microseconds, as the sink
     * knows it; lets karaoke line its neural stems up. Unknown by default.
     */
    var blockMediaTimeUs: Long = KaraokeProcessor.TIME_UNKNOWN

    constructor(
        loudness: LoudnessProcessor,
        spatial: SpatialAudioProcessor,
        equalizer: EqualizerProcessor,
        transition: TransitionFilterProcessor,
        bitPerfect: Boolean = false,
        reverb: ReverbProcessor = ReverbProcessor(),
        karaoke: KaraokeProcessor = KaraokeProcessor(),
    ) : this(spatial, equalizer, transition, loudness, bitPerfect, reverb, karaoke)

    private var currentSampleRate: Int = 0
    private var processCounter: Long = 0L

    override fun configure(sampleRate: Int, channelCount: Int) {
        this.currentSampleRate = sampleRate
        karaoke.configure(sampleRate, channelCount)
        loudness.configure(sampleRate, channelCount)
        spatial.configure(sampleRate, channelCount)
        equalizer.configure(sampleRate, channelCount)
        reverb.configure(sampleRate, channelCount)
        transition.configure(sampleRate, channelCount)
    }

    fun onStreamBoundary() {
        loudness.flush()
        karaoke.onStreamBoundary()
    }

    override fun process(block: AudioBlock) {
        if (bitPerfect) return
        if (block.frameCount == 0) return

        if (BuildConfig.DEBUG) {
            processCounter++
            if (processCounter == 1L || processCounter % 500L == 0L) {
                try {
                    val count = processCounter
                    val frames = block.frameCount
                    val sr = currentSampleRate
                    val spatialOn = spatial.enabled
                    val eqOn = equalizer.isEnabled
                    val reverbOn = reverb.isActive
                    val karaokeOn = if (karaoke.isUsingStems) "neural" else karaoke.isActive.toString()
                    val transitionOn = transition.isFiltering
                    val gainDb = loudness.snapshot.appliedGainDb
                    Log.d(
                        TAG,
                        "process() #$count frames=$frames sr=$sr loudness=${gainDb}dB " +
                            "spatial=$spatialOn eq=$eqOn reverb=$reverbOn karaoke=$karaokeOn transition=$transitionOn",
                    )
                } catch (_: Throwable) {
                }
            }
        }

        loudness.holdLimiter = dspNeedsLimiter(
            equalizerShaping = equalizer.isShaping,
            spatialEnabled = spatial.enabled,
            transitionFiltering = transition.isFiltering,
            echoEngaged = transition.isEchoing,
            reverbActive = reverb.isActive,
        )
        karaoke.process(block.samples, block.sampleCount, blockMediaTimeUs)
        loudness.process(block)
        spatial.process(block)
        equalizer.process(block)
        reverb.process(block.samples, block.sampleCount)
        transition.process(block)
    }

    @Suppress("DEPRECATION")
    override fun flush() {
        karaoke.reset()
        loudness.flush()
        spatial.flush()
        equalizer.flush()
        reverb.reset()
        transition.flush()
    }

    override fun reset() {
        processCounter = 0L
        karaoke.reset()
        loudness.reset()
        spatial.reset()
        equalizer.reset()
        reverb.reset()
        transition.reset()
    }

    companion object {
        private const val TAG = "DspChain"
    }
}

/** Whether any stage can lift the mix past full scale and needs the limiter. */
internal fun dspNeedsLimiter(
    equalizerShaping: Boolean,
    spatialEnabled: Boolean,
    transitionFiltering: Boolean,
    echoEngaged: Boolean,
    reverbActive: Boolean = false,
): Boolean = equalizerShaping || spatialEnabled || transitionFiltering || echoEngaged || reverbActive
