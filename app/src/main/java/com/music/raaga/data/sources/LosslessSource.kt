package com.music.raaga.data.sources

import com.music.raaga.data.TrackLog
import com.music.raaga.data.model.Song
import com.music.raaga.data.settings.AppSettings
import com.music.raaga.data.settings.AudioQuality
import com.music.raaga.data.sources.lossless.LosslessProvider
import com.music.raaga.data.sources.lossless.VerificationRequired
import com.music.raaga.playback.StreamContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch

/**
 * The built-in Tidal or Qobuz source. Silent — no search, no stream — until the listener has
 * passed the broker's one-time check from the sources screen, so an unverified source costs the
 * resolver nothing.
 */
class LosslessSource(
    override val config: SourceConfig,
) : MusicSource, SourceRegistry.ConfigBacked {

    val provider: LosslessProvider = providerFor(config.kind)

    override val configId: String get() = config.id
    override val kind: SourceKind get() = config.kind
    override val displayName: String get() = config.label.ifBlank { kind.label }

    override suspend fun health(): SourceHealth =
        if (provider.session.verified.value) SourceHealth.Ok("Verified") else SourceHealth.Rejected("Verifies when turned on")

    override suspend fun search(query: String, limit: Int, waitForAll: Boolean, request: StreamRequest?): List<Song> {
        if (!provider.session.verified.value) return emptyList()
        return provider.search(query, limit).map { track ->
            Song(
                videoId = SourceRegistry.trackKey(config.id, track.id),
                title = track.title,
                artist = track.artist.ifBlank { "Unknown Artist" },
                albumName = track.album,
                thumbnailUrl = track.coverUrl,
                durationText = track.durationSec?.let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" },
                sourceQuality = "LOSSLESS",
                isExplicit = track.explicit,
            )
        }
    }

    override suspend fun stream(trackId: String, request: StreamRequest): SourceStream? {
        if (!provider.session.verified.value) return null
        val stream = try {
            provider.stream(trackId)
        } catch (e: VerificationRequired) {
            TrackLog.w(TAG, "${provider.label}: verification expired; verify again on the Sources screen")
            currentCoroutineContext()[SourceResolver.SourceFailures]?.any = true
            return null
        } ?: return null
        stream.transport?.let { StreamContainer.declare(stream.url, it) }
        TrackLog.d(TAG, "  ${provider.label} ${stream.format.summary} ${stream.url.take(96)}")
        return SourceStream(url = stream.url, format = stream.format)
    }

    companion object {
        private const val TAG = "Raaga"

        fun providerFor(kind: SourceKind): LosslessProvider = when (kind) {
            SourceKind.QOBUZ -> LosslessProvider.Qobuz
            else -> LosslessProvider.Tidal
        }

        /**
         * The switch is the only control: turning it on always verifies afresh (the old session
         * is dropped first), turning it off drops the session. Returns the provider to verify, or null.
         */
        fun toggled(on: Boolean, provider: LosslessProvider): LosslessProvider? {
            provider.session.forget()
            return provider.takeIf { on }
        }

        /** [provider]'s session losses, starting with one already standing when collection begins. */
        fun lossesOf(provider: LosslessProvider): Flow<Unit> =
            provider.session.lost.onSubscription { if (provider.session.expired.value) emit(Unit) }

        fun kindOf(provider: LosslessProvider): SourceKind =
            if (provider == LosslessProvider.Qobuz) SourceKind.QOBUZ else SourceKind.TIDAL

        /** Whether lossless is in use: the quality for the connection in hand asks for it. */
        val losslessInUse: Flow<Boolean> = combine(
            AppSettings.audioQualityWifi, AppSettings.audioQualityCellular,
            AppSettings.meteredConnection, AppSettings.streamCeilingOverride,
        ) { _, _, _, _ -> AppSettings.effectiveAudioQuality == AudioQuality.LOSSLESS }

        private fun switchOffInRegistry(provider: LosslessProvider): Boolean {
            val on = SourceRegistry.configs.value.filter { it.kind == kindOf(provider) && it.enabled }
            on.forEach { SourceRegistry.setEnabled(it.id, false) }
            return on.isNotEmpty()
        }

        /** How often a held session's end date is compared with the clock. */
        const val CHECK_EVERY_MS = 5 * 60_000L

        /**
         * A lost session switches its source off at once, so the switch and its status are never
         * wrong, whatever the quality. The notice waits until lossless is in use; on a capped
         * quality the user is told when they come back to it.
         */
        fun watchExpiry(
            scope: CoroutineScope,
            inUse: Flow<Boolean> = losslessInUse,
            switchOff: (LosslessProvider) -> Boolean = ::switchOffInRegistry,
            notify: suspend (LosslessProvider) -> Unit,
        ) {
            LosslessProvider.all.forEach { provider ->
                val owed = MutableStateFlow(false)
                scope.launch { lossesOf(provider).collect { if (switchOff(provider)) owed.value = true } }
                scope.launch {
                    provider.session.verified.collect { if (!it && !provider.session.expired.value) switchOff(provider) }
                }
                scope.launch {
                    while (true) {
                        provider.session.renewOrCheck()
                        delay(CHECK_EVERY_MS)
                    }
                }
                scope.launch {
                    combine(owed, inUse) { due, wanted -> due && wanted }.distinctUntilChanged().collect { due ->
                        if (!due) return@collect
                        owed.value = false
                        if (provider.session.expired.value) notify(provider)
                    }
                }
            }
        }
    }
}
