package com.music.raaga.data.sources.lossless

import com.music.raaga.data.Http
import com.music.raaga.data.TrackLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Where session records are kept. Each platform points these at its own
 * (preferably encrypted) store at startup; until then nothing persists.
 */
object LosslessStore {
    var read: (key: String) -> String? = { null }
    var write: (key: String, value: String?) -> Unit = { _, _ -> }

    /**
     * Saves a DASH manifest the provider handed over as text and returns a URL the player can
     * open it from, or null where the player can't open DASH.
     */
    var manifestFile: (name: String, mpd: String) -> String? = { _, _ -> null }
}

/** The broker wants its one-time browser check (a captcha) before it will answer. */
class VerificationRequired(val url: String = "") : Exception("Verification required")

class ZarzException(message: String) : Exception(message)

/**
 * A signed session with the `api.zarz.moe` broker the SpotiFLAC / Mornye Tidal and Qobuz
 * extensions stream through (LGPL-3.0, github.com/mornyeapp/Mornye — `signed_session/`).
 */
class ZarzSession(val appVersion: String, private val userAgent: () -> String) {

    @Serializable
    private data class Record(
        @SerialName("install_id") val installId: String = randomHex(16),
        @SerialName("session_id") val sessionId: String = "",
        @SerialName("session_secret") val sessionSecret: String = "",
        @SerialName("expires_at") val expiresAt: String = "",
    ) {
        fun expiry(): Instant? = expiresAt.takeIf { it.isNotBlank() }?.let { runCatching { Instant.parse(it) }.getOrNull() }
        fun usable(now: Instant) = sessionId.isNotBlank() && sessionSecret.isNotBlank() && (expiry()?.let { now.isBefore(it) } ?: true)
        fun cleared() = copy(sessionId = "", sessionSecret = "", expiresAt = "")
    }

    private val key = "zarz_session_" + appVersion.substringBefore('@')
    private val mutex = Mutex()
    private var record: Record = LosslessStore.read(key)
        ?.let { runCatching { json.decodeFromString(Record.serializer(), it) }.getOrNull() }
        ?: Record()
    private val _verified = MutableStateFlow(record.usable(Instant.now()))

    /** Whether a usable session is held, for the sources screens. */
    val verified: StateFlow<Boolean> get() = _verified

    private val _expiresAt = MutableStateFlow(record.expiry()?.takeIf { _verified.value }?.toEpochMilli())

    /**
     * When the session held ends, as the broker stated it (epoch ms), or null when none is held or it states no end.
     * Moves later when the session is renewed, which happens by itself during its last hour of use.
     */
    val expiresAtMs: StateFlow<Long?> get() = _expiresAt

    private val _expired = MutableStateFlow(false)

    /** The last session ran out or was revoked (not [forget]); cleared once verified again or switched by hand. */
    val expired: StateFlow<Boolean> get() = _expired

    private val _lost = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * Fires when a session the listener held is lost: past its end, or refused by the broker.
     */
    val lost: SharedFlow<Unit> get() = _lost

    /**
     * Reports a session that has passed its end as lost without waiting for the next request.
     */
    fun check() {
        if (!record.usable(Instant.now())) lose(record)
    }

    /**
     * Renews a session in its last hour (no captcha), then [check]s it.
     */
    suspend fun renewOrCheck() {
        refresh(onlyIfDue = true)
        check()
    }

    /**
     * Renews now, whatever time is left (an expiry reminder was tapped): the new end (epoch ms), or null on failure.
     */
    suspend fun renewNow(): Long? {
        val renewed = refresh(onlyIfDue = false)
        check()
        return if (renewed) _expiresAt.value else null
    }

    /** Drops [stale] (if still the one held) and reports it lost. */
    private fun lose(stale: Record) {
        if (record != stale || stale.sessionId.isBlank()) return
        save(stale.cleared())
        _expired.value = true
        _lost.tryEmit(Unit)
    }

    /** Re-reads the store; platforms call this once [LosslessStore] is wired, in case it was read before. */
    fun reload() {
        record = LosslessStore.read(key)
            ?.let { runCatching { json.decodeFromString(Record.serializer(), it) }.getOrNull() }
            ?: record
        _verified.value = record.usable(Instant.now())
        _expiresAt.value = record.expiry()?.takeIf { _verified.value }?.toEpochMilli()
        if (!_verified.value) lose(record)
    }

    private fun save(next: Record) {
        record = next
        LosslessStore.write(key, json.encodeToString(Record.serializer(), next))
        _verified.value = next.usable(Instant.now())
        _expiresAt.value = next.expiry()?.takeIf { _verified.value }?.toEpochMilli()
        if (_verified.value) _expired.value = false
    }

    /** Drops the session by hand (the switch): no [lost] report, and no longer [expired]. */
    fun forget() {
        _expired.value = false
        save(record.cleared())
    }

