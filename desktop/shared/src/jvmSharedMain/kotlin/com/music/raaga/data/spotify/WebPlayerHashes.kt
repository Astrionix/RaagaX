package com.music.raaga.data.spotify

import com.music.raaga.data.Http
import okhttp3.Request

/**
 * The persisted-query hashes Spotify's web player declares, read off its scripts in one pass and kept for half a
 * day: Spotify rebuilds the player often, and a stale hash fails. A query not found there uses the hash the caller knew.
 */
internal object WebPlayerHashes {
    private val lock = Any()
    private var found: Map<String, String> = emptyMap()
    private var checkedAt = 0L

    /** [operation]'s live hash, else [fallback]. [refresh] reads the player again (at most once a minute). */
    fun of(operation: String, fallback: String, refresh: Boolean = false): String = synchronized(lock) {
        val age = System.currentTimeMillis() - checkedAt
        if (checkedAt == 0L || age > TTL_MS || (refresh && age > REFRESH_GAP_MS)) {
            checkedAt = System.currentTimeMillis()
            scan()?.takeIf { it.isNotEmpty() }?.let { found = it }
        }
        found[operation] ?: fallback
    }

    private fun scan(): Map<String, String>? {
        val html = fetchText("https://open.spotify.com/") ?: return null
        return WEB_PLAYER_SCRIPT.findAll(html).map { it.value }.distinct().take(8).toList()
            .mapNotNull(::fetchText)
            .flatMap { script -> parse(script).toList() }
            .toMap()
    }

    private fun fetchText(url: String): String? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()
        Http.client.newCall(request).execute().use { response ->
            if (response.isSuccessful) response.body?.string() else null
        }
    }.getOrNull()

    /** Every `"name","query"|"mutation","<sha256>"` declaration in [script]. */
    internal fun parse(script: String): Map<String, String> =
        DECLARATION.findAll(script).associate { it.groupValues[1] to it.groupValues[2] }

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/122.0.0.0 Safari/537.36"
    private val WEB_PLAYER_SCRIPT =
        Regex("""https://open\.spotifycdn\.com/cdn/build/web-player/[A-Za-z0-9._~-]+\.js""")
    private val DECLARATION =
        Regex("""["'](\w+)["']\s*,\s*["'](?:query|mutation)["']\s*,\s*["']([0-9a-f]{64})["']""")
    private const val TTL_MS = 12L * 60 * 60 * 1000
    private const val REFRESH_GAP_MS = 60_000L
}
