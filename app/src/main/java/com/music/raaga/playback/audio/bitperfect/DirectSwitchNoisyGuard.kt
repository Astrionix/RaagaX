package com.music.raaga.playback.audio.bitperfect

import android.os.SystemClock

/**
 * Distinguishes an `ACTION_AUDIO_BECOMING_NOISY` broadcast triggered by our
 * own direct USB driver claiming or releasing a DAC from a real headphone
 * disconnect.
 *
 * Claiming a DAC detaches Android's kernel USB audio driver, so Android sees
 * the USB audio output disappear and broadcasts becoming-noisy — often while
 * [UsbDirectTransport.open] is still running its volume control transfers and
 * before it returns. Marking the switch before detaching the kernel driver
 * closes that race, while requiring the USB device to still be attached
 * ensures a genuine unplug still pauses playback.
 */
internal class DirectSwitchNoisyGuard(
    private val windowMs: Long = DEFAULT_WINDOW_MS,
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
) {
    private var inFlight = 0
    private var lastSwitchedAtMs = NO_SWITCH

    @Synchronized
    fun beginSwitch() {
        inFlight++
        lastSwitchedAtMs = clock()
    }

    @Synchronized
    fun endSwitch() {
        if (inFlight > 0) inFlight--
        lastSwitchedAtMs = clock()
    }

    @Synchronized
    fun recordSwitch() {
        lastSwitchedAtMs = clock()
    }

    @Synchronized
    fun isSelfInducedNoisy(directModeEnabled: Boolean, usbAudioDeviceAttached: Boolean): Boolean {
        if (!directModeEnabled || !usbAudioDeviceAttached) return false
        if (inFlight > 0) return true
        val switchedAt = lastSwitchedAtMs
        if (switchedAt == NO_SWITCH) return false
        val elapsed = clock() - switchedAt
        return elapsed in 0L..windowMs
    }

    companion object {
        const val DEFAULT_WINDOW_MS = 3_000L
        private const val NO_SWITCH = Long.MIN_VALUE
    }
}
