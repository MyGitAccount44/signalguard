package com.tgspamshield.ui.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tgspamshield.domain.update.AppReleaseInfo
import com.tgspamshield.domain.update.UpdateDownloadState
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UpdateDialog(
    release: AppReleaseInfo,
    downloadState: UpdateDownloadState,
    needsInstallPermission: Boolean,
    onUpdateNow: () -> Unit,
    onLater: () -> Unit,
    onSkip: (String) -> Unit,
    onOpenInstallPermissionSettings: () -> Unit,
    onRetryInstallAfterPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val normalizedVersion = release.versionName.trim().removePrefix("v").removePrefix("V")
    val isDownloading = downloadState is UpdateDownloadState.Downloading
    val isVerifying = downloadState is UpdateDownloadState.Verifying
    val isBusy = isDownloading || isVerifying

    AlertDialog(
        onDismissRequest = {
            if (!isBusy) {
                onLater()
            }
        },
        modifier = modifier.testTag("update_available_dialog"),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Update Available — v$normalizedVersion",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                if (release.isPrerelease) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.testTag("badge_beta_release"),
                    ) {
                        Text(
                            text = "BETA",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Package size: ${formatApkSize(release.apkSizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = release.releaseNotes.ifBlank { "Bug fixes and improvements." },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                when (downloadState) {
                    is UpdateDownloadState.Downloading -> {
                        Spacer(modifier = Modifier.height(2.dp))
                        if (downloadState.totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { downloadState.progress.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("update_download_progress"),
                            )
                            val percent = (downloadState.progress.coerceIn(0f, 1f) * 100f).toInt()
                            Text(
                                text = "${formatMegabytes(downloadState.bytesRead)} / " +
                                    "${formatMegabytes(downloadState.totalBytes)} ($percent%)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("update_download_progress"),
                            )
                            Text(
                                text = "${formatMegabytes(downloadState.bytesRead)} downloaded",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    is UpdateDownloadState.Verifying -> {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("update_verifying_progress"),
                        )
                        Text(
                            text = "Verifying signature…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    is UpdateDownloadState.Error -> {
                        Text(
                            text = downloadState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    else -> Unit
                }

                if (needsInstallPermission) {
                    Text(
                        text = "Android requires the \"Install unknown apps\" permission for SignalGuard to install this update.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        confirmButton = {
            if (needsInstallPermission) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onOpenInstallPermissionSettings,
                        modifier = Modifier.testTag("btn_open_install_settings"),
                    ) {
                        Text(text = "Open Settings")
                    }
                    Button(
                        onClick = onRetryInstallAfterPermission,
                        modifier = Modifier.testTag("btn_install_now"),
                    ) {
                        Text(text = "Install Now")
                    }
                }
            } else {
                Button(
                    onClick = onUpdateNow,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("btn_update_now"),
                ) {
                    Text(text = "Update Now")
                }
            }
        },
        dismissButton = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(
                    onClick = { onSkip(release.versionName) },
                    enabled = !isBusy,
                    modifier = Modifier.testTag("btn_update_skip"),
                ) {
                    Text(text = "Skip")
                }
                TextButton(
                    onClick = onLater,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("btn_update_later"),
                ) {
                    Text(text = "Later")
                }
            }
        },
    )
}

internal fun formatApkSize(bytes: Long): String {
    if (bytes <= 0L) return "Unknown size"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.1f MB", mb)
    } else {
        val kb = (bytes / 1024.0).coerceAtLeast(1.0)
        String.format(Locale.US, "%.0f KB", kb)
    }
}

private fun formatMegabytes(bytes: Long): String {
    val mb = bytes.coerceAtLeast(0L) / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
