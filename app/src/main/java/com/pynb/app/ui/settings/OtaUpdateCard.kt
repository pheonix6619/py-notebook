package com.pynb.app.ui.settings

import android.text.format.Formatter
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
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pynb.app.R
import com.pynb.app.domain.model.OtaStatus

@Composable
fun OtaUpdateCard(
    installedVersion: String,
    sourceUrl: String,
    autoCheck: Boolean,
    otaStatus: OtaStatus,
    onSourceChange: (String) -> Unit,
    onAutoCheckChange: (Boolean) -> Unit,
    onCheckClick: () -> Unit,
    onDownloadClick: (com.pynb.app.domain.model.OtaReleaseInfo) -> Unit,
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_ota_auto), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.settings_ota_auto_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = autoCheck, onCheckedChange = onAutoCheckChange)
            }

            when (otaStatus) {
                OtaStatus.Idle -> Unit
                OtaStatus.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(10.dp))
                    Text("Checking latest release...", style = MaterialTheme.typography.bodySmall)
                }
                is OtaStatus.UpToDate -> Text(
                    "Up to date (v${otaStatus.currentVersion})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                is OtaStatus.UpdateAvailable -> {
                    val sizeText = Formatter.formatShortFileSize(context, otaStatus.release.sizeBytes)
                    Text(
                        "Update available: ${otaStatus.release.tagName} ($sizeText)",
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
                    Button(onClick = { onDownloadClick(otaStatus.release) }) {
                        Text(stringResource(R.string.settings_ota_download))
                    }
                }
                is OtaStatus.Downloading -> {
                    val pct = (otaStatus.progressFraction * 100).toInt()
                    Text("Downloading APK... $pct%", style = MaterialTheme.typography.bodySmall)
                    LinearProgressIndicator(progress = { otaStatus.progressFraction }, modifier = Modifier.fillMaxWidth())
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
