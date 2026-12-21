package com.music.raaga.data.spotify

import com.music.raaga.data.Http
import com.music.raaga.data.LikeState
import com.music.raaga.data.NetworkMonitor
import com.music.raaga.data.PlaylistCache
import com.music.raaga.data.SPOTIFY_SECTIONS
import com.music.raaga.data.YtMusicRepository
import com.music.raaga.data.model.LikeStatus
import com.music.raaga.data.model.SPOTIFY_MISSING_PREFIX
import com.music.raaga.data.model.SPOTIFY_PENDING_PREFIX
import com.music.raaga.data.model.Song
import com.music.raaga.data.settings.AppSettings
import com.music.raaga.data.sources.TrackMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/** The signed-in Spotify user, for the account button and for telling which playlists are theirs. */
data class SpotifyProfile(
    val id: String,
    val displayName: String,
    val imageUrl: String?,
    val country: String? = null,
)

/**
 * The URI a Spotify playlist page stores on each row (in [Song.setVideoId], the per-entry id a playlist removal
 * names), so a row whose YouTube match replaced it can still be taken out of the Spotify playlist.
 */
fun spotifyTrackUri(trackId: String) = "spotify:track:$trackId"

/** A Spotify page's row before its YouTube match arrives — every loader builds the same one. */
fun SpotifyTrack.asPendingSong(): Song {
    val stableId = id ?: "$title:$artist"
    val dur = durationMs?.takeIf { it > 0 }?.let { "${it / 60000}:${(it / 1000 % 60).toString().padStart(2, '0')}" }
    return Song(
        videoId = SPOTIFY_PENDING_PREFIX + stableId,
        title = title,
        artist = artist,
        thumbnailUrl = imageUrl,
        durationText = dur,
        albumName = album,
        setVideoId = id?.let(::spotifyTrackUri),
        localDateAddedSeconds = addedAtSeconds,
    )
}

/**
 * Finds every Spotify row's YouTube Music match, [parallelism] at a time, always taking next whichever unmatched row
 * comes first in [order] — the indices of [tracks] the page shows now, sorted and narrowed by its filter box (see
 * [com.music.raaga.data.visibleOrder]).
 */
suspend fun matchSpotifyRows(
    tracks: List<SpotifyTrack>,
    parallelism: Int,
    order: () -> List<Int>,
    active: () -> Boolean = { true },
    alreadyMatched: (Int) -> Boolean = { false },
    onMatch: (SpotifyTrack, Song) -> Boolean,
) = coroutineScope {
    val claimed = BooleanArray(tracks.size)
    var claimedCount = 0
    for (i in tracks.indices) {
        if (alreadyMatched(i)) {
            claimed[i] = true
            claimedCount++
        }
    }
    if (claimedCount == tracks.size) return@coroutineScope
    val lock = Mutex()
    var current: List<Int>? = null
    var cursor = 0
    suspend fun pick(): Int = lock.withLock {
        if (claimedCount == tracks.size) return@withLock DONE
        val o = order()
        if (o !== current) { current = o; cursor = 0 }
        while (cursor < o.size && claimed[o[cursor]]) cursor++
        o.getOrNull(cursor)?.also { claimed[it] = true; claimedCount++ } ?: WAIT
    }
    suspend fun next(): Int? {
        while (true) {
            when (val i = pick()) {
                DONE -> return null
                WAIT -> if (active()) delay(300) else return null
                else -> return i
            }
        }
    }
    repeat(parallelism) {
        launch {
            while (true) {
                val track = tracks[next() ?: break]
                val match = runCatching { SpotifyImporter.matchTrack(track) }.getOrNull()
                val stableId = track.id ?: "${track.title}:${track.artist}"
                val row = match?.copy(
                    thumbnailUrl = match.thumbnailUrl ?: track.imageUrl,
                    setVideoId = track.id?.let(::spotifyTrackUri),
                    localDateAddedSeconds = track.addedAtSeconds,
                ) ?: track.asPendingSong().copy(videoId = SPOTIFY_MISSING_PREFIX + stableId)
                if (!onMatch(track, row)) break
            }
        }
    }
}

