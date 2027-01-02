package com.music.raaga.ui.screens

import android.content.Context
import kotlin.math.roundToInt
import android.content.Intent
import android.media.AudioFormat
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import kotlin.math.abs
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.ScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.ShortText
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.rounded.AppShortcut
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShortText
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwipeRight
import androidx.compose.material.icons.rounded.SyncAlt
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.ui.draw.scale
import androidx.compose.ui.viewinterop.AndroidView
import com.music.raaga.AppIcon
import com.music.raaga.ui.lockscreen.LockScreenAccess
import com.music.raaga.ui.components.ReverbControls
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOff
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Brightness4
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.music.raaga.data.connect.AndroidConnect
import com.music.raaga.data.connect.ConnectPeer
import com.music.raaga.data.connect.LanConnect
import com.music.raaga.data.connect.PairedDevice
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.MotionPhotosOff
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SmartButton
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material.icons.rounded.Wifi
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import com.music.raaga.data.settings.AutoDownloadPlaylist
import com.music.raaga.download.PlaylistSyncWorker
import com.music.raaga.data.AppUpdateChecker
import com.music.raaga.data.lyrics.translationLanguageName
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.music.raaga.ui.components.LiquidGlassSwitch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.raaga.data.LibrarySongAggregator
import com.music.raaga.download.DownloadStore
import com.music.raaga.ui.components.rememberAudioPermissionState
import com.music.raaga.ui.theme.settingsSwitchColors
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import com.music.raaga.ui.components.isGlassSupported
import com.music.raaga.ui.components.languageDisplayNameRes
import com.music.raaga.ui.components.MessageState
import com.music.raaga.ui.components.SearchField
import com.music.raaga.ui.components.thumbnailBorder
import com.music.raaga.ui.icons.RaagaIcons
import com.music.raaga.ui.performance.resolvePerformanceRefreshRate
import com.music.raaga.ui.performance.supportedPerformanceRefreshRates
import com.music.raaga.data.model.Account
import com.music.raaga.data.LocalMediaRepository
import com.music.raaga.data.NerdStats
import com.music.raaga.data.listentogether.ListenTogether
import com.music.raaga.data.settings.AppSettings
import com.music.raaga.data.settings.OutputPcmMode
import android.os.Build
import com.music.raaga.data.settings.BitPerfectMode
import com.music.raaga.playback.audio.bitperfect.BitPerfectOutput
import com.music.raaga.playback.AudioOutputStatus
import com.music.raaga.data.settings.AutomixPerformanceMode
import com.music.raaga.data.settings.CrossfadeMode
import com.music.raaga.R
import com.music.raaga.data.sources.DeviceCodecs
import com.music.raaga.data.settings.AudioQuality
import com.music.raaga.data.settings.DownloadQuality
import com.music.raaga.data.settings.ThemeMode
import com.music.raaga.data.settings.PlayerTheme
import com.music.raaga.data.settings.LiquidGlassMode
import com.music.raaga.data.settings.AppFont
import com.music.raaga.ui.theme.previewFamilyFor
import androidx.compose.material.icons.rounded.TextFields
import com.music.raaga.data.stats.Backup
import com.music.raaga.playback.AudioCache
import com.music.raaga.ui.player.fullBleedArtworkAvailable
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import java.util.Locale
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.material3.IconButton

enum class SettingsCategory(
    @param:StringRes val titleRes: Int,
    val icon: ImageVector,
    val badgeColor: Color,
) {
    AUDIO_QUALITY(R.string.settings_audio_quality_title, Icons.Rounded.GraphicEq, Color(0xFF10B981)),
    PLAYBACK(R.string.settings_playback_controls, Icons.Rounded.PlayCircle, Color(0xFF6366F1)),
    DOWNLOADS(R.string.settings_downloads_offline, Icons.Rounded.Download, Color(0xFF3B82F6)),
    LOCAL_MUSIC(R.string.local_music, Icons.Rounded.Folder, Color(0xFFF59E0B)),
    APPEARANCE(R.string.appearance, Icons.Rounded.Palette, Color(0xFFEC4899)),
    DISPLAY_EFFECTS(R.string.settings_display_effects, Icons.Rounded.AutoAwesome, Color(0xFF8B5CF6)),
    LOCK_SCREEN(R.string.lock_screen, Icons.Rounded.Lock, Color(0xFF0EA5E9)),
    FONTS_AND_ICONS(R.string.settings_group_fonts_icons, Icons.Rounded.TextFields, Color(0xFFF43F5E)),
    LYRICS(R.string.settings_lyrics, Icons.AutoMirrored.Rounded.Notes, Color(0xFF06B6D4)),
    CONTENT_PREFERENCES(R.string.settings_home_content, Icons.Rounded.Home, Color(0xFFF97316)),
    DEVICES_AND_CONNECT(R.string.connect_to_pc, Icons.Rounded.Laptop, Color(0xFF14B8A6)),
    STORAGE(R.string.settings_storage_cache, Icons.Rounded.Storage, Color(0xFF64748B)),
    YOUR_DATA(R.string.settings_backup_listening_data, Icons.Rounded.Backup, Color(0xFF0EA5E9)),
    BACKUP_AND_RESTORE(R.string.backup_and_restore, Icons.Rounded.Cloud, Color(0xFF0EA5E9)),
    ADVANCED_OPTIONS(R.string.settings_network_advanced, Icons.Rounded.Tune, Color(0xFF71717A)),
    SOFTWARE_UPDATE(R.string.software_update, Icons.Rounded.SystemUpdate, SettingsGreen),
}

