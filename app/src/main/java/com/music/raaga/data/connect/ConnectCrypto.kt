package com.music.raaga.data.connect

import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cryptography for Raaga Connect (LAN-only encrypted WebSocket), modeled byte-for-byte
 * on BitChord Connect across Android, Desktop (JVM), and Web (WebCrypto):
 *
 * - **Pairing** is ephemeral P-256 ECDH. Both screens display a 6-digit SAS code derived
 *   from the shared secret and the full handshake transcript so any MITM shows different digits.
 * - **Pairing key** is derived via HKDF-SHA256 from the shared secret and transcript and stored
 *   encrypted on each device.
 * - **Each connection** derives two unidirectional AES-256-GCM keys from the pairing key and
 *   both hellos' nonces. Every binary frame carries an 8-byte strictly increasing counter
 *   (also used as the tail of the 12-byte GCM IV) to reject replayed frames.
 */
object ConnectCrypto {

    private const val PAIR_CONTEXT = "raaga-connect/v1 pair"
    private const val KEY_INFO = "raaga-connect/v1 key"
    private const val SESSION_INFO = "raaga-connect/v1 session"
    const val NONCE_BYTES = 16
    private const val TAG_BITS = 128

    private val random = SecureRandom()

    fun nonce(): ByteArray = ByteArray(NONCE_BYTES).also(random::nextBytes)

    fun randomId(): String = ByteArray(12).also(random::nextBytes).toHex()

    // ---- P-256 ECDH -------------------------------------------------------------

    fun generateKeyPair(): KeyPair =
        KeyPairGenerator.getInstance("EC")
            .apply { initialize(ECGenParameterSpec("secp256r1")) }
            .generateKeyPair()

    /** X9.62 uncompressed: 0x04, then X (32 bytes), then Y (32 bytes). */
    fun encodePublic(key: ECPublicKey): ByteArray {
        val out = ByteArray(65)
        out[0] = 4
        key.w.affineX.toFixed(32).copyInto(out, 1)
        key.w.affineY.toFixed(32).copyInto(out, 33)
        return out
    }

    fun decodePublic(raw: ByteArray, like: ECPublicKey): ECPublicKey {
        require(raw.size == 65 && raw[0] == 4.toByte()) { "not an uncompressed P-256 point" }
        val point = ECPoint(
            BigInteger(1, raw.copyOfRange(1, 33)),
            BigInteger(1, raw.copyOfRange(33, 65)),
        )
        return KeyFactory.getInstance("EC")
            .generatePublic(ECPublicKeySpec(point, like.params)) as ECPublicKey
    }

    /** Shared X coordinate, 32 bytes (matches Node ECDH.computeSecret and WebCrypto deriveBits). */
    fun agree(own: KeyPair, peer: ECPublicKey): ByteArray =
        KeyAgreement.getInstance("ECDH").run {
            init(own.private)
            doPhase(peer, true)
            generateSecret()
        }.let { if (it.size == 32) it else BigInteger(1, it).toFixed(32) }

    // ---- Pairing ----------------------------------------------------------------

    /** Full handshake transcript hash in dialler-first order. */
    fun transcript(
        clientId: String,
        serverId: String,
        clientNonce: ByteArray,
        serverNonce: ByteArray,
        clientPub: ByteArray,
        serverPub: ByteArray,
    ): ByteArray = MessageDigest.getInstance("SHA-256").run {
        update(PAIR_CONTEXT.toByteArray(Charsets.UTF_8))
        update(0)
        update(clientId.toByteArray(Charsets.UTF_8))
        update(0)
        update(serverId.toByteArray(Charsets.UTF_8))
        update(0)
        update(clientNonce)
        update(serverNonce)
        update(clientPub)
        update(serverPub)
        digest()
    }

    /** Six-digit SAS code both screens display for visual verification. */
    fun pairingCode(shared: ByteArray, transcript: ByteArray): String {
        val mac = hmac(shared, transcript)
        val n = ByteBuffer.wrap(mac, 0, 4).int and 0x7fffffff
        return (n % 1_000_000).toString().padStart(6, '0')
    }

    fun pairingKey(shared: ByteArray, transcript: ByteArray): ByteArray =
        hkdf(shared, transcript, KEY_INFO.toByteArray(Charsets.UTF_8), 32)

    // ---- Sessions ---------------------------------------------------------------

    /** Returns `(clientToServerKey, serverToClientKey)`, 32 bytes each. */
    fun sessionKeys(
        pairingKey: ByteArray,
        clientNonce: ByteArray,
        serverNonce: ByteArray,
    ): Pair<ByteArray, ByteArray> {
        val okm = hkdf(pairingKey, clientNonce + serverNonce, SESSION_INFO.toByteArray(Charsets.UTF_8), 64)
        return okm.copyOfRange(0, 32) to okm.copyOfRange(32, 64)
    }

    /**
     * Stateful AES-256-GCM framing channel for one endpoint of a session.
     * Outgoing frames increment `sent` monotonically; incoming frames must carry
     * a counter strictly greater than `received`.
     */
    class Channel(sendKey: ByteArray, receiveKey: ByteArray) {
        private val sendSpec = SecretKeySpec(sendKey, "AES")
        private val receiveSpec = SecretKeySpec(receiveKey, "AES")
        private var sent = 0L
        private var received = 0L

        @Synchronized
        fun seal(plain: ByteArray): ByteArray {
            val counter = ++sent
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, sendSpec, GCMParameterSpec(TAG_BITS, iv(counter)))
            val sealed = cipher.doFinal(plain)
            return ByteBuffer.allocate(8 + sealed.size).putLong(counter).put(sealed).array()
        }

        /** Returns null for forged, truncated, corrupted, or replayed frames. */
        @Synchronized
        fun open(frame: ByteArray): ByteArray? {
            if (frame.size < 8 + TAG_BITS / 8) return null
            val counter = ByteBuffer.wrap(frame, 0, 8).long
            if (counter <= received) return null
            val plain = runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, receiveSpec, GCMParameterSpec(TAG_BITS, iv(counter)))
                cipher.doFinal(frame, 8, frame.size - 8)
            }.getOrNull() ?: return null
            received = counter
            return plain
        }

        private fun iv(counter: Long): ByteArray =
            ByteBuffer.allocate(12).putInt(0).putLong(counter).array()
    }

    // ---- Primitives -------------------------------------------------------------

    fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal(data)
        }

    /** RFC 5869 HKDF-SHA256. Empty salt defaults to 32 zero bytes. */
    fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val prk = hmac(if (salt.isEmpty()) ByteArray(32) else salt, ikm)
        val out = ByteArray(length)
        var previous = ByteArray(0)
        var written = 0
        var block = 1
        while (written < length) {
            previous = hmac(prk, previous + info + byteArrayOf(block.toByte()))
            val n = minOf(previous.size, length - written)
            previous.copyInto(out, written, 0, n)
            written += n
            block++
        }
        return out
    }

    private fun BigInteger.toFixed(size: Int): ByteArray {
        val raw = toByteArray()
        return when {
            raw.size == size -> raw
            raw.size > size -> raw.copyOfRange(raw.size - size, raw.size)
            else -> ByteArray(size - raw.size) + raw
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
