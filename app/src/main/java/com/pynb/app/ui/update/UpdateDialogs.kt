package com.pynb.app.ui.update

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pynb.app.R
import com.pynb.app.domain.model.OtaReleaseInfo
import com.pynb.app.domain.model.OtaStatus
import com.pynb.app.ui.shared.canInstallUpdatePackages
import com.pynb.app.ui.shared.launchApkInstaller
import com.pynb.app.ui.shared.openAppNotificationSettings
import com.pynb.app.ui.shared.openInstallUnknownAppsSettings

@Composable
fun UpdatePromptHost(
    openFromNotificationSignal: Boolean,
    onOpenFromNotificationHandled: () -> Unit,
    onShowMessage: (String) -> Unit,
    viewModel: UpdatePromptViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onEvent(UpdatePromptUiEvent.NotificationPermissionResult(granted))
    }

    DisposableEffect(lifecycleOwner, context) {
        fun sync() {
            val notifGranted = isNotificationPermissionGranted(context)
            val installGranted = canInstallUpdatePackages(context)
            viewModel.onEvent(UpdatePromptUiEvent.SyncPermissions(notifGranted, installGranted))
        }
        sync()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) sync()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(openFromNotificationSignal) {
        if (openFromNotificationSignal) {
            viewModel.onEvent(UpdatePromptUiEvent.OpenFromNotification)
            onOpenFromNotificationHandled()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                UpdatePromptUiEffect.RequestSystemNotificationPermission -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        openAppNotificationSettings(context)
                        onShowMessage(context.getString(R.string.settings_ota_perm_notifications_hint))
                    }
                }
                UpdatePromptUiEffect.OpenInstallUnknownAppsSettings -> {
                    openInstallUnknownAppsSettings(context)
                    onShowMessage(context.getString(R.string.ota_perm_install_snack))
                }
                is UpdatePromptUiEffect.InstallApk -> {
                    val message = launchApkInstaller(context, effect.apkAbsolutePath)
                    if (message != null) onShowMessage(message)
                }
                is UpdatePromptUiEffect.ShowMessage -> onShowMessage(effect.message)
            }
        }
    }

    val pendingInstallRelease = state.pendingInstallPermissionRelease
    when {
        pendingInstallRelease != null -> {
            InstallUpdatePermissionDialog(
                onOpenSettings = {
                    viewModel.onEvent(UpdatePromptUiEvent.ConfirmOpenInstallPermissionSettings)
                },
                onDownloadAnyway = {
                    viewModel.onEvent(
                        UpdatePromptUiEvent.DownloadAnywayWithoutInstallPermission(pendingInstallRelease),
                    )
                },
                onDismiss = {
                    viewModel.onEvent(UpdatePromptUiEvent.DismissInstallPermissionDialog)
                },
            )
        }
        state.showUpdatePopup -> {
            UpdateAvailableDialog(
                installedVersion = state.installedVersion,
                otaStatus = state.otaStatus,
                onDownloadClick = { release ->
                    viewModel.onEvent(UpdatePromptUiEvent.DownloadUpdate(release))
                },
                onInstallClick = { path ->
                    viewModel.onEvent(UpdatePromptUiEvent.InstallReadyApk(path))
                },
                onRetryClick = {
                    viewModel.onEvent(UpdatePromptUiEvent.RetryCheck)
                },
                onSkipVersion = { versionName ->
                    viewModel.onEvent(UpdatePromptUiEvent.SkipVersion(versionName))
                },
                onDismiss = {
                    viewModel.onEvent(UpdatePromptUiEvent.DismissUpdatePopup)
                },
            )
        }
        state.showNotificationPermissionDialog -> {
            NotificationPermissionDialog(
                onAllow = {
                    viewModel.onEvent(UpdatePromptUiEvent.ConfirmNotificationPermissionPrompt)
                },
                onNotNow = {
                    viewModel.onEvent(UpdatePromptUiEvent.DismissNotificationPermissionPrompt)
                },
            )
        }
    }
}

