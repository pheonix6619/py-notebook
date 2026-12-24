package com.pynb.app

import android.app.Application
import com.pynb.app.data.OtaNotificationPublisher
import com.pynb.app.domain.repository.OtaUpdateRepository
import com.pynb.app.domain.repository.SettingsRepository
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class PyNbApplication : Application() {

    @Inject
    lateinit var otaNotificationPublisher: OtaNotificationPublisher

    @Inject
    lateinit var otaUpdateRepository: OtaUpdateRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    override fun onCreate() {
        super.onCreate()
        otaNotificationPublisher.createChannel()
        val settings = settingsRepository.settings.value
        otaUpdateRepository.syncBackgroundSchedule(
            settings.autoCheckOta && settings.otaNotificationsEnabled,
        )
    }
}
