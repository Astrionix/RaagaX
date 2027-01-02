package com.music.raaga.data.settings

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.media3.common.Player
import androidx.annotation.StringRes
import com.music.raaga.R
import com.music.raaga.BuildConfig
import com.music.raaga.auth.AuthStore
import com.music.raaga.data.Http
import com.music.raaga.data.proxy.ProxyConfig
import com.music.raaga.data.proxy.ProxyProtocol
import com.music.raaga.data.proxy.ProxyRouter
import com.music.raaga.data.model.Song
import com.music.raaga.data.lyrics.LyricsSource
import com.music.raaga.data.sources.SourceKind
import com.music.raaga.playback.AutoMixVisualFeed
import com.music.raaga.playback.EqLayout
import com.music.raaga.playback.EqualizerPreset
import com.music.raaga.playback.ReverbSettings
import com.music.raaga.data.backup.BackupFrequency
import com.music.raaga.data.backup.BackupRetentionPeriod
import com.music.raaga.ui.player.AutoMixArtworkPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Stream bitrate ceiling on the YouTube fallback path — MEDIUM, HIGH and
 * LOSSLESS all mean "whatever the best available Opus format is" there; what
 * actually tells them apart is which other sources are allowed to answer
 * *before* YouTube gets asked. That part is [permits], and the rungs read:
 *
 * - [LOSSLESS] — the user's own addons and JioSaavn both asked.
 * - [HIGH] — the addons skipped, JioSaavn asked.
 * - [MEDIUM] and [LOW] — both skipped; YouTube's own Opus ladder is all there
 *   is, capped at [maxKbps].
 *
 * [hourly] is what the ceiling costs in data over an hour of listening, which
 * is the only part of this a user actually cares about on a metered plan.
 */
enum class AudioQuality(
    val maxKbps: Int,
    val label: String,
    val detail: String,
    val hourly: String,
) {
    LOW(64, "Low", "~64 kbps · smallest download", "29 MB/hr"),
    MEDIUM(Int.MAX_VALUE, "Medium", "Best available · ~171 kbps Opus", "77 MB/hr"),
    HIGH(Int.MAX_VALUE, "High", "JioSaavn up to 320kbps, YouTube fallback", "144 MB/hr"),
    LOSSLESS(Int.MAX_VALUE, "Lossless", "Your addons + JioSaavn, bit-exact where available", "300+ MB/hr"),
    ;

    /**
     * Whether a stream started under this ceiling may be served by [kind].
     *
     * Asked per stream rather than written into
     * [SourceConfig.enabled][com.music.raaga.data.sources.SourceConfig.enabled],
     * which is what this used to do — an `applyQualityPreset` call flipped the
     * module and JioSaavn switches the moment a rung was picked. Two things
     * were wrong with that and both were reported together: picking a rung for
     * *mobile data* turned the sources off while sitting on Wi-Fi, and nothing
     * turned them back on when the connection changed, so a Wi-Fi ceiling of
     * Lossless still had no lossless source to reach. A ceiling is a property
     * of the connection in force; the switches on the Sources screen are the
     * user's standing choice. Storing the first in the second lost the second.
     *
     * [SourceKind.YOUTUBE] is permitted on every rung: it is what [maxKbps]
     * caps, and it is the only source that can answer at all when the ones
     * above it are skipped.
     */
    fun permits(kind: SourceKind): Boolean = when (this) {
        LOSSLESS -> true
        // No lossless answer is wanted here, and a source that can serve one is
        // the slow half of the list: an addon fronting several catalogues walks
        // all of them before it answers, which is seconds spent to land on a
        // transcode JioSaavn already has at 320.
        HIGH -> !kind.canServeLossless
        MEDIUM, LOW -> kind == SourceKind.YOUTUBE
    }
}

/**
 * PCM format requested from Media3's AudioTrack sink.
 *
 * FLOAT_32 is not a cosmetic "hi-res" switch: it makes Media3 convert
 * high-resolution integer PCM to IEEE-754 float and configure AudioTrack for
 * PCM_FLOAT. Android may still route/resample it according to the selected
 * output device, which is why the player exposes the negotiated format.
 */
/** Unprocessed output to an attached DAC. */
enum class BitPerfectMode {
    OFF,

    /**
     * Automatically attempts the direct bit-perfect path for the active output:
     * USB DAC or Built-in 3.5mm headphone DAC, safely falling back to standard Android mixer when unsupported.
     */
    AUTOMATIC,

    /**
     * Raaga's own USB Audio Class driver on libusb: any Android version,
     * volume set on the DAC itself. Requires USB permission.
     */
    USB_DIRECT,

    /** An AAudio exclusive stream to a built-in DAC, for digital audio players. */
    DAP_EXCLUSIVE,

    /** Android 14's bit-perfect mixer for a USB DAC. */
    USB_ANDROID,
}

enum class OutputPcmMode(val label: String) {
    PCM_16("16-bit PCM"),
    FLOAT_32("32-bit float"),
}

/**
 * What to keep when a track is saved to the device.
 *
 * Deliberately not [AudioQuality]. That enum budgets a *stream*, and is priced
 * per hour because the same bytes are spent again on every replay. A download is
 * the opposite trade — paid for once, kept, played from disk forever after — so
 * the figure that decides it is what one track costs, and the rung worth
 * defaulting to is the top one rather than the cheap one.
 *
 * The rungs themselves differ too. On the YouTube fallback path a download is
 * Opus-in-WebM (see
 * [StreamResolver.resolveForDownload][com.music.raaga.data.innertube.StreamResolver.resolveForDownload]),
 * while configured sources can supply their own AAC or lossless copy. And
 * [LOSSLESS] has no streaming counterpart at all: it is the only rung that lets
 * a configured source's bit-exact file end up as a file on disk.
 */
enum class DownloadQuality(
    /** Ceiling for the YouTube Opus ladder. [Int.MAX_VALUE] means "whichever rung is best". */
    val maxKbps: Int,
    val label: String,
    val detail: String,
    /** Roughly what one four-minute track costs at this rung, sans unit context. */
    val perTrack: String,
    /** Whether a source's bit-exact file is worth keeping, or a transcode will do. */
    val keepsLossless: Boolean,
) {
    STANDARD(128, "Standard", "~128 kbps Opus · fits more on the device", "~4 MB", false),
    HIGH(Int.MAX_VALUE, "High", "Best audio on offer; source quality first", "~8 MB", false),
    LOSSLESS(
        Int.MAX_VALUE,
        "Lossless",
        "Bit-exact if a source has it, best Opus if not",
        "~35 MB",
        true,
    ),
}

/** Auto-download mode for songs added to user playlists. */
enum class AutoDownloadPlaylist(val label: String) {
    OFF("Off"),
    WIFI_ONLY("Wi-Fi only"),
    ALWAYS("Wi-Fi and cellular"),
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"), LIGHT("Light"), DARK("Dark")
}

enum class AppFont(val id: String, @StringRes val labelRes: Int) {
    IOS_BOLD("IOS_BOLD", R.string.font_ios_bold),
    SF_PRO("SF_PRO", R.string.font_sf_pro),
    NEW_YORK("NEW_YORK", R.string.font_new_york),
    SYSTEM("SYSTEM", R.string.font_system),
    MONOSPACE("MONOSPACE", R.string.font_monospace);

    companion object {
        fun fromId(id: String?): AppFont =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) || it.name.equals(id, ignoreCase = true) } ?: SF_PRO
    }
}

/**
 * Which of the equaliser's two tabs is driving the sound.
 *
 * One at a time rather than both at once: they are two ways of describing the
 * same curve, and summing them would mean a tone pad sitting at dead centre
 * still quietly altering whatever the sliders said.
 */
enum class EqualizerMode {
    /** The tone pad: tilt, contour, and how wide each is. */
    DYNAMIC,

    /** Seven sliders and a preset list. */
    MANUAL,
}

/** CPU budget for Automix's background analysis, not its audible mix algorithm. */
enum class AutomixPerformanceMode(val inferenceThreads: Int) {
    EFFICIENT(1),
    BALANCED(2),
    PERFORMANCE(4),
}

/** Mode for track transitions: Automatic (intelligent), Manual (user duration), or Off. */
enum class CrossfadeMode {
    AUTOMATIC,
    MANUAL,
    OFF;

    companion object {
        fun fromString(name: String?): CrossfadeMode = runCatching {
            name?.let { valueOf(it) }
        }.getOrNull() ?: OFF
    }
}

/** Stable persisted ordering for each on-device music library. */
enum class LocalMusicSort {
    TITLE_ASC,
    TITLE_DESC,
    DATE_ADDED,
    DATE_MODIFIED,
}

/**
 * Stable persisted ordering for a Library "Show all" grid — playlists or
 * albums. A card there only ever carries a title, so unlike [LocalMusicSort]
 * there is nothing date-based to offer.
 */
enum class LibrarySort {
    /** Whatever order the shelf itself arrived in — YouTube Music's own. */
    DEFAULT,
    TITLE_ASC,
    TITLE_DESC,
}

/**
 * Ordering for the track list on an album or playlist page — the same idea as
 * the Downloads folder's sort, with a date option for the one thing a
 * catalogue row can still be dated by: the position it sits at. A playlist's
 * running order is the order songs were added in — YouTube Music appends each
 * addition at the foot — so read backwards it *is* a date order, newest first.
 * DetailScreen.kt holds the sort itself. Persisted app-wide rather than per
 * page: one choice, kept until the user makes another.
 */
enum class SongSort {
    CUSTOM_ORDER,
    DEFAULT,
    /**
     * By the file's own track-number tag — only offered on a page whose rows
     * carry one, which in practice means an album off the device's files.
     */
    TRACK_NUMBER,
    TITLE_ASC,
    TITLE_DESC,
    ARTIST_ASC,
    ARTIST_DESC,
    DURATION_ASC,
    DURATION_DESC,
    DATE_ADDED_ASC,
    DATE_ADDED_DESC,
}

/** Display mode for music lists: compact rows or grid cards. */
enum class LibraryViewType {
    LIST,
    GRID,
}

/** What the phone's main player stands on, below the artwork. */
enum class PlayerTheme {
    /** The artwork's own colours hung off its bottom edge, as a mesh. */
    DEFAULT,

    /** v1.5's four quantised blobs, drifting behind the whole screen. */
    LEGACY,

    /** The cover blurred across the whole screen, as the lyrics and queue are. */
    SIMPLE,
}

/** Shader rendering profile for Liquid Glass surfaces. */
enum class LiquidGlassMode {
    /** Real-time backdrop blur, refraction, saturation boost. */
    FULL,

    /** Pre-computed / static frost tint with highlight edge (locked 60/120 FPS). */
    PERFORMANCE,

    /** Solid fill, backdrop blur bypassed entirely. */
    OFF,
}

/** The surface that was last open inside the expanded player. */
enum class LastPlayerScreen {
    MAIN,
    LYRICS,
    QUEUE,
}

data class BlockedArtist(
    val name: String,
    val id: String? = null,
)

/**
 * App settings, backed by SharedPreferences and exposed as flows.
 *
 * PlaybackService runs in the same process as the UI, so it observes these
 * same flows and applies changes to the live ExoPlayer instance immediately —
 * no restart, no rebinding.
 */
object AppSettings {

    private lateinit var prefs: SharedPreferences
    private var appContext: Context? = null

    /** Only for the Discord, WebDAV and SMB secrets — everything else on here is plain prefs. */
    private lateinit var authStore: AuthStore

    /**
     * Quality ceilings, one per kind of connection — the point of the split is
     * that Wi-Fi can stay on Lossless while mobile data is capped. Both
     * default to Lossless; the mobile plan is the user's to budget, not ours
     * to assume.
     */
    val audioQualityWifi = MutableStateFlow(AudioQuality.LOSSLESS)
    val audioQualityCellular = MutableStateFlow(AudioQuality.LOSSLESS)

    /** Allowed duration difference when replacing a playing stream with one from a source. */
    val upgradeLengthSlackSeconds = MutableStateFlow(DEFAULT_UPGRADE_LENGTH_SLACK_SECONDS)

    /**
     * What a saved file should be, answered on its own terms.
     *
     * Kept apart from the two ceilings above on purpose. Those are about what
     * this minute's connection costs, and a download outlives the minute it was
     * started in — capping a permanent file at whichever network happened to be
     * in hand bakes a temporary decision into a lasting artefact, and the
     * reverse (a High ceiling on Wi-Fi implying 35MB FLACs of everything) is
     * just as wrong in the other direction.
     *
     * Data spend on a download is [wifiOnlyDownloads]' problem, not this
     * setting's, which is what lets this one be purely about the file.
     *
     * Defaults to [DownloadQuality.LOSSLESS] because that is what the download
     * path already did on an uncapped connection, and [migrateDownloadQuality]
     * keeps it that way for the people it didn't.
     */
    val downloadQuality = MutableStateFlow(DownloadQuality.LOSSLESS)

    /**
     * Refuse to start a download while the connection charges for data.
     *
     * Metered rather than literally-Wi-Fi, the same test [effectiveAudioQuality]
     * makes, because the thing worth protecting is the bill and not the radio: a
     * tethered hotspot is Wi-Fi that costs money, and an unmetered home
     * connection is worth using whether or not it arrives over Wi-Fi.
     *
     * On by default, and that is a deliberate change of behaviour for anyone
     * updating. [downloadQuality] defaulting to Lossless means a tap that used
     * to spend four megabytes of mobile data can now spend thirty-five, and of
     * the two ways to get that wrong — silently overspending a data plan, or
     * refusing with a sentence naming the switch that would allow it — only the
     * second is recoverable by the person it happens to.
     */
    val wifiOnlyDownloads = MutableStateFlow(true)

    /**
     * Keep ordinary downloads in Music/Raaga where other music apps can see
     * them. Off (the default) keeps downloads in this app's private storage.
     * HLS downloads always stay private because they are a playlist package,
     * not one portable audio file.
     */
    val exportDownloads = MutableStateFlow(false)
    val exportSyncedLyrics = MutableStateFlow(true)
    val exportArtwork = MutableStateFlow(true)

    /** Auto-download tracks added to user playlists. */
    val autoDownloadPlaylists = MutableStateFlow(AutoDownloadPlaylist.OFF)

    /**
     * Periodically check downloaded playlists for newly added tracks and
     * notify the user when new songs are found. Automated
     * 'Keep playlists updated' auto-sync feature (WorkManager, Wi-Fi, idle).
     */
    val keepPlaylistsUpdated = MutableStateFlow(true)

    /**
     * Keep every liked song downloaded: the account's Liked Music is fetched
     * whole once, then each new like follows it.
     */
    val downloadLikedSongs = MutableStateFlow(false)

    /** Whether the active network charges for data. `null` while offline. */
    val meteredConnection = MutableStateFlow<Boolean?>(null)

    // `losslessAudio` used to live here, behind a "Prefer lossless" switch on
    // the Sources screen. It is gone: sources are asked for their best and each
    // degrades on its own terms, so the switch's only real effect was to ask a
    // module for a worse file than it was holding. See
    // [SourceResolver.requestForNow][com.music.raaga.data.sources.SourceResolver.requestForNow],
    // which now reads [effectiveAudioQuality] and nothing else.

    val crossfadeMode = MutableStateFlow(CrossfadeMode.OFF)
    val crossfadeSeconds = MutableStateFlow(5)

    /**
     * Lets the intelligent crossfade engine decide the transition's timing and length
     * from each track's tempo, energy and structure, replacing the fixed
     * [crossfadeSeconds] window rather than needing it set to anything first
     * — [crossfadeSeconds] only matters here as a fallback while a pair is
     * still being analysed.
     *
     * See [com.music.raaga.playback.smart.MixPlanner].
     */
    val smartFadeEnabled = MutableStateFlow(false)
    private val _autoMixArtwork = MutableStateFlow(AutoMixArtworkPreferences())
    val autoMixArtwork = _autoMixArtwork.asStateFlow()

    /**
     * Automix blends two songs in a row from the same album too. Off by
     * default: an album runs gapless, the way it was mastered.
     */
    val automixSameAlbum = MutableStateFlow(false)

    /** Draws the Raaga mark at the top of a shared lyrics card. */
    val lyricsCardLogo = MutableStateFlow(true)

    /** Shows the Best Part button on the player scrubber. */
    val showBestPart = MutableStateFlow(true)

    /** The CPU budget used by Beat This! and vocal analysis for Automix. */
    val automixPerformanceMode = MutableStateFlow(AutomixPerformanceMode.BALANCED)
    val skipSilence = MutableStateFlow(false)

    /**
     * Buffers the full playing track locally so mid-song seeks and network drops
     * stay seamless. Kept opt-in via [SmartBufferingPreference].
     */
    val smartTrackBuffering = MutableStateFlow(SmartBufferingPreference.DEFAULT)

    /** Requested PCM representation at the Android AudioTrack boundary. */
    val outputPcmMode = MutableStateFlow(OutputPcmMode.PCM_16)

    /** Prefer an attached USB audio output over the system's normal route. */
    val preferUsbDac = MutableStateFlow(true)

    /** Direct bit-perfect USB DAC mode bypassing Android OS resampler. */
    val usbDirectAudio = MutableStateFlow(true)
    val convertForLimitedDac = MutableStateFlow(true)

    /**
     * Level every track to the same loudness, using YouTube's own
     * normalization figure for it — see
     * [com.music.raaga.playback.PlaybackService.setupLoudnessEnhancer].
     *
     * On by default, which is the one genuinely contentious thing about it.
     * The case for it: a queue drawn from several sources is a queue of
     * several mastering eras, and the gap between a 1980s CD transfer and a
     * modern master is routinely fifteen decibels — loud enough that the
     * listener's own volume control is the wrong tool, because the setting
     * that suits one track hurts at the next. Every streaming service
     * normalizes by default for the same reason.
     *
     * The case against it is that a constant gain is still a multiplication,
     * so this is the first thing in Raaga that is *on* out of the box and
     * alters samples. Rather than hide that, the Audio Pipeline readout names
     * it: its Bit-exact row reports the first stage in the chain that is
     * altering samples, and switching this off is the first thing a listener
     * chasing an untouched signal would do.
     */
    val loudnessNormalization = MutableStateFlow(false)
    val loudnessTargetLufs = MutableStateFlow(DEFAULT_LOUDNESS_TARGET_LUFS)
    val bitPerfectMode = MutableStateFlow(BitPerfectMode.OFF)

    /**
     * Lets direct USB play to a DAC with no volume control Raaga can set:
     * full scale, with the DAC's own knob (if any) the only volume. Off unless
     * the listener accepts a second warning.
     */
    val usbAllowFixedVolume = MutableStateFlow(false)
    /** Skip loudness normalization while the active output is the phone's own speaker. */
    val loudnessOffOnSpeaker = MutableStateFlow(true)
    /**
     * Bypasses broadcasting ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION when connected to a USB DAC,
     * preventing OEM sound enhancers (Xiaomi HyperOS Dolby Atmos, Samsung SoundAlive, Dirac) from
     * attaching aggressive volume levelers, compressors, and artificial loudness boosts.
     */
    val bypassSystemEffectsOnUsb = MutableStateFlow(true)

    /**
     * Whether a source offering a Dolby Atmos rendition is allowed to serve it.
     *
     * On by default: where the device can decode it, Atmos is the premium
     * rendition the catalogue holds and the one most people are paying a
     * subscription for.
     *
     * Off is a real preference and not just a safety valve. Atmos is E-AC-3,
     * which is *lossy* — a track with an Atmos master is frequently also held
     * as a FLAC, and someone listening on wired headphones may well prefer the
     * bit-exact stereo copy to a spatial mix their output can't render. Turning
     * this off is how they say so; see
     * [ModuleSource.unplayable][com.music.raaga.data.sources.ModuleSource],
     * which is where the refusal is applied.
     *
     * Independent of whether the device *can* decode it — that question is
     * [DeviceCodecs.playsDolbyAtmos][com.music.raaga.data.sources.DeviceCodecs],
     * and the two are deliberately not folded together: this one is the
     * listener's answer, is persisted, and must survive being read on a phone
     * that cannot honour it (a restored backup, a swapped device) without
     * quietly rewriting itself.
     */
    val dolbyAtmos = MutableStateFlow(true)

    /**
     * Widens stereo output via [com.music.raaga.playback.SpatialAudioProcessor],
     * a stereo widening + cross-feed effect running inside ExoPlayer's own
     * pipeline. Not true object-based spatial audio — YouTube only ever hands
     * us a stereo stream, so there's no Atmos-style source to render.
     */
    val spatialAudio = MutableStateFlow(false)

    /** Whether a future recognition match should start playing automatically. */
    val autoPlayRecognizedSong = MutableStateFlow(false)

    /**
     * The app's own equaliser, master switch.
     *
     * Separate from the system equaliser row beside it, which is still there and
     * still opens the device's panel. The two stack rather than compete — this
     * one runs inside ExoPlayer before the sink, that one hangs off the audio
     * session after it — so someone who prefers their OEM's can leave this off
     * and lose nothing.
     */
    val equalizerEnabled = MutableStateFlow(false)

    /** Which tab is driving it. */
    val equalizerMode = MutableStateFlow(EqualizerMode.DYNAMIC)

    /** Tone pad, horizontal: warm at -5, bright at +5. */
    val equalizerToneX = MutableStateFlow(0)

    /** Tone pad, vertical: scooped at -5, mid-forward at +5. */
    val equalizerToneY = MutableStateFlow(0)

    /** Tone pad bandwidth: Broad when false, Focused when true. */
    val equalizerFocused = MutableStateFlow(false)

    /** Left/right trim, -1 hard left to +1 hard right. Applies to both tabs. */
    val equalizerBalance = MutableStateFlow(0f)

    /** The manual tab's seven gains, in decibels, low to high. */
    val equalizerBands = MutableStateFlow(EqualizerPreset.FLAT.bands)

    /**
     * Which preset the bands currently are, or [EqualizerPreset.CUSTOM].
     *
     * Derived from [equalizerBands] rather than independent of it — see
     * [setEqualizerBands] — so a slider dragged back to where a preset left it
     * makes the row say that preset's name again instead of "Custom" forever.
     */
    val equalizerPreset = MutableStateFlow(EqualizerPreset.FLAT)

    /** Algorithmic reverb; off by default so the baseline sound stays dry. */
    val reverbEnabled = MutableStateFlow(false)

    /** Room, pre-delay, damping, mix and width for [com.music.raaga.playback.ReverbProcessor]. */
    val reverb = MutableStateFlow(ReverbSettings.DEFAULT)

    val playbackSpeed = MutableStateFlow(1.0f)
    val themeMode = MutableStateFlow(ThemeMode.DARK)
    val appFont = MutableStateFlow(AppFont.SF_PRO)
    val lastSelectedTab = MutableStateFlow(0)

    /** Keep playing similar music once the queue runs out. */
    val autoplay = MutableStateFlow(true)

    /** Automatically resume playback when a Bluetooth audio device connects. */
    val autoPlayOnBluetoothConnection = MutableStateFlow(false)