@Composable
fun UpdateAvailableDialog(
    installedVersion: String,
    otaStatus: OtaStatus,
    onDownloadClick: (OtaReleaseInfo) -> Unit,
    onInstallClick: (String) -> Unit,
    onRetryClick: () -> Unit,
    onSkipVersion: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val maxBodyHeight = (LocalConfiguration.current.screenHeightDp * 0.35f).dp.coerceIn(120.dp, 280.dp)
    val titleRes = when (otaStatus) {
        is OtaStatus.Downloading -> R.string.ota_popup_downloading_title
        is OtaStatus.ReadyToInstall -> R.string.ota_popup_ready_title
        is OtaStatus.Error -> R.string.ota_popup_error_title
        else -> R.string.ota_popup_title
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.SystemUpdate, contentDescription = null) },
        title = { Text(stringResource(titleRes)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxBodyHeight)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    when (otaStatus) {
                        OtaStatus.Idle, OtaStatus.Checking -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.size(12.dp))
                                Text(
                                    text = stringResource(R.string.settings_ota_checking),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                        is OtaStatus.UpToDate -> {
                            Text(
                                text = stringResource(R.string.settings_ota_up_to_date, otaStatus.currentVersion),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        is OtaStatus.UpdateAvailable -> {
                            val release = otaStatus.release
                            Text(
                                text = stringResource(R.string.ota_popup_version_line, release.tagName, installedVersion),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (release.sizeBytes > 0L) {
                                val sizeText = Formatter.formatShortFileSize(context, release.sizeBytes)
                                Text(
                                    text = stringResource(R.string.ota_popup_download_size, sizeText),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            val notes = release.releaseNotes.trim()
                            if (notes.isNotBlank()) {
                                Text(
                                    text = stringResource(R.string.ota_popup_release_notes),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                Text(
                                    text = notes.take(1500),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        is OtaStatus.Downloading -> {
                            if (otaStatus.totalBytes > 0L) {
                                val pct = (otaStatus.progressFraction * 100).toInt()
                                val downloaded = Formatter.formatShortFileSize(context, otaStatus.downloadedBytes)
                                val total = Formatter.formatShortFileSize(context, otaStatus.totalBytes)
                                Text(
                                    text = stringResource(R.string.settings_ota_downloading_progress, downloaded, total, pct),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                LinearProgressIndicator(
                                    progress = { otaStatus.progressFraction },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.settings_ota_downloading_unknown),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                        is OtaStatus.ReadyToInstall -> {
                            Text(
                                text = stringResource(R.string.settings_ota_install_ready_body),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        is OtaStatus.Error -> {
                            Text(
                                text = otaStatus.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
                if (otaStatus is OtaStatus.UpdateAvailable) {
                    TextButton(onClick = { onSkipVersion(otaStatus.release.versionName) }) {
                        Text(stringResource(R.string.ota_popup_skip))
                    }
                }
            }
        },
        confirmButton = {
            when (otaStatus) {
                is OtaStatus.UpdateAvailable -> Button(onClick = { onDownloadClick(otaStatus.release) }) {
                    Text(stringResource(R.string.settings_ota_download))
                }
                is OtaStatus.ReadyToInstall -> Button(onClick = { onInstallClick(otaStatus.apkAbsolutePath) }) {
                    Text(stringResource(R.string.settings_ota_install_ready))
                }
                is OtaStatus.Error -> Button(onClick = onRetryClick) {
                    Text(stringResource(R.string.ota_popup_retry))
                }
                is OtaStatus.UpToDate -> Button(onClick = onDismiss) {
                    Text(stringResource(R.string.notebook_done))
                }
                OtaStatus.Idle, OtaStatus.Checking, is OtaStatus.Downloading -> Unit
            }
        },
        dismissButton = {
            if (otaStatus !is OtaStatus.UpToDate) {
                val labelRes = if (otaStatus is OtaStatus.Downloading) {
                    R.string.ota_popup_hide
                } else {
                    R.string.ota_popup_later
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(labelRes))
                }
            }
        },
    )
}

@Composable
fun NotificationPermissionDialog(
    onAllow: () -> Unit,
    onNotNow: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onNotNow,
        icon = { Icon(Icons.Outlined.NotificationsActive, contentDescription = null) },
        title = { Text(stringResource(R.string.ota_perm_notif_title)) },
        text = { Text(stringResource(R.string.ota_perm_notif_body)) },
        confirmButton = {
            Button(onClick = onAllow) {
                Text(stringResource(R.string.ota_perm_notif_allow))
            }
        },
        dismissButton = {
            TextButton(onClick = onNotNow) {
                Text(stringResource(R.string.ota_perm_notif_later))
            }
        },
    )
}

@Composable
fun InstallUpdatePermissionDialog(
    onOpenSettings: () -> Unit,
    onDownloadAnyway: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.InstallMobile, contentDescription = null) },
        title = { Text(stringResource(R.string.ota_perm_install_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.ota_perm_install_body))
                OutlinedButton(
                    onClick = onDownloadAnyway,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.ota_perm_install_download_anyway))
                }
            }
        },
        confirmButton = {
            Button(onClick = onOpenSettings) {
                Text(stringResource(R.string.ota_perm_install_open_settings))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.notebook_cancel))
            }
        },
    )
}

internal fun isNotificationPermissionGranted(context: Context): Boolean {
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
        return false
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }
    return true
}
