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
import java.util.UUID

class HuggingFaceAiGifClient(
    private val cacheRootDir: File,
    internal val endpointUrl: String = DEFAULT_ENDPOINT,
    internal val fallbackEndpointUrl: String = FALLBACK_ENDPOINT,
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
        if (cleanKey.isEmpty()) {
            return@coroutineScope Result.failure(IllegalArgumentException("Hugging Face API key is required"))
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
                    val imageBytes = requestImageBytes(
                        promptText = spritePrompt,
                        apiKey = cleanKey,
                    )
                    val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                        ?: throw IllegalStateException("Hugging Face returned an unreadable image")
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
                        provider = AiGifProvider.HUGGINGFACE_FLUX,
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
                        provider = AiGifProvider.HUGGINGFACE_FLUX,
                        httpCode = httpCode,
                        rawMessage = sanitized,
                    ),
                ),
            )
        }
    }

    internal fun requestImageBytes(promptText: String, apiKey: String): ByteArray {
        return try {
            requestImageBytesFromEndpoint(
                targetUrl = endpointUrl,
                promptText = promptText,
                apiKey = apiKey,
            )
        } catch (error: AiGifHttpException) {
            if (shouldFallbackToSecondary(error.httpCode) &&
                fallbackEndpointUrl.isNotBlank() &&
                fallbackEndpointUrl != endpointUrl
            ) {
                requestImageBytesFromEndpoint(
                    targetUrl = fallbackEndpointUrl,
                    promptText = promptText,
                    apiKey = apiKey,
                )
            } else {
                throw error
            }
        }
    }

    private fun requestImageBytesFromEndpoint(
        targetUrl: String,
        promptText: String,
        apiKey: String,
    ): ByteArray {
        val requestBody = JSONObject().apply {
            put("inputs", promptText)
        }.toString()

        val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 90_000
            doInput = true
            doOutput = true
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        return try {
            conn.outputStream.use { out ->
                out.write(requestBody.toByteArray(Charsets.UTF_8))
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val errorBody = (conn.errorStream ?: conn.inputStream)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    .orEmpty()
                val parsed = extractHuggingFaceErrorMessage(errorBody)
                throw AiGifHttpException(
                    httpCode = code,
                    message = AiGifSpritePromptBuilder.sanitizeSecrets(parsed ?: errorBody, apiKey),
                )
            }
            val rawBytes = conn.inputStream.use { it.readBytes() }
            val contentType = conn.contentType.orEmpty()
            if (contentType.contains("json", ignoreCase = true) || looksLikeJsonObject(rawBytes)) {
                val jsonText = rawBytes.toString(Charsets.UTF_8)
                val parsed = extractHuggingFaceErrorMessage(jsonText)
                throw AiGifHttpException(
                    httpCode = code,
                    message = AiGifSpritePromptBuilder.sanitizeSecrets(parsed ?: jsonText, apiKey),
                )
            }
            rawBytes
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        internal const val DEFAULT_ENDPOINT =
            "https://router.huggingface.co/hf-inference/models/stabilityai/stable-diffusion-3-medium-diffusers"
        internal const val FALLBACK_ENDPOINT =
            "https://router.huggingface.co/fal-ai/fal-ai/flux/schnell"

        internal fun shouldFallbackToSecondary(httpCode: Int?): Boolean =
            httpCode == 404 || httpCode == 410 || httpCode == 403

        internal fun looksLikeJsonObject(bytes: ByteArray): Boolean {
            for (b in bytes) {
                val c = b.toInt().toChar()
                if (!c.isWhitespace()) return c == '{'
            }
            return false
        }

        internal fun extractHuggingFaceErrorMessage(responseBody: String): String? {
            if (responseBody.isBlank()) return null
            val root = runCatching { JSONObject(responseBody) }.getOrNull() ?: return null
            val errorVal = root.opt("error")
            if (errorVal is String && errorVal.isNotBlank()) {
                return errorVal.trim()
            }
            if (errorVal is JSONObject) {
                errorVal.optString("message", "").trim().takeIf { it.isNotEmpty() }?.let { return it }
            }
            return root.optString("message", "").trim().takeIf { it.isNotEmpty() }
                ?: root.optString("detail", "").trim().takeIf { it.isNotEmpty() }
        }
    }
}
