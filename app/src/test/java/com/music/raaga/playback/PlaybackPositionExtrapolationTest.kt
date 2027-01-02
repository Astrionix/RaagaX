package com.music.raaga.playback

import org.junit.Assert.assertEquals
import org.junit.Test

/** Tests for [extrapolatePosition] under steady and changing playback speeds. */
class PlaybackPositionExtrapolationTest {

    @Test
    fun `constant 1x speed extrapolates at normal rate`() {
        val result = extrapolatePosition(
            lastPosition = 10_000,
            lastPositionAtNanos = 0L,
            lastSpeed = 1.0f,
            lastSpeedAtNanos = 0L,
            currentSpeed = 1.0f,
            now = 500_000_000L,
        )
        assertEquals(10_500, result)
    }

    @Test
    fun `constant half speed extrapolates at half rate`() {
        val result = extrapolatePosition(
            lastPosition = 10_000,
            lastPositionAtNanos = 0L,
            lastSpeed = 0.5f,
            lastSpeedAtNanos = 0L,
            currentSpeed = 0.5f,
            now = 500_000_000L,
        )
        assertEquals(10_250, result)
    }

    @Test
    fun `constant one and a half speed extrapolates faster`() {
        val result = extrapolatePosition(
            lastPosition = 10_000,
            lastPositionAtNanos = 0L,
            lastSpeed = 1.5f,
            lastSpeedAtNanos = 0L,
            currentSpeed = 1.5f,
            now = 500_000_000L,
        )
        assertEquals(10_750, result)
    }

    @Test
    fun `constant 2x speed extrapolates at double rate`() {
        val result = extrapolatePosition(
            lastPosition = 10_000,
            lastPositionAtNanos = 0L,
            lastSpeed = 2.0f,
            lastSpeedAtNanos = 0L,
            currentSpeed = 2.0f,
            now = 500_000_000L,
        )
        assertEquals(11_000, result)
    }

    @Test
    fun `zero elapsed time returns the anchored position unchanged`() {
        val result = extrapolatePosition(
            lastPosition = 10_000,
            lastPositionAtNanos = 0L,
            lastSpeed = 1.0f,
            lastSpeedAtNanos = 0L,
            currentSpeed = 1.0f,
            now = 0L,
        )
        assertEquals(10_000, result)
    }

    @Test
    fun `speed change mid-interval splits elapsed time at last speed observation`() {
        val result = extrapolatePosition(
            lastPosition = 10_000,
            lastPositionAtNanos = 0L,
            lastSpeed = 1.0f,
            lastSpeedAtNanos = 500_000_000L,
            currentSpeed = 2.0f,
            now = 1_000_000_000L,
        )
        assertEquals(11_500, result)
    }

    @Test
    fun `speed change right at anchor uses new speed for entire interval`() {
        val result = extrapolatePosition(
            lastPosition = 10_000,
            lastPositionAtNanos = 0L,
            lastSpeed = 1.0f,
            lastSpeedAtNanos = 0L,
            currentSpeed = 2.0f,
            now = 500_000_000L,
        )
        assertEquals(11_000, result)
    }

    @Test
    fun `multiple speed observations accumulate correctly`() {
        val result = extrapolatePosition(
            lastPosition = 0,
            lastPositionAtNanos = 0L,
            lastSpeed = 1.5f,
            lastSpeedAtNanos = 2_000_000_000L,
            currentSpeed = 2.0f,
            now = 3_000_000_000L,
        )
        assertEquals(5_000, result)
    }
}
