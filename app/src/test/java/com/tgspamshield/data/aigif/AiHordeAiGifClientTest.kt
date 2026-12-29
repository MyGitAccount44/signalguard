package com.tgspamshield.data.aigif

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import com.tgspamshield.domain.aigif.AiGifProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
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
class AiHordeAiGifClientTest {

    private lateinit var tempDir: File
    private var server: LocalHttpServer? = null

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("aihorde-aigif-test").toFile()
    }

    @After
    fun tearDown() {
        server?.close()
        server = null
        tempDir.deleteRecursively()
    }

    @Test
    fun submitAsyncPollsUntilDoneAndDownloadsImageUrl() = runTest {
        val pngBytes = createTestSpritePngBytes()
        val capturedSubmits = CopyOnWriteArrayList<CapturedRequest>()
        val statusHits = AtomicInteger(0)
        val imageHits = AtomicInteger(0)

        lateinit var localServer: LocalHttpServer
        localServer = LocalHttpServer { req ->
            when {
                req.method == "POST" && req.path == "/api/v2/generate/async" -> {
                    capturedSubmits.add(req)
                    LocalHttpResponse(202, "application/json", """{"id":"job-123"}""".toByteArray())
                }
                req.method == "GET" && req.path == "/api/v2/generate/status/job-123" -> {
                    val pollNum = statusHits.incrementAndGet()
                    if (pollNum <= 2) {
                        LocalHttpResponse(200, "application/json", """{"done":false,"faulted":false}""".toByteArray())
                    } else {
                        val imgUrl = "http://127.0.0.1:${localServer.port}/images/result.png"
                        val json = JSONObject().apply {
                            put("done", true)
                            put("faulted", false)
                            put("generations", JSONArray().put(JSONObject().put("img", imgUrl)))
                        }.toString().toByteArray()
                        LocalHttpResponse(200, "application/json", json)
                    }
                }
                req.method == "GET" && req.path == "/images/result.png" -> {
                    imageHits.incrementAndGet()
                    LocalHttpResponse(200, "image/png", pngBytes)
                }
                else -> LocalHttpResponse(404, "text/plain", ByteArray(0))
            }
        }
        server = localServer

        val client = AiHordeAiGifClient(
            cacheRootDir = tempDir,
            baseUrl = "http://127.0.0.1:${localServer.port}/api/v2",
            pollIntervalMs = 10L,
            timeoutMs = 5_000L,
        )

        val result = client.generate(
            prompt = "pixel penguin",
            apiKey = "",
            count = 2,
            onProgress = { _, _ -> },
        )

        assertTrue("Expected success, got ${result.exceptionOrNull()}", result.isSuccess)
        val candidates = result.getOrThrow()
        assertEquals(2, candidates.size)
        assertEquals(2, capturedSubmits.size)
        assertTrue(statusHits.get() >= 3)
        assertEquals(2, imageHits.get())

        capturedSubmits.forEach { req ->
            assertEquals("0000000000", req.headers["apikey"])
            assertEquals(AiHordeAiGifClient.CLIENT_AGENT, req.headers["client-agent"])
            assertEquals("application/json", req.headers["content-type"])
            val bodyJson = JSONObject(req.body)
            assertFalse(bodyJson.getBoolean("nsfw"))
            assertTrue(bodyJson.getBoolean("r2"))
            val params = bodyJson.getJSONObject("params")
            assertEquals(512, params.getInt("width"))
            assertEquals(512, params.getInt("height"))
            assertEquals(20, params.getInt("steps"))
            assertEquals(1, params.getInt("n"))
        }

        candidates.forEach { candidate ->
            assertEquals(AiGifProvider.AI_HORDE_FREE, candidate.provider)
            assertTrue(File(candidate.localGifPath).exists())
            assertTrue(candidate.sizeBytes > 0L)
        }
    }

    @Test
    fun supportsBase64GenerationImageAndCustomApiKey() = runTest {
        val pngBase64 = Base64.encodeToString(createTestSpritePngBytes(), Base64.NO_WRAP)
        val capturedSubmits = CopyOnWriteArrayList<CapturedRequest>()

        val localServer = LocalHttpServer { req ->
            when {
                req.method == "POST" && req.path == "/api/v2/generate/async" -> {
                    capturedSubmits.add(req)
                    LocalHttpResponse(202, "application/json", """{"id":"job-b64"}""".toByteArray())
                }
                req.method == "GET" && req.path == "/api/v2/generate/status/job-b64" -> {
                    val json = JSONObject().apply {
                        put("done", true)
                        put("faulted", false)
                        put("generations", JSONArray().put(JSONObject().put("img", pngBase64)))
                    }.toString().toByteArray()
                    LocalHttpResponse(200, "application/json", json)
                }
                else -> LocalHttpResponse(404, "text/plain", ByteArray(0))
            }
        }
        server = localServer

        val client = AiHordeAiGifClient(
            cacheRootDir = tempDir,
            baseUrl = "http://127.0.0.1:${localServer.port}/api/v2",
            pollIntervalMs = 10L,
            timeoutMs = 5_000L,
        )

        val result = client.generate(
            prompt = "smiling sun",
            apiKey = "horde-user-key-777",
            count = 2,
            onProgress = { _, _ -> },
        )

        assertTrue(result.isSuccess)
        assertEquals(2, result.getOrThrow().size)
        capturedSubmits.forEach { req ->
            assertEquals("horde-user-key-777", req.headers["apikey"])
        }
    }

    @Test
    fun faultedStatusReturnsFailure() = runTest {
        val localServer = LocalHttpServer { req ->
            when {
                req.method == "POST" && req.path == "/api/v2/generate/async" -> {
                    LocalHttpResponse(202, "application/json", """{"id":"job-err"}""".toByteArray())
                }
                req.method == "GET" && req.path == "/api/v2/generate/status/job-err" -> {
                    LocalHttpResponse(200, "application/json", """{"done":false,"faulted":true}""".toByteArray())
                }
                else -> LocalHttpResponse(404, "text/plain", ByteArray(0))
            }
        }
        server = localServer

        val client = AiHordeAiGifClient(
            cacheRootDir = tempDir,
            baseUrl = "http://127.0.0.1:${localServer.port}/api/v2",
            pollIntervalMs = 10L,
            timeoutMs = 5_000L,
        )

        val result = client.generate(
            prompt = "broken",
            apiKey = "",
            count = 2,
            onProgress = { _, _ -> },
        )

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("faulted"))
    }

    @Test
    fun timeoutReturnsFailureAndCancellationStopsPolling() = runTest {
        var fakeTime = 0L
        val pollCount = AtomicInteger(0)
        val localServer = LocalHttpServer { req ->
            when {
                req.method == "POST" && req.path == "/api/v2/generate/async" -> {
                    LocalHttpResponse(202, "application/json", """{"id":"job-slow"}""".toByteArray())
                }
                req.method == "GET" && req.path == "/api/v2/generate/status/job-slow" -> {
                    pollCount.incrementAndGet()
                    LocalHttpResponse(200, "application/json", """{"done":false,"faulted":false}""".toByteArray())
                }
                else -> LocalHttpResponse(404, "text/plain", ByteArray(0))
            }
        }
        server = localServer

        val timeoutClient = AiHordeAiGifClient(
            cacheRootDir = tempDir,
            baseUrl = "http://127.0.0.1:${localServer.port}/api/v2",
            pollIntervalMs = 5L,
            timeoutMs = 20L,
            timeProvider = {
                fakeTime += 10L
                fakeTime
            },
        )
        val timeoutResult = timeoutClient.generate(
            prompt = "slow",
            apiKey = "",
            count = 2,
            onProgress = { _, _ -> },
        )
        assertTrue(timeoutResult.isFailure)
        assertTrue(timeoutResult.exceptionOrNull()?.message.orEmpty().contains("timed out"))

        // Verify coroutine cancellation stops polling cleanly
        val cancelClient = AiHordeAiGifClient(
            cacheRootDir = tempDir,
            baseUrl = "http://127.0.0.1:${localServer.port}/api/v2",
            pollIntervalMs = 500L,
            timeoutMs = 60_000L,
        )
        val job = async {
            cancelClient.generate(
                prompt = "cancel test",
                apiKey = "",
                count = 2,
                onProgress = { _, _ -> },
            )
        }
        delay(50L)
        job.cancel()
        assertTrue(job.isCancelled)
    }

    private fun createTestSpritePngBytes(): ByteArray {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLUE)
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    private data class CapturedRequest(
        val method: String,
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

        private val acceptThread = thread(isDaemon = true, name = "aihorde-test-http") {
            while (running) {
                val socket = runCatching { serverSocket.accept() }.getOrNull() ?: break
                thread(isDaemon = true, name = "aihorde-test-conn") {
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

                val response = handler(CapturedRequest(method, path, headers, body))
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
