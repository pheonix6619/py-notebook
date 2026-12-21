package com.pynb.app.domain.usecase

import com.pynb.app.domain.model.OtaReleaseInfo
import com.pynb.app.domain.model.OtaStatus
import com.pynb.app.domain.repository.OtaUpdateRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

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
