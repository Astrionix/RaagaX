package com.music.raaga.data.proxy

import com.music.raaga.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Authenticator
import okhttp3.ConnectionPool
import okhttp3.Credentials
import okhttp3.Interceptor
import okhttp3.Request
import java.io.IOException
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.TimeUnit
import java.net.Authenticator as JavaAuthenticator

class ProxyConfigurationException(message: String) : java.net.ProtocolException(message)

data class SourceRoute(
    val sourceId: String,
    val host: String,
    val mode: ProxyMode,
    val config: ProxyConfig,
)

/**
 * App-wide and per-source fail-closed proxy router installed on [Http].
 */
object ProxyRouter {

    private data class Route(val mode: ProxyMode, val config: ProxyConfig)

    @Volatile
    private var global: ProxyConfig = ProxyConfig()

    private val lock = Any()
    private val bySource = HashMap<String, Route>()
    private val baseByHost = HashMap<String, Route>()
    private val byHost = HashMap<String, Route>()

    @Volatile
    private var temporaryAuth: ProxyConfig? = null

    private val scopedSource = ThreadLocal<String?>()

    fun <T> withSource(sourceId: String, block: () -> T): T {
        val previous = scopedSource.get()
        scopedSource.set(sourceId)
        return try {
            block()
        } finally {
            if (previous == null) scopedSource.remove() else scopedSource.set(previous)
        }
    }

    private val failClosed: Proxy =
        Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved("proxy-misconfigured.invalid", 9))

    val selector: ProxySelector = object : ProxySelector() {
        override fun select(uri: URI?): List<Proxy> = listOf(
            if (uri == null) {
                Proxy.NO_PROXY
            } else {
                try {
                    proxyFor(uri)
                } catch (_: ProxyConfigurationException) {
                    failClosed
                }
            },
        )

        override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) = Unit
    }

    val failClosedInterceptor: Interceptor = Interceptor { chain ->
        proxyFor(chain.request().url.toUri())
        chain.proceed(chain.request())
    }

    val proxyAuthenticator: Authenticator = Authenticator { route, response ->
        if (response.request.header("Proxy-Authorization") != null) return@Authenticator null
        val proxy = route?.proxy ?: return@Authenticator null
        val config = configFor(proxy, response.request.url.host) ?: return@Authenticator null
        if (config.username.isEmpty()) return@Authenticator null
        response.request.newBuilder()
            .header("Proxy-Authorization", Credentials.basic(config.username, config.password))
            .build()
    }

    fun setGlobal(config: ProxyConfig): Boolean {
        val normalized = config.normalized()
        if (global == normalized) return false
        global = normalized
        installSocksAuthenticatorIfNeeded()
        return true
    }

    fun setSourceRoutes(routes: List<SourceRoute>): Boolean {
        val usable = routes.filter { it.host.isNotBlank() }
        val nextBySource = usable.associate { route ->
            route.sourceId to Route(route.mode, route.config.normalized())
        }
        val nextByHost = usable.associate { route ->
            normalizeProxyHost(route.host).lowercase() to Route(route.mode, route.config.normalized())
        }
        synchronized(lock) {
            if (bySource == nextBySource && baseByHost == nextByHost) return false
            bySource.clear()
            bySource.putAll(nextBySource)
            baseByHost.clear()
            baseByHost.putAll(nextByHost)
            byHost.clear()
            byHost.putAll(nextByHost)
        }
        installSocksAuthenticatorIfNeeded()
        return true
    }

    fun rememberStreamHost(sourceId: String, url: String) {
        val host = hostOf(url) ?: return
        synchronized(lock) {
            val route = bySource[sourceId] ?: return
            byHost[host] = route
        }
    }

    fun hostOf(url: String): String? {
        val parsed = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        val host = parsed.host ?: return null
        if (host.isBlank()) return null
        return normalizeProxyHost(host).lowercase()
    }

    fun proxyFor(uri: URI): Proxy {
        if (uri.scheme != "http" && uri.scheme != "https") return Proxy.NO_PROXY
        val host = uri.host?.let { normalizeProxyHost(it).lowercase() } ?: return Proxy.NO_PROXY
        val route = synchronized(lock) { byHost[host] }
            ?: scopedSource.get()?.let { sourceId -> synchronized(lock) { bySource[sourceId] } }
            ?: return global.proxyOrThrow()
        return when (route.mode) {
            ProxyMode.DIRECT -> Proxy.NO_PROXY
            ProxyMode.CUSTOM -> {
                if (!route.config.enabled) throw ProxyConfigurationException("Custom proxy is disabled")
                route.config.proxyOrThrow()
            }
            ProxyMode.INHERIT -> global.proxyOrThrow()
        }
    }

    private val socksAuthenticator = object : JavaAuthenticator() {
        override fun getPasswordAuthentication(): PasswordAuthentication? {
            val config = socksConfigFor(requestingHost, requestingPort) ?: return null
            if (config.username.isEmpty()) return null
            return PasswordAuthentication(config.username, config.password.toCharArray())
        }
    }

    @Volatile
    private var socksAuthenticatorInstalled = false

    private fun installSocksAuthenticatorIfNeeded() {
        if (socksAuthenticatorInstalled) return
        if (!hasSocksAuth()) return
        JavaAuthenticator.setDefault(socksAuthenticator)
        socksAuthenticatorInstalled = true
    }

    private fun hasSocksAuth(): Boolean {
        if (listOfNotNull(global, temporaryAuth).any { it.needsSocksAuth() }) return true
        synchronized(lock) {
            return bySource.values.any { it.mode == ProxyMode.CUSTOM && it.config.needsSocksAuth() }
        }
    }

    private fun ProxyConfig.needsSocksAuth(): Boolean =
        enabled && protocol == ProxyProtocol.SOCKS5 && username.isNotEmpty()

    private fun socksConfigFor(host: String?, port: Int): ProxyConfig? {
        val candidates = allAuthConfigs().filter {
            it.enabled && it.protocol == ProxyProtocol.SOCKS5 && it.port == port && it.username.isNotEmpty()
        }
        if (candidates.isEmpty()) return null
        val wanted = host?.let { normalizeProxyHost(it).lowercase() } ?: return null
        return candidates.firstOrNull { normalizeProxyHost(it.host).lowercase() == wanted }
    }

    private fun configFor(proxy: Proxy, requestHost: String? = null): ProxyConfig? {
        val address = proxy.address() as? InetSocketAddress ?: return null
        val host = normalizeProxyHost(address.hostString).lowercase()
        val port = address.port
        temporaryAuth?.let { if (it.matches(host, port)) return it }
        if (requestHost != null) {
            val route = synchronized(lock) { byHost[normalizeProxyHost(requestHost).lowercase()] }
            if (route?.mode == ProxyMode.CUSTOM && route.config.matches(host, port)) return route.config
        }
        val scoped = scopedSource.get()?.let { sourceId -> synchronized(lock) { bySource[sourceId] } }
        if (scoped?.mode == ProxyMode.CUSTOM && scoped.config.matches(host, port)) return scoped.config
        if (global.matches(host, port)) return global
        synchronized(lock) {
            return bySource.values.asSequence().map { it.config }.firstOrNull { it.matches(host, port) }
        }
    }

    private fun ProxyConfig.matches(host: String, port: Int): Boolean =
        enabled && this.port == port && normalizeProxyHost(this.host).lowercase() == host

    private fun allAuthConfigs(): List<ProxyConfig> {
        val routes = synchronized(lock) { bySource.values.map { it.config } }
        return listOfNotNull(global, temporaryAuth) + routes
    }

    private fun ProxyConfig.proxyOrThrow(): Proxy {
        if (!enabled) return Proxy.NO_PROXY
        val error = validationError(requireConfigured = true)
        if (error != null) throw ProxyConfigurationException("Proxy is enabled but invalid: $error")
        return toJavaProxy()
    }

    internal fun setTemporaryAuth(config: ProxyConfig?) {
        temporaryAuth = config?.normalized()
        installSocksAuthenticatorIfNeeded()
    }
}

