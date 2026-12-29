package com.tgspamshield.ui.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tgspamshield.BuildConfig
import com.tgspamshield.data.update.ApkInstaller
import com.tgspamshield.domain.repository.SettingsRepository
import com.tgspamshield.domain.update.AppReleaseInfo
import com.tgspamshield.domain.update.SemanticVersion
import com.tgspamshield.domain.update.UpdateDownloadState
import com.tgspamshield.domain.update.UpdateRepository
import com.tgspamshield.domain.update.isNewerVersion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AppUpdateUiState(
    val availableRelease: AppReleaseInfo? = null,
    val showDialog: Boolean = false,
    val downloadState: UpdateDownloadState = UpdateDownloadState.Idle,
    val needsInstallPermission: Boolean = false,
    val isChecking: Boolean = false,
    val checkStatusMessage: String? = null,
    val readyApkPath: String? = null,
)

class AppUpdateViewModel(
    private val updateRepository: UpdateRepository,
    private val apkInstaller: ApkInstaller,
    private val settingsRepository: SettingsRepository,
    private val currentVersionName: String = BuildConfig.VERSION_NAME,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

    private val _uiState = MutableStateFlow(AppUpdateUiState())
    val uiState: StateFlow<AppUpdateUiState> = _uiState.asStateFlow()

    private var downloadJob: Job? = null

    fun checkForUpdates(manual: Boolean) {
        if (_uiState.value.isChecking) return

        viewModelScope.launch {
            val settings = settingsRepository.getSettings()
            val nowMs = clockMs()

            if (!manual) {
                if (!settings.autoCheckUpdatesEnabled) return@launch
                if (
                    settings.lastUpdateCheckEpochMs > 0L &&
                    nowMs - settings.lastUpdateCheckEpochMs < AUTO_CHECK_COOLDOWN_MS
                ) {
                    return@launch
                }
            } else {
                _uiState.update {
                    it.copy(
                        isChecking = true,
                        checkStatusMessage = "Checking…",
                    )
                }
            }

            try {
                settingsRepository.setLastUpdateCheckEpochMs(nowMs)
                val result = updateRepository.fetchLatestRelease(
                    includePreReleases = settings.includeBetaUpdates,
                )
                result.fold(
                    onSuccess = { release ->
                        val isNewer = isNewerVersion(currentVersionName, release.versionName)
                        val isSkipped = !manual && isSameVersion(
                            release.versionName,
                            settings.skippedUpdateVersion,
                        )
                        if (isNewer && !isSkipped) {
                            _uiState.update {
                                it.copy(
                                    availableRelease = release,
                                    showDialog = true,
                                    downloadState = UpdateDownloadState.Idle,
                                    needsInstallPermission = false,
                                    readyApkPath = null,
                                    isChecking = false,
                                    checkStatusMessage = if (manual) {
                                        "Update available: v${release.versionName}"
                                    } else {
                                        it.checkStatusMessage
                                    },
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(
                                    isChecking = false,
                                    checkStatusMessage = if (manual) {
                                        "You're up to date"
                                    } else {
                                        it.checkStatusMessage
                                    },
                                )
                            }
                        }
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                isChecking = false,
                                checkStatusMessage = if (manual) {
                                    error.message ?: "Failed to check for updates."
                                } else {
                                    it.checkStatusMessage
                                },
                            )
                        }
                    },
                )
            } catch (e: CancellationException) {
                _uiState.update { it.copy(isChecking = false) }
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isChecking = false,
                        checkStatusMessage = if (manual) {
                            e.message ?: "Failed to check for updates."
                        } else {
                            it.checkStatusMessage
                        },
                    )
                }
            }
        }
    }

    fun startDownloadAndInstall() {
        val release = _uiState.value.availableRelease ?: return
        val currentDownloadState = _uiState.value.downloadState
        if (
            currentDownloadState is UpdateDownloadState.Downloading ||
            currentDownloadState is UpdateDownloadState.Verifying
        ) {
            return
        }

        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    needsInstallPermission = false,
                    readyApkPath = null,
                    downloadState = UpdateDownloadState.Downloading(
                        bytesRead = 0L,
                        totalBytes = release.apkSizeBytes,
                        progress = 0f,
                    ),
                )
            }

            try {
                updateRepository.downloadApk(release).collect { state ->
                    when (state) {
                        is UpdateDownloadState.ReadyToInstall -> {
                            _uiState.update {
                                it.copy(
                                    downloadState = UpdateDownloadState.Verifying,
                                    readyApkPath = null,
                                )
                            }
                            val verified = updateRepository.verifyApkSignature(state.apkPath)
                            if (!verified) {
                                _uiState.update {
                                    it.copy(
                                        downloadState = UpdateDownloadState.Error(
                                            "Update signature verification failed. The downloaded file was removed for your safety.",
                                        ),
                                        needsInstallPermission = false,
                                        readyApkPath = null,
                                    )
                                }
                            } else if (!apkInstaller.canRequestPackageInstalls()) {
                                _uiState.update {
                                    it.copy(
                                        downloadState = state,
                                        needsInstallPermission = true,
                                        readyApkPath = state.apkPath,
                                    )
                                }
                            } else {
                                _uiState.update {
                                    it.copy(
                                        downloadState = state,
                                        needsInstallPermission = false,
                                        readyApkPath = state.apkPath,
                                    )
                                }
                                if (!apkInstaller.installApk(state.apkPath)) {
                                    _uiState.update {
                                        it.copy(
                                            downloadState = UpdateDownloadState.Error(
                                                "Unable to launch the Android package installer.",
                                            ),
                                        )
                                    }
                                }
                            }
                        }

                        else -> {
                            _uiState.update { it.copy(downloadState = state) }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        downloadState = UpdateDownloadState.Error(
                            e.message ?: "Failed to download update.",
                        ),
                    )
                }
            }
        }
    }

    fun openInstallPermissionSettings() {
        apkInstaller.openInstallPermissionSettings()
    }

    fun retryInstallAfterPermission() {
        val apkPath = _uiState.value.readyApkPath ?: return
        if (!apkInstaller.canRequestPackageInstalls()) return

        _uiState.update { it.copy(needsInstallPermission = false) }
        if (!apkInstaller.installApk(apkPath)) {
            _uiState.update {
                it.copy(
                    downloadState = UpdateDownloadState.Error(
                        "Unable to launch the Android package installer.",
                    ),
                )
            }
        }
    }

    fun dismissUpdateDialog() {
        downloadJob?.cancel()
        downloadJob = null
        _uiState.update {
            it.copy(
                showDialog = false,
                needsInstallPermission = false,
                downloadState = UpdateDownloadState.Idle,
            )
        }
    }

    fun skipVersion(versionName: String) {
        downloadJob?.cancel()
        downloadJob = null
        viewModelScope.launch {
            settingsRepository.setSkippedUpdateVersion(versionName)
        }
        _uiState.update {
            it.copy(
                showDialog = false,
                needsInstallPermission = false,
                downloadState = UpdateDownloadState.Idle,
            )
        }
    }

    private fun isSameVersion(candidate: String, skipped: String): Boolean {
        if (skipped.isBlank()) return false
        if (candidate == skipped) return true
        val parsedCandidate = SemanticVersion.parse(candidate) ?: return false
        val parsedSkipped = SemanticVersion.parse(skipped) ?: return false
        return parsedCandidate == parsedSkipped
    }

    companion object {
        const val AUTO_CHECK_COOLDOWN_MS = 6L * 3_600_000L

        fun factory(
            updateRepository: UpdateRepository,
            apkInstaller: ApkInstaller,
            settingsRepository: SettingsRepository,
            currentVersionName: String = BuildConfig.VERSION_NAME,
            clockMs: () -> Long = { System.currentTimeMillis() },
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(AppUpdateViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return AppUpdateViewModel(
                    updateRepository = updateRepository,
                    apkInstaller = apkInstaller,
                    settingsRepository = settingsRepository,
                    currentVersionName = currentVersionName,
                    clockMs = clockMs,
                ) as T
            }
        }
    }
}
