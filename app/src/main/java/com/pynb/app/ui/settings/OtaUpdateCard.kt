package com.pynb.app.ui.settings

import android.os.Build
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.pynb.app.R
import com.pynb.app.domain.model.OtaReleaseInfo
import com.pynb.app.domain.model.OtaStatus

@Composable
fun OtaUpdateCard(
    installedVersion: String,
    sourceUrl: String,
    autoCheck: Boolean,
    notificationsEnabled: Boolean,
    notificationPermissionGranted: Boolean,
    installPermissionGranted: Boolean,
    otaStatus: OtaStatus,
    onSourceChange: (String) -> Unit,
    onAutoCheckChange: (Boolean) -> Unit,
    onNotificationsEnabledChange: (Boolean) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestInstallPermission: () -> Unit,
    onCheckClick: () -> Unit,
    onDetailsClick: () -> Unit,
    onDownloadClick: (OtaReleaseInfo) -> Unit,
    onInstallClick: (String) -> Unit,
) {
    val context = LocalContext.current

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("py-nb v$installedVersion", style = MaterialTheme.typography.titleMedium)
                Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }

            OutlinedTextField(
                value = sourceUrl,
                onValueChange = onSourceChange,
                singleLine = true,
                label = { Text(stringResource(R.string.settings_ota_source)) },
                modifier = Modifier.fillMaxWidth(),
            )

            OtaToggleRow(
                title = stringResource(R.string.settings_ota_auto),
                subtitle = stringResource(R.string.settings_ota_auto_desc),
                checked = autoCheck,
                onCheckedChange = onAutoCheckChange,
            )

            OtaToggleRow(
                title = stringResource(R.string.settings_ota_notifications),
                subtitle = stringResource(R.string.settings_ota_notifications_desc),
                checked = notificationsEnabled,
                onCheckedChange = onNotificationsEnabledChange,
            )

            HorizontalDivider()

            Text(
                text = stringResource(R.string.settings_ota_permissions_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )

            OtaPermissionRow(
                label = stringResource(R.string.settings_ota_perm_notifications),
                granted = notificationPermissionGranted,
                actionLabel = stringResource(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        R.string.settings_ota_perm_allow
                    } else {
                        R.string.settings_ota_perm_settings
                    },
                ),
                onActionClick = onRequestNotificationPermission,
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                OtaPermissionRow(
                    label = stringResource(R.string.settings_ota_perm_install),
                    granted = installPermissionGranted,
                    actionLabel = stringResource(R.string.settings_ota_perm_allow),
                    onActionClick = onRequestInstallPermission,
                )
            }

            HorizontalDivider()

            when (otaStatus) {
                OtaStatus.Idle -> Unit
                OtaStatus.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(10.dp))
                    Text(
                        stringResource(R.string.settings_ota_checking),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                is OtaStatus.UpToDate -> Text(
                    stringResource(R.string.settings_ota_up_to_date, otaStatus.currentVersion),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                is OtaStatus.UpdateAvailable -> {
                    val availableText = if (otaStatus.release.sizeBytes > 0L) {
                        val sizeText = Formatter.formatShortFileSize(context, otaStatus.release.sizeBytes)
                        stringResource(R.string.settings_ota_available, otaStatus.release.tagName, sizeText)
                    } else {
                        stringResource(R.string.settings_ota_available_no_size, otaStatus.release.tagName)
                    }
                    Text(
                        availableText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (otaStatus.release.releaseNotes.isNotBlank()) {
                        Text(
                            otaStatus.release.releaseNotes.take(200),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onDownloadClick(otaStatus.release) }) {
                            Text(stringResource(R.string.settings_ota_download))
                        }
                        TextButton(onClick = onDetailsClick) {
                            Text(stringResource(R.string.settings_ota_view_details))
                        }
                    }
                }
                is OtaStatus.Downloading -> {
                    if (otaStatus.totalBytes > 0L) {
                        val pct = (otaStatus.progressFraction * 100).toInt()
                        Text(
                            stringResource(R.string.settings_ota_downloading, pct),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        LinearProgressIndicator(
                            progress = { otaStatus.progressFraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text(
                            stringResource(R.string.settings_ota_downloading_unknown),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
                is OtaStatus.ReadyToInstall -> Button(onClick = { onInstallClick(otaStatus.apkAbsolutePath) }) {
                    Text(stringResource(R.string.settings_ota_install_ready))
                }
                is OtaStatus.Error -> Text(
                    otaStatus.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            OutlinedButton(
                onClick = onCheckClick,
                enabled = otaStatus !is OtaStatus.Checking && otaStatus !is OtaStatus.Downloading,
            ) {
                Text(stringResource(R.string.settings_ota_check))
            }
        }
    }
}

@Composable
private fun OtaToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun OtaPermissionRow(
    label: String,
    granted: Boolean,
    actionLabel: String,
    onActionClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !granted, role = Role.Button, onClick = onActionClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = stringResource(
                    if (granted) R.string.settings_ota_perm_allowed else R.string.settings_ota_perm_required,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        }
        if (!granted) {
            TextButton(onClick = onActionClick) {
                Text(actionLabel)
            }
        }
    }
}
