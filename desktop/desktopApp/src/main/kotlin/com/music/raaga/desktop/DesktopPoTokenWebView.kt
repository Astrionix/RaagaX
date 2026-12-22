package com.music.raaga.desktop

import com.music.raaga.data.Http
import com.music.raaga.data.TrackLog
import com.music.raaga.data.innertube.potoken.PO_TOKEN_HTML
import com.music.raaga.data.innertube.potoken.PoTokenException
import com.music.raaga.data.innertube.potoken.PoTokenMinter
import com.music.raaga.data.innertube.potoken.buildExceptionForJsError
import com.music.raaga.data.innertube.potoken.parseChallengeData
import com.music.raaga.data.innertube.potoken.parseIntegrityTokenData
import com.music.raaga.data.innertube.potoken.stringToU8
import com.music.raaga.data.innertube.potoken.u8ToBase64
import javafx.application.Platform
import javafx.beans.value.ChangeListener
import javafx.concurrent.Worker
import javafx.scene.web.WebEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import netscape.javascript.JSObject
import okhttp3.Headers.Companion.toHeaders
import okhttp3.RequestBody.Companion.toRequestBody
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.Continuation
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * The phone's `PoTokenWebView`, on the desktop: BotGuard run in JavaFX's
 * WebView (WebKit) instead of Android's.
 */
