package com.music.raaga.data.aifilter

import com.music.raaga.data.Http
import com.music.raaga.data.TrackLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * AI-generated songs: which ones they are, and keeping them out of feeds, search and radio.
 *
 * The verdict comes from AiSList (aisloplist.com, CC BY-NC 4.0), a community list of YouTube
 * channels that publish AI-generated content, kept as `@handles`. A song is checked by its
 * uploader's handle, which YouTube's oEmbed answer carries for any public video in under a
 * kilobyte and without an account. Songs published through an auto-generated "Topic"
 * channel have no handle and so are never matched: the list cannot catch those.
 *
 * Both lookups are remembered on disk: the list, checked for changes once a day, and each
 * song's uploader, for good.
 */
object AiSongs {
    /** Whether AI songs are kept out of feeds, search and radio; [com.music.raaga.data.settings.AppSettings] owns it. */
    val hide = MutableStateFlow(true)

    /** Cache root where `ai_filter/` stores the blocklist, ETag, and uploader handles. */
    @Volatile
    var cacheDir: File? = null

    private val _flagged = MutableStateFlow<Set<String>>(emptySet())

    /** Video ids known to be AI-generated. Grows as songs are checked; drives the "AI" badges. */
    val flagged: StateFlow<Set<String>> = _flagged.asStateFlow()

    fun isAi(videoId: String?): Boolean = videoId != null && videoId in _flagged.value

    /**
     * [items] without the AI songs among them, when [hide] is on. Waits up to [waitMs] for
     * unchecked songs to be looked up; one still unknown after that is kept, and is caught next
     * time once its lookup lands. [waitMs] of 0 filters on what is already known.
     */
    suspend fun <T> keep(items: List<T>, waitMs: Long = KEEP_WAIT_MS, videoId: (T) -> String?): List<T> {
        if (!hide.value || items.isEmpty()) return items
        val ids = items.mapNotNull(videoId)
        if (waitMs > 0) withTimeoutOrNull(waitMs) { check(ids) } else request(ids)
        val flaggedIds = _flagged.value
        return items.filter { videoId(it) !in flaggedIds }
    }

    /** Fetches (or reads) the list ahead of the first feed or radio that needs it; call once at startup. */
    fun warmUp() {
        scope.launch { runCatching { load() } }
    }

    /** Looks [videoIds] up in the background, for badges on rows that were not filtered. */
    fun request(videoIds: Collection<String>) {
        if (videoIds.isEmpty()) return
        scope.launch { runCatching { check(videoIds) } }
    }

    /** Looks up every one of [videoIds] not yet checked. */
    suspend fun check(videoIds: Collection<String>) = withContext(Dispatchers.IO) {
        load()
        val unknown = videoIds.filter { it.isNotBlank() && !uploaders.containsKey(it) }.distinct()
        if (unknown.isEmpty()) return@withContext
        coroutineScope {
            unknown.map { id -> async { lookups.withPermit { uploaderOf(id) }?.let { id to it } } }.awaitAll()
        }.filterNotNull().takeIf { it.isNotEmpty() }?.let { found ->
            diskMutex.withLock {
                found.forEach { (id, handle) -> uploaders[id] = handle }
                append(found)
            }
            refreshFlagged()
        }
    }

    // ── The list and the remembered uploaders ─────────────────────────────

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val loadMutex = Mutex()
    private val diskMutex = Mutex()
    private val lookups = Semaphore(LOOKUP_CONCURRENCY)
    private val json = Json { ignoreUnknownKeys = true }
    private val directory: File? get() = cacheDir?.let { File(it, DIRECTORY) }

    private val listClient by lazy {
        Http.transportClient.newBuilder()
            .callTimeout(3, TimeUnit.MINUTES)
            .readTimeout(3, TimeUnit.MINUTES)
            .build()
    }

