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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.core.model.GlassThemeConfig
import com.example.core.model.ThemeMode

@Composable
fun isResolvedDarkTheme(themeMode: ThemeMode): Boolean = when (themeMode) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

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
val LocalUiStylePreset = staticCompositionLocalOf { com.example.core.model.UiStylePreset.OBSIDIAN_GLASS }
val LocalGlassThemeConfig = staticCompositionLocalOf { GlassThemeConfig.Default }

fun parseHexColorOrNull(hex: String?): Color? =
    GlassThemeConfig.parseArgbLong(hex)?.let { Color(it) }

fun GlassThemeConfig.resolveObsidianTintColor(fallback: Color = ObsidianSurface): Color =
    parseHexColorOrNull(obsidianTintHex) ?: fallback

fun GlassThemeConfig.resolveHairlineColor(fallback: Color): Color =
    parseHexColorOrNull(hairlineAccentHex) ?: fallback

fun GlassThemeConfig.resolveAmbientGlowColor(fallback: Color): Color =
    parseHexColorOrNull(ambientGlowHex) ?: fallback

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
    themeAccent: com.example.core.model.ThemeAccent = com.example.core.model.ThemeAccent.CYAN,
    stylePreset: com.example.core.model.UiStylePreset = com.example.core.model.UiStylePreset.OBSIDIAN_GLASS,
    glassTheme: GlassThemeConfig = GlassThemeConfig.Default,
    dynamicColor: Boolean = false,
    highContrast: Boolean = false,
    fontScalePercent: Int = 100,
    content: @Composable () -> Unit
) {
    val isDark = isResolvedDarkTheme(themeMode)

    val (accentDark, accentContainerDark, accentLight, accentContainerLight) = when (themeAccent) {
        com.example.core.model.ThemeAccent.CYAN -> arrayOf(CyanPrimary, CyanContainerDark, CyanPrimaryDark, CyanContainerLight)
        com.example.core.model.ThemeAccent.EMERALD -> arrayOf(Color(0xFF34D399), Color(0xFF064E3B), Color(0xFF047857), Color(0xFFD1FAE5))
        com.example.core.model.ThemeAccent.AMBER -> arrayOf(Color(0xFFFBBF24), Color(0xFF451A03), Color(0xFFB45309), Color(0xFFFEF3C7))
        com.example.core.model.ThemeAccent.VIOLET -> arrayOf(Color(0xFFA78BFA), Color(0xFF2E1065), Color(0xFF6D28D9), Color(0xFFEDE9FE))
        com.example.core.model.ThemeAccent.ROSE -> arrayOf(Color(0xFFFB7185), Color(0xFF4C0519), Color(0xFFBE123C), Color(0xFFFFE4E6))
        com.example.core.model.ThemeAccent.SUNSET -> arrayOf(Color(0xFFFB923C), Color(0xFF431407), Color(0xFFC2410C), Color(0xFFFFEDD5))
    }

    val colorScheme = when {
        highContrast && isDark -> HighContrastDarkScheme.copy(primary = accentDark)
        highContrast && !isDark -> HighContrastLightScheme.copy(primary = accentLight)
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val ctx = LocalContext.current
            if (isDark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        }
        isDark -> DarkColorScheme.copy(primary = accentDark, primaryContainer = accentContainerDark)
        else -> LightColorScheme.copy(primary = accentLight, primaryContainer = accentContainerLight)
    }

    val presetShapes = when (stylePreset) {
        com.example.core.model.UiStylePreset.SWISS_MONO -> Shapes(
            extraSmall = RoundedCornerShape(2.dp),
            small = RoundedCornerShape(4.dp),
            medium = RoundedCornerShape(6.dp),
            large = RoundedCornerShape(8.dp),
            extraLarge = RoundedCornerShape(10.dp)
        )
        com.example.core.model.UiStylePreset.EXPRESSIVE_FLUID -> Shapes(
            extraSmall = RoundedCornerShape(10.dp),
            small = RoundedCornerShape(16.dp),
            medium = RoundedCornerShape(22.dp),
            large = RoundedCornerShape(28.dp),
            extraLarge = RoundedCornerShape(32.dp)
        )
        com.example.core.model.UiStylePreset.TACTICAL_HUD -> Shapes(
            extraSmall = RoundedCornerShape(3.dp),
            small = RoundedCornerShape(6.dp),
            medium = RoundedCornerShape(10.dp),
            large = RoundedCornerShape(12.dp),
            extraLarge = RoundedCornerShape(16.dp)
        )
        com.example.core.model.UiStylePreset.OBSIDIAN_GLASS -> AnvilShapes
    }

    val normalizedGlass = glassTheme.normalized()
    val tintedExtended = if (isDark && !highContrast) {
        val tint = normalizedGlass.resolveObsidianTintColor(DarkExtended.codeSurface)
        val hairline = parseHexColorOrNull(normalizedGlass.hairlineAccentHex) ?: DarkExtended.borderSubtle
        DarkExtended.copy(
            codeSurface = tint.copy(alpha = 0.96f),
            borderSubtle = hairline.copy(alpha = (normalizedGlass.hairlineOpacity / 100f).coerceIn(0.15f, 1.0f))
        )
    } else if (!isDark && !highContrast) {
        val hairline = parseHexColorOrNull(normalizedGlass.hairlineAccentHex) ?: LightExtended.borderSubtle
        LightExtended.copy(
            borderSubtle = hairline.copy(alpha = (normalizedGlass.hairlineOpacity / 100f).coerceIn(0.18f, 1.0f))
        )
    } else {
        if (isDark) DarkExtended else LightExtended
    }

    val baseDensity = LocalDensity.current
    val scaledDensity = Density(
        density = baseDensity.density,
        fontScale = baseDensity.fontScale * (fontScalePercent.coerceIn(85, 130) / 100f)
    )

    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalAnvilColors provides tintedExtended,
        LocalUiStylePreset provides stylePreset,
        LocalGlassThemeConfig provides normalizedGlass
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AnvilTypography,
            shapes = presetShapes,
            content = content
        )
    }
}
