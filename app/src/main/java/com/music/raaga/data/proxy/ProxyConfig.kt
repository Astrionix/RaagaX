package com.music.raaga.data.proxy

import kotlinx.serialization.Serializable
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy

@Serializable
enum class ProxyProtocol {
    HTTP,
    HTTPS,
    SOCKS5,
}

@Serializable
enum class ProxyMode {
    INHERIT,
    DIRECT,
    CUSTOM,
}

enum class ProxyValidationError {
    HOST_REQUIRED,
    HOST_INVALID,
    PORT_REQUIRED,
    PORT_INVALID,
}

@Serializable
data class ProxyConfig(
    val enabled: Boolean = false,
    val protocol: ProxyProtocol = ProxyProtocol.HTTP,
    val host: String = "",
    val port: Int = 0,
    val username: String = "",
    val password: String = "",
) {
    fun normalized(): ProxyConfig = copy(
        host = normalizeProxyHost(host),
        username = username.trim(),
    )

    fun validationError(requireConfigured: Boolean = enabled): ProxyValidationError? {
        if (!requireConfigured) return null
        if (host.isBlank()) return ProxyValidationError.HOST_REQUIRED
        if (!isValidProxyHost(host)) return ProxyValidationError.HOST_INVALID
        if (port == 0) return ProxyValidationError.PORT_REQUIRED
        if (port !in 1..65535) return ProxyValidationError.PORT_INVALID
        return null
    }

    val isConfigured: Boolean
        get() = validationError(requireConfigured = true) == null

    val isUsable: Boolean
        get() = enabled && isConfigured

    fun toJavaProxy(): Proxy {
        val type = when (protocol) {
            ProxyProtocol.HTTP, ProxyProtocol.HTTPS -> Proxy.Type.HTTP
            ProxyProtocol.SOCKS5 -> Proxy.Type.SOCKS
        }
        return Proxy(type, InetSocketAddress.createUnresolved(host, port))
    }

    override fun toString(): String =
        "ProxyConfig(enabled=$enabled, protocol=$protocol, host=$host, port=$port, " +
            "username=${if (username.isEmpty()) "" else "***"}, " +
            "password=${if (password.isEmpty()) "" else "***"})"
}

@Serializable
data class SourceProxy(
    val mode: ProxyMode = ProxyMode.INHERIT,
    val protocol: ProxyProtocol = ProxyProtocol.HTTP,
    val host: String = "",
    val port: Int = 0,
    val username: String = "",
    val password: String = "",
) {
    fun normalized(): SourceProxy = copy(
        host = normalizeProxyHost(host),
        username = username.trim(),
    )

    fun customConfig(): ProxyConfig? =
        if (mode == ProxyMode.CUSTOM) {
            ProxyConfig(
                enabled = true,
                protocol = protocol,
                host = host,
                port = port,
                username = username,
                password = password,
            ).normalized()
        } else {
            null
        }

    fun validationError(): ProxyValidationError? =
        customConfig()?.validationError(requireConfigured = true)

    override fun toString(): String =
        "SourceProxy(mode=$mode, protocol=$protocol, host=$host, port=$port, " +
            "username=${if (username.isEmpty()) "" else "***"}, " +
            "password=${if (password.isEmpty()) "" else "***"})"
}

fun normalizeProxyHost(raw: String): String {
    val trimmed = raw.trim()
    return when {
        trimmed.startsWith("[") && trimmed.endsWith("]") -> trimmed.substring(1, trimmed.length - 1)
        else -> trimmed
    }
}

fun isValidProxyHost(raw: String): Boolean {
    val host = normalizeProxyHost(raw).trimEnd('.')
    if (host.isEmpty() || host.length > 253) return false

    if (host.contains(':')) {
        return runCatching { InetAddress.getByName(host) is Inet6Address }.getOrDefault(false)
    }

    val labels = host.split('.')
    if (labels.any { label ->
            label.isEmpty() ||
                label.length > 63 ||
                !label.first().isAsciiLetterOrDigit() ||
                !label.last().isAsciiLetterOrDigit() ||
                label.any { !it.isAsciiLetterOrDigit() && it != '-' }
        }
    ) {
        return false
    }

    if (labels.all { label -> label.all(Char::isDigit) }) {
        return labels.size == 4 && labels.all { label ->
            val octet = label.toIntOrNull()
            octet != null && octet in 0..255
        }
    }
    return true
}

private fun Char.isAsciiLetterOrDigit(): Boolean =
    this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'
