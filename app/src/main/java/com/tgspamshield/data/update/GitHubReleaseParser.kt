package com.tgspamshield.data.update

import com.tgspamshield.domain.update.AppReleaseInfo
import com.tgspamshield.domain.update.SemanticVersion
import org.json.JSONArray
import org.json.JSONObject

object GitHubReleaseParser {

    fun parse(json: String): Result<AppReleaseInfo> {
        if (json.isBlank()) {
            return Result.failure(IllegalArgumentException("Empty GitHub release response."))
        }

        return runCatching {
            parseReleaseObject(JSONObject(json))
        }
    }

    fun parseLatestFromReleaseList(
        jsonArrayString: String,
        includePreReleases: Boolean,
    ): Result<AppReleaseInfo> {
        if (jsonArrayString.isBlank()) {
            return Result.failure(IllegalArgumentException("Empty GitHub releases response."))
        }

        return runCatching {
            val array = JSONArray(jsonArrayString)
            var bestVersion: SemanticVersion? = null
            var bestRelease: AppReleaseInfo? = null

            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                if (obj.optBoolean("draft", false)) continue
                val isPrerelease = obj.optBoolean("prerelease", false)
                if (!includePreReleases && isPrerelease) continue

                val release = runCatching { parseReleaseObject(obj) }.getOrNull() ?: continue
                val version = SemanticVersion.parse(release.versionName) ?: continue

                val currentBest = bestVersion
                if (currentBest == null || version > currentBest) {
                    bestVersion = version
                    bestRelease = release
                }
            }

            bestRelease ?: throw IllegalStateException("No matching release with an .apk asset found.")
        }
    }

    private fun parseReleaseObject(root: JSONObject): AppReleaseInfo {
        val tagName = root.optCleanString("tag_name")
        require(tagName.isNotEmpty()) { "Missing release tag_name." }

        val versionName = tagName
            .removePrefix("v")
            .removePrefix("V")
            .trim()
        require(versionName.isNotEmpty() && SemanticVersion.parse(versionName) != null) {
            "Invalid release version tag: $tagName"
        }

        val title = root.optCleanString("name").ifEmpty { tagName }
        val releaseNotes = root.optCleanString("body")
        val htmlUrl = root.optCleanString("html_url")
        val isPrerelease = root.optBoolean("prerelease", false)

        val assets = root.optJSONArray("assets")
            ?: throw IllegalStateException("Release has no assets.")

        var apkAsset: ApkAsset? = null
        for (i in 0 until assets.length()) {
            val assetObj = assets.optJSONObject(i) ?: continue
            val assetName = assetObj.optCleanString("name")
            val downloadUrl = assetObj.optCleanString("browser_download_url")
            if (
                assetName.endsWith(".apk", ignoreCase = true) &&
                downloadUrl.isNotEmpty()
            ) {
                val sizeBytes = assetObj.optLong("size", 0L).coerceAtLeast(0L)
                apkAsset = ApkAsset(
                    fileName = assetName,
                    downloadUrl = downloadUrl,
                    sizeBytes = sizeBytes,
                )
                break
            }
        }

        val resolvedApk = apkAsset
            ?: throw IllegalStateException("Release $tagName has no .apk asset.")

        return AppReleaseInfo(
            versionName = versionName,
            tagName = tagName,
            title = title,
            releaseNotes = releaseNotes,
            apkDownloadUrl = resolvedApk.downloadUrl,
            apkFileName = resolvedApk.fileName,
            apkSizeBytes = resolvedApk.sizeBytes,
            htmlUrl = htmlUrl,
            isPrerelease = isPrerelease,
        )
    }

    private data class ApkAsset(
        val fileName: String,
        val downloadUrl: String,
        val sizeBytes: Long,
    )

    private fun JSONObject.optCleanString(key: String): String {
        if (isNull(key)) return ""
        return optString(key, "").trim()
    }
}
