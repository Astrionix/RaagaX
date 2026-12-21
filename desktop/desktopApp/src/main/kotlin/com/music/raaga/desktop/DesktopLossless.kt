package com.music.raaga.desktop

import com.music.raaga.data.model.Song
import com.music.raaga.data.sources.lossless.LosslessProvider
import com.music.raaga.data.sources.lossless.LosslessStore
import com.sun.net.httpserver.HttpServer
import io.ktor.http.Url
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Desktop side of the built-in Tidal/Qobuz sources: where their broker sessions are kept, the
 * browser hand-off that verifies them, and the stream/match calls the source registry makes.
 */
internal object DesktopLossless {

    private const val PREFIX = "lossless:"

    /** Sessions live beside the source list, sealed with DPAPI on Windows as that list is. */
    fun install(persistence: DesktopPersistence = DesktopPersistence()) {
        LosslessStore.read = { key ->
            persistence.string("lossless_$key").takeIf(String::isNotBlank)?.let { stored ->
                if (!DesktopPlatform.isWindows) stored
                else runCatching { Base64.getDecoder().decode(stored) }.getOrNull()
                    ?.let(DesktopWindowsCrypto::unprotect)?.toString(StandardCharsets.UTF_8)
            }
        }
        LosslessStore.write = { key, value ->
            val sealed = when {
                value == null -> ""
                !DesktopPlatform.isWindows -> value
                else -> DesktopWindowsCrypto.protect(value.toByteArray(StandardCharsets.UTF_8))
                    ?.let(Base64.getEncoder()::encodeToString).orEmpty()
            }
            persistence.saveString("lossless_$key", sealed)
        }
        LosslessStore.manifestFile = { name, mpd -> manifestFile(name, mpd) }
        LosslessProvider.all.forEach { it.session.reload() }
    }

    /** FFmpeg's DASH demuxer opens a local manifest; its segment URLs are absolute. */
    private fun manifestFile(name: String, mpd: String): String {
        val dir = File(System.getProperty("java.io.tmpdir"), "raaga-manifests").apply { mkdirs() }
        return File(dir, name).apply { writeText(mpd); deleteOnExit() }.absolutePath
    }

    fun provider(kind: DesktopSourceKind): LosslessProvider =
        if (kind == DesktopSourceKind.QOBUZ) LosslessProvider.Qobuz else LosslessProvider.Tidal

    fun verified(kind: DesktopSourceKind): Boolean = provider(kind).session.verified.value

    /** [song]'s copies in [kind]'s catalogue, most confident first; none while unverified. */
    suspend fun matches(kind: DesktopSourceKind, song: Song): List<Song> {
        val provider = provider(kind)
        if (!provider.session.verified.value || song.title.isBlank() || song.isVideo) return emptyList()
        for (query in DesktopTrackMatcher.queries(song)) {
            val candidates = runCatching { search(kind, query, 10) }
                .onFailure {
                    DesktopTrackLog.log("${provider.label}: search '$query' failed: ${it.message}")
                    noteSourceFailure()
                }
                .getOrDefault(emptyList())
            DesktopTrackMatcher.ranked(candidates, song).ifEmpty { null }?.let { return it }
        }
        return emptyList()
    }

    /** [kind]'s catalogue rows for [query], as playable songs; none while unverified. Throws on a failed search. */
    suspend fun search(kind: DesktopSourceKind, query: String, limit: Int): List<Song> {
        val provider = provider(kind)
        if (!provider.session.verified.value || query.isBlank()) return emptyList()
        return provider.search(query, limit).map { track ->
            Song(
                videoId = "$PREFIX${provider.id}:${track.id}",
                title = track.title,
                artist = track.artist,
                albumName = track.album,
                thumbnailUrl = track.coverUrl,
                durationText = track.durationSec?.let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" },
                sourceQuality = "LOSSLESS",
                isExplicit = track.explicit,
            )
        }
    }

    /** Whether [song] is a row from [kind]'s catalogue, picked from the Addons search. */
    fun owns(kind: DesktopSourceKind, song: Song): Boolean =
        song.videoId.startsWith("$PREFIX${provider(kind).id}:")

    suspend fun stream(config: DesktopSourceConfig, song: Song): Result<DesktopStream?> = runCatching {
        val provider = provider(config.kind)
        val id = song.videoId.removePrefix("$PREFIX${provider.id}:").takeIf { it != song.videoId } ?: return@runCatching null
        val stream = provider.stream(id) ?: run {
            DesktopTrackLog.log("${provider.label}: no lossless stream for track $id")
            return@runCatching null
        }
        DesktopTrackLog.log("${provider.label}: streaming ${stream.format.summary} for '${song.title}'")
        DesktopStream(
            url = stream.url,
            format = DesktopStreamFormat(
                codec = stream.format.codec,
                sampleRateHz = stream.format.sampleRateHz,
                bitDepth = stream.format.bitDepth,
            ),
            sourceId = config.id,
            transport = stream.transport,
        )
    }.onFailure {
        // Losing the race to another source cancels this; that is not a failure.
        if (it !is CancellationException) DesktopTrackLog.log("${provider(config.kind).label}: stream failed: ${it.message}")
    }

