package com.tgspamshield.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tgspamshield.domain.aigif.AiGifCandidate
import com.tgspamshield.domain.aigif.AiGifGenerationState
import com.tgspamshield.domain.aigif.AiGifProvider

@Composable
fun AiGifStrip(
    state: AiGifGenerationState,
    provider: AiGifProvider,
    count: Int,
    onGenerate: () -> Unit,
    onCancel: () -> Unit,
    onSelectCandidate: (AiGifCandidate) -> Unit,
    modifier: Modifier = Modifier,
    isSending: Boolean = false,
) {
    if (state is AiGifGenerationState.Idle) return

    val providerBadgeLabel = when (provider) {
        AiGifProvider.HUGGINGFACE_FLUX -> "HF FLUX"
        AiGifProvider.CLOUDFLARE_FLUX -> "Cloudflare"
        AiGifProvider.NVIDIA_FLUX -> "NVIDIA NIM"
        AiGifProvider.POLLINATIONS_FREE -> "Pollinations"
        AiGifProvider.AI_HORDE_FREE -> "AI Horde"
        AiGifProvider.GEMINI_SPRITE -> "Gemini"
        AiGifProvider.FAL_VIDEO -> "fal.ai"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        shadowElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .testTag("aigif_strip"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (state) {
                is AiGifGenerationState.Idle -> Unit

                is AiGifGenerationState.Ready -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AiGifProviderBadge(label = providerBadgeLabel)
                        Text(
                            text = state.prompt.ifBlank { "Describe the GIF you want…" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (state.prompt.isBlank()) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = onGenerate,
                            enabled = state.prompt.isNotBlank() && !isSending,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("btn_aigif_generate"),
                        ) {
                            Text(
                                text = "✨ Generate ($count)",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }

                is AiGifGenerationState.Generating -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AiGifProviderBadge(label = providerBadgeLabel)
                        Text(
                            text = "Generating AI GIFs… (${state.completed}/${state.total})",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = onCancel,
                            modifier = Modifier.testTag("btn_aigif_cancel"),
                        ) {
                            Text(text = "Cancel")
                        }
                    }
                    if (state.total > 0 && state.completed > 0) {
                        LinearProgressIndicator(
                            progress = { (state.completed.toFloat() / state.total.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .testTag("aigif_progress"),
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .testTag("aigif_progress"),
                        )
                    }
                }

                is AiGifGenerationState.Results -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AiGifProviderBadge(label = providerBadgeLabel)
                        Text(
                            text = "@aigif · ${state.prompt}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = onGenerate,
                            enabled = !isSending,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("btn_aigif_regenerate"),
                        ) {
                            Text(
                                text = "Regenerate",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }

                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(
                            items = state.candidates,
                            key = { _, candidate -> candidate.id },
                        ) { index, candidate ->
                            val cardShape = RoundedCornerShape(12.dp)
                            Box(
                                modifier = Modifier
                                    .size(112.dp)
                                    .clip(cardShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                    .border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                        shape = cardShape,
                                    )
                                    .clickable(enabled = !isSending) {
                                        onSelectCandidate(candidate)
                                    }
                                    .testTag("aigif_result_$index"),
                            ) {
                                AnimatedGifImage(
                                    source = candidate.localGifPath,
                                    contentDescription = "AI GIF option ${index + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }

                is AiGifGenerationState.Error -> {
                    val errorText = if (state.missingApiKey) {
                        if (provider.requiresAccountId) {
                            state.message.ifBlank { "Add your Account ID & API key in Settings → AI GIF Generator" }
                        } else {
                            "Add your API key in Settings → AI GIF Generator"
                        }
                    } else {
                        state.message.ifBlank { "Failed to generate AI GIFs." }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 96.dp)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AiGifProviderBadge(label = providerBadgeLabel)
                        Text(
                            text = errorText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = onGenerate,
                            enabled = state.prompt.isNotBlank() && !isSending,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("btn_aigif_retry"),
                        ) {
                            Text(
                                text = "Retry",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiGifProviderBadge(label: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
