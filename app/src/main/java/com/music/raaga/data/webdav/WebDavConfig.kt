package com.music.raaga.data.webdav

import com.music.raaga.data.model.Song
import java.util.Locale

/**
 * WebDAV music library configuration and mapping.
 *
 * A WebDAV server is treated as a remote folder of audio files: tracks are
 * listed with PROPFIND, streamed over plain HTTPS with Basic auth, and shown
 * in the same Songs / Artists / Albums view as on-device files.
 */
object WebDavConfig {

    const val BROWSE_ID = "local:webdav"

    val audioExtensions = setOf(
        "mp3", "m4a", "flac", "ogg", "opus", "aac", "wav", "wma", "aif", "aiff", "webm",
    )

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    /**
     * When this build's network policy blocks cleartext, reject `http://`
     * explicitly with an actionable message instead of letting every request
     * fail as an unexplained connection error. See [cleartextPermitted] for
     * where `cleartextAllowed` comes from.
     */
    fun cleartextRefusal(url: String, cleartextAllowed: Boolean): String? {
        val normalized = normalizeUrl(url)
        if (!cleartextAllowed && normalized.startsWith("http://", ignoreCase = true)) {
            return "WebDAV requires an HTTPS address; plain HTTP is blocked by this build's network policy"
        }
        return null
    }

    fun isConfigured(url: String): Boolean {
        val normalized = normalizeUrl(url)
        if (!normalized.startsWith("http://", ignoreCase = true) &&
            !normalized.startsWith("https://", ignoreCase = true)
        ) {
            return false
        }
        // "not a url" normalizes to "https://not a url" — only a parseable
        // host counts as configured.
        return hostOf(normalized) != null
    }

    fun basicAuthHeader(username: String, password: String): String? {
        if (username.isBlank() && password.isBlank()) return null
        val credentials = "$username:$password"
        val encoded = java.util.Base64.getEncoder()
            .encodeToString(credentials.toByteArray(Charsets.UTF_8))
        return "Basic $encoded"
    }

    fun hostOf(url: String): String? = runCatching {
        java.net.URI(normalizeUrl(url)).host?.lowercase(Locale.ROOT)
    }.getOrNull()?.takeIf { it.isNotBlank() }

    fun isAudioFile(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in audioExtensions
    }

    /**
     * Stable track id for a remote file. Prefixed so it never collides with a
     * YouTube id, a MediaStore content URI, or a module source key.
     */
    fun idFor(fileUrl: String): String = "webdav:$fileUrl"

    fun isWebDavId(videoId: String): Boolean = videoId.startsWith("webdav:")

    fun fileUrlOf(videoId: String): String? =
        videoId.removePrefix("webdav:").takeIf { isWebDavId(videoId) && it.startsWith("http") }

    /**
     * A row for a remote file. Title/artist come from the filename —
     * "Artist - Title.ext" splits, anything else is a title by an unknown
     * artist — and the parent folder names the album when there is one.
     */
    fun songFor(fileUrl: String, albumName: String? = null): Song {
        val decoded = runCatching {
            java.net.URLDecoder.decode(fileUrl.substringAfterLast('/'), "UTF-8")
        }.getOrDefault(fileUrl.substringAfterLast('/'))
        return com.music.raaga.data.remote.RemoteSong.build(
            videoId = idFor(fileUrl),
            streamUrl = fileUrl,
            fileName = decoded,
            albumName = albumName,
            source = "WebDAV",
            browseId = BROWSE_ID,
        )
    }
}

/**
 * In-memory credentials for [com.music.raaga.data.Http]'s interceptor.
 *
 * Held outside SharedPreferences so the network layer never touches prefs:
 * [com.music.raaga.data.settings.AppSettings] publishes here on init and
 * on every WebDAV edit.
 */
object WebDavAuth {
    /** The saved server's origin as [originOf] spells it, or null when none is configured. */
    @Volatile var origin: String? = null
    @Volatile var authHeader: String? = null

    fun update(url: String, username: String, password: String) {
        origin = runCatching { java.net.URI(WebDavConfig.normalizeUrl(url)) }.getOrNull()
            ?.takeIf { !it.host.isNullOrBlank() && it.scheme != null }
            ?.let { originOf(it.scheme, it.host, it.port) }
        authHeader = WebDavConfig.basicAuthHeader(username, password)
    }

    /**
     * Whether a request to this scheme, host and port matches the saved server's origin.
     *
     * The whole origin, not the host alone: an add-on on the same NAS under another port, or the
     * same host over plain http, is a different server, and the Basic credential must not reach it.
     */
    fun shouldAuthorize(scheme: String, host: String, port: Int): Boolean {
        val expected = origin ?: return false
        val header = authHeader ?: return false
        if (header.isBlank()) return false
        return originOf(scheme, host, port) == expected
    }

    /** `scheme://host:port`, lowercased, with a missing port (-1) filled in from the scheme. */
    fun originOf(scheme: String, host: String, port: Int): String {
        val s = scheme.lowercase()
        val p = if (port >= 0) port else if (s == "http") 80 else 443
        return "$s://${host.lowercase()}:$p"
    }
}