    internal fun handleCallbackRequest(
        origin: String,
        rawPath: String,
        rawQuery: String?,
        token: String,
        label: String,
        challenge: String,
        onGrant: (String) -> Unit,
    ): Pair<Int, String> {
        val params = Url("$origin$rawPath?${rawQuery.orEmpty()}").parameters
        return when {
            rawPath == "/session-grant/$token" -> {
                val received = params["grant"]?.trim()?.takeIf { it.startsWith("gr_") }
                if (received != null) {
                    onGrant(received)
                    200 to verifiedRedirectPage(label)
                } else {
                    400 to "Missing verification grant."
                }
            }
            params["t"] != token -> 404 to "Not found"
            rawPath == "/grant" -> {
                params["grant"]?.trim()?.takeIf { it.startsWith("gr_") }?.let(onGrant)
                200 to "ok"
            }
            else -> 200 to verifyPage(label, challenge, token)
        }
    }

    /**
     * Runs the Cloudflare check in the listener's own browser via a one-shot loopback page that
     * receives either the gateway's `postMessage` grant (`zarz_grant`) or callback redirect and
     * relays it back here.
     */
    suspend fun verify(kind: DesktopSourceKind) {
        val provider = provider(kind)
        val grant = CompletableDeferred<String>()
        val token = UUID.randomUUID().toString().replace("-", "")
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        val origin = "http://127.0.0.1:${server.address.port}"
        var challenge = ""
        server.createContext("/") { exchange ->
            val (status, html) = handleCallbackRequest(
                origin = origin,
                rawPath = exchange.requestURI.rawPath,
                rawQuery = exchange.requestURI.rawQuery,
                token = token,
                label = provider.label,
                challenge = challenge,
                onGrant = { grant.complete(it) },
            )
            val bytes = html.toByteArray()
            exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            exchange.responseHeaders.add("Cache-Control", "no-store")
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            challenge = provider.session.verificationUrl("$origin/session-grant/$token")
            if (challenge.isEmpty()) return
            DesktopExternalLinks.open("$origin/?t=$token").getOrThrow()
            DesktopTrackLog.log("${provider.label}: verification opened in the browser; waiting for it to finish")
            val received = withTimeout(VERIFY_TIMEOUT_MS) { grant.await() }
            provider.session.completeGrant(received)
            DesktopTrackLog.log("${provider.label}: verified")
        } finally {
            server.stop(1)
        }
    }

    private fun verifiedRedirectPage(label: String): String = """<!doctype html><html><head><meta charset="utf-8"><title>Verified · Raaga</title>
<style>body{margin:0;min-height:100vh;display:grid;place-items:center;background:#111;color:#eee;font:16px system-ui,sans-serif}
main{text-align:center;max-width:420px;padding:24px}p{color:#aaa}</style></head><body><main>
<h1>$label is verified</h1><p>You can close this tab and return to Raaga.</p></main></body></html>"""

    private fun verifyPage(label: String, challenge: String, token: String): String {
        val target = kotlinx.serialization.json.JsonPrimitive(challenge).toString()
        return """<!doctype html><html><head><meta charset="utf-8"><title>Verify $label · Raaga</title>
<style>body{margin:0;min-height:100vh;display:grid;place-items:center;background:#111;color:#eee;font:16px system-ui,sans-serif}
main{text-align:center;max-width:420px;padding:24px}button{font:inherit;padding:12px 22px;border:0;border-radius:999px;background:#7ee08a;color:#000;cursor:pointer}
p{color:#aaa}</style></head><body><main><h1>Verify $label</h1>
<p id="s">A Cloudflare check opens in a small window. Complete it there and Raaga finishes by itself.</p>
<button id="b">Open the check</button></main><script>
var s=document.getElementById('s'),b=document.getElementById('b'),done=false;
function openCheck(){ if(!window.open($target,'zarz','width=520,height=760')){ s.textContent='Your browser blocked the window. Press the button to open it.'; } }
b.onclick=openCheck; openCheck();
window.addEventListener('message',function(e){
  if(done||e.origin!=='https://api.zarz.moe'||!e.data||e.data.type!=='zarz_grant')return;
  done=true; b.hidden=true;
  fetch('/grant?t=$token&grant='+encodeURIComponent(e.data.grant)).then(function(){
    s.textContent='$label is verified. You can close this tab and return to Raaga.';
  });
});
</script></body></html>"""
    }

    private const val VERIFY_TIMEOUT_MS = 10 * 60_000L
    private const val CHECK_EVERY_MS = 5 * 60_000L

    fun lossesOf(provider: LosslessProvider): Flow<Unit> =
        provider.session.lost.onSubscription { if (provider.session.expired.value) emit(Unit) }

    fun watchExpiry(
        scope: CoroutineScope,
        inUse: Flow<Boolean>,
        switchOff: (LosslessProvider) -> Boolean,
        notify: suspend (LosslessProvider) -> Unit,
    ) {
        LosslessProvider.all.forEach { provider ->
            val owed = MutableStateFlow(false)
            scope.launch { lossesOf(provider).collect { if (switchOff(provider)) owed.value = true } }
            scope.launch {
                provider.session.verified.collect { if (!it && !provider.session.expired.value) switchOff(provider) }
            }
            scope.launch {
                while (true) {
                    provider.session.renewOrCheck()
                    delay(CHECK_EVERY_MS)
                }
            }
            scope.launch {
                combine(owed, inUse) { due, wanted -> due && wanted }.distinctUntilChanged().collect { due ->
                    if (!due) return@collect
                    owed.value = false
                    if (provider.session.expired.value) notify(provider)
                }
            }
        }
    }
}
