package com.pynb.app.domain.repository

import com.pynb.app.domain.model.OtaReleaseInfo
import com.pynb.app.domain.model.OtaStatus
import kotlinx.coroutines.flow.Flow

interface OtaUpdateRepository {
    fun getInstalledVersionName(): String
    suspend fun checkForUpdate(repoSlugOrManifestUrl: String): OtaStatus
    fun downloadUpdate(release: OtaReleaseInfo): Flow<OtaStatus>
}
