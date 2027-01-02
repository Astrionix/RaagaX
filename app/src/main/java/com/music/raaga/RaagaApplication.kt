package com.music.raaga

import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.allowHardware
import coil3.request.crossfade
import com.music.raaga.auth.AuthStore
import com.music.raaga.data.LocalTrackArtworkFetcher
import com.music.raaga.data.canvas.CanvasCache
import com.music.raaga.data.smb.SmbCoverFetcher
import com.music.raaga.data.webdav.WebDavCoilAuth
import com.music.raaga.data.canvas.SpotifyToken
import com.music.raaga.playback.AudioCache
import com.music.raaga.playback.LastPlayed
import com.music.raaga.playback.LockScreenArt
import com.music.raaga.playback.OriginalVersion
import com.music.raaga.data.innertube.Innertube
import com.music.raaga.data.innertube.InnerTubeXResolver
import com.music.raaga.data.listentogether.ListenTogether
import com.music.raaga.data.scrobbling.LastFM
import com.music.raaga.data.scrobbling.ScrobbleRetry
import com.music.raaga.data.settings.AppSettings
import com.music.raaga.data.settings.SearchHistory
import com.music.raaga.data.sources.SourceRegistry
import com.music.raaga.data.stats.ArtistFacts
import com.music.raaga.data.stats.ListeningStats
import com.music.raaga.download.Downloads
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.concurrent.thread

class RaagaApplication : Application(), SingletonImageLoader.Factory {

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        if (!BuildConfig.DEBUG) {
            System.setProperty("slf4j.internal.verbosity", "WARN")
        }
        // PlaybackService shares this process, so seeding the cookie here means
        // stream resolution is authenticated from the first play onwards.
        authStore = AuthStore(this)
        com.music.raaga.data.discord.SuperProperties.init(this)
        // Opened off the main thread, alongside everything below: none of these
        // reads a setting or the session, and between them they are the slowest
        // opens at startup — SourceRegistry's encrypted store most of all.
        // Started only once [AuthStore] exists, because both encrypted stores
        // share one keystore master key and a first launch must not have two
        // threads racing to create it. Joined before onCreate returns, so
        // nothing that runs after startup can see any of them half open.
        val backgroundInit = thread(name = "startup-init") {
            // Tidal/Qobuz broker sessions use encrypted storage and must be ready before SourceRegistry.init.
            com.music.raaga.auth.EncryptedPrefs.open(this, "raaga_lossless", "raaga_lossless_plain").let { prefs ->
                com.music.raaga.data.sources.lossless.LosslessStore.read = { prefs.getString(it, null) }
                com.music.raaga.data.sources.lossless.LosslessStore.write = { key, value -> prefs.edit().putString(key, value).apply() }
            }
            com.music.raaga.data.sources.lossless.LosslessProvider.all.forEach { it.session.reload() }
            java.io.File(cacheDir, "lossless-manifests").let { dir ->
                dir.deleteRecursively()
                com.music.raaga.data.sources.lossless.LosslessStore.manifestFile = { name, mpd ->
                    dir.mkdirs()
                    android.net.Uri.fromFile(java.io.File(dir, name).apply { writeText(mpd) }).toString()
                }
            }
            SourceRegistry.init(this)
            com.music.raaga.data.sources.LosslessSource.watchExpiry(CoroutineScope(Dispatchers.Main)) { provider ->
                android.widget.Toast.makeText(
                    this,
                    getString(R.string.lossless_verify_expired_notice, provider.label),
                    android.widget.Toast.LENGTH_LONG,
                ).show()
            }
            com.music.raaga.data.sources.LosslessReminderAlarms.install(this, CoroutineScope(Dispatchers.IO))
            InnerTubeXResolver.init(this)
            // Its own directory: canvas clips are looping video, not audio, and
            // belong in a cache AudioCache's own limit and eviction policy were
            // never sized for. See CanvasCache's doc for why this one exists at
            // all — it is the fix for canvas clips re-fetching the same few
            // seconds of video from the network on every loop.
            CanvasCache.init(this)
        }
        // Migration-safe: an old single cookie becomes the first encrypted
        // session, while newer installs restore the profile the listener chose.
        val restoredSession = authStore.activeSession
        if (restoredSession != null && authStore.activeAccountId == null) {
            authStore.select(restoredSession.accountId, restoredSession.activeProfileId)
        }
        authStore.cookie = restoredSession?.cookie
        Innertube.cookie = restoredSession?.cookie
        // Which account that cookie actually acts as. Read here rather than on
        // demand so the answer is usually in hand before the first request needs
        // it: a play registered under the wrong account is indistinguishable, to
        // the listener, from one that was never registered at all. Fire and
        // forget — every caller works without it, just less precisely.
        if (restoredSession != null) {
            // After the cookie, never before: setting the cookie clears any
            // channel the last session was acting as, so restoring the choice
            // first would restore it into the value about to be wiped.
            restoredSession.profiles.firstOrNull { it.profileId == restoredSession.activeProfileId }
                ?.let { Innertube.selectChannel(it.pageId, it.dataSyncId, it.authUser) }
            CoroutineScope(Dispatchers.IO).launch { Innertube.ensureSessionScope() }
        }
        AppSettings.init(this, authStore)
        com.music.raaga.data.NetworkMonitor.init(this)
        com.music.raaga.data.PlaylistCache.init(this)
        com.music.raaga.data.aifilter.AiSongs.cacheDir = cacheDir
        com.music.raaga.data.aifilter.AiSongs.warmUp()
        // Karaoke's vocal model ships in the assets; ONNX Runtime wants a file,
        // so it is copied out the first time karaoke runs.
        java.io.File(filesDir, "models").deleteRecursively()
        com.music.raaga.playback.karaoke.KaraokeModel.install {
            unpackAsset(com.music.raaga.playback.karaoke.KaraokeModel.ASSET)
        }
        com.music.raaga.playback.karaoke.KaraokeStems.install(java.io.File(cacheDir, "karaoke"))
        if (BuildConfig.DEBUG) {
            com.music.raaga.playback.smart.AnalysisLog.install { message, error ->
                android.util.Log.w("RaagaAnalysis", message, error)
            }
        }
        // The durable scrobble queue: it has to be open before the first listen
        // can be accepted, and delivery starts from the flush below.
        ScrobbleRetry.install(this)
        com.music.raaga.data.backup.DriveBackup.init(this)
        com.music.raaga.data.FeedCache.init(this)
        LastPlayed.init(this)
        LockScreenArt.install(this)
        com.music.raaga.playback.PartyPersonalQueueStash.init(this)
        OriginalVersion.init(this)