    /** App-wide proxy settings (password is stored encrypted in [authStore]). */
    val proxyEnabled = MutableStateFlow(false)
    val proxyProtocol = MutableStateFlow(ProxyProtocol.HTTP)
    val proxyHost = MutableStateFlow("")
    val proxyPort = MutableStateFlow(0)
    val proxyUsername = MutableStateFlow("")
    val proxyPassword = MutableStateFlow("")

    val proxyConfig: ProxyConfig
        get() = ProxyConfig(
            enabled = proxyEnabled.value,
            protocol = proxyProtocol.value,
            host = proxyHost.value,
            port = proxyPort.value,
            username = proxyUsername.value,
            password = proxyPassword.value,
        )

    /** App-level toggle for haptic feedback (system touch feedback must also be enabled). */
    val hapticFeedbackEnabled = MutableStateFlow(true)

    /** Keep the screen awake while the Now Playing sheet is open. */
    val keepScreenOn = MutableStateFlow(false)

    /** Hides the drag handle at the top of the main player; dragging down still closes it. */
    val hidePlayerHandle = MutableStateFlow(false)

    /** Stops artist background looping videos while keeping album animated covers. */
    val disableArtistVideo = MutableStateFlow(false)

    /** Gives still covers in the full-bleed player a 3:4 frame. */
    val portraitCoverArt = MutableStateFlow(false)

    /** Draw YouTube's Listen again shelf as a Speed dial grid at the top of Home. */
    val homeSpeedDial = MutableStateFlow(false)

    /** Hide Home's category chips row. */
    val hideHomeChips = MutableStateFlow(false)

    /** Whether the queue is held in shuffled order (Mix button). */
    val shuffleEnabled = MutableStateFlow(false)

