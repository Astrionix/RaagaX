package com.music.raaga.data

import android.content.Context
import com.music.raaga.data.model.ArtistRef
import com.music.raaga.data.model.BrowseType
import com.music.raaga.data.model.HomeShelf
import com.music.raaga.data.model.LibraryPage
import com.music.raaga.data.model.LibraryState
import com.music.raaga.data.model.ShelfItem
import com.music.raaga.data.model.Song
import com.music.raaga.data.model.UserPlaylist
import com.music.raaga.data.spotify.SpotifyLibrary
import com.music.raaga.data.spotify.SpotifyPlaylist
import com.music.raaga.data.spotify.SpotifyProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Persistent disk cache for YouTube Music & Spotify playlists, library shelves,
 * and ordered playlist track metadata.
 *
 * Uses atomic temp-file writes under `filesDir/playlist_cache/` and enforces a
 * non-wiping invariant: a failed or empty network response never erases
 * previously cached playlists or tracks.
 */
object PlaylistCache {

    private const val DIR_NAME = "playlist_cache"
    private const val ACCOUNTS_DIR = "accounts"
    private const val DETAILS_DIR = "details"
    private const val SPOTIFY_FILE = "spotify_account.json"
    private const val GUEST_SCOPE = "guest"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val ioLock = ReentrantLock()

