package com.pynb.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pynb.app.domain.model.CellOutput
import com.pynb.app.domain.model.OtaReleaseInfo
import com.pynb.app.domain.model.OtaStatus
import com.pynb.app.domain.usecase.CanPostOtaNotificationsUseCase
import com.pynb.app.domain.usecase.CancelOtaNotificationUseCase
import com.pynb.app.domain.usecase.CheckForOtaUpdateUseCase
import com.pynb.app.domain.usecase.DownloadOtaApkUseCase
import com.pynb.app.domain.usecase.EnsureKernelReadyUseCase
import com.pynb.app.domain.usecase.GetInstalledVersionUseCase
import com.pynb.app.domain.usecase.InstallPythonPackageUseCase
import com.pynb.app.domain.usecase.ObserveKernelRuntimeUseCase
import com.pynb.app.domain.usecase.ObserveOtaStatusUseCase
import com.pynb.app.domain.usecase.ObserveSettingsUseCase
import com.pynb.app.domain.usecase.RefreshKernelRuntimeUseCase
import com.pynb.app.domain.usecase.SyncOtaScheduleUseCase
import com.pynb.app.domain.usecase.UpdateSettingsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    observeSettings: ObserveSettingsUseCase,
    private val updateSettings: UpdateSettingsUseCase,
    observeKernelRuntime: ObserveKernelRuntimeUseCase,
    private val ensureKernelReady: EnsureKernelReadyUseCase,
    private val installPythonPackage: InstallPythonPackageUseCase,
    private val refreshKernelRuntime: RefreshKernelRuntimeUseCase,
    observeOtaStatus: ObserveOtaStatusUseCase,
    getInstalledVersion: GetInstalledVersionUseCase,
    private val checkForOtaUpdate: CheckForOtaUpdateUseCase,
    private val downloadOtaApk: DownloadOtaApkUseCase,
    private val syncOtaSchedule: SyncOtaScheduleUseCase,
    canPostOtaNotifications: CanPostOtaNotificationsUseCase,
    private val cancelOtaNotification: CancelOtaNotificationUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow(
        SettingsUiState(
            settings = observeSettings().value,
            installedAppVersion = getInstalledVersion(),
            otaStatus = observeOtaStatus().value,
            notificationPermissionGranted = canPostOtaNotifications(),
        ),
    )
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    private val _effects = Channel<SettingsUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var otaCheckJob: Job? = null
    private var otaDownloadJob: Job? = null

    init {
        viewModelScope.launch {
            observeSettings().collect { current ->
                _state.update { it.copy(settings = current) }
            }
        }
        viewModelScope.launch {
            observeOtaStatus().collect { status ->
                _state.update { it.copy(otaStatus = status) }
            }
        }
        viewModelScope.launch {
            observeKernelRuntime().collect { runtime ->
                _state.update { it.copy(runtimeInfo = runtime) }
            }
        }
        viewModelScope.launch {
            try {
                ensureKernelReady()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _effects.send(SettingsUiEffect.ShowMessage(err.message ?: "Python failed to start"))
            }
        }
    }

    fun onEvent(event: SettingsUiEvent) {
        when (event) {
            is SettingsUiEvent.SetThemeMode -> updateSettings { it.copy(themeMode = event.mode) }
            is SettingsUiEvent.SetDynamicColor -> updateSettings { it.copy(dynamicColor = event.enabled) }
            is SettingsUiEvent.SetAccentPalette -> updateSettings { it.copy(accentPalette = event.palette) }
            is SettingsUiEvent.SetCodeFontScale -> updateSettings { it.copy(codeFontScale = event.scale) }
            is SettingsUiEvent.SetWrapLongLines -> updateSettings { it.copy(wrapLongLines = event.enabled) }
            is SettingsUiEvent.SetJediAutocomplete -> updateSettings { it.copy(jediAutocomplete = event.enabled) }
            is SettingsUiEvent.SetAstDiagnostics -> updateSettings { it.copy(astDiagnostics = event.enabled) }
            is SettingsUiEvent.SetCodingSymbolBar -> updateSettings { it.copy(codingSymbolBar = event.enabled) }
            is SettingsUiEvent.SetAutoSave -> updateSettings { it.copy(autoSaveNotebooks = event.enabled) }
            is SettingsUiEvent.SetCellTimeout -> updateSettings {
                it.copy(cellTimeoutSeconds = event.seconds.coerceIn(30, 600))
            }
            is SettingsUiEvent.SetOtaSource -> updateSettings { it.copy(otaSourceUrl = event.source) }
            is SettingsUiEvent.SetAutoCheckOta -> {
                var shouldSchedule = false
                updateSettings { current ->
                    val next = current.copy(autoCheckOta = event.enabled)
                    shouldSchedule = next.autoCheckOta && next.otaNotificationsEnabled
                    next
                }
                syncOtaSchedule(shouldSchedule)
            }
            is SettingsUiEvent.SetOtaNotificationsEnabled -> {
                var shouldSchedule = false
                var wasAlreadyPrompted = false
                val needsPermission = event.enabled && !_state.value.notificationPermissionGranted
                updateSettings { current ->
                    wasAlreadyPrompted = current.notificationPermissionPrompted
                    val next = current.copy(
                        otaNotificationsEnabled = event.enabled,
                        notificationPermissionPrompted = if (needsPermission) true else current.notificationPermissionPrompted,
                    )
                    shouldSchedule = next.autoCheckOta && next.otaNotificationsEnabled
                    next
                }
                syncOtaSchedule(shouldSchedule)
                if (needsPermission) {
                    viewModelScope.launch {
                        _effects.send(SettingsUiEffect.RequestNotificationPermission(wasAlreadyPrompted))
                    }
                }
            }
            is SettingsUiEvent.SyncUpdatePermissions -> _state.update {
                it.copy(
                    notificationPermissionGranted = event.notificationsGranted,
                    installPermissionGranted = event.installGranted,
                )
            }
            SettingsUiEvent.RequestNotificationPermission -> {
                var wasAlreadyPrompted = false
                updateSettings { current ->
                    wasAlreadyPrompted = current.notificationPermissionPrompted
                    current.copy(notificationPermissionPrompted = true)
                }
                viewModelScope.launch {
                    _effects.send(SettingsUiEffect.RequestNotificationPermission(wasAlreadyPrompted))
                }
            }
            is SettingsUiEvent.NotificationPermissionResult -> _state.update {
                it.copy(notificationPermissionGranted = event.granted)
            }
            SettingsUiEvent.RequestInstallPermission -> viewModelScope.launch {
                _effects.send(SettingsUiEffect.OpenInstallPermissionSettings)
            }
            SettingsUiEvent.OpenUpdateDetailsDialog -> _state.update {
                it.copy(showUpdateDetailsDialog = true)
            }
            SettingsUiEvent.DismissUpdateDetailsDialog -> _state.update {
                it.copy(showUpdateDetailsDialog = false)
            }
            SettingsUiEvent.CheckOtaUpdate -> triggerOtaCheck(clearSkippedVersion = true)
            is SettingsUiEvent.DownloadOtaUpdate -> requestOtaDownload(event.release)
            is SettingsUiEvent.DownloadAnywayWithoutInstallPermission -> {
                _state.update { it.copy(pendingInstallPermissionRelease = null) }
                triggerOtaDownload(event.release)
            }
            SettingsUiEvent.DismissInstallPermissionDialog -> _state.update {
                it.copy(pendingInstallPermissionRelease = null)
            }
            SettingsUiEvent.ConfirmOpenInstallPermissionSettings -> {
                _state.update { it.copy(pendingInstallPermissionRelease = null) }
                viewModelScope.launch { _effects.send(SettingsUiEffect.OpenInstallPermissionSettings) }
            }
            is SettingsUiEvent.SkipOtaVersion -> {
                updateSettings { it.copy(skippedOtaVersion = event.versionName) }
                cancelOtaNotification()
                _state.update { it.copy(showUpdateDetailsDialog = false) }
            }
            is SettingsUiEvent.InstallReadyApk -> viewModelScope.launch {
                if (_state.value.installPermissionGranted) {
                    _effects.send(SettingsUiEffect.InstallApk(event.apkAbsolutePath))
                } else {
                    _effects.send(SettingsUiEffect.OpenInstallPermissionSettings)
                }
            }
            SettingsUiEvent.OpenPipDialog -> _state.update { it.copy(showPipDialog = true) }
            SettingsUiEvent.DismissPipDialog -> _state.update { it.copy(showPipDialog = false) }
            is SettingsUiEvent.InstallPurePackage -> installPackage(event.packageName)
        }
    }

    private fun triggerOtaCheck(clearSkippedVersion: Boolean) {
        if (_state.value.otaStatus is OtaStatus.Downloading) return
        if (clearSkippedVersion) {
            updateSettings { it.copy(skippedOtaVersion = null) }
        }
        otaCheckJob?.cancel()
        otaCheckJob = viewModelScope.launch {
            try {
                checkForOtaUpdate(_state.value.settings.otaSourceUrl)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _state.update { it.copy(otaStatus = OtaStatus.Error(err.message ?: "Update check failed")) }
            }
        }
    }

    private fun requestOtaDownload(release: OtaReleaseInfo) {
        if (_state.value.otaStatus is OtaStatus.Downloading) return
        if (!_state.value.installPermissionGranted) {
            _state.update { it.copy(pendingInstallPermissionRelease = release) }
            return
        }
        triggerOtaDownload(release)
    }

    private fun triggerOtaDownload(release: OtaReleaseInfo) {
        otaDownloadJob?.cancel()
        otaDownloadJob = viewModelScope.launch {
            try {
                downloadOtaApk(release).collect { status ->
                    if (status is OtaStatus.ReadyToInstall) {
                        cancelOtaNotification()
                        if (_state.value.installPermissionGranted) {
                            _effects.send(SettingsUiEffect.InstallApk(status.apkAbsolutePath))
                        }
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _state.update { it.copy(otaStatus = OtaStatus.Error(err.message ?: "Download failed")) }
            }
        }
    }

    private fun installPackage(packageName: String) {
        val cleaned = packageName.trim()
        if (cleaned.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(showPipDialog = false, isInstallingPackage = true) }
            try {
                val outcome = installPythonPackage(cleaned)
                refreshKernelRuntime()
                val text = outcome.outputs
                    .filterIsInstance<CellOutput.Stream>()
                    .joinToString(" ") { it.text.trim() }
                    .ifBlank { "Finished installing $cleaned" }
                _effects.send(SettingsUiEffect.ShowMessage(text))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _effects.send(SettingsUiEffect.ShowMessage(err.message ?: "Package install failed"))
            } finally {
                _state.update { it.copy(isInstallingPackage = false) }
            }
        }
    }
}
