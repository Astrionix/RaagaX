package com.music.raaga.ui.player

import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import kotlin.math.min
import kotlin.math.roundToInt

/** Concrete H.264 export parameters negotiated for a single export attempt. */
internal data class LyricsVideoExportProfile(
    val width: Int,
    val height: Int,
    val frameRate: Int,
    val bitrate: Int,
)

/** Upper bounds reported by the device's AVC (H.264) encoder, when available. */
internal data class AvcEncoderCaps(
    val maxWidth: Int,
    val maxHeight: Int,
    val maxFrameRate: Int,
    val maxBitrate: Int,
)

/**
 * Picks safe, even-dimension H.264 export tiers for lyrics share videos.
 *
 * Clamps the primary tier to reported hardware encoder limits and supplies
 * deterministic 30 fps / 720p fallback tiers for mid-range and Android 10 devices.
 */
internal object LyricsVideoProfileSelector {

    const val PREFERRED_FPS = 60
    const val SAFE_FPS = 30
    const val PREFERRED_BITRATE = 10_000_000
    const val SAFE_BITRATE = 6_000_000
    const val FALLBACK_BITRATE = 3_500_000
    const val FALLBACK_MAX_LONG_EDGE = 1280
    const val FALLBACK_MAX_SHORT_EDGE = 720
    const val MIN_DIMENSION = 16

    fun buildFallbackLadder(
        requestedWidth: Int,
        requestedHeight: Int,
        caps: AvcEncoderCaps? = null,
    ): List<LyricsVideoExportProfile> {
        val baseW = evenAtLeast(requestedWidth, MIN_DIMENSION)
        val baseH = evenAtLeast(requestedHeight, MIN_DIMENSION)
        val capW = caps?.maxWidth?.takeIf { it >= MIN_DIMENSION }
        val capH = caps?.maxHeight?.takeIf { it >= MIN_DIMENSION }
        val orientedCapW = if (capW != null && capH != null) {
            if (baseW >= baseH) maxOf(capW, capH) else minOf(capW, capH)
        } else capW
        val orientedCapH = if (capW != null && capH != null) {
            if (baseW >= baseH) minOf(capW, capH) else maxOf(capW, capH)
        } else capH
        val capFps = caps?.maxFrameRate?.takeIf { it > 0 } ?: PREFERRED_FPS
        val capBitrate = caps?.maxBitrate?.takeIf { it > 0 } ?: PREFERRED_BITRATE

        val (primaryW, primaryH) = fitWithin(baseW, baseH, orientedCapW, orientedCapH)
        val primary = LyricsVideoExportProfile(
            width = primaryW,
            height = primaryH,
            frameRate = min(PREFERRED_FPS, capFps),
            bitrate = min(PREFERRED_BITRATE, capBitrate),
        )

        val compat = LyricsVideoExportProfile(
            width = primaryW,
            height = primaryH,
            frameRate = min(SAFE_FPS, capFps),
            bitrate = min(SAFE_BITRATE, capBitrate),
        )

        val maxShort = min(FALLBACK_MAX_SHORT_EDGE, orientedCapW?.coerceAtMost(orientedCapH ?: orientedCapW) ?: FALLBACK_MAX_SHORT_EDGE)
        val maxLong = min(FALLBACK_MAX_LONG_EDGE, maxOf(orientedCapW ?: FALLBACK_MAX_LONG_EDGE, orientedCapH ?: FALLBACK_MAX_LONG_EDGE))
        val limitW = if (baseW >= baseH) maxLong else maxShort
        val limitH = if (baseW >= baseH) maxShort else maxLong
        val (safeW, safeH) = fitWithin(baseW, baseH, limitW, limitH)
        val fallback = LyricsVideoExportProfile(
            width = safeW,
            height = safeH,
            frameRate = min(SAFE_FPS, capFps),
            bitrate = min(FALLBACK_BITRATE, capBitrate),
        )

        return listOf(primary, compat, fallback).distinct()
    }

