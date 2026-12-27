package com.music.raaga.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.music.raaga.data.DebugLog as Log
import com.music.raaga.data.LocalMediaRepository
import com.music.raaga.data.settings.AppSettings
import androidx.annotation.RequiresApi
import com.music.raaga.data.model.Song
import com.music.raaga.data.model.durationMillis
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale

/**
 * Where a downloaded track goes, and how it gets there.
 *
 * The destination is the device's own Music folder, in a `Raaga`
 * subfolder — somewhere the file manager lists, other players can open, and a
 * user can back up or delete without going through this app. That choice is
 * what makes this class necessary at all: an app-private directory would be
 * four lines of [File], but a shared one crosses the scoped-storage line and
 * the two sides of that line have nothing in common.
 *
 * It goes through the audio collection rather than Downloads because that is
 * where audio belongs and where every other player on the device looks. What
 * first ruled Downloads out was narrower and is worth keeping on the record:
 * the files were `.webm` then — a container extension Android's own mime table
 * ties to video regardless of what MIME type this class declares for it — and a
 * Gallery app crawling Downloads for video-looking files does not care what a
 * column says otherwise. Nothing writes `.webm` any more (see [storable] and
 * `StreamResolver.resolveForDownload`), so that particular trap is behind us;
 * the conclusion it led to is still the right one.
 *
 *  - **API 29+** goes through [MediaStore]. There is no filesystem path to
 *    write to; the store mints a row, hands back a content uri, and the file
 *    exists at a location it chooses. `IS_PENDING` keeps the row invisible to
 *    everything else until the bytes are all there, so a cancelled download is
 *    never a half-file somebody can find and play.
 *  - **API 26–28** is a real path and a runtime permission. The file is written
 *    beside its final name with a `.part` suffix and renamed on completion,
 *    which is the same guarantee `IS_PENDING` gives for free above, and the
 *    media scanner is told afterwards or the file stays invisible to everything
 *    that reads the index rather than the disk.
 *
 * Neither side writes tags — this class only ever copies the bytes the server
 * on the other end sent. [MediaTagger] rewrites the finished file afterwards to
 * add them; the filename below is what every downloaded track carries
 * regardless of whether that rewrite finds a layout it recognises.
 */
object DownloadStore {

    private const val TAG = "Raaga"

    /** The subfolder of Music that everything lands in. */
    const val FOLDER = "Raaga"

    private val relativePath = "${Environment.DIRECTORY_MUSIC}/$FOLDER"

