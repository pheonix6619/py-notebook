package com.pynb.app.ui.update

import com.pynb.app.domain.model.AppSettings
import com.pynb.app.domain.model.OtaReleaseInfo
import com.pynb.app.domain.model.OtaStatus

data class UpdatePromptUiState(
    val settings: AppSettings = AppSettings(),
    val installedVersion: String = "1.0.0",
    val otaStatus: OtaStatus = OtaStatus.Idle,
    val showUpdatePopup: Boolean = false,
    val showNotificationPermissionDialog: Boolean = false,
    val pendingInstallPermissionRelease: OtaReleaseInfo? = null,
    val notificationPermissionGranted: Boolean = true,
    val installPermissionGranted: Boolean = true,
)

sealed interface UpdatePromptUiEvent {
    data class SyncPermissions(
        val notificationsGranted: Boolean,
        val installGranted: Boolean,
    ) : UpdatePromptUiEvent

    data object OpenFromNotification : UpdatePromptUiEvent
    data object RetryCheck : UpdatePromptUiEvent
    data object DismissUpdatePopup : UpdatePromptUiEvent
    data class SkipVersion(val versionName: String) : UpdatePromptUiEvent
    data class DownloadUpdate(val release: OtaReleaseInfo) : UpdatePromptUiEvent
    data class DownloadAnywayWithoutInstallPermission(val release: OtaReleaseInfo) : UpdatePromptUiEvent
    data object DismissInstallPermissionDialog : UpdatePromptUiEvent
    data object ConfirmOpenInstallPermissionSettings : UpdatePromptUiEvent
    data class InstallReadyApk(val apkAbsolutePath: String) : UpdatePromptUiEvent
    data object ConfirmNotificationPermissionPrompt : UpdatePromptUiEvent
    data object DismissNotificationPermissionPrompt : UpdatePromptUiEvent
    data class NotificationPermissionResult(val granted: Boolean) : UpdatePromptUiEvent
}

sealed interface UpdatePromptUiEffect {
    data object RequestSystemNotificationPermission : UpdatePromptUiEffect
    data object OpenInstallUnknownAppsSettings : UpdatePromptUiEffect
    data class InstallApk(val apkAbsolutePath: String) : UpdatePromptUiEffect
    data class ShowMessage(val message: String) : UpdatePromptUiEffect
}
