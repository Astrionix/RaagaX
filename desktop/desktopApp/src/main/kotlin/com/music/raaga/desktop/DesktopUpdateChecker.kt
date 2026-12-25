package com.music.raaga.desktop

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Handles checking, in-app downloading, and installing OTA updates for Desktop.
 *
 * Isolated to desktop assets only (.exe / .msi / .dmg / .AppImage). Mobile APK releases
 * are completely ignored so desktop is never disturbed by mobile updates.
 */
internal object DesktopUpdateChecker {

    sealed interface DownloadState {
        object Idle : DownloadState
        data class Downloading(val progress: Float, val downloadedBytes: Long, val totalBytes: Long) : DownloadState
        data class Ready(val file: File, val version: String) : DownloadState
        data class Failed(val message: String) : DownloadState
    }

    data class UpdateInfo(
        val version: String,
        val releaseUrl: String,
        val downloadUrl: String?,
        val notes: String?,
        val fileName: String? = null,
    )

    val currentVersion: String = System.getProperty("raaga.version") ?: "2.1.7"

    private const val RELEASES_URL =
        "https://api.github.com/repos/Astrionix/RaagaX/releases"

    private val json = Json { ignoreUnknownKeys = true }

    private val httpClient by lazy {
        com.music.raaga.data.Http.transportClient.newBuilder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val _downloadState = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val downloadState: StateFlow<DownloadState> = _downloadState.asStateFlow()

    private var downloadJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO)

    suspend fun check(): UpdateInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(RELEASES_URL)
                .header("User-Agent", "RaagaDesktop")
                .header("Accept", "application/vnd.github.v3+json")
                .get()
                .build()

            val body = httpClient.newCall(request).execute().use { response ->
                if (response.code !in 200..299) return@runCatching null
                response.body.string()
            }

            val jsonElement = json.parseToJsonElement(body)
            val releases = (jsonElement as? JsonArray)?.mapNotNull { it as? JsonObject }
                ?: listOfNotNull(jsonElement as? JsonObject)

