package com.music.raaga.data.innertube

import com.music.raaga.data.TrackLog
import okhttp3.Interceptor
import okio.Buffer

/**
 * Peeks the head of each YouTube `/player` response and logs non-OK
 * `playabilityStatus` and reason against the requested videoId.
 */
internal object PlayabilityLog {

    val interceptor = Interceptor { chain ->
        val request = chain.request()
        val response = chain.proceed(request)
        if (request.url.encodedPath.endsWith("/player") && response.isSuccessful) {
            runCatching {
                val sent = request.body?.takeIf { !it.isOneShot() && it.contentLength() in 0..MAX_REQUEST_BYTES }
                    ?.let { body -> Buffer().also(body::writeTo).readUtf8() }
                    .orEmpty()
                describe(sent, response.peekBody(PEEK_BYTES).string())?.let { (videoId, line) ->
                    if (videoId != null) TrackLog.w(TAG, line, about = videoId) else TrackLog.w(TAG, line)
                }
            }
        }
        response
    }

    internal fun describe(requestJson: String, responseHead: String): Pair<String?, String>? {
        val status = STATUS.find(responseHead) ?: return null
        val (state, reason) = status.destructured
        if (state == "OK") return null
        val client = CLIENT_NAME.find(requestJson)?.groupValues?.get(1) ?: "?"
        val videoId = VIDEO_ID.find(requestJson)?.groupValues?.get(1)
        val why = reason.takeIf { it.isNotEmpty() }?.let { " — ${unescape(it)}" }.orEmpty()
        return videoId to "player $client: $state$why"
    }

    private fun unescape(text: String): String =
        UNICODE_ESCAPE.replace(text) { it.groupValues[1].toInt(16).toChar().toString() }
            .replace("\\\"", "\"")
            .replace("\\n", " ")
            .replace("\\\\", "\\")

    private const val TAG = "Playability"
    private const val PEEK_BYTES = 64L * 1024
    private const val MAX_REQUEST_BYTES = 64L * 1024

    private val STATUS =
        Regex(""""playabilityStatus"\s*:\s*\{\s*"status"\s*:\s*"([A-Z_]+)"(?:\s*,\s*"reason"\s*:\s*"((?:[^"\\]|\\.)*)")?""")
    private val CLIENT_NAME = Regex(""""clientName"\s*:\s*"([A-Z0-9_]+)"""")
    private val VIDEO_ID = Regex(""""videoId"\s*:\s*"([A-Za-z0-9_-]{11})"""")
    private val UNICODE_ESCAPE = Regex("""\\u([0-9a-fA-F]{4})""")
}