    @Volatile
    private var rootDir: File? = null

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        val dir = File(context.applicationContext.filesDir, DIR_NAME)
        ioLock.withLock {
            if (!dir.exists()) dir.mkdirs()
            rootDir = dir
        }
    }

    /** Test-only initializer accepting an arbitrary temporary directory. */
    internal fun initForTest(directory: File) {
        ioLock.withLock {
            if (!directory.exists()) directory.mkdirs()
            rootDir = directory
        }
    }

    fun scopeFor(listenerKey: String?): String = listenerKey?.takeIf { it.isNotBlank() } ?: GUEST_SCOPE

    // ---- Listener Library & Playlist Summaries ------------------------------

    suspend fun getLibrarySnapshot(listenerKey: String?): CachedLibrarySnapshot? =
        withContext(Dispatchers.IO) { getLibrarySnapshotBlocking(listenerKey) }

    fun getLibrarySnapshotBlocking(listenerKey: String?): CachedLibrarySnapshot? {
        val file = accountFile(scopeFor(listenerKey)) ?: return null
        return readJson(file, CachedLibrarySnapshot.serializer())
    }

    suspend fun saveLibraryPage(
        listenerKey: String?,
        page: LibraryPage,
        ownedMap: Map<String, Boolean> = emptyMap(),
    ) = withContext(Dispatchers.IO) {
        if (page.isEmpty) return@withContext
        val scope = scopeFor(listenerKey)
        ioLock.withLock {
            val file = accountFile(scope) ?: return@withLock
            val prev = readJson(file, CachedLibrarySnapshot.serializer()) ?: CachedLibrarySnapshot()
            val nextShelves = if (page.shelves.isNotEmpty()) {
                page.shelves.map { CachedHomeShelf.from(it) }
            } else {
                prev.shelves
            }
            val nextLiked = if (page.likedSongs.isNotEmpty()) {
                page.likedSongs.map { CachedSong.from(it) }
            } else {
                prev.likedSongs
            }
            val nextLibrarySongs = if (page.librarySongs.isNotEmpty()) {
                page.librarySongs.map { CachedSong.from(it) }
            } else {
                prev.librarySongs
            }
            val updated = prev.copy(
                scope = scope,
                likedSongs = nextLiked,
                librarySongs = nextLibrarySongs,
                shelves = nextShelves,
                ownedMap = if (ownedMap.isNotEmpty()) prev.ownedMap + ownedMap else prev.ownedMap,
                updatedAtMs = System.currentTimeMillis(),
            )
            writeJsonAtomic(file, CachedLibrarySnapshot.serializer(), updated)
        }
        appContext?.let { com.music.raaga.widget.MediaWidgetDashboard.refresh(it) }
    }

    suspend fun savePlaylists(
        listenerKey: String?,
        playlists: List<UserPlaylist>,
        allowEmpty: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        val scope = scopeFor(listenerKey)
        ioLock.withLock {
            val file = accountFile(scope) ?: return@withLock
            val prev = readJson(file, CachedLibrarySnapshot.serializer()) ?: CachedLibrarySnapshot()
            if (playlists.isEmpty() && !allowEmpty && prev.playlists.isNotEmpty()) {
                return@withLock
            }
            val updated = prev.copy(
                scope = scope,
                playlists = playlists.map { CachedUserPlaylist.from(it) },
                updatedAtMs = System.currentTimeMillis(),
            )
            writeJsonAtomic(file, CachedLibrarySnapshot.serializer(), updated)
        }
        appContext?.let { com.music.raaga.widget.MediaWidgetDashboard.refresh(it) }
    }

    suspend fun saveOwnedFlag(listenerKey: String?, browseId: String, owned: Boolean) =
        withContext(Dispatchers.IO) {
            val scope = scopeFor(listenerKey)
            ioLock.withLock {
                val file = accountFile(scope) ?: return@withLock
                val prev = readJson(file, CachedLibrarySnapshot.serializer()) ?: CachedLibrarySnapshot()
                val updated = prev.copy(
                    scope = scope,
                    ownedMap = prev.ownedMap + (browseId to owned),
                    updatedAtMs = System.currentTimeMillis(),
                )
                writeJsonAtomic(file, CachedLibrarySnapshot.serializer(), updated)
            }
        }

    suspend fun removeListenerCache(accountId: String) = withContext(Dispatchers.IO) {
        if (accountId.isBlank()) return@withContext
        ioLock.withLock {
            val dir = rootDir ?: return@withLock
            // Remove account summary files & detail files scoped to this accountId prefix.
            val prefix = "$accountId:"
            val accounts = File(dir, ACCOUNTS_DIR)
            accounts.listFiles()?.forEach { f ->
                val snap = readJson(f, CachedLibrarySnapshot.serializer())
                if (snap?.scope?.startsWith(prefix) == true || snap?.scope == accountId) {
                    f.delete()
                }
            }
            val details = File(dir, DETAILS_DIR)
            details.listFiles()?.forEach { f ->
                val detail = readJson(f, CachedPlaylistDetail.serializer())
                if (detail?.scope?.startsWith(prefix) == true || detail?.scope == accountId) {
                    f.delete()
                }
            }
        }
    }

    suspend fun clearAllListenerCaches() = withContext(Dispatchers.IO) {
        ioLock.withLock {
            val dir = rootDir ?: return@withLock
            File(dir, ACCOUNTS_DIR).deleteRecursively()
            File(dir, DETAILS_DIR).deleteRecursively()
        }
    }

    // ---- Playlist / Release Detail Cache ------------------------------------

    suspend fun getPlaylistDetail(listenerKey: String?, browseId: String): CachedPlaylistDetail? =
        withContext(Dispatchers.IO) { getPlaylistDetailBlocking(listenerKey, browseId) }

    fun getPlaylistDetailBlocking(listenerKey: String?, browseId: String): CachedPlaylistDetail? {
        val scoped = detailFile(scopeFor(listenerKey), browseId)
            ?.let { readJson(it, CachedPlaylistDetail.serializer()) }
        if (scoped != null) return scoped
        if (listenerKey != null) {
            return detailFile(GUEST_SCOPE, browseId)
                ?.let { readJson(it, CachedPlaylistDetail.serializer()) }
        }
        return null
    }

    suspend fun savePlaylistDetail(
        listenerKey: String?,
        browseId: String,
        title: String,
        subtitle: String,
        thumbnailUrl: String?,
        type: BrowseType,
        songs: List<Song>,
        description: String? = null,
        owned: Boolean? = null,
        library: LibraryState? = null,
        allowEmptyReplace: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        val scope = scopeFor(listenerKey)
        ioLock.withLock {
            val file = detailFile(scope, browseId) ?: return@withLock
            val prev = readJson(file, CachedPlaylistDetail.serializer())
            if (songs.isEmpty() && !allowEmptyReplace && prev != null && prev.songs.isNotEmpty()) {
                // Failed or unexpectedly empty network response must never wipe cached tracks.
                return@withLock
            }
            val existingSongsById = prev?.songs?.associateBy { it.videoId }.orEmpty()
            val mergedSongs = songs.map { incoming ->
                val prior = existingSongsById[incoming.videoId]
                CachedSong.from(
                    incoming.copy(
                        thumbnailUrl = incoming.thumbnailUrl ?: prior?.thumbnailUrl ?: thumbnailUrl ?: prev?.thumbnailUrl,
                        albumName = incoming.albumName ?: prior?.albumName,
                        albumId = incoming.albumId ?: prior?.albumId,
                        durationText = incoming.durationText ?: prior?.durationText,
                    ),
                )
            }
            val detail = CachedPlaylistDetail(
                scope = scope,
                browseId = browseId,
                title = title.ifBlank { prev?.title.orEmpty() },
                subtitle = subtitle.ifBlank { prev?.subtitle.orEmpty() },
                thumbnailUrl = thumbnailUrl ?: prev?.thumbnailUrl,
                type = type.name,
                description = description ?: prev?.description,
                owned = owned ?: prev?.owned,
                library = library?.let { CachedLibraryState(it.playlistId, it.saved) } ?: prev?.library,
                songs = mergedSongs,
                updatedAtMs = System.currentTimeMillis(),
            )
            writeJsonAtomic(file, CachedPlaylistDetail.serializer(), detail)
        }
    }

    suspend fun removePlaylistDetail(listenerKey: String?, browseId: String) = withContext(Dispatchers.IO) {
        val scope = scopeFor(listenerKey)
        ioLock.withLock {
            detailFile(scope, browseId)?.delete()
        }
    }

    suspend fun renameCachedPlaylist(listenerKey: String?, browseId: String, newTitle: String) =
        withContext(Dispatchers.IO) {
            val scope = scopeFor(listenerKey)
            ioLock.withLock {
                detailFile(scope, browseId)?.let { file ->
                    readJson(file, CachedPlaylistDetail.serializer())?.let { prev ->
                        writeJsonAtomic(
                            file,
                            CachedPlaylistDetail.serializer(),
                            prev.copy(title = newTitle, updatedAtMs = System.currentTimeMillis()),
                        )
                    }
                }
                accountFile(scope)?.let { file ->
                    readJson(file, CachedLibrarySnapshot.serializer())?.let { prev ->
                        val updatedPlaylists = prev.playlists.map {
                            if (it.playlistId == browseId.removePrefix("VL") || "VL${it.playlistId}" == browseId) {
                                it.copy(title = newTitle)
                            } else {
                                it
                            }
                        }
                        val updatedShelves = prev.shelves.map { shelf ->
                            shelf.copy(
                                items = shelf.items.map { item ->
                                    if (item.browseId == browseId) item.copy(title = newTitle) else item
                                },
                            )
                        }
                        writeJsonAtomic(
                            file,
                            CachedLibrarySnapshot.serializer(),
                            prev.copy(playlists = updatedPlaylists, shelves = updatedShelves),
                        )
                    }
                }
            }
        }

    // ---- Spotify Account & Playlist Summaries -------------------------------

    fun getSpotifyStateBlocking(): CachedSpotifyState? {
        val file = spotifyFile() ?: return null
        return readJson(file, CachedSpotifyState.serializer())
    }

    suspend fun saveSpotifyState(
        profile: SpotifyProfile?,
        playlists: List<SpotifyPlaylist>,
        allowEmptyPlaylists: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        ioLock.withLock {
            val file = spotifyFile() ?: return@withLock
            val prev = readJson(file, CachedSpotifyState.serializer()) ?: CachedSpotifyState()
            val nextPlaylists = if (playlists.isEmpty() && !allowEmptyPlaylists && prev.playlists.isNotEmpty()) {
                prev.playlists
            } else {
                playlists.map { CachedSpotifyPlaylist.from(it) }
            }
            val updated = CachedSpotifyState(
                profileId = profile?.id ?: prev.profileId,
                displayName = profile?.displayName ?: prev.displayName,
                imageUrl = profile?.imageUrl ?: prev.imageUrl,
                country = profile?.country ?: prev.country,
                playlists = nextPlaylists,
                updatedAtMs = System.currentTimeMillis(),
            )
            writeJsonAtomic(file, CachedSpotifyState.serializer(), updated)
        }
    }

    fun clearSpotifyState() {
        ioLock.withLock {
            spotifyFile()?.delete()
            // Remove cached spotify:* playlist detail entries on explicit Spotify sign-out.
            val dir = rootDir ?: return@withLock
            File(dir, DETAILS_DIR).listFiles()?.forEach { f ->
                val detail = readJson(f, CachedPlaylistDetail.serializer())
                if (detail?.browseId?.startsWith(SpotifyLibrary.LIKED_ID) == true ||
                    detail?.browseId?.startsWith("spotify:playlist:") == true
                ) {
                    f.delete()
                }
            }
        }
    }

    // ---- Serialization & Atomic File Helpers --------------------------------

    private fun accountFile(scope: String): File? {
        val dir = rootDir ?: return null
        return File(File(dir, ACCOUNTS_DIR).apply { mkdirs() }, "${sha256(scope)}.json")
    }

    private fun detailFile(scope: String, browseId: String): File? {
        val dir = rootDir ?: return null
        return File(File(dir, DETAILS_DIR).apply { mkdirs() }, "${sha256("$scope|$browseId")}.json")
    }

    private fun spotifyFile(): File? {
        val dir = rootDir ?: return null
        return File(dir, SPOTIFY_FILE)
    }

    private fun <T> readJson(file: File, serializer: kotlinx.serialization.KSerializer<T>): T? {
        if (!file.exists() || file.length() == 0L) return null
        return runCatching { json.decodeFromString(serializer, file.readText()) }.getOrNull()
    }

    private fun <T> writeJsonAtomic(
        file: File,
        serializer: kotlinx.serialization.KSerializer<T>,
        value: T,
    ) {
        runCatching {
            file.parentFile?.mkdirs()
            val encoded = json.encodeToString(serializer, value)
            val tmp = File(file.parentFile, "${file.name}.${Thread.currentThread().id}.tmp")
            tmp.writeText(encoded)
            if (!tmp.renameTo(file)) {
                file.writeText(encoded)
                tmp.delete()
            }
        }
    }

    private fun sha256(input: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(32)
}

