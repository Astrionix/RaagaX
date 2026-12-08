package com.music.raaga.data.playlist

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.music.raaga.data.LibrarySongAggregator
import com.music.raaga.data.LocalMediaRepository
import com.music.raaga.data.model.Song
import com.music.raaga.data.spotify.LocalPlaylist
import com.music.raaga.data.spotify.LocalPlaylistStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.net.URLDecoder
import java.util.Locale
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

data class ParsedPlaylistEntry(
    val location: String,
    val title: String? = null,
    val artist: String? = null,
    val albumName: String? = null,
    val durationSeconds: Int? = null,
)

data class ParsedPlaylist(
    val title: String?,
    val entries: List<ParsedPlaylistEntry>,
)

/**
 * Parses `.m3u`, `.m3u8`, `.pls`, and `.xspf` playlist files and resolves entries
 * against on-device tracks or direct stream URIs.
 */
object PlaylistFileParser {

    private const val MAX_PLAYLIST_BYTES = 8 * 1024 * 1024

    fun parse(fileName: String?, content: String): ParsedPlaylist {
        val cleaned = content.removePrefix("\uFEFF")
        val ext = fileName?.substringAfterLast('.', "")?.lowercase(Locale.ROOT).orEmpty()
        val trimmedStart = cleaned.trimStart()
        val fallbackTitle = fileName
            ?.substringBeforeLast('.')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        return when {
            ext == "xspf" || trimmedStart.startsWith("<?xml") || trimmedStart.startsWith("<playlist") ->
                parseXspf(cleaned, fallbackTitle)
            ext == "pls" || trimmedStart.startsWith("[playlist]", ignoreCase = true) ->
                parsePls(cleaned, fallbackTitle)
            else ->
                parseM3u(cleaned, fallbackTitle)
        }
    }

    internal fun parseM3u(content: String, fallbackTitle: String?): ParsedPlaylist {
        var playlistTitle: String? = null
        var pendingDuration: Int? = null
        var pendingArtist: String? = null
        var pendingTitle: String? = null
        var pendingAlbum: String? = null
        val entries = mutableListOf<ParsedPlaylistEntry>()

        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#")) {
                when {
                    line.startsWith("#PLAYLIST:", ignoreCase = true) -> {
                        val value = line.substringAfter(':').trim()
                        if (value.isNotEmpty()) playlistTitle = value
                    }
                    line.startsWith("#EXTALB:", ignoreCase = true) -> {
                        pendingAlbum = line.substringAfter(':').trim().takeIf { it.isNotEmpty() }
                    }
                    line.startsWith("#EXTINF:", ignoreCase = true) -> {
                        val payload = line.substringAfter(':')
                        val secStr = payload.substringBefore(',').trim().substringBefore(' ')
                        pendingDuration = secStr.toIntOrNull()?.takeIf { it > 0 }
                        val display = payload.substringAfter(',', "").trim()
                        if (display.isNotEmpty()) {
                            val (artist, title) = splitArtistAndTitle(display)
                            pendingArtist = artist
                            pendingTitle = title
                        }
                    }
                }
                continue
            }

