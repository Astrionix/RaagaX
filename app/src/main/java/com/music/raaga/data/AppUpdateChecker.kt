package com.music.raaga.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import android.widget.Toast
import com.music.raaga.R
import com.music.raaga.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

/**
 * Raaga ships as a sideloaded APK off GitHub Releases rather than through
 * a store, so there's nothing to push an update notice on its own — this
 * polls the repo's releases and compares against the running build.
 *
 * Isolated to Android APK assets only: Desktop releases (exe/dmg/AppImage)
 * are completely ignored so mobile users are never prompted for desktop updates.
 */
object AppUpdateChecker {

    data class UpdateInfo(
        val version: String,
        val releaseUrl: String,
        val apkUrl: String?,
        /** The release's own Markdown body, shown as this update's "what's new". */
        val notes: String?,
        /**
         * The GitHub API asset endpoint (https://api.github.com/repos/.../releases/assets/<id>).
         * When requested with `Accept: application/octet-stream`, GitHub returns an immediate 302
         * to the direct Azure/S3 storage CDN, completely bypassing regional edge proxy timeouts (HTTP 504)
         * that frequently occur on `github.com/.../releases/download/`.
         */
        val apiUrl: String? = null,
        /** SHA-256 GitHub published for the asset, without the `sha256:` prefix. */
        val apkSha256: String? = null,
        val apkSize: Long? = null,
    )

    sealed interface CheckResult {
        data class UpdateAvailable(val info: UpdateInfo) : CheckResult
        data class UpToDate(val version: String, val info: UpdateInfo?) : CheckResult
        data class Error(val message: String) : CheckResult
    }

    private const val CACHE_SUBDIR = "updates"
    private const val PARTIAL_SUFFIX = ".part"
    private const val MAX_RETRIES = 5
    private const val RETRY_BASE_DELAY_MS = 1_000L

    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var downloadJob: Job? = null

    @Volatile
    private var activeCall: Call? = null

    private const val RELEASES_URL =
        "https://api.github.com/repos/Astrionix/RaagaX/releases"

    private val json = Json { ignoreUnknownKeys = true }

    private val _available = MutableStateFlow<UpdateInfo?>(null)
    val available = _available.asStateFlow()

    /** Where this update's APK download currently stands, for the dialog's progress row. */
    sealed interface DownloadState {
        data object Idle : DownloadState
        data class Downloading(val fraction: Float) : DownloadState
        data class Ready(val file: File) : DownloadState
        data class Failed(val message: String) : DownloadState
    }

    private val _download = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val download = _download.asStateFlow()

    /** Set from the UI thread when the user cancels; polled between network reads. */
    @Volatile
    private var downloadCancelled = false