    internal fun evenAtLeast(value: Int, min: Int): Int {
        val minEven = if (min % 2 == 0) min else min + 1
        val clamped = value.coerceAtLeast(minEven)
        return clamped and 1.inv()
    }

    internal fun fitWithin(
        width: Int,
        height: Int,
        maxWidth: Int?,
        maxHeight: Int?,
    ): Pair<Int, Int> {
        val w = width.coerceAtLeast(MIN_DIMENSION)
        val h = height.coerceAtLeast(MIN_DIMENSION)
        val scaleW = if (maxWidth != null && maxWidth >= MIN_DIMENSION && w > maxWidth) {
            maxWidth.toDouble() / w
        } else 1.0
        val scaleH = if (maxHeight != null && maxHeight >= MIN_DIMENSION && h > maxHeight) {
            maxHeight.toDouble() / h
        } else 1.0
        val scale = min(scaleW, scaleH)
        if (scale >= 1.0) return evenAtLeast(w, MIN_DIMENSION) to evenAtLeast(h, MIN_DIMENSION)
        return evenAtLeast((w * scale).roundToInt(), MIN_DIMENSION) to
            evenAtLeast((h * scale).roundToInt(), MIN_DIMENSION)
    }

    fun probeAvcEncoderCaps(
        requestedWidth: Int = 0,
        requestedHeight: Int = 0,
    ): AvcEncoderCaps? {
        val codecs = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { info ->
                    info.isEncoder && info.supportedTypes.any { type ->
                        type.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true)
                    }
                }
        }.getOrNull().orEmpty()
        if (codecs.isEmpty()) return null

        val ordered = codecs.sortedByDescending { info ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                info.isHardwareAccelerated
            } else {
                !info.name.startsWith("OMX.google.", ignoreCase = true)
            }
        }
        val reqW = evenAtLeast(requestedWidth, MIN_DIMENSION).takeIf { requestedWidth >= MIN_DIMENSION }
        val reqH = evenAtLeast(requestedHeight, MIN_DIMENSION).takeIf { requestedHeight >= MIN_DIMENSION }

        for (info in ordered) {
            val caps = runCatching {
                val videoCaps = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities
                    ?: return@runCatching null
                val maxW = videoCaps.supportedWidths.upper
                val maxH = videoCaps.supportedHeights.upper
                val maxBitrate = videoCaps.bitrateRange.upper
                if (maxW < MIN_DIMENSION || maxH < MIN_DIMENSION || maxBitrate <= 0) return@runCatching null
                val probeW: Int?
                val probeH: Int?
                if (reqW != null && reqH != null) {
                    val orientedW = if (reqW >= reqH) maxOf(maxW, maxH) else minOf(maxW, maxH)
                    val orientedH = if (reqW >= reqH) minOf(maxW, maxH) else maxOf(maxW, maxH)
                    val fitted = fitWithin(reqW, reqH, orientedW, orientedH)
                    probeW = fitted.first
                    probeH = fitted.second
                } else {
                    probeW = null
                    probeH = null
                }
                val maxFps = when {
                    probeW != null && probeH != null && videoCaps.isSizeSupported(probeW, probeH) ->
                        runCatching { videoCaps.getSupportedFrameRatesFor(probeW, probeH).upper.toInt() }
                            .getOrDefault(videoCaps.supportedFrameRates.upper)
                    probeW != null && probeH != null && videoCaps.isSizeSupported(probeH, probeW) ->
                        runCatching { videoCaps.getSupportedFrameRatesFor(probeH, probeW).upper.toInt() }
                            .getOrDefault(videoCaps.supportedFrameRates.upper)
                    else -> videoCaps.supportedFrameRates.upper
                }
                if (maxFps <= 0) null else AvcEncoderCaps(maxW, maxH, maxFps, maxBitrate)
            }.getOrNull()
            if (caps != null) return caps
        }
        return null
    }
}
