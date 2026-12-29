package com.tgspamshield.data.aigif

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import com.tgspamshield.domain.aigif.AiGifProvider
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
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
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
class CompositeAiGifGeneratorTest {

    private lateinit var tempDir: File
    private var server: LocalHttpServer? = null

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("composite-aigif-test").toFile()
    }

    @After
    fun tearDown() {
        server?.close()
        server = null
        tempDir.deleteRecursively()
    }

    @Test
    fun zeroKeyProvidersSucceedWithBlankApiKeyWhileKeyedProvidersRejectBlankKey() = runTest {
        val pngBytes = createTestSpritePngBytes()
        val pngBase64 = Base64.encodeToString(pngBytes, Base64.NO_WRAP)

        val localServer = LocalHttpServer { method, path ->
            when {
                method == "GET" && path.startsWith("/pollinations/") ->
                    LocalHttpResponse(200, "image/png", pngBytes)
                method == "POST" && path == "/horde/generate/async" ->
                    LocalHttpResponse(202, "application/json", """{"id":"horde-1"}""".toByteArray())
                method == "GET" && path == "/horde/generate/status/horde-1" ->
                    LocalHttpResponse(
                        200,
                        "application/json",
                        JSONObject().apply {
                            put("done", true)
                            put("faulted", false)
                            put("generations", JSONArray().put(JSONObject().put("img", pngBase64)))
                        }.toString().toByteArray(),
                    )
                method == "POST" && path == "/nvidia" ->
                    LocalHttpResponse(
                        200,
                        "application/json",
                        JSONObject().apply {
                            put("artifacts", JSONArray().put(JSONObject().put("base64", pngBase64)))
                        }.toString().toByteArray(),
                    )
                else -> LocalHttpResponse(404, "text/plain", ByteArray(0))
            }
        }
        server = localServer
        val base = "http://127.0.0.1:${localServer.port}"

        val generator = CompositeAiGifGenerator(
            cacheRootDir = tempDir,
            nvidiaClient = NvidiaNimAiGifClient(tempDir, endpointUrl = "$base/nvidia", fallbackEndpointUrl = ""),
            pollinationsClient = PollinationsAiGifClient(tempDir, authBaseUrl = "$base/pollinations", freeBaseUrl = "$base/pollinations"),
            aiHordeClient = AiHordeAiGifClient(tempDir, baseUrl = "$base/horde", pollIntervalMs = 5L),
        )

        // Zero-key providers succeed with blank API key
        val pollinationsResult = generator.generate(
            prompt = "happy cat",
            provider = AiGifProvider.POLLINATIONS_FREE,
            apiKey = "",
            count = 2,
        )
        assertTrue("Pollinations failed: ${pollinationsResult.exceptionOrNull()}", pollinationsResult.isSuccess)
        assertEquals(AiGifProvider.POLLINATIONS_FREE, pollinationsResult.getOrThrow().first().provider)

        val hordeResult = generator.generate(
            prompt = "happy dog",
            provider = AiGifProvider.AI_HORDE_FREE,
            apiKey = "   ",
            count = 2,
        )
        assertTrue("AI Horde failed: ${hordeResult.exceptionOrNull()}", hordeResult.isSuccess)
        assertEquals(AiGifProvider.AI_HORDE_FREE, hordeResult.getOrThrow().first().provider)

        // Key-required providers fail with blank API key
        val nvidiaBlank = generator.generate(
            prompt = "happy fox",
            provider = AiGifProvider.NVIDIA_FLUX,
            apiKey = "",
            count = 2,
        )
        assertTrue(nvidiaBlank.isFailure)
        assertEquals("API key is required", nvidiaBlank.exceptionOrNull()?.message)

        // NVIDIA succeeds with non-blank key
        val nvidiaOk = generator.generate(
            prompt = "happy fox",
            provider = AiGifProvider.NVIDIA_FLUX,
            apiKey = "nvapi-valid",
            count = 2,
        )
        assertTrue(nvidiaOk.isSuccess)
        assertEquals(AiGifProvider.NVIDIA_FLUX, nvidiaOk.getOrThrow().first().provider)
    }

    private fun createTestSpritePngBytes(): ByteArray {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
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
        private val handler: (method: String, path: String) -> LocalHttpResponse,
    ) : Closeable {
        private val serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val port: Int = serverSocket.localPort

        @Volatile
        private var running = true

        private val acceptThread = thread(isDaemon = true, name = "composite-test-http") {
            while (running) {
                val socket = runCatching { serverSocket.accept() }.getOrNull() ?: break
                thread(isDaemon = true, name = "composite-test-conn") {
                    handleConnection(socket)
                }
            }
        }

        private fun handleConnection(socket: Socket) {
            socket.use { sock ->
                val input = sock.getInputStream().bufferedReader(Charsets.UTF_8)
                val requestLine = input.readLine() ?: return
                val parts = requestLine.split(" ")
                val method = parts.getOrNull(0) ?: "GET"
                val path = parts.getOrNull(1) ?: "/"
                var contentLength = 0
                while (true) {
                    val line = input.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Content-Length:", ignoreCase = true)) {
                        contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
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

                val response = handler(method, path)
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