/**
 * Streaming counterpart of [matchSpotifyRows]: resolves Spotify tracks incrementally as [tracksFlow]
 * grows page-by-page without waiting for remaining playlist pages to finish downloading. [order] is
 * re-evaluated with the latest snapshot so sort, search filter, and scroll changes take effect live.
 */
suspend fun matchSpotifyRowsStreaming(
    tracksFlow: StateFlow<List<SpotifyTrack>>,
    fetchDone: StateFlow<Boolean>,
    parallelism: Int,
    order: (List<SpotifyTrack>) -> List<Int>,
    active: () -> Boolean = { true },
    isAlreadyMatched: (Int, SpotifyTrack) -> Boolean = { _, _ -> false },
    resolveTrack: suspend (SpotifyTrack) -> Song? = { SpotifyImporter.matchTrack(it) },
    onMatch: (Int, SpotifyTrack, Song) -> Boolean,
) = coroutineScope {
    val lock = Mutex()
    val claimed = HashSet<Int>()
    var checkedUpTo = 0
    var currentSnapshotSize = -1
    var currentOrder: List<Int> = emptyList()
    var cursor = 0

    suspend fun next(): IndexedValue<SpotifyTrack>? {
        while (true) {
            var shouldWait = false
            val picked: IndexedValue<SpotifyTrack>? = lock.withLock {
                val snapshot = tracksFlow.value
                while (checkedUpTo < snapshot.size) {
                    if (isAlreadyMatched(checkedUpTo, snapshot[checkedUpTo])) {
                        claimed.add(checkedUpTo)
                    }
                    checkedUpTo++
                }
                if (fetchDone.value && claimed.size >= snapshot.size) {
                    return@withLock null
                }
                if (snapshot.isEmpty()) {
                    shouldWait = true
                    return@withLock null
                }
                val nextOrder = order(snapshot)
                if (nextOrder !== currentOrder || snapshot.size != currentSnapshotSize) {
                    currentSnapshotSize = snapshot.size
                    currentOrder = nextOrder
                    cursor = 0
                }
                while (cursor < currentOrder.size && claimed.contains(currentOrder[cursor])) {
                    cursor++
                }
                val chosen = currentOrder.getOrNull(cursor)
                if (chosen == null) {
                    shouldWait = true
                    return@withLock null
                }
                claimed.add(chosen)
                IndexedValue(chosen, snapshot[chosen])
            }
            if (picked != null) return picked
            if (!shouldWait || !active()) return null
            delay(150)
        }
    }

    repeat(parallelism) {
        launch {
            while (true) {
                val entry = next() ?: break
                val track = entry.value
                val match = runCatching { resolveTrack(track) }.getOrNull()
                val stableId = track.id ?: "${track.title}:${track.artist}"
                val row = match?.copy(
                    thumbnailUrl = match.thumbnailUrl ?: track.imageUrl,
                    setVideoId = track.id?.let(::spotifyTrackUri),
                    localDateAddedSeconds = track.addedAtSeconds,
                ) ?: track.asPendingSong().copy(videoId = SPOTIFY_MISSING_PREFIX + stableId)
                if (!onMatch(entry.index, track, row)) break
            }
        }
    }
}

/**
 * The Spotify account as the rest of the app sees it: who is signed in, their playlists (cached for Library and
 * the Add to playlist picker), and the edits Raaga offers — add, remove, rename, delete, create, cover, likes.
 */
object SpotifyAccount {
    private val _profile = MutableStateFlow<SpotifyProfile?>(null)
    val profile: StateFlow<SpotifyProfile?> = _profile.asStateFlow()
    private val _playlists = MutableStateFlow<List<SpotifyPlaylist>>(emptyList())

    /** Liked Songs first, then the library's playlists; empty while signed out. */
    val playlists: StateFlow<List<SpotifyPlaylist>> = _playlists.asStateFlow()
    private val _connected = MutableStateFlow(false)

