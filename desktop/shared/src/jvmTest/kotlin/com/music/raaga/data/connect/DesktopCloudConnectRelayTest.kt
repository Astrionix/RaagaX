package com.music.raaga.data.connect

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.io.File
import java.nio.file.Files
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopCloudConnectRelayTest {

    @Test
    fun `desktop store seals persistent cloudSecret and relays encrypted messages across PCs`() = runBlocking {
        val tempDir = Files.createTempDirectory("raaga-desktop-connect-test").toFile()
        val storeA = ConnectStore(file = File(tempDir, "a.json"))
        val storeB = ConnectStore(file = File(tempDir, "b.json"))
        assertTrue(storeA.cloudSecret.length >= 32)
        assertEquals(storeA.cloudSecret, ConnectStore(file = File(tempDir, "a.json")).cloudSecret)

        val json = Json { ignoreUnknownKeys = true }
        val sockets = ConcurrentHashMap<String, WebSocket>()
        val metas = ConcurrentHashMap<String, kotlinx.serialization.json.JsonObject>()
        val watches = ConcurrentHashMap<String, Set<String>>()
        val codes = ConcurrentHashMap<String, String>()
        val pairSessions = ConcurrentHashMap<String, Pair<String, String>>()

        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                        private var devId: String? = null
                        override fun onMessage(webSocket: WebSocket, text: String) {
                            val obj = json.parseToJsonElement(text).jsonObject
                            when (obj["t"]?.jsonPrimitive?.content) {
                                "register" -> {
                                    val id = obj["deviceId"]!!.jsonPrimitive.content
                                    devId = id
                                    sockets[id] = webSocket
                                    metas[id] = buildJsonObject {
                                        put("id", id)
                                        put("name", obj["name"]!!.jsonPrimitive.content)
                                        put("platform", obj["platform"]!!.jsonPrimitive.content)
                                        put("form", obj["form"]!!.jsonPrimitive.content)
                                    }
                                    watches[id] = obj["watch"]?.jsonArray?.map { it.jsonPrimitive.content }?.toSet().orEmpty()
                                    webSocket.send(
                                        buildJsonObject {
                                            put("t", "registered")
                                            put("deviceId", id)
                                            put("onlinePeers", buildJsonArray {})
                                        }.toString(),
                                    )
                                }
                                "watch" -> {
                                    val id = devId ?: return
                                    watches[id] = obj["peers"]?.jsonArray?.map { it.jsonPrimitive.content }?.toSet().orEmpty()
                                }
                                "genCode" -> {
                                    val id = devId ?: return
                                    codes["112233"] = id
                                    webSocket.send("""{"t":"pairCode","code":"112233","expiresInSec":180}""")
                                }
                                "claimCode" -> {
                                    val claimant = devId ?: return
                                    val owner = codes.remove(obj["code"]!!.jsonPrimitive.content) ?: return
                                    val pid = "p1"
                                    pairSessions[pid] = owner to claimant
                                    sockets[owner]?.send(
                                        buildJsonObject {
                                            put("t", "pairPeer")
                                            put("pairId", pid)
                                            put("peer", metas[claimant]!!)
                                        }.toString(),
                                    )
                                    webSocket.send(
                                        buildJsonObject {
                                            put("t", "pairMatched")
                                            put("pairId", pid)
                                            put("peer", metas[owner]!!)
                                        }.toString(),
                                    )
                                }
                                "relay" -> {
                                    val from = devId ?: return
                                    val to = obj["to"]!!.jsonPrimitive.content
                                    val pid = obj["pairId"]?.jsonPrimitive?.content
                                    sockets[to]?.send(
                                        buildJsonObject {
                                            put("t", "relay")
                                            put("from", from)
                                            if (pid != null) put("pairId", pid)
                                            put("kind", obj["kind"]!!.jsonPrimitive.content)
                                            put("data", obj["data"]!!.jsonPrimitive.content)
                                        }.toString(),
                                    )
                                }
                            }
                        }
                    })
                }
            }
        }
        server.start()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val url = server.url("/").toString().trimEnd('/')
            val readyA = CompletableDeferred<Unit>()
            val readyB = CompletableDeferred<Unit>()
            val receivedCtrl = CompletableDeferred<Control>()

            val pcA = CloudConnectRelay(
                scope = scope,
                ownProvider = { CloudConnectRelay.OwnInfo(storeA.deviceId, "Work Laptop", "windows", "laptop", "2.1.7") },
                secretProvider = { storeA.cloudSecret },
                watchProvider = { storeA.paired().map { it.id } },
                keyLookup = { id -> storeA.find(id)?.let { Base64.getDecoder().decode(it.key) } },
                onSavePaired = { storeA.remember(it) },
                onPeerForgotUs = { storeA.forget(it) },
                onIncomingPairConfirm = { _, _ -> true },
                onOutgoingPairingChange = {},
                onPeerReady = { readyA.complete(Unit) },
                onPeerClosed = {},
                onPeerMessage = { _, msg -> if (msg is Control) receivedCtrl.complete(msg) },
            ).apply { setServerUrl(url) }

            val pcB = CloudConnectRelay(
                scope = scope,
                ownProvider = { CloudConnectRelay.OwnInfo(storeB.deviceId, "Home Desktop", "linux", "desktop", "2.1.7") },
                secretProvider = { storeB.cloudSecret },
                watchProvider = { storeB.paired().map { it.id } },
                keyLookup = { id -> storeB.find(id)?.let { Base64.getDecoder().decode(it.key) } },
                onSavePaired = { storeB.remember(it) },
                onPeerForgotUs = { storeB.forget(it) },
                onIncomingPairConfirm = { _, _ -> false },
                onOutgoingPairingChange = {},
                onPeerReady = { readyB.complete(Unit) },
                onPeerClosed = {},
                onPeerMessage = { _, _ -> },
            ).apply { setServerUrl(url) }

            pcA.start()
            pcB.start()
            withTimeout(5_000L) {
                while (!pcA.cloudConnected.value || !pcB.cloudConnected.value) delay(20)
            }
            pcA.requestPairCode()
            val code = withTimeout(5_000L) {
                while (pcA.pairCode.value == null) delay(20)
                pcA.pairCode.value!!
            }
            pcB.claimPairCode(code)
            withTimeout(8_000L) {
                readyA.await()
                readyB.await()
            }
            assertTrue(pcB.send(storeA.deviceId, Control("play")))
            assertEquals("play", withTimeout(5_000L) { receivedCtrl.await() }.action)

            pcA.stop()
            pcB.stop()
        } finally {
            scope.cancel()
            runCatching { server.shutdown() }
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `desktop requestPairCode queues while connecting and completes once registered`() = runBlocking {
        val tempDir = Files.createTempDirectory("raaga-desktop-queue-test").toFile()
        val store = ConnectStore(file = File(tempDir, "q.json"))
        val json = Json { ignoreUnknownKeys = true }
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                        override fun onMessage(webSocket: WebSocket, text: String) {
                            val obj = json.parseToJsonElement(text).jsonObject
                            when (obj["t"]?.jsonPrimitive?.content) {
                                "register" -> webSocket.send(
                                    """{"t":"registered","deviceId":"${obj["deviceId"]!!.jsonPrimitive.content}","onlinePeers":[]}""",
                                )
                                "genCode" -> webSocket.send("""{"t":"pairCode","code":"998877","expiresInSec":180}""")
                            }
                        }
                    })
                }
            }
        }
        server.start()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val url = server.url("/").toString().trimEnd('/')
            val relay = CloudConnectRelay(
                scope = scope,
                ownProvider = { CloudConnectRelay.OwnInfo(store.deviceId, "Work Laptop", "windows", "laptop", "2.1.7") },
                secretProvider = { store.cloudSecret },
                watchProvider = { emptyList() },
                keyLookup = { null },
                onSavePaired = {},
                onPeerForgotUs = {},
                onIncomingPairConfirm = { _, _ -> false },
                onOutgoingPairingChange = {},
                onPeerReady = {},
                onPeerClosed = {},
                onPeerMessage = { _, _ -> },
            ).apply { setServerUrl(url) }

            relay.requestPairCode()
            val code = withTimeout(5_000L) {
                while (relay.pairCode.value == null) delay(20)
                relay.pairCode.value!!
            }
            assertEquals("998877", code)
            relay.stop()
        } finally {
            scope.cancel()
            runCatching { server.shutdown() }
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `desktop relay fails over to backup URL and protocol helpers parse QR and controller ownership`() = runBlocking {
        assertTrue(shouldYieldToController("mobile_b", "desktop_1"))
        assertFalse(shouldYieldToController("desktop_1", "desktop_1"))
        assertEquals("445566", parseCloudPairCodeInput("raaga://connect?code=445566"))
        assertEquals("raaga://connect?code=445566", formatCloudPairQr("445-566"))

        val tempDir = Files.createTempDirectory("raaga-desktop-failover-test").toFile()
        val store = ConnectStore(file = File(tempDir, "failover.json"))
        val json = Json { ignoreUnknownKeys = true }
        val dead = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    MockResponse().setResponseCode(502)
            }
        }
        val alive = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                        override fun onMessage(webSocket: WebSocket, text: String) {
                            val obj = json.parseToJsonElement(text).jsonObject
                            if (obj["t"]?.jsonPrimitive?.content == "register") {
                                webSocket.send(
                                    """{"t":"registered","deviceId":"${obj["deviceId"]!!.jsonPrimitive.content}","onlinePeers":[]}""",
                                )
                            }
                        }
                    })
            }
        }
        dead.start()
        alive.start()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val deadUrl = dead.url("/").toString().trimEnd('/')
            val aliveUrl = alive.url("/").toString().trimEnd('/')
            val relay = CloudConnectRelay(
                scope = scope,
                ownProvider = { CloudConnectRelay.OwnInfo(store.deviceId, "Work Laptop", "windows", "laptop", "2.1.7") },
                secretProvider = { store.cloudSecret },
                watchProvider = { emptyList() },
                keyLookup = { null },
                onSavePaired = {},
                onPeerForgotUs = {},
                onIncomingPairConfirm = { _, _ -> false },
                onOutgoingPairingChange = {},
                onPeerReady = {},
                onPeerClosed = {},
                onPeerMessage = { _, _ -> },
            ).apply { setServerUrls(listOf(deadUrl, aliveUrl)) }

            relay.start()
            withTimeout(6_000L) {
                while (!relay.cloudConnected.value) delay(25)
            }
            assertEquals(aliveUrl, relay.activeServerUrl.value)
            relay.stop()
        } finally {
            scope.cancel()
            runCatching { dead.shutdown() }
            runCatching { alive.shutdown() }
            tempDir.deleteRecursively()
        }
    }
}