    /** Repeat mode for the player — Off, All, or One. */
    val repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)

    /** Put the playing track's codec, bitrate and sample rate on the player. */
    val showNerdStats = MutableStateFlow(false)

    /** Show the output / Listen Together pill under the player's transport. */
    val showListenTogetherButton = MutableStateFlow(true)

    /** Freezes the main player's mesh gradient instead of letting it drift/crossfade. */
    val reduceAnimation = MutableStateFlow(false)

    /** Requests a sustained high-refresh UI. Default true for smooth 90Hz/120Hz display rates. */
    val highPerformanceMode = MutableStateFlow(true)

    /** Preferred UI refresh rate while [highPerformanceMode] is enabled. */
    val performanceRefreshRate = MutableStateFlow(DEFAULT_PERFORMANCE_REFRESH_RATE)

    /** Stop playback when the app is swiped away from the recent apps screen. */
    val stopOnTaskRemoved = MutableStateFlow(false)

    /** Hides the volume slider on the main player, leaving the rest of the layout to reflow. */
    val hideVolumeBar = MutableStateFlow(false)

    /** Hides the "Playing from" / "Played by" caption at the top of the main player. */
    val hideSongStatus = MutableStateFlow(false)

    /**
     * When true, swiping Start→End on a song row plays it next and End→Start adds it to the queue
     * (swapping the default directions).
     */
    val swipeToPlayNext = MutableStateFlow(false)

    /** Uses an Apple Music-style star icon instead of a heart for favoriting songs. */
    val useStarFavorite = MutableStateFlow(false)

    /** Once a song has been suggested or played this session, AutoPlay won't offer it again. */
    val dontRepeatSuggestions = MutableStateFlow(false)

    /**
     * Artists explicitly blocked by the user ("Don't play this artist").
     * Tracks by these artists are automatically skipped across all playback modes,
     * radios, and autoplay queues.
     */
    val blockedArtists = MutableStateFlow<List<BlockedArtist>>(emptyList())

    fun isSongBlocked(song: Song?): Boolean {
        if (song == null) return false
        val list = blockedArtists.value
        if (list.isEmpty()) return false

        val blockedIds = list.mapNotNull { it.id?.takeIf(String::isNotBlank) }.toSet()
        if (blockedIds.isNotEmpty()) {
            if (song.artistId != null && blockedIds.contains(song.artistId)) return true
            if (song.artists.any { it.browseId != null && blockedIds.contains(it.browseId) }) return true
        }

        val namesToCheck = buildList {
            if (song.artist.isNotBlank()) add(song.artist)
            song.artists.forEach { if (it.name.isNotBlank()) add(it.name) }
        }

        for (target in namesToCheck) {
            val targetNorm = target.trim().lowercase()
            for (blocked in list) {
                val blockedNorm = blocked.name.trim().lowercase()
                if (blockedNorm.isBlank()) continue
                if (targetNorm == blockedNorm || targetNorm.contains(blockedNorm)) {
                    return true
                }
            }
        }
        return false
    }

    fun isArtistBlocked(artistName: String?, artistId: String? = null): Boolean {
        val list = blockedArtists.value
        if (list.isEmpty()) return false
        if (!artistId.isNullOrBlank() && list.any { it.id == artistId }) return true
        if (artistName.isNullOrBlank()) return false
        val normTarget = artistName.trim().lowercase()
        return list.any { blocked ->
            val normBlocked = blocked.name.trim().lowercase()
            normBlocked.isNotBlank() && (normTarget == normBlocked || normTarget.contains(normBlocked) || normBlocked.contains(normTarget))
        }
    }

    fun blockArtist(name: String, id: String? = null) {
        val cleanName = name.trim()
        val cleanId = id?.trim()?.takeIf { it.isNotBlank() }
        if (cleanName.isBlank() && cleanId == null) return
        val current = blockedArtists.value.toMutableList()
        val alreadyBlocked = current.any {
            (cleanId != null && it.id == cleanId) ||
                (cleanName.isNotBlank() && it.name.equals(cleanName, ignoreCase = true))
        }
        if (!alreadyBlocked) {
            current.add(BlockedArtist(name = cleanName, id = cleanId))
            saveBlockedArtists(current)
        }
    }

    fun unblockArtist(name: String, id: String? = null) {
        val cleanName = name.trim()
        val cleanId = id?.trim()?.takeIf { it.isNotBlank() }
        val current = blockedArtists.value.toMutableList()
        val removed = current.removeAll {
            (cleanId != null && it.id == cleanId) ||
                (cleanName.isNotBlank() && it.name.equals(cleanName, ignoreCase = true))
        }
        if (removed) {
            saveBlockedArtists(current)
        }
    }

    private fun saveBlockedArtists(list: List<BlockedArtist>) {
        blockedArtists.value = list
        if (!this::prefs.isInitialized) return
        try {
            val array = org.json.JSONArray()
            for (item in list) {
                val obj = org.json.JSONObject()
                obj.put("name", item.name)
                if (item.id != null) obj.put("id", item.id)
                array.put(obj)
            }
            prefs.edit().putString(KEY_BLOCKED_ARTISTS, array.toString()).apply()
        } catch (_: Exception) {}
    }

    private fun loadBlockedArtists(): List<BlockedArtist> {
        if (!this::prefs.isInitialized) return emptyList()
        val raw = prefs.getString(KEY_BLOCKED_ARTISTS, null) ?: return emptyList()
        return try {
            val array = org.json.JSONArray(raw)
            val result = mutableListOf<BlockedArtist>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val name = obj.optString("name", "").trim()
                val id = obj.optString("id", "").trim().takeIf { it.isNotBlank() }
                if (name.isNotBlank() || id != null) {
                    result.add(BlockedArtist(name = name, id = id))
                }
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Keeps AI-generated songs out of feeds, search and radio; on unless turned off.
     * See [com.music.raaga.data.aifilter.AiSongs].
     */
    val hideAiSongs = com.music.raaga.data.aifilter.AiSongs.hide

    /**
     * Prefer the catalogue audio release when the selected result is a music
     * video. The video itself is still handed to the player first so its
     * metadata appears immediately while the catalogue match is resolved.
     */
    val preferMusicOnly = MutableStateFlow(false)
    val preferMusicOnlyAudio: MutableStateFlow<Boolean> get() = preferMusicOnly
    fun setPreferMusicOnlyAudio(value: Boolean) = setPreferMusicOnly(value)
    val preferredQualityTier = MutableStateFlow(com.music.raaga.data.sources.StreamQualityTier.HIGH_OPUS)

    /** Analyzes audio waveform/envelope to align matching playback moment between versions. */
    val smartVersionAlignment = MutableStateFlow(true)

    /** Drops haze blur (status bar, mini player, bottom fade, lyrics focus) for a solid-fill look. */
    val reduceDynamicBlur = MutableStateFlow(false)

    /**
     * Draws the player's glyphs and text, and the dark menus' rows, in plain white
     * over what is behind them instead of blending the artwork's colour into them.
     */
    val disableBlendEffects = MutableStateFlow(false)

    /** Real backdrop-sampled glass (blur, lens refraction) on the floating nav bar, Android 12+ only. */
    val liquidGlass = MutableStateFlow(false)

    /** Better Performance for Glass / Shader Profile (Full, Performance, Off). */
    val liquidGlassMode = MutableStateFlow(LiquidGlassMode.FULL)

    /** Streamlined compact navigation bar without text labels. */
    val compactNavIconsOnly = MutableStateFlow(false)
    val showNavTabLabels = MutableStateFlow(true)
    val showTabExplore = MutableStateFlow(true)
    val showTabRadio = MutableStateFlow(true)
    val showTabLibrary = MutableStateFlow(true)

    /** Home feed section visibility preferences. */
    val showHomeRecents = MutableStateFlow(true)
    val showHomeVideos = MutableStateFlow(true)
    val showHomeTopPicks = MutableStateFlow(true)
    val showHomeMoods = MutableStateFlow(true)
    val squareVideoThumbnails = MutableStateFlow(false)

    /** Audio session & hardware management. */
    val releaseHardwareOnPause = MutableStateFlow(true)
    val peakLimiterEnabled = MutableStateFlow(true)

    /** Sources and addon quality router preferences. */
    val directSourceStream = MutableStateFlow(false)

    /**
     * The listener's word that their YouTube account has Premium, and that
     * YouTube playback should take the signed-in route that reaches Premium's
     * ~256kbps Opus (itag 774) instead of the anonymous 251 — the route
     * age-restricted tracks already take. See
     * [InnerTubeXResolver.extract][com.music.raaga.data.innertube.InnerTubeXResolver.extract].
     *
     * Off by default and asked rather than detected: nothing InnerTubeX
     * exposes confirms the entitlement, and claiming it for an account
     * without Premium only costs that account the faster anonymous route.
     */
    val youtubePremiumAudio = MutableStateFlow(false)
    val strictTrackMatching = MutableStateFlow(true)
    val addonQualityPreferences = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Raaga Connect automatic device discovery and sync broadcast. */
    val raagaConnectAutoDiscovery = MutableStateFlow(true)

    /** Blurs unfocused lyric lines, keeping the active line sharp. */
    val lyricsBlur = MutableStateFlow(true)

    /** Positive values delay synced lyrics; negative values bring them forward. */
    val lyricsOffsetMs = MutableStateFlow(0)

    /**
     * Which language the lyrics translate button translates *into*.
     *
     * Blank — the default — means "whatever the app is set to", and is stored
     * as blank rather than resolved once: someone who has never touched this
     * has expressed no preference, and switching the app to Spanish should
     * carry their lyrics with it rather than leaving them on the English they
     * happened to be reading the day the setting was written.
     */
    val translationLanguage = MutableStateFlow("")

    /**
     * Plays a looping video behind the cover art on the player when one is
     * published for the track — Spotify's Canvas, Apple's motion artwork.
     *
     * Costs a video stream on top of the audio one and reaches three
     * services that have nothing to do with playback, so it stays a switch —
     * but it is the better default, and most tracks resolve to no canvas at
     * all. See [CanvasRepository][com.music.raaga.data.canvas.CanvasRepository].
     */
    val animatedCanvas = MutableStateFlow(true)

    /**
     * Whether [animatedCanvas] is allowed to actually stream on a metered
     * connection, as distinct from the switch that turns the feature off
     * altogether.
     *
     * Off by default. A canvas clip loops for as long as its track plays,
     * and every loop past the first re-fetches the same few seconds of video
     * — see [CanvasCache][com.music.raaga.data.canvas.CanvasCache] for why
     * that costs network at all rather than being answered from a buffer —
     * so a few-second clip behind a four-minute track on cellular is not a
     * flat video cost, it is that cost repeated dozens of times per song.
     * That is the shape of the reported 8GB day: still art costs nothing
     * here and stays up regardless of this setting.
     */
    val canvasOverCellular = MutableStateFlow(false)

    /** Automatically collapses the lower controls after Spotify Canvas settles. */
    val spotifyCanvasAutoHide = MutableStateFlow(true)

    /** Tries Spotify before Apple Music and the other animated-art providers. */
    val prioritizeSpotifyCanvas = MutableStateFlow(false)

    /** Whether Spotify Canvas video loops are enabled. */
    val spotifyCanvasEnabled = MutableStateFlow(true)

    /**
     * Expands animated album artwork / canvas across the phone's lock screen
     * with glassmorphic playback controls when the screen turns on during playback.
     */
    val lockScreenCanvas = MutableStateFlow(true)

    /**
     * Paint the lock wallpaper from the playing cover. Off by default: it
     * replaces the user's own lock wallpaper while music plays.
     */
    val lockScreenArt = MutableStateFlow(false)

    /** Where the cover tile starts on the lock wallpaper, as a percent of screen height. */
    val lockScreenArtTop = MutableStateFlow(50)

    /** Whether animated canvas on the lock screen is allowed to stream on cellular data. */
    val lockScreenCanvasWifiOnly = MutableStateFlow(false)

    /** Falls back to static album artwork on the lock screen when battery saver or low battery is active. */
    val lockScreenCanvasBatterySaver = MutableStateFlow(true)

    /** Stand the full-screen lock screen player over the keyguard on screen-off while music plays. */
    val lockScreenPlayer = MutableStateFlow(false)

    /** Bring the lock screen player up for a paused track too, not only while playing. */
    val lockScreenWhenPaused = MutableStateFlow(false)

    /** The lock screen player's clock: compact single line or large glass stacked clock. */
    val lockScreenLargeClock = MutableStateFlow(true)

    /** Play a track's Canvas or motion cover on the lock screen when available. */
    val lockScreenAnimatedArtwork = MutableStateFlow(true)

    /** Crop a still cover to a tall 3:4 frame on the lock screen rather than square. */
    val lockScreenTallArtwork = MutableStateFlow(true)

    /** A volume slider in the lock screen's player card. */
    val lockScreenVolumeBar = MutableStateFlow(false)

    /** The flashlight and open-app buttons under the lock screen player's card. */
    val lockScreenQuickActions = MutableStateFlow(true)

    /** Keep the screen awake for as long as the lock screen player shows. */
    val lockScreenKeepAwake = MutableStateFlow(false)

    /**
     * Blows the player's cover art out to a full-bleed banner running off the
     * top of the screen, rather than sitting it in a square card.
     *
     * The treatment motion artwork has always had, applied to still sleeves too.
     * Off restores the card: the sleeve keeps its corners, its shadow and its
     * shrink-while-paused, and only a clip goes full-bleed. Phones only either
     * way — see the hero notes in
     * [NowPlayingScreen][com.music.raaga.ui.player.NowPlayingScreen].
     */
    val fullBleedArtwork = MutableStateFlow(true)
    val hideStatusBarInPlayer = MutableStateFlow(false)
    val onboardingComplete = MutableStateFlow(false)

    /**
     * Puts v1.5's backdrop back on the player: four quantised blobs drifting
     * behind the whole screen, rather than the artwork's own colours hung off
     * the sleeve's bottom edge.
     *
     * Off by default, because the current backdrop replaced it for two reasons
     * that have not gone away — see [ArtworkMesh][com.music.raaga.ui.player.ArtworkMesh]
     * for the colour one (a cover that is nine-tenths black with a red stripe
     * comes back from the quantiser as a red screen) and
     * [ArtworkMeshBackdrop][com.music.raaga.ui.player.ArtworkMeshBackdrop]
     * for the cost one (blobs that drift are a full-screen blur redrawn while
     * they move, where a mesh is drawn once per track and then composited).
     * Kept as a switch because people asked for the old look back, and neither
     * reason is one a listener has to agree with.
     */
    val legacyMeshGradient = MutableStateFlow(false)

    /**
     * What the main player stands on below the artwork.
     */
    val playerTheme = MutableStateFlow(PlayerTheme.DEFAULT)

    /**
     * The background presentation style for the Now Playing screen.
     * Defaults to [NowPlayingBlurStyle.NEW] (Apple Music-inspired ambient artwork blur).
     */
    val nowPlayingBlurStyle = MutableStateFlow(NowPlayingBlurStyle.NEW)

    /** Restores the expanded player to the surface the listener left open. */
    val lastPlayerScreen = MutableStateFlow(LastPlayerScreen.MAIN)

    /**
     * Time-synced lyrics on the player, lit up as they are sung.
     *
     * On by default — it is most of the point of the player screen — but it
     * reaches third-party lyric databases for every track played, so it stays
     * a switch, and [lyricsSources] narrows which of them get asked.
     */
    val syncedLyrics = MutableStateFlow(true)

    /**
     * Whether the 1-line lyric preview strip is displayed on the main Now Playing screen.
     */
    val lyricsPreview = MutableStateFlow(true)

    /**
     * Repositions song title and artist down into the space previously occupied
     * by the lyrics preview when lyrics are disabled or hidden.
     */
    val adaptiveTrackInfo = MutableStateFlow(true)

    /** The databases [syncedLyrics] may ask. Empty is the same as off. */
    val lyricsSources = MutableStateFlow(LyricsSource.entries.toSet())

    /**
     * The order [lyricsSources] are asked in — see [LyricsRepository][com.music.raaga.data.lyrics.LyricsRepository]:
     * every enabled source is asked at once, but a higher-priority one still
     * pending is never preempted by a lower one that happened to answer first.
     * Reordered from Settings, so this is a full permutation of
     * [LyricsSource.entries] rather than a subset — enabling and ordering are
     * independent choices.
     */
    val lyricsSourceOrder = MutableStateFlow<List<LyricsSource>>(LyricsSource.entries)

    /**
     * Off, the highest-priority source to answer at all is taken as the
     * lyrics, word-synced or not. On, a merely line-synced answer is held as
     * a fallback while the rest of [lyricsSourceOrder] is still checked for a
     * word-synced one — worth the extra network calls to some, not to others,
     * which is why it defaults off rather than being how [LyricsRepository]
     * always behaved.
     */
    val prioritizeSyllableSync = MutableStateFlow(false)

    /** User-issued credential required by api.paxsenix.org. */
    val paxSenixApiKey = MutableStateFlow("")

    /** Disk budget for cached audio. [AudioCache][com.music.raaga.playback.AudioCache] evicts past it. */
    val audioCacheLimitBytes = MutableStateFlow(DEFAULT_CACHE_LIMIT_BYTES)

    // ── Replay ──────────────────────────────────────────────────────────────

    /**
     * Whether Replay may work out a genre chart.
     *
     * Its own switch because it is the one part of Replay that isn't purely
     * local: everything else on that page is counted on this device and never
     * leaves it, while a genre has to be looked up by artist name — see
     * [ArtistFacts][com.music.raaga.data.stats.ArtistFacts]. On by default,
     * since it sends a name and nothing else and the answer is what makes a
     * quarter of the page exist; off, the genre chart simply isn't drawn.
     */
    val replayGenres = MutableStateFlow(true)

    // ── Library ─────────────────────────────────────────────────────────────

    /** Hides short clips, recorder output and non-music formats from Local Music. */
    val filterNonMusicAudio = MutableStateFlow(true)

    val localMusicSort = MutableStateFlow(LocalMusicSort.TITLE_ASC)
    val downloadedMusicSort = MutableStateFlow(LocalMusicSort.TITLE_ASC)
    val localMusicViewType = MutableStateFlow(LibraryViewType.LIST)
    val downloadedMusicViewType = MutableStateFlow(LibraryViewType.LIST)
    /** Layout used by the Recents shelf on Play; compact tracks are the default. */
    val homeRecentsViewType = MutableStateFlow(LibraryViewType.LIST)
    val playlistsViewType = MutableStateFlow(LibraryViewType.GRID)
    val librarySort = MutableStateFlow(LibrarySort.DEFAULT)
    val showQueueHistory = MutableStateFlow(false)
    val showCacheFolder = MutableStateFlow(false)

    /**
     * Each album/playlist page's track-list order, keyed by browse id —
     * Spotify-style, every page keeps its own. A page never touched reads as
     * [SongSort.DEFAULT].
     */
    val detailSongSorts = MutableStateFlow<Map<String, SongSort>>(emptyMap())

    /** Empty means MediaStore Music/Raaga; otherwise this is a persisted SAF tree URI. */
    val downloadFolderUri = MutableStateFlow("")

    /** Empty means every MediaStore folder; otherwise this is a persisted SAF tree URI. */
    val localMusicFolderUri = MutableStateFlow("")

    val DEFAULT_LIBRARY_CATEGORIES = listOf(
        "PLAYLISTS",
        "ARTISTS",
        "ALBUMS",
        "SONGS",
        "DOWNLOADED",
        "LOCAL_MUSIC",
        "IMPORT_AND_SOURCES",
        "REPLAY",
    )
    val libraryCategories = MutableStateFlow<List<String>>(DEFAULT_LIBRARY_CATEGORIES)
    val hiddenLibraryCategories = MutableStateFlow<Set<String>>(emptySet())
    val libraryPlaylistSort = MutableStateFlow("TYPE")
    val libraryArtistSort = MutableStateFlow("NAME")
    val libraryAlbumSort = MutableStateFlow("RECENTLY_ADDED")
    val librarySongSort = MutableStateFlow("RECENTLY_ADDED")
    val playlistFolderEntries = MutableStateFlow<List<String>>(emptyList())

    // ── WebDAV ────────────────────────────────────────────────────────────

    /**
     * Remote music library over WebDAV (e.g. Nextcloud's Music folder).
     *
     * The URL and username live in plain prefs like every other setting; the
     * password is mirrored out of [AuthStore] so it stays encrypted at rest
     * and out of backup exports — see [exportPrefs]. Empty URL means
     * unconfigured, and the library simply reads as empty.
     */
    val webdavUrl = MutableStateFlow("")
    val webdavUsername = MutableStateFlow("")
    val webdavPassword = MutableStateFlow("")

    const val PRIMARY_SIGNATURE_API_URL = "https://proud-cascade-1654.de.deplexo.com"
    const val SECONDARY_SIGNATURE_API_URL = "https://yellow-king-f562.chandu3319r.workers.dev"
    const val DEFAULT_SIGNATURE_API_URL = PRIMARY_SIGNATURE_API_URL

    val BUILTIN_SIGNATURE_ENDPOINTS = listOf(
        PRIMARY_SIGNATURE_API_URL,
        SECONDARY_SIGNATURE_API_URL,
    )

    /** Custom endpoint for artist signatures API */
    val signatureApiUrl = MutableStateFlow(DEFAULT_SIGNATURE_API_URL)
    val signatureApiEnabled = MutableStateFlow(true)

    /** Automatically check and download newer versions in the background. */
    val autoUpdateWifi = MutableStateFlow(false)
    val autoUpdateCellular = MutableStateFlow(false)
    val autoUpdateEnabled = MutableStateFlow(false)

    /** When automatic updates are enabled, restrict background downloads to Wi-Fi. */
    val autoUpdateWifiOnly = MutableStateFlow(false)

    // ── SMB ───────────────────────────────────────────────────────────────

    /**
     * Remote music library on an SMB file share (a NAS, a Windows box).
     *
     * Stored like the WebDAV settings: host, share, base folder and username
     * in plain prefs, the password mirrored out of [AuthStore] so it stays
     * encrypted at rest and out of backup exports. Empty host or share means
     * unconfigured, and the library simply reads as empty.
     */
    val smbHost = MutableStateFlow("")
    val smbShare = MutableStateFlow("")
    val smbBasePath = MutableStateFlow("")
    val smbUsername = MutableStateFlow("")
    val smbPassword = MutableStateFlow("")

    /**
     * Browse ids of the playlists pinned to the top of the Library tab, in the
     * order they were pinned.
     */
    internal val playlistPins = PlaylistPins(
        read = { key -> prefs.getString(key, null) },
        write = { key, ids -> prefs.edit().putString(key, ids).apply() },
        onChanged = { appContext?.let { com.music.raaga.widget.MediaWidgetDashboard.refresh(it) } },
    )
    val pinnedPlaylists = playlistPins.ids

    /** How many playlists [pinnedPlaylists] can hold at once. */
    const val MAX_PINNED_PLAYLISTS = PlaylistPins.LIMIT

    /** [pinnedPlaylists] for the Albums shelf, kept separate from playlist pin slots. */
    val pinnedAlbums = MutableStateFlow<List<String>>(emptyList())

    /** How many albums [pinnedAlbums] can hold at once. */
    const val MAX_PINNED_ALBUMS = 5

    /**
     * Browse ids of the albums and playlists played, most recent first: the
     * order of the Library's Playlists and Albums shelves, behind the pins.
     * Written only by [noteReleasePlayed].
     */
    val recentlyPlayedReleases = MutableStateFlow<List<String>>(emptyList())

    /** Browse ids or names of artists pinned to the top of the Artists screen. */
    val pinnedArtists = MutableStateFlow<List<String>>(emptyList())

    /** How many artists [pinnedArtists] can hold at once. */
    const val MAX_PINNED_ARTISTS = 10

    /**
     * Local gallery image URIs the user has set as playlist covers, keyed by
     * the playlist's browseId (e.g. "VLxxxxxxxxxx"). Empty map means no custom
     * covers have been set. Only playlists — albums and artists have no entry here.
     *
     * The URI is a content:// URI obtained via the photo-picker / ACTION_OPEN_DOCUMENT,
     * and is persisted as-is. The app takes a persistable URI permission on it
     * so it survives restarts — see MainActivity where the picker result is handled.
     */
    val playlistLocalCovers = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Returns the local cover URI for [browseId], or null if none was set. */
    fun getPlaylistLocalCover(browseId: String): String? = playlistLocalCovers.value[browseId]

    /** Persists [uri] as the custom cover for [browseId] and updates the live flow. */
    fun setPlaylistLocalCover(browseId: String, uri: String) {
        val updated = playlistLocalCovers.value + (browseId to uri)
        playlistLocalCovers.value = updated
        prefs.edit().putString(KEY_PLAYLIST_LOCAL_COVERS, encodeCovers(updated)).apply()
    }

    /** Removes the custom cover for [browseId], reverting to the remote thumbnail. */
    fun clearPlaylistLocalCover(browseId: String) {
        val updated = playlistLocalCovers.value - browseId
        playlistLocalCovers.value = updated
        prefs.edit().putString(KEY_PLAYLIST_LOCAL_COVERS, encodeCovers(updated)).apply()
    }

    private fun encodeCovers(map: Map<String, String>): String =
        map.entries.joinToString(",") { (k, v) -> "${k}=${v}" }

    private fun readPlaylistLocalCovers(): Map<String, String> {
        val stored = prefs.getString(KEY_PLAYLIST_LOCAL_COVERS, null) ?: return emptyMap()
        return stored.split(",")
            .mapNotNull { entry ->
                val idx = entry.indexOf('=')
                if (idx <= 0) null else entry.substring(0, idx) to entry.substring(idx + 1)
            }
            .toMap()
    }

    // ── Scrobbling ──────────────────────────────────────────────────────

    /** One release gate shared by the settings UI and the playback service. */
    val scrobblingAvailable = true

    val lastfmEnabled = MutableStateFlow(false)
    val lastfmUsername = MutableStateFlow("")
    val lastfmSessionKey = MutableStateFlow("")
    val lastfmApiKey = MutableStateFlow("")
    val lastfmSecret = MutableStateFlow("")
    val lastfmEndpoint = MutableStateFlow("")
    val lastfmScrobbleEnabled = MutableStateFlow(false)
    val lastfmNowPlaying = MutableStateFlow(false)
    val lastfmPrimaryArtistOnly = MutableStateFlow(false)
    val scrobbleMinDuration = MutableStateFlow(30)
    val scrobbleDelayPercent = MutableStateFlow(0.5f)
    val scrobbleDelaySeconds = MutableStateFlow(180)
    val listenBrainzEnabled = MutableStateFlow(false)
    val listenBrainzToken = MutableStateFlow("")
    val listenBrainzPrimaryArtistOnly = MutableStateFlow(false)
    val resonanceEnabled = MutableStateFlow(false)
    val resonanceServer = MutableStateFlow("")
    val resonanceUsername = MutableStateFlow("")
    val resonanceApiKey = MutableStateFlow("")
    val resonancePrimaryArtistOnly = MutableStateFlow(false)
    val spotifySpdcToken = MutableStateFlow("")
    /** Mirror hearts (like / unlike) to Spotify's Liked Songs when Spotify is connected. */
    val spotifyLikeSync = MutableStateFlow(false)
    /** Customize Home's section order (see [com.music.raaga.data.HomeShelf.homeKey]). */
    val homeSectionOrder = MutableStateFlow<List<String>>(emptyList())
    /** Customize Home's hidden section keys. */
    val homeHiddenSections = MutableStateFlow<Set<String>>(com.music.raaga.data.SPOTIFY_SECTIONS)

    // ── Discord Rich Presence ───────────────────────────────────────────

    /**
     * The connected Discord account's token, mirrored out of [AuthStore] so
     * [PlaybackService][com.music.raaga.playback.PlaybackService] can pick
     * up a login without polling for one. Empty means not connected.
     *
     * Only the mirror is here — the persisted copy is encrypted, because unlike
     * a scrobbler key this one is the account itself.
     */
    val discordToken = MutableStateFlow("")

    /**
     * Who the token belongs to, cached at login. Kept so the settings screen
     * can show the account without a round trip every time it opens, and can
     * still show it offline.
     */
    val discordUsername = MutableStateFlow("")
    val discordName = MutableStateFlow("")
    val discordAvatar = MutableStateFlow("")

    val discordRpcEnabled = MutableStateFlow(true)

    /** Put the track title on the bold profile line, in place of the artist. */
    val discordUseDetails = MutableStateFlow(false)

    /** Show measured Hi-Res, Lossless, or Dolby specs on the presence card. */
    val discordShowAudioQuality = MutableStateFlow(true)

    /** Reveals the presence-shape controls: status, activity type/name, buttons. */
    val discordAdvancedMode = MutableStateFlow(false)

    val discordStatus = MutableStateFlow("online")
    val discordActivityType = MutableStateFlow("listening")

    /** Overrides the "Listening to ___" line; empty means the app's own name. */
    val discordActivityName = MutableStateFlow("")

    val discordButton1Text = MutableStateFlow("")
    val discordButton1Visible = MutableStateFlow(true)
    val discordButton2Text = MutableStateFlow("")
    val discordButton2Visible = MutableStateFlow(true)

    /** The notice about what connecting an account actually does has been read. */
    val discordInfoDismissed = MutableStateFlow(false)

    /** Published by PlaybackService so the UI can open the system equalizer. */
    val audioSessionId = MutableStateFlow(0)

    /**
     * True only while a Automix transition that is actually *mixing* is
     * audible — one that beat-matched, cued the incoming track into its
     * arrangement, or rode a filter.
     *
     * Deliberately not "a crossfade is running". The fallback case, where
     * neither track was analysed in time and the incoming one starts from 0:00
     * under a plain equal-power fade, is exactly what this must stay dark for:
     * the whole point is that seeing it means the analysis landed and did
     * something a plain crossfade could not.
     */
    val smartMixInProgress = MutableStateFlow(false)

    /**
     * True while a version switch is fetching and analysing the other cut
     * before playback actually moves. Drains into the loading bar drawn along
     * the scrubber itself — `ThinSlider.loading` — so the wait reads as work
     * in progress rather than as a player frozen on a version that is about to
     * change, and lights the toggle button's spinner through the half of the
     * switch that has nothing else showing.
     */
    val versionAlignmentInProgress = MutableStateFlow(false)

    /**
     * How much of the *upcoming* transition has been analysed, for stats for
     * nerds. Published by the crossfade controller, which is the only thing
     * that knows which two tracks the next transition is between.
     */
    val smartAnalysis = MutableStateFlow(SmartAnalysis())

    /**
     * Automix's detailed line for stats for nerds: each song's analysis while
     * it waits, then the planned mix (its style, its length and stretch, and
     * why the planner chose it). Published by the crossfade controller; null
     * while Automix is off.
     */
    val automixDetail = MutableStateFlow<String?>(null)

    /**
     * Where on the *playing* track the next transition is planned to happen, as
     * fractions of its duration, or null when there is nothing worth drawing.
     *
     * Only published once both tracks are measured. Before that the planner is
     * still working from a fallback window that moves as evidence arrives, and
     * a marker that slides around the bar would be worse than no marker.
     */
    val smartTransitionWindow = MutableStateFlow<TransitionWindow?>(null)
    val automixMetadata = MutableStateFlow<AutomixMetadata?>(null)
    val smartMixBlend = MutableStateFlow<MixBlend?>(null)
    val streamCeilingOverride = MutableStateFlow<AudioQuality?>(null)

    val smartBackupEnabled = MutableStateFlow(true)
    val backupFrequency = MutableStateFlow(BackupFrequency.EVERY_24_HOURS)
    val backupDestLocal = MutableStateFlow(true)
    val backupDestDrive = MutableStateFlow(false)
    val backupRetention = MutableStateFlow(BackupRetentionPeriod.DAYS_30)
    val backupMinKeep = MutableStateFlow(5)
    val lastBackupTime = MutableStateFlow(0L)
    val lastBackupInfo = MutableStateFlow("")

    /** The ceiling that applies to a stream started right now. */
    val effectiveAudioQuality: AudioQuality
        get() = if (meteredConnection.value == true) {
            audioQualityCellular.value
        } else {
            audioQualityWifi.value
        }

    /**
     * Whether a download may start on the connection in hand.
     *
     * A null [meteredConnection] means there is no active network, and that is
     * deliberately allowed through: a download with nothing to download over
     * fails on the network and says so, which is true, where refusing it here
     * would blame a Wi-Fi setting for an outage.
     */
    val downloadsAllowedNow: Boolean
        get() = !wifiOnlyDownloads.value || meteredConnection.value != true

    /**
     * [authStore] is the application's own, passed in rather than opened again:
     * each open of the encrypted store is a keystore round trip, and a second
     * one here was a measurable slice of cold start.
     */
    fun init(context: Context, authStore: AuthStore) {
        appContext = context.applicationContext
        prefs = context.getSharedPreferences("raaga_settings", Context.MODE_PRIVATE)
        this.authStore = authStore
        moveSecretsOutOfSettings()
        NowPlayingBlurDataStore.init(context)
        PlaylistCustomOrderStore.init(context)
        readAll()
        watchConnection(context)
    }

    /**
     * Credentials ([SECRETS]) live in [authStore]'s encrypted file, not this
     * one: this file is in Android's Auto Backup, so a scrobbler session key or
     * the Spotify cookie kept here was copied to the cloud in plain text and
     * came back on any phone restored from it.
     *
     * Older versions kept them here, so they are moved once — and also after an
     * Auto Backup restore from such a version, which writes them back. A value
     * already in the encrypted store wins: it is the one written since.
     */
    private fun moveSecretsOutOfSettings() {
        val stale = SECRETS.filter { prefs.contains(it) }
        if (stale.isEmpty()) return
        stale.forEach { key ->
            val value = prefs.getString(key, null)
            if (!value.isNullOrEmpty() && !authStore.hasSettingSecret(key)) {
                authStore.setSettingSecret(key, value)
            }
        }
        prefs.edit().apply { stale.forEach { remove(it) } }.apply()
    }

    private fun secret(key: String): String = authStore.settingSecret(key).orEmpty()

    private fun putSecret(key: String, value: String) = authStore.setSettingSecret(key, value)

    /**
     * Re-reads every setting off disk.
     *
     * The one caller is an import ([Backup][com.music.raaga.data.stats.Backup]),
     * which writes the whole preference file underneath these flows. Nothing
     * else in the app changes a preference without going through the setter
     * beside it, so nothing else has a reason to ask.
     *
     * Deliberately not re-registering the network callback: that watches the
     * device, not the preferences, and a second one would have both firing.
     */
    fun reload() {
        if (!this::prefs.isInitialized) return
        readAll()
    }

    private fun readAll() {
        migrateSingleQuality()
        audioQualityWifi.value = readQuality(KEY_QUALITY_WIFI)
        audioQualityCellular.value = readQuality(KEY_QUALITY_CELLULAR)
        upgradeLengthSlackSeconds.value = prefs.getInt(
            KEY_UPGRADE_LENGTH_SLACK_SECONDS,
            DEFAULT_UPGRADE_LENGTH_SLACK_SECONDS,
        ).coerceIn(MIN_UPGRADE_LENGTH_SLACK_SECONDS, MAX_UPGRADE_LENGTH_SLACK_SECONDS)
        migrateDownloadQuality()
        downloadQuality.value = readDownloadQuality()
        wifiOnlyDownloads.value = prefs.getBoolean(KEY_WIFI_ONLY_DOWNLOADS, true)
        exportDownloads.value = prefs.getBoolean(KEY_EXPORT_DOWNLOADS, false)
        exportSyncedLyrics.value = prefs.getBoolean(KEY_EXPORT_SYNCED_LYRICS, true)
        exportArtwork.value = prefs.getBoolean(KEY_EXPORT_ARTWORK, true)
        autoDownloadPlaylists.value = runCatching {
            AutoDownloadPlaylist.valueOf(
                prefs.getString(KEY_AUTO_DOWNLOAD_PLAYLISTS, null) ?: AutoDownloadPlaylist.OFF.name,
            )
        }.getOrDefault(AutoDownloadPlaylist.OFF)
        keepPlaylistsUpdated.value = prefs.getBoolean(KEY_KEEP_PLAYLISTS_UPDATED, true)
        downloadLikedSongs.value = prefs.getBoolean(KEY_DOWNLOAD_LIKED_SONGS, false)
        val rawCrossfadeMode = prefs.getString(KEY_CROSSFADE_MODE, null)
        val resolvedMode = if (rawCrossfadeMode != null) {
            CrossfadeMode.fromString(rawCrossfadeMode)
        } else {
            val legacySmart = prefs.getBoolean(KEY_SMART_FADE, false)
            val legacySec = prefs.getInt(KEY_CROSSFADE, -1)
            when {
                legacySmart -> CrossfadeMode.AUTOMATIC
                legacySec > 0 -> CrossfadeMode.MANUAL
                else -> CrossfadeMode.OFF
            }
        }
        crossfadeMode.value = resolvedMode
        val savedSec = prefs.getInt(KEY_CROSSFADE, 5)
        crossfadeSeconds.value = if (savedSec > 0) savedSec else 5
        smartFadeEnabled.value = prefs.getBoolean(KEY_SMART_FADE, resolvedMode == CrossfadeMode.AUTOMATIC)
        automixSameAlbum.value = prefs.getBoolean(KEY_AUTOMIX_SAME_ALBUM, false)
        _autoMixArtwork.value = AutoMixArtworkPreferences(
            artTransition = prefs.getBoolean(KEY_AUTOMIX_ART_TRANSITION, false),
            miniPlayerTransition = prefs.getBoolean(KEY_AUTOMIX_MINI_ART_TRANSITION, false),
        )
        lyricsCardLogo.value = prefs.getBoolean(KEY_LYRICS_CARD_LOGO, true)
        showBestPart.value = prefs.getBoolean(KEY_SHOW_BEST_PART, true)
        automixPerformanceMode.value = runCatching {
            AutomixPerformanceMode.valueOf(
                prefs.getString(KEY_AUTOMIX_PERFORMANCE_MODE, null) ?: AutomixPerformanceMode.BALANCED.name,
            )
        }.getOrDefault(AutomixPerformanceMode.BALANCED)
        skipSilence.value = prefs.getBoolean(KEY_SKIP_SILENCE, false)
        smartTrackBuffering.value = SmartBufferingPreference.read(prefs)
        outputPcmMode.value = runCatching {
            OutputPcmMode.valueOf(
                prefs.getString(KEY_OUTPUT_PCM_MODE, OutputPcmMode.PCM_16.name)
                    ?: OutputPcmMode.PCM_16.name,
            )
        }.getOrDefault(OutputPcmMode.PCM_16)
        preferUsbDac.value = prefs.getBoolean(KEY_PREFER_USB_DAC, true)
        usbDirectAudio.value = prefs.getBoolean(KEY_USB_DIRECT_AUDIO, true)
        convertForLimitedDac.value = prefs.getBoolean(KEY_CONVERT_FOR_LIMITED_DAC, true)
        loudnessNormalization.value = prefs.getBoolean(KEY_LOUDNESS_NORMALIZATION, false)
        loudnessTargetLufs.value = prefs.getFloat(KEY_LOUDNESS_TARGET_LUFS, DEFAULT_LOUDNESS_TARGET_LUFS)
            .coerceIn(MIN_LOUDNESS_TARGET_LUFS, MAX_LOUDNESS_TARGET_LUFS)
        bitPerfectMode.value = runCatching {
            BitPerfectMode.valueOf(prefs.getString(KEY_BIT_PERFECT_MODE, null) ?: BitPerfectMode.OFF.name)
        }.getOrDefault(BitPerfectMode.OFF)
        usbAllowFixedVolume.value = prefs.getBoolean(KEY_USB_ALLOW_FIXED_VOLUME, false)
        loudnessOffOnSpeaker.value = prefs.getBoolean(KEY_LOUDNESS_OFF_ON_SPEAKER, true)
        bypassSystemEffectsOnUsb.value = prefs.getBoolean(KEY_BYPASS_SYSTEM_EFFECTS_ON_USB, true)
        onboardingComplete.value = prefs.getBoolean(KEY_ONBOARDING_COMPLETE, false)
        hideStatusBarInPlayer.value = prefs.getBoolean(KEY_HIDE_STATUS_BAR_IN_PLAYER, false)
        showQueueHistory.value = prefs.getBoolean(KEY_SHOW_QUEUE_HISTORY, false)
        signatureApiEnabled.value = prefs.getBoolean(KEY_SIGNATURE_API_ENABLED, true)
        val hasAutoWifi = prefs.contains(KEY_AUTO_UPDATE_WIFI)
        val hasAutoCell = prefs.contains(KEY_AUTO_UPDATE_CELLULAR)
        if (!hasAutoWifi && !hasAutoCell) {
            if (prefs.contains(KEY_AUTO_UPDATE_ENABLED) && !prefs.getBoolean(KEY_AUTO_UPDATE_ENABLED, true)) {
                autoUpdateWifi.value = false
                autoUpdateCellular.value = false
            } else if (prefs.contains(KEY_AUTO_UPDATE_WIFI_ONLY) && prefs.getBoolean(KEY_AUTO_UPDATE_WIFI_ONLY, true)) {
                autoUpdateWifi.value = false
                autoUpdateCellular.value = false
            } else {
                autoUpdateWifi.value = false
                autoUpdateCellular.value = false
            }
        } else {
            autoUpdateWifi.value = prefs.getBoolean(KEY_AUTO_UPDATE_WIFI, false)
            autoUpdateCellular.value = prefs.getBoolean(KEY_AUTO_UPDATE_CELLULAR, false)
        }
        autoUpdateEnabled.value = autoUpdateWifi.value || autoUpdateCellular.value
        autoUpdateWifiOnly.value = autoUpdateWifi.value && !autoUpdateCellular.value

        showCacheFolder.value = prefs.getBoolean(KEY_SHOW_CACHE_FOLDER, false)
        dolbyAtmos.value = prefs.getBoolean(KEY_DOLBY_ATMOS, true)
        spatialAudio.value = prefs.getBoolean(KEY_SPATIAL_AUDIO, false)
        autoPlayRecognizedSong.value = prefs.getBoolean(KEY_AUTO_PLAY_RECOGNIZED_SONG, false)
        equalizerEnabled.value = prefs.getBoolean(KEY_EQ_ENABLED, false)
        equalizerMode.value = runCatching {
            EqualizerMode.valueOf(prefs.getString(KEY_EQ_MODE, null) ?: EqualizerMode.DYNAMIC.name)
        }.getOrDefault(EqualizerMode.DYNAMIC)
        equalizerToneX.value = prefs.getInt(KEY_EQ_TONE_X, 0).coerceIn(-EqLayout.TONE_STEPS, EqLayout.TONE_STEPS)
        equalizerToneY.value = prefs.getInt(KEY_EQ_TONE_Y, 0).coerceIn(-EqLayout.TONE_STEPS, EqLayout.TONE_STEPS)
        equalizerFocused.value = prefs.getBoolean(KEY_EQ_FOCUSED, false)
        equalizerBalance.value = prefs.getFloat(KEY_EQ_BALANCE, 0f).coerceIn(-1f, 1f)
        equalizerBands.value = readEqualizerBands()
        equalizerPreset.value = EqualizerPreset.matching(equalizerBands.value)
        reverbEnabled.value = prefs.getBoolean(KEY_REVERB_ENABLED, false)
        reverb.value = ReverbSettings.decode(prefs.getString(KEY_REVERB, null))
        playbackSpeed.value = prefs.getFloat(KEY_SPEED, 1.0f)
        themeMode.value = runCatching {
            ThemeMode.valueOf(prefs.getString(KEY_THEME, null) ?: "DARK")
        }.getOrDefault(ThemeMode.DARK)
        appFont.value = runCatching {
            AppFont.fromId(prefs.getString(KEY_APP_FONT, null))
        }.getOrDefault(AppFont.SF_PRO)
        lastSelectedTab.value = prefs.getInt(KEY_LAST_SELECTED_TAB, 0).coerceIn(0, 4)
        autoplay.value = prefs.getBoolean(KEY_AUTOPLAY, true)
        shuffleEnabled.value = prefs.getBoolean(KEY_SHUFFLE_ENABLED, false)
        repeatMode.value = prefs.getInt(KEY_REPEAT_MODE, Player.REPEAT_MODE_OFF)
        showNerdStats.value = prefs.getBoolean(KEY_NERD_STATS, false)
        showListenTogetherButton.value = prefs.getBoolean(KEY_LISTEN_TOGETHER_BUTTON, true)
        reduceAnimation.value = prefs.getBoolean(KEY_REDUCE_ANIMATION, false)
        highPerformanceMode.value = prefs.getBoolean(KEY_HIGH_PERFORMANCE_MODE, true)
        performanceRefreshRate.value = normalizePerformanceRefreshRate(
            prefs.getInt(KEY_PERFORMANCE_REFRESH_RATE, DEFAULT_PERFORMANCE_REFRESH_RATE),
        )
        stopOnTaskRemoved.value = prefs.getBoolean(KEY_STOP_ON_TASK_REMOVED, false)
        hideVolumeBar.value = prefs.getBoolean(KEY_HIDE_VOLUME_BAR, false)
        hideSongStatus.value = prefs.getBoolean(KEY_HIDE_SONG_STATUS, false)
        swipeToPlayNext.value = prefs.getBoolean(KEY_SWIPE_TO_PLAY_NEXT, false)
        useStarFavorite.value = prefs.getBoolean(KEY_USE_STAR_FAVORITE, false)
        dontRepeatSuggestions.value = prefs.getBoolean(KEY_DONT_REPEAT_SUGGESTIONS, false)
        blockedArtists.value = loadBlockedArtists()
        hideAiSongs.value = prefs.getBoolean(KEY_HIDE_AI_SONGS, true)
        preferMusicOnly.value = prefs.getBoolean(KEY_PREFER_MUSIC_ONLY, false)
        smartVersionAlignment.value = prefs.getBoolean(KEY_SMART_VERSION_ALIGNMENT, true)
        reduceDynamicBlur.value = prefs.getBoolean(KEY_REDUCE_BLUR, false)
        disableBlendEffects.value = prefs.getBoolean(KEY_DISABLE_BLEND_EFFECTS, false)
        liquidGlass.value = prefs.getBoolean(KEY_LIQUID_GLASS, false)
        liquidGlassMode.value = runCatching {
            val savedMode = prefs.getString(KEY_LIQUID_GLASS_MODE, null)
            if (savedMode != null) LiquidGlassMode.valueOf(savedMode)
            else if (liquidGlass.value) LiquidGlassMode.FULL else LiquidGlassMode.OFF
        }.getOrDefault(LiquidGlassMode.FULL)
        compactNavIconsOnly.value = prefs.getBoolean(KEY_COMPACT_NAV_ICONS_ONLY, false)
        showNavTabLabels.value = !compactNavIconsOnly.value
        showTabExplore.value = prefs.getBoolean(KEY_SHOW_TAB_EXPLORE, true)
        showTabRadio.value = prefs.getBoolean(KEY_SHOW_TAB_RADIO, true)
        showTabLibrary.value = prefs.getBoolean(KEY_SHOW_TAB_LIBRARY, true)

        showHomeRecents.value = prefs.getBoolean(KEY_SHOW_HOME_RECENTS, true)
        showHomeVideos.value = prefs.getBoolean(KEY_SHOW_HOME_VIDEOS, true)
        showHomeTopPicks.value = prefs.getBoolean(KEY_SHOW_HOME_TOP_PICKS, true)
        showHomeMoods.value = prefs.getBoolean(KEY_SHOW_HOME_MOODS, true)
        squareVideoThumbnails.value = prefs.getBoolean(KEY_SQUARE_VIDEO_THUMBNAILS, false)

        releaseHardwareOnPause.value = prefs.getBoolean(KEY_RELEASE_HARDWARE_ON_PAUSE, true)
        peakLimiterEnabled.value = prefs.getBoolean(KEY_PEAK_LIMITER_ENABLED, true)

        directSourceStream.value = prefs.getBoolean(KEY_DIRECT_SOURCE_STREAM, false)
        youtubePremiumAudio.value = prefs.getBoolean(KEY_YOUTUBE_PREMIUM_AUDIO, false)
        strictTrackMatching.value = prefs.getBoolean(KEY_STRICT_TRACK_MATCHING, true)

        val rawAddonQuality = prefs.getString(KEY_ADDON_QUALITY_PREFERENCES, null)
        if (!rawAddonQuality.isNullOrBlank()) {
            addonQualityPreferences.value = rawAddonQuality.split(";")
                .mapNotNull { entry ->
                    val parts = entry.split(":")
                    if (parts.size == 2) parts[0] to parts[1] else null
                }.toMap()
        } else {
            addonQualityPreferences.value = emptyMap()
        }

        raagaConnectAutoDiscovery.value = prefs.getBoolean(KEY_RAAGA_CONNECT_AUTO_DISCOVERY, true)
        lyricsBlur.value = prefs.getBoolean(KEY_LYRICS_BLUR, true)
        lyricsOffsetMs.value = prefs.getInt(KEY_LYRICS_OFFSET_MS, 0)
            .coerceIn(MIN_LYRICS_OFFSET_MS, MAX_LYRICS_OFFSET_MS)
        translationLanguage.value = prefs.getString(KEY_TRANSLATION_LANGUAGE, "").orEmpty()
        animatedCanvas.value = prefs.getBoolean(KEY_ANIMATED_CANVAS, true)
        canvasOverCellular.value = prefs.getBoolean(KEY_CANVAS_OVER_CELLULAR, false)
        spotifyCanvasAutoHide.value = prefs.getBoolean(KEY_SPOTIFY_CANVAS_AUTO_HIDE, true)
        prioritizeSpotifyCanvas.value = prefs.getBoolean(KEY_PRIORITIZE_SPOTIFY_CANVAS, false)
        spotifyCanvasEnabled.value = prefs.getBoolean(KEY_SPOTIFY_CANVAS_ENABLED, true)
        lockScreenCanvas.value = prefs.getBoolean(KEY_LOCK_SCREEN_CANVAS, true)
        lockScreenArt.value = false
        lockScreenArtTop.value = prefs.getInt(KEY_LOCK_SCREEN_ART_TOP, 50)
        lockScreenCanvasWifiOnly.value = prefs.getBoolean(KEY_LOCK_SCREEN_CANVAS_WIFI_ONLY, false)
        lockScreenCanvasBatterySaver.value = prefs.getBoolean(KEY_LOCK_SCREEN_CANVAS_BATTERY_SAVER, true)
        lockScreenPlayer.value = prefs.getBoolean(KEY_LOCK_SCREEN_PLAYER, false)
        lockScreenWhenPaused.value = prefs.getBoolean(KEY_LOCK_SCREEN_WHEN_PAUSED, false)
        lockScreenLargeClock.value = prefs.getBoolean(KEY_LOCK_SCREEN_LARGE_CLOCK, true)
        lockScreenAnimatedArtwork.value = prefs.getBoolean(KEY_LOCK_SCREEN_ANIMATED_ARTWORK, true)
        lockScreenTallArtwork.value = prefs.getBoolean(KEY_LOCK_SCREEN_TALL_ARTWORK, true)
        lockScreenVolumeBar.value = prefs.getBoolean(KEY_LOCK_SCREEN_VOLUME_BAR, false)
        lockScreenQuickActions.value = prefs.getBoolean(KEY_LOCK_SCREEN_QUICK_ACTIONS, true)
        lockScreenKeepAwake.value = prefs.getBoolean(KEY_LOCK_SCREEN_KEEP_AWAKE, false)
        fullBleedArtwork.value = prefs.getBoolean(KEY_FULL_BLEED_ARTWORK, true)
        val legacyMesh = prefs.getBoolean(KEY_LEGACY_MESH_GRADIENT, false)
        legacyMeshGradient.value = legacyMesh
        playerTheme.value = runCatching {
            PlayerTheme.valueOf(prefs.getString(KEY_PLAYER_THEME, null).orEmpty())
        }.getOrElse {
            if (legacyMesh) PlayerTheme.LEGACY else PlayerTheme.DEFAULT
        }
        val savedBlurKey = prefs.getString(KEY_NOW_PLAYING_BLUR_STYLE, null)
        val resolvedBlurStyle = if (savedBlurKey != null) {
            NowPlayingBlurStyle.fromKey(savedBlurKey)
        } else if (legacyMesh) {
            NowPlayingBlurStyle.OLD
        } else {
            NowPlayingBlurStyle.NEW
        }
        nowPlayingBlurStyle.value = resolvedBlurStyle
        lastPlayerScreen.value = runCatching {
            LastPlayerScreen.valueOf(
                prefs.getString(KEY_LAST_PLAYER_SCREEN, null) ?: LastPlayerScreen.MAIN.name,
            )
        }.getOrDefault(LastPlayerScreen.MAIN)
        syncedLyrics.value = prefs.getBoolean(KEY_SYNCED_LYRICS, true)
        lyricsPreview.value = prefs.getBoolean(KEY_LYRICS_PREVIEW, true)
        adaptiveTrackInfo.value = prefs.getBoolean(KEY_ADAPTIVE_TRACK_INFO, true)
        lyricsSources.value = readLyricsSources()
        lyricsSourceOrder.value = readLyricsSourceOrder()
        prioritizeSyllableSync.value = prefs.getBoolean(KEY_PRIORITIZE_SYLLABLE_SYNC, false)
        paxSenixApiKey.value = secret(KEY_PAXSENIX_API_KEY)
        com.music.raaga.data.lyrics.PaxSenix.setApiKey(paxSenixApiKey.value)
        audioCacheLimitBytes.value = prefs.getLong(KEY_CACHE_LIMIT, DEFAULT_CACHE_LIMIT_BYTES)
            .coerceIn(DEFAULT_CACHE_LIMIT_BYTES, MAX_CACHE_LIMIT_BYTES)
        lastfmEnabled.value = prefs.getBoolean(KEY_LASTFM_ENABLED, false)
        lastfmUsername.value = prefs.getString(KEY_LASTFM_USERNAME, "").orEmpty()
        lastfmSessionKey.value = secret(KEY_LASTFM_SESSION_KEY)
        lastfmApiKey.value = secret(KEY_LASTFM_API_KEY).ifBlank { BuildConfig.LASTFM_API_KEY }
        lastfmSecret.value = secret(KEY_LASTFM_SECRET).ifBlank { BuildConfig.LASTFM_SECRET }
        lastfmEndpoint.value = prefs.getString(KEY_LASTFM_ENDPOINT, "").orEmpty()
        lastfmScrobbleEnabled.value = prefs.getBoolean(KEY_LASTFM_SCROBBLE_ENABLED, false)
        lastfmNowPlaying.value = prefs.getBoolean(KEY_LASTFM_NOW_PLAYING, false) && lastfmScrobbleEnabled.value
        lastfmPrimaryArtistOnly.value = prefs.getBoolean(KEY_LASTFM_PRIMARY_ARTIST_ONLY, false)
        scrobbleMinDuration.value = prefs.getInt(KEY_SCROBBLE_MIN_DURATION, 30)
        scrobbleDelayPercent.value = prefs.getFloat(KEY_SCROBBLE_DELAY_PERCENT, 0.5f)
        scrobbleDelaySeconds.value = prefs.getInt(KEY_SCROBBLE_DELAY_SECONDS, 180)
        listenBrainzEnabled.value = prefs.getBoolean(KEY_LISTENBRAINZ_ENABLED, false)
        listenBrainzToken.value = secret(KEY_LISTENBRAINZ_TOKEN)
        listenBrainzPrimaryArtistOnly.value = prefs.getBoolean(KEY_LISTENBRAINZ_PRIMARY_ARTIST_ONLY, false)
        resonanceEnabled.value = prefs.getBoolean(KEY_RESONANCE_ENABLED, false)
        resonanceServer.value = prefs.getString(KEY_RESONANCE_SERVER, "").orEmpty()
        resonanceUsername.value = prefs.getString(KEY_RESONANCE_USERNAME, "").orEmpty()
        resonanceApiKey.value = secret(KEY_RESONANCE_API_KEY)
        resonancePrimaryArtistOnly.value = prefs.getBoolean(KEY_RESONANCE_PRIMARY_ARTIST_ONLY, false)
        autoPlayOnBluetoothConnection.value = prefs.getBoolean(KEY_AUTO_PLAY_BLUETOOTH, false)
        hapticFeedbackEnabled.value = prefs.getBoolean(KEY_HAPTIC_FEEDBACK_ENABLED, true)
        keepScreenOn.value = prefs.getBoolean(KEY_KEEP_SCREEN_ON, false)
        hidePlayerHandle.value = prefs.getBoolean(KEY_HIDE_PLAYER_HANDLE, false)
        disableArtistVideo.value = prefs.getBoolean(KEY_DISABLE_ARTIST_VIDEO, false)
        portraitCoverArt.value = prefs.getBoolean(KEY_PORTRAIT_COVER_ART, false)
        homeSpeedDial.value = prefs.getBoolean(KEY_HOME_SPEED_DIAL, false)
        hideHomeChips.value = prefs.getBoolean(KEY_HIDE_HOME_CHIPS, false)
        proxyEnabled.value = prefs.getBoolean(KEY_PROXY_ENABLED, false)
        proxyProtocol.value = runCatching {
            ProxyProtocol.valueOf(prefs.getString(KEY_PROXY_PROTOCOL, null) ?: ProxyProtocol.HTTP.name)
        }.getOrDefault(ProxyProtocol.HTTP)
        proxyHost.value = prefs.getString(KEY_PROXY_HOST, "").orEmpty()
        proxyPort.value = prefs.getInt(KEY_PROXY_PORT, 0)
        proxyUsername.value = prefs.getString(KEY_PROXY_USERNAME, "").orEmpty()
        proxyPassword.value = secret(KEY_PROXY_PASSWORD)
        ProxyRouter.setGlobal(proxyConfig)
        spotifySpdcToken.value = secret(KEY_SPOTIFY_SPDC_TOKEN)
        spotifyLikeSync.value = prefs.getBoolean(KEY_SPOTIFY_LIKE_SYNC, false)
        homeSectionOrder.value = prefs.getString(KEY_HOME_SECTION_ORDER, null)?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()
        homeHiddenSections.value = prefs.getString(KEY_HOME_HIDDEN_SECTIONS, null)?.split('\n')?.filter { it.isNotEmpty() }?.toSet()
            ?: com.music.raaga.data.SPOTIFY_SECTIONS
        replayGenres.value = prefs.getBoolean(KEY_REPLAY_GENRES, true)
        filterNonMusicAudio.value = prefs.getBoolean(KEY_FILTER_NON_MUSIC_AUDIO, true)
        localMusicSort.value = readLocalMusicSort(KEY_LOCAL_MUSIC_SORT)
        downloadedMusicSort.value = readLocalMusicSort(KEY_DOWNLOADED_MUSIC_SORT)
        localMusicViewType.value = readLibraryViewType(KEY_LOCAL_MUSIC_VIEW_TYPE)
        downloadedMusicViewType.value = readLibraryViewType(KEY_DOWNLOADED_MUSIC_VIEW_TYPE)
        homeRecentsViewType.value = readLibraryViewType(KEY_HOME_RECENTS_VIEW_TYPE)
        playlistsViewType.value = readLibraryViewType(KEY_PLAYLISTS_VIEW_TYPE, LibraryViewType.GRID)
        librarySort.value = prefs.getString(KEY_LIBRARY_SORT, null)
            ?.let { saved -> LibrarySort.entries.firstOrNull { it.name == saved } }
            ?: LibrarySort.DEFAULT
        detailSongSorts.value = readDetailSongSorts()
        downloadFolderUri.value = prefs.getString(KEY_DOWNLOAD_FOLDER_URI, "").orEmpty()
        localMusicFolderUri.value = prefs.getString(KEY_LOCAL_MUSIC_FOLDER_URI, "").orEmpty()
        webdavUrl.value = prefs.getString(KEY_WEBDAV_URL, "").orEmpty()
        webdavUsername.value = prefs.getString(KEY_WEBDAV_USERNAME, "").orEmpty()
        webdavPassword.value = authStore.webdavPassword.orEmpty()
        val storedSigUrl = prefs.getString(KEY_SIGNATURE_API_URL, null)
        signatureApiUrl.value = if (
            storedSigUrl.isNullOrBlank() ||
            storedSigUrl.contains("signature.raaga.me") ||
            storedSigUrl == SECONDARY_SIGNATURE_API_URL
        ) {
            DEFAULT_SIGNATURE_API_URL
        } else {
            storedSigUrl
        }
        smbHost.value = prefs.getString(KEY_SMB_HOST, "").orEmpty()
        smbShare.value = prefs.getString(KEY_SMB_SHARE, "").orEmpty()
        smbBasePath.value = prefs.getString(KEY_SMB_BASE_PATH, "").orEmpty()
        smbUsername.value = prefs.getString(KEY_SMB_USERNAME, "").orEmpty()
        smbPassword.value = authStore.smbPassword.orEmpty()
        com.music.raaga.data.smb.SmbAuth.update(
            smbHost.value,
            smbShare.value,
            smbBasePath.value,
            smbUsername.value,
            smbPassword.value,
        )
        com.music.raaga.data.webdav.WebDavAuth.update(
            webdavUrl.value,
            webdavUsername.value,
            webdavPassword.value,
        )
        pinnedAlbums.value = readPinned(KEY_PINNED_ALBUMS)
        recentlyPlayedReleases.value = readRecentlyPlayedReleases()
        pinnedArtists.value = readPinnedArtists()
        playlistLocalCovers.value = readPlaylistLocalCovers()
        libraryCategories.value = readLibraryCategories()
        hiddenLibraryCategories.value = readHiddenLibraryCategories()
        libraryPlaylistSort.value = prefs.getString(KEY_LIBRARY_PLAYLIST_SORT, "TYPE") ?: "TYPE"
        libraryArtistSort.value = prefs.getString(KEY_LIBRARY_ARTIST_SORT, "NAME") ?: "NAME"
        libraryAlbumSort.value = prefs.getString(KEY_LIBRARY_ALBUM_SORT, "RECENTLY_ADDED") ?: "RECENTLY_ADDED"
        librarySongSort.value = prefs.getString(KEY_LIBRARY_SONG_SORT, "RECENTLY_ADDED") ?: "RECENTLY_ADDED"
        playlistFolderEntries.value = readPlaylistFolderEntries()
        dropDiscordLoginFromAndroidIdentity()
        discordToken.value = authStore.discordToken.orEmpty()
        discordUsername.value = prefs.getString(KEY_DISCORD_USERNAME, "").orEmpty()
        discordName.value = prefs.getString(KEY_DISCORD_NAME, "").orEmpty()
        discordAvatar.value = prefs.getString(KEY_DISCORD_AVATAR, "").orEmpty()
        discordRpcEnabled.value = prefs.getBoolean(KEY_DISCORD_RPC_ENABLED, true)
        discordUseDetails.value = prefs.getBoolean(KEY_DISCORD_USE_DETAILS, false)
        discordShowAudioQuality.value = prefs.getBoolean(KEY_DISCORD_SHOW_AUDIO_QUALITY, true)
        discordAdvancedMode.value = prefs.getBoolean(KEY_DISCORD_ADVANCED_MODE, false)
        discordStatus.value = prefs.getString(KEY_DISCORD_STATUS, "online").orEmpty()
        discordActivityType.value = prefs.getString(KEY_DISCORD_ACTIVITY_TYPE, "listening").orEmpty()
        discordActivityName.value = prefs.getString(KEY_DISCORD_ACTIVITY_NAME, "").orEmpty()
        discordButton1Text.value = prefs.getString(KEY_DISCORD_BUTTON_1_TEXT, "").orEmpty()
        discordButton1Visible.value = prefs.getBoolean(KEY_DISCORD_BUTTON_1_VISIBLE, true)
        discordButton2Text.value = prefs.getString(KEY_DISCORD_BUTTON_2_TEXT, "").orEmpty()
        discordButton2Visible.value = prefs.getBoolean(KEY_DISCORD_BUTTON_2_VISIBLE, true)
        discordInfoDismissed.value = prefs.getBoolean(KEY_DISCORD_INFO_DISMISSED, false)
        smartBackupEnabled.value = prefs.getBoolean(KEY_SMART_BACKUP_ENABLED, true)
        backupFrequency.value = BackupFrequency.fromHours(prefs.getLong(KEY_BACKUP_FREQUENCY, BackupFrequency.EVERY_24_HOURS.hours))
        backupDestLocal.value = prefs.getBoolean(KEY_BACKUP_DEST_LOCAL, true)
        backupDestDrive.value = prefs.getBoolean(KEY_BACKUP_DEST_DRIVE, false)
        backupRetention.value = BackupRetentionPeriod.fromDays(prefs.getInt(KEY_BACKUP_RETENTION, BackupRetentionPeriod.DAYS_30.days))
        backupMinKeep.value = prefs.getInt(KEY_BACKUP_MIN_KEEP, 5).coerceIn(1, 50)
        lastBackupTime.value = prefs.getLong(KEY_LAST_BACKUP_TIME, 0L)
        lastBackupInfo.value = prefs.getString(KEY_LAST_BACKUP_INFO, "").orEmpty()
    }

    /**
     * True the first time this is called after [currentVersionCode] rises above
     * whatever was last recorded — i.e. once per update, on the first launch
     * after it installs. A fresh install has nothing to compare against, so
     * the very first call seeds the stored value from [currentVersionCode]
     * rather than reporting an update.
     *
     * Raaga ships sideloaded (see [com.music.raaga.data.AppUpdateChecker]),
     * so installing a new APK over the old one is the only "update" there is —
     * app data, this pref included, survives it exactly like a Play Store
     * update. Call once per process start, before anything reads a cache that
     * an update should invalidate.
     */
    fun consumeVersionUpdate(currentVersionCode: Int): Boolean {
        val last = prefs.getInt(KEY_LAST_VERSION_CODE, currentVersionCode)
        if (last != currentVersionCode) {
            prefs.edit().putInt(KEY_LAST_VERSION_CODE, currentVersionCode).apply()
        }
        return currentVersionCode > last
    }

    /**
     * A ceiling saved when there was only one applies to both connections.
     * Someone who picked Low to protect a data plan would not thank us for
     * quietly putting Wi-Fi *and* mobile back on High.
     */
    private fun migrateSingleQuality() {
        val legacy = prefs.getString(KEY_QUALITY_LEGACY, null) ?: return
        prefs.edit()
            .putString(KEY_QUALITY_WIFI, legacy)
            .putString(KEY_QUALITY_CELLULAR, legacy)
            .remove(KEY_QUALITY_LEGACY)
            .apply()
    }

    private fun readQuality(key: String): AudioQuality {
        val stored = prefs.getString(key, null) ?: return AudioQuality.LOSSLESS
        return runCatching { AudioQuality.valueOf(stored) }.getOrDefault(AudioQuality.LOSSLESS)
    }

    /**
     * Write down what the download path was already doing, before it starts
     * being asked instead.
     *
     * Download quality used to be derived rather than chosen: a lossless copy
     * was kept when `SourceResolver.requestForNow()` said Lossless, which meant
     * a download quietly turned on the lossless preference and off again with
     * it. Someone who switched that off on the Sources screen was getting AAC
     * downloads on purpose, and defaulting them to Lossless now would answer a
     * question they had already answered — with thirty-five megabytes a track.
     *
     * The ceilings are deliberately *not* consulted. They were only in that
     * derivation because there was nowhere else to say "not on mobile data",
     * and [wifiOnlyDownloads] is now where that is said.
     */
    private fun migrateDownloadQuality() {
        if (prefs.contains(KEY_QUALITY_DOWNLOAD)) return
        // Was derived from the old `losslessAudio` switch, which defaulted to
        // on; LOSSLESS is what that produced for all but the few installs that
        // had turned it off, and is the default a fresh install gets anyway.
        prefs.edit().putString(KEY_QUALITY_DOWNLOAD, DownloadQuality.LOSSLESS.name).apply()
    }

    private fun readDownloadQuality(): DownloadQuality {
        val stored = prefs.getString(KEY_QUALITY_DOWNLOAD, null) ?: return DownloadQuality.LOSSLESS
        return runCatching { DownloadQuality.valueOf(stored) }.getOrDefault(DownloadQuality.LOSSLESS)
    }

    /**
     * Track the active network so [effectiveAudioQuality] can answer without
     * touching ConnectivityManager. Stream resolution happens off the main
     * thread mid-playback; a callback keeps that lookup off the hot path and
     * lets the settings page show which ceiling is currently in force.
     */
    private fun watchConnection(context: Context) {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        val refresh = {
            meteredConnection.value = runCatching {
                if (manager.activeNetwork == null) null else manager.isActiveNetworkMetered
            }.getOrNull()
        }
        refresh()
        runCatching {
            manager.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) = refresh()
                    override fun onLost(network: Network) = refresh()
                    override fun onCapabilitiesChanged(
                        network: Network,
                        capabilities: NetworkCapabilities,
                    ) = refresh()
                },
            )
        }
    }

    fun setAutoplay(value: Boolean) {
        autoplay.value = value
        prefs.edit().putBoolean(KEY_AUTOPLAY, value).apply()
    }

    fun setShuffleEnabled(value: Boolean) {
        shuffleEnabled.value = value
        prefs.edit().putBoolean(KEY_SHUFFLE_ENABLED, value).apply()
    }

    fun setRepeatMode(value: Int) {
        repeatMode.value = value
        prefs.edit().putInt(KEY_REPEAT_MODE, value).apply()
    }

    fun setAudioQualityWifi(value: AudioQuality) {
        audioQualityWifi.value = value
        prefs.edit().putString(KEY_QUALITY_WIFI, value.name).apply()
    }

    fun setAudioQualityCellular(value: AudioQuality) {
        audioQualityCellular.value = value
        prefs.edit().putString(KEY_QUALITY_CELLULAR, value.name).apply()
    }

    fun setUpgradeLengthSlackSeconds(value: Int) {
        val normalized = value.coerceIn(
            MIN_UPGRADE_LENGTH_SLACK_SECONDS,
            MAX_UPGRADE_LENGTH_SLACK_SECONDS,
        )
        upgradeLengthSlackSeconds.value = normalized
        prefs.edit().putInt(KEY_UPGRADE_LENGTH_SLACK_SECONDS, normalized).apply()
    }

    fun setDownloadQuality(value: DownloadQuality) {
        downloadQuality.value = value
        prefs.edit().putString(KEY_QUALITY_DOWNLOAD, value.name).apply()
    }

    fun setWifiOnlyDownloads(value: Boolean) {
        wifiOnlyDownloads.value = value
        prefs.edit().putBoolean(KEY_WIFI_ONLY_DOWNLOADS, value).apply()
    }

    fun setAutoDownloadPlaylists(value: AutoDownloadPlaylist) {
        autoDownloadPlaylists.value = value
        prefs.edit().putString(KEY_AUTO_DOWNLOAD_PLAYLISTS, value.name).apply()
    }

    fun setKeepPlaylistsUpdated(value: Boolean) {
        keepPlaylistsUpdated.value = value
        prefs.edit().putBoolean(KEY_KEEP_PLAYLISTS_UPDATED, value).apply()
    }

    fun setDownloadLikedSongs(value: Boolean) {
        downloadLikedSongs.value = value
        prefs.edit().putBoolean(KEY_DOWNLOAD_LIKED_SONGS, value).apply()
    }

    fun setCrossfadeMode(mode: CrossfadeMode) {
        crossfadeMode.value = mode
        if (mode == CrossfadeMode.AUTOMATIC && !smartFadeEnabled.value) {
            setSmartFadeEnabled(true)
        }
        prefs.edit()
            .putString(KEY_CROSSFADE_MODE, mode.name)
            .putBoolean(KEY_SMART_FADE, smartFadeEnabled.value)
            .apply()
    }

    fun setCrossfadeEnabled(value: Boolean) {
        val newMode = if (value) CrossfadeMode.MANUAL else CrossfadeMode.OFF
        setCrossfadeMode(newMode)
    }

    fun setCrossfadeSeconds(value: Int) {
        val sanitized = value.coerceIn(1, 12)
        crossfadeSeconds.value = sanitized
        prefs.edit().putInt(KEY_CROSSFADE, sanitized).apply()
    }

    fun setSmartFadeEnabled(value: Boolean) {
        if (smartFadeEnabled.value != value) {
            val previous = _autoMixArtwork.value
            _autoMixArtwork.value = previous.copy(
                skipArtworkThrough = artworkCutoff(previous.skipArtworkThrough),
                skipMiniThrough = artworkCutoff(previous.skipMiniThrough),
            )
        }
        smartFadeEnabled.value = value
        prefs.edit().putBoolean(KEY_SMART_FADE, value).apply()
    }

    fun setAutoMixArtTransition(value: Boolean) {
        val previous = _autoMixArtwork.value
        if (previous.artTransition == value) return
        _autoMixArtwork.value = previous.copy(
            artTransition = value,
            skipArtworkThrough = artworkCutoff(previous.skipArtworkThrough),
        )
        prefs.edit().putBoolean(KEY_AUTOMIX_ART_TRANSITION, value).apply()
    }

    fun setAutoMixMiniPlayerTransition(value: Boolean) {
        val previous = _autoMixArtwork.value
        if (previous.miniPlayerTransition == value) return
        _autoMixArtwork.value = previous.copy(
            miniPlayerTransition = value,
            skipMiniThrough = artworkCutoff(previous.skipMiniThrough),
        )
        prefs.edit().putBoolean(KEY_AUTOMIX_MINI_ART_TRANSITION, value).apply()
    }

    fun setAutomixSameAlbum(value: Boolean) {
        automixSameAlbum.value = value
        prefs.edit().putBoolean(KEY_AUTOMIX_SAME_ALBUM, value).apply()
    }

    // At either edge, skip the generation already in flight. Even a rapid
    // off/on round trip cannot revive the artwork on a renderer just mounting.
    private fun artworkCutoff(previous: Long): Long =
        maxOf(previous, AutoMixVisualFeed.state.value?.generation ?: 0L)

    fun setLyricsCardLogo(value: Boolean) {
        lyricsCardLogo.value = value
        prefs.edit().putBoolean(KEY_LYRICS_CARD_LOGO, value).apply()
    }

    fun setShowBestPart(value: Boolean) {
        showBestPart.value = value
        prefs.edit().putBoolean(KEY_SHOW_BEST_PART, value).apply()
    }

    fun setAutomixPerformanceMode(value: AutomixPerformanceMode) {
        automixPerformanceMode.value = value
        prefs.edit().putString(KEY_AUTOMIX_PERFORMANCE_MODE, value.name).apply()
    }

    fun setSkipSilence(value: Boolean) {
        skipSilence.value = value
        prefs.edit().putBoolean(KEY_SKIP_SILENCE, value).apply()
    }

    fun setSmartTrackBuffering(value: Boolean) {
        smartTrackBuffering.value = value
        SmartBufferingPreference.write(prefs, value)
    }

    fun setDolbyAtmos(value: Boolean) {
        dolbyAtmos.value = value
        prefs.edit().putBoolean(KEY_DOLBY_ATMOS, value).apply()
    }

    
    fun setAutoPlayRecognizedSong(value: Boolean) {
        autoPlayRecognizedSong.value = value
        prefs.edit().putBoolean(KEY_AUTO_PLAY_RECOGNIZED_SONG, value).apply()
    }

    fun setSpatialAudio(value: Boolean) {
        spatialAudio.value = value
        prefs.edit().putBoolean(KEY_SPATIAL_AUDIO, value).apply()
    }

    fun setEqualizerEnabled(value: Boolean) {
        equalizerEnabled.value = value
        prefs.edit().putBoolean(KEY_EQ_ENABLED, value).apply()
    }

    fun setReverbEnabled(value: Boolean) {
        reverbEnabled.value = value
        prefs.edit().putBoolean(KEY_REVERB_ENABLED, value).apply()
    }

    fun setReverb(value: ReverbSettings) {
        val clamped = value.clamped()
        reverb.value = clamped
        prefs.edit().putString(KEY_REVERB, clamped.encode()).apply()
    }

    fun setEqualizerMode(value: EqualizerMode) {
        equalizerMode.value = value
        prefs.edit().putString(KEY_EQ_MODE, value.name).apply()
    }

    fun setEqualizerTone(x: Int, y: Int) {
        val steps = EqLayout.TONE_STEPS
        val clampedX = x.coerceIn(-steps, steps)
        val clampedY = y.coerceIn(-steps, steps)
        equalizerToneX.value = clampedX
        equalizerToneY.value = clampedY
        prefs.edit().putInt(KEY_EQ_TONE_X, clampedX).putInt(KEY_EQ_TONE_Y, clampedY).apply()
    }

    fun setEqualizerFocused(value: Boolean) {
        equalizerFocused.value = value
        prefs.edit().putBoolean(KEY_EQ_FOCUSED, value).apply()
    }

    fun setEqualizerBalance(value: Float) {
        val clamped = value.coerceIn(-1f, 1f)
        equalizerBalance.value = clamped
        prefs.edit().putFloat(KEY_EQ_BALANCE, clamped).apply()
    }

    /**
     * Writes the manual tab's seven gains, and renames the preset row to suit.
     *
     * Stored as text rather than seven keys of their own so that a backup
     * carries them: [exportPrefs] copies the preference file as it stands, and
     * one string is one thing to keep in step rather than seven.
     */
    fun setEqualizerBands(values: List<Float>) {
        val clamped = List(EqLayout.MANUAL_COUNT) {
            values.getOrElse(it) { 0f }.coerceIn(-EqLayout.MANUAL_RANGE_DB, EqLayout.MANUAL_RANGE_DB)
        }
        equalizerBands.value = clamped
        equalizerPreset.value = EqualizerPreset.matching(clamped)
        prefs.edit().putString(KEY_EQ_BANDS, clamped.joinToString(",")).apply()
    }

    /** Applies a preset's curve. [EqualizerPreset.CUSTOM] carries none, so it does nothing. */
    fun setEqualizerPreset(preset: EqualizerPreset) {
        if (preset == EqualizerPreset.CUSTOM) return
        setEqualizerBands(preset.bands)
    }

    private fun readEqualizerBands(): List<Float> {
        val stored = prefs.getString(KEY_EQ_BANDS, null)
            ?.split(",")
            ?.mapNotNull { it.trim().toFloatOrNull() }
            .orEmpty()
        // Padded rather than rejected: a backup written by a build with a
        // different number of bands should restore the ones it does have.
        return List(EqLayout.MANUAL_COUNT) {
            stored.getOrElse(it) { 0f }.coerceIn(-EqLayout.MANUAL_RANGE_DB, EqLayout.MANUAL_RANGE_DB)
        }
    }

    fun setPlaybackSpeed(value: Float) {
        playbackSpeed.value = value
        prefs.edit().putFloat(KEY_SPEED, value).apply()
    }

    fun setShowNerdStats(value: Boolean) {
        showNerdStats.value = value
        prefs.edit().putBoolean(KEY_NERD_STATS, value).apply()
    }

    fun setShowListenTogetherButton(value: Boolean) {
        showListenTogetherButton.value = value
        prefs.edit().putBoolean(KEY_LISTEN_TOGETHER_BUTTON, value).apply()
    }

    fun setThemeMode(value: ThemeMode) {
        themeMode.value = value
        prefs.edit().putString(KEY_THEME, value.name).apply()
    }

    fun setAppFont(value: AppFont) {
        appFont.value = value
        prefs.edit().putString(KEY_APP_FONT, value.id).apply()
    }

    fun setLastSelectedTab(value: Int) {
        val clamped = value.coerceIn(0, 4)
        lastSelectedTab.value = clamped
        prefs.edit().putInt(KEY_LAST_SELECTED_TAB, clamped).apply()
    }

    fun setReduceAnimation(value: Boolean) {
        reduceAnimation.value = value
        if (value) highPerformanceMode.value = false
        val editor = prefs.edit().putBoolean(KEY_REDUCE_ANIMATION, value)
        if (value) editor.putBoolean(KEY_HIGH_PERFORMANCE_MODE, false)
        editor.apply()
    }

    fun setStopOnTaskRemoved(value: Boolean) {
        stopOnTaskRemoved.value = value
        prefs.edit().putBoolean(KEY_STOP_ON_TASK_REMOVED, value).apply()
    }

    fun setHideVolumeBar(value: Boolean) {
        hideVolumeBar.value = value
        prefs.edit().putBoolean(KEY_HIDE_VOLUME_BAR, value).apply()
    }

    fun setHideSongStatus(value: Boolean) {
        hideSongStatus.value = value
        prefs.edit().putBoolean(KEY_HIDE_SONG_STATUS, value).apply()
    }

    fun setSwipeToPlayNext(value: Boolean) {
        swipeToPlayNext.value = value
        prefs.edit().putBoolean(KEY_SWIPE_TO_PLAY_NEXT, value).apply()
    }

    fun setUseStarFavorite(value: Boolean) {
        useStarFavorite.value = value
        prefs.edit().putBoolean(KEY_USE_STAR_FAVORITE, value).apply()
    }

    fun setDontRepeatSuggestions(value: Boolean) {
        dontRepeatSuggestions.value = value
        prefs.edit().putBoolean(KEY_DONT_REPEAT_SUGGESTIONS, value).apply()
    }

    fun setHideAiSongs(value: Boolean) {
        hideAiSongs.value = value
        prefs.edit().putBoolean(KEY_HIDE_AI_SONGS, value).apply()
    }

    fun setPreferMusicOnly(value: Boolean) {
        preferMusicOnly.value = value
        prefs.edit().putBoolean(KEY_PREFER_MUSIC_ONLY, value).apply()
    }

    fun setSmartVersionAlignment(value: Boolean) {
        smartVersionAlignment.value = value
        prefs.edit().putBoolean(KEY_SMART_VERSION_ALIGNMENT, value).apply()
    }

    fun setDisableBlendEffects(value: Boolean) {
        disableBlendEffects.value = value
        prefs.edit().putBoolean(KEY_DISABLE_BLEND_EFFECTS, value).apply()
    }

    fun setReduceDynamicBlur(value: Boolean) {
        reduceDynamicBlur.value = value
        if (value) highPerformanceMode.value = false
        val editor = prefs.edit().putBoolean(KEY_REDUCE_BLUR, value)
        if (value) editor.putBoolean(KEY_HIGH_PERFORMANCE_MODE, false)
        editor.apply()
    }

    fun setLiquidGlass(value: Boolean) {
        liquidGlass.value = value
        prefs.edit().putBoolean(KEY_LIQUID_GLASS, value).apply()
    }

    fun setLiquidGlassMode(mode: LiquidGlassMode) {
        liquidGlassMode.value = mode
        prefs.edit().putString(KEY_LIQUID_GLASS_MODE, mode.name).apply()
        setLiquidGlass(mode != LiquidGlassMode.OFF)
        setReduceDynamicBlur(mode == LiquidGlassMode.PERFORMANCE || mode == LiquidGlassMode.OFF)
    }

    fun setCompactNavIconsOnly(value: Boolean) {
        compactNavIconsOnly.value = value
        showNavTabLabels.value = !value
        prefs.edit().putBoolean(KEY_COMPACT_NAV_ICONS_ONLY, value).apply()
    }

    fun setShowNavTabLabels(value: Boolean) = setCompactNavIconsOnly(!value)

    fun setShowTabExplore(value: Boolean) {
        showTabExplore.value = value
        prefs.edit().putBoolean(KEY_SHOW_TAB_EXPLORE, value).apply()
    }

    fun setShowTabRadio(value: Boolean) {
        showTabRadio.value = value
        prefs.edit().putBoolean(KEY_SHOW_TAB_RADIO, value).apply()
    }

    fun setShowTabLibrary(value: Boolean) {
        showTabLibrary.value = value
        prefs.edit().putBoolean(KEY_SHOW_TAB_LIBRARY, value).apply()
    }

    fun setShowHomeRecents(value: Boolean) {
        showHomeRecents.value = value
        prefs.edit().putBoolean(KEY_SHOW_HOME_RECENTS, value).apply()
    }

    fun setShowHomeVideos(value: Boolean) {
        showHomeVideos.value = value
        prefs.edit().putBoolean(KEY_SHOW_HOME_VIDEOS, value).apply()
    }

    fun setShowHomeTopPicks(value: Boolean) {
        showHomeTopPicks.value = value
        prefs.edit().putBoolean(KEY_SHOW_HOME_TOP_PICKS, value).apply()
    }

    fun setShowHomeMoods(value: Boolean) {
        showHomeMoods.value = value
        prefs.edit().putBoolean(KEY_SHOW_HOME_MOODS, value).apply()
    }

    fun setSquareVideoThumbnails(value: Boolean) {
        squareVideoThumbnails.value = value
        prefs.edit().putBoolean(KEY_SQUARE_VIDEO_THUMBNAILS, value).apply()
    }

    fun setReleaseHardwareOnPause(value: Boolean) {
        releaseHardwareOnPause.value = value
        prefs.edit().putBoolean(KEY_RELEASE_HARDWARE_ON_PAUSE, value).apply()
    }

    fun setPeakLimiterEnabled(value: Boolean) {
        peakLimiterEnabled.value = value
        prefs.edit().putBoolean(KEY_PEAK_LIMITER_ENABLED, value).apply()
    }

    fun setDirectSourceStream(value: Boolean) {
        directSourceStream.value = value
        prefs.edit().putBoolean(KEY_DIRECT_SOURCE_STREAM, value).apply()
    }

    fun setYoutubePremiumAudio(value: Boolean) {
        youtubePremiumAudio.value = value
        prefs.edit().putBoolean(KEY_YOUTUBE_PREMIUM_AUDIO, value).apply()
        // Remembered URLs were picked under the old route; the next play asks again.
        com.music.raaga.data.innertube.StreamResolver.forgetResolved()
    }

    fun setStrictTrackMatching(value: Boolean) {
        strictTrackMatching.value = value
        prefs.edit().putBoolean(KEY_STRICT_TRACK_MATCHING, value).apply()
    }

    fun setAddonQualityPreference(addonId: String, qualityTier: String) {
        val updated = addonQualityPreferences.value.toMutableMap()
        updated[addonId] = qualityTier
        addonQualityPreferences.value = updated
        val serialized = updated.entries.joinToString(";") { "${it.key}:${it.value}" }
        prefs.edit().putString(KEY_ADDON_QUALITY_PREFERENCES, serialized).apply()
    }

    fun setRaagaConnectAutoDiscovery(value: Boolean) {
        raagaConnectAutoDiscovery.value = value
        prefs.edit().putBoolean(KEY_RAAGA_CONNECT_AUTO_DISCOVERY, value).apply()
    }

    /**
     * Resets all user appearance, content, audio, and source preferences to defaults
     * without clearing authentication credentials, saved playlists, or download databases.
     */
    fun resetToDefaults() {
        if (!this::prefs.isInitialized) return
        val protectedKeys = SECRETS + DEVICE_LOCAL + setOf(
            KEY_ONBOARDING_COMPLETE,
            "app_language",
            "youtube_account",
            "youtube_auth_token",
            "webdav_url",
            "webdav_username",
            "webdav_password",
            KEY_SMB_HOST,
            KEY_SMB_SHARE,
            KEY_SMB_BASE_PATH,
            KEY_SMB_USERNAME,
            "smb_password",
            KEY_PINNED_PLAYLISTS,
            KEY_PINNED_ALBUMS,
            KEY_PINNED_ARTISTS,
            "discord_username",
            "discord_name",
            "discord_avatar",
        )
        val editor = prefs.edit()
        for (key in prefs.all.keys) {
            if (key !in protectedKeys) {
                editor.remove(key)
            }
        }
        editor.apply()
        readAll()
    }

    fun setHighPerformanceMode(value: Boolean) {
        highPerformanceMode.value = value
        if (value) {
            reduceAnimation.value = false
            reduceDynamicBlur.value = false
        }
        val editor = prefs.edit().putBoolean(KEY_HIGH_PERFORMANCE_MODE, value)
        if (value) {
            editor.putBoolean(KEY_REDUCE_ANIMATION, false)
            editor.putBoolean(KEY_REDUCE_BLUR, false)
        }
        editor.apply()
    }

    fun setPerformanceRefreshRate(value: Int) {
        val normalized = normalizePerformanceRefreshRate(value)
        performanceRefreshRate.value = normalized
        prefs.edit().putInt(KEY_PERFORMANCE_REFRESH_RATE, normalized).apply()
    }

    fun setLyricsBlur(value: Boolean) {
        lyricsBlur.value = value
        prefs.edit().putBoolean(KEY_LYRICS_BLUR, value).apply()
    }

    fun setLyricsOffsetMs(value: Int) {
        val normalized = value.coerceIn(MIN_LYRICS_OFFSET_MS, MAX_LYRICS_OFFSET_MS)
        if (lyricsOffsetMs.value == normalized) return
        lyricsOffsetMs.value = normalized
        prefs.edit().putInt(KEY_LYRICS_OFFSET_MS, normalized).apply()
    }

    /** Blank restores "follow the app language"; see [translationLanguage]. */
    fun setTranslationLanguage(value: String) {
        translationLanguage.value = value
        prefs.edit().putString(KEY_TRANSLATION_LANGUAGE, value).apply()
    }

    fun setSyncedLyrics(value: Boolean) {
        syncedLyrics.value = value
        prefs.edit().putBoolean(KEY_SYNCED_LYRICS, value).apply()
    }

    fun setLyricsPreview(value: Boolean) {
        lyricsPreview.value = value
        prefs.edit().putBoolean(KEY_LYRICS_PREVIEW, value).apply()
    }

    fun setAdaptiveTrackInfo(value: Boolean) {
        adaptiveTrackInfo.value = value
        prefs.edit().putBoolean(KEY_ADAPTIVE_TRACK_INFO, value).apply()
    }

    fun setLyricsSources(value: Set<LyricsSource>) {
        lyricsSources.value = value
        prefs.edit()
            .putString(KEY_LYRICS_SOURCES, value.joinToString(",") { it.name })
            // Everything that was on the list this choice was made from, so a
            // later build can tell a source the user turned off from one they
            // have never been shown. See [readLyricsSources].
            .putString(KEY_LYRICS_SOURCES_SEEN, LyricsSource.entries.joinToString(",") { it.name })
            .apply()
    }

    /**
     * Stored as a joined list of names rather than a string set: a name that
     * no longer exists — a source dropped in a later build — has to fall out
     * quietly, and the default when nothing has been saved is "all of them",
     * which a missing key and an empty set would otherwise be unable to tell
     * apart.
     *
     * A source *added* by an upgrade is enabled rather than left out. Absence
     * from a saved list is a decision only about the sources that list was
     * chosen from; a new one was never on it, so its absence says nothing, and
     * treating it as "off" would ship a source nobody could discover without
     * first going and looking for it. [KEY_LYRICS_SOURCES_SEEN] is what makes
     * the two cases distinguishable — before it existed, [LEGACY_SOURCES]
     * stands in as the list of everything there was to have an opinion about.
     */
    private fun readLyricsSources(): Set<LyricsSource> {
        val stored = prefs.getString(KEY_LYRICS_SOURCES, null)
            ?: return LyricsSource.entries.toSet()
        val chosen = stored.split(",").toSources()
        val seen = prefs.getString(KEY_LYRICS_SOURCES_SEEN, null)
            ?.split(",")?.toSources()
            ?: LEGACY_SOURCES
        return chosen + LyricsSource.entries.filter { it !in seen }
    }

    private fun List<String>.toSources(): Set<LyricsSource> =
        mapNotNull { name -> LyricsSource.entries.firstOrNull { it.name == name } }.toSet()

    /**
     * The sources that existed before [KEY_LYRICS_SOURCES_SEEN] was written.
     * Fixed forever: it describes what an old build could have saved, so it
     * does not grow when [LyricsSource] does.
     */
    private val LEGACY_SOURCES = setOf(
        LyricsSource.LYRICS_PLUS,
        LyricsSource.PAXSENIX,
        LyricsSource.BETTER_LYRICS,
        LyricsSource.SIMP_MUSIC,
        LyricsSource.KUGOU,
        LyricsSource.LRCLIB,
        LyricsSource.MUSIXMATCH,
        LyricsSource.GENIUS,
    )

    fun setLyricsSourceOrder(value: List<LyricsSource>) {
        lyricsSourceOrder.value = value
        prefs.edit().putString(KEY_LYRICS_SOURCE_ORDER, value.joinToString(",") { it.name }).apply()
    }

    /**
     * A named source dropped from the stored order — an upgrade reordered
     * since it was saved — falls out on read; one added since is appended, in
     * [LyricsSource]'s own declared order, so a fresh install and an upgraded
     * one agree on where a new source lands until the user says otherwise.
     */
    private fun readLyricsSourceOrder(): List<LyricsSource> {
        val stored = prefs.getString(KEY_LYRICS_SOURCE_ORDER, null)
            ?: return LyricsSource.entries
        val saved = stored.split(",")
            .mapNotNull { name -> LyricsSource.entries.firstOrNull { it.name == name } }
        return saved + LyricsSource.entries.filter { it !in saved }
    }

    fun setPrioritizeSyllableSync(value: Boolean) {
        prioritizeSyllableSync.value = value
        prefs.edit().putBoolean(KEY_PRIORITIZE_SYLLABLE_SYNC, value).apply()
    }

    fun setPaxSenixApiKey(value: String) {
        val normalized = com.music.raaga.data.lyrics.normalizePaxSenixApiKey(value)
        paxSenixApiKey.value = normalized
        putSecret(KEY_PAXSENIX_API_KEY, normalized)
        com.music.raaga.data.lyrics.PaxSenix.setApiKey(normalized)
    }

    /**
     * Puts the source list, its order and [prioritizeSyllableSync] back the
     * way a fresh install finds them. [syncedLyrics] itself is left alone —
     * this is "start over on *which* lyrics", not "turn lyrics off".
     */
    fun resetLyricsSourceSettings() {
        setLyricsSources(LyricsSource.entries.toSet())
        setLyricsSourceOrder(LyricsSource.entries)
        setPrioritizeSyllableSync(false)
    }

    fun setAnimatedCanvas(value: Boolean) {
        animatedCanvas.value = value
        prefs.edit().putBoolean(KEY_ANIMATED_CANVAS, value).apply()
    }

    fun setCanvasOverCellular(value: Boolean) {
        canvasOverCellular.value = value
        prefs.edit().putBoolean(KEY_CANVAS_OVER_CELLULAR, value).apply()
    }

    fun setSpotifyCanvasAutoHide(value: Boolean) {
        spotifyCanvasAutoHide.value = value
        prefs.edit().putBoolean(KEY_SPOTIFY_CANVAS_AUTO_HIDE, value).apply()
    }

    fun setPrioritizeSpotifyCanvas(value: Boolean) {
        prioritizeSpotifyCanvas.value = value
        prefs.edit().putBoolean(KEY_PRIORITIZE_SPOTIFY_CANVAS, value).apply()
    }

    fun setSpotifyCanvasEnabled(value: Boolean) {
        spotifyCanvasEnabled.value = value
        prefs.edit().putBoolean(KEY_SPOTIFY_CANVAS_ENABLED, value).apply()
    }

    fun setLockScreenCanvas(value: Boolean) {
        lockScreenCanvas.value = value
        prefs.edit().putBoolean(KEY_LOCK_SCREEN_CANVAS, value).apply()
    }

    fun setLockScreenArtTop(percent: Int) {
        val clamped = percent.coerceIn(5, 75)
        lockScreenArtTop.value = clamped
        prefs.edit().putInt(KEY_LOCK_SCREEN_ART_TOP, clamped).apply()
    }

    fun setLockScreenArt(value: Boolean) {
        lockScreenArt.value = value
        prefs.edit().putBoolean(KEY_LOCK_SCREEN_ART, value).apply()
    }

    fun setLockScreenCanvasWifiOnly(value: Boolean) {
        lockScreenCanvasWifiOnly.value = value
        prefs.edit().putBoolean(KEY_LOCK_SCREEN_CANVAS_WIFI_ONLY, value).apply()
    }

    fun setLockScreenCanvasBatterySaver(value: Boolean) {
        lockScreenCanvasBatterySaver.value = value
        prefs.edit().putBoolean(KEY_LOCK_SCREEN_CANVAS_BATTERY_SAVER, value).apply()
    }

    fun setLockScreenPlayer(value: Boolean) {
        lockScreenPlayer.value = value
        prefs.edit().putBoolean(KEY_LOCK_SCREEN_PLAYER, value).apply()
    }

    fun setLockScreenWhenPaused(value: Boolean) {
        lockScreenWhenPaused.value = value
        prefs.edit().putBoolean(KEY_LOCK_SCREEN_WHEN_PAUSED, value).apply()
    }

    fun setLockScreenLargeClock(value: Boolean) {
        lockScreenLargeClock.value = value
        prefs.edit().putBoolean(KEY_LOCK_SCREEN_LARGE_CLOCK, value).apply()
    }

    fun setLockScreenAnimatedArtwork(value: Boolean) {
        lockScreenAnimatedArtwork.value = value
        prefs.edit().putBoolean(KEY_LOCK_SCREEN_ANIMATED_ARTWORK, value).apply()
    }

    fun setLockScreenTallArtwork(value: Boolean) {
        lockScreenTallArtwork.value = value
        prefs.edit().putBoolean(KEY_LOCK_SCREEN_TALL_ARTWORK, value).apply()
    }

    fun setLockScreenVolumeBar(value: Boolean) {
        lockScreenVolumeBar.value = value
        prefs.edit().putBoolean(KEY_LOCK_SCREEN_VOLUME_BAR, value).apply()
    }

    fun setLockScreenQuickActions(value: Boolean) {
        lockScreenQuickActions.value = value
        prefs.edit().putBoolean(KEY_LOCK_SCREEN_QUICK_ACTIONS, value).apply()
    }

    fun setLockScreenKeepAwake(value: Boolean) {
        lockScreenKeepAwake.value = value
        prefs.edit().putBoolean(KEY_LOCK_SCREEN_KEEP_AWAKE, value).apply()
    }

    fun setFullBleedArtwork(value: Boolean) {
        fullBleedArtwork.value = value
        prefs.edit().putBoolean(KEY_FULL_BLEED_ARTWORK, value).apply()
    }

    fun setPlayerTheme(value: PlayerTheme) {
        playerTheme.value = value
        prefs.edit().putString(KEY_PLAYER_THEME, value.name).apply()
        val legacy = (value == PlayerTheme.LEGACY)
        legacyMeshGradient.value = legacy
        prefs.edit().putBoolean(KEY_LEGACY_MESH_GRADIENT, legacy).apply()
    }

    fun setLegacyMeshGradient(value: Boolean) {
        legacyMeshGradient.value = value
        prefs.edit().putBoolean(KEY_LEGACY_MESH_GRADIENT, value).apply()
        val theme = if (value) PlayerTheme.LEGACY else PlayerTheme.DEFAULT
        playerTheme.value = theme
        prefs.edit().putString(KEY_PLAYER_THEME, theme.name).apply()
    }

    fun setNowPlayingBlurStyle(value: NowPlayingBlurStyle) {
        nowPlayingBlurStyle.value = value
        prefs.edit().putString(KEY_NOW_PLAYING_BLUR_STYLE, value.key).apply()
        NowPlayingBlurDataStore.persistBlurStyle(value)
    }

    fun setLastPlayerScreen(value: LastPlayerScreen) {
        if (lastPlayerScreen.value == value) return
        lastPlayerScreen.value = value
        prefs.edit().putString(KEY_LAST_PLAYER_SCREEN, value.name).apply()
    }

    /** Clamped to [DEFAULT_CACHE_LIMIT_BYTES]..[MAX_CACHE_LIMIT_BYTES] — the floor is the default, not zero. */
    fun setAudioCacheLimitBytes(value: Long) {
        val clamped = value.coerceIn(DEFAULT_CACHE_LIMIT_BYTES, MAX_CACHE_LIMIT_BYTES)
        audioCacheLimitBytes.value = clamped
        prefs.edit().putLong(KEY_CACHE_LIMIT, clamped).apply()
    }

    fun setLastfmEnabled(value: Boolean) {
        lastfmEnabled.value = value
        prefs.edit().putBoolean(KEY_LASTFM_ENABLED, value).apply()
    }

    fun setLastfmUsername(value: String) {
        lastfmUsername.value = value
        prefs.edit().putString(KEY_LASTFM_USERNAME, value).apply()
    }

    fun setLastfmSessionKey(value: String) {
        lastfmSessionKey.value = value
        putSecret(KEY_LASTFM_SESSION_KEY, value)
        // Disconnecting is a sign-out: the listens waiting to be delivered
        // belong to the account that just left and must not be sent under the
        // next one, nor left on disk for it to find.
        if (value.isBlank()) com.music.raaga.data.scrobbling.ScrobbleRetry.clearLastFm()
    }

    fun setLastfmApiKey(value: String) {
        lastfmApiKey.value = value
        putSecret(KEY_LASTFM_API_KEY, value)
    }

    fun setLastfmSecret(value: String) {
        lastfmSecret.value = value
        putSecret(KEY_LASTFM_SECRET, value)
    }

    fun setLastfmEndpoint(value: String) {
        lastfmEndpoint.value = value
        prefs.edit().putString(KEY_LASTFM_ENDPOINT, value).apply()
    }

    fun setSpotifySpdcToken(value: String) {
        spotifySpdcToken.value = value
        putSecret(KEY_SPOTIFY_SPDC_TOKEN, value)
    }

    fun setSpotifyLikeSync(value: Boolean) {
        spotifyLikeSync.value = value
        prefs.edit().putBoolean(KEY_SPOTIFY_LIKE_SYNC, value).apply()
    }

    fun setHomeSections(order: List<String>, hidden: Set<String>) {
        homeSectionOrder.value = order
        homeHiddenSections.value = hidden
        prefs.edit()
            .putString(KEY_HOME_SECTION_ORDER, order.joinToString("\n"))
            .putString(KEY_HOME_HIDDEN_SECTIONS, hidden.joinToString("\n"))
            .apply()
    }

    fun setLastfmScrobbleEnabled(value: Boolean) {
        lastfmScrobbleEnabled.value = value
        if (!value) lastfmNowPlaying.value = false
        prefs.edit()
            .putBoolean(KEY_LASTFM_SCROBBLE_ENABLED, value)
            .putBoolean(KEY_LASTFM_NOW_PLAYING, if (value) lastfmNowPlaying.value else false)
            .apply()
    }

    fun setLastfmNowPlaying(value: Boolean) {
        if (!lastfmScrobbleEnabled.value && value) return
        lastfmNowPlaying.value = value
        prefs.edit().putBoolean(KEY_LASTFM_NOW_PLAYING, value).apply()
    }

    fun setOutputPcmMode(value: OutputPcmMode) {
        outputPcmMode.value = value
        prefs.edit().putString(KEY_OUTPUT_PCM_MODE, value.name).apply()
    }

    fun setPreferUsbDac(value: Boolean) {
        preferUsbDac.value = value
        prefs.edit().putBoolean(KEY_PREFER_USB_DAC, value).apply()
    }

    fun setUsbDirectAudio(value: Boolean) {
        usbDirectAudio.value = value
        prefs.edit().putBoolean(KEY_USB_DIRECT_AUDIO, value).apply()
    }

    fun setConvertForLimitedDac(value: Boolean) {
        convertForLimitedDac.value = value
        prefs.edit().putBoolean(KEY_CONVERT_FOR_LIMITED_DAC, value).apply()
    }

    fun setLoudnessNormalization(value: Boolean) {
        loudnessNormalization.value = value
        prefs.edit().putBoolean(KEY_LOUDNESS_NORMALIZATION, value).apply()
    }

    fun setLoudnessOffOnSpeaker(value: Boolean) {
        loudnessOffOnSpeaker.value = value
        prefs.edit().putBoolean(KEY_LOUDNESS_OFF_ON_SPEAKER, value).apply()
    }

    fun setBypassSystemEffectsOnUsb(value: Boolean) {
        bypassSystemEffectsOnUsb.value = value
        prefs.edit().putBoolean(KEY_BYPASS_SYSTEM_EFFECTS_ON_USB, value).apply()
    }

    fun setLoudnessTargetLufs(value: Float) {
        val clamped = value.coerceIn(MIN_LOUDNESS_TARGET_LUFS, MAX_LOUDNESS_TARGET_LUFS)
        loudnessTargetLufs.value = clamped
        prefs.edit().putFloat(KEY_LOUDNESS_TARGET_LUFS, clamped).apply()
    }

    fun setBitPerfectMode(value: BitPerfectMode) {
        bitPerfectMode.value = value
        prefs.edit().putString(KEY_BIT_PERFECT_MODE, value.name).apply()
    }

    fun setUsbAllowFixedVolume(value: Boolean) {
        usbAllowFixedVolume.value = value
        prefs.edit().putBoolean(KEY_USB_ALLOW_FIXED_VOLUME, value).apply()
    }

    fun setExportDownloads(value: Boolean) {
        exportDownloads.value = value
        prefs.edit().putBoolean(KEY_EXPORT_DOWNLOADS, value).apply()
    }

    fun setExportSyncedLyrics(value: Boolean) {
        exportSyncedLyrics.value = value
        prefs.edit().putBoolean(KEY_EXPORT_SYNCED_LYRICS, value).apply()
    }

    fun setExportArtwork(value: Boolean) {
        exportArtwork.value = value
        prefs.edit().putBoolean(KEY_EXPORT_ARTWORK, value).apply()
    }

    fun setLastfmPrimaryArtistOnly(value: Boolean) {
        lastfmPrimaryArtistOnly.value = value
        prefs.edit().putBoolean(KEY_LASTFM_PRIMARY_ARTIST_ONLY, value).apply()
    }

    fun setScrobbleMinDuration(value: Int) {
        scrobbleMinDuration.value = value
        prefs.edit().putInt(KEY_SCROBBLE_MIN_DURATION, value).apply()
    }

    fun setScrobbleDelayPercent(value: Float) {
        scrobbleDelayPercent.value = value
        prefs.edit().putFloat(KEY_SCROBBLE_DELAY_PERCENT, value).apply()
    }

    fun setScrobbleDelaySeconds(value: Int) {
        scrobbleDelaySeconds.value = value
        prefs.edit().putInt(KEY_SCROBBLE_DELAY_SECONDS, value).apply()
    }

    fun setListenBrainzEnabled(value: Boolean) {
        listenBrainzEnabled.value = value
        prefs.edit().putBoolean(KEY_LISTENBRAINZ_ENABLED, value).apply()
    }

    fun setListenBrainzToken(value: String) {
        listenBrainzToken.value = value
        putSecret(KEY_LISTENBRAINZ_TOKEN, value)
        if (value.isBlank()) com.music.raaga.data.scrobbling.ScrobbleRetry.clearListenBrainz()
    }

    fun setListenBrainzPrimaryArtistOnly(value: Boolean) {
        listenBrainzPrimaryArtistOnly.value = value
        prefs.edit().putBoolean(KEY_LISTENBRAINZ_PRIMARY_ARTIST_ONLY, value).apply()
    }

    /**
     * Signs out, once, a Discord login saved before the app identified as
     * Discord's web client.
     *
     * Those builds presented the web login's token as Discord's Android app,
     * and Discord revoked it at the first gateway connection. The saved token
     * is therefore dead, but the screens still showed the account as
     * connected, with no presence and nothing to say why. Dropping it shows
     * the sign-in instead. The WebView's Discord login goes too, so signing in
     * again starts clean rather than reading the revoked token back out of it.
     */
    private fun dropDiscordLoginFromAndroidIdentity() {
        if (authStore.discordToken.isNullOrEmpty() || authStore.discordTokenHasWebIdentity) return
        authStore.discordToken = null
        prefs.edit()
            .remove(KEY_DISCORD_USERNAME)
            .remove(KEY_DISCORD_NAME)
            .remove(KEY_DISCORD_AVATAR)
            .apply()
        // Posted: CookieManager loads the WebView provider, which is not
        // worth holding up launch for.
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            runCatching { com.music.raaga.auth.clearDiscordWebSession() }
        }
    }

    /** Writes through to the encrypted store; pass "" to disconnect. */
    fun setDiscordToken(value: String) {
        discordToken.value = value
        authStore.discordToken = value.ifEmpty { null }
    }

    fun setDiscordAccount(username: String, name: String, avatar: String?) {
        discordUsername.value = username
        discordName.value = name
        discordAvatar.value = avatar.orEmpty()
        prefs.edit()
            .putString(KEY_DISCORD_USERNAME, username)
            .putString(KEY_DISCORD_NAME, name)
            .putString(KEY_DISCORD_AVATAR, avatar.orEmpty())
            .apply()
    }

    fun setDiscordRpcEnabled(value: Boolean) {
        discordRpcEnabled.value = value
        prefs.edit().putBoolean(KEY_DISCORD_RPC_ENABLED, value).apply()
    }

    fun setDiscordUseDetails(value: Boolean) {
        discordUseDetails.value = value
        prefs.edit().putBoolean(KEY_DISCORD_USE_DETAILS, value).apply()
    }

    fun setDiscordShowAudioQuality(value: Boolean) {
        discordShowAudioQuality.value = value
        prefs.edit().putBoolean(KEY_DISCORD_SHOW_AUDIO_QUALITY, value).apply()
    }

    fun setDiscordAdvancedMode(value: Boolean) {
        discordAdvancedMode.value = value
        prefs.edit().putBoolean(KEY_DISCORD_ADVANCED_MODE, value).apply()
    }

    fun setDiscordStatus(value: String) {
        discordStatus.value = value
        prefs.edit().putString(KEY_DISCORD_STATUS, value).apply()
    }

    fun setDiscordActivityType(value: String) {
        discordActivityType.value = value
        prefs.edit().putString(KEY_DISCORD_ACTIVITY_TYPE, value).apply()
    }

    fun setDiscordActivityName(value: String) {
        discordActivityName.value = value
        prefs.edit().putString(KEY_DISCORD_ACTIVITY_NAME, value).apply()
    }

    fun setDiscordButton1Text(value: String) {
        discordButton1Text.value = value
        prefs.edit().putString(KEY_DISCORD_BUTTON_1_TEXT, value).apply()
    }

    fun setDiscordButton1Visible(value: Boolean) {
        discordButton1Visible.value = value
        prefs.edit().putBoolean(KEY_DISCORD_BUTTON_1_VISIBLE, value).apply()
    }

    fun setDiscordButton2Text(value: String) {
        discordButton2Text.value = value
        prefs.edit().putString(KEY_DISCORD_BUTTON_2_TEXT, value).apply()
    }

    fun setDiscordButton2Visible(value: Boolean) {
        discordButton2Visible.value = value
        prefs.edit().putBoolean(KEY_DISCORD_BUTTON_2_VISIBLE, value).apply()
    }

    fun setDiscordInfoDismissed(value: Boolean) {
        discordInfoDismissed.value = value
        prefs.edit().putBoolean(KEY_DISCORD_INFO_DISMISSED, value).apply()
    }

    fun setReplayGenres(value: Boolean) {
        replayGenres.value = value
        prefs.edit().putBoolean(KEY_REPLAY_GENRES, value).apply()
    }

    fun setFilterNonMusicAudio(value: Boolean) {
        filterNonMusicAudio.value = value
        prefs.edit().putBoolean(KEY_FILTER_NON_MUSIC_AUDIO, value).apply()
    }

    fun setLocalMusicSort(value: LocalMusicSort) {
        localMusicSort.value = value
        prefs.edit().putString(KEY_LOCAL_MUSIC_SORT, value.name).apply()
    }

    fun setDownloadedMusicSort(value: LocalMusicSort) {
        downloadedMusicSort.value = value
        prefs.edit().putString(KEY_DOWNLOADED_MUSIC_SORT, value.name).apply()
    }

    fun setLibrarySort(value: LibrarySort) {
        librarySort.value = value
        prefs.edit().putString(KEY_LIBRARY_SORT, value.name).apply()
    }

    fun setDetailSongSort(browseId: String, value: SongSort) {
        detailSongSorts.value = detailSongSorts.value + (browseId to value)
        prefs.edit().putString(
            KEY_DETAIL_SONG_SORTS,
            detailSongSorts.value.entries.joinToString(",") { (id, sort) -> "$id=${sort.name}" },
        ).apply()
    }

    fun setLocalMusicViewType(value: LibraryViewType) {
        localMusicViewType.value = value
        prefs.edit().putString(KEY_LOCAL_MUSIC_VIEW_TYPE, value.name).apply()
    }

    fun setDownloadedMusicViewType(value: LibraryViewType) {
        downloadedMusicViewType.value = value
        prefs.edit().putString(KEY_DOWNLOADED_MUSIC_VIEW_TYPE, value.name).apply()
    }

    fun setHomeRecentsViewType(value: LibraryViewType) {
        homeRecentsViewType.value = value
        prefs.edit().putString(KEY_HOME_RECENTS_VIEW_TYPE, value.name).apply()
    }

    fun setPlaylistsViewType(value: LibraryViewType) {
        playlistsViewType.value = value
        prefs.edit().putString(KEY_PLAYLISTS_VIEW_TYPE, value.name).apply()
    }

    fun setDownloadFolderUri(value: String) {
        downloadFolderUri.value = value
        prefs.edit().putString(KEY_DOWNLOAD_FOLDER_URI, value).apply()
    }

    fun setLocalMusicFolderUri(value: String) {
        localMusicFolderUri.value = value
        prefs.edit().putString(KEY_LOCAL_MUSIC_FOLDER_URI, value).apply()
    }

    fun setWebDavUrl(value: String) {
        val normalized = value.trim().trimEnd('/')
        webdavUrl.value = normalized
        prefs.edit().putString(KEY_WEBDAV_URL, normalized).apply()
        publishWebDavAuth()
    }

    fun setWebDavUsername(value: String) {
        val normalized = value.trim()
        webdavUsername.value = normalized
        prefs.edit().putString(KEY_WEBDAV_USERNAME, normalized).apply()
        publishWebDavAuth()
    }

    /** Writes through to the encrypted store; pass "" to forget. */
    fun setWebDavPassword(value: String) {
        webdavPassword.value = value
        authStore.webdavPassword = value.ifEmpty { null }
        publishWebDavAuth()
    }

    fun clearWebDav() {
        setWebDavUrl("")
        setWebDavUsername("")
        setWebDavPassword("")
    }

    fun setSmbHost(value: String) {
        val normalized = value.trim()
        smbHost.value = normalized
        prefs.edit().putString(KEY_SMB_HOST, normalized).apply()
        publishSmbAuth()
    }

    fun setSmbShare(value: String) {
        val normalized = value.trim().trim('/')
        smbShare.value = normalized
        prefs.edit().putString(KEY_SMB_SHARE, normalized).apply()
        publishSmbAuth()
    }

    fun setSmbBasePath(value: String) {
        val normalized = value.trim().trim('/')
        smbBasePath.value = normalized
        prefs.edit().putString(KEY_SMB_BASE_PATH, normalized).apply()
        publishSmbAuth()
    }

    fun setSmbUsername(value: String) {
        val normalized = value.trim()
        smbUsername.value = normalized
        prefs.edit().putString(KEY_SMB_USERNAME, normalized).apply()
        publishSmbAuth()
    }

    /** Writes through to the encrypted store; pass "" to forget. */
    fun setSmbPassword(value: String) {
        smbPassword.value = value
        authStore.smbPassword = value.ifEmpty { null }
        publishSmbAuth()
    }

    fun clearSmb() {
        setSmbHost("")
        setSmbShare("")
        setSmbBasePath("")
        setSmbUsername("")
        setSmbPassword("")
    }

    private fun publishSmbAuth() {
        if (!this::prefs.isInitialized || !this::authStore.isInitialized) return
        com.music.raaga.data.smb.SmbAuth.update(
            smbHost.value,
            smbShare.value,
            smbBasePath.value,
            smbUsername.value,
            smbPassword.value,
        )
    }

    private fun publishWebDavAuth() {
        if (!this::prefs.isInitialized || !this::authStore.isInitialized) return
        com.music.raaga.data.webdav.WebDavAuth.update(
            webdavUrl.value,
            webdavUsername.value,
            webdavPassword.value,
        )
    }

    private fun readLocalMusicSort(key: String): LocalMusicSort =
        prefs.getString(key, null)
            ?.let { saved -> LocalMusicSort.entries.firstOrNull { it.name == saved } }
            ?: LocalMusicSort.TITLE_ASC

    private fun readLibraryViewType(key: String, default: LibraryViewType = LibraryViewType.LIST): LibraryViewType =
        prefs.getString(key, null)
            ?.let { saved -> LibraryViewType.entries.firstOrNull { it.name == saved } }
            ?: default

    /**
     * Pins or unpins [browseId], returning whether it is pinned afterwards.
     *
     * Pinning past [MAX_PINNED_PLAYLISTS] is refused rather than evicting the
     * oldest pin: a silent swap would mean a playlist someone pinned on purpose
     * disappears from the row without them ever having touched it, the moment
     * they pin a sixth. Unpinning always succeeds.
     */
    fun isPlaylistPinned(browseId: String?): Boolean = playlistPins.isPinned(browseId)

    fun togglePinnedPlaylist(browseId: String): Boolean = playlistPins.toggleDirect(browseId)

    fun isAlbumPinned(browseId: String?): Boolean =
        !browseId.isNullOrBlank() && browseId in pinnedAlbums.value

    /** Pins or unpins an album up to [MAX_PINNED_ALBUMS], returning whether it is pinned afterwards. */
    fun togglePinnedAlbum(browseId: String): Boolean {
        val current = pinnedAlbums.value
        val updated = when {
            browseId in current -> current - browseId
            current.size >= MAX_PINNED_ALBUMS -> return false
            else -> current + browseId
        }
        pinnedAlbums.value = updated
        prefs.edit().putString(KEY_PINNED_ALBUMS, updated.joinToString(",")).apply()
        appContext?.let { com.music.raaga.widget.MediaWidgetDashboard.refresh(it) }
        return browseId in updated
    }

    /**
     * Moves [browseId] to the front of [recentlyPlayedReleases]. Called for
     * every track of a release as it plays, so an unchanged front short-circuits.
     */
    fun noteReleasePlayed(browseId: String) {
        val current = recentlyPlayedReleases.value
        val updated = RecentReleases.played(current, browseId)
        if (updated == current) return
        recentlyPlayedReleases.value = updated
        prefs.edit().putString(KEY_RECENTLY_PLAYED_RELEASES, updated.joinToString(",")).apply()
    }

    private fun readRecentlyPlayedReleases(): List<String> =
        prefs.getString(KEY_RECENTLY_PLAYED_RELEASES, null)
            ?.split(",")
            ?.filter { it.isNotBlank() }
            .orEmpty()

    private fun readDetailSongSorts(): Map<String, SongSort> =
        prefs.getString(KEY_DETAIL_SONG_SORTS, null)
            ?.split(",")
            ?.mapNotNull { entry ->
                val id = entry.substringBefore('=', "")
                val sort = SongSort.entries.firstOrNull { it.name == entry.substringAfter('=', "") }
                if (id.isBlank() || sort == null) null else id to sort
            }
            ?.toMap()
            ?: emptyMap()

    private fun readPinned(key: String): List<String> {
        val stored = prefs.getString(key, null) ?: return emptyList()
        return stored.split(",").filter { it.isNotBlank() }
    }

    /** Forgets the account: token and cached profile. */
    private fun readLibraryCategories(): List<String> {
        val stored = prefs.getString(KEY_LIBRARY_CATEGORIES, null) ?: return DEFAULT_LIBRARY_CATEGORIES
        var list = stored.split(",").filter { it.isNotBlank() && it != "MADE_FOR_YOU" }.map { if (it == "GENRES") "REPLAY" else it }
        if ("LOCAL_MUSIC" !in list) {
            val downloadedIdx = list.indexOf("DOWNLOADED")
            list = if (downloadedIdx >= 0) {
                list.take(downloadedIdx + 1) + "LOCAL_MUSIC" + list.drop(downloadedIdx + 1)
            } else {
                list + "LOCAL_MUSIC"
            }
        }
        if ("IMPORT_AND_SOURCES" !in list) {
            val replayIdx = list.indexOf("REPLAY")
            list = if (replayIdx >= 0) {
                list.take(replayIdx) + "IMPORT_AND_SOURCES" + list.drop(replayIdx)
            } else {
                list + "IMPORT_AND_SOURCES"
            }
        }
        return if (list.isEmpty()) DEFAULT_LIBRARY_CATEGORIES else list
    }

    private fun readHiddenLibraryCategories(): Set<String> {
        val stored = prefs.getString(KEY_HIDDEN_LIBRARY_CATEGORIES, null) ?: return emptySet()
        return stored.split(",").filter { it.isNotBlank() && it != "MADE_FOR_YOU" }.map { if (it == "GENRES") "REPLAY" else it }.toSet()
    }

    private fun readPlaylistFolderEntries(): List<String> {
        val stored = prefs.getString(KEY_PLAYLIST_FOLDERS, null) ?: return emptyList()
        return stored.split(";;;").filter { it.isNotBlank() }
    }

    fun setLibraryCategories(order: List<String>) {
        libraryCategories.value = order
        prefs.edit().putString(KEY_LIBRARY_CATEGORIES, order.joinToString(",")).apply()
    }

    fun toggleLibraryCategory(id: String, visible: Boolean) {
        val current = hiddenLibraryCategories.value.toMutableSet()
        if (visible) current.remove(id) else current.add(id)
        hiddenLibraryCategories.value = current
        prefs.edit().putString(KEY_HIDDEN_LIBRARY_CATEGORIES, current.joinToString(",")).apply()
    }

    fun setCategoryHidden(id: String, hidden: Boolean) {
        toggleLibraryCategory(id, !hidden)
    }

    fun setLibraryPlaylistSort(sort: String) {
        libraryPlaylistSort.value = sort
        prefs.edit().putString(KEY_LIBRARY_PLAYLIST_SORT, sort).apply()
    }

    fun setLibraryArtistSort(sort: String) {
        libraryArtistSort.value = sort
        prefs.edit().putString(KEY_LIBRARY_ARTIST_SORT, sort).apply()
    }

    fun setLibraryAlbumSort(sort: String) {
        libraryAlbumSort.value = sort
        prefs.edit().putString(KEY_LIBRARY_ALBUM_SORT, sort).apply()
    }

    fun setLibrarySongSort(sort: String) {
        librarySongSort.value = sort
        prefs.edit().putString(KEY_LIBRARY_SONG_SORT, sort).apply()
    }

    fun savePlaylistFolder(id: String, name: String, playlistIds: List<String>) {
        val entry = "$id:::$name:::${playlistIds.joinToString(",")}"
        val updated = playlistFolderEntries.value.filterNot { it.startsWith("$id:::") } + entry
        playlistFolderEntries.value = updated
        prefs.edit().putString(KEY_PLAYLIST_FOLDERS, updated.joinToString(";;;")).apply()
    }

    fun deletePlaylistFolder(id: String) {
        val updated = playlistFolderEntries.value.filterNot { it.startsWith("$id:::") }
        playlistFolderEntries.value = updated
        prefs.edit().putString(KEY_PLAYLIST_FOLDERS, updated.joinToString(";;;")).apply()
    }

    fun pinPlaylist(browseId: String) {
        if (!isPlaylistPinned(browseId)) togglePinnedPlaylist(browseId)
    }

    fun unpinPlaylist(browseId: String) {
        if (isPlaylistPinned(browseId)) togglePinnedPlaylist(browseId)
    }

    fun isArtistPinned(artistKey: String?): Boolean {
        if (artistKey.isNullOrBlank()) return false
        return pinnedArtists.value.contains(artistKey)
    }

    fun togglePinnedArtist(artistKey: String): Boolean {
        val current = pinnedArtists.value
        val existing = current.firstOrNull { it == artistKey }
        val updated = when {
            existing != null -> current - existing
            current.size >= MAX_PINNED_ARTISTS -> return false
            else -> current + artistKey
        }
        pinnedArtists.value = updated
        prefs.edit().putString(KEY_PINNED_ARTISTS, updated.joinToString(",")).apply()
        return existing == null
    }

    fun pinArtist(artistKey: String) {
        if (!isArtistPinned(artistKey)) togglePinnedArtist(artistKey)
    }

    fun unpinArtist(artistKey: String) {
        if (isArtistPinned(artistKey)) togglePinnedArtist(artistKey)
    }

    private fun readPinnedArtists(): List<String> {
        val stored = prefs.getString(KEY_PINNED_ARTISTS, null) ?: return emptyList()
        return stored.split(",").filter { it.isNotBlank() }
    }

    fun addPlaylistToFolder(folderName: String, playlistId: String) {
        val existing = playlistFolderEntries.value.firstOrNull { it.contains(":::$folderName:::") }
        val id = existing?.substringBefore(":::") ?: java.util.UUID.randomUUID().toString()
        val currentPlaylists = existing?.substringAfterLast(":::")?.split(",")?.filter { it.isNotBlank() }.orEmpty()
        val updated = if (playlistId.isNotBlank()) (currentPlaylists + playlistId).distinct() else currentPlaylists
        savePlaylistFolder(id, folderName, updated)
    }

    fun clearDiscordAccount() {
        setDiscordToken("")
        setDiscordAccount("", "", null)
    }

    // ── Backup ──────────────────────────────────────────────────────────────

    fun setSmartBackupEnabled(enabled: Boolean) {
        smartBackupEnabled.value = enabled
        prefs.edit().putBoolean(KEY_SMART_BACKUP_ENABLED, enabled).apply()
    }

    fun setBackupFrequency(freq: BackupFrequency) {
        backupFrequency.value = freq
        prefs.edit().putLong(KEY_BACKUP_FREQUENCY, freq.hours).apply()
    }

    fun setBackupDestLocal(enabled: Boolean) {
        backupDestLocal.value = enabled
        prefs.edit().putBoolean(KEY_BACKUP_DEST_LOCAL, enabled).apply()
    }

    fun setBackupDestDrive(enabled: Boolean) {
        backupDestDrive.value = enabled
        prefs.edit().putBoolean(KEY_BACKUP_DEST_DRIVE, enabled).apply()
    }

    fun setBackupRetention(retention: BackupRetentionPeriod) {
        backupRetention.value = retention
        prefs.edit().putInt(KEY_BACKUP_RETENTION, retention.days).apply()
    }

    fun setBackupMinKeep(count: Int) {
        val clamped = count.coerceIn(1, 50)
        backupMinKeep.value = clamped
        prefs.edit().putInt(KEY_BACKUP_MIN_KEEP, clamped).apply()
    }

    fun setLastBackupRecord(timestamp: Long, info: String) {
        lastBackupTime.value = timestamp
        lastBackupInfo.value = info
        prefs.edit()
            .putLong(KEY_LAST_BACKUP_TIME, timestamp)
            .putString(KEY_LAST_BACKUP_INFO, info)
            .apply()
    }

    /**
     * Every stored preference, for an export.
     *
     * Read off the preference file wholesale rather than assembled from the
     * flows above, so a setting added in a later build is in the backup the day
     * it is added instead of the day somebody remembers to list it here. What is
     * *left out* is therefore the part worth stating explicitly, and it is
     * [SECRETS]: an export is a file the user is about to put in Drive or a
     * chat, and a scrobbler session key or an API secret in it is a credential
     * that has left the device in plain text. Signing back in after a restore is
     * a minute; a leaked session key is not recoverable at all.
     *
     * The Discord token is not here for the same reason and one more: it never
     * reaches this file. It lives in the encrypted store — see [AuthStore] — and
     * so does the YouTube cookie, which means neither can be exported by
     * accident.
     */
    fun exportPrefs(): Map<String, Any?> {
        if (!this::prefs.isInitialized) return emptyMap()
        return prefs.all.filterKeys { it !in SECRETS && it !in DEVICE_LOCAL }
    }

    /**
     * Replaces the preference file with [values] and re-reads it.
     *
     * A replace, not a merge: a partial restore leaves a device holding half of
     * one configuration and half of another, which is the one outcome nobody
     * asked for. Keys in [SECRETS] survive untouched — they were never in the
     * file being restored from, and clearing them would sign the user out of
     * services the backup has nothing to say about.
     */
    fun importPrefs(values: Map<String, Any?>) {
        if (!this::prefs.isInitialized) return
        val kept = prefs.all.filterKeys { it in SECRETS || it in DEVICE_LOCAL }
        prefs.edit().apply {
            clear()
            val incoming = values.filterKeys { it !in SECRETS && it !in DEVICE_LOCAL }
            (kept + incoming).forEach { (key, value) ->
                when (value) {
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Float -> putFloat(key, value)
                    is String -> putString(key, value)
                    is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
                    else -> Unit
                }
            }
        }.apply()
        reload()
    }

    /**
     * Preferences an export must not carry — credentials, not configuration.
     * See [exportPrefs].
     */
    private val SECRETS = setOf(
        KEY_LASTFM_SESSION_KEY,
        KEY_LASTFM_API_KEY,
        KEY_LASTFM_SECRET,
        KEY_LISTENBRAINZ_TOKEN,
        KEY_RESONANCE_API_KEY,
        KEY_PROXY_PASSWORD,
        KEY_SPOTIFY_SPDC_TOKEN,
        KEY_PAXSENIX_API_KEY,
    )

    /**
     * Preferences that describe *this device* rather than this configuration,
     * and so are neither exported nor overwritten by an import.
     *
     * [Downloads][com.music.raaga.download.Downloads] keeps its record of
     * what is saved in this same preference file, and that record is a list of
     * files on this phone's storage. Carrying it into a backup would restore a
     * folder full of tracks that are not here; clearing it on import would leave
     * the files on disk with nothing pointing at them, which is worse — the
     * Downloads page would read as empty while the space stayed used.
     */
    private val DEVICE_LOCAL = setOf(
        "downloaded_tracks",
        "downloaded_tracks_metadata",
        "downloaded_collections",
        KEY_DOWNLOAD_FOLDER_URI,
        KEY_LOCAL_MUSIC_FOLDER_URI,
        KEY_LAST_VERSION_CODE,
        KEY_SMART_BACKUP_ENABLED,
        KEY_BACKUP_FREQUENCY,
        KEY_BACKUP_DEST_LOCAL,
        KEY_BACKUP_DEST_DRIVE,
        KEY_BACKUP_RETENTION,
        KEY_BACKUP_MIN_KEEP,
        KEY_LAST_BACKUP_TIME,
        KEY_LAST_BACKUP_INFO,
    )

    const val DEFAULT_CACHE_LIMIT_BYTES = 512L * 1024 * 1024
    const val MAX_CACHE_LIMIT_BYTES = 50L * 1024 * 1024 * 1024

    const val MIN_LYRICS_OFFSET_MS = -5_000
    const val MAX_LYRICS_OFFSET_MS = 5_000

    const val DEFAULT_UPGRADE_LENGTH_SLACK_SECONDS = 3
    const val MIN_UPGRADE_LENGTH_SLACK_SECONDS = 0
    const val MAX_UPGRADE_LENGTH_SLACK_SECONDS = 10

    private const val DEFAULT_PERFORMANCE_REFRESH_RATE = 120

    private fun normalizePerformanceRefreshRate(value: Int): Int =
        value.takeIf { it in 50..240 } ?: DEFAULT_PERFORMANCE_REFRESH_RATE

    private const val KEY_SMART_BACKUP_ENABLED = "smart_backup_enabled"
    private const val KEY_BACKUP_FREQUENCY = "smart_backup_frequency"
    private const val KEY_BACKUP_DEST_LOCAL = "smart_backup_dest_local"
    private const val KEY_BACKUP_DEST_DRIVE = "smart_backup_dest_drive"
    private const val KEY_BACKUP_RETENTION = "smart_backup_retention"
    private const val KEY_BACKUP_MIN_KEEP = "smart_backup_min_keep"
    private const val KEY_LAST_BACKUP_TIME = "smart_backup_last_time"
    private const val KEY_LAST_BACKUP_INFO = "smart_backup_last_info"

    private const val KEY_QUALITY_LEGACY = "audio_quality"
    private const val KEY_QUALITY_WIFI = "audio_quality_wifi"
    private const val KEY_QUALITY_CELLULAR = "audio_quality_cellular"
    private const val KEY_UPGRADE_LENGTH_SLACK_SECONDS = "upgrade_length_slack_seconds"
    private const val KEY_QUALITY_DOWNLOAD = "audio_quality_download"
    private const val KEY_WIFI_ONLY_DOWNLOADS = "wifi_only_downloads"
    private const val KEY_EXPORT_DOWNLOADS = "export_downloads"
    private const val KEY_EXPORT_SYNCED_LYRICS = "export_synced_lyrics"
    private const val KEY_EXPORT_ARTWORK = "export_artwork"
    private const val KEY_AUTO_DOWNLOAD_PLAYLISTS = "auto_download_playlists"
    private const val KEY_KEEP_PLAYLISTS_UPDATED = "keep_playlists_updated"
    private const val KEY_DOWNLOAD_LIKED_SONGS = "download_liked_songs"
    private const val KEY_LOSSLESS = "lossless_audio"
    private const val KEY_CROSSFADE = "crossfade_seconds"
    private const val KEY_CROSSFADE_MODE = "crossfade_mode"
    private const val KEY_SMART_FADE = "smart_fade_enabled"
    private const val KEY_AUTOMIX_SAME_ALBUM = "automix_same_album"
    private const val KEY_AUTOMIX_ART_TRANSITION = "raaga_automix_art_transition"
    private const val KEY_AUTOMIX_MINI_ART_TRANSITION = "raaga_automix_mini_art_transition"
    private const val KEY_LYRICS_CARD_LOGO = "raaga_lyrics_card_logo"
    private const val KEY_SHOW_BEST_PART = "raaga_show_best_part"
    private const val KEY_AUTOMIX_PERFORMANCE_MODE = "automix_performance_mode"
    private const val KEY_SKIP_SILENCE = "skip_silence"
    private const val KEY_OUTPUT_PCM_MODE = "output_pcm_mode"
    private const val KEY_PREFER_USB_DAC = "prefer_usb_dac"
    private const val KEY_USB_DIRECT_AUDIO = "usb_direct_audio"
    private const val KEY_CONVERT_FOR_LIMITED_DAC = "convert_for_limited_dac"
    const val DEFAULT_LOUDNESS_TARGET_LUFS = -14f
    const val APPLE_SOUND_CHECK_TARGET_LUFS = -16f
    const val MIN_LOUDNESS_TARGET_LUFS = -23f
    const val MAX_LOUDNESS_TARGET_LUFS = -9f

    private const val KEY_LOUDNESS_NORMALIZATION = "loudness_normalization"
    private const val KEY_LOUDNESS_TARGET_LUFS = "loudness_target_lufs"
    private const val KEY_BIT_PERFECT_MODE = "bit_perfect_mode"
    private const val KEY_USB_ALLOW_FIXED_VOLUME = "usb_allow_fixed_volume"
    private const val KEY_LOUDNESS_OFF_ON_SPEAKER = "loudness_off_on_speaker"
    private const val KEY_BYPASS_SYSTEM_EFFECTS_ON_USB = "bypass_system_effects_on_usb"
    private const val KEY_ONBOARDING_COMPLETE = "onboarding_complete"
    private const val KEY_HIDE_STATUS_BAR_IN_PLAYER = "hide_status_bar_in_player"
    private const val KEY_SHOW_QUEUE_HISTORY = "show_queue_history"
    private const val KEY_SIGNATURE_API_ENABLED = "signature_api_enabled"
    private const val KEY_AUTO_UPDATE_WIFI = "auto_update_wifi"
    private const val KEY_AUTO_UPDATE_CELLULAR = "auto_update_cellular"
    private const val KEY_AUTO_UPDATE_ENABLED = "auto_update_enabled"
    private const val KEY_AUTO_UPDATE_WIFI_ONLY = "auto_update_wifi_only" 
    private const val KEY_SHOW_CACHE_FOLDER = "show_cache_folder"
    private const val KEY_DOLBY_ATMOS = "dolby_atmos"
    private const val KEY_SPATIAL_AUDIO = "spatial_audio"
    private const val KEY_AUTO_PLAY_RECOGNIZED_SONG = "auto_play_recognized_song"
    private const val KEY_EQ_ENABLED = "equalizer_enabled"
    private const val KEY_EQ_MODE = "equalizer_mode"
    private const val KEY_EQ_TONE_X = "equalizer_tone_x"
    private const val KEY_EQ_TONE_Y = "equalizer_tone_y"
    private const val KEY_EQ_FOCUSED = "equalizer_focused"
    private const val KEY_EQ_BALANCE = "equalizer_balance"
    private const val KEY_EQ_BANDS = "equalizer_bands"
    private const val KEY_REVERB_ENABLED = "reverb_enabled"
    private const val KEY_REVERB = "reverb"
    private const val KEY_SPEED = "playback_speed"
    private const val KEY_THEME = "theme_mode"
    private const val KEY_APP_FONT = "app_font"
    private const val KEY_LAST_SELECTED_TAB = "last_selected_tab"
    private const val KEY_AUTOPLAY = "autoplay"
    private const val KEY_AUTO_PLAY_BLUETOOTH = "auto_play_bluetooth_connection"
    private const val KEY_HAPTIC_FEEDBACK_ENABLED = "haptic_feedback_enabled"
    private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
    private const val KEY_HIDE_PLAYER_HANDLE = "hide_player_handle"
    private const val KEY_DISABLE_ARTIST_VIDEO = "disable_artist_video"
    private const val KEY_PORTRAIT_COVER_ART = "portrait_cover_art"
    private const val KEY_HOME_SPEED_DIAL = "home_speed_dial"
    private const val KEY_HIDE_HOME_CHIPS = "hide_home_chips"
    private const val KEY_PROXY_ENABLED = "proxy_enabled"
    private const val KEY_PROXY_PROTOCOL = "proxy_protocol"
    private const val KEY_PROXY_HOST = "proxy_host"
    private const val KEY_PROXY_PORT = "proxy_port"
    private const val KEY_PROXY_USERNAME = "proxy_username"
    private const val KEY_PROXY_PASSWORD = "proxy_password"
    private const val KEY_RESONANCE_ENABLED = "resonance_enabled"
    private const val KEY_RESONANCE_SERVER = "resonance_server"
    private const val KEY_RESONANCE_USERNAME = "resonance_username"
    private const val KEY_RESONANCE_API_KEY = "resonance_api_key"
    private const val KEY_RESONANCE_PRIMARY_ARTIST_ONLY = "resonance_primary_artist_only"

    fun setAutoPlayOnBluetoothConnection(enabled: Boolean) {
        autoPlayOnBluetoothConnection.value = enabled
        prefs.edit().putBoolean(KEY_AUTO_PLAY_BLUETOOTH, enabled).apply()
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        hapticFeedbackEnabled.value = enabled
        prefs.edit().putBoolean(KEY_HAPTIC_FEEDBACK_ENABLED, enabled).apply()
    }

    fun setKeepScreenOn(enabled: Boolean) {
        keepScreenOn.value = enabled
        prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, enabled).apply()
    }

    fun setHidePlayerHandle(enabled: Boolean) {
        hidePlayerHandle.value = enabled
        prefs.edit().putBoolean(KEY_HIDE_PLAYER_HANDLE, enabled).apply()
    }

    fun setDisableArtistVideo(enabled: Boolean) {
        disableArtistVideo.value = enabled
        prefs.edit().putBoolean(KEY_DISABLE_ARTIST_VIDEO, enabled).apply()
    }

    fun setPortraitCoverArt(enabled: Boolean) {
        portraitCoverArt.value = enabled
        prefs.edit().putBoolean(KEY_PORTRAIT_COVER_ART, enabled).apply()
    }

    fun setHomeSpeedDial(enabled: Boolean) {
        homeSpeedDial.value = enabled
        prefs.edit().putBoolean(KEY_HOME_SPEED_DIAL, enabled).apply()
    }

    fun setHideHomeChips(hidden: Boolean) {
        hideHomeChips.value = hidden
        prefs.edit().putBoolean(KEY_HIDE_HOME_CHIPS, hidden).apply()
    }

    fun setProxyConfig(config: ProxyConfig) {
        val normalized = config.normalized()
        proxyEnabled.value = normalized.enabled
        proxyProtocol.value = normalized.protocol
        proxyHost.value = normalized.host
        proxyPort.value = normalized.port
        proxyUsername.value = normalized.username
        proxyPassword.value = normalized.password
        prefs.edit()
            .putBoolean(KEY_PROXY_ENABLED, normalized.enabled)
            .putString(KEY_PROXY_PROTOCOL, normalized.protocol.name)
            .putString(KEY_PROXY_HOST, normalized.host)
            .putInt(KEY_PROXY_PORT, normalized.port)
            .putString(KEY_PROXY_USERNAME, normalized.username)
            .apply()
        putSecret(KEY_PROXY_PASSWORD, normalized.password)
        if (ProxyRouter.setGlobal(normalized)) Http.evictConnections()
    }

    fun setResonanceEnabled(enabled: Boolean) {
        resonanceEnabled.value = enabled
        prefs.edit().putBoolean(KEY_RESONANCE_ENABLED, enabled).apply()
    }

    fun setResonanceConfig(server: String, username: String, apiKey: String) {
        val cleanServer = com.music.raaga.data.scrobbling.ResonanceManager.normalizeServer(server)
        val cleanUser = username.trim()
        resonanceServer.value = cleanServer
        resonanceUsername.value = cleanUser
        resonanceApiKey.value = apiKey
        prefs.edit()
            .putString(KEY_RESONANCE_SERVER, cleanServer)
            .putString(KEY_RESONANCE_USERNAME, cleanUser)
            .apply()
        putSecret(KEY_RESONANCE_API_KEY, apiKey)
    }

    fun setResonancePrimaryArtistOnly(enabled: Boolean) {
        resonancePrimaryArtistOnly.value = enabled
        prefs.edit().putBoolean(KEY_RESONANCE_PRIMARY_ARTIST_ONLY, enabled).apply()
    }
    private const val KEY_SHUFFLE_ENABLED = "shuffle_enabled"
    private const val KEY_REPEAT_MODE = "repeat_mode"
    private const val KEY_NERD_STATS = "show_nerd_stats"
    private const val KEY_LISTEN_TOGETHER_BUTTON = "show_listen_together_button"
    private const val KEY_CACHE_LIMIT = "audio_cache_limit_bytes"
    private const val KEY_REDUCE_ANIMATION = "reduce_animation"
    private const val KEY_HIGH_PERFORMANCE_MODE = "high_performance_mode"
    private const val KEY_PERFORMANCE_REFRESH_RATE = "performance_refresh_rate"
    private const val KEY_STOP_ON_TASK_REMOVED = "stop_on_task_removed"
    private const val KEY_HIDE_VOLUME_BAR = "hide_volume_bar"
    private const val KEY_HIDE_SONG_STATUS = "hide_song_status"
    private const val KEY_SWIPE_TO_PLAY_NEXT = "swipe_to_play_next"
    private const val KEY_USE_STAR_FAVORITE = "use_star_favorite"
    private const val KEY_DONT_REPEAT_SUGGESTIONS = "dont_repeat_suggestions"
    private const val KEY_BLOCKED_ARTISTS = "blocked_artists"
    private const val KEY_HIDE_AI_SONGS = "hide_ai_songs"
    private const val KEY_PREFER_MUSIC_ONLY = "prefer_music_only"
    private const val KEY_SMART_VERSION_ALIGNMENT = "smart_version_alignment"
    private const val KEY_REDUCE_BLUR = "reduce_dynamic_blur"
    private const val KEY_DISABLE_BLEND_EFFECTS = "disable_blend_effects"
    private const val KEY_LIQUID_GLASS = "liquid_glass"
    private const val KEY_LIQUID_GLASS_MODE = "liquid_glass_mode"
    private const val KEY_COMPACT_NAV_ICONS_ONLY = "compact_nav_icons_only"
    private const val KEY_SHOW_TAB_EXPLORE = "show_tab_explore"
    private const val KEY_SHOW_TAB_RADIO = "show_tab_radio"
    private const val KEY_SHOW_TAB_LIBRARY = "show_tab_library"
    private const val KEY_SHOW_HOME_RECENTS = "show_home_recents"
    private const val KEY_SHOW_HOME_VIDEOS = "show_home_videos"
    private const val KEY_SHOW_HOME_TOP_PICKS = "show_home_top_picks"
    private const val KEY_SHOW_HOME_MOODS = "show_home_moods"
    private const val KEY_SQUARE_VIDEO_THUMBNAILS = "square_video_thumbnails"
    private const val KEY_RELEASE_HARDWARE_ON_PAUSE = "release_hardware_on_pause"
    private const val KEY_PEAK_LIMITER_ENABLED = "peak_limiter_enabled"
    private const val KEY_DIRECT_SOURCE_STREAM = "direct_source_stream"
    private const val KEY_YOUTUBE_PREMIUM_AUDIO = "youtube_premium_audio"
    private const val KEY_STRICT_TRACK_MATCHING = "strict_track_matching"
    private const val KEY_ADDON_QUALITY_PREFERENCES = "addon_quality_preferences"
    private const val KEY_RAAGA_CONNECT_AUTO_DISCOVERY = "raaga_connect_auto_discovery"
    private const val KEY_LYRICS_BLUR = "lyrics_blur"
    private const val KEY_LYRICS_OFFSET_MS = "lyrics_offset_ms"
    private const val KEY_TRANSLATION_LANGUAGE = "translation_language"
    private const val KEY_ANIMATED_CANVAS = "animated_canvas"
    private const val KEY_CANVAS_OVER_CELLULAR = "canvas_over_cellular"
    private const val KEY_SPOTIFY_CANVAS_AUTO_HIDE = "spotify_canvas_auto_hide"
    private const val KEY_PRIORITIZE_SPOTIFY_CANVAS = "prioritize_spotify_canvas"
    private const val KEY_SPOTIFY_CANVAS_ENABLED = "spotify_canvas_enabled"
    private const val KEY_LOCK_SCREEN_CANVAS = "lock_screen_canvas"
    private const val KEY_LOCK_SCREEN_ART = "lock_screen_art"
    private const val KEY_LOCK_SCREEN_ART_TOP = "lock_screen_art_top"
    private const val KEY_LOCK_SCREEN_CANVAS_WIFI_ONLY = "lock_screen_canvas_wifi_only"
    private const val KEY_LOCK_SCREEN_CANVAS_BATTERY_SAVER = "lock_screen_canvas_battery_saver"
    private const val KEY_LOCK_SCREEN_PLAYER = "lock_screen_player"
    private const val KEY_LOCK_SCREEN_WHEN_PAUSED = "lock_screen_when_paused"
    private const val KEY_LOCK_SCREEN_LARGE_CLOCK = "lock_screen_large_clock"
    private const val KEY_LOCK_SCREEN_ANIMATED_ARTWORK = "lock_screen_animated_artwork"
    private const val KEY_LOCK_SCREEN_TALL_ARTWORK = "lock_screen_tall_artwork"
    private const val KEY_LOCK_SCREEN_VOLUME_BAR = "lock_screen_volume_bar"
    private const val KEY_LOCK_SCREEN_QUICK_ACTIONS = "lock_screen_quick_actions"
    private const val KEY_LOCK_SCREEN_KEEP_AWAKE = "lock_screen_keep_awake"
    private const val KEY_FULL_BLEED_ARTWORK = "full_bleed_artwork"
    private const val KEY_LEGACY_MESH_GRADIENT = "legacy_mesh_gradient"
    private const val KEY_PLAYER_THEME = "player_theme"
    private const val KEY_NOW_PLAYING_BLUR_STYLE = "now_playing_blur_style"
    private const val KEY_LAST_PLAYER_SCREEN = "last_player_screen"
    private const val KEY_SYNCED_LYRICS = "synced_lyrics"
    private const val KEY_LYRICS_PREVIEW = "lyrics_preview"
    private const val KEY_ADAPTIVE_TRACK_INFO = "adaptive_track_info"
    private const val KEY_LYRICS_SOURCES = "lyrics_sources"
    private const val KEY_LYRICS_SOURCES_SEEN = "lyrics_sources_seen"
    private const val KEY_LYRICS_SOURCE_ORDER = "lyrics_source_order"
    private const val KEY_PRIORITIZE_SYLLABLE_SYNC = "prioritize_syllable_sync"
    private const val KEY_PAXSENIX_API_KEY = "paxsenix_api_key"
    private const val KEY_REPLAY_GENRES = "replay_genres"
    private const val KEY_FILTER_NON_MUSIC_AUDIO = "filter_non_music_audio"
    private const val KEY_LOCAL_MUSIC_SORT = "local_music_sort"
    private const val KEY_DOWNLOADED_MUSIC_SORT = "downloaded_music_sort"
    private const val KEY_LIBRARY_SORT = "library_sort"
    private const val KEY_DETAIL_SONG_SORTS = "detail_song_sorts"
    private const val KEY_LOCAL_MUSIC_VIEW_TYPE = "local_music_view_type"
    private const val KEY_DOWNLOADED_MUSIC_VIEW_TYPE = "downloaded_music_view_type"
    private const val KEY_HOME_RECENTS_VIEW_TYPE = "home_recents_view_type"
    private const val KEY_PLAYLISTS_VIEW_TYPE = "playlists_view_type"
    private const val KEY_DOWNLOAD_FOLDER_URI = "download_folder_uri"
    private const val KEY_LOCAL_MUSIC_FOLDER_URI = "local_music_folder_uri"
    private const val KEY_WEBDAV_URL = "webdav_url"
    private const val KEY_WEBDAV_USERNAME = "webdav_username"
    private const val KEY_SMB_HOST = "smb_host"
    private const val KEY_SMB_SHARE = "smb_share"
    private const val KEY_SMB_BASE_PATH = "smb_base_path"
    private const val KEY_SMB_USERNAME = "smb_username"
    private const val KEY_PINNED_PLAYLISTS = "pinned_playlists"
    private const val KEY_PINNED_ALBUMS = "pinned_albums"
    private const val KEY_RECENTLY_PLAYED_RELEASES = "recently_played_releases"
    private const val KEY_PINNED_ARTISTS = "pinned_artists"
    private const val KEY_PLAYLIST_LOCAL_COVERS = "playlist_local_covers"
    private const val KEY_LIBRARY_CATEGORIES = "library_categories"
    private const val KEY_HIDDEN_LIBRARY_CATEGORIES = "hidden_library_categories"
    private const val KEY_LIBRARY_PLAYLIST_SORT = "library_playlist_sort"
    private const val KEY_LIBRARY_ARTIST_SORT = "library_artist_sort"
    private const val KEY_LIBRARY_ALBUM_SORT = "library_album_sort"
    private const val KEY_LIBRARY_SONG_SORT = "library_song_sort"
    private const val KEY_PLAYLIST_FOLDERS = "playlist_folders"

    private const val KEY_LASTFM_ENABLED = "lastfm_enabled"
    private const val KEY_LASTFM_USERNAME = "lastfm_username"
    private const val KEY_LASTFM_SESSION_KEY = "lastfm_session_key"
    private const val KEY_LASTFM_API_KEY = "lastfm_api_key"
    private const val KEY_LASTFM_SECRET = "lastfm_secret"
    private const val KEY_LASTFM_ENDPOINT = "lastfm_endpoint"
    private const val KEY_LASTFM_SCROBBLE_ENABLED = "lastfm_scrobble_enabled"
    private const val KEY_LASTFM_NOW_PLAYING = "lastfm_now_playing"
    private const val KEY_LASTFM_PRIMARY_ARTIST_ONLY = "lastfm_primary_artist_only"
    private const val KEY_SCROBBLE_MIN_DURATION = "scrobble_min_duration"
    private const val KEY_SCROBBLE_DELAY_PERCENT = "scrobble_delay_percent"
    private const val KEY_SCROBBLE_DELAY_SECONDS = "scrobble_delay_seconds"
    private const val KEY_LISTENBRAINZ_ENABLED = "listenbrainz_enabled"
    private const val KEY_LISTENBRAINZ_TOKEN = "listenbrainz_token"
    private const val KEY_LISTENBRAINZ_PRIMARY_ARTIST_ONLY = "listenbrainz_primary_artist_only"
    private const val KEY_SPOTIFY_SPDC_TOKEN = "spotify_spdc_token"
    private const val KEY_SPOTIFY_LIKE_SYNC = "spotify_like_sync"
    private const val KEY_HOME_SECTION_ORDER = "home_section_order"
    private const val KEY_HOME_HIDDEN_SECTIONS = "home_hidden_sections"

    private const val KEY_DISCORD_USERNAME = "discord_username"
    private const val KEY_DISCORD_NAME = "discord_name"
    private const val KEY_DISCORD_AVATAR = "discord_avatar"
    private const val KEY_DISCORD_RPC_ENABLED = "discord_rpc_enabled"
    private const val KEY_DISCORD_USE_DETAILS = "discord_use_details"
    private const val KEY_DISCORD_SHOW_AUDIO_QUALITY = "discord_show_audio_quality"
    private const val KEY_DISCORD_ADVANCED_MODE = "discord_advanced_mode"
    private const val KEY_DISCORD_STATUS = "discord_status"
    private const val KEY_DISCORD_ACTIVITY_TYPE = "discord_activity_type"
    private const val KEY_DISCORD_ACTIVITY_NAME = "discord_activity_name"
    private const val KEY_DISCORD_BUTTON_1_TEXT = "discord_button_1_text"
    private const val KEY_DISCORD_BUTTON_1_VISIBLE = "discord_button_1_visible"
    private const val KEY_DISCORD_BUTTON_2_TEXT = "discord_button_2_text"
    private const val KEY_DISCORD_BUTTON_2_VISIBLE = "discord_button_2_visible"
    private const val KEY_DISCORD_INFO_DISMISSED = "discord_info_dismissed"
    private const val KEY_LAST_VERSION_CODE = "last_version_code"
    private const val KEY_SIGNATURE_API_URL = "signature_api_url"

    fun normalizeSignatureApiUrl(url: String): String = url.trim().trimEnd('/')

    fun setSignatureApiUrl(url: String) {
        val trimmed = normalizeSignatureApiUrl(url)
        signatureApiUrl.value = trimmed
        prefs.edit().putString(KEY_SIGNATURE_API_URL, trimmed).apply()
    }

    fun setSignatureApiEnabled(enabled: Boolean) {
        signatureApiEnabled.value = enabled
        prefs.edit().putBoolean(KEY_SIGNATURE_API_ENABLED, enabled).apply()
        com.music.raaga.data.canvas.ArtistSignatureRepository.clear()
    }

    fun setAutoUpdateWifi(enabled: Boolean) {
        autoUpdateWifi.value = enabled
        autoUpdateEnabled.value = enabled || autoUpdateCellular.value
        autoUpdateWifiOnly.value = enabled && !autoUpdateCellular.value
        prefs.edit()
            .putBoolean(KEY_AUTO_UPDATE_WIFI, enabled)
            .putBoolean(KEY_AUTO_UPDATE_ENABLED, autoUpdateEnabled.value)
            .putBoolean(KEY_AUTO_UPDATE_WIFI_ONLY, autoUpdateWifiOnly.value)
            .apply()
    }

    fun setAutoUpdateCellular(enabled: Boolean) {
        autoUpdateCellular.value = enabled
        autoUpdateEnabled.value = autoUpdateWifi.value || enabled
        autoUpdateWifiOnly.value = autoUpdateWifi.value && !enabled
        prefs.edit()
            .putBoolean(KEY_AUTO_UPDATE_CELLULAR, enabled)
            .putBoolean(KEY_AUTO_UPDATE_ENABLED, autoUpdateEnabled.value)
            .putBoolean(KEY_AUTO_UPDATE_WIFI_ONLY, autoUpdateWifiOnly.value)
            .apply()
    }

    fun setAutoUpdateEnabled(enabled: Boolean) {
        setAutoUpdateWifi(enabled)
        setAutoUpdateCellular(enabled)

    }

    fun setAutoUpdateWifiOnly(wifiOnly: Boolean) {
        setAutoUpdateWifi(true)
        setAutoUpdateCellular(!wifiOnly)

    }
}