    /** Signed in (a Spotify session is held), whether or not the profile call has succeeded yet. */
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private const val API = "https://api.spotify.com/v1"
    private const val PLAYLIST_SERVICE = "https://spclient.wg.spotify.com/playlist/v2"
    private const val IMAGE_UPLOAD = "https://image-upload.spotify.com/v4/playlist"
    private const val ADD = 2
    private const val REM = 3
    private const val ROOTLIST_READ = 5000
    private const val UPDATE_LIST_ATTRIBUTES = 6
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Reloads profile and playlists; called when Spotify sign-in changes. Signed out clears. */
    suspend fun refresh(connected: Boolean) {
        if (!connected) return clear()
        _connected.value = true
        val cached = PlaylistCache.getSpotifyStateBlocking()
        if (_profile.value == null) {
            cached?.toProfile()?.let { _profile.value = it }
        }
        if (_playlists.value.isEmpty() && cached != null && cached.playlists.isNotEmpty()) {
            _playlists.value = cached.playlists.map { it.toModel() }
        }
        if (NetworkMonitor.isCurrentlyOffline()) return
        runCatching { me() }.onSuccess { _profile.value = it }
        runCatching { SpotifyLibrary.playlists() }.onSuccess { list ->
            if (list.isNotEmpty() || _playlists.value.isEmpty()) {
                _playlists.value = list
            }
            PlaylistCache.saveSpotifyState(_profile.value, list)
        }
        if (_profile.value != null && _playlists.value.isNotEmpty()) {
            PlaylistCache.saveSpotifyState(_profile.value, _playlists.value)
        }
    }

    fun clear() {
        _connected.value = false
        val hidden = AppSettings.homeHiddenSections.value
        if (!hidden.containsAll(SPOTIFY_SECTIONS)) {
            AppSettings.setHomeSections(AppSettings.homeSectionOrder.value, hidden + SPOTIFY_SECTIONS)
        }
        _profile.value = null
        _playlists.value = emptyList()
        _likedOnSpotify.value = emptySet()
        PlaylistCache.clearSpotifyState()
    }

    /** Whether the account may edit [playlist]: its own playlists and Liked Songs. */
    fun owns(playlist: SpotifyPlaylist): Boolean {
        if (playlist.id == SpotifyLibrary.LIKED_ID) return true
        val me = _profile.value ?: return false
        return playlist.ownerId?.let { it == me.id } ?: (playlist.owner == me.displayName)
    }

    /** [owns] for a page id (`spotify:playlist:…`). */
    fun ownsPage(browseId: String): Boolean =
        browseId.startsWith(SPOTIFY_PAGE_PREFIX) &&
            _playlists.value.firstOrNull { SPOTIFY_PAGE_PREFIX + it.id == browseId }?.let(::owns) == true

    data class AddResult(val added: Int, val unmatched: List<String>, val uris: Map<String, String> = emptyMap())

    /** Adds [songs] to [playlistId] (or Liked Songs), matching each YouTube track to Spotify's first. */
    suspend fun add(playlistId: String, songs: List<Song>): AddResult = withContext(Dispatchers.IO) {
        val matched = songs.map { it to spotifyIdOf(it) }
        val ids = matched.mapNotNull { it.second }
        if (playlistId == SpotifyLibrary.LIKED_ID) {
            ids.chunked(50).forEach { setSaved(it, saved = true) }
        } else {
            ids.chunked(100).forEach { chunk ->
                playlistChange(playlistId, op(ADD) {
                    putJsonObject("add") {
                        put("addLast", true)
                        putJsonArray("items") { chunk.forEach { id -> addJsonObject { put("uri", spotifyTrackUri(id)) } } }
                    }
                })
            }
        }
        AddResult(
            ids.size,
            matched.filter { it.second == null }.map { it.first.title },
            matched.mapNotNull { (song, id) -> id?.let { song.videoId to spotifyTrackUri(it) } }.toMap(),
        )
    }

    /** Takes the rows carrying [trackUris] (see [spotifyTrackUri]) out of [playlistId] or Liked Songs. */
    suspend fun remove(playlistId: String, trackUris: List<String>) = withContext(Dispatchers.IO) {
        if (playlistId == SpotifyLibrary.LIKED_ID) {
            trackUris.map { it.substringAfterLast(':') }.chunked(50).forEach { setSaved(it, saved = false) }
        } else {
            trackUris.chunked(100).forEach { chunk ->
                call("DELETE", "$API/playlists/$playlistId/tracks", buildJsonObject {
                    putJsonArray("tracks") { chunk.forEach { uri -> addJsonObject { put("uri", uri) } } }
                })
            }
        }
    }

