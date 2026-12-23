package com.music.raaga.desktop

import com.music.raaga.data.DebugLog
import com.music.raaga.data.TrackLog
import javafx.application.Platform
import javafx.concurrent.Worker
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Scene
import javafx.scene.control.Label
import javafx.scene.control.ProgressBar
import javafx.scene.layout.BorderPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.paint.Color
import javafx.scene.web.WebView
import javafx.stage.Stage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import netscape.javascript.JSObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.CookieHandler
import java.net.URI
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.system.exitProcess

internal data class HarvestedSpotifyToken(
    val accessToken: String,
    val expiresAtMs: Long,
    val clientId: String?,
    val clientToken: String? = null,
)

internal object DesktopSpotifyHelperProtocol {
    const val HELPER_FLAG = "--spotify-helper"
    const val LINE_PREFIX = "RAAGA_SPOTIFY:"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    @Serializable
    data class Request(
        val op: String,
        val spDc: String = "",
        val timeoutMs: Long = 22_000L,
    )

    @Serializable
    data class Response(
        val ok: Boolean = false,
        val cancelled: Boolean = false,
        val spDc: String? = null,
        val accessToken: String? = null,
        val expiresAtMs: Long? = null,
        val clientId: String? = null,
        val clientToken: String? = null,
        val error: String? = null,
    )

    fun encodeRequest(req: Request): String = LINE_PREFIX + json.encodeToString(Request.serializer(), req)

    fun encodeResponse(resp: Response): String = LINE_PREFIX + json.encodeToString(Response.serializer(), resp)

    fun decodeRequest(line: String): Request? =
        line.takeIf { it.startsWith(LINE_PREFIX) }
            ?.removePrefix(LINE_PREFIX)
            ?.let { runCatching { json.decodeFromString(Request.serializer(), it) }.getOrNull() }

    fun decodeResponse(line: String): Response? =
        line.takeIf { it.startsWith(LINE_PREFIX) }
            ?.removePrefix(LINE_PREFIX)
            ?.let { runCatching { json.decodeFromString(Response.serializer(), it) }.getOrNull() }
}

/**
 * Isolated subprocess entry point (`--spotify-helper`) that runs JavaFX WebKit away from the
 * main desktop JVM so it never shares a GPU device with Skiko Direct3D 12 (which can cause
 * blank-white WebView frames and high FX-thread CPU) or retains `jfxwebkit.dll` (~91 MiB) in RAM.
 */
internal object DesktopSpotifyHelperMain {
    fun run() {
        DebugLog.sink = DebugLog.Sink { level, tag, message, error ->
            System.err.println("$tag/$level: $message" + (error?.let { " (${it.message})" } ?: ""))
        }
        TrackLog.echo = { level, tag, message, error ->
            System.err.println("$tag/$level: $message" + (error?.let { " (${it.message})" } ?: ""))
        }

        val input = BufferedReader(InputStreamReader(System.`in`, StandardCharsets.UTF_8))
        val out = BufferedWriter(OutputStreamWriter(System.out, StandardCharsets.UTF_8))
        val emitted = AtomicBoolean(false)

        fun emitAndExit(resp: DesktopSpotifyHelperProtocol.Response, exitCode: Int = 0) {
            if (!emitted.compareAndSet(false, true)) return
            runCatching {
                out.write(DesktopSpotifyHelperProtocol.encodeResponse(resp))
                out.newLine()
                out.flush()
            }
            DesktopPoTokenWebView.exitToolkit()
            exitProcess(exitCode)
        }

        val rawLine = runCatching { input.readLine() }.getOrNull()
        val req = rawLine?.let(DesktopSpotifyHelperProtocol::decodeRequest)
        if (req == null) {
            emitAndExit(DesktopSpotifyHelperProtocol.Response(ok = false, error = "Invalid Spotify helper request"), 1)
            return
        }

        when (req.op) {
            "harvest" -> {
                if (DesktopPlatform.isMac && System.getProperty("apple.awt.UIElement").isNullOrBlank()) {
                    System.setProperty("apple.awt.UIElement", "true")
                }
                val token = DesktopSpotifyWebLogin.harvestTokenBlockingInProcess(req.spDc, req.timeoutMs)
                if (token != null) {
                    emitAndExit(
                        DesktopSpotifyHelperProtocol.Response(
                            ok = true,
                            accessToken = token.accessToken,
                            expiresAtMs = token.expiresAtMs,
                            clientId = token.clientId,
                            clientToken = token.clientToken,
                        ),
                    )
                } else {
                    emitAndExit(DesktopSpotifyHelperProtocol.Response(ok = false, error = "Could not harvest Spotify token"))
                }
            }
            "login" -> {
                // Close the sign-in window cleanly if the parent Raaga process closes stdin / exits.
                Thread({
                    runCatching {
                        while (input.readLine() != null) {
                            // wait for EOF
                        }
                    }
                    if (!emitted.get()) {
                        DesktopSpotifyWebLogin.cancelLoginDialogInProcess()
                        emitAndExit(DesktopSpotifyHelperProtocol.Response(cancelled = true))
                    }
                }, "spotify-parent-watch").apply {
                    isDaemon = true
                    start()
                }
                val done = CountDownLatch(1)
                val resultRef = AtomicReference<DesktopSpotifyHelperProtocol.Response>()
                DesktopSpotifyWebLogin.openLoginDialogInProcess(
                    onSuccess = { spDc, token ->
                        resultRef.set(
                            DesktopSpotifyHelperProtocol.Response(
                                ok = true,
                                spDc = spDc,
                                accessToken = token?.accessToken,
                                expiresAtMs = token?.expiresAtMs,
                                clientId = token?.clientId,
                                clientToken = token?.clientToken,
                            ),
                        )
                        done.countDown()
                    },
                    onCancelled = {
                        resultRef.set(DesktopSpotifyHelperProtocol.Response(cancelled = true))
                        done.countDown()
                    },
                    onError = { err ->
                        resultRef.set(DesktopSpotifyHelperProtocol.Response(ok = false, error = err))
                        done.countDown()
                    },
                )
                runCatching { done.await() }
                emitAndExit(resultRef.get() ?: DesktopSpotifyHelperProtocol.Response(cancelled = true))
            }
            else -> {
                emitAndExit(DesktopSpotifyHelperProtocol.Response(ok = false, error = "Unknown op: ${req.op}"), 1)
            }
        }
    }
}

