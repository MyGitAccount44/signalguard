package com.tgspamshield.data.aigif

import android.graphics.BitmapFactory
import com.tgspamshield.domain.aigif.AiGifCandidate
import com.tgspamshield.domain.aigif.AiGifErrorFormatter
import com.tgspamshield.domain.aigif.AiGifProvider
import com.tgspamshield.domain.aigif.clampAiGifCount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID
import kotlin.random.Random

class PollinationsAiGifClient(
    private val cacheRootDir: File,
    internal val authBaseUrl: String = DEFAULT_AUTH_BASE_URL,
    internal val freeBaseUrl: String = DEFAULT_FREE_BASE_URL,
) {
    suspend fun generate(
        prompt: String,
        apiKey: String,
        count: Int,
        onProgress: (completed: Int, total: Int) -> Unit,
    ): Result<List<AiGifCandidate>> = coroutineScope {
        val cleanPrompt = prompt.trim()
        val cleanKey = apiKey.trim()
        val targetCount = clampAiGifCount(count)
        if (cleanPrompt.isEmpty()) {
            return@coroutineScope Result.failure(IllegalArgumentException("Prompt is empty"))
        }

        val outputDir = File(cacheRootDir, "aigif").apply { mkdirs() }
        val progressMutex = Mutex()
        var completedCount = 0

        val tasks = (0 until targetCount).map { index ->
            async(Dispatchers.IO) {
                val candidateResult = runCatching {
                    val variation = AiGifSpritePromptBuilder.VARIATION_CUES[
                        index % AiGifSpritePromptBuilder.VARIATION_CUES.size
                    ]
                    val spritePrompt = AiGifSpritePromptBuilder.build2x2SpritePrompt(cleanPrompt, variation)
                    val seed = Random.nextInt(1, Int.MAX_VALUE)
                    val imageBytes = requestImageBytes(
                        promptText = spritePrompt,
                        apiKey = cleanKey,
                        seed = seed,
                    )
                    val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                        ?: throw IllegalStateException("Pollinations returned an unreadable image")
                    val encoded = try {
                        SpriteSheetGifEncoder.encode2x2SpriteSheet(bitmap)
                    } finally {
                        if (!bitmap.isRecycled) {
                            bitmap.recycle()
                        }
                    }

                    val id = UUID.randomUUID().toString().replace("-", "").take(16)
                    val outFile = File(outputDir, "aigif_$id.gif")
                    outFile.writeBytes(encoded.bytes)

                    AiGifCandidate(
                        id = id,
                        localGifPath = outFile.absolutePath,
                        prompt = cleanPrompt,
                        provider = AiGifProvider.POLLINATIONS_FREE,
                        width = encoded.width,
                        height = encoded.height,
                        sizeBytes = encoded.bytes.size.toLong(),
                    )
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                }

                progressMutex.withLock {
                    completedCount++
                    onProgress(completedCount, targetCount)
                }

                candidateResult
            }
        }

        val results = tasks.awaitAll()
        val candidates = results.mapNotNull { it.getOrNull() }
        if (candidates.isNotEmpty()) {
            Result.success(candidates)
        } else {
            val firstError = results.firstNotNullOfOrNull { it.exceptionOrNull() }
            val httpCode = (firstError as? AiGifHttpException)?.httpCode
            val sanitized = AiGifSpritePromptBuilder.sanitizeSecrets(firstError?.message, cleanKey)
            Result.failure(
                IllegalStateException(
                    AiGifErrorFormatter.formatFriendlyError(
                        provider = AiGifProvider.POLLINATIONS_FREE,
                        httpCode = httpCode,
                        rawMessage = sanitized,
                    ),
                ),
            )
        }
    }

    internal fun buildRequestUrl(promptText: String, apiKey: String, seed: Int): String {
        val cleanKey = apiKey.trim()
        val encodedPrompt = URLEncoder.encode(promptText, "UTF-8").replace("+", "%20")
        val base = if (cleanKey.isNotEmpty()) authBaseUrl else freeBaseUrl
        return "$base/$encodedPrompt?width=$WIDTH&height=$HEIGHT&seed=$seed&nologo=true"
    }

    internal fun requestImageBytes(
        promptText: String,
        apiKey: String,
        seed: Int = Random.nextInt(1, Int.MAX_VALUE),
    ): ByteArray {
        val cleanKey = apiKey.trim()
        val endpoint = buildRequestUrl(promptText = promptText, apiKey = cleanKey, seed = seed)
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 90_000
            doInput = true
            if (cleanKey.isNotEmpty()) {
                setRequestProperty("Authorization", "Bearer $cleanKey")
            }
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                val errorBody = (conn.errorStream ?: conn.inputStream)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    .orEmpty()
                val parsed = extractErrorMessage(errorBody)
                throw AiGifHttpException(
                    httpCode = code,
                    message = AiGifSpritePromptBuilder.sanitizeSecrets(parsed ?: errorBody, cleanKey),
                )
            }
            val rawBytes = conn.inputStream.use { it.readBytes() }
            val contentType = conn.contentType.orEmpty()
            if (contentType.contains("json", ignoreCase = true) || looksLikeJsonObject(rawBytes)) {
                val jsonText = rawBytes.toString(Charsets.UTF_8)
                val parsed = extractErrorMessage(jsonText)
                throw AiGifHttpException(
                    httpCode = code,
                    message = AiGifSpritePromptBuilder.sanitizeSecrets(parsed ?: jsonText, cleanKey),
                )
            }
            rawBytes
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        internal const val DEFAULT_AUTH_BASE_URL = "https://gen.pollinations.ai/image"
        internal const val DEFAULT_FREE_BASE_URL = "https://image.pollinations.ai/prompt"
        internal const val WIDTH = 512
        internal const val HEIGHT = 512

        internal fun looksLikeJsonObject(bytes: ByteArray): Boolean {
            for (b in bytes) {
                val c = b.toInt().toChar()
                if (!c.isWhitespace()) return c == '{'
            }
            return false
        }

        internal fun extractErrorMessage(responseBody: String): String? {
            if (responseBody.isBlank()) return null
            val root = runCatching { JSONObject(responseBody) }.getOrNull() ?: return null
            val err = root.opt("error")
            if (err is String && err.isNotBlank()) return err.trim()
            if (err is JSONObject) {
                err.optString("message", "").trim().takeIf { it.isNotEmpty() }?.let { return it }
            }
            return root.optString("message", "").trim().takeIf { it.isNotEmpty() }
                ?: root.optString("detail", "").trim().takeIf { it.isNotEmpty() }
        }
    }
}
