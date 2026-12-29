package com.tgspamshield.data.aigif

import android.graphics.Bitmap
import android.graphics.Color
import com.tgspamshield.domain.aigif.AiGifProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
class PollinationsAiGifClientTest {

    private lateinit var tempDir: File
    private var server: LocalHttpServer? = null

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("pollinations-aigif-test").toFile()
    }

    @After
    fun tearDown() {
        server?.close()
        server = null
        tempDir.deleteRecursively()
    }

    @Test
    fun buildRequestUrlSwitchesBetweenZeroKeyAndAuthenticatedBaseUrls() {
        val client = PollinationsAiGifClient(cacheRootDir = tempDir)

        val freeUrl = client.buildRequestUrl("dancing cat", apiKey = "", seed = 77)
        assertTrue(freeUrl.startsWith("https://image.pollinations.ai/prompt/dancing%20cat?"))
        assertTrue(freeUrl.contains("width=512"))
        assertTrue(freeUrl.contains("height=512"))
        assertTrue(freeUrl.contains("seed=77"))
        assertTrue(freeUrl.contains("nologo=true"))

        val authUrl = client.buildRequestUrl("dancing cat", apiKey = "pol-key-123", seed = 88)
        assertTrue(authUrl.startsWith("https://gen.pollinations.ai/image/dancing%20cat?"))
        assertTrue(authUrl.contains("width=512"))
        assertTrue(authUrl.contains("height=512"))
        assertTrue(authUrl.contains("seed=88"))
        assertTrue(authUrl.contains("nologo=true"))
    }

    @Test
    fun zeroKeyModeUsesFreeEndpointWithoutAuthHeaderAndProducesCandidates() = runTest {
        val pngBytes = createTestSpritePngBytes()
        val capturedRequests = CopyOnWriteArrayList<CapturedRequest>()

        val localServer = LocalHttpServer { req ->
            capturedRequests.add(req)
            LocalHttpResponse(200, "image/png", pngBytes)
        }
        server = localServer

        val base = "http://127.0.0.1:${localServer.port}"
        val client = PollinationsAiGifClient(
            cacheRootDir = tempDir,
            authBaseUrl = "$base/auth",
            freeBaseUrl = "$base/free",
        )

        val result = client.generate(
            prompt = "happy otter",
            apiKey = "",
            count = 2,
            onProgress = { _, _ -> },
        )

        assertTrue("Expected success, got ${result.exceptionOrNull()}", result.isSuccess)
        val candidates = result.getOrThrow()
        assertEquals(2, candidates.size)
        assertEquals(2, capturedRequests.size)
        capturedRequests.forEach { req ->
            assertTrue("Expected /free path, got ${req.path}", req.path.startsWith("/free/"))
            assertTrue(req.path.contains("width=512&height=512"))
            assertTrue(req.path.contains("nologo=true"))
            assertNull(req.headers["authorization"])
        }
        candidates.forEach { candidate ->
            assertEquals(AiGifProvider.POLLINATIONS_FREE, candidate.provider)
            assertTrue(File(candidate.localGifPath).exists())
        }
    }

    @Test
    fun optionalKeyModeUsesAuthEndpointWithBearerHeader() = runTest {
        val pngBytes = createTestSpritePngBytes()
        val capturedRequests = CopyOnWriteArrayList<CapturedRequest>()

        val localServer = LocalHttpServer { req ->
            capturedRequests.add(req)
            LocalHttpResponse(200, "image/jpeg", pngBytes)
        }
        server = localServer

        val base = "http://127.0.0.1:${localServer.port}"
        val client = PollinationsAiGifClient(
            cacheRootDir = tempDir,
            authBaseUrl = "$base/auth",
            freeBaseUrl = "$base/free",
        )

        val result = client.generate(
            prompt = "space whale",
            apiKey = "pol-secret-999",
            count = 2,
            onProgress = { _, _ -> },
        )

        assertTrue(result.isSuccess)
        assertEquals(2, capturedRequests.size)
        capturedRequests.forEach { req ->
            assertTrue("Expected /auth path, got ${req.path}", req.path.startsWith("/auth/"))
            assertEquals("Bearer pol-secret-999", req.headers["authorization"])
        }
    }

    @Test
    fun zeroKeyPartial429ReturnsSucceededCandidatesWithoutFailingWholeBatch() = runTest {
        val pngBytes = createTestSpritePngBytes()
        val hitCounter = AtomicInteger(0)

        val localServer = LocalHttpServer {
            val n = hitCounter.incrementAndGet()
            if (n <= 2) {
                LocalHttpResponse(200, "image/png", pngBytes)
            } else {
                LocalHttpResponse(429, "application/json", """{"error":"Rate limit"}""".toByteArray())
            }
        }
        server = localServer

        val base = "http://127.0.0.1:${localServer.port}"
        val client = PollinationsAiGifClient(
            cacheRootDir = tempDir,
            authBaseUrl = "$base/auth",
            freeBaseUrl = "$base/free",
        )

        val progressUpdates = mutableListOf<Pair<Int, Int>>()
        val result = client.generate(
            prompt = "bouncing frog",
            apiKey = "",
            count = 3,
            onProgress = { completed, total -> progressUpdates.add(completed to total) },
        )

        assertTrue("Expected partial success, got ${result.exceptionOrNull()}", result.isSuccess)
        assertEquals(2, result.getOrThrow().size)
        assertEquals(3, progressUpdates.size)
    }

    @Test
    fun all429ReturnsFriendlyRateLimitError() = runTest {
        val localServer = LocalHttpServer {
            LocalHttpResponse(429, "application/json", """{"error":"Too many requests"}""".toByteArray())
        }
        server = localServer

        val base = "http://127.0.0.1:${localServer.port}"
        val client = PollinationsAiGifClient(
            cacheRootDir = tempDir,
            authBaseUrl = "$base/auth",
            freeBaseUrl = "$base/free",
        )

        val result = client.generate(
            prompt = "frog",
            apiKey = "",
            count = 2,
            onProgress = { _, _ -> },
        )

        assertTrue(result.isFailure)
        assertEquals(
            "Rate limit reached on Pollinations (No Key). Please wait a moment and try again.",
            result.exceptionOrNull()?.message,
        )
        assertFalse(result.exceptionOrNull()?.message.orEmpty().contains("127.0.0.1"))
    }

    private fun createTestSpritePngBytes(): ByteArray {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.YELLOW)
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    private data class CapturedRequest(
        val path: String,
        val headers: Map<String, String>,
    )

    private data class LocalHttpResponse(
        val statusCode: Int,
        val contentType: String,
        val body: ByteArray,
    )

    private class LocalHttpServer(
        private val handler: (CapturedRequest) -> LocalHttpResponse,
    ) : Closeable {
        private val serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val port: Int = serverSocket.localPort

        @Volatile
        private var running = true

        private val acceptThread = thread(isDaemon = true, name = "pollinations-test-http") {
            while (running) {
                val socket = runCatching { serverSocket.accept() }.getOrNull() ?: break
                thread(isDaemon = true, name = "pollinations-test-conn") {
                    handleConnection(socket)
                }
            }
        }

        private fun handleConnection(socket: Socket) {
            socket.use { sock ->
                val input = sock.getInputStream().bufferedReader(Charsets.UTF_8)
                val requestLine = input.readLine() ?: return
                val path = requestLine.split(" ").getOrNull(1) ?: "/"
                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = input.readLine() ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        headers[line.substring(0, idx).trim().lowercase()] =
                            line.substring(idx + 1).trim()
                    }
                }

                val response = handler(CapturedRequest(path, headers))
                val out = sock.getOutputStream()
                val headerBytes = buildString {
                    append("HTTP/1.1 ${response.statusCode} OK\r\n")
                    append("Content-Type: ${response.contentType}\r\n")
                    append("Content-Length: ${response.body.size}\r\n")
                    append("Connection: close\r\n")
                    append("\r\n")
                }.toByteArray(Charsets.ISO_8859_1)
                out.write(headerBytes)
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
