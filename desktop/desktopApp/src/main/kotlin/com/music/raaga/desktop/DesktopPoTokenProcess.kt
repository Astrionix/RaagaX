package com.music.raaga.desktop

import com.metrolist.innertubex.extraction.PoTokenResult
import com.metrolist.innertubex.extraction.TokenProvider
import com.metrolist.innertubex.extraction.TokenProviderCapabilities
import com.metrolist.innertubex.extraction.strategy.PoTokenProviderKind
import com.music.raaga.data.DebugLog
import com.music.raaga.data.TrackLog
import com.music.raaga.data.innertube.potoken.PoTokenGenerator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

internal object DesktopPoTokenProtocol {
    const val LINE_PREFIX = "RAAGA_POTOKEN:"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    @Serializable
    data class Request(
        val id: Long,
        val op: String,
        val videoId: String = "",
        val visitorData: String = "",
    )

    @Serializable
    data class Response(
        val id: Long? = null,
        val ready: Boolean? = null,
        val ok: Boolean? = null,
        val playerRequestToken: String? = null,
        val streamingDataToken: String? = null,
        val visitorData: String? = null,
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
 * Isolated subprocess entry point (`--potoken-helper`) that runs JavaFX WebKit / BotGuard
 * away from the main desktop JVM so the main process never permanently retains `jfxwebkit.dll`
 * (~91 MiB) or a Prism D3D9 GPU device.
 */
internal object DesktopPoTokenHelperMain {
    fun run() {
        // Suppress a second macOS Dock icon if spawned from the native launcher.
        if (DesktopPlatform.isMac && System.getProperty("apple.awt.UIElement").isNullOrBlank()) {
            System.setProperty("apple.awt.UIElement", "true")
        }
        DebugLog.sink = DebugLog.Sink { level, tag, message, error ->
            System.err.println("$tag/$level: $message" + (error?.let { " (${it.message})" } ?: ""))
        }
        TrackLog.echo = { level, tag, message, error ->
            System.err.println("$tag/$level: $message" + (error?.let { " (${it.message})" } ?: ""))
        }

        val generator = PoTokenGenerator(
            createMinter = { DesktopPoTokenWebView.getNewPoTokenGenerator() },
            available = { DesktopPoTokenWebView.available },
            timeoutMs = 55_000L,
        )
        val out = BufferedWriter(OutputStreamWriter(System.out, StandardCharsets.UTF_8))
        val input = BufferedReader(InputStreamReader(System.`in`, StandardCharsets.UTF_8))

        fun emit(resp: DesktopPoTokenProtocol.Response) {
            out.write(DesktopPoTokenProtocol.encodeResponse(resp))
            out.newLine()
            out.flush()
        }

        try {
            emit(DesktopPoTokenProtocol.Response(ready = true))
            while (true) {
                val rawLine = input.readLine() ?: break
                val req = DesktopPoTokenProtocol.decodeRequest(rawLine) ?: continue
                when (req.op) {
                    "quit" -> {
                        emit(DesktopPoTokenProtocol.Response(id = req.id, ok = true))
                        break
                    }
                    "mint" -> {
                        val token = runCatching {
                            runBlocking { generator.getWebClientPoToken(req.videoId, req.visitorData) }
                        }.onFailure { err ->
                            emit(DesktopPoTokenProtocol.Response(id = req.id, ok = false, error = err.message ?: "mint failed"))
                        }.getOrNull()
                        if (token != null) {
                            emit(
                                DesktopPoTokenProtocol.Response(
                                    id = req.id,
                                    ok = true,
                                    playerRequestToken = token.playerRequestPoToken,
                                    streamingDataToken = token.streamingDataPoToken,
                                    visitorData = req.visitorData,
                                ),
                            )
                        } else {
                            emit(DesktopPoTokenProtocol.Response(id = req.id, ok = false, error = "no PoToken generated"))
                        }
                    }
                }
            }
        } finally {
            runBlocking { runCatching { generator.close() } }
            DesktopPoTokenWebView.exitToolkit()
        }
    }
}

/**
 * Manages the isolated `--potoken-helper` subprocess with a 90-second idle TTL so
 * BotGuard WebKit memory is reclaimed completely by the OS whenever idle on Home or between tracks.
 */
internal object DesktopPoTokenProcessClient {
    private const val TAG = "PoTokenProcess"
    private const val HELPER_FLAG = "--potoken-helper"
    private const val IDLE_TTL_MS = 90_000L
    private const val MINT_TIMEOUT_MS = 55_000L

    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private class HelperHandle(
        val process: Process,
        val writer: BufferedWriter,
        val reader: BufferedReader,
    ) {
        @Volatile var exited = false
    }

    private var helper: HelperHandle? = null
    private var idleJob: Job? = null
    private var nextId = 0L
    @Volatile private var closed = false

    private val inProcessFallback by lazy {
        PoTokenGenerator(
            createMinter = { DesktopPoTokenWebView.getNewPoTokenGenerator() },
            available = { DesktopPoTokenWebView.available },
            timeoutMs = MINT_TIMEOUT_MS,
        )
    }

    /** Classpath presence check without triggering JavaFX Platform initialization in main process. */
    val available: Boolean by lazy {
        runCatching {
            Class.forName("javafx.scene.web.WebEngine", false, DesktopPoTokenProcessClient::class.java.classLoader)
            true
        }.getOrDefault(false)
    }

    fun asTokenProvider(): TokenProvider = object : TokenProvider {
        override val capabilities = TokenProviderCapabilities(
            providers = setOf(PoTokenProviderKind.WEB_BOTGUARD),
            usesWebView = true,
        )

        override suspend fun getPoToken(videoId: String, visitorData: String, cookie: String?): PoTokenResult? {
            if (!available) return null
            return mintToken(videoId, visitorData)
        }

        override suspend fun close() {
            closeAsync()
        }
    }

    private suspend fun mintToken(videoId: String, visitorData: String): PoTokenResult? = mutex.withLock {
        if (closed) return@withLock null
        idleJob?.cancel()
        idleJob = null
        val active = ensureStarted()
        if (active == null) {
            if (closed) return@withLock null
            return@withLock runCatching {
                inProcessFallback.getWebClientPoToken(videoId, visitorData)?.let {
                    PoTokenResult(it.playerRequestPoToken, it.streamingDataPoToken, visitorData)
                }
            }.getOrNull()
        }
        try {
            val reqId = ++nextId
            val reqLine = DesktopPoTokenProtocol.encodeRequest(
                DesktopPoTokenProtocol.Request(id = reqId, op = "mint", videoId = videoId, visitorData = visitorData),
            )
            active.writer.write(reqLine)
            active.writer.newLine()
            active.writer.flush()

            val response = readResponse(active, reqId, MINT_TIMEOUT_MS)
            if (response?.ok == true && response.playerRequestToken != null && response.streamingDataToken != null) {
                PoTokenResult(
                    playerRequestToken = response.playerRequestToken,
                    streamingDataToken = response.streamingDataToken,
                    visitorData = response.visitorData ?: visitorData,
                )
            } else {
                TrackLog.w(TAG, "Helper PoToken error: ${response?.error ?: "unknown"}")
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            TrackLog.w(TAG, "Helper PoToken call failed (${t.message}); resetting helper")
            destroyLocked()
            null
        } finally {
            scheduleIdleLocked()
        }
    }

    private fun scheduleIdleLocked() {
        val current = helper ?: return
        idleJob?.cancel()
        idleJob = scope.launch {
            delay(IDLE_TTL_MS)
            mutex.withLock {
                if (helper === current) {
                    DesktopTrackLog.log("PoToken helper idle TTL expired; terminating helper process")
                    destroyLocked()
                }
            }
        }
    }

    private suspend fun readResponse(handle: HelperHandle, expectedId: Long?, timeoutMs: Long): DesktopPoTokenProtocol.Response? {
        val result = CompletableDeferred<DesktopPoTokenProtocol.Response?>()
        val readerJob = scope.launch {
            try {
                while (true) {
                    val line = handle.reader.readLine() ?: run {
                        result.complete(null)
                        break
                    }
                    val resp = DesktopPoTokenProtocol.decodeResponse(line) ?: continue
                    if (expectedId == null && resp.ready == true) {
                        result.complete(resp)
                        break
                    }
                    if (expectedId != null && resp.id == expectedId) {
                        result.complete(resp)
                        break
                    }
                }
            } catch (e: Throwable) {
                result.completeExceptionally(e)
            }
        }
        return try {
            withTimeout(timeoutMs) { result.await() }
        } finally {
            readerJob.cancel()
        }
    }

    private suspend fun ensureStarted(): HelperHandle? {
        if (closed) return null
        helper?.takeIf { !it.exited && it.process.isAlive }?.let { return it }
        destroyLocked()

        val cmd = buildHelperCommand() ?: return null
        val proc = runCatching {
            ProcessBuilder(cmd)
                .redirectErrorStream(false)
                .start()
        }.onFailure {
            DesktopTrackLog.log("Failed to spawn PoToken helper: ${it.message}")
        }.getOrNull() ?: return null

        val errStream = proc.errorStream
        Thread({
            runCatching {
                BufferedReader(InputStreamReader(errStream, StandardCharsets.UTF_8)).use { br ->
                    while (true) {
                        val l = br.readLine() ?: break
                        if (l.isNotBlank()) DesktopTrackLog.log("PoTokenHelper: $l")
                    }
                }
            }
        }, "Raaga-PoToken-Err").apply { isDaemon = true; start() }

        val handle = HelperHandle(
            process = proc,
            writer = BufferedWriter(OutputStreamWriter(proc.outputStream, StandardCharsets.UTF_8)),
            reader = BufferedReader(InputStreamReader(proc.inputStream, StandardCharsets.UTF_8)),
        )
        val ready = runCatching { readResponse(handle, expectedId = null, timeoutMs = 20_000L) }.getOrNull()
        if (ready?.ready != true) {
            handle.exited = true
            runCatching { proc.destroyForcibly() }
            return null
        }
        helper = handle
        return handle
    }

    internal fun buildHelperCommand(flag: String = HELPER_FLAG): List<String>? {
        val currentCmd = ProcessHandle.current().info().command().orElse(null)
        if (!currentCmd.isNullOrBlank()) {
            val file = File(currentCmd)
            val lower = file.name.lowercase()
            if (lower != "java" && lower != "java.exe" && lower != "javaw" && lower != "javaw.exe") {
                // Packaged native jpackage launcher (`Raaga.exe` / `Raaga`): re-invoke with helper flag.
                return listOf(currentCmd, flag)
            }
            val cp = System.getProperty("java.class.path")
            if (!cp.isNullOrBlank()) {
                // Prefer javaw.exe on Windows to avoid spawning a conhost.exe console window.
                val runner = if (lower == "java.exe") {
                    File(file.parentFile, "javaw.exe").takeIf { it.isFile }?.absolutePath ?: currentCmd
                } else {
                    currentCmd
                }
                return listOf(
                    runner,
                    "-Xmx192m",
                    "-XX:+UseSerialGC",
                    "-XX:TieredStopAtLevel=1",
                    "-cp", cp,
                    "com.music.raaga.desktop.MainKt",
                    flag,
                )
            }
        }
        return null
    }

    private fun destroyLocked() {
        val h = helper ?: return
        helper = null
        h.exited = true
        runCatching {
            h.writer.write(DesktopPoTokenProtocol.encodeRequest(DesktopPoTokenProtocol.Request(id = 0, op = "quit")))
            h.writer.newLine()
            h.writer.flush()
            h.writer.close()
        }
        runCatching { h.reader.close() }
        if (!runCatching { h.process.waitFor(1500, TimeUnit.MILLISECONDS) }.getOrDefault(false)) {
            runCatching { h.process.destroyForcibly() }
        }
    }

    suspend fun closeAsync() {
        closed = true
        mutex.withLock {
            idleJob?.cancel()
            idleJob = null
            destroyLocked()
            runCatching { inProcessFallback.close() }
        }
    }

    fun closeBlocking() {
        runBlocking { closeAsync() }
    }
}
