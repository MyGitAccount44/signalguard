package com.tgspamshield.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GitHubReleaseParserTest {

    @Test
    fun parsesValidGitHubReleaseJsonWithApkAsset() {
        val json = """
            {
              "tag_name": "v1.8.0",
              "name": "SignalGuard v1.8.0",
              "body": "### What's New\n- In-app auto-updater",
              "html_url": "https://github.com/MyGitAccount44/signalguard/releases/tag/v1.8.0",
              "assets": [
                {
                  "name": "signalguard-v1.8.0-release.apk",
                  "browser_download_url": "https://github.com/MyGitAccount44/signalguard/releases/download/v1.8.0/signalguard-v1.8.0-release.apk",
                  "size": 12582912
                }
              ]
            }
        """.trimIndent()

        val result = GitHubReleaseParser.parse(json)
        assertTrue(result.isSuccess)
        val info = result.getOrThrow()
        assertEquals("1.8.0", info.versionName)
        assertEquals("v1.8.0", info.tagName)
        assertEquals("SignalGuard v1.8.0", info.title)
        assertEquals("### What's New\n- In-app auto-updater", info.releaseNotes)
        assertEquals(
            "https://github.com/MyGitAccount44/signalguard/releases/download/v1.8.0/signalguard-v1.8.0-release.apk",
            info.apkDownloadUrl,
        )
        assertEquals("signalguard-v1.8.0-release.apk", info.apkFileName)
        assertEquals(12582912L, info.apkSizeBytes)
        assertEquals("https://github.com/MyGitAccount44/signalguard/releases/tag/v1.8.0", info.htmlUrl)
    }

    @Test
    fun skipsNonApkAssetsAndSelectsFirstApkAsset() {
        val json = """
            {
              "tag_name": "v1.9.0",
              "name": null,
              "body": null,
              "html_url": "https://github.com/MyGitAccount44/signalguard/releases/tag/v1.9.0",
              "assets": [
                {
                  "name": "checksums.sha256",
                  "browser_download_url": "https://example.com/checksums.sha256",
                  "size": 256
                },
                {
                  "name": "source.zip",
                  "browser_download_url": "https://example.com/source.zip",
                  "size": 100000
                },
                {
                  "name": "SignalGuard-1.9.0.APK",
                  "browser_download_url": "https://example.com/SignalGuard-1.9.0.APK",
                  "size": 9876543
                },
                {
                  "name": "SignalGuard-1.9.0-arm64.apk",
                  "browser_download_url": "https://example.com/SignalGuard-1.9.0-arm64.apk",
                  "size": 8765432
                }
              ]
            }
        """.trimIndent()

        val result = GitHubReleaseParser.parse(json)
        assertTrue(result.isSuccess)
        val info = result.getOrThrow()
        assertEquals("1.9.0", info.versionName)
        assertEquals("v1.9.0", info.title)
        assertEquals("", info.releaseNotes)
        assertEquals("SignalGuard-1.9.0.APK", info.apkFileName)
        assertEquals("https://example.com/SignalGuard-1.9.0.APK", info.apkDownloadUrl)
        assertEquals(9876543L, info.apkSizeBytes)
    }

    @Test
    fun failsGracefullyWhenNoApkAssetIsPresent() {
        val json = """
            {
              "tag_name": "v1.8.0",
              "name": "SignalGuard v1.8.0",
              "assets": [
                {
                  "name": "checksums.txt",
                  "browser_download_url": "https://example.com/checksums.txt",
                  "size": 128
                }
              ]
            }
        """.trimIndent()

        val result = GitHubReleaseParser.parse(json)
        assertTrue(result.isFailure)
    }

    @Test
    fun failsGracefullyOnMalformedOrEmptyJson() {
        assertTrue(GitHubReleaseParser.parse("").isFailure)
        assertTrue(GitHubReleaseParser.parse("{not-json").isFailure)
        assertTrue(GitHubReleaseParser.parse("""{"assets": []}""").isFailure)
        assertTrue(GitHubReleaseParser.parse("""{"tag_name": "invalid", "assets": []}""").isFailure)
    }
}