/**
 * Android-parity Spotify WebView sign-in and real web-player token harvester for Desktop.
 *
 * Launches JavaFX WebKit in a disposable `--spotify-helper` subprocess (matching
 * [DesktopPoTokenProcessClient]) so the main Skiko D3D12 JVM never boots Prism D3D9Ex,
 * never spins on `WinApplication._runLoop`, and releases 100% of WebKit RAM immediately on exit.
 */
internal object DesktopSpotifyWebLogin {

    private const val TAG = "SpotifyWebLogin"
    private const val LOGIN_URL =
        "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F"
    private const val PLAYER_URL = "https://open.spotify.com/"
    private const val BRIDGE_NAME = "RaagaSpotifyTokenBridge"
    private const val USER_DATA_PREFIX = "raaga-spotify-wv-"
    private const val STALE_USER_DATA_MAX_AGE_MS = 60L * 60L * 1000L
    private const val DEFAULT_TOKEN_LIFETIME_MS = 3_600_000L
    private const val HARVEST_FALLBACK_AFTER_SPDC_MS = 4_000L
    private const val HELPER_GRACE_MS = 12_000L
    private const val BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val SPOTIFY_COOKIE_URLS = listOf(
        "https://open.spotify.com/",
        "https://accounts.spotify.com/",
        "https://www.spotify.com/",
        "https://spotify.com/",
    )

