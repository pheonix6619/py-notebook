package com.pynb.app.data

import android.app.job.JobParameters
import android.app.job.JobService
import com.pynb.app.domain.model.OtaStatus
import com.pynb.app.domain.repository.OtaUpdateRepository
import com.pynb.app.domain.repository.SettingsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class OtaUpdateJobService : JobService() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface OtaJobEntryPoint {
        fun settingsRepository(): SettingsRepository
        fun otaUpdateRepository(): OtaUpdateRepository
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        if (params == null) {
            return false
        }
        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            OtaJobEntryPoint::class.java,
        )
        val settingsRepo = entryPoint.settingsRepository()
        val otaRepo = entryPoint.otaUpdateRepository()
        val settings = settingsRepo.settings.value

        if (!settings.autoCheckOta || !settings.otaNotificationsEnabled || !otaRepo.canPostNotifications()) {
            return false
        }
        val currentStatus = otaRepo.status.value
        if (currentStatus is OtaStatus.Downloading || currentStatus is OtaStatus.ReadyToInstall) {
            return false
        }

        activeJob = scope.launch {
            var completedNormally = false
            try {
                val status = otaRepo.checkForUpdate(settings.otaSourceUrl)
                if (status is OtaStatus.UpdateAvailable) {
                    val latestSettings = settingsRepo.settings.value
                    val release = status.release
                    val isSkipped = release.versionName == latestSettings.skippedOtaVersion
                    val alreadyNotified = release.versionName == latestSettings.lastNotifiedOtaVersion
                    if (latestSettings.autoCheckOta && latestSettings.otaNotificationsEnabled && !isSkipped && !alreadyNotified) {
                        val posted = otaRepo.notifyUpdateAvailable(release)
                        if (posted) {
                            settingsRepo.updateSettings {
                                it.copy(lastNotifiedOtaVersion = release.versionName)
                            }
                        }
                    }
                }
                completedNormally = true
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                completedNormally = true
            } finally {
                if (completedNormally || isActive) {
                    jobFinished(params, false)
                }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        activeJob?.cancel()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
