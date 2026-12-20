package com.music.raaga.data.spotify

import com.music.raaga.data.Http
import com.music.raaga.data.YtMusicRepository
import com.music.raaga.data.model.SearchFilter
import com.music.raaga.data.model.SearchResult
import com.music.raaga.data.model.Song
import com.music.raaga.data.sources.TrackMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Single track metadata extracted from a Spotify playlist. */
data class SpotifyImportTrack(
    val title: String,
    val artist: String,
    val album: String? = null,
)

/** The result of fetching and resolving a Spotify playlist's tracks. */
data class SpotifyImportResult(
    val title: String,
    val description: String,
    val thumbnailUrl: String?,
    val totalTracks: Int,
    val resolvedVideoIds: List<String>,
    val unmatchedTracks: List<SpotifyImportTrack>,
)

object SpotifyImporter {

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /** A Spotify playlist id is 22 base-62 characters. */
    private val PLAYLIST_ID = Regex("""[A-Za-z0-9]{22}""")

    private fun isSpotifyHost(host: String) =
        host == "spotify.com" || host.endsWith(".spotify.com")

    /** Parses a raw user string or link into a Spotify playlist ID if valid. */
    fun extractPlaylistId(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null

        if (trimmed.startsWith("spotify:playlist:")) {
            val id = trimmed.removePrefix("spotify:playlist:").substringBefore("?").substringBefore("/")
            return id.takeIf { PLAYLIST_ID.matches(it) }
        }

        val uri = runCatching { java.net.URI(trimmed) }.getOrNull() ?: return null
        if (uri.scheme?.lowercase() !in setOf("http", "https")) return null
        if (!isSpotifyHost(uri.host?.lowercase().orEmpty())) return null
        val segments = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
        val playlistIdx = segments.indexOf("playlist")
        if (playlistIdx == -1 || playlistIdx + 1 >= segments.size) return null
        return segments[playlistIdx + 1].takeIf { PLAYLIST_ID.matches(it) }
    }

