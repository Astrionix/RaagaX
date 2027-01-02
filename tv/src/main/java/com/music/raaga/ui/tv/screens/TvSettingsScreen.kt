package com.music.raaga.ui.tv.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.music.raaga.BuildConfig
import com.music.raaga.R
import com.music.raaga.data.AppUpdateChecker
import com.music.raaga.data.connect.LanConnect
import com.music.raaga.data.listentogether.ListenTogether
import com.music.raaga.data.settings.AppSettings
import com.music.raaga.data.settings.TvSettings
import com.music.raaga.ui.MainViewModel
import com.music.raaga.ui.tv.TvAppMark
import com.music.raaga.ui.tv.audio.TvSpatialAudioEngine
import com.music.raaga.ui.tv.components.TvChromePinned
import com.music.raaga.ui.tv.components.TvListHeader
import com.music.raaga.ui.tv.components.TvListRow
import com.music.raaga.ui.tv.dialogs.TvAboutDialog
import com.music.raaga.ui.tv.dialogs.TvConnectDialog
import com.music.raaga.ui.tv.dialogs.TvEqualizerDialog
import com.music.raaga.ui.tv.dialogs.TvReverbDialog
import com.music.raaga.ui.tv.dialogs.TvLyricsSourcesDialog
import com.music.raaga.ui.tv.dialogs.TvRefreshRateDialog
import com.music.raaga.ui.tv.dialogs.TvScrobbleDialog
import com.music.raaga.ui.tv.dialogs.TvSourcesDialog
import com.music.raaga.ui.tv.dialogs.TvThemeDialog
import com.music.raaga.ui.tv.dialogs.TvUpdateDialog
import com.music.raaga.ui.tv.display.TvRefreshRateController
import com.music.raaga.ui.tv.personalization.AppThemeOption
import com.music.raaga.ui.tv.theme.TvDimensions
import com.music.raaga.ui.tv.theme.TvGlass
import com.music.raaga.ui.tv.theme.TvType

// Discord Rich Presence is hidden on TV for now; TvDiscordDialog is kept for when it returns.
private enum class SettingsSheet { Spotify, Theme, RefreshRate, Equalizer, Reverb, Connect, Scrobbling, LyricsSources, Sources, Update, About }

private const val DefaultBlurb = "Playback, sound and display preferences for Raaga on this TV."

/**
 * Settings, as tvOS lays it out: the app on the left with a plain description of
 * whatever row has focus, the grouped rows on the right. Values are written out
 * ("On", "6 s") and change in place on select; rows that need a choice open one.
 */
