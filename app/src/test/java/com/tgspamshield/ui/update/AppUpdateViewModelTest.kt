package com.tgspamshield.ui.update

import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.data.update.ApkInstaller
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.update.AppReleaseInfo
import com.tgspamshield.domain.update.UpdateDownloadState
import com.tgspamshield.domain.update.UpdateRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdateViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun autoCheckRespectsSixHourCooldownAndRunsAfterCooldownExpires() = runTest {
        var currentNowMs = 1_750_000_000_000L
        val release = sampleRelease(versionName = "1.9.0")
        val fakeRepo = FakeUpdateRepository(fetchResult = Result.success(release))
        val fakeInstaller = FakeApkInstaller()
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(
                autoCheckUpdatesEnabled = true,
                lastUpdateCheckEpochMs = currentNowMs - (5L * 3_600_000L),
            ),
        )

        val viewModel = AppUpdateViewModel(
            updateRepository = fakeRepo,
            apkInstaller = fakeInstaller,
            settingsRepository = settingsRepo,
            currentVersionName = "1.8.0",
            clockMs = { currentNowMs },
        )

        // Within 6h cooldown -> skipped
        viewModel.checkForUpdates(manual = false)
        advanceUntilIdle()
        assertEquals(0, fakeRepo.fetchCalls)
        assertFalse(viewModel.uiState.value.showDialog)

        // Advance past 6h cooldown -> runs and opens dialog
        currentNowMs += 2L * 3_600_000L
        viewModel.checkForUpdates(manual = false)
        advanceUntilIdle()
        assertEquals(1, fakeRepo.fetchCalls)
        assertTrue(viewModel.uiState.value.showDialog)
        assertEquals(release, viewModel.uiState.value.availableRelease)
        assertEquals(currentNowMs, settingsRepo.settings.value.lastUpdateCheckEpochMs)
    }

    @Test
    fun autoCheckSkipsWhenDisabledOrSkippedVersionMatches() = runTest {
        val release = sampleRelease(versionName = "1.9.0")
        val fakeRepo = FakeUpdateRepository(fetchResult = Result.success(release))
        val fakeInstaller = FakeApkInstaller()

        // Disabled auto-check
        val disabledSettings = InMemorySettingsRepository(
            ShieldSettings(autoCheckUpdatesEnabled = false, lastUpdateCheckEpochMs = 0L),
        )
        val disabledVm = AppUpdateViewModel(
            updateRepository = fakeRepo,
            apkInstaller = fakeInstaller,
            settingsRepository = disabledSettings,
            currentVersionName = "1.8.0",
            clockMs = { 100_000L },
        )
        disabledVm.checkForUpdates(manual = false)
        advanceUntilIdle()
        assertEquals(0, fakeRepo.fetchCalls)

        // Skipped version
        val skippedSettings = InMemorySettingsRepository(
            ShieldSettings(
                autoCheckUpdatesEnabled = true,
                lastUpdateCheckEpochMs = 0L,
                skippedUpdateVersion = "1.9.0",
            ),
        )
        val skippedVm = AppUpdateViewModel(
            updateRepository = fakeRepo,
            apkInstaller = fakeInstaller,
            settingsRepository = skippedSettings,
            currentVersionName = "1.8.0",
            clockMs = { 200_000L },
        )
        skippedVm.checkForUpdates(manual = false)
        advanceUntilIdle()
        assertEquals(1, fakeRepo.fetchCalls)
        assertFalse(skippedVm.uiState.value.showDialog)
    }

    @Test
    fun manualCheckBypassesCooldownAndSkippedVersionAndReportsUpToDate() = runTest {
        val nowMs = 50_000_000L
        val newerRelease = sampleRelease(versionName = "1.9.0")
        val fakeRepo = FakeUpdateRepository(fetchResult = Result.success(newerRelease))
        val fakeInstaller = FakeApkInstaller()
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(
                autoCheckUpdatesEnabled = false,
                lastUpdateCheckEpochMs = nowMs - 1_000L,
                skippedUpdateVersion = "1.9.0",
            ),
        )

        val viewModel = AppUpdateViewModel(
            updateRepository = fakeRepo,
            apkInstaller = fakeInstaller,
            settingsRepository = settingsRepo,
            currentVersionName = "1.8.0",
            clockMs = { nowMs },
        )

        // Manual check bypasses cooldown & skippedVersion
        viewModel.checkForUpdates(manual = true)
        advanceUntilIdle()
        assertEquals(1, fakeRepo.fetchCalls)
        assertTrue(viewModel.uiState.value.showDialog)
        assertEquals(newerRelease, viewModel.uiState.value.availableRelease)

        // Up-to-date check
        fakeRepo.fetchResult = Result.success(sampleRelease(versionName = "1.8.0"))
        viewModel.dismissUpdateDialog()
        viewModel.checkForUpdates(manual = true)
        advanceUntilIdle()
        assertEquals(2, fakeRepo.fetchCalls)
        assertFalse(viewModel.uiState.value.showDialog)
        assertEquals("You're up to date", viewModel.uiState.value.checkStatusMessage)
    }

    @Test
    fun downloadVerifyAndInstallFlowSucceedsWhenPermissionGranted() = runTest {
        val release = sampleRelease(versionName = "1.9.0")
        val apkPath = "/data/local/tmp/updates/signalguard-1.9.0.apk"
        val fakeRepo = FakeUpdateRepository(
            fetchResult = Result.success(release),
            downloadEmissions = listOf(
                UpdateDownloadState.Downloading(bytesRead = 500_000L, totalBytes = 1_000_000L, progress = 0.5f),
                UpdateDownloadState.ReadyToInstall(apkPath),
            ),
            verifySignatureResult = true,
        )
        val fakeInstaller = FakeApkInstaller(canInstall = true, installResult = true)
        val settingsRepo = InMemorySettingsRepository()

        val viewModel = AppUpdateViewModel(
            updateRepository = fakeRepo,
            apkInstaller = fakeInstaller,
            settingsRepository = settingsRepo,
            currentVersionName = "1.8.0",
            clockMs = { 10_000L },
        )

        viewModel.checkForUpdates(manual = true)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.showDialog)

        viewModel.startDownloadAndInstall()
        advanceUntilIdle()

        assertEquals(listOf(apkPath), fakeRepo.verifiedPaths)
        assertEquals(listOf(apkPath), fakeInstaller.installedPaths)
        assertFalse(viewModel.uiState.value.needsInstallPermission)
        assertEquals(apkPath, viewModel.uiState.value.readyApkPath)
        assertEquals(UpdateDownloadState.ReadyToInstall(apkPath), viewModel.uiState.value.downloadState)
    }

    @Test
    fun signatureMismatchShowsSecurityErrorAndDoesNotInstall() = runTest {
        val release = sampleRelease(versionName = "1.9.0")
        val apkPath = "/data/local/tmp/updates/bad.apk"
        val fakeRepo = FakeUpdateRepository(
            fetchResult = Result.success(release),
            downloadEmissions = listOf(
                UpdateDownloadState.Downloading(bytesRead = 1_000_000L, totalBytes = 1_000_000L, progress = 1f),
                UpdateDownloadState.ReadyToInstall(apkPath),
            ),
            verifySignatureResult = false,
        )
        val fakeInstaller = FakeApkInstaller(canInstall = true)
        val settingsRepo = InMemorySettingsRepository()

        val viewModel = AppUpdateViewModel(
            updateRepository = fakeRepo,
            apkInstaller = fakeInstaller,
            settingsRepository = settingsRepo,
            currentVersionName = "1.8.0",
            clockMs = { 10_000L },
        )

        viewModel.checkForUpdates(manual = true)
        advanceUntilIdle()
        viewModel.startDownloadAndInstall()
        advanceUntilIdle()

        assertTrue(fakeInstaller.installedPaths.isEmpty())
        assertNull(viewModel.uiState.value.readyApkPath)
        assertFalse(viewModel.uiState.value.needsInstallPermission)
        val errorState = viewModel.uiState.value.downloadState as UpdateDownloadState.Error
        assertEquals(
            "Update signature verification failed. The downloaded file was removed for your safety.",
            errorState.message,
        )
    }

    @Test
    fun missingInstallPermissionPromptsSettingsAndRetriesInstallOnceGranted() = runTest {
        val release = sampleRelease(versionName = "1.9.0")
        val apkPath = "/data/local/tmp/updates/signalguard-1.9.0.apk"
        val fakeRepo = FakeUpdateRepository(
            fetchResult = Result.success(release),
            downloadEmissions = listOf(
                UpdateDownloadState.ReadyToInstall(apkPath),
            ),
            verifySignatureResult = true,
        )
        val fakeInstaller = FakeApkInstaller(canInstall = false, installResult = true)
        val settingsRepo = InMemorySettingsRepository()

        val viewModel = AppUpdateViewModel(
            updateRepository = fakeRepo,
            apkInstaller = fakeInstaller,
            settingsRepository = settingsRepo,
            currentVersionName = "1.8.0",
            clockMs = { 10_000L },
        )

        viewModel.checkForUpdates(manual = true)
        advanceUntilIdle()
        viewModel.startDownloadAndInstall()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.needsInstallPermission)
        assertEquals(apkPath, viewModel.uiState.value.readyApkPath)
        assertTrue(fakeInstaller.installedPaths.isEmpty())

        viewModel.openInstallPermissionSettings()
        assertEquals(1, fakeInstaller.openSettingsCalls)

        // Still denied -> retry does nothing
        viewModel.retryInstallAfterPermission()
        assertTrue(viewModel.uiState.value.needsInstallPermission)
        assertTrue(fakeInstaller.installedPaths.isEmpty())

        // User grants permission and returns
        fakeInstaller.canInstall = true
        viewModel.retryInstallAfterPermission()
        assertFalse(viewModel.uiState.value.needsInstallPermission)
        assertEquals(listOf(apkPath), fakeInstaller.installedPaths)
    }

    @Test
    fun skipVersionPersistsSkippedVersionAndDismissesDialog() = runTest {
        val release = sampleRelease(versionName = "1.9.0")
        val fakeRepo = FakeUpdateRepository(fetchResult = Result.success(release))
        val fakeInstaller = FakeApkInstaller()
        val settingsRepo = InMemorySettingsRepository()

        val viewModel = AppUpdateViewModel(
            updateRepository = fakeRepo,
            apkInstaller = fakeInstaller,
            settingsRepository = settingsRepo,
            currentVersionName = "1.8.0",
            clockMs = { 10_000L },
        )

        viewModel.checkForUpdates(manual = true)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.showDialog)

        viewModel.skipVersion("1.9.0")
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.showDialog)
        assertEquals("1.9.0", settingsRepo.settings.value.skippedUpdateVersion)
    }

    @Test
    fun checkForUpdatesPassesIncludeBetaUpdatesFlagToRepository() = runTest {
        val betaRelease = sampleRelease(versionName = "1.9.0-beta.1", isPrerelease = true)
        val fakeRepo = FakeUpdateRepository(fetchResult = Result.success(betaRelease))
        val fakeInstaller = FakeApkInstaller()
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(includeBetaUpdates = false),
        )

        val viewModel = AppUpdateViewModel(
            updateRepository = fakeRepo,
            apkInstaller = fakeInstaller,
            settingsRepository = settingsRepo,
            currentVersionName = "1.8.3",
            clockMs = { 10_000L },
        )

        // Default OFF -> passes includePreReleases = false
        viewModel.checkForUpdates(manual = true)
        advanceUntilIdle()
        assertEquals(listOf(false), fakeRepo.recordedIncludePreReleases)

        // Opt in to beta -> passes includePreReleases = true and shows beta release dialog
        viewModel.dismissUpdateDialog()
        settingsRepo.setIncludeBetaUpdates(true)
        viewModel.checkForUpdates(manual = true)
        advanceUntilIdle()
        assertEquals(listOf(false, true), fakeRepo.recordedIncludePreReleases)
        assertTrue(viewModel.uiState.value.showDialog)
        assertEquals(betaRelease, viewModel.uiState.value.availableRelease)
        assertTrue(viewModel.uiState.value.availableRelease?.isPrerelease == true)
    }

    private fun sampleRelease(
        versionName: String,
        isPrerelease: Boolean = false,
    ) = AppReleaseInfo(
        versionName = versionName,
        tagName = "v$versionName",
        title = "SignalGuard v$versionName",
        releaseNotes = "Release notes for $versionName",
        apkDownloadUrl = "https://example.com/signalguard-$versionName.apk",
        apkFileName = "signalguard-$versionName.apk",
        apkSizeBytes = 10_485_760L,
        htmlUrl = "https://github.com/MyGitAccount44/signalguard/releases/tag/v$versionName",
        isPrerelease = isPrerelease,
    )

    private class FakeUpdateRepository(
        var fetchResult: Result<AppReleaseInfo>,
        var downloadEmissions: List<UpdateDownloadState> = emptyList(),
        var verifySignatureResult: Boolean = true,
    ) : UpdateRepository {
        var fetchCalls = 0
        val recordedIncludePreReleases = mutableListOf<Boolean>()
        val verifiedPaths = mutableListOf<String>()

        override suspend fun fetchLatestRelease(includePreReleases: Boolean): Result<AppReleaseInfo> {
            fetchCalls += 1
            recordedIncludePreReleases.add(includePreReleases)
            return fetchResult
        }

        override fun downloadApk(release: AppReleaseInfo): Flow<UpdateDownloadState> = flow {
            for (state in downloadEmissions) {
                emit(state)
            }
        }

        override suspend fun verifyApkSignature(apkPath: String): Boolean {
            verifiedPaths.add(apkPath)
            return verifySignatureResult
        }
    }

    private class FakeApkInstaller(
        var canInstall: Boolean = true,
        var installResult: Boolean = true,
    ) : ApkInstaller {
        var openSettingsCalls = 0
        val installedPaths = mutableListOf<String>()

        override fun canRequestPackageInstalls(): Boolean = canInstall

        override fun openInstallPermissionSettings() {
            openSettingsCalls += 1
        }

        override fun installApk(apkPath: String): Boolean {
            installedPaths.add(apkPath)
            return installResult
        }
    }
}
