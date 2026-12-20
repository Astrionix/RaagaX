package com.music.raaga.desktop

import com.music.raaga.data.connect.ConnectCrypto
import com.music.raaga.data.connect.ConnectDiscovery
import com.music.raaga.data.connect.ConnectMessage
import com.music.raaga.data.connect.ConnectProtocol
import com.music.raaga.data.connect.ConnectTrack
import com.music.raaga.data.connect.DesktopConnectManager
import com.music.raaga.data.connect.Load
import com.music.raaga.data.connect.isPortableTrackId
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.interfaces.ECPublicKey
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopConnectTest {

    @Test
    fun `crypto vector matches Android byte for byte`() {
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

        val client = ConnectCrypto.Channel(sendKey = c2s, receiveKey = s2c)
        val server = ConnectCrypto.Channel(sendKey = s2c, receiveKey = c2s)
        val frame = client.seal("""{"t":"ping","at":99}""".toByteArray())
        assertEquals("""{"t":"ping","at":99}""", server.open(frame)?.decodeToString())
        assertNull(server.open(frame))
    }

    @Test
    fun `ecdh key agreement roundtrip`() {
        val a = ConnectCrypto.generateKeyPair()
        val b = ConnectCrypto.generateKeyPair()
        val aPub = ConnectCrypto.encodePublic(a.public as ECPublicKey)
        val bPub = ConnectCrypto.encodePublic(b.public as ECPublicKey)
        assertContentEquals(
            ConnectCrypto.agree(a, ConnectCrypto.decodePublic(bPub, a.public as ECPublicKey)),
            ConnectCrypto.agree(b, ConnectCrypto.decodePublic(aPub, b.public as ECPublicKey)),
        )
    }

    @Test
    fun `mdns query sets unicast QU bit and parses response records`() {
        val query = ConnectDiscovery.encodeQuery("_raaga._tcp.local")
        val qBuf = ByteBuffer.wrap(query)
        assertEquals(1, qBuf.getShort(4).toInt())
        val qClass = qBuf.getShort(query.size - 2).toInt() and 0xFFFF
        assertEquals(0x8001, qClass)

        // Build synthetic DNS response with PTR -> SRV -> TXT -> A
        fun writeDnsName(out: ByteArrayOutputStream, name: String) {
            name.split('.').forEach { label ->
                val b = label.toByteArray(Charsets.UTF_8)
                out.write(b.size)
                out.write(b)
            }
            out.write(0)
        }

        val out = ByteArrayOutputStream()
        val header = ByteBuffer.allocate(12)
        header.putShort(2, 0x8400.toShort()) // response
        header.putShort(6, 4.toShort())      // 4 answers
        out.write(header.array())

        val instance = "Pixel9._raaga._tcp.local"
        val host = "pixel9.local"

        // PTR
        writeDnsName(out, "_raaga._tcp.local")
        val ptrData = ByteArrayOutputStream().also { writeDnsName(it, instance) }.toByteArray()
        out.write(ByteBuffer.allocate(10).putShort(12).putShort(1).putInt(120).putShort(ptrData.size.toShort()).array())
        out.write(ptrData)

        // SRV
        writeDnsName(out, instance)
        val srvData = ByteArrayOutputStream().apply {
            write(ByteBuffer.allocate(6).putShort(0).putShort(0).putShort(47232.toShort()).array())
            writeDnsName(this, host)
        }.toByteArray()
        out.write(ByteBuffer.allocate(10).putShort(33).putShort(1).putInt(120).putShort(srvData.size.toShort()).array())
        out.write(srvData)

        // TXT
        writeDnsName(out, instance)
        val txtEntry = "id=phone123".toByteArray(Charsets.UTF_8)
        val txtData = byteArrayOf(txtEntry.size.toByte()) + txtEntry
        out.write(ByteBuffer.allocate(10).putShort(16).putShort(1).putInt(120).putShort(txtData.size.toShort()).array())
        out.write(txtData)

        // A
        writeDnsName(out, host)
        out.write(ByteBuffer.allocate(10).putShort(1).putShort(1).putInt(120).putShort(4).array())
        out.write(byteArrayOf(192.toByte(), 168.toByte(), 43.toByte(), 1.toByte()))

        val parsed = ConnectDiscovery.parseResponse(out.toByteArray(), "192.168.43.1")
        assertEquals(1, parsed.size)
        val entry = parsed.first()
        assertEquals("phone123", entry.id)
        assertEquals("Pixel9", entry.name)
        assertEquals("192.168.43.1", entry.host)
        assertEquals(47232, entry.port)
    }

    @Test
    fun `gateway parser handles windows macos and linux route tables`() {
        val winTable = """
            Network Destination        Netmask          Gateway       Interface  Metric
                      0.0.0.0          0.0.0.0      192.168.43.1    192.168.43.92     25
        """.trimIndent()
        assertEquals(listOf("192.168.43.1"), ConnectDiscovery.parseGateways(winTable, "windows 11"))

        val macTable = """
            Destination        Gateway            Flags               Netif
            default            172.20.10.1        UGScg                 en0
        """.trimIndent()
        assertEquals(listOf("172.20.10.1"), ConnectDiscovery.parseGateways(macTable, "mac os x"))

        val linuxTable = "default via 10.42.0.1 dev wlan0 proto dhcp metric 600"
        assertEquals(listOf("10.42.0.1"), ConnectDiscovery.parseGateways(linuxTable, "linux"))
    }

    @Test
    fun `protocol load roundtrip and portable id check`() {
        val msg: ConnectMessage = Load(
            tracks = listOf(ConnectTrack(id = "dQw4w9WgXcQ", title = "T")),
            index = 0,
            positionMs = 0L,
            playing = true,
        )
        val raw = ConnectProtocol.json.encodeToString(ConnectMessage.serializer(), msg)
        assertTrue(raw.contains("\"t\":\"load\""))
        assertEquals(msg, ConnectProtocol.json.decodeFromString(ConnectMessage.serializer(), raw))
        assertTrue(isPortableTrackId("dQw4w9WgXcQ"))
        assertFalse(isPortableTrackId("file:///x.mp3"))
    }

    @Test
    fun `manual address parser handles ipv4 host port ipv6 and rejects invalid input`() {
        assertEquals("192.168.1.42" to 47232, DesktopConnectManager.parseManualAddress("192.168.1.42"))
        assertEquals("192.168.1.42" to 41405, DesktopConnectManager.parseManualAddress("192.168.1.42:41405"))
        assertEquals("192.168.1.42" to 47232, DesktopConnectManager.parseManualAddress("ws://192.168.1.42:47232/connect"))
        assertEquals("::1" to 47232, DesktopConnectManager.parseManualAddress("[::1]"))
        assertEquals("::1" to 48000, DesktopConnectManager.parseManualAddress("[::1]:48000"))
        assertEquals(null, DesktopConnectManager.parseManualAddress(""))
        assertEquals(null, DesktopConnectManager.parseManualAddress("192.168.1.42:99999"))
        assertEquals(null, DesktopConnectManager.parseManualAddress("192.168.1.42:abc"))
        assertEquals(null, DesktopConnectManager.parseManualAddress("bad:host:name"))
    }
}