/**
 * Where one track stands in Automix's analysis.
 *
 * The three no-result states are kept apart because they call for different
 * reactions: [WAITING] resolves itself once bytes arrive, [ANALYSING] resolves
 * itself in a few seconds, and [FAILED] never resolves at all. From outside
 * they look identical, which is precisely why the line has to say which.
 */
enum class TrackAnalysisState {
    /** Nothing in flight and no result — usually waiting on bytes to arrive. */
    WAITING,

    /** Decode and inference running now; a result is a few seconds away. */
    ANALYSING,

    /** Measured, with a tempo the planner can actually use. */
    ANALYSED,

    /**
     * Measured off the track's opening, with the whole-track pass running now to
     * replace those numbers with better ones.
     *
     * Its own state rather than either neighbour, because it is genuinely both:
     * reporting [ANALYSING] made a track that was already usable look like it
     * had gone backwards, and reporting [ANALYSED] would hide that the cue and
     * the tempo are about to move.
     */
    REFINING,

    /**
     * Tried and came back with nothing usable — a decode error, or audio that
     * yielded no tempo. Distinct from [WAITING] because nothing further will
     * happen on its own: waiting is a matter of time, this is not.
     */
    FAILED,
}

/**
 * Both sides of the next transition, for stats for nerds.
 *
 * A transition needs *both* tracks measured before it can beat-match or cue the
 * incoming one into its arrangement, so reporting them separately is what makes
 * a plain crossfade explicable rather than mysterious.
 */
