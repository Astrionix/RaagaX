package com.music.raaga.data.connect

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Raaga Connect v1 wire protocol (LAN-only encrypted WebSocket).
 *
 * The phone listens on [DEFAULT_PORT] at [PATH] (advertised over mDNS as [SERVICE_TYPE])
 * and Desktop / Web clients dial in, avoiding inbound desktop firewall prompts on hotspots
 * and USB tethers.
 *
 * ## Handshake (cleartext JSON text frames)
 * 1. dialler -> [Hello]; listener -> [Hello] with [Hello.known].
 * 2. Paired dialler sends sealed [Ready]; listener verifies and replies sealed [Ready].
 * 3. Unpaired dialler sends [PairOffer] (P-256 public key); listener replies [PairOffer]
 *    and shows [ConnectCrypto.pairingCode]. After user accepts on the phone, listener sends
 *    sealed [Ready], dialler saves the key and replies sealed [Ready].
 *
 * ## Session (binary frames sealed with [ConnectCrypto.Channel])
 * Whichever side is currently playing publishes [State] and [Queue]. The other mirrors
 * UI state and sends [Control]. [Load] transfers ownership; [Release] takes it back.
 */
object ConnectProtocol {
    const val VERSION = 1
    const val SERVICE_TYPE = "_raaga._tcp"
    const val DEFAULT_PORT = 47232
    const val PATH = "/connect"

    const val CLOUD_DEFAULT_SERVER = "https://raaga.astrionix.online"
    const val CLOUD_WS_PATH = "/ws/connect"

    /** Queue window sent ahead of the playing track. */
    const val QUEUE_AHEAD = 150
    /** Queue window sent behind the playing track. */
    const val QUEUE_BEHIND = 20

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        classDiscriminator = "t"
    }
}

private val PORTABLE_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")

/** Only standard 11-character YouTube video IDs are portable across devices. */
fun isPortableTrackId(id: String): Boolean = PORTABLE_ID_REGEX.matches(id)

fun shouldYieldToController(controlledBy: String?, ownDeviceId: String): Boolean =
    !controlledBy.isNullOrBlank() && controlledBy != ownDeviceId

fun formatCloudPairQr(code: String): String =
    "raaga://connect?code=${code.filter { it.isDigit() }}"

fun parseCloudPairCodeInput(raw: String): String? {
    val trimmed = raw.trim()
    val candidate = if (trimmed.startsWith("raaga://", ignoreCase = true) || trimmed.contains("code=")) {
        val after = trimmed.substringAfter("code=", "")
        after.substringBefore('&').filter { it.isDigit() }
    } else {
        trimmed.filter { it.isDigit() }
    }
    return candidate.takeIf { it.length == 6 }
}

fun resolveCloudServerUrls(
    primaryRaw: String?,
    backupRawCsv: String? = null,
    includeDefaultFallback: Boolean = primaryRaw.isNullOrBlank(),
): List<String> {
    val urls = LinkedHashSet<String>()
    fun addNormalized(raw: String?) {
        val cleaned = raw?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() } ?: return
        val normalized = when {
            cleaned.startsWith("https://", ignoreCase = true) ||
                cleaned.startsWith("http://", ignoreCase = true) ||
                cleaned.startsWith("wss://", ignoreCase = true) ||
                cleaned.startsWith("ws://", ignoreCase = true) -> cleaned
            else -> "https://$cleaned"
        }
        urls.add(normalized)
    }
    addNormalized(primaryRaw)
    backupRawCsv?.split(',')?.forEach(::addNormalized)
    if (includeDefaultFallback || urls.isEmpty()) {
        addNormalized(ConnectProtocol.CLOUD_DEFAULT_SERVER)
    }
    return urls.toList()
}

@Serializable
enum class ConnectDeviceType {
    PHONE,
    DESKTOP,
    SPEAKER,
}

@Serializable
data class PairedDevice(
    val id: String,
    val name: String,
    val platform: String,
    val form: String,
    /** Base64-encoded 32-byte pairing key from [ConnectCrypto.pairingKey]. */
    val key: String,
    val pairedAt: Long,
    /** Last known IP/hostname (hint only; never relied upon for identity). */
    val host: String? = null,
    val port: Int? = null,
)

enum class OutgoingPairingStatus {
    CONNECTING,
    WAITING,
    PAIRED,
    DECLINED,
    FAILED,
}

data class OutgoingPairing(
    val deviceId: String,
    val name: String,
    val code: String? = null,
    val status: OutgoingPairingStatus,
    val message: String? = null,
)

/** Incoming pairing confirmation request shown on the phone. */
data class PairingRequest(
    val name: String,
    val platform: String,
    val form: String,
    val code: String,
)

/** Live peer snapshot exposed to Android and Desktop UI. */
data class ConnectPeer(
    val id: String,
    val name: String,
    val platform: String,
    val form: String,
    val paired: Boolean = true,
    val connected: Boolean = true,
    val viaCloud: Boolean = false,
    val state: State? = null,
    /** Monotonic timestamp (ms) when [state] arrived, used to extrapolate playhead. */
    val stateAt: Long = 0L,
    val queue: Queue? = null,
    val addons: List<ConnectAddon>? = null,
    val host: String? = null,
    val port: Int? = null,
) {
    val type: ConnectDeviceType
        get() = when (form.lowercase()) {
            "phone", "tablet" -> ConnectDeviceType.PHONE
            "speaker" -> ConnectDeviceType.SPEAKER
            else -> ConnectDeviceType.DESKTOP
        }

    fun positionNow(nowMonotonicMs: Long): Long {
        val s = state ?: return 0L
        if (!s.playing || s.buffering) return s.positionMs
        val ran = ((nowMonotonicMs - stateAt).coerceAtLeast(0L) * s.rate).toLong()
        val pos = s.positionMs + ran
        return if (s.durationMs > 0L) pos.coerceAtMost(s.durationMs) else pos
    }
}

