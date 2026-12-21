package com.pynb.app.ui.settings

import com.pynb.app.domain.model.AccentPalette
import com.pynb.app.domain.model.AppSettings
import com.pynb.app.domain.model.CodeFontScale
import com.pynb.app.domain.model.KernelRuntimeInfo
import com.pynb.app.domain.model.OtaReleaseInfo
import com.pynb.app.domain.model.OtaStatus
import com.pynb.app.domain.model.ThemeMode

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val runtimeInfo: KernelRuntimeInfo = KernelRuntimeInfo(),
    val installedAppVersion: String = "1.0.0",
    val otaStatus: OtaStatus = OtaStatus.Idle,
    val showPipDialog: Boolean = false,
    val isInstallingPackage: Boolean = false,
)

sealed interface SettingsUiEvent {
    data class SetThemeMode(val mode: ThemeMode) : SettingsUiEvent
    data class SetDynamicColor(val enabled: Boolean) : SettingsUiEvent
    data class SetAccentPalette(val palette: AccentPalette) : SettingsUiEvent
    data class SetCodeFontScale(val scale: CodeFontScale) : SettingsUiEvent
    data class SetWrapLongLines(val enabled: Boolean) : SettingsUiEvent
    data class SetJediAutocomplete(val enabled: Boolean) : SettingsUiEvent
    data class SetAstDiagnostics(val enabled: Boolean) : SettingsUiEvent
    data class SetCodingSymbolBar(val enabled: Boolean) : SettingsUiEvent
    data class SetAutoSave(val enabled: Boolean) : SettingsUiEvent
    data class SetCellTimeout(val seconds: Int) : SettingsUiEvent
    data class SetOtaSource(val source: String) : SettingsUiEvent
    data class SetAutoCheckOta(val enabled: Boolean) : SettingsUiEvent
    data object CheckOtaUpdate : SettingsUiEvent
    data class DownloadOtaUpdate(val release: OtaReleaseInfo) : SettingsUiEvent
    data class InstallReadyApk(val apkAbsolutePath: String) : SettingsUiEvent
    data object OpenPipDialog : SettingsUiEvent
    data object DismissPipDialog : SettingsUiEvent
    data class InstallPurePackage(val packageName: String) : SettingsUiEvent
}

sealed interface SettingsUiEffect {
    data class InstallApk(val apkAbsolutePath: String) : SettingsUiEffect
    data class ShowMessage(val message: String) : SettingsUiEffect
}
