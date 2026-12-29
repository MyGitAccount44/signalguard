package com.tgspamshield.data.aigif

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class NvidiaNimAiGifClientTest {

    private lateinit var tempDir: File
    private var server: LocalHttpServer? = null

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("nvidia-aigif-test").toFile()
    }

    @After
    fun tearDown() {
        server?.close()
        server = null
        tempDir.deleteRecursively()
    }

    @Test
    fun defaultEndpointsUseHyphenatedFlux3PrimaryAndFlux2Fallback() {
        assertEquals(
            "https://ai.api.nvidia.com/v1/genai/black-forest-labs/flux-3-image-klein",
            NvidiaNimAiGifClient.DEFAULT_ENDPOINT,
        )
        assertEquals(
            "https://ai.api.nvidia.com/v1/genai/black-forest-labs/flux.2-klein-4b",
            NvidiaNimAiGifClient.FALLBACK_ENDPOINT,
        )
    }

    @Test
    fun buildRequestBodyJsonHasWidth768Height768SeedAndOmitsModeAndSteps() {
        val raw = NvidiaNimAiGifClient.buildRequestBodyJson("dancing cat", seed = 12345)
        val json = JSONObject(raw)

        assertEquals("dancing cat", json.getString("prompt"))
        assertEquals(768, json.getInt("width"))
        assertEquals(768, json.getInt("height"))
        assertEquals(12345, json.getInt("seed"))
        assertFalse(json.has("mode"))
        assertFalse(json.has("steps"))
    }

    @Test
    fun generateSendsRequiredHeadersFallsBackOn404AndDecodesArtifactsBase64() = runTest {
        val pngBase64 = Base64.encodeToString(createTestSpritePngBytes(), Base64.NO_WRAP)
        val successJson = JSONObject().apply {
            put("artifacts", JSONArray().put(JSONObject().put("base64", pngBase64)))
        }.toString().toByteArray()

        val primaryHits = AtomicInteger(0)
        val fallbackHits = AtomicInteger(0)
        val capturedRequests = CopyOnWriteArrayList<CapturedRequest>()

        val localServer = LocalHttpServer { req ->
            capturedRequests.add(req)
            when (req.path) {
                "/primary" -> {
                    primaryHits.incrementAndGet()
                    LocalHttpResponse(404, "application/json", """{"detail":"Not Found"}""".toByteArray())
                }
                "/fallback" -> {
                    fallbackHits.incrementAndGet()
                    LocalHttpResponse(200, "application/json", successJson)
                }
                else -> LocalHttpResponse(404, "text/plain", ByteArray(0))
            }
        }
        server = localServer

        val base = "http://127.0.0.1:${localServer.port}"
        val client = NvidiaNimAiGifClient(
            cacheRootDir = tempDir,
            endpointUrl = "$base/primary",
            fallbackEndpointUrl = "$base/fallback",
        )

        val result = client.generate(
            prompt = "cyber fox",
            apiKey = "nvapi-test-key",
            count = 2,
            onProgress = { _, _ -> },
        )

        assertTrue("Expected success, got ${result.exceptionOrNull()}", result.isSuccess)
        val candidates = result.getOrThrow()
        assertEquals(2, candidates.size)
        assertEquals(2, primaryHits.get())
        assertEquals(2, fallbackHits.get())

        capturedRequests.forEach { req ->
            assertEquals("Bearer nvapi-test-key", req.headers["authorization"])
            assertEquals("application/json", req.headers["content-type"])
            assertEquals("application/json", req.headers["accept"])
            val bodyJson = JSONObject(req.body)
            assertEquals(768, bodyJson.getInt("width"))
            assertEquals(768, bodyJson.getInt("height"))
            assertTrue(bodyJson.has("seed"))
            assertFalse(bodyJson.has("mode"))
            assertFalse(bodyJson.has("steps"))
        }

        candidates.forEach { candidate ->
            assertTrue(File(candidate.localGifPath).exists())
            assertTrue(candidate.sizeBytes > 0L)
        }
    }

    @Test
    fun primary401DoesNotFallBackAndFormatsAuthErrorWithoutLeakingKey() = runTest {
        val fallbackHits = AtomicInteger(0)
        val localServer = LocalHttpServer { req ->
            when (req.path) {
                "/primary" -> LocalHttpResponse(
                    401,
                    "application/json",
                    """{"detail":"Unauthorized for nvapi-secret-xyz"}""".toByteArray(),
                )
                "/fallback" -> {
                    fallbackHits.incrementAndGet()
                    LocalHttpResponse(200, "application/json", ByteArray(0))
                }
                else -> LocalHttpResponse(404, "text/plain", ByteArray(0))
            }
        }
        server = localServer

        val base = "http://127.0.0.1:${localServer.port}"
        val client = NvidiaNimAiGifClient(
            cacheRootDir = tempDir,
            endpointUrl = "$base/primary",
            fallbackEndpointUrl = "$base/fallback",
        )

        val result = client.generate(
            prompt = "neon cat",
            apiKey = "nvapi-secret-xyz",
            count = 2,
            onProgress = { _, _ -> },
        )

        assertTrue(result.isFailure)
        assertEquals(0, fallbackHits.get())
        val msg = result.exceptionOrNull()?.message.orEmpty()
        assertFalse(msg.contains("nvapi-secret-xyz"))
        assertEquals(
            "Invalid or unauthorized NVIDIA NIM (FLUX 3) API key. Check your key in Settings → AI GIF.",
            msg,
        )
    }

    @Test
    fun extractBase64ImageSupportsTopLevelImageFieldWithDataUriPrefix() {
        val json = """{"image":"data:image/png;base64,QUJDRA=="}"""
        assertEquals("QUJDRA==", NvidiaNimAiGifClient.extractBase64Image(json))
    }

    private fun createTestSpritePngBytes(): ByteArray {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.GREEN)
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    private data class CapturedRequest(
        val path: String,
        val headers: Map<String, String>,
        val body: String,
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

        private val acceptThread = thread(isDaemon = true, name = "nvidia-test-http") {
            while (running) {
                val socket = runCatching { serverSocket.accept() }.getOrNull() ?: break
                thread(isDaemon = true, name = "nvidia-test-conn") {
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
                val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
                val body = if (contentLength > 0) {
                    val buf = CharArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = input.read(buf, read, contentLength - read)
                        if (n <= 0) break
                        read += n
                    }
                    String(buf, 0, read)
                } else {
                    ""
                }

                val response = handler(CapturedRequest(path, headers, body))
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
