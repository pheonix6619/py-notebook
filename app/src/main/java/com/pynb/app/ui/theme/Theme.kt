package com.pynb.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import com.pynb.app.domain.model.AppSettings
import com.pynb.app.domain.model.ThemeMode

@Composable
fun PyNbTheme(
    settings: AppSettings,
    content: @Composable () -> Unit,
) {
    val isDarkTheme = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val context = LocalContext.current
    val colorScheme = if (settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (isDarkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (isDarkTheme) buildDarkColorScheme(settings.accentPalette) else buildLightColorScheme(settings.accentPalette)
    }

    val codeColors = if (isDarkTheme) DarkCodeColors else LightCodeColors

    CompositionLocalProvider(LocalPyNbCodeColors provides codeColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PyNbTypography,
            content = content,
        )
    }
}
