package com.pynb.app.domain.usecase

import com.pynb.app.domain.model.OtaReleaseInfo
import com.pynb.app.domain.model.OtaStatus
import com.pynb.app.domain.repository.OtaUpdateRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

class ObserveOtaStatusUseCase @Inject constructor(
    private val repository: OtaUpdateRepository,
) {
    operator fun invoke(): StateFlow<OtaStatus> = repository.status
}

class GetInstalledVersionUseCase @Inject constructor(
    private val repository: OtaUpdateRepository,
) {
    operator fun invoke(): String = repository.getInstalledVersionName()
}

class CheckForOtaUpdateUseCase @Inject constructor(
    private val repository: OtaUpdateRepository,
) {
    suspend operator fun invoke(repoSlugOrManifestUrl: String): OtaStatus =
        repository.checkForUpdate(repoSlugOrManifestUrl)
}

class DownloadOtaApkUseCase @Inject constructor(
    private val repository: OtaUpdateRepository,
) {
    operator fun invoke(release: OtaReleaseInfo): Flow<OtaStatus> =
        repository.downloadUpdate(release)
}

class SyncOtaScheduleUseCase @Inject constructor(
    private val repository: OtaUpdateRepository,
) {
    operator fun invoke(enabled: Boolean) = repository.syncBackgroundSchedule(enabled)
}

class CanPostOtaNotificationsUseCase @Inject constructor(
    private val repository: OtaUpdateRepository,
) {
    operator fun invoke(): Boolean = repository.canPostNotifications()
}

class NotifyOtaUpdateUseCase @Inject constructor(
    private val repository: OtaUpdateRepository,
) {
    operator fun invoke(release: OtaReleaseInfo): Boolean = repository.notifyUpdateAvailable(release)
}

class CancelOtaNotificationUseCase @Inject constructor(
    private val repository: OtaUpdateRepository,
) {
    operator fun invoke() = repository.cancelUpdateNotification()
}
