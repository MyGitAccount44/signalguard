package com.tgspamshield.data.update

import com.tgspamshield.domain.update.AppReleaseInfo
import com.tgspamshield.domain.update.SemanticVersion
import org.json.JSONObject

object GitHubReleaseParser {

    fun parse(json: String): Result<AppReleaseInfo> {
        if (json.isBlank()) {
            return Result.failure(IllegalArgumentException("Empty GitHub release response."))
        }

        return runCatching {
            val root = JSONObject(json)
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

            AppReleaseInfo(
                versionName = versionName,
                tagName = tagName,
                title = title,
                releaseNotes = releaseNotes,
                apkDownloadUrl = resolvedApk.downloadUrl,
                apkFileName = resolvedApk.fileName,
                apkSizeBytes = resolvedApk.sizeBytes,
                htmlUrl = htmlUrl,
            )
        }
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