/**
 * Grouped settings, in the shape phones have taught people to expect: inset
 * cards of rows, a leading glyph per row, the current value on the right, and a
 * plain-language footer under any group whose effect isn't obvious from its
 * title. Anything with more than two choices opens a sheet rather than pushing
 * a row of chips into the layout.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    activeCategory: SettingsCategory? = null,
    onActiveCategoryChange: (SettingsCategory?) -> Unit = {},
    /** The window's width, for the gates that depend on it. */
    windowWidth: Dp,
    signedIn: Boolean,
    account: Account?,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onAccountScrobbling: () -> Unit,
    onEqualizer: () -> Unit,
    onOpenReplay: () -> Unit,
    onDriveBackup: () -> Unit = {},
    onLyricsSources: () -> Unit,
    onTranslationLanguage: () -> Unit,
    onSources: () -> Unit,
    onListenTogether: () -> Unit,
    onSpotifyCanvasAuth: () -> Unit,
    onAppLanguage: () -> Unit,
    onWearOs: () -> Unit = {},
    onConnectDevices: () -> Unit = {},
    onArtistSignatures: () -> Unit = {},
    checkingForUpdate: Boolean = false,
    updateAvailable: AppUpdateChecker.UpdateInfo? = null,
    onCheckForUpdate: () -> Unit = {},
    onForceCheckForUpdate: () -> Unit = {},
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    val wifiQuality by AppSettings.audioQualityWifi.collectAsStateWithLifecycle()
    val cellularQuality by AppSettings.audioQualityCellular.collectAsStateWithLifecycle()
    val metered by AppSettings.meteredConnection.collectAsStateWithLifecycle()
    val crossfadeMode by AppSettings.crossfadeMode.collectAsStateWithLifecycle()
    val crossfadeSeconds by AppSettings.crossfadeSeconds.collectAsStateWithLifecycle()
    val smartFade by AppSettings.smartFadeEnabled.collectAsStateWithLifecycle()
    val automixSameAlbum by AppSettings.automixSameAlbum.collectAsStateWithLifecycle()
    val automixPerformance by AppSettings.automixPerformanceMode.collectAsStateWithLifecycle()
    val bitPerfectMode by AppSettings.bitPerfectMode.collectAsStateWithLifecycle()
    val bitPerfectStatus by BitPerfectOutput.status.collectAsStateWithLifecycle()
    val bitPerfectReady by BitPerfectOutput.ready.collectAsStateWithLifecycle()
    val playbackNerdStats by NerdStats.current.collectAsStateWithLifecycle()
    val settingsContext = LocalContext.current
    val dacInfo = remember(bitPerfectReady, bitPerfectStatus) {
        BitPerfectOutput.getConnectedDacInfo(settingsContext)
    }
    val bitPerfectIsLossless = playbackNerdStats?.isLossless == true
    val dacConnected = dacInfo.connected || bitPerfectReady
    val bitPerfectUiState = remember(bitPerfectMode, dacConnected, bitPerfectStatus, bitPerfectIsLossless) {
        BitPerfectOutput.computeUiState(
            mode = bitPerfectMode,
            dacConnected = dacConnected,
            status = bitPerfectStatus,
            isLossless = bitPerfectIsLossless,
        )
    }
    val skipSilence by AppSettings.skipSilence.collectAsStateWithLifecycle()
    val smartTrackBuffering by AppSettings.smartTrackBuffering.collectAsStateWithLifecycle()
    val dolbyAtmos by AppSettings.dolbyAtmos.collectAsStateWithLifecycle()
    // A property of the hardware, so it is read once rather than remembered
    // against a key that can never change — see [DeviceCodecs.playsDolbyAtmos],
    // which caches the codec-list walk for the life of the process.
    val dolbyAtmosSupported = DeviceCodecs.playsDolbyAtmos
    val spatialAudio by AppSettings.spatialAudio.collectAsStateWithLifecycle()
    val reverbEnabled by AppSettings.reverbEnabled.collectAsStateWithLifecycle()
    val reverb by AppSettings.reverb.collectAsStateWithLifecycle()
    val autoPlayRecognizedSong by AppSettings.autoPlayRecognizedSong.collectAsStateWithLifecycle()
    val nerdStats by AppSettings.showNerdStats.collectAsStateWithLifecycle()
    val bestPart by AppSettings.showBestPart.collectAsStateWithLifecycle()
    val listenTogetherButton by AppSettings.showListenTogetherButton.collectAsStateWithLifecycle()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val disableBlendEffects by AppSettings.disableBlendEffects.collectAsStateWithLifecycle()
    val playerTheme by AppSettings.playerTheme.collectAsStateWithLifecycle()
    val liquidGlassMode by AppSettings.liquidGlassMode.collectAsStateWithLifecycle()
    val compactNavIconsOnly by AppSettings.compactNavIconsOnly.collectAsStateWithLifecycle()
    val showTabExplore by AppSettings.showTabExplore.collectAsStateWithLifecycle()
    val showTabRadio by AppSettings.showTabRadio.collectAsStateWithLifecycle()
    val showTabLibrary by AppSettings.showTabLibrary.collectAsStateWithLifecycle()
    val liquidGlassSupported = isGlassSupported()
    val lyricsBlur by AppSettings.lyricsBlur.collectAsStateWithLifecycle()

    val showHomeRecents by AppSettings.showHomeRecents.collectAsStateWithLifecycle()
    val showHomeVideos by AppSettings.showHomeVideos.collectAsStateWithLifecycle()
    val showHomeTopPicks by AppSettings.showHomeTopPicks.collectAsStateWithLifecycle()
    val showHomeMoods by AppSettings.showHomeMoods.collectAsStateWithLifecycle()
    val autoPlayOnBluetooth by AppSettings.autoPlayOnBluetoothConnection.collectAsStateWithLifecycle()
    val hapticFeedbackEnabled by AppSettings.hapticFeedbackEnabled.collectAsStateWithLifecycle()
    val keepScreenOn by AppSettings.keepScreenOn.collectAsStateWithLifecycle()
    val proxyEnabled by AppSettings.proxyEnabled.collectAsStateWithLifecycle()
    val proxyHost by AppSettings.proxyHost.collectAsStateWithLifecycle()
    val proxyPort by AppSettings.proxyPort.collectAsStateWithLifecycle()
    var showProxyEditor by remember { mutableStateOf(false) }
    val squareVideoThumbnails by AppSettings.squareVideoThumbnails.collectAsStateWithLifecycle()

    val releaseHardwareOnPause by AppSettings.releaseHardwareOnPause.collectAsStateWithLifecycle()
    val peakLimiterEnabled by AppSettings.peakLimiterEnabled.collectAsStateWithLifecycle()
    val directSourceStream by AppSettings.directSourceStream.collectAsStateWithLifecycle()
    val strictTrackMatching by AppSettings.strictTrackMatching.collectAsStateWithLifecycle()
    val raagaConnectAutoDiscovery by AppSettings.raagaConnectAutoDiscovery.collectAsStateWithLifecycle()
    var showResetConfirmDialog by remember { mutableStateOf(false) }

    val animatedCanvas by AppSettings.animatedCanvas.collectAsStateWithLifecycle()
    val canvasOverCellular by AppSettings.canvasOverCellular.collectAsStateWithLifecycle()
    val spotifyCanvasEnabled by AppSettings.spotifyCanvasEnabled.collectAsStateWithLifecycle()
    val fullBleedArtwork by AppSettings.fullBleedArtwork.collectAsStateWithLifecycle()
    val adaptiveTrackInfo by AppSettings.adaptiveTrackInfo.collectAsStateWithLifecycle()
    val lyricsPreview by AppSettings.lyricsPreview.collectAsStateWithLifecycle()
    val syncedLyrics by AppSettings.syncedLyrics.collectAsStateWithLifecycle()
    val lyricsSources by AppSettings.lyricsSources.collectAsStateWithLifecycle()
    val translationLanguage by AppSettings.translationLanguage.collectAsStateWithLifecycle()
    val theme by AppSettings.themeMode.collectAsStateWithLifecycle()
    val font by AppSettings.appFont.collectAsStateWithLifecycle()
    val outputPcmMode by AppSettings.outputPcmMode.collectAsStateWithLifecycle()
    val preferUsbDac by AppSettings.preferUsbDac.collectAsStateWithLifecycle()
    val convertForLimitedDac by AppSettings.convertForLimitedDac.collectAsStateWithLifecycle()
    val loudnessNormalization by AppSettings.loudnessNormalization.collectAsStateWithLifecycle()
    val outputStatus by AudioOutputStatus.current.collectAsStateWithLifecycle()
    val playingFormat by NerdStats.current.collectAsStateWithLifecycle()
    val playingDolbyAtmos = playingFormat?.isDolbyAtmos == true
    val cacheLimitBytes by AppSettings.audioCacheLimitBytes.collectAsStateWithLifecycle()
    val downloadQuality by AppSettings.downloadQuality.collectAsStateWithLifecycle()
    val wifiOnlyDownloads by AppSettings.wifiOnlyDownloads.collectAsStateWithLifecycle()
    val exportDownloads by AppSettings.exportDownloads.collectAsStateWithLifecycle()
    val downloadFolderUri by AppSettings.downloadFolderUri.collectAsStateWithLifecycle()
    val exportSyncedLyrics by AppSettings.exportSyncedLyrics.collectAsStateWithLifecycle()
    val exportArtwork by AppSettings.exportArtwork.collectAsStateWithLifecycle()
    val autoDownloadPlaylists by AppSettings.autoDownloadPlaylists.collectAsStateWithLifecycle()
    val keepPlaylistsUpdated by AppSettings.keepPlaylistsUpdated.collectAsStateWithLifecycle()
    val downloadLikedSongs by AppSettings.downloadLikedSongs.collectAsStateWithLifecycle()
    val stopOnTaskRemoved by AppSettings.stopOnTaskRemoved.collectAsStateWithLifecycle()
    val hideVolumeBar by AppSettings.hideVolumeBar.collectAsStateWithLifecycle()
    val hideSongStatus by AppSettings.hideSongStatus.collectAsStateWithLifecycle()
    val swipeToPlayNext by AppSettings.swipeToPlayNext.collectAsStateWithLifecycle()
    val useStarFavorite by AppSettings.useStarFavorite.collectAsStateWithLifecycle()
    val hideAiSongs by AppSettings.hideAiSongs.collectAsStateWithLifecycle()
    val dontRepeatSuggestions by AppSettings.dontRepeatSuggestions.collectAsStateWithLifecycle()
    val preferMusicOnly by AppSettings.preferMusicOnly.collectAsStateWithLifecycle()
    val smartVersionAlignment by AppSettings.smartVersionAlignment.collectAsStateWithLifecycle()
    val filterNonMusicAudio by AppSettings.filterNonMusicAudio.collectAsStateWithLifecycle()
    val localMusicFolderUri by AppSettings.localMusicFolderUri.collectAsStateWithLifecycle()
    val highPerformanceMode by AppSettings.highPerformanceMode.collectAsStateWithLifecycle()
    val performanceRefreshRate by AppSettings.performanceRefreshRate.collectAsStateWithLifecycle()
    val lockScreenPlayer by AppSettings.lockScreenPlayer.collectAsStateWithLifecycle()
    val lockScreenWhenPaused by AppSettings.lockScreenWhenPaused.collectAsStateWithLifecycle()
    val lockScreenLargeClock by AppSettings.lockScreenLargeClock.collectAsStateWithLifecycle()
    val lockScreenAnimatedArtwork by AppSettings.lockScreenAnimatedArtwork.collectAsStateWithLifecycle()
    val lockScreenTallArtwork by AppSettings.lockScreenTallArtwork.collectAsStateWithLifecycle()
    val lockScreenVolumeBar by AppSettings.lockScreenVolumeBar.collectAsStateWithLifecycle()
    val lockScreenQuickActions by AppSettings.lockScreenQuickActions.collectAsStateWithLifecycle()
    val lockScreenKeepAwake by AppSettings.lockScreenKeepAwake.collectAsStateWithLifecycle()
    val currentDisplay = LocalView.current.display
    val supportedRefreshRates = remember(currentDisplay) {
        currentDisplay.supportedPerformanceRefreshRates()
    }
    val selectedPerformanceRefreshRate = remember(currentDisplay, performanceRefreshRate) {
        currentDisplay.resolvePerformanceRefreshRate(performanceRefreshRate)
    }

    LaunchedEffect(selectedPerformanceRefreshRate, performanceRefreshRate) {
        if (selectedPerformanceRefreshRate != performanceRefreshRate) {
            AppSettings.setPerformanceRefreshRate(selectedPerformanceRefreshRate)
        }
    }

    val replayGenres by AppSettings.replayGenres.collectAsStateWithLifecycle()

    // Read here so the row can say "In a party · ABC123" rather than making
    // somebody open the screen to find out whether they are still in one.
    val party by ListenTogether.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            AndroidConnect.init(context)
        }
    }
    val connectEnabled by LanConnect.enabled.collectAsStateWithLifecycle()
    val connectName by LanConnect.name.collectAsStateWithLifecycle()
    val connectPaired by LanConnect.paired.collectAsStateWithLifecycle()
    val connectPeers by LanConnect.peers.collectAsStateWithLifecycle()
    val connectActiveRemote by LanConnect.activeRemoteDevice.collectAsStateWithLifecycle()
    val connectBoundPort by LanConnect.boundPort.collectAsStateWithLifecycle()
    val connectAddressHint by androidx.compose.runtime.produceState<String?>(null, connectEnabled, connectBoundPort) {
        value = if (!connectEnabled || connectBoundPort <= 0) {
            null
        } else {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                LanConnect.localAddressHint()
            }
        }
    }
    val visibleDeviceName = remember(connectName) { resolveConnectVisibleName(connectName) }
    var editingConnectName by remember { mutableStateOf(false) }
    var editedConnectName by remember(visibleDeviceName) { mutableStateOf(visibleDeviceName) }
    var forgettingPairedDevice by remember { mutableStateOf<PairedDevice?>(null) }

    // Filters the rows below — see [SettingsSearch]. Blank shows everything,
    // exactly as if the field weren't there.
    // Saveable so a search survives a trip into one of the pages it found.
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val cacheLimitMb = remember(cacheLimitBytes) { (cacheLimitBytes / (1024 * 1024)).toInt() }
    val selectedLanguage = remember {
        AppCompatDelegate.getApplicationLocales().get(0)?.language ?: Locale.getDefault().language
    }

    BackHandler(enabled = activeCategory == null && searchQuery.isNotEmpty()) {
        searchQuery = ""
    }
    BackHandler(enabled = activeCategory != null) {
        onActiveCategoryChange(null)
    }

    var picking by remember { mutableStateOf<QualityTarget?>(null) }
    var pickingDownloadQuality by remember { mutableStateOf(false) }
    var pickingAutoDownloadPlaylists by remember { mutableStateOf(false) }
    var pickingAutomixPerformance by remember { mutableStateOf(false) }
    var showBitPerfectChoice by remember { mutableStateOf(false) }
    var confirmingBitPerfectMode by remember { mutableStateOf<BitPerfectMode?>(null) }
    var showFixedVolumeConfirm by remember { mutableStateOf(false) }

    // What the last export or import did, shown on the row that did it rather
    // than as a toast: a backup is the one action here whose outcome nobody can
    // check by looking at the app afterwards. Held per direction, or an import's
    // result reports itself under the word "Export".
    var exportStatus by remember { mutableStateOf<String?>(null) }
    var importStatus by remember { mutableStateOf<String?>(null) }
    var confirmImport by remember { mutableStateOf(false) }
    var showPerformanceWarning by remember { mutableStateOf(false) }
    var showPerformanceConfirmation by remember { mutableStateOf(false) }
    val backupScope = rememberCoroutineScope()

    val (hasAudioPermission, requestAudioPermission) = rememberAudioPermissionState(showGrantedToast = true)
    val batterySettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        showPerformanceConfirmation = true
    }
    val downloadFolderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { folder ->
        if (folder == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                folder,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        AppSettings.setDownloadFolderUri(folder.toString())
        LibrarySongAggregator.syncOfflineSongs(context, forceRefresh = true)
    }
    val localMusicFolderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { folder ->
        if (folder == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                folder,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        AppSettings.setLocalMusicFolderUri(folder.toString())
        LibrarySongAggregator.syncOfflineSongs(context, forceRefresh = true)
        if (!LocalMediaRepository.hasStoragePermission(context)) {
            requestAudioPermission()
        }
    }

    /**
     * Both halves go through the system document picker rather than a path of
     * this app's own choosing. That is what puts the file somewhere the user can
     * actually find it — Drive, Files, a folder they already back up — and it
     * means neither direction needs a storage permission, since the grant
     * arrives with the document they picked.
     */
    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { target ->
        if (target == null) return@rememberLauncherForActivityResult
        backupScope.launch {
            exportStatus = Backup.exportTo(context, target).fold(
                onSuccess = { months ->
                    context.getString(R.string.export_succeeded, context.countOfMonths(months))
                },
                onFailure = {
                    context.getString(R.string.export_failed, it.message ?: context.getString(R.string.unknown_error))
                },
            )
        }
    }
    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { source ->
        if (source == null) return@rememberLauncherForActivityResult
        backupScope.launch {
            importStatus = Backup.importFrom(context, source).fold(
                onSuccess = {
                    context.getString(R.string.import_succeeded, context.countOfMonths(it.months), it.from)
                },
                onFailure = {
                    context.getString(R.string.import_failed, it.message ?: context.getString(R.string.unknown_error))
                },
            )
        }
    }
    var showBlockedArtistsDialog by remember { mutableStateOf(false) }

    val version = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "1.0"
    }

    // Made fresh on every pass rather than remembered: it tallies the rows
    // that answered to the query, and that tally has to start from zero each
    // time the query changes.
    //
    // A category page shows all of its rows, so it searches for nothing. The
    // main page searches every category at once: typed into, it lays out the
    // rows that answer from all of them, as the single page Settings once was.
    val search = SettingsSearch(if (activeCategory == null) searchQuery else "", inPage = activeCategory != null)
    val searching = activeCategory == null && searchQuery.isNotBlank()
    fun shows(category: SettingsCategory) = activeCategory == category || searching
    val watchAvailable = remember { com.music.raaga.wear.WatchInstaller.available(context) }

    // What is left after a keystroke is a different list, and the offset the
    // last one was scrolled to means nothing in it.
    val scrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    var isFirstSearchComposition by remember { mutableStateOf(true) }

    LaunchedEffect(searchQuery) {
        if (isFirstSearchComposition && searchQuery.isEmpty()) {
            // Skip the initial composition during Activity recreation:
            // rememberSaveable already restored the scroll position.
            isFirstSearchComposition = false
        } else {
            isFirstSearchComposition = false
            scrollState.scrollTo(0)
        }
    }

    if (activeCategory == SettingsCategory.SOFTWARE_UPDATE) {
        AndroidSoftwareUpdateHero(
            modifier = modifier,
            contentPadding = contentPadding,
            version = version,
            checkingForUpdate = checkingForUpdate,
            updateAvailable = updateAvailable,
            onCheckForUpdate = onCheckForUpdate,
            onForceCheckForUpdate = onForceCheckForUpdate,
        )
    } else {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(scrollState)
            .padding(contentPadding),
    ) {
        SettingsPageTitle(stringResource(activeCategory?.titleRes ?: R.string.settings))
        if (activeCategory == null) {
            SearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                onSubmit = {},
                placeholder = stringResource(R.string.settings_search_hint),
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 4.dp),
            )

            SearchableSettingsGroup(search, dividerInset = BADGE_TEXT_INSET) {
                val accountTitle = stringResource(R.string.account_integrations)
                // What the row opens is the scrobbling screen, so the services it
                // signs into are worth typing at this field even though none of
                // them is named on the row itself.
                row(accountTitle, "scrobbling", "last.fm", "listenbrainz") {
                    val avatarUrl = account?.thumbnailUrl?.takeIf { signedIn }
                    SettingsRow(
                        icon = Icons.Rounded.Person,
                        badgeColor = Color(0xFF6366F1),
                        iconContent = avatarUrl?.let { url ->
                            {
                                AsyncImage(
                                    model = url,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(30.dp).clip(CircleShape),
                                )
                            }
                        },
                        title = accountTitle,
                        subtitle = account?.email?.takeIf { it.isNotBlank() }
                            ?: stringResource(if (signedIn) R.string.signed_in else R.string.not_signed_in),
                        onClick = onAccountScrobbling,
                    )
                }
                // Sits with the account rather than with Playback: a party is up to
                // five signed-in people, and being signed in is the whole of what
                // the row needs before it will do anything.
                val listenTogetherTitle = stringResource(R.string.listen_together)
                row(listenTogetherTitle, "jam", "party", "sync", "friends") {
                    SettingsRow(
                        icon = Icons.Rounded.Groups,
                        badgeColor = Color(0xFFEC4899),
                        title = listenTogetherTitle,
                        subtitle = party.code?.let {
                            stringResource(R.string.listen_together_in_party, it)
                        } ?: stringResource(R.string.listen_together_subtitle),
                        badge = party.members.size.takeIf { party.inParty && it > 1 }?.toString(),
                        onClick = onListenTogether,
                    )
                }
                if (!searching) {
                    val connectToPcTitle = stringResource(R.string.connect_to_pc)
                    row(connectToPcTitle, "connect", "pc", "web", "lan", "devices") {
                        SettingsRow(
                            icon = Icons.Rounded.Laptop,
                            badgeColor = Color(0xFF14B8A6),
                            title = connectToPcTitle,
                            subtitle = formatConnectHeroSubtitle(
                                enabled = connectEnabled,
                                visibleName = visibleDeviceName,
                                addressHint = connectAddressHint,
                                activeRemoteName = connectActiveRemote?.name,
                                connectedPeerCount = connectPeers.size,
                            ),
                            badge = connectPeers.size.takeIf { it > 0 }?.toString(),
                            onClick = { onActiveCategoryChange(SettingsCategory.DEVICES_AND_CONNECT) },
                        )
                    }
                }
            }
        }

        // The row that used to sit at the top of this group was called
        // "Lossless / HQ Audio" and toggled `SourceRegistry.setModuleEnabled` —
        // it switched the *module source* on and off, not lossless. Sources
        // above lists that as the module's own row now. Lossless itself is no
        // longer a setting at all — see
        // [SourceResolver.requestForNow][com.music.raaga.data.sources.SourceResolver.requestForNow].
        // The 9 groups of categories, each opening its own page — until there is
        // a query, when matching rows answer inline below.
        if (activeCategory == null && !searching) {
            SettingsCategoryList(
                onSources = onSources,
                onOpen = onActiveCategoryChange,
                watchAvailable = watchAvailable,
                onWearOs = onWearOs,
                updateAvailable = updateAvailable != null,
                checkingForUpdate = checkingForUpdate,
            )
        }

    if (shows(SettingsCategory.AUDIO_QUALITY)) {
        // Card 1: Streaming Quality
        SearchableSettingsGroup(
            search,
            header = stringResource(R.string.audio_quality),
        ) {
            val onWifiTitle = stringResource(R.string.on_wifi)
            row(onWifiTitle, "wi-fi", "streaming quality") {
                SettingsRow(
                    icon = Icons.Rounded.Wifi,
                    title = onWifiTitle,
                    badge = stringResource(R.string.in_use).takeIf { metered == false },
                    value = wifiQuality.localizedLabel(),
                    onClick = { picking = QualityTarget.WIFI },
                )
            }
            val onMobileDataTitle = stringResource(R.string.on_mobile_data)
            row(onMobileDataTitle, "cellular", "streaming quality") {
                SettingsRow(
                    icon = Icons.Rounded.SignalCellularAlt,
                    title = onMobileDataTitle,
                    badge = stringResource(R.string.in_use).takeIf { metered == true },
                    value = cellularQuality.localizedLabel(),
                    onClick = { picking = QualityTarget.CELLULAR },
                )
            }
            val dolbyAtmosTitle = stringResource(R.string.dolby_atmos)
            row(dolbyAtmosTitle, "surround", "e-ac-3") {
                BypassedByBitPerfect(bitPerfectReady) {
                    SettingsRow(
                        iconPainter = painterResource(R.drawable.ic_dolby_atmos),
                        title = dolbyAtmosTitle,
                        subtitle = stringResource(
                            if (dolbyAtmosSupported) {
                                R.string.dolby_atmos_subtitle
                            } else {
                                R.string.dolby_atmos_unavailable
                            },
                        ),
                        enabled = dolbyAtmosSupported,
                        trailing = {
                            Switch(
                                checked = dolbyAtmos && dolbyAtmosSupported,
                                onCheckedChange = AppSettings::setDolbyAtmos,
                                enabled = dolbyAtmosSupported,
                                colors = settingsSwitchColors(),
                            )
                        },
                        onClick = { AppSettings.setDolbyAtmos(!dolbyAtmos) },
                    )
                }
            }
        }

        // Card 2: Sources & Matching
        SearchableSettingsGroup(
            search,
            header = "Sources & Matching",
            topSpacing = 22.dp,
        ) {
            val sourceTitle = stringResource(R.string.source)
            val sourceSubtitle = stringResource(R.string.sources_subtitle)
            row(sourceTitle, sourceSubtitle, "addon", "lossless") {
                SettingsRow(
                    icon = Icons.Rounded.Extension,
                    title = sourceTitle,
                    subtitle = sourceSubtitle,
                    onClick = onSources,
                )
            }
            val directSourceTitle = stringResource(R.string.direct_source_stream)
            row(directSourceTitle, "direct source", "stream", "no switching", "addon") {
                SettingsRow(
                    icon = Icons.Rounded.Bolt,
                    title = directSourceTitle,
                    subtitle = stringResource(
                        if (party.inParty) R.string.direct_source_stream_in_party else R.string.direct_source_stream_subtitle,
                    ),
                    trailing = {
                        Switch(
                            checked = directSourceStream && !party.inParty,
                            onCheckedChange = { if (!party.inParty) AppSettings.setDirectSourceStream(it) },
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { if (!party.inParty) AppSettings.setDirectSourceStream(!directSourceStream) },
                )
            }
            val strictMatchingTitle = stringResource(R.string.strict_track_matching)
            row(strictMatchingTitle, "strict matching", "duration gate", "similarity", "anti-preview") {
                SettingsRow(
                    icon = Icons.Rounded.Verified,
                    title = strictMatchingTitle,
                    subtitle = stringResource(R.string.strict_track_matching_subtitle),
                    trailing = {
                        Switch(
                            checked = strictTrackMatching,
                            onCheckedChange = AppSettings::setStrictTrackMatching,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setStrictTrackMatching(!strictTrackMatching) },
                )
            }
            val preferMusicOnlyTitle = stringResource(R.string.prefer_music_only)
            row(preferMusicOnlyTitle, "video", "audio", "music video") {
                SettingsRow(
                    icon = RaagaIcons.MusicNote,
                    title = preferMusicOnlyTitle,
                    subtitle = stringResource(R.string.prefer_music_only_subtitle),
                    trailing = {
                        Switch(
                            checked = preferMusicOnly,
                            onCheckedChange = AppSettings::setPreferMusicOnly,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setPreferMusicOnly(!preferMusicOnly) },
                )
            }
        }

        // Card 3: Output & Hardware
        SearchableSettingsGroup(
            search,
            header = "Output & Hardware",
            topSpacing = 22.dp,
        ) {
            val outputPrecisionTitle = stringResource(R.string.output_precision)
            row(outputPrecisionTitle, "pcm", "bit depth", "sample rate", "dac") {
                SettingsRow(
                    icon = Icons.Rounded.GraphicEq,
                    title = outputPrecisionTitle,
                    subtitle = buildString {
                        append(outputStatus.sink)
                        append(" · ")
                        append(outputStatus.deviceName)
                        (outputStatus.actualSampleRateHz ?: outputStatus.sampleRatesHz.firstOrNull())
                            ?.let { append(" · ${it / 1000.0} kHz") }
                        append(" · ")
                        append(AudioOutputStatus.encodingLabel(outputStatus))
                    },
                )
                SegmentedControl(
                    options = OutputPcmMode.entries.map(OutputPcmMode::label),
                    selectedIndex = OutputPcmMode.entries.indexOf(outputPcmMode),
                    onSelect = { AppSettings.setOutputPcmMode(OutputPcmMode.entries[it]) },
                    modifier = Modifier.padding(start = TEXT_INSET, end = ROW_INSET, bottom = 14.dp),
                )
            }
            val preferUsbDacTitle = stringResource(R.string.prefer_usb_dac)
            row(preferUsbDacTitle, "headphone", "output") {
                SettingsRow(
                    icon = Icons.Rounded.Usb,
                    title = preferUsbDacTitle,
                    badge = stringResource(R.string.connected).takeIf { outputStatus.isUsb },
                    trailing = {
                        Switch(
                            checked = preferUsbDac,
                            onCheckedChange = AppSettings::setPreferUsbDac,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setPreferUsbDac(!preferUsbDac) },
                )
            }
            val bitPerfectTitle = stringResource(R.string.bit_perfect_output)
            val bitPerfectSubtitleText = when (bitPerfectUiState) {
                BitPerfectOutput.UiState.WAITING -> stringResource(R.string.bit_perfect_state_waiting_desc)
                BitPerfectOutput.UiState.ACTIVE -> stringResource(R.string.bit_perfect_state_active_desc)
                BitPerfectOutput.UiState.UNSUPPORTED -> stringResource(R.string.bit_perfect_state_unsupported_desc)
                BitPerfectOutput.UiState.DISCONNECTED -> stringResource(R.string.bit_perfect_state_disconnected_desc)
            }
            val bitPerfectSupportText = when (bitPerfectUiState) {
                BitPerfectOutput.UiState.ACTIVE -> {
                    val rateKhz = if (bitPerfectStatus.sampleRateHz > 0) "${bitPerfectStatus.sampleRateHz / 1000} kHz" else "192 kHz"
                    val bits = if (bitPerfectStatus.outputBits > 0) "${bitPerfectStatus.outputBits}-bit" else "24-bit"
                    val dacLabel = dacInfo.name ?: if (dacInfo.connected) "Built-in DAC" else "USB DAC"
                    "$dacLabel · $rateKhz · $bits"
                }
                BitPerfectOutput.UiState.WAITING -> {
                    dacInfo.name ?: if (dacInfo.connected) "Built-in DAC" else "USB DAC"
                }
                BitPerfectOutput.UiState.UNSUPPORTED -> {
                    stringResource(R.string.bit_perfect_unsupported_desc)
                }
                BitPerfectOutput.UiState.DISCONNECTED -> {
                    if (bitPerfectMode == BitPerfectMode.OFF) stringResource(R.string.off) else (dacInfo.name ?: "DAC / Headphone Output")
                }
            }
            row(bitPerfectTitle, "usb", "dac", "exclusive", "hi-res", "bitperfect", divided = false) {
                BitPerfectCard(
                    uiState = bitPerfectUiState,
                    subtitle = bitPerfectSubtitleText,
                    supportText = bitPerfectSupportText,
                    onClick = { showBitPerfectChoice = true },
                )
            }
            if (bitPerfectMode != BitPerfectMode.OFF) {
                val convertForLimitedDac by AppSettings.convertForLimitedDac.collectAsStateWithLifecycle()
                row(stringResource(R.string.convert_for_limited_dac), "dac", "convert", divided = false) {
                    SettingsSubRow(
                        title = stringResource(R.string.convert_for_limited_dac),
                        subtitle = stringResource(R.string.convert_for_limited_dac_subtitle),
                        checked = convertForLimitedDac,
                        onCheckedChange = AppSettings::setConvertForLimitedDac,
                        indent = ICON_SIZE + ICON_GAP,
                        titleMaxLines = 2,
                    )
                }
                if (bitPerfectMode == BitPerfectMode.USB_DIRECT) {
                    val usbAllowFixedVolume by AppSettings.usbAllowFixedVolume.collectAsStateWithLifecycle()
                    row(stringResource(R.string.usb_allow_fixed_volume), "fixed", "volume", divided = false) {
                        SettingsSubRow(
                            title = stringResource(R.string.usb_allow_fixed_volume),
                            subtitle = stringResource(R.string.usb_allow_fixed_volume_subtitle),
                            checked = usbAllowFixedVolume,
                            onCheckedChange = { allowed ->
                                if (allowed) {
                                    showFixedVolumeConfirm = true
                                } else {
                                    AppSettings.setUsbAllowFixedVolume(false)
                                }
                            },
                            indent = ICON_SIZE + ICON_GAP,
                            titleMaxLines = 2,
                        )
                    }
                }
            }
            val releaseHardwareTitle = stringResource(R.string.release_hardware_on_pause)
            row(releaseHardwareTitle, "audio sink", "hardware lock", "pause", "dac", "battery") {
                SettingsRow(
                    icon = Icons.Rounded.PowerSettingsNew,
                    title = releaseHardwareTitle,
                    subtitle = stringResource(R.string.release_hardware_on_pause_subtitle),
                    trailing = {
                        Switch(
                            checked = releaseHardwareOnPause,
                            onCheckedChange = AppSettings::setReleaseHardwareOnPause,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setReleaseHardwareOnPause(!releaseHardwareOnPause) },
                )
            }
        }

        // Card 4: Sound Processing
        SearchableSettingsGroup(
            search,
            header = "Sound Processing",
            footer = stringResource(R.string.bit_perfect_bypassed_footer).takeIf { bitPerfectReady },
            topSpacing = 22.dp,
        ) {
            val equalizerTitle = stringResource(R.string.equalizer)
            row(equalizerTitle, "eq", "bass", "treble") {
                BypassedByBitPerfect(bitPerfectReady) {
                    SettingsRow(
                        icon = Icons.Rounded.Equalizer,
                        title = equalizerTitle,
                        subtitle = stringResource(R.string.equalizer_subtitle),
                        onClick = onEqualizer,
                    )
                }
            }
            val loudnessTitle = stringResource(R.string.loudness_normalization)
            row(loudnessTitle, "loudness", "volume", "normalize", "replaygain", "lufs") {
                BypassedByBitPerfect(bitPerfectReady) {
                    SettingsRow(
                        icon = Icons.AutoMirrored.Rounded.VolumeUp,
                        title = loudnessTitle,
                        subtitle = stringResource(R.string.loudness_normalization_subtitle),
                        trailing = {
                            Switch(
                                checked = loudnessNormalization,
                                onCheckedChange = AppSettings::setLoudnessNormalization,
                                colors = settingsSwitchColors(),
                            )
                        },
                        onClick = { AppSettings.setLoudnessNormalization(!loudnessNormalization) },
                    )
                }
            }
            if (loudnessNormalization) {
                val loudnessOffOnSpeakerTitle = stringResource(R.string.loudness_off_on_speaker)
                val loudnessOffOnSpeaker by AppSettings.loudnessOffOnSpeaker.collectAsStateWithLifecycle()
                row(loudnessOffOnSpeakerTitle, "speaker", "phone speaker", divided = false) {
                    BypassedByBitPerfect(bitPerfectReady) {
                        SettingsSubRow(
                            title = loudnessOffOnSpeakerTitle,
                            subtitle = "Bypass normalization when playing through device speakers",
                            checked = loudnessOffOnSpeaker,
                            onCheckedChange = AppSettings::setLoudnessOffOnSpeaker,
                            indent = ICON_SIZE + ICON_GAP,
                        )
                    }
                }
                val loudnessTargetTitle = stringResource(R.string.loudness_target)
                val loudnessTarget by AppSettings.loudnessTargetLufs.collectAsStateWithLifecycle()
                row(loudnessTargetTitle, "target", "lufs", "gain") {
                    BypassedByBitPerfect(bitPerfectReady) {
                        SliderRow(
                            icon = Icons.Rounded.Speed,
                            title = loudnessTargetTitle,
                            subtitle = stringResource(R.string.loudness_target_subtitle),
                            value = stringResource(R.string.loudness_target_value, "%.1f".format(Locale.ROOT, loudnessTarget)),
                            sliderValue = loudnessTarget,
                            onSliderValue = { AppSettings.setLoudnessTargetLufs(it) },
                            valueRange = AppSettings.MIN_LOUDNESS_TARGET_LUFS..AppSettings.MAX_LOUDNESS_TARGET_LUFS,
                            steps = 27,
                        )
                    }
                }
            }
            val spatialAudioTitle = stringResource(R.string.spatial_audio)
            row(spatialAudioTitle, "surround", "3d") {
                BypassedByBitPerfect(bitPerfectReady) {
                    SettingsRow(
                        icon = Icons.Rounded.SurroundSound,
                        title = spatialAudioTitle,
                        subtitle = if (playingDolbyAtmos) {
                            stringResource(R.string.spatial_audio_atmos_subtitle)
                        } else {
                            stringResource(R.string.spatial_audio_subtitle)
                        },
                        trailing = {
                            Switch(
                                checked = spatialAudio,
                                onCheckedChange = AppSettings::setSpatialAudio,
                                colors = settingsSwitchColors(),
                            )
                        },
                        onClick = { AppSettings.setSpatialAudio(!spatialAudio) },
                    )
                }
            }
            val reverbTitle = stringResource(R.string.reverb)
            row(reverbTitle, "room", "hall", "plate", "cathedral", "ambience") {
                BypassedByBitPerfect(bitPerfectReady) {
                    SettingsRow(
                        icon = Icons.Rounded.Waves,
                        title = reverbTitle,
                        subtitle = stringResource(R.string.reverb_subtitle),
                        trailing = {
                            Switch(
                                checked = reverbEnabled,
                                onCheckedChange = AppSettings::setReverbEnabled,
                                colors = settingsSwitchColors(),
                            )
                        },
                        onClick = { AppSettings.setReverbEnabled(!reverbEnabled) },
                    )
                    AnimatedVisibility(visible = reverbEnabled) {
                        ReverbControls(
                            settings = reverb,
                            onChange = AppSettings::setReverb,
                            modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
                        )
                    }
                }
            }
            val peakLimiterTitle = stringResource(R.string.peak_limiter)
            row(peakLimiterTitle, "peak limiter", "clipping", "anti-distortion", "equalizer") {
                BypassedByBitPerfect(bitPerfectReady) {
                    SettingsRow(
                        icon = Icons.Rounded.Shield,
                        title = peakLimiterTitle,
                        subtitle = stringResource(R.string.peak_limiter_subtitle),
                        trailing = {
                            Switch(
                                checked = peakLimiterEnabled,
                                onCheckedChange = AppSettings::setPeakLimiterEnabled,
                                colors = settingsSwitchColors(),
                            )
                        },
                        onClick = { AppSettings.setPeakLimiterEnabled(!peakLimiterEnabled) },
                    )
                }
            }
        }
    }

    if (shows(SettingsCategory.DOWNLOADS)) {
        // Card 1: Quality & Network
        SearchableSettingsGroup(
            search,
            header = stringResource(R.string.downloads),
        ) {
            val downloadQualityTitle = stringResource(R.string.download_quality)
            row(downloadQualityTitle, "offline", "lossless") {
                SettingsRow(
                    icon = Icons.Rounded.HighQuality,
                    title = downloadQualityTitle,
                    subtitle = stringResource(R.string.download_quality_subtitle, downloadQuality.perTrack),
                    value = downloadQuality.localizedLabel(),
                    onClick = { pickingDownloadQuality = true },
                )
            }
            val downloadWifiOnlyTitle = stringResource(R.string.download_wifi_only)
            row(downloadWifiOnlyTitle, "wi-fi", "cellular") {
                SettingsRow(
                    icon = Icons.Rounded.Wifi,
                    title = downloadWifiOnlyTitle,
                    badge = stringResource(R.string.blocking).takeIf { wifiOnlyDownloads && metered == true },
                    trailing = {
                        Switch(
                            checked = wifiOnlyDownloads,
                            onCheckedChange = AppSettings::setWifiOnlyDownloads,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setWifiOnlyDownloads(!wifiOnlyDownloads) },
                )
            }
        }

        // Card 2: Files & Extras
        SearchableSettingsGroup(
            search,
            header = "Files & Extras",
            topSpacing = 22.dp,
        ) {
            val exportDownloadsTitle = stringResource(R.string.export_compatible_downloads)
            row(exportDownloadsTitle, "music folder") {
                SettingsRow(
                    icon = Icons.Rounded.FolderOpen,
                    title = exportDownloadsTitle,
                    subtitle = (
                        LocalMediaRepository.selectedFolderLabel(downloadFolderUri)
                            ?: "Music/${DownloadStore.FOLDER}"
                        ).takeIf { exportDownloads },
                    trailing = {
                        Switch(
                            checked = exportDownloads,
                            onCheckedChange = { enabled ->
                                AppSettings.setExportDownloads(enabled)
                                LibrarySongAggregator.syncOfflineSongs(context, forceRefresh = true)
                            },
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = {
                        val next = !exportDownloads
                        AppSettings.setExportDownloads(next)
                        LibrarySongAggregator.syncOfflineSongs(context, forceRefresh = true)
                    },
                )
            }
            if (exportDownloads) {
                val downloadFolderTitle = stringResource(R.string.download_folder)
                row(downloadFolderTitle, "folder", "location", "path") {
                    SettingsRow(
                        icon = Icons.Rounded.Folder,
                        title = downloadFolderTitle,
                        subtitle = LocalMediaRepository.selectedFolderLabel(downloadFolderUri)
                            ?: "Music/${DownloadStore.FOLDER}",
                        onClick = { downloadFolderPicker.launch(null) },
                    )
                }
                if (downloadFolderUri.isNotBlank()) {
                    val useDefaultDownloadFolderTitle = stringResource(R.string.use_default_download_folder)
                    row(useDefaultDownloadFolderTitle, "folder", "default") {
                        SettingsRow(
                            icon = Icons.Rounded.RestartAlt,
                            title = useDefaultDownloadFolderTitle,
                            subtitle = stringResource(R.string.use_default_download_folder_subtitle),
                            onClick = {
                                AppSettings.setDownloadFolderUri("")
                                LibrarySongAggregator.syncOfflineSongs(context, forceRefresh = true)
                            },
                        )
                    }
                }
            }
            val saveSyncedLyricsTitle = stringResource(R.string.save_synced_lyrics)
            row(saveSyncedLyricsTitle, "lrc", "lyrics", "sync lyrics") {
                SettingsRow(
                    icon = Icons.AutoMirrored.Rounded.Notes,
                    title = saveSyncedLyricsTitle,
                    subtitle = stringResource(R.string.save_synced_lyrics_subtitle),
                    trailing = {
                        Switch(
                            checked = exportSyncedLyrics,
                            onCheckedChange = AppSettings::setExportSyncedLyrics,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setExportSyncedLyrics(!exportSyncedLyrics) },
                )
            }
            val saveAlbumArtworkTitle = stringResource(R.string.save_album_artwork)
            row(saveAlbumArtworkTitle, "cover", "art", "jpg") {
                SettingsRow(
                    icon = Icons.Rounded.Image,
                    title = saveAlbumArtworkTitle,
                    subtitle = stringResource(R.string.save_album_artwork_subtitle),
                    trailing = {
                        Switch(
                            checked = exportArtwork,
                            onCheckedChange = AppSettings::setExportArtwork,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setExportArtwork(!exportArtwork) },
                )
            }
        }

        // Card 3: Automatic Sync
        SearchableSettingsGroup(
            search,
            header = "Automatic Sync",
            topSpacing = 22.dp,
        ) {
            val autoDownloadPlaylistsTitle = stringResource(R.string.auto_download_playlists)
            row(autoDownloadPlaylistsTitle, "playlist", "auto download", "offline") {
                SettingsRow(
                    icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    title = autoDownloadPlaylistsTitle,
                    subtitle = stringResource(R.string.auto_download_playlists_subtitle),
                    value = autoDownloadPlaylists.localizedLabel(),
                    onClick = { pickingAutoDownloadPlaylists = true },
                )
            }
            row("Keep playlists updated", "sync", "playlist", "update") {
                SettingsRow(
                    icon = Icons.Rounded.Sync,
                    title = "Keep playlists updated",
                    subtitle = "Check downloaded playlists for new songs every 12 hours (Wi-Fi)",
                    trailing = {
                        Switch(
                            checked = keepPlaylistsUpdated,
                            onCheckedChange = { enabled ->
                                AppSettings.setKeepPlaylistsUpdated(enabled)
                                if (enabled) PlaylistSyncWorker.schedule(context)
                                else PlaylistSyncWorker.cancel(context)
                            },
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = {
                        val next = !keepPlaylistsUpdated
                        AppSettings.setKeepPlaylistsUpdated(next)
                        if (next) PlaylistSyncWorker.schedule(context)
                        else PlaylistSyncWorker.cancel(context)
                    },
                )
            }
            val downloadLikedTitle = stringResource(R.string.download_liked_songs)
            row(downloadLikedTitle, "liked", "favorites", "offline", "automatic") {
                SettingsRow(
                    icon = RaagaIcons.HeartFilled,
                    title = downloadLikedTitle,
                    subtitle = stringResource(R.string.download_liked_songs_subtitle),
                    trailing = {
                        Switch(
                            checked = downloadLikedSongs,
                            onCheckedChange = AppSettings::setDownloadLikedSongs,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setDownloadLikedSongs(!downloadLikedSongs) },
                )
            }
        }
    }

    if (shows(SettingsCategory.PLAYBACK)) {
        // Card 1: Transitions
        SearchableSettingsGroup(
            search,
            header = stringResource(R.string.playback),
            footer = stringResource(R.string.bit_perfect_bypassed_footer).takeIf { bitPerfectReady },
        ) {
            val automixTitle = stringResource(R.string.automix)
            val automixSameAlbumTitle = stringResource(R.string.automix_same_album)
            val artTransitionTitle = stringResource(R.string.automix_art_transition)
            val miniArtTransitionTitle = stringResource(R.string.automix_mini_art_transition)
            row(
                automixTitle, "automix", "smart fade", "dj", "transitions",
                automixSameAlbumTitle.takeIf { smartFade }, "album".takeIf { smartFade }, "gapless".takeIf { smartFade },
                artTransitionTitle.takeIf { smartFade }, miniArtTransitionTitle.takeIf { smartFade },
            ) {
                BypassedByBitPerfect(bitPerfectReady) {
                    SettingsRow(
                        icon = Icons.Rounded.AutoAwesome,
                        title = automixTitle,
                        subtitle = stringResource(R.string.advanced_automix_subtitle),
                        trailing = {
                            Switch(
                                checked = smartFade,
                                onCheckedChange = AppSettings::setSmartFadeEnabled,
                                colors = settingsSwitchColors(),
                            )
                        },
                        onClick = { AppSettings.setSmartFadeEnabled(!smartFade) },
                    )
                    if (smartFade) {
                        val artwork by AppSettings.autoMixArtwork.collectAsStateWithLifecycle()
                        SettingsSubRow(
                            title = automixSameAlbumTitle,
                            subtitle = stringResource(R.string.automix_same_album_subtitle),
                            checked = automixSameAlbum,
                            onCheckedChange = AppSettings::setAutomixSameAlbum,
                            enabled = !bitPerfectReady,
                            indent = ICON_SIZE + ICON_GAP,
                            subtitleEndPadding = 12.dp,
                        )
                        SettingsSubRow(
                            title = artTransitionTitle,
                            subtitle = stringResource(R.string.automix_art_transition_subtitle),
                            checked = artwork.artTransition,
                            onCheckedChange = AppSettings::setAutoMixArtTransition,
                            enabled = !bitPerfectReady,
                            indent = ICON_SIZE + ICON_GAP,
                            subtitleEndPadding = 12.dp,
                        )
                        SettingsSubRow(
                            title = miniArtTransitionTitle,
                            subtitle = stringResource(R.string.automix_mini_art_transition_subtitle),
                            checked = artwork.miniPlayerTransition,
                            onCheckedChange = AppSettings::setAutoMixMiniPlayerTransition,
                            enabled = !bitPerfectReady,
                            indent = ICON_SIZE + ICON_GAP,
                            titleMaxLines = 2,
                            subtitleEndPadding = 12.dp,
                        )
                    }
                }
            }
            if (smartFade) {
                val automixPerformanceTitle = stringResource(R.string.automix_performance)
                row(automixPerformanceTitle, "cpu", "battery", "automix") {
                    BypassedByBitPerfect(bitPerfectReady) {
                        SettingsRow(
                            icon = Icons.Rounded.Bolt,
                            title = automixPerformanceTitle,
                            subtitle = stringResource(R.string.automix_performance_subtitle),
                            value = automixPerformance.localizedLabel(),
                            onClick = { pickingAutomixPerformance = true },
                        )
                    }
                }
            }
            val crossfadeTitle = stringResource(R.string.crossfade)
            val isCrossfadeOn = crossfadeMode != CrossfadeMode.OFF
            row(crossfadeTitle, "crossfade", "fade", "seconds", "overlap") {
                BypassedByBitPerfect(bitPerfectReady) {
                    SettingsRow(
                        icon = Icons.AutoMirrored.Rounded.CompareArrows,
                        title = crossfadeTitle,
                        subtitle = stringResource(R.string.crossfade_subtitle),
                        trailing = {
                            Switch(
                                checked = isCrossfadeOn,
                                onCheckedChange = { on -> AppSettings.setCrossfadeEnabled(on) },
                                colors = settingsSwitchColors(),
                            )
                        },
                        onClick = { AppSettings.setCrossfadeEnabled(!isCrossfadeOn) },
                    )
                }
            }
            if (isCrossfadeOn) {
                row(stringResource(R.string.crossfade_mode_manual), "crossfade", "seconds") {
                    BypassedByBitPerfect(bitPerfectReady) {
                        SliderRow(
                            icon = Icons.Rounded.Tune,
                            title = stringResource(R.string.crossfade_mode_manual),
                            subtitle = stringResource(R.string.crossfade_mode_manual_desc),
                            value = "${crossfadeSeconds}s",
                            sliderValue = crossfadeSeconds.toFloat(),
                            onSliderValue = { AppSettings.setCrossfadeSeconds(it.roundToInt()) },
                            valueRange = 1f..12f,
                            steps = 10,
                        )
                    }
                }
            }
        }

        // Card 2: Queue & Smart Playback
        SearchableSettingsGroup(
            search,
            header = "Queue & Smart Playback",
            topSpacing = 22.dp,
        ) {
            val skipSilenceTitle = stringResource(R.string.skip_silence)
            row(skipSilenceTitle, "silence") {
                BypassedByBitPerfect(bitPerfectReady) {
                    SettingsRow(
                        icon = Icons.AutoMirrored.Rounded.VolumeOff,
                        title = skipSilenceTitle,
                        subtitle = if (outputStatus.actualEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                            stringResource(R.string.skip_silence_float_subtitle)
                        } else {
                            stringResource(R.string.skip_silence_subtitle)
                        },
                        trailing = {
                            Switch(
                                checked = skipSilence,
                                onCheckedChange = AppSettings::setSkipSilence,
                                colors = settingsSwitchColors(),
                            )
                        },
                        onClick = { AppSettings.setSkipSilence(!skipSilence) },
                    )
                }
            }
            val smartTrackBufferingTitle = stringResource(R.string.smart_track_buffering)
            row(smartTrackBufferingTitle, "buffer", "buffering", "offline", "download", "network", "storage") {
                SettingsRow(
                    icon = Icons.Rounded.Download,
                    title = smartTrackBufferingTitle,
                    subtitle = stringResource(R.string.smart_track_buffering_subtitle),
                    trailing = {
                        Switch(
                            checked = smartTrackBuffering,
                            onCheckedChange = AppSettings::setSmartTrackBuffering,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setSmartTrackBuffering(!smartTrackBuffering) },
                )
            }
            val playNextOnSwipeTitle = stringResource(R.string.play_next_on_swipe)
            row(playNextOnSwipeTitle, "swipe", "queue") {
                SettingsRow(
                    icon = Icons.Rounded.SwipeRight,
                    title = playNextOnSwipeTitle,
                    subtitle = if (swipeToPlayNext) {
                        stringResource(R.string.swipe_plays_next)
                    } else {
                        stringResource(R.string.swipe_adds_to_queue)
                    },
                    trailing = {
                        Switch(
                            checked = swipeToPlayNext,
                            onCheckedChange = AppSettings::setSwipeToPlayNext,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setSwipeToPlayNext(!swipeToPlayNext) },
                )
            }
            val dontRepeatSongsTitle = stringResource(R.string.dont_repeat_songs)
            row(dontRepeatSongsTitle, "radio", "suggestions") {
                SettingsRow(
                    icon = Icons.Rounded.History,
                    title = dontRepeatSongsTitle,
                    subtitle = stringResource(R.string.dont_repeat_songs_subtitle),
                    trailing = {
                        Switch(
                            checked = dontRepeatSuggestions,
                            onCheckedChange = AppSettings::setDontRepeatSuggestions,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setDontRepeatSuggestions(!dontRepeatSuggestions) },
                )
            }
            val smartAlignmentTitle = stringResource(R.string.smart_version_alignment)
            row(smartAlignmentTitle, "alignment", "sync", "waveform", "video", "audio", "skit", "intro") {
                SettingsRow(
                    icon = Icons.Rounded.SyncAlt,
                    title = smartAlignmentTitle,
                    subtitle = stringResource(R.string.smart_version_alignment_subtitle),
                    trailing = {
                        Switch(
                            checked = smartVersionAlignment,
                            onCheckedChange = AppSettings::setSmartVersionAlignment,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setSmartVersionAlignment(!smartVersionAlignment) },
                )
            }
            val bestPartTitle = stringResource(R.string.show_best_part)
            row(bestPartTitle, "best part", "chorus", "skip", "replayed", "highlight") {
                SettingsRow(
                    icon = Icons.Rounded.Star,
                    title = bestPartTitle,
                    subtitle = stringResource(R.string.show_best_part_subtitle),
                    trailing = {
                        Switch(
                            checked = bestPart,
                            onCheckedChange = AppSettings::setShowBestPart,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setShowBestPart(!bestPart) },
                )
            }
        }

        // Card 3: Behavior & Feedback
        SearchableSettingsGroup(
            search,
            header = "Behavior & Feedback",
            topSpacing = 22.dp,
        ) {
            val autoPlayRecognizedSongTitle = stringResource(R.string.auto_play_recognized_song)
            row(autoPlayRecognizedSongTitle, "recognize", "recognition", "autoplay", "song") {
                SettingsRow(
                    icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                    title = autoPlayRecognizedSongTitle,
                    subtitle = stringResource(R.string.auto_play_recognized_song_subtitle),
                    trailing = {
                        Switch(
                            checked = autoPlayRecognizedSong,
                            onCheckedChange = AppSettings::setAutoPlayRecognizedSong,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = {
                        AppSettings.setAutoPlayRecognizedSong(!autoPlayRecognizedSong)
                    },
                )
            }
            val stopMusicOnCloseTitle = stringResource(R.string.stop_music_on_close)
            row(stopMusicOnCloseTitle, "notification", "background") {
                SettingsRow(
                    icon = Icons.Rounded.MusicOff,
                    title = stopMusicOnCloseTitle,
                    subtitle = stringResource(R.string.stop_music_on_close_subtitle),
                    trailing = {
                        Switch(
                            checked = stopOnTaskRemoved,
                            onCheckedChange = AppSettings::setStopOnTaskRemoved,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setStopOnTaskRemoved(!stopOnTaskRemoved) },
                )
            }
            row("Auto-play on Bluetooth connect", "bluetooth", "headphones", "car", "autoplay") {
                SettingsRow(
                    icon = Icons.Rounded.Bluetooth,
                    title = "Auto-play on Bluetooth connect",
                    subtitle = "Resume playback when headphones or a car connect",
                    trailing = {
                        Switch(
                            checked = autoPlayOnBluetooth,
                            onCheckedChange = AppSettings::setAutoPlayOnBluetoothConnection,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setAutoPlayOnBluetoothConnection(!autoPlayOnBluetooth) },
                )
            }
            row("Haptic feedback", "haptics", "vibration", "buzz", "playback") {
                SettingsRow(
                    icon = Icons.Rounded.Vibration,
                    title = "Haptic feedback",
                    subtitle = "Subtle vibration for controls and manual playback changes",
                    trailing = {
                        Switch(
                            checked = hapticFeedbackEnabled,
                            onCheckedChange = AppSettings::setHapticFeedbackEnabled,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setHapticFeedbackEnabled(!hapticFeedbackEnabled) },
                )
            }
        }
    }

    if (shows(SettingsCategory.APPEARANCE)) {
        // Card 1: Theme
        SearchableSettingsGroup(
            search,
            header = stringResource(R.string.appearance),
        ) {
            val themeTitle = stringResource(R.string.theme)
            row(themeTitle, "dark mode", "light mode") {
                SettingsRow(icon = Icons.Rounded.DarkMode, title = themeTitle)
                SegmentedControl(
                    options = ThemeMode.entries.map { it.localizedLabel() },
                    selectedIndex = ThemeMode.entries.indexOf(theme),
                    onSelect = { AppSettings.setThemeMode(ThemeMode.entries[it]) },
                    modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
                )
            }
        }

        // Card 2: Player & Artwork
        SearchableSettingsGroup(
            search,
            header = "Player & Artwork",
            topSpacing = 22.dp,
        ) {
            if (fullBleedArtworkAvailable(windowWidth)) {
                val fullScreenCoverArtTitle = stringResource(R.string.full_screen_cover_art)
                row(fullScreenCoverArtTitle, "artwork", "player") {
                    SettingsRow(
                        icon = Icons.Rounded.Fullscreen,
                        title = fullScreenCoverArtTitle,
                        subtitle = stringResource(R.string.full_screen_cover_art_subtitle),
                        trailing = {
                            Switch(
                                checked = fullBleedArtwork,
                                onCheckedChange = AppSettings::setFullBleedArtwork,
                                colors = settingsSwitchColors(),
                            )
                        },
                        onClick = { AppSettings.setFullBleedArtwork(!fullBleedArtwork) },
                    )
                }
            }
            val playerThemeTitle = stringResource(R.string.player_theme)
            row(playerThemeTitle, "background", "player", "mesh", "gradient", "legacy", "simple", "blur") {
                SettingsRow(
                    icon = Icons.Rounded.Gradient,
                    title = playerThemeTitle,
                    subtitle = playerTheme.description(),
                )
                SegmentedControl(
                    options = PlayerTheme.entries.map { it.localizedLabel() },
                    selectedIndex = PlayerTheme.entries.indexOf(playerTheme),
                    onSelect = { AppSettings.setPlayerTheme(PlayerTheme.entries[it]) },
                    modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
                )
            }
            val animatedCoverArtTitle = stringResource(R.string.animated_cover_art)
            row(animatedCoverArtTitle, "canvas", "video", "spotify") {
                SettingsRow(
                    icon = Icons.Rounded.Animation,
                    title = animatedCoverArtTitle,
                    subtitle = stringResource(R.string.animated_cover_art_subtitle),
                    trailing = {
                        Switch(
                            checked = animatedCanvas,
                            onCheckedChange = AppSettings::setAnimatedCanvas,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setAnimatedCanvas(!animatedCanvas) },
                )
            }
            if (animatedCanvas) {
                val coverCellularTitle = stringResource(R.string.animated_cover_cellular)
                row(coverCellularTitle, "canvas", "cellular", divided = false) {
                    SettingsSubRow(
                        title = coverCellularTitle,
                        checked = canvasOverCellular,
                        onCheckedChange = AppSettings::setCanvasOverCellular,
                    )
                }
                val spotifyCanvasTitle = stringResource(R.string.spotify_canvas)
                row(spotifyCanvasTitle, "spotify", "canvas", divided = false) {
                    SettingsSubRow(
                        title = spotifyCanvasTitle,
                        subtitle = stringResource(R.string.spotify_canvas_subtitle),
                        checked = spotifyCanvasEnabled,
                        onCheckedChange = AppSettings::setSpotifyCanvasEnabled,
                    )
                }
                if (spotifyCanvasEnabled) {
                    val spotifySetupTitle = stringResource(R.string.integrate_spotify_canvas)
                    row(spotifySetupTitle, "spotify", "canvas", "setup", divided = false) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onSpotifyCanvasAuth)
                                .padding(start = ROW_INSET + 8.dp, end = ROW_INSET, top = 2.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = spotifySetupTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = SettingsGreen,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Chevron()
                        }
                    }
                }
            }
            val signatureApiEnabled by AppSettings.signatureApiEnabled.collectAsStateWithLifecycle()
            val signaturesTitle = stringResource(R.string.artist_signatures)
            row(signaturesTitle, "signature", "artist", "handwritten") {
                SettingsRow(
                    icon = Icons.Rounded.Draw,
                    title = signaturesTitle,
                    subtitle = stringResource(R.string.artist_signatures_description),
                    trailing = {
                        Switch(
                            checked = signatureApiEnabled,
                            onCheckedChange = AppSettings::setSignatureApiEnabled,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = onArtistSignatures,
                )
            }
            val squareThumbsTitle = stringResource(R.string.square_video_thumbnails)
            row(squareThumbsTitle, "video thumbnail", "square", "aspect ratio", "1:1") {
                SettingsRow(
                    icon = Icons.Rounded.CropSquare,
                    title = squareThumbsTitle,
                    subtitle = stringResource(R.string.square_video_thumbnails_subtitle),
                    trailing = {
                        Switch(
                            checked = squareVideoThumbnails,
                            onCheckedChange = AppSettings::setSquareVideoThumbnails,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setSquareVideoThumbnails(!squareVideoThumbnails) },
                )
            }
        }

        // Card 4: General
        SearchableSettingsGroup(
            search,
            header = "General",
            topSpacing = 22.dp,
        ) {
            val appLanguageTitle = stringResource(R.string.app_language)
            row(appLanguageTitle, "locale", "translate") {
                SettingsRow(
                    icon = Icons.Rounded.Language,
                    title = appLanguageTitle,
                    subtitle = stringResource(languageDisplayNameRes(selectedLanguage)),
                    onClick = onAppLanguage,
                )
            }
            val starFavoriteTitle = stringResource(R.string.star_favorite_title)
            row(starFavoriteTitle, "star", "heart", "favorite", "like") {
                SettingsRow(
                    icon = if (useStarFavorite) RaagaIcons.StarFilled else RaagaIcons.HeartFilled,
                    title = starFavoriteTitle,
                    subtitle = stringResource(R.string.star_favorite_description),
                    trailing = {
                        Switch(
                            checked = useStarFavorite,
                            onCheckedChange = AppSettings::setUseStarFavorite,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setUseStarFavorite(!useStarFavorite) },
                )
            }
        }
    }

    if (shows(SettingsCategory.LOCK_SCREEN)) SearchableSettingsGroup(
        search,
        header = stringResource(R.string.lock_screen),
        footer = stringResource(R.string.lock_screen_footer),
    ) {
        val lockScreenPlayerTitle = stringResource(R.string.lock_screen_player)
        row(lockScreenPlayerTitle, "lock screen", "lockscreen", "keyguard", "player") {
            val context = LocalContext.current
            var lockAccess by remember { mutableStateOf(LockScreenAccess.granted(context)) }
            var popupsOff by remember { mutableStateOf(LockScreenAccess.backgroundPopupsOff(context)) }
            var enableOnReturn by rememberSaveable { mutableStateOf(false) }
            androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                lockAccess = LockScreenAccess.granted(context)
                popupsOff = LockScreenAccess.backgroundPopupsOff(context)
                if (enableOnReturn) {
                    enableOnReturn = false
                    if (lockAccess || LockScreenAccess.canDrawOverlays(context)) {
                        AppSettings.setLockScreenPlayer(true)
                    }
                }
            }
            val setLockScreenPlayer: (Boolean) -> Unit = { on ->
                when {
                    !on -> AppSettings.setLockScreenPlayer(false)
                    lockAccess -> AppSettings.setLockScreenPlayer(true)
                    else -> {
                        enableOnReturn = true
                        LockScreenAccess.openNextMissing(context)
                    }
                }
            }
            SettingsRow(
                icon = Icons.Rounded.Lock,
                title = lockScreenPlayerTitle,
                subtitle = stringResource(R.string.lock_screen_player_subtitle),
                trailing = {
                    Switch(
                        checked = lockScreenPlayer,
                        onCheckedChange = setLockScreenPlayer,
                        colors = settingsSwitchColors(),
                    )
                },
                onClick = { setLockScreenPlayer(!lockScreenPlayer) },
            )
            if (lockScreenPlayer && (!lockAccess || popupsOff)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { LockScreenAccess.openNextMissing(context) }
                        .padding(start = ROW_INSET, end = ROW_INSET, top = 4.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.lock_screen_player_permission),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(
                                if (lockAccess) {
                                    R.string.lock_screen_player_background_popups
                                } else {
                                    R.string.lock_screen_player_permission_subtitle
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Chevron()
                }
            }
        }
        val lockScreenWhenPausedTitle = stringResource(R.string.lock_screen_when_paused)
        row(lockScreenWhenPausedTitle, "paused", "lock screen") {
            SettingsRow(
                icon = Icons.Rounded.PlayCircle,
                title = lockScreenWhenPausedTitle,
                subtitle = stringResource(R.string.lock_screen_when_paused_subtitle),
                trailing = {
                    Switch(
                        checked = lockScreenWhenPaused,
                        onCheckedChange = AppSettings::setLockScreenWhenPaused,
                        enabled = lockScreenPlayer,
                        colors = settingsSwitchColors(),
                    )
                },
                onClick = { if (lockScreenPlayer) AppSettings.setLockScreenWhenPaused(!lockScreenWhenPaused) },
            )
        }
        val lockScreenClockTitle = stringResource(R.string.lock_screen_clock)
        row(lockScreenClockTitle, "clock", "time", "lock screen") {
            SettingsRow(
                icon = Icons.Rounded.Schedule,
                title = lockScreenClockTitle,
                subtitle = stringResource(R.string.lock_screen_clock_subtitle),
            )
            SegmentedControl(
                options = listOf(
                    stringResource(R.string.lock_screen_clock_large),
                    stringResource(R.string.lock_screen_clock_compact),
                ),
                selectedIndex = if (lockScreenLargeClock) 0 else 1,
                onSelect = { AppSettings.setLockScreenLargeClock(it == 0) },
                enabled = lockScreenPlayer,
                modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
        val lockScreenAnimatedArtworkTitle = stringResource(R.string.lock_screen_animated_artwork)
        row(lockScreenAnimatedArtworkTitle, "canvas", "animated", "video", "lock screen") {
            SettingsRow(
                icon = Icons.Rounded.Animation,
                title = lockScreenAnimatedArtworkTitle,
                subtitle = stringResource(R.string.lock_screen_animated_artwork_subtitle),
                trailing = {
                    Switch(
                        checked = lockScreenAnimatedArtwork,
                        onCheckedChange = AppSettings::setLockScreenAnimatedArtwork,
                        enabled = lockScreenPlayer,
                        colors = settingsSwitchColors(),
                    )
                },
                onClick = { if (lockScreenPlayer) AppSettings.setLockScreenAnimatedArtwork(!lockScreenAnimatedArtwork) },
            )
        }
        val lockScreenTallArtworkTitle = stringResource(R.string.lock_screen_tall_artwork)
        row(lockScreenTallArtworkTitle, "artwork", "portrait", "cover", "lock screen") {
            SettingsRow(
                icon = Icons.Rounded.Fullscreen,
                title = lockScreenTallArtworkTitle,
                subtitle = stringResource(R.string.lock_screen_tall_artwork_subtitle),
                trailing = {
                    Switch(
                        checked = lockScreenTallArtwork,
                        onCheckedChange = AppSettings::setLockScreenTallArtwork,
                        enabled = lockScreenPlayer,
                        colors = settingsSwitchColors(),
                    )
                },
                onClick = { if (lockScreenPlayer) AppSettings.setLockScreenTallArtwork(!lockScreenTallArtwork) },
            )
        }
        val volumeBarTitle = stringResource(R.string.lock_screen_volume_bar)
        row(volumeBarTitle, "volume", "slider", "lock screen") {
            SettingsRow(
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                title = volumeBarTitle,
                subtitle = stringResource(R.string.lock_screen_volume_bar_subtitle),
                trailing = {
                    Switch(
                        checked = lockScreenVolumeBar,
                        onCheckedChange = AppSettings::setLockScreenVolumeBar,
                        enabled = lockScreenPlayer,
                        colors = settingsSwitchColors(),
                    )
                },
                onClick = { if (lockScreenPlayer) AppSettings.setLockScreenVolumeBar(!lockScreenVolumeBar) },
            )
        }
        val lockScreenQuickActionsTitle = stringResource(R.string.lock_screen_quick_actions)
        row(lockScreenQuickActionsTitle, "flashlight", "torch", "camera", "lock screen") {
            SettingsRow(
                icon = Icons.Rounded.SmartButton,
                title = lockScreenQuickActionsTitle,
                subtitle = stringResource(R.string.lock_screen_quick_actions_subtitle),
                trailing = {
                    Switch(
                        checked = lockScreenQuickActions,
                        onCheckedChange = AppSettings::setLockScreenQuickActions,
                        enabled = lockScreenPlayer,
                        colors = settingsSwitchColors(),
                    )
                },
                onClick = { if (lockScreenPlayer) AppSettings.setLockScreenQuickActions(!lockScreenQuickActions) },
            )
        }
        val lockScreenKeepAwakeTitle = stringResource(R.string.lock_screen_keep_awake)
        row(lockScreenKeepAwakeTitle, "awake", "screen on", "timeout", "lock screen") {
            SettingsRow(
                icon = Icons.Rounded.Brightness4,
                title = lockScreenKeepAwakeTitle,
                subtitle = stringResource(R.string.lock_screen_keep_awake_subtitle),
                trailing = {
                    Switch(
                        checked = lockScreenKeepAwake,
                        onCheckedChange = AppSettings::setLockScreenKeepAwake,
                        enabled = lockScreenPlayer,
                        colors = settingsSwitchColors(),
                    )
                },
                onClick = { if (lockScreenPlayer) AppSettings.setLockScreenKeepAwake(!lockScreenKeepAwake) },
            )
        }
    }

    if (shows(SettingsCategory.FONTS_AND_ICONS)) {
        SearchableSettingsGroup(
            search,
            header = stringResource(R.string.font_style),
            footer = stringResource(R.string.font_style_subtitle),
        ) {
            val fontTitle = stringResource(R.string.font_style)
            row(fontTitle, "font", "typography", "bold", "sf pro", "ios bold", "new york", "monospace") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ROW_INSET, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AppFont.entries.forEach { option ->
                        val selected = option == font
                        val targetFamily = previewFamilyFor(option)
                        val sampleWeight = when (option) {
                            AppFont.IOS_BOLD -> FontWeight.W800
                            AppFont.SF_PRO -> FontWeight.W700
                            AppFont.NEW_YORK -> FontWeight.W700
                            AppFont.SYSTEM -> FontWeight.Bold
                            AppFont.MONOSPACE -> FontWeight.Bold
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (selected) SettingsGreen.copy(alpha = 0.14f)
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f),
                                )
                                .border(
                                    width = if (selected) 1.6.dp else 0.8.dp,
                                    color = if (selected) SettingsGreen
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .clickable { AppSettings.setAppFont(option) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Text(
                                text = "Aa",
                                fontFamily = targetFamily,
                                fontWeight = sampleWeight,
                                fontSize = 28.sp,
                                letterSpacing = if (option == AppFont.IOS_BOLD) (-0.8).sp else 0.sp,
                                color = if (selected) SettingsGreen else MaterialTheme.colorScheme.onSurface,
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(option.labelRes),
                                    fontFamily = targetFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Now playing • Raaga Music",
                                    fontFamily = targetFamily,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = stringResource(R.string.selected),
                                    tint = SettingsGreen,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        SearchableSettingsGroup(
            search,
            header = stringResource(R.string.app_icon),
            topSpacing = 22.dp,
        ) {
            val appIconTitle = stringResource(R.string.app_icon)
            row(appIconTitle, "icon", "launcher", "logo") {
                var selectedIcon by remember { mutableStateOf(AppIcon.current(context)) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ROW_INSET, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    AppIcon.entries.chunked(3).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowItems.forEach { option ->
                                val selected = option == selectedIcon
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            selectedIcon = option
                                            AppIcon.apply(context, option)
                                        }
                                        .padding(vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(72.dp)
                                            .clip(RoundedCornerShape(20.dp))
                                            .then(
                                                if (selected) {
                                                    Modifier.border(2.dp, SettingsGreen, RoundedCornerShape(20.dp))
                                                } else {
                                                    Modifier.border(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                                                },
                                            )
                                            .padding(4.dp)
                                            .clip(RoundedCornerShape(16.dp)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        val preview = option.previewRes
                                        if (preview == null) {
                                            AndroidView(
                                                factory = { ctx ->
                                                    android.widget.ImageView(ctx).apply { setImageResource(option.iconRes) }
                                                },
                                                modifier = Modifier
                                                    .size(64.dp)
                                                    .clip(RoundedCornerShape(16.dp)),
                                            )
                                        } else {
                                            Image(
                                                painter = painterResource(preview),
                                                contentDescription = null,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .size(64.dp)
                                                    .scale(1.5f),
                                            )
                                        }
                                    }
                                    Text(
                                        text = stringResource(option.labelRes),
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        lineHeight = 13.sp,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) SettingsGreen
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        modifier = Modifier.padding(top = 6.dp),
                                    )
                                }
                            }
                            repeat(3 - rowItems.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }

    if (shows(SettingsCategory.DISPLAY_EFFECTS)) {
        // Card 1: Navigation Bar
        SearchableSettingsGroup(
            search,
            header = stringResource(R.string.settings_display_effects),
        ) {
            val compactNavTitle = stringResource(R.string.compact_nav_icons_only)
            row(compactNavTitle, "bottom bar", "navigation", "icons only", "labels") {
                SettingsRow(
                    icon = Icons.Rounded.ViewAgenda,
                    title = compactNavTitle,
                    subtitle = stringResource(R.string.compact_nav_icons_only_subtitle),
                    trailing = {
                        Switch(
                            checked = compactNavIconsOnly,
                            onCheckedChange = AppSettings::setCompactNavIconsOnly,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setCompactNavIconsOnly(!compactNavIconsOnly) },
                )
            }
            val navBarTabsTitle = stringResource(R.string.settings_nav_bar_tabs)
            val exploreLabel = stringResource(R.string.explore)
            val radioLabel = stringResource(R.string.radio)
            val libraryLabel = stringResource(R.string.library)
            row(navBarTabsTitle, "bottom bar", "tabs", "explore", "radio", "library", "navigation", "icons") {
                SettingsRow(
                    icon = Icons.Rounded.Apps,
                    title = navBarTabsTitle,
                    subtitle = stringResource(R.string.settings_nav_bar_tabs_subtitle),
                )
                SettingsSubRow(
                    title = exploreLabel,
                    checked = showTabExplore,
                    onCheckedChange = AppSettings::setShowTabExplore,
                    indent = ICON_SIZE + ICON_GAP,
                )
                SettingsSubRow(
                    title = radioLabel,
                    checked = showTabRadio,
                    onCheckedChange = AppSettings::setShowTabRadio,
                    indent = ICON_SIZE + ICON_GAP,
                )
                SettingsSubRow(
                    title = libraryLabel,
                    checked = showTabLibrary,
                    onCheckedChange = AppSettings::setShowTabLibrary,
                    indent = ICON_SIZE + ICON_GAP,
                )
            }
        }

        // Card 2: Player Layout
        SearchableSettingsGroup(
            search,
            header = "Player Layout",
            topSpacing = 22.dp,
        ) {
            val adaptiveTrackInfoTitle = stringResource(R.string.adaptive_track_info)
            row(adaptiveTrackInfoTitle, "layout", "player", "lyrics", "track", "info", "compact", "dynamic") {
                SettingsRow(
                    icon = Icons.Rounded.VerticalAlignBottom,
                    title = adaptiveTrackInfoTitle,
                    subtitle = stringResource(R.string.adaptive_track_info_subtitle),
                    trailing = {
                        Switch(
                            checked = adaptiveTrackInfo,
                            onCheckedChange = AppSettings::setAdaptiveTrackInfo,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setAdaptiveTrackInfo(!adaptiveTrackInfo) },
                )
            }
            val hideVolumeBarTitle = stringResource(R.string.hide_volume_bar)
            row(hideVolumeBarTitle, "volume", "player") {
                SettingsRow(
                    icon = Icons.AutoMirrored.Rounded.VolumeMute,
                    title = hideVolumeBarTitle,
                    subtitle = stringResource(R.string.hide_volume_bar_subtitle),
                    trailing = {
                        Switch(
                            checked = hideVolumeBar,
                            onCheckedChange = AppSettings::setHideVolumeBar,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setHideVolumeBar(!hideVolumeBar) },
                )
            }
            val hideSongStatusTitle = stringResource(R.string.hide_song_status)
            row(hideSongStatusTitle, "player", "playing from", "played by") {
                SettingsRow(
                    icon = Icons.Rounded.VisibilityOff,
                    title = hideSongStatusTitle,
                    subtitle = stringResource(R.string.hide_song_status_subtitle),
                    trailing = {
                        Switch(
                            checked = hideSongStatus,
                            onCheckedChange = AppSettings::setHideSongStatus,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setHideSongStatus(!hideSongStatus) },
                )
            }
            val listenTogetherButtonTitle = stringResource(R.string.show_listen_together_button)
            row(listenTogetherButtonTitle, "party", "jam", "output", "headphones", "player") {
                SettingsRow(
                    icon = Icons.Rounded.Groups,
                    title = listenTogetherButtonTitle,
                    subtitle = stringResource(R.string.show_listen_together_button_subtitle),
                    trailing = {
                        Switch(
                            checked = listenTogetherButton,
                            onCheckedChange = AppSettings::setShowListenTogetherButton,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setShowListenTogetherButton(!listenTogetherButton) },
                )
            }
            row("Keep screen on", "awake", "player", "screen", "timeout") {
                SettingsRow(
                    icon = Icons.Rounded.LightMode,
                    title = "Keep screen on",
                    subtitle = "Keep the screen awake while Now Playing is open",
                    trailing = {
                        Switch(
                            checked = keepScreenOn,
                            onCheckedChange = AppSettings::setKeepScreenOn,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setKeepScreenOn(!keepScreenOn) },
                )
            }
        }

        // Card 3: Motion, Glass & Performance
        SearchableSettingsGroup(
            search,
            header = "Motion, Glass & Performance",
            topSpacing = 22.dp,
        ) {
            val reduceAnimationTitle = stringResource(R.string.reduce_animation)
            row(reduceAnimationTitle, "motion") {
                SettingsRow(
                    icon = Icons.Rounded.MotionPhotosOff,
                    title = reduceAnimationTitle,
                    subtitle = stringResource(R.string.reduce_animation_subtitle),
                    trailing = {
                        Switch(
                            checked = reduceAnimation,
                            onCheckedChange = AppSettings::setReduceAnimation,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setReduceAnimation(!reduceAnimation) },
                )
            }
            val reduceDynamicBlurTitle = stringResource(R.string.reduce_dynamic_blur)
            row(reduceDynamicBlurTitle, "blur", "performance") {
                SettingsRow(
                    icon = Icons.Rounded.BlurOff,
                    title = reduceDynamicBlurTitle,
                    subtitle = stringResource(R.string.reduce_dynamic_blur_subtitle),
                    trailing = {
                        Switch(
                            checked = reduceDynamicBlur,
                            onCheckedChange = AppSettings::setReduceDynamicBlur,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setReduceDynamicBlur(!reduceDynamicBlur) },
                )
            }
            val disableBlendEffectsTitle = stringResource(R.string.disable_blend_effects)
            row(disableBlendEffectsTitle, "blend", "blending", "colour", "color", "tint", "player", "menu") {
                SettingsRow(
                    icon = Icons.Rounded.LayersClear,
                    title = disableBlendEffectsTitle,
                    subtitle = stringResource(R.string.disable_blend_effects_subtitle),
                    trailing = {
                        Switch(
                            checked = disableBlendEffects,
                            onCheckedChange = AppSettings::setDisableBlendEffects,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setDisableBlendEffects(!disableBlendEffects) },
                )
            }
            val liquidGlassTitle = stringResource(R.string.liquid_glass)
            row(liquidGlassTitle, "glass", "blur", "liquid glass mode", "performance glass", "shader") {
                SettingsRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = liquidGlassTitle,
                    subtitle = if (!liquidGlassSupported) {
                        stringResource(R.string.liquid_glass_unavailable)
                    } else {
                        liquidGlassMode.description()
                    },
                    enabled = liquidGlassSupported,
                )
                if (liquidGlassSupported) {
                    SegmentedControl(
                        options = LiquidGlassMode.entries.map { it.localizedLabel() },
                        selectedIndex = LiquidGlassMode.entries.indexOf(liquidGlassMode),
                        onSelect = { index ->
                            AppSettings.setLiquidGlassMode(LiquidGlassMode.entries[index])
                        },
                        modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
                    )
                }
            }
            val highPerformanceModeTitle = stringResource(R.string.high_performance_mode)
            row(highPerformanceModeTitle, "frame rate", "refresh rate", "hz", "battery", "smooth") {
                SettingsRow(
                    icon = RaagaIcons.Performance,
                    title = highPerformanceModeTitle,
                    subtitle = if (highPerformanceMode) {
                        stringResource(R.string.high_performance_active, selectedPerformanceRefreshRate)
                    } else {
                        stringResource(R.string.high_performance_subtitle)
                    },
                    trailing = {
                        Switch(
                            checked = highPerformanceMode,
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    showPerformanceWarning = true
                                } else {
                                    AppSettings.setHighPerformanceMode(false)
                                }
                            },
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = {
                        if (highPerformanceMode) {
                            AppSettings.setHighPerformanceMode(false)
                        } else {
                            showPerformanceWarning = true
                        }
                    },
                )
            }
            if (highPerformanceMode) {
                val refreshRateTitle = stringResource(R.string.refresh_rate)
                row(refreshRateTitle, "hz", "frame rate") {
                    SettingsRow(
                        icon = RaagaIcons.FrameRate,
                        title = refreshRateTitle,
                    )
                    SegmentedControl(
                        options = supportedRefreshRates.map { "$it Hz" },
                        selectedIndex = supportedRefreshRates.indexOf(selectedPerformanceRefreshRate),
                        onSelect = { index ->
                            AppSettings.setPerformanceRefreshRate(supportedRefreshRates[index])
                        },
                        modifier = Modifier.padding(
                            start = TEXT_INSET,
                            end = ROW_INSET,
                            bottom = 14.dp,
                        ),
                    )
                }
            }
        }
    }

    if (shows(SettingsCategory.LYRICS)) {
        // Card 1: Display
        SearchableSettingsGroup(
            search,
            header = stringResource(R.string.settings_lyrics),
        ) {
            val syncedLyricsTitle = stringResource(R.string.synced_lyrics)
            row(syncedLyricsTitle, "lyrics", "translation", "lrclib", "musixmatch") {
                SettingsRow(
                    icon = Icons.AutoMirrored.Rounded.Notes,
                    title = syncedLyricsTitle,
                    subtitle = stringResource(R.string.synced_lyrics_subtitle),
                    trailing = {
                        Switch(
                            checked = syncedLyrics,
                            onCheckedChange = AppSettings::setSyncedLyrics,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setSyncedLyrics(!syncedLyrics) },
                )
            }
            if (syncedLyrics) {
                val lyricsPreviewTitle = stringResource(R.string.lyrics_preview)
                row(lyricsPreviewTitle, "lyrics", "preview", "strip") {
                    SettingsRow(
                        icon = Icons.AutoMirrored.Rounded.ShortText,
                        title = lyricsPreviewTitle,
                        subtitle = stringResource(R.string.lyrics_preview_subtitle),
                        trailing = {
                            Switch(
                                checked = lyricsPreview,
                                onCheckedChange = AppSettings::setLyricsPreview,
                                colors = settingsSwitchColors(),
                            )
                        },
                        onClick = { AppSettings.setLyricsPreview(!lyricsPreview) },
                    )
                }
                val lyricsBlurTitle = stringResource(R.string.blur_unfocused_lyrics)
                row(lyricsBlurTitle, "lyrics", "blur") {
                    SettingsRow(
                        icon = Icons.Rounded.BlurOn,
                        title = lyricsBlurTitle,
                        subtitle = stringResource(R.string.blur_unfocused_lyrics_subtitle),
                        trailing = {
                            Switch(
                                checked = lyricsBlur,
                                onCheckedChange = AppSettings::setLyricsBlur,
                                colors = settingsSwitchColors(),
                            )
                        },
                        onClick = { AppSettings.setLyricsBlur(!lyricsBlur) },
                    )
                }
            }
        }

        // Card 2: Sources & Language
        if (syncedLyrics) {
            SearchableSettingsGroup(
                search,
                header = "Sources & Language",
                topSpacing = 22.dp,
            ) {
                val lyricsSourcesTitle = stringResource(R.string.lyrics_sources)
                row(lyricsSourcesTitle, "lyrics", "lrclib", "musixmatch") {
                    SettingsRow(
                        icon = Icons.AutoMirrored.Rounded.LibraryBooks,
                        title = lyricsSourcesTitle,
                        subtitle = lyricsSources
                            .sortedBy { it.ordinal }
                            .joinToString(", ") { it.label }
                            .ifEmpty { stringResource(R.string.no_lyrics_sources_enabled) },
                        trailing = { Chevron() },
                        onClick = onLyricsSources,
                    )
                }
                val translationLanguageTitle = stringResource(R.string.translation_language)
                row(translationLanguageTitle, "lyrics", "translate") {
                    SettingsRow(
                        icon = Icons.Rounded.Translate,
                        title = translationLanguageTitle,
                        subtitle = if (translationLanguage.isBlank()) {
                            stringResource(R.string.translation_language_subtitle)
                        } else {
                            translationLanguageName(
                                translationLanguage,
                                AppCompatDelegate.getApplicationLocales().get(0) ?: Locale.getDefault(),
                            )
                        },
                        trailing = { Chevron() },
                        onClick = onTranslationLanguage,
                    )
                }
            }
        }
    }

    if (shows(SettingsCategory.CONTENT_PREFERENCES)) {
        // Card 1: Home Shelves
        SearchableSettingsGroup(
            search,
            header = stringResource(R.string.content_preferences),
        ) {
            val showRecentsTitle = stringResource(R.string.show_home_recents)
            row(showRecentsTitle, "recents", "home", "history", "shelf") {
                SettingsRow(
                    icon = Icons.Rounded.History,
                    title = showRecentsTitle,
                    subtitle = stringResource(R.string.show_home_recents_subtitle),
                    trailing = {
                        Switch(
                            checked = showHomeRecents,
                            onCheckedChange = AppSettings::setShowHomeRecents,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setShowHomeRecents(!showHomeRecents) },
                )
            }
            val showVideosTitle = stringResource(R.string.show_home_videos)
            row(showVideosTitle, "videos", "music videos", "home", "shelf") {
                SettingsRow(
                    icon = Icons.Rounded.SmartDisplay,
                    title = showVideosTitle,
                    subtitle = stringResource(R.string.show_home_videos_subtitle),
                    trailing = {
                        Switch(
                            checked = showHomeVideos,
                            onCheckedChange = AppSettings::setShowHomeVideos,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setShowHomeVideos(!showHomeVideos) },
                )
            }
            val showTopPicksTitle = stringResource(R.string.show_home_top_picks)
            row(showTopPicksTitle, "top picks", "quick picks", "recommendations", "home") {
                SettingsRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = showTopPicksTitle,
                    subtitle = stringResource(R.string.show_home_top_picks_subtitle),
                    trailing = {
                        Switch(
                            checked = showHomeTopPicks,
                            onCheckedChange = AppSettings::setShowHomeTopPicks,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setShowHomeTopPicks(!showHomeTopPicks) },
                )
            }
            val showMoodsTitle = stringResource(R.string.show_home_moods)
            row(showMoodsTitle, "moods", "genres", "energy", "home", "shelf") {
                SettingsRow(
                    icon = Icons.Rounded.Category,
                    title = showMoodsTitle,
                    subtitle = stringResource(R.string.show_home_moods_subtitle),
                    trailing = {
                        Switch(
                            checked = showHomeMoods,
                            onCheckedChange = AppSettings::setShowHomeMoods,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setShowHomeMoods(!showHomeMoods) },
                )
            }
        }

        // Card 2: Filters
        SearchableSettingsGroup(
            search,
            header = "Filters",
            topSpacing = 22.dp,
        ) {
            val blockedArtists by AppSettings.blockedArtists.collectAsStateWithLifecycle()
            val blockedArtistsTitle = "Blocked Artists"
            row(blockedArtistsTitle, "block", "artist", "hidden", "don't play", "dislike") {
                SettingsRow(
                    icon = Icons.Rounded.Block,
                    title = blockedArtistsTitle,
                    subtitle = if (blockedArtists.isEmpty()) "No artists blocked" else "${blockedArtists.size} artist${if (blockedArtists.size > 1) "s" else ""} blocked from playback",
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (blockedArtists.isNotEmpty()) {
                                Text(
                                    text = blockedArtists.size.toString(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    },
                    onClick = { showBlockedArtistsDialog = true },
                )
            }
            val hideAiSongsTitle = stringResource(R.string.hide_ai_songs)
            row(hideAiSongsTitle, "ai", "generated", "slop", "filter") {
                SettingsRow(
                    icon = Icons.Rounded.SmartToy,
                    title = hideAiSongsTitle,
                    subtitle = stringResource(R.string.hide_ai_songs_subtitle),
                    trailing = {
                        Switch(
                            checked = hideAiSongs,
                            onCheckedChange = AppSettings::setHideAiSongs,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setHideAiSongs(!hideAiSongs) },
                )
            }
        }
    }

    if (shows(SettingsCategory.DEVICES_AND_CONNECT)) {
        ConnectToPcSettingsSections(
            search = search,
            connectEnabled = connectEnabled,
            visibleName = visibleDeviceName,
            addressHint = connectAddressHint,
            peers = connectPeers,
            paired = connectPaired,
            activeRemote = connectActiveRemote,
            raagaConnectAutoDiscovery = raagaConnectAutoDiscovery,
            onConnectDevices = onConnectDevices,
            onRenameDevice = {
                editedConnectName = visibleDeviceName
                editingConnectName = true
            },
            onForgetPaired = { forgettingPairedDevice = it },
        )
    }

    if (shows(SettingsCategory.LOCAL_MUSIC)) {
        // Card 1: Folders & Permission
        SearchableSettingsGroup(
            search,
            header = stringResource(R.string.local_music),
        ) {
            if (!hasAudioPermission) {
                val allowAccessTitle = stringResource(R.string.allow_audio_access_title)
                row(allowAccessTitle, "permission", "audio", "access") {
                    SettingsRow(
                        icon = Icons.Rounded.LockOpen,
                        title = allowAccessTitle,
                        subtitle = stringResource(R.string.allow_audio_access_subtitle),
                        value = stringResource(R.string.allow_audio_access),
                        onClick = requestAudioPermission,
                    )
                }
            }
            val localMusicFolderTitle = stringResource(R.string.local_music_folder)
            row(localMusicFolderTitle, "folder", "offline", "files", divided = hasAudioPermission) {
                SettingsRow(
                    icon = Icons.Rounded.FolderOpen,
                    title = localMusicFolderTitle,
                    subtitle = LocalMediaRepository.selectedFolderLabel(localMusicFolderUri)
                        ?: stringResource(R.string.all_audio_folders),
                    onClick = { localMusicFolderPicker.launch(null) },
                )
            }
            if (localMusicFolderUri.isNotBlank()) {
                val useAllAudioFoldersTitle = stringResource(R.string.use_all_audio_folders)
                row(useAllAudioFoldersTitle, "folder") {
                    SettingsRow(
                        icon = Icons.Rounded.LibraryMusic,
                        title = useAllAudioFoldersTitle,
                        subtitle = stringResource(R.string.use_all_audio_folders_subtitle),
                        onClick = {
                            AppSettings.setLocalMusicFolderUri("")
                            LibrarySongAggregator.syncOfflineSongs(context, forceRefresh = true)
                        },
                    )
                }
            }
        }

        // Card 2: Filtering
        SearchableSettingsGroup(
            search,
            header = "Filtering",
            topSpacing = 22.dp,
        ) {
            val filterNonMusicAudioTitle = stringResource(R.string.filter_non_music_audio)
            row(filterNonMusicAudioTitle, "podcast", "recording") {
                SettingsRow(
                    icon = Icons.Rounded.FilterAlt,
                    title = filterNonMusicAudioTitle,
                    subtitle = stringResource(R.string.filter_non_music_audio_subtitle),
                    trailing = {
                        Switch(
                            checked = filterNonMusicAudio,
                            onCheckedChange = { enabled ->
                                AppSettings.setFilterNonMusicAudio(enabled)
                                LibrarySongAggregator.syncOfflineSongs(context, forceRefresh = true)
                            },
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = {
                        AppSettings.setFilterNonMusicAudio(!filterNonMusicAudio)
                        LibrarySongAggregator.syncOfflineSongs(context, forceRefresh = true)
                    },
                )
            }
        }
    }

    if (shows(SettingsCategory.STORAGE)) {
        // Card 1: Cache Limit
        SearchableSettingsGroup(
            search,
            header = stringResource(R.string.storage),
        ) {
            val songCacheLimitTitle = stringResource(R.string.song_cache_limit)
            row(songCacheLimitTitle, "cache", "space") {
                SliderRow(
                    icon = Icons.Rounded.Storage,
                    title = songCacheLimitTitle,
                    subtitle = if (cacheLimitMb > CACHE_WARNING_MB) {
                        stringResource(R.string.song_cache_large_subtitle, formatCacheSize(cacheLimitMb))
                    } else {
                        stringResource(R.string.song_cache_limit_subtitle)
                    },
                    value = formatCacheSize(cacheLimitMb),
                    sliderValue = cacheLimitMb.toFloat(),
                    onSliderValue = {
                        val snappedMb = (it / 512f).roundToInt() * 512
                        AppSettings.setAudioCacheLimitBytes(snappedMb.toLong() * 1024 * 1024)
                    },
                    valueRange = (AppSettings.DEFAULT_CACHE_LIMIT_BYTES / (1024 * 1024)).toFloat()..
                        (AppSettings.MAX_CACHE_LIMIT_BYTES / (1024 * 1024)).toFloat(),
                    steps = 98,
                )
            }
        }

        // Card 2: Clear Cache
        SearchableSettingsGroup(
            search,
            header = "Clear Cache",
            topSpacing = 22.dp,
        ) {
            val clearSongCacheTitle = stringResource(R.string.clear_song_cache)
            row(clearSongCacheTitle, "cache", "free space") {
                SettingsRow(
                    icon = Icons.Rounded.CleaningServices,
                    title = clearSongCacheTitle,
                    subtitle = stringResource(R.string.clear_song_cache_subtitle),
                    onClick = {
                        AudioCache.clear {
                            Toast.makeText(context, context.getString(R.string.song_cache_cleared), Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }
            val clearImageCacheTitle = stringResource(R.string.clear_image_cache)
            row(clearImageCacheTitle, "cache", "artwork", "free space") {
                SettingsRow(
                    icon = Icons.Rounded.PhotoLibrary,
                    title = clearImageCacheTitle,
                    subtitle = stringResource(R.string.clear_image_cache_subtitle),
                    onClick = {
                        val loader = SingletonImageLoader.get(context)
                        loader.memoryCache?.clear()
                        loader.diskCache?.clear()
                        Toast.makeText(context, context.getString(R.string.image_cache_cleared), Toast.LENGTH_SHORT).show()
                    },
                )
            }
            val clearAllCacheTitle = stringResource(R.string.clear_all_cache)
            row(clearAllCacheTitle, "cache", "free space", "clean") {
                SettingsRow(
                    icon = Icons.Rounded.DeleteSweep,
                    badgeColor = Color(0xFFEF4444),
                    title = clearAllCacheTitle,
                    subtitle = stringResource(R.string.clear_all_cache_subtitle),
                    onClick = {
                        val loader = SingletonImageLoader.get(context)
                        loader.memoryCache?.clear()
                        AudioCache.clear {
                            Thread {
                                com.music.raaga.data.canvas.CanvasCache.clear()
                                loader.diskCache?.clear()
                                com.music.raaga.data.canvas.AppleArtistArtRepository.clear()
                                com.music.raaga.data.canvas.ArtistSignatureRepository.clear()
                                listOf("remote_art", "shared").forEach {
                                    java.io.File(context.cacheDir, it).deleteRecursively()
                                }
                            }.start()
                            Toast.makeText(context, context.getString(R.string.all_cache_cleared), Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }
        }
    }

    if (activeCategory == SettingsCategory.BACKUP_AND_RESTORE) {
        BackupSettingsSubScreen(
            onSignIn = onSignIn,
        )
    }

    if (shows(SettingsCategory.YOUR_DATA)) {
        // Card 1: Backup & Sync
        SearchableSettingsGroup(
            search,
            header = stringResource(R.string.your_data),
        ) {
            val smartBackupTitle = stringResource(R.string.backup_and_restore)
            row(smartBackupTitle, "backup", "restore", "smart backup", "drive") {
                SettingsRow(
                    icon = Icons.Rounded.Backup,
                    title = smartBackupTitle,
                    subtitle = "Automatic backup, Google Drive, history & restore",
                    onClick = { onActiveCategoryChange(SettingsCategory.BACKUP_AND_RESTORE) },
                )
            }
            val driveBackupTitle = stringResource(R.string.drive_backup_title)
            row(driveBackupTitle, "backup", "restore", "google", "drive", "cloud") {
                DriveBackupSettingsRow(title = driveBackupTitle, onClick = onDriveBackup)
            }
            val exportDataTitle = stringResource(R.string.export_data)
            row(exportDataTitle, "backup") {
                SettingsRow(
                    icon = Icons.Rounded.FileUpload,
                    title = exportDataTitle,
                    subtitle = exportStatus ?: stringResource(R.string.export_data_subtitle),
                    onClick = { exportPicker.launch(Backup.suggestedName()) },
                )
            }
            val importDataTitle = stringResource(R.string.import_data)
            row(importDataTitle, "backup", "restore") {
                SettingsRow(
                    icon = Icons.Rounded.FileDownload,
                    title = importDataTitle,
                    subtitle = importStatus ?: stringResource(R.string.import_data_subtitle),
                    onClick = { confirmImport = true },
                )
            }
        }

        // Card 2: Replay & Listening Stats
        SearchableSettingsGroup(
            search,
            header = "Replay & Stats",
            topSpacing = 22.dp,
        ) {
            val replayTitle = stringResource(R.string.replay)
            row(replayTitle, "stats", "history", "wrapped") {
                SettingsRow(
                    icon = Icons.Rounded.BarChart,
                    title = replayTitle,
                    subtitle = stringResource(R.string.replay_subtitle),
                    onClick = onOpenReplay,
                )
            }
            val workOutGenresTitle = stringResource(R.string.work_out_genres)
            row(workOutGenresTitle, "genre", "replay") {
                SettingsRow(
                    icon = Icons.Rounded.LocalOffer,
                    title = workOutGenresTitle,
                    subtitle = if (replayGenres) {
                        stringResource(R.string.replay_genres_enabled_subtitle)
                    } else {
                        stringResource(R.string.replay_genres_disabled_subtitle)
                    },
                    trailing = {
                        Switch(
                            checked = replayGenres,
                            onCheckedChange = AppSettings::setReplayGenres,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setReplayGenres(!replayGenres) },
                )
            }
        }
    }

    if (searching && watchAvailable) {
        SearchableSettingsGroup(search) {
            row(stringResource(R.string.wear_os_section), "watch", "wear os", "galaxy watch", "pixel watch", "install") {
                WearOsSettingsRow(onClick = onWearOs, badgeColor = Color(0xFF14B8A6))
            }
        }
    }

    if (searching) {
if (shows(SettingsCategory.SOFTWARE_UPDATE)) {
        SearchableSettingsGroup(
            search,
            header = stringResource(R.string.software_update),
        ) {
            val checkForUpdatesTitle = stringResource(R.string.check_for_updates)
            row(checkForUpdatesTitle, "update", "ota", "version", "software", "download") {
                SettingsRow(
                    icon = Icons.Rounded.SystemUpdate,
                    title = checkForUpdatesTitle,
                    subtitle = when {
                        checkingForUpdate -> stringResource(R.string.checking_for_updates)
                        updateAvailable != null -> stringResource(R.string.update_available, updateAvailable.version)
                        else -> stringResource(R.string.current_version_tap_check, version)
                    },
                    trailing = {
                        if (checkingForUpdate) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = SettingsGreen,
                            )
                        } else if (updateAvailable != null) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(SettingsGreen),
                            )
                        } else {
                            Icon(
                                Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            )
                        }
                    },
                    onClick = onCheckForUpdate,
                )
            }
            val reinstallTitle = stringResource(R.string.reinstall_latest_release)
            row(reinstallTitle, "reinstall", "download", "apk", "latest", "force") {
                SettingsRow(
                    icon = Icons.Rounded.Download,
                    title = reinstallTitle,
                    subtitle = stringResource(R.string.reinstall_latest_release_subtitle),
                    enabled = !checkingForUpdate,
                    onClick = onForceCheckForUpdate,
                )
            }
        }
    }
    }

    if (shows(SettingsCategory.ADVANCED_OPTIONS)) {
        // Card 1: Network & Diagnostics
        SearchableSettingsGroup(
            search,
            header = stringResource(R.string.settings_network_advanced),
        ) {
            row("Network proxy", "proxy", "http", "socks5", "network", "addon") {
                SettingsRow(
                    icon = Icons.Rounded.Dns,
                    title = "Network proxy",
                    subtitle = if (proxyEnabled && proxyHost.isNotBlank() && proxyPort > 0) "$proxyHost:$proxyPort" else "Off",
                    onClick = { showProxyEditor = true },
                )
            }
            if (showProxyEditor) {
                com.music.raaga.ui.components.GlobalProxyEditorAlert(
                    onDismiss = { showProxyEditor = false },
                )
            }
            val showNerdStatsTitle = stringResource(R.string.show_nerd_stats)
            row(showNerdStatsTitle, "debug", "bitrate", "codec") {
                SettingsRow(
                    icon = Icons.Rounded.QueryStats,
                    title = showNerdStatsTitle,
                    subtitle = stringResource(R.string.show_nerd_stats_subtitle),
                    trailing = {
                        Switch(
                            checked = nerdStats,
                            onCheckedChange = AppSettings::setShowNerdStats,
                            colors = settingsSwitchColors(),
                        )
                    },
                    onClick = { AppSettings.setShowNerdStats(!nerdStats) },
                )
            }
        }

        // Card 2: Reset
        SearchableSettingsGroup(
            search,
            header = "Reset",
            topSpacing = 22.dp,
        ) {
            val resetTitle = stringResource(R.string.reset_to_defaults)
            row(resetTitle, "reset", "defaults", "restore", "factory") {
                SettingsRow(
                    icon = Icons.Rounded.RestartAlt,
                    badgeColor = Color(0xFFEF4444),
                    title = resetTitle,
                    subtitle = stringResource(R.string.reset_to_defaults_subtitle),
                    onClick = { showResetConfirmDialog = true },
                )
            }
        }
    }

    // Read after every group above has had its turn at the query, which is
    // what makes this an accurate "nothing here" rather than a guess.
    if (searching && !search.anyMatch) {
        MessageState(stringResource(R.string.settings_search_empty, searchQuery))
    }

    // The version line is the page's colophon, not a setting: it belongs to
    // the whole list, so it goes when the list is narrowed to a few rows.
    if (activeCategory == null && !searching) {
        Text(
            text = buildAnnotatedString {
                append("Raaga $version  ·  ")
                val linkStyles = TextLinkStyles(
                    style = SpanStyle(
                        color = SettingsGreen,
                        fontWeight = FontWeight.Medium,
                    ),
                )
                withLink(LinkAnnotation.Url("https://discord.gg/yGV2HqhSk", linkStyles)) {
                    append("Discord")
                }
                append("  ·  ")
                withLink(LinkAnnotation.Url("https://raaga.me", linkStyles)) {
                    append("Website")
                }
                append("\nYouTube Music & Listen Together Backend")
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp, bottom = 12.dp),
        )
        }
    }
    }

    picking?.let { target ->
        ModalBottomSheet(
            onDismissRequest = { picking = null },
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            QualitySheet(
                target = target,
                selected = when (target) {
                    QualityTarget.WIFI -> wifiQuality
                    QualityTarget.CELLULAR -> cellularQuality
                },
                // Writes the one ceiling that was being edited and nothing
                // else. There used to be a `SourceRegistry.applyQualityPreset`
                // call here that flipped the module and JioSaavn switches to
                // match — which meant budgeting *mobile data* switched those
                // sources off while sitting on Wi-Fi, and coming back to Wi-Fi
                // never switched them on again. Which sources a rung consults
                // is now read per stream off the connection in force; see
                // [AudioQuality.permits].
                onSelect = { quality ->
                    when (target) {
                        QualityTarget.WIFI -> AppSettings.setAudioQualityWifi(quality)
                        QualityTarget.CELLULAR -> AppSettings.setAudioQualityCellular(quality)
                    }
                    picking = null
                },
            )
        }
    }

    if (pickingDownloadQuality) {
        ModalBottomSheet(
            onDismissRequest = { pickingDownloadQuality = false },
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            DownloadQualitySheet(
                selected = downloadQuality,
                onSelect = { quality ->
                    AppSettings.setDownloadQuality(quality)
                    pickingDownloadQuality = false
                },
            )
        }
    }

    if (pickingAutoDownloadPlaylists) {
        ModalBottomSheet(
            onDismissRequest = { pickingAutoDownloadPlaylists = false },
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            AutoDownloadPlaylistSheet(
                selected = autoDownloadPlaylists,
                onSelect = { mode ->
                    AppSettings.setAutoDownloadPlaylists(mode)
                    pickingAutoDownloadPlaylists = false
                },
            )
        }
    }

    if (showBitPerfectChoice) {
        ModalBottomSheet(
            onDismissRequest = { showBitPerfectChoice = false },
            containerColor = Color(0xFF1A1A1C),
        ) {
            BitPerfectSheet(
                selected = bitPerfectMode,
                uiState = bitPerfectUiState,
                dacInfo = dacInfo,
                status = bitPerfectStatus,
                nerdStats = playbackNerdStats,
                onSelect = { mode ->
                    showBitPerfectChoice = false
                    if (mode == BitPerfectMode.OFF) {
                        AppSettings.setBitPerfectMode(mode)
                    } else {
                        confirmingBitPerfectMode = mode
                    }
                },
            )
        }
    }

    confirmingBitPerfectMode?.let { mode ->
        AlertDialog(
            onDismissRequest = { confirmingBitPerfectMode = null },
            title = { Text(stringResource(R.string.bit_perfect_confirm_title)) },
            text = { Text(stringResource(R.string.bit_perfect_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        AppSettings.setBitPerfectMode(mode)
                        confirmingBitPerfectMode = null
                    },
                ) {
                    Text(stringResource(R.string.enable))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingBitPerfectMode = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            title = { Text(stringResource(R.string.reset_to_defaults)) },
            text = { Text(stringResource(R.string.reset_to_defaults_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirmDialog = false
                        com.music.raaga.data.settings.SettingsRepository.resetToDefaults()
                        Toast.makeText(context, context.getString(R.string.reset_to_defaults_done), Toast.LENGTH_SHORT).show()
                    },
                ) {
                    Text(stringResource(R.string.reset_to_defaults_action), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showFixedVolumeConfirm) {
        AlertDialog(
            onDismissRequest = { showFixedVolumeConfirm = false },
            title = { Text(stringResource(R.string.usb_allow_fixed_volume_confirm_title)) },
            text = { Text(stringResource(R.string.usb_allow_fixed_volume_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        AppSettings.setUsbAllowFixedVolume(true)
                        showFixedVolumeConfirm = false
                    },
                ) {
                    Text(stringResource(R.string.enable))
                }
            },
            dismissButton = {
                TextButton(onClick = { showFixedVolumeConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (pickingAutomixPerformance) {
        ModalBottomSheet(
            onDismissRequest = { pickingAutomixPerformance = false },
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            AutomixPerformanceSheet(
                selected = automixPerformance,
                onSelect = { mode ->
                    AppSettings.setAutomixPerformanceMode(mode)
                    pickingAutomixPerformance = false
                },
            )
        }
    }

    // Asked before the picker opens rather than after a file is chosen: the
    // thing being confirmed is that this device's own history is about to be
    // thrown away, and that is true whichever file gets picked.
    if (confirmImport) {
        AlertDialog(
            onDismissRequest = { confirmImport = false },
            title = { Text(stringResource(R.string.import_backup_title)) },
            text = {
                Text(stringResource(R.string.import_backup_warning))
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmImport = false
                    importPicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                }) {
                    Text(stringResource(R.string.choose_file))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmImport = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showPerformanceWarning) {
        AlertDialog(
            onDismissRequest = { showPerformanceWarning = false },
            title = { Text(stringResource(R.string.high_performance_before_enabling)) },
            text = { Text(stringResource(R.string.high_performance_battery_warning)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPerformanceWarning = false
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        }
                        val settingsIntent = intent.takeIf {
                            it.resolveActivity(context.packageManager) != null
                        } ?: Intent(Settings.ACTION_SETTINGS)
                        batterySettingsLauncher.launch(settingsIntent)
                    },
                ) {
                    Text(stringResource(R.string.open_battery_settings))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPerformanceWarning = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (editingConnectName) {
        AlertDialog(
            onDismissRequest = { editingConnectName = false },
            title = { Text(stringResource(R.string.connect_visible_as_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.connect_visible_as_dialog_message),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = editedConnectName,
                        onValueChange = { if (it.length <= 60) editedConnectName = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.connect_visible_as_hint)) },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (connectName.isNotBlank()) {
                        TextButton(
                            onClick = {
                                LanConnect.rename(null)
                                editingConnectName = false
                            },
                        ) {
                            Text(stringResource(R.string.connect_visible_as_reset))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        LanConnect.rename(editedConnectName.trim().takeIf { it.isNotEmpty() })
                        editingConnectName = false
                    },
                ) {
                    Text(stringResource(R.string.connect_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { editingConnectName = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    forgettingPairedDevice?.let { device ->
        AlertDialog(
            onDismissRequest = { forgettingPairedDevice = null },
            title = { Text(stringResource(R.string.connect_forget_device_title)) },
            text = { Text(stringResource(R.string.connect_forget_device_message, device.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        LanConnect.forget(device.id)
                        forgettingPairedDevice = null
                    },
                ) {
                    Text(
                        text = stringResource(R.string.connect_forget_action),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { forgettingPairedDevice = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showPerformanceConfirmation) {
        AlertDialog(
            onDismissRequest = { showPerformanceConfirmation = false },
            title = { Text(stringResource(R.string.enable_high_performance_title)) },
            text = { Text(stringResource(R.string.enable_high_performance_confirmation)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPerformanceConfirmation = false
                        AppSettings.setHighPerformanceMode(true)
                    },
                ) {
                    Text(stringResource(R.string.enable))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPerformanceConfirmation = false }) {
                    Text(stringResource(R.string.not_yet))
                }
            },
        )
    }

    if (showBlockedArtistsDialog) {
        val blockedList by AppSettings.blockedArtists.collectAsStateWithLifecycle()
        AlertDialog(
            onDismissRequest = { showBlockedArtistsDialog = false },
            title = {
                Text(
                    text = "Blocked Artists",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                )
            },
            text = {
                if (blockedList.isEmpty()) {
                    Text(
                        text = "No artists are currently blocked. You can block any artist using 'Don't play this artist' from the artist page or song menu.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 350.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        blockedList.forEach { artist ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = artist.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "Blocked from all playback",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                TextButton(
                                    onClick = { AppSettings.unblockArtist(artist.name, artist.id) },
                                ) {
                                    Text("Unblock", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBlockedArtistsDialog = false }) {
                    Text(stringResource(R.string.done))
                }
            },
        )
    }

}

/** "3 months of listening" — the unit a backup is actually measured in. */
internal fun Context.countOfMonths(months: Int): String = if (months == 0) {
    getString(R.string.no_listening_history)
} else {
    resources.getQuantityString(R.plurals.listening_month_count, months, months)
}

/** Which ceiling the open picker is editing. */
private enum class QualityTarget(val icon: ImageVector) {
    WIFI(Icons.Rounded.Wifi),
    CELLULAR(Icons.Rounded.SignalCellularAlt),
}

@Composable
private fun QualityTarget.localizedTitle(): String = stringResource(
    if (this == QualityTarget.WIFI) R.string.wifi else R.string.mobile_data,
)

@Composable
private fun AudioQuality.localizedLabel(): String = stringResource(
    when (this) {
        AudioQuality.LOW -> R.string.low
        AudioQuality.MEDIUM -> R.string.medium
        AudioQuality.HIGH -> R.string.high
        AudioQuality.LOSSLESS -> R.string.lossless
    },
)

@Composable
private fun DownloadQuality.localizedLabel(): String = stringResource(
    when (this) {
        DownloadQuality.STANDARD -> R.string.standard
        DownloadQuality.HIGH -> R.string.high
        DownloadQuality.LOSSLESS -> R.string.lossless
    },
)

@Composable
private fun AutoDownloadPlaylist.localizedLabel(): String = stringResource(
    when (this) {
        AutoDownloadPlaylist.OFF -> R.string.auto_download_off
        AutoDownloadPlaylist.WIFI_ONLY -> R.string.auto_download_wifi_only
        AutoDownloadPlaylist.ALWAYS -> R.string.auto_download_always
    },
)

@Composable
private fun AutoDownloadPlaylist.localizedDetail(): String = stringResource(
    when (this) {
        AutoDownloadPlaylist.OFF -> R.string.auto_download_off_desc
        AutoDownloadPlaylist.WIFI_ONLY -> R.string.auto_download_wifi_desc
        AutoDownloadPlaylist.ALWAYS -> R.string.auto_download_always_desc
    },
)

@Composable
private fun ThemeMode.localizedLabel(): String = stringResource(
    when (this) {
        ThemeMode.SYSTEM -> R.string.system
        ThemeMode.LIGHT -> R.string.light
        ThemeMode.DARK -> R.string.dark
    },
)

@Composable
private fun PlayerTheme.localizedLabel(): String = stringResource(
    when (this) {
        PlayerTheme.DEFAULT -> R.string.player_theme_default
        PlayerTheme.LEGACY -> R.string.player_theme_legacy
        PlayerTheme.SIMPLE -> R.string.player_theme_simple
    },
)

@Composable
private fun PlayerTheme.description(): String = stringResource(
    when (this) {
        PlayerTheme.DEFAULT -> R.string.player_theme_default_subtitle
        PlayerTheme.LEGACY -> R.string.player_theme_legacy_subtitle
        PlayerTheme.SIMPLE -> R.string.player_theme_simple_subtitle
    },
)

@Composable
private fun LiquidGlassMode.localizedLabel(): String = stringResource(
    when (this) {
        LiquidGlassMode.FULL -> R.string.liquid_glass_full
        LiquidGlassMode.PERFORMANCE -> R.string.liquid_glass_performance
        LiquidGlassMode.OFF -> R.string.liquid_glass_off
    },
)

@Composable
private fun LiquidGlassMode.description(): String = stringResource(
    when (this) {
        LiquidGlassMode.FULL -> R.string.liquid_glass_mode_full_desc
        LiquidGlassMode.PERFORMANCE -> R.string.liquid_glass_mode_performance_desc
        LiquidGlassMode.OFF -> R.string.liquid_glass_mode_off_desc
    },
)

@Composable
private fun AutomixPerformanceMode.localizedLabel(): String = stringResource(
    when (this) {
        AutomixPerformanceMode.EFFICIENT -> R.string.automix_mode_efficient
        AutomixPerformanceMode.BALANCED -> R.string.automix_mode_balanced
        AutomixPerformanceMode.PERFORMANCE -> R.string.automix_mode_performance
    },
)

/**
 * Hands the device's own effect panel this app's audio session.
 *
 * Shared with [EqualizerScreen], which offers the same escape hatch a second
 * time next to the equaliser it might be an alternative to.
 */
internal fun openEqualizer(context: Context, sessionId: Int) {
    val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
        putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
        putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
        putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        Toast.makeText(context, context.getString(R.string.no_equalizer), Toast.LENGTH_SHORT).show()
    }
}

/** Above this, the cache limit slider's subtitle warns rather than reassures. */
private const val CACHE_WARNING_MB = 2048

/** "512 MB", "2 GB", "2.5 GB" — whichever reads more naturally at that size. */
private fun formatCacheSize(mb: Int): String {
    if (mb < 1024) return "$mb MB"
    val gb = mb / 1024f
    return if (gb == gb.toInt().toFloat()) "${gb.toInt()} GB" else "%.1f GB".format(Locale.ROOT, gb)
}

/** Who you're signed in as, straight from YouTube Music's account menu. */
@Composable
internal fun AccountCard(
    signedIn: Boolean,
    account: Account?,
    onSignIn: () -> Unit,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = GROUP_INSET)
            .clip(GroupShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(
                when {
                    signedIn && onClick != null -> Modifier.clickable(onClick = onClick)
                    !signedIn -> Modifier.clickable(onClick = onSignIn)
                    else -> Modifier
                },
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (account?.thumbnailUrl != null) {
            AsyncImage(
                model = account.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(52.dp).clip(CircleShape).thumbnailBorder(CircleShape),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.outline),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = account?.name
                    ?: stringResource(if (signedIn) R.string.signed_in else R.string.not_signed_in),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = account?.email?.takeIf { it.isNotBlank() }
                    ?: stringResource(
                        if (signedIn) R.string.youtube_music_account else R.string.tap_to_sign_in_google,
                    ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!signedIn) {
            Spacer(Modifier.width(8.dp))
            Chevron()
        }
    }
}

/** The quality options for one connection, with what each costs in data. */
@Composable
private fun QualitySheet(
    target: QualityTarget,
    selected: AudioQuality,
    onSelect: (AudioQuality) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Row(
            modifier = Modifier.padding(start = 22.dp, end = 22.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = target.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = stringResource(R.string.audio_quality),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(
                        R.string.audio_quality_connection,
                        target.localizedTitle().lowercase(Locale.getDefault()),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

        // Best first — the option most people want shouldn't be last.
        AudioQuality.entries.reversed().forEach { quality ->
            val chosen = quality == selected
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(quality)
                    }
                    .padding(horizontal = 22.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = quality.localizedLabel(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.quality_hourly, quality.detail, quality.hourly),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (chosen) {
                    Spacer(Modifier.width(12.dp))
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.selected),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

/**
 * Bottom sheet for configuring crossfade mode:
 * - Automatic (Smart Crossfade: intelligent transitions based on audio characteristics)
 * - Manual (User-selected duration: 1s .. 12s with preset chips 1s, 5s, 12s)
 * - Off (Consecutive gapless playback)
 */
@Composable
private fun CrossfadeSettingsSheet(
    selectedMode: CrossfadeMode,
    currentSeconds: Int,
    onSelectMode: (CrossfadeMode) -> Unit,
    onSelectSeconds: (Int) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 32.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 22.dp, end = 22.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = stringResource(R.string.crossfade),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.crossfade_settings_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

        // 1. Automatic Option
        val isAuto = selectedMode == CrossfadeMode.AUTOMATIC
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectMode(CrossfadeMode.AUTOMATIC)
                }
                .padding(horizontal = 22.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.crossfade_mode_automatic),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Badge(stringResource(R.string.crossfade_badge_recommended))
                    Badge(stringResource(R.string.crossfade_badge_new))
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.crossfade_mode_automatic_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (isAuto) {
                Spacer(Modifier.width(12.dp))
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), modifier = Modifier.padding(horizontal = 22.dp))

        // 2. Manual Option
        val isManual = selectedMode == CrossfadeMode.MANUAL
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectMode(CrossfadeMode.MANUAL)
                }
                .padding(horizontal = 22.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.crossfade_mode_manual),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.crossfade_mode_manual_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isManual) {
                    Spacer(Modifier.width(12.dp))
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            if (isManual) {
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    for (preset in listOf(1, 5, 12)) {
                        val isPresetActive = currentSeconds == preset
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(
                                    if (isPresetActive) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                )
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectSeconds(preset)
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = "${preset}s",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isPresetActive) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "${currentSeconds}s",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Slider(
                    value = currentSeconds.toFloat(),
                    onValueChange = { onSelectSeconds(it.roundToInt()) },
                    valueRange = 1f..12f,
                    steps = 10,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), modifier = Modifier.padding(horizontal = 22.dp))

        // 3. Off Option
        val isOff = selectedMode == CrossfadeMode.OFF
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectMode(CrossfadeMode.OFF)
                }
                .padding(horizontal = 22.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.crossfade_mode_off),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.crossfade_mode_off_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (isOff) {
                Spacer(Modifier.width(12.dp))
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/** CPU budget picker for the background models that prepare Automix. */
@Composable
private fun AutomixPerformanceSheet(
    selected: AutomixPerformanceMode,
    onSelect: (AutomixPerformanceMode) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Row(
            modifier = Modifier.padding(start = 22.dp, end = 22.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = stringResource(R.string.automix_performance),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.automix_performance_warning),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        AutomixPerformanceMode.entries.forEach { mode ->
            val chosen = mode == selected
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(mode)
                    }
                    .padding(horizontal = 22.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = mode.localizedLabel(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(
                            when (mode) {
                                AutomixPerformanceMode.EFFICIENT -> R.string.automix_mode_efficient_subtitle
                                AutomixPerformanceMode.BALANCED -> R.string.automix_mode_balanced_subtitle
                                AutomixPerformanceMode.PERFORMANCE -> R.string.automix_mode_performance_subtitle
                            },
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (chosen) {
                    Spacer(Modifier.width(12.dp))
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.selected),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

/**
 * What to keep when a track is saved, with what each rung costs on disk.
 *
 * Priced per track rather than per hour, the way [QualitySheet] is. That sheet
 * is answering "what will listening cost me this hour", because a stream is
 * spent again on every replay; this one is answering "what will keeping this
 * cost me", and the answer is charged once. Same widget, different question, so
 * the numbers beside the options are in different units on purpose.
 */
@Composable
private fun DownloadQualitySheet(
    selected: DownloadQuality,
    onSelect: (DownloadQuality) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Row(
            modifier = Modifier.padding(start = 22.dp, end = 22.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = stringResource(R.string.download_quality),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.download_quality_dialog_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

        // Best first, matching [QualitySheet] — and here the best rung is also
        // the default, so the checkmark starts where the eye does.
        DownloadQuality.entries.reversed().forEach { quality ->
            val chosen = quality == selected
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(quality)
                    }
                    .padding(horizontal = 22.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = quality.localizedLabel(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.quality_per_track, quality.detail, quality.perTrack),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (chosen) {
                    Spacer(Modifier.width(12.dp))
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.selected),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AutoDownloadPlaylistSheet(
    selected: AutoDownloadPlaylist,
    onSelect: (AutoDownloadPlaylist) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Row(
            modifier = Modifier.padding(start = 22.dp, end = 22.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = stringResource(R.string.auto_download_playlists),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.auto_download_playlists_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

        AutoDownloadPlaylist.entries.forEach { mode ->
            val chosen = mode == selected
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(mode)
                    }
                    .padding(horizontal = 22.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = mode.localizedLabel(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = mode.localizedDetail(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (chosen) {
                    Spacer(Modifier.width(12.dp))
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.selected),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

/**
 * A setting the bit-perfect output bypasses, faded and closed to touch while
 * that output is ready. With the mode on but its DAC unplugged the setting
 * works, and looks it.
 */
@Composable
private fun BypassedByBitPerfect(bypassed: Boolean, content: @Composable () -> Unit) {
    val alpha by animateFloatAsState(if (bypassed) 0.38f else 1f, label = "bypassed")
    Column(
        Modifier
            .alpha(alpha)
            .then(
                if (bypassed) {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).consume()
                            var sideways: Boolean? = null
                            var travel = Offset.Zero
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.forEach { change ->
                                    when {
                                        change.changedToUpIgnoreConsumed() -> change.consume()
                                        change.positionChanged() -> {
                                            travel += change.positionChange()
                                            if (sideways == null && travel.getDistance() > viewConfiguration.touchSlop / 2) {
                                                sideways = abs(travel.x) > abs(travel.y)
                                            }
                                            if (sideways == true) change.consume()
                                        }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        content()
    }
}

/**
 * Root Settings categories split into 8 labeled inset cards (plus the top
 * Account & Listen Together hero card = 9 groups total), each with rounded
 * tinted icon badges.
 */
@Composable
private fun SettingsCategoryList(
    onSources: () -> Unit,
    onOpen: (SettingsCategory) -> Unit,
    watchAvailable: Boolean,
    onWearOs: () -> Unit,
    updateAvailable: Boolean,
    checkingForUpdate: Boolean,
) {
    @Composable
    fun CategoryRow(category: SettingsCategory) {
        val showUpdateStatus = category == SettingsCategory.SOFTWARE_UPDATE && (checkingForUpdate || updateAvailable)
        SettingsRow(
            icon = category.icon,
            badgeColor = category.badgeColor,
            title = stringResource(category.titleRes),
            trailing = if (showUpdateStatus) {
                {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (checkingForUpdate) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = SettingsGreen,
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(SettingsGreen),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Chevron()
                    }
                }
            } else null,
            onClick = { onOpen(category) },
        )
    }

    // Group 2: Audio & Playback
    SettingsGroup(header = stringResource(R.string.settings_group_audio_playback)) {
        SettingsRow(
            icon = Icons.Rounded.Extension,
            badgeColor = Color(0xFF0EA5E9),
            title = stringResource(R.string.settings_sources_addons),
            subtitle = stringResource(R.string.sources_subtitle),
            onClick = onSources,
        )
        RowDivider(startInset = BADGE_TEXT_INSET)
        CategoryRow(SettingsCategory.AUDIO_QUALITY)
        RowDivider(startInset = BADGE_TEXT_INSET)
        CategoryRow(SettingsCategory.PLAYBACK)
    }

    // Group 3: Offline
    SettingsGroup(header = stringResource(R.string.settings_group_offline)) {
        CategoryRow(SettingsCategory.DOWNLOADS)
        RowDivider(startInset = BADGE_TEXT_INSET)
        CategoryRow(SettingsCategory.LOCAL_MUSIC)
    }

    // Group 4: Look & Feel
    SettingsGroup(header = stringResource(R.string.settings_group_look)) {
        CategoryRow(SettingsCategory.APPEARANCE)
        RowDivider(startInset = BADGE_TEXT_INSET)
        CategoryRow(SettingsCategory.DISPLAY_EFFECTS)
        RowDivider(startInset = BADGE_TEXT_INSET)
        CategoryRow(SettingsCategory.LOCK_SCREEN)
        RowDivider(startInset = BADGE_TEXT_INSET)
        CategoryRow(SettingsCategory.FONTS_AND_ICONS)
        RowDivider(startInset = BADGE_TEXT_INSET)
        CategoryRow(SettingsCategory.LYRICS)
        RowDivider(startInset = BADGE_TEXT_INSET)
        CategoryRow(SettingsCategory.CONTENT_PREFERENCES)
    }

    // Group 5: Devices & Data
    SettingsGroup(header = stringResource(R.string.settings_group_devices_data)) {
        if (watchAvailable) {
            WearOsSettingsRow(
                onClick = onWearOs,
                badgeColor = Color(0xFF6366F1),
            )
            RowDivider(startInset = BADGE_TEXT_INSET)
        }
        CategoryRow(SettingsCategory.STORAGE)
        RowDivider(startInset = BADGE_TEXT_INSET)
        CategoryRow(SettingsCategory.YOUR_DATA)
    }

    // Group 6: System
    SettingsGroup(header = stringResource(R.string.settings_group_system)) {
        CategoryRow(SettingsCategory.ADVANCED_OPTIONS)
        RowDivider(startInset = BADGE_TEXT_INSET)
        CategoryRow(SettingsCategory.SOFTWARE_UPDATE)
    }
}

// ---- Building blocks --------------------------------------------------------

internal val GroupShape = RoundedCornerShape(14.dp)
internal val GROUP_INSET = 16.dp
internal val ROW_INSET = 16.dp
internal val ICON_SIZE = 22.dp
internal val ICON_GAP = 14.dp

/** Where a row's text starts — dividers are inset to match, as on iOS. */
internal val TEXT_INSET = ROW_INSET + ICON_SIZE + ICON_GAP
internal val BADGE_TEXT_INSET = ROW_INSET + 30.dp + ICON_GAP

/**
 * What is typed into the field under the Settings title, and whether anything
 * on the screen has answered to it.
 *
 * A blank query matches everything, so the screen with the field untouched is
 * the screen as it was before there was a field. Rows ask [matches] as they
 * are composed; the empty state at the foot of the list reads [anyMatch] after
 * every group has had its turn, which is why this is made fresh on each pass
 * rather than remembered.
 */
private class SettingsSearch(
    query: String,
    /** Drawing one category's page rather than the main one: its top bar and title name it. */
    val inPage: Boolean = false,
) {
    // Trimmed, because a trailing space is a typo rather than a search for
    // something ending in one — and on a phone keyboard it is one keystroke
    // away from every word typed.
    private val needle = query.trim()

    var anyMatch = false
        private set

    var firstCardDrawn = false

    fun matches(vararg keywords: String?): Boolean {
        val hit = needle.isEmpty() ||
            keywords.any { it?.contains(needle, ignoreCase = true) == true }
        if (hit) anyMatch = true
        return hit
    }
}

/** Collects the rows of one group that survived the search. */
private class SettingsGroupScope(
    private val search: SettingsSearch,
    private val header: String?,
) {
    class Entry(val divided: Boolean, val content: @Composable () -> Unit)

    val entries = mutableListOf<Entry>()

    /**
     * One searchable setting. [keywords] is everything somebody might type
     * looking for it: its title at least, plus whatever its subtitle or the
     * controls under it say that the title doesn't — "Spotify", say, for the
     * canvas link that lives under Animated cover art.
     *
     * [divided] is false for the rows drawn as part of the row above them
     * rather than as settings in their own right, so they keep hugging their
     * parent when both survive the filter.
     */
    fun row(
        vararg keywords: String?,
        divided: Boolean = true,
        content: @Composable () -> Unit,
    ) {
        // The header counts for every row beneath it: searching "playback"
        // should turn up the playback group entire, not nothing at all.
        if (search.matches(header, *keywords)) entries += Entry(divided, content)
    }
}

/**
 * A [SettingsGroup] whose rows are filtered by the search field, and which
 * takes itself off the screen when none of them are left. Dividers fall
 * between the rows that survived rather than around the gaps left by the ones
 * that didn't, so a filtered card is indistinguishable from a hand-written one.
 */
@Composable
private inline fun SearchableSettingsGroup(
    search: SettingsSearch,
    header: String? = null,
    footer: String? = null,
    topSpacing: Dp = 26.dp,
    dividerInset: Dp = TEXT_INSET,
    content: @Composable SettingsGroupScope.() -> Unit,
) {
    val scope = SettingsGroupScope(search, header)
    scope.content()
    if (scope.entries.isEmpty()) return
    // Only the first card on a category page suppresses its header so it
    // doesn't duplicate the page title; subsequent cards keep their headers
    // and spacing instead of touching edge-to-edge.
    val suppressHeader = header != null && search.inPage && !search.firstCardDrawn
    if (search.inPage) search.firstCardDrawn = true
    SettingsGroup(
        header = header.takeUnless { suppressHeader },
        footer = footer,
        topSpacing = if (suppressHeader) 0.dp else topSpacing,
    ) {
        scope.entries.forEachIndexed { index, entry ->
            when {
                index > 0 && entry.divided -> RowDivider(startInset = dividerInset)
                // An undivided row is drawn tight to the top because something
                // it belongs to is usually above it. Filtered down to itself it
                // has nothing to sit under, so it is given that room back.
                index == 0 && !entry.divided -> Spacer(Modifier.height(10.dp))
            }
            CompositionLocalProvider(LocalSubRowStandalone provides entry.divided) {
                entry.content()
            }
        }
    }
}

@Composable
internal fun SettingsPageTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.displayLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 14.dp),
    )
}

@Composable
internal fun <T> ChoiceGroup(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    footer: String?,
    detail: (@Composable (T) -> String)? = null,
    enabled: (T) -> Boolean = { true },
    header: String? = null,
    onSelect: (T) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    SettingsGroup(header = header, footer = footer, topSpacing = 0.dp) {
        options.forEachIndexed { index, option ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = ROW_INSET),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            val available = enabled(option)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = available) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(option)
                    }
                    .alpha(if (available) 1f else 0.45f)
                    .heightIn(min = 52.dp)
                    .padding(horizontal = ROW_INSET, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = label(option),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    detail?.let {
                        Text(
                            text = it(option),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (option == selected) {
                    Spacer(Modifier.width(12.dp))
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.selected),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/**
 * One inset card of rows, with an uppercase header above and an optional
 * plain-language [footer] below. Rows are separated by [RowDivider].
 */
@Composable
internal fun SettingsGroup(
    header: String? = null,
    footer: String? = null,
    /** Room above the card, where there is no [header] to provide it. */
    topSpacing: Dp = 26.dp,
    content: @Composable () -> Unit,
) {
    if (header != null) {
        Text(
            text = header.uppercase(Locale.ROOT),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(
                start = GROUP_INSET + 4.dp,
                end = GROUP_INSET,
                top = 26.dp,
                bottom = 8.dp,
            ),
        )
    } else {
        Spacer(Modifier.height(topSpacing))
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = GROUP_INSET)
            .clip(GroupShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), GroupShape),
    ) {
        content()
    }
    if (footer != null) {
        Text(
            text = footer,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(
                start = GROUP_INSET + 4.dp,
                end = GROUP_INSET + 4.dp,
                top = 8.dp,
            ),
        )
    }
}

@Composable
internal fun RowDivider(startInset: Dp = TEXT_INSET) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startInset),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outline,
    )
}

/**
 * The standard row: glyph, title, optional subtitle, and on the right either
 * [trailing] (a switch, say) or the current [value] followed by a chevron.
 *
 * [iconPainter] is for the handful of rows whose glyph is a drawable rather
 * than a Material icon — the Dolby double-D, which is a mark and not something
 * to approximate with the nearest speaker outline. Exactly one of it and [icon]
 * is expected; the painter wins where both are given.
 */
@Composable
internal fun SettingsRow(
    icon: ImageVector? = null,
    badgeColor: Color? = null,
    title: String,
    subtitle: String? = null,
    subtitleContent: (@Composable () -> Unit)? = null,
    value: String? = null,
    badge: String? = null,
    enabled: Boolean = true,
    iconPainter: Painter? = null,
    iconContent: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null && enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .alpha(if (enabled) 1f else 0.45f)
            .heightIn(min = 52.dp)
            .padding(horizontal = ROW_INSET, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconContent != null) {
            iconContent()
        } else if (iconPainter != null) {
            Icon(
                painter = iconPainter,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(ICON_SIZE),
            )
        } else if (icon != null && badgeColor != null) {
            SettingsIconBadge(icon = icon, color = badgeColor)
        } else if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(ICON_SIZE),
            )
        }
        Spacer(Modifier.width(ICON_GAP))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (badge != null) {
                    Spacer(Modifier.width(8.dp))
                    Badge(badge)
                }
            }
            if (subtitleContent != null) {
                subtitleContent()
            } else if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 5,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        if (trailing != null) {
            trailing()
        } else if (value != null || onClick != null) {
            if (value != null) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 136.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Chevron()
        }
    }
}

private val LocalSubRowStandalone = staticCompositionLocalOf { false }

/**
 * A toggle that reads as part of the option above it rather than a setting
 * of its own: no icon, no divider, and pulled up close against its parent
 * instead of getting the same breathing room a full [SettingsRow] gets.
 */
@Composable
internal fun SettingsSubRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    badge: String? = null,
    subtitle: String? = null,
    enabled: Boolean = true,
    indent: androidx.compose.ui.unit.Dp = 0.dp,
    titleMaxLines: Int = 1,
    subtitleEndPadding: androidx.compose.ui.unit.Dp = 0.dp,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .alpha(if (enabled) 1f else 0.45f)
            .padding(
                start = ROW_INSET + indent,
                end = ROW_INSET,
                top = if (LocalSubRowStandalone.current) 10.dp else 0.dp,
                bottom = 10.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = titleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
                if (badge != null) {
                    Spacer(Modifier.width(8.dp))
                    Badge(badge)
                }
            }
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    modifier = Modifier.padding(end = subtitleEndPadding),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 5,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = settingsSwitchColors(),
        )
    }
}

/**
 * Settings sheet on/off toggle using Apple-style Liquid Glass optics
 * with Raaga Desktop's green active accent.
 */
@Composable
private fun Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    thumbContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    colors: androidx.compose.material3.SwitchColors = androidSettingsSwitchColors(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    LiquidGlassSwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        thumbContent = thumbContent,
        enabled = enabled,
        colors = androidSettingsSwitchColors(),
        interactionSource = interactionSource,
    )
}

/** Marks the connection whose ceiling is actually in force right now. */
@Composable
internal fun Badge(text: String) {
    Text(
        text = text.uppercase(Locale.ROOT),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
internal fun Chevron() {
    Icon(
        Icons.Rounded.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        modifier = Modifier.size(20.dp),
    )
}

/** A continuous setting: label and current value on one line, track beneath. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SliderRow(
    icon: ImageVector,
    title: String,
    value: String,
    sliderValue: Float,
    onSliderValue: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    subtitle: String? = null,
) {
    val colors = SliderDefaults.colors(
        thumbColor = MaterialTheme.colorScheme.primary,
        activeTrackColor = MaterialTheme.colorScheme.primary,
        inactiveTrackColor = MaterialTheme.colorScheme.outline,
    )
    Column(Modifier.padding(start = ROW_INSET, end = ROW_INSET, top = 12.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(ICON_SIZE),
            )
            Spacer(Modifier.width(ICON_GAP))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SettingsPillSlider(
            value = sliderValue,
            onValueChange = onSliderValue,
            valueRange = valueRange,
            steps = steps,
            accent = SettingsGreen,
            modifier = Modifier.padding(start = ICON_SIZE + ICON_GAP, end = 4.dp, top = 4.dp, bottom = 6.dp),
        )
    }
}

/** Sign out: centered, accent-coloured, no glyph — the shape of a real one. */
@Composable
internal fun DestructiveRow(
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** Sliding pill selector, for the handful of settings with two or three states. */
@Composable
internal fun SegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    disabled: Set<Int> = emptySet(),
) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.outline)
            // Enough of a margin for the track to read as a track. At 2dp the
            // selected pill sat all but flush against the container's own edge,
            // so the two rounded rectangles merged into one shape and the
            // control stopped looking like something with a position in it.
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { index, label ->
            val chosen = index == selectedIndex
            val pill by animateColorAsState(
                targetValue = if (chosen) {
                    MaterialTheme.colorScheme.primary
                } else {
                    Color.Transparent
                },
                animationSpec = tween(160),
                label = "segmentPill",
            )
            val labelColor by animateColorAsState(
                targetValue = if (chosen) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = tween(160),
                label = "segmentLabel",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(pill)
                    .clickable(enabled = enabled && index !in disabled) {
                        if (!chosen) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(index)
                        }
                    }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (index in disabled) labelColor.copy(alpha = 0.3f) else labelColor,
                    maxLines = 1,
                )
            }
        }
    }
}


@Composable
private fun BitPerfectCard(
    uiState: BitPerfectOutput.UiState,
    subtitle: String,
    supportText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val isActive = uiState == BitPerfectOutput.UiState.ACTIVE
    val isUnsupported = uiState == BitPerfectOutput.UiState.UNSUPPORTED
    val cobaltBlue = Color(0xFF287BFF)

    val cardBorder = if (isActive) {
        BorderStroke(1.5.dp, cobaltBlue.copy(alpha = 0.65f))
    } else {
        BorderStroke(1.dp, Color(0xFF2E2E32))
    }

    val iconTint = when {
        isActive -> cobaltBlue
        isUnsupported -> Color(0xFF6B6B6B)
        else -> Color.White
    }

    val supportColor = when {
        isActive -> cobaltBlue
        isUnsupported -> Color(0xFF8E8E93)
        else -> Color(0xFFA0A0A0)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF222225))
            .border(cardBorder, RoundedCornerShape(20.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .heightIn(min = 72.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val isWiredOutput = supportText.contains("3.5mm", ignoreCase = true) ||
                supportText.contains("Headphone", ignoreCase = true) ||
                supportText.contains("Built-in", ignoreCase = true)
            Icon(
                imageVector = if (isWiredOutput) Icons.Rounded.Headphones else Icons.Rounded.Usb,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = stringResource(R.string.bit_perfect_output),
                    style = TextStyle(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                    ),
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = TextStyle(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Normal,
                        color = Color(0xFFB3B3B3),
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = supportText,
                    style = TextStyle(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = supportColor,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = Color(0xFF6B6B6B),
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun BitPerfectSheet(
    selected: BitPerfectMode,
    uiState: BitPerfectOutput.UiState,
    dacInfo: BitPerfectOutput.DacInfo,
    status: BitPerfectOutput.Status,
    nerdStats: NerdStats.Snapshot?,
    onSelect: (BitPerfectMode) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val cobaltBlue = Color(0xFF287BFF)
    val isWired = dacInfo.name?.contains("3.5mm", ignoreCase = true) == true ||
        dacInfo.name?.contains("Headphone", ignoreCase = true) == true ||
        dacInfo.name?.contains("Built-in", ignoreCase = true) == true

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 32.dp),
    ) {
        // Sheet Header
        Row(
            modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isWired) Icons.Rounded.Headphones else Icons.Rounded.Usb,
                contentDescription = null,
                tint = if (uiState == BitPerfectOutput.UiState.ACTIVE) cobaltBlue else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = stringResource(R.string.bit_perfect_output),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.bit_perfect_header_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // DAC Info & Hardware Details Card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF222225)),
            border = BorderStroke(
                1.dp,
                if (uiState == BitPerfectOutput.UiState.ACTIVE) cobaltBlue.copy(alpha = 0.5f) else Color(0xFF2E2E32),
            ),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                // Status Header row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.bit_perfect_status_badge),
                        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color(0xFFB3B3B3)),
                    )
                    // Status Pill
                    val (badgeBg, badgeText, badgeColor) = when (uiState) {
                        BitPerfectOutput.UiState.ACTIVE -> Triple(
                            cobaltBlue.copy(alpha = 0.15f),
                            stringResource(R.string.bit_perfect_state_active),
                            cobaltBlue,
                        )
                        BitPerfectOutput.UiState.WAITING -> Triple(
                            Color(0x22FFA000),
                            stringResource(R.string.bit_perfect_state_waiting),
                            Color(0xFFFFB74D),
                        )
                        BitPerfectOutput.UiState.UNSUPPORTED -> Triple(
                            Color(0x22E53935),
                            stringResource(R.string.bit_perfect_state_unsupported),
                            Color(0xFFEF5350),
                        )
                        BitPerfectOutput.UiState.DISCONNECTED -> Triple(
                            Color(0x228E8E93),
                            stringResource(R.string.bit_perfect_state_disconnected),
                            Color(0xFFB3B3B3),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(badgeBg)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = badgeText,
                            style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = badgeColor),
                        )
                    }
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = Color(0xFF2E2E32),
                    modifier = Modifier.padding(vertical = 12.dp),
                )

                // Connected DAC Name / Output
                val isWired = dacInfo.name?.contains("3.5mm", ignoreCase = true) == true ||
                    dacInfo.name?.contains("Headphone", ignoreCase = true) == true ||
                    dacInfo.name?.contains("Built-in", ignoreCase = true) == true
                DetailRow(
                    label = if (isWired) stringResource(R.string.bit_perfect_detected_output) else stringResource(R.string.bit_perfect_connected_dac),
                    value = dacInfo.name ?: stringResource(R.string.bit_perfect_none_detected),
                    highlight = dacInfo.name != null,
                )

                Spacer(Modifier.height(10.dp))

                // Current sample rate
                val currentRate = when {
                    status.sampleRateHz > 0 -> "${status.sampleRateHz / 1000.0} kHz"
                    nerdStats?.sampleRateHz != null && nerdStats.sampleRateHz > 0 -> "${nerdStats.sampleRateHz / 1000.0} kHz"
                    else -> "—"
                }
                DetailRow(
                    label = stringResource(R.string.bit_perfect_current_sample_rate),
                    value = currentRate,
                    highlight = uiState == BitPerfectOutput.UiState.ACTIVE,
                )

                Spacer(Modifier.height(10.dp))

                // Bit depth
                val currentBits = when {
                    status.outputBits > 0 -> "${status.outputBits}-bit PCM"
                    nerdStats?.bitDepth != null && nerdStats.bitDepth > 0 -> "${nerdStats.bitDepth}-bit"
                    else -> "—"
                }
                DetailRow(
                    label = stringResource(R.string.bit_perfect_bit_depth),
                    value = currentBits,
                    highlight = uiState == BitPerfectOutput.UiState.ACTIVE,
                )

                Spacer(Modifier.height(10.dp))

                // Supported audio formats
                val formatsText = if (dacInfo.supportedFormats.isNotEmpty()) {
                    dacInfo.supportedFormats.joinToString(", ")
                } else {
                    "PCM 16-bit, 24-bit, 32-bit (up to 384 kHz)"
                }
                DetailRow(
                    label = stringResource(R.string.bit_perfect_supported_formats),
                    value = formatsText,
                    highlight = false,
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // Explanation of Compatibility Card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E22)),
            border = BorderStroke(1.dp, Color(0xFF28282C)),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = cobaltBlue,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.bit_perfect_explanation_compatibility),
                        style = TextStyle(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        ),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.bit_perfect_compat_intro),
                    style = TextStyle(fontSize = 12.sp, color = Color(0xFFB3B3B3), lineHeight = 16.sp),
                )
                Spacer(Modifier.height(8.dp))
                val req1Text = when {
                    dacInfo.connected && isWired -> stringResource(R.string.bit_perfect_compat_1_wired)
                    dacInfo.connected -> stringResource(R.string.bit_perfect_compat_1_usb)
                    else -> stringResource(R.string.bit_perfect_compat_1)
                }
                CompatRequirement(number = "1", text = req1Text, satisfied = dacInfo.connected)
                CompatRequirement(number = "2", text = stringResource(R.string.bit_perfect_compat_2), satisfied = nerdStats?.isLossless == true)
                CompatRequirement(number = "3", text = stringResource(R.string.bit_perfect_compat_3), satisfied = status.exact && !status.dacLimited)
                CompatRequirement(number = "4", text = stringResource(R.string.bit_perfect_compat_4), satisfied = status.active)
            }
        }

        Spacer(Modifier.height(16.dp))

        // Mode Selection Section
        Text(
            text = stringResource(R.string.bit_perfect_select_mode).uppercase(Locale.ROOT),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 22.dp, bottom = 8.dp),
        )

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF222225)),
            border = BorderStroke(1.dp, Color(0xFF2E2E32)),
        ) {
            BitPerfectMode.entries.forEachIndexed { index, mode ->
                val chosen = mode == selected
                val supported = mode.isSupported
                if (index > 0) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = Color(0xFF2E2E32),
                        modifier = Modifier.padding(start = 16.dp),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = supported) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(mode)
                        }
                        .alpha(if (supported) 1f else 0.4f)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = mode.localizedLabel(),
                            style = TextStyle(
                                fontSize = 15.sp,
                                fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (chosen) cobaltBlue else Color.White,
                            ),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = mode.description(),
                            style = TextStyle(fontSize = 12.sp, color = Color(0xFFB3B3B3)),
                        )
                    }
                    if (chosen) {
                        Spacer(Modifier.width(12.dp))
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = stringResource(R.string.selected),
                            tint = cobaltBlue,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Safety Disclaimer Card
        Row(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF1E1E22))
                .border(1.dp, Color(0xFF28282C), RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                Icons.Rounded.Info,
                contentDescription = null,
                tint = Color(0xFF8E8E93),
                modifier = Modifier.size(16.dp).padding(top = 1.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.bit_perfect_sheet_warning),
                style = TextStyle(fontSize = 11.sp, color = Color(0xFF8E8E93), lineHeight = 15.sp),
            )
        }
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    highlight: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = TextStyle(fontSize = 13.sp, color = Color(0xFF8E8E93)),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = value,
            style = TextStyle(
                fontSize = 13.sp,
                fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Medium,
                color = if (highlight) Color(0xFF287BFF) else Color.White,
                textAlign = TextAlign.End,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
private fun CompatRequirement(
    number: String,
    text: String,
    satisfied: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(if (satisfied) Color(0xFF287BFF) else Color(0xFF2E2E32)),
            contentAlignment = Alignment.Center,
        ) {
            if (satisfied) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(12.dp),
                )
            } else {
                Text(
                    text = number,
                    style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF8E8E93)),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            style = TextStyle(
                fontSize = 12.sp,
                fontWeight = if (satisfied) FontWeight.Medium else FontWeight.Normal,
                color = if (satisfied) Color.White else Color(0xFF8E8E93),
            ),
        )
    }
}

private val BitPerfectMode.isSupported: Boolean
    get() = when (this) {
        BitPerfectMode.OFF -> true
        BitPerfectMode.AUTOMATIC -> true
        BitPerfectMode.USB_DIRECT -> true
        BitPerfectMode.DAP_EXCLUSIVE -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1
        BitPerfectMode.USB_ANDROID -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    }

@Composable
private fun BitPerfectMode.localizedLabel(): String = stringResource(
    when (this) {
        BitPerfectMode.OFF -> R.string.off
        BitPerfectMode.AUTOMATIC -> R.string.bit_perfect_mode_automatic
        BitPerfectMode.USB_DIRECT -> R.string.bit_perfect_mode_usb_direct
        BitPerfectMode.DAP_EXCLUSIVE -> R.string.bit_perfect_mode_dap_exclusive
        BitPerfectMode.USB_ANDROID -> R.string.bit_perfect_mode_usb_android
    },
)

@Composable
private fun BitPerfectMode.description(): String = when {
    this == BitPerfectMode.DAP_EXCLUSIVE && !isSupported -> stringResource(R.string.bit_perfect_requires_android_8_1)
    this == BitPerfectMode.USB_ANDROID && !isSupported -> stringResource(R.string.bit_perfect_requires_android_14)
    else -> stringResource(
        when (this) {
            BitPerfectMode.OFF -> R.string.bit_perfect_mode_off_subtitle
            BitPerfectMode.AUTOMATIC -> R.string.bit_perfect_mode_automatic_subtitle
            BitPerfectMode.USB_DIRECT -> R.string.bit_perfect_mode_usb_direct_subtitle
            BitPerfectMode.DAP_EXCLUSIVE -> R.string.bit_perfect_mode_dap_exclusive_subtitle
            BitPerfectMode.USB_ANDROID -> R.string.bit_perfect_mode_usb_android_subtitle
        },
    )
}

@Composable
private fun bitPerfectSubtitle(mode: BitPerfectMode, status: BitPerfectOutput.Status): String = when {
    mode == BitPerfectMode.OFF || !mode.isSupported -> mode.description()
    status.active && status.dacLimited -> stringResource(
        R.string.bit_perfect_status_dac_limited,
        status.deviceName.orEmpty(),
        "%.1f".format(Locale.ROOT, status.sampleRateHz / 1000.0),
        status.outputBits,
    )
    status.active && !status.exact -> stringResource(
        R.string.bit_perfect_status_inexact,
        status.deviceName.orEmpty(),
    )
    status.active -> stringResource(
        R.string.bit_perfect_status_active,
        status.deviceName.orEmpty(),
        "%.1f".format(Locale.ROOT, status.sampleRateHz / 1000.0),
        status.outputBits,
    )
    status.fallbackReason != null -> {
        if (status.fallbackReason.contains("standard audio path", ignoreCase = true)) {
            status.fallbackReason
        } else {
            stringResource(R.string.bit_perfect_status_unavailable, status.fallbackReason.orEmpty())
        }
    }
    else -> stringResource(R.string.bit_perfect_status_waiting)
}

internal fun resolveConnectVisibleName(
    configuredName: String,
    fallbackModel: String = Build.MODEL.orEmpty(),
): String = configuredName.trim().ifEmpty { fallbackModel.trim().ifEmpty { "This phone" } }

internal fun formatConnectHeroSubtitle(
    enabled: Boolean,
    visibleName: String,
    addressHint: String?,
    activeRemoteName: String?,
    connectedPeerCount: Int,
): String = when {
    activeRemoteName != null -> "Connected to $activeRemoteName"
    !enabled -> "Turned off"
    connectedPeerCount > 0 -> {
        val noun = if (connectedPeerCount == 1) "device" else "devices"
        "$connectedPeerCount $noun connected · Visible as $visibleName"
    }
    addressHint != null -> "Visible as $visibleName · $addressHint"
    else -> "Visible as $visibleName"
}

internal fun formatConnectToPcSubtitle(
    enabled: Boolean,
    addressHint: String?,
    activeRemoteName: String?,
    connectedPeerCount: Int,
): String = when {
    activeRemoteName != null -> "Connected to $activeRemoteName"
    !enabled -> "Turned off"
    connectedPeerCount > 0 && addressHint != null -> {
        val noun = if (connectedPeerCount == 1) "device" else "devices"
        "$connectedPeerCount $noun connected · $addressHint"
    }
    connectedPeerCount > 0 -> {
        val noun = if (connectedPeerCount == 1) "device" else "devices"
        "$connectedPeerCount $noun connected"
    }
    addressHint != null -> "Listening at $addressHint"
    else -> "Listening on LAN"
}

internal fun formatPairedDeviceStatus(
    isActive: Boolean,
    peerPlayingTitle: String?,
    isOnline: Boolean,
): String = when {
    isActive -> "Playing here · Remote active"
    isOnline && !peerPlayingTitle.isNullOrBlank() -> "Playing $peerPlayingTitle · Tap to control"
    isOnline -> "Online on LAN · Tap to open"
    else -> "Not on this network"
}

@Composable
private fun ConnectToPcSettingsSections(
    search: SettingsSearch,
    connectEnabled: Boolean,
    visibleName: String,
    addressHint: String?,
    peers: List<ConnectPeer>,
    paired: List<PairedDevice>,
    activeRemote: ConnectPeer?,
    raagaConnectAutoDiscovery: Boolean,
    onConnectDevices: () -> Unit,
    onRenameDevice: () -> Unit,
    onForgetPaired: (PairedDevice) -> Unit,
) {
    val connectToPcTitle = stringResource(R.string.connect_to_pc)
    val visibleAsTitle = stringResource(R.string.connect_visible_as)
    val visibleAsSubtitle = stringResource(R.string.connect_visible_as_subtitle)
    val pairedHeader = stringResource(R.string.connect_paired_devices)

    SearchableSettingsGroup(
        search = search,
        header = connectToPcTitle,
        dividerInset = BADGE_TEXT_INSET,
    ) {
        row(connectToPcTitle, "connect", "pc", "web", "ip", "port", "lan", "devices", addressHint) {
            SettingsRow(
                icon = Icons.Rounded.Laptop,
                badgeColor = Color(0xFF14B8A6),
                title = connectToPcTitle,
                subtitle = formatConnectToPcSubtitle(
                    enabled = connectEnabled,
                    addressHint = addressHint,
                    activeRemoteName = activeRemote?.name,
                    connectedPeerCount = peers.size,
                ),
                trailing = {
                    Switch(
                        checked = connectEnabled,
                        onCheckedChange = LanConnect::setEnabled,
                        colors = settingsSwitchColors(),
                    )
                },
                onClick = { LanConnect.setEnabled(!connectEnabled) },
            )
        }
        row(visibleAsTitle, visibleAsSubtitle, visibleName, "name", "visible", "device name", "rename", "connect", "pc") {
            SettingsRow(
                icon = Icons.Rounded.PhoneAndroid,
                badgeColor = Color(0xFF0EA5E9),
                title = visibleAsTitle,
                subtitle = visibleAsSubtitle,
                value = visibleName,
                onClick = onRenameDevice,
            )
        }
        val connectDiscoveryTitle = stringResource(R.string.raaga_connect_auto_discovery)
        row(connectDiscoveryTitle, "connect", "auto discovery", "remote", "broadcast", "lan") {
            SettingsRow(
                icon = Icons.Rounded.Radar,
                badgeColor = Color(0xFF6366F1),
                title = connectDiscoveryTitle,
                subtitle = stringResource(R.string.raaga_connect_auto_discovery_subtitle),
                trailing = {
                    Switch(
                        checked = raagaConnectAutoDiscovery,
                        onCheckedChange = LanConnect::setAutoDiscovery,
                        colors = settingsSwitchColors(),
                    )
                },
                onClick = { LanConnect.setAutoDiscovery(!raagaConnectAutoDiscovery) },
            )
        }
    }

    if (paired.isNotEmpty()) {
        SearchableSettingsGroup(
            search = search,
            header = pairedHeader,
            dividerInset = BADGE_TEXT_INSET,
        ) {
            paired.forEach { device ->
                val peer = peers.firstOrNull { it.id == device.id }
                val isOnline = peer != null
                val isActive = activeRemote?.id == device.id
                val displayName = peer?.name ?: device.name
                val playingTitle = peer?.state?.track?.takeIf { peer.state.active }?.title
                val icon = when (device.form.lowercase(Locale.ROOT)) {
                    "phone", "tablet" -> Icons.Rounded.PhoneAndroid
                    "tv" -> Icons.Rounded.Tv
                    else -> Icons.Rounded.Laptop
                }
                row(displayName, "paired", "device", "pc", "connect", device.platform) {
                    SettingsRow(
                        icon = icon,
                        badgeColor = if (isOnline) SettingsGreen else Color(0xFF64748B),
                        title = displayName,
                        badge = stringResource(R.string.connected).takeIf { isActive },
                        subtitle = formatPairedDeviceStatus(
                            isActive = isActive,
                            peerPlayingTitle = playingTitle,
                            isOnline = isOnline,
                        ),
                        trailing = {
                            IconButton(onClick = { onForgetPaired(device) }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.connect_forget_action),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        onClick = {
                            if (isOnline && !isActive) {
                                LanConnect.selectPeer(device.id)
                            }
                            onConnectDevices()
                        },
                    )
                }
            }
        }
    }

    SearchableSettingsGroup(
        search = search,
        footer = if (paired.isEmpty()) stringResource(R.string.connect_pairing_footer) else null,
        dividerInset = BADGE_TEXT_INSET,
    ) {
        val openConnectTitle = stringResource(R.string.connect_open_controls)
        row(openConnectTitle, "connect", "output", "speaker", "cast", "audio", "devices") {
            SettingsRow(
                icon = Icons.Rounded.Devices,
                badgeColor = Color(0xFF10B981),
                title = openConnectTitle,
                subtitle = stringResource(R.string.connect_open_controls_subtitle),
                onClick = onConnectDevices,
            )
        }
        val downloadPcTitle = stringResource(R.string.connect_download_pc)
        row(downloadPcTitle, "download", "pc", "desktop", "windows", "macos", "linux", "mac") {
            val context = LocalContext.current
            SettingsRow(
                icon = Icons.Rounded.Download,
                badgeColor = Color(0xFF3B82F6),
                title = downloadPcTitle,
                subtitle = stringResource(R.string.connect_download_pc_subtitle),
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://raaga.me"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                },
            )
        }
    }
}