    /**
     * The captcha page to show, or "" when the broker granted a session outright.
     */
    suspend fun verificationUrl(callback: String = CALLBACK): String = mutex.withLock {
        val response = send(
            "GET",
            "$BASE/bootstrap?app_version=${urlEncode(appVersion)}&install_id=${record.installId}",
            null,
            emptyMap(),
        )
        if (response.first !in 200..299) throw ZarzException("Verification service returned HTTP ${response.first}")
        val body = parse(response.second)
        val session = body.str("session_id")
        if (session.isNotBlank() && body.str("session_secret").isNotBlank()) {
            save(record.copy(sessionId = session, sessionSecret = body.str("session_secret"), expiresAt = body.str("expires_at")))
            return ""
        }
        val url = body.str("auth_url").ifBlank { body.str("challenge_url") }.ifBlank {
            body.str("challenge_id").takeIf { it.isNotBlank() }?.let {
                "$BASE/challenge?id=${urlEncode(it)}&cb=${urlEncode("$CALLBACK?cb_version=v2grant")}"
            }
        } ?: throw ZarzException("Verification service returned neither a session nor a challenge")
        if (callback == CALLBACK) return url
        val baseChallenge = body.str("challenge_url").ifBlank { url }
        baseChallenge.toHttpUrl().newBuilder().setQueryParameter("cb", callback).build().toString()
    }

    /** Trades the grant from the captcha callback for a session. */
    suspend fun completeGrant(grant: String) = mutex.withLock {
        val body = buildJsonObject {
            put("grant", grant)
            put("install_id", record.installId)
            put("app_version", appVersion)
            put("platform", PLATFORM)
        }.toString()
        val response = send("POST", "$BASE/session/exchange", body, mapOf("Content-Type" to "application/json"))
        if (response.first !in 200..299) throw ZarzException("Verification was not accepted (HTTP ${response.first})")
        val fields = parse(response.second)
        if (fields.str("session_id").isBlank() || fields.str("session_secret").isBlank()) {
            throw ZarzException("Verification response held no session")
        }
        save(record.copy(sessionId = fields.str("session_id"), sessionSecret = fields.str("session_secret"), expiresAt = fields.str("expires_at")))
        TrackLog.d(TAG, "$appVersion: verified")
    }

    /**
     * A signed POST to [path] under [BASE]. Throws [VerificationRequired] when the broker wants
     * the captcha again — the session is dropped then, so the sources screen shows "Verify".
     */
    suspend fun post(path: String, body: JsonObject, headers: Map<String, String> = emptyMap()): JsonObject =
        call("POST", path, body.toString(), headers)

    /** A signed GET; [path] may carry a query, which (as in Mornye) is not part of the signature. */
    suspend fun get(path: String): JsonObject = call("GET", path, null, emptyMap())

    private suspend fun call(method: String, path: String, text: String?, headers: Map<String, String>): JsonObject {
        refresh(onlyIfDue = true)
        var providerRetries = 0
        while (true) {
            val current = record
            if (!current.usable(Instant.now())) {
                mutex.withLock { lose(current) }
                throw VerificationRequired()
            }
            val signed = signedHeaders(
                current, method, "/v2" + path.substringBefore('?'), text.orEmpty(),
                System.currentTimeMillis(), randomHex(12),
            )
            val jsonType = if (text != null) mapOf("Content-Type" to "application/json") else emptyMap()
            val (status, responseText) = send(method, BASE + path, text, signed + jsonType + headers)
            val error = runCatching { parse(responseText) }.getOrNull()
            val code = error?.str("code")?.uppercase().orEmpty()
            val origin = error?.str("origin")?.lowercase().orEmpty()
            when {
                status in 200..299 -> return parse(responseText)
                status == 503 && origin == "provider" && code == "PROVIDER_UNAVAILABLE" && providerRetries < 2 -> {
                    providerRetries++
                    delay(PROVIDER_RETRY_MS)
                }
                (status == 401 && code == "SESSION_INVALID") || (status == 428 && code == "VERIFY_REQUIRED") -> {
                    mutex.withLock { lose(current) }
                    throw VerificationRequired()
                }
                else -> throw ZarzException(
                    "HTTP $status for $path" + (error?.str("error")?.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()),
                )
            }
        }
    }

