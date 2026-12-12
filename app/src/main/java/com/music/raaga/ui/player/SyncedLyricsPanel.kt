package com.music.raaga.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.music.raaga.data.lyrics.LyricLine
import com.music.raaga.playback.PlaybackPosition
import com.music.raaga.ui.haptics.rememberHaptics

/**
 * [LyricsPanel] for a screen in another module — the Android TV app's — that
 * only holds a [PlaybackPosition].
 */
@Composable
fun SyncedLyricsPanel(
    lines: List<LyricLine>,
    trackKey: String,
    position: PlaybackPosition,
    looking: Boolean,
    isPlaying: Boolean,
    onSeekToLine: (Long) -> Unit,
    /** A translation or romanization drawn small under each line — see [rememberLyricsVersions]. */
    subLines: List<LyricLine>? = null,
    modifier: Modifier = Modifier,
) {
    LyricsPanel(
        lines = lines,
        subLines = subLines,
        trackKey = trackKey,
        positionMs = position.positionMs,
        looking = looking,
        isPlaying = isPlaying,
        onSeekToLine = onSeekToLine,
        controlsOpen = true,
        onRevealControls = {},
        onHideControls = {},
        modifier = modifier,
    )
}

/**
 * The phone's lyric translation and romanization for a screen in another
 * module — the Android TV app's — reduced to what its buttons and panel need.
 * Same languages, same requests, same notices as the phone; see
 * [rememberLyricsTranslation].
 */
class LyricsVersions internal constructor(
    /** For [SyncedLyricsPanel]'s `subLines`: the version on show, or null for the originals alone. */
    val subLines: List<LyricLine>?,
    val showingTranslation: Boolean,
    val showingRomanization: Boolean,
    /** A request is on its way. */
    val translating: Boolean,
    val romanizing: Boolean,
    /** Nothing to do: the lyrics are already in the language, or already Latin script. */
    val translationPointless: Boolean,
    val romanizationPointless: Boolean,
    val toggleTranslation: () -> Unit,
    val toggleRomanization: () -> Unit,
)

@Composable
fun rememberLyricsVersions(trackId: String, lyrics: List<LyricLine>?): LyricsVersions {
    val ui = rememberLyricsTranslation(
        trackId = trackId,
        lyrics = lyrics,
        lyricsSource = null,
        lyricsUnavailable = false,
        loadingText = "",
        haptics = rememberHaptics(),
    )
    return LyricsVersions(
        subLines = ui.subLines,
        showingTranslation = ui.showingTranslation,
        showingRomanization = ui.showingRomanization,
        translating = ui.translationState is LyricsTranslationUiState.Loading,
        romanizing = ui.romanizationState is LyricsTranslationUiState.Loading,
        translationPointless = ui.translationState is LyricsTranslationUiState.SameLanguage,
        romanizationPointless = ui.romanizationState is LyricsTranslationUiState.SameLanguage,
        toggleTranslation = ui.toggleTranslation,
        toggleRomanization = ui.toggleRomanization,
    )
}
