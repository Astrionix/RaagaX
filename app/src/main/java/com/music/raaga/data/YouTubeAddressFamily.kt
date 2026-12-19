package com.music.raaga.data

import okhttp3.Dns
import okhttp3.Interceptor
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NoRouteToHostException
import java.util.concurrent.ConcurrentHashMap

/**
 * Whether YouTube is reached over IPv4 only, network by network.
 *
 * googlevideo ties a stream URL to the address of the `player` request that
 * minted it. That request (youtubei.googleapis.com, music.youtube.com) and the
 * media fetch (`*.googlevideo.com`) are different hosts on different
 * connections, and OkHttp's fast fallback races IPv6 against IPv4 for each
 * connection on its own. So on a dual-stack network one of them can leave over
 * IPv6 and the other over IPv4, and the URL answers 403. Every client then
 * fails the same way, and the track sits buffering while the resolver walks
 * through all of them.
 *
 * Pinning both to IPv4 takes the race away. Instead of pinning everywhere, a
 * refused link earns one more ask of the same client with YouTube pinned to
 * IPv4 on this network ([beginTrial]). If that link plays, the network is
 * remembered across launches. If it is refused too, IPv4 was not the problem,
 * and the network is left alone for [TRIAL_COOLDOWN_MS].
 *
 * Only YouTube's hosts are affected ([isYouTubeHost]); everything else the
 * shared client fetches resolves as it always did.
 */
object YouTubeAddressFamily {

    interface Store {
        fun read(): String?
        fun write(value: String)
    }

    @Volatile
    var networkKey: () -> String = { UNKNOWN_NETWORK }

    const val UNKNOWN_NETWORK = "unknown"

    @Volatile
    private var store: Store? = null

    private val ipv4Networks = LinkedHashSet<String>()
    private val trials = HashSet<String>()
    private val noHelpAt = ConcurrentHashMap<String, Long>()

    fun install(store: Store) {
        this.store = store
        val saved = runCatching { store.read() }.getOrNull().orEmpty()
            .lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        synchronized(this) { ipv4Networks.addAll(saved) }
    }

    fun ipv4Only(): Boolean {
        val key = networkKey()
        return synchronized(this) { key in ipv4Networks }
    }

    fun isYouTubeHost(host: String): Boolean {
        val h = host.lowercase()
        return YOUTUBE_DOMAINS.any { h == it || h.endsWith(".$it") }
    }

    val dns = Dns { host -> addressesFor(host, Dns.SYSTEM.lookup(host)) }

    internal fun addressesFor(host: String, all: List<InetAddress>): List<InetAddress> {
        if (!isYouTubeHost(host) || !ipv4Only()) return all
        return all.filter { it is Inet4Address }.ifEmpty { all }
    }

    val connectGuard = Interceptor { chain ->
        try {
            chain.proceed(chain.request())
        } catch (e: ConnectException) {
            onConnectFailed(chain.request().url.host)
            throw e
        } catch (e: NoRouteToHostException) {
            onConnectFailed(chain.request().url.host)
            throw e
        }
    }

    fun beginTrial(): String? {
        val key = networkKey()
        val now = MonotonicClock.nowMs()
        noHelpAt[key]?.let { if (now - it < TRIAL_COOLDOWN_MS) return null }
        synchronized(this) {
            if (key in ipv4Networks) return null
            ipv4Networks += key
            trials += key
        }
        Http.evictConnections()
        TrackLog.w(TAG, "link refused; asking again with YouTube on IPv4 only for this network (${short(key)})")
        return key
    }

    fun endTrial(key: String, played: Boolean) {
        if (played) {
            val saved = synchronized(this) {
                if (!trials.remove(key)) return
                confirmed()
            }
            persist(saved)
            TrackLog.w(TAG, "IPv4 fixed the refusal; YouTube stays on IPv4 for this network (${short(key)})")
        } else {
            synchronized(this) {
                if (!trials.remove(key)) return
                ipv4Networks -= key
            }
            noHelpAt[key] = MonotonicClock.nowMs()
            Http.evictConnections()
            TrackLog.w(TAG, "refused over IPv4 too; not the address family on this network (${short(key)})")
        }
    }

    private fun onConnectFailed(host: String) {
        if (!isYouTubeHost(host)) return
        val key = networkKey()
        val saved = synchronized(this) {
            if (key !in ipv4Networks) return
            ipv4Networks -= key
            trials -= key
            confirmed()
        }
        persist(saved)
        noHelpAt[key] = MonotonicClock.nowMs()
        TrackLog.w(TAG, "IPv4 could not connect to $host; YouTube back on either family here (${short(key)})")
    }

    private fun confirmed(): String = (ipv4Networks - trials - UNKNOWN_NETWORK).joinToString("\n")

    private fun persist(joined: String) {
        val kept = joined.lines().filter(String::isNotEmpty).takeLast(MAX_REMEMBERED)
        runCatching { store?.write(kept.joinToString("\n")) }
    }

    private fun short(key: String) = key.hashCode().toUInt().toString(16)

    internal fun reset() {
        synchronized(this) {
            ipv4Networks.clear()
            trials.clear()
        }
        noHelpAt.clear()
        networkKey = { UNKNOWN_NETWORK }
        store = null
    }

    private const val TAG = "YouTubeIPv4"
    private const val TRIAL_COOLDOWN_MS = 30 * 60 * 1000L
    private const val MAX_REMEMBERED = 16

    private val YOUTUBE_DOMAINS = listOf(
        "googlevideo.com",
        "youtube.com",
        "youtubei.googleapis.com",
        "youtube-nocookie.com",
    )
}