@Serializable
sealed interface ConnectMessage

@Serializable
@SerialName("hello")
data class Hello(
    val v: Int = ConnectProtocol.VERSION,
    val id: String,
    val name: String,
    /** android, windows, macos, linux, web. */
    val platform: String,
    /** phone, tablet, laptop, desktop, browser. */
    val form: String,
    val app: String = "",
    /** Base64 [ConnectCrypto.NONCE_BYTES]-byte nonce. */
    val nonce: String,
    /** Listener only: whether it holds a pairing key for the dialler. */
    val known: Boolean? = null,
) : ConnectMessage

@Serializable
@SerialName("pair")
data class PairOffer(
    /** Base64 X9.62 uncompressed P-256 public key (65 bytes). */
    val pub: String,
) : ConnectMessage

@Serializable
@SerialName("ready")
data class Ready(val name: String? = null) : ConnectMessage

@Serializable
@SerialName("error")
data class ConnectError(
    /** declined, busy, version, unplayable, unpaired. */
    val code: String,
    val message: String? = null,
) : ConnectMessage

@Serializable
@SerialName("ping")
data class Ping(val at: Long) : ConnectMessage

@Serializable
@SerialName("pong")
data class Pong(val at: Long) : ConnectMessage

@Serializable
data class ConnectTrack(
    val id: String,
    val title: String,
    val artist: String = "",
    val artistId: String? = null,
    val album: String? = null,
    val albumId: String? = null,
    val durationMs: Long? = null,
    val thumbnail: String? = null,
    val explicit: Boolean = false,
    val video: Boolean = false,
)

@Serializable
@SerialName("state")
data class State(
    /** True when something is loaded and this device is the active speaker. */
    val active: Boolean,
    val playing: Boolean,
    val buffering: Boolean = false,
    val ended: Boolean = false,
    val track: ConnectTrack? = null,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    /** 0..1. */
    val volume: Float = 1f,
    /** off, all, one. */
    val repeat: String = "off",
    val shuffle: Boolean = false,
    val rate: Float = 1f,
    /** Device ID of the controller that sent the current active load, if any. */
    val controlledBy: String? = null,
) : ConnectMessage

@Serializable
@SerialName("queue")
data class Queue(
    val tracks: List<ConnectTrack>,
    val index: Int,
) : ConnectMessage

@Serializable
@SerialName("load")
data class Load(
    val tracks: List<ConnectTrack>,
    val index: Int,
    val positionMs: Long,
    val playing: Boolean,
    val repeat: String = "off",
    val shuffle: Boolean = false,
) : ConnectMessage

@Serializable
@SerialName("control")
data class Control(
    /** play, pause, seek, next, previous, jump, volume, repeat, shuffle, stop, autoplay. */
    val action: String,
    val positionMs: Long? = null,
    val id: String? = null,
    val index: Int? = null,
    val volume: Float? = null,
    val repeat: String? = null,
    val shuffle: Boolean? = null,
    val autoplay: Boolean? = null,
) : ConnectMessage

@Serializable
@SerialName("release")
data class Release(val stop: Boolean = true) : ConnectMessage

@Serializable
@SerialName("device")
data class DeviceInfo(val name: String) : ConnectMessage

@Serializable
@SerialName("addonsRequest")
data object AddonsRequest : ConnectMessage

@Serializable
data class ConnectAddon(
    /** Base URL (may include user token): sent only inside encrypted session. */
    val url: String,
    val name: String,
    /** addon or module (module runs only on phone). */
    val kind: String = "addon",
)

@Serializable
@SerialName("addons")
data class Addons(val addons: List<ConnectAddon>) : ConnectMessage

@Serializable
@SerialName("favorite")
data class Favorite(val id: String, val liked: Boolean) : ConnectMessage

@Serializable
@SerialName("lyricsRequest")
data class LyricsRequest(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val album: String? = null,
) : ConnectMessage

@Serializable
@SerialName("lyrics")
data class LyricsAnswer(
    val id: String,
    val found: Boolean,
    val source: String? = null,
    val label: String? = null,
    val lines: List<WireLyricLine> = emptyList(),
) : ConnectMessage

@Serializable
data class WireSyllable(val startMs: Long, val endMs: Long, val startChar: Int, val endChar: Int)

@Serializable
data class WireLyricWord(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val syllables: List<WireSyllable> = emptyList(),
)

@Serializable
data class WireLyricLine(
    val timeMs: Long,
    val text: String,
    val words: List<WireLyricWord> = emptyList(),
    val sungUntilMs: Long? = null,
    val background: WireLyricLine? = null,
    val alignment: String = "start",
)

object ConnectRepeat {
    const val OFF = 0
    const val ONE = 1
    const val ALL = 2

    fun fromMode(mode: Int): String = when (mode) {
        ALL -> "all"
        ONE -> "one"
        else -> "off"
    }

    fun toMode(mode: String?): Int = when (mode) {
        "all" -> ALL
        "one" -> ONE
        else -> OFF
    }
}

fun parseConnectDurationMs(text: String?): Long? {
    if (text.isNullOrBlank()) return null
    val parts = text.trim().split(':').map { it.toLongOrNull() ?: return null }
    if (parts.isEmpty() || parts.size > 3) return null
    return parts.fold(0L) { acc, n -> acc * 60 + n } * 1000L
}

fun formatConnectDuration(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val h = total / 3600L
    val m = (total % 3600L) / 60L
    val s = total % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
