package com.music.raaga.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.music.raaga.data.scrobbling.ResonanceManager
import com.music.raaga.ui.components.AlertAction
import com.music.raaga.ui.components.AlertRule
import com.music.raaga.auth.clearSpotifyWebSession
import com.music.raaga.data.spotify.SpotifyProfile
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.SwitchAccount
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import com.music.raaga.ui.theme.settingsSwitchColors
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.raaga.R
import com.music.raaga.data.model.Account
import com.music.raaga.data.settings.AppSettings
import kotlin.math.roundToInt

@Composable
fun AccountAndScrobblingScreen(
    signedIn: Boolean,
    account: Account?,
    channelName: String?,
    onSignIn: () -> Unit,
    onSwitchChannel: () -> Unit,
    onSignOut: () -> Unit,
    onOpenListenBrainzLogin: () -> Unit,
    onOpenLastfmLogin: () -> Unit,
    onOpenDiscord: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    spotifyConnected: String = "",
    spotifyProfile: SpotifyProfile? = null,
    onOpenSpotify: () -> Unit = {},
) {
    val lastfmEnabled by AppSettings.lastfmEnabled.collectAsStateWithLifecycle()
    val lastfmUsername by AppSettings.lastfmUsername.collectAsStateWithLifecycle()
    val lastfmSessionKey by AppSettings.lastfmSessionKey.collectAsStateWithLifecycle()
    val lastfmScrobbleEnabled by AppSettings.lastfmScrobbleEnabled.collectAsStateWithLifecycle()
    val lastfmNowPlayingEnabled by AppSettings.lastfmNowPlaying.collectAsStateWithLifecycle()
    val lastfmPrimaryArtistOnly by AppSettings.lastfmPrimaryArtistOnly.collectAsStateWithLifecycle()
    val scrobbleMinDuration by AppSettings.scrobbleMinDuration.collectAsStateWithLifecycle()
    val scrobbleDelayPercent by AppSettings.scrobbleDelayPercent.collectAsStateWithLifecycle()
    val scrobbleDelaySeconds by AppSettings.scrobbleDelaySeconds.collectAsStateWithLifecycle()
    val listenBrainzEnabled by AppSettings.listenBrainzEnabled.collectAsStateWithLifecycle()
    val listenBrainzToken by AppSettings.listenBrainzToken.collectAsStateWithLifecycle()
    val listenBrainzPrimaryArtistOnly by AppSettings.listenBrainzPrimaryArtistOnly.collectAsStateWithLifecycle()
    val resonanceEnabled by AppSettings.resonanceEnabled.collectAsStateWithLifecycle()
    val resonanceServer by AppSettings.resonanceServer.collectAsStateWithLifecycle()
    val resonanceUsername by AppSettings.resonanceUsername.collectAsStateWithLifecycle()
    val resonanceApiKey by AppSettings.resonanceApiKey.collectAsStateWithLifecycle()
    val resonancePrimaryArtistOnly by AppSettings.resonancePrimaryArtistOnly.collectAsStateWithLifecycle()
    var showResonanceDialog by remember { mutableStateOf(false) }
    val discordToken by AppSettings.discordToken.collectAsStateWithLifecycle()
    val discordUsername by AppSettings.discordUsername.collectAsStateWithLifecycle()
    val discordRpcEnabled by AppSettings.discordRpcEnabled.collectAsStateWithLifecycle()
    val youtubePremiumAudio by AppSettings.youtubePremiumAudio.collectAsStateWithLifecycle()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        Text(
            text = stringResource(R.string.account_integrations),
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 14.dp),
        )

        AccountCard(signedIn = signedIn, account = account, onSignIn = onSignIn, onClick = onSwitchChannel)

        if (signedIn) {
            SettingsGroup(
                footer = stringResource(R.string.account_profiles_help),
            ) {
                SettingsRow(
                    icon = Icons.Rounded.SwitchAccount,
                    title = stringResource(R.string.listen_as),
                    subtitle = channelName ?: stringResource(R.string.default_youtube_profile),
                    onClick = onSwitchChannel,
                )
                // With the account because it is a claim about the account: only a
                // signed-in Premium session is offered the higher Opus rung.
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = stringResource(R.string.youtube_premium_audio),
                    subtitle = stringResource(R.string.youtube_premium_audio_subtitle),
                    trailing = {
                        Switch(
                            checked = youtubePremiumAudio,
                            onCheckedChange = AppSettings::setYoutubePremiumAudio,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setYoutubePremiumAudio(!youtubePremiumAudio) },
                )
            }

            SettingsGroup {
                DestructiveRow(label = stringResource(R.string.sign_out), onClick = onSignOut)
            }
        }

        SettingsGroup(
            header = stringResource(R.string.spotify),
            footer = stringResource(R.string.spotify_connect_subtitle),
        ) {
            SettingsRow(
                iconPainter = painterResource(R.drawable.ic_spotify_logo),
                iconContent = spotifyProfile?.imageUrl?.takeIf { spotifyConnected.isNotBlank() }?.let { photo ->
                    {
                        AsyncImage(
                            model = photo,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape),
                        )
                    }
                },
                title = stringResource(R.string.spotify),
                subtitle = spotifyProfile?.displayName?.takeIf { spotifyConnected.isNotBlank() } ?: stringResource(
                    if (spotifyConnected.isNotBlank()) R.string.connected else R.string.tap_to_connect,
                ),
                onClick = onOpenSpotify,
            )
            if (spotifyConnected.isNotBlank()) {
                RowDivider()
                val likeSync by AppSettings.spotifyLikeSync.collectAsStateWithLifecycle()
                SettingsRow(
                    icon = Icons.Rounded.Favorite,
                    title = stringResource(R.string.spotify_like_sync),
                    subtitle = stringResource(R.string.spotify_like_sync_summary),
                    trailing = {
                        Switch(
                            checked = likeSync,
                            onCheckedChange = AppSettings::setSpotifyLikeSync,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setSpotifyLikeSync(!likeSync) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                DestructiveRow(
                    label = stringResource(R.string.spotify_disconnect),
                    onClick = {
                        clearSpotifyWebSession()
                        AppSettings.setSpotifySpdcToken("")
                    },
                )
            }
        }

        SettingsGroup(
            header = stringResource(R.string.rich_presence),
            footer = stringResource(R.string.rich_presence_footer),
        ) {
            SettingsRow(
                icon = ImageVector.vectorResource(R.drawable.ic_discord),
                title = "Discord",
                subtitle = when {
                    discordToken.isEmpty() -> stringResource(R.string.tap_to_connect)
                    !discordRpcEnabled -> stringResource(R.string.connected_presence_off)
                    discordUsername.isNotEmpty() -> stringResource(R.string.sharing_as, discordUsername)
                    else -> stringResource(R.string.sharing_listens)
                },
                onClick = onOpenDiscord,
            )
        }

        if (AppSettings.scrobblingAvailable) {
            SettingsGroup(
                header = stringResource(R.string.scrobbling),
                footer = stringResource(R.string.scrobbling_footer),
            ) {
                SettingsRow(
                    icon = Icons.Rounded.Cloud,
                    title = "ListenBrainz",
                    subtitle = if (listenBrainzEnabled && listenBrainzToken.isNotBlank()) {
                        stringResource(R.string.connected)
                    } else {
                        stringResource(R.string.enter_token_to_enable)
                    },
                    trailing = {
                        Switch(
                            checked = listenBrainzEnabled,
                            onCheckedChange = { checked ->
                                if (checked && listenBrainzToken.isBlank()) {
                                    onOpenListenBrainzLogin()
                                } else {
                                    AppSettings.setListenBrainzEnabled(checked)
                                }
                            },
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = onOpenListenBrainzLogin,
                )
                if (listenBrainzEnabled && listenBrainzToken.isNotBlank()) {
                    RowDivider()
                    SettingsRow(
                        icon = Icons.Rounded.GraphicEq,
                        title = stringResource(R.string.scrobble_primary_artist_only),
                        subtitle = stringResource(R.string.scrobble_primary_artist_only_subtitle),
                        trailing = {
                            Switch(
                                checked = listenBrainzPrimaryArtistOnly,
                                onCheckedChange = AppSettings::setListenBrainzPrimaryArtistOnly,
                                colors = settingsSwitchColors(),
                            )
                        },
                        onClick = { AppSettings.setListenBrainzPrimaryArtistOnly(!listenBrainzPrimaryArtistOnly) },
                    )
                }
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.Cloud,
                    title = "Resonance",
                    subtitle = if (ResonanceManager.isConfigured(resonanceServer, resonanceUsername, resonanceApiKey)) {
                        if (resonanceEnabled) "$resonanceUsername · $resonanceServer" else "Configured (off)"
                    } else {
                        "Tap to configure self-hosted server"
                    },
                    trailing = {
                        Switch(
                            checked = resonanceEnabled,
                            onCheckedChange = { checked ->
                                if (checked && !ResonanceManager.isConfigured(resonanceServer, resonanceUsername, resonanceApiKey)) {
                                    showResonanceDialog = true
                                } else {
                                    AppSettings.setResonanceEnabled(checked)
                                }
                            },
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { showResonanceDialog = true },
                )
                if (resonanceEnabled && resonanceApiKey.isNotBlank()) {
                    RowDivider()
                    SettingsRow(
                        icon = Icons.Rounded.GraphicEq,
                        title = stringResource(R.string.scrobble_primary_artist_only),
                        subtitle = "Send only the lead artist to Resonance",
                        trailing = {
                            Switch(
                                checked = resonancePrimaryArtistOnly,
                                onCheckedChange = AppSettings::setResonancePrimaryArtistOnly,
                                colors = settingsSwitchColors(),
                            )
                        },
                        onClick = { AppSettings.setResonancePrimaryArtistOnly(!resonancePrimaryArtistOnly) },
                    )
                }
                if (showResonanceDialog) {
                    ResonanceConfigDialog(
                        initialServer = resonanceServer,
                        initialUsername = resonanceUsername,
                        initialApiKey = resonanceApiKey,
                        onDismiss = { showResonanceDialog = false },
                    )
                }
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.History,
                    title = "Last.fm",
                    subtitle = if (lastfmSessionKey.isNotBlank()) {
                        stringResource(R.string.signed_in_as, lastfmUsername)
                    } else {
                        stringResource(R.string.tap_to_sign_in)
                    },
                    trailing = {
                        Switch(
                            checked = lastfmEnabled,
                            onCheckedChange = { checked ->
                                if (checked && lastfmSessionKey.isBlank()) {
                                    onOpenLastfmLogin()
                                } else {
                                    AppSettings.setLastfmEnabled(checked)
                                }
                            },
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = {
                        if (lastfmSessionKey.isNotBlank()) {
                            AppSettings.setLastfmSessionKey("")
                            AppSettings.setLastfmUsername("")
                            AppSettings.setLastfmEnabled(false)
                            AppSettings.setLastfmScrobbleEnabled(false)
                            AppSettings.setLastfmNowPlaying(false)
                        } else {
                            onOpenLastfmLogin()
                        }
                    },
                )
                if (lastfmEnabled && lastfmSessionKey.isNotBlank()) {
                    RowDivider()
                    SettingsRow(
                        icon = Icons.Rounded.GraphicEq,
                        title = stringResource(R.string.scrobble_tracks),
                        subtitle = stringResource(R.string.scrobble_tracks_subtitle),
                        trailing = {
                            Switch(
                                checked = lastfmScrobbleEnabled,
                                onCheckedChange = AppSettings::setLastfmScrobbleEnabled,
                                colors = settingsSwitchColors(),
                            )
                        },
                        onClick = { AppSettings.setLastfmScrobbleEnabled(!lastfmScrobbleEnabled) },
                    )
                    RowDivider()
                    SettingsRow(
                        icon = Icons.Rounded.GraphicEq,
                        title = stringResource(R.string.scrobble_primary_artist_only),
                        subtitle = stringResource(R.string.scrobble_primary_artist_only_subtitle),
                        trailing = {
                            Switch(
                                checked = lastfmPrimaryArtistOnly,
                                onCheckedChange = AppSettings::setLastfmPrimaryArtistOnly,
                                colors = settingsSwitchColors(),
                            )
                        },
                        onClick = { AppSettings.setLastfmPrimaryArtistOnly(!lastfmPrimaryArtistOnly) },
                    )
                    RowDivider()
                    SettingsRow(
                        icon = Icons.Rounded.GraphicEq,
                        title = stringResource(R.string.now_playing),
                        subtitle = stringResource(R.string.lastfm_now_playing_subtitle),
                        trailing = {
                            Switch(
                                checked = lastfmNowPlayingEnabled,
                                onCheckedChange = AppSettings::setLastfmNowPlaying,
                                colors = settingsSwitchColors(),
                            )
                        },
                        onClick = { AppSettings.setLastfmNowPlaying(!lastfmNowPlayingEnabled) },
                    )
                }
            }

            if (lastfmEnabled && lastfmSessionKey.isNotBlank()) {
                SettingsGroup(header = stringResource(R.string.scrobble_timing)) {
                    SliderRow(
                        icon = Icons.Rounded.Tune,
                        title = stringResource(R.string.min_song_duration),
                        subtitle = stringResource(R.string.min_song_duration_subtitle),
                        value = "${scrobbleMinDuration}s",
                        sliderValue = scrobbleMinDuration.toFloat(),
                        onSliderValue = { AppSettings.setScrobbleMinDuration(it.roundToInt()) },
                        valueRange = 15f..120f,
                        steps = 20,
                    )
                    RowDivider()
                    SliderRow(
                        icon = Icons.Rounded.Tune,
                        title = stringResource(R.string.scrobble_delay),
                        subtitle = stringResource(R.string.scrobble_delay_subtitle),
                        value = "${(scrobbleDelayPercent * 100).roundToInt()}%",
                        sliderValue = scrobbleDelayPercent,
                        onSliderValue = { AppSettings.setScrobbleDelayPercent(it) },
                        valueRange = 0.1f..1.0f,
                        steps = 8,
                    )
                    RowDivider()
                    SliderRow(
                        icon = Icons.Rounded.Tune,
                        title = stringResource(R.string.max_delay),
                        subtitle = stringResource(R.string.max_delay_subtitle),
                        value = "${scrobbleDelaySeconds}s",
                        sliderValue = scrobbleDelaySeconds.toFloat(),
                        onSliderValue = { AppSettings.setScrobbleDelaySeconds(it.roundToInt()) },
                        valueRange = 30f..300f,
                        steps = 26,
                    )
                }
            }
        } else {
            // Left in place rather than dropped: a section that simply vanishes
            // reads as a feature that never existed, and this one is coming back.
            // The rows are dimmed and inert via `enabled = false`.
            SettingsGroup(
                header = stringResource(R.string.scrobbling),
                footer = stringResource(R.string.scrobbling_paused_footer),
            ) {
                SettingsRow(
                    icon = Icons.Rounded.Cloud,
                    title = "ListenBrainz",
                    subtitle = stringResource(R.string.back_in_future_version),
                    enabled = false,
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.History,
                    title = "Last.fm",
                    subtitle = stringResource(R.string.back_in_future_version),
                    enabled = false,
                )
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ResonanceConfigDialog(
    initialServer: String,
    initialUsername: String,
    initialApiKey: String,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var server by remember { mutableStateOf(initialServer) }
    var username by remember { mutableStateOf(initialUsername) }
    var apiKey by remember { mutableStateOf(initialApiKey) }
    var checking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    Dialog(onDismissRequest = { if (!checking) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .width(320.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(bottom = 4.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Resonance",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.W600),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
                OutlinedTextField(value = server, onValueChange = { server = it; status = null }, label = { Text("Server URL") }, singleLine = true, enabled = !checking, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = username, onValueChange = { username = it; status = null }, label = { Text("Username") }, singleLine = true, enabled = !checking, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = apiKey, onValueChange = { apiKey = it; status = null }, label = { Text("API Key") }, singleLine = true, enabled = !checking, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                status?.let { (msg, good) ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (good) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                }
            }
            AlertRule()
            AlertAction(
                label = if (checking) "Checking..." else "Save & Verify",
                emphasised = true,
                enabled = !checking && ResonanceManager.isConfigured(server, username, apiKey),
                onClick = {
                    checking = true
                    status = null
                    scope.launch {
                        val ok = ResonanceManager.checkCredentials(server, username, apiKey)
                        checking = false
                        if (ok) {
                            AppSettings.setResonanceConfig(server, username, apiKey)
                            AppSettings.setResonanceEnabled(true)
                            onDismiss()
                        } else {
                            status = "Could not verify credentials (check URL/key)" to false
                        }
                    }
                },
            )
            AlertRule()
            AlertAction(
                label = "Save Without Verifying",
                emphasised = false,
                enabled = !checking && ResonanceManager.isConfigured(server, username, apiKey),
                onClick = {
                    AppSettings.setResonanceConfig(server, username, apiKey)
                    AppSettings.setResonanceEnabled(true)
                    onDismiss()
                },
            )
            AlertRule()
            AlertAction(label = "Cancel", emphasised = false, enabled = !checking, onClick = onDismiss)
        }
    }
}