    /** Refreshes within the last hour of a session's life; a failure leaves the old one in use. */
    private suspend fun refresh(onlyIfDue: Boolean): Boolean = mutex.withLock {
        val now = Instant.now()
        val expiry = record.expiry() ?: return@withLock false
        if (!record.usable(now) || (onlyIfDue && expiry.toEpochMilli() - now.toEpochMilli() > REFRESH_WINDOW_MS)) {
            return@withLock false
        }
        val text = buildJsonObject { put("install_id", record.installId) }.toString()
        runCatching {
            val signed = signedHeaders(record, "POST", "/v2/session/refresh", text, now.toEpochMilli(), randomHex(12))
            val (status, body) = send("POST", "$BASE/session/refresh", text, signed + ("Content-Type" to "application/json"))
            if (status in 200..299) {
                val fields = parse(body)
                save(
                    record.copy(
                        sessionId = fields.str("session_id").ifBlank { record.sessionId },
                        sessionSecret = fields.str("session_secret").ifBlank { record.sessionSecret },
                        expiresAt = fields.str("expires_at").ifBlank { record.expiresAt },
                    ),
                )
                TrackLog.d(TAG, "$appVersion: session renewed until ${record.expiresAt}")
                true
            } else {
                TrackLog.w(TAG, "$appVersion: session refresh returned HTTP $status")
                false
            }
        }.onFailure { TrackLog.w(TAG, "$appVersion: session refresh failed: ${it.message}") }.getOrDefault(false)
    }

    private suspend fun send(method: String, url: String, body: String?, headers: Map<String, String>): Pair<Int, String> =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(url)
                .apply {
                    header("Accept", "application/json")
                    header("User-Agent", userAgent())
                    headers.forEach { (k, v) -> header(k, v) }
                    when (method) {
                        "GET" -> get()
                        else -> method(
                            method,
                            (body ?: "").toRequestBody("application/json".toMediaTypeOrNull()),
                        )
                    }
                }
                .build()
            client.newCall(request).execute().use { response ->
                response.code to (response.body?.string().orEmpty())
            }
        }

    private fun parse(text: String): JsonObject = json.parseToJsonElement(text).jsonObject

    private fun JsonObject.str(name: String): String =
        this[name]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }.orEmpty()

    private fun signedHeaders(record: Record, method: String, path: String, body: String, nowMs: Long, nonce: String): Map<String, String> =
        signedHeaders(record.sessionId, record.sessionSecret, appVersion, method, path, body, nowMs, nonce)

    companion object {
        const val BASE = "https://api.zarz.moe/v2"
        /** Where the captcha page sends its grant. Never opened by the OS: the WebView catches it. */
        const val CALLBACK = "mornye://session-grant"
        private const val SCHEME = "ZARZ-HMAC-V1"
        private const val PREFIX = "X-Zarz-"
        private const val PLATFORM = "extension"
        private const val WINDOW_SECONDS = 300L
        private const val REFRESH_WINDOW_MS = 3_600_000L
        private const val CALL_TIMEOUT_MS = 30_000L
        private const val PROVIDER_RETRY_MS = 1_500L
        private const val TAG = "Raaga"
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        private val random = SecureRandom()
        private val client by lazy {
            Http.transportClient.newBuilder().callTimeout(CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS).build()
        }

        internal fun urlEncode(value: String): String =
            URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

        /** The `grant` on a captcha callback, or null when [url] is not one. */
        fun grantFrom(url: String, callback: String = CALLBACK): String? {
            if (!url.startsWith(callback)) return null
            val raw = url.substringAfter('?', "").split('&')
                .firstOrNull { it.startsWith("grant=") }
                ?.removePrefix("grant=")
                ?: return null
            return runCatching {
                URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8.name())
            }.getOrNull()?.takeIf { it.isNotBlank() }
        }

        /** Hex SHA-256, as the broker hashes ticket resources and bodies. */
        fun sha256Hex(text: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(StandardCharsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        /** Ported from Mornye's `protocol::signed_headers`; pure so it can be checked against fixed inputs. */
        fun signedHeaders(
            sessionId: String,
            sessionSecret: String,
            appVersion: String,
            method: String,
            path: String,
            body: String,
            nowMs: Long,
            nonce: String,
        ): Map<String, String> {
            val iso = Instant.ofEpochMilli(nowMs).toString()
            val timestamp = iso.substringBefore('.').removeSuffix("Z") + "." + (nowMs % 1000).toString().padStart(3, '0') + "Z"
            val hash = sha256Hex(body)
            val window = (nowMs / 1000) / WINDOW_SECONDS
            val rolling = hmac(sessionSecret, "$window:$sessionId")
            val signing = listOf(SCHEME, method, path, "", hash, timestamp, nonce, sessionId, appVersion, PLATFORM).joinToString("\n")
            return mapOf(
                "Session" to sessionId,
                "Timestamp" to timestamp,
                "Nonce" to nonce,
                "Body-SHA256" to hash,
                "Signature" to hmac(rolling, signing),
                "App-Version" to appVersion,
                "Platform" to PLATFORM,
            ).mapKeys { PREFIX + it.key }
        }

        private fun hmac(key: String, message: String): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(key.toByteArray(StandardCharsets.UTF_8), "HmacSHA256"))
            val raw = mac.doFinal(message.toByteArray(StandardCharsets.UTF_8))
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw)
        }

        private fun randomHex(bytes: Int): String =
            ByteArray(bytes).also(random::nextBytes).joinToString("") { "%02x".format(it) }
    }
}
