package com.tgspamshield.data.aigif

import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
class HuggingFaceAiGifClientTest {

    private lateinit var tempDir: File
    private var server: LocalHttpServer? = null

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("hf-aigif-test").toFile()
    }

    @After
    fun tearDown() {
        server?.close()
        server = null
        tempDir.deleteRecursively()
    }

    @Test
    fun defaultAndFallbackEndpointsUseActiveNonDeprecatedUrls() {
        assertEquals(
            "https://router.huggingface.co/hf-inference/models/stabilityai/stable-diffusion-3-medium-diffusers",
            HuggingFaceAiGifClient.DEFAULT_ENDPOINT,
        )
        assertEquals(
            "https://router.huggingface.co/fal-ai/fal-ai/flux/schnell",
            HuggingFaceAiGifClient.FALLBACK_ENDPOINT,
        )
        val defaultClient = HuggingFaceAiGifClient(cacheRootDir = tempDir)
        assertEquals(HuggingFaceAiGifClient.DEFAULT_ENDPOINT, defaultClient.endpointUrl)
        assertEquals(HuggingFaceAiGifClient.FALLBACK_ENDPOINT, defaultClient.fallbackEndpointUrl)
    }

    @Test
    fun primarySuccessDoesNotCallFallbackEndpoint() {
        val primaryHits = AtomicInteger(0)
        val fallbackHits = AtomicInteger(0)
        val expectedBytes = byteArrayOf(1, 2, 3, 4, 5)

        val localServer = LocalHttpServer { path ->
            when (path) {
                "/primary" -> {
                    primaryHits.incrementAndGet()
                    LocalHttpResponse(200, "image/png", expectedBytes)
                }
                "/fallback" -> {
                    fallbackHits.incrementAndGet()
                    LocalHttpResponse(200, "image/png", expectedBytes)
                }
                else -> LocalHttpResponse(404, "text/plain", "not found".toByteArray())
            }
        }
        server = localServer

        val base = "http://127.0.0.1:${localServer.port}"
        val client = HuggingFaceAiGifClient(
            cacheRootDir = tempDir,
            endpointUrl = "$base/primary",
            fallbackEndpointUrl = "$base/fallback",
        )

        val actual = client.requestImageBytes("dancing cat", "hf-key-123")
        assertArrayEquals(expectedBytes, actual)
        assertEquals(1, primaryHits.get())
        assertEquals(0, fallbackHits.get())
    }

    @Test
    fun primary404_410_403FallBackToSecondaryEndpoint() {
        for (statusCode in listOf(404, 410, 403)) {
            val primaryHits = AtomicInteger(0)
            val fallbackHits = AtomicInteger(0)
            val expectedBytes = byteArrayOf(9, 8, 7, statusCode.toByte())

            LocalHttpServer { path ->
                when (path) {
                    "/primary" -> {
                        primaryHits.incrementAndGet()
                        LocalHttpResponse(
                            statusCode,
                            "application/json",
                            """{"error":"Model endpoint error $statusCode"}""".toByteArray(),
                        )
                    }
                    "/fallback" -> {
                        fallbackHits.incrementAndGet()
                        LocalHttpResponse(200, "image/png", expectedBytes)
                    }
                    else -> LocalHttpResponse(404, "text/plain", ByteArray(0))
                }
            }.use { localServer ->
                val base = "http://127.0.0.1:${localServer.port}"
                val client = HuggingFaceAiGifClient(
                    cacheRootDir = tempDir,
                    endpointUrl = "$base/primary",
                    fallbackEndpointUrl = "$base/fallback",
                )

                val actual = client.requestImageBytes("happy dog", "hf-key-123")
                assertArrayEquals("Fallback bytes mismatch for HTTP $statusCode", expectedBytes, actual)
                assertEquals(1, primaryHits.get())
                assertEquals(1, fallbackHits.get())
            }
        }
    }

    @Test
    fun primary401DoesNotFallBackAndFormatsAuthError() = runTest {
        val primaryHits = AtomicInteger(0)
        val fallbackHits = AtomicInteger(0)

        val localServer = LocalHttpServer { path ->
            when (path) {
                "/primary" -> {
                    primaryHits.incrementAndGet()
                    LocalHttpResponse(
                        401,
                        "application/json",
                        """{"error":"Invalid credentials"}""".toByteArray(),
                    )
                }
                "/fallback" -> {
                    fallbackHits.incrementAndGet()
                    LocalHttpResponse(200, "image/png", ByteArray(0))
                }
                else -> LocalHttpResponse(404, "text/plain", ByteArray(0))
            }
        }
        server = localServer

        val base = "http://127.0.0.1:${localServer.port}"
        val client = HuggingFaceAiGifClient(
            cacheRootDir = tempDir,
            endpointUrl = "$base/primary",
            fallbackEndpointUrl = "$base/fallback",
        )

        val result = client.generate(
            prompt = "neon cat",
            apiKey = "hf-bad-key",
            count = 2,
            onProgress = { _, _ -> },
        )

        assertTrue(result.isFailure)
        assertEquals(0, fallbackHits.get())
        assertTrue(primaryHits.get() >= 1)
        assertEquals(
            "Invalid or unauthorized Hugging Face (FLUX) API key. Check your key in Settings → AI GIF.",
            result.exceptionOrNull()?.message,
        )
    }

    @Test
    fun generateFallsBackOn410AndProducesValidGifFiles() = runTest {
        val pngBytes = createTestSpritePngBytes()
        val primaryHits = AtomicInteger(0)
        val fallbackHits = AtomicInteger(0)

        val localServer = LocalHttpServer { path ->
            when (path) {
                "/primary" -> {
                    primaryHits.incrementAndGet()
                    LocalHttpResponse(
                        410,
                        "application/json",
                        """{"error":"https://api-inference.huggingface.co is no longer supported"}""".toByteArray(),
                    )
                }
                "/fallback" -> {
                    fallbackHits.incrementAndGet()
                    LocalHttpResponse(200, "image/png", pngBytes)
                }
                else -> LocalHttpResponse(404, "text/plain", ByteArray(0))
            }
        }
        server = localServer

        val base = "http://127.0.0.1:${localServer.port}"
        val client = HuggingFaceAiGifClient(
            cacheRootDir = tempDir,
            endpointUrl = "$base/primary",
            fallbackEndpointUrl = "$base/fallback",
        )

        val progressUpdates = mutableListOf<Pair<Int, Int>>()
        val result = client.generate(
            prompt = "dancing cat",
            apiKey = "hf-valid-key",
            count = 2,
            onProgress = { completed, total -> progressUpdates.add(completed to total) },
        )

        assertTrue("Expected success, got ${result.exceptionOrNull()}", result.isSuccess)
        val candidates = result.getOrThrow()
        assertEquals(2, candidates.size)
        assertEquals(2, primaryHits.get())
        assertEquals(2, fallbackHits.get())
        assertEquals(2, progressUpdates.size)
        candidates.forEach { candidate ->
            val file = File(candidate.localGifPath)
            assertTrue(file.exists())
            assertTrue(candidate.sizeBytes > 0L)
        }
    }

    private fun createTestSpritePngBytes(): ByteArray {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.CYAN)
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    private data class LocalHttpResponse(
        val statusCode: Int,
        val contentType: String,
        val body: ByteArray,
    )

    private class LocalHttpServer(
        private val handler: (path: String) -> LocalHttpResponse,
    ) : Closeable {
        private val serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val port: Int = serverSocket.localPort
        @Volatile
        private var running = true

        private val acceptThread = thread(isDaemon = true, name = "test-http-server") {
            while (running) {
                val socket = runCatching { serverSocket.accept() }.getOrNull() ?: break
                thread(isDaemon = true, name = "test-http-conn") {
                    handleConnection(socket)
                }
            }
        }

        private fun handleConnection(socket: Socket) {
            socket.use { sock ->
                val input = sock.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                val requestLine = input.readLine() ?: return
                val path = requestLine.split(" ").getOrNull(1) ?: "/"
                var contentLength = 0
                while (true) {
                    val headerLine = input.readLine() ?: break
                    if (headerLine.isEmpty()) break
                    if (headerLine.startsWith("Content-Length:", ignoreCase = true)) {
                        contentLength = headerLine.substringAfter(':').trim().toIntOrNull() ?: 0
                    }
                }
                if (contentLength > 0) {
                    val buf = CharArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = input.read(buf, read, contentLength - read)
                        if (n <= 0) break
                        read += n
                    }
                }

                val response = handler(path)
                val out = sock.getOutputStream()
                val headers = buildString {
                    append("HTTP/1.1 ${response.statusCode} OK\r\n")
                    append("Content-Type: ${response.contentType}\r\n")
                    append("Content-Length: ${response.body.size}\r\n")
                    append("Connection: close\r\n")
                    append("\r\n")
                }.toByteArray(Charsets.ISO_8859_1)
                out.write(headers)
                out.write(response.body)
                out.flush()
            }
        }

        override fun close() {
            running = false
            runCatching { serverSocket.close() }
            runCatching { acceptThread.join(1_000) }
        }
    }
}