    private val LOGIN_HOST_SUFFIXES = listOf(
        "spotify.com",
        "spotifycdn.com",
        "scdn.co",
        "google.com",
        "gstatic.com",
        "googleapis.com",
        "recaptcha.net",
        "facebook.com",
        "fbcdn.net",
        "apple.com",
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val sweptStaleDirs = AtomicBoolean(false)

    @Volatile private var activeLoginProcess: Process? = null
    @Volatile private var activeStage: Stage? = null
    @Volatile private var activeCleanup: (() -> Unit)? = null
    // Strong roots inside the helper JVM so SerialGC (-Xmx192m) never reclaims WebView or JSObject mid-load.
    private val activeHarvesters = java.util.concurrent.ConcurrentHashMap.newKeySet<Any>()

    /** Opens an isolated JavaFX WebView sign-in window and closes it once Spotify connects. */
    fun openLoginDialog(
        onSuccess: (spDc: String, harvested: HarvestedSpotifyToken?) -> Unit,
        onCancelled: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (!DesktopPoTokenProcessClient.available) {
            onError("Embedded WebView (JavaFX) is unavailable on this system. Try pasting your sp_dc cookie or using OAuth.")
            return
        }
        val cmd = DesktopPoTokenProcessClient.buildHelperCommand(DesktopSpotifyHelperProtocol.HELPER_FLAG)
        if (cmd == null) {
            onError("Could not launch embedded Spotify sign-in helper. Try pasting your sp_dc cookie or using OAuth.")
            return
        }

        // Terminate any previous login helper first.
        cancelLoginDialog()
        sweepStaleUserDataDirs()

        val callbackFired = AtomicBoolean(false)
        Thread({
            var proc: Process? = null
            var stdinWriter: BufferedWriter? = null
            try {
                proc = ProcessBuilder(cmd)
                    .redirectErrorStream(false)
                    .start()
                activeLoginProcess = proc
                drainHelperStderr(proc, "Raaga-SpotifyLogin-Err")

                stdinWriter = BufferedWriter(OutputStreamWriter(proc.outputStream, StandardCharsets.UTF_8))
                stdinWriter.write(
                    DesktopSpotifyHelperProtocol.encodeRequest(
                        DesktopSpotifyHelperProtocol.Request(op = "login"),
                    ),
                )
                stdinWriter.newLine()
                stdinWriter.flush()

                var response: DesktopSpotifyHelperProtocol.Response? = null
                BufferedReader(InputStreamReader(proc.inputStream, StandardCharsets.UTF_8)).use { br ->
                    while (true) {
                        val line = br.readLine() ?: break
                        val decoded = DesktopSpotifyHelperProtocol.decodeResponse(line)
                        if (decoded != null) {
                            response = decoded
                            break
                        }
                    }
                }

                if (activeLoginProcess === proc) activeLoginProcess = null
                val resp = response
                if (!callbackFired.compareAndSet(false, true)) return@Thread
                when {
                    resp == null || resp.cancelled -> onCancelled()
                    resp.ok && !resp.spDc.isNullOrBlank() -> {
                        val token = resp.accessToken?.takeIf { it.isNotBlank() }?.let { access ->
                            HarvestedSpotifyToken(
                                accessToken = access,
                                expiresAtMs = resp.expiresAtMs ?: (System.currentTimeMillis() + DEFAULT_TOKEN_LIFETIME_MS),
                                clientId = resp.clientId,
                                clientToken = resp.clientToken,
                            )
                        }
                        onSuccess(resp.spDc, token)
                    }
                    else -> onError(resp.error ?: "Spotify sign-in failed. Please try again.")
                }
            } catch (e: Exception) {
                if (activeLoginProcess === proc) activeLoginProcess = null
                TrackLog.e(TAG, "Spotify login helper failed: ${e.message}")
                if (callbackFired.compareAndSet(false, true)) {
                    onError(e.message ?: "Failed to open Spotify sign-in window")
                }
            } finally {
                runCatching { stdinWriter?.close() }
                proc?.let { p ->
                    if (p.isAlive) {
                        if (!runCatching { p.waitFor(1500, TimeUnit.MILLISECONDS) }.getOrDefault(false)) {
                            runCatching { p.destroyForcibly() }
                        }
                    }
                }
                if (activeLoginProcess === proc) activeLoginProcess = null
            }
        }, "spotify-login-helper").apply {
            isDaemon = true
            start()
        }
    }

    /** Closes any open Spotify sign-in helper process cleanly. */
    fun cancelLoginDialog() {
        val proc = activeLoginProcess
        activeLoginProcess = null
        if (proc != null) {
            runCatching { proc.outputStream.close() }
            Thread({
                if (!runCatching { proc.waitFor(1200, TimeUnit.MILLISECONDS) }.getOrDefault(false)) {
                    runCatching { proc.destroyForcibly() }
                }
            }, "spotify-login-cancel").apply {
                isDaemon = true
                start()
            }
        }
        if (activeCleanup != null) {
            cancelLoginDialogInProcess()
        }
    }

    /**
     * Headlessly spawns a disposable `--spotify-helper` process with [spDc] passed over stdin
     * (never argv), harvests the real browser-minted web-player token, and exits immediately.
     */
    fun harvestTokenBlocking(
        spDc: String,
        timeoutMs: Long = 22_000L,
    ): HarvestedSpotifyToken? {
        val cookie = spDc.trim()
        if (cookie.isEmpty()) return null
        if (!DesktopPoTokenProcessClient.available) return null
        val cmd = DesktopPoTokenProcessClient.buildHelperCommand(DesktopSpotifyHelperProtocol.HELPER_FLAG) ?: return null
        sweepStaleUserDataDirs()

        var proc: Process? = null
        try {
            proc = ProcessBuilder(cmd)
                .redirectErrorStream(false)
                .start()
            drainHelperStderr(proc, "Raaga-SpotifyHarvest-Err")

            BufferedWriter(OutputStreamWriter(proc.outputStream, StandardCharsets.UTF_8)).use { writer ->
                writer.write(
                    DesktopSpotifyHelperProtocol.encodeRequest(
                        DesktopSpotifyHelperProtocol.Request(
                            op = "harvest",
                            spDc = cookie,
                            timeoutMs = timeoutMs,
                        ),
                    ),
                )
                writer.newLine()
                writer.flush()
            }

            val responseRef = AtomicReference<DesktopSpotifyHelperProtocol.Response?>(null)
            val readerLatch = CountDownLatch(1)
            val input = proc.inputStream
            Thread({
                try {
                    BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { br ->
                        while (true) {
                            val line = br.readLine() ?: break
                            val decoded = DesktopSpotifyHelperProtocol.decodeResponse(line)
                            if (decoded != null) {
                                responseRef.set(decoded)
                                break
                            }
                        }
                    }
                } finally {
                    readerLatch.countDown()
                }
            }, "spotify-harvest-reader").apply {
                isDaemon = true
                start()
            }

            val completed = runCatching {
                readerLatch.await(timeoutMs + HELPER_GRACE_MS, TimeUnit.MILLISECONDS)
            }.getOrDefault(false)
            if (!completed) {
                TrackLog.w(TAG, "Spotify WebView helper harvest timed out after ${timeoutMs}ms")
                return null
            }
            val resp = responseRef.get() ?: return null
            if (!resp.ok || resp.accessToken.isNullOrBlank()) return null
            return HarvestedSpotifyToken(
                accessToken = resp.accessToken,
                expiresAtMs = resp.expiresAtMs ?: (System.currentTimeMillis() + DEFAULT_TOKEN_LIFETIME_MS),
                clientId = resp.clientId,
                clientToken = resp.clientToken,
            )
        } catch (e: Exception) {
            TrackLog.w(TAG, "Spotify WebView helper failed: ${e.message}")
            return null
        } finally {
            proc?.let { p ->
                if (!runCatching { p.waitFor(1500, TimeUnit.MILLISECONDS) }.getOrDefault(false)) {
                    runCatching { p.destroyForcibly() }
                }
            }
        }
    }

    /** Runs inside the isolated `--spotify-helper` process only. */
    internal fun openLoginDialogInProcess(
        onSuccess: (spDc: String, harvested: HarvestedSpotifyToken?) -> Unit,
        onCancelled: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (!DesktopPoTokenWebView.available) {
            onError("Embedded WebView (JavaFX) is unavailable on this system. Try pasting your sp_dc cookie or using OAuth.")
            return
        }
        Platform.runLater {
            try {
                activeCleanup?.invoke()
                clearSpotifyWebCookies()

                val completed = AtomicBoolean(false)
                val tempDir = runCatching { Files.createTempDirectory(USER_DATA_PREFIX) }.getOrNull()
                val harvestedRef = AtomicReference<HarvestedSpotifyToken?>(null)
                val spDcRef = AtomicReference<String?>(null)
                val fallbackScheduled = AtomicBoolean(false)

                val webView = WebView().apply {
                    isContextMenuEnabled = true
                }
                val engine = webView.engine
                engine.isJavaScriptEnabled = true
                engine.userAgent = BROWSER_UA
                if (tempDir != null) {
                    runCatching { engine.userDataDirectory = tempDir.toFile() }
                }

                val statusLabel = Label("Sign in to Spotify — closes automatically once connected").apply {
                    textFill = Color.web("#D8DADE")
                    style = "-fx-font-size: 12px;"
                }
                val progressBar = ProgressBar(ProgressBar.INDETERMINATE_PROGRESS).apply {
                    prefWidth = 84.0
                    prefHeight = 6.0
                    style = "-fx-accent: #1DB954;"
                }
                val header = HBox(10.dpPx(), statusLabel, Region().also { HBox.setHgrow(it, Priority.ALWAYS) }, progressBar).apply {
                    alignment = Pos.CENTER_LEFT
                    padding = Insets(10.0, 14.0, 10.0, 14.0)
                    style = "-fx-background-color: #181A1F; -fx-border-color: #2A2D34; -fx-border-width: 0 0 1 0;"
                }

                val root = BorderPane().apply {
                    top = header
                    center = webView
                    style = "-fx-background-color: #121212;"
                }
                val stage = Stage().apply {
                    title = "Sign in to Spotify — Raaga"
                    scene = Scene(root, 480.0, 720.0, Color.web("#121212"))
                    minWidth = 440.0
                    minHeight = 560.0
                }
                activeStage = stage

                lateinit var cleanup: () -> Unit
                cleanup = {
                    runCatching {
                        if (activeStage === stage) activeStage = null
                        if (activeCleanup === cleanup) activeCleanup = null
                        engine.load("about:blank")
                        root.center = null
                        stage.hide()
                        stage.close()
                    }
                    cleanupTempDir(tempDir)
                }
                activeCleanup = cleanup

                fun finishSuccess(spDc: String, token: HarvestedSpotifyToken?) {
                    if (!completed.compareAndSet(false, true)) return
                    cleanup()
                    onSuccess(spDc, token)
                }

                val bridge = TokenBridge(
                    allowAnonymous = false,
                    pageUrl = { engine.location },
                    onHeaderToken = { bearer, ct ->
                        val cur = harvestedRef.get()
                        if (cur == null) {
                            harvestedRef.set(
                                HarvestedSpotifyToken(
                                    accessToken = bearer,
                                    expiresAtMs = System.currentTimeMillis() + DEFAULT_TOKEN_LIFETIME_MS,
                                    clientId = null,
                                    clientToken = ct,
                                ),
                            )
                        } else if (!ct.isNullOrBlank() && cur.clientToken.isNullOrBlank()) {
                            harvestedRef.set(cur.copy(clientToken = ct))
                        }
                        val cookie = spDcRef.get() ?: readSpDcCookie()
                        if (!cookie.isNullOrBlank()) {
                            spDcRef.set(cookie)
                            val ready = harvestedRef.get()
                            Platform.runLater { finishSuccess(cookie, ready) }
                        }
                    },
                ) { token ->
                    val existingCt = harvestedRef.get()?.clientToken
                    val merged = if (token.clientToken.isNullOrBlank() && !existingCt.isNullOrBlank()) {
                        token.copy(clientToken = existingCt)
                    } else {
                        token
                    }
                    harvestedRef.set(merged)
                    val cookie = spDcRef.get() ?: readSpDcCookie()
                    if (!cookie.isNullOrBlank()) {
                        spDcRef.set(cookie)
                        Platform.runLater { finishSuccess(cookie, merged) }
                    }
                }
                val holder = listOf(stage, root, webView, engine, bridge)
                activeHarvesters.add(holder)
                val origCleanup = cleanup
                cleanup = {
                    activeHarvesters.remove(holder)
                    origCleanup()
                }
                activeCleanup = cleanup

                fun installBridgeAndHook() {
                    val loc = engine.location
                    if (!isAllowedSpotifyPlayerUrl(loc)) return
                    runCatching {
                        val window = engine.executeScript("window") as? JSObject
                        window?.setMember(BRIDGE_NAME, bridge)
                        engine.executeScript(HOOK_SCRIPT)
                    }
                }

                fun checkCookiesAndMaybeFinish() {
                    val loc = engine.location
                    if (loc?.startsWith("https://open.spotify.com") != true) return
                    val cookie = readSpDcCookie()?.takeIf { it.isNotBlank() } ?: return
                    spDcRef.set(cookie)
                    statusLabel.text = "Spotify session detected — finishing sign-in..."
                    val token = harvestedRef.get()
                    if (token != null) {
                        finishSuccess(cookie, token)
                        return
                    }
                    if (fallbackScheduled.compareAndSet(false, true)) {
                        Thread {
                            Thread.sleep(HARVEST_FALLBACK_AFTER_SPDC_MS)
                            Platform.runLater {
                                if (!completed.get()) {
                                    finishSuccess(cookie, harvestedRef.get())
                                }
                            }
                        }.apply {
                            isDaemon = true
                            name = "spotify-login-finalize"
                            start()
                        }
                    }
                }

                engine.setOnError { ev ->
                    TrackLog.w(TAG, "WebEngine error during Spotify login: ${ev.message}")
                }
                engine.documentProperty().addListener { _, _, _ ->
                    installBridgeAndHook()
                    checkCookiesAndMaybeFinish()
                }
                engine.locationProperty().addListener { _, _, newUrl ->
                    if (!newUrl.isNullOrBlank() && newUrl != "about:blank" && !isAllowedLoginUrl(newUrl)) {
                        val host = runCatching { URI(newUrl).host }.getOrNull() ?: "unknown"
                        TrackLog.w(TAG, "Blocked off-origin navigation during Spotify login host=$host")
                        Platform.runLater { engine.load(LOGIN_URL) }
                        return@addListener
                    }
                    installBridgeAndHook()
                    checkCookiesAndMaybeFinish()
                }
                engine.loadWorker.stateProperty().addListener { _, _, state ->
                    progressBar.isVisible =
                        state == Worker.State.READY || state == Worker.State.SCHEDULED || state == Worker.State.RUNNING
                    when (state) {
                        Worker.State.RUNNING, Worker.State.SUCCEEDED -> {
                            installBridgeAndHook()
                            checkCookiesAndMaybeFinish()
                        }
                        Worker.State.FAILED -> {
                            val err = engine.loadWorker.exception?.message
                            TrackLog.w(TAG, "Spotify login load failed: ${err ?: "unknown"}")
                            if (!err.isNullOrBlank() && !completed.get()) {
                                statusLabel.text = "Load error: $err"
                            }
                        }
                        else -> Unit
                    }
                }

                stage.setOnCloseRequest {
                    if (completed.compareAndSet(false, true)) {
                        cleanup()
                        onCancelled()
                    }
                }

                stage.centerOnScreen()
                stage.show()
                stage.toFront()
                stage.requestFocus()
                engine.load(LOGIN_URL)
            } catch (e: Exception) {
                TrackLog.e(TAG, "Failed to open Spotify login WebView: ${e.message}")
                onError(e.message ?: "Failed to open Spotify sign-in window")
            }
        }
    }

    internal fun cancelLoginDialogInProcess() {
        runCatching {
            Platform.runLater {
                activeCleanup?.invoke()
            }
        }
    }

    /**
     * Runs inside the isolated `--spotify-helper` process only; must NOT be called on the FX thread.
     */
    internal fun harvestTokenBlockingInProcess(
        spDc: String,
        timeoutMs: Long = 22_000L,
    ): HarvestedSpotifyToken? {
        val cookie = spDc.trim()
        if (cookie.isEmpty()) return null
        if (Platform.isFxApplicationThread()) {
            TrackLog.w(TAG, "harvestTokenBlockingInProcess called on FX thread — skipping to avoid deadlock")
            return null
        }
        if (!DesktopPoTokenWebView.available) return null

        val latch = CountDownLatch(1)
        val resultRef = AtomicReference<HarvestedSpotifyToken?>(null)
        val tempDirRef = AtomicReference<Path?>(null)
        val cleanupRef = AtomicReference<(() -> Unit)?>(null)
        val closed = AtomicBoolean(false)

        Platform.runLater {
            try {
                val tempDir = runCatching { Files.createTempDirectory(USER_DATA_PREFIX) }.getOrNull()
                tempDirRef.set(tempDir)

                val webView = WebView()
                val engine = webView.engine
                engine.isJavaScriptEnabled = true
                engine.userAgent = BROWSER_UA
                if (tempDir != null) {
                    runCatching { engine.userDataDirectory = tempDir.toFile() }
                }
                seedSpDcCookie(cookie)

                val latestClientToken = AtomicReference<String?>(null)
                var holder: Any? = null
                val cleanup = {
                    if (closed.compareAndSet(false, true)) {
                        holder?.let { activeHarvesters.remove(it) }
                        runCatching { engine.load("about:blank") }
                        cleanupTempDir(tempDirRef.getAndSet(null))
                    }
                }
                cleanupRef.set(cleanup)

                val bridge = TokenBridge(
                    allowAnonymous = false,
                    pageUrl = { engine.location },
                    onHeaderToken = { bearer, ct ->
                        if (!ct.isNullOrBlank()) latestClientToken.set(ct)
                        val token = HarvestedSpotifyToken(
                            accessToken = bearer,
                            expiresAtMs = System.currentTimeMillis() + DEFAULT_TOKEN_LIFETIME_MS,
                            clientId = null,
                            clientToken = ct ?: latestClientToken.get(),
                        )
                        if (resultRef.compareAndSet(null, token)) {
                            TrackLog.d(TAG, "Captured Spotify Bearer token from web-player request header (ct=${!token.clientToken.isNullOrBlank()})")
                            Platform.runLater(cleanup)
                            latch.countDown()
                        }
                    },
                ) { token ->
                    val merged = if (token.clientToken.isNullOrBlank()) {
                        token.copy(clientToken = latestClientToken.get())
                    } else {
                        token
                    }
                    if (resultRef.compareAndSet(null, merged)) {
                        TrackLog.d(TAG, "Captured Spotify access token from /api/token payload")
                        Platform.runLater(cleanup)
                        latch.countDown()
                    }
                }
                holder = listOf(webView, engine, bridge)
                activeHarvesters.add(holder)

                fun injectHook() {
                    if (!isAllowedSpotifyPlayerUrl(engine.location)) return
                    runCatching {
                        val window = engine.executeScript("window") as? JSObject
                        window?.setMember(BRIDGE_NAME, bridge)
                        engine.executeScript(HOOK_SCRIPT)
                    }
                }

                engine.setOnError { ev ->
                    TrackLog.w(TAG, "WebEngine error during Spotify harvest: ${ev.message}")
                }
                engine.documentProperty().addListener { _, _, _ -> injectHook() }
                engine.loadWorker.stateProperty().addListener { _, _, state ->
                    if (state == Worker.State.RUNNING || state == Worker.State.SUCCEEDED) {
                        injectHook()
                    } else if (state == Worker.State.FAILED) {
                        TrackLog.w(TAG, "Spotify harvest load failed: ${engine.loadWorker.exception?.message ?: "unknown"}")
                    }
                }
                engine.load(PLAYER_URL)
            } catch (e: Exception) {
                TrackLog.w(TAG, "Spotify WebView token harvest failed to start: ${e.message}")
                latch.countDown()
            }
        }

        val completed = runCatching { latch.await(timeoutMs, TimeUnit.MILLISECONDS) }.getOrDefault(false)
        if (!completed) {
            TrackLog.w(TAG, "Spotify WebView token harvest timed out after ${timeoutMs}ms")
        }
        Platform.runLater { cleanupRef.get()?.invoke() }
        return resultRef.get()
    }

    /** Clears Spotify cookies from JavaFX's cookie store without touching YouTube cookies. */
    fun clearSpotifyWebCookies() {
        val handler = CookieHandler.getDefault() ?: return
        for (url in SPOTIFY_COOKIE_URLS) {
            runCatching {
                val uri = URI(url)
                val existing = handler.get(uri, emptyMap())
                    .values
                    .flatten()
                    .flatMap { it.split(";") }
                    .map { it.substringBefore("=").trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                if (existing.isEmpty()) return@runCatching
                val expired = existing.flatMap { name ->
                    val base = "$name=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/"
                    listOf(base, "$base; Domain=.spotify.com")
                }
                handler.put(uri, mapOf("Set-Cookie" to expired))
            }
        }
    }

    internal fun seedSpDcCookie(cookie: String) {
        val handler = CookieHandler.getDefault() ?: return
        val headers = mapOf(
            "Set-Cookie" to listOf(
                "sp_dc=$cookie; Domain=.spotify.com; Path=/; Secure; HttpOnly",
            ),
        )
        runCatching { handler.put(URI(PLAYER_URL), headers) }
        runCatching { handler.put(URI("https://accounts.spotify.com/"), headers) }
    }

    private fun readSpDcCookie(): String? {
        val handler = CookieHandler.getDefault() ?: return null
        for (url in listOf(PLAYER_URL, "https://accounts.spotify.com/")) {
            val found = runCatching {
                val headers = handler.get(URI(url), emptyMap())
                extractSpDcFromCookieHeaders(headers)
            }.getOrNull()
            if (!found.isNullOrBlank()) return found
        }
        return null
    }

    internal fun extractSpDcFromCookieHeaders(headers: Map<String, List<String>>): String? {
        for (values in headers.values) {
            for (header in values) {
                val hit = header.split(";")
                    .map { it.trim() }
                    .firstOrNull { it.startsWith("sp_dc=") }
                    ?.substringAfter("=")
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                if (hit != null) return hit
            }
        }
        return null
    }

    internal fun parseTokenPayload(
        payload: String?,
        allowAnonymous: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): HarvestedSpotifyToken? {
        if (payload.isNullOrBlank()) return null
        return runCatching {
            val root = json.parseToJsonElement(payload).jsonObject
            val token = root["accessToken"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
            val anonymous = root["isAnonymous"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false
            if (!allowAnonymous && anonymous) return null
            val expiresAt = root["accessTokenExpirationTimestampMs"]?.jsonPrimitive?.contentOrNull
                ?.toLongOrNull()
                ?.takeIf { it > nowMs }
                ?: (nowMs + DEFAULT_TOKEN_LIFETIME_MS)
            val clientId = root["clientId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            HarvestedSpotifyToken(token, expiresAt, clientId)
        }.getOrNull()
    }

    internal fun isAllowedSpotifyPlayerUrl(url: String?): Boolean {
        val host = runCatching { URI(url ?: return false).host?.lowercase() }.getOrNull() ?: return false
        return host == "open.spotify.com" || host == "accounts.spotify.com" || host.endsWith(".spotify.com")
    }

    internal fun isAllowedLoginUrl(url: String?): Boolean {
        val uri = runCatching { URI(url ?: return false) }.getOrNull() ?: return false
        if (uri.scheme != "https") return false
        val host = uri.host?.lowercase() ?: return false
        return LOGIN_HOST_SUFFIXES.any { host == it || host.endsWith(".$it") }
    }

    private fun drainHelperStderr(proc: Process, threadName: String) {
        val errStream = proc.errorStream
        Thread({
            runCatching {
                BufferedReader(InputStreamReader(errStream, StandardCharsets.UTF_8)).use { br ->
                    while (true) {
                        val l = br.readLine() ?: break
                        if (l.isNotBlank()) DesktopTrackLog.log("SpotifyHelper: $l")
                    }
                }
            }
        }, threadName).apply {
            isDaemon = true
            start()
        }
    }

    private fun sweepStaleUserDataDirs() {
        if (!sweptStaleDirs.compareAndSet(false, true)) return
        Thread({
            val tmpRoot = runCatching { Path.of(System.getProperty("java.io.tmpdir")) }.getOrNull() ?: return@Thread
            val cutoff = System.currentTimeMillis() - STALE_USER_DATA_MAX_AGE_MS
            runCatching {
                Files.list(tmpRoot).use { stream ->
                    stream.forEach { path ->
                        val name = path.fileName?.toString() ?: return@forEach
                        if (!name.startsWith(USER_DATA_PREFIX)) return@forEach
                        val modified = runCatching { Files.getLastModifiedTime(path).toMillis() }.getOrDefault(Long.MAX_VALUE)
                        if (modified < cutoff) {
                            runCatching { path.toFile().deleteRecursively() }
                        }
                    }
                }
            }
        }, "spotify-wv-sweep").apply {
            isDaemon = true
            start()
        }
    }

    private fun cleanupTempDir(dir: Path?) {
        if (dir == null) return
        Thread {
            runCatching { dir.toFile().deleteRecursively() }
        }.apply {
            isDaemon = true
            name = "spotify-wv-cleanup"
            start()
        }
    }

    private fun Int.dpPx(): Double = toDouble()

    /** Exposed to JavaScript on Spotify's own origin to receive `/api/token` payloads and request headers. */
    class TokenBridge(
        private val allowAnonymous: Boolean,
        private val pageUrl: () -> String?,
        private val onHeaderToken: ((bearer: String, clientToken: String?) -> Unit)? = null,
        private val onToken: (HarvestedSpotifyToken) -> Unit,
    ) {
        fun onTokenPayload(payload: String?) {
            if (!isAllowedSpotifyPlayerUrl(pageUrl())) return
            val parsed = parseTokenPayload(payload, allowAnonymous = allowAnonymous) ?: return
            onToken(parsed)
        }

        fun onRequestAuth(authHeader: String?, clientToken: String?) {
            if (!isAllowedSpotifyPlayerUrl(pageUrl())) return
            val bearer = authHeader?.trim()
                ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
                ?.substring(7)
                ?.trim()
                ?.takeIf { it.length >= 60 }
                ?: return
            val ct = clientToken?.trim()?.takeIf { it.length >= 40 }
            onHeaderToken?.invoke(bearer, ct)
        }
    }

    private val HOOK_SCRIPT = """
        (function () {
          if (window.__raagaTokenHook) return;
          window.__raagaTokenHook = true;
          var lastClientToken = null;
          var report = function (body) {
            try { window.$BRIDGE_NAME.onTokenPayload(body); } catch (e) {}
          };
          var reportAuth = function (auth, ct) {
            try {
              if (ct) lastClientToken = ct;
              if (auth) window.$BRIDGE_NAME.onRequestAuth(String(auth), ct || lastClientToken || '');
            } catch (e) {}
          };
          var getHdr = function (h, name) {
            if (!h) return null;
            var ln = name.toLowerCase();
            try {
              if (typeof h.get === 'function') return h.get(name) || h.get(ln);
              if (Array.isArray(h)) {
                for (var i = 0; i < h.length; i++) {
                  if (String(h[i][0]).toLowerCase() === ln) return h[i][1];
                }
              }
              for (var k in h) {
                if (k.toLowerCase() === ln) return h[k];
              }
            } catch (e) {}
            return null;
          };
          var isToken = function (u) {
            try { return String(u).indexOf('/api/token') !== -1; } catch (e) { return false; }
          };
          var isSpotifyApi = function (u) {
            try {
              var s = String(u);
              return s.indexOf('spotify.com') !== -1 || s.indexOf('pathfinder') !== -1;
            } catch (e) { return false; }
          };
          var origFetch = window.fetch;
          if (origFetch) {
            window.fetch = function (input, init) {
              var url = (input && input.url) ? input.url : input;
              if (isSpotifyApi(url)) {
                var auth = getHdr(init && init.headers, 'authorization') || getHdr(input && input.headers, 'authorization');
                var ct = getHdr(init && init.headers, 'client-token') || getHdr(input && input.headers, 'client-token');
                if (auth || ct) reportAuth(auth, ct);
              }
              var result = origFetch.apply(this, arguments);
              if (isToken(url)) {
                try {
                  result.then(function (res) {
                    res.clone().text().then(report).catch(function () {});
                  }).catch(function () {});
                } catch (e) {}
              }
              return result;
            };
          }
          var origOpen = XMLHttpRequest.prototype.open;
          XMLHttpRequest.prototype.open = function (method, url) {
            this.__raagaUrl = url;
            return origOpen.apply(this, arguments);
          };
          var origSetHdr = XMLHttpRequest.prototype.setRequestHeader;
          XMLHttpRequest.prototype.setRequestHeader = function (k, v) {
            try {
              var lk = String(k).toLowerCase();
              if (lk === 'client-token' && v) lastClientToken = String(v);
              if (lk === 'authorization' && v && isSpotifyApi(this.__raagaUrl)) {
                reportAuth(String(v), lastClientToken || '');
              }
            } catch (e) {}
            return origSetHdr.apply(this, arguments);
          };
          var origSend = XMLHttpRequest.prototype.send;
          XMLHttpRequest.prototype.send = function () {
            var xhr = this;
            try {
              xhr.addEventListener('load', function () {
                if (isToken(xhr.__raagaUrl)) {
                  try { report(xhr.responseText); } catch (e) {}
                }
              });
            } catch (e) {}
            return origSend.apply(this, arguments);
          };
        })();
    """.trimIndent()
}