            entries.add(
                ParsedPlaylistEntry(
                    location = line,
                    title = pendingTitle ?: inferTitleFromLocation(line),
                    artist = pendingArtist,
                    albumName = pendingAlbum,
                    durationSeconds = pendingDuration,
                ),
            )
            pendingDuration = null
            pendingArtist = null
            pendingTitle = null
            pendingAlbum = null
        }

        return ParsedPlaylist(title = playlistTitle ?: fallbackTitle, entries = entries)
    }

    internal fun parsePls(content: String, fallbackTitle: String?): ParsedPlaylist {
        val files = mutableMapOf<Int, String>()
        val titles = mutableMapOf<Int, String>()
        val lengths = mutableMapOf<Int, Int>()
        var playlistTitle: String? = null

        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";") || line.startsWith("[")) continue
            val eqIdx = line.indexOf('=')
            if (eqIdx <= 0) continue
            val key = line.substring(0, eqIdx).trim()
            val value = line.substring(eqIdx + 1).trim()
            if (value.isEmpty()) continue

            val lowerKey = key.lowercase(Locale.ROOT)
            when {
                lowerKey == "playlistname" -> playlistTitle = value
                lowerKey.startsWith("file") -> {
                    lowerKey.removePrefix("file").toIntOrNull()?.let { idx -> files[idx] = value }
                }
                lowerKey.startsWith("title") -> {
                    lowerKey.removePrefix("title").toIntOrNull()?.let { idx -> titles[idx] = value }
                }
                lowerKey.startsWith("length") -> {
                    lowerKey.removePrefix("length").toIntOrNull()?.let { idx ->
                        value.toIntOrNull()?.takeIf { it > 0 }?.let { sec -> lengths[idx] = sec }
                    }
                }
            }
        }

        val entries = files.keys.sorted().mapNotNull { idx ->
            val loc = files[idx] ?: return@mapNotNull null
            val rawTitle = titles[idx]
            val (artist, title) = if (rawTitle != null) {
                splitArtistAndTitle(rawTitle)
            } else {
                null to inferTitleFromLocation(loc)
            }
            ParsedPlaylistEntry(
                location = loc,
                title = title,
                artist = artist,
                durationSeconds = lengths[idx],
            )
        }
        return ParsedPlaylist(title = playlistTitle ?: fallbackTitle, entries = entries)
    }

    internal fun parseXspf(content: String, fallbackTitle: String?): ParsedPlaylist {
        return runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply {
                setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                setFeature("http://xml.org/sax/features/external-general-entities", false)
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
                isXIncludeAware = false
                setExpandEntityReferences(false)
            }
            val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(content.toByteArray(Charsets.UTF_8)))
            val root = doc.documentElement

            var playlistTitle: String? = null
            val rootChildren = root.childNodes
            for (i in 0 until rootChildren.length) {
                val node = rootChildren.item(i)
                if (node.nodeType == Node.ELEMENT_NODE && node.nodeName.equals("title", ignoreCase = true)) {
                    playlistTitle = node.textContent?.trim()?.takeIf { it.isNotEmpty() }
                    break
                }
            }

            val entries = mutableListOf<ParsedPlaylistEntry>()
            val trackNodes = root.getElementsByTagName("track")
            for (i in 0 until trackNodes.length) {
                val el = trackNodes.item(i) as? Element ?: continue
                val location = el.firstTagText("location") ?: continue
                val title = el.firstTagText("title") ?: inferTitleFromLocation(location)
                val artist = el.firstTagText("creator")
                val album = el.firstTagText("album")
                val durationSec = el.firstTagText("duration")?.toLongOrNull()
                    ?.takeIf { it > 0L }
                    ?.div(1000L)
                    ?.toInt()
                    ?.takeIf { it > 0 }
                entries.add(
                    ParsedPlaylistEntry(
                        location = location,
                        title = title,
                        artist = artist,
                        albumName = album,
                        durationSeconds = durationSec,
                    ),
                )
            }
            ParsedPlaylist(title = playlistTitle ?: fallbackTitle, entries = entries)
        }.getOrElse {
            ParsedPlaylist(title = fallbackTitle, entries = emptyList())
        }
    }

    private fun Element.firstTagText(tagName: String): String? {
        val list = getElementsByTagName(tagName)
        if (list.length == 0) return null
        return list.item(0).textContent?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun resolveTracks(parsed: ParsedPlaylist, availableSongs: List<Song>): List<Song> {
        val byUri = availableSongs.mapNotNull { s -> s.localUri?.normalizeLocation()?.let { it to s } }.toMap()
        val byPath = availableSongs.mapNotNull { s -> s.localPath?.normalizeLocation()?.let { it to s } }.toMap()
        val byFileName = mutableMapOf<String, Song>()
        val byStem = mutableMapOf<String, Song>()
        val byArtistTitle = mutableMapOf<String, Song>()
        val byTitle = mutableMapOf<String, Song>()

        for (song in availableSongs) {
            val pathOrUri = song.localPath ?: song.localUri
            pathOrUri?.extractFileName()?.lowercase(Locale.ROOT)?.let { fn ->
                byFileName.putIfAbsent(fn, song)
                byStem.putIfAbsent(fn.substringBeforeLast('.'), song)
            }
            val normTitle = song.title.trim().lowercase(Locale.ROOT)
            val normArtist = song.artist.trim().lowercase(Locale.ROOT)
            if (normTitle.isNotEmpty()) {
                byTitle.putIfAbsent(normTitle, song)
                if (normArtist.isNotEmpty()) {
                    byArtistTitle.putIfAbsent("$normArtist::$normTitle", song)
                }
            }
        }

        val resolved = mutableListOf<Song>()
        val seenKeys = mutableSetOf<String>()

        for (entry in parsed.entries) {
            val normLoc = entry.location.normalizeLocation()
            val fileName = normLoc.extractFileName()?.lowercase(Locale.ROOT)
            val stem = fileName?.substringBeforeLast('.')
            val normTitle = entry.title?.trim()?.lowercase(Locale.ROOT)
            val normArtist = entry.artist?.trim()?.lowercase(Locale.ROOT)

            val matched = byUri[normLoc]
                ?: byPath[normLoc]
                ?: fileName?.let { byFileName[it] }
                ?: stem?.let { byStem[it] }
                ?: if (!normArtist.isNullOrEmpty() && !normTitle.isNullOrEmpty()) {
                    byArtistTitle["$normArtist::$normTitle"]
                } else {
                    null
                }
                ?: normTitle?.let { byTitle[it] }

            val song = matched ?: if (entry.location.startsWith("http://", ignoreCase = true) ||
                entry.location.startsWith("https://", ignoreCase = true) ||
                entry.location.startsWith("file://", ignoreCase = true) ||
                entry.location.startsWith("content://", ignoreCase = true)
            ) {
                Song(
                    videoId = entry.location,
                    title = entry.title ?: inferTitleFromLocation(entry.location) ?: "Track",
                    artist = entry.artist ?: "Unknown Artist",
                    thumbnailUrl = null,
                    durationText = entry.durationSeconds?.let(::formatDurationSeconds),
                    albumName = entry.albumName,
                    localUri = entry.location,
                )
            } else {
                null
            }

            if (song != null && seenKeys.add(song.localUri ?: song.videoId)) {
                resolved.add(song)
            }
        }
        return resolved
    }

    suspend fun importFromUri(context: Context, uri: Uri): Result<LocalPlaylist> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = queryDisplayName(context, uri)
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: "Imported Playlist.m3u"
            val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_PLAYLIST_BYTES) {
                        error("Playlist file is larger than 8 MB")
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            } ?: error("Could not read playlist file")

            val parsed = parse(displayName, bytes.toString(Charsets.UTF_8))
            if (parsed.entries.isEmpty()) {
                error("No tracks found in playlist file")
            }

            val pool = buildList {
                addAll(LibrarySongAggregator.offlineSongs.value)
                addAll(LocalMediaRepository.getDownloadedSongs(context))
                if (LocalMediaRepository.hasStoragePermission(context)) {
                    addAll(LocalMediaRepository.getLocalMusic(context))
                }
            }.distinctBy { it.localUri ?: it.videoId }

            val resolved = resolveTracks(parsed, pool)
            if (resolved.isEmpty()) {
                error("None of the tracks in this playlist were found on your device")
            }
            val title = parsed.title?.takeIf { it.isNotBlank() } ?: "Imported Playlist"
            LocalPlaylistStore.savePlaylist(title, resolved)
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun splitArtistAndTitle(display: String): Pair<String?, String> {
        val sep = display.indexOf(" - ")
        if (sep <= 0) return null to display.trim()
        val artist = display.substring(0, sep).trim().takeIf { it.isNotEmpty() }
        val title = display.substring(sep + 3).trim().ifEmpty { display.trim() }
        return artist to title
    }

    private fun inferTitleFromLocation(location: String): String? {
        val raw = location.extractFileName()?.substringBeforeLast('.')?.trim() ?: return null
        return runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw).takeIf { it.isNotEmpty() }
    }

    private fun String.extractFileName(): String? =
        replace('\\', '/')
            .substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('/')
            .takeIf { it.isNotBlank() }

    private fun String.normalizeLocation(): String =
        replace('\\', '/').trim().lowercase(Locale.ROOT)

    private fun formatDurationSeconds(seconds: Int): String =
        String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}
