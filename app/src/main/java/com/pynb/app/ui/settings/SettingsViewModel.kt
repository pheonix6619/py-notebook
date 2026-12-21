package com.pynb.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pynb.app.domain.model.CellOutput
import com.pynb.app.domain.model.OtaReleaseInfo
import com.pynb.app.domain.model.OtaStatus
import com.pynb.app.domain.usecase.CheckForOtaUpdateUseCase
import com.pynb.app.domain.usecase.DownloadOtaApkUseCase
import com.pynb.app.domain.usecase.EnsureKernelReadyUseCase
import com.pynb.app.domain.usecase.ExecutePythonCodeUseCase
import com.pynb.app.domain.usecase.GetInstalledVersionUseCase
import com.pynb.app.domain.usecase.ObserveKernelRuntimeUseCase
import com.pynb.app.domain.usecase.ObserveSettingsUseCase
import com.pynb.app.domain.usecase.RefreshKernelRuntimeUseCase
import com.pynb.app.domain.usecase.UpdateSettingsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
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
    private val executePythonCode: ExecutePythonCodeUseCase,
    private val refreshKernelRuntime: RefreshKernelRuntimeUseCase,
    getInstalledVersion: GetInstalledVersionUseCase,
    private val checkForOtaUpdate: CheckForOtaUpdateUseCase,
    private val downloadOtaApk: DownloadOtaApkUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow(
        SettingsUiState(installedAppVersion = getInstalledVersion()),
    )
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    private val _effects = Channel<SettingsUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    init {
        viewModelScope.launch {
            observeSettings().collect { current ->
                _state.update { it.copy(settings = current) }
            }
        }
        viewModelScope.launch {
            observeKernelRuntime().collect { runtime ->
                _state.update { it.copy(runtimeInfo = runtime) }
            }
        }
        viewModelScope.launch {
            runCatching { ensureKernelReady() }
        }
        if (observeSettings().value.autoCheckOta) {
            triggerOtaCheck()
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
            is SettingsUiEvent.SetAutoCheckOta -> updateSettings { it.copy(autoCheckOta = event.enabled) }
            SettingsUiEvent.CheckOtaUpdate -> triggerOtaCheck()
            is SettingsUiEvent.DownloadOtaUpdate -> triggerOtaDownload(event.release)
            is SettingsUiEvent.InstallReadyApk -> viewModelScope.launch {
                _effects.send(SettingsUiEffect.InstallApk(event.apkAbsolutePath))
            }
            SettingsUiEvent.OpenPipDialog -> _state.update { it.copy(showPipDialog = true) }
            SettingsUiEvent.DismissPipDialog -> _state.update { it.copy(showPipDialog = false) }
            is SettingsUiEvent.InstallPurePackage -> installPackage(event.packageName)
        }
    }

    private fun triggerOtaCheck() {
        viewModelScope.launch {
            _state.update { it.copy(otaStatus = OtaStatus.Checking) }
            try {
                val status = checkForOtaUpdate(_state.value.settings.otaSourceUrl)
                _state.update { it.copy(otaStatus = status) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _state.update { it.copy(otaStatus = OtaStatus.Error(err.message ?: "Update check failed")) }
            }
        }
    }

    private fun triggerOtaDownload(release: OtaReleaseInfo) {
        viewModelScope.launch {
            try {
                downloadOtaApk(release).collect { status ->
                    _state.update { it.copy(otaStatus = status) }
                    if (status is OtaStatus.ReadyToInstall) {
                        _effects.send(SettingsUiEffect.InstallApk(status.apkAbsolutePath))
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
                val outcome = executePythonCode("%pip install $cleaned")
                refreshKernelRuntime()
                val text = outcome.outputs
                    .filterIsInstance<CellOutput.Stream>()
                    .joinToString(" ") { it.text.trim() }
                    .ifBlank { "Finished %pip install $cleaned" }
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