    /**
     * Whether saving needs `WRITE_EXTERNAL_STORAGE` asked for at runtime.
     *
     * Only below API 29. From there on the app writes through the media store,
     * which grants access to rows it created and needs no permission for them —
     * and the permission it would ask for isn't grantable anyway.
     *
     * Every version check in this file is written out inline rather than
     * routed through this, deliberately: lint reads an inline `SDK_INT`
     * comparison as a guard around the API-29 calls beside it and does not
     * read a boolean property the same way, so hiding the check behind a name
     * costs a `NewApi` error on the release build.
     */
    fun needsLegacyPermission(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q

    private val nameLock = Any()
    private val reservedNames = HashSet<String>()

    /** First `Name (n).ext` not already present in the download folder. */
    fun nextAvailableName(context: Context, name: String): String = nextAvailableName(name) { existing(context, it) != null }

    /**
     * Reserve a destination name and begin writing it, atomically.
     *
     * Two workers can finish downloads with the same artist/title at once; both
     * seeing "no file yet" and choosing the same name would make one overwrite
     * the other. The reservation closes the gap between choosing and writing,
     * and is released by [Pending.commit] or [Pending.abort].
     */
    fun reserveAndBegin(context: Context, baseName: String, mimeType: String, song: Song? = null): Pending = synchronized(nameLock) {
        val dot = baseName.lastIndexOf('.')
        val stem = if (dot > 0) baseName.substring(0, dot) else baseName
        val extension = if (dot > 0) baseName.substring(dot) else ""
        var candidate = baseName
        var suffix = 2
        while (candidate in reservedNames || existing(context, candidate) != null) {
            candidate = "$stem (${suffix++})$extension"
        }
        reservedNames += candidate
        try {
            begin(context, candidate, mimeType, song).also { pending ->
                pending.releaseReservation = { synchronized(nameLock) { reservedNames.remove(candidate) } }
            }
        } catch (t: Throwable) {
            reservedNames.remove(candidate)
            throw t
        }
    }

    /** Distinct from a network failure: a full device must say so. */
    internal fun requireFreeSpace(availableBytes: Long, minimumBytes: Long) {
        if (availableBytes < minimumBytes) {
            throw InsufficientSpaceException(
                "Not enough free storage — ${minimumBytes / (1024 * 1024)} MB is required before downloading",
            )
        }
    }

    /**
     * Extra room a transfer must leave beside the bytes it still has to write.
     *
     * Tagging rewrites the finished file with the cover and lyrics embedded, so
     * the last thing a download does needs somewhere to put a second copy of
     * itself. Eight megabytes covers a full-size cover and a long lyric sheet;
     * anything larger would start refusing downloads that would in fact have
     * finished.
     */
    internal const val TRANSFER_HEADROOM_BYTES = 8L * 1024 * 1024

    /**
     * Whether a transfer with [remainingBytes] still to write fits in
     * [availableBytes].
     *
     * A null or negative remainder means the length is not known — a chunked
     * response, or a manifest being fetched segment by segment — and only the
     * headroom is required. That is deliberately the conservative choice in the
     * other direction: refusing a download because of a guess is worse than
     * letting it run and failing at ENOSPC, which [Downloads] now reports as a
     * storage fault rather than a network one.
     */
    internal fun transferFits(availableBytes: Long, remainingBytes: Long?): Boolean {
        val remaining = (remainingBytes ?: 0L).coerceAtLeast(0L)
        return availableBytes >= remaining + TRANSFER_HEADROOM_BYTES
    }

    /** Free space on the volume downloads are currently being written to. */
    fun availableBytes(context: Context): Long = StatFs(freeSpacePath(context)).availableBytes

    /**
     * Fail a transfer that cannot finish, before it writes the bytes it would
     * have to throw away.
     *
     * The check at [begin] is a snapshot taken before the first byte; a queue of
     * four lossless albums can fill the device long before the last one starts.
     * This is the same question asked again mid-flight, which is the only way a
     * download that is *already* doomed stops early enough to say why.
     */
    fun requireTransferSpace(context: Context, remainingBytes: Long?) {
        val available = availableBytes(context)
        if (transferFits(available, remainingBytes)) return
        val needed = ((remainingBytes ?: 0L).coerceAtLeast(0L) + TRANSFER_HEADROOM_BYTES) / (1024 * 1024)
        throw InsufficientSpaceException(
            "Not enough free storage to finish this download — $needed MB still to write",
        )
    }

    // ---- Naming -------------------------------------------------------------

    /**
     * What the file is called: `Artist - Title.ext`.
     *
     * Artist first because a Music folder is sorted by name and nothing
     * else — no tags to group by — so leading with the artist is the only thing
     * that puts an album back together in the listing.
     */
    fun fileNameFor(song: Song, extension: String): String {
        val artist = sanitise(song.artist)
        val title = sanitise(song.title)
        val stem = when {
            artist.isEmpty() -> title
            title.isEmpty() -> artist
            else -> "$artist - $title"
        }.ifEmpty { song.videoId }
        return "${stem.take(MAX_STEM_CHARS).trimEnd()}.$extension"
    }

    /**
     * Everything a FAT32 volume, the media store or a shell would each object
     * to for its own reasons, plus the whitespace that survives them.
     */
    private fun sanitise(raw: String): String = raw
        .replace(ILLEGAL, " ")
        .replace(WHITESPACE, " ")
        .trim()
        .trim('.')

    private val ILLEGAL = Regex("""[\\/:*?"<>|\x00-\x1F]""")
    private val WHITESPACE = Regex("""\s+""")

    /** Long enough for anything real, short of the 255-byte filename ceiling. */
    private const val MAX_STEM_CHARS = 120

    /** Name allocation that never overwrites an unrelated recording. */
    internal fun nextAvailableName(name: String, taken: (String) -> Boolean): String {
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val extension = if (dot > 0) name.substring(dot) else ""
        var suffix = 2
        while (true) {
            val candidate = "$stem ($suffix)$extension"
            if (!taken(candidate)) return candidate
            suffix++
        }
    }

    /** Free space required before starting a new download. */
    private const val MIN_FREE_BYTES = 64L * 1024 * 1024

    class InsufficientSpaceException(message: String) : IllegalStateException(message)

    /** What a file of some codec is called and what the store is told it is. */
    class Storable(val extension: String, val mimeType: String)

    /**
     * How to file a track of [codec], or null if this device won't have it.
     *
     * A source that can serve lossless does not thereby serve something Android
     * will keep: the media store's audio collection accepts a closed list of
     * MIME types, and one it doesn't recognise is refused outright at [begin] —
     * which is a download that cannot start rather than one that sounds worse
     * than hoped. Anything not answered for here falls the caller back to
     * YouTube's AAC, so an unfamiliar codec costs quality and not the download.
     *
     * Kept as a table rather than derived from the codec string because two of
     * these are not the identity mapping they look like. WAV's registered type
     * is `audio/x-wav` on Android, and ALAC ships inside an MP4 container, so an
     * ALAC file is an `.m4a` as far as both the store and [Mp4Tagger] are
     * concerned — the tagger works on the box tree and never asks what the
     * samples inside are.
     */
    fun storable(codec: String?): Storable? = when (codec?.lowercase(Locale.ROOT)?.trim()) {
        "flac", "x-flac" -> Storable("flac", "audio/flac")
        "wav", "x-wav", "wave" -> Storable("wav", "audio/x-wav")
        "alac", "m4a", "mp4", "eac3-joc", "ec3-joc", "dolby-atmos" -> Storable("m4a", "audio/mp4")
        else -> null
    }

    // ---- Lookup -------------------------------------------------------------

    /**
     * The uri of a file already saved under this name, or null.
     *
     * Worth asking before every download because the media store does not
     * refuse a duplicate — it silently renames it to `… (1)`, and a user who
     * taps download twice gets two copies rather than being told they already
     * have one.
     */
    fun existing(context: Context, name: String): Uri? {
        if (!AppSettings.exportDownloads.value) {
            return privateFile(context, name).takeIf { it.exists() }?.let(Uri::fromFile)
        }
        customDownloadTreeUri()?.let { return safFind(context, it, name) }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            mediaStoreEntry(context, name)
        } else {
            legacyFile(name).takeIf { it.exists() }?.let(Uri::fromFile)
        }
    }

