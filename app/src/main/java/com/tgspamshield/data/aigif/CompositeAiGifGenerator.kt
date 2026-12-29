package com.tgspamshield.data.aigif

import android.content.Context
import com.tgspamshield.domain.aigif.AiGifCandidate
import com.tgspamshield.domain.aigif.AiGifGenerator
import com.tgspamshield.domain.aigif.AiGifProvider
import com.tgspamshield.domain.aigif.clampAiGifCount
import java.io.File

class CompositeAiGifGenerator(
    private val cacheRootDir: File,
    private val huggingFaceClient: HuggingFaceAiGifClient = HuggingFaceAiGifClient(cacheRootDir),
    private val cloudflareClient: CloudflareAiGifClient = CloudflareAiGifClient(cacheRootDir),
    private val nvidiaClient: NvidiaNimAiGifClient = NvidiaNimAiGifClient(cacheRootDir),
    private val pollinationsClient: PollinationsAiGifClient = PollinationsAiGifClient(cacheRootDir),
    private val aiHordeClient: AiHordeAiGifClient = AiHordeAiGifClient(cacheRootDir),
    private val geminiClient: GeminiSpriteAiGifClient = GeminiSpriteAiGifClient(cacheRootDir),
    private val falClient: FalVideoAiGifClient = FalVideoAiGifClient(cacheRootDir),
) : AiGifGenerator {

    constructor(context: Context) : this(cacheRootDir = context.applicationContext.cacheDir)

    override suspend fun generate(
        prompt: String,
        provider: AiGifProvider,
        apiKey: String,
        count: Int,
        accountId: String,
        onProgress: (completed: Int, total: Int) -> Unit,
    ): Result<List<AiGifCandidate>> {
        val cleanPrompt = prompt.trim()
        val cleanKey = apiKey.trim()
        val cleanAccountId = accountId.trim()
        if (cleanPrompt.isEmpty()) {
            return Result.failure(IllegalArgumentException("Prompt is empty"))
        }
        if (provider.requiresApiKey && cleanKey.isEmpty()) {
            return Result.failure(IllegalArgumentException("API key is required"))
        }
        if (provider.requiresAccountId && cleanAccountId.isEmpty()) {
            return Result.failure(IllegalArgumentException("${provider.displayName} Account ID is required"))
        }

        val clampedCount = clampAiGifCount(count)
        val result = when (provider) {
            AiGifProvider.HUGGINGFACE_FLUX -> huggingFaceClient.generate(
                prompt = cleanPrompt,
                apiKey = cleanKey,
                count = clampedCount,
                onProgress = onProgress,
            )
            AiGifProvider.CLOUDFLARE_FLUX -> cloudflareClient.generate(
                prompt = cleanPrompt,
                accountId = cleanAccountId,
                apiKey = cleanKey,
                count = clampedCount,
                onProgress = onProgress,
            )
            AiGifProvider.NVIDIA_FLUX -> nvidiaClient.generate(
                prompt = cleanPrompt,
                apiKey = cleanKey,
                count = clampedCount,
                onProgress = onProgress,
            )
            AiGifProvider.POLLINATIONS_FREE -> pollinationsClient.generate(
                prompt = cleanPrompt,
                apiKey = cleanKey,
                count = clampedCount,
                onProgress = onProgress,
            )
            AiGifProvider.AI_HORDE_FREE -> aiHordeClient.generate(
                prompt = cleanPrompt,
                apiKey = cleanKey,
                count = clampedCount,
                onProgress = onProgress,
            )
            AiGifProvider.GEMINI_SPRITE -> geminiClient.generate(
                prompt = cleanPrompt,
                apiKey = cleanKey,
                count = clampedCount,
                onProgress = onProgress,
            )
            AiGifProvider.FAL_VIDEO -> falClient.generate(
                prompt = cleanPrompt,
                apiKey = cleanKey,
                count = clampedCount,
                onProgress = onProgress,
            )
        }

        pruneCacheDirectory()
        return result
    }

    internal fun pruneCacheDirectory(maxFiles: Int = MAX_CACHED_GIFS) {
        val dir = File(cacheRootDir, "aigif")
        if (!dir.exists() || !dir.isDirectory) return
        val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".gif", ignoreCase = true) }
            .orEmpty()
            .sortedByDescending { it.lastModified() }
        if (files.size > maxFiles) {
            files.drop(maxFiles).forEach { stale ->
                runCatching { stale.delete() }
            }
        }
    }

    companion object {
        const val MAX_CACHED_GIFS = 24
    }
}