@Serializable
data class CachedArtistRef(
    val name: String,
    val browseId: String? = null,
) {
    fun toModel(): ArtistRef = ArtistRef(name = name, browseId = browseId)

    companion object {
        fun from(ref: ArtistRef): CachedArtistRef = CachedArtistRef(ref.name, ref.browseId)
    }
}

@Serializable
data class CachedSong(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String? = null,
    val durationText: String? = null,
    val artistId: String? = null,
    val artists: List<CachedArtistRef> = emptyList(),
    val albumId: String? = null,
    val albumName: String? = null,
    val isVideo: Boolean = false,
    val isVideoOrigin: Boolean = isVideo,
    val isPodcast: Boolean = false,
    val setVideoId: String? = null,
    val trackNumber: Int? = null,
    val localDateAddedSeconds: Long? = null,
    val sourceQuality: String? = null,
    val sourceHiRes: Boolean = false,
    val isExplicit: Boolean? = null,
) {
    fun toModel(): Song = Song(
        videoId = videoId,
        title = title,
        artist = artist,
        thumbnailUrl = thumbnailUrl,
        durationText = durationText,
        artistId = artistId,
        artists = artists.map { it.toModel() },
        albumId = albumId,
        albumName = albumName,
        isVideo = isVideo,
        isVideoOrigin = isVideoOrigin,
        isPodcast = isPodcast,
        setVideoId = setVideoId,
        trackNumber = trackNumber,
        localDateAddedSeconds = localDateAddedSeconds,
        sourceQuality = sourceQuality,
        sourceHiRes = sourceHiRes,
        isExplicit = isExplicit,
    )

    companion object {
        fun from(song: Song): CachedSong = CachedSong(
            videoId = song.videoId,
            title = song.title,
            artist = song.artist,
            thumbnailUrl = song.thumbnailUrl,
            durationText = song.durationText,
            artistId = song.artistId,
            artists = song.artists.map { CachedArtistRef.from(it) },
            albumId = song.albumId,
            albumName = song.albumName,
            isVideo = song.isVideo,
            isVideoOrigin = song.isVideoOrigin,
            isPodcast = song.isPodcast,
            setVideoId = song.setVideoId,
            trackNumber = song.trackNumber,
            localDateAddedSeconds = song.localDateAddedSeconds,
            sourceQuality = song.sourceQuality,
            sourceHiRes = song.sourceHiRes,
            isExplicit = song.isExplicit,
        )
    }
}

