package com.pynb.app.ui.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pynb.app.domain.model.OtaReleaseInfo
import com.pynb.app.domain.model.OtaStatus
import com.pynb.app.domain.usecase.CanPostOtaNotificationsUseCase
import com.pynb.app.domain.usecase.CancelOtaNotificationUseCase
import com.pynb.app.domain.usecase.CheckForOtaUpdateUseCase
import com.pynb.app.domain.usecase.DownloadOtaApkUseCase
import com.pynb.app.domain.usecase.GetInstalledVersionUseCase
import com.pynb.app.domain.usecase.NotifyOtaUpdateUseCase
import com.pynb.app.domain.usecase.ObserveOtaStatusUseCase
import com.pynb.app.domain.usecase.ObserveSettingsUseCase
import com.pynb.app.domain.usecase.SyncOtaScheduleUseCase
import com.pynb.app.domain.usecase.UpdateSettingsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class UpdatePromptViewModel @Inject constructor(
    private val observeSettings: ObserveSettingsUseCase,
    private val updateSettings: UpdateSettingsUseCase,
    private val observeOtaStatus: ObserveOtaStatusUseCase,
    getInstalledVersion: GetInstalledVersionUseCase,
    private val checkForOtaUpdate: CheckForOtaUpdateUseCase,
    private val downloadOtaApk: DownloadOtaApkUseCase,
    private val syncOtaSchedule: SyncOtaScheduleUseCase,
    private val canPostOtaNotifications: CanPostOtaNotificationsUseCase,
    private val notifyOtaUpdate: NotifyOtaUpdateUseCase,
    private val cancelOtaNotification: CancelOtaNotificationUseCase,
) : ViewModel() {

    private val initialSettings = observeSettings().value
    private val _state = MutableStateFlow(
        UpdatePromptUiState(
            settings = initialSettings,
            installedVersion = getInstalledVersion(),
            otaStatus = observeOtaStatus().value,
            notificationPermissionGranted = canPostOtaNotifications(),
        ),
    )
    val state: StateFlow<UpdatePromptUiState> = _state.asStateFlow()

    private val _effects = Channel<UpdatePromptUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var checkJob: Job? = null
    private var downloadJob: Job? = null

    init {
        viewModelScope.launch {
            observeSettings().collect { settings ->
                _state.update { it.copy(settings = settings) }
            }
        }
        viewModelScope.launch {
            observeSettings()
                .map { it.autoCheckOta && it.otaNotificationsEnabled }
                .distinctUntilChanged()
                .collect { enabled -> syncOtaSchedule(enabled) }
        }
        viewModelScope.launch {
            observeOtaStatus().collect { status ->
                _state.update { it.copy(otaStatus = status) }
            }
        }
        if (initialSettings.autoCheckOta) {
            performCheck(openPopupIfSkipped = false)
        }
    }

    fun onEvent(event: UpdatePromptUiEvent) {
        when (event) {
            is UpdatePromptUiEvent.SyncPermissions -> {
                _state.update {
                    it.copy(
                        notificationPermissionGranted = event.notificationsGranted,
                        installPermissionGranted = event.installGranted,
                    )
                }
            }
            UpdatePromptUiEvent.OpenFromNotification -> openFromNotification()
            UpdatePromptUiEvent.RetryCheck -> performCheck(openPopupIfSkipped = true)
            UpdatePromptUiEvent.DismissUpdatePopup -> {
                _state.update { it.copy(showUpdatePopup = false) }
                maybePromptForNotificationPermission()
            }
            is UpdatePromptUiEvent.SkipVersion -> {
                updateSettings { it.copy(skippedOtaVersion = event.versionName) }
                cancelOtaNotification()
                _state.update { it.copy(showUpdatePopup = false) }
                maybePromptForNotificationPermission()
            }
            is UpdatePromptUiEvent.DownloadUpdate -> requestDownload(event.release)
            is UpdatePromptUiEvent.DownloadAnywayWithoutInstallPermission -> {
                _state.update {
                    it.copy(
                        pendingInstallPermissionRelease = null,
                        showUpdatePopup = true,
                    )
                }
                startDownload(event.release)
            }
            UpdatePromptUiEvent.DismissInstallPermissionDialog -> {
                _state.update { it.copy(pendingInstallPermissionRelease = null) }
            }
            UpdatePromptUiEvent.ConfirmOpenInstallPermissionSettings -> {
                _state.update { it.copy(pendingInstallPermissionRelease = null) }
                viewModelScope.launch {
                    _effects.send(UpdatePromptUiEffect.OpenInstallUnknownAppsSettings)
                }
            }
            is UpdatePromptUiEvent.InstallReadyApk -> installReadyApk(event.apkAbsolutePath)
            UpdatePromptUiEvent.ConfirmNotificationPermissionPrompt -> {
                updateSettings { it.copy(notificationPermissionPrompted = true) }
                _state.update { it.copy(showNotificationPermissionDialog = false) }
                viewModelScope.launch {
                    _effects.send(UpdatePromptUiEffect.RequestSystemNotificationPermission)
                }
            }
            UpdatePromptUiEvent.DismissNotificationPermissionPrompt -> {
                updateSettings { it.copy(notificationPermissionPrompted = true) }
                _state.update { it.copy(showNotificationPermissionDialog = false) }
            }
            is UpdatePromptUiEvent.NotificationPermissionResult -> {
                _state.update { it.copy(notificationPermissionGranted = event.granted) }
                if (event.granted) {
                    val status = _state.value.otaStatus
                    if (status is OtaStatus.UpdateAvailable) {
                        maybeSendUpdateNotification(status.release)
                    }
                }
            }
        }
    }

    private fun openFromNotification() {
        cancelOtaNotification()
        _state.update {
            it.copy(
                showUpdatePopup = true,
                showNotificationPermissionDialog = false,
            )
        }
        val status = _state.value.otaStatus
        if (status is OtaStatus.Idle || status is OtaStatus.UpToDate || status is OtaStatus.Error) {
            performCheck(openPopupIfSkipped = true)
        }
    }

    private fun performCheck(openPopupIfSkipped: Boolean) {
        val currentStatus = _state.value.otaStatus
        if (currentStatus is OtaStatus.Downloading || (!openPopupIfSkipped && currentStatus is OtaStatus.ReadyToInstall)) {
            return
        }
        checkJob?.cancel()
        checkJob = viewModelScope.launch {
            try {
                val status = checkForOtaUpdate(_state.value.settings.otaSourceUrl)
                if (status is OtaStatus.UpdateAvailable) {
                    val release = status.release
                    val latestSettings = _state.value.settings
                    val isSkipped = release.versionName == latestSettings.skippedOtaVersion
                    if (openPopupIfSkipped || !isSkipped) {
                        _state.update { it.copy(showUpdatePopup = true) }
                    }
                    if (!isSkipped) {
                        maybeSendUpdateNotification(release)
                    }
                    if (isSkipped && !openPopupIfSkipped) {
                        maybePromptForNotificationPermission()
                    }
                } else if (!openPopupIfSkipped) {
                    maybePromptForNotificationPermission()
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                if (!openPopupIfSkipped) {
                    maybePromptForNotificationPermission()
                }
            }
        }
    }

    private fun maybeSendUpdateNotification(release: OtaReleaseInfo) {
        val latestSettings = _state.value.settings
        if (!latestSettings.otaNotificationsEnabled) return
        if (release.versionName == latestSettings.lastNotifiedOtaVersion) return
        if (release.versionName == latestSettings.skippedOtaVersion) return
        val posted = notifyOtaUpdate(release)
        if (posted) {
            updateSettings { it.copy(lastNotifiedOtaVersion = release.versionName) }
        }
    }

    private fun maybePromptForNotificationPermission() {
        val current = _state.value
        val settings = current.settings
        if (!settings.autoCheckOta || !settings.otaNotificationsEnabled) return
        if (settings.notificationPermissionPrompted) return
        if (current.notificationPermissionGranted) return
        if (current.showUpdatePopup || current.pendingInstallPermissionRelease != null) return
        _state.update { it.copy(showNotificationPermissionDialog = true) }
    }

    private fun requestDownload(release: OtaReleaseInfo) {
        if (_state.value.otaStatus is OtaStatus.Downloading) return
        if (!_state.value.installPermissionGranted) {
            _state.update { it.copy(pendingInstallPermissionRelease = release) }
            return
        }
        startDownload(release)
    }

    private fun startDownload(release: OtaReleaseInfo) {
        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            try {
                downloadOtaApk(release).collect { status ->
                    if (status is OtaStatus.ReadyToInstall) {
                        cancelOtaNotification()
                        if (_state.value.installPermissionGranted) {
                            _effects.send(UpdatePromptUiEffect.InstallApk(status.apkAbsolutePath))
                        } else {
                            _state.update { it.copy(showUpdatePopup = true) }
                        }
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                _state.update { it.copy(showUpdatePopup = true) }
            }
        }
    }

    private fun installReadyApk(apkAbsolutePath: String) {
        viewModelScope.launch {
            if (_state.value.installPermissionGranted) {
                _effects.send(UpdatePromptUiEffect.InstallApk(apkAbsolutePath))
            } else {
                _effects.send(UpdatePromptUiEffect.OpenInstallUnknownAppsSettings)
            }
        }
    }
}
