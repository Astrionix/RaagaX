package com.music.raaga.desktop

import com.music.raaga.data.model.BrowseItem
import com.music.raaga.data.model.SearchFilter
import com.music.raaga.data.model.SearchResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.prefs.Preferences

/**
 * Lazy per-artist portrait, browseId, and MusicBrainz genre lookup for Desktop Wrapped.
 *
 * Strictly inert during app startup and idle playback: network work starts only when Wrapped
 * explicitly calls [noticed], preserving the desktop idle RAM budget.
 */
internal object DesktopArtistFacts {

    private val preferences: Preferences = Preferences.userRoot().node("com.music.raaga.desktop.stats")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val known = ConcurrentHashMap<String, StoredArtist>()
    private val queued = ConcurrentHashMap.newKeySet<String>()
    private val requests = Channel<String>(Channel.UNLIMITED)

    @Volatile
    private var loaded = false

    @Volatile
    private var workerStarted = false

    @Volatile
    private var dirty = false

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            runCatching {
                val raw = DesktopPreferenceChunks.read(preferences, KEY_ARTIST_FACTS).orEmpty()
                if (raw.isNotBlank()) {
                    val stored = json.decodeFromString(Stored.serializer(), raw)
                    stored.artists.forEach { entry ->
                        val normalized = if (entry.genres.isEmpty()) entry.copy(genresAt = 0L) else entry
                        known[normalized.key] = normalized
                    }
                }
            }
            loaded = true
        }
    }

    private fun ensureWorker() {
        if (workerStarted) return
        synchronized(this) {
            if (workerStarted) return
            workerStarted = true
            scope.launch {
                worker()
            }
            scope.launch {
                while (true) {
                    delay(SAVE_INTERVAL_MS)
                    saveIfDirty()
                }
            }
        }
    }

    fun imageFor(artist: String): String? {
        ensureLoaded()
        return known[key(artist)]?.image
    }

    fun browseIdFor(artist: String): String? {
        ensureLoaded()
        return known[key(artist)]?.browseId
    }

    fun genresFor(artist: String): List<String> {
        ensureLoaded()
        return known[key(artist)]?.genres.orEmpty()
    }

    /** Queues missing artist card/genre lookups in the background when Wrapped is opened. */
    fun noticed(artists: List<String>) {
        ensureLoaded()
        ensureWorker()
        artists.forEach { name ->
            val trimmed = name.trim()
            val k = key(trimmed)
            if (k.isBlank() || trimmed.length > MAX_NAME_LENGTH) return@forEach
            val existing = known[k]
            val now = System.currentTimeMillis()
            val staleGenres = existing == null || (existing.genres.isEmpty() && now - existing.genresAt > TimeUnit.DAYS.toMillis(RETRY_DAYS))
            val missingCard = existing == null || (existing.image == null && existing.browseId == null && now - existing.cardAt > TimeUnit.DAYS.toMillis(RETRY_DAYS))
            if ((staleGenres || missingCard) && queued.add(k)) {
                requests.trySend(trimmed)
            }
        }
    }

    private suspend fun worker() {
        var lastMusicBrainzMs = 0L
        for (name in requests) {
            val k = key(name)
            val existing = known[k] ?: StoredArtist(key = k)
            val now = System.currentTimeMillis()
            var updated = existing

            if (existing.image == null || existing.browseId == null) {
                if (now - existing.cardAt > TimeUnit.DAYS.toMillis(RETRY_DAYS)) {
                    val card = fetchArtistCard(name)
                    updated = updated.copy(
                        image = card?.thumbnailUrl ?: existing.image,
                        browseId = card?.browseId ?: existing.browseId,
                        cardAt = System.currentTimeMillis(),
                    )
                }
            }

            if (updated.genres.isEmpty() && now - existing.genresAt > TimeUnit.DAYS.toMillis(RETRY_DAYS)) {
                val wait = REQUEST_SPACING_MS - (System.currentTimeMillis() - lastMusicBrainzMs)
                if (wait > 0L) delay(wait)
                lastMusicBrainzMs = System.currentTimeMillis()
                val fetchedGenres = fetchMusicBrainzGenres(name)
                updated = updated.copy(
                    genres = fetchedGenres,
                    genresAt = System.currentTimeMillis(),
                )
            }

            if (updated != existing) {
                known[k] = updated
                dirty = true
                _revision.value++
            }
        }
    }

    private suspend fun fetchArtistCard(name: String): BrowseItem? = runCatching {
        val wanted = key(name)
        val rows = DesktopSearchClient.search(name, SearchFilter.ARTISTS).getOrNull().orEmpty()
            .filterIsInstance<SearchResult.Browse>()
            .map { it.item }
        rows.firstOrNull { key(it.title) == wanted } ?: rows.firstOrNull { it.browseId.isNotBlank() }
    }.getOrNull()

    private fun fetchMusicBrainzGenres(name: String): List<String> = runCatching {
        val query = "artist:\"" + name.trim().replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val url = URI("https://musicbrainz.org/ws/2/artist/?query=$encoded&fmt=json&limit=$SEARCH_LIMIT").toURL()
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 6_000
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (conn.responseCode !in 200..299) return emptyList()
            val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            genresFromMusicBrainz(body, name)
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(emptyList())

    internal fun genresFromMusicBrainz(body: String, name: String): List<String> {
        val artists = runCatching {
            Json.parseToJsonElement(body).jsonObject["artists"]?.jsonArray
        }.getOrNull() ?: return emptyList()
        val wanted = key(name)
        val match = artists.map { it.jsonObject }.firstOrNull { artist ->
            val names = listOfNotNull(
                artist["name"]?.jsonPrimitive?.content,
                artist["sort-name"]?.jsonPrimitive?.content,
            ) + artist["aliases"]?.jsonArray.orEmpty().mapNotNull { alias ->
                alias.jsonObject["name"]?.jsonPrimitive?.content
            }
            names.any { key(it) == wanted }
        } ?: return emptyList()

        return match["tags"]?.jsonArray.orEmpty()
            .map { it.jsonObject }
            .sortedByDescending { it["count"]?.jsonPrimitive?.intOrNull ?: 0 }
            .mapNotNull { it["name"]?.jsonPrimitive?.content }
            .asSequence()
            .mapNotNull(::canonicalGenre)
            .distinct()
            .take(MAX_GENRES_PER_ARTIST)
            .toList()
    }

    internal fun canonicalGenre(tag: String): String? {
        val cleaned = tag.trim().lowercase(Locale.ROOT)
            .replace('-', ' ')
            .replace("&", "and")
            .replace(Regex("[^a-z0-9 ]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty()) return null
        return VOCABULARY[cleaned] ?: VOCABULARY[ALIASES[cleaned] ?: return null]
    }

    private fun saveIfDirty() {
        if (!loaded || !dirty) return
        dirty = false
        runCatching {
            val stored = Stored(
                artists = known.values
                    .sortedByDescending { maxOf(it.cardAt, it.genresAt) }
                    .take(MAX_ARTISTS),
            )
            DesktopPreferenceChunks.write(
                preferences,
                KEY_ARTIST_FACTS,
                json.encodeToString(Stored.serializer(), stored),
            )
        }
    }

    private fun key(artist: String): String = artist.trim().lowercase(Locale.ROOT)

    @Serializable
    private data class Stored(val version: Int = 1, val artists: List<StoredArtist> = emptyList())

    @Serializable
    private data class StoredArtist(
        val key: String,
        val genres: List<String> = emptyList(),
        val genresAt: Long = 0L,
        val image: String? = null,
        val browseId: String? = null,
        val cardAt: Long = 0L,
    )

    private const val KEY_ARTIST_FACTS = "artist_facts_v1"
    private const val USER_AGENT = "RaagaDesktop/2.1.5 ( https://github.com/Astrionix/RaagaX )"
    private const val SEARCH_LIMIT = 5
    private const val MAX_NAME_LENGTH = 120
    private const val MAX_GENRES_PER_ARTIST = 2
    private const val MAX_ARTISTS = 400
    private const val REQUEST_SPACING_MS = 1_500L
    private const val SAVE_INTERVAL_MS = 5_000L
    private const val RETRY_DAYS = 14L

    private val SPELLINGS = mapOf(
        "randb" to "R&B",
        "edm" to "EDM",
        "idm" to "IDM",
        "lo fi" to "Lo-Fi",
        "hip hop" to "Hip-Hop",
        "k pop" to "K-Pop",
        "j pop" to "J-Pop",
        "j rock" to "J-Rock",
        "c pop" to "C-Pop",
        "drum and bass" to "Drum & Bass",
        "singer songwriter" to "Singer-Songwriter",
        "post punk" to "Post-Punk",
        "post rock" to "Post-Rock",
        "post hardcore" to "Post-Hardcore",
        "nu metal" to "Nu-Metal",
        "pop punk" to "Pop-Punk",
        "neo soul" to "Neo-Soul",
        "neo classical" to "Neo-Classical",
        "uk drill" to "UK Drill",
        "uk garage" to "UK Garage",
        "bossa nova" to "Bossa Nova",
        "video game music" to "Video Game Music",
    )

    private val VOCABULARY: Map<String, String> = listOf(
        "pop", "rock", "hip hop", "rap", "randb", "soul", "funk", "jazz", "blues",
        "country", "folk", "indie", "indie pop", "indie rock", "alternative",
        "alternative rock", "metal", "heavy metal", "punk", "punk rock", "hardcore",
        "electronic", "house", "deep house", "techno", "trance", "dubstep",
        "drum and bass", "edm", "ambient", "lo fi", "synthpop", "disco",
        "classical", "opera", "soundtrack", "instrumental", "acoustic",
        "reggae", "reggaeton", "dancehall", "ska", "latin", "salsa", "bossa nova",
        "afrobeats", "afrobeat", "k pop", "j pop", "j rock", "c pop",
        "bollywood", "punjabi", "desi", "bhangra", "hindi", "sufi", "ghazal",
        "singer songwriter", "emo", "grunge", "shoegaze", "psychedelic",
        "progressive rock", "hard rock", "garage rock", "post punk", "new wave",
        "gospel", "christian", "world", "experimental", "trap", "drill", "grime",
        "phonk", "hyperpop", "chillout", "downtempo", "jungle", "garage",
        "bluegrass", "americana", "swing", "big band", "motown", "britpop",
        "dream pop", "art pop", "noise", "industrial", "gothic", "doom metal",
        "black metal", "death metal", "thrash metal", "metalcore", "post rock",
        "math rock", "jam band", "surf rock", "rockabilly", "boom bap",
        "cloud rap", "conscious hip hop", "west coast rap", "east coast rap",
        "telugu", "tamil", "malayalam", "kannada", "carnatic", "hindustani",
        "qawwali", "devotional", "marathi", "bengali",
        "amapiano", "synthwave", "vaporwave", "future bass", "hardstyle",
        "psytrance", "tropical house", "slap house", "progressive house",
        "electro house", "tech house", "melodic techno", "breakcore",
        "chiptune", "eurobeat", "idm", "uk garage", "jersey club", "baile funk",
        "neo soul", "trap soul", "uk drill", "melodic rap", "emo rap",
        "conscious rap", "afroswing",
        "nu metal", "pop punk", "post hardcore", "deathcore", "symphonic metal",
        "power metal", "folk metal", "midwest emo", "industrial metal", "psychedelic rock",
        "city pop", "jazz fusion", "smooth jazz", "bebop", "neo classical",
        "bachata", "cumbia", "corrido", "samba", "anime", "vocaloid",
        "video game music", "dark ambient", "drone",
    ).associateWith { normalised ->
        SPELLINGS[normalised] ?: normalised.split(" ").joinToString(" ") { word ->
            word.replaceFirstChar { it.uppercase(Locale.ROOT) }
        }
    }

    private val ALIASES = mapOf(
        "rnb" to "randb",
        "r and b" to "randb",
        "rhythm and blues" to "randb",
        "contemporary randb" to "randb",
        "hiphop" to "hip hop",
        "hip hop rap" to "hip hop",
        "lofi" to "lo fi",
        "lo fi hip hop" to "lo fi",
        "chillhop" to "lo fi",
        "kpop" to "k pop",
        "jpop" to "j pop",
        "jrock" to "j rock",
        "cpop" to "c pop",
        "korean" to "k pop",
        "dnb" to "drum and bass",
        "drum n bass" to "drum and bass",
        "drumandbass" to "drum and bass",
        "electronica" to "electronic",
        "electro" to "electronic",
        "dance" to "electronic",
        "electropop" to "synthpop",
        "synth pop" to "synthpop",
        "indierock" to "indie rock",
        "indiepop" to "indie pop",
        "alt rock" to "alternative rock",
        "altrock" to "alternative rock",
        "singersongwriter" to "singer songwriter",
        "female vocalists" to "pop",
        "hindi pop" to "bollywood",
        "indian" to "desi",
        "filmi" to "bollywood",
        "afro beats" to "afrobeats",
        "afropop" to "afrobeats",
        "regueton" to "reggaeton",
        "latin pop" to "latin",
        "trip hop" to "downtempo",
        "classic rock" to "rock",
        "soft rock" to "rock",
        "pop rock" to "rock",
        "hardcore punk" to "hardcore",
        "orchestral" to "classical",
        "film score" to "soundtrack",
        "score" to "soundtrack",
        "ost" to "soundtrack",
        "chill" to "chillout",
        "chillwave" to "chillout",
        "worship" to "christian",
        "rap rock" to "rap",
        "gangsta rap" to "rap",
        "underground hip hop" to "hip hop",
        "telugu songs" to "telugu",
        "tollywood" to "telugu",
        "telugu cinema" to "telugu",
        "telugu pop" to "telugu",
        "tamil songs" to "tamil",
        "kollywood" to "tamil",
        "tamil cinema" to "tamil",
        "tamil pop" to "tamil",
        "malayalam songs" to "malayalam",
        "mollywood" to "malayalam",
        "kannada songs" to "kannada",
        "sandalwood" to "kannada",
        "carnatic music" to "carnatic",
        "karnatak" to "carnatic",
        "classical carnatic" to "carnatic",
        "hindustani classical" to "hindustani",
        "hindustani music" to "hindustani",
        "qawali" to "qawwali",
        "kawwali" to "qawwali",
        "bhajan" to "devotional",
        "bhakti" to "devotional",
        "kirtan" to "devotional",
        "stotram" to "devotional",
        "shabad" to "devotional",
        "spiritual" to "devotional",
        "marathi songs" to "marathi",
        "bangla" to "bengali",
        "bengali songs" to "bengali",
        "desi hip hop" to "hip hop",
        "desi pop" to "desi",
        "indian pop" to "desi",
        "synth wave" to "synthwave",
        "retrowave" to "synthwave",
        "retro wave" to "synthwave",
        "outrun" to "synthwave",
        "vapor wave" to "vaporwave",
        "futurebass" to "future bass",
        "hard style" to "hardstyle",
        "rawstyle" to "hardstyle",
        "hardcore edm" to "hardstyle",
        "psy trance" to "psytrance",
        "psychedelic trance" to "psytrance",
        "goa trance" to "psytrance",
        "trop house" to "tropical house",
        "slaphouse" to "slap house",
        "prog house" to "progressive house",
        "electrohouse" to "electro house",
        "techhouse" to "tech house",
        "8 bit" to "chiptune",
        "8bit" to "chiptune",
        "bitpop" to "chiptune",
        "funk carioca" to "baile funk",
        "brazilian funk" to "baile funk",
        "favela funk" to "baile funk",
        "intelligent dance music" to "idm",
        "ukg" to "uk garage",
        "2 step" to "uk garage",
        "2step" to "uk garage",
        "trapsoul" to "trap soul",
        "neosoul" to "neo soul",
        "conscious rap" to "conscious hip hop",
        "numetal" to "nu metal",
        "aggro rock" to "nu metal",
        "poppunk" to "pop punk",
        "posthardcore" to "post hardcore",
        "citypop" to "city pop",
        "japanese city pop" to "city pop",
        "fusion" to "jazz fusion",
        "hard bop" to "bebop",
        "neoclassical" to "neo classical",
        "modern classical" to "neo classical",
        "corridos" to "corrido",
        "corridos tumbados" to "corrido",
        "regional mexican" to "corrido",
        "pagode" to "samba",
        "mpb" to "samba",
        "anison" to "anime",
        "anime ost" to "anime",
        "vgm" to "video game music",
        "game soundtrack" to "video game music",
        "gaming" to "video game music",
    )
}
