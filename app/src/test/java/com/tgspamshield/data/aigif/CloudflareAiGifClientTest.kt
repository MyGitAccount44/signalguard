package com.tgspamshield.data.aigif

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import kotlinx.coroutines.test.runTest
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
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
class CloudflareAiGifClientTest {

    private lateinit var tempDir: File
    private var server: LocalHttpServer? = null

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("cf-aigif-test").toFile()
    }

    @After
    fun tearDown() {
        server?.close()
        server = null
        tempDir.deleteRecursively()
    }

    @Test
    fun buildRequestBodyJsonUsesStepsFourAndOmitsNumSteps() {
        val raw = CloudflareAiGifClient.buildRequestBodyJson("dancing cat")
        val json = JSONObject(raw)

        assertEquals("dancing cat", json.getString("prompt"))
        assertEquals(4, json.getInt("steps"))
        assertFalse(json.has("num_steps"))
    }

    @Test
    fun generateSendsStepsFourWithoutNumStepsAndProducesGifCandidates() = runTest {
        val pngBase64 = Base64.encodeToString(createTestSpritePngBytes(), Base64.NO_WRAP)
        val responseJson = JSONObject().apply {
            put("success", true)
            put("result", JSONObject().apply { put("image", pngBase64) })
        }.toString().toByteArray()
        val capturedBodies = CopyOnWriteArrayList<String>()

        val localServer = LocalHttpServer { _, requestBody ->
            capturedBodies.add(requestBody)
            LocalHttpResponse(200, "application/json", responseJson)
        }
        server = localServer

        val client = CloudflareAiGifClient(
            cacheRootDir = tempDir,
            baseUrl = "http://127.0.0.1:${localServer.port}/accounts",
        )

        val result = client.generate(
            prompt = "happy robot",
            accountId = "acct-123",
            apiKey = "cf-token-456",
            count = 2,
            onProgress = { _, _ -> },
        )

        assertTrue("Expected success, got ${result.exceptionOrNull()}", result.isSuccess)
        assertEquals(2, result.getOrThrow().size)
        assertEquals(2, capturedBodies.size)
        capturedBodies.forEach { body ->
            val parsed = JSONObject(body)
            assertEquals(4, parsed.getInt("steps"))
            assertFalse(parsed.has("num_steps"))
            assertTrue(parsed.getString("prompt").contains("happy robot"))
        }
    }

    private fun createTestSpritePngBytes(): ByteArray {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.MAGENTA)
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
        private val handler: (path: String, requestBody: String) -> LocalHttpResponse,
    ) : Closeable {
        private val serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val port: Int = serverSocket.localPort
        @Volatile
        private var running = true

        private val acceptThread = thread(isDaemon = true, name = "cf-test-http-server") {
            while (running) {
                val socket = runCatching { serverSocket.accept() }.getOrNull() ?: break
                thread(isDaemon = true, name = "cf-test-http-conn") {
                    handleConnection(socket)
                }
            }
        }

        private fun handleConnection(socket: Socket) {
            socket.use { sock ->
                val input = sock.getInputStream().bufferedReader(Charsets.UTF_8)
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
                val bodyStr = if (contentLength > 0) {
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

                val response = handler(path, bodyStr)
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