    suspend fun rename(playlistId: String, name: String) = withContext(Dispatchers.IO) {
        playlistChange(playlistId, nameOp(name))
        _playlists.value = _playlists.value.map { if (it.id == playlistId) it.copy(name = name) else it }
        PlaylistCache.saveSpotifyState(_profile.value, _playlists.value, allowEmptyPlaylists = true)
    }

    suspend fun delete(playlistId: String) = withContext(Dispatchers.IO) {
        val me = _profile.value ?: me().also { _profile.value = it }
        val uri = "spotify:playlist:$playlistId"
        val path = "/user/${encodePath(me.id)}/rootlist"
        val page = playlistService("GET", "$path?decorate=revision&from=0&length=$ROOTLIST_READ", null)
        val at = page["contents"]?.jsonObject?.get("items")?.jsonArray
            ?.indexOfFirst { it.jsonObject.str("uri") == uri }
            ?.takeIf { it >= 0 } ?: error("That playlist isn't in the Spotify library")
        playlistService("POST", "$path/changes", buildJsonObject {
            page.str("revision")?.let { put("baseRevision", it) }
            putJsonArray("deltas") {
                addJsonObject {
                    putJsonArray("ops") {
                        add(op(REM) {
                            putJsonObject("rem") {
                                put("fromIndex", at)
                                put("length", 1)
                                putJsonArray("items") { addJsonObject { put("uri", uri) } }
                            }
                        })
                    }
                    putJsonObject("info") { put("user", me.id); put("timestamp", System.currentTimeMillis().toString()) }
                }
            }
            put("wantResultingRevisions", false)
            put("wantSyncResult", false)
        })
        _playlists.value = _playlists.value.filterNot { it.id == playlistId }
        PlaylistCache.saveSpotifyState(_profile.value, _playlists.value, allowEmptyPlaylists = true)
        PlaylistCache.removePlaylistDetail(null, SPOTIFY_PAGE_PREFIX + playlistId)
    }

    suspend fun create(
        name: String,
        public: Boolean = false,
        songs: List<Song> = emptyList(),
        coverJpeg: ByteArray? = null,
    ): SpotifyPlaylist = withContext(Dispatchers.IO) {
        val me = _profile.value ?: me().also { _profile.value = it }
        val uri = playlistService("POST", "/playlist", buildJsonObject { putJsonArray("ops") { add(nameOp(name)) } })
            .str("uri") ?: error("Spotify did not return the new playlist")
        val id = uri.substringAfterLast(':')
        runCatching { playlistChange(id, nameOp(name)) }
        val now = System.currentTimeMillis().toString()
        listChange("/user/${encodePath(me.id)}/rootlist", op(ADD) {
            putJsonObject("add") {
                put("fromIndex", 0)
                putJsonArray("items") {
                    addJsonObject {
                        put("uri", uri)
                        putJsonObject("attributes") { put("timestamp", now); put("public", public) }
                    }
                }
            }
        }, me.id)
        val playlist = SpotifyPlaylist(
            id = id,
            name = name,
            owner = me.displayName,
            imageUrl = null,
            ownerId = me.id,
        )
        _playlists.value = _playlists.value.let { it.take(1) + playlist + it.drop(1) }
        PlaylistCache.saveSpotifyState(_profile.value, _playlists.value, allowEmptyPlaylists = true)
        if (songs.isNotEmpty()) add(playlist.id, songs)
        coverJpeg?.let { setCover(playlist.id, it) }
        playlist
    }

    const val MAX_COVER_BASE64 = 256 * 1024

    suspend fun setCover(playlistId: String, jpeg: ByteArray) = withContext(Dispatchers.IO) {
        val token = json.parseToJsonElement(callText("POST", IMAGE_UPLOAD, jpeg, "image/jpeg")).jsonObject
            .str("uploadToken") ?: error("Spotify gave no upload token")
        val picture = playlistService(
            "POST",
            "/playlist/${encodePath(playlistId)}/register-image",
            buildJsonObject { put("uploadToken", token) },
        ).str("picture") ?: error("Spotify did not register the picture")
        playlistChange(playlistId, op(UPDATE_LIST_ATTRIBUTES) {
            putJsonObject("updateListAttributes") { putJsonObject("newAttributes") { putJsonObject("values") { put("picture", picture) } } }
        })
    }

