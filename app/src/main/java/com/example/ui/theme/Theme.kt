package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.core.model.ThemeMode

data class AnvilExtendedColors(
    val isDark: Boolean,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val reasoning: Color,
    val reasoningContainer: Color,
    val diffAddBg: Color,
    val diffAddText: Color,
    val diffRemoveBg: Color,
    val diffRemoveText: Color,
    val diffHeaderBg: Color,
    val codeSurface: Color,
    val borderSubtle: Color
)

private val DarkExtended = AnvilExtendedColors(
    isDark = true,
    success = StatusEmerald,
    successContainer = StatusEmeraldBgDark,
    warning = StatusAmber,
    warningContainer = StatusAmberBgDark,
    danger = StatusRose,
    dangerContainer = StatusRoseBgDark,
    reasoning = VioletTertiary,
    reasoningContainer = VioletContainerDark,
    diffAddBg = DiffAddBgDark,
    diffAddText = DiffAddTextDark,
    diffRemoveBg = DiffRemoveBgDark,
    diffRemoveText = DiffRemoveTextDark,
    diffHeaderBg = DiffHeaderBgDark,
    codeSurface = Color(0xFF070C17),
    borderSubtle = ObsidianBorder
)

private val LightExtended = AnvilExtendedColors(
    isDark = false,
    success = Color(0xFF047857),
    successContainer = StatusEmeraldBgLight,
    warning = Color(0xFFB45309),
    warningContainer = StatusAmberBgLight,
    danger = Color(0xFFBE123C),
    dangerContainer = StatusRoseBgLight,
    reasoning = VioletTertiaryDark,
    reasoningContainer = VioletContainerLight,
    diffAddBg = DiffAddBgLight,
    diffAddText = DiffAddTextLight,
    diffRemoveBg = DiffRemoveBgLight,
    diffRemoveText = DiffRemoveTextLight,
    diffHeaderBg = DiffHeaderBgLight,
    codeSurface = Color(0xFFF1F5F9),
    borderSubtle = PorcelainBorder
)

val LocalAnvilColors = staticCompositionLocalOf { DarkExtended }

private val DarkColorScheme = darkColorScheme(
    primary = CyanPrimary,
    onPrimary = Color(0xFF082F49),
    primaryContainer = CyanContainerDark,
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = AmberSecondary,
    onSecondary = Color(0xFF451A03),
    secondaryContainer = AmberContainerDark,
    onSecondaryContainer = Color(0xFFFEF3C7),
    tertiary = VioletTertiary,
    onTertiary = Color(0xFF2E1065),
    tertiaryContainer = VioletContainerDark,
    onTertiaryContainer = Color(0xFFEDE9FE),
    background = ObsidianBg,
    onBackground = ObsidianText,
    surface = ObsidianSurface,
    onSurface = ObsidianText,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = ObsidianTextMuted,
    surfaceContainerLowest = Color(0xFF070C17),
    surfaceContainerLow = ObsidianBg,
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    surfaceContainerHighest = ObsidianSurfaceHighest,
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF1E293B),
    error = StatusRose,
    errorContainer = StatusRoseBgDark,
    onError = Color.White,
    onErrorContainer = Color(0xFFFFE4E6)
)

private val HighContrastDarkScheme = DarkColorScheme.copy(
    background = Color.Black,
    surface = Color(0xFF0A0A0A),
    surfaceVariant = Color(0xFF1A1A1A),
    onBackground = Color.White,
    onSurface = Color.White,
    onSurfaceVariant = Color(0xFFE2E8F0),
    outline = Color(0xFF94A3B8),
    primary = Color(0xFF7DD3FC),
    onPrimary = Color.Black
)

private val LightColorScheme = lightColorScheme(
    primary = CyanPrimaryDark,
    onPrimary = Color.White,
    primaryContainer = CyanContainerLight,
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = AmberSecondaryDark,
    onSecondary = Color.White,
    secondaryContainer = AmberContainerLight,
    onSecondaryContainer = Color(0xFF451A03),
    tertiary = VioletTertiaryDark,
    onTertiary = Color.White,
    tertiaryContainer = VioletContainerLight,
    onTertiaryContainer = Color(0xFF2E1065),
    background = PorcelainBg,
    onBackground = PorcelainText,
    surface = PorcelainSurface,
    onSurface = PorcelainText,
    surfaceVariant = PorcelainSurfaceHigh,
    onSurfaceVariant = PorcelainTextMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = PorcelainBg,
    surfaceContainer = PorcelainSurface,
    surfaceContainerHigh = PorcelainSurfaceHigh,
    surfaceContainerHighest = PorcelainSurfaceHighest,
    outline = PorcelainBorder,
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFBE123C),
    errorContainer = StatusRoseBgLight,
    onError = Color.White,
    onErrorContainer = Color(0xFF881337)
)

private val HighContrastLightScheme = LightColorScheme.copy(
    background = Color.White,
    surface = Color.White,
    onBackground = Color.Black,
    onSurface = Color.Black,
    onSurfaceVariant = Color(0xFF1E293B),
    outline = Color(0xFF0F172A),
    primary = Color(0xFF0369A1),
    onPrimary = Color.White
)

private val AnvilShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun AnvilCodeTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    dynamicColor: Boolean = false,
    highContrast: Boolean = false,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val colorScheme = when {
        highContrast && isDark -> HighContrastDarkScheme
        highContrast && !isDark -> HighContrastLightScheme
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val ctx = LocalContext.current
            if (isDark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        }
        isDark -> DarkColorScheme
        else -> LightColorScheme
    }

    val extended = if (isDark) DarkExtended else LightExtended

    CompositionLocalProvider(LocalAnvilColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AnvilTypography,
            shapes = AnvilShapes,
            content = content
        )
    }
}
