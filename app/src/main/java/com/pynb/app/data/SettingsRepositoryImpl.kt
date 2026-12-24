package com.pynb.app.data

import android.content.Context
import com.pynb.app.domain.model.AccentPalette
import com.pynb.app.domain.model.AppSettings
import com.pynb.app.domain.model.CodeFontScale
import com.pynb.app.domain.model.ThemeMode
import com.pynb.app.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context,
) : SettingsRepository {

    private val prefs = context.getSharedPreferences("pynb_settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(readInitial())
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    override fun updateSettings(transform: (AppSettings) -> AppSettings) {
        _settings.update { current ->
            val updated = transform(current)
            persist(updated)
            updated
        }
    }

    private fun readInitial(): AppSettings {
        val themeName = prefs.getString("theme_mode", ThemeMode.SYSTEM.name)
        val accentName = prefs.getString("accent_palette", AccentPalette.EMERALD.name)
        val fontName = prefs.getString("code_font_scale", CodeFontScale.MEDIUM.name)
        return AppSettings(
            themeMode = runCatching { ThemeMode.valueOf(themeName.orEmpty()) }.getOrDefault(ThemeMode.SYSTEM),
            dynamicColor = prefs.getBoolean("dynamic_color", true),
            accentPalette = runCatching { AccentPalette.valueOf(accentName.orEmpty()) }.getOrDefault(AccentPalette.EMERALD),
            codeFontScale = runCatching { CodeFontScale.valueOf(fontName.orEmpty()) }.getOrDefault(CodeFontScale.MEDIUM),
            wrapLongLines = prefs.getBoolean("wrap_long_lines", true),
            jediAutocomplete = prefs.getBoolean("jedi_autocomplete", true),
            astDiagnostics = prefs.getBoolean("ast_diagnostics", true),
            codingSymbolBar = prefs.getBoolean("coding_symbol_bar", true),
            autoSaveNotebooks = prefs.getBoolean("auto_save_notebooks", true),
            cellTimeoutSeconds = prefs.getInt("cell_timeout_seconds", 120).coerceIn(30, 600),
            otaSourceUrl = prefs.getString("ota_source_url", "pheonix6619/py-notebook").orEmpty().ifBlank { "pheonix6619/py-notebook" },
            autoCheckOta = prefs.getBoolean("auto_check_ota", true),
            otaNotificationsEnabled = prefs.getBoolean("ota_notifications_enabled", true),
            skippedOtaVersion = prefs.getString("skipped_ota_version", null)?.ifBlank { null },
            lastNotifiedOtaVersion = prefs.getString("last_notified_ota_version", null)?.ifBlank { null },
            notificationPermissionPrompted = prefs.getBoolean("notification_permission_prompted", false),
        )
    }

    private fun persist(value: AppSettings) {
        prefs.edit()
            .putString("theme_mode", value.themeMode.name)
            .putBoolean("dynamic_color", value.dynamicColor)
            .putString("accent_palette", value.accentPalette.name)
            .putString("code_font_scale", value.codeFontScale.name)
            .putBoolean("wrap_long_lines", value.wrapLongLines)
            .putBoolean("jedi_autocomplete", value.jediAutocomplete)
            .putBoolean("ast_diagnostics", value.astDiagnostics)
            .putBoolean("coding_symbol_bar", value.codingSymbolBar)
            .putBoolean("auto_save_notebooks", value.autoSaveNotebooks)
            .putInt("cell_timeout_seconds", value.cellTimeoutSeconds)
            .putString("ota_source_url", value.otaSourceUrl)
            .putBoolean("auto_check_ota", value.autoCheckOta)
            .putBoolean("ota_notifications_enabled", value.otaNotificationsEnabled)
            .putString("skipped_ota_version", value.skippedOtaVersion)
            .putString("last_notified_ota_version", value.lastNotifiedOtaVersion)
            .putBoolean("notification_permission_prompted", value.notificationPermissionPrompted)
            .apply()
    }
}