            // Strictly filter for releases that have a desktop binary for this platform
            val candidate = releases.firstNotNullOfOrNull { release ->
                val tagName = release["tag_name"]?.jsonPrimitive?.contentOrNull ?: return@firstNotNullOfOrNull null
                val htmlUrl = release["html_url"]?.jsonPrimitive?.contentOrNull ?: return@firstNotNullOfOrNull null
                val notes = release["body"]?.jsonPrimitive?.contentOrNull
                val latest = tagName.removePrefix("v").trim()
                if (!isNewer(latest, currentVersion)) return@firstNotNullOfOrNull null
                val asset = findPlatformAsset(release) ?: return@firstNotNullOfOrNull null
                UpdateInfo(
                    version = latest,
                    releaseUrl = htmlUrl,
                    downloadUrl = asset.first,
                    fileName = asset.second,
                    notes = notes,
                )
            }
            candidate
        }.getOrNull()
    }

    private fun findPlatformAsset(release: JsonObject): Pair<String, String>? {
        val os = System.getProperty("os.name").lowercase()
        val assets = release["assets"]?.jsonArray?.mapNotNull { it as? JsonObject } ?: return null

        fun score(name: String): Int = when {
            os.contains("windows") || os.contains("win") -> when {
                name.endsWith("-windows-setup.exe", ignoreCase = true) ||
                    (name.startsWith("Raaga-Setup-", ignoreCase = true) && name.endsWith(".exe", ignoreCase = true)) -> 120
                name.endsWith("-windows-setup.msi", ignoreCase = true) ||
                    name.endsWith(".msi", ignoreCase = true) -> 100
                name.endsWith(".exe", ignoreCase = true) -> 80
                else -> -1
            }
            os.contains("mac") -> when {
                name.endsWith(".dmg", ignoreCase = true) -> 100
                name.endsWith(".pkg", ignoreCase = true) -> 80
                else -> -1
            }
            else -> when {
                name.endsWith(".AppImage", ignoreCase = true) -> 100
                name.endsWith(".deb", ignoreCase = true) -> 60
                name.endsWith(".rpm", ignoreCase = true) -> 50
                else -> -1
            }
        }

        val found = assets
            .filter { asset ->
                val state = asset["state"]?.jsonPrimitive?.contentOrNull
                (state == null || state == "uploaded") &&
                    score(asset["name"]?.jsonPrimitive?.contentOrNull.orEmpty()) >= 0
            }
            .maxByOrNull { asset -> score(asset["name"]?.jsonPrimitive?.contentOrNull.orEmpty()) }
            ?: return null

        val url = found["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return null
        val name = found["name"]?.jsonPrimitive?.contentOrNull ?: "update-installer"
        return url to name
    }

    fun startDownload(update: UpdateInfo) {
        val url = update.downloadUrl ?: return
        downloadJob?.cancel()
        _downloadState.value = DownloadState.Downloading(0f, 0L, 0L)

        downloadJob = scope.launch {
            try {
                val tempDir = File(System.getProperty("java.io.tmpdir"), "RaagaUpdates")
                tempDir.mkdirs()
                val targetFile = File(tempDir, update.fileName ?: "Raaga-Setup-${update.version}.exe")

                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "RaagaDesktop")
                    .get()
                    .build()

                val downloadClient = httpClient.newBuilder()
                    .readTimeout(10, TimeUnit.MINUTES)
                    .build()
                downloadClient.newCall(request).execute().use { response ->
                    if (response.code !in 200..299) {
                        _downloadState.value = DownloadState.Failed("Server returned HTTP ${response.code}")
                        return@launch
                    }

                    val contentLength = response.header("Content-Length")?.toLongOrNull() ?: 0L
                    var downloaded = 0L

                    response.body.byteStream().use { input ->
                        FileOutputStream(targetFile).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var read: Int
                            var lastReportTime = System.currentTimeMillis()

                            while (input.read(buffer).also { read = it } != -1) {
                                output.write(buffer, 0, read)
                                downloaded += read

                                val now = System.currentTimeMillis()
                                if (now - lastReportTime > 150) {
                                    val progress = if (contentLength > 0) downloaded.toFloat() / contentLength.toFloat() else 0f
                                    _downloadState.value = DownloadState.Downloading(progress.coerceIn(0f, 1f), downloaded, contentLength)
                                    lastReportTime = now
                                }
                            }
                        }
                    }
                }

                if (targetFile.exists() && targetFile.length() > 0) {
                    _downloadState.value = DownloadState.Ready(targetFile, update.version)
                } else {
                    _downloadState.value = DownloadState.Failed("Downloaded file is empty")
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) {
                    _downloadState.value = DownloadState.Idle
                } else {
                    _downloadState.value = DownloadState.Failed(e.message ?: "Download failed")
                }
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _downloadState.value = DownloadState.Idle
    }

    fun installUpdate(file: File) {
        try {
            val os = System.getProperty("os.name").lowercase()
            when {
                os.contains("win") -> {
                    val filePath = file.absolutePath
                    val localAppData = System.getenv("LOCALAPPDATA").orEmpty()
                    val canonicalExe = File(localAppData, "Raaga\\Raaga.exe").absolutePath
                    val fallbackExe = ProcessHandle.current().info().command().orElse(canonicalExe)
                    val installCmd = when {
                        file.name.endsWith(".msi", ignoreCase = true) ->
                            "start /wait \"\" msiexec /i \"$filePath\" MSIRESTARTMANAGERCONTROL=Disable"
                        file.name.startsWith("Raaga-Setup-", ignoreCase = true) ->
                            "start /wait \"\" \"$filePath\" --no-launch"
                        else ->
                            "start /wait \"\" \"$filePath\""
                    }
                    // Write a tiny batch runner instead of nesting quotes inside `cmd.exe /c`
                    // (which mangles multiple quoted paths and triggers `timeout` stdin errors).
                    // Prefer %LOCALAPPDATA%\Raaga\Raaga.exe after install so WiX and RaagaSetup
                    // upgrades always launch the newly installed build rather than a stale copy.
                    val scriptDir = File(System.getProperty("java.io.tmpdir"), "RaagaUpdates").apply { mkdirs() }
                    val script = File(scriptDir, "raaga-apply-update.cmd")
                    script.writeText(
                        buildString {
                            appendLine("@echo off")
                            appendLine("ping -n 3 127.0.0.1 >nul")
                            appendLine(installCmd)
                            appendLine("set \"TARGET=$canonicalExe\"")
                            appendLine("if not exist \"%TARGET%\" set \"TARGET=$fallbackExe\"")
                            appendLine("if exist \"%TARGET%\" start \"\" \"%TARGET%\"")
                            appendLine("del /f /q \"$filePath\" >nul 2>&1")
                            appendLine("del /f /q \"%~f0\" >nul 2>&1")
                        },
                    )
                    detachedProcessBuilder("cmd.exe", "/c", script.absolutePath).start()
                }
                os.contains("mac") -> {
                    detachedProcessBuilder("open", file.absolutePath).start()
                }
                else -> {
                    if (file.name.endsWith(".AppImage", ignoreCase = true)) {
                        file.setExecutable(true)
                        detachedProcessBuilder(file.absolutePath).start()
                    } else {
                        detachedProcessBuilder("xdg-open", file.absolutePath).start()
                    }
                }
            }
            kotlin.system.exitProcess(0)
        } catch (e: Exception) {
            _downloadState.value = DownloadState.Failed("Failed to launch installer: ${e.message}")
        }
    }

    /**
     * Builds a detached [ProcessBuilder] whose stdin reads EOF from the platform null device.
     * Note: [ProcessBuilder.Redirect.DISCARD] has type `WRITE`, so passing it to `redirectInput`
     * throws `IllegalArgumentException: Redirect invalid for reading: WRITE`.
     */
    internal fun detachedProcessBuilder(
        vararg command: String,
        osName: String = System.getProperty("os.name"),
    ): ProcessBuilder {
        val nullDevice = if (osName.contains("win", ignoreCase = true)) "NUL" else "/dev/null"
        return ProcessBuilder(*command)
            .redirectInput(ProcessBuilder.Redirect.from(File(nullDevice)))
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
    }

    /** Strips raw Markdown syntax from GitHub release notes and truncates on a clean boundary. */
    internal fun formatReleaseNotes(raw: String, maxChars: Int = 900): String {
        val cleanedLines = raw.lineSequence()
            .map { line ->
                var s = line.trim()
                if (s == "---" || s == "***" || s == "___") return@map ""
                s = s.replace(Regex("^#{1,6}\\s+"), "")
                s = s.replace(Regex("^[-*]\\s+"), "• ")
                s = s.replace("**", "").replace("__", "").replace("`", "")
                s = s.replace(Regex("\\[([^\\]]+)]\\(([^)]+)\\)"), "$1")
                s.trim()
            }
            .toList()
        val collapsed = buildList<String> {
            for (line in cleanedLines) {
                if (line.isEmpty() && (isEmpty() || last().isEmpty())) continue
                add(line)
            }
        }.joinToString("\n").trim()
        if (collapsed.length <= maxChars) return collapsed
        val cut = collapsed.lastIndexOf(' ', maxChars).takeIf { it > maxChars / 2 } ?: maxChars
        return collapsed.substring(0, cut).trimEnd(',', ';', ':', '.', '-', ' ') + "…"
    }

    private class Parsed(val parts: List<Int>, val preRelease: Boolean)

    private fun parse(raw: String): Parsed {
        val dash = raw.indexOf('-')
        val base = if (dash >= 0) raw.substring(0, dash) else raw
        return Parsed(base.split('.').map { it.toIntOrNull() ?: 0 }, dash >= 0)
    }

    internal fun isNewer(latest: String, current: String): Boolean {
        val l = parse(latest)
        val c = parse(current)
        for (i in 0 until maxOf(l.parts.size, c.parts.size)) {
            val a = l.parts.getOrElse(i) { 0 }
            val b = c.parts.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return c.preRelease && !l.preRelease
    }
}
