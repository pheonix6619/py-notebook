package com.pynb.app.domain.repository

import com.pynb.app.domain.model.AppSettings
import kotlinx.coroutines.flow.StateFlow

interface SettingsRepository {
    val settings: StateFlow<AppSettings>
    fun updateSettings(transform: (AppSettings) -> AppSettings)
}
