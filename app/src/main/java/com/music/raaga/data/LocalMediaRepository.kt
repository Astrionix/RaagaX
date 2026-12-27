package com.music.raaga.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import com.music.raaga.data.DebugLog as Log
import com.music.raaga.data.model.Song
import com.music.raaga.data.settings.AppSettings
import com.music.raaga.download.DownloadStore
import com.music.raaga.download.Downloads
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

object LocalMediaRepository {

    private const val TAG = "Raaga"
    private const val MIN_LOCAL_MUSIC_DURATION_MS = 30_000L
    private const val EMBEDDED_ART_DIR = "embedded_art"

    // `mp4` only ever reaches this list as an audio row — MediaStore files a
    // video .mp4 under Video, not Audio — so it is the audio-only MP4s Dolby
    // and Apple music downloads come as (AC-4, E-AC-3, ALAC). `dsf`/`dff` are
    // DSD, which DsdExtractor plays.
    private val localMusicExtensions = setOf(
        "mp3", "m4a", "mp4", "flac", "ogg", "opus", "aac", "webm", "dsf", "dff",
    )

    private val nonMusicPathSegments = listOf(
        "/alarms/",
        "/notifications/",
        "/ringtones/",
        "/podcasts/",
        "/audiobooks/",
        "/recordings/",
        "/voice recorder/",
        "/sound_recorder/",
        "/call_rec/",
        "/whatsapp voice notes/",
    )