object ProxyTester {
    const val DEFAULT_TEST_URL = "https://www.gstatic.com/generate_204"

    suspend fun test(config: ProxyConfig?, targetUrl: String = DEFAULT_TEST_URL): Result<Unit> =
        withContext(Dispatchers.IO) {
            val normalized = config?.normalized()
            val active = normalized?.takeIf { it.enabled }
            if (active != null) {
                val error = active.validationError(requireConfigured = true)
                if (error != null) return@withContext Result.failure(IllegalArgumentException(error.name))
            }

            val client = Http.transportClient.newBuilder()
                .apply { interceptors().remove(ProxyRouter.failClosedInterceptor) }
                .connectionPool(ConnectionPool())
                .proxy(active?.toJavaProxy() ?: Proxy.NO_PROXY)
                .proxyAuthenticator { _, response ->
                    if (active == null || active.username.isEmpty() || response.request.header("Proxy-Authorization") != null) {
                        null
                    } else {
                        response.request.newBuilder()
                            .header("Proxy-Authorization", Credentials.basic(active.username, active.password))
                            .build()
                    }
                }
                .callTimeout(20, TimeUnit.SECONDS)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .build()

            ProxyRouter.setTemporaryAuth(active)
            try {
                client.newCall(Request.Builder().url(targetUrl).head().build()).execute().use { response ->
                    if (response.code == 407) {
                        Result.failure(IOException("Proxy authentication failed"))
                    } else {
                        Result.success(Unit)
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                ProxyRouter.setTemporaryAuth(null)
                client.connectionPool.evictAll()
            }
        }
}
