package com.tgspamshield.domain.update

import kotlinx.coroutines.flow.Flow

interface UpdateRepository {
    suspend fun fetchLatestRelease(includePreReleases: Boolean = false): Result<AppReleaseInfo>
    fun downloadApk(release: AppReleaseInfo): Flow<UpdateDownloadState>
    suspend fun verifyApkSignature(apkPath: String): Boolean
}