    /** Check if storage/audio permission is granted to query device local music. */
    fun hasStoragePermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * Retrieves all songs in the configured downloads folder (`Music/Raaga` by default,
     * or the user's selected SAF folder), combining app downloads with any local audio files
     * present in that folder.
     */
    suspend fun getDownloadedSongs(context: Context): List<Song> = withContext(Dispatchers.IO) {
        val appDownloads = Downloads.getDownloadedSongs(context)
        val knownUris = HashSet<String>()
        val knownPaths = HashSet<String>()
        val canonicalUriToDownloadUri = HashMap<String, String>()

        appDownloads.forEach { song ->
            val rawUri = song.localUri ?: return@forEach
            knownUris.add(rawUri)
            knownUris.add(canonicalMediaUriString(rawUri))
            canonicalUriToDownloadUri[rawUri] = rawUri
            canonicalUriToDownloadUri[canonicalMediaUriString(rawUri)] = rawUri
            song.normalizedLocalDiskPath()?.let { knownPaths.add(it) }

            val parsed = Uri.parse(rawUri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                DocumentsContract.isDocumentUri(context, parsed)
            ) {
                runCatching { MediaStore.getMediaUri(context, parsed) }.getOrNull()?.toString()?.let { mediaUri ->
                    knownUris.add(mediaUri)
                    knownUris.add(canonicalMediaUriString(mediaUri))
                    canonicalUriToDownloadUri[mediaUri] = rawUri
                    canonicalUriToDownloadUri[canonicalMediaUriString(mediaUri)] = rawUri
                }
            }
        }

        val extraSongs = mutableListOf<Song>()

        /** uri (or resolved download uri) to what the media scanner read off that file. */
        val scanned = mutableMapOf<String, ScannedTags>()

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val projection = arrayOf(
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.DISPLAY_NAME,
                    MediaStore.Audio.Media.RELATIVE_PATH,
                    MediaStore.Audio.Media.ALBUM,
                    MediaStore.Audio.Media.DATE_ADDED,
                    MediaStore.Audio.Media.DATE_MODIFIED,
                    MediaStore.Audio.Media.DATA,
                )
                val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
                val selectionArgs = arrayOf("%${DownloadStore.FOLDER}%")

                context.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    null,
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                    val relCol = cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                    val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                    val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                    val dateModifiedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
                    val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol) ?: continue
                        val relPath = if (relCol >= 0) cursor.getString(relCol) else null
                        val diskPath = if (dataCol >= 0 && !cursor.isNull(dataCol)) cursor.getString(dataCol) else null
                        val normalizedPath = diskPath?.replace('\\', '/')?.trimEnd('/')?.lowercase(Locale.ROOT)
                        val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id).toString()
                        val canonicalContent = canonicalMediaUriString(contentUri)
                        val tags = ScannedTags(
                            albumName = cursor.getString(albumCol).cleanTag(),
                            artworkUrl = trackArtworkUrl(contentUri),
                            dateAddedSeconds = cursor.getLong(dateAddedCol),
                            dateModifiedSeconds = cursor.getLong(dateModifiedCol),
                            localPath = diskPath ?: relPath?.let { "/${it.trim('/')}/$name" },
                        )
                        scanned[contentUri] = tags
                        canonicalUriToDownloadUri[canonicalContent]?.let { dlUri -> scanned[dlUri] = tags }
                        val uriAlreadyKnown = !knownUris.add(canonicalContent)
                        val pathAlreadyKnown = normalizedPath != null && !knownPaths.add(normalizedPath)
                        knownUris.add(contentUri)
                        if (!uriAlreadyKnown && !pathAlreadyKnown && isAudioFileName(name)) {
                            extraSongs.add(buildSongFromUri(context, contentUri, name, tags))
                        }
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                val folder = File(
                    android.os.Environment.getExternalStoragePublicDirectory(
                        android.os.Environment.DIRECTORY_MUSIC,
                    ),
                    DownloadStore.FOLDER,
                )
                if (folder.exists() && folder.isDirectory) {
                    folder.listFiles()?.forEach { file ->
                        if (file.isFile && isAudioFileName(file.name)) {
                            val uriStr = Uri.fromFile(file).toString()
                            val normPath = file.absolutePath.replace('\\', '/').trimEnd('/').lowercase(Locale.ROOT)
                            val uriKnown = !knownUris.add(uriStr)
                            val pathKnown = !knownPaths.add(normPath)
                            if (!uriKnown && !pathKnown) {
                                val modified = file.lastModified().takeIf { it > 0 }?.div(1_000)
                                extraSongs.add(
                                    buildSongFromUri(
                                        context,
                                        uriStr,
                                        file.name,
                                        ScannedTags(null, null, modified, modified, file.absolutePath),
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }.onFailure { Log.w(TAG, "Failed scanning Music/Raaga directory: ${it.message}") }

        // Scan user's custom SAF download folder as well if configured.
        val customDownloadUri = AppSettings.downloadFolderUri.value
        if (AppSettings.exportDownloads.value && customDownloadUri.isNotBlank()) {
            extraSongs += scanSafFolder(context, customDownloadUri, knownUris, knownPaths)
        }

        val filled = appDownloads.map { song ->
            val uri = song.localUri ?: return@map song
            val tags = scanned[uri] ?: scanned[canonicalMediaUriString(uri)] ?: return@map song
            song.copy(
                albumName = song.albumName ?: tags.albumName,
                localPath = song.localPath ?: tags.localPath,
                localDateAddedSeconds = tags.dateAddedSeconds?.takeIf { it > 0 } ?: song.localDateAddedSeconds,
                localDateModifiedSeconds = tags.dateModifiedSeconds?.takeIf { it > 0 } ?: song.localDateModifiedSeconds,
            )
        }

        deduplicateOfflineSongs(filled + extraSongs)
    }

    private fun scanSafFolder(
        context: Context,
        treeUriStr: String,
        knownUris: MutableSet<String>,
        knownPaths: MutableSet<String>,
    ): List<Song> {
        val found = mutableListOf<Song>()
        runCatching {
            val treeUri = Uri.parse(treeUriStr)
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )
            val folderDiskPath = selectedFolderDiskPath(treeUriStr)
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val modifiedCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext()) {
                    val docId = cursor.getString(idCol) ?: continue
                    val name = cursor.getString(nameCol) ?: continue
                    val mime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    val isAudio = mime?.startsWith("audio/") == true || isAudioFileName(name)
                    if (!isAudio) continue

                    val docUriObj = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val docUri = docUriObj.toString()
                    val resolvedDiskPath = folderDiskPath?.let { "$it/$name" }
                    val normPath = resolvedDiskPath?.replace('\\', '/')?.trimEnd('/')?.lowercase(Locale.ROOT)
                    val mediaUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        runCatching { MediaStore.getMediaUri(context, docUriObj) }.getOrNull()?.toString()
                    } else null

                    val alreadyByUri = !knownUris.add(docUri)
                    val alreadyByMediaUri = mediaUri != null && !knownUris.add(canonicalMediaUriString(mediaUri))
                    val alreadyByPath = normPath != null && !knownPaths.add(normPath)
                    if (alreadyByUri || alreadyByMediaUri || alreadyByPath) continue

                    val modifiedSec = if (modifiedCol >= 0 && !cursor.isNull(modifiedCol)) {
                        cursor.getLong(modifiedCol).takeIf { it > 0 }?.div(1_000)
                    } else {
                        null
                    }
                    found.add(
                        buildSongFromUri(
                            context = context,
                            uriStr = docUri,
                            fileName = name,
                            scanned = ScannedTags(
                                null,
                                null,
                                modifiedSec,
                                modifiedSec,
                                resolvedDiskPath,
                            ),
                        ),
                    )
                }
            }
        }.onFailure { Log.w(TAG, "Failed scanning SAF folder $treeUriStr: ${it.message}") }
        return found
    }