    suspend fun check(force: Boolean = false): CheckResult = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(RELEASES_URL)
                .header("User-Agent", "RaagaX-Android")
                .header("Accept", "application/vnd.github.v3+json")
                .build()
            val body = Http.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) null else response.body.string()
            } ?: return@runCatching CheckResult.Error("Network error: failed to fetch release")

            val jsonElement = json.parseToJsonElement(body)
            val releases = (jsonElement as? JsonArray)?.mapNotNull { it as? JsonObject }
                ?: listOfNotNull(jsonElement as? JsonObject)

            // Strictly filter for releases that actually contain an Android APK
            val candidate = releases.firstNotNullOfOrNull { release ->
                val tag = release["tag_name"]?.jsonPrimitive?.contentOrNull ?: return@firstNotNullOfOrNull null
                val url = release["html_url"]?.jsonPrimitive?.contentOrNull ?: return@firstNotNullOfOrNull null
                val notes = release["body"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: "Raaga update with audio pipeline diagnostics, download recovery, reliability hardening, and UI polish."
                val latest = tag.removePrefix("v")
                val selected = selectApkAsset(release) ?: return@firstNotNullOfOrNull null
                if (!isNewer(latest, BuildConfig.VERSION_NAME) && !force) return@firstNotNullOfOrNull null
                UpdateInfo(
                    version = latest,
                    releaseUrl = url,
                    apkUrl = selected.browserUrl,
                    notes = notes,
                    apiUrl = selected.apiUrl,
                    apkSha256 = selected.sha256,
                    apkSize = selected.size,
                )
            }

            if (candidate != null) {
                _available.value = candidate
                CheckResult.UpdateAvailable(candidate)
            } else {
                _available.value = null
                CheckResult.UpToDate(BuildConfig.VERSION_NAME, null)
            }
        }.getOrElse { error ->
            CheckResult.Error(error.message ?: "Failed to check for updates")
        }
    }

    /**
     * Wipes any APK left over from a previous run. Called once at cold start
     * so a downloaded update is only ever "Install Now" for the session that
     * downloaded it — the next launch starts clean rather than trying to work
     * out whether a leftover file is still good.
     */
    suspend fun clearCache(context: Context) = withContext(Dispatchers.IO) {
        if (downloadJob?.isActive == true || _download.value is DownloadState.Ready) return@withContext
        File(context.cacheDir, CACHE_SUBDIR).listFiles()?.forEach {
            if (!it.name.endsWith(PARTIAL_SUFFIX)) it.delete()
        }
    }

    internal data class SelectedAsset(
        val name: String,
        val browserUrl: String,
        val apiUrl: String?,
        val sha256: String?,
        val size: Long?,
    )

    /**
     * Pick the best `.apk` asset matching the current build's flavor (dev vs prod)
     * and the device's CPU architecture (e.g. arm64-v8a or universal).
     */
    internal fun selectApkAsset(
        release: JsonObject,
        isDevFlavor: Boolean = BuildConfig.APPLICATION_ID.contains("dev"),
        isTv: Boolean = BuildConfig.APPLICATION_ID.contains("tv"),
        supportedAbis: List<String> = Build.SUPPORTED_ABIS.map { it.lowercase() },
    ): SelectedAsset? = runCatching {
        val assets = release["assets"]?.jsonArray
            ?.mapNotNull { it as? JsonObject }
            ?.filter { asset ->
                asset["name"]?.jsonPrimitive?.contentOrNull?.endsWith(".apk", ignoreCase = true) == true &&
                    asset["state"]?.jsonPrimitive?.contentOrNull == "uploaded"
            } ?: emptyList()

        if (assets.isEmpty()) return null

        fun score(name: String): Int {
            val lower = name.lowercase()
            // TV builds must only match TV APKs; Phone builds must only match Phone APKs
            if (isTv && !lower.contains("tv")) return -1000
            if (!isTv && (lower.contains("tv") || lower.contains("wear"))) return -1000
            // Dev and Prod have different applicationIds (com.dev.raaga vs com.music.raaga).
            // Installing across flavors creates a duplicate app rather than updating in-place.
            if (isDevFlavor && !lower.contains("dev")) return -1000
            if (!isDevFlavor && lower.contains("dev")) return -1000

            var s = 0
            if (isDevFlavor && lower.contains("dev")) s += 100
            if (!isDevFlavor && !lower.contains("dev")) s += 100
            for ((idx, abi) in supportedAbis.withIndex()) {
                if (lower.contains(abi)) {
                    s += (50 - idx * 5).coerceAtLeast(10)
                    break
                }
            }
            if (lower.contains("universal")) s += 30
            if (!isDevFlavor && lower.contains("release")) s += 10
            return s
        }

        val best = assets.maxByOrNull { asset ->
            score(asset["name"]?.jsonPrimitive?.contentOrNull.orEmpty())
        }?.takeIf { asset ->
            score(asset["name"]?.jsonPrimitive?.contentOrNull.orEmpty()) >= 0
        } ?: return null

        val name = best["name"]?.jsonPrimitive?.contentOrNull ?: return null
        val browserUrl = best["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return null
        val apiUrl = best["url"]?.jsonPrimitive?.contentOrNull
        val sha256 = best["digest"]?.jsonPrimitive?.contentOrNull
            ?.removePrefix("sha256:")
            ?.takeIf { it.length == 64 }
        val size = best["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
        SelectedAsset(name, browserUrl, apiUrl, sha256, size)
    }.getOrNull()

    /** Retained for compatibility. */
    fun apkAssetUrl(release: JsonObject): String? = selectApkAsset(release)?.browserUrl

    /**
     * Streams the current update's APK into the app cache, reporting progress
     * through [download]. A finished file survives a cancelled dialog: until
     * the state is reset, "Install Now" comes straight back without a second
     * download.
     */
    fun startDownload(context: Context, updateInfo: UpdateInfo? = null) {
        if (downloadJob?.isActive == true) return
        val appContext = context.applicationContext
        val previous = downloadJob
        downloadJob = downloadScope.launch {
            previous?.join()
            downloadApk(appContext, updateInfo)
        }
    }

    suspend fun downloadApk(context: Context, updateInfo: UpdateInfo? = null): File? = withContext(Dispatchers.IO) {
        val info = updateInfo ?: _available.value ?: return@withContext null
        downloadCancelled = false
        _download.value = DownloadState.Downloading(0f)

        runCatching {
            val dir = File(context.cacheDir, CACHE_SUBDIR).apply { mkdirs() }
            // Drop anything left over from an earlier attempt.
            dir.listFiles()?.forEach { it.delete() }
            val target = File(dir, "raaga-${info.version}.apk")

            // Candidate download URLs in priority order:
            // 1. GitHub API asset endpoint (info.apiUrl) with Accept: application/octet-stream
            //    Directly receives 302 Found to release-assets.githubusercontent.com (Azure Blob / CDN),
            //    completely bypassing edge proxy timeouts (HTTP 504) on github.com.
            // 2. Direct browser download URL (info.apkUrl).
            val candidates = buildList {
                if (!info.apiUrl.isNullOrBlank()) {
                    add(info.apiUrl to true)
                }
                if (!info.apkUrl.isNullOrBlank() && info.apkUrl != info.apiUrl) {
                    add(info.apkUrl to false)
                }
            }

            check(candidates.isNotEmpty()) { "No download URL available for update" }

            val downloadClient = Http.client.newBuilder()
                .followRedirects(true)
                .followSslRedirects(true)
                .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                .build()

            var lastError: Throwable? = null
            var downloadSuccess = false
            var verifiedDigest: String? = null
            var verifiedBytes = 0L

            for ((url, isApiAsset) in candidates) {
                if (downloadCancelled) break

                var attempt = 0
                val maxAttempts = if (isApiAsset) 2 else 3
                while (attempt < maxAttempts && !downloadCancelled) {
                    attempt++
                    try {
                        val requestBuilder = Request.Builder()
                            .url(url)
                            .header("User-Agent", "RaagaX-Android")

                        if (isApiAsset) {
                            requestBuilder.header("Accept", "application/octet-stream")
                        }

                        val digest = MessageDigest.getInstance("SHA-256")
                        var readTotal = 0L
                        downloadClient.newCall(requestBuilder.build()).execute().use { response ->
                            if (!response.isSuccessful) {
                                val code = response.code
                                // Fast-fail to next candidate if API rate limit is reached
                                if (isApiAsset && (code == 403 || code == 429)) {
                                    throw IllegalStateException("API rate limit reached (HTTP $code)")
                                }
                                throw IllegalStateException("HTTP $code")
                            }

                            val body = response.body
                            val total = body.contentLength().takeIf { it > 0 }

                            body.byteStream().use { input ->
                                target.outputStream().use { output ->
                                    val buffer = ByteArray(64 * 1024)
                                    while (true) {
                                        if (downloadCancelled) {
                                            _download.value = DownloadState.Idle
                                            target.delete()
                                            return@withContext null
                                        }
                                        val read = input.read(buffer)
                                        if (read == -1) break
                                        output.write(buffer, 0, read)
                                        digest.update(buffer, 0, read)
                                        readTotal += read
                                        total?.let {
                                            _download.value =
                                                DownloadState.Downloading((readTotal.toFloat() / it).coerceIn(0f, 1f))
                                        }
                                    }
                                }
                            }
                        }

                        if (target.exists() && target.length() > 0L) {
                            verifiedDigest = digest.digest().joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
                            verifiedBytes = readTotal
                            downloadSuccess = true
                            break
                        }
                    } catch (e: Exception) {
                        lastError = e
                        if (downloadCancelled) break
                        android.util.Log.w("AppUpdateChecker", "Download attempt $attempt failed for $url: ${e.message}")
                        if (isApiAsset && (e.message?.contains("403") == true || e.message?.contains("429") == true)) {
                            break
                        }
                        if (attempt < maxAttempts) {
                            delay(1000L * attempt)
                        }
                    }
                }

                if (downloadSuccess) break
            }

            if (!downloadSuccess) {
                target.delete()
                val errorMsg = lastError?.message ?: "Failed to download update APK"
                throw IllegalStateException("Download failed: $errorMsg")
            }

            val expectedSize = info.apkSize
            val failure = when {
                expectedSize != null && verifiedBytes != expectedSize ->
                    "Downloaded APK size does not match the release"
                info.apkSha256 != null && !info.apkSha256.equals(verifiedDigest, ignoreCase = true) ->
                    "Downloaded APK failed its SHA-256 check"
                else -> null
            }
            if (failure != null) {
                // Never leave a file that failed verification where a later install could pick it up.
                target.delete()
                error(failure)
            }

            _download.value = DownloadState.Ready(target)
            target
        }.onFailure { error ->
            _download.value = if (downloadCancelled) {
                DownloadState.Idle
            } else {
                DownloadState.Failed(error.message ?: "Download failed")
            }
        }.getOrNull()
    }

    /** Stops an in-flight download; the next read loop sees this and bails. */
    fun cancelDownload() {
        downloadCancelled = true
    }

    /** Back to square one after a failure, so the dialog offers Download again. */
    fun resetDownload() {
        _download.value = DownloadState.Idle
    }

    /**
     * Hands a downloaded APK to the system installer.
     *
     * Sideloaded apps need the user's blessing per app ("install unknown apps");
     * without it the installer intent silently does nothing on most ROMs, so
     * the user is sent to that one switch first and taps Install again after.
     */
    /**
     * Attempts silent unattended installation on Android 12+ (API 31+).
     * Returns true if session was created and committed, false if fallback to interactive install is required.
     */
    private fun verifyPackageIdentity(context: Context, file: File): Boolean {
        val archive = runCatching { context.packageManager.getPackageArchiveInfo(file.absolutePath, 0) }.getOrNull()
        if (!isExpectedPackage(archive?.packageName, context.packageName)) {
            file.delete()
            _download.value = DownloadState.Failed("Downloaded APK is not ${context.packageName}")
            return false
        }
        return true
    }

    /** Whether a downloaded APK's package is the one installed; an unreadable archive is not. */
    internal fun isExpectedPackage(archivePackage: String?, ownPackage: String): Boolean =
        archivePackage != null && archivePackage == ownPackage

    fun silentInstallApk(context: Context, file: File, version: String): Boolean {
        if (!file.exists() || file.length() == 0L) return false
        if (!verifyPackageIdentity(context, file)) return false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            return false
        }

        return try {
            val packageInstaller = context.packageManager.packageInstaller
            val params = android.content.pm.PackageInstaller.SessionParams(
                android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL
            ).apply {
                setAppPackageName(context.packageName)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(android.content.pm.PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }

            val sessionId = packageInstaller.createSession(params)
            packageInstaller.openSession(sessionId).use { session ->
                session.openWrite("raaga_update", 0, file.length()).use { out ->
                    file.inputStream().use { input ->
                        input.copyTo(out)
                    }
                    session.fsync(out)
                }

                val intent = Intent(context, com.music.raaga.data.update.AppUpdateInstallReceiver::class.java).apply {
                    action = com.music.raaga.data.update.AppUpdateInstallReceiver.ACTION_INSTALL_STATUS
                    putExtra(com.music.raaga.data.update.AppUpdateInstallReceiver.EXTRA_VERSION, version)
                    putExtra(com.music.raaga.data.update.AppUpdateInstallReceiver.EXTRA_APK_PATH, file.absolutePath)
                }

                val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or (
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) android.app.PendingIntent.FLAG_MUTABLE else 0
                )
                val pendingIntent = android.app.PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    intent,
                    flags,
                )

                session.commit(pendingIntent.intentSender)
            }
            true
        } catch (e: Exception) {
            android.util.Log.e("AppUpdateChecker", "Silent install failed: ${e.message}", e)
            false
        }
    }

    fun installApk(context: Context, file: File) {
        if (!file.exists() || file.length() == 0L) {
            resetDownload()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            try {
                Toast.makeText(
                    context,
                    context.getString(R.string.allow_install_unknown_apps),
                    Toast.LENGTH_LONG,
                ).show()
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                        .setData(Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            } catch (_: Exception) {
                try {
                    context.startActivity(
                        Intent(Settings.ACTION_SECURITY_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                } catch (_: Exception) {
                }
            }
            return
        }

        if (!verifyPackageIdentity(context, file)) return

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val resInfoList = context.packageManager.queryIntentActivities(
            installIntent,
            PackageManager.MATCH_DEFAULT_ONLY,
        )
        for (resolveInfo in resInfoList) {
            val packageName = resolveInfo.activityInfo.packageName
            context.grantUriPermission(
                packageName,
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }

        try {
            context.startActivity(installIntent)
        } catch (_: Exception) {
            try {
                context.startActivity(
                    Intent(Intent.ACTION_INSTALL_PACKAGE)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                        .putExtra(Intent.EXTRA_RETURN_RESULT, true)
                        .addFlags(
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                Intent.FLAG_ACTIVITY_NEW_TASK,
                        ),
                )
            } catch (_: Exception) {
            }
        }
    }

    /** A version split into its numeric dotted parts and whether it carries a "-suffix" (e.g. "-beta2"). */
    private data class ParsedVersion(val parts: List<Int>, val isPreRelease: Boolean)

    private fun parseVersion(raw: String): ParsedVersion {
        val dash = raw.indexOf('-')
        val base = if (dash >= 0) raw.substring(0, dash) else raw
        return ParsedVersion(base.split(".").map { it.toIntOrNull() ?: 0 }, dash >= 0)
    }

    /**
     * Numeric, dot-separated comparison — "1.10" outranks "1.9" — with one
     * extra rule: a "-betaN" build (see the debug build type's
     * `versionNameSuffix` in app/build.gradle.kts) is treated as older than a
     * plain release of the same numbers, since the beta by definition predates
     * the tag it was testing toward. Without this, a beta and the release it
     * matches compare equal and testers never get nudged onto the real build.
     */
    private fun isNewer(latest: String, current: String): Boolean {
        val l = parseVersion(latest)
        val c = parseVersion(current)
        for (i in 0 until maxOf(l.parts.size, c.parts.size)) {
            val a = l.parts.getOrElse(i) { 0 }
            val b = c.parts.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return c.isPreRelease && !l.isPreRelease
    }
}