    private val oembedClient by lazy {
        Http.transportClient.newBuilder()
            .callTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    /** Lowercased handles, without the `@`. */
    @Volatile
    private var blocklist: Set<String> = emptySet()

    /** Video id -> its uploader's lowercased handle, or "" when the uploader has none. */
    private val uploaders = ConcurrentHashMap<String, String>()

    @Volatile
    private var loadedAt = 0L

    /**
     * Reads the list, asking GitHub once a day whether it changed. The ask carries the saved
     * copy's ETag, so an unchanged list costs a few hundred bytes (304) rather than the whole
     * file. The ETag file's age is when the list was last checked; offline, the saved copy stands.
     */
    private suspend fun load() = loadMutex.withLock {
        val now = System.currentTimeMillis()
        if (loadedAt != 0L && now - loadedAt < LIST_CHECK_INTERVAL_MS) return@withLock
        if (loadedAt == 0L) readUploaders()
        val dir = directory
        val listFile = dir?.let { File(it, LIST_FILE) }
        val etagFile = dir?.let { File(it, ETAG_FILE) }
        val checkedAt = etagFile?.takeIf { it.isFile }?.lastModified()?.takeIf { it > 0L }
        val saved = listFile?.takeIf { it.isFile }?.let { runCatching { it.readText(Charsets.UTF_8) }.getOrNull() }
        val text = if (saved != null && checkedAt != null && now - checkedAt < LIST_CHECK_INTERVAL_MS) {
            saved
        } else {
            val etag = saved?.let {
                etagFile?.takeIf { f -> f.isFile }?.let { f -> runCatching { f.readText(Charsets.UTF_8) }.getOrNull() }
            }
            val fetched = fetchList(etag)
            when {
                fetched == null -> saved // Offline or refused: the saved copy, and another try next time.
                fetched === NOT_MODIFIED -> saved.also {
                    etagFile?.let { file -> write(file, etag.orEmpty()) }
                }
                else -> fetched.first.also { fresh ->
                    listFile?.let { file -> write(file, fresh) }
                    etagFile?.let { file -> write(file, fetched.second.orEmpty()) }
                }
            }
        }
        if (text != null && text !== blocklistSource) {
            blocklist = parseBlocklist(text)
            blocklistSource = text
        }
        loadedAt = now
        refreshFlagged()
    }

    /** The list text and its ETag; [NOT_MODIFIED] when [etag] is still current; null on failure. */
    private fun fetchList(etag: String?): Pair<String, String?>? = runCatching {
        val request = Request.Builder()
            .url(LIST_URL)
            .apply { if (!etag.isNullOrBlank()) header("If-None-Match", etag) }
            .build()
        listClient.newCall(request).execute().use { response ->
            when {
                response.code == 304 -> NOT_MODIFIED
                response.isSuccessful -> response.body.string() to response.header("ETag")
                else -> null
            }
        }
    }.onFailure { TrackLog.w(TAG, "AiSList check failed: ${it.message}") }.getOrNull()

    private val NOT_MODIFIED = "" to null

    /** The text [blocklist] was parsed from, so an unchanged list is not parsed again. */
    @Volatile
    private var blocklistSource: String? = null

    /** Writes [text] to [file] whole, through a temporary file, so a crash never leaves half a list. */
    private fun write(file: File, text: String) {
        runCatching {
            file.parentFile?.mkdirs()
            val temporary = File(file.parentFile, "${file.name}.tmp")
            temporary.writeText(text, Charsets.UTF_8)
            if (file.exists() && !temporary.renameTo(file)) {
                file.writeText(text, Charsets.UTF_8)
                temporary.delete()
            } else {
                temporary.renameTo(file)
            }
        }
    }

    private fun readUploaders() {
        val file = directory?.let { File(it, UPLOADERS_FILE) }?.takeIf { it.isFile } ?: return
        runCatching {
            file.bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEach { line ->
                    val tab = line.indexOf('\t')
                    if (tab > 0) uploaders[line.substring(0, tab)] = line.substring(tab + 1)
                }
            }
        }
    }

    private fun append(found: List<Pair<String, String>>) {
        val dir = directory ?: return
        runCatching {
            dir.mkdirs()
            File(dir, UPLOADERS_FILE).appendText(
                buildString { found.forEach { (id, handle) -> append(id).append('\t').append(handle).append('\n') } },
                Charsets.UTF_8,
            )
        }
    }

    private fun refreshFlagged() {
        val list = blocklist
        if (list.isEmpty()) return
        _flagged.value = uploaders.entries
            .filter { it.value.isNotEmpty() && it.value in list }
            .map { it.key }
            .toSet()
    }

    /** [videoId]'s uploader handle, "" when it has none, or null when the lookup should be retried later. */
    private fun uploaderOf(videoId: String): String? = runCatching {
        val request = Request.Builder()
            .url("https://www.youtube.com/oembed?format=json&url=https://www.youtube.com/watch?v=$videoId")
            .build()
        oembedClient.newCall(request).execute().use { response ->
            when {
                response.isSuccessful -> handleOf(
                    json.parseToJsonElement(response.body.string()).jsonObject["author_url"]?.jsonPrimitive?.contentOrNull,
                )
                // Private, removed or not embeddable: no uploader to read, and none will appear.
                response.code in setOf(400, 401, 403, 404) -> ""
                else -> null
            }
        }
    }.getOrNull()

    // ── Parsing (internal for tests) ──────────────────────────────────────

    /** The lowercased handle in an oEmbed `author_url`, or "" for a channel-id URL (a Topic channel). */
    internal fun handleOf(authorUrl: String?): String =
        authorUrl?.substringAfter("/@", "")?.substringBefore('/')?.let(::percentDecode)?.lowercase().orEmpty()

    /** AiSList's text: one `@handle` (or channel id) per line, `!` starting a comment. */
    internal fun parseBlocklist(text: String): Set<String> =
        text.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("@") }
            .map { it.removePrefix("@").lowercase() }
            .toHashSet()

    private fun percentDecode(text: String): String {
        if ('%' !in text) return text
        val bytes = ArrayList<Byte>(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '%' && i + 2 <= text.lastIndex) {
                val value = text.substring(i + 1, i + 3).toIntOrNull(16)
                if (value != null) {
                    bytes += value.toByte()
                    i += 3
                    continue
                }
            }
            c.toString().encodeToByteArray().forEach { bytes += it }
            i++
        }
        return bytes.toByteArray().decodeToString()
    }

    private const val TAG = "AiSongs"
    private const val LIST_URL = "https://raw.githubusercontent.com/Override92/AiSList/main/AiSList/aislist_blocklist.txt"
    private const val DIRECTORY = "ai_filter"
    private const val LIST_FILE = "aislist_blocklist.txt"
    private const val UPLOADERS_FILE = "uploaders.tsv"
    private const val ETAG_FILE = "aislist_blocklist.etag"
    private const val LIST_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000
    private const val LOOKUP_CONCURRENCY = 8
    private const val KEEP_WAIT_MS = 4_000L
}
