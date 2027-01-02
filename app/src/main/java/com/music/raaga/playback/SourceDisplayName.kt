package com.music.raaga.playback

import com.music.raaga.data.sources.SourceRegistry

/**
 * The active [StreamChoice] evidence for a YouTube-queued track, reduced to
 * what deciding its displayed source name needs.
 */
internal data class StreamChoiceSource(
    val sourceConfigId: String?,
    val substituted: Boolean,
)

/**
 * The provider name shown for the stream actually serving [mediaId].
 *
 * Precedence is deliberate. Live evidence about the stream being served — an
 * upgrade or the pinned [StreamChoice] — comes before the recorded source map,
 * so a source recorded for an earlier play of the same track cannot keep
 * labelling a later stream from another provider. Only a positively known
 * provider becomes "YouTube"; an unrecognised stream is "Unknown" rather than
 * guessed from the shape of its id.
 */
internal fun resolveSourceDisplayName(
    mediaId: String?,
    isLocal: Boolean,
    upgradeSourceConfigId: String?,
    exactRecorded: String?,
    activeStream: StreamChoiceSource?,
    hasSourceUri: Boolean,
    sourceUriConfigId: String?,
    recordedSource: String?,
): String? {
    if (mediaId == null) return null
    if (isLocal) return "Local Storage"

    fun configuredName(configId: String?): String? =
        configId?.let { SourceRegistry.config(it)?.displayName }?.takeIf { it.isNotBlank() }

    // 1. Forced upgrade stream on the active playback URI.
    configuredName(upgradeSourceConfigId)?.let { return it }

    // 2. The stream pinned as serving this track. This is live evidence and
    // outranks anything recorded for an earlier play of the same id.
    if (activeStream != null) {
        if (activeStream.sourceConfigId != null) {
            return configuredName(activeStream.sourceConfigId) ?: "Unknown"
        }
        return if (activeStream.substituted) "Module" else "YouTube"
    }

    // 3. Exact source recorded for this media item.
    if (!exactRecorded.isNullOrBlank()) return exactRecorded

    // 4. Source-backed track key (e.g. src:<configId>::<trackId>).
    SourceRegistry.parseTrackKey(mediaId)?.let { (configId, _) ->
        return configuredName(configId) ?: "Unknown"
    }

    // 5. Virtual raaga://source?s=... playback URI.
    if (hasSourceUri) {
        return configuredName(sourceUriConfigId) ?: "Unknown"
    }

    // 6. Non-prefixed mediaId fallback to any recorded source.
    if (!recordedSource.isNullOrBlank()) return recordedSource

    // 7. Unknown stays unknown. A YouTube-shaped id or watch URI is not proof
    // of the provider: a source-ranked-above-YouTube addon can serve it.
    return "Unknown"
}
