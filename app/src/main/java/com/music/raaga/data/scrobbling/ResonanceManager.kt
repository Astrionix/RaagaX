package com.music.raaga.data.scrobbling

import android.util.Log
import com.music.raaga.data.Http
import com.music.raaga.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.time.Instant

/**
 * Self-hosted Resonance scrobbling client (`/api/v1/users/{name}/listens`, `/nowplaying`, `/profile`).
 */
object ResonanceManager {
    private const val TAG = "ResonanceManager"
    const val HTTP_TRANSPORT_FAILURE = -1
    private const val MIN_LISTEN_TIMESTAMP = 1_033_430_400L
    private const val MAX_SERVER_LENGTH = 500

    fun normalizeServer(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        var candidate = trimmed.trimEnd('/')
        if (!candidate.contains("://")) candidate = "https://$candidate"
        val schemeEnd = candidate.indexOf("://")
        val scheme = candidate.substring(0, schemeEnd).lowercase()
        if (scheme != "http" && scheme != "https") return ""
        val rest = candidate.substring(schemeEnd + 3)
        if (rest.isEmpty() || rest.contains(' ') || rest.contains('/')) return ""
        return "$scheme://$rest".take(MAX_SERVER_LENGTH)
    }

    fun isConfigured(server: String, username: String, apiKey: String): Boolean =
        normalizeServer(server).isNotEmpty() && username.trim().isNotEmpty() && apiKey.isNotEmpty()

    internal fun listensUrl(server: String, username: String): String =
        "${normalizeServer(server)}/api/v1/users/${encode(username.trim())}/listens"

    internal fun nowPlayingUrl(server: String, username: String): String =
        "${normalizeServer(server)}/api/v1/users/${encode(username.trim())}/nowplaying"

    internal fun profileUrl(server: String, username: String): String =
        "${normalizeServer(server)}/api/v1/users/${encode(username.trim())}/profile"

    private fun encode(segment: String): String = URLEncoder.encode(segment, Charsets.UTF_8.name())

    fun listenedAtIso(seconds: Long): String {
        val clamped = if (seconds < MIN_LISTEN_TIMESTAMP) System.currentTimeMillis() / 1000L else seconds
        return Instant.ofEpochSecond(clamped).toString()
    }

    fun thresholdMs(durationMs: Long, percent: Int): Long {
        if (durationMs <= 0) return -1
        return durationMs * percent.coerceIn(1, 100) / 100
    }

    suspend fun submitPlayingNow(
        server: String,
        username: String,
        apiKey: String,
        song: Song?,
        positionMs: Long,
        durationMsOverride: Long? = null,
        primaryArtistOnly: Boolean = false,
    ): Boolean {
        if (!isConfigured(server, username, apiKey) || song == null) return false
        val artist = if (primaryArtistOnly) song.artist.primaryArtist() else song.artist
        val durationMs = durationMsOverride ?: parseDurationMs(song.durationText)
        val remainingSeconds = ((durationMs - positionMs.coerceAtLeast(0L)) / 1000L).coerceIn(1L, 86400L)
        val expiresIn = if (durationMs > 0) remainingSeconds else 60L
        val bodyJson = buildString {
            append("{\"artist\":\"${escapeJson(artist)}\",")
            append("\"track\":\"${escapeJson(song.title)}\",")
            song.albumName?.takeIf { it.isNotBlank() }?.let { append("\"album\":\"${escapeJson(it)}\",") }
            append("\"expires_in\":$expiresIn}")
        }
        return post(apiKey, nowPlayingUrl(server, username), bodyJson, "nowplaying") in 200..299
    }

    suspend fun submitListen(
        server: String,
        username: String,
        apiKey: String,
        artist: String,
        track: String,
        album: String?,
        durationMs: Long?,
        listenedAtSeconds: Long,
    ): Int {
        if (!isConfigured(server, username, apiKey)) return 401
        val bodyJson = buildString {
            append("{\"artist\":\"${escapeJson(artist)}\",")
            append("\"track\":\"${escapeJson(track)}\",")
            album?.takeIf { it.isNotBlank() }?.let { append("\"album\":\"${escapeJson(it)}\",") }
            val ms = (durationMs ?: 0L).coerceAtLeast(0L)
            if (ms > 0) append("\"duration_ms\":$ms,")
            append("\"listened_at\":\"${listenedAtIso(listenedAtSeconds)}\"}")
        }
        return post(apiKey, listensUrl(server, username), bodyJson, "listen")
    }

    suspend fun checkCredentials(server: String, username: String, apiKey: String): Boolean {
        if (!isConfigured(server, username, apiKey)) return false
        return get(apiKey, profileUrl(server, username)) in 200..299
    }

    private suspend fun post(apiKey: String, url: String, bodyJson: String, label: String): Int =
        withContext(Dispatchers.IO) {
            try {
                val body = bodyJson.toRequestBody("application/json".toMediaType())
                val request = Request.Builder()
                    .url(url)
                    .post(body)
                    .addHeader("Content-Type", "application/json")
                    .addHeader("Authorization", "Bearer $apiKey")
                    .build()
                Http.transportClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        Log.w(TAG, "resonance $label failed: ${resp.code}")
                    }
                    resp.code
                }
            } catch (ex: Exception) {
                Log.e(TAG, "resonance $label failed", ex)
                HTTP_TRANSPORT_FAILURE
            }
        }

    private suspend fun get(apiKey: String, url: String): Int =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .get()
                    .addHeader("Authorization", "Bearer $apiKey")
                    .build()
                Http.transportClient.newCall(request).execute().use { resp ->
                    resp.code
                }
            } catch (ex: Exception) {
                Log.e(TAG, "resonance credential check failed", ex)
                HTTP_TRANSPORT_FAILURE
            }
        }

    private fun parseDurationMs(text: String?): Long {
        if (text == null) return 0L
        val parts = text.split(":")
        if (parts.size != 2) return 0L
        val minutes = parts[0].toLongOrNull() ?: return 0L
        val seconds = parts[1].toLongOrNull() ?: return 0L
        return (minutes * 60 + seconds) * 1000
    }

    internal fun escapeJson(s: String): String =
        buildString {
            for (c in s) {
                when (c) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    '\b' -> append("\\b")
                    '\u000C' -> append("\\f")
                    else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
                }
            }
        }
}