@Serializable
data class CachedUserPlaylist(
    val playlistId: String,
    val title: String,
    val subtitle: String = "",
    val thumbnailUrl: String? = null,
) {
    fun toModel(): UserPlaylist = UserPlaylist(
        playlistId = playlistId,
        title = title,
        subtitle = subtitle,
        thumbnailUrl = thumbnailUrl,
    )

    companion object {
        fun from(p: UserPlaylist): CachedUserPlaylist =
            CachedUserPlaylist(p.playlistId, p.title, p.subtitle, p.thumbnailUrl)
    }
}

@Serializable
data class CachedShelfItem(
    val title: String,
    val subtitle: String = "",
    val thumbnailUrl: String? = null,
    val videoId: String? = null,
    val browseId: String? = null,
    val isVideo: Boolean = false,
    val artistId: String? = null,
) {
    fun toModel(): ShelfItem = ShelfItem(
        title = title,
        subtitle = subtitle,
        thumbnailUrl = thumbnailUrl,
        videoId = videoId,
        browseId = browseId,
        isVideo = isVideo,
        artistId = artistId,
    )

    companion object {
        fun from(item: ShelfItem): CachedShelfItem = CachedShelfItem(
            title = item.title,
            subtitle = item.subtitle,
            thumbnailUrl = item.thumbnailUrl,
            videoId = item.videoId,
            browseId = item.browseId,
            isVideo = item.isVideo,
            artistId = item.artistId,
        )
    }
}

