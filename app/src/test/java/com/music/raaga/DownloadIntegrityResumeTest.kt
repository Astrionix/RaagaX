package com.music.raaga

import com.music.raaga.data.NetworkMonitor
import com.music.raaga.download.DownloadStore
import com.music.raaga.download.Downloader
import com.music.raaga.download.Downloads
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import kotlin.concurrent.thread

class DownloadIntegrityResumeTest {

    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("download_integrity_resume_test").toFile()
        NetworkMonitor.setOfflineForTest(null)
    }

    @After
    fun tearDown() {
        NetworkMonitor.setOfflineForTest(null)
        tempDir.deleteRecursively()
    }

    private fun sampleFlacAudio(totalSize: Int = 65_540): ByteArray {
        val bytes = ByteArray(totalSize) { ((it * 31 + 7) and 0xFF).toByte() }
        "fLaC".toByteArray().copyInto(bytes, 0)
        return bytes
    }

    @Test
    fun `audio file integrity accepts valid containers and rejects empty corrupt or text stubs`() {
        val validFlac = File(tempDir, "valid.flac").apply {
            writeBytes("fLaC".toByteArray() + ByteArray(32) { 5 })
        }
        val validMp4 = File(tempDir, "valid.m4a").apply {
            writeBytes(byteArrayOf(0, 0, 0, 0x18) + "ftypM4A ".toByteArray() + ByteArray(16) { 2 })
        }
        val validWebm = File(tempDir, "valid.webm").apply {
            writeBytes(byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 1, 2, 3, 4, 5))
        }
        val validWav = File(tempDir, "valid.wav").apply {
            writeBytes("RIFF\u0024\u0000\u0000\u0000WAVEfmt ".toByteArray())
        }
        val emptyFile = File(tempDir, "empty.flac").apply { writeBytes(ByteArray(0)) }
        val tinyTruncated = File(tempDir, "tiny.flac").apply { writeBytes("fLaC".toByteArray()) }
        val zeroed = File(tempDir, "zeros.flac").apply { writeBytes(ByteArray(64)) }
        val htmlStub = File(tempDir, "html_err.flac").apply {
            writeText("<!DOCTYPE html><html><body>403 Forbidden</body></html>")
        }
        val xmlMpdStub = File(tempDir, "dash_xml.flac").apply {
            writeText("<?xml version=\"1.0\"?><MPD></MPD>")
        }

        assertTrue(DownloadStore.verifyFileIntegrity(validFlac, "flac"))
        assertTrue(DownloadStore.verifyFileIntegrity(validMp4, "m4a"))
        assertTrue(DownloadStore.verifyFileIntegrity(validWebm, "webm"))
        assertTrue(DownloadStore.verifyFileIntegrity(validWav, "wav"))

        assertFalse(DownloadStore.verifyFileIntegrity(emptyFile, "flac"))
        assertFalse(DownloadStore.verifyFileIntegrity(tinyTruncated, "flac"))
        assertFalse(DownloadStore.verifyFileIntegrity(zeroed, "flac"))
        assertFalse(DownloadStore.verifyFileIntegrity(htmlStub, "flac"))
        assertFalse(DownloadStore.verifyFileIntegrity(xmlMpdStub, "flac"))
        assertFalse(DownloadStore.verifyFileIntegrity(File(tempDir, "nonexistent.flac"), "flac"))
    }

    @Test
    fun `hls and dash offline packages require valid manifest and every non-empty segment`() {
        val pkgDir = File(tempDir, "hls_pkg").apply { mkdirs() }
        val seg0 = File(pkgDir, "segment-00000.m4s").apply { writeBytes(ByteArray(128) { 1 }) }
        val seg1 = File(pkgDir, "segment-00001.m4s").apply { writeBytes(ByteArray(256) { 2 }) }
        val manifest = File(pkgDir, "playlist.m3u8").apply {
            writeText(
                """
                #EXTM3U
                #EXT-X-VERSION:7
                #EXT-X-TARGETDURATION:4
                #EXT-X-MAP:URI="segment-00000.m4s"
                #EXTINF:4.000,
                segment-00001.m4s
                #EXT-X-ENDLIST
                """.trimIndent(),
            )
        }
        assertTrue(DownloadStore.verifyHlsPackage(manifest))

        // Corrupt by emptying one segment -> must fail integrity check.
        seg1.writeBytes(ByteArray(0))
        assertFalse(DownloadStore.verifyHlsPackage(manifest))

        // Missing segment -> must fail integrity check.
        seg1.delete()
        assertFalse(DownloadStore.verifyHlsPackage(manifest))

        // Restore seg1 and delete init map -> must fail too.
        seg1.writeBytes(ByteArray(64) { 3 })
        assertTrue(DownloadStore.verifyHlsPackage(manifest))
        seg0.delete()
        assertFalse(DownloadStore.verifyHlsPackage(manifest))

        // Path traversal attempt -> must fail.
        manifest.writeText("#EXTM3U\n../outside.m4s\n#EXT-X-ENDLIST")
        assertFalse(DownloadStore.verifyHlsPackage(manifest))
    }

    @Test
    fun `interrupted transfer retains part file and resumes via http 206 range to exact file`() = runBlocking {
        val fullAudio = sampleFlacAudio(65_540)
        val splitAt = 16_384
        var capturedRangeHeader: String? = null

        val serverSocket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val serverThread = thread(start = true) {
            try {
                // Connection 1: Advertise full length, drop socket after splitAt bytes.
                serverSocket.accept().use { sock ->
                    readHttpRequestHeaders(sock.getInputStream())
                    val out = sock.getOutputStream()
                    val header =
                        "HTTP/1.1 200 OK\r\n" +
                            "Content-Type: audio/flac\r\n" +
                            "Content-Length: ${fullAudio.size}\r\n" +
                            "Connection: close\r\n\r\n"
                    out.write(header.toByteArray(Charsets.US_ASCII))
                    out.write(fullAudio, 0, splitAt)
                    out.flush()
                }
                // Connection 2: Honour Range request from partial offset with 206 Partial Content.
                serverSocket.accept().use { sock ->
                    val headers = readHttpRequestHeaders(sock.getInputStream())
                    capturedRangeHeader = headers.entries.firstOrNull { it.key.equals("range", ignoreCase = true) }?.value
                    val offset = Regex("""bytes=(\d+)-""").find(capturedRangeHeader.orEmpty())
                        ?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    val remaining = fullAudio.size - offset
                    val out = sock.getOutputStream()
                    val header =
                        "HTTP/1.1 206 Partial Content\r\n" +
                            "Content-Type: audio/flac\r\n" +
                            "Content-Range: bytes $offset-${fullAudio.lastIndex}/${fullAudio.size}\r\n" +
                            "Content-Length: $remaining\r\n" +
                            "Connection: close\r\n\r\n"
                    out.write(header.toByteArray(Charsets.US_ASCII))
                    out.write(fullAudio, offset, remaining)
                    out.flush()
                }
            } catch (_: Exception) {
            }
        }

        try {
            val url = "http://127.0.0.1:${serverSocket.localPort}/track.flac"
            val partFile = File(tempDir, "resume.part")
            val metaFile = File(tempDir, "resume.meta")
            val resumeKey = "src:flac:resume_vid"

            // First attempt gets interrupted mid-transfer.
            var interruption: Throwable? = null
            try {
                Downloader.fetchDirectToFile(
                    url = url,
                    headers = emptyMap(),
                    partFile = partFile,
                    metaFile = metaFile,
                    resumeKey = resumeKey,
                    onProgress = { _, _ -> },
                )
            } catch (t: Throwable) {
                interruption = t
            }
            assertTrue("Expected IO interruption on dropped stream", interruption is IOException)
            assertTrue(Downloads.isRetryableDownloadFailure(interruption))
            assertEquals(splitAt.toLong(), partFile.length())

            // Reconnect/retry resumes seamlessly from offset 16384.
            val finalBytes = Downloader.fetchDirectToFile(
                url = url,
                headers = emptyMap(),
                partFile = partFile,
                metaFile = metaFile,
                resumeKey = resumeKey,
                onProgress = { _, _ -> },
            )
            assertEquals("bytes=$splitAt-", capturedRangeHeader)
            assertEquals(fullAudio.size.toLong(), finalBytes)
            assertEquals(fullAudio.size.toLong(), partFile.length())
            assertArrayEquals(fullAudio, partFile.readBytes())
            assertTrue(DownloadStore.verifyFileIntegrity(partFile, "flac"))
        } finally {
            runCatching { serverSocket.close() }
            serverThread.join(2_000)
        }
    }

    @Test
    fun `when server ignores range with 200 ok part file restarts cleanly without corrupt prefix`() = runBlocking {
        val fullAudio = sampleFlacAudio(12_288)
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write(fullAudio)),
        )
        server.start()
        try {
            val partFile = File(tempDir, "overwrite.part").apply {
                writeBytes(fullAudio.copyOfRange(0, 4096))
            }
            val metaFile = File(tempDir, "overwrite.meta")
            DownloadStore.writePartMeta(metaFile, "src:flac:vid_200", fullAudio.size.toLong())

            val written = Downloader.fetchDirectToFile(
                url = server.url("/song.flac").toString(),
                headers = emptyMap(),
                partFile = partFile,
                metaFile = metaFile,
                resumeKey = "src:flac:vid_200",
                onProgress = { _, _ -> },
            )
            val req = server.takeRequest()
            assertEquals("bytes=4096-", req.getHeader("Range"))
            assertEquals(fullAudio.size.toLong(), written)
            assertArrayEquals(fullAudio, partFile.readBytes())
            assertTrue(DownloadStore.verifyFileIntegrity(partFile, "flac"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `retry classifier separates transient network failures from permanent or storage errors`() {
        assertTrue(Downloads.isRetryableDownloadFailure(EOFException("unexpected end")))
        assertTrue(Downloads.isRetryableDownloadFailure(Downloader.DownloadHttpException(503, "HTTP 503")))
        assertTrue(Downloads.isRetryableDownloadFailure(Downloader.DownloadHttpException(429, "HTTP 429")))
        assertFalse(Downloads.isRetryableDownloadFailure(Downloader.DownloadHttpException(404, "HTTP 404")))
        assertFalse(Downloads.isRetryableDownloadFailure(DownloadStore.InsufficientSpaceException("disk full")))

        NetworkMonitor.setOfflineForTest(true)
        assertTrue(Downloads.isRetryableDownloadFailure(IllegalStateException("failed offline")))
    }

    private fun readHttpRequestHeaders(input: java.io.InputStream): Map<String, String> {
        val baos = ByteArrayOutputStream()
        var state = 0
        while (true) {
            val b = input.read()
            if (b == -1) break
            baos.write(b)
            state = when (state) {
                0 -> if (b == '\r'.code) 1 else 0
                1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                2 -> if (b == '\r'.code) 3 else 0
                3 -> if (b == '\n'.code) break else 0
                else -> 0
            }
        }
        val lines = baos.toString(Charsets.US_ASCII.name()).split("\r\n")
        val headers = linkedMapOf<String, String>()
        lines.drop(1).forEach { line ->
            val colon = line.indexOf(':')
            if (colon > 0) {
                headers[line.substring(0, colon).trim()] = line.substring(colon + 1).trim()
            }
        }
        return headers
    }
}
