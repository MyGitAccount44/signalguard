package com.tgspamshield.data.aigif

import android.graphics.BitmapFactory
import android.util.Base64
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
import kotlin.random.Random

class NvidiaNimAiGifClient(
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
            return@coroutineScope Result.failure(IllegalArgumentException("NVIDIA NIM API key is required"))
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
                        ?: throw IllegalStateException("NVIDIA NIM returned an unreadable image")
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
                        provider = AiGifProvider.NVIDIA_FLUX,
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
                        provider = AiGifProvider.NVIDIA_FLUX,
                        httpCode = httpCode,
                        rawMessage = sanitized,
                    ),
                ),
            )
        }
    }

    internal fun requestImageBytes(
        promptText: String,
        apiKey: String,
        seed: Int = Random.nextInt(1, Int.MAX_VALUE),
    ): ByteArray {
        return try {
            requestImageBytesFromEndpoint(
                targetUrl = endpointUrl,
                promptText = promptText,
                apiKey = apiKey,
                seed = seed,
            )
        } catch (error: AiGifHttpException) {
            if (error.httpCode == 404 &&
                fallbackEndpointUrl.isNotBlank() &&
                fallbackEndpointUrl != endpointUrl
            ) {
                requestImageBytesFromEndpoint(
                    targetUrl = fallbackEndpointUrl,
                    promptText = promptText,
                    apiKey = apiKey,
                    seed = seed,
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
        seed: Int,
    ): ByteArray {
        val requestBody = buildRequestBodyJson(promptText = promptText, seed = seed)
        val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 90_000
            doInput = true
            doOutput = true
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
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
                val parsed = extractNvidiaErrorMessage(errorBody)
                throw AiGifHttpException(
                    httpCode = code,
                    message = AiGifSpritePromptBuilder.sanitizeSecrets(parsed ?: errorBody, apiKey),
                )
            }

            val responseJson = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val base64Image = extractBase64Image(responseJson)
                ?: throw AiGifHttpException(code, "NVIDIA NIM did not return an image")
            Base64.decode(base64Image, Base64.DEFAULT)
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        internal const val DEFAULT_ENDPOINT =
            "https://ai.api.nvidia.com/v1/genai/black-forest-labs/flux-3-image-klein"
        internal const val FALLBACK_ENDPOINT =
            "https://ai.api.nvidia.com/v1/genai/black-forest-labs/flux.2-klein-4b"
        internal const val WIDTH = 768
        internal const val HEIGHT = 768

        internal fun buildRequestBodyJson(promptText: String, seed: Int): String =
            JSONObject().apply {
                put("prompt", promptText)
                put("width", WIDTH)
                put("height", HEIGHT)
                put("seed", seed)
            }.toString()

        internal fun extractBase64Image(responseJson: String): String? {
            if (responseJson.isBlank()) return null
            val root = runCatching { JSONObject(responseJson) }.getOrNull() ?: return null
            val artifacts = root.optJSONArray("artifacts")
            val fromArtifact = if (artifacts != null && artifacts.length() > 0) {
                artifacts.optJSONObject(0)?.optString("base64", "")?.trim()?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
            val raw = fromArtifact
                ?: root.optString("image", "").trim().takeIf { it.isNotEmpty() }
                ?: return null
            val commaIdx = raw.indexOf(',')
            return if (raw.startsWith("data:", ignoreCase = true) && commaIdx >= 0) {
                raw.substring(commaIdx + 1).trim()
            } else {
                raw
            }
        }

        internal fun extractNvidiaErrorMessage(responseBody: String): String? {
            if (responseBody.isBlank()) return null
            val root = runCatching { JSONObject(responseBody) }.getOrNull() ?: return null
            return root.optString("detail", "").trim().takeIf { it.isNotEmpty() }
                ?: root.optString("message", "").trim().takeIf { it.isNotEmpty() }
                ?: root.optString("title", "").trim().takeIf { it.isNotEmpty() }
                ?: root.optString("error", "").trim().takeIf { it.isNotEmpty() }
        }
    }
}