    enum class LikeSync { OFF, SYNCED, NO_MATCH, FAILED }

    private val matched = MutableStateFlow<Map<String, String?>>(emptyMap())
    private val seen = MutableStateFlow<Map<String, Song>>(emptyMap())
    private val _likedOnSpotify = MutableStateFlow<Set<String>>(emptySet())
    val likedOnSpotify: StateFlow<Set<String>> = _likedOnSpotify.asStateFlow()

    private val likeSyncOn: Boolean
        get() = AppSettings.spotifyLikeSync.value && _connected.value

    private suspend fun matchedId(song: Song): String? {
        matched.value.let { if (song.videoId in it) return it[song.videoId] }
        return spotifyIdOf(song).also { id -> matched.update { it + (song.videoId to id) } }
    }

    suspend fun checkLiked(song: Song) = withContext(Dispatchers.IO) {
        if (!likeSyncOn || song.videoId.isBlank()) return@withContext
        seen.update { it + (song.videoId to song) }
        val id = matchedId(song) ?: return@withContext
        val liked = runCatching { isSaved(id) }.getOrNull() ?: return@withContext
        _likedOnSpotify.update { if (liked) it + song.videoId else it - song.videoId }
        if (liked) LikeState.rememberStated(song.videoId, LikeStatus.LIKE)
    }

    suspend fun syncLike(videoId: String, liked: Boolean, song: Song? = null): LikeSync = withContext(Dispatchers.IO) {
        if (!likeSyncOn) return@withContext LikeSync.OFF
        val track = song?.takeIf { it.title.isNotBlank() } ?: seen.value[videoId]
            ?: YtMusicRepository.trackLinks(videoId).getOrNull()
            ?: return@withContext LikeSync.FAILED
        val id = matchedId(track)
            ?: return@withContext if (liked) LikeSync.NO_MATCH else LikeSync.SYNCED
        runCatching { setSaved(listOf(id), saved = liked) }.fold(
            onSuccess = {
                _likedOnSpotify.update { if (liked) it + videoId else it - videoId }
                LikeSync.SYNCED
            },
            onFailure = { LikeSync.FAILED },
        )
    }

    private val PROFILE = SpotifyLibrary.Op("profileAttributes", "08ffb4730af3746e04a8301396f20875dbbce10c75243803091a9274eacc8ac0")
    private val ACCOUNT = SpotifyLibrary.Op("accountAttributes", "be4ce359daee01463ddb8e77536220e108e3d28105e12199f244d7a5954e9d14")
    private val SAVE = SpotifyLibrary.Op("addToLibrary", "896ebcb47815681340860d121cb5d494e157e2a78d3950385cd54e0393c67148")
    private val UNSAVE = SpotifyLibrary.Op("removeFromLibrary", "896ebcb47815681340860d121cb5d494e157e2a78d3950385cd54e0393c67148")
    private val IN_LIBRARY = SpotifyLibrary.Op("areEntitiesInLibrary", "134337999233cc6fdd6b1e6dbf94841409f04a946c5c7b744b09ba0dfe5a85ed")
    private val SEARCH = SpotifyLibrary.Op("searchTracks", "b02683192a98dde7966b5e6655a79eeb62713eab703eda9902c932818dd52751")

    private suspend fun me(): SpotifyProfile = withContext(Dispatchers.IO) {
        runCatching {
            val profile = parseProfile(SpotifyLibrary.query(PROFILE, buildJsonObject {}))
                ?: error("Spotify profile was empty")
            val country = runCatching { parseCountry(SpotifyLibrary.query(ACCOUNT, buildJsonObject {})) }.getOrNull()
            profile.copy(country = country)
        }.getOrElse { webApiMe() }
    }

