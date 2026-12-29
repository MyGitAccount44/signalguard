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
import java.net.URLEncoder
import java.util.UUID

class CloudflareAiGifClient(
    private val cacheRootDir: File,
    private val baseUrl: String = DEFAULT_BASE_URL,
) {
    suspend fun generate(
        prompt: String,
        accountId: String,
        apiKey: String,
        count: Int,
        onProgress: (completed: Int, total: Int) -> Unit,
    ): Result<List<AiGifCandidate>> = coroutineScope {
        val cleanPrompt = prompt.trim()
        val cleanAccountId = accountId.trim()
        val cleanKey = apiKey.trim()
        val targetCount = clampAiGifCount(count)
        if (cleanPrompt.isEmpty()) {
            return@coroutineScope Result.failure(IllegalArgumentException("Prompt is empty"))
        }
        if (cleanAccountId.isEmpty()) {
            return@coroutineScope Result.failure(IllegalArgumentException("Cloudflare Account ID is required"))
        }
        if (cleanKey.isEmpty()) {
            return@coroutineScope Result.failure(IllegalArgumentException("Cloudflare API token is required"))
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
                        accountId = cleanAccountId,
                        apiKey = cleanKey,
                    )
                    val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                        ?: throw IllegalStateException("Cloudflare AI returned an unreadable image")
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
                        provider = AiGifProvider.CLOUDFLARE_FLUX,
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
            val sanitized = AiGifSpritePromptBuilder.sanitizeSecrets(
                firstError?.message,
                cleanKey,
                cleanAccountId,
            )
            Result.failure(
                IllegalStateException(
                    AiGifErrorFormatter.formatFriendlyError(
                        provider = AiGifProvider.CLOUDFLARE_FLUX,
                        httpCode = httpCode,
                        rawMessage = sanitized,
                    ),
                ),
            )
        }
    }

    private fun requestImageBytes(
        promptText: String,
        accountId: String,
        apiKey: String,
    ): ByteArray {
        val encodedAccountId = URLEncoder.encode(accountId, "UTF-8")
        val endpoint = "$baseUrl/$encodedAccountId/ai/run/$MODEL_PATH"
        val requestBody = buildRequestBodyJson(promptText)

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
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
                val parsed = extractCloudflareErrorMessage(errorBody)
                throw AiGifHttpException(
                    httpCode = code,
                    message = AiGifSpritePromptBuilder.sanitizeSecrets(
                        parsed ?: errorBody,
                        apiKey,
                        accountId,
                    ),
                )
            }

            val rawBytes = conn.inputStream.use { it.readBytes() }
            val contentType = conn.contentType.orEmpty()
            if (contentType.contains("json", ignoreCase = true) || looksLikeJsonObject(rawBytes)) {
                val jsonText = rawBytes.toString(Charsets.UTF_8)
                val root = runCatching { JSONObject(jsonText) }.getOrNull()
                    ?: throw AiGifHttpException(code, "Invalid Cloudflare AI response")
                if (!root.optBoolean("success", true)) {
                    val err = extractCloudflareErrorMessage(jsonText)
                    throw AiGifHttpException(
                        httpCode = code,
                        message = AiGifSpritePromptBuilder.sanitizeSecrets(
                            err ?: jsonText,
                            apiKey,
                            accountId,
                        ),
                    )
                }
                val base64Image = extractBase64Image(jsonText)
                    ?: throw AiGifHttpException(code, "Cloudflare AI did not return an image")
                Base64.decode(base64Image, Base64.DEFAULT)
            } else {
                rawBytes
            }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val DEFAULT_BASE_URL = "https://api.cloudflare.com/client/v4/accounts"
        private const val MODEL_PATH = "@cf/black-forest-labs/flux-1-schnell"
        internal const val STEPS = 4

        internal fun buildRequestBodyJson(promptText: String): String =
            JSONObject().apply {
                put("prompt", promptText)
                put("steps", STEPS)
            }.toString()

        internal fun looksLikeJsonObject(bytes: ByteArray): Boolean {
            for (b in bytes) {
                val c = b.toInt().toChar()
                if (!c.isWhitespace()) return c == '{'
            }
            return false
        }

        internal fun extractBase64Image(responseJson: String): String? {
            if (responseJson.isBlank()) return null
            val root = runCatching { JSONObject(responseJson) }.getOrNull() ?: return null
            val raw = root.optJSONObject("result")?.optString("image", "")?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: root.optString("image", "").trim().takeIf { it.isNotEmpty() }
                ?: return null
            val commaIdx = raw.indexOf(',')
            return if (raw.startsWith("data:", ignoreCase = true) && commaIdx >= 0) {
                raw.substring(commaIdx + 1).trim()
            } else {
                raw
            }
        }

        internal fun extractCloudflareErrorMessage(responseBody: String): String? {
            if (responseBody.isBlank()) return null
            val root = runCatching { JSONObject(responseBody) }.getOrNull() ?: return null
            val errors = root.optJSONArray("errors")
            if (errors != null && errors.length() > 0) {
                val firstErr = errors.optJSONObject(0)?.optString("message", "")?.trim()
                if (!firstErr.isNullOrEmpty()) return firstErr
            }
            return root.optString("error", "").trim().takeIf { it.isNotEmpty() }
                ?: root.optString("message", "").trim().takeIf { it.isNotEmpty() }
        }
    }
}
