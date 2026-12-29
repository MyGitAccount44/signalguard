package com.tgspamshield.data.aigif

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

class FalVideoAiGifClient(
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
            return@coroutineScope Result.failure(IllegalArgumentException("fal.ai API key is required"))
        }

        val outputDir = File(cacheRootDir, "aigif").apply { mkdirs() }
        val progressMutex = Mutex()
        var completedCount = 0

        val tasks = (0 until targetCount).map {
            async(Dispatchers.IO) {
                val id = UUID.randomUUID().toString().replace("-", "").take(16)
                val tempMp4 = File(outputDir, "tmp_$id.mp4")
                val candidateResult = runCatching {
                    val seed = Random.nextInt(1, Int.MAX_VALUE)
                    val videoUrl = requestVideoUrl(
                        prompt = cleanPrompt,
                        apiKey = cleanKey,
                        seed = seed,
                    )
                    downloadFile(url = videoUrl, destination = tempMp4)
                    val converted = VideoToGifConverter.convert(tempMp4)

                    val outFile = File(outputDir, "aigif_$id.gif")
                    outFile.writeBytes(converted.bytes)

                    AiGifCandidate(
                        id = id,
                        localGifPath = outFile.absolutePath,
                        prompt = cleanPrompt,
                        provider = AiGifProvider.FAL_VIDEO,
                        width = converted.width,
                        height = converted.height,
                        sizeBytes = converted.bytes.size.toLong(),
                    )
                }.also {
                    runCatching {
                        if (tempMp4.exists()) {
                            tempMp4.delete()
                        }
                    }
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
                        provider = AiGifProvider.FAL_VIDEO,
                        httpCode = httpCode,
                        rawMessage = sanitized,
                    ),
                ),
            )
        }
    }

    private fun requestVideoUrl(
        prompt: String,
        apiKey: String,
        seed: Int,
    ): String {
        val requestBody = JSONObject().apply {
            put("prompt", prompt)
            put("num_frames", NUM_FRAMES)
            put("frame_rate", FRAME_RATE)
            put("num_inference_steps", NUM_INFERENCE_STEPS)
            put("seed", seed)
        }.toString()

        val conn = (URL(FAL_ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 90_000
            doInput = true
            doOutput = true
            setRequestProperty("Authorization", "Key $apiKey")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        return try {
            conn.outputStream.use { out ->
                out.write(requestBody.toByteArray(Charsets.UTF_8))
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val apiError = extractFalErrorMessage(body)
                throw AiGifHttpException(
                    httpCode = code,
                    message = sanitizeErrorMessage(apiError ?: body, apiKey)
                        ?: "fal.ai API error (HTTP $code)",
                )
            }
            extractVideoUrl(body)
                ?: throw IllegalStateException("fal.ai response did not contain a video URL")
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadFile(url: String, destination: File) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw AiGifHttpException(
                    httpCode = code,
                    message = "Failed to download generated video (HTTP $code)",
                )
            }
            conn.inputStream.use { input ->
                destination.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val FAL_ENDPOINT = "https://fal.run/fal-ai/ltx-video"
        private const val NUM_FRAMES = 41
        private const val FRAME_RATE = 16
        private const val NUM_INFERENCE_STEPS = 20

        internal fun extractVideoUrl(responseJson: String): String? {
            if (responseJson.isBlank()) return null
            val root = runCatching { JSONObject(responseJson) }.getOrNull() ?: return null
            val directVideo = root.optJSONObject("video")
                ?.optString("url", "")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            if (directVideo != null) return directVideo
            return root.optJSONObject("output")
                ?.optJSONObject("video")
                ?.optString("url", "")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        }

        internal fun extractFalErrorMessage(responseJson: String): String? {
            if (responseJson.isBlank()) return null
            val root = runCatching { JSONObject(responseJson) }.getOrNull() ?: return null
            return root.optString("detail", "").trim().takeIf { it.isNotEmpty() }
                ?: root.optString("message", "").trim().takeIf { it.isNotEmpty() }
                ?: root.optJSONObject("error")?.optString("message", "")?.trim()?.takeIf { it.isNotEmpty() }
        }

        internal fun sanitizeErrorMessage(message: String?, apiKey: String): String? {
            if (message.isNullOrBlank()) return null
            return if (apiKey.isNotBlank()) {
                message.replace(apiKey, "***")
            } else {
                message
            }
        }
    }
}
