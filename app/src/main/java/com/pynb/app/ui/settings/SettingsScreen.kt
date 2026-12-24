package com.pynb.app.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pynb.app.R
import com.pynb.app.domain.model.AccentPalette
import com.pynb.app.domain.model.CodeFontScale
import com.pynb.app.domain.model.ThemeMode
import com.pynb.app.ui.shared.NamePromptDialog
import com.pynb.app.ui.shared.canInstallUpdatePackages
import com.pynb.app.ui.shared.findActivity
import com.pynb.app.ui.shared.launchApkInstaller
import com.pynb.app.ui.shared.openAppNotificationSettings
import com.pynb.app.ui.shared.openInstallUnknownAppsSettings
import com.pynb.app.ui.theme.onSwatchColor
import com.pynb.app.ui.theme.swatchColor
import com.pynb.app.ui.update.InstallUpdatePermissionDialog
import com.pynb.app.ui.update.UpdateAvailableDialog
import com.pynb.app.ui.update.isNotificationPermissionGranted

@Composable
fun SettingsRoute(viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onEvent(SettingsUiEvent.NotificationPermissionResult(granted))
    }

    DisposableEffect(lifecycleOwner, context) {
        fun sync() {
            viewModel.onEvent(
                SettingsUiEvent.SyncUpdatePermissions(
                    notificationsGranted = isNotificationPermissionGranted(context),
                    installGranted = canInstallUpdatePackages(context),
                ),
            )
        }
        sync()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) sync()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is SettingsUiEffect.RequestNotificationPermission -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val activity = context.findActivity()
                        val shouldShowRationale = activity != null &&
                            ActivityCompat.shouldShowRequestPermissionRationale(
                                activity,
                                Manifest.permission.POST_NOTIFICATIONS,
                            )
                        if (activity == null || (effect.wasAlreadyPrompted && !shouldShowRationale)) {
                            openAppNotificationSettings(context)
                            snackbarHostState.showSnackbar(
                                context.getString(R.string.settings_ota_perm_notifications_hint),
                            )
                        } else {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    } else {
                        openAppNotificationSettings(context)
                        snackbarHostState.showSnackbar(
                            context.getString(R.string.settings_ota_perm_notifications_hint),
                        )
                    }
                }
                SettingsUiEffect.OpenInstallPermissionSettings -> {
                    openInstallUnknownAppsSettings(context)
                    snackbarHostState.showSnackbar(context.getString(R.string.ota_perm_install_snack))
                }
                is SettingsUiEffect.InstallApk -> {
                    val msg = launchApkInstaller(context, effect.apkAbsolutePath)
                    if (msg != null) snackbarHostState.showSnackbar(msg)
                }
                is SettingsUiEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    SettingsScreen(state = state, snackbarHostState = snackbarHostState, onEvent = viewModel::onEvent)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SettingsScreen(
    state: SettingsUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (SettingsUiEvent) -> Unit,
) {
    val settings = state.settings
    var sliderDraft by remember(settings.cellTimeoutSeconds) {
        mutableFloatStateOf(settings.cellTimeoutSeconds.toFloat())
    }
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0),
                title = { Text(stringResource(R.string.tab_settings)) },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { SectionLabel(stringResource(R.string.settings_appearance)) }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(stringResource(R.string.settings_theme_mode), style = MaterialTheme.typography.titleMedium)
                        ThemeModeSelector(settings.themeMode) { onEvent(SettingsUiEvent.SetThemeMode(it)) }

                        SwitchRow(
                            title = stringResource(R.string.settings_dynamic_color),
                            subtitle = stringResource(R.string.settings_dynamic_color_desc),
                            checked = settings.dynamicColor,
                            onCheckedChange = { onEvent(SettingsUiEvent.SetDynamicColor(it)) },
                        )

                        if (!settings.dynamicColor) {
                            Text(stringResource(R.string.settings_accent), style = MaterialTheme.typography.titleMedium)
                            AccentPickerRow(settings.accentPalette) { onEvent(SettingsUiEvent.SetAccentPalette(it)) }
                        }

                        Text(stringResource(R.string.settings_font_size), style = MaterialTheme.typography.titleMedium)
                        FontScaleSelector(settings.codeFontScale) { onEvent(SettingsUiEvent.SetCodeFontScale(it)) }

                        SwitchRow(
                            title = stringResource(R.string.settings_wrap_lines),
                            subtitle = stringResource(R.string.settings_wrap_lines_desc),
                            checked = settings.wrapLongLines,
                            onCheckedChange = { onEvent(SettingsUiEvent.SetWrapLongLines(it)) },
                        )
                    }
                }
            }

            item { SectionLabel(stringResource(R.string.settings_editor_kernel)) }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SwitchRow(
                            title = stringResource(R.string.settings_jedi),
                            subtitle = stringResource(R.string.settings_jedi_desc),
                            checked = settings.jediAutocomplete,
                            onCheckedChange = { onEvent(SettingsUiEvent.SetJediAutocomplete(it)) },
                        )
                        SwitchRow(
                            title = stringResource(R.string.settings_diagnostics),
                            subtitle = stringResource(R.string.settings_diagnostics_desc),
                            checked = settings.astDiagnostics,
                            onCheckedChange = { onEvent(SettingsUiEvent.SetAstDiagnostics(it)) },
                        )
                        SwitchRow(
                            title = stringResource(R.string.settings_symbol_bar),
                            subtitle = stringResource(R.string.settings_symbol_bar_desc),
                            checked = settings.codingSymbolBar,
                            onCheckedChange = { onEvent(SettingsUiEvent.SetCodingSymbolBar(it)) },
                        )
                        SwitchRow(
                            title = stringResource(R.string.settings_autosave),
                            subtitle = stringResource(R.string.settings_autosave_desc),
                            checked = settings.autoSaveNotebooks,
                            onCheckedChange = { onEvent(SettingsUiEvent.SetAutoSave(it)) },
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(R.string.settings_timeout), style = MaterialTheme.typography.bodyLarge)
                            Text("${sliderDraft.toInt()}s", style = MaterialTheme.typography.labelMedium)
                        }
                        Slider(
                            value = sliderDraft,
                            onValueChange = { sliderDraft = it },
                            onValueChangeFinished = {
                                onEvent(SettingsUiEvent.SetCellTimeout(sliderDraft.toInt()))
                            },
                            valueRange = 30f..600f,
                            steps = 18,
                        )
                    }
                }
            }

            item { SectionLabel(stringResource(R.string.settings_runtime)) }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Python ${state.runtimeInfo.pythonVersion} · ${state.runtimeInfo.rssMb} MB RSS",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.settings_runtime_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            state.runtimeInfo.packages.forEach { (pkg, ver) ->
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ) {
                                    Text(
                                        text = "$pkg $ver",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = { onEvent(SettingsUiEvent.OpenPipDialog) },
                            enabled = !state.isInstallingPackage,
                        ) {
                            if (state.isInstallingPackage) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Outlined.Download, contentDescription = null)
                            }
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.settings_pip_title))
                        }
                    }
                }
            }

            item { SectionLabel(stringResource(R.string.settings_ota_section)) }

            item {
                OtaUpdateCard(
                    installedVersion = state.installedAppVersion,
                    sourceUrl = settings.otaSourceUrl,
                    autoCheck = settings.autoCheckOta,
                    notificationsEnabled = settings.otaNotificationsEnabled,
                    notificationPermissionGranted = state.notificationPermissionGranted,
                    installPermissionGranted = state.installPermissionGranted,
                    otaStatus = state.otaStatus,
                    onSourceChange = { onEvent(SettingsUiEvent.SetOtaSource(it)) },
                    onAutoCheckChange = { onEvent(SettingsUiEvent.SetAutoCheckOta(it)) },
                    onNotificationsEnabledChange = { onEvent(SettingsUiEvent.SetOtaNotificationsEnabled(it)) },
                    onRequestNotificationPermission = { onEvent(SettingsUiEvent.RequestNotificationPermission) },
                    onRequestInstallPermission = { onEvent(SettingsUiEvent.RequestInstallPermission) },
                    onCheckClick = { onEvent(SettingsUiEvent.CheckOtaUpdate) },
                    onDetailsClick = { onEvent(SettingsUiEvent.OpenUpdateDetailsDialog) },
                    onDownloadClick = { rel -> onEvent(SettingsUiEvent.DownloadOtaUpdate(rel)) },
                    onInstallClick = { path -> onEvent(SettingsUiEvent.InstallReadyApk(path)) },
                )
            }
        }
    }

    val pendingInstallRelease = state.pendingInstallPermissionRelease
    when {
        pendingInstallRelease != null -> {
            InstallUpdatePermissionDialog(
                onOpenSettings = { onEvent(SettingsUiEvent.ConfirmOpenInstallPermissionSettings) },
                onDownloadAnyway = {
                    onEvent(SettingsUiEvent.DownloadAnywayWithoutInstallPermission(pendingInstallRelease))
                },
                onDismiss = { onEvent(SettingsUiEvent.DismissInstallPermissionDialog) },
            )
        }
        state.showUpdateDetailsDialog -> {
            UpdateAvailableDialog(
                installedVersion = state.installedAppVersion,
                otaStatus = state.otaStatus,
                onDownloadClick = { rel -> onEvent(SettingsUiEvent.DownloadOtaUpdate(rel)) },
                onInstallClick = { path -> onEvent(SettingsUiEvent.InstallReadyApk(path)) },
                onRetryClick = { onEvent(SettingsUiEvent.CheckOtaUpdate) },
                onSkipVersion = { versionName -> onEvent(SettingsUiEvent.SkipOtaVersion(versionName)) },
                onDismiss = { onEvent(SettingsUiEvent.DismissUpdateDetailsDialog) },
            )
        }
        state.showPipDialog -> {
            NamePromptDialog(
                title = stringResource(R.string.settings_pip_title),
                initialValue = "",
                hint = stringResource(R.string.settings_pip_hint),
                confirmLabel = stringResource(R.string.settings_pip_install),
                onDismiss = { onEvent(SettingsUiEvent.DismissPipDialog) },
                onConfirm = { onEvent(SettingsUiEvent.InstallPurePackage(it)) },
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text = text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun ThemeModeSelector(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    val options = listOf(
        ThemeMode.SYSTEM to R.string.settings_theme_system,
        ThemeMode.LIGHT to R.string.settings_theme_light,
        ThemeMode.DARK to R.string.settings_theme_dark,
    )
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (mode, labelRes) ->
            SegmentedButton(
                selected = selected == mode,
                onClick = { onSelect(mode) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) {
                Text(stringResource(labelRes))
            }
        }
    }
}

@Composable
private fun FontScaleSelector(selected: CodeFontScale, onSelect: (CodeFontScale) -> Unit) {
    val options = listOf(
        CodeFontScale.SMALL to R.string.settings_font_small,
        CodeFontScale.MEDIUM to R.string.settings_font_medium,
        CodeFontScale.LARGE to R.string.settings_font_large,
    )
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (scale, labelRes) ->
            SegmentedButton(
                selected = selected == scale,
                onClick = { onSelect(scale) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) {
                Text(stringResource(labelRes))
            }
        }
    }
}

@Composable
private fun AccentPickerRow(selected: AccentPalette, onSelect: (AccentPalette) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        AccentPalette.entries.forEach { palette ->
            val isSelected = selected == palette
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .background(palette.swatchColor(), CircleShape)
                    .then(
                        if (isSelected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                        else Modifier,
                    )
                    .semantics {
                        contentDescription = palette.name.lowercase().replaceFirstChar { it.uppercase() }
                        this.selected = isSelected
                    }
                    .clickable(role = Role.RadioButton) { onSelect(palette) },
            ) {
                if (isSelected) {
                    Icon(Icons.Outlined.Check, contentDescription = null, tint = palette.onSwatchColor())
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(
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
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
