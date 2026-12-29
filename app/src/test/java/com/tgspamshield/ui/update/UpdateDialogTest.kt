package com.tgspamshield.ui.update

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tgspamshield.domain.update.AppReleaseInfo
import com.tgspamshield.domain.update.UpdateDownloadState
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UpdateDialogTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val sampleRelease = AppReleaseInfo(
        versionName = "1.8.0",
        tagName = "v1.8.0",
        title = "SignalGuard v1.8.0",
        releaseNotes = "- Auto-updater via GitHub Releases\n- Signature verification",
        apkDownloadUrl = "https://example.com/app.apk",
        apkFileName = "signalguard-1.8.0.apk",
        apkSizeBytes = 12_582_912L, // 12.0 MB
        htmlUrl = "https://github.com/MyGitAccount44/signalguard/releases/tag/v1.8.0",
    )

    @Test
    fun displaysVersionSizeNotesAndInvokesButtons() {
        var updateClicked = false
        var laterClicked = false
        var skippedVersion: String? = null

        composeRule.setContent {
            TgSpamShieldTheme {
                UpdateDialog(
                    release = sampleRelease,
                    downloadState = UpdateDownloadState.Idle,
                    needsInstallPermission = false,
                    onUpdateNow = { updateClicked = true },
                    onLater = { laterClicked = true },
                    onSkip = { skippedVersion = it },
                    onOpenInstallPermissionSettings = {},
                    onRetryInstallAfterPermission = {},
                )
            }
        }

        composeRule.onNodeWithTag("update_available_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Update Available — v1.8.0").assertIsDisplayed()
        composeRule.onNodeWithTag("badge_beta_release").assertDoesNotExist()
        composeRule.onNodeWithText("Package size: 12.0 MB").assertIsDisplayed()
        composeRule.onNodeWithText(
            "- Auto-updater via GitHub Releases\n- Signature verification",
        ).assertIsDisplayed()

        composeRule.onNodeWithTag("btn_update_now").performClick()
        assertTrue(updateClicked)

        composeRule.onNodeWithTag("btn_update_later").performClick()
        assertTrue(laterClicked)

        composeRule.onNodeWithTag("btn_update_skip").performClick()
        assertEquals("1.8.0", skippedVersion)
    }

    @Test
    fun displaysDownloadProgressAndVerifyingStates() {
        composeRule.setContent {
            TgSpamShieldTheme {
                UpdateDialog(
                    release = sampleRelease,
                    downloadState = UpdateDownloadState.Downloading(
                        bytesRead = 6_291_456L, // 6.0 MB
                        totalBytes = 12_582_912L, // 12.0 MB
                        progress = 0.5f,
                    ),
                    needsInstallPermission = false,
                    onUpdateNow = {},
                    onLater = {},
                    onSkip = {},
                    onOpenInstallPermissionSettings = {},
                    onRetryInstallAfterPermission = {},
                )
            }
        }

        composeRule.onNodeWithTag("update_download_progress").assertIsDisplayed()
        composeRule.onNodeWithText("6.0 MB / 12.0 MB (50%)").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_update_now").assertIsNotEnabled()
    }

    @Test
    fun displaysVerifyingAndInstallPermissionPrompts() {
        var openSettingsClicked = false
        var installNowClicked = false

        composeRule.setContent {
            TgSpamShieldTheme {
                UpdateDialog(
                    release = sampleRelease,
                    downloadState = UpdateDownloadState.Verifying,
                    needsInstallPermission = true,
                    onUpdateNow = {},
                    onLater = {},
                    onSkip = {},
                    onOpenInstallPermissionSettings = { openSettingsClicked = true },
                    onRetryInstallAfterPermission = { installNowClicked = true },
                )
            }
        }

        composeRule.onNodeWithText("Verifying signature…").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Android requires the \"Install unknown apps\" permission for SignalGuard to install this update.",
        ).assertIsDisplayed()

        composeRule.onNodeWithTag("btn_open_install_settings").performClick()
        assertTrue(openSettingsClicked)

        composeRule.onNodeWithTag("btn_install_now").performClick()
        assertTrue(installNowClicked)
    }

    @Test
    fun displaysBetaBadgeWhenReleaseIsPrerelease() {
        val betaRelease = sampleRelease.copy(
            versionName = "1.9.0-beta.1",
            tagName = "v1.9.0-beta.1",
            title = "SignalGuard v1.9.0-beta.1",
            isPrerelease = true,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                UpdateDialog(
                    release = betaRelease,
                    downloadState = UpdateDownloadState.Idle,
                    needsInstallPermission = false,
                    onUpdateNow = {},
                    onLater = {},
                    onSkip = {},
                    onOpenInstallPermissionSettings = {},
                    onRetryInstallAfterPermission = {},
                )
            }
        }

        composeRule.onNodeWithText("Update Available — v1.9.0-beta.1").assertIsDisplayed()
        composeRule.onNodeWithTag("badge_beta_release").assertIsDisplayed()
        composeRule.onNodeWithText("BETA").assertIsDisplayed()
    }
}
