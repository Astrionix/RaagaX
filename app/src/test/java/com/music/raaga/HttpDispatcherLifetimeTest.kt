package com.music.raaga.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test

class HttpDispatcherLifetimeTest {

    private lateinit var server: MockWebServer

    @Before
    fun start() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun stop() = server.shutdown()

    @Test
    fun closingAKtorClientOnTheSharedTransportLeavesItUsable() = runBlocking {
        repeat(2) { server.enqueue(MockResponse().setBody("ok")) }
        val url = server.url("/").toString()

        val shortLived = HttpClient(OkHttp) { engine { preconfigured = Http.transportClient } }
        assertEquals("ok", shortLived.get(url).bodyAsText())
        shortLived.close()
        withTimeout(5_000) { shortLived.engine.coroutineContext[Job]!!.join() }

        assertFalse(Http.transportClient.dispatcher.executorService.isShutdown)
        val longLived = HttpClient(OkHttp) { engine { preconfigured = Http.client } }
        assertEquals("ok", longLived.get(url).bodyAsText())
    }
}
