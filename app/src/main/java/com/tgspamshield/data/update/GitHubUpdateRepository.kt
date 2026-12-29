package com.tgspamshield.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import com.tgspamshield.BuildConfig
import com.tgspamshield.domain.update.AppReleaseInfo
import com.tgspamshield.domain.update.UpdateDownloadState
import com.tgspamshield.domain.update.UpdateRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class GitHubUpdateRepository(
    private val context: Context,
    private val latestReleaseUrl: String = DEFAULT_LATEST_RELEASE_URL,
    private val releasesListUrl: String = DEFAULT_RELEASES_LIST_URL,
    private val userAgent: String = "SignalGuard-Android/${BuildConfig.VERSION_NAME}",
) : UpdateRepository {

    override suspend fun fetchLatestRelease(includePreReleases: Boolean): Result<AppReleaseInfo> = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val targetUrl = if (includePreReleases) releasesListUrl else latestReleaseUrl
            connection = openConnectionWithRedirects(
                urlString = targetUrl,
                acceptHeader = GITHUB_API_ACCEPT,
            )
            val statusCode = connection.responseCode
            if (statusCode !in 200..299) {
                return@withContext Result.failure(
                    IOException("GitHub release check failed with HTTP $statusCode."),
                )
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            if (includePreReleases) {
                GitHubReleaseParser.parseLatestFromReleaseList(body, includePreReleases = true)
            } else {
                GitHubReleaseParser.parse(body)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }

    override fun downloadApk(release: AppReleaseInfo): Flow<UpdateDownloadState> = flow {
        val updatesDir = File(context.cacheDir, UPDATES_DIR_NAME).apply { mkdirs() }
        clearCachedApks(updatesDir)

        val safeFileName = File(release.apkFileName).name
            .takeIf { it.isNotBlank() && it.endsWith(".apk", ignoreCase = true) }
            ?: "signalguard-update.apk"
        val targetFile = File(updatesDir, safeFileName)

        var connection: HttpURLConnection? = null
        try {
            connection = openConnectionWithRedirects(
                urlString = release.apkDownloadUrl,
                acceptHeader = OCTET_STREAM_ACCEPT,
            )
            val statusCode = connection.responseCode
            if (statusCode !in 200..299) {
                emit(UpdateDownloadState.Error("APK download failed with HTTP $statusCode."))
                return@flow
            }

            val totalBytes = connection.contentLengthLong.takeIf { it > 0L }
                ?: release.apkSizeBytes.coerceAtLeast(0L)

            emit(
                UpdateDownloadState.Downloading(
                    bytesRead = 0L,
                    totalBytes = totalBytes,
                    progress = 0f,
                ),
            )

            var bytesReadTotal = 0L
            var lastEmitTimeMs = 0L
            var lastEmitPercent = -1

            connection.inputStream.use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        bytesReadTotal += read

                        val progress = if (totalBytes > 0L) {
                            (bytesReadTotal.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        val percent = (progress * 100f).toInt()
                        val nowMs = System.currentTimeMillis()
                        if (
                            nowMs - lastEmitTimeMs >= PROGRESS_THROTTLE_MS ||
                            (totalBytes > 0L && percent >= lastEmitPercent + 2)
                        ) {
                            emit(
                                UpdateDownloadState.Downloading(
                                    bytesRead = bytesReadTotal,
                                    totalBytes = totalBytes,
                                    progress = progress,
                                ),
                            )
                            lastEmitTimeMs = nowMs
                            lastEmitPercent = percent
                        }
                    }
                    output.flush()
                }
            }

            emit(
                UpdateDownloadState.Downloading(
                    bytesRead = bytesReadTotal,
                    totalBytes = if (totalBytes > 0L) totalBytes else bytesReadTotal,
                    progress = 1f,
                ),
            )
            emit(UpdateDownloadState.ReadyToInstall(targetFile.absolutePath))
        } catch (e: CancellationException) {
            targetFile.delete()
            throw e
        } catch (e: Exception) {
            targetFile.delete()
            emit(UpdateDownloadState.Error(e.message ?: "Failed to download update."))
        } finally {
            connection?.disconnect()
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun verifyApkSignature(apkPath: String): Boolean = withContext(Dispatchers.IO) {
        val apkFile = File(apkPath)
        if (!apkFile.exists() || !apkFile.isFile) {
            return@withContext false
        }

        try {
            val pm = context.packageManager
            val installedInfo = getInstalledPackageInfo(pm, context.packageName)
            val archiveInfo = getArchivePackageInfo(pm, apkFile.absolutePath)

            if (installedInfo == null || archiveInfo == null) {
                apkFile.delete()
                return@withContext false
            }

            if (!archiveInfo.packageName.isNullOrBlank() && archiveInfo.packageName != context.packageName) {
                apkFile.delete()
                return@withContext false
            }

            val installedDigests = extractSigningCertSha256(installedInfo)
            val archiveDigests = extractSigningCertSha256(archiveInfo)

            val matches = installedDigests.isNotEmpty() &&
                archiveDigests.isNotEmpty() &&
                installedDigests == archiveDigests

            if (!matches) {
                apkFile.delete()
            }
            matches
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            apkFile.delete()
            false
        }
    }

    private suspend fun openConnectionWithRedirects(
        urlString: String,
        acceptHeader: String,
        maxRedirects: Int = MAX_REDIRECTS,
    ): HttpURLConnection {
        var currentUrl = urlString
        var redirects = 0

        while (true) {
            currentCoroutineContext().ensureActive()
            val connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("Accept", acceptHeader)
                setRequestProperty("User-Agent", userAgent)
            }

            val statusCode = connection.responseCode
            if (statusCode in REDIRECT_CODES) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                if (location.isNullOrBlank() || redirects >= maxRedirects) {
                    throw IOException("Too many or invalid redirects (HTTP $statusCode).")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
                redirects += 1
                continue
            }

            return connection
        }
    }

    private fun clearCachedApks(updatesDir: File) {
        updatesDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith(".apk", ignoreCase = true)) {
                file.delete()
            }
        }
    }

    private fun getInstalledPackageInfo(pm: PackageManager, packageName: String): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
        }
    }

    private fun getArchivePackageInfo(pm: PackageManager, apkPath: String): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                apkPath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)
        }
    }

    private fun extractSigningCertSha256(packageInfo: PackageInfo): Set<String> {
        val signatures: Array<out Signature>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = packageInfo.signingInfo
            when {
                signingInfo == null -> {
                    @Suppress("DEPRECATION")
                    packageInfo.signatures
                }
                signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners
                else -> signingInfo.signingCertificateHistory ?: signingInfo.apkContentsSigners
            }
        } else {
            @Suppress("DEPRECATION")
            packageInfo.signatures
        }

        if (signatures.isNullOrEmpty()) return emptySet()

        val digest = MessageDigest.getInstance("SHA-256")
        return signatures.map { signature ->
            digest.digest(signature.toByteArray())
                .joinToString(separator = "") { byte -> "%02x".format(byte) }
        }.toSet()
    }

    companion object {
        const val DEFAULT_LATEST_RELEASE_URL =
            "https://api.github.com/repos/MyGitAccount44/signalguard/releases/latest"
        const val DEFAULT_RELEASES_LIST_URL =
            "https://api.github.com/repos/MyGitAccount44/signalguard/releases?per_page=10"
        private const val GITHUB_API_ACCEPT = "application/vnd.github+json"
        private const val OCTET_STREAM_ACCEPT = "application/octet-stream"
        private const val UPDATES_DIR_NAME = "updates"
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val MAX_REDIRECTS = 5
        private const val PROGRESS_THROTTLE_MS = 100L
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}
