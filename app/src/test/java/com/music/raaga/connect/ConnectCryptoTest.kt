package com.music.raaga.connect

import com.music.raaga.data.connect.ConnectCrypto
import com.music.raaga.data.connect.ConnectMessage
import com.music.raaga.data.connect.ConnectProtocol
import com.music.raaga.data.connect.ConnectRepeat
import com.music.raaga.data.connect.ConnectTrack
import com.music.raaga.data.connect.Control
import com.music.raaga.data.connect.Hello
import com.music.raaga.data.connect.Load
import com.music.raaga.data.connect.State
import com.music.raaga.data.connect.isPortableTrackId
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.interfaces.ECPublicKey

class ConnectCryptoTest {

    @Test
    fun deterministicPairingAndSessionVectorMatchesSpec() {
        val shared = ByteArray(32) { (it + 1).toByte() }
        val cNonce = ByteArray(16) { (it + 0x10).toByte() }
        val sNonce = ByteArray(16) { (it + 0x20).toByte() }
        val cPub = ByteArray(65) { (it + 0x30).toByte() }.also { it[0] = 4 }
        val sPub = ByteArray(65) { (it + 0x40).toByte() }.also { it[0] = 4 }

        val t = ConnectCrypto.transcript("pc-1", "phone-1", cNonce, sNonce, cPub, sPub)
        val code = ConnectCrypto.pairingCode(shared, t)
        val key = ConnectCrypto.pairingKey(shared, t)
        val (c2s, s2c) = ConnectCrypto.sessionKeys(key, cNonce, sNonce)

        fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
        assertEquals("2ccdef8b912b9d20ef8356ff45b598cc9d8ee89fe3bee129553ca23954d30612", t.toHex())
        assertEquals("146298", code)
        assertEquals("6ab79cb591439552bc06d8dcac51ff6a09f847c6c43276216b2d99938c76afb0", key.toHex())
        assertEquals("1f5d6663f6304cd4282cc125329c739890af8e21c52c8e207df4b34036fd519e", c2s.toHex())
        assertEquals("c2963beec6ef93d886773fd5cda0922b411c347a9c5af6b3b57150d29e4a2e41", s2c.toHex())

        // Verify deterministic repeatability
        val t2 = ConnectCrypto.transcript("pc-1", "phone-1", cNonce, sNonce, cPub, sPub)
        assertArrayEquals(t, t2)
        assertEquals(code, ConnectCrypto.pairingCode(shared, t2))
        assertArrayEquals(key, ConnectCrypto.pairingKey(shared, t2))
    }

    @Test
    fun ecdhAgreementMatchesBothSidesAndTranscriptDetectsMitm() {
        val client = ConnectCrypto.generateKeyPair()
        val server = ConnectCrypto.generateKeyPair()
        val mitm = ConnectCrypto.generateKeyPair()

        val clientPubBytes = ConnectCrypto.encodePublic(client.public as ECPublicKey)
        val serverPubBytes = ConnectCrypto.encodePublic(server.public as ECPublicKey)
        val mitmPubBytes = ConnectCrypto.encodePublic(mitm.public as ECPublicKey)

        val serverPeer = ConnectCrypto.decodePublic(clientPubBytes, server.public as ECPublicKey)
        val clientPeer = ConnectCrypto.decodePublic(serverPubBytes, client.public as ECPublicKey)

        val clientShared = ConnectCrypto.agree(client, clientPeer)
        val serverShared = ConnectCrypto.agree(server, serverPeer)
        assertArrayEquals(clientShared, serverShared)

        val cNonce = ConnectCrypto.nonce()
        val sNonce = ConnectCrypto.nonce()
        val cleanTranscript = ConnectCrypto.transcript("c1", "s1", cNonce, sNonce, clientPubBytes, serverPubBytes)
        val mitmTranscript = ConnectCrypto.transcript("c1", "s1", cNonce, sNonce, mitmPubBytes, serverPubBytes)

        assertEquals(
            ConnectCrypto.pairingCode(clientShared, cleanTranscript),
            ConnectCrypto.pairingCode(serverShared, cleanTranscript),
        )
        assertNotEquals(
            ConnectCrypto.pairingCode(clientShared, cleanTranscript),
            ConnectCrypto.pairingCode(serverShared, mitmTranscript),
        )
    }

    @Test
    fun channelRejectsReplayTamperAndWrongDirection() {
        val key = ByteArray(32) { (it * 3 + 7).toByte() }
        val (c2s, s2c) = ConnectCrypto.sessionKeys(key, ByteArray(16) { 1 }, ByteArray(16) { 2 })
        val sender = ConnectCrypto.Channel(sendKey = c2s, receiveKey = s2c)
        val receiver = ConnectCrypto.Channel(sendKey = s2c, receiveKey = c2s)

        val plain1 = """{"t":"ping","at":123}""".toByteArray()
        val plain2 = """{"t":"ping","at":456}""".toByteArray()

        val frame1 = sender.seal(plain1)
        val frame2 = sender.seal(plain2)

        assertArrayEquals(plain1, receiver.open(frame1))
        // Replay rejected
        assertNull(receiver.open(frame1))
        // Tampered ciphertext rejected
        val tampered = frame2.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte() }
        assertNull(receiver.open(tampered))
        // Wrong direction rejected (sender tries to open its own outgoing frame)
        assertNull(sender.open(frame2))
        // Original frame2 still opens cleanly after rejected attempts
        assertArrayEquals(plain2, receiver.open(frame2))
        // Truncated frame rejected
        assertNull(receiver.open(ByteArray(12)))
    }

    @Test
    fun protocolSerializationUsesTDiscriminatorAndValidatesPortableIds() {
        val msg: ConnectMessage = Load(
            tracks = listOf(ConnectTrack(id = "dQw4w9WgXcQ", title = "Song", artist = "Artist")),
            index = 0,
            positionMs = 12345L,
            playing = true,
            repeat = "all",
        )
        val encoded = ConnectProtocol.json.encodeToString(ConnectMessage.serializer(), msg)
        assertTrue(encoded.contains("\"t\":\"load\""))
        val decoded = ConnectProtocol.json.decodeFromString(ConnectMessage.serializer(), encoded)
        assertEquals(msg, decoded)

        val hello = ConnectProtocol.json.decodeFromString(
            ConnectMessage.serializer(),
            """{"t":"hello","v":1,"id":"a","name":"PC","platform":"windows","form":"laptop","nonce":"AA=="}""",
        ) as Hello
        assertEquals("PC", hello.name)

        val state: ConnectMessage = State(active = true, playing = true, positionMs = 1000L, durationMs = 2000L)
        assertTrue(ConnectProtocol.json.encodeToString(ConnectMessage.serializer(), state).contains("\"t\":\"state\""))

        val control = Control(action = "seek", positionMs = 4200L)
        assertEquals(control, ConnectProtocol.json.decodeFromString(ConnectMessage.serializer(), ConnectProtocol.json.encodeToString(ConnectMessage.serializer(), control)))

        assertEquals("all", ConnectRepeat.fromMode(ConnectRepeat.toMode("all")))
        assertTrue(isPortableTrackId("dQw4w9WgXcQ"))
        assertFalse(isPortableTrackId("local:/storage/song.flac"))
        assertFalse(isPortableTrackId("short"))
    }
}