    private suspend fun webApiMe(): SpotifyProfile {
        val root = json.parseToJsonElement(call("GET", "$API/me", null)).jsonObject
        return SpotifyProfile(
            id = root.str("id") ?: error("Spotify profile had no id"),
            displayName = root.str("display_name")?.takeIf { it.isNotBlank() } ?: root.str("id").orEmpty(),
            imageUrl = root["images"]?.jsonArray?.map { it.jsonObject }?.maxByOrNull { it.int("width") ?: 0 }?.str("url"),
            country = root.str("country")?.takeIf { it.length == 2 }?.uppercase(),
        )
    }

    private suspend fun setSaved(ids: List<String>, saved: Boolean) {
        runCatching {
            SpotifyLibrary.query(
                if (saved) SAVE else UNSAVE,
                buildJsonObject { putJsonArray("libraryItemUris") { ids.forEach { add(spotifyTrackUri(it)) } } },
            )
        }.getOrElse {
            call(if (saved) "PUT" else "DELETE", "$API/me/tracks", buildJsonObject { putJsonArray("ids") { ids.forEach(::add) } })
        }
    }

    private suspend fun isSaved(id: String): Boolean =
        runCatching {
            parseSaved(SpotifyLibrary.query(IN_LIBRARY, buildJsonObject { putJsonArray("uris") { add(spotifyTrackUri(id)) } }))
                ?: error("no answer")
        }.getOrElse {
            json.parseToJsonElement(call("GET", "$API/me/tracks/contains?ids=$id", null))
                .jsonArray.firstOrNull()?.jsonPrimitive?.contentOrNull == "true"
        }

    private suspend fun spotifyIdOf(song: Song): String? {
        song.setVideoId?.takeIf { it.startsWith("spotify:track:") }?.let { return it.substringAfterLast(':') }
        val target = TrackMatcher.targetOf(song)
        for (query in TrackMatcher.queries(target)) {
            val candidates = runCatching { searchTracks(query) }.getOrNull().orEmpty()
            TrackMatcher.best(candidates, target)?.let { return it.videoId }
        }
        return null
    }

    private suspend fun searchTracks(query: String): List<Song> = runCatching {
        parseSearchTracks(
            SpotifyLibrary.query(SEARCH, buildJsonObject {
                put("searchTerm", query)
                put("offset", 0)
                put("limit", 10)
                put("numberOfTopResults", 20)
                put("includeAudiobooks", false)
                put("includePreReleases", false)
                put("includeAlbumPreReleases", false)
                put("includeAuthors", false)
                put("includeEpisodeContentRatingsV2", false)
            }),
        ).takeIf { it.isNotEmpty() } ?: error("no results")
    }.getOrElse {
        val url = "$API/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("type", "track")
            .addQueryParameter("limit", "10")
            .build()
            .toString()
        json.parseToJsonElement(call("GET", url, null)).jsonObject["tracks"]?.jsonObject?.get("items")?.jsonArray
            .orEmpty().mapNotNull { element ->
                val t = element.jsonObject
                val id = t.str("id") ?: return@mapNotNull null
                spotifySong(id, t.str("name").orEmpty(), t["artists"]?.jsonArray?.mapNotNull { it.jsonObject.str("name") }.orEmpty(), t.int("duration_ms") ?: 0, t["album"]?.jsonObject?.str("name"))
            }
    }

    private suspend fun playlistService(method: String, path: String, body: JsonObject?): JsonObject {
        val text = call(method, PLAYLIST_SERVICE + path, body)
        return if (text.isBlank()) JsonObject(emptyMap()) else json.parseToJsonElement(text).jsonObject
    }

    private suspend fun listChange(path: String, op: JsonObject, user: String? = null) {
        repeat(2) { attempt ->
            val revision = playlistService("GET", "$path?decorate=revision&length=0", null).str("revision")
            val sent = runCatching {
                playlistService("POST", "$path/changes", buildJsonObject {
                    revision?.let { put("baseRevision", it) }
                    putJsonArray("deltas") {
                        addJsonObject {
                            putJsonArray("ops") { add(op) }
                            putJsonObject("info") {
                                user?.let { put("user", it) }
                                put("timestamp", System.currentTimeMillis().toString())
                            }
                        }
                    }
                    put("wantResultingRevisions", false)
                    put("wantSyncResult", false)
                })
            }
            if (sent.isSuccess) return
            val conflict = sent.exceptionOrNull()?.message?.contains("(409)") == true
            if (!conflict || attempt == 1) throw sent.exceptionOrNull()!!
        }
    }

