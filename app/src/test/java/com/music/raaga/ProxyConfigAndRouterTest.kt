package com.music.raaga.data.proxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Proxy
import java.net.URI

class ProxyConfigAndRouterTest {

    @Test
    fun validatesHostsAndPorts() {
        assertTrue(isValidProxyHost("proxy.example.com"))
        assertTrue(isValidProxyHost("127.0.0.1"))
        assertTrue(isValidProxyHost("[::1]"))
        assertFalse(isValidProxyHost("999.999.999.999"))
        assertNull(ProxyConfig(enabled = true, host = "127.0.0.1", port = 8080).validationError())
        assertEquals(
            ProxyValidationError.PORT_INVALID,
            ProxyConfig(enabled = true, host = "127.0.0.1", port = 70000).validationError(),
        )
    }

    @Test
    fun routerAppliesSourceOverrideAndRemembersStreamHost() {
        ProxyRouter.setGlobal(ProxyConfig(enabled = false))
        ProxyRouter.setSourceRoutes(
            listOf(
                SourceRoute(
                    sourceId = "s1",
                    host = "addon.example.com",
                    mode = ProxyMode.CUSTOM,
                    config = ProxyConfig(enabled = true, protocol = ProxyProtocol.HTTP, host = "10.0.0.2", port = 8888),
                ),
            ),
        )
        assertEquals(Proxy.Type.HTTP, ProxyRouter.proxyFor(URI("https://addon.example.com/search")).type())
        ProxyRouter.rememberStreamHost("s1", "https://cdn.example.net/audio.flac")
        assertEquals(Proxy.Type.HTTP, ProxyRouter.proxyFor(URI("https://cdn.example.net/audio.flac")).type())
        assertEquals(Proxy.NO_PROXY, ProxyRouter.proxyFor(URI("https://other.example.org/")))
        ProxyRouter.setSourceRoutes(emptyList())
    }

    @Test(expected = ProxyConfigurationException::class)
    fun invalidEnabledGlobalProxyFailsClosed() {
        ProxyRouter.setSourceRoutes(emptyList())
        ProxyRouter.setGlobal(ProxyConfig(enabled = true, host = "", port = 0))
        try {
            ProxyRouter.proxyFor(URI("https://example.com/"))
        } finally {
            ProxyRouter.setGlobal(ProxyConfig(enabled = false))
        }
    }
}