class DesktopPoTokenWebView private constructor(
    // to be used exactly once only during initialization!
    private val continuation: Continuation<DesktopPoTokenWebView>,
) : PoTokenMinter {
    private var engine: WebEngine? = null
    private var stateListener: ChangeListener<Worker.State>? = null
    private var userDataDir: Path? = null
    private val scope = CoroutineScope(SupervisorJob() + JavaFx)

    private val initResumed = AtomicBoolean(false)

    @Volatile
    private var closed = false

    @Volatile
    override var isDead: Boolean = false
        private set

    private val poTokenContinuations =
        Collections.synchronizedMap(HashMap<String, Continuation<String>>())
    private val requestCounter = AtomicLong()
    private val exceptionHandler = CoroutineExceptionHandler { _, t ->
        onInitializationErrorCloseAndCancel(t)
    }
    private var expirationInstant: Instant = Instant.EPOCH

    inner class Bridge {
        fun downloadAndRunBotguard() = this@DesktopPoTokenWebView.downloadAndRunBotguard()
        fun onJsInitializationError(error: String) = this@DesktopPoTokenWebView.onJsInitializationError(error)
        fun onRunBotguardResult(botguardResponse: String) = this@DesktopPoTokenWebView.onRunBotguardResult(botguardResponse)
        fun onMinterCreated() = this@DesktopPoTokenWebView.onMinterCreated()
        fun onObtainPoTokenError(requestKey: String, error: String) =
            this@DesktopPoTokenWebView.onObtainPoTokenError(requestKey, error)
        fun onObtainPoTokenResult(requestKey: String, poTokenU8: String) =
            this@DesktopPoTokenWebView.onObtainPoTokenResult(requestKey, poTokenU8)
        fun log(level: String, message: String) = this@DesktopPoTokenWebView.onConsoleMessage(level, message)
    }

    private var bridge: Bridge? = Bridge()

    private fun onConsoleMessage(level: String, msg: String) {
        when (level) {
            "error" -> TrackLog.e(TAG, "JS: $msg")
            "warn" -> TrackLog.w(TAG, "JS: $msg")
            else -> TrackLog.d(TAG, "JS: $msg")
        }
    }

    private fun onUncaught(message: String) {
        if (initResumed.get()) {
            TrackLog.e(TAG, "Uncaught JavaScript error after initialization")
            isDead = true
            val exception = PoTokenException(message)
            close()
            popAllPoTokenContinuations().forEach { (_, cont) ->
                runCatching { cont.resumeWithException(exception) }
            }
        } else {
            val exception = buildExceptionForJsError(message)
            onInitializationErrorCloseAndCancel(exception)
            popAllPoTokenContinuations().forEach { (_, cont) ->
                runCatching { cont.resumeWithException(exception) }
            }
        }
    }

    /** Builds the page and starts BotGuard; on the FX thread. */
    private fun loadHtmlAndObtainBotguard() {
        if (closed) return
        TrackLog.d(TAG, "loadHtmlAndObtainBotguard() called")
        val webEngine = WebEngine()
        // Isolate WebKit storage per WebEngine so parallel JVMs/helpers never collide on %APPDATA%\java\webview.
        val dataDir = createIsolatedUserDataDir()
        userDataDir = dataDir
        runCatching { webEngine.userDataDirectory = dataDir.toFile() }
        engine = webEngine
        webEngine.userAgent = USER_AGENT
        webEngine.setOnError { event -> onUncaught(event.message ?: "WebEngine error") }
        val listener = ChangeListener<Worker.State> { _, _, state ->
            when (state) {
                Worker.State.SUCCEEDED -> scope.launch(exceptionHandler) {
                    val currentEngine = engine ?: return@launch
                    val window = currentEngine.executeScript("window") as JSObject
                    bridge?.let { window.setMember(JS_INTERFACE, it) }
                    currentEngine.executeScript(
                        """(function() {
                            function route(level) {
                                return function() {
                                    var parts = [];
                                    for (var i = 0; i < arguments.length; i++) parts.push(String(arguments[i]));
                                    $JS_INTERFACE.log(level, parts.join(' '));
                                };
                            }
                            console.log = route('log');
                            console.info = route('log');
                            console.warn = route('warn');
                            console.error = route('error');
                            window.onerror = function(message, source, line) {
                                $JS_INTERFACE.onJsInitializationError('Uncaught ' + message + ' (' + line + ')');
                            };
                        })()""",
                    )
                    currentEngine.executeScript("$JS_INTERFACE.downloadAndRunBotguard()")
                }
                Worker.State.FAILED -> onInitializationErrorCloseAndCancel(
                    PoTokenException("BotGuard page failed to load: ${webEngine.loadWorker.exception?.message}"),
                )
                else -> Unit
            }
        }
        stateListener = listener
        webEngine.loadWorker.stateProperty().addListener(listener)
        webEngine.loadContent(PO_TOKEN_HTML, "text/html")
    }

    private fun downloadAndRunBotguard() {
        TrackLog.d(TAG, "downloadAndRunBotguard() called")
        makeBotguardServiceRequest(
            "https://www.youtube.com/api/jnn/v1/Create",
            "[ \"$REQUEST_KEY\" ]",
        ) { responseBody ->
            val currentEngine = engine ?: return@makeBotguardServiceRequest
            val parsedChallengeData = parseChallengeData(responseBody)
            currentEngine.executeScript(
                """try {
                    data = $parsedChallengeData
                    runBotGuard(data).then(function (result) {
                        this.webPoSignalOutput = result.webPoSignalOutput
                        $JS_INTERFACE.onRunBotguardResult(result.botguardResponse)
                    }, function (error) {
                        $JS_INTERFACE.onJsInitializationError(error + "\n" + error.stack)
                    })
                } catch (error) {
                    $JS_INTERFACE.onJsInitializationError(error + "\n" + error.stack)
                }""",
            )
        }
    }

    private fun onJsInitializationError(error: String) {
        TrackLog.e(TAG, "PO-token JavaScript initialization failed: $error")
        onInitializationErrorCloseAndCancel(buildExceptionForJsError(error))
    }

    private fun onRunBotguardResult(botguardResponse: String) {
        TrackLog.d(TAG, "botguardResponse received")
        makeBotguardServiceRequest(
            "https://www.youtube.com/api/jnn/v1/GenerateIT",
            "[ \"$REQUEST_KEY\", \"$botguardResponse\" ]",
        ) { responseBody ->
            TrackLog.d(TAG, "GenerateIT response received")
            try {
                val (integrityToken, expirationTimeInSeconds) = parseIntegrityTokenData(responseBody)
                TrackLog.d(TAG, "Parsed integrity token; expires in $expirationTimeInSeconds sec")
                expirationInstant = Instant.now().plusSeconds(expirationTimeInSeconds).minus(10, ChronoUnit.MINUTES)

                val currentEngine = engine ?: return@makeBotguardServiceRequest
                currentEngine.executeScript(
                    """try {
                        this.integrityToken = $integrityToken
                        createPoTokenMinter(webPoSignalOutput, integrityToken).then(function() {
                            $JS_INTERFACE.onMinterCreated()
                        }).catch(function(error) {
                            $JS_INTERFACE.onJsInitializationError(error + "\n" + (error.stack || ''))
                        })
                    } catch (error) {
                        $JS_INTERFACE.onJsInitializationError(error + "\n" + error.stack)
                    }""",
                )
            } catch (e: Exception) {
                TrackLog.e(TAG, "Failed to parse integrity token data type=${e::class.simpleName ?: "unknown"}")
                onInitializationErrorCloseAndCancel(PoTokenException("parseIntegrityTokenData failed: ${e.message}"))
            }
        }
    }

    private fun onMinterCreated() {
        TrackLog.d(TAG, "poToken minter created successfully, initialization complete")
        if (initResumed.compareAndSet(false, true)) {
            continuation.resume(this)
        }
    }

    override suspend fun generatePoToken(identifier: String): String {
        if (isDead || closed) {
            throw PoTokenException("PoToken WebView is dead/closed — instance must be recreated")
        }
        val requestKey = "$identifier#${requestCounter.incrementAndGet()}"
        return try {
            withTimeout(GENERATE_TIMEOUT_MS) {
                generatePoTokenInternal(identifier, requestKey)
            }
        } catch (e: TimeoutCancellationException) {
            isDead = true
            popPoTokenContinuation(requestKey)
            TrackLog.e(TAG, "PO-token generation timed out after ${GENERATE_TIMEOUT_MS}ms")
            throw PoTokenException("poToken generation timed out after ${GENERATE_TIMEOUT_MS}ms")
        }
    }

    private suspend fun generatePoTokenInternal(identifier: String, requestKey: String): String =
        withContext(JavaFx) {
            suspendCancellableCoroutine { cont ->
                val currentEngine = engine
                if (closed || isDead || currentEngine == null) {
                    cont.resumeWithException(PoTokenException("PoToken WebView is closed"))
                    return@suspendCancellableCoroutine
                }
                TrackLog.d(TAG, "PO-token generation requested")
                poTokenContinuations[requestKey] = cont
                cont.invokeOnCancellation { poTokenContinuations.remove(requestKey) }
                currentEngine.executeScript(
                    """(function() {
                        var requestKey = "$requestKey"
                        try {
                            var u8Identifier = ${stringToU8(identifier)}
                            obtainPoToken(u8Identifier).then(function(poTokenU8) {
                                $JS_INTERFACE.onObtainPoTokenResult(requestKey, poTokenU8.join(","))
                            }).catch(function(error) {
                                $JS_INTERFACE.onObtainPoTokenError(requestKey, error + "\n" + (error.stack || ''))
                            })
                        } catch (error) {
                            $JS_INTERFACE.onObtainPoTokenError(requestKey, error + "\n" + error.stack)
                        }
                    })()""",
                )
            }
        }

    private fun onObtainPoTokenError(requestKey: String, error: String) {
        TrackLog.e(TAG, "PO-token JavaScript callback failed")
        popPoTokenContinuation(requestKey)?.resumeWithException(PoTokenException(error))
    }

    private fun onObtainPoTokenResult(requestKey: String, poTokenU8: String) {
        TrackLog.d(TAG, "Encoded PO-token result received")
        val poToken = try {
            u8ToBase64(poTokenU8)
        } catch (t: Throwable) {
            popPoTokenContinuation(requestKey)?.resumeWithException(t)
            return
        }
        TrackLog.d(TAG, "PO token decoded")
        popPoTokenContinuation(requestKey)?.resume(poToken)
    }

    override val isExpired: Boolean
        get() = Instant.now().isAfter(expirationInstant)

    private fun popPoTokenContinuation(identifier: String): Continuation<String>? =
        poTokenContinuations.remove(identifier)

    private fun popAllPoTokenContinuations(): Map<String, Continuation<String>> {
        val result = synchronized(poTokenContinuations) { poTokenContinuations.toMap() }
        poTokenContinuations.clear()
        return result
    }

    private fun makeBotguardServiceRequest(
        url: String,
        data: String,
        handleResponseBody: (String) -> Unit,
    ) {
        scope.launch(exceptionHandler) {
            val request = okhttp3.Request.Builder()
                .post(data.toRequestBody())
                .headers(
                    mapOf(
                        "User-Agent" to USER_AGENT,
                        "Accept" to "application/json",
                        "Content-Type" to "application/json+protobuf",
                        "x-goog-api-key" to GOOGLE_API_KEY,
                        "x-user-agent" to "grpc-web-javascript/0.1",
                    ).toHeaders(),
                )
                .url(url)
                .build()
            val (httpCode, body) = withContext(Dispatchers.IO) {
                Http.client.newCall(request).execute().use { response ->
                    response.code to if (response.code == 200) response.body?.string() else null
                }
            }
            if (body.isNullOrEmpty()) {
                onInitializationErrorCloseAndCancel(PoTokenException("Invalid botguard response (code=$httpCode, empty body)"))
            } else {
                handleResponseBody(body)
            }
        }
    }

    private fun onInitializationErrorCloseAndCancel(error: Throwable) {
        close()
        if (initResumed.compareAndSet(false, true)) {
            runCatching { continuation.resumeWithException(error) }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        scope.cancel()
        val pending = popAllPoTokenContinuations()
        pending.forEach { (_, cont) ->
            runCatching { cont.resumeWithException(PoTokenException("PoToken WebView closed")) }
        }
        val listener = stateListener
        val currentEngine = engine
        val dir = userDataDir
        stateListener = null
        engine = null
        userDataDir = null
        bridge = null
        if (currentEngine != null) {
            runOnFx {
                runCatching {
                    listener?.let { currentEngine.loadWorker.stateProperty().removeListener(it) }
                    currentEngine.setOnError(null)
                    runCatching {
                        (currentEngine.executeScript("window") as? JSObject)?.removeMember(JS_INTERFACE)
                    }
                    currentEngine.load("about:blank")
                }.onFailure {
                    TrackLog.w(TAG, "PO-token WebView teardown failed type=${it::class.simpleName ?: "unknown"}")
                }
                dir?.let { deleteUserDataDir(it) }
            }
        } else {
            dir?.let { deleteUserDataDir(it) }
        }
    }

    companion object {
        private const val TAG = "PoTokenWebView"
        private const val GOOGLE_API_KEY = "AIzaSyDyT5W0Jh49F30Pqqtyfdf7pDLFKLJoAnw"
        private const val REQUEST_KEY = "O43z0dpjhgX20SCx4KAo"
        private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.3"
        private const val JS_INTERFACE = "PoTokenWebView"
        private const val USER_DATA_PREFIX = "raaga-potoken-wv-"
        private const val STALE_USER_DATA_MAX_AGE_MS = 6L * 60L * 60L * 1000L

        private const val INIT_TIMEOUT_MS = 45_000L
        private const val GENERATE_TIMEOUT_MS = 15_000L

        private val fxStarted = AtomicBoolean(false)
        private val sweptStaleDirs = AtomicBoolean(false)
        private val createdUserDataDirs = ConcurrentHashMap.newKeySet<Path>()

        /** Whether JavaFX could be started in this process; checked once. */
        val available: Boolean by lazy { startFx() }

        internal fun createIsolatedUserDataDir(): Path {
            if (sweptStaleDirs.compareAndSet(false, true)) {
                sweepStaleUserDataDirs()
            }
            val dir = Files.createTempDirectory(USER_DATA_PREFIX)
            createdUserDataDirs.add(dir)
            return dir
        }

        internal fun cleanupCreatedUserDataDirs() {
            val dirs = createdUserDataDirs.toList()
            dirs.forEach { deleteUserDataDir(it) }
        }

        private fun deleteUserDataDir(dir: Path) {
            createdUserDataDirs.remove(dir)
            runCatching { dir.toFile().deleteRecursively() }
        }

        private fun sweepStaleUserDataDirs() {
            val tmpRoot = runCatching { Path.of(System.getProperty("java.io.tmpdir")) }.getOrNull() ?: return
            val cutoff = System.currentTimeMillis() - STALE_USER_DATA_MAX_AGE_MS
            runCatching {
                Files.list(tmpRoot).use { stream ->
                    stream.forEach { path ->
                        val name = path.fileName?.toString() ?: return@forEach
                        if (!name.startsWith(USER_DATA_PREFIX) || path in createdUserDataDirs) return@forEach
                        val modified = runCatching { Files.getLastModifiedTime(path).toMillis() }.getOrDefault(Long.MAX_VALUE)
                        if (modified < cutoff) {
                            runCatching { path.toFile().deleteRecursively() }
                        }
                    }
                }
            }
        }

        suspend fun getNewPoTokenGenerator(): DesktopPoTokenWebView {
            var created: DesktopPoTokenWebView? = null
            try {
                return withTimeout(INIT_TIMEOUT_MS) {
                    withContext(JavaFx) {
                        suspendCancellableCoroutine { cont ->
                            val potWv = DesktopPoTokenWebView(cont)
                            created = potWv
                            cont.invokeOnCancellation { potWv.close() }
                            potWv.loadHtmlAndObtainBotguard()
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                TrackLog.e(TAG, "PoTokenWebView init timed out after ${INIT_TIMEOUT_MS}ms")
                closeQuietly(created)
                throw PoTokenException("PoTokenWebView init timed out after ${INIT_TIMEOUT_MS}ms")
            } catch (e: CancellationException) {
                closeQuietly(created)
                throw e
            }
        }

        private suspend fun closeQuietly(potWv: DesktopPoTokenWebView?) {
            if (potWv == null) return
            withContext(NonCancellable) {
                potWv.initResumed.set(true)
                potWv.close()
            }
        }

        /** Starts the JavaFX toolkit without a window. */
        private fun startFx(): Boolean = runCatching {
            val started = CountDownLatch(1)
            try {
                Platform.startup { started.countDown() }
            } catch (_: IllegalStateException) {
                started.countDown()
            }
            Platform.setImplicitExit(false)
            started.await()
            fxStarted.set(true)
            true
        }.onFailure { TrackLog.w(TAG, "JavaFX unavailable, no PoTokens on this desktop: ${it.message}") }
            .getOrDefault(false)

        /** Stops JavaFX cleanly when invoked from the disposable `--potoken-helper` process. */
        fun exitToolkit() {
            if (fxStarted.compareAndSet(true, false)) {
                runCatching { Platform.exit() }
            }
            cleanupCreatedUserDataDirs()
        }

        private fun runOnFx(block: () -> Unit) {
            if (Platform.isFxApplicationThread()) block() else Platform.runLater(block)
        }
    }

    private object JavaFx : CoroutineDispatcher() {
        override fun dispatch(context: CoroutineContext, block: Runnable) = runOnFx { block.run() }
        override fun isDispatchNeeded(context: CoroutineContext): Boolean = !Platform.isFxApplicationThread()
    }
}
