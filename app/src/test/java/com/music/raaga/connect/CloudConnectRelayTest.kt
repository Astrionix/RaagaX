package com.music.raaga.connect

import com.music.raaga.data.connect.CloudConnectRelay
import com.music.raaga.data.connect.ConnectCrypto
import com.music.raaga.data.connect.ConnectError
import com.music.raaga.data.connect.ConnectMessage
import com.music.raaga.data.connect.ConnectTrack
import com.music.raaga.data.connect.Control
import com.music.raaga.data.connect.Load
import com.music.raaga.data.connect.OutgoingPairingStatus
import com.music.raaga.data.connect.PairedDevice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

class CloudConnectRelayTest {

    private class FakeCloudServer {
        private val json = Json { ignoreUnknownKeys = true }
        val sockets = ConcurrentHashMap<String, WebSocket>()
        val metas = ConcurrentHashMap<String, JsonObject>()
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
                                    val watchSet = obj["watch"]?.jsonArray?.map { it.jsonPrimitive.content }?.toSet().orEmpty()
                                    watches[id] = watchSet
                                    val mutual = buildJsonArray {
                                        watchSet.forEach { other ->
                                            if (sockets.containsKey(other) && watches[other]?.contains(id) == true) {
                                                metas[other]?.let { add(it) }
                                            }
                                        }
                                    }
                                    webSocket.send(
                                        buildJsonObject {
                                            put("t", "registered")
                                            put("deviceId", id)
                                            put("onlinePeers", mutual)
                                        }.toString(),
                                    )
                                    mutual.forEach { peer ->
                                        val otherId = peer.jsonObject["id"]!!.jsonPrimitive.content
                                        sockets[otherId]?.send(
                                            buildJsonObject {
                                                put("t", "peerOnline")
                                                put("peer", metas[id]!!)
                                            }.toString(),
                                        )
                                    }
                                }
                                "watch" -> {
                                    val id = devId ?: return
                                    val watchSet = obj["peers"]?.jsonArray?.map { it.jsonPrimitive.content }?.toSet().orEmpty()
                                    watches[id] = watchSet
                                    val mutual = buildJsonArray {
                                        watchSet.forEach { other ->
                                            if (sockets.containsKey(other) && watches[other]?.contains(id) == true) {
                                                metas[other]?.let { add(it) }
                                                sockets[other]?.send(
                                                    buildJsonObject {
                                                        put("t", "peerOnline")
                                                        put("peer", metas[id]!!)
                                                    }.toString(),
                                                )
                                            }
                                        }
                                    }
                                    webSocket.send(
                                        buildJsonObject {
                                            put("t", "peers")
                                            put("onlinePeers", mutual)
                                        }.toString(),
                                    )
                                }
                                "genCode" -> {
                                    val id = devId ?: return
                                    val code = "654321"
                                    codes[code] = id
                                    webSocket.send(
                                        buildJsonObject {
                                            put("t", "pairCode")
                                            put("code", code)
                                            put("expiresInSec", 180)
                                        }.toString(),
                                    )
                                }
                                "claimCode" -> {
                                    val claimant = devId ?: return
                                    val code = obj["code"]!!.jsonPrimitive.content
                                    val owner = codes.remove(code) ?: return
                                    val pairId = "pair-123"
                                    pairSessions[pairId] = owner to claimant
                                    sockets[owner]?.send(
                                        buildJsonObject {
                                            put("t", "pairPeer")
                                            put("pairId", pairId)
                                            put("peer", metas[claimant]!!)
                                        }.toString(),
                                    )
                                    webSocket.send(
                                        buildJsonObject {
                                            put("t", "pairMatched")
                                            put("pairId", pairId)
                                            put("peer", metas[owner]!!)
                                        }.toString(),
                                    )
                                }
                                "relay" -> {
                                    val from = devId ?: return
                                    val to = obj["to"]!!.jsonPrimitive.content
                                    val pairId = obj["pairId"]?.jsonPrimitive?.content
                                    val allowed = (pairId != null && pairSessions[pairId]?.let {
                                        (it.first == from && it.second == to) || (it.first == to && it.second == from)
                                    } == true) || (watches[from]?.contains(to) == true && watches[to]?.contains(from) == true)
                                    if (!allowed) return
                                    sockets[to]?.send(
                                        buildJsonObject {
                                            put("t", "relay")
                                            put("from", from)
                                            if (pairId != null) put("pairId", pairId)
                                            put("kind", obj["kind"]!!.jsonPrimitive.content)
                                            put("data", obj["data"]!!.jsonPrimitive.content)
                                        }.toString(),
                                    )
                                }
                            }
                        }

                        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                            devId?.let { sockets.remove(it, webSocket) }
                        }

                        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                            devId?.let { sockets.remove(it, webSocket) }
                        }
                    })
                }
            }
        }
    }

    @Test
    fun cloudSixDigitPairingAndMutualResumeWorkAcrossAnyDevices() = runBlocking {
        val fake = FakeCloudServer()
        fake.server.start()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val url = fake.server.url("/").toString().trimEnd('/')

            val pairedA = ConcurrentHashMap<String, PairedDevice>()
            val pairedB = ConcurrentHashMap<String, PairedDevice>()
            val ownerCodeShown = CompletableDeferred<String>()
            val peerBReady = CompletableDeferred<Unit>()
            val peerAReady = CompletableDeferred<Unit>()
            val receivedOnA = CompletableDeferred<ConnectMessage>()
            val outgoingDone = CompletableDeferred<Unit>()
            var lastClaimantSas: String? = null

            val relayA = CloudConnectRelay(
                scope = scope,
                ownProvider = { CloudConnectRelay.OwnInfo("alpha_phone", "Phone A", "android", "phone", "2.1.7") },
                secretProvider = { "secret-alpha-0123456789abcdef" },
                watchProvider = { pairedA.keys.toList() },
                keyLookup = { id -> pairedA[id]?.let { Base64.getDecoder().decode(it.key) } },
                onSavePaired = { pairedA[it.id] = it },
                onPeerForgotUs = { pairedA.remove(it) },
                onIncomingPairConfirm = { req, _ ->
                    ownerCodeShown.complete(req.code)
                    true
                },
                onOutgoingPairingChange = {},
                onPeerReady = { peerAReady.complete(Unit) },
                onPeerClosed = {},
                onPeerMessage = { _, msg ->
                    if (!receivedOnA.isCompleted) receivedOnA.complete(msg)
                },
            ).apply { setServerUrl(url) }

            val relayB = CloudConnectRelay(
                scope = scope,
                ownProvider = { CloudConnectRelay.OwnInfo("zeta_tv", "Living Room TV", "android", "tv", "2.1.7") },
                secretProvider = { "secret-beta-0123456789abcdef" },
                watchProvider = { pairedB.keys.toList() },
                keyLookup = { id -> pairedB[id]?.let { Base64.getDecoder().decode(it.key) } },
                onSavePaired = { pairedB[it.id] = it },
                onPeerForgotUs = { pairedB.remove(it) },
                onIncomingPairConfirm = { _, _ -> false },
                onOutgoingPairingChange = { st ->
                    if (st?.status == OutgoingPairingStatus.WAITING) lastClaimantSas = st.code
                    if (st?.status == OutgoingPairingStatus.PAIRED) outgoingDone.complete(Unit)
                },
                onPeerReady = { peerBReady.complete(Unit) },
                onPeerClosed = {},
                onPeerMessage = { _, _ -> },
            ).apply { setServerUrl(url) }

            relayA.start()
            relayB.start()

            withTimeout(5_000L) {
                while (!relayA.cloudConnected.value || !relayB.cloudConnected.value) delay(20)
            }

            relayA.requestPairCode()
            val pairCode = withTimeout(5_000L) {
                while (relayA.pairCode.value == null) delay(20)
                relayA.pairCode.value!!
            }
            assertEquals("654321", pairCode)

            relayB.claimPairCode(pairCode)
            withTimeout(8_000L) {
                outgoingDone.await()
                peerAReady.await()
                peerBReady.await()
            }

            val sasA = ownerCodeShown.await()
            assertEquals(sasA, lastClaimantSas)
            assertEquals(pairedA["zeta_tv"]?.key, pairedB["alpha_phone"]?.key)

            assertTrue(
                relayB.send(
                    "alpha_phone",
                    Load(
                        tracks = listOf(ConnectTrack(id = "dQw4w9WgXcQ", title = "Cloud Track", artist = "Artist")),
                        index = 0,
                        positionMs = 1_234L,
                        playing = true,
                    ),
                ),
            )
            val loaded = withTimeout(5_000L) { receivedOnA.await() as Load }
            assertEquals("dQw4w9WgXcQ", loaded.tracks.first().id)

            // Reconnect both relays and verify mutual-watch E2EE session resumes automatically without re-pairing!
            relayA.stop()
            relayB.stop()

            val resumedA = CompletableDeferred<Unit>()
            val resumedB = CompletableDeferred<Unit>()
            val resumedCtrl = CompletableDeferred<Control>()

            val relayA2 = CloudConnectRelay(
                scope = scope,
                ownProvider = { CloudConnectRelay.OwnInfo("alpha_phone", "Phone A", "android", "phone", "2.1.7") },
                secretProvider = { "secret-alpha-0123456789abcdef" },
                watchProvider = { pairedA.keys.toList() },
                keyLookup = { id -> pairedA[id]?.let { Base64.getDecoder().decode(it.key) } },
                onSavePaired = { pairedA[it.id] = it },
                onPeerForgotUs = { pairedA.remove(it) },
                onIncomingPairConfirm = { _, _ -> false },
                onOutgoingPairingChange = {},
                onPeerReady = { resumedA.complete(Unit) },
                onPeerClosed = {},
                onPeerMessage = { _, msg -> if (msg is Control) resumedCtrl.complete(msg) },
            ).apply { setServerUrl(url) }

            val relayB2 = CloudConnectRelay(
                scope = scope,
                ownProvider = { CloudConnectRelay.OwnInfo("zeta_tv", "Living Room TV", "android", "tv", "2.1.7") },
                secretProvider = { "secret-beta-0123456789abcdef" },
                watchProvider = { pairedB.keys.toList() },
                keyLookup = { id -> pairedB[id]?.let { Base64.getDecoder().decode(it.key) } },
                onSavePaired = { pairedB[it.id] = it },
                onPeerForgotUs = { pairedB.remove(it) },
                onIncomingPairConfirm = { _, _ -> false },
                onOutgoingPairingChange = {},
                onPeerReady = { resumedB.complete(Unit) },
                onPeerClosed = {},
                onPeerMessage = { _, _ -> },
            ).apply { setServerUrl(url) }

            relayA2.start()
            relayB2.start()
            withTimeout(8_000L) {
                resumedA.await()
                resumedB.await()
            }
            assertTrue(relayB2.send("alpha_phone", Control("next")))
            val ctrl = withTimeout(5_000L) { resumedCtrl.await() }
            assertEquals("next", ctrl.action)

            relayA2.stop()
            relayB2.stop()
        } finally {
            scope.cancel()
            runCatching { fake.server.shutdown() }
        }
    }

    @Test
    fun `requestPairCode while disconnected shows connecting then reports offline server`() = runBlocking {
        val fake = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    MockResponse().setResponseCode(404).setBody("404 page not found")
            }
        }
        fake.start()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val statuses = mutableListOf<OutgoingPairingStatus>()
        val sawFailed = CompletableDeferred<String?>()
        try {
            val url = fake.url("/").toString().trimEnd('/')
            val relay = CloudConnectRelay(
                scope = scope,
                ownProvider = { CloudConnectRelay.OwnInfo("alpha_phone", "Phone A", "android", "phone", "2.1.7") },
                secretProvider = { "secret-alpha-0123456789abcdef" },
                watchProvider = { emptyList() },
                keyLookup = { null },
                onSavePaired = {},
                onPeerForgotUs = {},
                onIncomingPairConfirm = { _, _ -> false },
                onOutgoingPairingChange = { outgoing ->
                    outgoing?.let {
                        statuses.add(it.status)
                        if (it.status == OutgoingPairingStatus.FAILED) sawFailed.complete(it.message)
                    }
                },
                onPeerReady = {},
                onPeerClosed = {},
                onPeerMessage = { _, _ -> },
            ).apply { setServerUrl(url) }

            relay.requestPairCode()
            val message = withTimeout(5_000L) { sawFailed.await() }
            assertEquals(OutgoingPairingStatus.CONNECTING, statuses.first())
            assertTrue(message?.contains("offline", ignoreCase = true) == true)
            relay.stop()
        } finally {
            scope.cancel()
            runCatching { fake.shutdown() }
        }
    }

    @Test
    fun `cloud relay fails over from unreachable primary URL to backup URL cleanly`() = runBlocking {
        val deadServer = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    MockResponse().setResponseCode(503).setBody("unavailable")
            }
        }
        val liveFake = FakeCloudServer()
        deadServer.start()
        liveFake.server.start()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val deadUrl = deadServer.url("/").toString().trimEnd('/')
            val liveUrl = liveFake.server.url("/").toString().trimEnd('/')
            val relay = CloudConnectRelay(
                scope = scope,
                ownProvider = { CloudConnectRelay.OwnInfo("alpha_failover", "Phone", "android", "phone", "2.1.7") },
                secretProvider = { "secret-failover-0123456789abcdef" },
                watchProvider = { emptyList() },
                keyLookup = { null },
                onSavePaired = {},
                onPeerForgotUs = {},
                onIncomingPairConfirm = { _, _ -> false },
                onOutgoingPairingChange = {},
                onPeerReady = {},
                onPeerClosed = {},
                onPeerMessage = { _, _ -> },
            ).apply { setServerUrls(listOf(deadUrl, liveUrl)) }

            relay.start()
            withTimeout(6_000L) {
                while (!relay.cloudConnected.value) delay(25)
            }
            assertEquals(liveUrl, relay.activeServerUrl.value)
            relay.stop()
        } finally {
            scope.cancel()
            runCatching { deadServer.shutdown() }
            runCatching { liveFake.server.shutdown() }
        }
    }

    @Test
    fun `unpairPeer transmits unpaired notice cleanly over active Cloud E2EE link`() = runBlocking {
        val fake = FakeCloudServer()
        fake.server.start()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val url = fake.server.url("/").toString().trimEnd('/')
            val key = ConnectCrypto.nonce()
            val pairedA = mutableMapOf("peer_b" to PairedDevice("peer_b", "Peer B", "windows", "laptop", Base64.getEncoder().encodeToString(key), 1L))
            val pairedB = mutableMapOf("peer_a" to PairedDevice("peer_a", "Peer A", "android", "phone", Base64.getEncoder().encodeToString(key), 1L))
            val readyA = CompletableDeferred<Unit>()
            val readyB = CompletableDeferred<Unit>()
            val unpairedOnA = CompletableDeferred<String>()

            val relayA = CloudConnectRelay(
                scope = scope,
                ownProvider = { CloudConnectRelay.OwnInfo("peer_a", "Peer A", "android", "phone", "2.1.7") },
                secretProvider = { "secret-a-0123456789abcdef" },
                watchProvider = { pairedA.keys.toList() },
                keyLookup = { id -> pairedA[id]?.let { Base64.getDecoder().decode(it.key) } },
                onSavePaired = { pairedA[it.id] = it },
                onPeerForgotUs = { pairedA.remove(it) },
                onIncomingPairConfirm = { _, _ -> false },
                onOutgoingPairingChange = {},
                onPeerReady = { readyA.complete(Unit) },
                onPeerClosed = {},
                onPeerMessage = { _, msg -> if (msg is ConnectError) unpairedOnA.complete(msg.code) },
            ).apply { setServerUrl(url) }

            val relayB = CloudConnectRelay(
                scope = scope,
                ownProvider = { CloudConnectRelay.OwnInfo("peer_b", "Peer B", "windows", "laptop", "2.1.7") },
                secretProvider = { "secret-b-0123456789abcdef" },
                watchProvider = { pairedB.keys.toList() },
                keyLookup = { id -> pairedB[id]?.let { Base64.getDecoder().decode(it.key) } },
                onSavePaired = { pairedB[it.id] = it },
                onPeerForgotUs = { pairedB.remove(it) },
                onIncomingPairConfirm = { _, _ -> false },
                onOutgoingPairingChange = {},
                onPeerReady = { readyB.complete(Unit) },
                onPeerClosed = {},
                onPeerMessage = { _, _ -> },
            ).apply { setServerUrl(url) }

            relayA.start()
            relayB.start()
            withTimeout(8_000L) {
                readyA.await()
                readyB.await()
            }
            relayB.unpairPeer("peer_a")
            assertEquals("unpaired", withTimeout(5_000L) { unpairedOnA.await() })
            relayA.stop()
            relayB.stop()
        } finally {
            scope.cancel()
            runCatching { fake.server.shutdown() }
        }
    }
}