    private suspend fun playlistChange(playlistId: String, op: JsonObject) =
        listChange("/playlist/${encodePath(playlistId)}", op, _profile.value?.id)

    private fun op(kind: Int, body: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) =
        buildJsonObject { put("kind", kind); body() }

    private fun nameOp(name: String) = op(UPDATE_LIST_ATTRIBUTES) {
        putJsonObject("updateListAttributes") { putJsonObject("newAttributes") { putJsonObject("values") { put("name", name) } } }
    }

    private suspend fun call(method: String, url: String, body: JsonObject?): String =
        callText(method, url, body?.toString()?.toByteArray(StandardCharsets.UTF_8), body?.let { "application/json; charset=utf-8" })

    private suspend fun callText(method: String, url: String, body: ByteArray?, contentType: String?): String {
        val headers = SpotifyLibrary.authHeaders()
        val requestBody = body?.toRequestBody(contentType?.toMediaType())
        val builder = Request.Builder().url(url).method(method, requestBody)
        headers.forEach { (k, v) -> builder.header(k, v) }
        return Http.client.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("Spotify refused the change (${response.code}): ${text.take(300)}")
            }
            text
        }
    }

    private fun encodePath(segment: String): String =
        URLEncoder.encode(segment, StandardCharsets.UTF_8.name()).replace("+", "%20")
}

private fun JsonObject.str(key: String): String? =
    this[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.contentOrNull

private fun JsonObject.int(key: String): Int? =
    this[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull

private const val DONE = -1
private const val WAIT = -2

private fun spotifySong(id: String, title: String, artists: List<String>, ms: Int, album: String?) = Song(
    videoId = id,
    title = title,
    artist = artists.joinToString(", "),
    thumbnailUrl = null,
    durationText = ms.takeIf { it > 0 }?.let { "${it / 60000}:${(it / 1000 % 60).toString().padStart(2, '0')}" },
    albumName = album,
)

private fun JsonObject.child(key: String): JsonObject? = this[key] as? JsonObject

internal fun parseProfile(root: JsonObject): SpotifyProfile? {
    val profile = root.child("data")?.child("me")?.child("profile") ?: return null
    val id = profile.str("uri")?.substringAfterLast(':') ?: profile.str("username") ?: return null
    val avatar = (profile.child("avatar")?.get("sources") as? JsonArray)
        ?.mapNotNull { it as? JsonObject }?.maxByOrNull { it.int("width") ?: 0 }?.str("url")
    return SpotifyProfile(id = id, displayName = profile.str("name")?.takeIf { it.isNotBlank() } ?: id, imageUrl = avatar)
}

internal fun parseCountry(root: JsonObject): String? =
    root.child("data")?.child("me")?.child("account")?.str("country")?.takeIf { it.length == 2 }?.uppercase()

internal fun parseSaved(root: JsonObject): Boolean? {
    fun find(node: JsonElement): Boolean? = when (node) {
        is JsonObject -> (node["saved"] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull()
            ?: node.values.firstNotNullOfOrNull(::find)
        is JsonArray -> node.firstNotNullOfOrNull(::find)
        else -> null
    }
    return root["data"]?.let(::find)
}

internal fun parseSearchTracks(root: JsonObject): List<Song> {
    val items = root.child("data")?.child("searchV2")?.child("tracksV2")?.get("items") as? JsonArray
    return items.orEmpty().mapNotNull { element ->
        val wrapper = (element as? JsonObject)?.child("item") ?: element as? JsonObject ?: return@mapNotNull null
        val t = wrapper.child("data") ?: wrapper
        val id = t.str("uri")?.takeIf { it.startsWith("spotify:track:") }?.substringAfterLast(':') ?: return@mapNotNull null
        val artists = (t.child("artists")?.get("items") as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.child("profile")?.str("name") }
        spotifySong(
            id,
            t.str("name").orEmpty(),
            artists,
            t.child("duration")?.int("totalMilliseconds") ?: 0,
            t.child("albumOfTrack")?.str("name"),
        )
    }
}
