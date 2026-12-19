package com.music.raaga

import com.music.raaga.data.sources.addon.AddonClient
import com.music.raaga.data.sources.addon.AddonUrlCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64

class AddonUrlCodecTest {

    @Test
    fun encodeThenDecodeRoundTripsBaseUrl() {
        val base = "https://addon.example.com/abc123"
        val blob = AddonUrlCodec.encode(base)
        assertEquals(base, AddonUrlCodec.decode(blob))
        assert(!blob.contains('+') && !blob.contains('/') && !blob.contains('='))
    }

    @Test
    fun plainJsonDecodes() {
        assertEquals(
            "https://addon.example.com/tok",
            AddonUrlCodec.decode("""{"url":"https://addon.example.com/tok"}"""),
        )
    }

    @Test
    fun standardBase64WithPaddingAndWhitespaceDecodes() {
        val plain = """{"url":"https://addon.example.com/x"}"""
        val standard = Base64.getEncoder().encodeToString(plain.toByteArray(Charsets.UTF_8))
        val spaced = standard.chunked(8).joinToString("\n  ")
        assertEquals("https://addon.example.com/x", AddonUrlCodec.decode(spaced))
    }

    @Test
    fun normalizeBaseDecodesEncodedShare() {
        val base = "https://addon.example.com/abc123"
        val blob = AddonUrlCodec.encode("$base/manifest.json")
        assertEquals(base, AddonClient.normalizeBase(blob))
        assertEquals(base, AddonClient.normalizeBase("  $base/  "))
    }

    @Test
    fun resolveLeavesPlainUrlsAndGarbageUntouched() {
        val plain = "https://addon.example.com/abc123"
        assertEquals(plain, AddonUrlCodec.resolve(plain))
        assertEquals("not a share", AddonUrlCodec.resolve("not a share"))
        assertNull(AddonUrlCodec.decode("not a share"))
        assertNull(AddonUrlCodec.decode("https://addon.example.com/x"))
    }
}
