package com.pynb.app.domain.model

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class AccentPalette {
    EMERALD,
    TEAL,
    VIOLET,
    AMBER,
}

enum class CodeFontScale {
    SMALL,
    MEDIUM,
    LARGE,
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val accentPalette: AccentPalette = AccentPalette.EMERALD,
    val codeFontScale: CodeFontScale = CodeFontScale.MEDIUM,
    val wrapLongLines: Boolean = true,
    val jediAutocomplete: Boolean = true,
    val astDiagnostics: Boolean = true,
    val codingSymbolBar: Boolean = true,
    val autoSaveNotebooks: Boolean = true,
    val cellTimeoutSeconds: Int = 120,
    val otaSourceUrl: String = "pheonix6619/py-notebook",
    val autoCheckOta: Boolean = true,
    val otaNotificationsEnabled: Boolean = true,
    val skippedOtaVersion: String? = null,
    val lastNotifiedOtaVersion: String? = null,
    val notificationPermissionPrompted: Boolean = false,
)
