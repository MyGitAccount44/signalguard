package com.tgspamshield.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertFalse(info.isPrerelease)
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

    @Test
    fun parsesPrereleaseFlagOnSingleRelease() {
        val json = """
            {
              "tag_name": "v1.9.0-beta.1",
              "name": "SignalGuard v1.9.0-beta.1",
              "prerelease": true,
              "body": "Beta notes",
              "html_url": "https://github.com/MyGitAccount44/signalguard/releases/tag/v1.9.0-beta.1",
              "assets": [
                {
                  "name": "signalguard-v1.9.0-beta.1.apk",
                  "browser_download_url": "https://example.com/signalguard-v1.9.0-beta.1.apk",
                  "size": 10000000
                }
              ]
            }
        """.trimIndent()

        val info = GitHubReleaseParser.parse(json).getOrThrow()
        assertEquals("1.9.0-beta.1", info.versionName)
        assertTrue(info.isPrerelease)
    }

    @Test
    fun parseLatestFromReleaseListSkipsDraftsFiltersPrereleasesAndPicksNewestWithApk() {
        val jsonArray = """
            [
              {
                "tag_name": "v2.0.0",
                "draft": true,
                "prerelease": false,
                "assets": [
                  {
                    "name": "signalguard-2.0.0.apk",
                    "browser_download_url": "https://example.com/2.0.0.apk",
                    "size": 1000
                  }
                ]
              },
              {
                "tag_name": "v1.9.0-beta.10",
                "draft": false,
                "prerelease": true,
                "assets": [
                  {
                    "name": "signalguard-1.9.0-beta.10.apk",
                    "browser_download_url": "https://example.com/1.9.0-beta.10.apk",
                    "size": 1200
                  }
                ]
              },
              {
                "tag_name": "v1.9.0-beta.2",
                "draft": false,
                "prerelease": true,
                "assets": [
                  {
                    "name": "signalguard-1.9.0-beta.2.apk",
                    "browser_download_url": "https://example.com/1.9.0-beta.2.apk",
                    "size": 1100
                  }
                ]
              },
              {
                "tag_name": "v1.8.4",
                "draft": false,
                "prerelease": false,
                "assets": [
                  {
                    "name": "checksums.txt",
                    "browser_download_url": "https://example.com/checksums.txt",
                    "size": 64
                  }
                ]
              },
              {
                "tag_name": "v1.8.3",
                "draft": false,
                "prerelease": false,
                "assets": [
                  {
                    "name": "signalguard-1.8.3.apk",
                    "browser_download_url": "https://example.com/1.8.3.apk",
                    "size": 900
                  }
                ]
              }
            ]
        """.trimIndent()

        // Stable only: skips draft 2.0.0, skips prereleases, skips 1.8.4 (no .apk) -> picks 1.8.3
        val stableResult = GitHubReleaseParser.parseLatestFromReleaseList(
            jsonArrayString = jsonArray,
            includePreReleases = false,
        )
        assertTrue(stableResult.isSuccess)
        val stable = stableResult.getOrThrow()
        assertEquals("1.8.3", stable.versionName)
        assertFalse(stable.isPrerelease)

        // With pre-releases: skips draft 2.0.0, compares 1.9.0-beta.10 > 1.9.0-beta.2 > 1.8.3 -> picks 1.9.0-beta.10
        val betaResult = GitHubReleaseParser.parseLatestFromReleaseList(
            jsonArrayString = jsonArray,
            includePreReleases = true,
        )
        assertTrue(betaResult.isSuccess)
        val beta = betaResult.getOrThrow()
        assertEquals("1.9.0-beta.10", beta.versionName)
        assertTrue(beta.isPrerelease)
    }

    @Test
    fun parseLatestFromReleaseListPicksStableOverOwnBetaAndFailsWhenEmpty() {
        val stableBeatsBeta = """
            [
              {
                "tag_name": "v1.9.0-beta.2",
                "draft": false,
                "prerelease": true,
                "assets": [
                  {
                    "name": "signalguard-1.9.0-beta.2.apk",
                    "browser_download_url": "https://example.com/1.9.0-beta.2.apk",
                    "size": 1000
                  }
                ]
              },
              {
                "tag_name": "v1.9.0",
                "draft": false,
                "prerelease": false,
                "assets": [
                  {
                    "name": "signalguard-1.9.0.apk",
                    "browser_download_url": "https://example.com/1.9.0.apk",
                    "size": 1000
                  }
                ]
              }
            ]
        """.trimIndent()

        val chosen = GitHubReleaseParser.parseLatestFromReleaseList(
            jsonArrayString = stableBeatsBeta,
            includePreReleases = true,
        ).getOrThrow()
        assertEquals("1.9.0", chosen.versionName)
        assertFalse(chosen.isPrerelease)

        assertTrue(GitHubReleaseParser.parseLatestFromReleaseList("[]", includePreReleases = true).isFailure)
        assertTrue(GitHubReleaseParser.parseLatestFromReleaseList("", includePreReleases = true).isFailure)
        assertTrue(GitHubReleaseParser.parseLatestFromReleaseList("{bad", includePreReleases = true).isFailure)
    }
}