@Serializable
data class CachedHomeShelf(
    val title: String,
    val items: List<CachedShelfItem>,
    val subtitle: String = "",
    val moreBrowseId: String? = null,
    val moreParams: String? = null,
    val sourceBadges: Boolean = false,
    val sectionKey: String? = null,
) {
    fun toModel(): HomeShelf = HomeShelf(
        title = title,
        items = items.map { it.toModel() },
        subtitle = subtitle,
        moreBrowseId = moreBrowseId,
        moreParams = moreParams,
        sourceBadges = sourceBadges,
        sectionKey = sectionKey,
    )

    companion object {
        fun from(shelf: HomeShelf): CachedHomeShelf = CachedHomeShelf(
            title = shelf.title,
            items = shelf.items.map { CachedShelfItem.from(it) },
            subtitle = shelf.subtitle,
            moreBrowseId = shelf.moreBrowseId,
            moreParams = shelf.moreParams,
            sourceBadges = shelf.sourceBadges,
            sectionKey = shelf.sectionKey,
        )
    }
}

@Serializable
data class CachedLibraryState(
    val playlistId: String,
    val saved: Boolean,
) {
    fun toModel(): LibraryState = LibraryState(playlistId, saved)
}

@Serializable
data class CachedLibrarySnapshot(
    val scope: String = "",
    val likedSongs: List<CachedSong> = emptyList(),
    val librarySongs: List<CachedSong> = emptyList(),
    val shelves: List<CachedHomeShelf> = emptyList(),
    val playlists: List<CachedUserPlaylist> = emptyList(),
    val ownedMap: Map<String, Boolean> = emptyMap(),
    val updatedAtMs: Long = 0L,
) {
    fun toLibraryPage(): LibraryPage = LibraryPage(
        likedSongs = likedSongs.map { it.toModel() },
        librarySongs = librarySongs.map { it.toModel() },
        shelves = shelves.map { it.toModel() },
    )
}

@Serializable
data class CachedPlaylistDetail(
    val scope: String = "",
    val browseId: String,
    val title: String,
    val subtitle: String = "",
    val thumbnailUrl: String? = null,
    val type: String = BrowseType.PLAYLIST.name,
    val description: String? = null,
    val owned: Boolean? = null,
    val library: CachedLibraryState? = null,
    val songs: List<CachedSong> = emptyList(),
    val updatedAtMs: Long = 0L,
) {
    fun browseType(): BrowseType = runCatching { BrowseType.valueOf(type) }.getOrDefault(BrowseType.PLAYLIST)
    fun toSongs(): List<Song> = songs.map { it.toModel() }
}

@Serializable
data class CachedSpotifyPlaylist(
    val id: String,
    val name: String,
    val owner: String? = null,
    val imageUrl: String? = null,
    val ownerId: String? = null,
) {
    fun toModel(): SpotifyPlaylist = SpotifyPlaylist(
        id = id,
        name = name,
        owner = owner,
        imageUrl = imageUrl,
        ownerId = ownerId,
    )

    companion object {
        fun from(p: SpotifyPlaylist): CachedSpotifyPlaylist =
            CachedSpotifyPlaylist(p.id, p.name, p.owner, p.imageUrl, p.ownerId)
    }
}

@Serializable
data class CachedSpotifyState(
    val profileId: String? = null,
    val displayName: String? = null,
    val imageUrl: String? = null,
    val country: String? = null,
    val playlists: List<CachedSpotifyPlaylist> = emptyList(),
    val updatedAtMs: Long = 0L,
) {
    fun toProfile(): SpotifyProfile? {
        val pid = profileId ?: return null
        return SpotifyProfile(
            id = pid,
            displayName = displayName ?: pid,
            imageUrl = imageUrl,
            country = country,
        )
    }
}
