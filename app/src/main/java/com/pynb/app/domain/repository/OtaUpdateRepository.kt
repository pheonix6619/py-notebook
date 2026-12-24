package com.pynb.app.domain.repository

import com.pynb.app.domain.model.OtaReleaseInfo
import com.pynb.app.domain.model.OtaStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface OtaUpdateRepository {
    val status: StateFlow<OtaStatus>
    fun getInstalledVersionName(): String
    suspend fun checkForUpdate(repoSlugOrManifestUrl: String): OtaStatus
    fun downloadUpdate(release: OtaReleaseInfo): Flow<OtaStatus>
    fun syncBackgroundSchedule(enabled: Boolean)
    fun canPostNotifications(): Boolean
    fun notifyUpdateAvailable(release: OtaReleaseInfo): Boolean
    fun cancelUpdateNotification()
}
