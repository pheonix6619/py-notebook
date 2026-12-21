package com.pynb.app.domain.model

data class OtaReleaseInfo(
    val versionName: String,
    val tagName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val sizeBytes: Long,
    val expectedSha256: String?,
)

sealed interface OtaStatus {
    data object Idle : OtaStatus
    data object Checking : OtaStatus
    data class UpToDate(val currentVersion: String) : OtaStatus
    data class UpdateAvailable(val release: OtaReleaseInfo) : OtaStatus
    data class Downloading(
        val progressFraction: Float,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : OtaStatus

    data class ReadyToInstall(val apkAbsolutePath: String) : OtaStatus
    data class Error(val message: String) : OtaStatus
}