    private fun customDownloadTreeUri(): Uri? {
        if (!AppSettings.exportDownloads.value) return null
        val raw = AppSettings.downloadFolderUri.value
        return raw.takeIf { it.isNotBlank() }?.let(Uri::parse)
    }

    private fun safFind(context: Context, treeUri: Uri, name: String): Uri? = runCatching {
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
        context.contentResolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            ),
            null,
            null,
            null,
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            while (cursor.moveToNext()) {
                if (cursor.getString(nameCol) == name) {
                    val docId = cursor.getString(idCol) ?: continue
                    return@runCatching DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                }
            }
            null
        }
    }.onFailure { Log.w(TAG, "SAF lookup failed for $name: ${it.message}") }.getOrNull()

    private fun safCreateDocument(context: Context, treeUri: Uri, mimeType: String, name: String): Uri {
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        return DocumentsContract.createDocument(context.contentResolver, parentUri, mimeType, name)
            ?: error("Could not create $name in selected download folder")
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun mediaStoreEntry(context: Context, name: String): Uri? = runCatching {
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND " +
                "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
            arrayOf(name, "%$FOLDER%"),
            null,
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI.buildUpon()
                .appendPath(cursor.getLong(0).toString())
                .build()
        }
    }.onFailure { Log.w(TAG, "media store lookup failed for $name: ${it.message}") }.getOrNull()

    /**
     * Whether [uri] still names a file that is there.
     *
     * The record of what has been downloaded is kept by this app, but the files
     * are not this app's to keep: they sit in a folder built for the user to
     * manage, and one deleted from a file manager leaves the record behind
     * claiming a download that no longer exists. Cheap to ask, and the answer
     * is what stops the menu offering to delete nothing.
     */
    fun exists(context: Context, uri: Uri): Boolean = runCatching {
        if (uri.scheme == "file") return uri.path?.let { File(it).exists() } == true
        context.contentResolver.openFileDescriptor(uri, "r")?.use { true } == true
    }.getOrDefault(false)

    /**
     * The media store's added and modified times for a download saved through
     * it, in seconds, or nulls for anything the store cannot answer for (a
     * `file://` download, a row since removed, a column left empty).
     */
    fun mediaStoreDates(context: Context, uri: Uri): Pair<Long?, Long?> {
        if (uri.scheme != "content") return null to null
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.DATE_MODIFIED),
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                fun seconds(index: Int): Long? =
                    if (cursor.isNull(index)) null else cursor.getLong(index).takeIf { it > 0 }
                seconds(0) to seconds(1)
            }
        }.onFailure { Log.w(TAG, "could not read dates for $uri: ${it.message}") }
            .getOrNull() ?: (null to null)
    }

    private const val MIN_AUDIO_BYTES = 8L

    /**
     * Checks file size, magic bytes / container header, and (for HLS/DASH) referenced segment completeness.
     */
    fun isIntact(context: Context, uri: Uri, extensionHint: String? = null): Boolean = runCatching {
        if (uri.scheme == "file") {
            val file = uri.path?.let(::File) ?: return@runCatching false
            return@runCatching verifyFileIntegrity(file, extensionHint)
        }
        val statSize = context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
        if (statSize != null && statSize == 0L) return@runCatching false
        val head = context.contentResolver.openInputStream(uri)?.use { readAtMost(it, 32) }
            ?: return@runCatching false
        hasValidAudioHeader(head, extensionHint)
    }.getOrDefault(false)

    internal fun verifyFileIntegrity(file: File, extensionHint: String? = null): Boolean {
        if (!file.isFile || file.length() <= 0L) return false
        val ext = (extensionHint ?: file.extension).trim().lowercase(Locale.ROOT).takeIf { it.isNotEmpty() }
        if (ext == "m3u8") return verifyHlsPackage(file)
        if (file.length() < MIN_AUDIO_BYTES) return false
        val head = runCatching { file.inputStream().use { readAtMost(it, 32) } }.getOrNull() ?: return false
        return hasValidAudioHeader(head, ext)
    }

    internal fun verifyHlsPackage(manifestFile: File): Boolean = runCatching {
        if (!manifestFile.isFile || manifestFile.length() <= 0L) return@runCatching false
        val parent = manifestFile.parentFile ?: return@runCatching false
        val text = manifestFile.readText()
        if (!text.startsWith("#EXTM3U")) return@runCatching false
        val refs = mutableListOf<String>()
        Regex("""#EXT-X-MAP:.*URI=\"([^\"]+)\"""").findAll(text).forEach { match ->
            match.groupValues[1].trim().takeIf { it.isNotEmpty() }?.let(refs::add)
        }
        text.lineSequence().map(String::trim).filter { it.isNotEmpty() && !it.startsWith('#') }
            .forEach(refs::add)
        if (refs.isEmpty()) return@runCatching false
        val parentCanonical = parent.canonicalFile
        refs.distinct().all { rel ->
            val seg = File(parent, rel).canonicalFile
            seg.path.startsWith(parentCanonical.path + File.separator) &&
                seg.isFile &&
                seg.length() > 0L
        }
    }.getOrDefault(false)

    internal fun hasValidAudioHeader(head: ByteArray, extensionHint: String? = null): Boolean {
        val ext = extensionHint?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        if (ext == "m3u8") return head.startsWithAscii("#EXTM3U")
        if (head.size < MIN_AUDIO_BYTES) return false
        if (head.all { it == 0.toByte() }) return false
        val textPrefix = head.decodeToString(0, minOf(head.size, 32)).trimStart().lowercase(Locale.ROOT)
        if (textPrefix.startsWith("<!doc") ||
            textPrefix.startsWith("<html") ||
            textPrefix.startsWith("<?xml") ||
            textPrefix.startsWith("<mpd") ||
            textPrefix.startsWith("<error") ||
            textPrefix.startsWith("{\"error")
        ) {
            return false
        }
        val isFlac = head.startsWithAscii("fLaC")
        val isMp4 = head.size >= 8 && head.sliceBytesEqual(4, "ftyp")
        val isEbml = head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() &&
            head[2] == 0xDF.toByte() && head[3] == 0xA3.toByte()
        val isOgg = head.startsWithAscii("OggS")
        val isId3 = head.startsWithAscii("ID3")
        val isMpegSync = head[0] == 0xFF.toByte() && (head[1].toInt() and 0xE0) == 0xE0
        val isRiffWave = head.startsWithAscii("RIFF") && (head.size < 12 || head.sliceBytesEqual(8, "WAVE"))
        val isM3u8 = head.startsWithAscii("#EXTM3U")
        return when (ext) {
            "flac", "x-flac" -> isFlac || isId3
            "m4a", "mp4", "alac", "m4b", "aac" -> isMp4 || isId3 || isMpegSync
            "webm", "mkv", "weba" -> isEbml
            "ogg", "oga", "opus" -> isOgg || isEbml
            "mp3" -> isId3 || isMpegSync
            "wav", "wave", "x-wav" -> isRiffWave
            else -> isFlac || isMp4 || isEbml || isOgg || isId3 || isMpegSync || isRiffWave || isM3u8
        }
    }

    internal fun readAtMost(input: InputStream, maxBytes: Int): ByteArray {
        val buf = ByteArray(maxBytes)
        var offset = 0
        while (offset < maxBytes) {
            val read = input.read(buf, offset, maxBytes - offset)
            if (read <= 0) break
            offset += read
        }
        return if (offset == maxBytes) buf else buf.copyOf(offset)
    }

    private fun ByteArray.startsWithAscii(ascii: String): Boolean = sliceBytesEqual(0, ascii)

    private fun ByteArray.sliceBytesEqual(offset: Int, ascii: String): Boolean {
        if (offset < 0 || size < offset + ascii.length) return false
        for (i in ascii.indices) {
            if (this[offset + i] != ascii[i].code.toByte()) return false
        }
        return true
    }

    internal data class PartMeta(val key: String, val totalBytes: Long)

    internal fun partRoot(context: Context): File =
        File(context.filesDir, "download_parts").apply { if (!exists()) mkdirs() }

    internal fun partFileFor(context: Context, videoId: String): File =
        File(partRoot(context), "${offlinePackageDirName(videoId)}.part")

    internal fun partMetaFor(context: Context, videoId: String): File =
        File(partRoot(context), "${offlinePackageDirName(videoId)}.meta")

    internal fun readPartMeta(metaFile: File): PartMeta? = runCatching {
        if (!metaFile.isFile) return@runCatching null
        val lines = metaFile.readLines()
        val key = lines.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return@runCatching null
        val total = lines.getOrNull(1)?.toLongOrNull() ?: -1L
        PartMeta(key, total)
    }.getOrNull()

    internal fun writePartMeta(metaFile: File, key: String, totalBytes: Long) {
        metaFile.parentFile?.mkdirs()
        metaFile.writeText("$key\n$totalBytes")
    }

    internal fun deletePart(context: Context, videoId: String) {
        partFileFor(context, videoId).delete()
        partMetaFor(context, videoId).delete()
    }

    fun delete(context: Context, uri: Uri): Boolean = runCatching {
        when {
            uri.scheme == "file" -> {
                uri.path?.let { path ->
                    val file = File(path)
                    if (file.name == "playlist.m3u8" && file.parentFile?.parentFile?.name == "offline-hls") {
                        file.parentFile?.deleteRecursively() == true
                    } else {
                        file.delete()
                    }
                } == true
            }
            DocumentsContract.isDocumentUri(context, uri) &&
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }.getOrDefault(false) -> true
            else -> context.contentResolver.delete(uri, null, null) > 0
        }
    }.onFailure { Log.w(TAG, "could not delete $uri: ${it.message}") }.getOrDefault(false)

    // ---- Writing ------------------------------------------------------------

    /**
     * A destination that exists but is not yet a file anyone else can see.
     *
     * Every path out of here is either [commit] or [abort]; there is no third
     * option, because the thing being protected against is a partial file
     * surviving a failure and looking like a whole one.
     */
    class Pending internal constructor(
        private val context: Context,
        val uri: Uri,
        val name: String,
        /** Set on the legacy, private, and SAF-staged paths: the `.part` file being written. */
        private val part: File?,
        /** Set on the legacy and private paths only: what [part] is renamed to. */
        private val target: File?,
        /** Set when committing into a user-selected SAF directory tree. */
        private val safTreeUri: Uri? = null,
        private val mimeType: String = "application/octet-stream",
    ) {
        internal var releaseReservation: (() -> Unit)? = null
        private var reservationReleased = false

        private fun releaseOnce() {
            if (reservationReleased) return
            reservationReleased = true
            releaseReservation?.invoke()
            releaseReservation = null
        }
        /** The bytes being built, whether this is a MediaStore row or a legacy `.part` file. */
        val tagUri: Uri get() = part?.let(Uri::fromFile) ?: uri

        fun openStream(): OutputStream =
            part?.outputStream()
                ?: context.contentResolver.openOutputStream(uri)
                ?: error("Could not open $name for writing")

        /** @return the uri the finished file can be reached at. */
        fun commit(song: Song? = null): Uri {
            try {
                return commitNow(song)
            } finally {
                releaseOnce()
            }
        }

        private fun commitNow(song: Song? = null): Uri {
            if (safTreeUri != null && part != null) {
                val created = safCreateDocument(context, safTreeUri, mimeType, name)
                try {
                    val out = context.contentResolver.openOutputStream(created, "w")
                        ?: error("Could not open destination for $name")
                    out.use { sink ->
                        part.inputStream().use { input -> input.copyTo(sink) }
                    }
                } catch (t: Throwable) {
                    runCatching { DocumentsContract.deleteDocument(context.contentResolver, created) }
                    throw t
                } finally {
                    part.delete()
                }
                LocalMediaRepository.selectedFolderDiskPath(safTreeUri.toString())?.let { folderPath ->
                    val scannedFile = File(folderPath, name)
                    if (scannedFile.exists()) {
                        MediaScannerConnection.scanFile(context, arrayOf(scannedFile.absolutePath), null, null)
                    }
                }
                return created
            }
            if (part != null && target != null) {
                if (!part.renameTo(target)) error("Could not finish writing $name")
                // Nothing indexes a file that simply appeared; without this it
                // is on disk and invisible to every app that lists media.
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(target.absolutePath),
                    null,
                    null,
                )
                return Uri.fromFile(target)
            }
            val updateValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
                if (song != null) {
                    if (song.title.isNotBlank()) put(MediaStore.Audio.Media.TITLE, song.title)
                    if (song.artist.isNotBlank()) put(MediaStore.Audio.Media.ARTIST, song.artist)
                    if (!song.albumName.isNullOrBlank()) put(MediaStore.Audio.Media.ALBUM, song.albumName)
                    val dur = song.durationMillis()
                    if (dur > 0L) put(MediaStore.Audio.Media.DURATION, dur)
                }
            }
            context.contentResolver.update(
                uri,
                updateValues,
                null,
                null,
            )

            // Trigger system MediaScanner so third-party music players (Poweramp, Samsung Music, VLC, etc.) immediately index the tags
            runCatching {
                val exportedPath = File(
                    File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), FOLDER),
                    name,
                )
                if (exportedPath.exists()) {
                    MediaScannerConnection.scanFile(context, arrayOf(exportedPath.absolutePath), null, null)
                }
            }
            return uri
        }

        fun abort() {
            try {
                part?.delete()
                if (part == null) runCatching { context.contentResolver.delete(uri, null, null) }
            } finally {
                releaseOnce()
            }
        }
    }

    /**
     * Reserve [name] and return somewhere to write it.
     *
     * @throws IllegalStateException if the folder or the store row can't be
     *   made — a failure worth surfacing, since every one of them means the
     *   download cannot start rather than that it might not finish.
     */
    fun begin(context: Context, name: String, mimeType: String, song: Song? = null): Pending {
        requireFreeSpace(StatFs(freeSpacePath(context)).availableBytes, MIN_FREE_BYTES)
        if (!AppSettings.exportDownloads.value) {
            val target = privateFile(context, name)
            val folder = target.parentFile ?: error("No download folder")
            if (!folder.exists() && !folder.mkdirs()) error("Could not create ${folder.path}")
            val part = File(folder, ".$name.part")
            part.delete()
            return Pending(context, Uri.fromFile(target), name, part = part, target = target)
        }
        customDownloadTreeUri()?.let { treeUri ->
            val stageFolder = File(context.cacheDir, "download-stage")
            if (!stageFolder.exists() && !stageFolder.mkdirs()) error("Could not create ${stageFolder.path}")
            val part = File(stageFolder, ".$name.part")
            part.delete()
            return Pending(
                context = context,
                uri = Uri.fromFile(part),
                name = name,
                part = part,
                target = null,
                safTreeUri = treeUri,
                mimeType = mimeType,
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
                if (song != null) {
                    if (song.title.isNotBlank()) put(MediaStore.Audio.Media.TITLE, song.title)
                    if (song.artist.isNotBlank()) put(MediaStore.Audio.Media.ARTIST, song.artist)
                    if (!song.albumName.isNullOrBlank()) put(MediaStore.Audio.Media.ALBUM, song.albumName)
                    val dur = song.durationMillis()
                    if (dur > 0L) put(MediaStore.Audio.Media.DURATION, dur)
                }
            }
            // A MIME type the audio collection doesn't recognise is not a null
            // return but an IllegalArgumentException thrown from inside the
            // resolver, several frames away from anything that names the
            // download it belongs to. Every type written here came from
            // [storable] or from the stream resolver, so landing in this branch
            // means one of those two is wrong about this device — worth saying
            // in those words the first time it happens again.
            val uri = runCatching {
                context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            }.getOrElse { cause ->
                Log.w(TAG, "the media store refused $mimeType for $name: ${cause.message}")
                error("Android won't store ${name.substringAfterLast('.', mimeType)} files in Music")
            } ?: error("Could not create $name in Music")
            return Pending(context, uri, name, part = null, target = null)
        }

        val target = legacyFile(name)
        val folder = target.parentFile ?: error("No Music folder on this device")
        if (!folder.exists() && !folder.mkdirs()) error("Could not create ${folder.path}")
        val part = File(folder, "$name.part")
        part.delete()
        return Pending(context, Uri.fromFile(target), name, part = part, target = target)
    }

    @Suppress("DEPRECATION")
    private fun legacyFile(name: String) = File(
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), FOLDER),
        name,
    )

    /** Where offline HLS and DASH packages live — one directory each. */
    private fun packageRoot(context: Context): File = File(context.filesDir, "offline-hls")

    /**
     * A package directory younger than this is assumed to be a download that is
     * still running.
     *
     * The only way a package directory exists without a record pointing at it is
     * that its download has not finished yet — [Downloads.remember] is what
     * writes the record, and it runs after the bytes. A day is far longer than
     * any download takes and far shorter than a user would notice storage
     * disappearing, so it separates "in flight" from "abandoned" without asking
     * anything that can rage.
     */
    internal const val ORPHAN_MIN_AGE_MS = 24L * 60 * 60 * 1000L

    /**
     * Package directories that no record points at and that are too old to be a
     * download in progress.
     *
     * Both conditions are necessary. Referenced-only would never delete anything,
     * which is the state this finding describes; age-only would delete the
     * package a download is currently filling. Takes the directory listing and
     * the clock rather than reading them so the rule can be tested on a folder
     * it built itself.
     */
    internal fun orphanedPackages(
        root: File,
        referenced: Set<String>,
        nowMillis: Long,
        minAgeMillis: Long = ORPHAN_MIN_AGE_MS,
    ): List<File> {
        val entries = root.listFiles() ?: return emptyList()
        return entries.filter { entry ->
            entry.isDirectory &&
                entry.name !in referenced &&
                nowMillis - entry.lastModified() >= minAgeMillis
        }
    }

    /**
     * Delete [packages] and everything inside them.
     *
     * Separate from the sweep so the rule and the deleting can be tested without
     * a `Context`, and so nothing here needs a logger: this is called with
     * directories a test built itself.
     *
     * @return how many directories were removed.
     */
    internal fun removePackages(packages: List<File>): Int =
        packages.count { it.deleteRecursively() }

    /**
     * Remove the packages [orphanedPackages] names, and everything inside them.
     *
     * Covers the sidecars as well as the audio: a package holds `playlist.m3u8`,
     * its segments, `lyrics.lrc` and `cover.jpg`, so reclaiming the directory is
     * what reclaims the artwork too — including the covers that belong to a
     * package whose record was lost.
     *
     * @return how many directories were removed.
     */
    fun reclaimOrphanedPackages(
        context: Context,
        referenced: Set<String>,
        nowMillis: Long = System.currentTimeMillis(),
        minAgeMillis: Long = ORPHAN_MIN_AGE_MS,
    ): Int {
        val orphans = orphanedPackages(packageRoot(context), referenced, nowMillis, minAgeMillis)
        val removed = removePackages(orphans)
        if (removed > 0) Log.d(TAG, "reclaimed $removed orphaned offline packages")
        return removed
    }

    /**
     * The volume a download is about to be written to.
     *
     * Not always [Context.getFilesDir]. An exported download lands in the shared
     * Music folder, which on many phones is a different volume — and the only
     * one a full card affects — so measuring internal storage there answered the
     * wrong question.
     */
    private fun freeSpacePath(context: Context): String =
        if (AppSettings.exportDownloads.value) {
            val customPath = AppSettings.downloadFolderUri.value
                .takeIf { it.isNotBlank() }
                ?.let { LocalMediaRepository.selectedFolderDiskPath(it) }
                ?.let(::File)
                ?.takeIf { it.exists() }
                ?.path
            @Suppress("DEPRECATION")
            customPath ?: Environment.getExternalStorageDirectory().path
        } else {
            context.filesDir.path
        }

    private fun privateFile(context: Context, name: String) =
        File(File(context.filesDir, "downloads"), name)

    /**
     * Writes sidecar files such as synced lyrics (`.lrc`) and album artwork (`.jpg`)
     * alongside the downloaded track.
     */
    fun writeSidecarFile(
        context: Context,
        baseName: String,
        extension: String,
        mimeType: String,
        bytes: ByteArray,
    ) {
        if (bytes.isEmpty()) return
        val fileName = "$baseName.$extension"
        runCatching {
            if (!AppSettings.exportDownloads.value) {
                val folder = File(context.filesDir, "downloads")
                if (!folder.exists()) folder.mkdirs()
                File(folder, fileName).writeBytes(bytes)
                return
            }

            customDownloadTreeUri()?.let { treeUri ->
                safFind(context, treeUri, fileName)?.let { oldUri ->
                    delete(context, oldUri)
                }
                val docUri = safCreateDocument(context, treeUri, mimeType, fileName)
                context.contentResolver.openOutputStream(docUri, "w")?.use { it.write(bytes) }
                LocalMediaRepository.selectedFolderDiskPath(treeUri.toString())?.let { folderPath ->
                    val destFile = File(folderPath, fileName)
                    if (destFile.exists()) {
                        MediaScannerConnection.scanFile(context, arrayOf(destFile.absolutePath), arrayOf(mimeType), null)
                    }
                }
                return
            }

            @Suppress("DEPRECATION")
            val musicFolder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), FOLDER)
            if (!musicFolder.exists()) musicFolder.mkdirs()
            val destFile = File(musicFolder, fileName)
            destFile.writeBytes(bytes)

            MediaScannerConnection.scanFile(context, arrayOf(destFile.absolutePath), arrayOf(mimeType), null)
        }.onFailure {
            Log.w(TAG, "could not write sidecar $fileName: ${it.message}")
        }
    }
}