        // Non-critical background initializations off the main thread so first frame draws immediately
        CoroutineScope(Dispatchers.IO).launch {
            com.music.raaga.data.update.AutoUpdateScheduler.schedule(this@RaagaApplication)
            if (AppSettings.keepPlaylistsUpdated.value || AppSettings.downloadLikedSongs.value) {
                com.music.raaga.download.PlaylistSyncWorker.init(this@RaagaApplication)
            }
            com.music.raaga.data.backup.SmartBackupManager.scheduleOrUpdateWork(this@RaagaApplication)
            com.music.raaga.data.connect.AndroidConnect.init(this@RaagaApplication)
            ListenTogether.init(this@RaagaApplication)
            SearchHistory.init(this@RaagaApplication)
            Downloads.init(this@RaagaApplication)
            ListeningStats.init(this@RaagaApplication)
            com.music.raaga.data.podcast.PodcastEpisodeStore.init(this@RaagaApplication)
            com.music.raaga.auth.ProfilePinSecurity.init(this@RaagaApplication)
            ArtistFacts.init(this@RaagaApplication)
            AudioCache.init(this@RaagaApplication)
            com.music.raaga.playback.audio.LosslessOutput.init(this@RaagaApplication)
            SpotifyToken.init(this@RaagaApplication)
            com.music.raaga.data.spotify.SpotifyLibrary.auth = com.music.raaga.data.spotify.SpotifyLibrary.Auth {
                val bearer = SpotifyToken.accessToken() ?: return@Auth null
                com.music.raaga.data.spotify.SpotifyLibrary.Tokens(bearer, SpotifyToken.clientToken())
            }
            com.music.raaga.data.spotify.SpotifyAuthManager.init(this@RaagaApplication)
            com.music.raaga.data.spotify.LocalPlaylistStore.init(this@RaagaApplication)
            com.music.raaga.widget.MediaWidgetDashboard.refresh(this@RaagaApplication)
            if (AppSettings.consumeVersionUpdate(BuildConfig.VERSION_CODE)) {
                AudioCache.clear()
                SingletonImageLoader.get(this@RaagaApplication).let { loader ->
                    loader.memoryCache?.clear()
                    loader.diskCache?.clear()
                }
            }
            initLastfm()
            // Offline packages no record points at are reclaimed away from the
            // startup path after Downloads.init finishes loading the record.
            CoroutineScope(Dispatchers.IO).launch {
                Downloads.reclaimOrphanedPackages(this@RaagaApplication)
                Downloads.reclaimOrphanedArtwork(this@RaagaApplication)
            }
            // Listens queued before the app was killed go out now rather than
            // waiting for the next play to trigger a flush.
            ScrobbleRetry.flushAsync()
        }
        // backgroundInit runs SourceRegistry/InnerTubeXResolver/CanvasCache on a
        // background thread. Previously .join() blocked the main thread here, delaying
        // the first frame by the duration of those opens (~300-700ms on cold start).
        // Those subsystems are only needed when playback or canvas requests fire —
        // not at first render — so we let the thread finish on its own.
        // No join needed: if PlaybackService starts before this thread finishes,
        // SourceRegistry.init is idempotent and the service will simply wait on its
        // own first read until the store is open.
    }

    /**
     * Artwork loading, which was previously left entirely on Coil's defaults.
     *
     * The defaults aren't unreasonable, but the disk cache is sized at 2% of
     * free space — which on a full phone is the 10MB floor, a few screens of
     * covers, and covers are exactly the thing worth still having tomorrow.
     * Naming a directory alongside it keeps that cache somewhere identifiable
     * rather than in the process's temp dir.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            // Covers on the WebDAV server need the credential or every one
            // of them 401s — which reads as "this track has no artwork".
            // Coil's own transport never sees Http.client's interceptor, so
            // the header is attached per request instead. See WebDavCoilAuth.
            .components {
                add(coil3.svg.SvgDecoder.Factory())
                add(com.music.raaga.data.UserAgentInterceptor())
                add(WebDavCoilAuth())
                // Full-resolution embedded cover art for local MediaStore tracks
                // before MediaProvider downscales `/albumart` into a thumbnail.
                add(LocalTrackArtworkFetcher.Factory())
                // Covers filed on the SMB share; anything else falls
                // through to Coil's own fetchers. See SmbCoverFetcher.
                add(SmbCoverFetcher.Factory())
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(100L * 1024 * 1024)
                    .build()
            }
            // Covers arriving with a hard cut read as the list flickering as
            // it scrolls; a short fade reads as them developing.
            .crossfade(200)
            .allowHardware(!emulatedGpu)
            .build()

    private val emulatedGpu: Boolean by lazy {
        listOf("/vendor/lib64", "/vendor/lib", "/system/lib64", "/system/lib")
            .any { java.io.File("$it/egl/libEGL_emulation.so").exists() }
    }

    private fun initLastfm() {
        val sessionKey = AppSettings.lastfmSessionKey.value
        if (sessionKey.isBlank()) return
        val endpoint = AppSettings.lastfmEndpoint.value.ifBlank { LastFM.DEFAULT_API_ENDPOINT }
        val apiKey = AppSettings.lastfmApiKey.value.trim()
        val secret = AppSettings.lastfmSecret.value.trim()
        if (apiKey.isBlank() || secret.isBlank()) return
        LastFM.configure(
            endpoint = endpoint,
            apiKey = apiKey,
            secret = secret,
            sessionKey = sessionKey,
        )
    }

    /**
     * [name] from the assets as a file, copied once. Written beside and then
     * renamed, so a copy cut short by the process dying is never taken for the
     * whole one.
     */
    private fun unpackAsset(name: String): String {
        val file = java.io.File(filesDir, name)
        val expected = runCatching { assets.openFd(name).use { it.length } }.getOrDefault(-1L)
        if (file.exists() && (expected < 0 || file.length() == expected)) return file.path
        val partial = java.io.File(filesDir, "$name.partial")
        assets.open(name).use { input -> partial.outputStream().use { input.copyTo(it) } }
        partial.renameTo(file)
        return file.path
    }

    companion object {
        lateinit var authStore: AuthStore
            private set
    }
}
