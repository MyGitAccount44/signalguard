package com.tgspamshield.domain.update

sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState

    data class Downloading(
        val bytesRead: Long,
        val totalBytes: Long,
        val progress: Float,
    ) : UpdateDownloadState

    data object Verifying : UpdateDownloadState

    data class ReadyToInstall(
        val apkPath: String,
    ) : UpdateDownloadState

    data class Error(
        val message: String,
    ) : UpdateDownloadState
}
