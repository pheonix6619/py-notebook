package com.pynb.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.pynb.app.domain.model.AccentPalette

@Immutable
data class PyNbCodeColors(
    val keyword: Color,
    val stringLiteral: Color,
    val numberLiteral: Color,
    val comment: Color,
    val builtin: Color,
    val codeSurface: Color,
    val gutterBackground: Color,
    val outputSurface: Color,
    val outputHeaderBackground: Color,
    val runningBannerContainer: Color,
    val onRunningBanner: Color,
    val stderrContainer: Color,
    val onStderrContainer: Color,
    val ghostText: Color,
)

val DarkCodeColors = PyNbCodeColors(
    keyword = Color(0xFF7BD0FF),
    stringLiteral = Color(0xFF6FFBBE),
    numberLiteral = Color(0xFFFFB874),
    comment = Color(0xFF86948A),
    builtin = Color(0xFFD2A8FF),
    codeSurface = Color(0xFF0B0E14),
    gutterBackground = Color(0xFF131720),
    outputSurface = Color(0xFF161A22),
    outputHeaderBackground = Color(0xFF202531),
    runningBannerContainer = Color(0xFF172B24),
    onRunningBanner = Color(0xFF6FFBBE),
    stderrContainer = Color(0xFF332614),
    onStderrContainer = Color(0xFFFFB874),
    ghostText = Color(0xFF6B7785),
)

val LightCodeColors = PyNbCodeColors(
    keyword = Color(0xFF0550AE),
    stringLiteral = Color(0xFF0A6640),
    numberLiteral = Color(0xFF953800),
    comment = Color(0xFF6E7781),
    builtin = Color(0xFF6639BA),
    codeSurface = Color(0xFFFFFFFF),
    gutterBackground = Color(0xFFF1F5F9),
    outputSurface = Color(0xFFEEF3F8),
    outputHeaderBackground = Color(0xFFE3EAF2),
    runningBannerContainer = Color(0xFFD8F3E5),
    onRunningBanner = Color(0xFF005236),
    stderrContainer = Color(0xFFFFF4E5),
    onStderrContainer = Color(0xFF7A4B00),
    ghostText = Color(0xFF94A3B8),
)

val LocalPyNbCodeColors = staticCompositionLocalOf { DarkCodeColors }

fun AccentPalette.swatchColor(): Color = when (this) {
    AccentPalette.EMERALD -> Color(0xFF4EDEA3)
    AccentPalette.TEAL -> Color(0xFF2DD4BF)
    AccentPalette.VIOLET -> Color(0xFFA78BFA)
    AccentPalette.AMBER -> Color(0xFFF59E0B)
}

fun AccentPalette.onSwatchColor(): Color = Color(0xFF002114)

fun buildDarkColorScheme(accent: AccentPalette): ColorScheme {
    val primaryColor = when (accent) {
        AccentPalette.EMERALD -> Color(0xFF6FFBBE)
        AccentPalette.TEAL -> Color(0xFF5EEAD4)
        AccentPalette.VIOLET -> Color(0xFFC4B5FD)
        AccentPalette.AMBER -> Color(0xFFFBBF24)
    }
    val primaryContainerColor = when (accent) {
        AccentPalette.EMERALD -> Color(0xFF4EDEA3)
        AccentPalette.TEAL -> Color(0xFF2DD4BF)
        AccentPalette.VIOLET -> Color(0xFFA78BFA)
        AccentPalette.AMBER -> Color(0xFFF59E0B)
    }
    val onPrimaryColor = when (accent) {
        AccentPalette.VIOLET -> Color(0xFF1E1045)
        AccentPalette.AMBER -> Color(0xFF2E1B00)
        else -> Color(0xFF003824)
    }
    return darkColorScheme(
        primary = primaryColor,
        onPrimary = onPrimaryColor,
        primaryContainer = primaryContainerColor,
        onPrimaryContainer = onPrimaryColor,
        secondary = Color(0xFFC1C7D4),
        onSecondary = Color(0xFF2A313B),
        secondaryContainer = Color(0xFF434954),
        onSecondaryContainer = Color(0xFFDDE2F0),
        tertiary = Color(0xFFFFDCBE),
        onTertiary = Color(0xFF4B2800),
        tertiaryContainer = Color(0xFFFFB772),
        onTertiaryContainer = Color(0xFF4B2800),
        background = Color(0xFF111319),
        onBackground = Color(0xFFE2E2EB),
        surface = Color(0xFF111319),
        onSurface = Color(0xFFE2E2EB),
        surfaceVariant = Color(0xFF33343B),
        onSurfaceVariant = Color(0xFFBBCAC0),
        surfaceContainerLowest = Color(0xFF0C0E14),
        surfaceContainerLow = Color(0xFF191B22),
        surfaceContainer = Color(0xFF1D1F26),
        surfaceContainerHigh = Color(0xFF282A30),
        surfaceContainerHighest = Color(0xFF33343B),
        outline = Color(0xFF86948A),
        outlineVariant = Color(0xFF3C4A42),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
    )
}

fun buildLightColorScheme(accent: AccentPalette): ColorScheme {
    val primaryColor = when (accent) {
        AccentPalette.EMERALD -> Color(0xFF006C4A)
        AccentPalette.TEAL -> Color(0xFF0F766E)
        AccentPalette.VIOLET -> Color(0xFF5B21B6)
        AccentPalette.AMBER -> Color(0xFFB45309)
    }
    val primaryContainerColor = when (accent) {
        AccentPalette.EMERALD -> Color(0xFFD2F7E4)
        AccentPalette.TEAL -> Color(0xFFCCFBF1)
        AccentPalette.VIOLET -> Color(0xFFEDE9FE)
        AccentPalette.AMBER -> Color(0xFFFEF3C7)
    }
    val onPrimaryContainerColor = when (accent) {
        AccentPalette.VIOLET -> Color(0xFF2E1065)
        AccentPalette.AMBER -> Color(0xFF451A03)
        else -> Color(0xFF002114)
    }
    return lightColorScheme(
        primary = primaryColor,
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = primaryContainerColor,
        onPrimaryContainer = onPrimaryContainerColor,
        secondary = Color(0xFF4B5563),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFE5E7EB),
        onSecondaryContainer = Color(0xFF1F2937),
        tertiary = Color(0xFF8F4E00),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFDCBE),
        onTertiaryContainer = Color(0xFF2D1600),
        background = Color(0xFFF6F8FA),
        onBackground = Color(0xFF111827),
        surface = Color(0xFFF6F8FA),
        onSurface = Color(0xFF111827),
        surfaceVariant = Color(0xFFE5E9F0),
        onSurfaceVariant = Color(0xFF4B5563),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF9FAFB),
        surfaceContainer = Color(0xFFFFFFFF),
        surfaceContainerHigh = Color(0xFFEEF2F6),
        surfaceContainerHighest = Color(0xFFE3E8EF),
        outline = Color(0xFF6B7280),
        outlineVariant = Color(0xFFD1D5DB),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
    )
}
