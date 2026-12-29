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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

class GeminiSpriteAiGifClient(
    private val cacheRootDir: File,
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
            return@coroutineScope Result.failure(IllegalArgumentException("Gemini API key is required"))
        }

        val outputDir = File(cacheRootDir, "aigif").apply { mkdirs() }
        val progressMutex = Mutex()
        var completedCount = 0

        val tasks = (0 until targetCount).map { index ->
            async(Dispatchers.IO) {
                val candidateResult = runCatching {
                    val variation = VARIATION_CUES[index % VARIATION_CUES.size]
                    val spritePrompt = buildSpritePrompt(cleanPrompt, variation)
                    val imageBytes = requestSpriteImageBytes(
                        promptText = spritePrompt,
                        apiKey = cleanKey,
                    )
                    val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                        ?: throw IllegalStateException("Gemini returned an unreadable image")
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
                        provider = AiGifProvider.GEMINI_SPRITE,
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
            val sanitized = sanitizeErrorMessage(firstError?.message, cleanKey)
            Result.failure(
                IllegalStateException(
                    AiGifErrorFormatter.formatFriendlyError(
                        provider = AiGifProvider.GEMINI_SPRITE,
                        httpCode = httpCode,
                        rawMessage = sanitized,
                    ),
                ),
            )
        }
    }

    private fun requestSpriteImageBytes(promptText: String, apiKey: String): ByteArray {
        val bodyJson = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(
                            JSONObject().put("text", promptText),
                        ),
                    ),
                ),
            )
            put(
                "generationConfig",
                JSONObject().put(
                    "responseModalities",
                    JSONArray().put("TEXT").put("IMAGE"),
                ),
            )
        }.toString()

        val primaryResponse = executeGenerateRequest(
            model = PRIMARY_MODEL,
            apiKey = apiKey,
            requestBody = bodyJson,
        )
        val responseJson = if (primaryResponse.statusCode == 404) {
            executeGenerateRequest(
                model = FALLBACK_MODEL,
                apiKey = apiKey,
                requestBody = bodyJson,
            )
        } else {
            primaryResponse
        }

        if (responseJson.statusCode !in 200..299) {
            val parsedError = extractGeminiErrorMessage(responseJson.body)
            throw AiGifHttpException(
                httpCode = responseJson.statusCode,
                message = sanitizeErrorMessage(parsedError ?: responseJson.body, apiKey)
                    ?: "Gemini API error (HTTP ${responseJson.statusCode})",
            )
        }

        val base64Image = extractBase64Image(responseJson.body)
            ?: throw IllegalStateException("Gemini did not return an image for this prompt")
        return Base64.decode(base64Image, Base64.DEFAULT)
    }

    private data class HttpResponse(
        val statusCode: Int,
        val body: String,
    )

    private fun executeGenerateRequest(
        model: String,
        apiKey: String,
        requestBody: String,
    ): HttpResponse {
        val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
        val endpoint = "$BASE_URL/$model:generateContent?key=$encodedKey"
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 60_000
            doInput = true
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        return try {
            conn.outputStream.use { out ->
                out.write(requestBody.toByteArray(Charsets.UTF_8))
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            HttpResponse(statusCode = code, body = body)
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
        private const val PRIMARY_MODEL = "gemini-2.5-flash-image"
        private const val FALLBACK_MODEL = "gemini-2.0-flash-exp-image-generation"

        private val VARIATION_CUES = listOf(
            "playful energetic motion, vibrant crisp illustration",
            "smooth expressive looping action, clean studio lighting",
            "cute dynamic character bounce, bold colorful style",
            "whimsical exaggerated movement, high-contrast clean art",
        )

        internal fun buildSpritePrompt(userPrompt: String, variationCue: String): String =
            "Create a single square image containing a clean 2x2 grid (4 equal-sized panels with no grid lines, borders, or text labels) " +
                "showing 4 sequential animation frames of a smooth looping motion for: \"$userPrompt\". " +
                "Top-left is frame 1, top-right is frame 2, bottom-left is frame 3, bottom-right is frame 4. " +
                "Keep the subject centered in each panel on a uniform solid background. " +
                "Style: $variationCue."

        internal fun extractBase64Image(responseJson: String): String? {
            if (responseJson.isBlank()) return null
            val root = runCatching { JSONObject(responseJson) }.getOrNull() ?: return null
            val candidates = root.optJSONArray("candidates") ?: return null
            for (cIdx in 0 until candidates.length()) {
                val candidate = candidates.optJSONObject(cIdx) ?: continue
                val content = candidate.optJSONObject("content") ?: continue
                val parts = content.optJSONArray("parts") ?: continue
                for (pIdx in 0 until parts.length()) {
                    val part = parts.optJSONObject(pIdx) ?: continue
                    val inlineData = part.optJSONObject("inlineData")
                        ?: part.optJSONObject("inline_data")
                        ?: continue
                    val data = inlineData.optString("data", "").trim()
                    if (data.isNotEmpty()) {
                        return data
                    }
                }
            }
            return null
        }

        internal fun extractGeminiErrorMessage(responseJson: String): String? {
            if (responseJson.isBlank()) return null
            val root = runCatching { JSONObject(responseJson) }.getOrNull() ?: return null
            val errorObj = root.optJSONObject("error") ?: return null
            return errorObj.optString("message", "").trim().takeIf { it.isNotEmpty() }
        }

        internal fun sanitizeErrorMessage(message: String?, apiKey: String): String? {
            if (message.isNullOrBlank()) return null
            var sanitized = message.replace(Regex("key=[^&\\s]+"), "key=***")
            if (apiKey.isNotBlank()) {
                sanitized = sanitized.replace(apiKey, "***")
            }
            return sanitized
        }
    }
}