    /**
     * The parts of a scanner row worth reading back — everything else about a
     * download is better known from the record that made it.
     */
    private class ScannedTags(
        val albumName: String?,
        val artworkUrl: String?,
        val dateAddedSeconds: Long?,
        val dateModifiedSeconds: Long?,
        val localPath: String? = null,
    )

    /** What MediaStore writes into a column it has nothing for. */
    private fun String?.cleanTag(): String? =
        takeUnless { it.isNullOrBlank() || it == "<unknown>" }

    /**
     * A way for a build to look beyond MediaStore — the Android TV app reads USB
     * drives MediaStore does not index. Handed what MediaStore found (nothing,
     * without the storage permission) and returns the list to use. Null on the
     * phone, where MediaStore is the whole story.
     */
    @Volatile
    var extraLocalMusic: (suspend (Context, List<Song>) -> List<Song>)? = null

    /**
     * Queries MediaStore for all audio files available on the device.
     */
    suspend fun getLocalMusic(context: Context): List<Song> = withContext(Dispatchers.IO) {
        if (!hasStoragePermission(context)) {
            return@withContext extraLocalMusic?.invoke(context, emptyList()) ?: emptyList()
        }

        val songs = mutableListOf<Song>()
        // Reversing [Downloads.saved] hands a downloaded track its real YouTube id back
        // so PlaybackTracker recognizes it as a tracked play.
        val videoIdByUri = Downloads.saved.value.entries.associate { (id, uri) -> uri to id }

        val filterNonMusic = AppSettings.filterNonMusicAudio.value
        val selection = if (filterNonMusic) {
            buildString {
                append("${MediaStore.Audio.Media.IS_MUSIC} != 0")
                // A duration of 0 or NULL is the scanner failing to read one,
                // not a short clip — fragmented MP4 (ALAC) reads as 0, high-rate DSD as NULL.
                append(
                    " AND (${MediaStore.Audio.Media.DURATION} >= ?" +
                        " OR ${MediaStore.Audio.Media.DURATION} <= 0" +
                        " OR ${MediaStore.Audio.Media.DURATION} IS NULL)",
                )
                append(" AND ${MediaStore.Audio.Media.IS_ALARM} = 0")
                append(" AND ${MediaStore.Audio.Media.IS_NOTIFICATION} = 0")
                append(" AND ${MediaStore.Audio.Media.IS_RINGTONE} = 0")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    append(" AND ${MediaStore.Audio.Media.IS_PODCAST} = 0")
                }
            }
        } else {
            "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        }
        val selectionArgs = if (filterNonMusic) {
            arrayOf(MIN_LOCAL_MUSIC_DURATION_MS.toString())
        } else {
            null
        }
        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

        runCatching {
            val projection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                AUDIO_PROJECTION + MediaStore.Audio.Media.RELATIVE_PATH
            } else {
                AUDIO_PROJECTION
            }
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder,
            )?.use { cursor ->
                val columns = AudioColumns(cursor)
                val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else {
                    -1
                }
                val treeUri = AppSettings.localMusicFolderUri.value
                val chosen = if (treeUri.isBlank()) null else selectedFolder(treeUri)
                while (cursor.moveToNext()) {
                    val displayName = cursor.getString(columns.displayName).orEmpty()
                    val durationMs = cursor.getLong(columns.duration)
                    val path = cursor.getString(columns.data)
                    val relativePath = if (relCol >= 0) cursor.getString(relCol) else null

                    if (filterNonMusic && !isEligibleLocalMusic(durationMs, displayName, path)) continue
                    if (treeUri.isNotBlank() && !isInFolder(path, chosen, relativePath)) continue

                    songs.add(columns.song(cursor, videoIdByUri))
                }
            }
        }.onFailure { Log.w(TAG, "Failed scanning device local music: ${it.message}") }

        extraLocalMusic?.invoke(context, songs) ?: songs
    }

    private val AUDIO_PROJECTION = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.DISPLAY_NAME,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.ALBUM,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.DATA,
        MediaStore.Audio.Media.DATE_ADDED,
        MediaStore.Audio.Media.DATE_MODIFIED,
        MediaStore.Audio.Media.TRACK,
    )

    private class AudioColumns(cursor: Cursor) {
        val id = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
        val displayName = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
        val title = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
        val artist = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
        val album = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
        val duration = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
        val data = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
        val dateAdded = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
        val dateModified = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
        val track = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK)

        fun song(cursor: Cursor, videoIdByUri: Map<String, String>): Song {
            val rowId = cursor.getLong(id)
            val name = cursor.getString(displayName).orEmpty()
            val durationMs = cursor.getLong(duration)
            val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, rowId).toString()
            val songTitle = cursor.getString(title).cleanTag()?.removeAudioExtension()
                ?: name.substringBeforeLast('.').takeIf { it.isNotBlank() }
                ?: "Track $rowId"
            val trackNumber = if (track >= 0 && !cursor.isNull(track)) {
                trackNumberFromMediaStore(cursor.getInt(track))
            } else {
                null
            }
            return Song(
                videoId = videoIdByUri[contentUri] ?: contentUri,
                title = songTitle,
                artist = cursor.getString(artist).cleanTag() ?: "Unknown Artist",
                thumbnailUrl = trackArtworkUrl(contentUri),
                durationText = durationMs.takeIf { it > 0 }?.let { formatDuration(it) },
                albumName = cursor.getString(album).cleanTag(),
                localUri = contentUri,
                localPath = cursor.getString(data),
                localDateAddedSeconds = cursor.getLong(dateAdded),
                localDateModifiedSeconds = cursor.getLong(dateModified),
                trackNumber = trackNumber,
            )
        }
    }

    /**
     * The cover for one track, not its album (`content://.../audio/media/<id>/albumart`),
     * avoiding the MediaStore catch-all "Music" folder album-art collision.
     */
    internal fun trackArtworkUrl(contentUri: String): String = "$contentUri/albumart"

    suspend fun present(context: Context, songs: List<Song>): List<Song> = withContext(Dispatchers.IO) {
        val mediaIds = songs.mapNotNull { it.localUri?.mediaStoreAudioId() }
        val existing = HashSet<Long>()
        val canAsk = mediaIds.isNotEmpty() && runCatching {
            mediaIds.distinct().chunked(500).forEach { chunk ->
                context.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.Audio.Media._ID),
                    "${MediaStore.Audio.Media._ID} IN (${chunk.joinToString(",")})",
                    null,
                    null,
                )?.use { cursor ->
                    while (cursor.moveToNext()) existing += cursor.getLong(0)
                }
            }
        }.isSuccess
        val trustMissing = canAsk && hasStoragePermission(context)
        songs.filter { song ->
            val uri = song.localUri ?: return@filter false
            val id = uri.mediaStoreAudioId()
            when {
                id != null -> id in existing || !trustMissing
                uri.startsWith("file://") -> Uri.parse(uri).path?.let { File(it).exists() } != false
                else -> true
            }
        }
    }

    private fun String.mediaStoreAudioId(): Long? {
        if (!startsWith("content://media/")) return null
        val uri = Uri.parse(this)
        val segments = uri.pathSegments
        if (segments.size < 2 || segments[segments.size - 2] != "media" || "audio" !in segments) return null
        return segments.last().toLongOrNull()
    }

    suspend fun songFromUri(context: Context, uri: Uri): Song = withContext(Dispatchers.IO) {
        mediaStoreRow(context, uri)?.let { return@withContext it }
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Audio"
        buildSongFromUri(context, uri.toString(), name)
    }

    private fun mediaStoreRow(context: Context, uri: Uri): Song? = runCatching {
        val resolver = context.contentResolver
        val (target, selection, args) = when {
            uri.scheme == "file" -> {
                val path = uri.path ?: return@runCatching null
                Triple(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "${MediaStore.Audio.Media.DATA} = ?", arrayOf(path))
            }
            uri.authority == MediaStore.AUTHORITY -> Triple(uri, null, null)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && DocumentsContract.isDocumentUri(context, uri) ->
                Triple(MediaStore.getMediaUri(context, uri) ?: return@runCatching null, null, null)
            else -> return@runCatching null
        }
        resolver.query(target, AUDIO_PROJECTION, selection, args, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val videoIdByUri = Downloads.saved.value.entries.associate { (id, saved) -> saved to id }
            AudioColumns(cursor).song(cursor, videoIdByUri)
        }
    }.getOrNull()

    /** Human-readable path for the folder setting without exposing provider internals. */
    fun selectedFolderLabel(treeUri: String): String? = selectedFolder(treeUri)?.label

    /** Resolves an on-disk folder path for stat/display when the tree URI maps to local storage. */
    fun selectedFolderDiskPath(treeUri: String): String? = selectedFolder(treeUri)?.rawAbsolutePath

    internal fun isInSelectedFolder(path: String?, treeUri: String): Boolean {
        if (treeUri.isBlank()) return true
        return isInFolder(path, selectedFolder(treeUri))
    }

    /**
     * Resolves a file inside the listener's granted local-music folder tree to
     * its document [Uri], enabling reads of non-audio sibling files (such as
     * `.lrc` lyrics) on Android 11+.
     */
    fun treeFileUri(absolutePath: String?): Uri? {
        val path = absolutePath ?: return null
        val treeUri = AppSettings.localMusicFolderUri.value
        if (treeUri.isBlank()) return null
        val tree = Uri.parse(treeUri)
        val documentId = extractTreeDocumentId(treeUri) ?: return null
        val childId = if (documentId.startsWith("raw:")) {
            "raw:$path"
        } else {
            val volume = documentId.substringBefore(':')
            val volumeRoot = if (volume.equals("primary", ignoreCase = true)) {
                "/storage/emulated/0"
            } else {
                "/storage/$volume"
            }
            if (!path.startsWith("$volumeRoot/", ignoreCase = true)) return null
            "$volume:${path.substring(volumeRoot.length + 1)}"
        }
        return runCatching { DocumentsContract.buildDocumentUriUsingTree(tree, childId) }.getOrNull()
    }

    private fun isInFolder(path: String?, folder: SelectedFolder?, relativePath: String? = null): Boolean {
        if (folder == null) return false
        val candidate = path?.normalizedPath()
        if (candidate != null && (candidate == folder.absolutePath || candidate.startsWith("${folder.absolutePath}/"))) {
            return true
        }
        val relNorm = relativePath?.normalizedPath()
        val folderRel = folder.relativePath.normalizedPath()
        if (!relNorm.isNullOrBlank() && folderRel.isNotBlank()) {
            return relNorm == folderRel || relNorm.startsWith("$folderRel/")
        }
        return false
    }

    private data class SelectedFolder(
        val absolutePath: String,
        val rawAbsolutePath: String,
        val relativePath: String,
        val label: String,
    )

    private fun selectedFolder(treeUri: String): SelectedFolder? = runCatching {
        if (treeUri.isBlank()) return@runCatching null
        val documentId = extractTreeDocumentId(treeUri) ?: return@runCatching null
        if (documentId.startsWith("raw:")) {
            val raw = documentId.removePrefix("raw:")
            val path = raw.normalizedPath()
            return@runCatching SelectedFolder(
                absolutePath = path,
                rawAbsolutePath = raw,
                relativePath = "",
                label = raw.trimEnd('/').substringAfterLast('/'),
            )
        }
        val volume = documentId.substringBefore(':')
        val relative = documentId.substringAfter(':', "").trim('/')
        val volumeRoot = if (volume.equals("primary", ignoreCase = true)) {
            "/storage/emulated/0"
        } else {
            "/storage/$volume"
        }
        val rawAbsolute = listOf(volumeRoot, relative).filter { it.isNotBlank() }.joinToString("/")
        SelectedFolder(
            absolutePath = rawAbsolute.normalizedPath(),
            rawAbsolutePath = rawAbsolute,
            relativePath = relative,
            label = relative.ifBlank { volume },
        )
    }.getOrNull()

    private fun extractTreeDocumentId(treeUri: String): String? {
        runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(treeUri)) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        val encoded = treeUri.substringAfter("/tree/", "")
            .substringBefore('/')
            .substringBefore('?')
            .takeIf { it.isNotBlank() }
            ?: return null
        return runCatching { java.net.URLDecoder.decode(encoded, "UTF-8") }.getOrNull()
    }

    private fun String.normalizedPath(): String =
        replace('\\', '/').trim('/').let { trimmed ->
            if (startsWith('/')) "/$trimmed" else trimmed
        }.lowercase(Locale.ROOT)

    /**
     * MediaStore's `IS_MUSIC` flag is advisory and often includes notification
     * sounds, voice notes and recorder output. Keep this second gate independent
     * of scanner metadata so the same bad rows stay out across Android vendors.
     */
    internal fun isEligibleLocalMusic(durationMs: Long, displayName: String, path: String?): Boolean {
        if (durationMs in 1 until MIN_LOCAL_MUSIC_DURATION_MS) return false

        val fileName = path?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: displayName
        val extension = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (extension !in localMusicExtensions) return false

        val normalizedPath = path
            ?.replace('\\', '/')
            ?.lowercase(Locale.ROOT)
            ?: return true
        return nonMusicPathSegments.none(normalizedPath::contains)
    }

    private fun String.removeAudioExtension(): String {
        val extension = substringAfterLast('.', "").lowercase(Locale.ROOT)
        return if (extension in localMusicExtensions || extension == "wav") {
            substringBeforeLast('.').ifBlank { this }
        } else {
            this
        }
    }

    private fun isAudioFileName(name: String): Boolean {
        val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return extension in localMusicExtensions || extension == "wav" || extension == "3gp"
    }

    /**
     * A song built from a file in the downloads folder the app has no record of
     * — one copied in by hand, or left behind by an install whose record is
     * gone.
     */
    private fun buildSongFromUri(
        context: Context,
        uriStr: String,
        fileName: String,
        scanned: ScannedTags? = null,
    ): Song {
        var title = fileName.substringBeforeLast(".")
        var artist = "Unknown Artist"
        var albumName: String? = null
        var durationText: String? = null
        var trackNumber: Int? = null
        var embeddedArt: String? = null

        runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, Uri.parse(uriStr))
                val metaTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                val metaArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                val metaAlbum = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                val metaDur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                val metaTrack = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)

                if (!metaTitle.isNullOrBlank()) title = metaTitle
                if (!metaArtist.isNullOrBlank()) artist = metaArtist
                albumName = metaAlbum.cleanTag()
                if (metaDur != null && metaDur > 0) durationText = formatDuration(metaDur)
                trackNumber = trackNumberFromTag(metaTrack)
                if (scanned?.artworkUrl == null) {
                    embeddedArt = cachedEmbeddedArt(
                        File(context.cacheDir, EMBEDDED_ART_DIR),
                        uriStr,
                        retriever.embeddedPicture,
                    )
                }
            } finally {
                retriever.release()
            }
        }

        return Song(
            videoId = uriStr,
            title = title,
            artist = artist,
            thumbnailUrl = scanned?.artworkUrl ?: embeddedArt,
            durationText = durationText,
            albumName = albumName ?: scanned?.albumName,
            localUri = uriStr,
            localPath = scanned?.localPath,
            localDateAddedSeconds = scanned?.dateAddedSeconds,
            localDateModifiedSeconds = scanned?.dateModifiedSeconds,
            trackNumber = trackNumber,
        )
    }

    internal fun trackNumberFromMediaStore(raw: Int?): Int? {
        if (raw == null || raw <= 0) return null
        val track = if (raw >= 1000) raw % 1000 else raw
        return track.takeIf { it in 1..999 }
    }

    internal fun cachedEmbeddedArt(dir: File, key: String, picture: ByteArray?): String? {
        if (picture == null || picture.isEmpty()) return null
        return runCatching {
            dir.mkdirs()
            val file = File(dir, "${key.hashCode().toUInt()}-${picture.size}.img")
            if (!file.exists()) file.writeBytes(picture)
            "file://${file.absolutePath}"
        }.getOrNull()
    }

    internal fun trackNumberFromTag(raw: String?): Int? {
        val head = raw?.substringBefore('/')?.trim() ?: return null
        return head.toIntOrNull()?.takeIf { it in 1..999 }
    }

    private fun formatDuration(ms: Long): String {
        val totalSecs = ms / 1000
        val minutes = totalSecs / 60
        val secs = totalSecs % 60
        return String.format(Locale.ROOT, "%d:%02d", minutes, secs)
    }
}
