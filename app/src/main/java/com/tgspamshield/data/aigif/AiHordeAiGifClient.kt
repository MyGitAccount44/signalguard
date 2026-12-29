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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

class AiHordeAiGifClient(
    private val cacheRootDir: File,
    internal val baseUrl: String = DEFAULT_BASE_URL,
    private val pollIntervalMs: Long = DEFAULT_POLL_INTERVAL_MS,
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    private val timeProvider: () -> Long = System::currentTimeMillis,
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
                    val imageBytes = requestImageBytes(
                        promptText = spritePrompt,
                        apiKey = cleanKey,
                    )
                    val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                        ?: throw IllegalStateException("AI Horde returned an unreadable image")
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
                        provider = AiGifProvider.AI_HORDE_FREE,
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
                        provider = AiGifProvider.AI_HORDE_FREE,
                        httpCode = httpCode,
                        rawMessage = sanitized,
                    ),
                ),
            )
        }
    }

    internal suspend fun requestImageBytes(promptText: String, apiKey: String): ByteArray {
        val cleanKey = apiKey.trim()
        val effectiveApiKey = cleanKey.ifBlank { ANONYMOUS_API_KEY }
        val jobId = withContext(Dispatchers.IO) {
            submitAsyncJob(promptText = promptText, effectiveApiKey = effectiveApiKey, rawSecret = cleanKey)
        }

        val startTimeMs = timeProvider()
        while (true) {
            currentCoroutineContext().ensureActive()
            val statusJson = withContext(Dispatchers.IO) {
                fetchJobStatus(jobId = jobId, rawSecret = cleanKey)
            }
            val root = runCatching { JSONObject(statusJson) }.getOrNull()
                ?: throw IllegalStateException("Invalid AI Horde status response")
            if (root.optBoolean("faulted", false)) {
                throw IllegalStateException("AI Horde generation faulted. Please try again.")
            }
            if (root.optBoolean("done", false)) {
                val imgValue = extractFirstGenerationImg(root)
                    ?: throw IllegalStateException("AI Horde did not return an image")
                return withContext(Dispatchers.IO) {
                    resolveImageBytes(imgValue, rawSecret = cleanKey)
                }
            }
            if (timeProvider() - startTimeMs >= timeoutMs) {
                throw IllegalStateException("AI Horde generation timed out. Please try again.")
            }
            delay(pollIntervalMs)
        }
    }

    private fun submitAsyncJob(
        promptText: String,
        effectiveApiKey: String,
        rawSecret: String,
    ): String {
        val endpoint = "$baseUrl/generate/async"
        val requestBody = buildSubmitBodyJson(promptText)
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 30_000
            doInput = true
            doOutput = true
            setRequestProperty("apikey", effectiveApiKey)
            setRequestProperty("Client-Agent", CLIENT_AGENT)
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
                val parsed = extractHordeErrorMessage(errorBody)
                throw AiGifHttpException(
                    httpCode = code,
                    message = AiGifSpritePromptBuilder.sanitizeSecrets(parsed ?: errorBody, rawSecret),
                )
            }
            val responseJson = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = runCatching { JSONObject(responseJson) }.getOrNull()
                ?: throw AiGifHttpException(code, "Invalid AI Horde submit response")
            root.optString("id", "").trim().takeIf { it.isNotEmpty() }
                ?: throw AiGifHttpException(code, "AI Horde did not return a job id")
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchJobStatus(jobId: String, rawSecret: String): String {
        val endpoint = "$baseUrl/generate/status/$jobId"
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 30_000
            doInput = true
            setRequestProperty("Client-Agent", CLIENT_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                val errorBody = (conn.errorStream ?: conn.inputStream)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    .orEmpty()
                val parsed = extractHordeErrorMessage(errorBody)
                throw AiGifHttpException(
                    httpCode = code,
                    message = AiGifSpritePromptBuilder.sanitizeSecrets(parsed ?: errorBody, rawSecret),
                )
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun resolveImageBytes(imgValue: String, rawSecret: String): ByteArray {
        val trimmed = imgValue.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            val conn = (URL(trimmed).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 20_000
                readTimeout = 60_000
                doInput = true
            }
            return try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    val errorBody = (conn.errorStream ?: conn.inputStream)
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                        .orEmpty()
                    throw AiGifHttpException(
                        httpCode = code,
                        message = AiGifSpritePromptBuilder.sanitizeSecrets(errorBody, rawSecret),
                    )
                }
                conn.inputStream.use { it.readBytes() }
            } finally {
                conn.disconnect()
            }
        }
        val commaIdx = trimmed.indexOf(',')
        val cleanBase64 = if (trimmed.startsWith("data:", ignoreCase = true) && commaIdx >= 0) {
            trimmed.substring(commaIdx + 1).trim()
        } else {
            trimmed
        }
        return Base64.decode(cleanBase64, Base64.DEFAULT)
    }

    companion object {
        internal const val DEFAULT_BASE_URL = "https://aihorde.net/api/v2"
        internal const val ANONYMOUS_API_KEY = "0000000000"
        internal const val CLIENT_AGENT = "SignalGuard:1.10.0:github.com/MyGitAccount44/signalguard"
        internal const val DEFAULT_POLL_INTERVAL_MS = 2_500L
        internal const val DEFAULT_TIMEOUT_MS = 60_000L
        internal const val WIDTH = 512
        internal const val HEIGHT = 512
        internal const val STEPS = 20

        internal fun buildSubmitBodyJson(promptText: String): String =
            JSONObject().apply {
                put("prompt", promptText)
                put(
                    "params",
                    JSONObject().apply {
                        put("width", WIDTH)
                        put("height", HEIGHT)
                        put("steps", STEPS)
                        put("n", 1)
                    },
                )
                put("nsfw", false)
                put("r2", true)
            }.toString()

        internal fun extractFirstGenerationImg(root: JSONObject): String? {
            val generations = root.optJSONArray("generations") ?: return null
            if (generations.length() == 0) return null
            return generations.optJSONObject(0)
                ?.optString("img", "")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        }

        internal fun extractHordeErrorMessage(responseBody: String): String? {
            if (responseBody.isBlank()) return null
            val root = runCatching { JSONObject(responseBody) }.getOrNull() ?: return null
            return root.optString("message", "").trim().takeIf { it.isNotEmpty() }
                ?: root.optString("rc", "").trim().takeIf { it.isNotEmpty() }
                ?: root.optString("error", "").trim().takeIf { it.isNotEmpty() }
        }
    }
}