    /**
     * Fetches public Spotify playlist details from Spotify's embed endpoint.
     */
    suspend fun fetchPlaylistTracks(playlistId: String): Pair<String, List<SpotifyImportTrack>> =
        withContext(Dispatchers.IO) {
            val url = "https://open.spotify.com/embed/playlist/$playlistId"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()

            val html = Http.client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful || body.isBlank()) {
                    error("Failed to load Spotify playlist (HTTP ${response.code})")
                }
                body
            }

            // Extract <script id="__NEXT_DATA__" type="application/json">...</script>
            val scriptRegex = Regex("""<script id="__NEXT_DATA__" type="application/json">(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
            val match = scriptRegex.find(html)
                ?: error("Could not parse Spotify playlist metadata. Make sure the playlist is public.")

            val jsonString = match.groupValues[1]
            val root = json.parseToJsonElement(jsonString).jsonObject

            val props = root["props"]?.jsonObject
                ?.get("pageProps")?.jsonObject
            val stateData = props?.get("state")?.jsonObject
                ?.get("data")?.jsonObject
                ?.get("entity")?.jsonObject
                ?: props?.get("entity")?.jsonObject
                ?: error("Spotify playlist entity missing or private")

            val playlistTitle = stateData["name"]?.jsonPrimitive?.content
                ?: stateData["title"]?.jsonPrimitive?.content
                ?: "Imported Spotify Playlist"

            val trackListJson = stateData["trackList"]?.jsonArray
                ?: stateData["tracks"]?.jsonArray
                ?: JsonArray(emptyList())

            val tracks = mutableListOf<SpotifyImportTrack>()
            for (element in trackListJson) {
                val obj = element.jsonObject
                val title = obj["title"]?.jsonPrimitive?.content
                    ?: obj["name"]?.jsonPrimitive?.content
                    ?: continue
                val subtitle = obj["subtitle"]?.jsonPrimitive?.content
                    ?: obj["artists"]?.jsonArray?.joinToString(", ") {
                        it.jsonObject["name"]?.jsonPrimitive?.content.orEmpty()
                    }
                    ?: ""
                if (title.isNotBlank()) {
                    tracks.add(SpotifyImportTrack(title = title.trim(), artist = subtitle.trim()))
                }
            }

            if (tracks.isEmpty()) {
                error("No tracks found in public Spotify playlist.")
            }

            // The embed page stops at its first 100 tracks. The web player's
            // own query, with the anonymous token the embed hands out, pages
            // through the rest; if it refuses, the 100 already read stand.
            if (tracks.size >= EMBED_TRACK_LIMIT) {
                val token = props?.get("state")?.jsonObject
                    ?.get("settings")?.jsonObject
                    ?.get("session")?.jsonObject
                    ?.get("accessToken")?.jsonPrimitive?.content
                if (token != null) {
                    runCatching { fetchRemainingTracks(playlistId, token, tracks.size) }
                        .getOrNull()
                        ?.let { tracks.addAll(it) }
                }
            }

            Pair(playlistTitle, tracks)
        }

    private val KNOWN_LANGUAGES = listOf(
        "Tamil", "Telugu", "Kannada", "Malayalam", "Hindi",
        "English", "Punjabi", "Marathi", "Bengali", "Bhojpuri", "Gujarati",
    )

    private fun normalizeLanguage(language: String?): String? =
        language?.trim()?.takeIf {
            it.isNotBlank() &&
                !it.equals("All", ignoreCase = true) &&
                !it.equals("No Preference", ignoreCase = true) &&
                !it.equals("Multilingual", ignoreCase = true)
        }

    private fun filterConflictingLanguages(candidates: List<Song>, language: String): List<Song> {
        val conflicting = KNOWN_LANGUAGES.filter { !it.equals(language, ignoreCase = true) }
        return candidates.filter { candidate ->
            val meta = "${candidate.title} ${candidate.artist} ${candidate.albumName.orEmpty()}".lowercase()
            conflicting.none { other ->
                val l = other.lowercase()
                meta.contains("($l)") ||
                    meta.contains("[$l]") ||
                    meta.contains("$l version") ||
                    meta.contains("$l song") ||
                    meta.contains("- $l")
            }
        }
    }

    /**
     * Resolves a Spotify track to its YouTube Music counterpart without vetoing
     * on duration (InnerTube results may be longer music videos with intros/outros).
     * Requires exact cleaned title, matching version markers, a shared artist,
     * and non-conflicting movie/album — optionally disambiguating by [language]
     * (BitChord-style query hint + conflicting-language rejection). Never blindly
     * falls back to the search engine's first row.
     */
    internal suspend fun resolveByMetadata(
        title: String,
        artist: String,
        album: String? = null,
        language: String? = null,
        search: suspend (query: String, filter: SearchFilter) -> List<Song> = { query, filter ->
            YtMusicRepository.search(query, filter, anonymous = true, waitForAiCheck = false).getOrNull()
                ?.mapNotNull { row ->
                    when (row) {
                        is SearchResult.Track -> row.song
                        is SearchResult.TopTrack -> row.song
                        else -> null
                    }
                }
                .orEmpty()
        },
    ): Song? {
        val cleanLang = normalizeLanguage(language)
        val target = TrackMatcher.Target(
            title = title,
            artist = artist,
            durationSec = null,
            album = album,
        )
        val baseQueries = TrackMatcher.spotifyQueries(target).ifEmpty {
            listOf(listOf(title, artist).filter { it.isNotBlank() }.joinToString(" ").trim())
                .filter { it.isNotEmpty() }
        }
        val queries = if (cleanLang != null) {
            val withLang = baseQueries.firstOrNull()?.let { "$it $cleanLang" }
            listOfNotNull(withLang) + baseQueries
        } else {
            baseQueries
        }.distinct()

        fun pickStrict(candidates: List<Song>): Song? {
            if (cleanLang == null) return TrackMatcher.bestStrict(candidates, target)
            val filtered = filterConflictingLanguages(candidates, cleanLang)
            return TrackMatcher.bestStrict(filtered, target)
        }

        for (query in queries) {
            val candidates = search(query, SearchFilter.SONGS)
            val hit = pickStrict(candidates)
            if (hit != null) return hit
        }
        for (query in queries) {
            val candidates = search(query, SearchFilter.SONGS)
            val hit = pickStrict(candidates)
            if (hit != null) return hit
        }
        val videoQueries = (listOfNotNull(queries.firstOrNull()) + TrackMatcher.queries(target).take(1)).distinct()
        for (videoQuery in videoQueries) {
            val videoCandidates = search(videoQuery, SearchFilter.VIDEOS)
            val videoHit = pickStrict(videoCandidates)
            if (videoHit != null) return videoHit
        }
        return if (cleanLang != null) {
            // If every result lacked matching language tags, still reject wrong songs strictly.
            for (query in baseQueries) {
                val fallbackHit = TrackMatcher.bestStrict(search(query, SearchFilter.SONGS), target)
                if (fallbackHit != null) return fallbackHit
            }
            for (videoQuery in TrackMatcher.queries(target).take(1)) {
                val videoFallback = TrackMatcher.bestStrict(search(videoQuery, SearchFilter.VIDEOS), target)
                if (videoFallback != null) return videoFallback
            }
            null
        } else {
            null
        }
    }

    private val matchCache = ConcurrentHashMap<String, Song>()
    private val cacheLoaded = AtomicBoolean(false)
    @Volatile
    private var cacheFile: File? = null
    private val cacheWriteLock = Any()
    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var persistJob: Job? = null

    fun initCache(file: File) {
        cacheFile = file
        if (!cacheLoaded.compareAndSet(false, true)) return
        runCatching {
            if (!file.exists()) return
            val root = json.parseToJsonElement(file.readText()).jsonObject
            for ((key, value) in root) {
                val obj = value.jsonObject
                val videoId = obj["videoId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
                val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: continue
                val artist = obj["artist"]?.jsonPrimitive?.contentOrNull.orEmpty()
                matchCache[key] = Song(
                    videoId = videoId,
                    title = title,
                    artist = artist,
                    thumbnailUrl = obj["thumbnailUrl"]?.jsonPrimitive?.contentOrNull,
                    durationText = obj["durationText"]?.jsonPrimitive?.contentOrNull,
                    albumName = obj["albumName"]?.jsonPrimitive?.contentOrNull,
                    isExplicit = obj["isExplicit"]?.jsonPrimitive?.booleanOrNull,
                    isVideo = obj["isVideo"]?.jsonPrimitive?.booleanOrNull ?: false,
                )
            }
        }
    }

    private fun cacheKey(
        trackId: String?,
        title: String,
        artist: String,
        album: String?,
        cleanLang: String?,
    ): String {
        val base = trackId?.takeIf { it.isNotBlank() }
            ?: "${title.trim().lowercase(Locale.ROOT)}|${artist.trim().lowercase(Locale.ROOT)}|${album.orEmpty().trim().lowercase(Locale.ROOT)}"
        return "$base|${cleanLang.orEmpty()}"
    }

    fun cachedMatch(track: SpotifyTrack, language: String? = null): Song? {
        val key = cacheKey(track.id, track.title, track.artist, track.album, normalizeLanguage(language))
        val hit = matchCache[key] ?: return null
        return hit.copy(
            thumbnailUrl = hit.thumbnailUrl ?: track.imageUrl,
            setVideoId = track.id?.let(::spotifyTrackUri),
            localDateAddedSeconds = track.addedAtSeconds,
        )
    }

    fun resolveRow(track: SpotifyTrack, language: String? = null): Song =
        cachedMatch(track, language) ?: track.asPendingSong()

    internal fun storeMatch(track: SpotifyTrack, song: Song, language: String? = null) {
        if (song.videoId.isBlank() || song.videoId.startsWith("sp:") || song.videoId.startsWith("sp-miss:")) return
        val key = cacheKey(track.id, track.title, track.artist, track.album, normalizeLanguage(language))
        matchCache[key] = song
        val target = cacheFile ?: return
        persistJob?.cancel()
        persistJob = cacheScope.launch {
            delay(1_000L)
            runCatching {
                synchronized(cacheWriteLock) {
                    target.parentFile?.mkdirs()
                    val snapshot = buildJsonObject {
                        for ((k, s) in matchCache) {
                            put(
                                k,
                                buildJsonObject {
                                    put("videoId", s.videoId)
                                    put("title", s.title)
                                    put("artist", s.artist)
                                    s.thumbnailUrl?.let { put("thumbnailUrl", it) }
                                    s.durationText?.let { put("durationText", it) }
                                    s.albumName?.let { put("albumName", it) }
                                    s.isExplicit?.let { put("isExplicit", it) }
                                    if (s.isVideo) put("isVideo", true)
                                },
                            )
                        }
                    }
                    target.writeText(snapshot.toString())
                }
            }
        }
    }

    /**
     * The YouTube Music song that is [track], or null if no candidate matches
     * title, version tags, and artist (duration is intentionally not vetoed so
     * music-video counterparts can match).
     */
    suspend fun matchTrack(track: SpotifyTrack): Song? {
        cachedMatch(track)?.let { return it }
        val hit = resolveByMetadata(
            title = track.title,
            artist = track.artist,
            album = track.album,
        )
        if (hit != null) storeMatch(track, hit)
        return hit
    }

    /** Tracks the embed page lists before it cuts off. */
    private const val EMBED_TRACK_LIMIT = 100
    private const val PAGE_SIZE = 100
    private const val PATHFINDER_URL = "https://api-partner.spotify.com/pathfinder/v1/query"
    private const val FETCH_PLAYLIST_HASH = "19ff1327c29e99c208c86d7a9d8f1929cfdf3d3202a0ff4253c821f1901aa94d"

    /** Tracks from [start] to the end of the playlist, a page at a time. */
    private fun fetchRemainingTracks(
        playlistId: String,
        token: String,
        start: Int,
    ): List<SpotifyImportTrack> {
        val out = mutableListOf<SpotifyImportTrack>()
        var offset = start
        while (true) {
            val variables = """{"uri":"spotify:playlist:$playlistId","offset":$offset,"limit":$PAGE_SIZE,"enableWatchFeedEntrypoint":false}"""
            val extensions = """{"persistedQuery":{"version":1,"sha256Hash":"$FETCH_PLAYLIST_HASH"}}"""
            val url = PATHFINDER_URL.toHttpUrl().newBuilder()
                .addQueryParameter("operationName", "fetchPlaylist")
                .addQueryParameter("variables", variables)
                .addQueryParameter("extensions", extensions)
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Authorization", "Bearer $token")
                .header("App-platform", "WebPlayer")
                .header("Accept", "application/json")
                .build()
            val body = Http.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                response.body?.string().orEmpty()
            }
            val content = json.parseToJsonElement(body).jsonObject["data"]?.jsonObject
                ?.get("playlistV2")?.jsonObject?.get("content")?.jsonObject
                ?: break
            val items = content["items"]?.jsonArray ?: break
            for (item in items) {
                val data = item.jsonObject["itemV2"]?.jsonObject?.get("data")?.jsonObject ?: continue
                val title = data["name"]?.jsonPrimitive?.content?.trim().orEmpty()
                if (title.isEmpty()) continue
                val artist = data["artists"]?.jsonObject?.get("items")?.jsonArray
                    ?.mapNotNull { it.jsonObject["profile"]?.jsonObject?.get("name")?.jsonPrimitive?.content }
                    ?.joinToString(", ")
                    .orEmpty()
                val album = data["albumOfTrack"]?.jsonObject?.get("name")?.jsonPrimitive?.content?.trim()
                    ?.takeIf { it.isNotEmpty() }
                out.add(SpotifyImportTrack(title = title, artist = artist, album = album))
            }
            val total = content["totalCount"]?.jsonPrimitive?.content?.toIntOrNull() ?: break
            offset += items.size
            if (items.isEmpty() || offset >= total) break
        }
        return out
    }

    /**
     * Resolves a list of Spotify tracks to full Song objects using Innertube search.
     * Optionally disambiguates multi-language releases by [language].
     * Reports real-time progress via [onProgress].
     */
    suspend fun resolveToSongs(
        tracks: List<SpotifyImportTrack>,
        language: String? = null,
        onProgress: (completed: Int, total: Int) -> Unit,
    ): Pair<List<Song>, List<SpotifyImportTrack>> = coroutineScope {
        val total = tracks.size
        val completedCount = AtomicInteger(0)
        val semaphore = Semaphore(4) // Bounded concurrency for search queries

        val deferredResults = tracks.map { track ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    val matchedSong = resolveByMetadata(
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        language = language,
                    )

                    val done = completedCount.incrementAndGet()
                    onProgress(done, total)

                    if (matchedSong != null) {
                        Pair(matchedSong, null)
                    } else {
                        Pair(null, track)
                    }
                }
            }
        }

        val results = deferredResults.awaitAll()
        val songs = results.mapNotNull { it.first }
        val unmatched = results.mapNotNull { it.second }

        Pair(songs, unmatched)
    }
}