@Composable
fun TvSettingsScreen(
    viewModel: MainViewModel,
    onOpenAccount: () -> Unit,
    onRunSetupAgain: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TvChromePinned()
    val signedIn by viewModel.signedIn.collectAsState()
    val account by viewModel.account.collectAsState()
    val spotifyToken by AppSettings.spotifySpdcToken.collectAsState()
    val spotifyFirst by AppSettings.prioritizeSpotifyCanvas.collectAsState()
    val spotifyProfile by com.music.raaga.data.spotify.SpotifyAccount.profile.collectAsState()

    val automix by AppSettings.smartFadeEnabled.collectAsState()
    val crossfade by AppSettings.crossfadeSeconds.collectAsState()
    val autoplay by AppSettings.autoplay.collectAsState()
    val hideAiSongs by AppSettings.hideAiSongs.collectAsState()
    val skipSilence by AppSettings.skipSilence.collectAsState()
    val directSource by AppSettings.directSourceStream.collectAsState()
    val party by ListenTogether.state.collectAsState()
    val eqEnabled by AppSettings.equalizerEnabled.collectAsState()
    val reverbEnabled by AppSettings.reverbEnabled.collectAsState()
    val spatial by TvSettings.spatialAudioEnabled.collectAsState()
    val loudness by AppSettings.loudnessNormalization.collectAsState()
    val usbDac by AppSettings.preferUsbDac.collectAsState()
    val syncedLyrics by AppSettings.syncedLyrics.collectAsState()
    val lyricsSources by AppSettings.lyricsSources.collectAsState()
    val canvas by AppSettings.animatedCanvas.collectAsState()
    val lyricsCanvas by TvSettings.tvLyricsCanvasEnabled.collectAsState()
    val nerdStats by AppSettings.showNerdStats.collectAsState()
    val playerStyle by TvSettings.tvPlayerStyle.collectAsState()
    val themeId by TvSettings.tvTheme.collectAsState()
    val uiScale by TvSettings.tvUiScale.collectAsState()
    val refreshRate by TvRefreshRateController.preference.collectAsState()
    val reduceMotion by AppSettings.reduceAnimation.collectAsState()
    val reduceTransparency by AppSettings.reduceDynamicBlur.collectAsState()

    var blurb by remember { mutableStateOf(DefaultBlurb) }
    val context = LocalContext.current
    var sheet by remember { mutableStateOf<SettingsSheet?>(null) }
    val update by AppUpdateChecker.available.collectAsState()

    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(top = TvDimensions.ContentTop),
    ) {
        Column(
            modifier = Modifier
                .weight(0.42f)
                .fillMaxHeight()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            TvAppMark(size = 120.dp)
            Spacer(modifier = Modifier.height(22.dp))
            AnimatedContent(
                targetState = blurb,
                transitionSpec = { fadeIn().togetherWith(fadeOut()) },
                label = "settingsBlurb",
            ) { text ->
                Text(
                    text = text,
                    style = TvType.Callout,
                    color = TvGlass.TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 272.dp),
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(0.58f)
                .fillMaxHeight(),
            contentPadding = PaddingValues(end = TvDimensions.SafeMarginHorizontal, bottom = 38.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            item { TvListHeader("Account") }
            item {
                TvListRow(
                    title = "YouTube Music",
                    value = if (signedIn) account?.name ?: "Signed In" else "Sign In",
                    onFocused = { blurb = "Your library, playlists and recommendations come from this account." },
                    onClick = onOpenAccount,
                )
            }
            item {
                TvListRow(
                    title = stringResource(com.music.raaga.R.string.spotify),
                    value = if (spotifyToken.isNotBlank()) {
                        spotifyProfile?.displayName ?: stringResource(com.music.raaga.R.string.connected)
                    } else {
                        stringResource(com.music.raaga.R.string.not_connected)
                    },
                    onFocused = { blurb = context.getString(com.music.raaga.R.string.tv_blurb_spotify) },
                    onClick = { sheet = SettingsSheet.Spotify },
                )
            }

            item { TvListHeader("Playback") }
            item {
                TvListRow(
                    title = "Automix",
                    value = onOff(automix),
                    onFocused = { blurb = "Blends one song into the next, matched to their tempo." },
                    onClick = { AppSettings.setSmartFadeEnabled(!automix) },
                )
            }
            item {
                TvListRow(
                    title = "Crossfade",
                    value = if (crossfade > 0) "$crossfade s" else "Off",
                    onFocused = { blurb = "Fades each song out as the next one fades in. Select to change the length." },
                    onClick = {
                        AppSettings.setCrossfadeSeconds(
                            when (crossfade) {
                                0 -> 3
                                3 -> 6
                                6 -> 10
                                else -> 0
                            },
                        )
                    },
                )
            }
            item {
                TvListRow(
                    title = "Autoplay",
                    value = onOff(autoplay),
                    onFocused = { blurb = "When the queue ends, keeps playing music similar to what you were listening to." },
                    onClick = { AppSettings.setAutoplay(!autoplay) },
                )
            }
            item {
                TvListRow(
                    title = stringResource(R.string.hide_ai_songs),
                    value = onOff(hideAiSongs),
                    onFocused = { blurb = context.getString(R.string.hide_ai_songs_subtitle) },
                    onClick = { AppSettings.setHideAiSongs(!hideAiSongs) },
                )
            }
            item {
                TvListRow(
                    title = "Skip Silence",
                    value = onOff(skipSilence),
                    onFocused = { blurb = "Skips over silent stretches at the start and end of songs." },
                    onClick = { AppSettings.setSkipSilence(!skipSilence) },
                )
            }
            item {
                TvListRow(
                    title = stringResource(R.string.direct_source_stream),
                    value = onOff(directSource && !party.inParty),
                    enabled = !party.inParty,
                    onFocused = {
                        blurb = context.getString(
                            if (party.inParty) R.string.direct_source_stream_in_party
                            else R.string.direct_source_stream_subtitle,
                        )
                    },
                    onClick = { AppSettings.setDirectSourceStream(!directSource) },
                )
            }

            item { TvListHeader("Sound") }
            item {
                TvListRow(
                    title = "Equalizer",
                    value = onOff(eqEnabled),
                    onFocused = { blurb = "Shape the sound with presets or seven bands of your own." },
                    onClick = { sheet = SettingsSheet.Equalizer },
                )
            }
            item {
                TvListRow(
                    title = stringResource(R.string.reverb),
                    value = onOff(reverbEnabled),
                    onFocused = { blurb = context.getString(R.string.reverb_tv_subtitle) },
                    onClick = { sheet = SettingsSheet.Reverb },
                )
            }
            item {
                TvListRow(
                    title = "Spatial Audio",
                    value = onOff(spatial),
                    onFocused = { blurb = "Widens stereo music using the TV's audio virtualizer, where it has one." },
                    onClick = {
                        TvSettings.setSpatialAudioEnabled(!spatial)
                        TvSpatialAudioEngine.setEnabled(!spatial)
                    },
                )
            }
            item {
                TvListRow(
                    title = "Sound Check",
                    value = onOff(loudness),
                    onFocused = { blurb = "Plays every song at the same perceived loudness." },
                    onClick = { AppSettings.setLoudnessNormalization(!loudness) },
                )
            }
            item {
                TvListRow(
                    title = "USB DAC",
                    value = onOff(usbDac),
                    onFocused = { blurb = "Sends audio straight to a connected USB DAC, unchanged, when one is attached." },
                    onClick = { AppSettings.setPreferUsbDac(!usbDac) },
                )
            }

            item { TvListHeader("Now Playing") }
            item {
                TvListRow(
                    title = "Synced Lyrics",
                    value = onOff(syncedLyrics),
                    onFocused = { blurb = "Lyrics that follow along with the song, line by line." },
                    onClick = { AppSettings.setSyncedLyrics(!syncedLyrics) },
                )
            }
            item {
                TvListRow(
                    title = "Lyrics Sources",
                    value = "${lyricsSources.size} On",
                    onFocused = { blurb = "Choose which lyric databases to ask, and in what order." },
                    onClick = { sheet = SettingsSheet.LyricsSources },
                )
            }
            item {
                TvListRow(
                    title = "Motion Artwork",
                    value = onOff(canvas),
                    onFocused = { blurb = "Plays a song's looping video artwork behind the player, when it has one." },
                    onClick = { AppSettings.setAnimatedCanvas(!canvas) },
                )
            }
            if (canvas && spotifyToken.isNotBlank()) {
                item {
                    TvListRow(
                        title = stringResource(com.music.raaga.R.string.prioritize_spotify_canvas),
                        value = onOff(spotifyFirst),
                        onFocused = { blurb = context.getString(com.music.raaga.R.string.prioritize_spotify_canvas_subtitle) },
                        onClick = { AppSettings.setPrioritizeSpotifyCanvas(!spotifyFirst) },
                    )
                }
            }
            item {
                TvListRow(
                    title = "Motion Artwork in Lyrics",
                    value = onOff(lyricsCanvas),
                    onFocused = { blurb = "Keeps the video artwork playing behind full-screen lyrics." },
                    onClick = { TvSettings.setTvLyricsCanvasEnabled(!lyricsCanvas) },
                )
            }
            item {
                TvListRow(
                    title = "Stats for Nerds",
                    value = onOff(nerdStats),
                    onFocused = { blurb = "Shows the codec, bitrate and sample rate of what's playing." },
                    onClick = { AppSettings.setShowNerdStats(!nerdStats) },
                )
            }

            item {
                TvListRow(
                    title = "Player Background",
                    value = if (playerStyle == "amoled") "AMOLED" else "Default",
                    onFocused = { blurb = "Choose between dynamic artwork mesh background or pure pitch black for OLED TVs." },
                    onClick = {
                        val next = if (playerStyle == "amoled") "default" else "amoled"
                        TvSettings.setTvPlayerStyle(next)
                    },
                )
            }

            item { TvListHeader("Display") }
            item {
                TvListRow(
                    title = "Appearance",
                    value = AppThemeOption.fromId(themeId).title,
                    onFocused = { blurb = "The background behind Raaga's pages." },
                    onClick = { sheet = SettingsSheet.Theme },
                )
            }
            item {
                TvListRow(
                    title = "Interface Size",
                    value = "${(uiScale * 100).toInt()}%",
                    onFocused = { blurb = "Makes everything larger or smaller. Select to step through sizes." },
                    onClick = {
                        val steps = listOf(0.8f, 0.9f, 1f, 1.1f, 1.2f, 1.3f)
                        val next = steps.firstOrNull { it > uiScale + 0.01f } ?: steps.first()
                        TvSettings.setTvUiScale(next)
                    },
                )
            }
            item {
                TvListRow(
                    title = "Refresh Rate",
                    value = refreshRate.label.substringBefore(" ("),
                    onFocused = { blurb = "How often the screen redraws while you browse." },
                    onClick = { sheet = SettingsSheet.RefreshRate },
                )
            }
            item {
                TvListRow(
                    title = "Reduce Motion",
                    value = onOff(reduceMotion),
                    onFocused = { blurb = "Calms the moving background and other decorative animation." },
                    onClick = { AppSettings.setReduceAnimation(!reduceMotion) },
                )
            }
            item {
                TvListRow(
                    title = "Reduce Transparency",
                    value = onOff(reduceTransparency),
                    onFocused = { blurb = "Replaces blurred backgrounds with solid ones. Helps on slower TVs." },
                    onClick = { AppSettings.setReduceDynamicBlur(!reduceTransparency) },
                )
            }

            item { TvListHeader("Connections") }
            item {
                val connectEnabled by LanConnect.enabled.collectAsState()
                val cloudConnected by LanConnect.cloudConnected.collectAsState()
                TvListRow(
                    title = "Connect to Devices",
                    value = when {
                        !connectEnabled -> "Off"
                        cloudConnected -> "LAN + Cloud"
                        else -> "LAN"
                    },
                    onFocused = { blurb = "Pair and transfer music across Phone, PC, Web, and TV over LAN or Cloud." },
                    onClick = { sheet = SettingsSheet.Connect },
                )
            }
            item {
                TvListRow(
                    title = stringResource(R.string.source),
                    onFocused = { blurb = context.getString(R.string.tv_sources_message) },
                    onClick = { sheet = SettingsSheet.Sources },
                )
            }
            item {
                TvListRow(
                    title = "Scrobbling",
                    onFocused = { blurb = "Last.fm and ListenBrainz." },
                    onClick = { sheet = SettingsSheet.Scrobbling },
                )
            }

            item { TvListHeader("General") }
            if (update != null) {
                item {
                    TvListRow(
                        title = "Software Update",
                        value = "${update?.version.orEmpty()} Available",
                        onFocused = { blurb = "Download and install the new version of Raaga for TV." },
                        onClick = { sheet = SettingsSheet.Update },
                    )
                }
            }
            item {
                TvListRow(
                    title = "Set Up Again",
                    onFocused = { blurb = "Go through the first-time setup again." },
                    onClick = onRunSetupAgain,
                )
            }
            item {
                TvListRow(
                    title = "About",
                    value = BuildConfig.VERSION_NAME,
                    onFocused = { blurb = DefaultBlurb },
                    onClick = { sheet = SettingsSheet.About },
                )
            }
        }
    }

    when (sheet) {
        SettingsSheet.Spotify -> com.music.raaga.ui.tv.dialogs.TvSpotifyDialog(onDismiss = { sheet = null })
        SettingsSheet.Theme -> TvThemeDialog(onDismiss = { sheet = null })
        SettingsSheet.RefreshRate -> TvRefreshRateDialog(onDismiss = { sheet = null })
        SettingsSheet.Equalizer -> TvEqualizerDialog(onDismiss = { sheet = null })
        SettingsSheet.Reverb -> TvReverbDialog(onDismiss = { sheet = null })
        SettingsSheet.Connect -> TvConnectDialog(onDismiss = { sheet = null })
        SettingsSheet.Scrobbling -> TvScrobbleDialog(onDismiss = { sheet = null })
        SettingsSheet.LyricsSources -> TvLyricsSourcesDialog(onDismiss = { sheet = null })
        SettingsSheet.Sources -> TvSourcesDialog(onDismiss = { sheet = null })
        SettingsSheet.Update -> update?.let { TvUpdateDialog(update = it, onDismiss = { sheet = null }) }
        SettingsSheet.About -> TvAboutDialog(onDismiss = { sheet = null })
        null -> Unit
    }
}

private fun onOff(value: Boolean) = if (value) "On" else "Off"