data class SmartAnalysis(
    val current: TrackAnalysisState = TrackAnalysisState.WAITING,
    val next: TrackAnalysisState = TrackAnalysisState.WAITING,
)

/**
 * A span of the playing track, in fractions of its duration, that the next
 * transition is planned to occupy.
 */
data class TransitionWindow(val start: Float, val end: Float)

/**
 * Preview object exposing upcoming Automix transition window and fade timings.
 */
data class AutomixMetadata(
    val outroFadeOutStartMs: Long,
    val outroFadeOutEndMs: Long,
    val introFadeInStartMs: Long,
    val introFadeInEndMs: Long,
    val transitionDurationMs: Long,
    val style: String = "CROSSFADE",
    val tempoA: Float? = null,
    val tempoB: Float? = null,
    val nextTrackTitle: String? = null,
    val nextTrackArtist: String? = null,
    val nextTrackThumbnail: String? = null,
)

/**
 * An Automix blend in flight, as the scrubber draws it: the beat it is running
 * on, and whether it is moving. Only republished when one of those changes.
 */
data class MixBlend(
    /**
     * Wall-clock length of one beat at the tempo the blend is actually playing
     * -- after any beatmatch stretch and the listener's own speed -- or 0 when
     * neither track's tempo is known.
     */
    val beatMs: Float,
    /** A `System.nanoTime()` at which a beat landed; with [beatMs], places every other one. */
    val beatAnchorNanos: Long,
    /** Whether the blend is playing rather than paused; a paused blend holds still. */
    val playing: Boolean,
)
