package com.visioncore.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import com.visioncore.app.data.model.ThemeMode

private val VisionLightColorScheme = lightColorScheme(
    primary = InkBlack,
    onPrimary = CreamBackground,
    secondary = InkBlack,
    onSecondary = CreamBackground,
    background = CreamBackground,
    onBackground = InkBlack,
    surface = CreamSurface,
    onSurface = InkBlack,
    surfaceVariant = CreamSurfaceVariant,
    onSurfaceVariant = InkMuted,
    outline = CreamOutline,
    outlineVariant = CreamOutline
)

private val VisionDarkColorScheme = darkColorScheme(
    primary = PureWhite,
    onPrimary = PureBlackBackground,
    secondary = PureWhite,
    onSecondary = PureBlackBackground,
    background = PureBlackBackground,
    onBackground = PureWhite,
    surface = DarkSurface,
    onSurface = PureWhite,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkMuted,
    outline = DarkOutline,
    outlineVariant = DarkOutline
)

@Composable
fun VisionCoreTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    MaterialTheme(
        colorScheme = if (isDark) VisionDarkColorScheme else VisionLightColorScheme,
        typography = VisionCoreTypography,
        content = content
    )
}
