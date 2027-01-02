package com.music.raaga

import coil3.size.Dimension
import coil3.size.Size
import com.music.raaga.data.LocalTrackArtworkFetcher
import com.music.raaga.data.remote.EmbeddedArt
import com.music.raaga.download.FlacTagger
import com.music.raaga.download.MediaTagger
import com.music.raaga.download.Mp4Tagger
import com.music.raaga.download.resolvedDownloadArtwork
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileInputStream

/** High-resolution artwork resolution for local MediaStore and downloaded tracks. */
class LocalTrackArtworkFetcherTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val sampleJpeg = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
        0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01,
    )

    private fun u32be(v: Int): ByteArray = byteArrayOf(
        (v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte(),
    )

    private fun box(type: String, payload: ByteArray): ByteArray =
        u32be(8 + payload.size) + type.toByteArray(Charsets.ISO_8859_1) + payload

    @Test
    fun `matches MediaStore track albumart URIs across storage volumes`() {
        assertEquals(
            "content://media/external/audio/media/2787",
            LocalTrackArtworkFetcher.audioTrackUriFor("content://media/external/audio/media/2787/albumart"),
        )
        assertEquals(
            "content://media/external_primary/audio/media/42",
            LocalTrackArtworkFetcher.audioTrackUriFor("content://media/external_primary/audio/media/42/albumart"),
        )
        assertEquals(
            "content://media/internal/audio/media/7",
            LocalTrackArtworkFetcher.audioTrackUriFor("content://media/internal/audio/media/7/albumart"),
        )
        assertEquals(
            "content://media/1A2B-3C4D/audio/media/901",
            LocalTrackArtworkFetcher.audioTrackUriFor("content://media/1A2B-3C4D/audio/media/901/albumart"),
        )
    }

    @Test
    fun `declines non-track or non-MediaStore URIs`() {
        assertNull(LocalTrackArtworkFetcher.audioTrackUriFor("content://media/external/audio/albumart/5"))
        assertNull(LocalTrackArtworkFetcher.audioTrackUriFor("content://media/external/audio/albums/5"))
        assertNull(LocalTrackArtworkFetcher.audioTrackUriFor("content://media/external/audio/media/abc/albumart"))
        assertNull(LocalTrackArtworkFetcher.audioTrackUriFor("content://media/external/audio/media/2787"))
        assertNull(LocalTrackArtworkFetcher.audioTrackUriFor("content://com.music.raaga.carart/signed"))
        assertNull(LocalTrackArtworkFetcher.audioTrackUriFor("file:///data/user/0/app/files/download-artwork/a.jpg"))
        assertNull(LocalTrackArtworkFetcher.audioTrackUriFor("https://lh3.googleusercontent.com/cover=w1200-h1200"))
    }

    @Test
    fun `extracts concrete pixel dimensions for MediaStore EXTRA_SIZE`() {
        assertEquals(1200 to 1200, LocalTrackArtworkFetcher.thumbnailSizePoint(Size(1200, 1200)))
        assertEquals(480 to 320, LocalTrackArtworkFetcher.thumbnailSizePoint(Size(480, 320)))
        assertNull(LocalTrackArtworkFetcher.thumbnailSizePoint(Size.ORIGINAL))
        assertNull(LocalTrackArtworkFetcher.thumbnailSizePoint(Size(Dimension.Pixels(1200), Dimension.Undefined)))
    }

    @Test
    fun `channel reader extracts full embedded cover from tagged FLAC file`() {
        val flacMagic = "fLaC".toByteArray(Charsets.US_ASCII)
        val streamInfo = byteArrayOf(0x80.toByte(), 0, 0, 34) + ByteArray(34)
        val frames = ByteArray(128) { it.toByte() }
        val tagged = FlacTagger.tag(
            flacMagic + streamInfo + frames,
            title = "Song",
            artist = "Artist",
            album = "Album",
            lyrics = null,
            cover = sampleJpeg,
            coverMime = "image/jpeg",
        )
        val file = File(temp.root, "track.flac").apply { writeBytes(tagged) }

        val extracted = FileInputStream(file).use { fis ->
            EmbeddedArt.extract(LocalTrackArtworkFetcher.ChannelReader(fis.channel))
        }

        assertEquals("image/jpeg", extracted?.mime)
        assertArrayEquals(sampleJpeg, extracted?.bytes)
    }

    @Test
    fun `channel reader extracts full embedded cover from tagged M4A file`() {
        val ftyp = box("ftyp", "M4A ".toByteArray(Charsets.ISO_8859_1) + ByteArray(4))
        val stcoPayload = ByteArray(12).apply { this[7] = 1 }
        val moov = box("moov", box("trak", box("mdia", box("minf", box("stbl", box("stco", stcoPayload))))))
        val mdat = box("mdat", ByteArray(64) { 3 })
        val tagged = Mp4Tagger.tag(
            ftyp + moov + mdat,
            title = "Song",
            artist = "Artist",
            album = "Album",
            lyrics = null,
            cover = sampleJpeg,
            coverIsPng = false,
        )
        val file = File(temp.root, "track.m4a").apply { writeBytes(tagged) }

        val extracted = FileInputStream(file).use { fis ->
            EmbeddedArt.extract(LocalTrackArtworkFetcher.ChannelReader(fis.channel))
        }

        assertEquals("image/jpeg", extracted?.mime)
        assertArrayEquals(sampleJpeg, extracted?.bytes)
    }

    @Test
    fun `channel reader returns null cleanly when file has no embedded art`() {
        val file = File(temp.root, "plain.bin").apply { writeBytes("no audio tags here".toByteArray()) }

        val extracted = FileInputStream(file).use { fis ->
            EmbeddedArt.extract(LocalTrackArtworkFetcher.ChannelReader(fis.channel))
        }

        assertNull(extracted)
    }

    @Test
    fun `download cover candidates fall back from maxresdefault to sddefault to hqdefault`() {
        assertEquals(
            listOf(
                "https://i.ytimg.com/vi/abc123/maxresdefault.jpg",
                "https://i.ytimg.com/vi/abc123/sddefault.jpg",
                "https://i.ytimg.com/vi/abc123/hqdefault.jpg",
            ),
            MediaTagger.coverCandidates("https://i.ytimg.com/vi/abc123/hqdefault.jpg"),
        )
    }

    @Test
    fun `download cover candidates upgrade Google artwork to player size with original fallback`() {
        assertEquals(
            listOf(
                "https://lh3.googleusercontent.com/art=w1200-h1200-l90-rj",
                "https://lh3.googleusercontent.com/art=w120-h120-l90-rj",
            ),
            MediaTagger.coverCandidates("https://lh3.googleusercontent.com/art=w120-h120-l90-rj"),
        )
    }

    @Test
    fun `jpeg header detection distinguishes JPEG from PNG and WebP`() {
        assertTrue(MediaTagger.isJpeg(sampleJpeg))
        assertFalse(MediaTagger.isJpeg(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)))
        assertFalse(MediaTagger.isJpeg("RIFF\u0000\u0000\u0000\u0000WEBP".toByteArray()))
        assertFalse(MediaTagger.isJpeg(byteArrayOf(0xFF.toByte())))
    }

    @Test
    fun `adopting an existing download retains its local artwork sidecar`() {
        assertEquals(
            "file:///data/app/files/download-artwork/abc.jpg",
            resolvedDownloadArtwork(
                packageArtwork = null,
                sidecarArtwork = null,
                existingLocalArtwork = "file:///data/app/files/download-artwork/abc.jpg",
                remoteArtwork = "https://lh3.googleusercontent.com/art=w120-h120",
            ),
        )
        assertEquals(
            "file:///data/app/files/download-artwork/new.jpg",
            resolvedDownloadArtwork(
                packageArtwork = null,
                sidecarArtwork = "file:///data/app/files/download-artwork/new.jpg",
                existingLocalArtwork = "file:///data/app/files/download-artwork/old.jpg",
                remoteArtwork = "https://lh3.googleusercontent.com/art=w120-h120",
            ),
        )
    }
}
