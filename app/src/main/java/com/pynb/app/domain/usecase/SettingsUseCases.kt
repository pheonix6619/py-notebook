package com.pynb.app.domain.usecase

import com.pynb.app.domain.model.AppSettings
import com.pynb.app.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

class ObserveSettingsUseCase @Inject constructor(
    private val repository: SettingsRepository,
) {
    operator fun invoke(): StateFlow<AppSettings> = repository.settings
}

class UpdateSettingsUseCase @Inject constructor(
    private val repository: SettingsRepository,
) {
    operator fun invoke(transform: (AppSettings) -> AppSettings) =
        repository.updateSettings(transform)
}
